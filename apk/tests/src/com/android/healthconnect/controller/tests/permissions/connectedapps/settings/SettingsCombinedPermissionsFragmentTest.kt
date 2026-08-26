/*
 * Copyright (C) 2024 The Android Open Source Project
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
package com.android.healthconnect.controller.tests.permissions.connectedapps.settings

import android.content.Context
import android.content.Intent.EXTRA_PACKAGE_NAME
import android.health.connect.HealthConnectManager
import android.os.Bundle
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isNotEnabled
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.migration.MigrationViewModel
import com.android.healthconnect.controller.migration.api.MigrationRestoreState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiError
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.MigrationUiState
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.RevokeAllState
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.RevokeAllState.NotStarted
import com.android.healthconnect.controller.permissions.app.SettingsCombinedPermissionsFragment
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.utils.ActivityScenarioUtils
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.logging.DataRestoreElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.MigrationElement
import com.android.healthconnect.controller.utils.logging.PageName
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@UninstallModules(com.android.healthconnect.controller.service.HealthManagerModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SettingsCombinedPermissionsFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @BindValue val viewModel: AppPermissionViewModel = mock()
    @BindValue val migrationViewModel: MigrationViewModel = mock()
    @BindValue val additionalAccessViewModel: AdditionalAccessViewModel = mock()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue val healthConnectManager: android.health.connect.HealthConnectManager = mock()

    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context

    @Before
    fun setup() = runTest {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        hiltRule.inject()
        navHostController = TestNavHostController(context)

        whenever(viewModel.revokeAllHealthPermissionsState).then {
            MutableLiveData(RevokeAllState.NotStarted)
        }
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(emptyList<FitnessPermission>())
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(emptySet<FitnessPermission>())
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }
        whenever(viewModel.atLeastOneFitnessPermissionGranted).then { MediatorLiveData(true) }
        whenever(viewModel.atLeastOneHealthPermissionGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeAllHealthPermissionsState).then { MutableLiveData(NotStarted) }
        val accessDate = Instant.parse("2022-10-20T18:40:13.00Z")
        whenever(viewModel.loadAccessDate(Mockito.anyString())).thenReturn(accessDate)
        whenever(viewModel.appInfo).then {
            MutableLiveData(
                AppMetadata(
                    TEST_APP_PACKAGE_NAME,
                    TEST_APP_NAME,
                    context.getDrawable(R.drawable.health_connect_logo),
                )
            )
        }

        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(AdditionalAccessViewModel.State())
        }

        whenever(migrationViewModel.migrationState).then {
            MutableLiveData(
                MigrationViewModel.MigrationFragmentState.WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IDLE,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(viewModel.lastReadPermissionDisconnected).then { MutableLiveData(false) }
        whenever(viewModel.isPackageSupported(any())).then { false }
    }

    @After
    fun tearDown() {
        reset(healthConnectLogger)
    }

    @Test
    fun fragment_starts() = runTest {
        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        val validState =
            AdditionalAccessViewModel.State(
                backgroundReadUIState =
                    AdditionalAccessViewModel.AdditionalPermissionState(
                        isDeclared = true,
                        isEnabled = false,
                        isGranted = false,
                    )
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            ) {
                navHostController.setGraph(R.navigation.settings_nav_graph)
                navHostController.setCurrentDestination(R.id.settingsCombinedPermissionsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText("Permissions")).check(matches(isDisplayed()))
                onView(withText("Fitness and wellness")).check(matches(isDisplayed()))
                onView(withText("Exercise, sleep, nutrition and others"))
                    .check(matches(isDisplayed()))
                onView(withText("Medical records")).check(matches(isDisplayed()))
                onView(withText("Lab results, medications, vaccines and others"))
                    .check(matches(isDisplayed()))
                onView(withText("Additional access"))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText("Past data, background data"))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText("Manage app")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText("Remove access for this app"))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            "You can learn how Health Connect test app handles your data in the developer's privacy policy"
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun fragmentStarts_logPageImpression() = runTest {
        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        val validState =
            AdditionalAccessViewModel.State(
                backgroundReadUIState =
                    AdditionalAccessViewModel.AdditionalPermissionState(
                        isDeclared = true,
                        isEnabled = false,
                        isGranted = false,
                    )
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                verify(healthConnectLogger, atLeast(1))
                    .setPageId(PageName.SETTINGS_MANAGE_COMBINED_APP_PERMISSIONS_PAGE)
                verify(healthConnectLogger).logPageImpression()
            }
    }

    @Test
    fun additionalAccessState_notValid_hidesAdditionalAccess() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(AdditionalAccessViewModel.State())
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { onView(withText(R.string.additional_access_label)).check(doesNotExist()) }
    }

    @Test
    fun additionalAccessState_valid_showsAdditionalAccess() = runTest {
        val validState =
            AdditionalAccessViewModel.State(
                exerciseRoutePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.additional_access_label)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun additionalAccessState_onlyOneAdditionalPermission_showsAdditionalAccess() = runTest {
        val validState =
            AdditionalAccessViewModel.State(
                backgroundReadUIState =
                    AdditionalAccessViewModel.AdditionalPermissionState(
                        isDeclared = true,
                        isEnabled = false,
                        isGranted = false,
                    )
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.additional_access_label)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun additionalAccessState_onClick_navigatesToAdditionalAccessFragment() = runTest {
        val validState =
            AdditionalAccessViewModel.State(
                exerciseRoutePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            ) {
                navHostController.setGraph(R.navigation.settings_nav_graph)
                navHostController.setCurrentDestination(R.id.settingsCombinedPermissionsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.additional_access_label)).perform(click())

                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.additionalAccessFragment)
            }
    }

    @Test
    fun whenMigrationPending_showsMigrationPendingDialog() = runTest {
        whenever(migrationViewModel.migrationState).then {
            MutableLiveData(
                MigrationViewModel.MigrationFragmentState.WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.APP_UPGRADE_REQUIRED,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(
                        withText(
                            "Health Connect is ready to be integrated with your Android system. If you give $TEST_APP_NAME access now, some features may not work until integration is complete."
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Start integration"))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Continue")).inRoot(isDialog()).check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CONTINUE_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(MigrationElement.MIGRATION_PENDING_DIALOG_CANCEL_BUTTON)

                onView(withText("Continue")).inRoot(isDialog()).perform(click())
                onView(withText("Continue")).check(doesNotExist())
                verify(healthConnectLogger)
                    .logInteraction(MigrationElement.MIGRATION_PENDING_DIALOG_CONTINUE_BUTTON)
            }
    }

    @Test
    fun whenMigrationInProgress_showsMigrationInProgressDialog() = runTest {
        whenever(migrationViewModel.migrationState).then {
            MutableLiveData(
                MigrationViewModel.MigrationFragmentState.WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IN_PROGRESS,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                onView(
                        withText(
                            "Health Connect is being integrated with the Android system.\n\nYou'll get a notification when the process is complete and you can use $TEST_APP_NAME with Health Connect."
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Got it")).inRoot(isDialog()).check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_BUTTON)

                onView(withText("Got it")).inRoot(isDialog()).perform(click())
                verify(healthConnectLogger)
                    .logInteraction(MigrationElement.MIGRATION_IN_PROGRESS_DIALOG_BUTTON)

                ActivityScenarioUtils.waitForActivityToFinish(scenario)
            }
    }

    @Test
    fun whenRestoreInProgress_showsRestoreInProgressDialog() = runTest {
        whenever(migrationViewModel.migrationState).then {
            MutableLiveData(
                MigrationViewModel.MigrationFragmentState.WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IDLE,
                        dataRestoreState = DataRestoreUiState.IN_PROGRESS,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                onView(withText("Health Connect restore in progress"))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            "Health Connect is restoring data and permissions. This may take some time to complete."
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Got it")).inRoot(isDialog()).check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_BUTTON)

                onView(withText("Got it")).inRoot(isDialog()).perform(click())
                verify(healthConnectLogger)
                    .logInteraction(DataRestoreElement.RESTORE_IN_PROGRESS_DIALOG_BUTTON)

                ActivityScenarioUtils.waitForActivityToFinish(scenario)
            }
    }

    @Test
    fun noHealthPermissionsGranted_removeAccessButtonDisabled() = runTest {
        whenever(viewModel.atLeastOneHealthPermissionGranted).then { MediatorLiveData(false) }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isNotEnabled()))
            }
    }

    @Test
    fun removeAccessButton_withAdditionalPermissions_showsConfirmationDialog() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(
                AdditionalAccessViewModel.State(
                    backgroundReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = true,
                            isEnabled = true,
                            isGranted = true,
                        ),
                    historyReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = true,
                            isEnabled = true,
                            isGranted = true,
                        ),
                )
            )
        }
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(true)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .perform(click())

                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_and_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))
            }
    }

    @Test
    fun removeAccessButton_withBackgroundPermission_showsConfirmationDialog() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(
                AdditionalAccessViewModel.State(
                    backgroundReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = true,
                            isEnabled = true,
                            isGranted = true,
                        ),
                    historyReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = false,
                            isEnabled = false,
                            isGranted = false,
                        ),
                )
            )
        }
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .perform(click())

                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_and_background_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))
            }
    }

    @Test
    fun removeAccessButton_withHistoricReadPermission_showsConfirmationDialog() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(
                AdditionalAccessViewModel.State(
                    backgroundReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = false,
                            isEnabled = false,
                            isGranted = false,
                        ),
                    historyReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = true,
                            isEnabled = true,
                            isGranted = true,
                        ),
                )
            )
        }
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(true)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .perform(click())

                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_and_historical_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))
            }
    }

    @Test
    fun removeAccessButton_noAdditionalPermissions_showsConfirmationDialog() = runTest {
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .perform(click())

                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_no_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))
            }
    }

    @Test
    fun removeAccessButton_confirmationDialogNoCheckbox_remainsAfterRotation() = runTest {
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .perform(click())

                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_no_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))

                scenario.recreate()
                onView(withText(R.string.disconnect_all_health_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_health_no_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_health_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(not(isDisplayed())))
            }
    }

    @Test
    fun setupHeader_nullAppInfo_doesNotCrash() = runTest {
        whenever(viewModel.appInfo).then { MutableLiveData<AppMetadata?>(null) }
        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { onView(withText(TEST_APP_NAME)).check(doesNotExist()) }
    }

    @Test
    fun whenMigrationStateEmitsBeforeAppInfo_showsMigrationDialogOnceAppInfoLoads() = runTest {
        val appInfoLiveData = MutableLiveData<AppMetadata?>(null)
        whenever(viewModel.appInfo).then { appInfoLiveData }

        val migrationStateLiveData =
            MutableLiveData<MigrationViewModel.MigrationFragmentState>(
                MigrationViewModel.MigrationFragmentState.WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.APP_UPGRADE_REQUIRED,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        whenever(migrationViewModel.migrationState).then { migrationStateLiveData }

        val writePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.WRITE)
        val readPermission =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsCombinedPermissionsFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText("Start integration")).check(doesNotExist())

                appInfoLiveData.postValue(
                    AppMetadata(
                        TEST_APP_PACKAGE_NAME,
                        TEST_APP_NAME,
                        context.getDrawable(R.drawable.health_connect_logo),
                    )
                )

                onView(
                        withText(
                            "Health Connect is ready to be integrated with your Android system. If you give $TEST_APP_NAME access now, some features may not work until integration is complete."
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
            }
    }
}
