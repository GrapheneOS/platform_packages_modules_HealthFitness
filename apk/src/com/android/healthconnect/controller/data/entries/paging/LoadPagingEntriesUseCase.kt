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

package com.android.healthconnect.controller.data.entries.paging

import android.health.connect.HealthConnectManager
import android.health.connect.datatypes.MedicalResource
import android.health.connect.datatypes.MenstruationPeriodRecord
import android.health.connect.datatypes.Record
import android.util.Log
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.filter
import androidx.paging.insertSeparators
import androidx.paging.map
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.formatters.MenstruationPeriodFormatter
import com.android.healthconnect.controller.data.formatters.medical.MedicalEntryFormatter
import com.android.healthconnect.controller.data.shared.startTime
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.toMedicalResourceType
import com.android.healthconnect.controller.shared.HealthPermissionToDatatypeMapper
import com.android.healthconnect.controller.shared.app.MedicalDataSourceReader
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Use case to load paginated health entries (fitness, symptoms, and medical) and format them. */
@Singleton
class LoadPagingEntriesUseCase
@Inject
constructor(
    private val loadEntriesHelper: LoadEntriesHelper,
    private val healthConnectManager: HealthConnectManager,
    private val medicalEntryFormatter: MedicalEntryFormatter,
    private val dataSourceReader: MedicalDataSourceReader,
    private val menstruationPeriodFormatter: MenstruationPeriodFormatter,
    @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
) :
    BaseUseCase<LoadPagingEntriesInput, Flow<PagingData<FormattedEntry>>>(dispatcher),
    ILoadPagingEntriesUseCase {

    companion object {
        private const val TAG = "LoadPagingEntriesUseCase"
    }

    override suspend fun execute(input: LoadPagingEntriesInput): Flow<PagingData<FormattedEntry>> {
        return when (input) {
            is LoadPagingEntriesInput.Fitness -> {
                loadFitnessEntries(input)
            }
            is LoadPagingEntriesInput.Medical -> {
                loadMedicalEntries(input)
            }
        }
    }

    private fun loadFitnessEntries(
        input: LoadPagingEntriesInput.Fitness
    ): Flow<PagingData<FormattedEntry>> {
        val showDataOrigin = input.packageName == null
        return constructFitnessPager(
                input.packageName,
                input.pageSize,
                input.permissionType,
                input.displayedStartTime,
                input.period,
            )
            .flow
            .map {
                it.asFormattedFitnessPagingData(
                    input.displayedStartTime,
                    input.period,
                    showDataOrigin,
                )
            }
    }

    private suspend fun loadMedicalEntries(
        input: LoadPagingEntriesInput.Medical
    ): Flow<PagingData<FormattedEntry>> {
        val showDataOrigin = input.packageName == null
        val medicalResourceType =
            try {
                toMedicalResourceType(input.permissionType)
            } catch (ex: IllegalArgumentException) {
                Log.e(TAG, "Error converting medical permission type to resource type: $ex")
                return flow { emit(PagingData.empty()) }
            }

        return constructMedicalPager(input.packageName, input.pageSize, medicalResourceType)
            .flow
            .map { it.asFormattedMedicalPagingData(showDataOrigin) }
    }

    private fun PagingData<Record>.asFormattedFitnessPagingData(
        displayedStartTime: Instant,
        period: DateNavigationPeriod,
        showDataOrigin: Boolean,
    ): PagingData<FormattedEntry> {
        return insertSeparators { recordBefore: Record?, recordAfter: Record? ->
                // We do not need headers when displaying single days
                if (period == DateNavigationPeriod.PERIOD_DAY) {
                    return@insertSeparators null
                }

                if (recordAfter == null) {
                    return@insertSeparators null
                }

                if (recordBefore == null) {
                    return@insertSeparators FormattedEntry.EntryDateSectionHeader(
                        loadEntriesHelper.getSectionTitle(recordAfter.startTime())
                    )
                }

                if (!areDisplayedOnSameDay(recordBefore, recordAfter)) {
                    return@insertSeparators FormattedEntry.EntryDateSectionHeader(
                        loadEntriesHelper.getSectionTitle(recordAfter.startTime())
                    )
                }

                return@insertSeparators null
            }
            // Paging 3 requires strict non-null data in PagingData, so having the
            // wrapper and then filtering for null is a workaround
            .map { item ->
                when (item) {
                    is FormattedEntry -> FormattedEntryWrapper(item)
                    is Record ->
                        formatFitnessRecord(item, displayedStartTime, period, showDataOrigin)
                    else -> {
                        throw IllegalArgumentException("Unsupported type ${item.javaClass}")
                    }
                }
            }
            .filter { it.entry != null }
            .map { it.entry!! }
    }

    private suspend fun formatFitnessRecord(
        record: Record,
        displayedStartTime: Instant,
        period: DateNavigationPeriod,
        showDataOrigin: Boolean,
    ): FormattedEntryWrapper {
        val formatted =
            if (record is MenstruationPeriodRecord) {
                try {
                    menstruationPeriodFormatter.format(
                        displayedStartTime,
                        record,
                        period,
                        showDataOrigin,
                    )
                } catch (ex: Exception) {
                    Log.e(TAG, "Failed to format menstruation period record!", ex)
                    null
                }
            } else {
                loadEntriesHelper.getFormattedRecord(record, showDataOrigin)
            }
        return FormattedEntryWrapper(formatted)
    }

    private fun PagingData<MedicalResource>.asFormattedMedicalPagingData(
        showDataOrigin: Boolean
    ): PagingData<FormattedEntry> {
        return map { resource -> medicalEntryFormatter.formatResource(resource, showDataOrigin) }
    }

    private fun areDisplayedOnSameDay(recordA: Record, recordB: Record): Boolean {
        val instant1 = recordA.startTime()
        val instant2 = recordB.startTime()
        return loadEntriesHelper.areOnSameDay(instant1, instant2)
    }

    private fun constructFitnessPager(
        packageName: String?,
        pageSize: Int,
        permissionType: FitnessPermissionType,
        startTime: Instant,
        period: DateNavigationPeriod,
    ): Pager<*, Record> {
        val timeFilter = LoadEntriesHelper.getTimeFilter(startTime, period, endTimeExclusive = true)
        val recordTypes = HealthPermissionToDatatypeMapper.getDataTypes(permissionType)

        return Pager(getDefaultPagingConfig(pageSize)) {
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = recordTypes,
                filter = timeFilter,
                packageName = packageName,
                isDayView = (period == DateNavigationPeriod.PERIOD_DAY),
                dispatcher = dispatcher,
            )
        }
    }

    private suspend fun constructMedicalPager(
        packageName: String?,
        pageSize: Int,
        medicalResourceType: Int,
    ): Pager<*, MedicalResource> {
        val dataSourceIds =
            if (packageName != null) {
                val dataSources = dataSourceReader.fromPackageName(packageName)
                dataSources.map { it.id }.toSet()
            } else {
                emptySet()
            }

        return Pager(getDefaultPagingConfig(pageSize)) {
            MedicalEntriesPageSource(
                healthConnectManager = healthConnectManager,
                medicalResourceType = medicalResourceType,
                dataSourceIds = dataSourceIds,
                dispatcher = dispatcher,
            )
        }
    }

    private fun getDefaultPagingConfig(pageSize: Int, prefetchDistance: Int = 30) =
        // See https://developer.android.com/reference/kotlin/androidx/paging/PagingConfig
        PagingConfig(
            pageSize = pageSize,
            initialLoadSize = 3 * pageSize,
            // should be set several times the number of visible items onscreen
            prefetchDistance = prefetchDistance,
            enablePlaceholders = false,
        )
}

sealed interface LoadPagingEntriesInput {
    val permissionType: HealthPermissionType
    val packageName: String?
    val pageSize: Int

    data class Fitness(
        override val permissionType: FitnessPermissionType,
        override val packageName: String?,
        override val pageSize: Int = 50,
        val displayedStartTime: Instant,
        val period: DateNavigationPeriod,
    ) : LoadPagingEntriesInput

    data class Medical(
        override val permissionType: MedicalPermissionType,
        override val packageName: String?,
        override val pageSize: Int = 50,
    ) : LoadPagingEntriesInput
}

interface ILoadPagingEntriesUseCase :
    UseCaseContract<LoadPagingEntriesInput, Flow<PagingData<FormattedEntry>>>

private data class FormattedEntryWrapper(val entry: FormattedEntry?)
