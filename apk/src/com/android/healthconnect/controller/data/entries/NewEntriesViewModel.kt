/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.healthconnect.controller.data.entries

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.android.healthconnect.controller.data.entries.api.ILoadDataAggregationsUseCase
import com.android.healthconnect.controller.data.entries.api.ILoadLatestEntryDateUseCase
import com.android.healthconnect.controller.data.entries.api.LoadAggregationInput
import com.android.healthconnect.controller.data.entries.api.LoadDataEntriesInput
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.api.LoadLatestEntryDateInput
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.entries.paging.ILoadPagingEntriesUseCase
import com.android.healthconnect.controller.data.entries.paging.LoadPagingEntriesInput
import com.android.healthconnect.controller.data.entries.paging.SelectionState
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.MINDFULNESS
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.TOTAL_CALORIES_BURNED
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.DeletionType
import com.android.healthconnect.controller.shared.DataType
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.units.UnitPreferences
import com.android.healthconnect.controller.units.UnitPreferencesSnapshot
import com.android.healthconnect.controller.units.getSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** View model for [EntriesFragment]. */
@HiltViewModel
class NewEntriesViewModel
@Inject
constructor(
    private val appInfoReader: AppInfoReader,
    private val loadDataAggregationsUseCase: ILoadDataAggregationsUseCase,
    private val loadLatestDateUseCase: ILoadLatestEntryDateUseCase,
    private val loadPagingEntriesUseCase: ILoadPagingEntriesUseCase,
    private val loadEntriesHelper: LoadEntriesHelper,
    private val unitPreferences: UnitPreferences,
) : ViewModel() {

    companion object {
        private const val TAG = "NewEntriesViewModel"

        private val AGGREGATE_HEADER_DATA_TYPES: List<FitnessPermissionType> =
            listOf(STEPS, DISTANCE, TOTAL_CALORIES_BURNED, MINDFULNESS)
    }

    private var loadedUnitsSnapshot: UnitPreferencesSnapshot? = null
    private val _selectionState = MutableStateFlow<SelectionState?>(null)
    private val _appInfo = MutableStateFlow<AppMetadata?>(null)
    private val _timeFrame = MutableStateFlow<TimeFrame?>(null)

    private val _loadingError = MutableStateFlow<Throwable?>(null)
    private val _isLoading = MutableStateFlow(false)

    private val _queryParameters = MutableStateFlow<QueryParameters?>(null)

    val hasQueriedData: Boolean
        get() = _queryParameters.value != null

    /**
     * Since we load data in pages, we might not know the total amount of records from the start. We
     * use this value in combination with [markEndOfPaginationReached] (set by the fragment
     * receiving [PageKey]s) to keep track if all entries have been loaded. This is crucial for
     * explicit (de)selection to decide:
     * 1) whether to delete all entries by time range or
     * 2) delete by IDs, for which we have to load in the remaining entries for the selected time
     *    frame if [totalItemsCount] is still [Int.MAX_VALUE] to get the implicitly selected entries
     *    from yet unloaded pages.
     */
    private var totalItemsCount: Int = Int.MAX_VALUE
    private val _loadedEntriesCache = ConcurrentHashMap<String, DataType>()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val _aggregation: StateFlow<FormattedEntry.FormattedAggregation?> =
        _queryParameters
            .flatMapLatest { params ->
                flow {
                    if (params != null && params.permissionType in AGGREGATE_HEADER_DATA_TYPES) {
                        emit(loadAggregation(params))
                    } else {
                        emit(null)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagingDataFlow: Flow<PagingData<FormattedEntry>> =
        _queryParameters
            .filterNotNull()
            .flatMapLatest { params ->
                _loadingError.value = null
                try {
                    loadPagedEntries(params)
                } catch (ex: Exception) {
                    _loadingError.value = ex
                    flow { emit(PagingData.empty()) }
                }
            }
            .cachedIn(viewModelScope)

    val entriesFragmentState: StateFlow<EntriesFragmentState> =
        combine(_appInfo, _timeFrame, _selectionState, _aggregation, _loadingError, _isLoading) {
                flows ->
                val appInfo = flows[0] as AppMetadata?
                val timeFrame = flows[1] as TimeFrame?
                val selectionState = flows[2] as SelectionState?
                val aggregation = flows[3] as FormattedEntry.FormattedAggregation?
                val pagingError = flows[4] as Throwable?
                val isLoading = flows[5] as Boolean

                if (pagingError != null) {
                    EntriesFragmentState.Error
                } else if (isLoading) {
                    EntriesFragmentState.Loading
                } else {
                    EntriesFragmentState.WithData(
                        appInfo = appInfo,
                        timeFrame = timeFrame,
                        selectionState = selectionState,
                        aggregation = aggregation,
                    )
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = EntriesFragmentState.Loading,
            )

    fun loadLatestRecordDayEntries(
        selectedDate: Instant,
        permissionType: HealthPermissionType,
        packageName: String? = null,
        forceRefresh: Boolean = false,
    ) {
        viewModelScope.launch {
            val latestDateResult =
                when (permissionType) {
                    is FitnessPermissionType -> {
                        loadLatestDateUseCase.invoke(
                            LoadLatestEntryDateInput(permissionType, selectedDate, packageName)
                        )
                    }
                    is MedicalPermissionType -> {
                        // There is no browse by period for phr data.
                        // Default to selected date.
                        UseCaseResults.Success(selectedDate)
                    }
                    else -> return@launch
                }

            val latestRecordDate =
                when (latestDateResult) {
                    is UseCaseResults.Success -> latestDateResult.data
                    is UseCaseResults.Failed -> {
                        Log.e(TAG, "Loading error ", latestDateResult.exception)
                        selectedDate
                    }
                }

            loadEntries(
                packageName = packageName,
                selectedDate = latestRecordDate,
                period = DateNavigationPeriod.PERIOD_DAY,
                permissionType = permissionType,
                forceRefresh = forceRefresh,
            )
        }
    }

    fun loadEntries(
        packageName: String?,
        selectedDate: Instant,
        period: DateNavigationPeriod,
        permissionType: HealthPermissionType,
        forceRefresh: Boolean = false,
    ) {
        loadedUnitsSnapshot = unitPreferences.getSnapshot()
        totalItemsCount = Int.MAX_VALUE
        _loadedEntriesCache.clear()

        _timeFrame.value = TimeFrame(selectedDate, period)

        val trigger =
            if (forceRefresh) (_queryParameters.value?.refreshTrigger ?: 0L) + 1L
            else _queryParameters.value?.refreshTrigger ?: 0L

        _queryParameters.value =
            QueryParameters(permissionType, packageName, selectedDate, period, trigger)
    }

    fun loadAppInfo(packageName: String?) {
        if (packageName == null) {
            _appInfo.value = null
        } else {
            viewModelScope.launch { _appInfo.value = appInfoReader.getAppMetadata(packageName) }
        }
    }

    private suspend fun loadPagedEntries(
        params: QueryParameters,
        pageSize: Int = 30,
    ): Flow<PagingData<FormattedEntry>> {
        val input =
            when (val permissionType = params.permissionType) {
                is FitnessPermissionType -> {
                    LoadPagingEntriesInput.Fitness(
                        permissionType = permissionType,
                        packageName = params.packageName,
                        displayedStartTime = requireNotNull(params.displayedStartTime),
                        period = requireNotNull(params.period),
                        pageSize = pageSize,
                    )
                }
                is MedicalPermissionType -> {
                    LoadPagingEntriesInput.Medical(
                        permissionType = permissionType,
                        packageName = params.packageName,
                        pageSize = pageSize,
                    )
                }
                else ->
                    throw IllegalArgumentException("Unsupported permission type $permissionType")
            }

        return when (val result = loadPagingEntriesUseCase(input)) {
            is UseCaseResults.Success -> {
                result.data
            }
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Error loading paged entries: ", result.exception)
                throw result.exception
            }
        }
    }

    private suspend fun loadAggregation(
        params: QueryParameters
    ): FormattedEntry.FormattedAggregation? {
        if (params.permissionType !is FitnessPermissionType) return null

        val showDataOrigin = params.packageName == null
        val input =
            LoadAggregationInput.PeriodAggregation(
                params.permissionType,
                params.packageName,
                params.displayedStartTime,
                params.period,
                showDataOrigin,
            )
        val result = loadDataAggregationsUseCase.invoke(input)

        return when (result) {
            is UseCaseResults.Success -> result.data
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Failed to load aggregation!", result.exception)
                null
            }
        }
    }

    private suspend fun loadAllFitnessEntriesInTimeFrame() {
        _isLoading.value = true
        try {
            val params = _queryParameters.value ?: return
            val permissionType = params.permissionType as? FitnessPermissionType ?: return

            val input =
                LoadDataEntriesInput(
                    permissionType = permissionType,
                    packageName = params.packageName,
                    displayedStartTime = params.displayedStartTime,
                    period = params.period,
                    showDataOrigin = false,
                )

            val records = loadEntriesHelper.readRecords(input)
            records.forEach { record -> _loadedEntriesCache[record.metadata.id] = record::class }
            markEndOfPaginationReached()
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Failed to load entries in selected time frame: ${_queryParameters.value?.displayedStartTime} for period: ${_queryParameters.value?.period}",
                e,
            )
            throw e
        } finally {
            _isLoading.value = false
        }
    }

    fun refresh() {
        val currentParams = _queryParameters.value ?: return

        loadEntries(
            currentParams.packageName,
            currentParams.displayedStartTime,
            currentParams.period,
            currentParams.permissionType,
            forceRefresh = true,
        )
    }

    fun refreshIfUnitsChanged() {
        if (!hasQueriedData) {
            return
        }

        val currentSnapshot = unitPreferences.getSnapshot()
        if (loadedUnitsSnapshot != null && loadedUnitsSnapshot != currentSnapshot) {
            refresh()
        }
    }

    suspend fun getDeletionType(): DeletionType {
        val selection = _selectionState.value ?: throw IllegalStateException("Not in delete state")

        // AllSelected works by tracking explicitly deselected items as we don't know items from
        // pages that were not loaded in yet. Because a deselection means we can't simply delete all
        // entries for a period, we have to load all entries in the time frame to gather all IDs we
        // need to delete.
        if (selection is SelectionState.AllSelected && selection.deselectedItems.isNotEmpty()) {
            try {
                // Explicit selection is only available for fitness data. Load medical data instead
                // once selection for medical entries is added.
                loadAllFitnessEntriesInTimeFrame()
            } catch (e: Exception) {
                _loadingError.value = e
                throw e
            }
        }

        val appInfo = _appInfo.value
        val currentSelectedDate = _timeFrame.value?.currentSelectedDate ?: Instant.EPOCH
        val period = _timeFrame.value?.period ?: DateNavigationPeriod.PERIOD_DAY

        val entriesToDelete =
            when (selection) {
                is SelectionState.AllSelected -> {
                    if (selection.deselectedItems.isEmpty()) {
                        _loadedEntriesCache
                    } else {
                        _loadedEntriesCache.filterKeys { it !in selection.deselectedItems }
                    }
                }
                is SelectionState.PartialSelection -> {
                    _loadedEntriesCache.filterKeys { it in selection.selectedItems }
                }
            }

        // The deletion use case will trigger delete by period if total entries is equal to
        // idsToDataTypes.size
        val deletionTotalEntries =
            if (selection is SelectionState.AllSelected && selection.deselectedItems.isEmpty()) {
                entriesToDelete.size
            } else {
                totalItemsCount
            }

        return if (appInfo != null) {
            DeletionType.DeleteEntriesFromApp(
                idsToDataTypes = entriesToDelete,
                packageName = appInfo.packageName,
                appName = appInfo.appName,
                totalEntries = deletionTotalEntries,
                period = period,
                startTime = currentSelectedDate,
            )
        } else {
            DeletionType.DeleteEntries(
                idsToDataTypes = entriesToDelete,
                totalEntries = deletionTotalEntries,
                period = period,
                startTime = currentSelectedDate,
            )
        }
    }

    fun hasSelectedItems() = _selectionState.value?.hasSelectedItems() == true

    fun toggleEntry(id: String) {
        val currentState = _selectionState.value ?: return
        val newSelectionState = currentState.toggle(id, totalItemsCount)

        _selectionState.value = newSelectionState
    }

    fun selectAll(isChecked: Boolean) {
        val currentState = _selectionState.value ?: return
        val newSelectionState = currentState.selectAll(isChecked)

        _selectionState.value = newSelectionState
    }

    fun updateLoadedEntries(entries: List<FormattedEntry.FormattedDataTypeEntry>) {
        entries.forEach { entry -> _loadedEntriesCache[entry.uuid] = entry.dataType }
    }

    fun markEndOfPaginationReached() {
        totalItemsCount = _loadedEntriesCache.size
    }

    fun switchToViewMode() {
        _selectionState.value = null
    }

    fun switchToDeletionMode() {
        _selectionState.value = SelectionState.PartialSelection(emptySet())
    }

    fun isInDeletionMode() = _selectionState.value != null

    fun isInViewMode() = _selectionState.value == null

    @VisibleForTesting
    fun getSelectionState(): SelectionState? {
        return _selectionState.value
    }

    data class QueryParameters(
        val permissionType: HealthPermissionType,
        val packageName: String?,
        val displayedStartTime: Instant,
        val period: DateNavigationPeriod = DateNavigationPeriod.PERIOD_DAY,
        val refreshTrigger: Long = 0L,
    )

    sealed class EntriesFragmentState {
        object Loading : EntriesFragmentState()

        object Error : EntriesFragmentState()

        data class WithData(
            val selectionState: SelectionState? = null,
            val appInfo: AppMetadata? = null,
            val aggregation: FormattedEntry.FormattedAggregation? = null,
            val timeFrame: TimeFrame? = null,
        ) : EntriesFragmentState()
    }

    data class TimeFrame(val currentSelectedDate: Instant, val period: DateNavigationPeriod)
}
