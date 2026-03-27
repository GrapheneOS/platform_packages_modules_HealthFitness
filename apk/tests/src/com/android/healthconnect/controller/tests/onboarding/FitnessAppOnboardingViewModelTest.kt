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

package com.android.healthconnect.controller.tests.onboarding

import android.health.connect.HealthPermissions.READ_STEPS
import android.health.connect.HealthPermissions.WRITE_DISTANCE
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.onboarding.FitnessAppOnboardingViewModel
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionsInput
import com.android.healthconnect.controller.permissions.app.HealthPermissionStatus
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.permissions.api.FakeGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.permissions.api.FakeRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeLoadAppPermissionsStatusUseCase
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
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
@RunWith(AndroidJUnit4::class)
class FitnessAppOnboardingViewModelTest {

    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    private val appInfoReader: AppInfoReader = mock()
    private val loadAppPermissionsStatusUseCase = FakeLoadAppPermissionsStatusUseCase()
    private val grantHealthPermissionUseCase: GrantHealthPermissionUseCase = mock()
    private val revokeHealthPermissionUseCase: RevokeHealthPermissionUseCase = mock()
    private val grantHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeGrantHealthPermissionsUseCase())
    private val revokeHealthPermissionsUseCase =
        fakeUseCaseRule.watch(FakeRevokeHealthPermissionsUseCase())

    private lateinit var viewModel: FitnessAppOnboardingViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        viewModel =
            FitnessAppOnboardingViewModel(
                appInfoReader,
                loadAppPermissionsStatusUseCase,
                grantHealthPermissionUseCase,
                revokeHealthPermissionUseCase,
                grantHealthPermissionsUseCase,
                revokeHealthPermissionsUseCase,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun legacyDone_callsSingleGrantAndRevoke() = runTest {
        val readSteps = FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.READ)
        val writeDistance =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.WRITE)

        whenever(appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME))
            .thenReturn(AppMetadata(TEST_APP_PACKAGE_NAME, "Test App", null))
        loadAppPermissionsStatusUseCase.updatePackageName(
            TEST_APP_PACKAGE_NAME,
            listOf(
                HealthPermissionStatus(readSteps, false),
                HealthPermissionStatus(writeDistance, false),
            ),
        )

        viewModel.init(TEST_APP_PACKAGE_NAME)
        viewModel.updatePermission(readSteps, true)
        viewModel.updatePermission(writeDistance, false)

        viewModel.legacyDone()
        advanceUntilIdle()

        verify(grantHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, READ_STEPS)
        verify(revokeHealthPermissionUseCase).invoke(TEST_APP_PACKAGE_NAME, WRITE_DISTANCE)
        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun done_callsBulkGrantAndRevoke() = runTest {
        val readSteps = FitnessPermission(FitnessPermissionType.STEPS, PermissionsAccessType.READ)
        val writeDistance =
            FitnessPermission(FitnessPermissionType.DISTANCE, PermissionsAccessType.WRITE)

        whenever(appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME))
            .thenReturn(AppMetadata(TEST_APP_PACKAGE_NAME, "Test App", null))
        loadAppPermissionsStatusUseCase.updatePackageName(
            TEST_APP_PACKAGE_NAME,
            listOf(
                HealthPermissionStatus(readSteps, false),
                HealthPermissionStatus(writeDistance, false),
            ),
        )

        viewModel.init(TEST_APP_PACKAGE_NAME)
        viewModel.updatePermission(readSteps, true)
        viewModel.updatePermission(writeDistance, false)

        viewModel.done()
        advanceUntilIdle()

        verify(grantHealthPermissionUseCase, never()).invoke(any(), any())
        verify(revokeHealthPermissionUseCase, never()).invoke(any(), any())

        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(1)

        assertThat(grantHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(GrantHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(READ_STEPS)))
        assertThat(revokeHealthPermissionsUseCase.invokedInputs.last())
            .isEqualTo(RevokeHealthPermissionsInput(TEST_APP_PACKAGE_NAME, listOf(WRITE_DISTANCE)))
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun done_emptyPermissions_callsNone() = runTest {
        whenever(appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME))
            .thenReturn(AppMetadata(TEST_APP_PACKAGE_NAME, "Test App", null))
        loadAppPermissionsStatusUseCase.updatePackageName(TEST_APP_PACKAGE_NAME, emptyList())

        viewModel.init(TEST_APP_PACKAGE_NAME)
        viewModel.done()
        advanceUntilIdle()

        verify(grantHealthPermissionUseCase, never()).invoke(any(), any())
        verify(revokeHealthPermissionUseCase, never()).invoke(any(), any())

        assertThat(grantHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
        assertThat(revokeHealthPermissionsUseCase.numberOfInvocations).isEqualTo(0)
    }
}
