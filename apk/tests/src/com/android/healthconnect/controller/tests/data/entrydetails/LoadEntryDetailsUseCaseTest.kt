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

package com.android.healthconnect.controller.tests.data.entrydetails

import android.content.Context
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingIds
import android.health.connect.ReadRecordsResponse
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.StepsRecord
import android.os.OutcomeReceiver
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entrydetails.LoadDataEntryInput
import com.android.healthconnect.controller.data.entrydetails.LoadEntryDetailsUseCase
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntryDetailsFormatter
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntryFormatter
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.getStepsRecord
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthfitness.beta.Flags.FLAG_SOURCE_INFO_UI
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub

@OptIn(ExperimentalCoroutinesApi::class)
@UninstallModules(HealthManagerModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LoadEntryDetailsUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @Inject lateinit var healthDataEntryFormatter: HealthDataEntryFormatter
    @Inject lateinit var entryDetailsFormatter: HealthDataEntryDetailsFormatter

    @BindValue lateinit var appInfoReader: AppInfoReader
    @BindValue val healthConnectManager: HealthConnectManager = mock()

    private lateinit var context: Context
    private lateinit var loadEntryDetailsUseCase: LoadEntryDetailsUseCase

    @Before
    fun setup() = runTest {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        loadEntryDetailsUseCase =
            LoadEntryDetailsUseCase(
                context,
                healthConnectManager,
                healthDataEntryFormatter,
                entryDetailsFormatter,
                Dispatchers.Main,
            )
    }

    @Test
    @EnableFlags(FLAG_SOURCE_INFO_UI)
    fun execute_sourceInfoUiEnabled_addsHeaderTitle() = runTest {
        val stepsRecord = getStepsRecord(100, NOW)
        healthConnectManager.stub {
            on { readRecords<Record>(any(), any(), any()) } doAnswer
                { invocation ->
                    val request = invocation.arguments[0] as ReadRecordsRequestUsingIds<*>
                    @Suppress("UNCHECKED_CAST")
                    val receiver =
                        invocation.arguments[2]
                            as OutcomeReceiver<ReadRecordsResponse<Record>, Throwable>
                    if (request.recordType == StepsRecord::class.java) {
                        receiver.onResult(ReadRecordsResponse(listOf(stepsRecord), -1))
                    } else {
                        receiver.onResult(ReadRecordsResponse(emptyList<Record>(), -1))
                    }
                    null
                }
        }

        val input =
            LoadDataEntryInput(
                permissionType = FitnessPermissionType.STEPS,
                entryId = "test_id",
                showDataOrigin = true,
            )

        val result = loadEntryDetailsUseCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val data = (result as UseCaseResults.Success).data
        assertThat(data.first()).isInstanceOf(FormattedEntry.FormattedSectionTitle::class.java)
        assertThat((data.first() as FormattedEntry.FormattedSectionTitle).title)
            .isEqualTo(context.getString(R.string.entry_data_section_title))
    }

    @Test
    @DisableFlags(FLAG_SOURCE_INFO_UI)
    fun execute_sourceInfoUiDisabled_doesNotAddHeaderTitle() = runTest {
        val stepsRecord = getStepsRecord(100, NOW)
        healthConnectManager.stub {
            on { readRecords<Record>(any(), any(), any()) } doAnswer
                { invocation ->
                    val request = invocation.arguments[0] as ReadRecordsRequestUsingIds<*>
                    @Suppress("UNCHECKED_CAST")
                    val receiver =
                        invocation.arguments[2]
                            as OutcomeReceiver<ReadRecordsResponse<Record>, Throwable>
                    if (request.recordType == StepsRecord::class.java) {
                        receiver.onResult(ReadRecordsResponse(listOf(stepsRecord), -1))
                    } else {
                        receiver.onResult(ReadRecordsResponse(emptyList<Record>(), -1))
                    }
                    null
                }
        }

        val input =
            LoadDataEntryInput(
                permissionType = FitnessPermissionType.STEPS,
                entryId = "test_id",
                showDataOrigin = true,
            )

        val result = loadEntryDetailsUseCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val data = (result as UseCaseResults.Success).data
        assertThat(data.first()).isNotInstanceOf(FormattedEntry.FormattedSectionTitle::class.java)
    }
}
