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

import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import androidx.core.os.asOutcomeReceiver
import com.android.healthconnect.controller.permissions.api.IGetHealthAppsUseCase
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.MedicalDataSourceReader
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthfitness.flags.AconfigFlagHelper
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Use case to delete all [MedicalDataSource]s and corresponding [MedicalResource]s stored in Health
 * Connect.
 */
@Singleton
class DeleteAllMedicalDataUseCase
@Inject
constructor(
    private val healthConnectManager: HealthConnectManager?,
    private val healthPermissionReader: HealthPermissionReader,
    private val medicalDataSourceReader: MedicalDataSourceReader,
    private val getHealthAppsUseCase: IGetHealthAppsUseCase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BaseUseCase<Unit, Unit>(dispatcher), IDeleteAllMedicalDataUseCase {

    override suspend fun execute(input: Unit) {
        checkNotNull(healthConnectManager) { "Health Connect is not available on this device" }
        appsWithMedicalPermissions()
            .flatMap { medicalDataSourceReader.fromPackageName(it) }
            .forEach { dataSource ->
                suspendCancellableCoroutine<Void?> { continuation ->
                    healthConnectManager.deleteMedicalDataSourceWithData(
                        dataSource.id,
                        dispatcher.asExecutor(),
                        continuation.asOutcomeReceiver(),
                    )
                }
            }
    }

    private suspend fun appsWithMedicalPermissions(): List<String> {
        return if (!AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
            healthPermissionReader.getAppsWithMedicalPermissions()
        } else {
            when (val result = getHealthAppsUseCase.invoke(Unit)) {
                is UseCaseResults.Success -> {
                    result.data
                        .filter {
                            !it.isSystem &&
                                it.healthPermissionStatus().medicalStatus() !=
                                    PERMISSION_STATUS_NONE
                        }
                        .map { it.packageName() }
                }
                is UseCaseResults.Failed -> {
                    throw result.exception
                }
            }
        }
    }
}

interface IDeleteAllMedicalDataUseCase : UseCaseContract<Unit, Unit>
