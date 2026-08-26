/*
 * Copyright (C) 2023 The Android Open Source Project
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
 *
 *
 */

package com.android.healthconnect.controller.tests.permissions.request

import android.app.Activity
import android.app.Activity.RESULT_CANCELED
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.pm.PackageManager.EXTRA_REQUEST_PERMISSIONS_NAMES
import android.content.pm.PackageManager.EXTRA_REQUEST_PERMISSIONS_RESULTS
import android.content.pm.PackageManager.PERMISSION_DENIED
import android.health.connect.HealthPermissions.READ_HEART_RATE
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_VACCINES
import android.health.connect.HealthPermissions.READ_STEPS
import android.health.connect.HealthPermissions.WRITE_DISTANCE
import android.health.connect.HealthPermissions.WRITE_EXERCISE
import android.health.connect.HealthPermissions.WRITE_MEDICAL_DATA
import android.health.connect.common.DeviceUtils
import android.healthconnect.testing.unittest.FakeDeviceUtils
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario.launchActivityForResult
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.scrollToLastPosition
import androidx.test.espresso.contrib.RecyclerViewActions.scrollToPosition
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.migration.MigrationViewModel
import com.android.healthconnect.controller.migration.MigrationViewModel.MigrationFragmentState.WithData
import com.android.healthconnect.controller.migration.api.MigrationRestoreState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiError
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.MigrationUiState
import com.android.healthconnect.controller.navigation.TrampolineActivity
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionState
import com.android.healthconnect.controller.permissions.request.AdditionalScreenState
import com.android.healthconnect.controller.permissions.request.FitnessScreenState
import com.android.healthconnect.controller.permissions.request.MedicalScreenState
import com.android.healthconnect.controller.permissions.request.PermissionsActivity
import com.android.healthconnect.controller.permissions.request.PermissionsActivityState
import com.android.healthconnect.controller.permissions.request.RequestPermissionViewModel
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.utils.ActivityScenarioUtils
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeDeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
import com.android.healthconnect.controller.utils.logging.DataRestoreElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.MedicalWritePermissionPageElement
import com.android.healthconnect.controller.utils.logging.MigrationElement
import com.android.healthconnect.controller.utils.logging.PageName
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.anyString
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.kotlin.anyArray
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Tests the display of the PermissionsActivity and all the cases where the activity is terminated
 * before displaying anything.
 */
@UninstallModules(DeviceInfoUtilsModule::class)
@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MockedPermissionsActivityTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @BindValue
    val viewModel: RequestPermissionViewModel = mock(RequestPermissionViewModel::class.java)
    @BindValue val migrationViewModel: MigrationViewModel = mock(MigrationViewModel::class.java)
    @BindValue val healthConnectLogger: HealthConnectLogger = mock(HealthConnectLogger::class.java)
    @BindValue val deviceInfoUtils: DeviceInfoUtils = FakeDeviceInfoUtils()
    @BindValue val deviceUtils: DeviceUtils = FakeDeviceUtils()
    @BindValue
    val healthPermissionReader: HealthPermissionReader = mock(HealthPermissionReader::class.java)

    private lateinit var context: Context
    private lateinit var appMetadata: AppMetadata

    @Before
    fun setup() = runTest {
        hiltRule.inject()
        context = getInstrumentation().context
        appMetadata =
            AppMetadata(
                TEST_APP_PACKAGE_NAME,
                TEST_APP_NAME,
                context.getDrawable(R.drawable.health_connect_logo),
            )
        val permissionsList =
            listOf(
                fromPermissionString(READ_STEPS),
                fromPermissionString(READ_HEART_RATE),
                fromPermissionString(WRITE_DISTANCE),
                fromPermissionString(WRITE_EXERCISE),
            )
        whenever(viewModel.appMetadata).then { MutableLiveData(appMetadata) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(permissionsList.toSet())
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(true) }
        whenever(viewModel.isAnyPermissionUserFixed(anyString(), anyArray())).thenReturn(false)
        whenever(viewModel.isAnyReadPermissionGranted()).thenReturn(true)
        whenever(migrationViewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IDLE,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(viewModel.grantedAdditionalPermissions).then {
            MutableLiveData<Set<AdditionalPermission>>(setOf())
        }
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(MedicalScreenState.NoMedicalData)
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(FitnessScreenState.NoFitnessData)
        }
        whenever(viewModel.additionalScreenState).then {
            MutableLiveData(AdditionalScreenState.NoAdditionalData)
        }
        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(emptySet<String>())
        }

        whenever(healthPermissionReader.isRationaleIntentDeclared(anyString())).thenReturn(true)
        whenever(viewModel.isBodySensorSplitPermissionApp(anyString())).thenReturn(false)
        whenever(healthPermissionReader.isUidGroupCompliant(anyString())).thenReturn(true)
        (deviceUtils as FakeDeviceUtils).setHealthConnectFullyAvailable(true)
    }

    @After
    fun teardown() {
        reset(healthConnectLogger)
    }

    @Test
    fun whenHealthConnectNotAvailable_sendsResultCanceled() = runTest {
        (deviceUtils as FakeDeviceUtils).setHealthConnectFullyAvailable(false)
        (deviceUtils as FakeDeviceUtils).setAreHealthPermissionsAvailable(false)

        launchActivityForResult<TrampolineActivity>(getPermissionScreenIntent(arrayOf(READ_STEPS)))
            .use { scenario -> assertThat(scenario.result.resultCode).isEqualTo(RESULT_CANCELED) }
    }

    @Test
    fun whenNoPackageNameInIntent_sendsResultCanceled() = runTest {
        val intent =
            Intent.makeMainActivity(ComponentName(context, PermissionsActivity::class.java))
                .putExtra(EXTRA_REQUEST_PERMISSIONS_NAMES, arrayOf<String>())
                .addFlags(FLAG_ACTIVITY_NEW_TASK)
                .addFlags(FLAG_ACTIVITY_CLEAR_TASK)
        launchActivityForResult<PermissionsActivity>(intent).use { scenario ->
            assertThat(scenario.result.resultCode).isEqualTo(RESULT_CANCELED)
        }
    }

    @Test
    fun whenNoRationaleIntentDeclared_sendsResultCanceled() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(anyString())).thenReturn(false)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowMedical(isWriteOnly = true))
        }
        launchActivityForResult<TrampolineActivity>(getPermissionScreenIntent(arrayOf(READ_STEPS)))
            .use { scenario -> assertThat(scenario.result.resultCode).isEqualTo(RESULT_CANCELED) }
    }

    @Test
    fun showMedicalPermissionRequest_withOnlyWritePermission() = runTest {
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowMedical(isWriteOnly = true))
        }
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalWrite(
                    appMetadata = appMetadata,
                    medicalPermissions =
                        listOf(
                            HealthPermission.MedicalPermission.fromPermissionStringOrNull(
                                WRITE_MEDICAL_DATA
                            )!!
                        ),
                )
            )
        }
        val permissions = arrayOf(WRITE_MEDICAL_DATA)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use {
            onView(withText(context.getString(R.string.medical_request_header, TEST_APP_NAME)))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(context.getString(R.string.medical_request_summary, TEST_APP_NAME)))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToPosition<RecyclerView.ViewHolder>(2))
            onView(withText(R.string.medical_request_data_to_share))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToPosition<RecyclerView.ViewHolder>(3))
            val availableMedicalPermissionsString =
                listOf(
                        MedicalPermissionType.ALLERGIES_INTOLERANCES,
                        MedicalPermissionType.CONDITIONS,
                        MedicalPermissionType.LABORATORY_RESULTS,
                        MedicalPermissionType.MEDICATIONS,
                        MedicalPermissionType.PROCEDURES,
                        MedicalPermissionType.VACCINES,
                        MedicalPermissionType.VITAL_SIGNS,
                    )
                    .map { context.getString(it.upperCaseLabel()) }
                    .sorted()
                    .joinToString("\n")
            onView(withText(availableMedicalPermissionsString))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
            Espresso.onIdle()
            onView(withText(R.string.medical_request_footer)).inRoot(isDialog()).perform(scrollTo())
            onView(withText(R.string.medical_request_footer))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.medical_request_about_health_records))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun showMedicalPermissionRequest_correctLogging() = runTest {
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowMedical(isWriteOnly = true))
        }
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalWrite(
                    appMetadata = appMetadata,
                    medicalPermissions =
                        listOf(
                            HealthPermission.MedicalPermission.fromPermissionStringOrNull(
                                WRITE_MEDICAL_DATA
                            )!!
                        ),
                )
            )
        }
        val permissions = arrayOf(WRITE_MEDICAL_DATA)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use {
            Espresso.onIdle()
            verify(healthConnectLogger, atLeast(1))
                .setPageId(PageName.REQUEST_WRITE_MEDICAL_PERMISSION_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger)
                .logImpression(MedicalWritePermissionPageElement.ALLOW_WRITE_HEALTH_RECORDS_BUTTON)
            verify(healthConnectLogger)
                .logImpression(MedicalWritePermissionPageElement.CANCEL_WRITE_HEALTH_RECORDS_BUTTON)
        }
    }

    @Test
    fun showMedicalPermissionRequest_withReadAndWritePermissions() = runTest {
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowMedical(isWriteOnly = false))
        }
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalReadWrite(
                    appMetadata = appMetadata,
                    medicalPermissions =
                        listOf(READ_MEDICAL_DATA_VACCINES, WRITE_MEDICAL_DATA).map {
                            fromPermissionString(it) as HealthPermission.MedicalPermission
                        },
                )
            )
        }
        whenever(viewModel.allMedicalPermissionsGranted).then { MutableLiveData(true) }
        whenever(viewModel.grantedMedicalPermissions).then {
            MutableLiveData(setOf(WRITE_MEDICAL_DATA, READ_MEDICAL_DATA_VACCINES))
        }
        val permissions = arrayOf(WRITE_MEDICAL_DATA, READ_MEDICAL_DATA_VACCINES)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use {
            onView(withText(context.getString(R.string.medical_request_header, TEST_APP_NAME)))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_medical_permissions_data_access_type_read_write))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.medical_request_header_access_info_read_write,
                            context.getString(R.string.medical_request_about_health_records),
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            context.getString(R.string.request_permissions_privacy_policy),
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToPosition<RecyclerView.ViewHolder>(2))
            onView(withText(R.string.request_permissions_allow_all))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
            onView(withText(MedicalPermissionType.VACCINES.upperCaseLabel()))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(MedicalPermissionType.ALL_MEDICAL_DATA.upperCaseLabel()))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun showAdditionalPermissionRequest() = runTest {
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowAdditional(false))
        }
        whenever(viewModel.additionalScreenState).then {
            MutableLiveData(
                AdditionalScreenState.ShowCombined(
                    hasMedical = false,
                    appMetadata = appMetadata,
                    isMedicalReadGranted = false,
                    isFitnessReadGranted = true,
                    dataAccessDate = NOW,
                )
            )
        }
        whenever(viewModel.grantedAdditionalPermissions).then {
            MutableLiveData(setOf(AdditionalPermission.READ_HEALTH_DATA_HISTORY))
        }
        val permissions = arrayOf(READ_STEPS, WRITE_DISTANCE)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use {
            onView(
                    withText(
                        context.getString(
                            R.string.additional_permissions_combined_request_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.additional_permissions_combined_request_description,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withId(androidx.preference.R.id.recycler_view))
                .inRoot(isDialog())
                .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
            onView(withText(R.string.history_read_combined_request_title))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.background_read_combined_request_title))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenNoPermissions_sendsOkResult() = runTest {
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.NoPermissions)
        }
        val startActivityIntent = getPermissionScreenIntent(arrayOf())
        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            val returnedIntent = scenario.result.resultData
            assertThat(returnedIntent.getStringArrayExtra(EXTRA_REQUEST_PERMISSIONS_NAMES))
                .isEmpty()
            assertThat(returnedIntent.getIntArrayExtra(EXTRA_REQUEST_PERMISSIONS_RESULTS)).isEmpty()
        }
    }

    @Test
    fun whenPermissionUserFixed_noFlowConcluded_sendsResultOk() = runTest {
        whenever(viewModel.isAnyPermissionUserFixed(anyString(), anyArray())).thenReturn(true)
        whenever(viewModel.isFitnessPermissionRequestConcluded()).thenReturn(false)
        whenever(viewModel.isMedicalPermissionRequestConcluded()).thenReturn(false)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.FinishRequest)
        }
        whenever(viewModel.getPermissionGrants())
            .thenReturn(
                mutableMapOf(
                    fromPermissionString(READ_STEPS) to PermissionState.NOT_GRANTED,
                    fromPermissionString(WRITE_DISTANCE) to PermissionState.NOT_GRANTED,
                )
            )
        val startActivityIntent = getPermissionScreenIntent(arrayOf(READ_STEPS, WRITE_DISTANCE))
        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            val returnedIntent = scenario.result.resultData
            assertThat(returnedIntent.getStringArrayExtra(EXTRA_REQUEST_PERMISSIONS_NAMES))
                .isEqualTo(arrayOf(READ_STEPS, WRITE_DISTANCE))
            assertThat(returnedIntent.getIntArrayExtra(EXTRA_REQUEST_PERMISSIONS_RESULTS))
                .isEqualTo(intArrayOf(PERMISSION_DENIED, PERMISSION_DENIED))
        }
    }

    @Test
    fun whenPermissionUserFixed_flowConcluded_showsRequest() = runTest {
        whenever(viewModel.isAnyPermissionUserFixed(anyString(), anyArray())).thenReturn(true)
        whenever(viewModel.isFitnessPermissionRequestConcluded()).thenReturn(false)
        whenever(viewModel.isMedicalPermissionRequestConcluded()).thenReturn(true)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowFitness)
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions =
                        listOf(READ_STEPS, WRITE_DISTANCE).map {
                            fromPermissionString(it) as FitnessPermission
                        },
                    historyGranted = false,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(FitnessPermission.fromPermissionStringOrNull(READ_STEPS)!!))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(false) }
        val permissions = arrayOf(READ_STEPS, WRITE_DISTANCE)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use {
            Espresso.onIdle()
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenPermissionUserFixed_sendsResultOk() = runTest {
        whenever(viewModel.isAnyPermissionUserFixed(anyString(), anyArray())).thenReturn(true)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.FinishRequest)
        }
        whenever(viewModel.getPermissionGrants())
            .thenReturn(
                mutableMapOf(
                    fromPermissionString(READ_STEPS) to PermissionState.NOT_GRANTED,
                    fromPermissionString(WRITE_DISTANCE) to PermissionState.NOT_GRANTED,
                )
            )
        val startActivityIntent = getPermissionScreenIntent(arrayOf(READ_STEPS, WRITE_DISTANCE))
        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_OK)
            val returnedIntent = scenario.result.resultData
            assertThat(returnedIntent.getStringArrayExtra(EXTRA_REQUEST_PERMISSIONS_NAMES))
                .isEqualTo(arrayOf(READ_STEPS, WRITE_DISTANCE))
            assertThat(returnedIntent.getIntArrayExtra(EXTRA_REQUEST_PERMISSIONS_RESULTS))
                .isEqualTo(intArrayOf(PERMISSION_DENIED, PERMISSION_DENIED))
        }
    }

    @Test
    fun whenMigrationInProgress_showsMigrationInProgressDialog() = runTest {
        val migrationStateLiveData = MutableLiveData<MigrationViewModel.MigrationFragmentState>()
        val migrationInProgressState =
            WithData(
                MigrationRestoreState(
                    migrationUiState = MigrationUiState.IN_PROGRESS,
                    dataRestoreState = DataRestoreUiState.IDLE,
                    dataRestoreError = DataRestoreUiError.ERROR_NONE,
                )
            )
        whenever(migrationViewModel.migrationState).thenReturn(migrationStateLiveData)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowFitness)
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions =
                        listOf(READ_STEPS, WRITE_DISTANCE).map {
                            fromPermissionString(it) as FitnessPermission
                        },
                    historyGranted = false,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(FitnessPermission.fromPermissionStringOrNull(READ_STEPS)!!))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(false) }

        val permissions = arrayOf(READ_STEPS, WRITE_DISTANCE)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            scenario.onActivity { migrationStateLiveData.value = migrationInProgressState }

            onView(withText(R.string.migration_in_progress_permissions_dialog_title))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.migration_in_progress_permissions_dialog_content,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_in_progress_permissions_dialog_button_got_it))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_CONTAINER)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_BUTTON)

            onView(withText(R.string.migration_in_progress_permissions_dialog_button_got_it))
                .inRoot(isDialog())
                .perform(click())
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_BUTTON)

            ActivityScenarioUtils.waitForActivityToFinish(scenario)
        }
    }

    @Test
    fun whenRestoreInProgress_showsRestoreInProgressDialog() = runTest {
        val migrationStateLiveData = MutableLiveData<MigrationViewModel.MigrationFragmentState>()
        val restoreInProgressState =
            WithData(
                MigrationRestoreState(
                    migrationUiState = MigrationUiState.IDLE,
                    dataRestoreState = DataRestoreUiState.IN_PROGRESS,
                    dataRestoreError = DataRestoreUiError.ERROR_NONE,
                )
            )
        whenever(migrationViewModel.migrationState).thenReturn(migrationStateLiveData)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowFitness)
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions =
                        listOf(READ_STEPS, WRITE_DISTANCE).map {
                            fromPermissionString(it) as FitnessPermission
                        },
                    historyGranted = false,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(FitnessPermission.fromPermissionStringOrNull(READ_STEPS)!!))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(false) }

        val permissions = arrayOf(READ_STEPS, WRITE_DISTANCE)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            scenario.onActivity { migrationStateLiveData.value = restoreInProgressState }

            onView(withText(R.string.data_restore_in_progress_dialog_title))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.data_restore_in_progress_content))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.data_restore_in_progress_dialog_button))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_CONTAINER)
            verify(healthConnectLogger)
                .logImpression(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_BUTTON)

            onView(withText(R.string.data_restore_in_progress_dialog_button))
                .inRoot(isDialog())
                .perform(click())
            verify(healthConnectLogger)
                .logInteraction(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_BUTTON)

            ActivityScenarioUtils.waitForActivityToFinish(scenario)
        }
    }

    @Test
    fun whenMigrationPending_showsMigrationPendingDialog() = runTest {
        val migrationStateLiveData = MutableLiveData<MigrationViewModel.MigrationFragmentState>()
        val migrationPendingState =
            WithData(
                MigrationRestoreState(
                    migrationUiState = MigrationUiState.APP_UPGRADE_REQUIRED,
                    dataRestoreState = DataRestoreUiState.IDLE,
                    dataRestoreError = DataRestoreUiError.ERROR_NONE,
                )
            )
        whenever(migrationViewModel.migrationState).thenReturn(migrationStateLiveData)
        whenever(viewModel.permissionsActivityState).then {
            MutableLiveData(PermissionsActivityState.ShowFitness)
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions =
                        listOf(READ_STEPS, WRITE_DISTANCE).map {
                            fromPermissionString(it) as FitnessPermission
                        },
                    historyGranted = false,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(FitnessPermission.fromPermissionStringOrNull(READ_STEPS)!!))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(false) }

        val permissions = arrayOf(READ_STEPS, WRITE_DISTANCE)
        val startActivityIntent = getPermissionScreenIntent(permissions)

        launchActivityForResult<PermissionsActivity>(startActivityIntent).use { scenario ->
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            scenario.onActivity { migrationStateLiveData.value = migrationPendingState }

            onView(
                    withText(
                        context.getString(
                            R.string.migration_pending_permissions_dialog_content,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_pending_permissions_dialog_button_start_integration))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_pending_permissions_dialog_button_continue))
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CONTAINER)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CONTINUE_BUTTON)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CANCEL_BUTTON)

            onView(withText(R.string.migration_pending_permissions_dialog_button_continue))
                .inRoot(isDialog())
                .perform(click())
            onView(withText(R.string.migration_pending_permissions_dialog_button_continue))
                .check(doesNotExist())
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_PENDING_DIALOG_CONTINUE_BUTTON)
        }
    }

    private fun fromPermissionString(permission: String): HealthPermission =
        fromPermissionStringOrNull(permission)!!

    private fun getPermissionScreenIntent(permissions: Array<String>): Intent =
        Intent.makeMainActivity(ComponentName(context, PermissionsActivity::class.java))
            .putExtra(EXTRA_REQUEST_PERMISSIONS_NAMES, permissions)
            .putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
            .addFlags(FLAG_ACTIVITY_NEW_TASK)
            .addFlags(FLAG_ACTIVITY_CLEAR_TASK)
}
