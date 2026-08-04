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
package com.android.healthconnect.controller.tests.data.appdata

import android.content.Context
import android.content.Intent
import android.health.connect.HealthConnectManager
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissionCategory
import android.health.connect.MedicalResourceTypeInfo
import android.health.connect.ReadRecordsResponse
import android.health.connect.RecordTypeInfoResponse
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SymptomRecord
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.preference.PreferenceCategory
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.appdata.AppDataFragment
import com.android.healthconnect.controller.data.appdata.AppDataViewModel
import com.android.healthconnect.controller.data.appdata.api.GetAppFitnessPermissionTypesUseCase
import com.android.healthconnect.controller.data.appdata.api.GetAppMedicalPermissionTypesUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.toMedicalResourceType
import com.android.healthconnect.controller.selectabledeletion.DeletionDataViewModel.DeletionScreenState.DELETE
import com.android.healthconnect.controller.selectabledeletion.DeletionPermissionTypesPreference
import com.android.healthconnect.controller.selectabledeletion.SelectAllCheckboxPreference
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.Constants
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.fromFitnessPermissionType
import com.android.healthconnect.controller.shared.HealthPermissionToDatatypeMapper
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.children
import com.android.healthconnect.controller.shared.preference.EmptyPreferenceCategory
import com.android.healthconnect.controller.tests.devices.api.FakeGetCurrentDeviceIdUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_DATA_SOURCE
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthconnect.controller.tests.utils.getDataOrigin
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.utils.logging.AppDataElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthfitness.beta.Flags.FLAG_ENTRIES_PAGINATION
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.hamcrest.Matchers
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@UninstallModules(HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
class AppDataFragmentIntegrationTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    @get:Rule val setFlagsRule = SetFlagsRule()
    private val testDispatcher = UnconfinedTestDispatcher()

    @BindValue val manager: HealthConnectManager = mock()
    @BindValue lateinit var appDataViewModel: AppDataViewModel
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue lateinit var appInfoReader: AppInfoReader
    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context
    private lateinit var targetContext: Context
    private val fakeGetCurrentDeviceIdUseCase =
        fakeUseCaseRule.watch(FakeGetCurrentDeviceIdUseCase())

    private val getAppFitnessPermissionTypesWithDataUseCase =
        GetAppFitnessPermissionTypesUseCase(
            manager,
            fakeGetCurrentDeviceIdUseCase,
            Dispatchers.Main,
        )
    private val getAppMedicalPermissionTypesWithDataUseCase =
        GetAppMedicalPermissionTypesUseCase(manager, Dispatchers.Main)

    @Before
    fun setup() = runTest {
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        context = InstrumentationRegistry.getInstrumentation().context
        targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        navHostController = TestNavHostController(context)
        appDataViewModel =
            AppDataViewModel(
                appInfoReader,
                getAppFitnessPermissionTypesWithDataUseCase,
                getAppMedicalPermissionTypesWithDataUseCase,
            )
        manager.stub {
            on { readRecords<Record>(any(), any(), any()) } doReturnResult
                Result.success(ReadRecordsResponse<Record>(emptyList(), -1))
        }
        fakeGetCurrentDeviceIdUseCase.updateDeviceId("test_device_id")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        reset(healthConnectLogger)
    }

    @Test
    fun whenNoData_noDataMessageDisplayed() = runTest {
        mockData(emptyList())

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                val expectedText =
                    targetContext.getString(R.string.app_data_no_data_footer, TEST_APP_NAME)
                onView(withText(targetContext.getString(R.string.no_data)))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(expectedText)).perform(scrollTo()).check(matches(isDisplayed()))
            }
    }

    @Test
    fun whenNoDataForDevice_noDataMessageDisplayedForDevice() = runTest {
        whenever(appInfoReader.getAppMetadata(Constants.DEVICE_DATA_PROVIDER_PACKAGE))
            .thenReturn(
                AppMetadata(
                    packageName = Constants.DEVICE_DATA_PROVIDER_PACKAGE,
                    appName = "Pixel 9",
                    icon = null,
                )
            )
        mockData(emptyList())

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, Constants.DEVICE_DATA_PROVIDER_PACKAGE)
                    putString(Constants.EXTRA_APP_NAME, "Pixel 9")
                }
            )
            .use {
                val expectedText =
                    targetContext.getString(R.string.device_data_no_data_footer, "Pixel 9")
                onView(withText(targetContext.getString(R.string.no_data)))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(expectedText)).perform(scrollTo()).check(matches(isDisplayed()))
            }
    }

    @Test
    fun fitnessDataPresent_populatedDataTypesDisplayed() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.EXERCISE,
                FitnessPermissionType.STEPS,
                FitnessPermissionType.MENSTRUATION,
                FitnessPermissionType.SEXUAL_ACTIVITY,
            )
        )
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(targetContext.getString(R.string.activity_category_uppercase)))
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.EXERCISE.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))

                onView(
                        withText(
                            targetContext.getString(R.string.cycle_tracking_category_uppercase)
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(
                                FitnessPermissionType.MENSTRUATION.upperCaseLabel()
                            )
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(
                                FitnessPermissionType.SEXUAL_ACTIVITY.upperCaseLabel()
                            )
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))

                onView(
                        withText(
                            targetContext.getString(R.string.body_measurements_category_uppercase)
                        )
                    )
                    .check(doesNotExist())
                onView(withText(targetContext.getString(R.string.nutrition_category_uppercase)))
                    .check(doesNotExist())
                onView(withText(targetContext.getString(R.string.sleep_category_uppercase)))
                    .check(doesNotExist())
                onView(withText(targetContext.getString(R.string.vitals_category_uppercase)))
                    .check(doesNotExist())
                onView(withText(targetContext.getString(R.string.medical_permissions)))
                    .check(doesNotExist())
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .check(doesNotExist())
                val expectedText =
                    targetContext.getString(R.string.app_data_no_data_footer, TEST_APP_NAME)
                onView(withText(targetContext.getString(R.string.no_data))).check(doesNotExist())
                onView(withText(expectedText)).check(doesNotExist())

                verify(healthConnectLogger, atLeast(1)).setPageId(PageName.APP_DATA_PAGE)
                verify(healthConnectLogger).logPageImpression()
                verify(healthConnectLogger, times(5))
                    .logImpression(AppDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
            }
    }

    @Test
    @DisableFlags(FLAG_ENTRIES_PAGINATION)
    fun navigatesToAppEntries() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.EXERCISE,
                FitnessPermissionType.STEPS,
                FitnessPermissionType.MENSTRUATION,
                FitnessPermissionType.SEXUAL_ACTIVITY,
            )
        )
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.app_data_nav_graph)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .perform(click())
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.appEntriesFragment)
            }
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun navigatesToEntries_paginationEnabled() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.EXERCISE,
                FitnessPermissionType.STEPS,
                FitnessPermissionType.MENSTRUATION,
                FitnessPermissionType.SEXUAL_ACTIVITY,
            )
        )
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.app_data_nav_graph)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .perform(click())
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.entriesFragment)
            }
    }

    @Test
    @DisableFlags(FLAG_ENTRIES_PAGINATION)
    fun navigatesToMedicalAppEntries() = runTest {
        mockData(listOf(MedicalPermissionType.VACCINES))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.app_data_nav_graph)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(click())
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.appEntriesFragment)
            }
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun navigatesToMedicalAppEntries_paginationEnabled() = runTest {
        mockData(listOf(MedicalPermissionType.VACCINES))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.app_data_nav_graph)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(click())
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_NO_CHECKBOX)
                assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.entriesFragment)
            }
    }

    @Test
    fun fitnessAndMedicalData_fitnessAndMedicalDataShown() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.EXERCISE,
                MedicalPermissionType.VACCINES,
            )
        )

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(targetContext.getString(R.string.activity_category_uppercase)))
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.EXERCISE.upperCaseLabel())
                        )
                    )
                    .check(matches(isDisplayed()))

                onView(withText(targetContext.getString(R.string.medical_permissions)))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))

                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                        )
                    )
                    .check(doesNotExist())
                onView(
                        withText(
                            targetContext.getString(R.string.body_measurements_category_uppercase)
                        )
                    )
                    .check(doesNotExist())
                onView(
                        withText(
                            targetContext.getString(R.string.cycle_tracking_category_uppercase)
                        )
                    )
                    .check(doesNotExist())
                val expectedText =
                    targetContext.getString(R.string.app_data_no_data_footer, TEST_APP_NAME)
                onView(withText(targetContext.getString(R.string.no_data))).check(doesNotExist())
                onView(withText(expectedText)).check(doesNotExist())
            }
    }

    @Test
    fun medicalDataOnly_populatedDataTypesDisplayed() = runTest {
        mockData(listOf(MedicalPermissionType.VACCINES))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(targetContext.getString(R.string.activity_category_uppercase)))
                    .check(doesNotExist())
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .check(doesNotExist())

                onView(withText(targetContext.getString(R.string.medical_permissions)))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))

                onView(
                        withText(
                            targetContext.getString(R.string.body_measurements_category_uppercase)
                        )
                    )
                    .check(doesNotExist())
            }
    }

    @Test
    fun inDeletionState_showsCheckboxes() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                assertCheckboxNotShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxNotShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )

                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )

                verify(healthConnectLogger).logImpression(AppDataElement.SELECT_ALL_BUTTON)
                verify(healthConnectLogger, atLeast(2))
                    .logImpression(AppDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
            }
    }

    @Test
    fun inDeletionState_withMedicalData_showsCheckboxes() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.STEPS,
                MedicalPermissionType.ALLERGIES_INTOLERANCES,
                MedicalPermissionType.VACCINES,
            )
        )

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                assertCheckboxNotShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxNotShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
                assertCheckboxNotShown(
                    targetContext.getString(
                        MedicalPermissionType.ALLERGIES_INTOLERANCES.upperCaseLabel()
                    )
                )
                assertCheckboxNotShown(
                    targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                )

                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(
                    targetContext.getString(
                        MedicalPermissionType.ALLERGIES_INTOLERANCES.upperCaseLabel()
                    )
                )
                assertCheckboxShown(
                    targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
                verify(healthConnectLogger).logImpression(AppDataElement.SELECT_ALL_BUTTON)
                verify(healthConnectLogger, atLeast(4))
                    .logImpression(AppDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
            }
    }

    @Test
    fun inDeletionState_checkedItemsAddedToDeleteSet() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(setOf(FitnessPermissionType.DISTANCE))
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
            }
    }

    @Test
    fun inDeletionState_withMedicalData_checkedItemsAddedToDeleteSet() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.STEPS,
                MedicalPermissionType.ALLERGIES_INTOLERANCES,
                MedicalPermissionType.VACCINES,
            )
        )

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(scrollTo())
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(setOf(MedicalPermissionType.VACCINES))
                verify(healthConnectLogger)
                    .logInteraction(AppDataElement.PERMISSION_TYPE_BUTTON_WITH_CHECKBOX)
                onView(
                        withText(
                            targetContext.getString(MedicalPermissionType.VACCINES.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
            }
    }

    @Test
    fun inDeletionState_checkboxesRemainOnOrientationChange() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()

                scenario.recreate()
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val fitnessCategoryPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as PreferenceCategory?
                    fitnessCategoryPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() ==
                                            FitnessPermissionType.DISTANCE
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    } else if (
                                        permissionTypePreference.getHealthPermissionType() ==
                                            FitnessPermissionType.STEPS
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked())
                                            .isFalse()
                                    }
                                }
                            }
                        }
                    }
                }
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
            }
    }

    @Test
    fun inDeletionState_withMedicalData_checkboxesRemainOnOrientationChange() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.STEPS,
                MedicalPermissionType.PREGNANCY,
            )
        )

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(MedicalPermissionType.PREGNANCY.upperCaseLabel())
                )
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onView(
                        withText(
                            targetContext.getString(
                                MedicalPermissionType.PREGNANCY.upperCaseLabel()
                            )
                        )
                    )
                    .perform(scrollTo())
                    .perform(click())
                onIdle()

                scenario.recreate()
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val fitnessCategoryPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as PreferenceCategory?
                    fitnessCategoryPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() ==
                                            FitnessPermissionType.DISTANCE
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    } else if (
                                        permissionTypePreference.getHealthPermissionType() ==
                                            FitnessPermissionType.STEPS
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked())
                                            .isFalse()
                                    } else if (
                                        permissionTypePreference.getHealthPermissionType() ==
                                            MedicalPermissionType.PREGNANCY
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    }
                                }
                            }
                        }
                    }
                }
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(MedicalPermissionType.PREGNANCY.upperCaseLabel())
                )
            }
    }

    @Test
    fun inDeletionState_displaysSelectAllButton() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(targetContext.getString(R.string.select_all))
            }
    }

    @Test
    fun inDeletionState_withMedicalData_displaysSelectAllButton() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.STEPS,
                MedicalPermissionType.SOCIAL_HISTORY,
                MedicalPermissionType.PROCEDURES,
            )
        )

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager.findFragmentByTag("")
                    (fragment as AppDataFragment).triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(targetContext.getString(R.string.select_all))
            }
    }

    @Test
    fun inDeletionState_onSelectAllChecked_allPermissionTypesChecked() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                    val permissionTypesGroupPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as EmptyPreferenceCategory?

                    permissionTypesGroupPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() in
                                            listOf(
                                                FitnessPermissionType.DISTANCE,
                                                FitnessPermissionType.STEPS,
                                            )
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked())
                                            .isFalse()
                                    }
                                }
                            }
                        }
                    }
                }
                onIdle()

                assertCheckboxShown(targetContext.getString(R.string.select_all))
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()

                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val permissionTypesGroupPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as EmptyPreferenceCategory?

                    permissionTypesGroupPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() in
                                            listOf(
                                                FitnessPermissionType.DISTANCE,
                                                FitnessPermissionType.STEPS,
                                            )
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    }
                                }
                            }
                        }
                    }
                }

                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(
                        setOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS)
                    )
                verify(healthConnectLogger).logInteraction(AppDataElement.SELECT_ALL_BUTTON)
            }
    }

    @Test
    fun inDeletionState_withMedicalData_onSelectAllChecked_allPermissionTypesChecked() = runTest {
        mockData(
            listOf(
                FitnessPermissionType.DISTANCE,
                FitnessPermissionType.STEPS,
                MedicalPermissionType.VITAL_SIGNS,
                MedicalPermissionType.LABORATORY_RESULTS,
            )
        )
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                    val permissionTypesGroupPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as EmptyPreferenceCategory?

                    permissionTypesGroupPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() in
                                            listOf(
                                                FitnessPermissionType.DISTANCE,
                                                FitnessPermissionType.STEPS,
                                                MedicalPermissionType.VITAL_SIGNS,
                                                MedicalPermissionType.LABORATORY_RESULTS,
                                            )
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked())
                                            .isFalse()
                                    }
                                }
                            }
                        }
                    }
                }
                onIdle()

                assertCheckboxShown(targetContext.getString(R.string.select_all))
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()

                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val permissionTypesGroupPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as EmptyPreferenceCategory?

                    permissionTypesGroupPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() in
                                            listOf(
                                                FitnessPermissionType.DISTANCE,
                                                FitnessPermissionType.STEPS,
                                                MedicalPermissionType.VITAL_SIGNS,
                                                MedicalPermissionType.LABORATORY_RESULTS,
                                            )
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    }
                                }
                            }
                        }
                    }
                }

                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(
                        setOf(
                            FitnessPermissionType.DISTANCE,
                            FitnessPermissionType.STEPS,
                            MedicalPermissionType.LABORATORY_RESULTS,
                            MedicalPermissionType.VITAL_SIGNS,
                        )
                    )
                verify(healthConnectLogger).logInteraction(AppDataElement.SELECT_ALL_BUTTON)
            }
    }

    @Test
    fun inDeletionState_onSelectAllUnchecked_allPermissionTypesUnchecked() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))
        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                }
                onIdle()
                assertCheckboxShown(targetContext.getString(R.string.select_all))
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .containsExactlyElementsIn(
                        setOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS)
                    )
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()

                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val permissionTypesGroupPreference =
                        fragment.preferenceScreen.findPreference("key_permission_types")
                            as EmptyPreferenceCategory?

                    permissionTypesGroupPreference?.children?.forEach { preference ->
                        if (preference is PreferenceCategory) {
                            preference.children.forEach { permissionTypePreference ->
                                if (permissionTypePreference is DeletionPermissionTypesPreference) {
                                    if (
                                        permissionTypePreference.getHealthPermissionType() in
                                            listOf(
                                                FitnessPermissionType.DISTANCE,
                                                FitnessPermissionType.STEPS,
                                            )
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked())
                                            .isFalse()
                                    }
                                }
                            }
                        }
                    }
                }
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
            }
    }

    @Test
    fun inDeletionState_withMedicalData_onSelectAllUnchecked_allPermissionTypesUnchecked() =
        runTest {
            mockData(
                listOf(
                    FitnessPermissionType.DISTANCE,
                    FitnessPermissionType.STEPS,
                    MedicalPermissionType.ALLERGIES_INTOLERANCES,
                    MedicalPermissionType.VACCINES,
                )
            )
            launchFragment<AppDataFragment>(
                    Bundle().apply {
                        putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use { scenario ->
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        fragment.triggerDeletionState(DELETE)
                    }
                    onIdle()
                    assertCheckboxShown(targetContext.getString(R.string.select_all))
                    onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                    onIdle()
                    assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                        .containsExactlyElementsIn(
                            setOf(
                                FitnessPermissionType.DISTANCE,
                                FitnessPermissionType.STEPS,
                                MedicalPermissionType.ALLERGIES_INTOLERANCES,
                                MedicalPermissionType.VACCINES,
                            )
                        )
                    onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                    onIdle()

                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        val permissionTypesGroupPreference =
                            fragment.preferenceScreen.findPreference("key_permission_types")
                                as EmptyPreferenceCategory?

                        permissionTypesGroupPreference?.children?.forEach { preference ->
                            if (preference is PreferenceCategory) {
                                preference.children.forEach { permissionTypePreference ->
                                    if (
                                        permissionTypePreference
                                            is DeletionPermissionTypesPreference
                                    ) {
                                        if (
                                            permissionTypePreference.getHealthPermissionType() in
                                                listOf(
                                                    FitnessPermissionType.DISTANCE,
                                                    FitnessPermissionType.STEPS,
                                                    MedicalPermissionType.ALLERGIES_INTOLERANCES,
                                                    MedicalPermissionType.VACCINES,
                                                )
                                        ) {
                                            assertThat(permissionTypePreference.getIsChecked())
                                                .isFalse()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value).isEmpty()
                }
        }

    @Test
    fun inDeletionState_selectAllChecked_checkboxesRemainOnOrientationChange() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.STEPS))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(targetContext.getString(R.string.select_all))
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()

                scenario.recreate()
                onIdle()
                onView(withText(targetContext.getString(R.string.select_all))).perform(scrollTo())
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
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
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                )
            }
    }

    @Test
    fun inDeletionState_withMedicalData_selectAllChecked_checkboxesRemainOnOrientationChange() =
        runTest {
            mockData(
                listOf(
                    FitnessPermissionType.DISTANCE,
                    FitnessPermissionType.STEPS,
                    MedicalPermissionType.VITAL_SIGNS,
                    MedicalPermissionType.ALLERGIES_INTOLERANCES,
                )
            )

            launchFragment<AppDataFragment>(
                    Bundle().apply {
                        putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use { scenario ->
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        fragment.triggerDeletionState(DELETE)
                    }
                    onIdle()

                    assertCheckboxShown(targetContext.getString(R.string.select_all))
                    onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                    onIdle()

                    scenario.recreate()
                    onIdle()
                    onView(withText(targetContext.getString(R.string.select_all)))
                        .perform(scrollTo())
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        val selectAllCheckboxPreference =
                            fragment.preferenceScreen.findPreference("key_select_all")
                                as SelectAllCheckboxPreference?
                        assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                        fragment.preferenceScreen.children.forEach { preference ->
                            if (preference is PreferenceCategory) {
                                preference.children.forEach { permissionTypePreference ->
                                    if (
                                        permissionTypePreference
                                            is DeletionPermissionTypesPreference
                                    ) {
                                        assertThat(permissionTypePreference.getIsChecked()).isTrue()
                                    }
                                }
                            }
                        }
                    }
                    assertCheckboxShown(
                        targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                    )
                    assertCheckboxShown(
                        targetContext.getString(FitnessPermissionType.STEPS.upperCaseLabel())
                    )
                    assertCheckboxShown(
                        targetContext.getString(
                            MedicalPermissionType.ALLERGIES_INTOLERANCES.upperCaseLabel()
                        )
                    )
                    assertCheckboxShown(
                        targetContext.getString(MedicalPermissionType.VITAL_SIGNS.upperCaseLabel())
                    )
                }
        }

    @Test
    fun inDeletionState_selectAllChecked_oneUnchecked_selectAllUnchecked() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.MENSTRUATION))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                }
                onIdle()
                assertCheckboxShown(targetContext.getString(R.string.select_all))
                onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                onIdle()
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isFalse()
                }
            }
    }

    @Test
    fun inDeletionState_withMedicalData_selectAllChecked_oneUnchecked_selectAllUnchecked() =
        runTest {
            mockData(
                listOf(
                    FitnessPermissionType.DISTANCE,
                    FitnessPermissionType.MENSTRUATION,
                    MedicalPermissionType.PREGNANCY,
                )
            )

            launchFragment<AppDataFragment>(
                    Bundle().apply {
                        putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use { scenario ->
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        fragment.triggerDeletionState(DELETE)
                    }
                    onIdle()
                    assertCheckboxShown(targetContext.getString(R.string.select_all))
                    onView(withText(targetContext.getString(R.string.select_all))).perform(click())
                    onIdle()
                    onView(
                            withText(
                                targetContext.getString(
                                    MedicalPermissionType.PREGNANCY.upperCaseLabel()
                                )
                            )
                        )
                        .perform(scrollTo())
                        .perform(click())
                    onIdle()
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        val selectAllCheckboxPreference =
                            fragment.preferenceScreen.findPreference("key_select_all")
                                as SelectAllCheckboxPreference?
                        assertThat(selectAllCheckboxPreference?.getIsChecked()).isFalse()
                    }
                }
        }

    @Test
    fun inDeletionState_allPermissionTypesChecked_selectAllShouldBeChecked() = runTest {
        mockData(listOf(FitnessPermissionType.DISTANCE, FitnessPermissionType.MENSTRUATION))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                }
                onIdle()

                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                )
                assertCheckboxShown(
                    targetContext.getString(FitnessPermissionType.MENSTRUATION.upperCaseLabel())
                )
                onView(
                        withText(
                            targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                        )
                    )
                    .perform(click())
                onIdle()
                onView(
                        withText(
                            targetContext.getString(
                                FitnessPermissionType.MENSTRUATION.upperCaseLabel()
                            )
                        )
                    )
                    .perform(click())
                onIdle()
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                    val selectAllCheckboxPreference =
                        fragment.preferenceScreen.findPreference("key_select_all")
                            as SelectAllCheckboxPreference?
                    assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                }
            }
    }

    @Test
    fun inDeletionState_withMedicalData_allPermissionTypesChecked_selectAllShouldBeChecked() =
        runTest {
            mockData(
                listOf(
                    FitnessPermissionType.DISTANCE,
                    FitnessPermissionType.MENSTRUATION,
                    MedicalPermissionType.SOCIAL_HISTORY,
                )
            )

            launchFragment<AppDataFragment>(
                    Bundle().apply {
                        putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use { scenario ->
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        fragment.triggerDeletionState(DELETE)
                    }
                    onIdle()

                    assertCheckboxShown(
                        targetContext.getString(FitnessPermissionType.DISTANCE.upperCaseLabel())
                    )
                    assertCheckboxShown(
                        targetContext.getString(FitnessPermissionType.MENSTRUATION.upperCaseLabel())
                    )
                    assertCheckboxShown(
                        targetContext.getString(
                            MedicalPermissionType.SOCIAL_HISTORY.upperCaseLabel()
                        )
                    )
                    onView(
                            withText(
                                targetContext.getString(
                                    FitnessPermissionType.DISTANCE.upperCaseLabel()
                                )
                            )
                        )
                        .perform(click())
                    onIdle()
                    onView(
                            withText(
                                targetContext.getString(
                                    FitnessPermissionType.MENSTRUATION.upperCaseLabel()
                                )
                            )
                        )
                        .perform(scrollTo())
                        .perform(click())
                    onIdle()
                    onView(
                            withText(
                                targetContext.getString(
                                    MedicalPermissionType.SOCIAL_HISTORY.upperCaseLabel()
                                )
                            )
                        )
                        .perform(scrollTo())
                        .perform(click())
                    onIdle()
                    scenario.onActivity { activity ->
                        val fragment =
                            activity.supportFragmentManager.findFragmentByTag("") as AppDataFragment
                        val selectAllCheckboxPreference =
                            fragment.preferenceScreen.findPreference("key_select_all")
                                as SelectAllCheckboxPreference?
                        assertThat(selectAllCheckboxPreference?.getIsChecked()).isTrue()
                    }
                }
        }

    @Test
    fun inDeletionState_clickAllSymptoms_togglesRepresentativeTypeInSet() = runTest {
        mockData(listOf(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN))

        launchFragment<AppDataFragment>(
                Bundle().apply {
                    putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.fragments.first { it is AppDataFragment }
                            as AppDataFragment
                    fragment.triggerDeletionState(DELETE)
                }
                onIdle()

                onView(withText(targetContext.getString(R.string.all_symptoms_uppercase_label)))
                    .perform(scrollTo())
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .contains(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN)

                onView(withText(targetContext.getString(R.string.all_symptoms_uppercase_label)))
                    .perform(click())
                onIdle()
                assertThat(appDataViewModel.setOfPermissionTypesToBeDeleted.value)
                    .doesNotContain(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN)
            }
    }

    private fun mockData(permissionTypesList: List<HealthPermissionType>) {
        val recordTypeInfoMap =
            permissionTypesList
                .filterIsInstance<FitnessPermissionType>()
                .associate { fitnessPermissionType ->
                    val permissionCategory = fitnessPermissionType.category
                    val healthCategory = fromFitnessPermissionType(fitnessPermissionType)
                    val dataType =
                        HealthPermissionToDatatypeMapper.getDataTypes(fitnessPermissionType)[0]

                    dataType to
                        RecordTypeInfoResponse(
                            permissionCategory,
                            healthCategory,
                            listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                        )
                }
                .toMutableMap()

        if (permissionTypesList.contains(FitnessPermissionType.SYMPTOM_ABDOMINAL_PAIN)) {
            recordTypeInfoMap[SymptomRecord::class.java] =
                RecordTypeInfoResponse(
                    setOf(HealthPermissionCategory.SYMPTOM_ABDOMINAL_PAIN),
                    HealthDataCategory.SYMPTOMS,
                    listOf(getDataOrigin(TEST_APP_PACKAGE_NAME)),
                )
        }

        val medicalResourceTypeResources =
            permissionTypesList.filterIsInstance<MedicalPermissionType>().map {
                MedicalResourceTypeInfo(toMedicalResourceType(it), setOf(TEST_MEDICAL_DATA_SOURCE))
            }

        manager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(recordTypeInfoMap)
        }

        manager.stub {
            on { queryAllMedicalResourceTypeInfos(any(), any()) } doReturnResult
                Result.success(medicalResourceTypeResources)
        }
    }

    private fun assertCheckboxShown(title: String, tag: String = "checkbox") {
        onView(ViewMatchers.withId(androidx.preference.R.id.recycler_view))
            .check(
                matches(
                    Matchers.allOf(
                        ViewMatchers.hasDescendant(withText(title)),
                        ViewMatchers.hasDescendant(ViewMatchers.withTagValue(Matchers.`is`(tag))),
                    )
                )
            )
    }

    private fun assertCheckboxNotShown(title: String, tag: String = "checkbox") {
        onView(ViewMatchers.withId(androidx.preference.R.id.recycler_view))
            .check(
                matches(
                    Matchers.allOf(
                        ViewMatchers.hasDescendant(withText(title)),
                        Matchers.not(
                            ViewMatchers.hasDescendant(
                                ViewMatchers.withTagValue(Matchers.`is`(tag))
                            )
                        ),
                    )
                )
            )
    }
}
