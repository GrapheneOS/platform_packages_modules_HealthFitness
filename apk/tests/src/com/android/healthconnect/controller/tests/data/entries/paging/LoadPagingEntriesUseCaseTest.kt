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

package com.android.healthconnect.controller.tests.data.entries.paging

import android.content.Context
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.ReadMedicalResourcesInitialRequest
import android.health.connect.ReadMedicalResourcesResponse
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.datatypes.MedicalDataSource
import android.health.connect.datatypes.MedicalResource
import android.health.connect.datatypes.MenstruationFlowRecord
import android.health.connect.datatypes.MenstruationPeriodRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.StepsCadenceRecord
import android.health.connect.datatypes.StepsRecord
import android.os.OutcomeReceiver
import androidx.paging.AsyncPagingDataDiffer
import androidx.paging.PagingData
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.entries.paging.LoadPagingEntriesInput
import com.android.healthconnect.controller.data.entries.paging.LoadPagingEntriesUseCase
import com.android.healthconnect.controller.data.formatters.MenstruationPeriodFormatter
import com.android.healthconnect.controller.data.formatters.medical.MedicalEntryFormatter
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntryFormatter
import com.android.healthconnect.controller.data.shared.displayTime
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.shared.app.MedicalDataSourceReader
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.devices.api.FakeGetCurrentDeviceIdUseCase
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_DATA_SOURCE
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthconnect.controller.tests.utils.getMetaData
import com.android.healthconnect.controller.tests.utils.getStepsRecord
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.randomInstant
import com.android.healthconnect.controller.utils.toInstantAtStartOfDay
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.time.Duration.ofDays
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.stub
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@UninstallModules(HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
class LoadPagingEntriesUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    @Inject lateinit var healthDataEntryFormatter: HealthDataEntryFormatter
    @Inject lateinit var menstruationPeriodFormatter: MenstruationPeriodFormatter
    @Inject lateinit var medicalEntryFormatter: MedicalEntryFormatter

    @BindValue val healthConnectManager: HealthConnectManager = mock()
    @BindValue val dataSourceReader: MedicalDataSourceReader = mock()

    private lateinit var context: Context
    private lateinit var loadEntriesHelper: LoadEntriesHelper
    private lateinit var useCase: LoadPagingEntriesUseCase
    private lateinit var spiedHealthDataEntryFormatter: HealthDataEntryFormatter
    private val fakeGetCurrentDeviceIdUseCase =
        fakeUseCaseRule.watch(FakeGetCurrentDeviceIdUseCase())

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().context
        context.setLocale(Locale.US)
        hiltRule.inject()

        spiedHealthDataEntryFormatter = spy(healthDataEntryFormatter)

        loadEntriesHelper =
            LoadEntriesHelper(
                context,
                Dispatchers.Main,
                spiedHealthDataEntryFormatter,
                menstruationPeriodFormatter,
                healthConnectManager,
                dataSourceReader,
                fakeGetCurrentDeviceIdUseCase,
            )

        useCase =
            LoadPagingEntriesUseCase(
                loadEntriesHelper = loadEntriesHelper,
                healthConnectManager = healthConnectManager,
                medicalEntryFormatter = medicalEntryFormatter,
                dataSourceReader = dataSourceReader,
                menstruationPeriodFormatter = menstruationPeriodFormatter,
                dispatcher = Dispatchers.Main,
            )
    }

    @Test
    fun execute_fitnessPermissionType_returnsFormattedFitnessPagingDataFlow() = runTest {
        val stepsDate = LocalDate.of(2023, 4, 5)

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.STEPS,
                packageName = null,
                displayedStartTime = stepsDate.toInstantAtStartOfDay(),
                period = DateNavigationPeriod.PERIOD_DAY,
                pageSize = 10,
            )

        val stepsRecord = getStepsRecord(100, stepsDate.randomInstant())

        mockReadRecordsCall(listOf(stepsRecord))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedEntry =
            healthDataEntryFormatter.format(stepsRecord, showDataOrigin = true)

        assertThat(extractedItems).containsExactly(expectedFormattedEntry)
    }

    @Test
    fun execute_medicalPermissionType_returnsFormattedMedicalPagingDataFlow() = runTest {
        val input =
            LoadPagingEntriesInput.Medical(
                permissionType = MedicalPermissionType.VACCINES,
                packageName = TEST_APP_PACKAGE_NAME,
                pageSize = 10,
            )

        whenever(dataSourceReader.fromPackageName(any()))
            .thenReturn(listOf(TEST_MEDICAL_DATA_SOURCE))
        whenever(dataSourceReader.fromDataSourceId(any()))
            .thenReturn(listOf(TEST_MEDICAL_DATA_SOURCE))
        mockReadMedicalResourcesCall(listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedEntry =
            medicalEntryFormatter.formatResource(
                TEST_MEDICAL_RESOURCE_IMMUNIZATION,
                showDataOrigin = false,
            )

        assertThat(extractedItems).containsExactly(expectedFormattedEntry)
    }

    @Test
    fun execute_fitnessPermissionType_insertsDateHeaders_whenPeriodIsNotDay() = runTest {
        // Arrange two records on two distinct days
        val date1 = LocalDate.of(2023, 4, 5)
        val date2 = LocalDate.of(2023, 4, 6)

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.STEPS,
                packageName = null,
                displayedStartTime = date1.toInstantAtStartOfDay(),
                period = DateNavigationPeriod.PERIOD_WEEK, // Triggers insertSeparators
                pageSize = 10,
            )

        val stepsRecord1 = getStepsRecord(100, date1.randomInstant())
        val stepsRecord2 = getStepsRecord(200, date2.randomInstant())

        mockReadRecordsCall(listOf(stepsRecord1, stepsRecord2))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedRecord1 =
            healthDataEntryFormatter.format(stepsRecord1, showDataOrigin = true)
        val expectedFormattedRecord2 =
            healthDataEntryFormatter.format(stepsRecord2, showDataOrigin = true)
        val expectedSeparator1 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(stepsRecord1.displayTime())
            )
        val expectedSeparator2 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(stepsRecord2.displayTime())
            )

        // Assert: We expect [Header -> Item 2 -> Header -> Item 1]
        assertThat(extractedItems).hasSize(4)

        assertThat(extractedItems[0]).isEqualTo(expectedSeparator2)
        assertThat(extractedItems[1]).isEqualTo(expectedFormattedRecord2)
        assertThat(extractedItems[2]).isEqualTo(expectedSeparator1)
        assertThat(extractedItems[3]).isEqualTo(expectedFormattedRecord1)
    }

    @Test
    fun execute_fitnessPermissionType_omitsDateHeaders_whenPeriodIsDay() = runTest {
        val date1 = LocalDate.of(2023, 4, 5)
        val date2 = LocalDate.of(2023, 4, 6)

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.STEPS,
                packageName = null,
                displayedStartTime = date1.toInstantAtStartOfDay(),
                period = DateNavigationPeriod.PERIOD_DAY, // Should bypass headers
                pageSize = 10,
            )

        val stepsRecord1 = getStepsRecord(100, date1.randomInstant())
        val stepsRecord2 = getStepsRecord(200, date2.randomInstant())

        mockReadRecordsCall(listOf(stepsRecord1, stepsRecord2))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedRecord1 =
            healthDataEntryFormatter.format(stepsRecord1, showDataOrigin = true)
        val expectedFormattedRecord2 =
            healthDataEntryFormatter.format(stepsRecord2, showDataOrigin = true)

        assertThat(extractedItems).hasSize(2)
        assertThat(extractedItems)
            .containsExactly(expectedFormattedRecord2, expectedFormattedRecord1)
            .inOrder()
    }

    @Test
    fun execute_fitnessPermissionType_groupsSameDayRecordsUnderSingleHeader() = runTest {
        // Arrange: 1 record on Day 1, 2 records on Day 2
        val date1 = LocalDate.of(2023, 4, 5)
        val date2 = LocalDate.of(2023, 4, 6)

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.STEPS,
                packageName = null,
                displayedStartTime = date1.toInstantAtStartOfDay(),
                period = DateNavigationPeriod.PERIOD_WEEK, // Triggers insertSeparators
                pageSize = 10,
            )

        val stepsRecord1 = getStepsRecord(100, date1.randomInstant())
        val stepsRecord2 = getStepsRecord(200, date2.toInstantAtStartOfDay().plusSeconds(1000))
        val stepsRecord3 = getStepsRecord(300, date2.toInstantAtStartOfDay().plusSeconds(2000))

        mockReadRecordsCall(listOf(stepsRecord1, stepsRecord2, stepsRecord3))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedRecord1 =
            healthDataEntryFormatter.format(stepsRecord1, showDataOrigin = true)
        val expectedFormattedRecord2 =
            healthDataEntryFormatter.format(stepsRecord2, showDataOrigin = true)
        val expectedFormattedRecord3 =
            healthDataEntryFormatter.format(stepsRecord3, showDataOrigin = true)
        val expectedSeparator1 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(stepsRecord1.displayTime())
            )
        val expectedSeparator2 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(stepsRecord2.displayTime())
            )

        assertThat(extractedItems).hasSize(5)
        assertThat(extractedItems[0]).isEqualTo(expectedSeparator2)
        assertThat(extractedItems[1]).isEqualTo(expectedFormattedRecord3)
        assertThat(extractedItems[2]).isEqualTo(expectedFormattedRecord2)
        assertThat(extractedItems[3]).isEqualTo(expectedSeparator1)
        assertThat(extractedItems[4]).isEqualTo(expectedFormattedRecord1)
    }

    @Test
    fun execute_fitnessPermissionType_filtersOutFailedFormattingRecords() = runTest {
        val stepsDate = LocalDate.of(2023, 4, 5)

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.STEPS,
                packageName = null,
                displayedStartTime = stepsDate.toInstantAtStartOfDay(),
                period = DateNavigationPeriod.PERIOD_DAY,
                pageSize = 10,
            )

        val stepsRecord1 = getStepsRecord(100, stepsDate.randomInstant())
        val stepsRecord2 = getStepsRecord(200, stepsDate.randomInstant())

        mockReadRecordsCall(listOf(stepsRecord1, stepsRecord2))

        // Stub formatting for stepsRecord1 to throw an exception
        whenever(spiedHealthDataEntryFormatter.format(stepsRecord1, true))
            .thenThrow(RuntimeException("Formatting failed!"))

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedFormattedRecord2 =
            healthDataEntryFormatter.format(stepsRecord2, showDataOrigin = true)

        assertThat(extractedItems).containsExactly(expectedFormattedRecord2)
    }

    @Test
    fun execute_menstruationPermissionType_dayPeriod_returnsFormattedData() = runTest {
        val displayedDate = LocalDate.of(2022, 10, 20)
        val displayedStart = displayedDate.toInstantAtStartOfDay()

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.MENSTRUATION,
                packageName = TEST_APP_PACKAGE_NAME,
                displayedStartTime = displayedStart,
                period = DateNavigationPeriod.PERIOD_DAY,
                pageSize = 10,
            )

        val menstruationPeriodRecords =
            listOf(
                MenstruationPeriodRecord.Builder(getMetaData(), NOW, NOW.plus(ofDays(5))).build(),
                MenstruationPeriodRecord.Builder(
                        getMetaData(),
                        NOW.minus(ofDays(1)),
                        NOW.plus(ofDays(2)),
                    )
                    .build(),
            )
        val menstruationFlowRecords =
            listOf(
                MenstruationFlowRecord.Builder(
                        getMetaData(),
                        NOW,
                        MenstruationFlowRecord.MenstruationFlowType.FLOW_HEAVY,
                    )
                    .build()
            )

        mockMenstruationCall(menstruationPeriodRecords, menstruationFlowRecords)

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        assertThat(extractedItems).hasSize(3)

        val entry1 = extractedItems[0] as FormattedEntry.FormattedDataEntry
        val entry2 = extractedItems[1] as FormattedEntry.FormattedDataEntry
        val entry3 = extractedItems[2] as FormattedEntry.FormattedDataEntry

        assertThat(entry1.title).isEqualTo("Period day 1 of 6")
        assertThat(entry2.title).isEqualTo("Heavy flow")
        assertThat(entry3.title).isEqualTo("Period day 2 of 4")
    }

    @Test
    fun execute_menstruationPermissionType_weekPeriod_returnsFormattedData() = runTest {
        val displayedDate = LocalDate.of(2022, 10, 17)
        val displayedStart = displayedDate.toInstantAtStartOfDay()

        val input =
            LoadPagingEntriesInput.Fitness(
                permissionType = FitnessPermissionType.MENSTRUATION,
                packageName = TEST_APP_PACKAGE_NAME,
                displayedStartTime = displayedStart,
                period = DateNavigationPeriod.PERIOD_WEEK,
                pageSize = 10,
            )

        val menstruationPeriodRecords =
            listOf(
                MenstruationPeriodRecord.Builder(getMetaData(), NOW, NOW.plus(ofDays(5))).build(),
                MenstruationPeriodRecord.Builder(
                        getMetaData(),
                        NOW.minus(ofDays(1)),
                        NOW.plus(ofDays(2)),
                    )
                    .build(),
            )
        val menstruationFlowRecords =
            listOf(
                MenstruationFlowRecord.Builder(
                        getMetaData(),
                        NOW,
                        MenstruationFlowRecord.MenstruationFlowType.FLOW_HEAVY,
                    )
                    .build(),
                MenstruationFlowRecord.Builder(
                        getMetaData(),
                        NOW.minus(ofDays(2)),
                        MenstruationFlowRecord.MenstruationFlowType.FLOW_LIGHT,
                    )
                    .build(),
            )

        mockMenstruationCall(menstruationPeriodRecords, menstruationFlowRecords)

        val result = useCase.invoke(input)
        assertThat(result is UseCaseResults.Success).isTrue()
        val pagingDataFlow = (result as UseCaseResults.Success).data
        val extractedItems = pagingDataFlow.collectAndExtract(this)

        val expectedSeparator1 =
            FormattedEntry.EntryDateSectionHeader(loadEntriesHelper.getSectionTitle(NOW))
        val expectedSeparator2 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(NOW.minus(ofDays(1)))
            )
        val expectedSeparator3 =
            FormattedEntry.EntryDateSectionHeader(
                loadEntriesHelper.getSectionTitle(NOW.minus(ofDays(2)))
            )

        assertThat(extractedItems).hasSize(7)

        assertThat(extractedItems[0]).isEqualTo(expectedSeparator1)
        assertThat((extractedItems[1] as FormattedEntry.FormattedDataEntry).title)
            .isEqualTo("Period (6 days)")
        assertThat((extractedItems[2] as FormattedEntry.FormattedDataEntry).title)
            .isEqualTo("Heavy flow")

        assertThat(extractedItems[3]).isEqualTo(expectedSeparator2)
        assertThat((extractedItems[4] as FormattedEntry.FormattedDataEntry).title)
            .isEqualTo("Period (4 days)")

        assertThat(extractedItems[5]).isEqualTo(expectedSeparator3)
        assertThat((extractedItems[6] as FormattedEntry.FormattedDataEntry).title)
            .isEqualTo("Light flow")
    }

    @Test
    fun execute_menstruationPermissionType_dayPeriod_recordEndingAtStartOfDay_returnsFormattedData() =
        runTest {
            val displayedDate = LocalDate.of(2022, 10, 20)
            val todayStart = displayedDate.toInstantAtStartOfDay()
            val yesterdayStart = todayStart.minus(ofDays(1))

            val menstruationPeriodRecord =
                MenstruationPeriodRecord.Builder(getMetaData(), yesterdayStart, todayStart).build()

            mockMenstruationCall(listOf(menstruationPeriodRecord), emptyList())

            val input =
                LoadPagingEntriesInput.Fitness(
                    permissionType = FitnessPermissionType.MENSTRUATION,
                    packageName = TEST_APP_PACKAGE_NAME,
                    displayedStartTime = todayStart,
                    period = DateNavigationPeriod.PERIOD_DAY,
                    pageSize = 10,
                )

            val result = useCase.invoke(input)
            assertThat(result is UseCaseResults.Success).isTrue()
            val pagingDataFlow = (result as UseCaseResults.Success).data
            val extractedItems = pagingDataFlow.collectAndExtract(this)

            assertThat(extractedItems).hasSize(1)
            assertThat((extractedItems[0] as FormattedEntry.FormattedDataEntry).title)
                .isEqualTo("Period day 2 of 2")
        }

    private suspend fun <T : Any> Flow<PagingData<T>>.collectAndExtract(
        coroutineScope: CoroutineScope
    ): List<T> {
        val differ =
            AsyncPagingDataDiffer(
                diffCallback =
                    object : DiffUtil.ItemCallback<T>() {
                        override fun areItemsTheSame(oldItem: T, newItem: T): Boolean =
                            oldItem == newItem

                        override fun areContentsTheSame(oldItem: T, newItem: T): Boolean =
                            oldItem == newItem
                    },
                updateCallback =
                    object : ListUpdateCallback {

                        override fun onInserted(position: Int, count: Int) {}

                        override fun onRemoved(position: Int, count: Int) {}

                        override fun onMoved(fromPosition: Int, toPosition: Int) {}

                        override fun onChanged(position: Int, count: Int, payload: Any?) {}
                    },
                mainDispatcher = Dispatchers.Main,
            )

        val job = coroutineScope.launch {
            this@collectAndExtract.collectLatest { pagingData -> differ.submitData(pagingData) }
        }

        // Yield to allow differ to collect and submit data from Pager
        delay(100)
        val list = differ.snapshot().items.toList()
        job.cancel()
        return list
    }

    private fun mockReadMedicalResourcesCall(medicalResources: List<MedicalResource>) {
        healthConnectManager.stub {
            on {
                readMedicalResources(
                    any<ReadMedicalResourcesInitialRequest>(),
                    any<Executor>(),
                    any<OutcomeReceiver<ReadMedicalResourcesResponse, HealthConnectException>>(),
                )
            } doReturnResult Result.success(ReadMedicalResourcesResponse(medicalResources, null, 0))

            on {
                getMedicalDataSources(
                    any<List<String>>(),
                    any<Executor>(),
                    any<OutcomeReceiver<List<MedicalDataSource>, HealthConnectException>>(),
                )
            } doReturnResult Result.success(listOf(TEST_MEDICAL_DATA_SOURCE))
        }
    }

    private fun mockReadRecordsCall(stepRecords: List<StepsRecord>) {
        healthConnectManager.stub {
            on {
                readRecords(
                    argThat<ReadRecordsRequestUsingFilters<Record>> { request ->
                        request?.recordType == StepsRecord::class.java
                    },
                    any(),
                    any(),
                )
            } doReturnResult Result.success(ReadRecordsResponse(stepRecords, -1L))

            on {
                readRecords(
                    argThat<ReadRecordsRequestUsingFilters<Record>> { request ->
                        request?.recordType == StepsCadenceRecord::class.java
                    },
                    any(),
                    any(),
                )
            } doReturnResult Result.success(ReadRecordsResponse(emptyList(), -1L))
        }
    }

    private fun mockMenstruationCall(
        menstruationPeriodRecords: List<MenstruationPeriodRecord>,
        menstruationFlowRecords: List<MenstruationFlowRecord>,
    ) {
        healthConnectManager.stub {
            on {
                readRecords(
                    argThat<ReadRecordsRequestUsingFilters<Record>> { request ->
                        request != null &&
                            request.recordType == MenstruationPeriodRecord::class.java
                    },
                    any(),
                    any(),
                )
            } doReturnResult Result.success(ReadRecordsResponse(menstruationPeriodRecords, -1L))

            on {
                readRecords(
                    argThat<ReadRecordsRequestUsingFilters<Record>> { request ->
                        request != null && request.recordType == MenstruationFlowRecord::class.java
                    },
                    any(),
                    any(),
                )
            } doReturnResult Result.success(ReadRecordsResponse(menstruationFlowRecords, -1L))
        }
    }
}
