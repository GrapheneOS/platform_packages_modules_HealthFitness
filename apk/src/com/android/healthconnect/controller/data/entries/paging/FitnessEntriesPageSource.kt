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

package com.android.healthconnect.controller.data.entries.paging

import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.Record
import android.util.Log
import androidx.core.os.asOutcomeReceiver
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.shared.displayTime
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.collections.distinctBy
import kotlin.collections.filter
import kotlin.collections.plus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * A [PagingSource] for fitness permission types that map to multiple record types using a
 * time-based key approach.
 *
 * ```
 * Time-based paging approach:
 *
 *   1. INITIAL SCROLL (Shrinking Window):
 *      We query from a fixed filter startTime to a decreasing endTime. Since we don't know
 *      data density beforehand, this ensures we get exactly pageSize records at a time:
 *
 *      [startTime]                                                    [endTime]
 *           v----------------------- (Query Range) -----------------------v
 *      +------------------------------------------------------------------+
 *      | Type A (e.g. Steps):    [R3]  [R4]  [R5] ... (has more)          |
 *      | Type B (e.g. Cadence):  [R1]  [R2]       ... (end of data)       |
 *      +------------------------------------------------------------------+
 *      Sorted Descending: [R1] [R2] [R3] [R4] [R5]
 *                                              ^--- cutoffInstant
 *
 *      Page 1 data:       [R1, R2, R3, R4, R5]
 *      Page 2 key range:  [startTime, cutoffInstant - 1ms] (window shrinks)
 *
 *   2. RELOAD SCENARIO (Moving Sliced Windows):
 *      Once child pages are generated and saved in nextKeyMap, reloading a dropped page
 *      uses a moving window slice to query exactly the locked range, avoiding database
 *      overlap gaps if new records (R_new) are concurrently inserted:
 *
 *      Reload Page 1:     Query [cutoffInstant, endTime]
 *      Page 2:            Query [cutoffInstant_2, cutoffInstant - 1ms]
 *      Page 3:            Query [cutoffInstant_3, cutoffInstant_2 - 1ms]
 * ```
 */
class FitnessEntriesPageSource(
    private val healthConnectManager: HealthConnectManager,
    private val recordTypes: Collection<Class<out Record>>,
    private val filter: TimeInstantRangeFilter,
    private val packageName: String? = null,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : PagingSource<TimeBasedPagingKey, Record>() {

    companion object {
        private const val TAG = "FitnessEntriesPageSource"
        const val MAX_REQUEST_SIZE = 1000
    }

    private val executor = dispatcher.asExecutor()
    private val prevKeyMap: MutableMap<TimeBasedPagingKey, TimeBasedPagingKey> = ConcurrentHashMap()
    private val nextKeyMap: MutableMap<TimeBasedPagingKey, TimeBasedPagingKey> = ConcurrentHashMap()

    override suspend fun load(
        params: LoadParams<TimeBasedPagingKey>
    ): LoadResult<TimeBasedPagingKey, Record> {
        val key = params.key ?: createInitialKey()

        if (key.endTime.isBefore(key.startTime)) {
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }

        val existingNextKey = nextKeyMap[key]

        val pagedData =
            try {
                if (existingNextKey != null) {
                    val originalCutoff = existingNextKey.endTime.plusMillis(1)
                    queryTimeWindowWithNoCutoff(key, originalCutoff)
                } else {
                    queryAndCutOffPageRecords(key, params.loadSize)
                }
            } catch (e: CancellationException) {
                // Paging3 might cancel prior jobs, e.g., on rapid scrolls.
                // To let the library properly handle cancellation and avoid janking of entries,
                // rethrow CancellationExceptions.
                // See https://developer.android.com/kotlin/coroutines/coroutines-best-practices
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error loading records", e)
                return LoadResult.Error(e)
            }

        val nextKey = existingNextKey ?: createNextKey(pagedData, key)

        if (nextKey != null) {
            prevKeyMap[nextKey] = key
            nextKeyMap[key] = nextKey
        }
        val prevKey = prevKeyMap[key]

        return LoadResult.Page(data = pagedData.records, prevKey = prevKey, nextKey = nextKey)
    }

    private fun createInitialKey(): TimeBasedPagingKey {
        val filterStart = filter.startTime ?: Instant.EPOCH
        val filterEnd = filter.endTime ?: Instant.now()
        return TimeBasedPagingKey(filterStart, filterEnd)
    }

    private fun createNextKey(
        pagedData: PagedData,
        currentKey: TimeBasedPagingKey,
    ): TimeBasedPagingKey? {
        return if (pagedData.cutoffInstant != null) {
            // Shift the upper bound of the time window to after the cutoff point.
            // When we hit the lower bound, we have fully covered the filter's time range
            val nextEndTime = pagedData.cutoffInstant.minusMillis(1)

            if (!nextEndTime.isBefore(currentKey.startTime)) {
                TimeBasedPagingKey(currentKey.startTime, nextEndTime)
            } else {
                null
            }
        } else {
            null
        }
    }

    private suspend fun queryAndCutOffPageRecords(
        key: TimeBasedPagingKey,
        pageSize: Int,
    ): PagedData {
        val queryResults = queryRecordsForTypes(key.startTime, key.endTime, pageSize)

        val cutoffInstant = determineCutoff(queryResults)

        var pageRecords = queryResults.flatMap { it.records }

        if (cutoffInstant == null) {
            pageRecords = pageRecords.sortedByDescending { it.displayTime() }
            return PagedData(pageRecords, null)
        }

        // Discard any records beyond the cutoff point and ensure all records up until cutoff
        // are included, i.e., for records with identical timestamps at cutoff
        val recordsAtCutoff = queryRecordsAtCutoff(cutoffInstant)

        pageRecords =
            (pageRecords + recordsAtCutoff)
                .filter { it.displayTime() >= cutoffInstant }
                .distinctBy { it.metadata.id }
                .sortedByDescending { it.displayTime() }

        return PagedData(pageRecords, cutoffInstant)
    }

    private suspend fun queryTimeWindowWithNoCutoff(
        key: TimeBasedPagingKey,
        forcedCutoff: Instant,
    ): PagedData {
        val queryResults = queryRecordsForTypes(forcedCutoff, key.endTime, MAX_REQUEST_SIZE)

        val pageRecords =
            queryResults.flatMap { it.records }.sortedByDescending { it.displayTime() }

        return PagedData(pageRecords, forcedCutoff)
    }

    private fun determineCutoff(queryResults: List<ReadRecordsResponse<out Record>>): Instant? {
        val recordTypesWithMoreData = queryResults.filter { it.nextPageToken != -1L }
        return recordTypesWithMoreData
            .mapNotNull { response -> response.records.lastOrNull()?.displayTime() }
            .maxOrNull()
    }

    private suspend fun queryRecordsForTypes(
        startTime: Instant,
        endTime: Instant,
        pageSize: Int,
    ): List<ReadRecordsResponse<out Record>> = coroutineScope {
        val timeRangeFilter = buildInclusiveTimeRangeFilter(startTime, endTime)

        val requests = recordTypes.map { recordType ->
            LoadEntriesHelper.buildReadRecordsRequestUsingFilters(
                recordType = recordType,
                timeFilterRange = timeRangeFilter,
                packageName = packageName,
                ascending = false,
                pageSize = pageSize,
                currentDeviceId = null,
            )
        }

        requests.map { request -> async { queryForDataType(request) } }.awaitAll()
    }

    private suspend fun queryRecordsAtCutoff(cutoffInstant: Instant): List<Record> =
        coroutineScope {
            val timeRangeFilter = buildInclusiveTimeRangeFilter(cutoffInstant, cutoffInstant)

            val requests = recordTypes.map { recordType ->
                LoadEntriesHelper.buildReadRecordsRequestUsingFilters(
                    recordType = recordType,
                    timeFilterRange = timeRangeFilter,
                    packageName = packageName,
                    ascending = false,
                    pageSize = MAX_REQUEST_SIZE,
                    currentDeviceId = null,
                )
            }

            requests
                .map { request -> async { queryForDataType(request).records } }
                .awaitAll()
                .flatten()
        }

    private fun buildInclusiveTimeRangeFilter(
        startTime: Instant,
        endTime: Instant,
    ): TimeInstantRangeFilter {
        val endTimeInclusive = endTime.plusMillis(1)

        return TimeInstantRangeFilter.Builder()
            .setStartTime(startTime)
            .setEndTime(endTimeInclusive)
            .build()
    }

    private suspend fun queryForDataType(
        request: ReadRecordsRequestUsingFilters<out Record>
    ): ReadRecordsResponse<out Record> {
        return suspendCancellableCoroutine<ReadRecordsResponse<*>> { continuation ->
            healthConnectManager.readRecords(request, executor, continuation.asOutcomeReceiver())
        }
    }

    override fun getRefreshKey(
        state: PagingState<TimeBasedPagingKey, Record>
    ): TimeBasedPagingKey? = null

    data class PagedData(val records: List<Record>, val cutoffInstant: Instant?)
}
