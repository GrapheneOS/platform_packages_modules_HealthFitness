/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.healthconnect.controller.tests.onboarding

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthApp
import android.health.connect.HealthApp.HealthPermissionStatus
import android.health.connect.HealthConnectManager.ACTION_SHOW_ONBOARDING
import android.health.connect.HealthPermissions
import android.health.connect.HealthPermissions.PERMISSION_STATUS_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_NOT_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_CONDITIONS
import android.health.connect.HealthPermissions.READ_STEPS
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.onboarding.ConnectedFitnessAppMetadata
import com.android.healthconnect.controller.onboarding.LoadFitnessPermissionAppsUseCase
import com.android.healthconnect.controller.permissions.api.GetHealthPermissionsFlagsUseCase
import com.android.healthconnect.controller.permissions.app.LoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission.Companion.READ_HEALTH_DATA_HISTORY
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.permissions.api.FakeGetHealthAppsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_3
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.di.FakeGetGrantedHealthPermissionsUseCase
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LoadFitnessPermissionAppsUseCaseTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()

    private val healthPermissionReader: HealthPermissionReader = mock()

    private lateinit var context: Context
    private lateinit var loadAppPermissionsStatusUseCase: LoadAppPermissionsStatusUseCase
    private val getGrantedHealthPermissionsUseCase = FakeGetGrantedHealthPermissionsUseCase()
    private lateinit var useCase: LoadFitnessPermissionAppsUseCase
    private var appInfoReader: AppInfoReader = mock()
    private val getHealthPermissionsFlagsUseCase: GetHealthPermissionsFlagsUseCase = mock()
    private val getHealthAppsUseCase = fakeUseCaseRule.watch(FakeGetHealthAppsUseCase())

    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    private val testDispatcher = UnconfinedTestDispatcher()

    private val readExercisePermission =
        FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
    private val readHeartRatePermission =
        FitnessPermission(FitnessPermissionType.HEART_RATE, PermissionsAccessType.READ)
    private val readSkinTemperaturePermission =
        FitnessPermission(FitnessPermissionType.SKIN_TEMPERATURE, PermissionsAccessType.READ)
    private val readHistoryDataPermission = AdditionalPermission.READ_HEALTH_DATA_HISTORY
    private val readDataInBackgroundPermission = AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND
    private val readImmunization = MedicalPermission(MedicalPermissionType.VACCINES)
    private val readAllergies = MedicalPermission(MedicalPermissionType.ALLERGIES_INTOLERANCES)
    private val writeMedicalData = MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA)
    private val medicalAppPackageName = "medical.app"
    private val combinedAppPackageName = "combined.app"
    private val fitnessAppPackageName = "fitness.app"
    private val fitnessAppPackageName2 = "fitness.app.2"
    private val systemAppPackageName = "system.app"
    private val medicalApp = AppMetadata(medicalAppPackageName, "MedicalApp", null)
    private val fitnessApp = AppMetadata(fitnessAppPackageName, "FitnessApp", null)
    private val fitnessApp2 = AppMetadata(fitnessAppPackageName2, "FitnessApp2", null)
    private val combinedApp = AppMetadata(combinedAppPackageName, "CombinedApp", null)
    private val systemApp = AppMetadata(systemAppPackageName, "SystemApp", null)

    @Before
    fun setup() = runTest {
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        context = InstrumentationRegistry.getInstrumentation().context
        loadAppPermissionsStatusUseCase =
            LoadAppPermissionsStatusUseCase(
                getGrantedHealthPermissionsUseCase,
                healthPermissionReader,
                Dispatchers.Main,
            )
        useCase =
            LoadFitnessPermissionAppsUseCase(
                context,
                healthPermissionReader,
                loadAppPermissionsStatusUseCase,
                appInfoReader,
                getHealthPermissionsFlagsUseCase,
                getHealthAppsUseCase,
                Dispatchers.Main,
            )

        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenReturn(
                mapOf(
                    medicalAppPackageName to false,
                    combinedAppPackageName to false,
                    fitnessAppPackageName to false,
                    fitnessAppPackageName2 to false,
                    systemAppPackageName to true,
                )
            )
        whenever(healthPermissionReader.getValidHealthPermissions(medicalAppPackageName))
            .thenReturn(
                listOf(writeMedicalData, readAllergies, readImmunization, readHistoryDataPermission)
            )
        whenever(healthPermissionReader.getValidHealthPermissions(combinedAppPackageName))
            .thenReturn(
                listOf(
                    writeMedicalData,
                    readAllergies,
                    readExercisePermission,
                    readHeartRatePermission,
                    readDataInBackgroundPermission,
                )
            )
        whenever(healthPermissionReader.getValidHealthPermissions(fitnessAppPackageName))
            .thenReturn(
                listOf(
                    readSkinTemperaturePermission,
                    readHeartRatePermission,
                    readHistoryDataPermission,
                )
            )
        whenever(healthPermissionReader.getValidHealthPermissions(fitnessAppPackageName2))
            .thenReturn(
                listOf(
                    readExercisePermission,
                    readSkinTemperaturePermission,
                    readHeartRatePermission,
                    readHistoryDataPermission,
                )
            )
        whenever(healthPermissionReader.getValidHealthPermissions(systemAppPackageName))
            .thenReturn(listOf(readSkinTemperaturePermission, readHeartRatePermission))
        getGrantedHealthPermissionsUseCase.updateData(
            systemAppPackageName,
            listOf(readSkinTemperaturePermission.toString(), readHeartRatePermission.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName2,
            listOf(readExercisePermission.toString(), readHistoryDataPermission.toString()),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        getGrantedHealthPermissionsUseCase.reset()
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun filtersOutAppsWithNoFitnessPermissions() = runTest {
        mockAppMetadata()

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(
                writeMedicalData.toString(),
                readAllergies.toString(),
                readHistoryDataPermission.toString(),
            ),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readSkinTemperaturePermission.toString(), readHeartRatePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(fitnessApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                    ConnectedFitnessAppMetadata(combinedApp, false),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithNoFitnessPermissionsGranted_areNotConnected() = runTest {
        mockAppMetadata()

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readDataInBackgroundPermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                    ConnectedFitnessAppMetadata(fitnessApp, false),
                    ConnectedFitnessAppMetadata(combinedApp, false),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithAtLeastOneFitnessPermissionGranted_areConnected() = runTest {
        mockAppMetadata()

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(
                writeMedicalData.toString(),
                readAllergies.toString(),
                readExercisePermission.toString(),
            ),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readSkinTemperaturePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(combinedApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithDeniedPermissionsUserSet_areNotIncluded() = runTest {
        mockAppMetadata()

        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(readSkinTemperaturePermission to PackageManager.FLAG_PERMISSION_USER_SET)
        }

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(
                writeMedicalData.toString(),
                readAllergies.toString(),
                readExercisePermission.toString(),
            ),
        )
        getGrantedHealthPermissionsUseCase.updateData(fitnessAppPackageName, listOf())

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(combinedApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithDeniedPermissionsUserFixed_areNotIncluded() = runTest {
        mockAppMetadata()

        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(readSkinTemperaturePermission to PackageManager.FLAG_PERMISSION_USER_FIXED)
        }

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(
                writeMedicalData.toString(),
                readAllergies.toString(),
                readExercisePermission.toString(),
            ),
        )
        getGrantedHealthPermissionsUseCase.updateData(fitnessAppPackageName, listOf())

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(combinedApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithSomeGranted_someDeniedPermissionsUserFixed_areConnected() = runTest {
        mockAppMetadata()

        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(readSkinTemperaturePermission to PackageManager.FLAG_PERMISSION_USER_FIXED)
        }

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(
                writeMedicalData.toString(),
                readAllergies.toString(),
                readExercisePermission.toString(),
            ),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readHeartRatePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(combinedApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithOnlyMedicalPermissionsGranted_areNotConnected() = runTest {
        mockAppMetadata()

        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(writeMedicalData.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readSkinTemperaturePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(fitnessApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                    ConnectedFitnessAppMetadata(combinedApp, false),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun filtersOutSystemApps() = runTest {
        mockAppMetadata()
        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(writeMedicalData.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readSkinTemperaturePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(fitnessApp, true),
                    ConnectedFitnessAppMetadata(fitnessApp2, true),
                    ConnectedFitnessAppMetadata(combinedApp, false),
                )
            )
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun returnsCorrectAppsWithOnboarding() = runTest {
        mockAppMetadata()
        val testIntent = Intent(ACTION_SHOW_ONBOARDING)
        testIntent.setPackage(fitnessAppPackageName2)
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(
                    any(),
                    eq(fitnessAppPackageName2),
                )
            )
            .thenReturn(testIntent)
        getGrantedHealthPermissionsUseCase.updateData(
            medicalAppPackageName,
            listOf(writeMedicalData.toString(), readAllergies.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            combinedAppPackageName,
            listOf(writeMedicalData.toString()),
        )
        getGrantedHealthPermissionsUseCase.updateData(
            fitnessAppPackageName,
            listOf(readSkinTemperaturePermission.toString()),
        )

        val actual = useCase.invoke(Unit)
        advanceUntilIdle()

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedFitnessAppMetadata(
                        appMetadata = fitnessApp,
                        isConnected = true,
                        hasOnboarding = false,
                    ),
                    ConnectedFitnessAppMetadata(
                        appMetadata = fitnessApp2,
                        isConnected = true,
                        hasOnboarding = true,
                    ),
                    ConnectedFitnessAppMetadata(
                        appMetadata = combinedApp,
                        isConnected = false,
                        hasOnboarding = false,
                    ),
                )
            )
    }

    private suspend fun mockAppMetadata() {
        whenever(appInfoReader.getAppMetadata(medicalAppPackageName)).thenReturn(medicalApp)
        whenever(appInfoReader.getAppMetadata(fitnessAppPackageName)).thenReturn(fitnessApp)
        whenever(appInfoReader.getAppMetadata(fitnessAppPackageName2)).thenReturn(fitnessApp2)
        whenever(appInfoReader.getAppMetadata(combinedAppPackageName)).thenReturn(combinedApp)
        whenever(appInfoReader.getAppMetadata(eq(systemAppPackageName))).thenReturn(systemApp)
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_getHealthAppFails_loadFitnessPermissionAppsFails() = runTest {
        getHealthAppsUseCase.setForceFail(true)
        val connectedAppsList = useCase.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Failed).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_getPermissionFlagsFails_loadFitnessPermissionAppsFails() = runTest {
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )
        getHealthAppsUseCase.updateHealthApps(healthApps)

        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any()))
            .thenThrow(RuntimeException())

        val connectedAppsList = useCase.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Failed).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withOnlyMedicalPermissions_filteredOut() = runTest {
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, medicalStatus = PERMISSION_STATUS_NONE),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    medicalStatus = PERMISSION_STATUS_DECLARED,
                ),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_3,
                    medicalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME,
                    medicalStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withOnlyAdditionalPermissions_filteredOut() = runTest {
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, additionalStatus = PERMISSION_STATUS_NONE),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    additionalStatus = PERMISSION_STATUS_DECLARED,
                ),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_3,
                    additionalStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME,
                    additionalStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withOnlyLegacyPermissions_filteredOut() = runTest {
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, legacyStatus = PERMISSION_STATUS_NONE),
                createHealthApp(TEST_APP_PACKAGE_NAME_2, legacyStatus = PERMISSION_STATUS_DECLARED),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_3,
                    legacyStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME,
                    legacyStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessGranted_included() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).thenReturn(mapOf())
        val healthApps =
            listOf(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(
                ConnectedFitnessAppMetadata(appMetadata = TEST_APP, isConnected = true),
                ConnectedFitnessAppMetadata(appMetadata = TEST_APP_2, isConnected = true),
            ),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessDeclared_excludedIfAFitnessPermissionUserSet() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(READ_STEPS to PackageManager.FLAG_PERMISSION_USER_SET)
        }
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessDeclared_excludedIfAFitnessPermissionUserFixed() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(READ_STEPS to PackageManager.FLAG_PERMISSION_USER_FIXED)
        }
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessDeclared_included_ignoresNonFitnessPermissionsDenied() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).then {
            mapOf(
                READ_MEDICAL_DATA_CONDITIONS to PackageManager.FLAG_PERMISSION_USER_FIXED,
                READ_HEALTH_DATA_HISTORY to PackageManager.FLAG_PERMISSION_USER_SET,
            )
        }
        whenever(
                getHealthPermissionsFlagsUseCase.invoke(
                    eq(TEST_APP_PACKAGE_NAME),
                    eq(HealthPermissions.getAllFitnessPermissions().toList()),
                )
            )
            .then { mapOf<String, Int>() }

        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(ConnectedFitnessAppMetadata(appMetadata = TEST_APP, isConnected = false)),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessDeclared_noFlagsSet_included() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).thenReturn(mapOf())
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(ConnectedFitnessAppMetadata(appMetadata = TEST_APP, isConnected = false)),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withIsSystem_filteredOut() = runTest {
        val healthApps =
            listOf(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    isSystem = true,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                )
            )

        assertHealthAppsToConnectedFitnessAppMetadata(healthApps, listOf())
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withGrantedFitness_isConnected() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).thenReturn(mapOf())
        val healthApps =
            listOf(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_NOT_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(
                ConnectedFitnessAppMetadata(appMetadata = TEST_APP, isConnected = true),
                ConnectedFitnessAppMetadata(appMetadata = TEST_APP_2, isConnected = true),
            ),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withDeclaredFitnessNoFlags_isNotConnected() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).thenReturn(mapOf())
        val healthApps =
            listOf(
                createHealthApp(TEST_APP_PACKAGE_NAME, fitnessStatus = PERMISSION_STATUS_DECLARED)
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(ConnectedFitnessAppMetadata(appMetadata = TEST_APP, isConnected = false)),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withGrantedFitness_withSomeDeniedPermission_isIncluded() = runTest {
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any()))
            .thenReturn(mapOf(READ_STEPS to PackageManager.FLAG_PERMISSION_USER_FIXED))
        val healthApps =
            listOf(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                )
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(ConnectedFitnessAppMetadata(TEST_APP, isConnected = true)),
        )
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withDifferentOnboarding_returnsOnboardingState() = runTest {
        val testIntent = Intent(ACTION_SHOW_ONBOARDING)
        testIntent.setPackage(TEST_APP_PACKAGE_NAME_2)
        whenever(
                healthPermissionReader.getOnboardingActivityIntent(
                    any(),
                    eq(TEST_APP_PACKAGE_NAME_2),
                )
            )
            .thenReturn(testIntent)
        whenever(getHealthPermissionsFlagsUseCase.invoke(any(), any())).thenReturn(mapOf())

        val healthApps =
            listOf(
                createHealthApp(
                    TEST_APP_PACKAGE_NAME,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
                createHealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    fitnessStatus = PERMISSION_STATUS_GRANTED_AND_DECLARED,
                ),
            )

        assertHealthAppsToConnectedFitnessAppMetadata(
            healthApps,
            listOf(
                ConnectedFitnessAppMetadata(
                    appMetadata = TEST_APP,
                    isConnected = true,
                    hasOnboarding = false,
                ),
                ConnectedFitnessAppMetadata(
                    appMetadata = TEST_APP_2,
                    isConnected = true,
                    hasOnboarding = true,
                ),
            ),
        )
    }

    private fun createHealthApp(
        packageName: String,
        isSystem: Boolean = false,
        fitnessStatus: Int = PERMISSION_STATUS_NONE,
        medicalStatus: Int = PERMISSION_STATUS_NONE,
        additionalStatus: Int = PERMISSION_STATUS_NONE,
        legacyStatus: Int = PERMISSION_STATUS_NONE,
    ): HealthApp {
        return HealthApp(
            packageName,
            isSystem,
            false,
            HealthPermissionStatus(fitnessStatus, medicalStatus, additionalStatus, legacyStatus),
        )
    }

    private suspend fun assertHealthAppsToConnectedFitnessAppMetadata(
        healthApps: List<HealthApp>,
        expectedResult: List<ConnectedFitnessAppMetadata>,
    ) {
        getHealthAppsUseCase.updateHealthApps(healthApps)
        val actual = useCase.invoke(Unit)

        assertThat(actual is UseCaseResults.Success).isTrue()
        assertThat((actual as UseCaseResults.Success).data)
            .containsExactlyElementsIn(expectedResult)
    }
}
