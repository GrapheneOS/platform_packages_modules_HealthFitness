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
import android.content.Intent.EXTRA_PACKAGE_NAME
import android.health.connect.HealthConnectManager
import android.health.connect.datatypes.AlcoholConsumptionRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.PlannedExerciseSessionRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.SymptomRecord
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.paging.PagingData
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.appdata.AppDataFragment.Companion.PERMISSION_TYPE_NAME_KEY
import com.android.healthconnect.controller.data.entries.EntriesFragment
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.FormattedEntry.FormattedAggregation
import com.android.healthconnect.controller.data.entries.FormattedEntry.FormattedDataEntry
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel.EntriesFragmentState
import com.android.healthconnect.controller.data.entries.NewEntriesViewModel.TimeFrame
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.entries.paging.SelectionState
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.EXERCISE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HEART_RATE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.PLANNED_EXERCISE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.SLEEP
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.DeletionViewModel
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION_2
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION_3
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.launchNestedFragment
import com.android.healthconnect.controller.tests.utils.withIndex
import com.android.healthconnect.controller.utils.logging.DataEntriesElement
import com.android.healthconnect.controller.utils.logging.EntriesElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthfitness.beta.Flags.FLAG_ENTRIES_PAGINATION
import com.android.healthfitness.beta.Flags.FLAG_SOURCE_INFO_UI
import com.android.settingslib.widget.SettingsThemeHelper
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@HiltAndroidTest
@UninstallModules(HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
@EnableFlags(FLAG_ENTRIES_PAGINATION)
class EntriesFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @BindValue val viewModel: NewEntriesViewModel = mock()
    @BindValue val deletionViewModel: DeletionViewModel = mock()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue val manager: HealthConnectManager = mock()

    private lateinit var context: Context
    private lateinit var navHostController: TestNavHostController

    private val pagingDataFlow = MutableStateFlow<PagingData<FormattedEntry>>(PagingData.empty())
    private val entriesFragmentState =
        MutableStateFlow<EntriesFragmentState>(EntriesFragmentState.Loading)

    @Before
    fun setup() {
        hiltRule.inject()
        context = InstrumentationRegistry.getInstrumentation().context
        navHostController = TestNavHostController(context)

        whenever(viewModel.pagingDataFlow).thenReturn(pagingDataFlow)
        whenever(viewModel.entriesFragmentState).thenReturn(entriesFragmentState)
        whenever(viewModel.hasQueriedData).thenReturn(false)

        whenever(viewModel.isInViewMode()).thenAnswer {
            val state = entriesFragmentState.value
            state !is EntriesFragmentState.WithData || state.selectionState == null
        }
        whenever(viewModel.hasSelectedItems()).thenAnswer {
            val state = entriesFragmentState.value
            state is EntriesFragmentState.WithData &&
                state.selectionState?.hasSelectedItems() == true
        }

        whenever(deletionViewModel.appEntriesReloadNeeded).thenReturn(MutableLiveData(false))
        whenever(deletionViewModel.entriesReloadNeeded).thenReturn(MutableLiveData(false))
        whenever(deletionViewModel.deletionProgress)
            .thenReturn(MutableLiveData(DeletionViewModel.DeletionProgress.NOT_STARTED))
    }

    @After
    fun tearDown() {
        reset(healthConnectLogger)
    }

    @Test
    fun whenError_showsErrorView() {
        setErrorState()

        launchFragment(STEPS.name).use {
            onView(withId(R.id.error_view)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenLoading_showsLoading() {
        setLoadingState()

        launchFragment(STEPS.name).use {
            onView(withId(R.id.loading)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenRefreshingWithData_doesNotShowLoading_showsRecyclerView() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use { scenario ->
            onView(withText("12 steps")).check(matches(isDisplayed()))

            scenario.onActivity { setLoadingState() }
            onIdle()

            onView(withId(R.id.loading)).check(matches(not(isDisplayed())))
            onView(withId(R.id.data_entries_list)).check(matches(isDisplayed()))
            onView(withId(R.id.date_navigation_view)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenMedicalError_showsErrorView() {
        setErrorState()

        launchFragment(MedicalPermissionType.VACCINES.name).use {
            onView(withId(R.id.error_view)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenMedicalLoading_showsLoading() {
        setLoadingState()

        launchFragment(MedicalPermissionType.VACCINES.name).use {
            onView(withId(R.id.loading)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun withSleepData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_SLEEP_LIST))

        launchFragment(SLEEP.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("7 hours")).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withHeartRateData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_HEART_RATE_LIST))

        launchFragment(HEART_RATE.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("128 - 140 bpm")).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withExerciseData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_EXERCISE_SESSION_LIST))

        launchFragment(EXERCISE.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("Biking")).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withPlannedExerciseData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_PLANNED_EXERCISE_LIST))

        launchFragment(PLANNED_EXERCISE.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("Workout")).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withStepsData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("12 steps")).check(matches(isDisplayed()))
            onView(withText("8:06 - 8:06")).check(matches(isDisplayed()))
            onView(withText("15 steps")).check(matches(isDisplayed()))
            verify(healthConnectLogger, times(2))
                .logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withAlcoholConsumptionData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_ALCOHOL_CONSUMPTION_LIST))

        launchFragment(FitnessPermissionType.ALCOHOL_CONSUMPTION.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("Beer")).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withSymptomsData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_SYMPTOMS_LIST))

        launchFragment(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("Mild cough")).check(matches(isDisplayed()))
            onView(withId(R.id.item_data_entry_notes)).check(matches(isDisplayed()))
            onView(withId(R.id.item_data_entry_notes)).check(matches(withText("Test notes")))
            onView(withId(R.id.item_data_entry_divider)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun withSymptomsData_noNotes_hidesNotesView() {
        val symptomListNoNotes =
            listOf(
                FormattedEntry.SymptomEntry(
                    uuid = "test_id_no_notes",
                    header = "8:06 - 8:06",
                    headerA11y = "from 8:06 to 8:06",
                    title = "Mild cough",
                    titleA11y = "Mild cough",
                    dataType = SymptomRecord::class,
                    notes = "",
                )
            )
        setWithDataState(data = PagingData.from(symptomListNoNotes))

        launchFragment(FitnessPermissionType.SYMPTOM_COUGH.name).use {
            onView(withText("8:06 - 8:06")).check(matches(isDisplayed()))
            onView(withText("Mild cough")).check(matches(isDisplayed()))
            onView(withId(R.id.item_data_entry_notes)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun withSymptomsData_noSeverity_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_SYMPTOMS_LIST_NO_SEVERITY))

        launchFragment(FitnessPermissionType.SYMPTOM_COUGH.name).use {
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("Cough")).check(matches(isDisplayed()))
            onView(withId(R.id.item_data_entry_divider)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun showsData_onOrientationChange() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use { scenario ->
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("12 steps")).check(matches(isDisplayed()))
            onView(withText("8:06 - 8:06")).check(matches(isDisplayed()))
            onView(withText("15 steps")).check(matches(isDisplayed()))

            scenario.recreate()
            onIdle()

            onView(withText("7:06 - 7:06")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("12 steps")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("8:06 - 8:06")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("15 steps")).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenAppEntriesReloadNeeded_refreshes() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragmentWithPackage(STEPS.name).use { scenario ->
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("12 steps")).check(matches(isDisplayed()))
            onView(withText("8:06 - 8:06")).check(matches(isDisplayed()))
            onView(withText("15 steps")).check(matches(isDisplayed()))

            whenever(deletionViewModel.appEntriesReloadNeeded).thenReturn(MutableLiveData(true))
            scenario.recreate()
            onIdle()

            verify(viewModel).refresh()
        }
    }

    @Test
    fun whenEntriesReloadNeeded_refreshes() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragmentWithPackage(STEPS.name).use { scenario ->
            onView(withText("7:06 - 7:06")).check(matches(isDisplayed()))
            onView(withText("12 steps")).check(matches(isDisplayed()))
            onView(withText("8:06 - 8:06")).check(matches(isDisplayed()))
            onView(withText("15 steps")).check(matches(isDisplayed()))

            whenever(deletionViewModel.entriesReloadNeeded).thenReturn(MutableLiveData(true))
            scenario.recreate()
            onIdle()

            verify(viewModel).refresh()
        }
    }

    @Test
    fun inDeletion_showsCheckboxes() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withIndex(withId(R.id.item_checkbox_button), 1)).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(EntriesElement.SELECT_ALL_BUTTON)
            verify(healthConnectLogger, times(2))
                .logImpression(EntriesElement.ENTRY_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun inDeletion_checkboxesRemainOnOrientationChange() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withIndex(withId(R.id.item_checkbox_button), 1)).check(matches(isDisplayed()))

            scenario.recreate()
            onIdle()

            onView(withIndex(withId(R.id.item_checkbox_button), 0)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun inDeletion_checkedItemsAddedToSelectionState() {
        setWithDataState(
            aggregation = FORMATTED_STEPS_LIST_WITH_AGGREGATION[0] as FormattedAggregation,
            data = PagingData.from(FORMATTED_STEPS_LIST),
        )

        launchFragment(STEPS.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withText("12 steps")).perform(click())
            onIdle()

            verify(viewModel).toggleEntry("test_id")
            verify(healthConnectLogger).logInteraction(EntriesElement.ENTRY_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun inDeletion_checkedSymptomsAddedToDeleteSet() {
        setWithDataState(data = PagingData.from(FORMATTED_SYMPTOMS_LIST))

        launchFragment(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withText("Mild cough")).perform(click())
            onIdle()

            verify(viewModel).toggleEntry("test_id")
            verify(healthConnectLogger).logInteraction(EntriesElement.ENTRY_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun triggerDeletion_displaysSelectAll() {
        setWithDataState(
            aggregation = FORMATTED_STEPS_LIST_WITH_AGGREGATION[0] as FormattedAggregation,
            data = PagingData.from(FORMATTED_STEPS_LIST),
        )

        launchFragment(STEPS.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withText("Select all")).check(matches(isDisplayed()))
            verify(healthConnectLogger, times(2))
                .logImpression(EntriesElement.ENTRY_BUTTON_WITH_CHECKBOX)
            verify(healthConnectLogger).logImpression(EntriesElement.SELECT_ALL_BUTTON)
        }
    }

    @Test
    fun inDeletion_selectAllChecked_allEntriesChecked() {
        setWithDataState(
            aggregation = FORMATTED_STEPS_LIST_WITH_AGGREGATION[0] as FormattedAggregation,
            data = PagingData.from(FORMATTED_STEPS_LIST),
        )

        launchFragment(STEPS.name).use { scenario ->
            triggerDeletionState(scenario)

            onView(withText("Select all")).perform(click())
            onIdle()

            verify(viewModel).selectAll(true)
            verify(healthConnectLogger).logImpression(EntriesElement.SELECT_ALL_BUTTON)
        }
    }

    @Test
    @EnableFlags(FLAG_SOURCE_INFO_UI)
    fun clickOnSteps_navigatesToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragmentWithPackageAndNavigation(STEPS.name).use {
            onView(withText("12 steps")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    @DisableFlags(FLAG_SOURCE_INFO_UI)
    fun clickOnSteps_flagDisabled_doesNotNavigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragmentWithPackageAndNavigation(STEPS.name).use {
            onView(withText("12 steps")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isNotEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    fun clickOnSleep_navigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_SLEEP_LIST))

        launchFragmentWithPackageAndNavigation(SLEEP.name).use {
            onView(withText("7 hours")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    @EnableFlags(FLAG_SOURCE_INFO_UI)
    fun clickOnSymptom_navigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_SYMPTOMS_LIST))

        launchFragmentWithPackageAndNavigation(FitnessPermissionType.SYMPTOM_COUGH.name).use {
            onView(withText("Mild cough")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    @DisableFlags(FLAG_SOURCE_INFO_UI)
    fun clickOnSymptom_flagDisabled_doesNotNavigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_SYMPTOMS_LIST))

        launchFragmentWithPackageAndNavigation(FitnessPermissionType.SYMPTOM_COUGH.name).use {
            onView(withText("Mild cough")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isNotEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    fun clickOnExercise_navigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_EXERCISE_SESSION_LIST))

        launchFragmentWithPackageAndNavigation(EXERCISE.name).use {
            onView(withText("Biking")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    fun clickOnPlannedExercise_navigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_PLANNED_EXERCISE_LIST))

        launchFragmentWithPackageAndNavigation(PLANNED_EXERCISE.name).use {
            onView(withText("Workout")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    fun clickOnSeries_navigateToEntryDetailsFragment() {
        setWithDataState(data = PagingData.from(FORMATTED_HEART_RATE_LIST))

        launchFragmentWithPackageAndNavigation(HEART_RATE.name).use {
            onView(withText("128 - 140 bpm")).perform(click())

            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.dataEntryDetailsFragment)
        }
    }

    @Test
    fun clickOnMedicalPermission_navigateToPrettyFhir() {
        setWithDataState(data = PagingData.from(FORMATTED_IMMUNIZATION_LIST))

        launchFragmentWithNavigation(MedicalPermissionType.VACCINES.name).use {
            onView(withText("Covid vaccine 2")).perform(click())

            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.prettyFhirFragment)
        }
    }

    @Test
    fun withMedicalData_showsListOfEntries() {
        setWithDataState(data = PagingData.from(FORMATTED_IMMUNIZATION_LIST))

        launchFragment(MedicalPermissionType.VACCINES.name).use {
            onView(withText("Covid vaccine 1")).check(matches(isDisplayed()))
            onView(withText("Covid vaccine 2")).check(matches(isDisplayed()))
            onView(withText("Covid vaccine 3")).check(matches(isDisplayed()))

            onView(withText("02 May 2023 • Health Connect Toolbox")).check(matches(isDisplayed()))
            onView(withText("12 Aug 2022 • Health Connect Toolbox")).check(matches(isDisplayed()))
            onView(withText("25 Sep 2021 • Health Connect Toolbox")).check(matches(isDisplayed()))

            verify(healthConnectLogger, times(3))
                .logImpression(EntriesElement.ENTRY_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun withFitness_showsDateNavigationPreference() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use {
            onView(withId(R.id.date_picker_spinner)).check(matches(isDisplayed()))

            verify(healthConnectLogger, atLeast(1))
                .logImpression(EntriesElement.DATE_VIEW_SPINNER_DAY)
            verify(healthConnectLogger).logImpression(DataEntriesElement.PREVIOUS_DAY_BUTTON)
            verify(healthConnectLogger).logImpression(DataEntriesElement.NEXT_DAY_BUTTON)
        }
    }

    @Test
    fun withMedical_hidesDateNavigationPreference() {
        setWithDataState(data = PagingData.from(FORMATTED_IMMUNIZATION_LIST))

        launchFragment(MedicalPermissionType.VACCINES.name).use {
            onView(withId(R.id.date_picker_spinner)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun inDeletion_hidesDateNavigationPreference() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))

        launchFragment(STEPS.name).use { scenario ->
            onView(withId(R.id.date_picker_spinner)).check(matches(isDisplayed()))

            triggerDeletionState(scenario)

            onView(withId(R.id.date_picker_spinner)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun fitnessData_logsFitnessPageImpression() {
        setWithDataState()

        launchFragment(STEPS.name).use {
            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.TAB_ENTRIES_PAGE)
            verify(healthConnectLogger).logPageImpression()
        }
    }

    @Test
    fun medicalData_logsMedicalPageImpression() {
        setWithDataState()

        launchFragment(MedicalPermissionType.VACCINES.name).use {
            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.TAB_MEDICAL_ENTRIES_PAGE)
            verify(healthConnectLogger).logPageImpression()
        }
    }

    @Test
    fun whenFragmentRecreated_hadQueriedData_doesNotReload() {
        setWithDataState(data = PagingData.from(FORMATTED_STEPS_LIST))
        whenever(viewModel.hasQueriedData).thenReturn(false)

        launchFragment(STEPS.name).use { scenario ->
            verify(viewModel, times(1)).loadLatestRecordDayEntries(any(), any(), anyOrNull(), any())

            whenever(viewModel.hasQueriedData).thenReturn(true)

            scenario.recreate()
            onIdle()

            verify(viewModel, times(1)).loadLatestRecordDayEntries(any(), any(), anyOrNull(), any())
        }
    }

    @Test
    fun whenNoData_recreate_doesNotShowDeletionButton() {
        setWithDataState(data = PagingData.empty())

        launchFragment(STEPS.name).use { scenario ->
            onView(withId(R.id.menu_enter_deletion_state)).check(doesNotExist())

            scenario.recreate()
            onIdle()

            onView(withId(R.id.menu_enter_deletion_state)).check(doesNotExist())
        }
    }

    private fun setWithDataState(
        appInfo: AppMetadata? = null,
        selectionState: SelectionState? = null,
        aggregation: FormattedAggregation? = null,
        currentSelectedDate: Instant = Instant.now(),
        period: DateNavigationPeriod = DateNavigationPeriod.PERIOD_DAY,
        data: PagingData<FormattedEntry>? = null,
    ) {
        entriesFragmentState.value =
            EntriesFragmentState.WithData(
                selectionState = selectionState,
                appInfo = appInfo,
                aggregation = aggregation,
                timeFrame = TimeFrame(currentSelectedDate, period),
            )
        if (data != null) {
            pagingDataFlow.value = data
        }
    }

    private fun setLoadingState() {
        entriesFragmentState.value = EntriesFragmentState.Loading
    }

    private fun setErrorState() {
        entriesFragmentState.value = EntriesFragmentState.Error
    }

    private fun triggerDeletionState(scenario: ActivityScenario<TestActivity>) {
        scenario.onActivity {
            val state = entriesFragmentState.value as EntriesFragmentState.WithData
            setWithDataState(
                appInfo = state.appInfo,
                selectionState = SelectionState.PartialSelection(emptySet()),
                aggregation = state.aggregation,
                currentSelectedDate = state.timeFrame?.currentSelectedDate ?: Instant.now(),
                period = state.timeFrame?.period ?: DateNavigationPeriod.PERIOD_DAY,
            )
        }
        onIdle()
    }

    private fun launchFragmentWithPackage(permissionName: String): ActivityScenario<TestActivity> {
        val scenario =
            launchFragment<EntriesFragment>(
                Bundle().apply {
                    putString(PERMISSION_TYPE_NAME_KEY, permissionName)
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                }
            )
        onIdle()
        return scenario
    }

    private fun launchFragmentWithPackageAndNavigation(
        permissionName: String
    ): ActivityScenario<TestActivity> {
        val scenario =
            launchFragment<EntriesFragment>(
                Bundle().apply {
                    putString(PERMISSION_TYPE_NAME_KEY, permissionName)
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.app_data_nav_graph)
                navHostController.setCurrentDestination(R.id.entriesFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
        onIdle()
        return scenario
    }

    private fun launchFragment(permissionName: String): ActivityScenario<TestActivity> {
        val scenario =
            launchNestedFragment<EntriesFragment>(
                Bundle().apply { putString(PERMISSION_TYPE_NAME_KEY, permissionName) }
            )
        onIdle()
        return scenario
    }

    private fun launchFragmentWithNavigation(
        permissionName: String
    ): ActivityScenario<TestActivity> {
        val scenario =
            launchNestedFragment<EntriesFragment>(
                Bundle().apply { putString(PERMISSION_TYPE_NAME_KEY, permissionName) }
            ) {
                navHostController.setGraph(R.navigation.entries_and_access_nav_graph)
                navHostController.setCurrentDestination(R.id.entriesAndAccessFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
        onIdle()
        return scenario
    }

    private fun isExpressiveTheme(scenario: ActivityScenario<TestActivity>): Boolean {
        var isExpressive = false
        scenario.onActivity { activity ->
            isExpressive = SettingsThemeHelper.isExpressiveTheme(activity)
        }
        return isExpressive
    }
}

private val FORMATTED_STEPS_LIST =
    listOf(
        FormattedDataEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "12 steps",
            titleA11y = "12 steps",
            dataType = StepsRecord::class,
        ),
        FormattedDataEntry(
            uuid = "test_id_2",
            header = "8:06 - 8:06",
            headerA11y = "from 8:06 to 8:06",
            title = "15 steps",
            titleA11y = "15 steps",
            dataType = StepsRecord::class,
        ),
    )

private val FORMATTED_SLEEP_LIST =
    listOf(
        FormattedEntry.SleepSessionEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "7 hours",
            titleA11y = "7 hours",
            dataType = SleepSessionRecord::class,
            notes = "",
        )
    )

private val FORMATTED_HEART_RATE_LIST =
    listOf(
        FormattedEntry.SeriesDataEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "128 - 140 bpm",
            titleA11y = "128 - 140 bpm",
            dataType = HeartRateRecord::class,
        )
    )

private val FORMATTED_PLANNED_EXERCISE_LIST =
    listOf(
        FormattedEntry.PlannedExerciseSessionEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "Workout",
            titleA11y = "Workout",
            dataType = PlannedExerciseSessionRecord::class,
            notes = "",
        )
    )

private val FORMATTED_EXERCISE_SESSION_LIST =
    listOf(
        FormattedEntry.ExerciseSessionEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "Biking",
            titleA11y = "Biking",
            dataType = ExerciseSessionRecord::class,
            notes = "",
        )
    )

private val FORMATTED_SYMPTOMS_LIST =
    listOf(
        FormattedEntry.SymptomEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "Mild cough",
            titleA11y = "Mild cough",
            dataType = SymptomRecord::class,
            notes = "Test notes",
        )
    )

private val FORMATTED_SYMPTOMS_LIST_NO_SEVERITY =
    listOf(
        FormattedEntry.SymptomEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "Cough",
            titleA11y = "Cough",
            dataType = SymptomRecord::class,
            notes = "notes",
        )
    )

private val FORMATTED_IMMUNIZATION_LIST =
    listOf(
        FormattedEntry.FormattedMedicalDataEntry(
            header = "02 May 2023 • Health Connect Toolbox",
            headerA11y = "02 May 2023 • Health Connect Toolbox",
            title = "Covid vaccine 1",
            titleA11y = "important vaccination",
            medicalResourceId = TEST_MEDICAL_RESOURCE_IMMUNIZATION.id,
        ),
        FormattedEntry.FormattedMedicalDataEntry(
            header = "12 Aug 2022 • Health Connect Toolbox",
            headerA11y = "12 Aug 2022 • Health Connect Toolbox",
            title = "Covid vaccine 2",
            titleA11y = "important vaccination",
            medicalResourceId = TEST_MEDICAL_RESOURCE_IMMUNIZATION_2.id,
        ),
        FormattedEntry.FormattedMedicalDataEntry(
            header = "25 Sep 2021 • Health Connect Toolbox",
            headerA11y = "25 Sep 2021 • Health Connect Toolbox",
            title = "Covid vaccine 3",
            titleA11y = "important vaccination",
            medicalResourceId = TEST_MEDICAL_RESOURCE_IMMUNIZATION_3.id,
        ),
    )

private val FORMATTED_ALCOHOL_CONSUMPTION_LIST =
    listOf(
        FormattedEntry.SeriesDataEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "Beer",
            titleA11y = "Beer",
            dataType = AlcoholConsumptionRecord::class,
        )
    )

private val FORMATTED_STEPS_LIST_WITH_AGGREGATION =
    listOf(
        FormattedAggregation(
            aggregation = "27",
            aggregationA11y = "27",
            contributingApps = TEST_APP_NAME,
        ),
        FormattedDataEntry(
            uuid = "test_id",
            header = "7:06 - 7:06",
            headerA11y = "from 7:06 to 7:06",
            title = "12 steps",
            titleA11y = "12 steps",
            dataType = StepsRecord::class,
        ),
        FormattedDataEntry(
            uuid = "test_id_2",
            header = "8:06 - 8:06",
            headerA11y = "from 8:06 to 8:06",
            title = "15 steps",
            titleA11y = "15 steps",
            dataType = StepsRecord::class,
        ),
    )
