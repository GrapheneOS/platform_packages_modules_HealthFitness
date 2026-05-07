/*
 * Copyright (C) 2024 The Android Open Source Project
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
package com.android.healthconnect.controller.tests.data.access.api

import android.health.connect.DeviceDataProviderInfo
import android.health.connect.DeviceDataSourceInfo
import android.health.connect.HealthApp
import android.health.connect.HealthApp.HealthPermissionStatus
import android.health.connect.HealthPermissions
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.MenstruationFlowRecord
import android.health.connect.datatypes.MenstruationPeriodRecord
import android.health.connect.device.DeviceDataTypeAdvertisement
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.data.access.AppAccessMetadata
import com.android.healthconnect.controller.data.access.AppAccessState
import com.android.healthconnect.controller.data.access.api.LoadAccessUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppPermissionsType.COMBINED_PERMISSIONS
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.devices.api.FakeGetDeviceDataSourcesInfoUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeGetHealthAppsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_PHONE_APP
import com.android.healthconnect.controller.tests.utils.TEST_PHONE_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_PHONE_SPN
import com.android.healthconnect.controller.tests.utils.TEST_WATCH_SPN
import com.android.healthconnect.controller.tests.utils.di.FakeGetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.utils.getDeviceDataSourcesInfo
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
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
import org.mockito.MockitoAnnotations

@ExperimentalCoroutinesApi
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LoadAccessUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var useCase:
        BaseUseCase<HealthPermissionType, Map<AppAccessState, List<AppAccessMetadata>>>
    private val fakeLoadFitnessTypeContributorAppsUseCase =
        fakeUseCaseRule.watch(FakeLoadFitnessTypeContributorAppsUseCase())
    private val fakeLoadMedicalTypeContributorAppsUseCase =
        fakeUseCaseRule.watch(FakeLoadMedicalTypeContributorAppsUseCase())
    private val fakeGetGrantedHealthPermissionsUseCase = FakeGetGrantedHealthPermissionsUseCase()
    private val getHealthAppsUseCase = fakeUseCaseRule.watch(FakeGetHealthAppsUseCase())

    private val fakeLoadDeviceDataSourcesInfosUseCase =
        fakeUseCaseRule.watch(FakeGetDeviceDataSourcesInfoUseCase())

    @Inject lateinit var appInfoReader: AppInfoReader
    @Inject lateinit var healthPermissionReader: HealthPermissionReader

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        useCase =
            LoadAccessUseCase(
                fakeLoadFitnessTypeContributorAppsUseCase,
                fakeLoadMedicalTypeContributorAppsUseCase,
                fakeGetGrantedHealthPermissionsUseCase,
                fakeLoadDeviceDataSourcesInfosUseCase,
                getHealthAppsUseCase,
                healthPermissionReader,
                appInfoReader,
                InstrumentationRegistry.getInstrumentation().context,
                Dispatchers.Main,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun noDataNorPermission_returnsEmptyMap() = runTest {
        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun noDataNorPermission_returnsEmptyMap_withReaderImprovements() = runTest {
        setupHealthApps()
        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @DisableFlags(
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS,
    )
    fun devices_ddpFlagOff_devicesAreSeenAsNormalApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_PHONE_APP))

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).isEmpty()

        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!).isEmpty()

        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_PHONE_SPN)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_PHONE_APP_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun devices_ddpFlagOff_devicesAreSeenAsNormalApps_withReaderImprovements() = runTest {
        setupHealthApps()
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_PHONE_APP))

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).isEmpty()

        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!).isEmpty()

        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_PHONE_SPN)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_PHONE_APP_NAME)
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun devices_ddpFlagOn_devicesHaveSpecialHandling() = runTest {
        fakeLoadDeviceDataSourcesInfosUseCase.updateSet(getDeviceDataSourcesInfo())

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        // Phone has StepsRecord advertised -> In Write category
        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_PHONE_SPN)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo("Some phone")

        // Watch does not have StepsRecord advertised -> Not included
        // No devices in Read
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!).isEmpty()

        // Watch is not a contributor for Steps -> Not included in Inactive
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!).isEmpty()
    }

    @Test
    @EnableFlags(
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS,
    )
    fun devices_ddpFlagOn_devicesHaveSpecialHandling_withReaderImprovements() = runTest {
        setupHealthApps()
        fakeLoadDeviceDataSourcesInfosUseCase.updateSet(getDeviceDataSourcesInfo())

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        // Phone has StepsRecord advertised -> In Write category
        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_PHONE_SPN)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo("Some phone")

        // Watch does not have StepsRecord advertised -> Not included
        // No devices in Read
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!).isEmpty()

        // Watch is not a contributor for Steps -> Not included in Inactive
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun devices_writeMenstruation_deviceWithOnlyFlowConsideredWriting() = runTest {
        val deviceWithMenstruation =
            DeviceDataSourceInfo(
                DataOrigin.Builder().setPackageName(TEST_WATCH_SPN).build(),
                Device.Builder().setType(Device.DEVICE_TYPE_WATCH).build(),
                false,
                listOf(
                    DeviceDataProviderInfo(
                        "device_id",
                        "provider_id",
                        "label",
                        "description",
                        setOf(
                            DeviceDataTypeAdvertisement.Builder(MenstruationFlowRecord::class.java)
                                .setAvailable(true)
                                .setUserEnabled(true)
                                .build()
                        ),
                    )
                ),
            )

        fakeLoadDeviceDataSourcesInfosUseCase.updateSet(setOf(deviceWithMenstruation))

        val result = useCase.invoke(FitnessPermissionType.MENSTRUATION)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_WATCH_SPN)
    }

    @Test
    @EnableFlags(
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS,
    )
    fun devices_writeMenstruation_deviceWithOnlyFlowConsideredWriting_withReaderImprovements() =
        runTest {
            setupHealthApps()
            val deviceWithMenstruation =
                DeviceDataSourceInfo(
                    DataOrigin.Builder().setPackageName(TEST_WATCH_SPN).build(),
                    Device.Builder().setType(Device.DEVICE_TYPE_WATCH).build(),
                    false,
                    listOf(
                        DeviceDataProviderInfo(
                            "device_id",
                            "provider_id",
                            "label",
                            "description",
                            setOf(
                                DeviceDataTypeAdvertisement.Builder(
                                        MenstruationFlowRecord::class.java
                                    )
                                    .setAvailable(true)
                                    .setUserEnabled(true)
                                    .build()
                            ),
                        )
                    ),
                )

            fakeLoadDeviceDataSourcesInfosUseCase.updateSet(setOf(deviceWithMenstruation))

            val result = useCase.invoke(FitnessPermissionType.MENSTRUATION)
            assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
            val actualData = (result as UseCaseResults.Success).data

            assertThat(actualData[AppAccessState.Write]).isNotNull()
            assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
            assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
                .isEqualTo(TEST_WATCH_SPN)
        }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun devices_writeMenstruation_deviceWithOnlyPeriodConsideredWriting() = runTest {
        val deviceWithMenstruation =
            DeviceDataSourceInfo(
                DataOrigin.Builder().setPackageName(TEST_WATCH_SPN).build(),
                Device.Builder().setType(Device.DEVICE_TYPE_WATCH).build(),
                false,
                listOf(
                    DeviceDataProviderInfo(
                        "device_id",
                        "provider_id",
                        "label",
                        "description",
                        setOf(
                            DeviceDataTypeAdvertisement.Builder(
                                    MenstruationPeriodRecord::class.java
                                )
                                .setAvailable(true)
                                .setUserEnabled(true)
                                .build()
                        ),
                    )
                ),
            )

        fakeLoadDeviceDataSourcesInfosUseCase.updateSet(setOf(deviceWithMenstruation))

        val result = useCase.invoke(FitnessPermissionType.MENSTRUATION)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_WATCH_SPN)
    }

    @Test
    @EnableFlags(
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS,
    )
    fun devices_writeMenstruation_deviceWithOnlyPeriodConsideredWriting_withReaderImprovements() =
        runTest {
            setupHealthApps()
            val deviceWithMenstruation =
                DeviceDataSourceInfo(
                    DataOrigin.Builder().setPackageName(TEST_WATCH_SPN).build(),
                    Device.Builder().setType(Device.DEVICE_TYPE_WATCH).build(),
                    false,
                    listOf(
                        DeviceDataProviderInfo(
                            "device_id",
                            "provider_id",
                            "label",
                            "description",
                            setOf(
                                DeviceDataTypeAdvertisement.Builder(
                                        MenstruationPeriodRecord::class.java
                                    )
                                    .setAvailable(true)
                                    .setUserEnabled(true)
                                    .build()
                            ),
                        )
                    ),
                )

            fakeLoadDeviceDataSourcesInfosUseCase.updateSet(setOf(deviceWithMenstruation))

            val result = useCase.invoke(FitnessPermissionType.MENSTRUATION)
            assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
            val actualData = (result as UseCaseResults.Success).data

            assertThat(actualData[AppAccessState.Write]).isNotNull()
            assertThat(actualData[AppAccessState.Write]!!).hasSize(1)
            assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
                .isEqualTo(TEST_WATCH_SPN)
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_writeSteps_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP, TEST_APP_2))
        val writeSteps =
            FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.WRITE).toString()
        fakeGetGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf(writeSteps))

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME_2)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME_2)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_writeSteps_returnsCorrectApps_withReaderImprovements() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            ),
            createHealthApp(TEST_APP_PACKAGE_NAME_2, isContributor = true),
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP, TEST_APP_2))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.WRITE_STEPS, HealthPermissions.WRITE_MEDICAL_DATA),
        )

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME_2)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME_2)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_readSteps_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP, TEST_APP_2))
        val writeSteps =
            FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.READ).toString()
        fakeGetGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf(writeSteps))

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME_2)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME_2)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_readSteps_returnsCorrectApps_withReaderImprovements() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            ),
            createHealthApp(TEST_APP_PACKAGE_NAME_2, isContributor = true),
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP, TEST_APP_2))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.READ_STEPS),
        )

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME_2)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME_2)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_readSteps_queriesHeartRate_notIncluded() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf())
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.READ_STEPS),
        )

        val result = useCase.invoke(FitnessPermissionType.HEART_RATE)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_readImmunization_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        val steps =
            FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.WRITE).toString()
        val immunization =
            HealthPermission.MedicalPermission(MedicalPermissionType.VACCINES).toString()
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(steps, immunization),
        )

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_readImmunization_returnsCorrectApps_withReaderImprovements() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.WRITE_STEPS, HealthPermissions.READ_MEDICAL_DATA_VACCINES),
        )

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_immunizationAndAllMedicalData_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        val steps =
            FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.WRITE).toString()
        val immunization =
            HealthPermission.MedicalPermission(MedicalPermissionType.VACCINES).toString()
        val allMedicalData =
            HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA).toString()
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(steps, immunization, allMedicalData),
        )

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Read]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_immunizationAndAllMedicalData_returnsCorrectApps_withReaderImprovements() =
        runTest {
            setupHealthApps(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    isContributor = true,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                    medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                )
            )
            fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
            fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
            fakeGetGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    HealthPermissions.WRITE_STEPS,
                    HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                    HealthPermissions.WRITE_MEDICAL_DATA,
                ),
            )

            val result = useCase.invoke(MedicalPermissionType.VACCINES)
            assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
            val actualData = (result as UseCaseResults.Success).data

            assertThat(actualData[AppAccessState.Write]).isNotNull()
            assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
            assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
                .isEqualTo(TEST_APP_PACKAGE_NAME)
            assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
                .isEqualTo(TEST_APP_NAME)
            assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
                .isEqualTo(COMBINED_PERMISSIONS)
            assertThat(actualData[AppAccessState.Read]).isNotNull()
            assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(1)
            assertThat(actualData[AppAccessState.Read]!![0].appMetadata.packageName)
                .isEqualTo(TEST_APP_PACKAGE_NAME)
            assertThat(actualData[AppAccessState.Read]!![0].appMetadata.appName)
                .isEqualTo(TEST_APP_NAME)
            assertThat(actualData[AppAccessState.Read]!![0].appPermissionsType)
                .isEqualTo(COMBINED_PERMISSIONS)
            assertThat(actualData[AppAccessState.Inactive]).isNotNull()
            assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_writeAllMedicalData_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        val steps =
            FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.WRITE).toString()
        val allMedicalData =
            HealthPermission.MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA).toString()
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(steps, allMedicalData),
        )

        val result = useCase.invoke(MedicalPermissionType.ALL_MEDICAL_DATA)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_writeAllMedicalData_returnsCorrectApps_withReaderImprovements() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.WRITE_STEPS, HealthPermissions.WRITE_MEDICAL_DATA),
        )

        val result = useCase.invoke(MedicalPermissionType.ALL_MEDICAL_DATA)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
        assertThat(actualData[AppAccessState.Write]!![0].appPermissionsType)
            .isEqualTo(COMBINED_PERMISSIONS)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_immunizationInactive_returnsCorrectApps() = runTest {
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_immunizationInactive_returnsCorrectApps_withReaderImprovements() = runTest {
        setupHealthApps(
            createHealthApp(TEST_APP_PACKAGE_NAME, isContributor = true),
            createHealthApp(TEST_APP_PACKAGE_NAME_2, isContributor = true),
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP_2))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(1)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.packageName)
            .isEqualTo(TEST_APP_PACKAGE_NAME)
        assertThat(actualData[AppAccessState.Inactive]!![0].appMetadata.appName)
            .isEqualTo(TEST_APP_NAME)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalData_immunization_queriesPregnancy_notIncluded() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf())
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.READ_MEDICAL_DATA_VACCINES),
        )

        val result = useCase.invoke(MedicalPermissionType.PREGNANCY)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).isNotNull()
        assertThat(actualData[AppAccessState.Write]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Read]).isNotNull()
        assertThat(actualData[AppAccessState.Read]!!.size).isEqualTo(0)
        assertThat(actualData[AppAccessState.Inactive]).isNotNull()
        assertThat(actualData[AppAccessState.Inactive]!!.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_querySteps_appHasWriteOnly_returnsOnlyInWrite() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.WRITE_STEPS),
        )

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).hasSize(1)
        assertThat(actualData[AppAccessState.Read]).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_querySteps_appHasReadOnly_returnsOnlyInRead() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.READ_STEPS),
        )

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Read]).hasSize(1)
        assertThat(actualData[AppAccessState.Write]).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_queryVaccines_appHasFitnessPermissionsOnly_returnsInactive() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.READ_STEPS),
        )

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Read]).isEmpty()
        assertThat(actualData[AppAccessState.Write]).isEmpty()
        assertThat(actualData[AppAccessState.Inactive]).hasSize(1)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_queryVaccines_appHasWriteMedicalData_returnsOnlyInWrite() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_NONE,
                medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
            )
        )
        fakeLoadMedicalTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(HealthPermissions.WRITE_MEDICAL_DATA),
        )

        val result = useCase.invoke(MedicalPermissionType.VACCINES)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Write]).hasSize(1)
        assertThat(actualData[AppAccessState.Read]).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_querySteps_appDeclaredButNotGranted_returnsInactive() = runTest {
        setupHealthApps(
            createHealthApp(
                TEST_APP_PACKAGE_NAME,
                isContributor = true,
                fitnessStatus = PERMISSION_STATUS_NONE,
            )
        )
        fakeLoadFitnessTypeContributorAppsUseCase.updateList(listOf(TEST_APP))
        fakeGetGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, emptyList())

        val result = useCase.invoke(FitnessPermissionType.STEPS)
        assertThat(result).isInstanceOf(UseCaseResults.Success::class.java)
        val actualData = (result as UseCaseResults.Success).data

        assertThat(actualData[AppAccessState.Inactive]).hasSize(1)
        assertThat(actualData[AppAccessState.Write]).isEmpty()
        assertThat(actualData[AppAccessState.Read]).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun fitnessContributingApps_loadFitnessContributorAppsUseCaseFails_returnsFailedResult() =
        runTest {
            val exception = RuntimeException("Test exception")
            fakeLoadFitnessTypeContributorAppsUseCase.setForceFail(true, exception)

            val result = useCase.invoke(FitnessPermissionType.STEPS)
            assertThat(result).isInstanceOf(UseCaseResults.Failed::class.java)
            assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
        }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun medicalContributingApps_loadMedicalContributorAppsUseCaseFails_returnsFailedResult() =
        runTest {
            val exception = RuntimeException("Test exception")
            fakeLoadMedicalTypeContributorAppsUseCase.setForceFail(true, exception)

            val result = useCase.invoke(MedicalPermissionType.VACCINES)
            assertThat(result).isInstanceOf(UseCaseResults.Failed::class.java)
            assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
        }

    @Test
    fun invoke_unsupportedPermissionType_returnsFailedResult() = runTest {
        val unsupportedType =
            object : HealthPermissionType {
                override fun lowerCaseLabel(): Int = 0

                override fun upperCaseLabel(): Int = 0

                override fun icon(
                    context: android.content.Context
                ): android.graphics.drawable.Drawable? = null

                override val name: String = "UNSUPPORTED"
            }

        val result = useCase.invoke(unsupportedType)
        assertThat(result).isInstanceOf(UseCaseResults.Failed::class.java)
        assertThat((result as UseCaseResults.Failed).exception)
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun setupHealthApps(vararg apps: HealthApp) {
        getHealthAppsUseCase.updateHealthApps(apps.toList())
    }

    private fun createHealthApp(
        packageName: String,
        isSystem: Boolean = false,
        isContributor: Boolean = false,
        fitnessStatus: Int = PERMISSION_STATUS_NONE,
        medicalStatus: Int = PERMISSION_STATUS_NONE,
    ): HealthApp {
        return HealthApp(
            packageName,
            isSystem,
            isContributor,
            HealthPermissionStatus(
                fitnessStatus,
                medicalStatus,
                PERMISSION_STATUS_NONE,
                PERMISSION_STATUS_NONE,
            ),
        )
    }
}
