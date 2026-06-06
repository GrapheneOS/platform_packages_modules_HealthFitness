/**
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.healthconnect.controller.shared

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.PackageManager.PackageInfoFlags
import android.content.pm.PackageManager.ResolveInfoFlags
import android.health.connect.HealthConnectManager
import android.health.connect.HealthConnectManager.ACTION_SHOW_ONBOARDING
import android.health.connect.HealthPermissions
import android.health.connect.HealthPermissions.getNormalHealthPermissions
import android.health.connect.HealthPermissions.isPermissionEnabled
import android.health.connect.common.PermissionUtils
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SymptomRecord
import android.os.Process
import androidx.annotation.VisibleForTesting
import com.android.healthconnect.controller.permissions.api.GetHealthPermissionsFlagsUseCase
import com.android.healthconnect.controller.permissions.api.SetHealthPermissionsUserFixedFlagValueUseCase
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.AdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.Companion.isAdditionalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.Companion.isFitnessReadPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.Companion.isMedicalReadPermission
import com.android.healthconnect.controller.shared.app.AppPermissionsType
import com.android.healthfitness.flags.AconfigFlagHelper
import com.android.modules.utils.build.SdkLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Class that reads permissions declared by Health Connect clients as a string array in their XML
 * resources. See android.health.connect.HealthPermissions
 */
@Singleton
class HealthPermissionReader
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val setHealthPermissionsUserFixedFlagValueUseCase:
        SetHealthPermissionsUserFixedFlagValueUseCase,
    private val getHealthPermissionsFlagsUseCase: GetHealthPermissionsFlagsUseCase,
) {

    companion object {
        private const val HEALTH_PERMISSION_GROUP = "android.permission-group.HEALTH"
        private const val RESOLVE_INFO_FLAG: Long = PackageManager.MATCH_ALL.toLong()
        private const val PACKAGE_INFO_PERMISSIONS_FLAG: Long =
            PackageManager.GET_PERMISSIONS.toLong()

        /**
         * Determines if an app's permission group is user-sensitive. If an app is not user
         * sensitive, then it is considered a system app, and hidden in the UI by default.
         *
         * This logic is copied from PermissionController/AppPermGroupUiInfoLiveData because we want
         * to achieve consistent numbers as showed in Settings->PermissionManager.
         *
         * @param permFlags the permission flags corresponding to the permissions requested by a
         *   given app
         * @param packageFlags flag of
         *   [android.R.styleable#AndroidManifestUsesPermission&lt;uses-permission&gt;] tag included
         *   under &lt;manifest&gt
         * @return Whether or not this package requests a user sensitive permission
         */
        private fun isUserSensitive(permFlags: Int?, packageFlags: Int?): Boolean {
            if (permFlags == null || packageFlags == null) {
                return true
            }
            val granted =
                packageFlags and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 &&
                    permFlags and PackageManager.FLAG_PERMISSION_REVOKED_COMPAT == 0
            return if (granted) {
                permFlags and PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED != 0
            } else {
                permFlags and PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED != 0
            }
        }
    }

    /**
     * Returns a list of app packageNames that have declared at least one health permission
     * (additional or data type).
     *
     * @return a map of apps to a boolean representing whether this app is a system app
     */
    @Deprecated(
        "The getAppsWithHealthPermissions method will be removed once the health_permission_reader_improvements flag is fully incorporated. Use GetHealthAppsUseCase instead."
    )
    fun getAppsWithHealthPermissions(): Map<String, Boolean> {
        return if (
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH) &&
                SdkLevel.isAtLeastB()
        ) {
            // On Wear, do not depend on intent filter, instead, query apps by requested
            // permissions.
            getPackagesRequestingSystemHealthPermissions()
        } else {
            // On handheld devices, require intent filter or split permission.
            getPackagesRequestingHealthPermissions()
        }
    }

    /**
     * Identifies apps that have health permissions requested.
     *
     * This function queries all apps and search for non-system apps that have requested at least
     * one health permissions. This function relies on either health rationale intent filter or
     * split permission.
     *
     * @return a map from app package names that have requested at least one health permission to a
     *   boolean representing they are system apps
     */
    private fun getPackagesRequestingHealthPermissions(): Map<String, Boolean> {
        val packages =
            context.packageManager.getInstalledPackagesAsUser(
                PackageManager.GET_PERMISSIONS,
                Process.myUserHandle().identifier,
            )
        // TODO: b/402532889 - Retrieve intent filter from packageInfo
        val appsWithHealthIntent = appsWithDeclaredIntent()
        val healthPermissions = getHealthPermissions()

        return if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            getPackagesRequestingHealthPermissionsSharedUid(
                packages,
                appsWithHealthIntent,
                healthPermissions,
            )
        } else {
            getPackagesRequestingHealthPermissionsLegacy(
                packages,
                appsWithHealthIntent,
                healthPermissions,
            )
        }
    }

    private fun getPackagesRequestingHealthPermissionsSharedUid(
        packages: List<PackageInfo>,
        appsWithHealthIntent: List<String>,
        healthPermissions: List<String>,
    ): Map<String, Boolean> {
        val healthApps = mutableMapOf<String, Boolean>()
        val uidToPackages = packages.groupBy { it.applicationInfo!!.uid }
        for ((uid, groupInfos) in uidToPackages) {

            // 1. Check if any package in group has health permissions
            val healthRequesters = groupInfos.filter { info ->
                PermissionUtils.isPackageRequestingHealthPermissions(
                    context,
                    info,
                    /* includeImplicit= */ true,
                )
            }
            if (healthRequesters.isEmpty()) continue

            // 2. Strictest Transparency Policy (Selective Veto)
            val anyExplicitRequester = healthRequesters.any { info ->
                PermissionUtils.isPackageRequestingHealthPermissions(
                    context,
                    info,
                    /* includeImplicit= */ false,
                )
            }
            if (anyExplicitRequester) {
                val isUidCompliant =
                    PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        context.packageManager,
                        groupInfos.first().packageName,
                        context,
                        RESOLVE_INFO_FLAG,
                    )
                if (!isUidCompliant) {
                    // Veto the group: at least one package in the UID group lacks rationale
                    // intent
                    continue
                }
            }

            // 3. Determine if group is compatible (Rationale intent or Split Permission)
            val isCompatible =
                groupInfos.any { appsWithHealthIntent.contains(it.packageName) } ||
                    healthRequesters.any { isBodySensorSplitPermissionApp(it.packageName) }
            if (!isCompatible) continue

            // 4. Calculate isSystem for the group
            var isGroupSystem = true
            for (info in healthRequesters) {
                val packageName = info.packageName
                val hasIntentFilter = appsWithHealthIntent.contains(packageName)
                val requestedPermissions =
                    info.requestedPermissions!!.filter { it in healthPermissions }

                val permissionsToCheckFlags =
                    when {
                        hasIntentFilter -> filterInvalidAdditionalPermissions(requestedPermissions)
                        else -> requestedPermissions
                    }
                if (permissionsToCheckFlags.isEmpty()) continue

                val permissionToFlags =
                    getHealthPermissionsFlagsUseCase(packageName, permissionsToCheckFlags)

                // Check if split permission has right flags (preserving original logic)
                if (
                    !hasIntentFilter &&
                        permissionsToCheckFlags.any {
                            permissionToFlags[it]?.and(
                                PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED
                            ) == 0
                        }
                ) {
                    continue
                }

                val isPkgSystem = permissionsToCheckFlags.all { permission ->
                    val index = info.requestedPermissions!!.indexOf(permission)
                    !isUserSensitive(
                        permissionToFlags[permission],
                        info.requestedPermissionsFlags?.getOrNull(index),
                    )
                }
                if (!isPkgSystem) {
                    isGroupSystem = false
                    break
                }
            }

            // 5. Inheritance: Add all packages in group
            for (info in groupInfos) {
                healthApps[info.packageName] = isGroupSystem
            }
        }
        return healthApps
    }

    private fun getPackagesRequestingHealthPermissionsLegacy(
        packages: List<PackageInfo>,
        appsWithHealthIntent: List<String>,
        healthPermissions: List<String>,
    ): Map<String, Boolean> {
        val healthApps = mutableMapOf<String, Boolean>()
        for (info in packages) {
            val packageName = info.packageName
            val hasIntentFilter = appsWithHealthIntent.contains(packageName)
            val requestedPermissions =
                info.requestedPermissions?.filter { it in healthPermissions } ?: continue
            if (requestedPermissions.isEmpty()) continue

            // Select the permissions we will later check flags for.
            val permissionsToCheckFlags =
                when {
                    hasIntentFilter -> filterInvalidAdditionalPermissions(requestedPermissions)
                    SdkLevel.isAtLeastB() &&
                        requestedPermissions.size == 1 &&
                        requestedPermissions.contains(HealthPermissions.READ_HEART_RATE) ->
                        requestedPermissions
                    SdkLevel.isAtLeastB() &&
                        requestedPermissions.size == 2 &&
                        requestedPermissions.contains(HealthPermissions.READ_HEART_RATE) &&
                        requestedPermissions.contains(
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        ) -> requestedPermissions
                    else -> continue
                }
            if (permissionsToCheckFlags.isEmpty()) continue

            val permissionToFlags =
                getHealthPermissionsFlagsUseCase(packageName, permissionsToCheckFlags)

            // Check if split permission has right flags.
            if (
                !hasIntentFilter &&
                    permissionsToCheckFlags.any {
                        permissionToFlags[it]?.and(
                            PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED
                        ) == 0
                    }
            )
                continue

            // Check if this app is a system app.
            val isSystem = permissionsToCheckFlags.all { permission ->
                val index = info.requestedPermissions!!.indexOf(permission)
                !isUserSensitive(
                    permissionToFlags[permission],
                    info.requestedPermissionsFlags?.getOrNull(index),
                )
            }
            healthApps[packageName] = isSystem
        }
        return healthApps
    }

    /**
     * Identifies apps that have system health permissions requested.
     *
     * This function queries all apps and search for non-system apps that have requested at least
     * one health permissions. This function does not rely on health rationale intent filter.
     *
     * @return a map from app package names that have requested at least one system health
     *   permission to a boolean representing they are system apps
     */
    private fun getPackagesRequestingSystemHealthPermissions(): Map<String, Boolean> {
        val packages =
            context.packageManager.getInstalledPackagesAsUser(
                PackageManager.GET_PERMISSIONS,
                Process.myUserHandle().identifier,
            )
        val systemHealthPermissions = getSystemHealthPermissions()

        return if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            getPackagesRequestingSystemHealthPermissionsSharedUid(packages, systemHealthPermissions)
        } else {
            getPackagesRequestingSystemHealthPermissionsLegacy(packages, systemHealthPermissions)
        }
    }

    private fun getPackagesRequestingSystemHealthPermissionsSharedUid(
        packages: List<PackageInfo>,
        systemHealthPermissions: List<String>,
    ): Map<String, Boolean> {
        val healthApps = mutableMapOf<String, Boolean>()
        val uidToPackages = packages.groupBy { it.applicationInfo!!.uid }
        for ((uid, groupInfos) in uidToPackages) {

            val healthRequesters = groupInfos.filter { info ->
                info.requestedPermissions?.any { it in systemHealthPermissions } == true
            }
            if (healthRequesters.isEmpty()) continue

            var isGroupNotSystem = false
            for (info in healthRequesters) {
                val requestedSystemHealthPermissions =
                    info.requestedPermissions!!
                        .withIndex()
                        .filter { systemHealthPermissions.contains(it.value) }
                        .associate { it.index to it.value }

                val allPermFlags =
                    getHealthPermissionsFlagsUseCase(
                        info.packageName,
                        requestedSystemHealthPermissions.values.toList(),
                    )
                val isNotSystemApp =
                    requestedSystemHealthPermissions.any { (index, permissionName) ->
                        isUserSensitive(
                            allPermFlags[permissionName],
                            info.requestedPermissionsFlags?.getOrNull(index),
                        )
                    }
                if (isNotSystemApp) {
                    isGroupNotSystem = true
                    break
                }
            }

            for (info in groupInfos) {
                healthApps[info.packageName] = !isGroupNotSystem
            }
        }
        return healthApps
    }

    private fun getPackagesRequestingSystemHealthPermissionsLegacy(
        packages: List<PackageInfo>,
        systemHealthPermissions: List<String>,
    ): Map<String, Boolean> {
        val healthApps = mutableMapOf<String, Boolean>()
        for (info in packages) {
            val packageName = info.packageName
            val requestedPermissions = info.requestedPermissions ?: continue

            // Create a subset of requestedPermissions, where only system health permissions are
            // included. This is because HealthConnect service enforceValidHealthPermissions before
            // getPermissionFlags, and we're only interested in system health permissions in
            // displaying wear UI.
            val requestedSystemHealthPermissions =
                requestedPermissions
                    .withIndex()
                    .filter { (_, permissionName) ->
                        systemHealthPermissions.contains(permissionName)
                    }
                    .associate { (index, permissionName) -> index to permissionName }
            if (requestedSystemHealthPermissions.isEmpty()) {
                continue
            }

            // Use permission flags to determine whether an app is user-sensitive.
            // This is a HealthConnect service call to get permission flags.
            val allPermFlags =
                getHealthPermissionsFlagsUseCase(
                    packageName,
                    requestedSystemHealthPermissions.values.toList(),
                )
            val isNotSystemApp = requestedSystemHealthPermissions.any { (index, permissionName) ->
                isUserSensitive(
                    allPermFlags[permissionName],
                    info.requestedPermissionsFlags?.getOrNull(index),
                )
            }
            healthApps.put(packageName, !isNotSystemApp)
        }
        return healthApps
    }

    /**
     * Returns whether the app is considered a "split-permission" app (i.e. an app that is only
     * using health permissions as a result of a split-permission auto-migration of the legacy
     * body-sensor permission).
     */
    @Deprecated(
        "The isBodySensorSplitPermissionApp method will be removed once the health_permission_reader_improvements flag is fully incorporated. Use IsBodySensorSplitPermissionAppUseCase instead."
    )
    fun isBodySensorSplitPermissionApp(packageName: String): Boolean {
        // TODO(b/512467793): Convert to its own use case
        if (!SdkLevel.isAtLeastB()) return false
        return try {
            val packageInfo =
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            val requestedPermissions = packageInfo.requestedPermissions?.toList() ?: return false
            val healthPermissions = getHealthPermissions()
            val filteredPermissions = requestedPermissions.filter { it in healthPermissions }

            if (filteredPermissions.isEmpty()) {
                return false
            }

            val canPotentiallyBeSplitPermissions =
                when (filteredPermissions.size) {
                    1 -> filteredPermissions.contains(HealthPermissions.READ_HEART_RATE)
                    2 ->
                        filteredPermissions.contains(HealthPermissions.READ_HEART_RATE) &&
                            filteredPermissions.contains(
                                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                            )
                    else -> false
                }

            if (!canPotentiallyBeSplitPermissions) {
                return false
            }

            getHealthPermissionsFlagsUseCase(packageName, filteredPermissions).values.all { flags ->
                flags?.and(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED) ==
                    PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED
            }
        } catch (e: NameNotFoundException) {
            false
        }
    }

    @Deprecated(
        "The getAppsWithFitnessPermissions method will be removed once the health_permission_reader_improvements flag is fully incorporated. Use GetHealthAppsUseCase and filter for fitnessStatus instead."
    )
    fun getAppsWithFitnessPermissions(): List<String> {
        return try {
            appsWithDeclaredIntent().filter {
                getValidHealthPermissions(it)
                    .filterIsInstance<HealthPermission.FitnessPermission>()
                    .isNotEmpty()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Deprecated(
        "The getAppsWithMedicalPermissions method will be removed once the health_permission_reader_improvements flag is fully incorporated. Use GetHealthAppsUseCase and filter for medicalStatus instead."
    )
    fun getAppsWithMedicalPermissions(): List<String> {
        return try {
            appsWithDeclaredIntent().filter {
                getValidHealthPermissions(it)
                    .filterIsInstance<HealthPermission.MedicalPermission>()
                    .isNotEmpty()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun appsWithDeclaredIntent(): List<String> {
        return context.packageManager
            .queryIntentActivities(
                PermissionUtils.getHealthPermissionsUsageIntent(null),
                ResolveInfoFlags.of(RESOLVE_INFO_FLAG),
            )
            .map { it.activityInfo.packageName }
            .distinct()
    }

    /**
     * Identifies apps that have the old permissions declared - they need to update before
     * continuing to sync with Health Connect.
     */
    @Deprecated(
        "The getAppsWithOldHealthPermissions method will be removed once the health_permission_reader_improvements flag is fully incorporated. Use GetHealthAppsUseCase and filter for legacyStatus instead."
    )
    fun getAppsWithOldHealthPermissions(): List<String> {
        return try {
            val oldPermissionsRationale = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
            val oldPermissionsMetaDataKey = "health_permissions"
            val intent = Intent(oldPermissionsRationale)
            val resolveInfoList =
                context.packageManager
                    .queryIntentActivities(intent, PackageManager.GET_META_DATA)
                    .filter { resolveInfo -> resolveInfo.activityInfo != null }
                    .filter { resolveInfo -> resolveInfo.activityInfo.metaData != null }
                    .filter { resolveInfo ->
                        resolveInfo.activityInfo.metaData.getInt(oldPermissionsMetaDataKey) != -1
                    }

            resolveInfoList.map { it.activityInfo.packageName }.distinct()
        } catch (e: NameNotFoundException) {
            emptyList()
        }
    }

    /**
     * Returns a list of health permissions declared by an app that can be rendered in our UI. This
     * also filters out invalid additional permissions.
     */
    fun getValidHealthPermissions(packageName: String): List<HealthPermission> {
        // TODO(b/512467793): Convert to its own use case
        return try {
            if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
                if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
                    PermissionUtils.getValidRequestedHealthPermissionsForUid(
                            context.packageManager,
                            packageName,
                            context,
                        )
                        .mapNotNull { permission -> parsePermission(permission) }
                } else {
                    val appInfo =
                        context.packageManager.getPackageInfo(
                            packageName,
                            PackageInfoFlags.of(PACKAGE_INFO_PERMISSIONS_FLAG),
                        )

                    PermissionUtils.getValidRequestedHealthPermissions(
                            context,
                            appInfo,
                            /* includeImplicit = */ true,
                        )
                        .mapNotNull { permission -> parsePermission(permission) }
                }
            } else {
                filterInvalidAdditionalPermissions(getDeclaredHealthPermissions(packageName))
                    .mapNotNull { permission -> parsePermission(permission) }
            }
        } catch (e: NameNotFoundException) {
            emptyList()
        }
    }

    private fun filterInvalidAdditionalPermissions(
        declaredPermissions: List<String>
    ): List<String> {
        val unfilteredPermissions = declaredPermissions.mapNotNull { parsePermission(it) }
        val filteredPermissions = maybeFilterOutAdditionalIfNotValid(unfilteredPermissions)
        return filteredPermissions.map { it.toString() }
    }

    /**
     * Filers out invalid additional permissions. READ_HEALTH_DATA_HISTORY is valid if at least one
     * FITNESS READ permission is declared. READ_HEALTH_DATA_IN_BACKGROUND is valid if at least one
     * HEALTH READ permission is declared.
     */
    @VisibleForTesting
    fun maybeFilterOutAdditionalIfNotValid(
        declaredPermissions: List<HealthPermission>
    ): List<HealthPermission> {
        val historyReadDeclared =
            declaredPermissions.filterIsInstance<AdditionalPermission>().any {
                it == AdditionalPermission.READ_HEALTH_DATA_HISTORY
            }
        val backgroundReadDeclared =
            declaredPermissions.filterIsInstance<AdditionalPermission>().any {
                it == AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND
            }
        val atLeastOneFitnessReadDeclared = declaredPermissions.any { isFitnessReadPermission(it) }
        val atLeastOneMedicalReadDeclared = declaredPermissions.any { isMedicalReadPermission(it) }
        val atLeastOneHealthReadDeclared =
            atLeastOneFitnessReadDeclared || atLeastOneMedicalReadDeclared

        var result = declaredPermissions.toMutableList()
        if (historyReadDeclared && !atLeastOneFitnessReadDeclared) {
            result =
                result
                    .filterNot { it == AdditionalPermission.READ_HEALTH_DATA_HISTORY }
                    .toMutableList()
        }
        if (backgroundReadDeclared && !atLeastOneHealthReadDeclared) {
            result =
                result
                    .filterNot { it == AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND }
                    .toMutableList()
        }
        return result.toList()
    }

    /** Returns a list of health permissions that are declared by an app. */
    fun getDeclaredHealthPermissions(packageName: String): List<String> {
        // TODO(b/512467793): Convert to its own use case
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            return PermissionUtils.getDeclaredHealthPermissionsForUid(
                context.packageManager,
                packageName,
                context,
            )
        }
        return try {
            val appInfo =
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageInfoFlags.of(PACKAGE_INFO_PERMISSIONS_FLAG),
                )

            if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
                PermissionUtils.getRequestedHealthPermissions(
                        context,
                        appInfo,
                        /* includeImplicit = */ true,
                    )
                    .toList()
            } else {
                val healthPermissions = getHealthPermissions()
                appInfo.requestedPermissions?.filter { it in healthPermissions }.orEmpty()
            }
        } catch (e: NameNotFoundException) {
            emptyList()
        }
    }

    fun getAppPermissionsType(packageName: String): AppPermissionsType {
        val permissions = getValidHealthPermissions(packageName)
        val hasAtLeastOneFitnessPermission =
            permissions.firstOrNull { it is HealthPermission.FitnessPermission } != null
        val hasAtLeastOneMedicalPermission =
            permissions.firstOrNull { it is HealthPermission.MedicalPermission } != null

        return if (hasAtLeastOneFitnessPermission && hasAtLeastOneMedicalPermission) {
            AppPermissionsType.COMBINED_PERMISSIONS
        } else if (hasAtLeastOneFitnessPermission) {
            AppPermissionsType.FITNESS_PERMISSIONS_ONLY
        } else if (hasAtLeastOneMedicalPermission) {
            AppPermissionsType.MEDICAL_PERMISSIONS_ONLY
        } else {
            // All Fitness, Medical and Combined screens handle the empty state so any of those can
            // be returned here.
            AppPermissionsType.FITNESS_PERMISSIONS_ONLY
        }
    }

    /**
     * Returns valid additional permissions that we can display in our UI. An additional permission
     * is valid if the correct read permissions are declared.
     */
    fun getAdditionalPermissions(packageName: String): List<String> {
        // TODO(b/512467793): Convert to its own use case
        return getValidHealthPermissions(packageName)
            .map { it.toString() }
            .filter { perm -> isAdditionalPermission(perm) && !shouldHidePermission(perm) }
    }

    fun isRationaleIntentDeclared(packageName: String): Boolean {
        // TODO(b/512467793): Convert to its own use case
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            return PermissionUtils.uidHasHealthPermissionsUsageIntent(
                context.packageManager,
                packageName,
                context,
                RESOLVE_INFO_FLAG,
            )
        }
        return PermissionUtils.hasHealthPermissionsUsageIntent(
            context.packageManager,
            packageName,
            RESOLVE_INFO_FLAG,
        )
    }

    fun getApplicationRationaleIntent(packageName: String): Intent {
        // TODO(b/512467793): Convert to its own use case
        val targetPackageName =
            if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
                PermissionUtils.getPackageDeclaringUsageIntentInUid(
                    context.packageManager,
                    packageName,
                    RESOLVE_INFO_FLAG,
                ) ?: packageName
            } else {
                packageName
            }
        val intent = PermissionUtils.getHealthPermissionsUsageIntent(targetPackageName)
        val resolvedInfo =
            context.packageManager.queryIntentActivities(
                intent,
                ResolveInfoFlags.of(RESOLVE_INFO_FLAG),
            )
        resolvedInfo.forEach { info ->
            intent.setClassName(targetPackageName, info.activityInfo.name)
        }
        return intent
    }

    @Deprecated("To be removed with the health_permission_reader_improvements flag rollout.")
    fun isGroupRequestingHealthPermissions(packageName: String): Boolean {
        val packagesInUid =
            PermissionUtils.getPackagesWithSharedUid(context.packageManager, packageName)
        val packagesToCheck = if (packagesInUid.isEmpty()) arrayOf(packageName) else packagesInUid
        return packagesToCheck.any { pkg ->
            try {
                val info =
                    context.packageManager.getPackageInfo(
                        pkg,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                    )
                PermissionUtils.isPackageRequestingHealthPermissions(
                    context,
                    info,
                    /* includeImplicit = */ true,
                )
            } catch (e: Exception) {
                false
            }
        }
    }

    /**
     * Returns true if the UID group for the given package is compliant (meaning every package in
     * the group has the rationale intent declared).
     */
    @Deprecated("To be removed with the health_permission_reader_improvements flag rollout.")
    fun isUidGroupCompliant(packageName: String): Boolean {
        return isRationaleIntentDeclared(packageName)
    }

    private fun parsePermission(permission: String): HealthPermission? {
        return try {
            HealthPermission.fromPermissionString(permission)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Returns a list of all health permissions in the HEALTH permission group. */
    @VisibleForTesting
    fun getHealthPermissions(): List<String> {
        val permissions =
            context.packageManager.queryPermissionsByGroup(HEALTH_PERMISSION_GROUP, 0).map {
                permissionInfo ->
                permissionInfo.name
            }
        return permissions.filterNot { permission -> shouldHidePermission(permission) }
    }

    /** Returns a list of all system health permissions in the HEALTH permission group. */
    fun getSystemHealthPermissions(): List<String> {
        if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
            return HealthConnectManager.getSystemHealthPermissions(context).toList()
        }
        val permissions =
            context.packageManager
                .queryPermissionsByGroup(HEALTH_PERMISSION_GROUP, 0)
                .map { permissionInfo -> permissionInfo.name }
                .filter { permissionName ->
                    val appOp = AppOpsManager.permissionToOp(permissionName)
                    appOp != null && !appOp.equals(AppOpsManager.OPSTR_READ_WRITE_HEALTH_DATA)
                }
        return permissions
    }

    fun shouldHidePermission(permission: String): Boolean {
        return when (permission) {
            in getNormalHealthPermissions() -> true
            else -> !isPermissionEnabled(permission)
        }
    }

    fun getOnboardingActivityIntent(context: Context, packageName: String): Intent? {
        return getActivityIntentIfExported(
            { true },
            context,
            ACTION_SHOW_ONBOARDING,
            HealthPermissions.START_ONBOARDING,
            packageName,
        )
    }

    fun getDeviceOnboardingActivityIntent(
        context: Context,
        packageName: String,
        deviceId: String,
        recordTypes: ArrayList<Class<out Record>> = arrayListOf(),
        @SymptomRecord.SymptomType symptomTypes: ArrayList<Int> = arrayListOf(),
    ): Intent? {
        return getActivityIntentIfExported(
            { AconfigFlagHelper.isDeviceDataProvidersEnabled() },
            context,
            HealthConnectManager.ACTION_SHOW_DEVICE_ONBOARDING,
            HealthPermissions.MANAGE_HEALTH_DATA_PERMISSION,
            packageName,
            HealthConnectManager.EXTRA_DEVICE_ID to deviceId,
            HealthConnectManager.EXTRA_DEVICE_RECORD_TYPES to
                recordTypes.map { recordType -> recordType.name }.distinct(),
            HealthConnectManager.EXTRA_DEVICE_SYMPTOM_TYPES to symptomTypes.distinct(),
        )
    }

    fun getDeviceManagementActivityIntent(
        context: Context,
        packageName: String,
        deviceId: String,
        recordTypes: ArrayList<Class<out Record>> = arrayListOf(),
        @SymptomRecord.SymptomType symptomTypes: ArrayList<Int> = arrayListOf(),
    ): Intent? {
        return getActivityIntentIfExported(
            { AconfigFlagHelper.isDeviceDataProvidersEnabled() },
            context,
            HealthConnectManager.ACTION_SHOW_DEVICE_MANAGEMENT,
            HealthPermissions.MANAGE_HEALTH_DATA_PERMISSION,
            packageName,
            HealthConnectManager.EXTRA_DEVICE_ID to deviceId,
            HealthConnectManager.EXTRA_DEVICE_RECORD_TYPES to
                recordTypes.map { recordType -> recordType.name }.distinct(),
            HealthConnectManager.EXTRA_DEVICE_SYMPTOM_TYPES to symptomTypes.distinct(),
        )
    }

    private fun getActivityIntentIfExported(
        isApiAvailable: () -> Boolean,
        context: Context,
        intentAction: String,
        requiredPermission: String,
        packageName: String,
        vararg extras: Pair<String, Any?>,
    ): Intent? {
        if (!isApiAvailable()) {
            return null
        }
        val intent = Intent(intentAction)
        intent.setPackage(packageName)

        extras.forEach { (key, value) ->
            if (value is List<*> && key == HealthConnectManager.EXTRA_DEVICE_RECORD_TYPES) {
                val stringArrayList = ArrayList(value.filterIsInstance<String>())
                intent.putStringArrayListExtra(key, stringArrayList)
            } else if (value is List<*> && key == HealthConnectManager.EXTRA_DEVICE_SYMPTOM_TYPES) {
                val intArrayList = ArrayList(value.filterIsInstance<Int>())
                intent.putIntegerArrayListExtra(key, intArrayList)
            } else if (value is String) {
                intent.putExtra(key, value)
            }
        }

        val resolveInfoList =
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        resolveInfoList
            .find { resolveInfo ->
                resolveInfo.activityInfo != null &&
                    resolveInfo.activityInfo.exported
                    // We verify that the activity is guarded by this permission. This essentially
                    // forces developers to guard it with this permission (otherwise we wouldn't
                    // launch it), ensuring other apps can't launch the activity.
                    && resolveInfo.activityInfo.permission == requiredPermission
            }
            ?.let {
                intent.setClassName(packageName, it.activityInfo.name)
                // Create a new task and clear any existing task stack. This avoids awkward scenario
                // where the user hits back after launching onboarding and ends up somewhere in the
                // 3P app instead of back in Health Connect itself.
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                // If we didn't do this, the app might be unable to make a permissions request if it
                // had been blocked. Resetting the USER_FIXED status ensures this can't happen.
                resetPermissionFlags(packageName)
                return intent
            }
        // Application hasn't exported the activity.
        return null
    }

    private fun resetPermissionFlags(packageName: String) {
        val permissions = getValidHealthPermissions(packageName)
        setHealthPermissionsUserFixedFlagValueUseCase(
            packageName,
            permissions.map { it.toString() },
            false,
        )
    }
}
