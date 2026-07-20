/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.healthconnect.controller.tests.safetycenter

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.Intent.ACTION_BOOT_COMPLETED
import android.content.pm.PackageManager
import android.health.connect.common.DeviceUtils
import android.safetycenter.SafetyCenterManager
import android.safetycenter.SafetyCenterManager.ACTION_REFRESH_SAFETY_SOURCES
import android.safetycenter.SafetyCenterManager.EXTRA_REFRESH_SAFETY_SOURCE_IDS
import android.safetycenter.SafetyEvent
import android.safetycenter.SafetyEvent.SAFETY_EVENT_TYPE_DEVICE_REBOOTED
import android.safetycenter.SafetyEvent.SAFETY_EVENT_TYPE_REFRESH_REQUESTED
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.healthconnect.testing.unittest.FakeDeviceUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.safetycenter.HealthConnectSafetySource
import com.android.healthconnect.controller.safetycenter.HealthConnectSafetySource.Companion.HEALTH_CONNECT_SOURCE_ID
import com.android.healthconnect.controller.safetycenter.SafetyCenterManagerWrapper
import com.android.healthconnect.controller.safetycenter.SafetySourceBroadcastReceiver
import com.android.healthfitness.flags.Flags.FLAG_DEVICE_UTILS_PROFILE_FIX
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@UninstallModules(DeviceInfoUtilsModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SafetySourceBroadcastReceiverTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val hiltRule = HiltAndroidRule(this)

    private val mockContext = mock<Context>()
    private val mockPackageManager = mock<PackageManager>()

    @BindValue val mockSafetySource = mock<HealthConnectSafetySource>()
    @BindValue val mockSafetyCenterManagerWrapper = mock<SafetyCenterManagerWrapper>()
    @BindValue val mockDeviceInfoUtils = mock<DeviceInfoUtils>()
    @BindValue val mockDeviceUtils: DeviceUtils = FakeDeviceUtils()
    private val fakeDeviceUtils get() = mockDeviceUtils as FakeDeviceUtils

    private val receiver = SafetySourceBroadcastReceiver()

    private val legacySettingsComponentName =
        ComponentName(
            "com.android.healthconnect.controller",
            "com.android.healthconnect.controller.LegacySettingsEntryPoint",
        )

    @Before
    fun setUp() {
        hiltRule.inject()

        receiver.safetySource = mockSafetySource
        receiver.safetyCenterManagerWrapper = mockSafetyCenterManagerWrapper
        receiver.deviceUtils = mockDeviceUtils

        val realContext = ApplicationProvider.getApplicationContext<Context>()
        whenever(mockContext.applicationContext).thenReturn(realContext.applicationContext)
        whenever(mockContext.packageName).thenReturn("com.android.healthconnect.controller")
        whenever(mockContext.packageManager).thenReturn(mockPackageManager)
    }

    @Test
    fun onReceive_whenSafetyCenterDisabled_andHealthConnectFullyAvailable_enablesLegacyEntryPoint() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(false)
        fakeDeviceUtils.setHealthConnectFullyAvailable(true)

        val intent = Intent(ACTION_BOOT_COMPLETED)
        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_ENABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
    }

    @Test
    fun onReceive_whenSafetyCenterDisabled_andHealthConnectNotFullyAvailable_disablesLegacyEntryPoint() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(false)
        fakeDeviceUtils.setHealthConnectFullyAvailable(false)

        val intent = Intent(ACTION_BOOT_COMPLETED)
        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_DISABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
    }

    @Test
    @EnableFlags(FLAG_DEVICE_UTILS_PROFILE_FIX)
    fun onReceive_whenSafetyCenterEnabled_andProfileFixEnabled_andHealthConnectNotFullyAvailable_returnsEarly() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(true)
        fakeDeviceUtils.setHealthConnectFullyAvailable(false)

        val intent = Intent(ACTION_BOOT_COMPLETED)
        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_DISABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
        verify(mockSafetySource, never()).setSafetySourceData(any(), any())
    }

    @Test
    @DisableFlags(FLAG_DEVICE_UTILS_PROFILE_FIX)
    fun onReceive_whenSafetyCenterEnabled_andProfileFixDisabled_andIsProfile_returnsEarly() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(true)
        fakeDeviceUtils.setIsProfile(true)

        val intent = Intent(ACTION_BOOT_COMPLETED)
        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_DISABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
        verify(mockSafetySource, never()).setSafetySourceData(any(), any())
    }

    @Test
    @EnableFlags(FLAG_DEVICE_UTILS_PROFILE_FIX)
    fun onReceive_whenSafetyCenterEnabled_andProfileFixEnabled_andHealthConnectFullyAvailable_processesBootCompleted() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(true)
        fakeDeviceUtils.setHealthConnectFullyAvailable(true)

        val intent = Intent(ACTION_BOOT_COMPLETED)
        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_DISABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
        verify(mockSafetySource).setSafetySourceData(eq(mockContext), any())
    }

    @Test
    @EnableFlags(FLAG_DEVICE_UTILS_PROFILE_FIX)
    fun onReceive_whenSafetyCenterEnabled_andProfileFixEnabled_andHealthConnectFullyAvailable_processesRefreshRequest() {
        whenever(mockSafetyCenterManagerWrapper.isEnabled(mockContext)).thenReturn(true)
        fakeDeviceUtils.setHealthConnectFullyAvailable(true)

        val intent = Intent(ACTION_REFRESH_SAFETY_SOURCES)
        intent.putExtra(EXTRA_REFRESH_SAFETY_SOURCE_IDS, arrayOf(HEALTH_CONNECT_SOURCE_ID))
        val broadcastIdExtra = SafetyCenterManager.EXTRA_REFRESH_SAFETY_SOURCES_BROADCAST_ID
        intent.putExtra(broadcastIdExtra, "test_broadcast_id")

        receiver.onReceive(mockContext, intent)

        verify(mockPackageManager)
            .setComponentEnabledSetting(
                eq(legacySettingsComponentName),
                eq(PackageManager.COMPONENT_ENABLED_STATE_DISABLED),
                eq(PackageManager.DONT_KILL_APP),
            )
        verify(mockSafetySource).setSafetySourceData(eq(mockContext), any())
    }
}
