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
import android.health.connect.ReadMedicalResourcesRequest
import android.health.connect.ReadMedicalResourcesResponse
import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.paging.MedicalEntriesPageSource
import com.android.healthconnect.controller.tests.utils.CoroutineTestRule
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_RESOURCE_IMMUNIZATION_2
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MedicalEntriesPageSourceTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val coroutineTestRule = CoroutineTestRule()

    private val healthConnectManager: HealthConnectManager = mock()

    private lateinit var pageSource: MedicalEntriesPageSource

    private val medicalResourceType = 1
    private val pageSize = 2

    @Before
    fun setup() {
        hiltRule.inject()
        pageSource =
            MedicalEntriesPageSource(
                healthConnectManager = healthConnectManager,
                medicalResourceType = medicalResourceType,
                dataSourceIds = emptySet(),
                dispatcher = Dispatchers.Main,
            )
    }

    @Test
    fun load_initialLoad_returnsPageWithDataAndNextKey() = runTest {
        val expectedRequest = buildRequestWithPageToken(null)

        val mockResponse =
            ReadMedicalResourcesResponse(
                listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION),
                "next_token",
                1,
            )

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest), any(), any()) } doReturnResult
                Result.success(mockResponse)
        }

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Page).isTrue()
        val page = result as PagingSource.LoadResult.Page
        assertThat(page.data).containsExactly(TEST_MEDICAL_RESOURCE_IMMUNIZATION)
        assertThat(page.prevKey).isNull()
        assertThat(page.nextKey).isEqualTo("next_token")
    }

    @Test
    fun load_subsequentLoad_returnsPageWithPrevKeyAndNextKey() = runTest {
        val expectedRequest1 = buildRequestWithPageToken(null)
        val expectedRequest2 = buildRequestWithPageToken("next_token")

        val mockResponse1 =
            ReadMedicalResourcesResponse(
                listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION),
                "next_token",
                1,
            )
        val mockResponse2 =
            ReadMedicalResourcesResponse(listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION_2), null, 0)

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest1), any(), any()) } doReturnResult
                Result.success(mockResponse1)
            on { readMedicalResources(eq(expectedRequest2), any(), any()) } doReturnResult
                Result.success(mockResponse2)
        }

        pageSource.load(
            PagingSource.LoadParams.Refresh(
                key = null,
                loadSize = pageSize,
                placeholdersEnabled = false,
            )
        )

        val result =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = "next_token",
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Page).isTrue()
        val page = result as PagingSource.LoadResult.Page
        assertThat(page.data).containsExactly(TEST_MEDICAL_RESOURCE_IMMUNIZATION_2)
        assertThat(page.prevKey).isEqualTo("")
        assertThat(page.nextKey).isNull()
    }

    @Test
    fun load_multipleAppends_returnsCorrectPrevKeys() = runTest {
        val expectedRequest1 = buildRequestWithPageToken(null)
        val expectedRequest2 = buildRequestWithPageToken("token1")
        val expectedRequest3 = buildRequestWithPageToken("token2")

        val mockResponse1 =
            ReadMedicalResourcesResponse(listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION), "token1", 2)
        val mockResponse2 =
            ReadMedicalResourcesResponse(listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION), "token2", 1)
        val mockResponse3 =
            ReadMedicalResourcesResponse(listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION), null, 0)

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest1), any(), any()) } doReturnResult
                Result.success(mockResponse1)
            on { readMedicalResources(eq(expectedRequest2), any(), any()) } doReturnResult
                Result.success(mockResponse2)
            on { readMedicalResources(eq(expectedRequest3), any(), any()) } doReturnResult
                Result.success(mockResponse3)
        }

        // Load Page 1
        val r1 =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        assertThat(r1.prevKey).isNull()
        assertThat(r1.nextKey).isEqualTo("token1")

        // Load Page 2
        val r2 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = "token1",
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        assertThat(r2.prevKey).isEqualTo("")
        assertThat(r2.nextKey).isEqualTo("token2")

        // Load Page 3
        val r3 =
            pageSource.load(
                PagingSource.LoadParams.Append(
                    key = "token2",
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            ) as PagingSource.LoadResult.Page
        assertThat(r3.prevKey).isEqualTo("token1")
        assertThat(r3.nextKey).isNull()
    }

    @Test
    fun load_healthConnectManagerThrows_returnsError() = runTest {
        val expectedRequest = buildRequestWithPageToken(null)
        val expectedException =
            HealthConnectException(HealthConnectException.ERROR_INTERNAL, "Internal error")

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest), any(), any()) } doReturnResult
                Result.failure<ReadMedicalResourcesResponse>(expectedException)
        }

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Error).isTrue()
        val error = result as PagingSource.LoadResult.Error
        assertThat(error.throwable).isEqualTo(expectedException)
    }

    @Test
    fun load_emptyData_returnsPageWithNullKeys() = runTest {
        val expectedRequest = buildRequestWithPageToken(null)

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest), any(), any()) } doReturnResult
                Result.success(ReadMedicalResourcesResponse(emptyList(), null, 0))
        }

        val result =
            pageSource.load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Page).isTrue()
        val page = result as PagingSource.LoadResult.Page
        assertThat(page.data).isEmpty()
        assertThat(page.prevKey).isNull()
        assertThat(page.nextKey).isNull()
    }

    @Test
    fun load_prependFromPage2_loadsPage1() = runTest {
        val expectedRequest = buildRequestWithPageToken(null)

        val mockResponse =
            ReadMedicalResourcesResponse(
                listOf(TEST_MEDICAL_RESOURCE_IMMUNIZATION),
                "next_token",
                1,
            )

        healthConnectManager.stub {
            on { readMedicalResources(eq(expectedRequest), any(), any()) } doReturnResult
                Result.success(mockResponse)
        }

        val result =
            pageSource.load(
                PagingSource.LoadParams.Prepend(
                    key = "",
                    loadSize = pageSize,
                    placeholdersEnabled = false,
                )
            )

        assertThat(result is PagingSource.LoadResult.Page).isTrue()
        val page = result as PagingSource.LoadResult.Page
        assertThat(page.data).containsExactly(TEST_MEDICAL_RESOURCE_IMMUNIZATION)
        assertThat(page.prevKey).isNull()
        assertThat(page.nextKey).isEqualTo("next_token")
    }

    private fun buildRequestWithPageToken(pageToken: String?): ReadMedicalResourcesRequest {
        return LoadEntriesHelper.buildMedicalResourceRequest(
            medicalResourceType,
            emptySet(),
            pageSize,
            pageToken,
        )
    }
}
