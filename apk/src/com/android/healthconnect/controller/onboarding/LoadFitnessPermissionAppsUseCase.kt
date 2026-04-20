/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.healthconnect.controller.onboarding

import android.content.Context
import android.content.pm.PackageManager
import android.health.connect.HealthApp
import android.health.connect.HealthPermissions
import com.android.healthconnect.controller.permissions.api.GetHealthPermissionsFlagsUseCase
import com.android.healthconnect.controller.permissions.api.IGetHealthAppsUseCase
import com.android.healthconnect.controller.permissions.app.LoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthfitness.flags.AconfigFlagHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Loads all apps which have at least one fitness permission and whether at least one fitness
 * permission is allowed.
 */
@Singleton
class LoadFitnessPermissionAppsUseCase
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val healthPermissionReader: HealthPermissionReader,
    private val loadAppPermissionsStatusUseCase: LoadAppPermissionsStatusUseCase,
    private val appInfoReader: AppInfoReader,
    private val getHealthPermissionsFlagsUseCase: GetHealthPermissionsFlagsUseCase,
    private val getHealthAppsUseCase: IGetHealthAppsUseCase,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) :
    BaseUseCase<Unit, List<ConnectedFitnessAppMetadata>>(dispatcher),
    ILoadFitnessPermissionAppsUseCase {

    override suspend fun execute(unit: Unit): List<ConnectedFitnessAppMetadata> {
        return if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
            newExecute()
        } else {
            legacyExecute()
        }
    }

    private suspend fun legacyExecute(): List<ConnectedFitnessAppMetadata> {
        val appsWithHealthPermissions = healthPermissionReader.getAppsWithHealthPermissions()
        val connectedApps = mutableListOf<ConnectedFitnessAppMetadata>()

        connectedApps.addAll(
            appsWithHealthPermissions
                .filterNot { it.value }
                .keys
                .mapNotNull { packageName ->
                    val metadata = appInfoReader.getAppMetadata(packageName)

                    val healthPermissionsList = loadAppPermissionsStatusUseCase.invoke(packageName)
                    val fitnessPermissions =
                        healthPermissionsList
                            .map { it.healthPermission }
                            .filterIsInstance<HealthPermission.FitnessPermission>()

                    if (fitnessPermissions.isEmpty()) {
                        // not a fitness app
                        return@mapNotNull null
                    }

                    val grantedFitnessPermissions =
                        healthPermissionsList
                            .filter { it.isGranted }
                            .map { it.healthPermission }
                            .filterIsInstance<HealthPermission.FitnessPermission>()

                    val isConnected = grantedFitnessPermissions.isNotEmpty()
                    if (!isConnected) {
                        // Check if any permission has been denied
                        val permissionFlags =
                            getHealthPermissionsFlagsUseCase.invoke(
                                packageName,
                                fitnessPermissions.map { it.toString() }.toList(),
                            )

                        val userSetOrFixedPermissions =
                            permissionFlags
                                .filter { (_, flags) ->
                                    flags.and(PackageManager.FLAG_PERMISSION_USER_FIXED) != 0 ||
                                        flags.and(PackageManager.FLAG_PERMISSION_USER_SET) != 0
                                }
                                .keys
                                .toList()

                        if (userSetOrFixedPermissions.isNotEmpty()) {
                            return@mapNotNull null
                        }
                    }

                    val onboardingIntent =
                        healthPermissionReader.getOnboardingActivityIntent(context, packageName)
                    if (onboardingIntent != null) {
                        ConnectedFitnessAppMetadata(metadata, isConnected, true)
                    } else {
                        ConnectedFitnessAppMetadata(metadata, isConnected, false)
                    }
                }
        )
        return connectedApps.sortedWith(
            // Show connected apps first
            compareBy<ConnectedFitnessAppMetadata> { if (it.isConnected) 0 else 1 }
                .thenBy { it.appMetadata.appName }
        )
    }

    private suspend fun newExecute(): List<ConnectedFitnessAppMetadata> {
        val healthApps =
            when (val result = getHealthAppsUseCase.invoke(Unit)) {
                is UseCaseResults.Success -> result.data
                is UseCaseResults.Failed -> throw result.exception
            }

        return coroutineScope {
            healthApps
                .filter { !it.isSystem && it.isEligibleFitnessApp() }
                .map { fitnessApp ->
                    async {
                        val packageName = fitnessApp.packageName()
                        val metadata = appInfoReader.getAppMetadata(packageName)
                        val hasOnboarding =
                            healthPermissionReader.getOnboardingActivityIntent(
                                context,
                                packageName,
                            ) != null

                        ConnectedFitnessAppMetadata(
                            appMetadata = metadata,
                            isConnected = fitnessApp.isFitnessGranted(),
                            hasOnboarding = hasOnboarding,
                        )
                    }
                }
                .awaitAll()
                .sortedWith(
                    // TODO (b/416744614) additional sorting criteria for apps
                    // Show connected apps first
                    compareByDescending<ConnectedFitnessAppMetadata> { it.isConnected }
                        .thenBy { it.appMetadata.appName }
                )
        }
    }

    /**
     * Encapsulates the filtering logic:
     * 1. Must declare fitness permissions.
     * 2. If not connected, must not have been explicitly denied by the user.
     */
    private fun HealthApp.isEligibleFitnessApp(): Boolean {
        if (healthPermissionStatus().fitnessStatus() == HealthPermissions.PERMISSION_STATUS_NONE)
            return false
        if (isFitnessGranted()) return true

        // TODO(b/495307791): Call aggregated backend to determine if a fitness permission has been
        // denied
        val permissionFlags =
            getHealthPermissionsFlagsUseCase.invoke(
                packageName(),
                HealthPermissions.getAllFitnessPermissions().toList(),
            )

        return permissionFlags.none { (_, flags) ->
            flags.and(PackageManager.FLAG_PERMISSION_USER_FIXED) != 0 ||
                flags.and(PackageManager.FLAG_PERMISSION_USER_SET) != 0
        }
    }

    private fun HealthApp.isFitnessGranted(): Boolean =
        healthPermissionStatus().fitnessStatus() ==
            HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED ||
            healthPermissionStatus().fitnessStatus() ==
                HealthPermissions.PERMISSION_STATUS_GRANTED_NOT_DECLARED
}

data class ConnectedFitnessAppMetadata(
    val appMetadata: AppMetadata,
    var isConnected: Boolean,
    val hasOnboarding: Boolean = false,
)

interface ILoadFitnessPermissionAppsUseCase {
    suspend fun invoke(input: Unit): UseCaseResults<List<ConnectedFitnessAppMetadata>>
}
