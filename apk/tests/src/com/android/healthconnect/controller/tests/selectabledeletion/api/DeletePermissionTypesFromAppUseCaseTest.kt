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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.api.RevokeAllHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.api.DeleteFitnessPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.DeleteMedicalPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.DeletePermissionTypesFromAppUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeletePermissionTypesFromAppUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    private val deleteFitnessPermissionTypesFromAppUseCase =
        FakeDeleteFitnessPermissionTypesFromAppUseCase()
    private val deleteMedicalPermissionTypesFromAppUseCase =
        FakeDeleteMedicalPermissionTypesFromAppUseCase()

    @get:Rule
    val fakeUseCaseRule =
        FakeUseCaseRule(
            deleteFitnessPermissionTypesFromAppUseCase,
            deleteMedicalPermissionTypesFromAppUseCase,
        )

    private val revokeAllHealthPermissionsUseCase: RevokeAllHealthPermissionsUseCase = mock()

    private lateinit var useCase: DeletePermissionTypesFromAppUseCase

    @Before
    fun setup() {
        useCase =
            DeletePermissionTypesFromAppUseCase(
                deleteFitnessPermissionTypesFromAppUseCase,
                deleteMedicalPermissionTypesFromAppUseCase,
                revokeAllHealthPermissionsUseCase,
                Dispatchers.Main,
            )
    }

    @Test
    fun permissionTypes_emptyDeleteMethod_noDeletionInvoked() = runTest {
        useCase.invoke(DeletePermissionTypesFromAppUseCase.Input("package.name", setOf()))
        advanceUntilIdle()

        assertThat(deleteFitnessPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(0)
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun permissionTypes_deleteSomeData_deletionInvokedCorrectly() = runTest {
        val permissions = setOf(FitnessPermissionType.DISTANCE)
        useCase.invoke(DeletePermissionTypesFromAppUseCase.Input("package.name", permissions))
        advanceUntilIdle()

        assertThat(deleteFitnessPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteFitnessPermissionTypesFromAppUseCase.invokedInputs[0])
            .isEqualTo(
                DeleteFitnessPermissionTypesFromAppUseCase.Input("package.name", permissions)
            )
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun permissionTypes_deleteSomeFitnessAndMedical_deletionInvokedCorrectly() = runTest {
        useCase.invoke(
            DeletePermissionTypesFromAppUseCase.Input(
                packageName = "package.name",
                permissions = setOf(FitnessPermissionType.DISTANCE, MedicalPermissionType.VACCINES),
            )
        )
        advanceUntilIdle()

        assertThat(deleteFitnessPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteFitnessPermissionTypesFromAppUseCase.invokedInputs[0])
            .isEqualTo(
                DeleteFitnessPermissionTypesFromAppUseCase.Input(
                    "package.name",
                    setOf(FitnessPermissionType.DISTANCE),
                )
            )
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.invokedInputs[0])
            .isEqualTo(
                DeleteMedicalPermissionTypesFromAppUseCase.Input(
                    "package.name",
                    setOf(MedicalPermissionType.VACCINES),
                )
            )
    }

    @Test
    fun permissionTypes_deleteSomeMedical_deletionInvokedCorrectly() = runTest {
        useCase.invoke(
            DeletePermissionTypesFromAppUseCase.Input(
                packageName = "package.name",
                permissions = setOf(MedicalPermissionType.VACCINES),
            )
        )
        advanceUntilIdle()

        val expectedDeletionType = setOf(MedicalPermissionType.VACCINES)
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteMedicalPermissionTypesFromAppUseCase.invokedInputs[0])
            .isEqualTo(
                DeleteMedicalPermissionTypesFromAppUseCase.Input(
                    "package.name",
                    expectedDeletionType,
                )
            )
        assertThat(deleteFitnessPermissionTypesFromAppUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun permissionTypes_removesPermissions_callsRevokeAllHealthPermissionsUseCase() = runTest {
        useCase.invoke(
            DeletePermissionTypesFromAppUseCase.Input(
                packageName = "package.name",
                permissions = setOf(MedicalPermissionType.VACCINES),
                removePermissions = true,
            )
        )

        advanceUntilIdle()
        verify(revokeAllHealthPermissionsUseCase).invoke("package.name")
    }

    @Test
    fun permissionTypes_DoNotRemovesPermissions_DoesNotCallRevokeAllHealthPermissionsUseCase() =
        runTest {
            useCase.invoke(
                DeletePermissionTypesFromAppUseCase.Input(
                    packageName = "package.name",
                    permissions = setOf(MedicalPermissionType.VACCINES),
                    removePermissions = false,
                )
            )
            advanceUntilIdle()
            verifyNoMoreInteractions(revokeAllHealthPermissionsUseCase)
        }
}
