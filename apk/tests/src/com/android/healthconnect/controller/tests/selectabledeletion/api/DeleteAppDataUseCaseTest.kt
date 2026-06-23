/*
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
package com.android.healthconnect.controller.tests.selectabledeletion.api

import android.health.connect.DeleteUsingFiltersRequest
import android.health.connect.GetMedicalDataSourcesRequest
import android.health.connect.HealthConnectManager
import android.health.connect.datatypes.DataOrigin
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.api.RevokeAllHealthPermissionsUseCase
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteAppData
import com.android.healthconnect.controller.selectabledeletion.api.DeleteAppDataUseCase
import com.android.healthconnect.controller.shared.Constants.DEVICE_DATA_PROVIDER_PACKAGE
import com.android.healthconnect.controller.shared.app.MedicalDataSourceReader
import com.android.healthconnect.controller.tests.devices.api.FakeGetCurrentDeviceIdUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_DATA_SOURCE
import com.android.healthconnect.controller.tests.utils.TEST_MEDICAL_DATA_SOURCE_2
import com.android.healthconnect.controller.tests.utils.TEST_PHONE_SPN
import com.android.healthconnect.controller.tests.utils.TEST_WATCH_SPN
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.stub

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeleteAppDataUseCaseTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()

    private lateinit var useCase: DeleteAppDataUseCase

    private var dataManager: HealthConnectManager = mock(HealthConnectManager::class.java)
    private var permissionManager: HealthPermissionManager =
        mock(HealthPermissionManager::class.java)
    private val fakeGetCurrentDeviceIdUseCase =
        fakeUseCaseRule.watch(FakeGetCurrentDeviceIdUseCase())

    @Captor lateinit var filtersCaptor: ArgumentCaptor<DeleteUsingFiltersRequest>
    @Captor lateinit var dataSourceIdCaptor: ArgumentCaptor<String>

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        dataManager.stub {
            on { deleteMedicalDataSourceWithData(any(), any(), any()) } doReturnResult
                Result.success(null)
        }
        val revokePermissionsUseCase = RevokeAllHealthPermissionsUseCase(permissionManager)
        useCase =
            DeleteAppDataUseCase(
                dataManager,
                MedicalDataSourceReader(dataManager, Dispatchers.Main),
                revokePermissionsUseCase,
                fakeGetCurrentDeviceIdUseCase,
                Dispatchers.Main,
            )
    }

    @Test
    fun invoke_deleteAppData_callsHealthManager() = runTest {
        dataManager.stub {
            on {
                deleteRecords(any(DeleteUsingFiltersRequest::class.java), any(), any())
            } doReturnResult Result.success(null)
            on {
                getMedicalDataSources(any(GetMedicalDataSourcesRequest::class.java), any(), any())
            } doReturnResult
                Result.success(listOf(TEST_MEDICAL_DATA_SOURCE, TEST_MEDICAL_DATA_SOURCE_2))
        }

        val deleteAppData = DeleteAppData(packageName = "package.name", appName = "App Name")

        useCase.invoke(DeleteAppDataUseCase.Input(deleteAppData))

        verify(dataManager).deleteRecords(filtersCaptor.capture(), any(), any())
        assertThat(filtersCaptor.value.timeRangeFilter).isNull()
        assertThat(filtersCaptor.value.dataOrigins)
            .containsExactly(DataOrigin.Builder().setPackageName("package.name").build())
        assertThat(filtersCaptor.value.recordTypes).isEmpty()
        verify(dataManager, times(2))
            .deleteMedicalDataSourceWithData(dataSourceIdCaptor.capture(), any(), any())
        assertThat(dataSourceIdCaptor.value).isEqualTo(TEST_MEDICAL_DATA_SOURCE_2.id)
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    fun invoke_deleteAppData_ddpFlagsOn_withCurrentDevicePackage_addsAndroidPackageToFilter() =
        runTest {
            val currentDeviceId = TEST_WATCH_SPN
            fakeGetCurrentDeviceIdUseCase.updateDeviceId(currentDeviceId)
            dataManager.stub {
                on {
                    deleteRecords(any(DeleteUsingFiltersRequest::class.java), any(), any())
                } doReturnResult Result.success(null)
                on {
                    getMedicalDataSources(
                        any(GetMedicalDataSourcesRequest::class.java),
                        any(),
                        any(),
                    )
                } doReturnResult
                    Result.success(listOf(TEST_MEDICAL_DATA_SOURCE, TEST_MEDICAL_DATA_SOURCE_2))
            }

            val deleteAppData = DeleteAppData(packageName = currentDeviceId, appName = "App Name")

            useCase.invoke(DeleteAppDataUseCase.Input(deleteAppData))

            verify(dataManager).deleteRecords(filtersCaptor.capture(), any(), any())
            assertThat(filtersCaptor.value.dataOrigins)
                .containsExactly(
                    DataOrigin.Builder().setPackageName(currentDeviceId).build(),
                    DataOrigin.Builder().setPackageName(DEVICE_DATA_PROVIDER_PACKAGE).build(),
                )
        }

    @Test
    @DisableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    fun invoke_deleteAppData_ddpFlagsOff_withCurrentDevicePackage_doesNotAddAndroidPackage() =
        runTest {
            val currentDeviceId = TEST_WATCH_SPN
            fakeGetCurrentDeviceIdUseCase.updateDeviceId(currentDeviceId)
            dataManager.stub {
                on {
                    deleteRecords(any(DeleteUsingFiltersRequest::class.java), any(), any())
                } doReturnResult Result.success(null)
                on {
                    getMedicalDataSources(
                        any(GetMedicalDataSourcesRequest::class.java),
                        any(),
                        any(),
                    )
                } doReturnResult
                    Result.success(listOf(TEST_MEDICAL_DATA_SOURCE, TEST_MEDICAL_DATA_SOURCE_2))
            }

            val deleteAppData = DeleteAppData(packageName = currentDeviceId, appName = "App Name")

            useCase.invoke(DeleteAppDataUseCase.Input(deleteAppData))

            verify(dataManager).deleteRecords(filtersCaptor.capture(), any(), any())
            assertThat(filtersCaptor.value.dataOrigins)
                .containsExactly(DataOrigin.Builder().setPackageName(currentDeviceId).build())
        }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    fun invoke_deleteAppData_ddpFlagsOn_withRandomDevice_doesNotAddAndroidPackageToFilter() =
        runTest {
            val deviceId = TEST_WATCH_SPN
            fakeGetCurrentDeviceIdUseCase.updateDeviceId(TEST_PHONE_SPN)
            dataManager.stub {
                on {
                    deleteRecords(any(DeleteUsingFiltersRequest::class.java), any(), any())
                } doReturnResult Result.success(null)
                on {
                    getMedicalDataSources(
                        any(GetMedicalDataSourcesRequest::class.java),
                        any(),
                        any(),
                    )
                } doReturnResult
                    Result.success(listOf(TEST_MEDICAL_DATA_SOURCE, TEST_MEDICAL_DATA_SOURCE_2))
            }

            val deleteAppData = DeleteAppData(packageName = deviceId, appName = "App Name")

            useCase.invoke(DeleteAppDataUseCase.Input(deleteAppData))

            verify(dataManager).deleteRecords(filtersCaptor.capture(), any(), any())
            assertThat(filtersCaptor.value.dataOrigins)
                .containsExactly(DataOrigin.Builder().setPackageName(deviceId).build())
        }
}
