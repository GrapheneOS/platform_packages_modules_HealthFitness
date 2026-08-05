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

package com.android.healthconnect.controller.tests.data.entries

import android.content.Context
import android.health.connect.datatypes.MenstruationPeriodRecord
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.MindfulnessSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.paging.AsyncPagingDataDiffer
import androidx.paging.PagingData
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel.EntriesFragmentState
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.entries.paging.SelectionState
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.DeletionType
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.tests.data.entries.api.FakeLoadDataAggregationsUseCase
import com.android.healthconnect.controller.tests.data.entries.api.FakeLoadLatestEntryDateUseCase
import com.android.healthconnect.controller.tests.data.entries.api.FakeLoadPagingEntriesUseCase
import com.android.healthconnect.controller.tests.utils.*
import com.android.healthconnect.controller.units.UnitPreferences
import com.android.healthconnect.controller.utils.TimeSource
import com.android.healthconnect.controller.utils.toInstant
import com.android.healthfitness.beta.Flags.FLAG_ENTRIES_PAGINATION
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@ExperimentalCoroutinesApi
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@EnableFlags(FLAG_ENTRIES_PAGINATION)
class NewEntriesViewModelTest {

    companion object {
        private fun formattedAggregation(aggregation: String) =
            FormattedEntry.FormattedAggregation(
                aggregation = aggregation,
                aggregationA11y = aggregation,
                contributingApps = "Test App",
            )

        private val FORMATTED_STEPS =
            FormattedEntry.FormattedDataEntry(
                uuid = "test_id",
                header = "7:06 - 7:06",
                headerA11y = "from 7:06 to 7:06",
                title = "12 steps",
                titleA11y = "12 steps",
                dataType = StepsRecord::class,
            )
        private val FORMATTED_STEPS_2 =
            FormattedEntry.FormattedDataEntry(
                uuid = "test_id_2",
                header = "8:06 - 8:06",
                headerA11y = "from 8:06 to 8:06",
                title = "15 steps",
                titleA11y = "15 steps",
                dataType = StepsRecord::class,
            )
        private val FORMATTED_MENSTRUATION_PERIOD =
            FormattedEntry.FormattedDataEntry(
                uuid = "test_id",
                header = "8:06 - 8:06",
                headerA11y = "from 8:06 to 8:06",
                title = "15 steps",
                titleA11y = "15 steps",
                dataType = MenstruationPeriodRecord::class,
            )
        private val FORMATTED_IMMUNIZATION =
            FormattedEntry.FormattedMedicalDataEntry(
                header = "Health Connect Toolbox",
                headerA11y = "Health Connect Toolbox",
                title = "Covid vaccine",
                titleA11y = "Covid vaccine",
                medicalResourceId = TEST_MEDICAL_RESOURCE_IMMUNIZATION.id,
            )

        private val FORMATTED_MINDFULNESS =
            FormattedEntry.FormattedDataEntry(
                uuid = "test_id",
                header = "8:06 - 10:09",
                headerA11y = "from 8:06 to 10:09",
                title = "2 h 3 m",
                titleA11y = "2 hours 3 minutes",
                dataType = MindfulnessSessionRecord::class,
            )
    }

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    private val fakeLoadDataAggregationsUseCase = FakeLoadDataAggregationsUseCase()
    private val fakeLoadLatestEntryDateUseCase = FakeLoadLatestEntryDateUseCase()
    private val fakeLoadPagingEntriesUseCase = FakeLoadPagingEntriesUseCase()
    private val loadEntriesHelper: LoadEntriesHelper = mock()

    @get:Rule
    val fakeUseCaseRule =
        FakeUseCaseRule(
            fakeLoadDataAggregationsUseCase,
            fakeLoadLatestEntryDateUseCase,
            fakeLoadPagingEntriesUseCase,
        )

    @BindValue lateinit var appInfoReader: AppInfoReader
    @Inject lateinit var unitPreferences: UnitPreferences
    private val timeSource: TimeSource = TestTimeSource

    private lateinit var viewModel: NewEntriesViewModel
    private lateinit var context: Context

    @Before
    fun setup() =
        kotlinx.coroutines.runBlocking {
            appInfoReader = createFakeAppInfoReader()
            hiltRule.inject()

            context = InstrumentationRegistry.getInstrumentation().context
            viewModel =
                NewEntriesViewModel(
                    appInfoReader,
                    fakeLoadDataAggregationsUseCase,
                    fakeLoadLatestEntryDateUseCase,
                    fakeLoadPagingEntriesUseCase,
                    loadEntriesHelper,
                    unitPreferences,
                )
        }

    @Test
    fun loadEntries_hasStepsData_emitsAggregationAndPagingFlow() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        fakeLoadDataAggregationsUseCase.updateAggregation(formattedAggregation("12 steps"))
        fakeLoadPagingEntriesUseCase.updateData(PagingData.from(listOf(FORMATTED_STEPS)))

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        val extracted = viewModel.pagingDataFlow.collectAndExtract(this)
        assertThat(extracted).containsExactly(FORMATTED_STEPS)

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.appInfo).isNull()
        assertThat(withData.aggregation).isEqualTo(formattedAggregation("12 steps"))
        assertThat(withData.timeFrame?.currentSelectedDate).isEqualTo(selectedDate)
        assertThat(withData.timeFrame?.period).isEqualTo(period)
    }

    @Test
    fun loadEntries_hasMultipleSteps_emitsAggregationAndPagingFlow() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        fakeLoadDataAggregationsUseCase.updateAggregation(formattedAggregation("27 steps"))
        fakeLoadPagingEntriesUseCase.updateData(
            PagingData.from(listOf(FORMATTED_STEPS, FORMATTED_STEPS_2))
        )

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.aggregation).isEqualTo(formattedAggregation("27 steps"))

        val extracted = viewModel.pagingDataFlow.collectAndExtract(this)
        assertThat(extracted).containsExactly(FORMATTED_STEPS, FORMATTED_STEPS_2).inOrder()
    }

    @Test
    fun loadEntries_nonAggregationType_emitsNullAggregationAndPagingFlow() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        fakeLoadPagingEntriesUseCase.updateData(
            PagingData.from(listOf(FORMATTED_MENSTRUATION_PERIOD))
        )

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.MENSTRUATION,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.aggregation).isNull()

        val extracted = viewModel.pagingDataFlow.collectAndExtract(this)
        assertThat(extracted).containsExactly(FORMATTED_MENSTRUATION_PERIOD)
    }

    @Test
    fun loadEntries_hasImmunizationData_emitsNullAggregationAndPagingFlow() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        fakeLoadPagingEntriesUseCase.updateData(PagingData.from(listOf(FORMATTED_IMMUNIZATION)))

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = MedicalPermissionType.VACCINES,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.aggregation).isNull()

        val extracted = viewModel.pagingDataFlow.collectAndExtract(this)
        assertThat(extracted).containsExactly(FORMATTED_IMMUNIZATION)
    }

    @Test
    fun loadEntries_hasMindfulnessData_emitsAggregationAndPagingFlow() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        fakeLoadDataAggregationsUseCase.updateAggregation(formattedAggregation("2h 3m"))
        fakeLoadPagingEntriesUseCase.updateData(PagingData.from(listOf(FORMATTED_MINDFULNESS)))

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.MINDFULNESS,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.aggregation).isEqualTo(formattedAggregation("2h 3m"))

        val extracted = viewModel.pagingDataFlow.collectAndExtract(this)
        assertThat(extracted).containsExactly(FORMATTED_MINDFULNESS)
    }

    @Test
    fun loadLatestRecordDayEntries_doesNotUpdateForMedicalData() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val now = timeSource.currentTimeMillis().toInstant()
        val latestDate = now.minusSeconds(1000)

        fakeLoadLatestEntryDateUseCase.updateInstant(latestDate)

        viewModel.loadLatestRecordDayEntries(
            selectedDate = now,
            permissionType = MedicalPermissionType.VACCINES,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value as EntriesFragmentState.WithData
        assertThat(state.timeFrame?.currentSelectedDate).isEqualTo(now)
        assertThat(fakeLoadLatestEntryDateUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun loadLatestRecordDayEntries_updatesForFitnessType() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        val now = timeSource.currentTimeMillis().toInstant()
        val latestDate = now.minusSeconds(1000)

        fakeLoadLatestEntryDateUseCase.updateInstant(latestDate)

        viewModel.loadLatestRecordDayEntries(
            selectedDate = now,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value as EntriesFragmentState.WithData
        assertThat(state.timeFrame?.currentSelectedDate).isEqualTo(latestDate)
        assertThat(fakeLoadLatestEntryDateUseCase.numberOfInvocations).isEqualTo(1)
    }

    @Test
    fun loadLatestRecordDayEntries_fails_returnsInput() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }
        fakeLoadLatestEntryDateUseCase.setForceFail(true)
        val now = timeSource.currentTimeMillis().toInstant()

        viewModel.loadLatestRecordDayEntries(
            selectedDate = now,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value as EntriesFragmentState.WithData
        assertThat(state.timeFrame?.currentSelectedDate).isEqualTo(now)
    }

    @Test
    fun selectionState_toggleAndSelectAll_updatesStateCorrectly() = runTest {
        assertThat(viewModel.getSelectionState()).isNull()
        assertThat(viewModel.isInViewMode()).isTrue()
        assertThat(viewModel.isInDeletionMode()).isFalse()

        viewModel.switchToDeletionMode()
        assertThat(viewModel.isInDeletionMode()).isTrue()
        assertThat(viewModel.isInViewMode()).isFalse()

        val initialSelection = viewModel.getSelectionState() as SelectionState.PartialSelection
        assertThat(initialSelection.selectedItems).isEmpty()

        viewModel.toggleEntry("id_1")
        val selection1 = viewModel.getSelectionState() as SelectionState.PartialSelection
        assertThat(selection1.selectedItems).containsExactly("id_1")

        viewModel.toggleEntry("id_2")
        val selection2 = viewModel.getSelectionState() as SelectionState.PartialSelection
        assertThat(selection2.selectedItems).containsExactly("id_1", "id_2")

        viewModel.toggleEntry("id_1")
        val selection3 = viewModel.getSelectionState() as SelectionState.PartialSelection
        assertThat(selection3.selectedItems).containsExactly("id_2")

        viewModel.selectAll(true)
        val selectionAll = viewModel.getSelectionState() as SelectionState.AllSelected
        assertThat(selectionAll.deselectedItems).isEmpty()
        assertThat(selectionAll.areAllSelected()).isTrue()
        assertThat(viewModel.hasSelectedItems()).isTrue()

        viewModel.toggleEntry("id_2")
        val selectionDeselectOne = viewModel.getSelectionState() as SelectionState.AllSelected
        assertThat(selectionDeselectOne.deselectedItems).containsExactly("id_2")

        viewModel.toggleEntry("id_2")
        val selectionReselect = viewModel.getSelectionState() as SelectionState.AllSelected
        assertThat(selectionReselect.deselectedItems).isEmpty()

        viewModel.selectAll(false)
        val selectionNone = viewModel.getSelectionState() as SelectionState.PartialSelection
        assertThat(selectionNone.selectedItems).isEmpty()

        viewModel.switchToViewMode()
        assertThat(viewModel.getSelectionState()).isNull()
        assertThat(viewModel.isInViewMode()).isTrue()
    }

    @Test
    fun loadAppInfo_updatesAppInfoState() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        viewModel.loadAppInfo(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value as EntriesFragmentState.WithData
        assertThat(state.appInfo?.packageName).isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(state.appInfo?.appName).isEqualTo(TEST_APP_NAME)
    }

    @Test
    fun refresh_reloadsEntries() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value as EntriesFragmentState.WithData
        assertThat(state.timeFrame?.currentSelectedDate).isEqualTo(selectedDate)
        assertThat(state.timeFrame?.period).isEqualTo(period)
    }

    @Test
    fun getDeletionType_notInDeleteState_throwsException() = runTest {
        val exception =
            try {
                viewModel.getDeletionType()
                null
            } catch (e: IllegalStateException) {
                e
            }
        assertThat(exception).isNotNull()
        assertThat(exception?.message).isEqualTo("Not in delete state")
    }

    @Test
    fun getDeletionType_partialSelection_returnsSelectedEntriesInDeletion() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = DateNavigationPeriod.PERIOD_DAY,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        viewModel.switchToDeletionMode()

        viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS, FORMATTED_STEPS_2))
        viewModel.markEndOfPaginationReached()
        viewModel.toggleEntry("test_id")

        val deletionType = viewModel.getDeletionType() as DeletionType.DeleteEntries
        assertThat(deletionType.idsToDataTypes).containsExactly("test_id", StepsRecord::class)
        assertThat(deletionType.totalEntries).isEqualTo(2)
        assertThat(deletionType.period).isEqualTo(DateNavigationPeriod.PERIOD_DAY)
        assertThat(deletionType.startTime).isEqualTo(selectedDate)
        assertThat(deletionType.packageName).isNull()
    }

    @Test
    fun getDeletionType_allLoadedNoneSelected_returnsNoneInDeletion() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = DateNavigationPeriod.PERIOD_DAY,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        viewModel.switchToDeletionMode()
        viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS, FORMATTED_STEPS_2))
        viewModel.markEndOfPaginationReached()
        // Don't toggle to not add anything to selection state

        val deletionType = viewModel.getDeletionType() as DeletionType.DeleteEntries
        assertThat(deletionType.idsToDataTypes).isEmpty()
        assertThat(deletionType.totalEntries).isEqualTo(2)
        assertThat(deletionType.period).isEqualTo(DateNavigationPeriod.PERIOD_DAY)
        assertThat(deletionType.startTime).isEqualTo(selectedDate)
        assertThat(deletionType.packageName).isNull()
    }

    @Test
    fun getDeletionType_allSelectedNoDeselectedItems_endOfPagination_returnsAllInDeletion() =
        runTest {
            backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

            val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
            viewModel.loadEntries(
                packageName = null,
                selectedDate = selectedDate,
                period = DateNavigationPeriod.PERIOD_DAY,
                permissionType = FitnessPermissionType.STEPS,
            )
            advanceUntilIdle()

            viewModel.switchToDeletionMode()
            viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS, FORMATTED_STEPS_2))
            viewModel.markEndOfPaginationReached()
            viewModel.selectAll(true)

            val deletionType = viewModel.getDeletionType() as DeletionType.DeleteEntries
            assertThat(deletionType.idsToDataTypes)
                .containsExactly("test_id", StepsRecord::class, "test_id_2", StepsRecord::class)
            assertThat(deletionType.totalEntries).isEqualTo(2)
            assertThat(deletionType.period).isEqualTo(DateNavigationPeriod.PERIOD_DAY)
            assertThat(deletionType.startTime).isEqualTo(selectedDate)
            assertThat(deletionType.packageName).isNull()
        }

    @Test
    fun getDeletionType_allSelectedNoDeselectedItems_paginationNotEnded_totalIsLoadedEntries() =
        runTest {
            backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

            val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
            viewModel.loadEntries(
                packageName = null,
                selectedDate = selectedDate,
                period = DateNavigationPeriod.PERIOD_DAY,
                permissionType = FitnessPermissionType.STEPS,
            )
            advanceUntilIdle()

            viewModel.switchToDeletionMode()
            viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS))
            // We explicitly don't call markEndOfPaginationReached as there are records
            // in the next pages
            viewModel.selectAll(true)

            val deletionType = viewModel.getDeletionType() as DeletionType.DeleteEntries
            assertThat(deletionType.idsToDataTypes).containsExactly("test_id", StepsRecord::class)
            assertThat(deletionType.totalEntries).isEqualTo(1)
        }

    @Test
    fun getDeletionType_allSelectedWithDeselectedItems_loadsRestOfEntries() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = DateNavigationPeriod.PERIOD_DAY,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        viewModel.switchToDeletionMode()
        viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS))
        viewModel.selectAll(true)
        // We explicitly don't call markEndOfPaginationReached as there are records
        // in the next pages
        viewModel.toggleEntry("test_id")

        val mockRecord1: StepsRecord = mock()
        val mockMetadata1: Metadata = mock()
        whenever(mockMetadata1.id).thenReturn("test_id")
        whenever(mockRecord1.metadata).thenReturn(mockMetadata1)

        val mockRecord2: StepsRecord = mock()
        val mockMetadata2: Metadata = mock()
        whenever(mockMetadata2.id).thenReturn("id_2")
        whenever(mockRecord2.metadata).thenReturn(mockMetadata2)

        val mockRecord3: StepsRecord = mock()
        val mockMetadata3: Metadata = mock()
        whenever(mockMetadata3.id).thenReturn("id_3")
        whenever(mockRecord3.metadata).thenReturn(mockMetadata3)

        whenever(loadEntriesHelper.readRecords(any()))
            .thenReturn(listOf(mockRecord1, mockRecord2, mockRecord3))

        val deletionType = viewModel.getDeletionType() as DeletionType.DeleteEntries

        // Even though these records were not selected and not part of the cache,
        // the method ensures to load in the implicitly selected items
        assertThat(deletionType.idsToDataTypes)
            .containsExactly("id_2", StepsRecord::class, "id_3", StepsRecord::class)
        assertThat(deletionType.totalEntries).isEqualTo(3)
        assertThat(deletionType.period).isEqualTo(DateNavigationPeriod.PERIOD_DAY)
        assertThat(deletionType.startTime).isEqualTo(selectedDate)
    }

    @Test
    fun loadEntries_pagingDataFlowFailure_emitsErrorState() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        fakeLoadPagingEntriesUseCase.setForceFail(true)

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.STEPS,
        )

        viewModel.pagingDataFlow.collectAndExtract(this)

        assertThat(fakeLoadPagingEntriesUseCase.numberOfInvocations).isEqualTo(1)
        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.Error::class.java)
    }

    @Test
    fun loadEntries_aggregationFailure_emitsNullAggregation() = runTest {
        backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

        fakeLoadDataAggregationsUseCase.setForceFail(true)

        val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
        val period = DateNavigationPeriod.PERIOD_WEEK

        viewModel.loadEntries(
            packageName = null,
            selectedDate = selectedDate,
            period = period,
            permissionType = FitnessPermissionType.STEPS,
        )
        advanceUntilIdle()

        val state = viewModel.entriesFragmentState.value
        assertThat(state).isInstanceOf(EntriesFragmentState.WithData::class.java)
        val withData = state as EntriesFragmentState.WithData
        assertThat(withData.aggregation).isNull()
    }

    @Test
    fun getDeletionType_allSelectedWithDeselectedItems_loadAllEntriesFails_throwsException() =
        runTest {
            backgroundScope.launch { viewModel.entriesFragmentState.collect {} }

            val selectedDate = Instant.ofEpochMilli(timeSource.currentTimeMillis())
            viewModel.loadEntries(
                packageName = null,
                selectedDate = selectedDate,
                period = DateNavigationPeriod.PERIOD_DAY,
                permissionType = FitnessPermissionType.STEPS,
            )
            advanceUntilIdle()

            viewModel.switchToDeletionMode()
            viewModel.updateLoadedEntries(listOf(FORMATTED_STEPS, FORMATTED_STEPS_2))

            viewModel.selectAll(true)
            viewModel.toggleEntry("test_id")

            whenever(loadEntriesHelper.readRecords(any()))
                .thenThrow(RuntimeException("DB read failed"))

            val exception =
                try {
                    viewModel.getDeletionType()
                    null
                } catch (e: RuntimeException) {
                    e
                }
            assertThat(exception).isNotNull()
            assertThat(exception?.message).isEqualTo("DB read failed")
        }

    private suspend fun <T : Any> Flow<PagingData<T>>.collectAndExtract(
        coroutineScope: CoroutineScope
    ): List<T> {
        val differ =
            AsyncPagingDataDiffer(
                diffCallback =
                    object : DiffUtil.ItemCallback<T>() {
                        override fun areItemsTheSame(oldItem: T, newItem: T): Boolean =
                            oldItem == newItem

                        override fun areContentsTheSame(oldItem: T, newItem: T): Boolean =
                            oldItem == newItem
                    },
                updateCallback =
                    object : ListUpdateCallback {
                        override fun onInserted(position: Int, count: Int) {}

                        override fun onRemoved(position: Int, count: Int) {}

                        override fun onMoved(fromPosition: Int, toPosition: Int) {}

                        override fun onChanged(position: Int, count: Int, payload: Any?) {}
                    },
                mainDispatcher = Dispatchers.Main,
            )

        val job = coroutineScope.launch {
            this@collectAndExtract.collectLatest { pagingData -> differ.submitData(pagingData) }
        }

        delay(100)
        val list = differ.snapshot().items.toList()
        job.cancel()
        return list
    }
}
