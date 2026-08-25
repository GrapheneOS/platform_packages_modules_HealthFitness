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
package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.content.Context
import android.content.Intent
import android.content.Intent.*
import android.os.Bundle
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.preference.PreferenceCategory
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.isNotEnabled
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel.RevokeAllState.NotStarted
import com.android.healthconnect.controller.permissions.app.CombinedPermissionsFragment
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.shared.Constants.EXTRA_APP_NAME
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.logging.AppAccessElement
import com.android.healthconnect.controller.utils.logging.CombinedAppAccessElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CombinedPermissionsFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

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
        whenever(viewModel.atLeastOneHealthPermissionGranted).then { MediatorLiveData(true) }
        whenever(viewModel.revokeAllHealthPermissionsState).then { MutableLiveData(NotStarted) }
        Intents.init()
    }

    @After
    fun teardown() {
        reset(healthConnectLogger)
        Intents.release()
    }

    @Test
    fun correctNumberOfPreferences_withoutAdditionalAccess() {
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as CombinedPermissionsFragment
                    val managePermissions =
                        fragment.preferenceScreen.findPreference("manage_permissions")
                            as PreferenceCategory?
                    val manageApp =
                        fragment.preferenceScreen.findPreference("manage_app")
                            as PreferenceCategory?
                    assertThat(managePermissions?.preferenceCount).isEqualTo(2)
                    assertThat(manageApp?.preferenceCount).isEqualTo(2)

                    verify(healthConnectLogger, atLeast(1))
                        .setPageId(PageName.COMBINED_APP_ACCESS_PAGE)
                    verify(healthConnectLogger).logPageImpression()
                    verify(healthConnectLogger)
                        .logImpression(CombinedAppAccessElement.FITNESS_PERMISSIONS_BUTTON)
                    verify(healthConnectLogger)
                        .logImpression(CombinedAppAccessElement.MEDICAL_PERMISSIONS_BUTTON)
                }
            }
    }

    @Test
    fun correctNumberOfPreferences_withAdditionalAccess() {
        val validState =
            AdditionalAccessViewModel.State(
                exerciseRoutePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionUIState = PermissionUiState.ASK_EVERY_TIME,
            )
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(validState)
        }
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use { scenario ->
                scenario.onActivity { activity: TestActivity ->
                    val fragment =
                        activity.supportFragmentManager.findFragmentById(android.R.id.content)
                            as CombinedPermissionsFragment
                    val managePermissions =
                        fragment.preferenceScreen.findPreference("manage_permissions")
                            as PreferenceCategory?
                    val manageApp =
                        fragment.preferenceScreen.findPreference("manage_app")
                            as PreferenceCategory?
                    assertThat(managePermissions?.preferenceCount).isEqualTo(3)
                    assertThat(manageApp?.preferenceCount).isEqualTo(2)
                }
            }
    }

    @Test
    fun correctStringsDisplayed_withoutAdditionalAccess() {
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
                onView(withText(R.string.permissions_header)).check(matches(isDisplayed()))
                onView(withText(R.string.fitness_permissions))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.fitness_permissions_summary))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.medical_permissions))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.medical_permissions_summary))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.additional_access_label)).check(doesNotExist())
                onView(withText(R.string.additional_access_summary)).check(doesNotExist())
                onView(withText(R.string.manage_permissions_manage_app_header))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.see_app_data))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isEnabled()))
            }
    }

    @Test
    fun footer_isDisplayed() {
        whenever(healthPermissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)
        whenever(healthPermissionReader.getApplicationRationaleIntent(TEST_APP_PACKAGE_NAME))
            .thenReturn(Intent())

        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                val footer =
                    "${context.getString(R.string.other_android_permissions)}\n\n${context.getString(R.string.manage_permissions_rationale, TEST_APP_NAME)}"
                onIdle()
                onView(withText(footer)).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.manage_permissions_learn_more))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger).logImpression(AppAccessElement.PRIVACY_POLICY_LINK)
            }
    }

    @Test
    fun additionalAccessState_notValid_hidesAdditionalAccess() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(AdditionalAccessViewModel.State())
        }

        launchFragment<CombinedPermissionsFragment>(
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

        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(R.string.additional_access_label))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.additional_access_summary))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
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

        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(R.string.additional_access_label))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                onView(withText(R.string.additional_access_summary))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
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

        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.combinedPermissionsFragment)
                Navigation.setViewNavController(requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.additional_access_label))
                    .perform(scrollTo())
                    .perform(click())

                onIdle()
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.additionalAccessFragment)
                verify(healthConnectLogger)
                    .logInteraction(AppAccessElement.ADDITIONAL_ACCESS_BUTTON)
            }
    }

    @Test
    fun fitnessPermissions_navigatesToFitnessAppFragment() {
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.combinedPermissionsFragment)
                Navigation.setViewNavController(requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.fitness_permissions)).perform(scrollTo()).perform(click())

                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.fitnessAppFragment)
            }
    }

    @Test
    fun medicalPermissions_navigatesToMedicalAppFragment() {
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            ) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.combinedPermissionsFragment)
                Navigation.setViewNavController(requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.medical_permissions)).perform(scrollTo()).perform(click())

                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.medicalAppFragment)
            }
    }

    @Test
    fun noHealthPermissionsGranted_removeAccessButtonDisabled() {
        whenever(viewModel.atLeastOneHealthPermissionGranted).then { MediatorLiveData(false) }

        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isNotEnabled()))
            }
    }

    @Test
    fun removeAccessButton_withAdditionalPermissions_showsConfirmationDialog() {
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
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                onView(withText(R.string.remove_access_for_this_app))
                    .perform(scrollTo())
                    .check(matches(isDisplayed()))
                verify(healthConnectLogger)
                    .logImpression(CombinedAppAccessElement.REMOVE_ALL_PERMISSIONS_BUTTON)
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
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun removeAccessButton_withBackgroundPermission_showsConfirmationDialog() {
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
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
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
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun removeAccessButton_withHistoricReadPermission_showsConfirmationDialog() {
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
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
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
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun removeAccessButton_noAdditionalPermissions_showsConfirmationDialog() {
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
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
                    .check(matches(isDisplayed()))
            }
    }

    @Test
    fun removeAccessButton_confirmationDialogWithCheckbox_remainsAfterRotation() {
        whenever(viewModel.revokeAllShouldIncludeBackground()).thenReturn(false)
        whenever(viewModel.revokeAllShouldIncludePastData()).thenReturn(false)
        whenever(viewModel.medicalPermissions).then {
            MutableLiveData(
                listOf(HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA))
            )
        }
        launchFragment<CombinedPermissionsFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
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
                    .check(matches(isDisplayed()))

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
                    .check(matches(isDisplayed()))
            }
    }
}
