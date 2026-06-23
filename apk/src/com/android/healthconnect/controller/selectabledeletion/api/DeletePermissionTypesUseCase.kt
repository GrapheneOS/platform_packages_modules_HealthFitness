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

import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteHealthPermissionTypes
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Use case to delete all fitness and medical resources from the given permission types. */
@Singleton
class DeletePermissionTypesUseCase
@Inject
constructor(
    private val deleteFitnessPermissionTypesUseCase: IDeleteFitnessPermissionTypesUseCase,
    private val deleteMedicalPermissionTypesUseCase: IDeleteMedicalPermissionTypesUseCase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BaseUseCase<DeleteHealthPermissionTypes, Unit>(dispatcher), IDeletePermissionTypesUseCase {

    override suspend fun execute(input: DeleteHealthPermissionTypes) = coroutineScope {
        val deleteFitness = async { maybeDeleteFitnessData(input) }
        val deleteMedical = async { maybeDeleteMedicalData(input) }
        val fitnessRes = deleteFitness.await()
        val medicalRes = deleteMedical.await()

        if (fitnessRes is UseCaseResults.Failed) {
            throw fitnessRes.exception
        }
        if (medicalRes is UseCaseResults.Failed) {
            throw medicalRes.exception
        }
    }

    private suspend fun maybeDeleteFitnessData(
        deletionRequest: DeleteHealthPermissionTypes
    ): UseCaseResults<Unit> {
        val isFitnessDataEmpty =
            deletionRequest.healthPermissionTypes
                .filterIsInstance<FitnessPermissionType>()
                .isEmpty()
        if (isFitnessDataEmpty) {
            return UseCaseResults.Success(Unit)
        }
        return deleteFitnessPermissionTypesUseCase.invoke(deletionRequest)
    }

    private suspend fun maybeDeleteMedicalData(
        deletionRequest: DeleteHealthPermissionTypes
    ): UseCaseResults<Unit> {
        val isMedicalDataEmpty =
            deletionRequest.healthPermissionTypes
                .filterIsInstance<MedicalPermissionType>()
                .isEmpty()
        if (isMedicalDataEmpty) {
            return UseCaseResults.Success(Unit)
        }
        return deleteMedicalPermissionTypesUseCase.invoke(deletionRequest)
    }
}

interface IDeletePermissionTypesUseCase : UseCaseContract<DeleteHealthPermissionTypes, Unit>
