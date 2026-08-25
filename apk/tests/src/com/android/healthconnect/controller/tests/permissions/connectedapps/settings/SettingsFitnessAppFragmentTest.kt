/**
 * Copyright (C) 2022 The Android Open Source Project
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
import android.content.pm.ActivityInfo
import android.health.connect.HealthConnectManager
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissions.READ_DISTANCE
import android.health.connect.HealthPermissions.READ_STEPS
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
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
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.DisableExerciseRouteDialogEvent
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.RevokeAllState
import com.android.healthconnect.controller.permissions.app.SettingsFitnessAppFragment
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HYDRATION
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType.READ
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType.WRITE
import com.android.healthconnect.controller.permissions.request.PermissionGroupKey
import com.android.healthconnect.controller.shared.Constants.EXTRA_APP_NAME
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.uppercaseTitle
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.preference.HealthToggleExpandablePreference
import com.android.healthconnect.controller.tests.utils.ActivityScenarioUtils
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.clickOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.clickSwitchOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.scrollToBottomOfPreferenceScreen
import com.android.healthconnect.controller.tests.utils.scrollToText
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.logging.DataRestoreElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.MigrationElement
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.logging.PermissionsElement
import com.android.healthconnect.controller.utils.logging.UIAction
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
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
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@UninstallModules(com.android.healthconnect.controller.service.HealthManagerModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SettingsFitnessAppFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @BindValue val healthConnectManager: android.health.connect.HealthConnectManager = mock()
    @BindValue val viewModel: AppPermissionViewModel = mock()
    @BindValue val migrationViewModel: MigrationViewModel = mock()
    @BindValue val additionalAccessViewModel: AdditionalAccessViewModel = mock()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue
    val healthPermissionReader: com.android.healthconnect.controller.shared.HealthPermissionReader =
        mock()

    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context

    @Before
    fun setup() = runTest {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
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
        val accessDate = Instant.parse("2022-10-20T18:40:13.00Z")
        whenever(viewModel.loadAccessDate(Mockito.anyString())).thenReturn(accessDate)
        whenever(viewModel.showDisableExerciseRouteEvent)
            .thenReturn(MediatorLiveData(DisableExerciseRouteDialogEvent()))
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
        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()))
        }
        whenever(viewModel.isPackageSupported(any())).then { false }
    }

    @After
    fun tearDown() {
        reset(healthConnectLogger)
    }

    @Test
    fun fragment_starts() = runTest {
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                onView(withText(R.string.request_permissions_allow_all))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_read_header))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_write_header))
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun fragmentStarts_logPageImpression() = runTest {
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                verify(healthConnectLogger, atLeast(1)).setPageId(PageName.MANAGE_PERMISSIONS_PAGE)
                verify(healthConnectLogger).logPageImpression()
                verify(healthConnectLogger).logImpression(PermissionsElement.ALLOW_ALL_SWITCH)
                verify(healthConnectLogger, times(2))
                    .logImpression(PermissionsElement.PERMISSION_SWITCH)
            }
    }

    @Test
    fun doesNotShowWriteHeader_whenNoWritePermissions() = runTest {
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(readPermission)) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(readPermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                onView(withText(R.string.request_permissions_allow_all))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_read_header))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_write_header)).check(doesNotExist())
            }
    }

    @Test
    fun doesNotShowReadHeader_whenNoReadPermissions() = runTest {
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(writePermission)) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                onView(withText(R.string.request_permissions_allow_all))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_read_header)).check(doesNotExist())
                onView(withText(R.string.manage_permissions_write_header))
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleOnAllowAll_togglesAllPermissionsOn() = runTest {
        val readStepsPermission = FitnessPermission(STEPS, READ)
        val writeSleepPermission = FitnessPermission(FitnessPermissionType.SLEEP, WRITE)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(readStepsPermission, writeSleepPermission))
        }
        whenever(viewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.request_permissions_allow_all)).perform(click())

                verify(healthConnectLogger)
                    .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_ON)
            }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleOnAllowAll_togglesAllPermissionsOn_withReaderImprovements() = runTest {
        val readStepsPermission = FitnessPermission(STEPS, READ)
        val writeSleepPermission = FitnessPermission(FitnessPermissionType.SLEEP, WRITE)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(readStepsPermission, writeSleepPermission))
        }
        whenever(viewModel.grantAllFitness(any())).thenReturn(true)

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withText(R.string.request_permissions_allow_all)).perform(click())

                verify(healthConnectLogger)
                    .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_ON)

                verify(viewModel).grantAllFitness(eq(TEST_APP_PACKAGE_NAME))
            }
    }

    @Test
    fun toggleOffAllowAll_togglesAllPermissionsOff() = runTest {
        val readStepsPermission = FitnessPermission(STEPS, READ)
        val writeSleepPermission = FitnessPermission(FitnessPermissionType.SLEEP, WRITE)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(readStepsPermission, writeSleepPermission))
        }
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(emptyList<MedicalPermission>())
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(readStepsPermission, writeSleepPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(R.string.request_permissions_allow_all)).perform(click())

                verify(healthConnectLogger)
                    .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_OFF)
            }
    }

    @Test
    fun unsupportedPackage_doesNotShowFooter() = runTest {
        val readStepsPermission = FitnessPermission(STEPS, READ)
        val writeSleepPermission = FitnessPermission(FitnessPermissionType.SLEEP, WRITE)

        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(readStepsPermission, writeSleepPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writeSleepPermission, readStepsPermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { false }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                val footerText =
                    context.getString(
                        R.string.manage_permissions_time_frame,
                        TEST_APP_NAME,
                        "October 20, 2022",
                    ) +
                        "\n\n" +
                        context.getString(R.string.manage_permissions_rationale, TEST_APP_NAME)

                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(RecyclerViewActions.scrollToLastPosition<RecyclerView.ViewHolder>())
                onView(withText(footerText)).check(doesNotExist())
                onView(withText(R.string.manage_permissions_learn_more)).check(doesNotExist())
            }
    }

    @Test
    fun supportedPackage_whenNoHistoryRead_showsFooterWithGrantTime() = runTest {
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                val footerText =
                    context.getString(
                        R.string.manage_permissions_time_frame,
                        TEST_APP_NAME,
                        "October 20, 2022",
                    ) +
                        "\n\n" +
                        context.getString(R.string.manage_permissions_rationale, TEST_APP_NAME)

                scrollToBottomOfPreferenceScreen()
                onView(withText(footerText)).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_learn_more))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun supportedPackage_whenHistoryRead_showsFooterWithoutGrantTime() = runTest {
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
                scenario.onActivity { activity ->
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }

                val footerText =
                    context.getString(
                        R.string.manage_permissions_time_frame,
                        TEST_APP_NAME,
                        "October 20, 2022",
                    ) +
                        "\n\n" +
                        context.getString(R.string.manage_permissions_rationale, TEST_APP_NAME)

                scrollToBottomOfPreferenceScreen()
                onView(withText(footerText)).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_learn_more))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun additionalAccessState_notValid_hidesAdditionalAccess() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(AdditionalAccessViewModel.State())
        }

        launchFragment<SettingsFitnessAppFragment>(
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

        launchFragment<SettingsFitnessAppFragment>(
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

        launchFragment<SettingsFitnessAppFragment>(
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

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            ) {
                navHostController.setGraph(R.navigation.settings_nav_graph)
                navHostController.setCurrentDestination(R.id.settingsFitnessAppFragment)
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
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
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
                onView(
                        withText(
                            R.string.migration_pending_permissions_dialog_button_start_integration
                        )
                    )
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
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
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
        val writePermission = FitnessPermission(FitnessPermissionType.EXERCISE, WRITE)
        val readPermission = FitnessPermission(FitnessPermissionType.DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission))
        }
        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use { scenario ->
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
    fun displaysGroupedPermissions() = runTest {
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                // Activity category was marked expanded in the test Setup
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(
                        RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                            hasDescendant(withText(STEPS.upperCaseLabel()))
                        )
                    )
                onView(withText(STEPS.upperCaseLabel())).check(matches(isDisplayed()))

                lateinit var expandablePreference: HealthToggleExpandablePreference
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as SettingsFitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // Now expand Nutrition category (write permissions)
                clickOnRecyclerViewItemWithText(HealthDataCategory.NUTRITION.uppercaseTitle())
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(
                        RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                            hasDescendant(withText(HYDRATION.upperCaseLabel()))
                        )
                    )
                onView(withText(HYDRATION.upperCaseLabel())).check(matches(isDisplayed()))
            }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun togglePermissionInCategory_updatesViewModel() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())

                verify(viewModel)
                    .updatePermission(TEST_APP_PACKAGE_NAME, stepsPermission, grant = true)
            }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun togglePermissionInCategory_updatesViewModel_withPermissionImprovements() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.updateFitnessPermissions(any(), any(), any())).thenReturn(true)

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())

                verify(viewModel)
                    .updateFitnessPermissions(
                        eq(TEST_APP_PACKAGE_NAME),
                        eq(listOf(stepsPermission)),
                        eq(true),
                    )
            }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleCategorySwitch_updatesViewModel() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickSwitchOnRecyclerViewItemWithText(HealthDataCategory.ACTIVITY.uppercaseTitle())

                verify(viewModel)
                    .updatePermissions(TEST_APP_PACKAGE_NAME, listOf(stepsPermission), grant = true)
            }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleCategorySwitch_updatesViewModel_withPermissionImprovements() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickSwitchOnRecyclerViewItemWithText(HealthDataCategory.ACTIVITY.uppercaseTitle())

                verify(viewModel)
                    .updateFitnessPermissions(
                        eq(TEST_APP_PACKAGE_NAME),
                        eq(listOf(stepsPermission)),
                        eq(true),
                    )
            }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_partialPermissionsGranted() =
        runTest {
            val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
            val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
            whenever(viewModel.fitnessPermissions).then {
                MutableLiveData(listOf(stepsPermission, distancePermission))
            }

            whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
                MutableLiveData(
                    setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString())
                )
            }

            whenever(viewModel.grantedFitnessPermissions).then {
                MutableLiveData(setOf(stepsPermission))
            }

            launchFragment<SettingsFitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    val text = context.getString(R.string.app_permissions_granted_summary, 1, 2)
                    scrollToText(text)
                    onView(withText(text)).check(matches(isDisplayed()))
                }
        }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_allPermissionsGranted() =
        runTest {
            val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
            val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
            whenever(viewModel.fitnessPermissions).then {
                MutableLiveData(listOf(stepsPermission, distancePermission))
            }

            whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
                MutableLiveData(
                    setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString())
                )
            }

            whenever(viewModel.grantedFitnessPermissions).then {
                MutableLiveData(setOf(stepsPermission, distancePermission))
            }

            launchFragment<SettingsFitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    val text = context.getString(R.string.app_permissions_granted_summary, 2, 2)
                    scrollToText(text)
                    onView(withText(text)).check(matches(isDisplayed()))
                }
        }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_zeroPermissionsGranted() =
        runTest {
            val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
            val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
            whenever(viewModel.fitnessPermissions).then {
                MutableLiveData(listOf(stepsPermission, distancePermission))
            }

            whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
                MutableLiveData(
                    setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString())
                )
            }

            whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData<Set<String>>() }

            launchFragment<SettingsFitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    val text = context.getString(R.string.app_permissions_granted_summary, 0, 2)
                    scrollToText(text)
                    onView(withText(text)).check(matches(isDisplayed()))
                }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleIndividualPermission_updatesParentSwitchState() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        val activityPermissions = listOf(stepsPermission, distancePermission)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(activityPermissions) }

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                lateinit var expandablePreference: HealthToggleExpandablePreference
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as SettingsFitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.isChecked).isFalse()

                // 1. Click "Steps" to turn it on
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())
                assertThat(expandablePreference.isChecked).isFalse()

                // 2. Click "Distance" to turn it on
                clickOnRecyclerViewItemWithText(DISTANCE.upperCaseLabel())
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // 3. Click "Steps" to turn it off again
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())
                assertThat(expandablePreference.isChecked).isFalse()
            }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleIndividualPermission_updatesParentSwitchState_withReaderImprovements() = runTest {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        val activityPermissions = listOf(stepsPermission, distancePermission)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(activityPermissions) }
        whenever(viewModel.updateFitnessPermissions(any(), any(), any())).thenReturn(true)

        launchFragment<SettingsFitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                lateinit var expandablePreference: HealthToggleExpandablePreference
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as SettingsFitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.isChecked).isFalse()

                // 1. Click "Steps" to turn it on
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())
                assertThat(expandablePreference.isChecked).isFalse()

                // 2. Click "Distance" to turn it on
                clickOnRecyclerViewItemWithText(DISTANCE.upperCaseLabel())
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // 3. Click "Steps" to turn it off again
                clickOnRecyclerViewItemWithText(STEPS.upperCaseLabel())
                assertThat(expandablePreference.isChecked).isFalse()

                verify(viewModel, times(3)).updateFitnessPermissions(any(), any(), any())
            }
    }
}
