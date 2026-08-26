/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache personche License, Version 2.0 (the "License");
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
package com.android.healthconnect.controller.tests.home

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.health.connect.HealthConnectManager.ACTION_SHOW_ONBOARDING
import android.health.connect.common.DeviceUtils
import android.healthconnect.testing.unittest.FakeDeviceUtils
import android.os.Bundle
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.Lifecycle
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasPackage
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.home.HomeFragment
import com.android.healthconnect.controller.home.HomeViewModel
import com.android.healthconnect.controller.home.HomeViewModel.BannerData
import com.android.healthconnect.controller.shared.Constants
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppPermissionsType
import com.android.healthconnect.controller.shared.app.ConnectedAppMetadata
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_3
import com.android.healthconnect.controller.tests.utils.TEST_APP_4
import com.android.healthconnect.controller.tests.utils.TEST_APP_5
import com.android.healthconnect.controller.tests.utils.TEST_APP_6
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.checkTextIsDisplayed
import com.android.healthconnect.controller.tests.utils.di.FakeDeviceInfoUtils
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.scrollToBottomOfPreferenceScreen
import com.android.healthconnect.controller.tests.utils.scrollToTextAndClick
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
import com.android.healthconnect.controller.utils.LocalDateTimeFormatter
import com.android.healthconnect.controller.utils.SettingsTransitionHelper.createMainlineServiceUpdateSettingsIntent
import com.android.healthconnect.controller.utils.logging.DataRestoreElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.HomePageElement
import com.android.healthconnect.controller.utils.logging.MigrationElement
import com.android.healthconnect.controller.utils.logging.NewHomePageElement
import com.android.healthconnect.controller.utils.logging.PageName
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@HiltAndroidTest
@UninstallModules(DeviceInfoUtilsModule::class)
@RunWith(AndroidJUnit4::class)
class HomeFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val homeViewModel: HomeViewModel = mock()
    @BindValue val deviceInfoUtils: DeviceInfoUtils = FakeDeviceInfoUtils()
    @BindValue val deviceUtils: DeviceUtils = FakeDeviceUtils()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue val healthPermissionReader: HealthPermissionReader = mock()

    private var previousDefaultTimeZone: TimeZone? = null
    private lateinit var context: Context
    private lateinit var dateFormatter: LocalDateTimeFormatter
    private lateinit var navHostController: TestNavHostController

    @Before
    fun setup() {
        previousDefaultTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        hiltRule.inject()
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        dateFormatter =
            LocalDateTimeFormatter(InstrumentationRegistry.getInstrumentation().targetContext)
        navHostController = TestNavHostController(context)
        Intents.init()
        (deviceInfoUtils as FakeDeviceInfoUtils).setIntentHandlerAvailability(true)
        deviceInfoUtils.setPlayStoreAvailability(true)
        deviceInfoUtils.setSendFeedbackAvailability(true)
        whenever(homeViewModel.showMigrationDialog)
            .thenReturn(MutableStateFlow(HomeViewModel.MigrationDialog.NoMigrationDialog))
    }

    @After
    fun tearDown() {
        context
            .getSharedPreferences(Constants.USER_ACTIVITY_TRACKER, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        Intents.release()
        reset(healthConnectLogger)
        TimeZone.setDefault(previousDefaultTimeZone)
    }

    // region General display
    @Test
    fun whenLoading_showsLoading() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.Loading
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragmentWithNavigation().use {
            onView(withId(R.id.progress_indicator)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenError_showsError() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(HomeViewModel.HomeFragmentState.Error)
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragment<HomeFragment>(Bundle()).use {
            onView(withId(R.id.error_view)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun withData_showsAllSections() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps =
                        listOf(ConnectedAppMetadata(TEST_APP, ConnectedAppStatus.ALLOWED)),
                    showSeeMoreHealthApps = true,
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(
                                BannerData.LockScreenBanner(true, true),
                                BannerData.MigrationBanner,
                            )
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.lock_screen_banner_title)
            checkTextIsDisplayed(R.string.banner_group_more_items)
            checkTextIsDisplayed(R.string.your_health_apps_category_title)
            checkTextIsDisplayed(TEST_APP_NAME)
            checkTextIsDisplayed(R.string.see_all_connected_apps_button)
            checkTextIsDisplayed(R.string.your_health_data_category_title)
            checkTextIsDisplayed(R.string.data_title)
            checkTextIsDisplayed(R.string.recent_access_header)
            checkTextIsDisplayed(R.string.preferences_category_title)
            checkTextIsDisplayed(R.string.manage_data_section)
            checkTextIsDisplayed(R.string.home_screen_footer)
            checkTextIsDisplayed(R.string.home_screen_footer_link)
            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.NEW_HOME_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger)
                .logImpression(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
            verify(healthConnectLogger).logImpression(NewHomePageElement.DATA_AND_ACCESS_BUTTON)
            verify(healthConnectLogger).logImpression(NewHomePageElement.RECENT_ACCESS_BUTTON)
            verify(healthConnectLogger).logImpression(NewHomePageElement.MANAGE_DATA_BUTTON)
            verify(healthConnectLogger).logImpression(NewHomePageElement.HOME_PAGE_FOOTER)
        }
    }

    // endregion

    // region Your Health Apps
    @Test
    fun whenNoApps_andPlayStoreAvailable_showsNoAppsPreferenceWithLink() {
        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(true)
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = emptyList())
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragment<HomeFragment>(Bundle()).use {
            checkTextIsDisplayed(R.string.empty_apps_section_title)
            checkTextIsDisplayed(R.string.empty_apps_section_link)
            verify(healthConnectLogger).logImpression(NewHomePageElement.NO_APPS_AVAILABLE_HEADER)
            verify(healthConnectLogger).logImpression(NewHomePageElement.NO_APPS_AVAILABLE_LINK)
        }
    }

    @Test
    fun whenNoApps_andPlayStoreNotAvailable_showsNoAppsPreferenceWithoutLink() {
        (deviceInfoUtils as FakeDeviceInfoUtils).setPlayStoreAvailability(false)
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(emptyList())
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragment<HomeFragment>(Bundle()).use {
            checkTextIsDisplayed(R.string.empty_apps_section_title)
            onView(withText(R.string.empty_apps_section_link)).check(doesNotExist())
            verify(healthConnectLogger).logImpression(NewHomePageElement.NO_APPS_AVAILABLE_HEADER)
            verify(healthConnectLogger, never())
                .logImpression(NewHomePageElement.NO_APPS_AVAILABLE_LINK)
        }
    }

    @Test
    fun whenEmptyState_showsSeeMoreButton() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = listOf())
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragment<HomeFragment>(Bundle()).use {
            checkTextIsDisplayed(R.string.see_all_connected_apps_button)
        }
    }

    @Test
    fun whenThreeApps_showsThreeApps_andSeeMoreButton() {
        val apps =
            listOf(
                ConnectedAppMetadata(TEST_APP, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_3, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragment<HomeFragment>(Bundle()).use {
            checkTextIsDisplayed(TEST_APP.appName)
            checkTextIsDisplayed(TEST_APP_2.appName)
            checkTextIsDisplayed(TEST_APP_3.appName)
            checkTextIsDisplayed(R.string.see_all_connected_apps_button)
            verify(healthConnectLogger, times(3))
                .logImpression(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenSixApps_showsFiveApps_andSeeMoreButton() {
        val apps =
            listOf(
                ConnectedAppMetadata(TEST_APP, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_3, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_4, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_5, ConnectedAppStatus.DENIED),
                ConnectedAppMetadata(TEST_APP_6, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragment<HomeFragment>(Bundle()).use {
            checkTextIsDisplayed(TEST_APP.appName)
            checkTextIsDisplayed(TEST_APP_2.appName)
            checkTextIsDisplayed(TEST_APP_3.appName)
            checkTextIsDisplayed(TEST_APP_4.appName)
            checkTextIsDisplayed(TEST_APP_5.appName)
            onView(withText(TEST_APP_6.appName)).check(doesNotExist())
            checkTextIsDisplayed(R.string.see_all_connected_apps_button)
            verify(healthConnectLogger, times(4))
                .logImpression(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
            verify(healthConnectLogger)
                .logImpression(NewHomePageElement.NOT_CONNECTED_APP_HOME_SCREEN_BUTTON)
            verify(healthConnectLogger)
                .logImpression(NewHomePageElement.SEE_ALL_CONNECTED_APPS_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnConnectedFitnessApp_navigatesToFitnessAppPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.ALLOWED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                ),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.fitnessAppFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnConnectedMedicalApp_navigatesToMedicalAppPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.ALLOWED,
                    permissionsType = AppPermissionsType.MEDICAL_PERMISSIONS_ONLY,
                ),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.medicalAppFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnConnectedCombinedApp_navigatesToCombinedAppPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.ALLOWED,
                    permissionsType = AppPermissionsType.COMBINED_PERMISSIONS,
                ),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.combinedPermissionsFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnDisconnectedAppWithOnboarding_launchesOnboardingIntent() {
        val apps = listOf(ConnectedAppMetadata(TEST_APP, ConnectedAppStatus.DENIED))
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        val testIntent = Intent(ACTION_SHOW_ONBOARDING)
        testIntent.setPackage(TEST_APP.packageName)

        // Assume that the client onboarding activity completes normally.
        Intents.intending(hasAction(ACTION_SHOW_ONBOARDING))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent()))
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(any(), eq(TEST_APP.packageName))
            )
            .thenReturn(testIntent)

        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            intended(hasAction(ACTION_SHOW_ONBOARDING))
            intended(hasPackage(TEST_APP_PACKAGE_NAME))
            // We should remain where we started.
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.newHomeFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.NOT_CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnDisconnectedFitnessAppWithoutOnboarding_navigatesToFitnessPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.DENIED,
                    permissionsType = AppPermissionsType.FITNESS_PERMISSIONS_ONLY,
                ),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(any(), eq(TEST_APP.packageName))
            )
            .thenReturn(null)
        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.fitnessAppFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.NOT_CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnDisconnectedMedicalAppWithoutOnboarding_navigatesToMedicalPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.DENIED,
                    permissionsType = AppPermissionsType.MEDICAL_PERMISSIONS_ONLY,
                )
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(any(), eq(TEST_APP.packageName))
            )
            .thenReturn(null)

        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.medicalAppFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.NOT_CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun whenClickOnDisconnectedCombinedAppWithoutOnboarding_navigatesToCombinedPermissions() {
        val apps =
            listOf(
                ConnectedAppMetadata(
                    TEST_APP,
                    ConnectedAppStatus.DENIED,
                    permissionsType = AppPermissionsType.COMBINED_PERMISSIONS,
                )
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(any(), eq(TEST_APP.packageName))
            )
            .thenReturn(null)
        launchFragmentWithNavigation().use {
            scrollToTextAndClick(TEST_APP_NAME)
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.combinedPermissionsFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.NOT_CONNECTED_APP_HOME_SCREEN_BUTTON)
        }
    }

    // endregion

    // Navigation
    @Test
    fun dataAndAccess_navigatesToDataAndAccess() {
        setupFragmentForNavigation().use {
            scrollToTextAndClick(R.string.data_title)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.data_activity)
            verify(healthConnectLogger).logInteraction(NewHomePageElement.DATA_AND_ACCESS_BUTTON)
        }
    }

    @Test
    fun recentAccess_navigatesToRecentAccess() {
        setupFragmentForNavigation().use {
            scrollToTextAndClick(R.string.recent_access_header)
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.recentAccessFragment)
            verify(healthConnectLogger).logInteraction(NewHomePageElement.RECENT_ACCESS_BUTTON)
        }
    }

    @Test
    fun devices_navigatesToDeviceSources() {
        setupFragmentForNavigation().use {
            scrollToTextAndClick(R.string.devices_title)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.newDevicesFragment)
            verify(healthConnectLogger).logImpression(NewHomePageElement.DEVICES_BUTTON)
            verify(healthConnectLogger).logInteraction(NewHomePageElement.DEVICES_BUTTON)
        }
    }

    @Test
    fun manageData_navigatesToManageData() {
        setupFragmentForNavigation().use {
            scrollToTextAndClick(R.string.manage_data_section)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.manageDataFragment)
            verify(healthConnectLogger).logInteraction(NewHomePageElement.MANAGE_DATA_BUTTON)
        }
    }

    @Test
    fun seeCompatibleApps_navigatesToPlayStore() {
        setupFragmentForNavigation().use {
            onView(withText(R.string.empty_apps_section_link)).perform(click())
            onIdle()
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.playstore_activity)
            verify(healthConnectLogger).logInteraction(NewHomePageElement.NO_APPS_AVAILABLE_LINK)
        }
    }

    @Test
    fun seeAllApps_navigatesToConnectedAppsFragment() {
        val apps =
            listOf(
                ConnectedAppMetadata(TEST_APP, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_2, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_3, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_4, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_5, ConnectedAppStatus.ALLOWED),
                ConnectedAppMetadata(TEST_APP_6, ConnectedAppStatus.ALLOWED),
            )
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = apps)
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        launchFragmentWithNavigation().use {
            onView(withText(R.string.see_all_connected_apps_button)).perform(click())
            onIdle()
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.connectedAppsFragment)
            verify(healthConnectLogger)
                .logInteraction(NewHomePageElement.SEE_ALL_CONNECTED_APPS_HOME_SCREEN_BUTTON)
        }
    }

    @Test
    fun moreAboutHealthConnect_navigatesToHelpPage() {
        (deviceInfoUtils as FakeDeviceInfoUtils).setSendFeedbackAvailability(true)

        setupFragmentForNavigation().use {
            scrollToBottomOfPreferenceScreen()
            onView(withText(R.string.home_screen_footer_link)).perform(click())
            verify(healthConnectLogger).logInteraction(NewHomePageElement.HOME_PAGE_FOOTER_LINK)
        }
    }

    // endregion

    // region Banner tests
    @Test
    fun exportBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.ExportErrorBanner(NOW))
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.export_file_access_error_banner_title)
            checkTextIsDisplayed(
                R.string.export_file_access_error_banner_summary,
                dateFormatter.formatLongDate(NOW),
            )
            checkTextIsDisplayed(R.string.export_file_access_error_banner_button)
            verify(healthConnectLogger).logImpression(HomePageElement.EXPORT_ERROR_BANNER)
            verify(healthConnectLogger).logImpression(HomePageElement.EXPORT_ERROR_BANNER_BUTTON)
        }
    }

    @Test
    fun exportBanner_whenClickOnSetUp_navigatesToExportActivity() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.ExportErrorBanner(NOW))
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.export_file_access_error_banner_title)
            checkTextIsDisplayed(
                R.string.export_file_access_error_banner_summary,
                dateFormatter.formatLongDate(NOW),
            )
            onView(withText(R.string.export_file_access_error_banner_button)).perform(click())
            onIdle()
            verify(healthConnectLogger).logInteraction(HomePageElement.EXPORT_ERROR_BANNER_BUTTON)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.exportSetupActivity)
        }
    }

    @Test
    fun migrationBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.MigrationBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.resume_migration_banner_title)
            checkTextIsDisplayed(R.string.resume_migration_banner_description_fallback)
            checkTextIsDisplayed(R.string.resume_migration_banner_button)
            verify(healthConnectLogger).logImpression(MigrationElement.MIGRATION_RESUME_BANNER)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_RESUME_BANNER_BUTTON)
        }
    }

    @Test
    fun migrationBanner_whenClickOnContinueButton_navigatesToMigrationActivity() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.MigrationBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.resume_migration_banner_title)
            checkTextIsDisplayed(R.string.resume_migration_banner_description_fallback)
            onView(withText(R.string.resume_migration_banner_button)).perform(click())
            onIdle()
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_RESUME_BANNER_BUTTON)
            assertThat(navHostController.currentDestination?.id).isEqualTo(R.id.migrationActivity)
        }
    }

    @Test
    fun dataRestoreBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.DataRestorePendingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.data_restore_pending_banner_title)
            checkTextIsDisplayed(R.string.data_restore_pending_banner_content)
            checkTextIsDisplayed(R.string.data_restore_pending_banner_button)
            verify(healthConnectLogger).logImpression(DataRestoreElement.RESTORE_PENDING_BANNER)
            verify(healthConnectLogger)
                .logImpression(DataRestoreElement.RESTORE_PENDING_BANNER_UPDATE_BUTTON)
        }
    }

    @Test
    fun dataRestoreBanner_whenClickOnCheckForUpdates_navigatesToSystemUpdateActivity() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.DataRestorePendingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.data_restore_pending_banner_title)
            checkTextIsDisplayed(R.string.data_restore_pending_banner_content)
            onView(withText(R.string.data_restore_pending_banner_button)).perform(click())
            onIdle()
            verify(healthConnectLogger)
                .logInteraction(DataRestoreElement.RESTORE_PENDING_BANNER_UPDATE_BUTTON)
            intended(hasAction(context.createMainlineServiceUpdateSettingsIntent().action))
        }
    }

    @Test
    fun lockScreenBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.LockScreenBanner(true, true))
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.lock_screen_banner_title)
            onView(withText(R.string.lock_screen_banner_content)).check(matches(isDisplayed()))
            checkTextIsDisplayed(R.string.lock_screen_banner_button)
            checkTextIsDisplayed(R.string.banner_default_dismiss_button)
            verify(healthConnectLogger).logImpression(HomePageElement.LOCK_SCREEN_BANNER)
            verify(healthConnectLogger).logImpression(HomePageElement.LOCK_SCREEN_BANNER_BUTTON)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.LOCK_SCREEN_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun lockScreenBanner_whenClickOnSetScreenLock_navigatesToSecuritySettings() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.LockScreenBanner(true, true))
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use { scenario ->
            checkTextIsDisplayed(R.string.lock_screen_banner_content)
            onView(withText(R.string.lock_screen_banner_button)).perform(click())
            onIdle()
            intended(hasAction("android.settings.SECURITY_SETTINGS"))
            verify(healthConnectLogger).logInteraction(HomePageElement.LOCK_SCREEN_BANNER_BUTTON)
            verify(homeViewModel, never())
                .onDismissBanner(eq(BannerData.LockScreenBanner(true, true)))
            scenario.moveToState(Lifecycle.State.DESTROYED)
            onIdle()
            verify(homeViewModel).onDismissBanner(eq(BannerData.LockScreenBanner(true, true)))
        }
    }

    @Test
    fun lockScreenBanner_whenClickOnNotNow_dismissesBanner_setsBannerSeen() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.LockScreenBanner(true, true))
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.lock_screen_banner_content)
            onView(withText(R.string.banner_default_dismiss_button)).perform(click())
            onIdle()
            verify(homeViewModel).onDismissBanner(eq(BannerData.LockScreenBanner(true, true)))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.LOCK_SCREEN_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun nativeStepsBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeStepsBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_steps_banner_title)
            checkTextIsDisplayed(R.string.native_steps_banner_summary)
            checkTextIsDisplayed(R.string.native_steps_banner_review_button)
            checkTextIsDisplayed(R.string.native_steps_banner_dismiss_button)
            verify(healthConnectLogger).logImpression(HomePageElement.NATIVE_STEPS_BANNER)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.NATIVE_STEPS_BANNER_REVIEW_BUTTON)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.NATIVE_STEPS_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun nativeStepsBanner_whenClickOnReview_navigatesToConnectedDevices() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeStepsBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_steps_banner_summary)
            onView(withText(R.string.native_steps_banner_review_button)).perform(click())
            onIdle()
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.connectedDevicesFragment)
            verify(homeViewModel).onDismissBanner(eq(BannerData.NativeStepsBanner))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.NATIVE_STEPS_BANNER_REVIEW_BUTTON)
        }
    }

    @Test
    fun nativeStepsBanner_whenClickOnDismiss_dismissesBanner_setsBannerSeen() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeStepsBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_steps_banner_summary)
            onView(withText(R.string.native_steps_banner_dismiss_button)).perform(click())
            onIdle()
            verify(homeViewModel).onDismissBanner(eq(BannerData.NativeStepsBanner))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.NATIVE_STEPS_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun nativeDistanceCaloriesBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeDistanceCaloriesBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_activity_metrics_title)
            checkTextIsDisplayed(R.string.native_activity_metrics_body)
            checkTextIsDisplayed(R.string.native_steps_banner_review_button)
            checkTextIsDisplayed(R.string.native_steps_banner_dismiss_button)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.NATIVE_DISTANCE_AND_CALORIES_BANNER)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.NATIVE_DISTANCE_AND_CALORIES_BANNER_REVIEW_BUTTON)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.NATIVE_DISTANCE_AND_CALORIES_DISMISS_BUTTON)
        }
    }

    @Test
    fun nativeDistanceCaloriesBanner_whenClickOnReview_navigatesToCurrentDevice() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeDistanceCaloriesBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_activity_metrics_body)
            onView(withText(R.string.native_steps_banner_review_button)).perform(click())
            onIdle()
            assertThat(navHostController.currentDestination?.id)
                .isEqualTo(R.id.currentDeviceManagementFragment)
            val args = navHostController.currentBackStackEntry?.arguments
            assertThat(args).isNull()
            verify(homeViewModel).onDismissBanner(eq(BannerData.NativeDistanceCaloriesBanner))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.NATIVE_DISTANCE_AND_CALORIES_BANNER_REVIEW_BUTTON)
        }
    }

    @Test
    fun nativeDistanceCaloriesBanner_whenClickOnDismiss_dismissesBanner_setsBannerSeen() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.NativeDistanceCaloriesBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.native_activity_metrics_body)
            onView(withText(R.string.native_steps_banner_dismiss_button)).perform(click())
            onIdle()
            verify(homeViewModel).onDismissBanner(eq(BannerData.NativeDistanceCaloriesBanner))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.NATIVE_DISTANCE_AND_CALORIES_DISMISS_BUTTON)
        }
    }

    @Test
    fun zeroAppsOnboardingBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.ZeroAppsOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_title)
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_summary)
            checkTextIsDisplayed(R.string.banner_default_dismiss_button)
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_button)
            verify(healthConnectLogger).logImpression(HomePageElement.ZERO_APPS_CONNECTED_BANNER)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.ZERO_APPS_CONNECTED_BANNER_SET_UP_BUTTON)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.ZERO_APPS_CONNECTED_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun zeroAppsOnboardingBanner_whenClickOnSetUp_navigatesToOnboarding() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.ZeroAppsOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_title)
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_summary)
            onView(withText(R.string.zero_apps_onboarding_banner_button)).perform(click())
            onIdle()
            intended(hasAction("android.health.connect.action.SYNC_MORE_APPS"))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.ZERO_APPS_CONNECTED_BANNER_SET_UP_BUTTON)
        }
    }

    @Test
    fun zeroAppsOnboardingBanner_whenClickOnDismiss_dismissesBanner_setsBannerSeen() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.ZeroAppsOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_title)
            checkTextIsDisplayed(R.string.zero_apps_onboarding_banner_summary)
            onView(withText(R.string.banner_default_dismiss_button)).perform(click())
            onIdle()
            verify(homeViewModel).onDismissBanner(BannerData.ZeroAppsOnboardingBanner)
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.ZERO_APPS_CONNECTED_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun oneAppOnboardingBanner_displaysCorrectly_impressionsLogged() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_title)
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_summary)
            checkTextIsDisplayed(R.string.banner_default_dismiss_button)
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_button)
            verify(healthConnectLogger).logImpression(HomePageElement.ONE_APP_CONNECTED_BANNER)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.ONE_APP_CONNECTED_BANNER_SET_UP_BUTTON)
            verify(healthConnectLogger)
                .logImpression(HomePageElement.ONE_APP_CONNECTED_BANNER_DISMISS_BUTTON)
        }
    }

    @Test
    fun oneAppOnboardingBanner_whenClickOnContinue_navigatesToOnboarding() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_title)
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_summary)
            onView(withText(R.string.one_app_onboarding_banner_button)).perform(click())
            onIdle()
            intended(hasAction("android.health.connect.action.SYNC_MORE_APPS"))
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.ONE_APP_CONNECTED_BANNER_SET_UP_BUTTON)
        }
    }

    @Test
    fun oneAppOnboardingBanner_whenClickOnDismiss_dismissesBanner_setsBannerSeen() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        launchFragmentWithNavigation().use {
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_title)
            checkTextIsDisplayed(R.string.one_app_onboarding_banner_summary)
            onView(withText(R.string.banner_default_dismiss_button)).perform(click())
            onIdle()
            verify(homeViewModel).onDismissBanner(BannerData.OneAppOnboardingBanner)
            verify(healthConnectLogger)
                .logInteraction(HomePageElement.ONE_APP_CONNECTED_BANNER_DISMISS_BUTTON)
        }
    }

    // endregion

    // region Migration dialogs
    @Test
    fun showsMigrationCompleteDialog() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(homeViewModel.showMigrationDialog)
            .thenReturn(MutableStateFlow(HomeViewModel.MigrationDialog.MigrationCompleteDialog))
        launchFragmentWithNavigation().use {
            onView(withText(R.string.migration_whats_new_dialog_title))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_whats_new_dialog_content))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_whats_new_dialog_button))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_DONE_DIALOG_CONTAINER)
            verify(healthConnectLogger).logImpression(MigrationElement.MIGRATION_DONE_DIALOG_BUTTON)

            onView(withText(R.string.migration_whats_new_dialog_button))
                .inRoot(RootMatchers.isDialog())
                .perform(click())
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_DONE_DIALOG_BUTTON)

            verify(homeViewModel)
                .onDismissDialog(HomeViewModel.MigrationDialog.MigrationCompleteDialog)
        }
    }

    @Test
    fun showsMigrationNotCompleteDialog() {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(homeViewModel.showMigrationDialog)
            .thenReturn(MutableStateFlow(HomeViewModel.MigrationDialog.MigrationNotCompleteDialog))
        launchFragmentWithNavigation().use {
            onView(withText(R.string.migration_not_complete_dialog_title))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_not_complete_dialog_content))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            onView(withText(R.string.migration_not_complete_dialog_button))
                .inRoot(RootMatchers.isDialog())
                .check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_NOT_COMPLETE_DIALOG_CONTAINER)
            verify(healthConnectLogger)
                .logImpression(MigrationElement.MIGRATION_NOT_COMPLETE_DIALOG_BUTTON)

            onView(withText(R.string.migration_not_complete_dialog_button))
                .inRoot(RootMatchers.isDialog())
                .perform(click())
            verify(healthConnectLogger)
                .logInteraction(MigrationElement.MIGRATION_NOT_COMPLETE_DIALOG_BUTTON)

            verify(homeViewModel)
                .onDismissDialog(HomeViewModel.MigrationDialog.MigrationNotCompleteDialog)
        }
    }

    @Test
    fun migrationCompleteDialog_whenDialogSeen_doesNotShowDialog() {
        setPreferenceSeen(context, Constants.WHATS_NEW_DIALOG_SEEN, true)
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(homeViewModel.showMigrationDialog)
            .thenReturn(MutableStateFlow(HomeViewModel.MigrationDialog.MigrationCompleteDialog))

        launchFragmentWithNavigation().use {
            onView(withText(R.string.migration_whats_new_dialog_title)).check(doesNotExist())
            verify(homeViewModel)
                .onDismissDialog(HomeViewModel.MigrationDialog.MigrationCompleteDialog)
        }
    }

    @Test
    fun migrationNotCompleteDialog_whenDialogSeen_doesNotShowDialog() {
        setPreferenceSeen(context, Constants.MIGRATION_NOT_COMPLETE_DIALOG_SEEN, true)
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = listOf(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.OneAppOnboardingBanner)
                        ),
                )
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)
        whenever(homeViewModel.showMigrationDialog)
            .thenReturn(MutableStateFlow(HomeViewModel.MigrationDialog.MigrationNotCompleteDialog))

        launchFragmentWithNavigation().use {
            onView(withText(R.string.migration_not_complete_dialog_title)).check(doesNotExist())
            verify(homeViewModel)
                .onDismissDialog(HomeViewModel.MigrationDialog.MigrationNotCompleteDialog)
        }
    }

    // endregion

    private fun setupFragmentForNavigation(): ActivityScenario<TestActivity> {
        val stateFlow =
            MutableStateFlow<HomeViewModel.HomeFragmentState>(
                HomeViewModel.HomeFragmentState.WithData(connectedApps = emptyList())
            )
        whenever(homeViewModel.homeFragmentState).thenReturn(stateFlow)

        return launchFragmentWithNavigation()
    }

    private fun launchFragmentWithNavigation(): ActivityScenario<TestActivity> =
        launchFragment<HomeFragment>(Bundle()) {
            navHostController.setGraph(R.navigation.nav_graph)
            navHostController.setCurrentDestination(R.id.newHomeFragment)
            Navigation.setViewNavController(this.requireView(), navHostController)
        }

    private fun setPreferenceSeen(context: Context, preferenceName: String, seen: Boolean) {
        val sharedPreference =
            context.getSharedPreferences(Constants.USER_ACTIVITY_TRACKER, Context.MODE_PRIVATE)
        val editor = sharedPreference.edit()
        editor.putBoolean(preferenceName, seen)
        editor.apply()
    }
}
