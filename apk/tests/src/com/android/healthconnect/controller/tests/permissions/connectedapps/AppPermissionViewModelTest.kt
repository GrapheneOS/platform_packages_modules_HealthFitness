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
package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissions.READ_EXERCISE
import android.health.connect.HealthPermissions.READ_STEPS
import android.health.connect.common.DeviceUtils
import android.os.Build
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.android.healthconnect.controller.permissions.additionalaccess.api.ExerciseRouteState
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.LoadAccessDateUseCase
import com.android.healthconnect.controller.permissions.api.RevokeAllHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.app.LoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionString
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.permissions.request.PermissionGroupKey
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteAppData
import com.android.healthconnect.controller.selectabledeletion.api.DeleteAppDataUseCase
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.tests.permissions.additionalaccess.api.FakeLoadExerciseRoutePermissionUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TestObserver
import com.android.healthconnect.controller.tests.utils.di.FakeGetGrantedHealthPermissionsUseCase
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AppPermissionViewModelTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    private val testDispatcher = UnconfinedTestDispatcher()

    private var appInfoReader: AppInfoReader = mock()
    private val healthPermissionReader: HealthPermissionReader = mock()
    private val getGrantedHealthPermissionsUseCase = FakeGetGrantedHealthPermissionsUseCase()
    private val loadAccessDateUseCase: LoadAccessDateUseCase = mock()
    private val deleteAppDataUseCase: DeleteAppDataUseCase = mock()
    private val revokeAllHealthPermissionsUseCase: RevokeAllHealthPermissionsUseCase = mock()
    private val revokePermissionStatusUseCase: RevokeHealthPermissionUseCase = mock()
    private val grantPermissionsUseCase: GrantHealthPermissionUseCase = mock()
    private val grantHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeGrantHealthPermissionsUseCase())
    private val revokeHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeRevokeHealthPermissionsUseCase())
    private val loadExerciseRoutePermissionUseCase =
        fakeUseCaseRule.watch(FakeLoadExerciseRoutePermissionUseCase())
    private val deviceUtils: DeviceUtils = mock()

    private lateinit var loadAppPermissionsStatusUseCase: LoadAppPermissionsStatusUseCase
    private lateinit var appPermissionViewModel: AppPermissionViewModel

    private val readExercisePermission =
        FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
    private val readNutritionPermission =
        FitnessPermission(FitnessPermissionType.NUTRITION, PermissionsAccessType.READ)
    private val readHeartRatePermission =
        FitnessPermission(FitnessPermissionType.HEART_RATE, PermissionsAccessType.READ)
    private val readSkinTemperaturePermission =
        FitnessPermission(FitnessPermissionType.SKIN_TEMPERATURE, PermissionsAccessType.READ)
    private val readExerciseRoutesPermission = AdditionalPermission.READ_EXERCISE_ROUTES
    private val readHistoryDataPermission = AdditionalPermission.READ_HEALTH_DATA_HISTORY
    private val readDataInBackgroundPermission = AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND
    private val readImmunization = MedicalPermission(MedicalPermissionType.VACCINES)
    private val readAllergies = MedicalPermission(MedicalPermissionType.ALLERGIES_INTOLERANCES)
    private val writeSleepPermission =
        FitnessPermission(FitnessPermissionType.SLEEP, PermissionsAccessType.WRITE)
    private val writeDistancePermission =
        FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.WRITE)
    private val writeMedicalData = MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA)

    @Captor lateinit var appDataCaptor: ArgumentCaptor<DeleteAppData>

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        whenever(healthPermissionReader.getValidHealthPermissions(any())).thenCallRealMethod()
        whenever(healthPermissionReader.getSystemHealthPermissions())
            .thenReturn(
                listOf(readHeartRatePermission.toString(), readSkinTemperaturePermission.toString())
            )
        whenever(healthPermissionReader.maybeFilterOutAdditionalIfNotValid(any()))
            .thenCallRealMethod()
        loadAppPermissionsStatusUseCase =
            LoadAppPermissionsStatusUseCase(
                getGrantedHealthPermissionsUseCase,
                healthPermissionReader,
                Dispatchers.Main,
            )
        appPermissionViewModel =
            AppPermissionViewModel(
                getApplicationContext(),
                appInfoReader,
                loadAppPermissionsStatusUseCase,
                grantPermissionsUseCase,
                revokePermissionStatusUseCase,
                grantHealthPermissionsUseCase,
                revokeHealthPermissionsUseCase,
                revokeAllHealthPermissionsUseCase,
                deleteAppDataUseCase,
                loadAccessDateUseCase,
                getGrantedHealthPermissionsUseCase,
                loadExerciseRoutePermissionUseCase,
                healthPermissionReader,
                deviceUtils,
                Dispatchers.Main,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsCorrectAccessDate() {
        val accessDate = NOW
        whenever(loadAccessDateUseCase.invoke(TEST_APP_PACKAGE_NAME)).thenReturn(accessDate)
        val result = appPermissionViewModel.loadAccessDate(TEST_APP_PACKAGE_NAME)
        assertThat(result).isEqualTo(accessDate)
    }

    @Test
    fun whenPackageSupported_fitnessOnly_loadAllPermissions() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        val atLeastOneFitnessPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneMedicalPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneHealthPermissionGrantedObserver = TestObserver<Boolean>()
        appPermissionViewModel.atLeastOneFitnessPermissionGranted.observeForever(
            atLeastOneFitnessPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneMedicalPermissionGranted.observeForever(
            atLeastOneMedicalPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneHealthPermissionGranted.observeForever(
            atLeastOneHealthPermissionGrantedObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        val atLeastOneFitnessPermissionGrantedResult =
            atLeastOneFitnessPermissionGrantedObserver.getLastValue()
        val atLeastOneMedicalPermissionGrantedResult =
            atLeastOneMedicalPermissionGrantedObserver.getLastValue()
        val atLeastOneHealthPermissionGrantedResult =
            atLeastOneHealthPermissionGrantedObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))
        assertThat(medicalPermissionsResult).containsExactlyElementsIn(listOf<MedicalPermission>())
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf<MedicalPermission>())
        assertThat(atLeastOneFitnessPermissionGrantedResult).isTrue()
        assertThat(atLeastOneMedicalPermissionGrantedResult).isFalse()
        assertThat(atLeastOneHealthPermissionGrantedResult).isTrue()
    }

    @Test
    fun whenPackageSupported_fitnessAndMedical_loadAllPermissions() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        val atLeastOneFitnessPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneMedicalPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneHealthPermissionGrantedObserver = TestObserver<Boolean>()
        appPermissionViewModel.atLeastOneFitnessPermissionGranted.observeForever(
            atLeastOneFitnessPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneMedicalPermissionGranted.observeForever(
            atLeastOneMedicalPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneHealthPermissionGranted.observeForever(
            atLeastOneHealthPermissionGrantedObserver
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        val atLeastOneFitnessPermissionGrantedResult =
            atLeastOneFitnessPermissionGrantedObserver.getLastValue()
        val atLeastOneMedicalPermissionGrantedResult =
            atLeastOneMedicalPermissionGrantedObserver.getLastValue()
        val atLeastOneHealthPermissionGrantedResult =
            atLeastOneHealthPermissionGrantedObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization))

        assertThat(atLeastOneFitnessPermissionGrantedResult).isTrue()
        assertThat(atLeastOneMedicalPermissionGrantedResult).isTrue()
        assertThat(atLeastOneHealthPermissionGrantedResult).isTrue()
    }

    @Test
    fun whenPackageSupported_medicalOnly_loadAllPermissions() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(listOf(readImmunization.toString(), writeMedicalData.toString()))
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeMedicalData.toString()),
        )
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        val atLeastOneFitnessPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneMedicalPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneHealthPermissionGrantedObserver = TestObserver<Boolean>()
        appPermissionViewModel.atLeastOneFitnessPermissionGranted.observeForever(
            atLeastOneFitnessPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneMedicalPermissionGranted.observeForever(
            atLeastOneMedicalPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneHealthPermissionGranted.observeForever(
            atLeastOneHealthPermissionGrantedObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        val atLeastOneFitnessPermissionGrantedResult =
            atLeastOneFitnessPermissionGrantedObserver.getLastValue()
        val atLeastOneMedicalPermissionGrantedResult =
            atLeastOneMedicalPermissionGrantedObserver.getLastValue()
        val atLeastOneHealthPermissionGrantedResult =
            atLeastOneHealthPermissionGrantedObserver.getLastValue()

        assertThat(fitnessPermissionsResult).containsExactlyElementsIn(listOf<FitnessPermission>())
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf<FitnessPermission>())
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(writeMedicalData))

        assertThat(atLeastOneFitnessPermissionGrantedResult).isFalse()
        assertThat(atLeastOneMedicalPermissionGrantedResult).isTrue()
        assertThat(atLeastOneHealthPermissionGrantedResult).isTrue()
    }

    @Test
    fun whenPackageSupported_hardwareOnlySupportsPermissions_loadOnlySystemPermissions() = runTest {
        whenever(deviceUtils.doesHardwareOnlySupportPermissions(any())).thenReturn(true)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readHeartRatePermission.toString(),
                    readSkinTemperaturePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readAllergies.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readHeartRatePermission.toString(), readDataInBackgroundPermission.toString()),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        val atLeastOneFitnessPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneMedicalPermissionGrantedObserver = TestObserver<Boolean>()
        val atLeastOneHealthPermissionGrantedObserver = TestObserver<Boolean>()
        appPermissionViewModel.atLeastOneFitnessPermissionGranted.observeForever(
            atLeastOneFitnessPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneMedicalPermissionGranted.observeForever(
            atLeastOneMedicalPermissionGrantedObserver
        )
        appPermissionViewModel.atLeastOneHealthPermissionGranted.observeForever(
            atLeastOneHealthPermissionGrantedObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()

        val atLeastOneFitnessPermissionGrantedResult =
            atLeastOneFitnessPermissionGrantedObserver.getLastValue()
        val atLeastOneMedicalPermissionGrantedResult =
            atLeastOneMedicalPermissionGrantedObserver.getLastValue()
        val atLeastOneHealthPermissionGrantedResult =
            atLeastOneHealthPermissionGrantedObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(readHeartRatePermission, readSkinTemperaturePermission)
            )
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readHeartRatePermission))
        assertThat(grantedAdditionalPermissionsResult)
            .containsExactlyElementsIn(setOf(readDataInBackgroundPermission))
        assertThat(medicalPermissionsResult).containsExactlyElementsIn(listOf<MedicalPermission>())
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf<MedicalPermission>())

        assertThat(atLeastOneFitnessPermissionGrantedResult).isTrue()
        assertThat(atLeastOneMedicalPermissionGrantedResult).isFalse()
        assertThat(atLeastOneHealthPermissionGrantedResult).isTrue()
    }

    @Test
    fun whenPackageNotSupported_fitnessOnly_loadOnlyGrantedPermissions() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString()),
        )
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionResult)
            .containsExactlyElementsIn(listOf(readExercisePermission))
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(medicalPermissionResult).containsExactlyElementsIn(listOf<MedicalPermission>())
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf<MedicalPermission>())
    }

    @Test
    fun whenPackageNotSupported_medicalOnly_loadOnlyGrantedPermissions() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(listOf(writeMedicalData.toString(), readImmunization.toString()))
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeMedicalData.toString()),
        )
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionResult).containsExactlyElementsIn(listOf<FitnessPermission>())
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf<FitnessPermission>())
        assertThat(medicalPermissionResult).containsExactlyElementsIn(listOf(writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(writeMedicalData))
    }

    @Test
    fun whenPackageNotSupported_fitnessAndMedical_loadOnlyGrantedPermissions() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    readImmunization.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString(), writeMedicalData.toString()),
        )
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionResult)
            .containsExactlyElementsIn(listOf(readExercisePermission))
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(medicalPermissionResult).containsExactlyElementsIn(listOf(writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(writeMedicalData))
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    fun whenPackageNotSupported_wearReturnsOnlySystemPermissions_loadOnlyGrantedPermissions() =
        runTest {
            whenever(deviceUtils.doesHardwareOnlySupportPermissions(any())).thenReturn(true)
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readHeartRatePermission.toString(),
                        readNutritionPermission.toString(),
                        readImmunization.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        writeMedicalData.toString(),
                        readDataInBackgroundPermission.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readHeartRatePermission.toString(),
                    writeDistancePermission.toString(),
                    readImmunization.toString(),
                    readDataInBackgroundPermission.toString(),
                ),
            )
            val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedFitnessPermissionsObserver
            )
            appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedMedicalPermissionsObserver
            )
            val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
            appPermissionViewModel.grantedAdditionalPermissions.observeForever(
                grantedAdditionalPermissionsObserver
            )
            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val fitnessPermissionResult = fitnessPermissionsObserver.getLastValue()
            val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
            val medicalPermissionResult = medicalPermissionsObserver.getLastValue()
            val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()
            val grantedAdditionalPermissionsResult =
                grantedAdditionalPermissionsObserver.getLastValue()

            assertThat(fitnessPermissionResult)
                .containsExactlyElementsIn(listOf(readHeartRatePermission))
            assertThat(grantedFitnessPermissionsResult)
                .containsExactlyElementsIn(setOf(readHeartRatePermission))
            assertThat(grantedAdditionalPermissionsResult)
                .containsExactlyElementsIn(listOf(readDataInBackgroundPermission))
            assertThat(medicalPermissionResult)
                .containsExactlyElementsIn(listOf<MedicalPermission>())
            assertThat(grantedMedicalPermissionsResult)
                .containsExactlyElementsIn(setOf<MedicalPermission>())
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_grant_whenSuccessful_returnsTrue() = runTest {
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        val result =
            appPermissionViewModel.updatePermission(
                TEST_APP_PACKAGE_NAME,
                readExercisePermission,
                true,
            )
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_grant_whenAllSuccessful_returnsTrue() = runTest {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(listOf(readExercisePermission.toString()))
        grantHealthPermissionsUseCase.updateGrantedPermissions(
            listOf(readExercisePermission.toString())
        )
        getGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf())

        assertPermissions(
            declaredFitness = listOf(readExercisePermission),
            grantedPreUpdateFitness = emptyList(),
            grantedPostUpdateFitness = listOf(readExercisePermission),
        ) {
            val result =
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission),
                    true,
                )
            assertThat(result).isTrue()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_grant_whenUnsuccessful_returnsFalse() = runTest {
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        whenever(grantPermissionsUseCase.invoke(any(), any())).thenThrow(RuntimeException("Error!"))
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        val result =
            appPermissionViewModel.updatePermission(
                TEST_APP_PACKAGE_NAME,
                readExercisePermission,
                true,
            )
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue()).isEmpty()
        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_grant_whenAnyUnsuccessful_returnsFalse() = runTest {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(listOf(readExercisePermission.toString()))
        grantHealthPermissionsUseCase.updateGrantedPermissions(listOf())

        assertPermissions(
            declaredFitness = listOf(readExercisePermission),
            grantedPreUpdateFitness = emptyList(),
            grantedPostUpdateFitness = emptyList(),
        ) {
            val result =
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission),
                    true,
                )
            assertThat(result).isFalse()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_whenUseCaseFails_returnsFalse() = runTest {
        val readExercisePermission =
            FitnessPermission(FitnessPermissionType.EXERCISE, PermissionsAccessType.READ)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(listOf(readExercisePermission.toString()))
        grantHealthPermissionsUseCase.setForceFail(true)

        assertPermissions(
            declaredFitness = listOf(readExercisePermission),
            grantedPreUpdateFitness = emptyList(),
            grantedPostUpdateFitness = emptyList(),
        ) {
            val result =
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission),
                    true,
                )
            assertThat(result).isFalse()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateAdditionalPermissions_grant_whenAllSuccessful_returnsTrue() = runTest {
        val readStepsPermission = fromPermissionString(READ_STEPS)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn((getAllAdditionalPermissions() + readStepsPermission).map { it.toString() })
        grantHealthPermissionsUseCase.updateGrantedPermissions(
            getAllAdditionalPermissions().map { it.toString() }
        )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readStepsPermission.toString()),
        )

        assertPermissions(
            declaredFitness = listOf(readStepsPermission),
            grantedPreUpdateFitness = listOf(readStepsPermission),
            grantedPostUpdateFitness = listOf(readStepsPermission),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = emptyList(),
            grantedPostUpdateAdditional = getAllAdditionalPermissions(),
        ) {
            val result =
                appPermissionViewModel.updateAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    getAllAdditionalPermissions(),
                    true,
                )
            assertThat(result).isTrue()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateAdditionalPermissions_grant_whenAnyUnsuccessful_returnsFalse() = runTest {
        val readStepsPermission = fromPermissionString(READ_STEPS)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn((getAllAdditionalPermissions() + readStepsPermission).map { it.toString() })
        grantHealthPermissionsUseCase.updateGrantedPermissions(
            listOf(readHistoryDataPermission.toString())
        )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readStepsPermission.toString()),
        )

        assertPermissions(
            declaredFitness = listOf(readStepsPermission),
            grantedPreUpdateFitness = listOf(readStepsPermission),
            grantedPostUpdateFitness = listOf(readStepsPermission),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = emptyList(),
            grantedPostUpdateAdditional = listOf(readHistoryDataPermission),
        ) {
            val result =
                appPermissionViewModel.updateAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    getAllAdditionalPermissions(),
                    true,
                )
            assertThat(result).isFalse()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateAdditionalPermissions_revoke_whenAllSuccessful_returnsTrue() = runTest {
        val readStepsPermission = fromPermissionString(READ_STEPS)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn((getAllAdditionalPermissions() + readStepsPermission).map { it.toString() })
        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getAllAdditionalPermissions().map { it.toString() }
        )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readStepsPermission.toString(),
                readExerciseRoutesPermission.additionalPermission,
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
            ),
        )

        assertPermissions(
            declaredFitness = listOf(readStepsPermission),
            grantedPreUpdateFitness = listOf(readStepsPermission),
            grantedPostUpdateFitness = listOf(readStepsPermission),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = getAllAdditionalPermissions(),
            grantedPostUpdateAdditional = emptyList(),
        ) {
            val result =
                appPermissionViewModel.updateAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    getAllAdditionalPermissions(),
                    false,
                )
            assertThat(result).isTrue()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateAdditionalPermissions_deny_whenAnyUnsuccessful_returnsFalse() = runTest {
        val readStepsPermission = fromPermissionString(READ_STEPS)
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn((getAllAdditionalPermissions() + readStepsPermission).map { it.toString() })

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            listOf(readHistoryDataPermission.toString())
        )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readStepsPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
            ),
        )

        assertPermissions(
            declaredFitness = listOf(readStepsPermission),
            grantedPreUpdateFitness = listOf(readStepsPermission),
            grantedPostUpdateFitness = listOf(readStepsPermission),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = getAllAdditionalPermissions(),
            grantedPostUpdateAdditional = listOf(readDataInBackgroundPermission),
        ) {
            val result =
                appPermissionViewModel.updateAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    getAllAdditionalPermissions(),
                    false,
                )
            assertThat(result).isFalse()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_deny_whenSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()
        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

        val result =
            appPermissionViewModel.updatePermission(
                TEST_APP_PACKAGE_NAME,
                writeDistancePermission,
                false,
            )
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_deny_whenAllSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            listOf(writeDistancePermission.toString())
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission),
        ) {
            val result =
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(writeDistancePermission),
                    false,
                )
            assertThat(result).isTrue()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_deny_whenAnyUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()
        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            listOf(writeDistancePermission.toString())
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission),
        ) {
            val result =
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(writeDistancePermission, readExercisePermission),
                    false,
                )
            assertThat(result).isFalse()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_denyLastReadFitnessPermission_noReadMedicalGranted_updatesAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedPermissionsObserver
            )
            val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
            appPermissionViewModel.grantedAdditionalPermissions.observeForever(
                grantedAdditionalPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val appPermissionsResult = appPermissionsObserver.getLastValue()
            val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

            assertThat(appPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeSleepPermission,
                        writeDistancePermission,
                    )
                )
            assertThat(grantedPermissionsResult)
                .containsExactlyElementsIn(setOf(readNutritionPermission, writeDistancePermission))

            val result =
                appPermissionViewModel.updatePermission(
                    TEST_APP_PACKAGE_NAME,
                    readNutritionPermission,
                    false,
                )
            advanceUntilIdle()

            assertThat(result).isTrue()
            assertThat(grantedPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeDistancePermission))
            assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_denyLastRead_noReadMedicalGranted_updatesAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesIncludingER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )
            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readNutritionPermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                )
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readNutritionPermission, writeDistancePermission),
                grantedPostUpdateFitness = listOf(writeDistancePermission),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = listOf(writeMedicalData),
                grantedPostUpdateMedical = listOf(writeMedicalData),
                declaredAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPostUpdateAdditional = listOf(),
            ) {
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readNutritionPermission),
                    false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_denyLastReadFitnessPermission_noReadMedicalGranted_skipsERIfAlreadyAskEveryTime() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val appPermissionsResult = appPermissionsObserver.getLastValue()
            val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

            assertThat(appPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeSleepPermission,
                        writeDistancePermission,
                    )
                )
            assertThat(grantedPermissionsResult)
                .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

            val result =
                appPermissionViewModel.updatePermission(
                    TEST_APP_PACKAGE_NAME,
                    readExercisePermission,
                    false,
                )
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeDistancePermission))
            assertThat(result).isTrue()
            verify(revokePermissionStatusUseCase, times(0))
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_denyLastRead_noReadMedicalGranted_skipsERIfAlreadyAskEveryTime() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readExercisePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                )
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
                grantedPostUpdateFitness = listOf(writeDistancePermission),
                declaredMedical = listOf(writeMedicalData),
                grantedPreUpdateMedical = listOf(writeMedicalData),
                grantedPostUpdateMedical = listOf(writeMedicalData),
                declaredAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional = getAllAdditionalPermissions(),
                grantedPostUpdateAdditional = listOf(),
            ) {
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission),
                    false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_denyLastReadFitnessPermission_withMedicalGranted_doesNotUpdateAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val appPermissionsResult = appPermissionsObserver.getLastValue()
            val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

            assertThat(appPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeSleepPermission,
                        writeDistancePermission,
                    )
                )
            assertThat(grantedPermissionsResult)
                .containsExactlyElementsIn(setOf(readNutritionPermission, writeDistancePermission))

            val result =
                appPermissionViewModel.updatePermission(
                    TEST_APP_PACKAGE_NAME,
                    readNutritionPermission,
                    false,
                )
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeDistancePermission))
            assertThat(result).isTrue()
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.additionalPermission)
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateFitnessPermissions_denyLastRead_withMedicalGranted_doesNotUpdateAdditional() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesIncludingER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readNutritionPermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readNutritionPermission, writeDistancePermission),
                grantedPostUpdateFitness = listOf(writeDistancePermission),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = getAllMedicalPermissions(),
                grantedPostUpdateMedical = getAllMedicalPermissions(),
                declaredAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPostUpdateAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
            ) {
                appPermissionViewModel.updateFitnessPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readNutritionPermission),
                    false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_denyLastReadMedicalPermission_noReadFitnessGranted_updatesAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val appPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.medicalPermissions.observeForever(appPermissionsObserver)
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val appPermissionsResult = appPermissionsObserver.getLastValue()
            val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

            assertThat(appPermissionsResult)
                .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
            assertThat(grantedPermissionsResult)
                .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

            val result =
                appPermissionViewModel.updatePermission(
                    TEST_APP_PACKAGE_NAME,
                    readImmunization,
                    false,
                )
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeMedicalData))
            assertThat(result).isTrue()
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.additionalPermission)
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateMedicalPermissions_denyLastRead_noReadFitnessGranted_updatesAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesIncludingER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readImmunization.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                )
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(writeSleepPermission),
                grantedPostUpdateFitness = listOf(writeSleepPermission),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = getAllMedicalPermissions(),
                grantedPostUpdateMedical = listOf(writeMedicalData),
                declaredAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional = getAllAdditionalPermissions(),
                grantedPostUpdateAdditional = listOf(),
            ) {
                appPermissionViewModel.updateMedicalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readImmunization),
                    false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_denyLastReadMedicalPermission_withFitnessGranted_doesNotUpdateAdditionalPermissions() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val appPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.medicalPermissions.observeForever(appPermissionsObserver)
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val appPermissionsResult = appPermissionsObserver.getLastValue()
            val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

            assertThat(appPermissionsResult)
                .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
            assertThat(grantedPermissionsResult)
                .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

            val result =
                appPermissionViewModel.updatePermission(
                    TEST_APP_PACKAGE_NAME,
                    readImmunization,
                    false,
                )
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeMedicalData))
            assertThat(result).isTrue()
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.additionalPermission)
            verify(revokePermissionStatusUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateMedicalPermissions_denyLastRead_withFitnessGranted_doesNotUpdateAdditional() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesIncludingER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readImmunization.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                )
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
                grantedPostUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = getAllMedicalPermissions(),
                grantedPostUpdateMedical = listOf(writeMedicalData),
                declaredAdditional =
                    getAllAdditionalPermissions() + listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional = getAllAdditionalPermissions(),
                grantedPostUpdateAdditional = getAllAdditionalPermissions(),
            ) {
                appPermissionViewModel.updateMedicalPermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readImmunization),
                    false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_deny_whenUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

        whenever(grantPermissionsUseCase.invoke(any(), any())).thenThrow(RuntimeException("Error!"))
        val result =
            appPermissionViewModel.updatePermission(
                TEST_APP_PACKAGE_NAME,
                readExercisePermission,
                true,
            )
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))
        assertThat(result).isFalse()
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_whenSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()

        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

        val result = appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(
                setOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitness_whenAllSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(
            getAllFitnessPermissions().map { it.toString() }
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
            grantedPostUpdateFitness = getAllFitnessPermissions(),
        ) {
            val result = appPermissionViewModel.grantAllFitness(TEST_APP_PACKAGE_NAME)
            assertThat(result).isTrue()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_whenSuccessful_noChangeInMedicalPermissions() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization))

        val result = appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization))
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitness_whenAllSuccessful_noChangeInMedical() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(
            listOf(
                readExercisePermission.toString(),
                readNutritionPermission.toString(),
                readImmunization.toString(),
                writeSleepPermission.toString(),
                writeDistancePermission.toString(),
                writeMedicalData.toString(),
            )
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission),
            grantedPostUpdateFitness = getAllFitnessPermissions(),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization),
            grantedPostUpdateMedical = listOf(readImmunization),
        ) {
            appPermissionViewModel.grantAllFitness(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_whenUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()
        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()
        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

        whenever(grantPermissionsUseCase.invoke(any(), any())).thenThrow(RuntimeException("Error!"))
        val result = appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))
        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitness_whenAnyUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(emptyList())

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
        ) {
            val result = appPermissionViewModel.grantAllFitness(TEST_APP_PACKAGE_NAME)
            assertThat(result).isFalse()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_whenUnsuccessful_noChangeInMedicalPermission() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization))

        whenever(grantPermissionsUseCase.invoke(any(), any())).thenThrow(RuntimeException("Error!"))
        val result = appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization))
        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitness_whenAnyUnsuccessful_noChangeInMedical() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(
            getAllMedicalPermissions().map { it.toString() }
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization),
            grantedPostUpdateMedical = listOf(readImmunization),
        ) {
            appPermissionViewModel.grantAllFitness(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedicalPermissions_whenSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization))

        val result = appPermissionViewModel.grantAllMedicalPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedFitnessPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedical_whenAllSuccessful_returnsTrue() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(
            getAllMedicalPermissions().map { it.toString() }
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization),
            grantedPostUpdateMedical = getAllMedicalPermissions(),
        ) {
            val result = appPermissionViewModel.grantAllMedical(TEST_APP_PACKAGE_NAME)
            assertThat(result).isTrue()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedicalPermissions_whenUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization))

        whenever(grantPermissionsUseCase.invoke(any(), any())).thenThrow(RuntimeException("Error!"))
        val result = appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission))
        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization))
        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedical_whenAnyUnsuccessful_returnsFalse() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()

        grantHealthPermissionsUseCase.updateGrantedPermissions(listOf(readImmunization.toString()))

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission),
            grantedPostUpdateFitness = listOf(readExercisePermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization),
            grantedPostUpdateMedical = listOf(readImmunization),
        ) {
            val result = appPermissionViewModel.grantAllMedical(TEST_APP_PACKAGE_NAME)
            assertThat(result).isFalse()
        }
    }

    @Test
    @Ignore("b/379884589")
    fun revokeAllPermissions_fitnessOnly_revokesFitness() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()
        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedPermissionsResult = grantedPermissionsObserver.getLastValue()
        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeDistancePermission))

        val result = appPermissionViewModel.revokeAllHealthPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()
        assertThat(grantedPermissionsObserver.getLastValue()).isEmpty()
        assertThat(result).isTrue()
    }

    @Test
    @Ignore("b/379884589")
    fun revokeAllPermissions_fitnessAndAdditional_revokesFitnessAndAdditional() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    readExerciseRoutesPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
            ),
        )

        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
            )
        )

        val appPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(appPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val appPermissionsResult = appPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        assertThat(appPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(grantedAdditionalPermissionsResult)
            .containsExactlyElementsIn(
                setOf(readDataInBackgroundPermission, readHistoryDataPermission)
            )
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(writeSleepPermission))

        val result = appPermissionViewModel.revokeAllHealthPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(result).isTrue()
    }

    @Test
    @Ignore("b/379884589")
    fun revokeAllPermissions_fitnessAndMedical_revokesFitnessAndMedical() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))

        assertThat(grantedAdditionalPermissionsResult).isEmpty()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result = appPermissionViewModel.revokeAllHealthPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(result).isTrue()
    }

    @Test
    @Ignore("b/379884589")
    fun revokeAllPermissions_fitnessAndMedicalAndAdditional_revokesFitnessAndMedicalAndAdditional() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeSleepPermission.toString(),
                    readExerciseRoutesPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
            val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
            appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
            appPermissionViewModel.grantedAdditionalPermissions.observeForever(
                grantedAdditionalPermissionsObserver
            )
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedFitnessPermissionsObserver
            )
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedMedicalPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
            val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
            val grantedAdditionalPermissionsResult =
                grantedAdditionalPermissionsObserver.getLastValue()
            val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
            val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

            assertThat(fitnessPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeSleepPermission,
                        writeDistancePermission,
                    )
                )
            assertThat(medicalPermissionsResult)
                .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))

            assertThat(grantedAdditionalPermissionsResult)
                .containsExactlyElementsIn(
                    setOf(
                        readExerciseRoutesPermission,
                        readDataInBackgroundPermission,
                        readHistoryDataPermission,
                    )
                )

            assertThat(grantedFitnessPermissionsResult)
                .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
            assertThat(grantedMedicalPermissionsResult)
                .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

            val result = appPermissionViewModel.revokeAllHealthPermissions(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()
            assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
            assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
            assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
            assertThat(result).isTrue()
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_fitnessDeclaredOnly_revokesFitnessOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString(), writeSleepPermission.toString()),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(medicalPermissionsResult).isEmpty()

        assertThat(grantedAdditionalPermissionsResult).isEmpty()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult).isEmpty()

        val result =
            appPermissionViewModel.revokeAllFitnessAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        // we revoke all declared permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readExercisePermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readNutritionPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeSleepPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeDistancePermission.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_fitnessDeclaredOnly_revokesFitnessOnly_withReaderImprovements() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getAllFitnessPermissions().map { it.toString() })
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString(), writeSleepPermission.toString()),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getPermissionsFromAllCategoriesIncludingER()
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeSleepPermission),
            grantedPostUpdateFitness = emptyList(),
        ) {
            appPermissionViewModel.revokeAllFitnessAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_fitnessAndMedicalGranted_revokesFitnessOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(
                    readExercisePermission,
                    readNutritionPermission,
                    writeSleepPermission,
                    writeDistancePermission,
                )
            )
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))

        assertThat(grantedAdditionalPermissionsResult).isEmpty()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result =
            appPermissionViewModel.revokeAllFitnessAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        // we revoke all declared permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readExercisePermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readNutritionPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeSleepPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeDistancePermission.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_fitnessAndMedicalGranted_revokesFitnessOnly_withReaderImprovements() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    (getAllFitnessPermissions() + getAllMedicalPermissions()).map { it.toString() }
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeSleepPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                getPermissionsFromAllCategoriesIncludingER()
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeSleepPermission),
                grantedPostUpdateFitness = emptyList(),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = getAllMedicalPermissions(),
                grantedPostUpdateMedical = getAllMedicalPermissions(),
            ) {
                appPermissionViewModel.revokeAllFitnessAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_allCategories_medicalReadGranted_revokesFitnessOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getPermissionsFromAllCategoriesWithoutER())
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult).containsExactlyElementsIn(getAllFitnessPermissions())
        assertThat(medicalPermissionsResult).containsExactlyElementsIn(getAllMedicalPermissions())

        assertThat(grantedAdditionalPermissionsResult)
            .containsExactlyElementsIn(
                setOf(readDataInBackgroundPermission, readHistoryDataPermission)
            )

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result =
            appPermissionViewModel.revokeAllFitnessAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))
        assertThat(grantedAdditionalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(
                setOf(readDataInBackgroundPermission, readHistoryDataPermission)
            )
        // we revoke all declared fitness permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readExercisePermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readNutritionPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeSleepPermission.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeDistancePermission.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_all_medicalReadGranted_revokesFitnessOnly_withReaderImprovements() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesWithoutER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(readExercisePermission.toString(), writeSleepPermission.toString()) +
                    getAllMedicalPermissions().map { it.toString() } +
                    getAllAdditionalPermissions().map { it.toString() }
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeSleepPermission),
                grantedPostUpdateFitness = emptyList(),
                declaredMedical = getAllMedicalPermissions(),
                grantedPreUpdateMedical = listOf(readImmunization, writeMedicalData),
                grantedPostUpdateMedical = listOf(readImmunization, writeMedicalData),
                declaredAdditional = getAllAdditionalPermissions(),
                grantedPreUpdateAdditional = getAllAdditionalPermissions(),
                grantedPostUpdateAdditional = getAllAdditionalPermissions(),
            ) {
                appPermissionViewModel.revokeAllFitnessAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_allCategories_readMedicalNotGranted_revokesFitnessAndAdditional() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(getPermissionsFromAllCategoriesWithoutER())
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
            val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
            appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
            appPermissionViewModel.grantedAdditionalPermissions.observeForever(
                grantedAdditionalPermissionsObserver
            )
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedFitnessPermissionsObserver
            )
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedMedicalPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
            val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
            val grantedAdditionalPermissionsResult =
                grantedAdditionalPermissionsObserver.getLastValue()
            val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
            val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

            assertThat(fitnessPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeSleepPermission,
                        writeDistancePermission,
                    )
                )
            assertThat(medicalPermissionsResult)
                .containsExactlyElementsIn(listOf(readImmunization, writeMedicalData))

            assertThat(grantedAdditionalPermissionsResult)
                .containsExactlyElementsIn(
                    setOf(readDataInBackgroundPermission, readHistoryDataPermission)
                )

            assertThat(grantedFitnessPermissionsResult)
                .containsExactlyElementsIn(setOf(readExercisePermission, writeSleepPermission))
            assertThat(grantedMedicalPermissionsResult)
                .containsExactlyElementsIn(setOf(writeMedicalData))

            val result =
                appPermissionViewModel.revokeAllFitnessAndMaybeAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME
                )
            advanceUntilIdle()
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, writeDistancePermission.toString())
            assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
            assertThat(grantedMedicalPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeMedicalData))
            assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
            // we revoke all declared fitness permissions
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readExercisePermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readNutritionPermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, writeSleepPermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, writeDistancePermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.toString())
            verifyNoMoreInteractions(revokePermissionStatusUseCase)
            assertThat(result).isTrue()
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllFitness_all_readMedicalNotGranted_revokesFitnessAndAdditional() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getPermissionsFromAllCategoriesWithoutER())
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            listOf(readExercisePermission.toString(), writeSleepPermission.toString()) +
                getAllMedicalPermissions().map { it.toString() } +
                getAllAdditionalPermissions().map { it.toString() }
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readExercisePermission, writeSleepPermission),
            grantedPostUpdateFitness = emptyList(),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(writeMedicalData),
            grantedPostUpdateMedical = listOf(writeMedicalData),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = getAllAdditionalPermissions(),
            grantedPostUpdateAdditional = emptyList(),
        ) {
            appPermissionViewModel.revokeAllFitnessAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_medicalDeclaredOnly_revokesMedicalOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readAllergies.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readImmunization.toString(), writeMedicalData.toString()),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult).isEmpty()
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readAllergies, readImmunization, writeMedicalData))

        assertThat(grantedAdditionalPermissionsResult).isEmpty()

        assertThat(grantedFitnessPermissionsResult).isEmpty()
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result =
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        // we revoke all declared medical permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readAllergies.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readImmunization.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeMedicalData.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_medicalDeclaredOnly_revokesMedicalOnly_withReaderImprovements() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getAllMedicalPermissions().map { it.toString() })
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readImmunization.toString(), writeMedicalData.toString()),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getPermissionsFromAllCategoriesIncludingER()
        )

        assertPermissions(
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization, writeMedicalData),
            grantedPostUpdateMedical = emptyList(),
        ) {
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_fitnessAndMedical_revokesMedicalOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readAllergies.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(listOf(readNutritionPermission, writeSleepPermission))
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readAllergies, readImmunization, writeMedicalData))

        assertThat(grantedAdditionalPermissionsResult).isEmpty()

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readNutritionPermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result =
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readNutritionPermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
        // we revoke all declared medical permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readAllergies.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readImmunization.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeMedicalData.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_fitnessAndMedical_revokesMedicalOnly_withReaderImprovements() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                (getAllFitnessPermissions() + getAllMedicalPermissions()).map { it.toString() }
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getPermissionsFromAllCategoriesIncludingER()
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
            grantedPostUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization, writeMedicalData),
            grantedPostUpdateMedical = emptyList(),
        ) {
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_allCategories_fitnessGranted_revokesMedicalOnly() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readExerciseRoutesPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readAllergies.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
                readDataInBackgroundPermission.toString(),
                readHistoryDataPermission.toString(),
            ),
        )

        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult)
            .containsExactlyElementsIn(
                listOf(readExercisePermission, readNutritionPermission, writeSleepPermission)
            )
        assertThat(medicalPermissionsResult)
            .containsExactlyElementsIn(listOf(readAllergies, readImmunization, writeMedicalData))

        assertThat(grantedAdditionalPermissionsResult)
            .containsExactlyElementsIn(
                setOf(readDataInBackgroundPermission, readHistoryDataPermission)
            )

        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(setOf(readNutritionPermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

        val result =
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditionalPermissions(
                TEST_APP_PACKAGE_NAME
            )
        advanceUntilIdle()
        assertThat(grantedFitnessPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(setOf(readNutritionPermission, writeSleepPermission))
        assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
        assertThat(grantedAdditionalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(
                setOf(readDataInBackgroundPermission, readHistoryDataPermission)
            )
        // we revoke all declared medical permissions
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readAllergies.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, readImmunization.toString())
        verify(revokePermissionStatusUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, writeMedicalData.toString())
        verifyNoMoreInteractions(revokePermissionStatusUseCase)
        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_all_fitnessGranted_revokesMedicalOnly_withReaderImprovements() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getPermissionsFromAllCategoriesWithoutER())
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
                readDataInBackgroundPermission.toString(),
                readHistoryDataPermission.toString(),
            ),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getPermissionsFromAllCategoriesIncludingER()
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
            grantedPostUpdateFitness = listOf(readNutritionPermission, writeSleepPermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization, writeMedicalData),
            grantedPostUpdateMedical = emptyList(),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = getAllAdditionalPermissions(),
            grantedPostUpdateAdditional = getAllAdditionalPermissions(),
        ) {
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_allCategories_fitnessReadNotGranted_revokesMedicalAndAdditional() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        readExerciseRoutesPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        readAllergies.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    writeSleepPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                ),
            )

            val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
            val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
            val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()
            val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()
            appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
            appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
            appPermissionViewModel.grantedAdditionalPermissions.observeForever(
                grantedAdditionalPermissionsObserver
            )
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedFitnessPermissionsObserver
            )
            appPermissionViewModel.grantedMedicalPermissions.observeForever(
                grantedMedicalPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
            val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
            val grantedAdditionalPermissionsResult =
                grantedAdditionalPermissionsObserver.getLastValue()
            val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()
            val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

            assertThat(fitnessPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(readExercisePermission, readNutritionPermission, writeSleepPermission)
                )
            assertThat(medicalPermissionsResult)
                .containsExactlyElementsIn(
                    listOf(readAllergies, readImmunization, writeMedicalData)
                )

            assertThat(grantedAdditionalPermissionsResult)
                .containsExactlyElementsIn(
                    setOf(readDataInBackgroundPermission, readHistoryDataPermission)
                )

            assertThat(grantedFitnessPermissionsResult)
                .containsExactlyElementsIn(setOf(writeSleepPermission))
            assertThat(grantedMedicalPermissionsResult)
                .containsExactlyElementsIn(setOf(readImmunization, writeMedicalData))

            val result =
                appPermissionViewModel.revokeAllMedicalAndMaybeAdditionalPermissions(
                    TEST_APP_PACKAGE_NAME
                )
            advanceUntilIdle()
            assertThat(grantedFitnessPermissionsObserver.getLastValue())
                .containsExactlyElementsIn(setOf(writeSleepPermission))
            assertThat(grantedMedicalPermissionsObserver.getLastValue()).isEmpty()
            assertThat(grantedAdditionalPermissionsObserver.getLastValue()).isEmpty()
            // we revoke all declared medical permissions
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readAllergies.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readImmunization.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, writeMedicalData.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readDataInBackgroundPermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readHistoryDataPermission.toString())
            verifyNoMoreInteractions(revokePermissionStatusUseCase)
            assertThat(result).isTrue()
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun revokeAllMedical_all_fitnessReadNotGranted_revokesMedicalAndAdditional() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getPermissionsFromAllCategoriesWithoutER())
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
                readDataInBackgroundPermission.toString(),
                readHistoryDataPermission.toString(),
            ),
        )

        revokeHealthPermissionsUseCase.updateRevokedPermissions(
            getPermissionsFromAllCategoriesIncludingER()
        )

        assertPermissions(
            declaredFitness = getAllFitnessPermissions(),
            grantedPreUpdateFitness = listOf(writeSleepPermission),
            grantedPostUpdateFitness = listOf(writeSleepPermission),
            declaredMedical = getAllMedicalPermissions(),
            grantedPreUpdateMedical = listOf(readImmunization, writeMedicalData),
            grantedPostUpdateMedical = emptyList(),
            declaredAdditional = getAllAdditionalPermissions(),
            grantedPreUpdateAdditional = getAllAdditionalPermissions(),
            grantedPostUpdateAdditional = emptyList(),
        ) {
            appPermissionViewModel.revokeAllMedicalAndMaybeAdditional(TEST_APP_PACKAGE_NAME)
        }
    }

    // TODO (b/376085889) unignore when we can mock suspend functions
    @Test
    @Ignore
    fun deleteAppData_invokesUseCaseWithCorrectFilter() = runTest {
        appPermissionViewModel.deleteAppData(TEST_APP_PACKAGE_NAME, TEST_APP_NAME)
        advanceUntilIdle()

        verify(deleteAppDataUseCase).invoke(appDataCaptor.capture())
    }

    @Test
    fun shouldNavigateToFragment_whenPackageNameSupported_returnsTrue() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf())

        advanceUntilIdle()

        assertThat(
                appPermissionViewModel.shouldNavigateToAppPermissionsFragment(TEST_APP_PACKAGE_NAME)
            )
            .isTrue()
    }

    @Test
    fun shouldNavigateToFragment_whenAnyPermissionGranted_returnsTrue() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeSleepPermission.toString()),
        )

        advanceUntilIdle()

        assertThat(
                appPermissionViewModel.shouldNavigateToAppPermissionsFragment(TEST_APP_PACKAGE_NAME)
            )
            .isTrue()
    }

    @Test
    fun shouldNavigateToFragment_whenPackageNotSupported_andNoPermissionsGranted_returnsFalse() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(false)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf())

            advanceUntilIdle()

            assertThat(
                    appPermissionViewModel.shouldNavigateToAppPermissionsFragment(
                        TEST_APP_PACKAGE_NAME
                    )
                )
                .isFalse()
        }

    @Test
    fun isPackageSupported_callsCorrectMethod() {
        whenever(healthPermissionReader.isBodySensorSplitPermissionApp(TEST_APP_PACKAGE_NAME))
            .thenReturn(false)

        appPermissionViewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)

        verify(healthPermissionReader).isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME)
    }

    @Test
    fun isPackageSupported_whenHardwareOnlySupportsPermissions_returnsTrue() {
        whenever(deviceUtils.doesHardwareOnlySupportPermissions(any())).thenReturn(true)

        assertThat(appPermissionViewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).isTrue()
        verify(healthPermissionReader, never()).isRationaleIntentDeclared(any())
    }

    @Test
    fun isPackageSupported_whenBodySensorSplitPermissionApp_returnsTrue() {
        whenever(healthPermissionReader.isBodySensorSplitPermissionApp(TEST_APP_PACKAGE_NAME))
            .thenReturn(true)

        assertThat(appPermissionViewModel.isPackageSupported(TEST_APP_PACKAGE_NAME)).isTrue()

        verify(healthPermissionReader, never()).isRationaleIntentDeclared(any())
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_isAllFitnessPermissionsGranted_returnTrue() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.allFitnessPermissionsGranted.observeForever {
            assertThat(it).isTrue()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllFitnessPermissions_isAllMedicalPermissionsGranted_returnFalse() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.grantAllFitnessPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.allMedicalPermissionsGranted.observeForever {
            assertThat(it).isFalse()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedicalPermissions_isAllFitnessPermissionsGranted_returnFalse() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.grantAllMedicalPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.allFitnessPermissionsGranted.observeForever {
            assertThat(it).isFalse()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun grantAllMedicalPermissions_isAllMedicalPermissionsGranted_returnTrue() = runTest {
        setupDeclaredAndGrantedFitnessAndMedicalPermissions()
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.grantAllMedicalPermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        appPermissionViewModel.allMedicalPermissionsGranted.observeForever {
            assertThat(it).isTrue()
        }
    }

    @Test
    fun revokeFitnessShouldIncludeBackground_whenBGNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeFitnessShouldIncludeBackground()
        assertThat(revokeFitnessShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludeBackground_whenNoReadPermissionDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    writeMedicalData.toString(),
                    readDataInBackgroundPermission.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeSleepPermission.toString(), writeMedicalData.toString()),
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeFitnessShouldIncludeBackground()
        assertThat(revokeFitnessShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludeBackground_whenNoFitnessReadGranted_returnsFalse() = runTest {
        // If e.g. we revoke permissions for an app that has just write permissions
        // declared/granted,
        // Then we shouldn't revoke BG, because its only dependent on medical read
        // And if there is no medical read, then we can't have BG anyway
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                readHistoryDataPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )
        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()
        val revokeFitnessShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeFitnessShouldIncludeBackground()
        assertThat(revokeFitnessShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludeBackground_whenMedicalRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                readHistoryDataPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeFitnessShouldIncludeBackground()
        assertThat(revokeFitnessShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludeBackground_whenBGDeclared_andFitnessRead_andNoMedicalRead_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readDataInBackgroundPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeFitnessShouldIncludeBackgroundResult =
                appPermissionViewModel.revokeFitnessShouldIncludeBackground()
            assertThat(revokeFitnessShouldIncludeBackgroundResult).isTrue()
        }

    @Test
    fun revokeFitnessShouldIncludePastData_whenPastDataNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludePastDataResult =
            appPermissionViewModel.revokeFitnessShouldIncludePastData()
        assertThat(revokeFitnessShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludePastData_whenNoFitnessReadDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludePastDataResult =
            appPermissionViewModel.revokeFitnessShouldIncludePastData()
        assertThat(revokeFitnessShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludePastData_whenNoFitnessRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludePastDataResult =
            appPermissionViewModel.revokeFitnessShouldIncludePastData()
        assertThat(revokeFitnessShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludePastData_whenMedicalRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeFitnessShouldIncludePastDataResult =
            appPermissionViewModel.revokeFitnessShouldIncludePastData()
        assertThat(revokeFitnessShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeFitnessShouldIncludePastData_whenPastDataDeclared_andFitnessRead_andNoMedicalRead_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readHistoryDataPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    writeMedicalData.toString(),
                ),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeFitnessShouldIncludePastDataResult =
                appPermissionViewModel.revokeFitnessShouldIncludePastData()
            assertThat(revokeFitnessShouldIncludePastDataResult).isTrue()
        }

    @Test
    fun revokeMedicalShouldIncludeBackground_whenBgNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeMedicalShouldIncludeBackground()
        assertThat(revokeMedicalShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludeBackground_whenNoReadPermissionDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeSleepPermission.toString(), writeMedicalData.toString()),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeMedicalShouldIncludeBackground()
        assertThat(revokeMedicalShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludeBackground_whenNoMedicalRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                readHistoryDataPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeMedicalShouldIncludeBackground()
        assertThat(revokeMedicalShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludeBackground_whenFitnessRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                readHistoryDataPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeMedicalShouldIncludeBackground()
        assertThat(revokeMedicalShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludeBackground_whenBgDeclared_andMedicalRead_andNoFitnessRead_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readHistoryDataPermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    writeSleepPermission.toString(),
                    readDataInBackgroundPermission.additionalPermission,
                    readHistoryDataPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeMedicalShouldIncludeBackgroundResult =
                appPermissionViewModel.revokeMedicalShouldIncludeBackground()
            assertThat(revokeMedicalShouldIncludeBackgroundResult).isTrue()
        }

    @Test
    fun revokeMedicalShouldIncludePastData_whenPastDataNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readDataInBackgroundPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludePastDataResult =
            appPermissionViewModel.revokeMedicalShouldIncludePastData()
        assertThat(revokeMedicalShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludePastData_whenNoFitnessReadDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                writeSleepPermission.toString(),
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludePastDataResult =
            appPermissionViewModel.revokeMedicalShouldIncludePastData()
        assertThat(revokeMedicalShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludePastData_whenNoMedicalRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludePastDataResult =
            appPermissionViewModel.revokeMedicalShouldIncludePastData()
        assertThat(revokeMedicalShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludePastData_whenFitnessRead_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readExercisePermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readDataInBackgroundPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeMedicalShouldIncludePastDataResult =
            appPermissionViewModel.revokeMedicalShouldIncludePastData()
        assertThat(revokeMedicalShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeMedicalShouldIncludePastData_whenPastDataDeclared_andMedicalRead_andNoFitnessRead_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readHistoryDataPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        readImmunization.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    writeSleepPermission.toString(),
                    readHistoryDataPermission.additionalPermission,
                    readDataInBackgroundPermission.additionalPermission,
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                ),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeMedicalShouldIncludePastDataResult =
                appPermissionViewModel.revokeMedicalShouldIncludePastData()
            assertThat(revokeMedicalShouldIncludePastDataResult).isTrue()
        }

    @Test
    fun revokeAllShouldIncludeBackground_whenBgNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readHistoryDataPermission.toString(),
                    readImmunization.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                readHistoryDataPermission.additionalPermission,
                readImmunization.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeAllShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeAllShouldIncludeBackground()
        assertThat(revokeAllShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeAllShouldIncludeBackground_whenNoReadPermissionDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    readHistoryDataPermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(writeSleepPermission.toString(), writeMedicalData.toString()),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeAllShouldIncludeBackgroundResult =
            appPermissionViewModel.revokeAllShouldIncludeBackground()
        assertThat(revokeAllShouldIncludeBackgroundResult).isFalse()
    }

    @Test
    fun revokeAllShouldIncludeBackground_whenBgDeclared_andAtLeastOneReadPermissionDeclared_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readHistoryDataPermission.toString(),
                        readDataInBackgroundPermission.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    writeMedicalData.toString(),
                ),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeAllShouldIncludeBackgroundResult =
                appPermissionViewModel.revokeAllShouldIncludeBackground()
            assertThat(revokeAllShouldIncludeBackgroundResult).isTrue()
        }

    @Test
    fun revokeAllShouldIncludePastData_whenPastDataNotDeclared_returnsFalse() = runTest {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readNutritionPermission.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    readDataInBackgroundPermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(
                readNutritionPermission.toString(),
                writeSleepPermission.toString(),
                writeMedicalData.toString(),
            ),
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val revokeAllShouldIncludePastDataResult =
            appPermissionViewModel.revokeAllShouldIncludePastData()
        assertThat(revokeAllShouldIncludePastDataResult).isFalse()
    }

    @Test
    fun revokeAllShouldIncludePastData_whenNoReadFitnessPermissionDeclared_returnsFalse() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(writeSleepPermission.toString(), writeMedicalData.toString()),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeAllShouldIncludePastDataResult =
                appPermissionViewModel.revokeAllShouldIncludePastData()
            assertThat(revokeAllShouldIncludePastDataResult).isFalse()
        }

    @Test
    fun revokeAllShouldIncludePastData_whenPastDataDeclared_andAtLeastOneReadFitnessPermissionDeclared_returnsTrue() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readNutritionPermission.toString(),
                        writeSleepPermission.toString(),
                        writeDistancePermission.toString(),
                        readHistoryDataPermission.toString(),
                        writeMedicalData.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(writeSleepPermission.toString(), writeMedicalData.toString()),
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val revokeAllShouldIncludePastDataResult =
                appPermissionViewModel.revokeAllShouldIncludePastData()
            assertThat(revokeAllShouldIncludePastDataResult).isTrue()
        }

    @Test
    fun updateDataCategoryPreferenceKey_addKey_addsToLiveData() = runTest {
        val testObserver = TestObserver<Set<String>>()
        appPermissionViewModel.expandedDataCategoryPreferenceKeys.observeForever(testObserver)
        val key = PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)

        appPermissionViewModel.updateDataCategoryPreferenceKey(key, isExpanded = true)
        advanceUntilIdle()

        assertThat(testObserver.getLastValue()).contains(key.toString())
    }

    @Test
    fun updateDataCategoryPreferenceKey_removeKey_removesFromLiveData() = runTest {
        val testObserver = TestObserver<Set<String>>()
        appPermissionViewModel.expandedDataCategoryPreferenceKeys.observeForever(testObserver)
        val key = PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
        appPermissionViewModel.updateDataCategoryPreferenceKey(key, isExpanded = true)
        advanceUntilIdle()
        assertThat(testObserver.getLastValue()).contains(key.toString())

        appPermissionViewModel.updateDataCategoryPreferenceKey(key, isExpanded = false)
        advanceUntilIdle()

        assertThat(testObserver.getLastValue()).doesNotContain(key.toString())
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateHealthPermissions_grant_updatesGrantedFitnessPermissions() = runTest {
        val permissions =
            listOf(fromPermissionString(READ_STEPS), fromPermissionString(READ_EXERCISE))
        val testObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.grantedFitnessPermissions.observeForever(testObserver)

        appPermissionViewModel.updatePermissions(TEST_APP_PACKAGE_NAME, permissions, grant = true)
        advanceUntilIdle()

        assertThat(testObserver.getLastValue()).containsExactlyElementsIn(permissions)
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateHealthPermissions_grant_updatesGrantedFitnessPermissions_withReaderImprovements() =
        runTest {
            val permissions =
                listOf(fromPermissionString(READ_STEPS), fromPermissionString(READ_EXERCISE))

            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(permissions.map { it.toString() })
            grantHealthPermissionsUseCase.updateGrantedPermissions(
                permissions.map { it.toString() }
            )

            assertPermissions(
                declaredFitness = permissions,
                grantedPreUpdateFitness = emptyList(),
                grantedPostUpdateFitness = permissions,
            ) {
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    permissions,
                    grant = true,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateHealthPermissions_revoke_updatesGrantedFitnessPermissions() = runTest {
        val permissions =
            listOf(fromPermissionString(READ_STEPS), fromPermissionString(READ_EXERCISE))
        val testObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.grantedFitnessPermissions.observeForever(testObserver)
        appPermissionViewModel.updatePermissions(TEST_APP_PACKAGE_NAME, permissions, grant = true)
        advanceUntilIdle()
        assertThat(testObserver.getLastValue()).containsExactlyElementsIn(permissions)

        appPermissionViewModel.updatePermissions(TEST_APP_PACKAGE_NAME, permissions, grant = false)
        advanceUntilIdle()

        assertThat(testObserver.getLastValue()).isEmpty()
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateHealthPermissions_revoke_updatesGrantedFitnessPermissions_withReaderImprovements() =
        runTest {
            val permissions =
                listOf(fromPermissionString(READ_STEPS), fromPermissionString(READ_EXERCISE))

            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(permissions.map { it.toString() })
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                permissions.map { it.toString() },
            )
            grantHealthPermissionsUseCase.updateGrantedPermissions(emptyList())

            assertPermissions(
                declaredFitness = permissions,
                grantedPreUpdateFitness = permissions,
                grantedPostUpdateFitness = emptyList(),
            ) {
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    permissions,
                    grant = false,
                )
            }
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsAlwaysOn_showsDialog() = runTest {
        setupDeclaredAndGrantedFitnessPermissions()
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
            )
        )

        val showDialogObserver =
            TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
        appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

        val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
        appPermissionViewModel.grantedFitnessPermissions.observeForever(grantedPermissionsObserver)

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        assertThat(grantedPermissionsObserver.getLastValue()).contains(readExercisePermission)
        assertThat(grantedPermissionsObserver.getLastValue()).contains(writeDistancePermission)

        val result =
            appPermissionViewModel.updatePermissions(
                TEST_APP_PACKAGE_NAME,
                listOf(readExercisePermission, writeDistancePermission),
                grant = false,
            )
        advanceUntilIdle()

        assertThat(result).isTrue()

        val dialogEvent = showDialogObserver.getLastValue()
        assertThat(dialogEvent.shouldShowDialog).isTrue()

        // Read Exercise Permission should not be revoked as it depends on the user input when the
        // dialog box is displayed. Write Distance permission should be revoked.
        assertThat(grantedPermissionsObserver.getLastValue())
            .containsExactly(readExercisePermission)
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsAlwaysOn_showsDialog_withReaderImprovements() =
        runTest {
            setupDeclaredAndGrantedFitnessPermissions()
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            val showDialogObserver =
                TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
            appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(writeDistancePermission.toString())
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
                grantedPostUpdateFitness = listOf(readExercisePermission),
            ) {
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission, writeDistancePermission),
                    grant = false,
                )
            }

            val dialogEvent = showDialogObserver.getLastValue()
            assertThat(dialogEvent.shouldShowDialog).isTrue()
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsAskEveryTime_doNotShowDialog() =
        runTest {
            setupDeclaredAndGrantedFitnessPermissions()
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val showDialogObserver =
                TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
            appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

            val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue()).contains(readExercisePermission)
            assertThat(grantedPermissionsObserver.getLastValue()).contains(writeDistancePermission)

            val result =
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission, writeDistancePermission),
                    grant = false,
                )
            advanceUntilIdle()

            assertThat(result).isTrue()

            val dialogEvent = showDialogObserver.getLastValue()
            assertThat(dialogEvent.shouldShowDialog).isFalse()

            assertThat(grantedPermissionsObserver.getLastValue()).isEmpty()
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsAskEveryTime_doNotShowDialog_withReaderImprovements() =
        runTest {
            setupDeclaredAndGrantedFitnessPermissions()
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val showDialogObserver =
                TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
            appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(readExercisePermission.toString(), writeDistancePermission.toString())
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
                grantedPostUpdateFitness = emptyList(),
            ) {
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission, writeDistancePermission),
                    grant = false,
                )
            }

            val dialogEvent = showDialogObserver.getLastValue()
            assertThat(dialogEvent.shouldShowDialog).isFalse()
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsNeverAllow_doNotShowDialog() =
        runTest {
            setupDeclaredAndGrantedFitnessPermissions()
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.NEVER_ALLOW,
                    exercisePermissionState = PermissionUiState.NEVER_ALLOW,
                )
            )

            val showDialogObserver =
                TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
            appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

            val grantedPermissionsObserver = TestObserver<Set<FitnessPermission>>()
            appPermissionViewModel.grantedFitnessPermissions.observeForever(
                grantedPermissionsObserver
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            assertThat(grantedPermissionsObserver.getLastValue()).contains(readExercisePermission)
            assertThat(grantedPermissionsObserver.getLastValue()).contains(writeDistancePermission)

            val result =
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission, writeDistancePermission),
                    grant = false,
                )
            advanceUntilIdle()

            assertThat(result).isTrue()

            val dialogEvent = showDialogObserver.getLastValue()
            assertThat(dialogEvent.shouldShowDialog).isFalse()

            assertThat(grantedPermissionsObserver.getLastValue()).isEmpty()
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokeReadExercise_whenExerciseRouteIsNeverAllow_doNotShowDialog_withReaderImprovements() =
        runTest {
            setupDeclaredAndGrantedFitnessPermissions()
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.NEVER_ALLOW,
                    exercisePermissionState = PermissionUiState.NEVER_ALLOW,
                )
            )

            val showDialogObserver =
                TestObserver<AppPermissionViewModel.DisableExerciseRouteDialogEvent>()
            appPermissionViewModel.showDisableExerciseRouteEvent.observeForever(showDialogObserver)

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(readExercisePermission.toString(), writeDistancePermission.toString())
            )

            assertPermissions(
                declaredFitness = getAllFitnessPermissions(),
                grantedPreUpdateFitness = listOf(readExercisePermission, writeDistancePermission),
                grantedPostUpdateFitness = emptyList(),
            ) {
                appPermissionViewModel.updatePermissions(
                    TEST_APP_PACKAGE_NAME,
                    listOf(readExercisePermission, writeDistancePermission),
                    grant = false,
                )
            }

            val dialogEvent = showDialogObserver.getLastValue()
            assertThat(dialogEvent.shouldShowDialog).isFalse()
        }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun disableExerciseRoutePermission_whenExerciseRouteIsAlwaysOn_revokesExerciseRoute() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeDistancePermission.toString(),
                        readExerciseRoutesPermission.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            appPermissionViewModel.disableExerciseRoutePermission(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readExercisePermission.toString())
            verify(revokePermissionStatusUseCase)
                .invoke(TEST_APP_PACKAGE_NAME, readExerciseRoutesPermission.additionalPermission)
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun disableExerciseRoutePermission_whenExerciseRouteIsAlwaysOn_revokesExerciseRoute_withFlag() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeDistancePermission.toString(),
                        readExerciseRoutesPermission.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readExercisePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                )
            )

            assertPermissions(
                declaredFitness =
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeDistancePermission,
                    ),
                grantedPreUpdateFitness =
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeDistancePermission,
                    ),
                grantedPostUpdateFitness = listOf(readNutritionPermission, writeDistancePermission),
                declaredAdditional = listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional = listOf(readExerciseRoutesPermission),
                grantedPostUpdateAdditional = emptyList(),
            ) {
                appPermissionViewModel.disableExerciseRoutePermission(TEST_APP_PACKAGE_NAME)
            }
        }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun disableExerciseRoutePermission_whenExerciseRouteIsAsk_doesNotRevokeExerciseRoute() =
        runTest {
            whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
            whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
                .thenReturn(
                    listOf(
                        readExercisePermission.toString(),
                        readNutritionPermission.toString(),
                        writeDistancePermission.toString(),
                        readExerciseRoutesPermission.toString(),
                    )
                )
            getGrantedHealthPermissionsUseCase.updateData(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    writeDistancePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                ),
            )

            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            revokeHealthPermissionsUseCase.updateRevokedPermissions(
                listOf(
                    readExercisePermission.toString(),
                    readExerciseRoutesPermission.additionalPermission,
                )
            )

            assertPermissions(
                declaredFitness =
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeDistancePermission,
                    ),
                grantedPreUpdateFitness =
                    listOf(
                        readExercisePermission,
                        readNutritionPermission,
                        writeDistancePermission,
                    ),
                grantedPostUpdateFitness = listOf(readNutritionPermission, writeDistancePermission),
                declaredAdditional = listOf(readExerciseRoutesPermission),
                grantedPreUpdateAdditional = listOf(readExerciseRoutesPermission),
                grantedPostUpdateAdditional = listOf(readExerciseRoutesPermission),
            ) {
                appPermissionViewModel.disableExerciseRoutePermission(TEST_APP_PACKAGE_NAME)
            }
        }

    private fun setupDeclaredAndGrantedFitnessPermissions() {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(getAllFitnessPermissions().map { it.toString() })
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString(), writeDistancePermission.toString()),
        )
    }

    private fun setupDeclaredAndGrantedFitnessAndMedicalPermissions() {
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.getDeclaredHealthPermissions(any()))
            .thenReturn(
                listOf(
                    readExercisePermission.toString(),
                    readNutritionPermission.toString(),
                    readImmunization.toString(),
                    writeSleepPermission.toString(),
                    writeDistancePermission.toString(),
                    writeMedicalData.toString(),
                )
            )
        getGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf(readExercisePermission.toString(), readImmunization.toString()),
        )
    }

    private fun getPermissionsFromAllCategoriesIncludingER() =
        listOf(
            readExercisePermission.toString(),
            readNutritionPermission.toString(),
            readExerciseRoutesPermission.toString(),
            readDataInBackgroundPermission.toString(),
            readHistoryDataPermission.toString(),
            writeSleepPermission.toString(),
            writeDistancePermission.toString(),
            readImmunization.toString(),
            writeMedicalData.toString(),
        )

    private fun getPermissionsFromAllCategoriesWithoutER() =
        listOf(
            readExercisePermission.toString(),
            readNutritionPermission.toString(),
            readDataInBackgroundPermission.toString(),
            readHistoryDataPermission.toString(),
            writeSleepPermission.toString(),
            writeDistancePermission.toString(),
            readImmunization.toString(),
            writeMedicalData.toString(),
        )

    private fun getAllFitnessPermissions() =
        listOf(
            readExercisePermission,
            readNutritionPermission,
            writeSleepPermission,
            writeDistancePermission,
        )

    private fun getAllMedicalPermissions() = listOf(readImmunization, writeMedicalData)

    private fun getAllAdditionalPermissions() =
        listOf(readDataInBackgroundPermission, readHistoryDataPermission)

    private suspend fun TestScope.assertPermissions(
        declaredFitness: List<FitnessPermission> = emptyList(),
        grantedPreUpdateFitness: List<FitnessPermission> = emptyList(),
        grantedPostUpdateFitness: List<FitnessPermission> = emptyList(),
        declaredMedical: List<MedicalPermission> = emptyList(),
        grantedPreUpdateMedical: List<MedicalPermission> = emptyList(),
        grantedPostUpdateMedical: List<MedicalPermission> = emptyList(),
        declaredAdditional: List<AdditionalPermission> = emptyList(),
        grantedPreUpdateAdditional: List<AdditionalPermission> = emptyList(),
        grantedPostUpdateAdditional: List<AdditionalPermission> = emptyList(),
        permissionUpdate: suspend () -> Unit,
    ) {
        val fitnessPermissionsObserver = TestObserver<List<FitnessPermission>>()
        val grantedFitnessPermissionsObserver = TestObserver<Set<FitnessPermission>>()

        val medicalPermissionsObserver = TestObserver<List<MedicalPermission>>()
        val grantedMedicalPermissionsObserver = TestObserver<Set<MedicalPermission>>()

        val additionalPermissionsObserver = TestObserver<List<AdditionalPermission>>()
        val grantedAdditionalPermissionsObserver = TestObserver<Set<AdditionalPermission>>()

        appPermissionViewModel.fitnessPermissions.observeForever(fitnessPermissionsObserver)
        appPermissionViewModel.grantedFitnessPermissions.observeForever(
            grantedFitnessPermissionsObserver
        )

        appPermissionViewModel.medicalPermissions.observeForever(medicalPermissionsObserver)
        appPermissionViewModel.grantedMedicalPermissions.observeForever(
            grantedMedicalPermissionsObserver
        )

        appPermissionViewModel.additionalPermissions.observeForever(additionalPermissionsObserver)
        appPermissionViewModel.grantedAdditionalPermissions.observeForever(
            grantedAdditionalPermissionsObserver
        )

        appPermissionViewModel.loadPermissionsForPackage(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val fitnessPermissionsResult = fitnessPermissionsObserver.getLastValue()
        val grantedFitnessPermissionsResult = grantedFitnessPermissionsObserver.getLastValue()

        val medicalPermissionsResult = medicalPermissionsObserver.getLastValue()
        val grantedMedicalPermissionsResult = grantedMedicalPermissionsObserver.getLastValue()

        val additionalPermissionsResult = additionalPermissionsObserver.getLastValue()
        val grantedAdditionalPermissionsResult = grantedAdditionalPermissionsObserver.getLastValue()

        assertThat(fitnessPermissionsResult).containsExactlyElementsIn(declaredFitness)
        assertThat(grantedFitnessPermissionsResult)
            .containsExactlyElementsIn(grantedPreUpdateFitness)

        assertThat(medicalPermissionsResult).containsExactlyElementsIn(declaredMedical)
        assertThat(grantedMedicalPermissionsResult)
            .containsExactlyElementsIn(grantedPreUpdateMedical)

        assertThat(additionalPermissionsResult).containsExactlyElementsIn(declaredAdditional)
        assertThat(grantedAdditionalPermissionsResult)
            .containsExactlyElementsIn(grantedPreUpdateAdditional)

        permissionUpdate()
        advanceUntilIdle()

        assertThat(grantedFitnessPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(grantedPostUpdateFitness)
        assertThat(grantedMedicalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(grantedPostUpdateMedical)
        assertThat(grantedAdditionalPermissionsObserver.getLastValue())
            .containsExactlyElementsIn(grantedPostUpdateAdditional)
    }
}
