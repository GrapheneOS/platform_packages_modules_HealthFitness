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

package com.android.healthconnect.controller.utils

import android.health.connect.HealthApp
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_NOT_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import com.android.healthconnect.controller.data.access.AppAccessMetadata
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppPermissionsType

fun HealthApp.asAppPermissionsType(): AppPermissionsType {
    val hasFitness = healthPermissionStatus().fitnessStatus() != PERMISSION_STATUS_NONE
    val hasMedical = healthPermissionStatus().medicalStatus() != PERMISSION_STATUS_NONE

    return when {
        hasFitness && hasMedical -> AppPermissionsType.COMBINED_PERMISSIONS
        hasMedical -> AppPermissionsType.MEDICAL_PERMISSIONS_ONLY
        else -> AppPermissionsType.FITNESS_PERMISSIONS_ONLY
    }
}

suspend fun HealthApp.asAppAccessMetadata(appInfoReader: AppInfoReader): AppAccessMetadata =
    AppAccessMetadata(appInfoReader.getAppMetadata(packageName()), asAppPermissionsType())

fun HealthApp.hasAnyFitnessPermissionGranted(): Boolean {
    val status = healthPermissionStatus().fitnessStatus()
    return status == PERMISSION_STATUS_GRANTED_AND_DECLARED ||
        status == PERMISSION_STATUS_GRANTED_NOT_DECLARED
}

fun HealthApp.isGrantingAnyPermissionForCategoryOf(type: HealthPermissionType): Boolean {
    val status =
        if (type is FitnessPermissionType) healthPermissionStatus().fitnessStatus()
        else healthPermissionStatus().medicalStatus()

    return status == PERMISSION_STATUS_GRANTED_AND_DECLARED ||
        status == PERMISSION_STATUS_GRANTED_NOT_DECLARED
}

fun HealthApp.declaresAnyPermission(): Boolean {
    return healthPermissionStatus().fitnessStatus() != PERMISSION_STATUS_NONE ||
        healthPermissionStatus().medicalStatus() != PERMISSION_STATUS_NONE ||
        healthPermissionStatus().legacyStatus() != PERMISSION_STATUS_NONE ||
        healthPermissionStatus().additionalStatus() != PERMISSION_STATUS_NONE
}
