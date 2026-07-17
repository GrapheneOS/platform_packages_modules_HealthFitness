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

package com.android.healthconnect.controller.tests.data.formatters

import android.content.Context
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.StepsRecord
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntrySourceInfoFormatter
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HealthDataEntrySourceInfoFormatterTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    @BindValue lateinit var appInfoReader: AppInfoReader
    @Inject lateinit var formatter: HealthDataEntrySourceInfoFormatter

    private lateinit var context: Context

    @Before
    fun setup() = runTest {
        context = InstrumentationRegistry.getInstrumentation().context
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
    }

    @Test
    fun formatSourceInfo_fullMetadata_returnsAllItems() = runBlocking {
        val device =
            Device.Builder()
                .setManufacturer("Google")
                .setModel("Pixel 9")
                .setType(Device.DEVICE_TYPE_PHONE)
                .setDisplayName("My Primary Phone")
                .setUdi("UDI12345")
                .build()
        val metadata =
            Metadata.Builder()
                .setId("test_id")
                .setDevice(device)
                .setRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
                .build()
        val stepsRecord =
            StepsRecord.Builder(metadata, Instant.now().minusSeconds(100), Instant.now(), 100)
                .build()

        val result = formatter.formatSourceInfo(stepsRecord)

        assertThat(result)
            .containsExactly(
                FormattedEntry.FormattedSectionTitle("Source info"),
                FormattedEntry.FormattedSessionDetail(
                    uuid = "test_id",
                    header = "Recording method",
                    headerA11y = "Recording method",
                    title = "Actively recorded",
                    titleA11y = "Actively recorded",
                ),
                FormattedEntry.FormattedSessionDetail(
                    uuid = "test_id",
                    header = "Device type",
                    headerA11y = "Device type",
                    title = "Phone",
                    titleA11y = "Phone",
                ),
                FormattedEntry.FormattedSessionDetail(
                    uuid = "test_id",
                    header = "Device model",
                    headerA11y = "Device model",
                    title = "Google Pixel 9",
                    titleA11y = "Google Pixel 9",
                ),
                FormattedEntry.FormattedSessionDetail(
                    uuid = "test_id",
                    header = "Device name",
                    headerA11y = "Device name",
                    title = "My Primary Phone",
                    titleA11y = "My Primary Phone",
                ),
                FormattedEntry.FormattedSessionDetail(
                    uuid = "test_id",
                    header = "Device UDI",
                    headerA11y = "Device UDI",
                    title = "UDI12345",
                    titleA11y = "UDI12345",
                ),
            )
            .inOrder()
    }

    @Test
    fun formatSourceInfo_missingDeviceAndRecordingMethod_hidesItems() = runBlocking {
        val emptyMetadata = Metadata.Builder().setId("test_id").build()
        val stepsRecord =
            StepsRecord.Builder(emptyMetadata, Instant.now().minusSeconds(100), Instant.now(), 100)
                .build()

        val result = formatter.formatSourceInfo(stepsRecord)

        assertThat(result)
            .containsExactly(FormattedEntry.FormattedSectionTitle("Source info"))
            .inOrder()
    }

    @Test
    fun formatDeviceModel_combinesManufacturerAndModel() {
        val dev1 = Device.Builder().setManufacturer("Google").setModel("Pixel 9").build()
        assertThat(formatter.formatDeviceModel(dev1)).isEqualTo("Google Pixel 9")

        val dev2 = Device.Builder().setManufacturer("Google").setModel("Google Pixel 9").build()
        assertThat(formatter.formatDeviceModel(dev2)).isEqualTo("Google Pixel 9")

        val dev3 = Device.Builder().setManufacturer("Samsung").setModel("").build()
        assertThat(formatter.formatDeviceModel(dev3)).isEqualTo("Samsung")

        val dev4 = Device.Builder().setManufacturer("").setModel("Generic Watch").build()
        assertThat(formatter.formatDeviceModel(dev4)).isEqualTo("Generic Watch")

        val dev5 = Device.Builder().build()
        assertThat(formatter.formatDeviceModel(dev5)).isNull()
    }

    @Test
    fun formatDeviceType_returnsCorrectLabel() {
        assertThat(formatter.formatDeviceType(Device.DEVICE_TYPE_WATCH)).isEqualTo("Watch")
        assertThat(formatter.formatDeviceType(Device.DEVICE_TYPE_PHONE)).isEqualTo("Phone")
        assertThat(formatter.formatDeviceType(Device.DEVICE_TYPE_SCALE)).isEqualTo("Scale")
        assertThat(formatter.formatDeviceType(Device.DEVICE_TYPE_UNKNOWN)).isNull()
    }

    @Test
    fun formatRecordingMethod_returnsCorrectLabel() {
        assertThat(formatter.formatRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED))
            .isEqualTo("Actively recorded")
        assertThat(
                formatter.formatRecordingMethod(Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED)
            )
            .isEqualTo("Automatically recorded")
        assertThat(formatter.formatRecordingMethod(Metadata.RECORDING_METHOD_MANUAL_ENTRY))
            .isEqualTo("Manual entry")
        assertThat(formatter.formatRecordingMethod(Metadata.RECORDING_METHOD_UNKNOWN)).isNull()
    }
}
