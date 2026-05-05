/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.tests.datasources.api

import android.content.Context
import android.health.connect.HealthApp
import android.health.connect.HealthConnectManager
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissions.PERMISSION_STATUS_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_NOT_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import android.health.connect.RecordTypeInfoResponse
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.datasources.api.LoadPotentialPriorityListUseCase
import com.android.healthconnect.controller.datasources.api.LoadPriorityListUseCase
import com.android.healthconnect.controller.permissions.api.GetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.permissions.api.FakeGetHealthAppsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_3
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.doReturnResult
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LoadPotentialPriorityListUseCaseTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()

    private lateinit var context: Context
    private lateinit var getGrantedHealthPermissionsUseCase: GetGrantedHealthPermissionsUseCase
    private lateinit var loadPriorityListUseCase: LoadPriorityListUseCase
    private lateinit var loadPotentialPriorityListUseCase: LoadPotentialPriorityListUseCase
    @BindValue lateinit var appInfoReader: AppInfoReader

    private val healthPermissionManager: HealthPermissionManager = mock()
    private val healthConnectManager: HealthConnectManager = mock()
    private val healthPermissionReader: HealthPermissionReader = mock()
    private val getHealthAppsUseCase = fakeUseCaseRule.watch(FakeGetHealthAppsUseCase())

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() = runTest {
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        context = InstrumentationRegistry.getInstrumentation().context
        getGrantedHealthPermissionsUseCase =
            GetGrantedHealthPermissionsUseCase(healthPermissionManager)
        loadPriorityListUseCase =
            LoadPriorityListUseCase(healthConnectManager, appInfoReader, testDispatcher)
        loadPotentialPriorityListUseCase =
            LoadPotentialPriorityListUseCase(
                appInfoReader,
                healthConnectManager,
                healthPermissionReader,
                getGrantedHealthPermissionsUseCase,
                loadPriorityListUseCase,
                getHealthAppsUseCase,
                testDispatcher,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun getAppsWithData_forActivity_returnsAppsForActivity() = runTest {
        healthConnectManager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(getRecordTypeInfoMap())
        }

        val result = loadPotentialPriorityListUseCase.getAppsWithData(HealthDataCategory.ACTIVITY)
        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data)
            .isEqualTo(setOf(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2))
    }

    @Test
    fun getAppsWithData_forSleep_returnsAppsForSleep() = runTest {
        healthConnectManager.stub {
            on { queryAllRecordTypesInfo(any(), any()) } doReturnResult
                Result.success(getRecordTypeInfoMap())
        }

        val result = loadPotentialPriorityListUseCase.getAppsWithData(HealthDataCategory.SLEEP)
        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data)
            .isEqualTo(setOf(TEST_APP_PACKAGE_NAME_2))
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun getAppsWithWritePermission_forActivity_returnsAppsForActivity() = runTest {
        healthPermissionReader.stub {
            on { getAppsWithFitnessPermissions() } doReturn
                listOf(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2, TEST_APP_PACKAGE_NAME_3)
        }

        val permissionsMap =
            mapOf(
                TEST_APP_PACKAGE_NAME to
                    FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.WRITE),
                TEST_APP_PACKAGE_NAME_2 to
                    FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.WRITE),
                TEST_APP_PACKAGE_NAME_3 to
                    FitnessPermission(FitnessPermissionType.HEART_RATE, PermissionsAccessType.READ),
            )

        healthPermissionManager.stub {
            on { getGrantedHealthPermissions(any()) } doAnswer
                { invocation ->
                    val pkg = invocation.getArgument<String>(0)
                    permissionsMap[pkg]?.let { listOf(it.toString()) } ?: emptyList()
                }
        }

        val result =
            loadPotentialPriorityListUseCase.getAppsWithWritePermission(HealthDataCategory.ACTIVITY)
        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data).isEqualTo(setOf(TEST_APP_PACKAGE_NAME))
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun getAppsWithWritePermission_readerImprovements_forActivity_returnsAppsForActivity() =
        runTest {
            getHealthAppsUseCase.updateHealthApps(
                listOf(
                    healthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED),
                    healthApp(
                        TEST_APP_PACKAGE_NAME_2,
                        fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                    ),
                    healthApp(
                        TEST_APP_PACKAGE_NAME_3,
                        fitnessStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                    ),
                )
            )

            val permissionsMap =
                mapOf(
                    TEST_APP_PACKAGE_NAME to
                        FitnessPermission(
                            FitnessPermissionType.DISTANCE,
                            PermissionsAccessType.WRITE,
                        ),
                    TEST_APP_PACKAGE_NAME_2 to
                        FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.WRITE),
                    TEST_APP_PACKAGE_NAME_3 to
                        FitnessPermission(
                            FitnessPermissionType.HEART_RATE,
                            PermissionsAccessType.READ,
                        ),
                )

            healthPermissionManager.stub {
                on { getGrantedHealthPermissions(any()) } doAnswer
                    { invocation ->
                        val pkg = invocation.getArgument<String>(0)
                        permissionsMap[pkg]?.let { listOf(it.toString()) } ?: emptyList()
                    }
            }

            val result =
                loadPotentialPriorityListUseCase.getAppsWithWritePermission(
                    HealthDataCategory.ACTIVITY
                )
            assertThat(result is UseCaseResults.Success).isTrue()
            assertThat((result as UseCaseResults.Success).data)
                .isEqualTo(setOf(TEST_APP_PACKAGE_NAME))
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun getAppsWithWritePermission_forSleep_returnsAppsForSleep() = runTest {
        healthPermissionReader.stub {
            on { getAppsWithFitnessPermissions() } doReturn
                listOf(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2, TEST_APP_PACKAGE_NAME_3)
        }

        val permissionsMap =
            mapOf(
                TEST_APP_PACKAGE_NAME to
                    FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.READ),
                TEST_APP_PACKAGE_NAME_2 to
                    FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.WRITE),
                TEST_APP_PACKAGE_NAME_3 to
                    FitnessPermission(FitnessPermissionType.HEART_RATE, PermissionsAccessType.READ),
            )

        healthPermissionManager.stub {
            on { getGrantedHealthPermissions(any()) } doAnswer
                { invocation ->
                    val pkg = invocation.getArgument<String>(0)
                    permissionsMap[pkg]?.let { listOf(it.toString()) } ?: emptyList()
                }
        }

        val result =
            loadPotentialPriorityListUseCase.getAppsWithWritePermission(HealthDataCategory.SLEEP)
        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data)
            .isEqualTo(setOf(TEST_APP_PACKAGE_NAME_2))
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun getAppsWithWritePermission_readerImprovements_forSleep_returnsAppsForSleep() = runTest {
        getHealthAppsUseCase.updateHealthApps(
            listOf(
                healthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED),
                healthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                healthApp(
                    TEST_APP_PACKAGE_NAME_3,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )
        )

        val permissionsMap =
            mapOf(
                TEST_APP_PACKAGE_NAME to
                    FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.READ),
                TEST_APP_PACKAGE_NAME_2 to
                    FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.WRITE),
                TEST_APP_PACKAGE_NAME_3 to
                    FitnessPermission(FitnessPermissionType.HEART_RATE, PermissionsAccessType.READ),
            )

        healthPermissionManager.stub {
            on { getGrantedHealthPermissions(any()) } doAnswer
                { invocation ->
                    val pkg = invocation.getArgument<String>(0)
                    permissionsMap[pkg]?.let { listOf(it.toString()) } ?: emptyList()
                }
        }

        val result =
            loadPotentialPriorityListUseCase.getAppsWithWritePermission(HealthDataCategory.SLEEP)
        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data)
            .isEqualTo(setOf(TEST_APP_PACKAGE_NAME_2))
    }

    private fun healthApp(
        packageName: String,
        fitnessStatus: Int = PERMISSION_STATUS_NONE,
        medicalStatus: Int = PERMISSION_STATUS_NONE,
        additionalStatus: Int = PERMISSION_STATUS_NONE,
    ): HealthApp {
        return HealthApp(
            packageName,
            /* isSystem= */ false,
            /* isHealthDataContributor= */ false,
            HealthApp.HealthPermissionStatus(
                fitnessStatus,
                medicalStatus,
                additionalStatus,
                /* legacyStatus= */ PERMISSION_STATUS_NONE,
            ),
        )
    }

    private fun getRecordTypeInfoMap(): Map<Class<out Record>, RecordTypeInfoResponse> {
        val map = mutableMapOf<Class<out Record>, RecordTypeInfoResponse>()
        map[StepsRecord::class.java] =
            RecordTypeInfoResponse(
                setOf(FitnessPermissionType.STEPS.category),
                HealthDataCategory.ACTIVITY,
                listOf(getDataOriginTestApp()),
            )
        map[DistanceRecord::class.java] =
            RecordTypeInfoResponse(
                setOf(FitnessPermissionType.DISTANCE.category),
                HealthDataCategory.ACTIVITY,
                listOf(getDataOriginTestApp2()),
            )
        map[HeartRateRecord::class.java] =
            RecordTypeInfoResponse(
                setOf(FitnessPermissionType.HEART_RATE.category),
                HealthDataCategory.VITALS,
                listOf(getDataOriginTestApp3()),
            )
        map[SleepSessionRecord::class.java] =
            RecordTypeInfoResponse(
                setOf(FitnessPermissionType.SLEEP.category),
                HealthDataCategory.SLEEP,
                listOf(getDataOriginTestApp2()),
            )
        return map
    }

    private fun getDataOriginTestApp(): DataOrigin =
        DataOrigin.Builder().setPackageName(TEST_APP_PACKAGE_NAME).build()

    private fun getDataOriginTestApp2(): DataOrigin =
        DataOrigin.Builder().setPackageName(TEST_APP_PACKAGE_NAME_2).build()

    private fun getDataOriginTestApp3(): DataOrigin =
        DataOrigin.Builder().setPackageName(TEST_APP_PACKAGE_NAME_3).build()
}
