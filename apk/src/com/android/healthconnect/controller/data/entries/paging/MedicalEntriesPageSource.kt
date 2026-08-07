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
import android.health.connect.ReadMedicalResourcesRequest
import android.health.connect.ReadMedicalResourcesResponse
import android.health.connect.datatypes.MedicalResource
import android.util.Log
import androidx.core.os.asOutcomeReceiver
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/** A [PagingSource] for medical entries (PHR) that loads [MedicalResource]s. */
class MedicalEntriesPageSource(
    private val healthConnectManager: HealthConnectManager?,
    private val medicalResourceType: Int,
    private val dataSourceIds: Set<String> = emptySet(),
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : PagingSource<String, MedicalResource>() {

    companion object {
        private const val TAG = "MedicalEntriesPageSource"
        private const val INITIAL_PAGE_TOKEN = ""
    }

    private val executor = dispatcher.asExecutor()
    private val prevKeyMap: MutableMap<String, String?> = ConcurrentHashMap()

    override suspend fun load(params: LoadParams<String>): LoadResult<String, MedicalResource> {
        val pageToken = params.key

        return try {
            val response = readMedicalResources(params)

            val resources = response.medicalResources
            val nextKey = response.nextPageToken

            if (nextKey != null) {
                prevKeyMap[nextKey] = pageToken ?: INITIAL_PAGE_TOKEN
            }
            val prevKey = if (pageToken != null) prevKeyMap[pageToken] else null

            LoadResult.Page(data = resources, prevKey = prevKey, nextKey = nextKey)
        } catch (e: Exception) {
            Log.e(TAG, "Error loading", e)
            LoadResult.Error(e)
        }
    }

    private suspend fun readMedicalResources(
        params: LoadParams<String>
    ): ReadMedicalResourcesResponse {
        val pageToken = params.key
        val loadSize = params.loadSize

        val requestToken = if (pageToken == INITIAL_PAGE_TOKEN) null else pageToken

        val request =
            LoadEntriesHelper.buildMedicalResourceRequest(
                medicalResourceType,
                dataSourceIds,
                loadSize,
                requestToken,
            )
        // TODO(b/362672526): Sort by descending time.
        return readMedicalResources(request)
    }

    private suspend fun readMedicalResources(
        request: ReadMedicalResourcesRequest
    ): ReadMedicalResourcesResponse {
        return suspendCancellableCoroutine { continuation ->
            checkNotNull(healthConnectManager) { "Health Connect is not available on this device" }
            healthConnectManager.readMedicalResources(
                request,
                executor,
                continuation.asOutcomeReceiver(),
            )
        }
    }

    override fun getRefreshKey(state: PagingState<String, MedicalResource>): String? = null
}
