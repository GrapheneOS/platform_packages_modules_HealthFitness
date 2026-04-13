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

package com.android.healthconnect.controller.tests.permissions.additionalaccess

import android.health.connect.HealthPermissions.READ_EXERCISE
import android.health.connect.HealthPermissions.READ_EXERCISE_ROUTES
import android.health.connect.HealthPermissions.READ_HEALTH_DATA_HISTORY
import android.health.connect.HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_VACCINES
import android.health.connect.HealthPermissions.WRITE_DISTANCE
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel
import com.android.healthconnect.controller.permissions.additionalaccess.api.ExerciseRouteState
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState
import com.android.healthconnect.controller.permissions.api.GetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.LoadAccessDateUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.SetHealthPermissionsUserFixedFlagValueUseCase
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.tests.permissions.additionalaccess.api.FakeGetAdditionalPermissionUseCase
import com.android.healthconnect.controller.tests.permissions.additionalaccess.api.FakeLoadDeclaredHealthPermissionUseCase
import com.android.healthconnect.controller.tests.permissions.additionalaccess.api.FakeLoadExerciseRoutePermissionUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TestObserver
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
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
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AdditionalAccessViewModelTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    private val testDispatcher = UnconfinedTestDispatcher()

    private val grantHealthPermissionUseCase: GrantHealthPermissionUseCase = mock()
    private val revokeHealthPermissionUseCase: RevokeHealthPermissionUseCase = mock()
    private val grantHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeGrantHealthPermissionsUseCase())
    private val revokeHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeRevokeHealthPermissionsUseCase())
    private val setHealthPermissionsUserFixedFlagValueUseCase:
        SetHealthPermissionsUserFixedFlagValueUseCase =
        mock()
    private val getGrantedHealthPermissionsUseCase: GetGrantedHealthPermissionsUseCase = mock()
    private val loadAccessDateUseCase: LoadAccessDateUseCase = mock()
    private val healthPermissionReader: HealthPermissionReader = mock()

    private val getAdditionalPermissionUseCase =
        fakeUseCaseRule.watch(FakeGetAdditionalPermissionUseCase())
    private val loadDeclaredHealthPermissionUseCase =
        fakeUseCaseRule.watch(FakeLoadDeclaredHealthPermissionUseCase())
    private val loadExerciseRoutePermissionUseCase =
        fakeUseCaseRule.watch(FakeLoadExerciseRoutePermissionUseCase())

    @BindValue lateinit var appInfoReader: AppInfoReader

    private lateinit var additionalAccessViewModel: AdditionalAccessViewModel

    @Before
    fun setup() = runTest {
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)

        additionalAccessViewModel =
            AdditionalAccessViewModel(
                appInfoReader,
                healthPermissionReader,
                loadExerciseRoutePermissionUseCase,
                grantHealthPermissionUseCase,
                revokeHealthPermissionUseCase,
                grantHealthPermissionsUseCase,
                revokeHealthPermissionsUseCase,
                setHealthPermissionsUserFixedFlagValueUseCase,
                getAdditionalPermissionUseCase,
                getGrantedHealthPermissionsUseCase,
                loadAccessDateUseCase,
                loadDeclaredHealthPermissionUseCase,
            )

        whenever(loadAccessDateUseCase.invoke(any())).thenReturn(NOW)

        loadDeclaredHealthPermissionUseCase.setDeclaredPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(
                READ_EXERCISE,
                READ_EXERCISE_ROUTES,
                READ_HEALTH_DATA_HISTORY,
                READ_HEALTH_DATA_IN_BACKGROUND,
                WRITE_DISTANCE,
            ),
        )

        getAdditionalPermissionUseCase.setAdditionalPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(READ_EXERCISE_ROUTES, READ_HEALTH_DATA_HISTORY, READ_HEALTH_DATA_IN_BACKGROUND),
        )

        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
            )
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadAccessDate_returnsCorrectDate() {
        val accessDate = NOW
        whenever(loadAccessDateUseCase.invoke(TEST_APP_PACKAGE_NAME)).thenReturn(accessDate)
        val result = additionalAccessViewModel.loadAccessDate(TEST_APP_PACKAGE_NAME)
        assertThat(result).isEqualTo(accessDate)
    }

    @Test
    fun whenMedicalDeclared_andFitnessReadGranted_loadsAllAdditionalAccess() = runTest {
        loadDeclaredHealthPermissionUseCase.setDeclaredPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(
                READ_EXERCISE,
                WRITE_DISTANCE,
                READ_MEDICAL_DATA_VACCINES,
                READ_EXERCISE_ROUTES,
                READ_HEALTH_DATA_HISTORY,
                READ_HEALTH_DATA_IN_BACKGROUND,
            ),
        )
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, READ_EXERCISE_ROUTES, READ_HEALTH_DATA_HISTORY))

        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val screenStateObserver = TestObserver<AdditionalAccessViewModel.ScreenState>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.screenState.observeForever(screenStateObserver)
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()
        val screenStateResult = screenStateObserver.getLastValue()

        assertThat(screenStateResult.state).isEqualTo(additionalAccessResult)
        assertThat(screenStateResult.appHasGrantedFitnessReadPermission).isTrue()
        assertThat(screenStateResult.appHasDeclaredMedicalPermissions).isTrue()
        assertThat(screenStateResult.showMedicalPastDataFooter).isFalse()
        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.historyReadUIState)
            .isEqualTo(
                AdditionalAccessViewModel.AdditionalPermissionState(
                    isDeclared = true,
                    isEnabled = true,
                    isGranted = true,
                )
            )
        assertThat(additionalAccessResult.backgroundReadUIState)
            .isEqualTo(
                AdditionalAccessViewModel.AdditionalPermissionState(
                    isDeclared = true,
                    isEnabled = true,
                    isGranted = false,
                )
            )
        assertThat(additionalAccessResult.isAvailable()).isTrue()
        assertThat(additionalAccessResult.showEnableReadFooter()).isFalse()
        assertThat(
                additionalAccessResult.isAdditionalPermissionDisabled(
                    additionalAccessResult.backgroundReadUIState
                )
            )
            .isFalse()
        assertThat(
                additionalAccessResult.isAdditionalPermissionDisabled(
                    additionalAccessResult.historyReadUIState
                )
            )
            .isFalse()
    }

    @Test
    fun whenNoReadPermissionsGranted_additionalPermissionsDisabled() = runTest {
        loadDeclaredHealthPermissionUseCase.setDeclaredPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(
                READ_EXERCISE,
                WRITE_DISTANCE,
                READ_EXERCISE_ROUTES,
                READ_HEALTH_DATA_IN_BACKGROUND,
                READ_HEALTH_DATA_HISTORY,
            ),
        )
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(WRITE_DISTANCE))

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val screenStateObserver = TestObserver<AdditionalAccessViewModel.ScreenState>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.screenState.observeForever(screenStateObserver)
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()
        val screenStateResult = screenStateObserver.getLastValue()

        assertThat(screenStateResult.state).isEqualTo(additionalAccessResult)
        assertThat(screenStateResult.appHasDeclaredMedicalPermissions).isFalse()
        assertThat(screenStateResult.appHasGrantedFitnessReadPermission).isFalse()
        assertThat(screenStateResult.showMedicalPastDataFooter).isFalse()
        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
        assertThat(additionalAccessResult.historyReadUIState)
            .isEqualTo(
                AdditionalAccessViewModel.AdditionalPermissionState(
                    isDeclared = true,
                    isEnabled = false,
                    isGranted = false,
                )
            )
        assertThat(additionalAccessResult.backgroundReadUIState)
            .isEqualTo(
                AdditionalAccessViewModel.AdditionalPermissionState(
                    isDeclared = true,
                    isEnabled = false,
                    isGranted = false,
                )
            )
        assertThat(additionalAccessResult.isAvailable()).isTrue()
        assertThat(additionalAccessResult.showEnableReadFooter()).isTrue()
        assertThat(
                additionalAccessResult.isAdditionalPermissionDisabled(
                    additionalAccessResult.backgroundReadUIState
                )
            )
            .isTrue()
        assertThat(
                additionalAccessResult.isAdditionalPermissionDisabled(
                    additionalAccessResult.historyReadUIState
                )
            )
            .isTrue()
    }

    @Test
    fun whenMedicalAndHistoryReadDeclared_andMedicalReadGranted_shouldShowMedicalFooter() =
        runTest {
            loadDeclaredHealthPermissionUseCase.setDeclaredPermissions(
                TEST_APP_PACKAGE_NAME,
                listOf(
                    READ_EXERCISE,
                    WRITE_DISTANCE,
                    READ_EXERCISE_ROUTES,
                    READ_MEDICAL_DATA_VACCINES,
                    READ_HEALTH_DATA_IN_BACKGROUND,
                    READ_HEALTH_DATA_HISTORY,
                ),
            )
            whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
                .thenReturn(listOf(WRITE_DISTANCE, READ_MEDICAL_DATA_VACCINES))

            val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
            val screenStateObserver = TestObserver<AdditionalAccessViewModel.ScreenState>()

            additionalAccessViewModel.additionalAccessState.observeForever(
                additionalAccessStateObserver
            )
            additionalAccessViewModel.screenState.observeForever(screenStateObserver)
            additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val additionalAccessResult = additionalAccessStateObserver.getLastValue()
            val screenStateResult = screenStateObserver.getLastValue()

            assertThat(screenStateResult.state).isEqualTo(additionalAccessResult)
            assertThat(screenStateResult.appHasDeclaredMedicalPermissions).isTrue()
            assertThat(screenStateResult.appHasGrantedFitnessReadPermission).isFalse()
            assertThat(screenStateResult.showMedicalPastDataFooter).isTrue()
            assertThat(additionalAccessResult.exercisePermissionUIState)
                .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
            assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
                .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
            assertThat(additionalAccessResult.historyReadUIState)
                .isEqualTo(
                    AdditionalAccessViewModel.AdditionalPermissionState(
                        isDeclared = true,
                        isEnabled = true,
                        isGranted = false,
                    )
                )
            assertThat(additionalAccessResult.backgroundReadUIState)
                .isEqualTo(
                    AdditionalAccessViewModel.AdditionalPermissionState(
                        isDeclared = true,
                        isEnabled = true,
                        isGranted = false,
                    )
                )
            assertThat(additionalAccessResult.isAvailable()).isTrue()
            assertThat(additionalAccessResult.showEnableReadFooter()).isFalse()
            assertThat(
                    additionalAccessResult.isAdditionalPermissionDisabled(
                        additionalAccessResult.backgroundReadUIState
                    )
                )
                .isFalse()
            assertThat(
                    additionalAccessResult.isAdditionalPermissionDisabled(
                        additionalAccessResult.historyReadUIState
                    )
                )
                .isFalse()
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteState_toAlwaysAllow_noExercisePermission_showsDialog() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(WRITE_DISTANCE))
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ASK_EVERY_TIME)

        additionalAccessViewModel.updateExerciseRouteState(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.ALWAYS_ALLOW,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isTrue()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteStateAndRefreshUi_toAlwaysAllow_noExercisePermission_showsDialog() =
        runTest {
            whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
                .thenReturn(listOf(WRITE_DISTANCE))
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exercisePermissionState = PermissionUiState.ASK_EVERY_TIME,
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
            val showEnableExerciseEventObserver =
                TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

            additionalAccessViewModel.additionalAccessState.observeForever(
                additionalAccessStateObserver
            )
            additionalAccessViewModel.showEnableExerciseEvent.observeForever(
                showEnableExerciseEventObserver
            )
            additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val additionalAccessResult = additionalAccessStateObserver.getLastValue()

            assertThat(additionalAccessResult.exercisePermissionUIState)
                .isEqualTo(PermissionUiState.ASK_EVERY_TIME)
            assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
                .isEqualTo(PermissionUiState.ASK_EVERY_TIME)

            additionalAccessViewModel.updateExerciseRouteStateAndRefreshUi(
                TEST_APP_PACKAGE_NAME,
                PermissionUiState.ALWAYS_ALLOW,
            )
            advanceUntilIdle()

            val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
            assertThat(enableExerciseEventResult.shouldShowDialog).isTrue()
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteState_toAlwaysAllow_withExercisePermission_grantsPermission() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, WRITE_DISTANCE))
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ASK_EVERY_TIME)

        additionalAccessViewModel.updateExerciseRouteState(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.ALWAYS_ALLOW,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
        verify(grantHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteStateAndRefreshUi_toAlwaysAllow_withExercisePermission_grants() =
        runTest {
            whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
                .thenReturn(listOf(READ_EXERCISE, WRITE_DISTANCE))
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exerciseRoutePermissionState = PermissionUiState.ASK_EVERY_TIME,
                )
            )

            val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
            val showEnableExerciseEventObserver =
                TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

            additionalAccessViewModel.additionalAccessState.observeForever(
                additionalAccessStateObserver
            )
            additionalAccessViewModel.showEnableExerciseEvent.observeForever(
                showEnableExerciseEventObserver
            )
            additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val additionalAccessResult = additionalAccessStateObserver.getLastValue()

            assertThat(additionalAccessResult.exercisePermissionUIState)
                .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
            assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
                .isEqualTo(PermissionUiState.ASK_EVERY_TIME)

            additionalAccessViewModel.updateExerciseRouteStateAndRefreshUi(
                TEST_APP_PACKAGE_NAME,
                PermissionUiState.ALWAYS_ALLOW,
            )
            advanceUntilIdle()

            val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
            assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
            verify(grantHealthPermissionUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
            assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
            assertThat(grantHealthPermissionsUseCase.invokedInputs.last())
                .isEqualTo(
                    GrantHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(READ_EXERCISE_ROUTES))
                )
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteState_toAskEveryTime_fromAlwaysAllow_revokesPermission() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, READ_EXERCISE_ROUTES, WRITE_DISTANCE))
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)

        additionalAccessViewModel.updateExerciseRouteState(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.ASK_EVERY_TIME,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
        verify(revokeHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteStateAndRefreshUi_toAskEveryTime_fromAlwaysAllow_revokesPermission() =
        runTest {
            whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
                .thenReturn(listOf(READ_EXERCISE, READ_EXERCISE_ROUTES, WRITE_DISTANCE))
            loadExerciseRoutePermissionUseCase.setExerciseRouteState(
                ExerciseRouteState(
                    exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                    exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
                )
            )

            val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
            val showEnableExerciseEventObserver =
                TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

            additionalAccessViewModel.additionalAccessState.observeForever(
                additionalAccessStateObserver
            )
            additionalAccessViewModel.showEnableExerciseEvent.observeForever(
                showEnableExerciseEventObserver
            )
            additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
            advanceUntilIdle()

            val additionalAccessResult = additionalAccessStateObserver.getLastValue()

            assertThat(additionalAccessResult.exercisePermissionUIState)
                .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
            assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
                .isEqualTo(PermissionUiState.ALWAYS_ALLOW)

            additionalAccessViewModel.updateExerciseRouteStateAndRefreshUi(
                TEST_APP_PACKAGE_NAME,
                PermissionUiState.ASK_EVERY_TIME,
            )
            advanceUntilIdle()

            val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
            assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
            verify(revokeHealthPermissionUseCase, never())
                .invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
            assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
            assertThat(revokeHealthPermissionsUseCase.invokedInputs.last())
                .isEqualTo(
                    RevokeHealthPermissionsInput(
                        TEST_APP_PACKAGE_NAME,
                        listOf(READ_EXERCISE_ROUTES),
                    )
                )
        }

    @Test
    fun updateExerciseRouteState_toAskEveryTime_fromNeverAllow_setsFlag() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, WRITE_DISTANCE))
        // TODO is this correct?
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.NEVER_ALLOW,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.NEVER_ALLOW)

        additionalAccessViewModel.updateExerciseRouteState(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.ASK_EVERY_TIME,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
        verify(setHealthPermissionsUserFixedFlagValueUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, listOf(READ_EXERCISE_ROUTES), false)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteState_toNeverAllow_revokesPermission_setsFlag() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, READ_EXERCISE_ROUTES, WRITE_DISTANCE))
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)

        additionalAccessViewModel.updateExerciseRouteState(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.NEVER_ALLOW,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
        verify(revokeHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        verify(setHealthPermissionsUserFixedFlagValueUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, listOf(READ_EXERCISE_ROUTES), true)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updateExerciseRouteStateAndRefreshUi_toNeverAllow_revokesPermission_setsFlag() = runTest {
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(READ_EXERCISE, READ_EXERCISE_ROUTES, WRITE_DISTANCE))
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.ALWAYS_ALLOW,
                exerciseRoutePermissionState = PermissionUiState.ALWAYS_ALLOW,
            )
        )

        val additionalAccessStateObserver = TestObserver<AdditionalAccessViewModel.State>()
        val showEnableExerciseEventObserver =
            TestObserver<AdditionalAccessViewModel.EnableExerciseDialogEvent>()

        additionalAccessViewModel.additionalAccessState.observeForever(
            additionalAccessStateObserver
        )
        additionalAccessViewModel.showEnableExerciseEvent.observeForever(
            showEnableExerciseEventObserver
        )
        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val additionalAccessResult = additionalAccessStateObserver.getLastValue()

        assertThat(additionalAccessResult.exercisePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)
        assertThat(additionalAccessResult.exerciseRoutePermissionUIState)
            .isEqualTo(PermissionUiState.ALWAYS_ALLOW)

        additionalAccessViewModel.updateExerciseRouteStateAndRefreshUi(
            TEST_APP_PACKAGE_NAME,
            PermissionUiState.NEVER_ALLOW,
        )
        advanceUntilIdle()

        val enableExerciseEventResult = showEnableExerciseEventObserver.getLastValue()
        assertThat(enableExerciseEventResult.shouldShowDialog).isFalse()
        verify(revokeHealthPermissionUseCase, never())
            .invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(revokeHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(
                RevokeHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(READ_EXERCISE_ROUTES))
            )
        verify(setHealthPermissionsUserFixedFlagValueUseCase)
            .invoke(TEST_APP_PACKAGE_NAME, listOf(READ_EXERCISE_ROUTES), true)
    }

    @Test
    fun loadAdditionalAccessPreferences_filtersHiddenPermissions() = runTest {
        val hiddenPermission = "android.permission.health.READ_STEPS"
        loadDeclaredHealthPermissionUseCase.setDeclaredPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(hiddenPermission, READ_HEALTH_DATA_HISTORY),
        )
        whenever(getGrantedHealthPermissionsUseCase.invoke(TEST_APP_PACKAGE_NAME))
            .thenReturn(listOf(hiddenPermission))
        whenever(healthPermissionReader.shouldHidePermission(hiddenPermission)).thenReturn(true)
        getAdditionalPermissionUseCase.setAdditionalPermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(READ_HEALTH_DATA_HISTORY),
        )
        loadExerciseRoutePermissionUseCase.setExerciseRouteState(
            ExerciseRouteState(
                exercisePermissionState = PermissionUiState.NOT_DECLARED,
                exerciseRoutePermissionState = PermissionUiState.NOT_DECLARED,
            )
        )

        val screenStateObserver = TestObserver<AdditionalAccessViewModel.ScreenState>()
        additionalAccessViewModel.screenState.observeForever(screenStateObserver)

        additionalAccessViewModel.loadAdditionalAccessPreferences(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()

        val screenStateResult = screenStateObserver.getLastValue()
        // isAnyHealthReadPermissionGranted should be false because the only granted permission is
        // hidden
        assertThat(screenStateResult.appHasGrantedFitnessReadPermission).isFalse()
        // historyReadUIState.isEnabled should be false
        assertThat(screenStateResult.state.historyReadUIState.isEnabled).isFalse()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun enableExercisePermission_grantsPermission() {
        additionalAccessViewModel.enableExercisePermission(TEST_APP_PACKAGE_NAME)
        verify(grantHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        verify(grantHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE)
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun enableExercisePermissions_grantsPermission_bulk() = runTest {
        additionalAccessViewModel.enableExercisePermissions(TEST_APP_PACKAGE_NAME)
        advanceUntilIdle()
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(grantHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(
                GrantHealthPermissionsInput(
                    TEST_APP_PACKAGE_NAME,
                    listOf(READ_EXERCISE_ROUTES, READ_EXERCISE),
                )
            )

        verify(grantHealthPermissionUseCase, never())
            .invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE_ROUTES)
        verify(grantHealthPermissionUseCase, never()).invoke(TEST_APP_PACKAGE_NAME, READ_EXERCISE)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermission_grants() {
        additionalAccessViewModel.updatePermission(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE, true)
        verify(grantHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE)
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_grants() = runTest {
        additionalAccessViewModel.updatePermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(WRITE_DISTANCE),
            true,
        )
        advanceUntilIdle()
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(grantHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(GrantHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(WRITE_DISTANCE)))
        verify(grantHealthPermissionUseCase, never()).invoke(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermission_revokes() {
        additionalAccessViewModel.updatePermission(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE, false)
        verify(revokeHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun updatePermissions_revokes() = runTest {
        additionalAccessViewModel.updatePermissions(
            TEST_APP_PACKAGE_NAME,
            listOf(WRITE_DISTANCE),
            false,
        )
        advanceUntilIdle()
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(revokeHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(RevokeHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(WRITE_DISTANCE)))
        verify(revokeHealthPermissionUseCase, never()).invoke(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE)
    }
}
