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
package com.android.healthconnect.controller.selectabledeletion.api

import com.android.healthconnect.controller.permissions.api.RevokeAllHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Use case to delete all fitness and medical resources from the given permission types written by a
 * given app.
 */
@Singleton
class DeletePermissionTypesFromAppUseCase
@Inject
constructor(
    private val deleteFitnessPermissionTypesFromAppUseCase:
        IDeleteFitnessPermissionTypesFromAppUseCase,
    private val deleteMedicalPermissionTypesFromAppUseCase:
        IDeleteMedicalPermissionTypesFromAppUseCase,
    private val revokeAllHealthPermissionsUseCase: RevokeAllHealthPermissionsUseCase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) :
    BaseUseCase<DeletePermissionTypesFromAppUseCase.Input, Unit>(dispatcher),
    IDeletePermissionTypesFromAppUseCase {

    data class Input(
        val packageName: String,
        val permissions: Set<HealthPermissionType>,
        val removePermissions: Boolean = false,
    )

    override suspend fun execute(input: Input) = coroutineScope {
        val fitnessPermissions = input.permissions.filterIsInstance<FitnessPermissionType>().toSet()
        val medicalPermissions = input.permissions.filterIsInstance<MedicalPermissionType>().toSet()

        val deleteFitness = async { deleteFitnessData(input.packageName, fitnessPermissions) }
        val deleteMedical = async { deleteMedicalData(input.packageName, medicalPermissions) }

        if (input.removePermissions) {
            val revokeAccess = async { revokeAllHealthPermissionsUseCase.invoke(input.packageName) }
            revokeAccess.await()
        }
        val fitnessRes = deleteFitness.await()
        val medicalRes = deleteMedical.await()

        if (fitnessRes is UseCaseResults.Failed) {
            throw fitnessRes.exception
        }
        if (medicalRes is UseCaseResults.Failed) {
            throw medicalRes.exception
        }
    }

    private suspend fun deleteFitnessData(
        packageName: String,
        permissions: Set<FitnessPermissionType>,
    ): UseCaseResults<Unit> {
        if (permissions.isEmpty()) {
            return UseCaseResults.Success(Unit)
        }
        return deleteFitnessPermissionTypesFromAppUseCase.invoke(
            DeleteFitnessPermissionTypesFromAppUseCase.Input(packageName, permissions)
        )
    }

    private suspend fun deleteMedicalData(
        packageName: String,
        permissions: Set<MedicalPermissionType>,
    ): UseCaseResults<Unit> {
        if (permissions.isEmpty()) {
            return UseCaseResults.Success(Unit)
        }
        return deleteMedicalPermissionTypesFromAppUseCase.invoke(
            DeleteMedicalPermissionTypesFromAppUseCase.Input(packageName, permissions)
        )
    }
}

interface IDeletePermissionTypesFromAppUseCase :
    UseCaseContract<DeletePermissionTypesFromAppUseCase.Input, Unit>
