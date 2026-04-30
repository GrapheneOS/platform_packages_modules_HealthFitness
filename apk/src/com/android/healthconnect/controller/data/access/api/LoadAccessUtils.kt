/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.healthconnect.controller.data.access.api

import android.content.Context
import android.health.connect.DeviceDataSourceInfo
import android.health.connect.datatypes.Record
import com.android.healthconnect.controller.data.access.AppAccessMetadata
import com.android.healthconnect.controller.matchmaking.api.IGetDeviceDataSourcesInfoUseCase
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.utils.categorizeAndInsertToAppAccessState
import com.android.healthconnect.controller.utils.isDevicePackage
import com.android.healthfitness.flags.AconfigFlagHelper

/**
 * Appends contributing apps that are not already present in the [readOrWriteAppPackageNameSet] or
 * are not device packages to the [inactiveAppMetadataSet].
 *
 * @param contributingApps The list of apps that have contributed data.
 * @param readOrWriteAppPackageNameSet The set of package names that have read or write access.
 * @param inactiveAppMetadataSet The set to which the inactive app metadata will be added.
 */
fun appendContributors(
    contributingApps: List<AppMetadata>,
    readOrWriteAppPackageNameSet: MutableSet<String>,
    inactiveAppMetadataSet: MutableSet<AppAccessMetadata>,
) {
    contributingApps
        .filterNot {
            readOrWriteAppPackageNameSet.contains(it.packageName) || isDevicePackage(it.packageName)
        }
        .forEach {
            // Inactive apps don't navigate to appInfoScreen hence no need to specify
            // appPermissionsType.
            inactiveAppMetadataSet.add(AppAccessMetadata(it))
        }
}

/**
 * Appends device data sources to the appropriate metadata sets based on their status.
 *
 * This method only performs an action if the device data providers feature flag is enabled.
 *
 * @param targetRecordTypes The list of record types being accessed.
 * @param deviceSourcesInfo The set of device data source information to categorize.
 * @param contributingApps The list of apps that have contributed data.
 * @param writeAppMetadataSet The set to which device write access metadata will be added.
 * @param inactiveAppMetadataSet The set to which inactive device metadata will be added.
 * @param context The application context.
 */
fun appendDevices(
    targetRecordTypes: List<Class<out Record>>,
    deviceSourcesInfo: Set<DeviceDataSourceInfo>,
    contributingApps: List<AppMetadata>,
    writeAppMetadataSet: MutableSet<AppAccessMetadata>,
    inactiveAppMetadataSet: MutableSet<AppAccessMetadata>,
    context: Context,
) {
    if (!AconfigFlagHelper.isDeviceDataProvidersEnabled()) {
        return
    }

    deviceSourcesInfo.categorizeAndInsertToAppAccessState(
        targetRecordTypes = targetRecordTypes,
        contributingApps = contributingApps,
        writeAppMetadataSet = writeAppMetadataSet,
        inactiveAppMetadataSet = inactiveAppMetadataSet,
        context = context,
    )
}

/**
 * Sorts a set of [AppAccessMetadata] alphabetically by the app name.
 *
 * @param packageNames The set of [AppAccessMetadata] to be sorted.
 * @return A list of [AppAccessMetadata] sorted alphabetically by app name.
 */
fun alphabeticallySortedMetadataList(
    packageNames: Set<AppAccessMetadata>
): List<AppAccessMetadata> {
    return packageNames.sortedBy { appAccessMetadata -> appAccessMetadata.appMetadata.appName }
}

/**
 * Loads device data source information.
 *
 * If the device data providers feature flag is disabled, this returns an empty set.
 *
 * @param loadDeviceDataSourcesInfosUseCase The use case to load device data source information.
 * @return A set of [DeviceDataSourceInfo].
 * @throws Exception if the use case fails.
 */
suspend fun loadDeviceDataSourcesInfo(
    loadDeviceDataSourcesInfosUseCase: IGetDeviceDataSourcesInfoUseCase
): Set<DeviceDataSourceInfo> {
    if (!AconfigFlagHelper.isDeviceDataProvidersEnabled()) {
        return emptySet()
    }

    val deviceSources = loadDeviceDataSourcesInfosUseCase.invoke(Unit)
    return when (deviceSources) {
        is UseCaseResults.Success -> {
            deviceSources.data
        }
        is UseCaseResults.Failed -> {
            throw deviceSources.exception
        }
    }
}
