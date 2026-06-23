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

import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Use case to delete all records stored in Health Connect without any filter. */
@Singleton
class DeleteAllDataUseCase
@Inject
constructor(
    private val deleteAllFitnessDataUseCase: IDeleteAllFitnessDataUseCase,
    private val deleteAllMedicalDataUseCase: IDeleteAllMedicalDataUseCase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BaseUseCase<Unit, Unit>(dispatcher), IDeleteAllDataUseCase {

    override suspend fun execute(input: Unit) = coroutineScope {
        val deleteFitnessData = async { deleteAllFitnessDataUseCase.invoke(Unit) }
        val deleteMedicalData = async { deleteAllMedicalDataUseCase.invoke(Unit) }
        val fitnessRes = deleteFitnessData.await()
        val medicalRes = deleteMedicalData.await()

        if (fitnessRes is UseCaseResults.Failed) {
            throw fitnessRes.exception
        }
        if (medicalRes is UseCaseResults.Failed) {
            throw medicalRes.exception
        }
    }
}

interface IDeleteAllDataUseCase : UseCaseContract<Unit, Unit>
