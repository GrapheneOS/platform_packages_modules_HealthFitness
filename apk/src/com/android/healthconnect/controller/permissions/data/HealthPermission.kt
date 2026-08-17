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
package com.android.healthconnect.controller.permissions.data

import android.health.connect.HealthPermissions
import android.util.Log
import java.io.Serializable

private const val TAG = "HealthPermission"

sealed class HealthPermission : Serializable {

    companion object {
        private val additionalPermissions = HealthPermissions.getAllAdditionalPermissions()
        private val medicalPermissions = HealthPermissions.getAllMedicalPermissions()

        @Deprecated(
            "Use fromPermissionStringOrNull instead",
            ReplaceWith("fromPermissionStringOrNull(permission)!!"),
        )
        fun fromPermissionString(permission: String): HealthPermission {
            return fromPermissionStringOrNull(permission)
                ?: throw IllegalArgumentException("Health permission not supported! $permission")
        }

        fun fromPermissionStringOrNull(permission: String): HealthPermission? {
            return when {
                permission in additionalPermissions ->
                    AdditionalPermission.fromPermissionStringOrNull(permission)
                permission in medicalPermissions ->
                    MedicalPermission.fromPermissionStringOrNull(permission)
                else -> FitnessPermission.fromPermissionStringOrNull(permission)
            }
        }

        fun isFitnessReadPermission(permission: String): Boolean {
            val healthPermission = fromPermissionStringOrNull(permission) ?: return false
            return isFitnessReadPermission(healthPermission)
        }

        fun isMedicalReadPermission(permission: String): Boolean {
            val healthPermission = fromPermissionStringOrNull(permission) ?: return false
            return isMedicalReadPermission(healthPermission)
        }

        fun isFitnessReadPermission(permission: HealthPermission): Boolean {
            return (permission is FitnessPermission) &&
                permission.permissionsAccessType == PermissionsAccessType.READ
        }

        fun isFitnessWritePermission(permission: HealthPermission): Boolean {
            return (permission is FitnessPermission) &&
                permission.permissionsAccessType == PermissionsAccessType.WRITE
        }

        fun isMedicalReadPermission(permission: HealthPermission): Boolean {
            return (permission is MedicalPermission) &&
                permission.medicalPermissionType != MedicalPermissionType.ALL_MEDICAL_DATA
        }

        fun isMedicalWritePermission(permission: HealthPermission): Boolean {
            return (permission is MedicalPermission) &&
                permission.medicalPermissionType == MedicalPermissionType.ALL_MEDICAL_DATA
        }

        fun isAdditionalPermission(permission: String): Boolean {
            return permission in additionalPermissions
        }

        fun isMedicalPermission(permission: String): Boolean {
            return permission in medicalPermissions
        }

        fun isFitnessPermission(permission: String): Boolean {
            return fromPermissionStringOrNull(permission) is FitnessPermission
        }
    }

    /** Pair of {@link HealthPermissionType} and {@link PermissionsAccessType}. */
    data class FitnessPermission(
        val fitnessPermissionType: FitnessPermissionType,
        val permissionsAccessType: PermissionsAccessType,
    ) : HealthPermission() {
        companion object {
            private const val READ_PERMISSION_PREFIX = "android.permission.health.READ_"
            private const val WRITE_PERMISSION_PREFIX = "android.permission.health.WRITE_"

            @Deprecated(
                "Use fromPermissionStringOrNull instead",
                ReplaceWith("fromPermissionStringOrNull(permission)!!"),
            )
            fun fromPermissionString(permission: String): FitnessPermission {
                return fromPermissionStringOrNull(permission)
                    ?: throw IllegalArgumentException(
                        "Fitness permission not supported! $permission"
                    )
            }

            fun fromPermissionStringOrNull(permission: String): FitnessPermission? {
                return try {
                    if (permission.startsWith(READ_PERMISSION_PREFIX)) {
                        val type =
                            getHealthPermissionType(
                                permission.substring(READ_PERMISSION_PREFIX.length)
                            )
                        FitnessPermission(type, PermissionsAccessType.READ)
                    } else if (permission.startsWith(WRITE_PERMISSION_PREFIX)) {
                        val type =
                            getHealthPermissionType(
                                permission.substring(WRITE_PERMISSION_PREFIX.length)
                            )
                        FitnessPermission(type, PermissionsAccessType.WRITE)
                    } else {
                        Log.e(TAG, "Fitness permission not supported: $permission")
                        null
                    }
                } catch (exception: IllegalArgumentException) {
                    Log.e(TAG, "Failed to parse fitness permission: $permission", exception)
                    null
                }
            }

            private fun getHealthPermissionType(value: String): FitnessPermissionType {
                return FitnessPermissionType.valueOf(value)
            }
        }

        override fun toString(): String {
            return if (permissionsAccessType == PermissionsAccessType.READ) {
                "$READ_PERMISSION_PREFIX${fitnessPermissionType.name}"
            } else {
                "$WRITE_PERMISSION_PREFIX${fitnessPermissionType.name}"
            }
        }
    }

    data class AdditionalPermission(val additionalPermission: String) : HealthPermission() {

        companion object {
            @Deprecated(
                "Use fromPermissionStringOrNull instead",
                ReplaceWith("fromPermissionStringOrNull(permission)!!"),
            )
            fun fromPermissionString(permission: String): AdditionalPermission {
                return fromPermissionStringOrNull(permission)
                    ?: throw IllegalArgumentException(
                        "Additional permission not supported! $permission"
                    )
            }

            fun fromPermissionStringOrNull(permission: String): AdditionalPermission? =
                if (permission in additionalPermissions) {
                    AdditionalPermission(permission)
                } else {
                    Log.e(TAG, "Additional permission not supported: $permission")
                    null
                }

            // Predefined instances for convenience
            val READ_HEALTH_DATA_HISTORY =
                AdditionalPermission(HealthPermissions.READ_HEALTH_DATA_HISTORY)
            val READ_HEALTH_DATA_IN_BACKGROUND =
                AdditionalPermission(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)
            val READ_EXERCISE_ROUTES = AdditionalPermission(HealthPermissions.READ_EXERCISE_ROUTES)
        }

        override fun toString(): String {
            return additionalPermission
        }

        fun isExerciseRoutesPermission(): Boolean =
            this.additionalPermission == HealthPermissions.READ_EXERCISE_ROUTES

        fun isBackgroundReadPermission(): Boolean =
            this.additionalPermission == HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND

        fun isHistoryReadPermission(): Boolean =
            this.additionalPermission == HealthPermissions.READ_HEALTH_DATA_HISTORY
    }

    data class MedicalPermission(val medicalPermissionType: MedicalPermissionType) :
        HealthPermission() {
        companion object {
            private const val WRITE_MEDICAL_DATA = "android.permission.health.WRITE_MEDICAL_DATA"
            private const val READ_MEDICAL_DATA_PREFIX =
                "android.permission.health.READ_MEDICAL_DATA_"

            @Deprecated(
                "Use fromPermissionStringOrNull instead",
                ReplaceWith("fromPermissionStringOrNull(permission)!!"),
            )
            fun fromPermissionString(permission: String): MedicalPermission {
                return fromPermissionStringOrNull(permission)
                    ?: throw IllegalArgumentException(
                        "Medical permission not supported! $permission"
                    )
            }

            fun fromPermissionStringOrNull(permission: String): MedicalPermission? {
                return try {
                    if (permission == WRITE_MEDICAL_DATA) {
                        MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA)
                    } else if (permission.startsWith(READ_MEDICAL_DATA_PREFIX)) {
                        val medicalType =
                            getHealthPermissionType(
                                permission.substring(READ_MEDICAL_DATA_PREFIX.length)
                            )
                        MedicalPermission(medicalType)
                    } else {
                        Log.e(TAG, "Medical permission not supported: $permission")
                        null
                    }
                } catch (exception: IllegalArgumentException) {
                    Log.e(TAG, "Failed to parse medical permission: $permission", exception)
                    null
                }
            }

            private fun getHealthPermissionType(value: String): MedicalPermissionType {
                return MedicalPermissionType.valueOf(value)
            }
        }

        override fun toString(): String {
            return if (medicalPermissionType == MedicalPermissionType.ALL_MEDICAL_DATA) {
                WRITE_MEDICAL_DATA
            } else {
                "$READ_MEDICAL_DATA_PREFIX${medicalPermissionType.name}"
            }
        }
    }
}
