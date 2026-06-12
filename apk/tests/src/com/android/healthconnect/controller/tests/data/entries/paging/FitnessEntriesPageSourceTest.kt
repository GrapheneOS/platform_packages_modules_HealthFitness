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

import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.MenstruationPeriodRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.StepsCadenceRecord
import android.health.connect.datatypes.StepsRecord
import android.os.OutcomeReceiver
import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.data.entries.paging.FitnessEntriesPageSource
import com.android.healthconnect.controller.data.shared.displayTime
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthconnect.controller.tests.utils.getMetaDataWithUniqueIds
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.Duration.ofDays
import java.time.Instant
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FitnessEntriesPageSourceTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    private val healthConnectManager: HealthConnectManager = mock()

    private val filterStart = Instant.parse("2026-06-04T23:00:00Z")
    private val filterEnd = Instant.parse("2026-06-05T22:59:59.999Z")
    private val dayFilter =
        TimeInstantRangeFilter.Builder().setStartTime(filterStart).setEndTime(filterEnd).build()

    private val recordTypes = setOf(StepsRecord::class.java, StepsCadenceRecord::class.java)

    private lateinit var pageSource: FitnessEntriesPageSource

    @Before
    fun setup() {
        hiltRule.inject()
        pageSource =
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = recordTypes,
                filter = dayFilter,
                packageName = null,
                dispatcher = Dispatchers.Main,
            )
    }

    @Test
    fun load_initialLoad_noLimitHit_returnsAllDataAndNullNextKey() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T15:00:00Z")
        val s1 = getStepsRecord(100, t1)
        val c1 = getStepsCadenceRecord(t2)

        stubHealthConnectManager(listOf(s1, c1))

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 10,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // Should return all records sorted descending
        assertThat(result.data).containsExactly(s1, c1).inOrder()
        assertThat(result.prevKey).isNull()
        assertThat(result.nextKey).isNull()

        // Verify exactly 1 query per type (2 total) and no cutoff queries
        val requestCaptor = argumentCaptor<ReadRecordsRequestUsingFilters<Record>>()
        verify(healthConnectManager, times(2))
            .readRecords(
                requestCaptor.capture(),
                any<Executor>(),
                any<OutcomeReceiver<ReadRecordsResponse<Record>, HealthConnectException>>(),
            )
        requestCaptor.allValues.forEach { request -> assertThat(request.pageSize).isEqualTo(10) }
    }

    @Test
    fun load_initialLoad_oneTypeHitsLimit_appliesCutoffAndReturnsNextKey() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T18:00:00Z")
        val t3 = Instant.parse("2026-06-05T16:00:00Z")
        val tc1 = Instant.parse("2026-06-05T19:00:00Z")
        val tc2 = Instant.parse("2026-06-05T15:00:00Z")
        val tc3 = Instant.parse("2026-06-05T14:00:00Z")

        val s1 = getStepsRecord(100, t1)
        val s2 = getStepsRecord(200, t2)
        val s3 = getStepsRecord(300, t3)
        val c1 = getStepsCadenceRecord(tc1)
        val c2 = getStepsCadenceRecord(tc2)
        val c3 = getStepsCadenceRecord(tc3)

        stubHealthConnectManager(listOf(s1, s2, s3, c1, c2, c3))

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 2,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // loadSize = 2.
        // Steps queries first 2: s1 (20:00), s2 (18:00). Hits limit! Oldest = s2 (18:00).
        // Cadence queries first 2: c1 (19:00), c2 (15:00). Hits limit! Oldest = c2 (15:00).
        // cutoffInstant = max(18:00, 15:00) = 18:00.
        // Discards records < 18:00 (c2 is at 15:00, so c2 is discarded).
        // Cutoff query at 18:00:
        // Steps query at 18:00 returns s2.
        // Cadence query at 18:00 returns empty.
        // Combined distinct page data: s1 (20:00), c1 (19:00), s2 (18:00).
        assertThat(result.data).containsExactly(s1, c1, s2).inOrder()

        // nextKey.endTime = 18:00 - 1ms = 17:59:59.999Z
        assertThat(result.nextKey?.startTime).isEqualTo(filterStart)
        assertThat(result.nextKey?.endTime).isEqualTo(Instant.parse("2026-06-05T17:59:59.999Z"))

        // Verify 2 load queries + 2 cutoff queries = 4 total
        verify(healthConnectManager, times(4)).readRecords<Record>(any(), any(), any())
    }

    @Test
    fun load_sameTimestampRecords_abovePageSize_returnsAllAndAppliesCutoff() = runTest {
        val sameTime = Instant.parse("2026-06-05T10:00:00Z")
        val r1 = getStepsRecord(10, sameTime)
        val r2 = getStepsRecord(20, sameTime)
        val r3 = getStepsRecord(30, sameTime)
        val r4 = getStepsRecord(40, sameTime)
        val r5 = getStepsRecord(50, sameTime)

        stubHealthConnectManager(listOf(r1, r2, r3, r4, r5))

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 3,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // loadSize = 3. Steps returns r1, r2, r3. Hits limit!
        // cutoffInstant = 10:00:00Z.
        // Cutoff query at 10:00:00Z (without page size, effectively MAX_REQUEST_SIZE) returns all 5
        // records.
        // Page data should contain all 5 without duplicates.
        assertThat(result.data).containsExactly(r1, r2, r3, r4, r5)
        assertThat(result.nextKey?.endTime).isEqualTo(sameTime.minusMillis(1))
    }

    @Test
    fun load_multiplePages_keysAreWithinBoundsAndMonotonic() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T15:00:00Z")
        val t3 = Instant.parse("2026-06-05T10:00:00Z")
        val t4 = Instant.parse("2026-06-05T05:00:00Z")

        val r1 = getStepsRecord(100, t1)
        val r2 = getStepsRecord(200, t2)
        val r3 = getStepsRecord(300, t3)
        val r4 = getStepsRecord(400, t4)

        stubHealthConnectManager(listOf(r1, r2, r3, r4))

        val page1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        val key2 = page1.nextKey!!

        val page2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key2,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        val key1 = page2.prevKey!!
        val key3 = page2.nextKey!!

        val page3 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key3,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        assertThat(key1.startTime).isEqualTo(filterStart)
        assertThat(key1.endTime).isEqualTo(filterEnd)

        assertThat(key2.startTime).isEqualTo(filterStart)
        assertThat(key2.endTime).isEqualTo(t1.minusMillis(1))

        assertThat(key3.startTime).isEqualTo(filterStart)
        assertThat(key3.endTime).isEqualTo(t2.minusMillis(1))
    }

    @Test
    fun load_consecutivePages_oneMillisecondGap_noDuplicates() = runTest {
        val t1 = Instant.parse("2026-06-05T10:00:00.001Z")
        val t2 = Instant.parse("2026-06-05T10:00:00.000Z")

        val r1 = getStepsRecord(100, t1)
        val r2 = getStepsRecord(150, t1)
        val r3 = getStepsRecord(200, t1)
        val r4 = getStepsRecord(250, t2)

        stubHealthConnectManager(listOf(r1, r2, r3, r4))

        val page1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 3,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        assertThat(page1.data).containsExactly(r1, r2, r3)
        val key2 = page1.nextKey
        assertThat(key2).isNotNull()

        val page2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key2!!,
                    loadSize = 3,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        assertThat(page2.data).containsExactly(r4)
    }

    @Test
    fun load_singleType_queriesOnlyOneType_returnsCorrectRecords() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T15:00:00Z")
        val stepsRecord = getStepsRecord(100, t1)
        val cadenceRecord = getStepsCadenceRecord(t2)

        val singleTypePageSource =
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = setOf(StepsRecord::class.java),
                filter = dayFilter,
                packageName = null,
                dispatcher = Dispatchers.Main,
            )

        stubHealthConnectManager(listOf(stepsRecord, cadenceRecord))

        val result =
            singleTypePageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 2,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        assertThat(result.data).containsExactly(stepsRecord)

        val requestCaptor = argumentCaptor<ReadRecordsRequestUsingFilters<Record>>()
        verify(healthConnectManager, times(1))
            .readRecords(
                requestCaptor.capture(),
                any<Executor>(),
                any<OutcomeReceiver<ReadRecordsResponse<Record>, HealthConnectException>>(),
            )
        assertThat(requestCaptor.firstValue.recordType).isEqualTo(StepsRecord::class.java)
    }

    @Test
    fun load_healthConnectManagerThrows_returnsError() = runTest {
        val expectedException =
            HealthConnectException(HealthConnectException.ERROR_INTERNAL, "Internal error")

        healthConnectManager.stub {
            on { readRecords<Record>(any(), any(), any()) } doReturnResult
                Result.failure<ReadRecordsResponse<Record>>(expectedException)
        }

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 8,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Error).isTrue()
        val error = result as PagingSource.LoadResult.Error
        assertThat(error.throwable).isEqualTo(expectedException)
    }

    @Test
    fun load_prepend_returnsCorrectDataAndKeys() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T15:00:00Z")
        val r1 = getStepsRecord(100, t1)
        val r2 = getStepsRecord(200, t2)

        stubHealthConnectManager(listOf(r1, r2))

        // Page 1 load (Refresh)
        val page1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        val key2 = page1.nextKey!!

        // Page 2 load (Append)
        val page2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key2,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        val key1 = page2.prevKey!!

        // Prepend Page 1 (Prepend with key1)
        val pagePrepended =
            pageSource.load(
                PagingSource.LoadParams.Prepend(
                    key = key1,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // Assert data is identical to page1
        assertThat(pagePrepended.data).containsExactly(r1)
        // prevKey is null (since key1 is the first page)
        assertThat(pagePrepended.prevKey).isNull()
        // nextKey points to key2
        assertThat(pagePrepended.nextKey).isEqualTo(key2)
    }

    @Test
    fun load_cutoffAtStartTimePlusOneMillisecond_doesNotSkipStartTimeRecord() = runTest {
        val t1 = filterStart.plusMillis(1)
        val t2 = filterStart

        val r1 = getStepsRecord(100, t1)
        val r2 = getStepsRecord(200, t2)

        stubHealthConnectManager(listOf(r1, r2))

        val page1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        assertThat(page1.data).containsExactly(r1)
        val key2 = page1.nextKey
        assertThat(key2).isNotNull()
        assertThat(key2?.startTime).isEqualTo(filterStart)
        assertThat(key2?.endTime).isEqualTo(filterStart)

        val page2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key2!!,
                    loadSize = 1,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // Assert that the record at startTime is successfully returned
        assertThat(page2.data).containsExactly(r2)
        assertThat(page2.nextKey).isNull()
    }

    @Test
    fun load_prepend_dataChangedWhileScrolling_preventsSkippingRecords() = runTest {
        val t1 = Instant.parse("2026-06-05T20:00:00Z")
        val t2 = Instant.parse("2026-06-05T18:00:00Z")
        val t3 = Instant.parse("2026-06-05T16:00:00Z")
        val t4 = Instant.parse("2026-06-05T14:00:00Z")
        val t5 = Instant.parse("2026-06-05T12:00:00Z")
        val t6 = Instant.parse("2026-06-05T10:00:00Z")

        val r1 = getStepsRecord(100, t1)
        val r2 = getStepsRecord(200, t2)
        val r3 = getStepsRecord(300, t3)
        val r4 = getStepsRecord(400, t4)
        val r5 = getStepsRecord(500, t5)
        val r6 = getStepsRecord(600, t6)

        // Initially we have R1 to R6
        stubHealthConnectManager(listOf(r1, r2, r3, r4, r5, r6))

        // Page 1 load (Refresh) - loadSize 5
        val page1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 5,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        // Page 1 should contain R1..R5. Cutoff is t5 (12:00:00)
        assertThat(page1.data).containsExactly(r1, r2, r3, r4, r5).inOrder()
        val key2 = page1.nextKey!!

        // Page 2 load (Append) - loadSize 5
        val page2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = key2,
                    loadSize = 5,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        // Page 2 should contain R6
        assertThat(page2.data).containsExactly(r6)
        val key1 = page2.prevKey!!

        // Verify key boundaries
        assertThat(key1.startTime).isEqualTo(filterStart)
        assertThat(key1.endTime).isEqualTo(filterEnd)
        assertThat(key2.startTime).isEqualTo(filterStart)
        assertThat(key2.endTime).isEqualTo(t5.minusMillis(1))

        // Now data changes: rNew is inserted at 17:00:00 (between R3 and R4)
        val tNew = Instant.parse("2026-06-05T17:00:00Z")
        val rNew = getStepsRecord(150, tNew)
        stubHealthConnectManager(listOf(r1, r2, r3, rNew, r4, r5, r6))

        // Prepend Page 1 (Prepend with key1)
        val pagePrepended =
            pageSource.load(
                PagingSource.LoadParams.Prepend(
                    key = key1,
                    loadSize = 5,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // It queries [12:00:00, filterEnd] and returns all records in this range: R1, R2, R3, rNew,
        // R4, R5.
        assertThat(pagePrepended.data).containsExactly(r1, r2, rNew, r3, r4, r5).inOrder()
        assertThat(pagePrepended.prevKey).isNull()
        assertThat(pagePrepended.nextKey).isEqualTo(key2)
    }

    @Test
    fun load_menstruationPeriodRecords_sortsByStartTimeInsteadOfDisplayTime() = runTest {
        val t1 = Instant.parse("2026-06-05T10:00:00Z")
        val t2 = Instant.parse("2026-06-05T12:00:00Z")

        val record1 =
            MenstruationPeriodRecord.Builder(getMetaDataWithUniqueIds(), t1, t1.plus(ofDays(5)))
                .build()

        val record2 =
            MenstruationPeriodRecord.Builder(getMetaDataWithUniqueIds(), t2, t2.plus(ofDays(1)))
                .build()

        val menstruationPageSource =
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = setOf(MenstruationPeriodRecord::class.java),
                filter =
                    TimeInstantRangeFilter.Builder()
                        .setStartTime(t1.minus(ofDays(1)))
                        .setEndTime(t1.plus(ofDays(10)))
                        .build(),
                packageName = null,
                dispatcher = Dispatchers.Main,
            )

        stubHealthConnectManager(listOf(record1, record2))

        val result =
            menstruationPageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 10,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        assertThat(result.data).containsExactly(record2, record1).inOrder()
    }

    @Test
    fun load_isDayViewTrue_extendsQueryForMenstruationPeriodRecord() = runTest {
        val menstruationPageSource =
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = setOf(MenstruationPeriodRecord::class.java),
                filter = dayFilter, // filterStart = June 4 23:00, filterEnd = June 5 22:59:59.999
                packageName = null,
                isDayView = true,
                dispatcher = Dispatchers.Main,
            )

        stubHealthConnectManager(emptyList())

        menstruationPageSource.load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 10, placeholdersEnabled = false)
        )

        val requestCaptor = argumentCaptor<ReadRecordsRequestUsingFilters<Record>>()
        verify(healthConnectManager, times(1)).readRecords(requestCaptor.capture(), any(), any())

        val capturedRequest = requestCaptor.firstValue
        assertThat(capturedRequest.recordType).isEqualTo(MenstruationPeriodRecord::class.java)

        val timeFilter = capturedRequest.timeRangeFilter as TimeInstantRangeFilter
        // filterEnd = June 5 22:59:59.999.
        // queryEnd = filterEnd + 1ms = June 5 23:00:00Z.
        // queryStart = queryEnd - 30 days = May 6 23:00:00Z.
        assertThat(timeFilter.endTime).isEqualTo(Instant.parse("2026-06-05T23:00:00Z"))
        assertThat(timeFilter.startTime).isEqualTo(Instant.parse("2026-05-06T23:00:00Z"))
    }

    @Test
    fun load_isDayViewTrue_filtersOutNonOverlappingRecords() = runTest {
        val displayedDateStart = Instant.parse("2026-06-05T00:00:00Z")
        val displayedDateEnd = Instant.parse("2026-06-05T23:59:59.999Z")

        val customFilter =
            TimeInstantRangeFilter.Builder()
                .setStartTime(displayedDateStart)
                .setEndTime(displayedDateEnd.plusMillis(1))
                .build()

        val menstruationPageSource =
            FitnessEntriesPageSource(
                healthConnectManager = healthConnectManager,
                recordTypes = setOf(MenstruationPeriodRecord::class.java),
                filter = customFilter,
                packageName = null,
                isDayView = true,
                dispatcher = Dispatchers.Main,
            )

        // Record 1: starts June 1, ends June 6 (overlaps with June 5 (up to - 30 days))
        val overlappingPeriodRecord =
            MenstruationPeriodRecord.Builder(
                    getMetaDataWithUniqueIds(),
                    Instant.parse("2026-06-01T00:00:00Z"),
                    Instant.parse("2026-06-06T00:00:00Z"),
                )
                .build()

        // Record 2: starts May 1, ends May 5 (does not overlap with June 5 (up to - 30 days))
        val nonOverlappingPeriodRecord =
            MenstruationPeriodRecord.Builder(
                    getMetaDataWithUniqueIds(),
                    Instant.parse("2026-05-01T00:00:00Z"),
                    Instant.parse("2026-05-05T00:00:00Z"),
                )
                .build()

        stubHealthConnectManager(listOf(overlappingPeriodRecord, nonOverlappingPeriodRecord))

        val result =
            menstruationPageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 10,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page

        // Should filter out nonOverlappingPeriodRecord
        assertThat(result.data).containsExactly(overlappingPeriodRecord)
    }

    private fun stubHealthConnectManager(records: List<Record>) {
        healthConnectManager.stub {
            on { readRecords<Record>(any(), any(), any()) } doAnswer
                { invocation ->
                    val request = invocation.getArgument<ReadRecordsRequestUsingFilters<*>>(0)
                    val receiver =
                        invocation.getArgument<
                            OutcomeReceiver<ReadRecordsResponse<*>, HealthConnectException>
                        >(
                            2
                        )

                    val timeFilter = request.timeRangeFilter as? TimeInstantRangeFilter
                    val filteredRecords = records.filter { record ->
                        val recordTime = record.displayTime()
                        val recordTypeMatches = request.recordType.isInstance(record)
                        val inTimeRange =
                            if (timeFilter != null) {
                                val start = timeFilter.startTime ?: Instant.EPOCH
                                val end = timeFilter.endTime ?: Instant.MAX
                                !recordTime.isBefore(start) && recordTime.isBefore(end)
                            } else {
                                true
                            }
                        recordTypeMatches && inTimeRange
                    }

                    val limitedRecords = filteredRecords.take(request.pageSize)
                    val hasMore = filteredRecords.size > request.pageSize
                    val nextPageToken = if (hasMore) 1L else -1L
                    receiver.onResult(ReadRecordsResponse(limitedRecords, nextPageToken))
                    null
                }
        }
    }

    private fun getStepsRecord(steps: Long, time: Instant): StepsRecord {
        return StepsRecord.Builder(getMetaDataWithUniqueIds(), time, time.plusSeconds(2), steps)
            .build()
    }

    private fun getStepsCadenceRecord(time: Instant): StepsCadenceRecord {
        return StepsCadenceRecord.Builder(
                getMetaDataWithUniqueIds(),
                time,
                time.plusSeconds(2),
                listOf(StepsCadenceRecord.StepsCadenceRecordSample(12.5, time)),
            )
            .build()
    }
}
