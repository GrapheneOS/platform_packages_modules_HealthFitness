/**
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
package com.android.healthconnect.controller.permissions.connectedapps.wear

import android.content.Context
import android.health.connect.accesslog.AccessLog
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.IGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.IRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionsInput
import com.android.healthconnect.controller.permissions.app.ILoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.connectedapps.ILoadHealthPermissionApps
import com.android.healthconnect.controller.permissions.data.FitnessPermissionStrings
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission.Companion.READ_HEALTH_DATA_IN_BACKGROUND
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.recentaccess.api.ILoadRecentAccessUseCase
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.HealthPermissionToDatatypeMapper.getPermissionType
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.utils.LocaleSorter.sortByLocale
import com.android.healthfitness.flags.AconfigFlagHelper
import com.android.healthfitness.flags.Flags
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class WearConnectedAppsViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val loadHealthPermissionApps: ILoadHealthPermissionApps,
    private val loadAppPermissionsStatusUseCase: ILoadAppPermissionsStatusUseCase,
    private val grantPermissionsStatusUseCase: GrantHealthPermissionUseCase,
    private val revokeHealthPermissionUseCase: RevokeHealthPermissionUseCase,
    private val grantHealthPermissionsUseCase: IGrantHealthPermissionsUseCase,
    private val revokeHealthPermissionsUseCase: IRevokeHealthPermissionsUseCase,
    private val loadRecentAccessUseCase: ILoadRecentAccessUseCase,
    private val healthPermissionReader: HealthPermissionReader,
) : ViewModel() {

    /** A list of [WearHealthAppData] representing wear apps with Health permissions. */
    val wearHealthApps = MutableStateFlow<List<WearHealthAppData>>(emptyList())

    /** A map of system health permissions grouped by category. */
    val systemHealthPermissionsByCategory =
        MutableStateFlow<Map<Int, List<HealthPermission>>>(emptyMap())

    /** A state flow of whether user chooses to show system apps, which by default is not-show. */
    val showSystemFlow = MutableStateFlow(false)

    init {
        if (!AconfigFlagHelper.isAppInfoReaderImprovementsEnabled()) {
            loadConnectedApps()
        }
    }

    fun loadConnectedApps() {
        viewModelScope.launch {
            loadWearHealthApps()
            systemHealthPermissionsByCategory.value = groupAndSortSystemPermissionsByCategory()
        }
    }

    private fun groupAndSortSystemPermissionsByCategory(): Map<Int, List<HealthPermission>> {
        val permissions =
            healthPermissionReader.getSystemHealthPermissions().map { perm ->
                FitnessPermission.fromPermissionString(perm)
            }

        // 1. Group fitness permissions by category
        val groupedByCategoryId =
            permissions
                .groupBy { permission ->
                    when (permission) {
                        is HealthPermission.FitnessPermission ->
                            HealthDataCategoryExtensions.safelyFromFitnessPermissionType(
                                permission.fitnessPermissionType
                            )
                        else -> {
                            Log.w(
                                TAG,
                                "Unhandled permission type: ${permission::class.java.simpleName}",
                            )
                            null
                        }
                    }
                }
                .filterKeys { it != null }
                .mapKeys { it.key!! }

        // 2. Determine the alphabetical display order for categories
        val sortedCategoryIds =
            HealthDataCategoryExtensions.getSortedDataCategoryToStringMap(context).keys

        // 3. Construct the ordered map and sort inner permissions alphabetically
        val result = LinkedHashMap<Int, List<HealthPermission>>()
        sortedCategoryIds.forEach { categoryId ->
            groupedByCategoryId[categoryId]?.let { categoryPermissions ->
                // Sort fitness permissions alphabetically by their localized labels
                // Including the filter in case there are other permissions in the future
                val sortedPermissions =
                    categoryPermissions
                        .filterIsInstance<HealthPermission.FitnessPermission>()
                        .sortByLocale { permission ->
                            context.getString(
                                FitnessPermissionStrings.fromPermissionType(
                                        permission.fitnessPermissionType
                                    )
                                    .uppercaseLabel
                            )
                        }
                result[categoryId] = sortedPermissions
            }
        }
        return result
    }

    private suspend fun loadWearHealthApps() {
        val newConnectedAppsInternal = mutableListOf<WearHealthAppData>()
        // Last 24 hours of access, sorted in descending order of time (most recent first)
        val allAccessLogs: List<AccessLog> =
            when (val loadAccessLogsResult = loadRecentAccessUseCase.invoke(Unit)) {
                is UseCaseResults.Success -> loadAccessLogsResult.data
                else -> {
                    Log.e(TAG, "Error loading recent access logs ")
                    emptyList()
                }
            }.filter {
                it.operationType == AccessLog.OperationType.OPERATION_TYPE_READ &&
                    it.recordTypes.size == 1
            }

        // Display only valid permissions for Wear
        val systemHealthPermissionStrings = healthPermissionReader.getSystemHealthPermissions()
        val validPermissions =
            systemHealthPermissionStrings + READ_HEALTH_DATA_IN_BACKGROUND.toString()
        val validFitnessPermissionTypes =
            systemHealthPermissionStrings
                .map { FitnessPermission.fromPermissionString(it) }
                .filterIsInstance<HealthPermission.FitnessPermission>()
                .map { it.fitnessPermissionType }
        val connectedApps =
            when (val res = loadHealthPermissionApps.invoke(Unit)) {
                is UseCaseResults.Success -> res.data
                is UseCaseResults.Failed -> {
                    Log.e(TAG, "Error loading connected apps", res.exception)
                    emptyList()
                }
            }
        connectedApps.forEach { connectedAppMetadata ->
            val packageName = connectedAppMetadata.appMetadata.packageName
            val healthPermissionStatus =
                loadAppPermissionsStatusUseCase.invoke(packageName).filter {
                    it.healthPermission.toString() in validPermissions
                }
            // get last access log for this app
            val healthPermissionTypesAccessLogs =
                allAccessLogs
                    .filter { it.packageName == packageName }
                    .map { it -> getPermissionType(it.recordTypes[0]) to it.accessTime }
                    .filter { (permissionType, _) -> permissionType in validFitnessPermissionTypes }
                    // group by recordType (Int)
                    .groupBy { it.first }
                    // pairs = (recordType to access times)
                    .mapValues { (_, pairs) -> pairs.maxOfOrNull { it.second } ?: Instant.EPOCH }
                    .filter { (permissionType, _) -> permissionType != null }
                    .map { (permissionType, mostRecentAccessTime) ->
                        PermissionsLastAccess(permissionType!!, mostRecentAccessTime)
                    }
                    .toList()

            newConnectedAppsInternal.add(
                WearHealthAppData(
                    packageName = packageName,
                    appMetadata = connectedAppMetadata.appMetadata,
                    isSystem = connectedAppMetadata.isSystem,
                    healthPermissionStatus = healthPermissionStatus,
                    accessLogs = healthPermissionTypesAccessLogs,
                    lastAccessTime =
                        healthPermissionTypesAccessLogs.maxOfOrNull { it.lastAccessTime },
                )
            )
        }

        wearHealthApps.value = newConnectedAppsInternal
    }

    fun updateShowSystem(showSystem: Boolean) {
        showSystemFlow.compareAndSet(!showSystem, showSystem)
    }

    /** Grant or revoke a specific permission for an app. */
    fun updatePermission(permission: HealthPermission, appMetadata: AppMetadata, grant: Boolean) {
        if (Flags.healthPermissionReaderImprovements()) {
            viewModelScope.launch {
                updatePermissionAndMaybeBackground(permission, appMetadata, grant)
            }
        } else {
            if (grant) {
                grantPermissionsStatusUseCase.invoke(appMetadata.packageName, permission.toString())
            } else {
                revokeHealthPermissionUseCase.invoke(appMetadata.packageName, permission.toString())
                val healthApp = wearHealthApps.value.firstOrNull { it.appMetadata == appMetadata }

                // If this was the last granted permission, also remove BG read
                if (healthApp?.shouldRevokeBackgroundReadAlongWith(permission) == true) {
                    revokeHealthPermissionUseCase.invoke(
                        appMetadata.packageName,
                        READ_HEALTH_DATA_IN_BACKGROUND.toString(),
                    )
                }
            }
            viewModelScope.launch { loadConnectedApps() }
        }
    }

    private suspend fun updatePermissionAndMaybeBackground(
        permission: HealthPermission,
        appMetadata: AppMetadata,
        isGranted: Boolean,
    ) {
        if (isGranted) {
            grantPermissionsAndLogFailures(appMetadata.packageName, listOf(permission.toString()))
        } else {
            val permissionsToRevoke = buildList {
                add(permission.toString())
                val healthApp = wearHealthApps.value.firstOrNull { it.appMetadata == appMetadata }
                // If this was the last granted permission, also remove BG read
                if (healthApp?.shouldRevokeBackgroundReadAlongWith(permission) == true) {
                    add(READ_HEALTH_DATA_IN_BACKGROUND.toString())
                }
            }
            revokePermissionsAndLogFailures(appMetadata.packageName, permissionsToRevoke)
        }
        loadConnectedApps()
    }

    /** Removes all non-system apps from accessing a specific fitness permission. */
    fun removeFitnessPermissionForAllApps(permission: HealthPermission) {
        if (Flags.healthPermissionReaderImprovements()) {
            viewModelScope.launch {
                removeFitnessPermissionAndMaybeBackgroundForAllApps(permission)
            }
        } else {
            val permissionStr = permission.toString()

            wearHealthApps.value
                .filterNot { it.isSystem }
                .forEach { wearHealthApp ->
                    revokeHealthPermissionUseCase.invoke(
                        wearHealthApp.appMetadata.packageName,
                        permissionStr,
                    )
                    if (wearHealthApp.shouldRevokeBackgroundReadAlongWith(permission)) {
                        revokeHealthPermissionUseCase.invoke(
                            wearHealthApp.appMetadata.packageName,
                            READ_HEALTH_DATA_IN_BACKGROUND.toString(),
                        )
                    }
                }

            viewModelScope.launch { loadConnectedApps() }
        }
    }

    private suspend fun removeFitnessPermissionAndMaybeBackgroundForAllApps(
        permission: HealthPermission
    ) {
        val permissionStr = permission.toString()

        wearHealthApps.value
            .filterNot { it.isSystem }
            .forEach { wearHealthApp ->
                val permissionsToRevoke = buildList {
                    add(permissionStr)
                    if (wearHealthApp.shouldRevokeBackgroundReadAlongWith(permission)) {
                        add(READ_HEALTH_DATA_IN_BACKGROUND.toString())
                    }
                }

                revokePermissionsAndLogFailures(
                    wearHealthApp.appMetadata.packageName,
                    permissionsToRevoke,
                )
            }

        loadConnectedApps()
    }

    private suspend fun revokePermissionsAndLogFailures(
        packageName: String,
        permissionsToRevoke: List<String>,
    ) {
        val input = RevokeHealthPermissionsInput(packageName, permissionsToRevoke)

        when (val revokeResult = revokeHealthPermissionsUseCase.invoke(input)) {
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Error revoking permissions: ${revokeResult.exception.toString()}")
            }
            is UseCaseResults.Success -> {
                logFailedPermissionChanges(revokeResult.data, permissionsToRevoke, false)
            }
        }
    }

    private suspend fun grantPermissionsAndLogFailures(
        packageName: String,
        permissionsToGrant: List<String>,
    ) {
        val input = GrantHealthPermissionsInput(packageName, permissionsToGrant)

        when (val grantResult = grantHealthPermissionsUseCase.invoke(input)) {
            is UseCaseResults.Failed -> {
                Log.e(TAG, "Error granting permissions: ${grantResult.exception.toString()}")
            }
            is UseCaseResults.Success -> {
                logFailedPermissionChanges(grantResult.data, permissionsToGrant, true)
            }
        }
    }

    private fun logFailedPermissionChanges(
        changedPermissions: List<String>,
        requestedPermissions: List<String>,
        wasGrant: Boolean,
    ) {
        if (changedPermissions.size == requestedPermissions.size) return

        val unsuccessfulChanges = requestedPermissions.filterNot { changedPermissions.contains(it) }
        Log.e(
            TAG,
            "${if (wasGrant) "Grant" else "Revoke"} permissions has been unsuccessful for: ${unsuccessfulChanges.joinToString()}",
        )
    }

    companion object {
        private const val TAG = "WearConnectedAppsVM"
    }
}
