/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.healthconnect.controller.tests.searchindexables

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.provider.SearchIndexablesContract.COLUMN_INDEX_RAW_KEY
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.searchindexables.HealthConnectSearchIndexablesProvider
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HealthConnectSearchIndexablesProviderTest {

    private val INDEX_KEY_HOME = "health_connect_settings_key_home"
    private val INDEX_KEY_DATA = "health_connect_settings_key_data"

    private lateinit var provider: HealthConnectSearchIndexablesProvider

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info =
            ProviderInfo().apply {
                authority = "com.android.healthconnect.controller"
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.READ_SEARCH_INDEXABLES
            }
        provider = HealthConnectSearchIndexablesProvider()
        provider.attachInfo(context, info)
    }

    @Test
    fun queryRawDataShouldReturnThreeRows() {
        val cursor = provider.queryRawData(null)
        assertEquals(2, cursor.count)
    }

    @Test
    fun queryRawData_returnsCursorIndexesCorrectly() {
        val cursor = provider.queryRawData(null)

        cursor.moveToFirst()

        val homeIndex = cursor.getString(COLUMN_INDEX_RAW_KEY)

        assertEquals(INDEX_KEY_HOME, homeIndex)

        cursor.moveToNext()

        val dataAccessIndex = cursor.getString(COLUMN_INDEX_RAW_KEY)

        assertEquals(INDEX_KEY_DATA, dataAccessIndex)
    }

    @Test
    fun queryXmlResourcesShouldReturnEmptyCursor() {
        val cursor = provider.queryXmlResources(null)
        assertEquals(0, cursor.count)
    }

    @Test
    fun queryNonIndexableKeys_whenHealthConnectAvailable_returnsEmptyCursor() {
        val cursor = provider.queryNonIndexableKeys(null)
        // On standard test environment with Health Connect available, count is 0
        assertEquals(0, cursor.count)
    }

    @Test
    fun queryNonIndexableKeys_whenHealthConnectNotAvailable_returnsNonIndexableKeys() {
        val context = mock<Context>()
        val packageManager = mock<PackageManager>()
        whenever(context.packageManager).thenReturn(packageManager)
        whenever(packageManager.hasSystemFeature(PackageManager.FEATURE_PC)).thenReturn(true)

        val info =
            ProviderInfo().apply {
                authority = "com.android.healthconnect.controller"
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.READ_SEARCH_INDEXABLES
            }
        val testProvider = HealthConnectSearchIndexablesProvider()
        testProvider.attachInfo(context, info)

        val cursor = testProvider.queryNonIndexableKeys(null)

        assertEquals(2, cursor.count)
        cursor.moveToFirst()
        assertEquals(INDEX_KEY_HOME, cursor.getString(0))
        cursor.moveToNext()
        assertEquals(INDEX_KEY_DATA, cursor.getString(0))
    }
}
