/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * ```
 *      http://www.apache.org/licenses/LICENSE-2.0
 * ```
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.tests.data.alldata

import android.content.Context
import android.health.connect.HealthConnectManager
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissionCategory
import android.health.connect.MedicalResourceTypeInfo
import android.health.connect.ReadRecordsResponse
import android.health.connect.RecordTypeInfoResponse
import android.health.connect.datatypes.MedicalDataSource
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SymptomRecord
import android.os.Bundle
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.preference.PreferenceCategory
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.alldata.AllDataFragment
import com.android.healthconnect.controller.data.alldata.AllDataFragment.Companion.IS_BROWSE_MEDICAL_DATA_SCREEN
import com.android.healthconnect.controller.data.alldata.AllDataViewModel
import com.android.healthconnect.controller.data.alldata.api.GetFitnessPermissionTypesWithDataUseCase
import com.android.healthconnect.controller.data.alldata.api.GetMedicalPermissionTypesWithDataUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.BASAL_BODY_TEMPERATURE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HEART_RATE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HYDRATION
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.MENSTRUATION
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType.ALLERGIES_INTOLERANCES
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType.VACCINES
import com.android.healthconnect.controller.permissions.data.toMedicalResourceType
import com.android.healthconnect.controller.selectabledeletion.DeletionDataViewModel.DeletionScreenState.DELETE
import com.android.healthconnect.controller.selectabledeletion.DeletionPermissionTypesPreference
import com.android.healthconnect.controller.selectabledeletion.SelectAllCheckboxPreference
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.fromFitnessPermissionType
import com.android.healthconnect.controller.shared.HealthPermissionToDatatypeMapper
import com.android.healthconnect.controller.shared.children
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.devices.api.FakeGetCurrentDeviceIdUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_DATA_SOURCE
import com.android.healthconnect.controller.tests.utils.UseCaseIdlingResourceRule
import com.android.healthconnect.controller.tests.utils.checkTextIsDisplayed
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthconnect.controller.tests.utils.getDataOrigin
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.scrollToText
import com.android.healthconnect.controller.tests.utils.scrollToTextAndClick
import com.android.healthconnect.controller.tests.utils.scrollToTopOfPreferenceScreen
import com.android.healthconnect.controller.utils.logging.AllDataElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@UninstallModules(HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
class AllDataFragmentIntegrationTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    @get:Rule val idlingResourceRule = UseCaseIdlingResourceRule()

    @BindValue val manager: HealthConnectManager = mock()
    private val fakeGetCurrentDeviceIdUseCase =
        fakeUseCaseRule.watch(FakeGetCurrentDeviceIdUseCase())

    private val getFitnessPermissionTypesWithDataUseCase =
        GetFitnessPermissionTypesWithDataUseCase(
            manager,
            fakeGetCurrentDeviceIdUseCase,
            Dispatchers.Main,
        )
    private val getMedicalPermissionTypesWithDataUseCase =
        GetMedicalPermissionTypesWithDataUseCase(manager, Dispatchers.Main)

    @BindValue
    val allDataViewModel: AllDataViewModel =
        AllDataViewModel(
            getFitnessPermissionTypesWithDataUseCase,
            getMedicalPermissionTypesWithDataUseCase,
        )
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context
    private lateinit var targetContext: Context

    @Before
    fun setup() {
        hiltRule.inject()
        context = InstrumentationRegistry.getInstrumentation().context
        targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        navHostController = TestNavHostController(context)

        manager.stub {
            on { readRecords<Record>(any(), any(), any()) } doReturnResult
                Result.success(ReadRecordsResponse<Record>(emptyList(), -1))
            on { currentDeviceId } doReturn "test_device_id"
        }
        fakeGetCurrentDeviceIdUseCase.updateDeviceId("test_device_id")

        mockData(listOf())
        mockData(listOf(), setOf())
    }

    @After
    fun tearDown() {
        reset(healthConnectLogger)
        // Wait for all threads to complete so the test activity is not called back after teardown
        onIdle()
    }

    @Test
    fun whenCombinedData_populatedFitnessDataTypesDisplayed_impressionsLogged() {
        mockData(listOf(STEPS, HEART_RATE, BASAL_BODY_TEMPERATURE))

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(targetContext.getString(STEPS.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(HEART_RATE.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(BASAL_BODY_TEMPERATURE.upperCaseLabel()))
            onView(withText(targetContext.getString(R.string.no_data))).check(doesNotExist())
            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.COMBINED_ALL_DATA_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, atLeast(3))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
        }
    }

    @Test
    fun populatedCombinedDataTypesDisplayed_impressionsLogged() {
        mockData(listOf(STEPS, HEART_RATE, HYDRATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(targetContext.getString(STEPS.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(HEART_RATE.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(HYDRATION.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(R.string.browse_health_records_intro))
            checkTextIsDisplayed(targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(VACCINES.upperCaseLabel()))
            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.COMBINED_ALL_DATA_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, atLeast(5))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
            verify(healthConnectLogger).logImpression(AllDataElement.MEDICAL_RECORDS_HEADER)
            verify(healthConnectLogger).logImpression(AllDataElement.MEDICAL_RECORDS_HEADER_LINK)
        }
    }

    @Test
    fun populatedCombinedDataTypesDisplayed_onlyMedicalAvailable_impressionsLogged() {
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(targetContext.getString(R.string.medical_permissions))
            checkTextIsDisplayed(targetContext.getString(R.string.browse_health_records_intro))
            checkTextIsDisplayed(targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel()))
            checkTextIsDisplayed(targetContext.getString(VACCINES.upperCaseLabel()))

            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.COMBINED_ALL_DATA_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, atLeast(2))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
            verify(healthConnectLogger).logImpression(AllDataElement.MEDICAL_RECORDS_HEADER)
            verify(healthConnectLogger).logImpression(AllDataElement.MEDICAL_RECORDS_HEADER_LINK)
        }
    }

    @Test
    fun whenNoData_noDataMessageDisplayed() {
        mockData(emptyList())

        launchFragment<AllDataFragment>().use {
            onIdle()
            onView(withText(targetContext.getString(R.string.no_data)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.all_data_no_data_footer)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.browse_health_records_intro)))
                .check(doesNotExist())
        }
    }

    @Test
    fun whenFitnessDataTypesDisplayed_topIntroNotShown() {
        mockData(listOf(STEPS, HEART_RATE, BASAL_BODY_TEMPERATURE))

        launchFragment<AllDataFragment>().use {
            onView(withText(targetContext.getString(R.string.browse_health_records_intro)))
                .check(doesNotExist())
        }
    }

    @Test
    fun whenCombinedData_andOnlyMedicalDataTypesDisplayed_topIntroShown() {
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(targetContext.getString(R.string.medical_permissions))
            checkTextIsDisplayed(
                targetContext.getString(R.string.medical_request_about_health_records)
            )
        }
    }

    @Test
    fun whenFitnessShown_navigatesToAllEntries() {
        mockData(listOf(STEPS))

        launchFragment<AllDataFragment> {
                navHostController.setGraph(R.navigation.data_nav_graph_new_ia)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                val label = targetContext.getString(STEPS.upperCaseLabel())
                checkTextIsDisplayed(label)
                scrollToTextAndClick(label)
                verify(healthConnectLogger)
                    .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.entriesAndAccessFragment)
            }
    }

    @Test
    fun whenCombinedData_onlyMedicalShown_navigatesToMedicalAllEntries() {
        mockData(listOf(VACCINES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment> {
                navHostController.setGraph(R.navigation.data_nav_graph_new_ia)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                val label = targetContext.getString(VACCINES.upperCaseLabel())
                checkTextIsDisplayed(label)
                scrollToTextAndClick(label)
                verify(healthConnectLogger)
                    .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.entriesAndAccessFragment)
            }
    }

    @Test
    fun whenSymptomsShown_navigatesToAllSymptoms() {
        val recordTypeInfoMap: Map<Class<out Record>, RecordTypeInfoResponse> =
            mapOf(
                SymptomRecord::class.java to
                    RecordTypeInfoResponse(
                        setOf(HealthPermissionCategory.SYMPTOM_SNORE), // Placeholder
                        HealthDataCategory.SYMPTOMS,
                        listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                    )
            )
        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }

        launchFragment<AllDataFragment> {
                navHostController.setGraph(R.navigation.data_nav_graph_new_ia)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                val label = targetContext.getString(R.string.all_symptoms_uppercase_label)
                checkTextIsDisplayed(label)
                scrollToTextAndClick(label)
                verify(healthConnectLogger)
                    .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.entriesAndAccessFragment)
                val args = navHostController.backStack.last().arguments
                assertThat(args?.getString("permission_type_name_key"))
                    .isEqualTo(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN.name)
            }
    }

    @Test
    fun triggerDeletionState_showsCheckboxes() {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val menstruationLabel = targetContext.getString(MENSTRUATION.upperCaseLabel())
            assertCheckboxNotShown(distanceLabel)
            assertCheckboxNotShown(menstruationLabel)

            // trigger deletion state
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(menstruationLabel)
            verify(healthConnectLogger).logImpression(AllDataElement.SELECT_ALL_BUTTON)
            verify(healthConnectLogger, atLeast(2))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun triggerDeletionState_combinedData_onlyMedicalShown_showsCheckboxes() {
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))
        launchFragment<AllDataFragment>().use { scenario ->
            val allergiesLabel = targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
            val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
            assertCheckboxNotShown(allergiesLabel)
            assertCheckboxNotShown(vaccinesLabel)

            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            assertCheckboxShown(allergiesLabel)
            assertCheckboxShown(vaccinesLabel)
            verify(healthConnectLogger).logImpression(AllDataElement.SELECT_ALL_BUTTON)
            verify(healthConnectLogger, atLeast(2))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun triggerDeletionState_combinedData_showsCheckboxes() {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))
        launchFragment<AllDataFragment>().use { scenario ->
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val menstruationLabel = targetContext.getString(MENSTRUATION.upperCaseLabel())
            val allergiesLabel = targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
            val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
            assertCheckboxNotShown(distanceLabel)
            assertCheckboxNotShown(menstruationLabel)
            assertCheckboxNotShown(allergiesLabel)
            assertCheckboxNotShown(vaccinesLabel)

            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(menstruationLabel)
            assertCheckboxShown(allergiesLabel)
            assertCheckboxShown(vaccinesLabel)
            verify(healthConnectLogger).logImpression(AllDataElement.SELECT_ALL_BUTTON)
            verify(healthConnectLogger, atLeast(4))
                .logImpression(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
        }
    }

    @Test
    fun inDeletionState_checkedItemsAddedToDeleteSet() {
        mockData(listOf(DISTANCE, HEART_RATE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            scrollToTextAndClick(distanceLabel)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(setOf(DISTANCE))
            verify(healthConnectLogger)
                .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
            scrollToTextAndClick(distanceLabel)
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
        }
    }

    @Test
    fun inDeletionState_combinedData_onlyMedicalShown_checkedItemsAddedToDeleteSet() = runTest {
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            val allergiesLabel = targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
            val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
            scrollToTextAndClick(allergiesLabel)
            scrollToTextAndClick(vaccinesLabel)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(setOf(ALLERGIES_INTOLERANCES, VACCINES))
            verify(healthConnectLogger, atLeast(2))
                .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
            scrollToTextAndClick(allergiesLabel)
            scrollToTextAndClick(vaccinesLabel)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
        }
    }

    @Test
    fun inDeletionState_combinedData_checkedItemsAddedToDeleteSet() {
        mockData(listOf(DISTANCE, HEART_RATE))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
            scrollToTextAndClick(distanceLabel)
            scrollToTextAndClick(vaccinesLabel)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(setOf(DISTANCE, VACCINES))
            verify(healthConnectLogger, atLeast(2))
                .logInteraction(AllDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
            scrollToTextAndClick(distanceLabel)
            scrollToTextAndClick(vaccinesLabel)
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
        }
    }

    @Test
    fun inDeletionState_clickAllSymptoms_togglesRepresentativeTypeInSet() = runTest {
        val recordTypeInfoMap: Map<Class<out Record>, RecordTypeInfoResponse> =
            mapOf(
                SymptomRecord::class.java to
                    RecordTypeInfoResponse(
                        setOf(HealthPermissionCategory.SYMPTOM_SNORE), // Placeholder
                        HealthDataCategory.SYMPTOMS,
                        listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                    )
            )
        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.fragments.first { it is AllDataFragment }
                        as AllDataFragment
                fragment.triggerDeletionState(DELETE)
            }
            onIdle()

            val label = targetContext.getString(R.string.all_symptoms_uppercase_label)
            // Select "All symptoms"
            scrollToTextAndClick(label)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .contains(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN)

            // Deselect "All symptoms"
            scrollToTextAndClick(label)
            onIdle()
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .doesNotContain(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN)
        }
    }

    @Test
    fun triggerDeletionState_checkboxesRemainOnOrientationChange() = runTest {
        mockData(listOf(DISTANCE, HEART_RATE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()

            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val heartRateLabel = targetContext.getString(HEART_RATE.upperCaseLabel())
            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(heartRateLabel)
            scrollToTextAndClick(distanceLabel)

            scenario.recreate()
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val fitnessCategoryPreference =
                    fragment.preferenceScreen.findPreference("key_permission_type")
                        as PreferenceCategory?
                fitnessCategoryPreference?.children?.forEach { preference ->
                    if (preference is PreferenceCategory) {
                        preference.children.forEach { permissionTypePreference ->
                            if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                if (
                                    permissionTypePreference.getHealthPermissionType() == DISTANCE
                                ) {
                                    assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                } else if (
                                    permissionTypePreference.getHealthPermissionType() == HEART_RATE
                                ) {
                                    assertThat(permissionTypePreference.getIsChecked()).isFalse()
                                }
                            }
                        }
                    }
                }
            }

            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(heartRateLabel)
        }
    }

    @Test
    fun triggerDeletionState_displaysSelectAllButton() {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            // trigger deletion state
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            assertCheckboxShown(selectAllLabel)
            onView(withText(targetContext.getString(R.string.browse_health_records_intro)))
                .check(doesNotExist())
        }
    }

    @Test
    fun triggerDeletionState_combinedData_onlyMedicalShown_displaysSelectAllButton() {
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))
        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }
            scrollToTopOfPreferenceScreen()
            assertCheckboxShown(targetContext.getString(R.string.select_all))
        }
    }

    @Test
    fun triggerDeletionState_combinedData_displaysSelectAllButton() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))
        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }
            scrollToTopOfPreferenceScreen()
            assertCheckboxShown(targetContext.getString(R.string.select_all))
        }
    }

    @Test
    fun inDeletionState_onSelectAllChecked_allPermissionTypesChecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            assertCheckboxShown(selectAllLabel)
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(setOf(DISTANCE, MENSTRUATION))
            verify(healthConnectLogger).logInteraction(AllDataElement.SELECT_ALL_BUTTON)
        }
    }

    @Test
    fun inDeletionState_combinedData_onlyMedicalShown_onSelectAllChecked_allPermissionTypesChecked() =
        runTest {
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                onIdle()
                scrollToTopOfPreferenceScreen()
                val selectAllLabel = targetContext.getString(R.string.select_all)
                assertCheckboxShown(selectAllLabel)
                onView(withText(selectAllLabel)).perform(click())
                assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(setOf(VACCINES, ALLERGIES_INTOLERANCES))
                verify(healthConnectLogger).logInteraction(AllDataElement.SELECT_ALL_BUTTON)
            }
        }

    @Test
    fun inDeletionState_combinedData_onSelectAllChecked_allPermissionTypesChecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            assertCheckboxShown(selectAllLabel)
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(
                    setOf(VACCINES, ALLERGIES_INTOLERANCES, DISTANCE, MENSTRUATION)
                )
            verify(healthConnectLogger).logInteraction(AllDataElement.SELECT_ALL_BUTTON)
        }
    }

    @Test
    fun inDeletionState_onSelectAllUnchecked_allPermissionTypesUnChecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            assertCheckboxShown(selectAllLabel)
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(setOf(DISTANCE, MENSTRUATION))
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
        }
    }

    @Test
    fun inDeletionState_combinedData_onlyMedicalShown_onSelectAllUnchecked_allPermissionTypesUnChecked() =
        runTest {
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                onIdle()
                scrollToTopOfPreferenceScreen()
                val selectAllLabel = targetContext.getString(R.string.select_all)
                assertCheckboxShown(selectAllLabel)
                onView(withText(selectAllLabel)).perform(click())
                assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(setOf(VACCINES, ALLERGIES_INTOLERANCES))
                onView(withText(selectAllLabel)).perform(click())
                assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
            }
        }

    @Test
    fun inDeletionState_combinedData_onSelectAllUnchecked_allPermissionTypesUnChecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            assertCheckboxShown(selectAllLabel)
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value)
                .containsExactlyElementsIn(
                    setOf(VACCINES, ALLERGIES_INTOLERANCES, DISTANCE, MENSTRUATION)
                )
            onView(withText(selectAllLabel)).perform(click())
            assertThat(allDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
        }
    }

    @Test
    fun inDeletionState_allPermissionTypesChecked_selectAllShouldBeChecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val menstruationLabel = targetContext.getString(MENSTRUATION.upperCaseLabel())
            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(menstruationLabel)
            scrollToTextAndClick(distanceLabel)
            scrollToTextAndClick(menstruationLabel)
            onIdle()
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val selectAllCheckboxPreference =
                    fragment.preferenceScreen.findPreference("key_select_all")
                        as SelectAllCheckboxPreference?
                assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
            }
        }
    }

    @Test
    fun inDeletionState_combinedData_onlyMedicalShown_allPermissionTypesChecked_selectAllShouldBeChecked() =
        runTest {
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                val allergiesLabel =
                    targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
                val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
                assertCheckboxShown(allergiesLabel)
                assertCheckboxShown(vaccinesLabel)
                scrollToTextAndClick(allergiesLabel)
                scrollToTextAndClick(vaccinesLabel)
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                }
            }
        }

    @Test
    fun inDeletionState_combinedData_allPermissionTypesChecked_selectAllShouldBeChecked() =
        runTest {
            mockData(listOf(DISTANCE, MENSTRUATION))
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
                val menstruationLabel = targetContext.getString(MENSTRUATION.upperCaseLabel())
                val allergiesLabel =
                    targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
                val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
                assertCheckboxShown(distanceLabel)
                assertCheckboxShown(menstruationLabel)
                assertCheckboxShown(allergiesLabel)
                assertCheckboxShown(vaccinesLabel)
                scrollToTextAndClick(distanceLabel)
                scrollToTextAndClick(menstruationLabel)
                scrollToTextAndClick(allergiesLabel)
                scrollToTextAndClick(vaccinesLabel)
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                }
            }
        }

    @Test
    fun inDeletionState_selectAllChecked_oneUnchecked_selectAllUnchecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            assertCheckboxShown(selectAllLabel)
            scrollToTextAndClick(selectAllLabel)
            scrollToTextAndClick(distanceLabel)
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val selectAllCheckboxPreference =
                    fragment.preferenceScreen.findPreference("key_select_all")
                        as SelectAllCheckboxPreference?
                assertThat(selectAllCheckboxPreference?.getIsChecked()).isFalse()
            }
        }
    }

    @Test
    fun inDeletionState_combinedData_onlyMedicalShown_selectAllChecked_oneUnchecked_selectAllUnchecked() =
        runTest {
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                onIdle()
                scrollToTopOfPreferenceScreen()
                val selectAllLabel = targetContext.getString(R.string.select_all)
                val allergiesLabel =
                    targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
                assertCheckboxShown(selectAllLabel)
                scrollToTextAndClick(selectAllLabel)
                scrollToTextAndClick(allergiesLabel)
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isFalse()
                }
            }
        }

    @Test
    fun inDeletionState_combinedData_selectAllChecked_oneUnchecked_selectAllUnchecked() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val allergiesLabel = targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
            assertCheckboxShown(selectAllLabel)
            scrollToTextAndClick(selectAllLabel)
            scrollToTextAndClick(distanceLabel)
            scrollToTextAndClick(allergiesLabel)
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val selectAllCheckboxPreference =
                    fragment.preferenceScreen.findPreference("key_select_all")
                        as SelectAllCheckboxPreference?
                assertThat(selectAllCheckboxPreference?.getIsChecked()).isFalse()
            }
        }
    }

    @Test
    fun inDeletionState_selectAllChecked_checkboxesRemainOnOrientationChange() = runTest {
        mockData(listOf(DISTANCE, HEART_RATE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val heartRateLabel = targetContext.getString(HEART_RATE.upperCaseLabel())
            assertCheckboxShown(selectAllLabel)
            scrollToTextAndClick(selectAllLabel)

            scenario.recreate()

            scrollToText(selectAllLabel)
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val selectAllCheckboxPreference =
                    fragment.preferenceScreen.findPreference("key_select_all")
                        as SelectAllCheckboxPreference?
                assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                fragment.preferenceScreen.children.forEach { preference ->
                    if (preference is PreferenceCategory) {
                        preference.children.forEach { permissionTypePreference ->
                            if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                assertThat(permissionTypePreference.getIsChecked()).isTrue()
                            }
                        }
                    }
                }
            }
            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(heartRateLabel)
            onView(withText(targetContext.getString(R.string.browse_health_records_intro)))
                .check(doesNotExist())
        }
    }

    @Test
    fun inDeletionState_combinedDataOnlyMedicalShowing_checkboxesRemainOnOrientationChange() =
        runTest {
            mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

            launchFragment<AllDataFragment>().use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AllDataFragment).triggerDeletionState(DELETE)
                }

                onIdle()
                scrollToTopOfPreferenceScreen()
                val selectAllLabel = targetContext.getString(R.string.select_all)
                val allergiesLabel =
                    targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
                val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
                assertCheckboxShown(selectAllLabel)
                scrollToTextAndClick(selectAllLabel)

                scenario.recreate()

                scrollToText(selectAllLabel)
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                    fragment.preferenceScreen.children.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                }
                            }
                        }
                    }
                }
                assertCheckboxShown(allergiesLabel)
                assertCheckboxShown(vaccinesLabel)
            }
        }

    @Test
    fun inDeletionState_combinedData_checkboxesRemainOnOrientationChange() = runTest {
        mockData(listOf(DISTANCE, MENSTRUATION))
        mockData(listOf(VACCINES, ALLERGIES_INTOLERANCES), setOf(TEST_MEDICAL_DATA_SOURCE))

        launchFragment<AllDataFragment>().use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.findFragmentByTag("")
                (fragment as AllDataFragment).triggerDeletionState(DELETE)
            }

            onIdle()
            scrollToTopOfPreferenceScreen()
            val selectAllLabel = targetContext.getString(R.string.select_all)
            val distanceLabel = targetContext.getString(DISTANCE.upperCaseLabel())
            val menstruationLabel = targetContext.getString(MENSTRUATION.upperCaseLabel())
            val allergiesLabel = targetContext.getString(ALLERGIES_INTOLERANCES.upperCaseLabel())
            val vaccinesLabel = targetContext.getString(VACCINES.upperCaseLabel())
            assertCheckboxShown(selectAllLabel)
            scrollToTextAndClick(selectAllLabel)

            scenario.recreate()

            scrollToText(selectAllLabel)
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentByTag("") as AllDataFragment
                val selectAllCheckboxPreference =
                    fragment.preferenceScreen.findPreference("key_select_all")
                        as SelectAllCheckboxPreference?
                assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                fragment.preferenceScreen.children.forEach { preference ->
                    if (preference is PreferenceCategory) {
                        preference.children.forEach { permissionTypePreference ->
                            if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                assertThat(permissionTypePreference.getIsChecked()).isTrue()
                            }
                        }
                    }
                }
            }
            assertCheckboxShown(distanceLabel)
            assertCheckboxShown(menstruationLabel)
            assertCheckboxShown(allergiesLabel)
            assertCheckboxShown(vaccinesLabel)
        }
    }

    @Test
    fun givenSymptomData_displaysAllSymptomsEntry() {
        val recordTypeInfoMap: Map<Class<out Record>, RecordTypeInfoResponse> =
            mapOf(
                SymptomRecord::class.java to
                    RecordTypeInfoResponse(
                        setOf(HealthPermissionCategory.SYMPTOM_SNORE), // Placeholder
                        HealthDataCategory.SYMPTOMS,
                        listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                    )
            )
        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(
                targetContext.getString(R.string.symptoms_category_uppercase)
            ) // Category title
            checkTextIsDisplayed(
                targetContext.getString(R.string.all_symptoms_uppercase_label)
            ) // The single entry

            // Individual symptoms should not be shown
            onView(
                    withText(
                        targetContext.getString(
                            FitnessPermissionType.SYMPTOM_COUGH.upperCaseLabel()
                        )
                    )
                )
                .check(doesNotExist())
            onView(
                    withText(
                        targetContext.getString(
                            FitnessPermissionType.SYMPTOM_FEVER.upperCaseLabel()
                        )
                    )
                )
                .check(doesNotExist())
        }
    }

    @Test
    fun givenMultipleSymptomData_displaysOnlyOneAllSymptomsEntry() {
        val recordTypeInfoMap: Map<Class<out Record>, RecordTypeInfoResponse> =
            mapOf(
                SymptomRecord::class.java to
                    RecordTypeInfoResponse(
                        setOf(HealthPermissionCategory.SYMPTOM_SNORE), // Placeholder
                        HealthDataCategory.SYMPTOMS,
                        listOf(
                            getDataOrigin(TEST_APP_PACKAGE_NAME),
                            getDataOrigin("test.app.package.2"),
                        ),
                    )
            )
        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }

        launchFragment<AllDataFragment>().use {
            checkTextIsDisplayed(
                targetContext.getString(R.string.symptoms_category_uppercase)
            ) // Category title
            checkTextIsDisplayed(
                targetContext.getString(R.string.all_symptoms_uppercase_label)
            ) // The single entry

            // Individual symptoms should not be shown
            onView(
                    withText(
                        targetContext.getString(
                            FitnessPermissionType.SYMPTOM_COUGH.upperCaseLabel()
                        )
                    )
                )
                .check(doesNotExist())
            onView(
                    withText(
                        targetContext.getString(
                            FitnessPermissionType.SYMPTOM_FEVER.upperCaseLabel()
                        )
                    )
                )
                .check(doesNotExist())
            onView(
                    withText(
                        targetContext.getString(
                            FitnessPermissionType.SYMPTOM_SNORE.upperCaseLabel()
                        )
                    )
                )
                .check(doesNotExist())
        }
    }

    private fun assertCheckboxShown(title: String, tag: String = "checkbox") {
        scrollToText(title)
        onView(withId(androidx.preference.R.id.recycler_view))
            .check(
                matches(
                    allOf(hasDescendant(withText(title)), hasDescendant(withTagValue(`is`(tag))))
                )
            )
    }

    private fun assertCheckboxNotShown(title: String, tag: String = "checkbox") {
        onView(withId(androidx.preference.R.id.recycler_view))
            .check(
                matches(
                    allOf(
                        hasDescendant(withText(title)),
                        not(hasDescendant(withTagValue(`is`(tag)))),
                    )
                )
            )
    }

    private fun mockData(permissionTypesList: List<FitnessPermissionType>) {
        val recordTypeInfoMap = permissionTypesList.associate { fitnessPermissionType ->
            val permissionCategory = fitnessPermissionType.category
            val healthCategory = fromFitnessPermissionType(fitnessPermissionType)
            val dataType = HealthPermissionToDatatypeMapper.getDataTypes(fitnessPermissionType)[0]

            dataType to
                RecordTypeInfoResponse(
                    setOf(permissionCategory),
                    healthCategory,
                    listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                )
        }

        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }
    }

    private fun mockData(
        permissionTypesList: List<MedicalPermissionType>,
        medicalDataSources: Set<MedicalDataSource>,
    ) {
        val medicalResourceTypeResources = permissionTypesList.map {
            MedicalResourceTypeInfo(toMedicalResourceType(it), medicalDataSources)
        }

        manager.stub {
            on { queryAllMedicalResourceTypeInfos(any(), any()) } doReturnResult
                Result.success(medicalResourceTypeResources)
        }
    }

    private fun launchMedicalAllDataFragment(): ActivityScenario<TestActivity> =
        launchFragment<AllDataFragment>(
            Bundle().apply { putBoolean(IS_BROWSE_MEDICAL_DATA_SCREEN, true) }
        )
}
