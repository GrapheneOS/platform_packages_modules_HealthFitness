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

import android.content.Intent.EXTRA_PACKAGE_NAME
import android.health.connect.MedicalResourceId
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.VERTICAL
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.appdata.AppDataFragment.Companion.PERMISSION_TYPE_NAME_KEY
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel.EntriesFragmentState
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationView
import com.android.healthconnect.controller.data.entries.paging.NewEntriesAdapter
import com.android.healthconnect.controller.data.entries.views.AppHeaderView
import com.android.healthconnect.controller.data.entries.views.MarginItemDecoration
import com.android.healthconnect.controller.data.entries.views.SelectAllView
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.fromPermissionTypeName
import com.android.healthconnect.controller.permissions.data.isSymptom
import com.android.healthconnect.controller.selectabledeletion.DeletionConstants
import com.android.healthconnect.controller.selectabledeletion.DeletionFragment
import com.android.healthconnect.controller.selectabledeletion.DeletionViewModel
import com.android.healthconnect.controller.shared.DataType
import com.android.healthconnect.controller.utils.TimeSource
import com.android.healthconnect.controller.utils.logging.EntriesElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.ToolbarElement
import com.android.healthconnect.controller.utils.setTitle
import com.android.healthconnect.controller.utils.setupMenu
import com.android.healthconnect.controller.utils.setupSharedMenu
import com.android.healthconnect.controller.utils.toInstant
import com.android.settingslib.widget.SettingsThemeHelper
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Fragment to show health data entries. Can show all entries or app entries based on parameters.
 */
@AndroidEntryPoint(Fragment::class)
class EntriesFragment : Hilt_EntriesFragment() {

    companion object {
        const val DELETION_TAG = "DeletionTag"
    }

    @Inject lateinit var logger: HealthConnectLogger
    @Inject lateinit var timeSource: TimeSource

    private lateinit var entriesViewModel: NewEntriesViewModel
    private val deletionViewModel: DeletionViewModel by activityViewModels()
    private lateinit var delegate: EntriesFragmentDelegate

    private var dateNavigationView: DateNavigationView? = null
    private var selectAllHeaderView: SelectAllView? = null
    private var entriesRecyclerView: RecyclerView? = null
    private var noDataView: View? = null
    private var loadingView: View? = null
    private var errorView: View? = null
    private lateinit var entriesAdapter: NewEntriesAdapter

    private var packageName: String? = null
    private lateinit var permissionType: HealthPermissionType

    private var currentLoadState: CombinedLoadStates? = null

    private val loadStateListener: (CombinedLoadStates) -> Unit = { loadState ->
        currentLoadState = loadState
        updateScreenState()
    }

    private val onClickEntryListener by lazy {
        object : OnClickEntryListener {
            override fun onItemClicked(id: String, index: Int) {
                delegate.navigateToDetails(
                    this@EntriesFragment,
                    permissionType as FitnessPermissionType,
                    id,
                    showDataOrigin = packageName != null,
                )
            }
        }
    }

    private val onClickMedicalEntryListener by lazy {
        object : OnClickMedicalEntryListener {
            override fun onItemClicked(id: MedicalResourceId, index: Int) {
                delegate.navigateToRawFhir(this@EntriesFragment, id)
            }

            override fun onItemClicked(
                dataEntry: FormattedEntry.FormattedMedicalDataEntry,
                index: Int,
            ) {
                delegate.navigateToPrettyFhir(this@EntriesFragment, dataEntry)
            }
        }
    }

    private val onSelectEntryListener by lazy {
        object : OnSelectEntryListener {
            override fun onSelectEntry(
                id: String,
                dataType: DataType,
                index: Int,
                startTime: Instant?,
                endTime: Instant?,
            ) {
                entriesViewModel.toggleEntry(id)
            }
        }
    }

    private val onClickSelectAllListener by lazy {
        object : OnClickSelectAllListener {
            override fun onClicked(isChecked: Boolean) {
                entriesViewModel.selectAll(isChecked)
            }
        }
    }

    private val onViewModeMenuSetup: (MenuItem) -> Boolean = { menuItem ->
        when (menuItem.itemId) {
            R.id.menu_enter_deletion_state -> {
                logger.logInteraction(ToolbarElement.TOOLBAR_ENTER_DELETION_STATE_BUTTON)
                entriesViewModel.switchToDeletionMode()
                true
            }
            R.id.menu_open_units -> {
                logger.logInteraction(ToolbarElement.TOOLBAR_UNITS_BUTTON)
                delegate.navigateToUnits(this@EntriesFragment)
                true
            }
            else -> false
        }
    }

    private val onDeletionModeMenuSetup: (MenuItem) -> Boolean = { menuItem ->
        when (menuItem.itemId) {
            R.id.delete -> {
                logger.logInteraction(ToolbarElement.TOOLBAR_DELETE_BUTTON)
                deleteData()
                true
            }
            else -> false
        }
    }

    private val onEmptyDeletionModeMenuSetup: (MenuItem) -> Boolean = { menuItem ->
        when (menuItem.itemId) {
            R.id.menu_exit_deletion_state -> {
                logger.logInteraction(ToolbarElement.TOOLBAR_EXIT_DELETION_STATE_BUTTON)
                entriesViewModel.switchToViewMode()
                true
            }
            else -> false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val args = requireArguments()
        packageName = args.getString(EXTRA_PACKAGE_NAME)
        val permissionTypeName =
            args.getString(PERMISSION_TYPE_NAME_KEY)
                ?: throw IllegalArgumentException("PERMISSION_TYPE_NAME_KEY can't be null!")
        permissionType = fromPermissionTypeName(permissionTypeName)

        delegate =
            if (packageName != null) {
                AppEntriesDelegate()
            } else {
                AllEntriesDelegate()
            }

        entriesViewModel = delegate.getViewModel(this)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        val view = inflater.inflate(R.layout.fragment_entries_paginated, container, false)
        val isExpressiveThemeEnabled = SettingsThemeHelper.isExpressiveTheme(requireContext())

        delegate.setLoggerPageId(logger, permissionType)
        logger.logImpression(ToolbarElement.TOOLBAR_SETTINGS_BUTTON)

        updateTitle(permissionType)

        createAdapter(isExpressiveThemeEnabled)
        setupViews(view, isExpressiveThemeEnabled)

        entriesAdapter.addLoadStateListener(loadStateListener)

        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (childFragmentManager.findFragmentByTag(DELETION_TAG) == null) {
            childFragmentManager.commitNow { add(DeletionFragment(), DELETION_TAG) }
        }

        if (!entriesViewModel.hasQueriedData) {
            // Force-load the latest record date when entering the screen
            entriesViewModel.loadLatestRecordDayEntries(
                timeSource.currentTimeMillis().toInstant(),
                permissionType,
                packageName,
                forceRefresh = true,
            )

            entriesViewModel.loadAppInfo(packageName)
        }

        observeDeletionUpdates()
        observeAppInfoUpdates(view)
        observeTimeUpdates()
        observeAggregationUpdates()
        observeFragmentStateUpdates()
        observeSelectionUpdates()
        observeEntriesUpdates()
    }

    override fun onResume() {
        super.onResume()

        entriesViewModel.refreshIfUnitsChanged()

        delegate.setLoggerPageId(logger, permissionType)
        logger.logPageImpression()

        updateTitle(permissionType)

        dateNavigationView?.setDateChangedListener(
            object : DateNavigationView.OnDateChangedListener {
                override fun onDateChanged(
                    displayedStartDate: Instant,
                    period: DateNavigationPeriod,
                ) {
                    entriesViewModel.loadEntries(
                        packageName,
                        displayedStartDate,
                        period,
                        permissionType,
                    )
                }
            }
        )
    }

    override fun onPause() {
        super.onPause()
        dateNavigationView?.setDateChangedListener(null)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        entriesAdapter.removeLoadStateListener(loadStateListener)
        dateNavigationView = null
        selectAllHeaderView = null
        entriesRecyclerView = null
        noDataView = null
        loadingView = null
        errorView = null
    }

    fun refresh() {
        entriesViewModel.refresh()
        entriesAdapter.refresh()
    }

    private fun updateMenu(
        isInViewMode: Boolean,
        hasSelectedItems: Boolean,
        hasData: Boolean = false,
    ) {
        if (permissionType is MedicalPermissionType) {
            setupSharedMenu(viewLifecycleOwner, logger)
            return
        }

        if (!hasData) {
            setupSharedMenu(
                viewLifecycleOwner,
                logger,
                menuRes = R.menu.set_data_units_with_send_feedback_and_help,
                onMenuItemSelected = onViewModeMenuSetup,
            )
            return
        }

        if (isInViewMode) {
            logger.logImpression(ToolbarElement.TOOLBAR_ENTER_DELETION_STATE_BUTTON)
            setupMenu(R.menu.all_entries_menu, viewLifecycleOwner, logger, onViewModeMenuSetup)
            return
        }

        if (!hasSelectedItems) {
            logger.logImpression(ToolbarElement.TOOLBAR_EXIT_DELETION_STATE_BUTTON)
            setupMenu(
                R.menu.all_data_delete_menu,
                viewLifecycleOwner,
                logger,
                onEmptyDeletionModeMenuSetup,
            )
            return
        }

        logger.logImpression(ToolbarElement.TOOLBAR_DELETE_BUTTON)
        setupMenu(R.menu.deletion_state_menu, viewLifecycleOwner, logger, onDeletionModeMenuSetup)
    }

    private fun switchViewMode(aggregation: FormattedEntry.FormattedAggregation?) {
        updateMenu(
            isInViewMode = entriesViewModel.isInViewMode(),
            hasSelectedItems = entriesViewModel.hasSelectedItems(),
            hasData = entriesViewModel.isInDeletionMode() || entriesAdapter.pagedItemCount > 0,
        )
        if (!entriesViewModel.isInViewMode()) {
            logger.logImpression(EntriesElement.SELECT_ALL_BUTTON)
        }

        dateNavigationView?.isVisible = getNavigationVisibility()
        selectAllHeaderView?.isVisible = !entriesViewModel.isInViewMode()
        if (entriesViewModel.isInViewMode()) {
            entriesAdapter.setAggregationCard(aggregation)
        } else {
            entriesAdapter.setAggregationCard(null)
        }
    }

    private fun deleteData() {
        lifecycleScope.launch {
            deletionViewModel.setDeletionType(entriesViewModel.getDeletionType())
            childFragmentManager.setFragmentResult(DeletionConstants.START_DELETION_KEY, Bundle())
        }
    }

    private fun setDateNavigationViewMaxDate() {
        if (permissionType == FitnessPermissionType.PLANNED_EXERCISE) {
            dateNavigationView?.setMaxDate(null)
        } else {
            dateNavigationView?.setMaxDate(timeSource.currentTimeMillis().toInstant())
        }
    }

    private fun getNavigationVisibility(): Boolean {
        return permissionType is FitnessPermissionType && entriesViewModel.isInViewMode()
    }

    private fun updateTitle(givenPermissionType: HealthPermissionType) {
        if (givenPermissionType.isSymptom()) {
            setTitle(R.string.all_symptoms_uppercase_label)
        } else {
            setTitle(givenPermissionType.upperCaseLabel())
        }
    }

    private fun updateScreenState() {
        val fragmentState = entriesViewModel.entriesFragmentState.value
        val loadState = currentLoadState

        val isFragmentError = fragmentState is EntriesFragmentState.Error
        val isFragmentLoading = fragmentState is EntriesFragmentState.Loading

        val isPagingError = loadState?.refresh is LoadState.Error
        val isPagingLoading = loadState?.refresh is LoadState.Loading
        val isPagingRefresh = loadState?.refresh is LoadState.NotLoading
        val isListEmpty = isPagingRefresh && entriesAdapter.pagedItemCount == 0

        val isError = isFragmentError || isPagingError
        val isLoading = isFragmentLoading || isPagingLoading
        val hasData = entriesAdapter.pagedItemCount > 0
        val isShowingContent = !isLoading || hasData

        errorView?.isVisible = isError
        noDataView?.isVisible = isListEmpty && !isError
        loadingView?.isVisible = isLoading && !isError && !hasData
        entriesRecyclerView?.isVisible = !isError && !isListEmpty && isShowingContent

        if (isLoading && !isError && !hasData) {
            dateNavigationView?.isVisible = false
        } else if (isListEmpty && !isError) {
            dateNavigationView?.isVisible = getNavigationVisibility()
            updateMenu(isInViewMode = true, hasSelectedItems = false, hasData = false)
        } else if (!isError && isShowingContent && !isListEmpty) {
            dateNavigationView?.isVisible = getNavigationVisibility()
            updateMenu(
                isInViewMode = entriesViewModel.isInViewMode(),
                hasSelectedItems = entriesViewModel.hasSelectedItems(),
                hasData = true,
            )
        } else if (isError) {
            dateNavigationView?.isVisible = getNavigationVisibility()
        }

        if (loadState != null && !isLoading && !isError && !isListEmpty) {
            val currentItems = entriesAdapter.pagedHealthEntries
            entriesViewModel.updateLoadedEntries(currentItems)

            val endOfPaginationReached =
                loadState.append.endOfPaginationReached || loadState.refresh.endOfPaginationReached
            if (endOfPaginationReached) {
                entriesViewModel.markEndOfPaginationReached()
            }
        }
    }

    private fun setupViews(view: View, isExpressiveThemeEnabled: Boolean) {
        dateNavigationView = view.findViewById(R.id.date_navigation_view)
        dateNavigationView?.isVisible = getNavigationVisibility()
        setDateNavigationViewMaxDate()

        selectAllHeaderView = view.findViewById<SelectAllView>(R.id.select_all_header)!!
        selectAllHeaderView?.setOnCheckedChangeListener { checked ->
            logger.logInteraction(EntriesElement.SELECT_ALL_BUTTON)
            onClickSelectAllListener.onClicked(checked)
        }

        noDataView =
            if (isExpressiveThemeEnabled) {
                view.findViewById(R.id.zerostate_view)
            } else {
                view.findViewById(R.id.no_data_view)
            }
        errorView = view.findViewById(R.id.error_view)
        loadingView = view.findViewById(R.id.loading)

        entriesRecyclerView =
            view.findViewById<RecyclerView>(R.id.data_entries_list).also {
                it.adapter = entriesAdapter.adapter
                it.layoutManager = LinearLayoutManager(context, VERTICAL, false)
                if (isExpressiveThemeEnabled) {
                    it.addItemDecoration(MarginItemDecoration)
                }
            }
    }

    private fun createAdapter(isExpressiveThemeEnabled: Boolean) {
        entriesAdapter =
            NewEntriesAdapter(
                context = requireContext(),
                clickEntryListener = onClickEntryListener,
                selectEntryListener = onSelectEntryListener,
                clickMedicalEntryListener = onClickMedicalEntryListener,
                useExpressiveStyle = isExpressiveThemeEnabled,
            )
    }

    private fun observeDeletionUpdates() {
        deletionViewModel.appEntriesReloadNeeded.observe(viewLifecycleOwner) { isReloadNeeded ->
            if (isReloadNeeded) {
                entriesViewModel.switchToViewMode()
                refresh()
                deletionViewModel.resetAppEntriesReloadNeeded()
            }
        }

        deletionViewModel.entriesReloadNeeded.observe(viewLifecycleOwner) { isReloadNeeded ->
            if (isReloadNeeded) {
                entriesViewModel.switchToViewMode()
                refresh()
                deletionViewModel.resetEntriesReloadNeeded()
            }
        }
    }

    private fun observeAppInfoUpdates(view: View) {
        val header = view.findViewById<AppHeaderView>(R.id.app_header)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                entriesViewModel.entriesFragmentState
                    .filterIsInstance<EntriesFragmentState.WithData>()
                    .map { it.appInfo }
                    .filterNotNull()
                    .distinctUntilChanged()
                    .collectLatest {
                        header.setAppInfo(it)
                        header.visibility = View.VISIBLE
                    }
            }
        }
    }

    private fun observeTimeUpdates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                entriesViewModel.entriesFragmentState
                    .filterIsInstance<EntriesFragmentState.WithData>()
                    .map { it.timeFrame }
                    .filterNotNull()
                    .distinctUntilChanged()
                    .collectLatest { date ->
                        dateNavigationView?.setDate(date.currentSelectedDate)
                        dateNavigationView?.setPeriod(date.period)
                    }
            }
        }
    }

    private fun observeAggregationUpdates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                entriesViewModel.entriesFragmentState
                    .filterIsInstance<EntriesFragmentState.WithData>()
                    .map { it.aggregation }
                    .distinctUntilChanged()
                    .collectLatest { aggregation ->
                        if (entriesViewModel.isInViewMode()) {
                            entriesAdapter.setAggregationCard(aggregation)
                        }
                    }
            }
        }
    }

    private fun observeFragmentStateUpdates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                entriesViewModel.entriesFragmentState
                    .map { it::class }
                    .distinctUntilChanged()
                    .collectLatest { updateScreenState() }
            }
        }
    }

    private fun observeSelectionUpdates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var previousWasInViewMode: Boolean? = null
                entriesViewModel.entriesFragmentState
                    .filterIsInstance<EntriesFragmentState.WithData>()
                    .distinctUntilChanged { old, new -> old.selectionState == new.selectionState }
                    .collectLatest { state ->
                        val selectionState = state.selectionState
                        val currentIsInViewMode = selectionState == null

                        entriesAdapter.setSelectionState(selectionState)

                        if (previousWasInViewMode != currentIsInViewMode) {
                            previousWasInViewMode = currentIsInViewMode
                            switchViewMode(state.aggregation)
                        }

                        updateMenu(
                            isInViewMode = entriesViewModel.isInViewMode(),
                            hasSelectedItems = entriesViewModel.hasSelectedItems(),
                            hasData =
                                entriesViewModel.isInDeletionMode() ||
                                    entriesAdapter.pagedItemCount > 0,
                        )

                        if (selectionState != null) {
                            selectAllHeaderView?.setChecked(selectionState.areAllSelected())
                        }
                    }
            }
        }
    }

    private fun observeEntriesUpdates() {
        viewLifecycleOwner.lifecycleScope.launch {
            entriesViewModel.pagingDataFlow.collectLatest { pagingData ->
                entriesAdapter.submitData(pagingData)
            }
        }
    }
}
