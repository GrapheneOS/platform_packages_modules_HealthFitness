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

import android.health.connect.DeleteMedicalResourcesRequest
import android.health.connect.HealthConnectManager
import androidx.core.os.asOutcomeReceiver
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.toMedicalResourceType
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteHealthPermissionTypes
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/** Use case to delete all medical resources from the given permission type (e.g. Immunization). */
@Singleton
class DeleteMedicalPermissionTypesUseCase
@Inject
constructor(
    private val healthConnectManager: HealthConnectManager?,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) :
    BaseUseCase<DeleteHealthPermissionTypes, Unit>(dispatcher),
    IDeleteMedicalPermissionTypesUseCase {

    override suspend fun execute(input: DeleteHealthPermissionTypes) {
        checkNotNull(healthConnectManager) { "Health Connect is not available on this device" }
        val deleteRequest = DeleteMedicalResourcesRequest.Builder()
        input.healthPermissionTypes.filterIsInstance<MedicalPermissionType>().map { permissionType
            ->
            deleteRequest.addMedicalResourceType(toMedicalResourceType(permissionType))
        }

        suspendCancellableCoroutine<Void?> { continuation ->
            healthConnectManager.deleteMedicalResources(
                deleteRequest.build(),
                dispatcher.asExecutor(),
                continuation.asOutcomeReceiver(),
            )
        }
    }
}

interface IDeleteMedicalPermissionTypesUseCase : UseCaseContract<DeleteHealthPermissionTypes, Unit>
