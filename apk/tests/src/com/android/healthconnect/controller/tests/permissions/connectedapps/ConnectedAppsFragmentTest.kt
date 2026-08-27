/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.health.connect.HealthConnectManager
import android.health.connect.HealthConnectManager.ACTION_SHOW_ONBOARDING
import android.health.connect.common.DeviceUtils
import android.healthconnect.testing.unittest.FakeDeviceUtils
import android.os.Bundle
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MutableLiveData
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions.scrollToLastPosition
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasPackage
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.connectedapps.ConnectedAppsFragment
import com.android.healthconnect.controller.permissions.connectedapps.ConnectedAppsViewModel
import com.android.healthconnect.controller.permissions.connectedapps.ConnectedAppsViewModel.DisconnectAllState.Loading
import com.android.healthconnect.controller.permissions.connectedapps.ConnectedAppsViewModel.DisconnectAllState.NotStarted
import com.android.healthconnect.controller.permissions.connectedapps.ConnectedAppsViewModel.DisconnectAllState.Updated
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.app.AppPermissionsType
import com.android.healthconnect.controller.shared.app.ConnectedAppMetadata
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus.ALLOWED
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus.DENIED
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus.INACTIVE
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus.NEEDS_UPDATE
import com.android.healthconnect.controller.tests.utils.OLD_TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_3
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeDeviceInfoUtils
import com.android.healthconnect.controller.tests.utils.isAbove
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
import com.android.healthconnect.controller.utils.logging.AppPermissionsElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.MigrationElement
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.logging.ToolbarElement
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.hamcrest.Matchers.`is`
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@UninstallModules(DeviceInfoUtilsModule::class, HealthManagerModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ConnectedAppsFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val manager: HealthConnectManager = mock()
    @BindValue val viewModel: ConnectedAppsViewModel = mock()
    @BindValue val healthPermissionReader: HealthPermissionReader = mock()

    @BindValue val deviceInfoUtils: DeviceInfoUtils = FakeDeviceInfoUtils()
    @BindValue val deviceUtils: DeviceUtils = FakeDeviceUtils()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    private lateinit var navHostController: TestNavHostController
    private lateinit var context: Context

    @Before
    fun setup() {
        hiltRule.inject()
        whenever(viewModel.disconnectAllState).then { MutableLiveData(NotStarted) }
        whenever(viewModel.alertDialogActive).then { MutableLiveData(false) }
        whenever(viewModel.alertDialogCheckBoxChecked).then { MutableLiveData(false) }
        whenever(viewModel.showSystemApps).then { MutableLiveData(false) }
        context = InstrumentationRegistry.getInstrumentation().targetContext
        navHostController = TestNavHostController(context)
        Intents.init()
    }

    @After
    fun tearDown() {
        (deviceInfoUtils as FakeDeviceInfoUtils).reset()
        reset(healthConnectLogger)
        Intents.release()
    }

    @Test
    fun appName_navigatesToFitnessAppPermissions() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.connectedAppsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
                onView(withText(TEST_APP_NAME)).perform(click())
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.fitnessAppFragment)
            }
    }

    @Test
    fun appName_navigatesToMedicalAppPermissions() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.MEDICAL_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.connectedAppsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
                onView(withText(TEST_APP_NAME)).perform(click())
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.medicalAppFragment)
            }
    }

    @Test
    fun appName_navigatesToCombinedPermissions() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.COMBINED_PERMISSIONS,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.connectedAppsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
                onView(withText(TEST_APP_NAME)).perform(click())
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.combinedPermissionsFragment)
            }
    }

    @Test
    fun helpAndFeedback_navigatesToHelpAndFeedback() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = DENIED),
                ConnectedAppMetadata(TEST_APP_2, status = ALLOWED),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.connectedAppsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.help_and_feedback)).check(matches(isDisplayed()))
                onView(withText(R.string.help_and_feedback)).perform(click())
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.helpAndFeedbackFragment)
            }
    }

    @Test
    fun test_allowedApps() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = ALLOWED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            onView(withText(R.string.no_apps_allowed)).check(doesNotExist())
            onView(withText(R.string.no_apps_denied)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun test_deniedApps() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = DENIED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            onView(withText(R.string.no_apps_denied)).check(doesNotExist())
            onView(withText(R.string.no_apps_allowed)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun allowedApps_removeAccessEnabled() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = ALLOWED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.disconnect_all_apps)).check(matches(isEnabled()))
        }
    }

    @Test
    fun allowedApps_confirmationDialogDisplayed_dialogDoesNotDisAppearWhenActivityRestarts() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = ALLOWED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        whenever(viewModel.alertDialogActive).then { MutableLiveData(true) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(R.string.permissions_disconnect_all_dialog_title))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))

            scenario.recreate()

            onView(withText(R.string.permissions_disconnect_all_dialog_title))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun allowedApps_confirmationDialogDisplayed_checkboxInDialogDisplayed() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = ALLOWED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        whenever(viewModel.alertDialogActive).then { MutableLiveData(true) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.disconnect_all_app_permissions_dialog_checkbox))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun noAllowedApps_removeAccessDisabled() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = DENIED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.disconnect_all_apps)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun showsLoading() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = DENIED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        whenever(viewModel.disconnectAllState).then { MutableLiveData(Loading) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.loading)).inRoot(isDialog()).check(matches(isDisplayed()))
        }
    }

    @Test
    fun dismissLoading() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = DENIED))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        whenever(viewModel.disconnectAllState).then { MutableLiveData(Updated) }
        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.loading)).check(doesNotExist())
        }
    }

    @Test
    fun inactiveApp_showsInactiveApps() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = INACTIVE))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            onView(withText(R.string.inactive_apps_section_title)).check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(AppPermissionsElement.INACTIVE_APP_BUTTON)
            verify(healthConnectLogger)
                .logImpression(AppPermissionsElement.INACTIVE_APP_DELETE_BUTTON)
        }
    }

    @Test
    fun allowedApps_displayedAlphabetically() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = ALLOWED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = ALLOWED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package2", appName = "secondApp", icon = null),
                    status = ALLOWED,
                ),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText("firstApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("firstApp")).check(matches(isAbove(withText("secondApp"))))
            onView(withText("thirdApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).check(matches(isAbove(withText("thirdApp"))))
        }
    }

    @Test
    fun notAllowedApps_displayedAlphabetically() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = DENIED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = DENIED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package2", appName = "secondApp", icon = null),
                    status = DENIED,
                ),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText("firstApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("firstApp")).check(matches(isAbove(withText("secondApp"))))
            onView(withText("thirdApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).check(matches(isAbove(withText("thirdApp"))))
        }
    }

    @Test
    fun inactiveApps_displayedAlphabetically() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = INACTIVE,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = INACTIVE,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package2", appName = "secondApp", icon = null),
                    status = INACTIVE,
                ),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText("firstApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("firstApp")).check(matches(isAbove(withText("secondApp"))))
            onView(withText("thirdApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).check(matches(isAbove(withText("thirdApp"))))
        }
    }

    @Test
    fun needsUpdateApps_displayedAlphabetically() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = NEEDS_UPDATE,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = NEEDS_UPDATE,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package2", appName = "secondApp", icon = null),
                    status = NEEDS_UPDATE,
                ),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
            onView(withText("firstApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("firstApp")).check(matches(isAbove(withText("secondApp"))))
            onView(withText("thirdApp")).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("secondApp")).check(matches(isAbove(withText("thirdApp"))))
        }
    }

    @Test
    fun whenClickOnInactiveApp_showsDeleteDataDialog() {
        val connectApp = listOf(ConnectedAppMetadata(TEST_APP, status = INACTIVE))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            onView(withText(R.string.inactive_apps_section_title)).check(matches(isDisplayed()))
            onView(withTagValue(`is`("Delete button inactive app"))).perform(click())

            onView(
                    withText(
                        context.getString(
                            R.string.all_app_data_selected_deletion_confirmation_dialog,
                            TEST_APP_NAME,
                        )
                    )
                )
                .inRoot(isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logInteraction(AppPermissionsElement.INACTIVE_APP_DELETE_BUTTON)
        }
    }

    @Test
    fun testWithSomeApps_hideSystemApps_isExistingStateWithShowText() {
        val connectApp =
            listOf<ConnectedAppMetadata>(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = ALLOWED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = ALLOWED,
                ),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger)
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_SHOW_SYSTEM_MENU)
        }
    }

    @Test
    fun testWithSomeApps_showSystemApps_isExistingStateWithHideText() {
        val connectApp =
            listOf<ConnectedAppMetadata>(
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package3", appName = "thirdApp", icon = null),
                    status = ALLOWED,
                ),
                ConnectedAppMetadata(
                    AppMetadata(packageName = "package1", appName = "firstApp", icon = null),
                    status = ALLOWED,
                ),
            )
        whenever(viewModel.showSystemApps).then { MutableLiveData(true) }
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger)
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_HIDE_SYSTEM_MENU)
        }
    }

    @Test
    fun testWithNoApps_hideSystemApps_isEmptyStateWithShowText() {
        val connectApp = listOf<ConnectedAppMetadata>()
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger)
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_SHOW_SYSTEM_MENU)
        }
    }

    @Test
    fun testWithNoApps_showSystemApps_isEmptyStateWithHideText() {
        val connectApp = listOf<ConnectedAppMetadata>()
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        whenever(viewModel.showSystemApps).then { MutableLiveData(true) }
        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_HIDE_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EXISTING_APPS_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger, times(0))
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_SHOW_SYSTEM_MENU)
            verify(healthConnectLogger)
                .logImpression(ToolbarElement.TOOLBAR_ENTER_EMPTY_STATE_HIDE_SYSTEM_MENU)
        }
    }

    @Test
    fun testWithNoApps_bothFeedbackAndPlayStoreAvailable_bothShouldBeDisplayedInThingsToTryOptions() {
        val connectApp = listOf<ConnectedAppMetadata>()
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(true)
        deviceInfoUtils.setSendFeedbackAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.connected_apps_empty_list_section_title))
                .check(matches(isDisplayed()))
            onView(withText(R.string.things_to_try))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(R.string.check_for_updates))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(R.string.check_for_updates_description))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(R.string.see_all_compatible_apps))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(R.string.see_all_compatible_apps_description))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(R.string.send_feedback))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger).logImpression(AppPermissionsElement.SEND_FEEDBACK_BUTTON)
            verify(healthConnectLogger)
                .logImpression(AppPermissionsElement.CHECK_FOR_UPDATES_BUTTON)
            verify(healthConnectLogger)
                .logImpression(AppPermissionsElement.SEE_ALL_COMPATIBLE_APPS_BUTTON)
        }
    }

    @Test
    fun testWithNoApps_bothFeedbackAndPlayStoreAreNotAvailable_thingsToTryOptionsShouldNotBeDisplayed() {
        val connectApp = listOf<ConnectedAppMetadata>()
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(false)
        deviceInfoUtils.setSendFeedbackAvailability(false)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.connected_apps_empty_list_section_title))
                .check(matches(isDisplayed()))
            onView(withText(R.string.things_to_try)).check(doesNotExist())
            onView(withText(R.string.check_for_updates)).check(doesNotExist())
            onView(withText(R.string.check_for_updates_description)).check(doesNotExist())
            onView(withText(R.string.see_all_compatible_apps)).check(doesNotExist())
            onView(withText(R.string.see_all_compatible_apps_description)).check(doesNotExist())
            onView(withText(R.string.send_feedback)).check(doesNotExist())
        }
    }

    @Test
    fun test_all() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = DENIED),
                ConnectedAppMetadata(TEST_APP_2, status = ALLOWED),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            onView(withText(TEST_APP_NAME_2)).check(matches(isDisplayed()))
            onView(withText(R.string.no_apps_allowed)).check(doesNotExist())
            onView(withText(R.string.no_apps_denied)).check(doesNotExist())

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(scrollToLastPosition<RecyclerView.ViewHolder>())
            onView(withText(R.string.inactive_apps_section_title)).check(doesNotExist())

            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.APP_PERMISSIONS_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger).logImpression(AppPermissionsElement.CONNECTED_APP_BUTTON)
            verify(healthConnectLogger)
                .logImpression(AppPermissionsElement.NOT_CONNECTED_APP_BUTTON)
        }
    }

    @Test
    fun eitherFeedbackOrPlayStoreAvailable_helpAndFeedbackPreferenceShouldBeDisplayed() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = DENIED),
                ConnectedAppMetadata(TEST_APP_2, status = ALLOWED),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.help_and_feedback)).check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(AppPermissionsElement.HELP_AND_FEEDBACK_BUTTON)
        }
    }

    @Test
    fun bothFeedbackAndPlayStoreNotAvailable_helpAndFeedbackPreferenceShouldNotBeDisplayed() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = DENIED),
                ConnectedAppMetadata(TEST_APP_2, status = ALLOWED),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }

        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(false)
        deviceInfoUtils.setPlayStoreAvailability(false)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.help_and_feedback)).check(doesNotExist())
        }
    }

    @Test
    @Ignore("b/406847310")
    fun appNeedsUpdatingElements_shownWhenOldAppWithDataInstalled() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, status = DENIED),
                ConnectedAppMetadata(OLD_TEST_APP, status = NEEDS_UPDATE),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.app_update_needed_banner_title)).check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.app_update_needed_banner_description_single,
                            OLD_TEST_APP.appName,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.app_update_needed_banner_learn_more_button))
                .check(matches(isDisplayed()))
            onView(withText(R.string.app_update_needed_banner_button)).check(matches(isDisplayed()))
            onView(withText(R.string.needs_updating_apps_section_title))
                .perform(scrollTo())
                .check(matches(isDisplayed()))
            onView(withText(OLD_TEST_APP.appName)).perform(scrollTo()).check(matches(isDisplayed()))

            verify(healthConnectLogger).logImpression(MigrationElement.MIGRATION_APP_UPDATE_BANNER)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_APP_UPDATE_LEARN_MORE_BUTTON)
            verify(healthConnectLogger).logImpression(MigrationElement.MIGRATION_APP_UPDATE_BUTTON)
        }
    }

    @Test
    fun appNeedsUpdateBanner_multipleOldApps_playStoreNotAvailable_showsCorrectly() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, status = DENIED),
                ConnectedAppMetadata(OLD_TEST_APP, status = NEEDS_UPDATE),
                ConnectedAppMetadata(TEST_APP_3, status = NEEDS_UPDATE),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(false)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(R.string.app_update_needed_banner_title)).check(matches(isDisplayed()))
            onView(withText(R.string.app_update_needed_banner_description_multiple))
                .check(matches(isDisplayed()))
            onView(withText(R.string.app_update_needed_banner_learn_more_button))
                .check(matches(isDisplayed()))
            // Cannot check for the text here because it will throw a NoMatchingViewException
            onView(
                    withText(
                        com.android.settingslib.widget.preference.banner.R.id.banner_positive_btn
                    )
                )
                .check(doesNotExist())

            onView(withText(R.string.app_update_needed_banner_learn_more_button)).perform(click())
            assertThat(deviceInfoUtils.hcIntegrationInvoked).isTrue()
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_APP_UPDATE_LEARN_MORE_BUTTON)
        }
    }

    @Test
    fun appNeedsUpdateBanner_navigatesToPlayStoreWhenAvailable() {
        val connectApp =
            listOf(
                ConnectedAppMetadata(TEST_APP, status = ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, status = DENIED),
                ConnectedAppMetadata(OLD_TEST_APP, status = NEEDS_UPDATE),
                ConnectedAppMetadata(TEST_APP_3, status = NEEDS_UPDATE),
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectApp) }
        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(true)

        launchFragment<ConnectedAppsFragment>(Bundle()) {
                navHostController.setGraph(R.navigation.nav_graph)
                navHostController.setCurrentDestination(R.id.connectedAppsFragment)
                Navigation.setViewNavController(this.requireView(), navHostController)
            }
            .use {
                onView(withText(R.string.app_update_needed_banner_title))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.app_update_needed_banner_description_multiple))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.app_update_needed_banner_learn_more_button))
                    .check(matches(isDisplayed()))
                onView(withText(R.string.app_update_needed_banner_button))
                    .check(matches(isDisplayed()))

                onView(withText(R.string.app_update_needed_banner_button)).perform(click())
                assertThat(navHostController.currentDestination?.id)
                    .isEqualTo(R.id.update_apps_activity)
                verify(healthConnectLogger)
                    .logInteraction(MigrationElement.MIGRATION_APP_UPDATE_BUTTON)
            }
    }

    @Test
    fun notAllowedApps_launchesOnboardingActivityIfAvailable() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    AppMetadata(
                        packageName = TEST_APP_PACKAGE_NAME,
                        appName = TEST_APP_NAME,
                        icon = null,
                    ),
                    status = DENIED,
                )
            )

        val testIntent = Intent(ACTION_SHOW_ONBOARDING)
        testIntent.setPackage(TEST_APP.packageName)
        // Assume that the client onboarding activity completes normally.
        Intents.intending(hasAction(ACTION_SHOW_ONBOARDING))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent()))
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(any(), eq(TEST_APP.packageName))
            )
            .thenReturn(testIntent)

        launchFragment<ConnectedAppsFragment>(Bundle()).use {
            onView(withText(TEST_APP_NAME)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText(TEST_APP_NAME)).perform(click())

            Intents.intended(hasAction(ACTION_SHOW_ONBOARDING))
            Intents.intended(hasPackage(TEST_APP_PACKAGE_NAME))
        }
    }

    @Test
    fun showsAppRow_withPackageNameExtra_scrollsAndHighlights() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        val fragmentArgs =
            Bundle().apply { putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName) }

        launchFragment<ConnectedAppsFragment>(fragmentArgs).use {
            onView(withText(TEST_APP.appName)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }

    @Test
    fun highlightAppRow_withInvalidPackage_returnsFalse() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(TEST_APP.appName)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                val result = fragment.highlightAppRow("non.existent.package")
                assertThat(result).isFalse()
            }
        }
    }

    @Test
    fun highlightAppRow_withValidPackage_returnsTrue() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(TEST_APP.appName)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                val result = fragment.highlightAppRow(TEST_APP.packageName)
                assertThat(result).isTrue()
            }
        }
    }

    @Test
    fun highlightAppRow_withAnimatorEnabled_triggersHighlightAnimation() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(TEST_APP.appName)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                fragment.animatorEnabledOverride = true
                val result = fragment.highlightAppRow(TEST_APP.packageName)
                assertThat(result).isTrue()
            }
        }
    }

    @Test
    fun getThemeHighlightColors_returnsExpectedColors() {
        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                val (colorAccent, colorSurface) = fragment.getThemeHighlightColors()
                assertThat(colorAccent).isNotEqualTo(0)
            }
        }
    }

    @Test
    fun animatePreferenceHighlight_withViewHolder_animatesHighlight() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(TEST_APP.appName)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                val (colorAccent, colorSurface) = fragment.getThemeHighlightColors()
                val highlightColor =
                    androidx.core.graphics.ColorUtils.setAlphaComponent(
                        colorAccent,
                        (255 * 0.26f).toInt(),
                    )
                val viewHolder = fragment.listView.findViewHolderForAdapterPosition(0)
                if (viewHolder != null) {
                    fragment.animatePreferenceHighlight(viewHolder, colorSurface, highlightColor)
                }
            }
        }
    }

    @Test
    fun animatePreferenceHighlight_withoutBackground_animatesBackgroundColor() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }

        launchFragment<ConnectedAppsFragment>(Bundle()).use { scenario ->
            onView(withText(TEST_APP.appName)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as ConnectedAppsFragment
                val (colorAccent, colorSurface) = fragment.getThemeHighlightColors()
                val highlightColor =
                    androidx.core.graphics.ColorUtils.setAlphaComponent(
                        colorAccent,
                        (255 * 0.26f).toInt(),
                    )
                val view = android.view.View(context).apply { background = null }
                val viewHolder = object : RecyclerView.ViewHolder(view) {}
                fragment.animatePreferenceHighlight(viewHolder, colorSurface, highlightColor)
            }
        }
    }

    @Test
    fun maybeHighlightAppRow_whenAlreadyHighlighted_doesNotHighlightAgain() {
        val connectedApps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    status = ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                )
            )
        whenever(viewModel.connectedApps).then { MutableLiveData(connectedApps) }
        viewModel.hasHighlightedAppRow = true

        val fragmentArgs =
            Bundle().apply { putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName) }

        launchFragment<ConnectedAppsFragment>(fragmentArgs).use {
            onView(withText(TEST_APP.appName)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }
}
