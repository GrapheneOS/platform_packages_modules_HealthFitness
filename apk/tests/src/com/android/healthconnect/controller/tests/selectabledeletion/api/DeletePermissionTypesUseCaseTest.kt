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
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteHealthPermissionTypes
import com.android.healthconnect.controller.selectabledeletion.api.DeletePermissionTypesUseCase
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

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeletePermissionTypesUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    private val deleteFitnessPermissionTypesUseCase = FakeDeleteFitnessPermissionTypesUseCase()
    private val deleteMedicalPermissionTypesUseCase = FakeDeleteMedicalPermissionTypesUseCase()

    @get:Rule
    val fakeUseCaseRule =
        FakeUseCaseRule(deleteFitnessPermissionTypesUseCase, deleteMedicalPermissionTypesUseCase)

    private lateinit var useCase: DeletePermissionTypesUseCase

    @Before
    fun setup() {
        useCase =
            DeletePermissionTypesUseCase(
                deleteFitnessPermissionTypesUseCase,
                deleteMedicalPermissionTypesUseCase,
                Dispatchers.Main,
            )
    }

    @Test
    fun permissionTypes_emptyDeleteMethod_noDeletionInvoked() = runTest {
        useCase.invoke(DeleteHealthPermissionTypes(setOf(), 0))
        advanceUntilIdle()

        assertThat(deleteFitnessPermissionTypesUseCase.numberOfInvocations).isEqualTo(0)
        assertThat(deleteMedicalPermissionTypesUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun permissionTypes_delete_deletionInvokedCorrectly() = runTest {
        useCase.invoke(DeleteHealthPermissionTypes(setOf(FitnessPermissionType.DISTANCE), 1))
        advanceUntilIdle()

        val expectedDeletionType =
            DeleteHealthPermissionTypes(setOf(FitnessPermissionType.DISTANCE), 1)
        assertThat(deleteFitnessPermissionTypesUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteFitnessPermissionTypesUseCase.invokedInputs[0])
            .isEqualTo(expectedDeletionType)
        assertThat(deleteMedicalPermissionTypesUseCase.numberOfInvocations).isEqualTo(0)
    }

    @Test
    fun permissionTypes_deleteFitnessAndMedical_deletionInvokedCorrectly() = runTest {
        useCase.invoke(
            DeleteHealthPermissionTypes(
                setOf(FitnessPermissionType.DISTANCE, MedicalPermissionType.VACCINES),
                4,
            )
        )
        advanceUntilIdle()

        val expectedDeletionType =
            DeleteHealthPermissionTypes(
                setOf(FitnessPermissionType.DISTANCE, MedicalPermissionType.VACCINES),
                4,
            )
        assertThat(deleteFitnessPermissionTypesUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteFitnessPermissionTypesUseCase.invokedInputs[0])
            .isEqualTo(expectedDeletionType)
        assertThat(deleteMedicalPermissionTypesUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteMedicalPermissionTypesUseCase.invokedInputs[0])
            .isEqualTo(expectedDeletionType)
    }

    @Test
    fun permissionTypes_deleteMedical_deletionInvokedCorrectly() = runTest {
        useCase.invoke(DeleteHealthPermissionTypes(setOf(MedicalPermissionType.VACCINES), 3))
        advanceUntilIdle()

        val expectedDeletionType =
            DeleteHealthPermissionTypes(setOf(MedicalPermissionType.VACCINES), 3)
        assertThat(deleteMedicalPermissionTypesUseCase.numberOfInvocations).isEqualTo(1)
        assertThat(deleteMedicalPermissionTypesUseCase.invokedInputs[0])
            .isEqualTo(expectedDeletionType)
        assertThat(deleteFitnessPermissionTypesUseCase.numberOfInvocations).isEqualTo(0)
    }
}
