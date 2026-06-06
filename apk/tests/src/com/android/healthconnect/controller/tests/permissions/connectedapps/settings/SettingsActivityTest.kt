/**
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
package com.android.healthconnect.controller.tests.permissions.connectedapps.settings

import android.content.Context
import android.content.Intent
import android.content.Intent.EXTRA_PACKAGE_NAME
import android.health.connect.common.DeviceUtils
import android.healthconnect.testing.unittest.FakeDeviceUtils
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ActivityScenario.launch
import androidx.test.core.app.ActivityScenario.launchActivityForResult
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.permissions.shared.SettingsActivity
import com.android.healthconnect.controller.service.HealthPermissionManagerModule
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeDeviceInfoUtils
import com.android.healthconnect.controller.tests.utils.di.FakeHealthPermissionManager
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@UninstallModules(DeviceInfoUtilsModule::class, HealthPermissionManagerModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SettingsActivityTest {

    private lateinit var context: Context

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @BindValue
    val viewModel: AppPermissionViewModel = Mockito.mock(AppPermissionViewModel::class.java)
    @BindValue val deviceInfoUtils: DeviceInfoUtils = FakeDeviceInfoUtils()
    @BindValue val deviceUtils: DeviceUtils = FakeDeviceUtils()
    @BindValue val permissionManager: HealthPermissionManager = FakeHealthPermissionManager()

    @Before
    fun setup() = runTest {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        hiltRule.inject()
        (permissionManager as FakeHealthPermissionManager).setGrantedPermissionsForTest(
            TEST_APP_PACKAGE_NAME,
            listOf(),
        )
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData<Set<FitnessPermission>>(emptySet())
        }

        // Needed for the fragment
        whenever(viewModel.revokeAllHealthPermissionsState).then {
            MutableLiveData(AppPermissionViewModel.RevokeAllState.NotStarted)
        }
        whenever(viewModel.showDisableExerciseRouteEvent)
            .thenReturn(MediatorLiveData(AppPermissionViewModel.DisableExerciseRouteDialogEvent()))

        whenever(viewModel.allFitnessPermissionsGranted).then { MediatorLiveData(false) }
        whenever(viewModel.atLeastOneFitnessPermissionGranted).then { MediatorLiveData(false) }
        whenever(viewModel.atLeastOneHealthPermissionGranted).then { MediatorLiveData(false) }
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
        whenever(viewModel.lastReadPermissionDisconnected).then { MutableLiveData(false) }
        whenever(viewModel.isPackageSupported(any())).then { false }
    }

    @Test
    fun settingsActivityFinishes_whenHardwareUnsupported() = runTest {
        val intent = Intent(context, SettingsActivity::class.java)

        (deviceUtils as FakeDeviceUtils).setAreHealthPermissionsAvailable(false)

        launchActivityForResult<SettingsActivity>(intent).use { scenario ->
            onIdle()
            assertEquals(Lifecycle.State.DESTROYED, scenario.state)
        }
    }

    @Test
    fun settingsActivityStarts_whenHealthConnectUnavailable() = runTest {
        val intent = Intent(context, SettingsActivity::class.java)

        (deviceUtils as FakeDeviceUtils).setHealthConnectFullyAvailable(false)
        (deviceUtils as FakeDeviceUtils).setAreHealthPermissionsAvailable(true)

        launchActivityForResult<SettingsActivity>(intent).use { scenario ->
            onIdle()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun settingsActivityFinishes_whenNoPackageName_ifNoRationaleIntent_andNoPermissions() =
        runTest {
            val intent = Intent(context, SettingsActivity::class.java)
            val bundle = Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            intent.putExtras(bundle)

            whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { false }
            whenever(viewModel.shouldNavigateToAppPermissionsFragment(TEST_APP_PACKAGE_NAME)).then {
                false
            }

            launchActivityForResult<SettingsActivity>(intent).use { scenario ->
                scenario.result
                assertThat(scenario.state).isEqualTo(Lifecycle.State.DESTROYED)
            }
        }

    @Test
    fun settingsActivity_navigatesToAppPermissionsFragment_ifRationaleIntentDeclared() = runTest {
        val intent = Intent(context, SettingsActivity::class.java)
        val bundle = Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
        intent.putExtras(bundle)

        whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { true }
        whenever(viewModel.shouldNavigateToAppPermissionsFragment(TEST_APP_PACKAGE_NAME)).then {
            true
        }

        launch<SettingsActivity>(intent).use { scenario ->
            onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun settingsActivity_navigatesToAppPermissionsFragment_ifNoRationaleIntentDeclared_andGrantedPermission() =
        runTest {
            val intent = Intent(context, SettingsActivity::class.java)
            val bundle = Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            intent.putExtras(bundle)

            whenever(viewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).then { false }
            whenever(viewModel.shouldNavigateToAppPermissionsFragment(TEST_APP_PACKAGE_NAME)).then {
                true
            }

            launch<SettingsActivity>(intent).use { scenario ->
                onView(withText(TEST_APP_NAME)).check(matches(isDisplayed()))
            }
        }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun settingsActivity_navigatesToManagePermissionsFragment_ifNoPackageName_healthConnectBrand() =
        runTest {
            val intent = Intent(context, SettingsActivity::class.java)

            launch<SettingsActivity>(intent).use { scenario ->
                onView(
                        withText(
                            "Apps with this permission can read and write your" +
                                " health and fitness data."
                        )
                    )
                    .check(matches(isDisplayed()))
            }
        }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun settingsActivity_navigatesToManagePermissionsFragment_ifNoPackageName_healthFitnessBrand() =
        runTest {
            val intent = Intent(context, SettingsActivity::class.java)

            launch<SettingsActivity>(intent).use { _ ->
                onView(
                        withText(
                            "Apps with this permission can read and write your health, fitness and wellness data. This includes data tracked from your devices and data stored in Health Connect"
                        )
                    )
                    .check(matches(isDisplayed()))
            }
        }
}
