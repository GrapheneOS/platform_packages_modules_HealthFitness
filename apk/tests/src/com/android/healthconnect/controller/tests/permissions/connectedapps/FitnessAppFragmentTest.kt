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
package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.content.Context
import android.content.Intent
import android.content.Intent.*
import android.health.connect.HealthConnectManager
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissions.READ_DISTANCE
import android.health.connect.HealthPermissions.READ_STEPS
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.preference.PreferenceCategory
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.contrib.RecyclerViewActions.scrollToLastPosition
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.RevokeAllState.NotStarted
import com.android.healthconnect.controller.permissions.app.FitnessAppFragment
import com.android.healthconnect.controller.permissions.app.HealthPermissionStatus
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.EXERCISE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HYDRATION
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType.READ
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType.WRITE
import com.android.healthconnect.controller.permissions.request.PermissionGroupKey
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.Constants.EXTRA_APP_NAME
import com.android.healthconnect.controller.shared.Constants.SHOW_MANAGE_APP_SECTION
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.preference.HealthMainSwitchPreference
import com.android.healthconnect.controller.shared.preference.HealthPreferenceFragment
import com.android.healthconnect.controller.shared.preference.HealthToggleExpandablePreference
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.clickOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.clickSwitchOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.scrollToBottomOfPreferenceScreen
import com.android.healthconnect.controller.tests.utils.scrollToText
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.logging.AppAccessElement
import com.android.healthconnect.controller.utils.logging.DisconnectAppDialogElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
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
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.anyString
import org.mockito.Mockito.reset
import org.mockito.Mockito.verify
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@HiltAndroidTest
@UninstallModules(HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
class FitnessAppFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val manager: HealthConnectManager = mock()

    @BindValue val viewModel: AppPermissionViewModel = mock()

    @BindValue val healthConnectLogger: HealthConnectLogger = mock()

    @BindValue val healthPermissionReader: HealthPermissionReader = mock()

    @BindValue val additionalAccessViewModel: AdditionalAccessViewModel = mock()
    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        navHostController = TestNavHostController(context)
        hiltRule.inject()

        whenever(viewModel.revokeAllHealthPermissionsState).then { MutableLiveData(NotStarted) }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }
        whenever(viewModel.atLeastOneFitnessPermissionGranted).then { MediatorLiveData(true) }
        whenever(viewModel.showDisableExerciseRouteEvent)
            .thenReturn(MediatorLiveData(AppPermissionViewModel.DisableExerciseRouteDialogEvent()))
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(emptySet<FitnessPermission>())
        }
        val accessDate = Instant.parse("2022-10-20T18:40:13.00Z")
        whenever(viewModel.loadAccessDate(anyString())).thenReturn(accessDate)
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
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
        whenever(viewModel.lastReadPermissionDisconnected).then { MutableLiveData(false) }
        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()))
        }

        Intents.init()
    }

    @After
    fun teardown() {
        reset(healthConnectLogger)
        reset(viewModel)
        reset(additionalAccessViewModel)
        reset(healthPermissionReader)
        Intents.release()
    }

    @Test
    fun test_noPermissions() {
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf<HealthPermissionStatus>())
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment = getFragment(activity)
                    val readCategory = getPreferenceCategory(fragment, "read_permission_category")

                    val writeCategory = getPreferenceCategory(fragment, "write_permission_category")
                    assertThat(readCategory?.preferenceCount).isEqualTo(0)
                    assertThat(writeCategory?.preferenceCount).isEqualTo(0)
                }
            }
    }

    @Test
    fun test_readPermission() {
        val permission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(permission)) }
        whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData(setOf(permission)) }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment = getFragment(activity)
                    val readCategory = getPreferenceCategory(fragment, "read_permission_category")

                    val writeCategory = getPreferenceCategory(fragment, "write_permission_category")
                    assertThat(readCategory?.preferenceCount).isEqualTo(1)
                    assertThat(writeCategory?.preferenceCount).isEqualTo(0)
                }

                onView(withText("Distance")).check(matches(isDisplayed()))
            }
    }

    @Test
    fun test_allowAllToggleOn_whenAllPermissionsOn() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment = getFragment(activity)
                    val mainSwitchPreference =
                        fragment.preferenceScreen.findPreference("allow_all_preference")
                            as HealthMainSwitchPreference?

                    assertThat(mainSwitchPreference?.isChecked).isTrue()
                }
                // TODO (b/325680041) investigate why not active
                verify(healthConnectLogger)
                    .logImpression(AppAccessElement.ALLOW_ALL_PERMISSIONS_SWITCH_INACTIVE)
            }
    }

    @Test
    fun test_allowAllToggleOff_whenAtLeastOnePermissionOff() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment = getFragment(activity)

                    val mainSwitchPreference =
                        fragment.preferenceScreen.findPreference("allow_all_preference")
                            as HealthMainSwitchPreference?

                    assertThat(mainSwitchPreference?.isChecked).isFalse()
                }
            }
    }

    @Test
    fun allowAll_toggleOff_withAdditional_andMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(true)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.disconnect_all_fitness_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_fitness_or_medical_and_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_fitness_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)

                verify(healthConnectLogger)
                    .logInteraction(
                        AppAccessElement.ALLOW_ALL_PERMISSIONS_SWITCH_ACTIVE,
                        UIAction.ACTION_TOGGLE_OFF,
                    )
            }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleOnAllowAll_togglesAllPermissionsOn() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                verify(healthConnectLogger)
                    .logInteraction(
                        AppAccessElement.ALLOW_ALL_PERMISSIONS_SWITCH_INACTIVE,
                        UIAction.ACTION_TOGGLE_ON,
                    )
            }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun toggleOnAllowAll_togglesAllPermissionsOn_withReaderImprovements() = runTest {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.updateFitnessPermissions(any(), any(), any())).thenReturn(true)
        whenever(viewModel.grantAllFitness(any())).thenReturn(true)

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                verify(healthConnectLogger)
                    .logInteraction(
                        AppAccessElement.ALLOW_ALL_PERMISSIONS_SWITCH_INACTIVE,
                        UIAction.ACTION_TOGGLE_ON,
                    )
            }
    }

    @Test
    fun allowAll_toggleOff_withBackground_andMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.disconnect_all_fitness_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_fitness_or_medical_and_background_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_fitness_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    fun allowAll_toggleOff_withPastData_andMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(true)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.disconnect_all_fitness_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_fitness_or_medical_and_historical_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_fitness_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    fun allowAll_toggleOff_withAdditional_andNoMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(true)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData<List<HealthPermission.MedicalPermission>>(emptyList())
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.permissions_disconnect_dialog_title))
                    .inRoot(RootMatchers.isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_message_combined,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    fun allowAll_toggleOff_noAdditional_andMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.disconnect_all_fitness_permissions_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string
                                    .disconnect_all_fitness_or_medical_no_additional_permissions_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.disconnect_all_fitness_permissions_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    fun allowAll_toggleOff_withBackground_andNoMedicalPermissions_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(true)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData<List<HealthPermission.MedicalPermission>>(emptyList())
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.permissions_disconnect_dialog_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_message_background,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    fun allowAll_toggleOff_noAdditional_andNoMedical_showsDisconnectDialog() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeFitnessShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeFitnessShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData<List<HealthPermission.MedicalPermission>>(emptyList())
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withText(R.string.permissions_disconnect_dialog_title))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_message,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            context.getString(
                                R.string.permissions_disconnect_dialog_checkbox,
                                TEST_APP_NAME,
                            )
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONTAINER)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CANCEL_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logImpression(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX)
            }
    }

    @Test
    @Ignore("b/369796531 - unignore when more tests added")
    fun allowAll_toggleOff_deleteDataSelected_onDialogRemoveAllClicked_deleteIsCalled() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText("Allow all")).perform(click())

                onView(withId(R.id.dialog_checkbox)).perform(click())
                onView(withText("Remove all")).perform(click())
                verify(healthConnectLogger)
                    .logInteraction(DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_CONFIRM_BUTTON)
                verify(healthConnectLogger)
                    .logInteraction(
                        DisconnectAppDialogElement.DISCONNECT_APP_DIALOG_DELETE_CHECKBOX
                    )

                verify(viewModel).deleteAppData(eq(TEST_APP_PACKAGE_NAME), eq(TEST_APP_NAME))
            }
    }

    @Test
    fun footerWithGrantTime_whenNoHistoryRead_isDisplayed() {
        val permission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(permission)) }
        whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData(setOf(permission)) }
        whenever(healthPermissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)
        whenever(healthPermissionReader.getApplicationRationaleIntent(TEST_APP_PACKAGE_NAME))
            .thenReturn(Intent())
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                scrollToBottomOfPreferenceScreen()
                onView(
                        withText(
                            "$TEST_APP_NAME can read data added after October 20, 2022" +
                                "\n\n" +
                                "To manage other Android permissions this app can " +
                                "access, go to Settings > Apps" +
                                "\n\n" +
                                "You can learn how $TEST_APP_NAME handles your data in the developer's privacy policy"
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText("Read privacy policy"))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.PRIVACY_POLICY_LINK)
            }
    }

    @Test
    fun footerWithGrantTime_whenHistoryRead_isNotDisplayed() {
        val permission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(permission)) }
        whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData(setOf(permission)) }
        whenever(healthPermissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)
        whenever(healthPermissionReader.getApplicationRationaleIntent(TEST_APP_PACKAGE_NAME))
            .thenReturn(Intent())
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(
                AdditionalAccessViewModel.State(
                    historyReadUIState =
                        AdditionalAccessViewModel.AdditionalPermissionState(
                            isDeclared = true,
                            isEnabled = false,
                            isGranted = false,
                        )
                )
            )
        }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onIdle()
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
                onIdle()
                onView(
                        withText(
                            "To manage other Android permissions this app can " +
                                "access, go to Settings > Apps" +
                                "\n\n" +
                                "You can learn how $TEST_APP_NAME handles your data in the developer's privacy policy"
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(withText("Read privacy policy")).check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.PRIVACY_POLICY_LINK)
            }
    }

    @Test
    fun footerWithoutGrantTime_isDisplayed() {
        val permission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(permission)) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData<Set<FitnessPermission>>(setOf())
        }
        whenever(viewModel.atLeastOneFitnessPermissionGranted).then { MediatorLiveData(false) }
        whenever(healthPermissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)
        whenever(healthPermissionReader.getApplicationRationaleIntent(TEST_APP_PACKAGE_NAME))
            .thenReturn(Intent())
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onIdle()
                scrollToBottomOfPreferenceScreen()
                onView(
                        withText(
                            "To manage other Android permissions this app can " +
                                "access, go to Settings > Apps" +
                                "\n\n" +
                                "You can learn how $TEST_APP_NAME handles your data in the developer's privacy policy"
                        )
                    )
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText("Read privacy policy"))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.PRIVACY_POLICY_LINK)
            }
    }

    @Test
    @Ignore("b/353512381") // TODO(b/353512381): Unignore when not flaky.
    fun whenClickOnPrivacyPolicyLink_startsRationaleActivity() {
        val rationaleAction = "android.intent.action.VIEW_PERMISSION_USAGE"
        val permission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(listOf(permission)) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData<Set<FitnessPermission>>(setOf())
        }
        whenever(viewModel.atLeastOneFitnessPermissionGranted).then { MediatorLiveData(false) }
        whenever(healthPermissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)
        whenever(healthPermissionReader.getApplicationRationaleIntent(TEST_APP_PACKAGE_NAME))
            .thenReturn(Intent(rationaleAction))

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onIdle()
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
                onIdle()
                onView(
                        withText(
                            "To manage other Android permissions this app can " +
                                "access, go to Settings > Apps" +
                                "\n\n" +
                                "You can learn how $TEST_APP_NAME handles your data in the developer's privacy policy"
                        )
                    )
                    .check(matches(isDisplayed()))
                onView(withText("Read privacy policy")).check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.PRIVACY_POLICY_LINK)

                onView(withText("Read privacy policy")).perform(click())
                intended(hasAction(rationaleAction))
            }
    }

    @Test
    fun seeAppData_showManageAppSectionEnabled_isEnabled_buttonDisplayed() {

        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    putBoolean(SHOW_MANAGE_APP_SECTION, true)
                }
            )
            .use {
                scrollToBottomOfPreferenceScreen()
                onView(withText("See app data")).perform(scrollTo()).check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.SEE_APP_DATA_BUTTON)
                onView(withText("Delete app data")).check(doesNotExist())
            }
    }

    @Test
    fun seeAppData_hideManageAppPermissionEnabled_isEnabled_buttonDisplayed() {
        val writePermission = FitnessPermission(EXERCISE, WRITE)
        val readPermission = FitnessPermission(DISTANCE, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(writePermission, readPermission))
        }
        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(true) }
        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    putBoolean(SHOW_MANAGE_APP_SECTION, false)
                }
            )
            .use {
                onView(withText("Manage app")).check(doesNotExist())
                onView(withText("See app data")).check(doesNotExist())
            }
    }

    @Test
    fun additionalAccessState_notValid_hidesAdditionalAccess() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(AdditionalAccessViewModel.State())
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { onView(withText(R.string.additional_access_label)).check(doesNotExist()) }
    }

    @Test
    fun additionalAccessState_valid_showsAdditionalAccess() {
        val validState =
            AdditionalAccessViewModel.State(
                exerciseRoutePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onIdle()
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
                onIdle()
                onView(withText(R.string.additional_access_label)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun additionalAccessState_onlyOneAdditionalPermission_showsAdditionalAccess() {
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

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onIdle()
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
                onIdle()
                onView(withText(R.string.additional_access_label)).check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.ADDITIONAL_ACCESS_BUTTON)
            }
    }

    @Test
    fun additionalAccessState_onClick_navigatesToAdditionalAccessFragment() {
        val validState =
            AdditionalAccessViewModel.State(
                exerciseRoutePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.fitnessAppFragment)
                Navigation.setViewNavController(requireView(), navHostController)
            }
            .use {
                onIdle()
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
                onIdle()
                onView(withText(R.string.additional_access_label)).perform(click())

                onIdle()
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.additionalAccessFragment)
                verify(healthConnectLogger)
                    .logInteraction(AppAccessElement.ADDITIONAL_ACCESS_BUTTON)
            }
    }

    @Test
    fun displaysGroupedPermissions() {
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }
        launchFragment<FitnessAppFragment>(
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
                            hasDescendant(withText("Steps"))
                        )
                    )
                onView(withText("Steps")).check(matches(isDisplayed()))

                lateinit var expandablePreference: HealthToggleExpandablePreference
                scenario.onActivity { activity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as FitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // Now expand Nutrition category (write permissions)
                clickOnRecyclerViewItemWithText("Nutrition")
                onView(withId(androidx.preference.R.id.recycler_view))
                    .perform(
                        RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                            hasDescendant(withText("Hydration"))
                        )
                    )
                onView(withText("Hydration")).check(matches(isDisplayed()))
            }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_partialPermissionsGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(stepsPermission, distancePermission))
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()))
        }

        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(stepsPermission))
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                scrollToText("1 of 2 selected")
                onView(withText("1 of 2 selected")).check(matches(isDisplayed()))
            }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_allPermissionGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(stepsPermission, distancePermission))
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()))
        }

        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(stepsPermission, distancePermission))
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                scrollToText("2 of 2 selected")
                onView(withText("2 of 2 selected")).check(matches(isDisplayed()))
            }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_zeroPermissionGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(stepsPermission, distancePermission))
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(setOf(PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()))
        }

        whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData<Set<String>>() }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                scrollToText("0 of 2 selected")
                onView(withText("0 of 2 selected")).check(matches(isDisplayed()))
            }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun togglePermissionInCategory_updatesViewModel() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText("Steps")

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

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText("Steps")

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
    fun toggleCategorySwitch_updatesViewModel() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val writePermission = FitnessPermission(HYDRATION, WRITE)
        val readPermission = FitnessPermission(STEPS, READ)
        whenever(viewModel.fitnessPermissions).then {
            MutableLiveData(listOf(writePermission, readPermission))
        }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickSwitchOnRecyclerViewItemWithText("Activity")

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

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickSwitchOnRecyclerViewItemWithText("Activity")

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
    fun toggleIndividualPermission_updatesParentSwitchState() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        val activityPermissions = listOf(stepsPermission, distancePermission)
        whenever(viewModel.fitnessPermissions).then { MutableLiveData(activityPermissions) }

        launchFragment<FitnessAppFragment>(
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
                            as FitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.isChecked).isFalse()

                // 1. Click "Steps" to turn it on
                clickOnRecyclerViewItemWithText("Steps")
                assertThat(expandablePreference.isChecked).isFalse()

                // 2. Click "Distance" to turn it on
                clickOnRecyclerViewItemWithText("Distance")
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // 3. Click "Steps" to turn it off again
                clickOnRecyclerViewItemWithText("Steps")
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

        launchFragment<FitnessAppFragment>(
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
                            as FitnessAppFragment
                    expandablePreference =
                        fragment.preferenceScreen.findPreference(
                            PermissionGroupKey(READ, HealthDataCategory.ACTIVITY).toString()
                        )!!
                }
                assertThat(expandablePreference.isChecked).isFalse()

                // 1. Click "Steps" to turn it on
                clickOnRecyclerViewItemWithText("Steps")
                assertThat(expandablePreference.isChecked).isFalse()

                // 2. Click "Distance" to turn it on
                clickOnRecyclerViewItemWithText("Distance")
                assertThat(expandablePreference.mIsExpanded).isTrue()

                // 3. Click "Steps" to turn it off again
                clickOnRecyclerViewItemWithText("Steps")
                assertThat(expandablePreference.isChecked).isFalse()
            }
    }

    private fun getFragment(activity: TestActivity): HealthPreferenceFragment {
        return activity.supportFragmentManager.findFragmentById(android.R.id.content)
            as HealthPreferenceFragment
    }

    private fun getPreferenceCategory(
        fragment: HealthPreferenceFragment,
        id: String,
    ): PreferenceCategory? {
        return fragment.preferenceScreen.findPreference(id) as PreferenceCategory?
    }
}
