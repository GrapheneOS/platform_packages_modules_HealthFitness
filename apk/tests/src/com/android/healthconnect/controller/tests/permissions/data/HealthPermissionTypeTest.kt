/**
 * Copyright (C) 2026 The Android Open Source Project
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
package com.android.healthconnect.controller.tests.permissions.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.data.fromPermissionTypeName
import com.android.healthconnect.controller.permissions.data.fromPermissionTypeNameOrNull
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HealthPermissionTypeTest {

    @Test
    fun fromPermissionTypeNameOrNull_validFitnessType_returnsFitnessPermissionType() {
        val result = fromPermissionTypeNameOrNull("STEPS")
        assertThat(result).isEqualTo(FitnessPermissionType.STEPS)
    }

    @Test
    fun fromPermissionTypeNameOrNull_validMedicalType_returnsMedicalPermissionType() {
        val result = fromPermissionTypeNameOrNull("VACCINES")
        assertThat(result).isEqualTo(MedicalPermissionType.VACCINES)
    }

    @Test
    fun fromPermissionTypeNameOrNull_normalPermission_returnsNull() {
        val result = fromPermissionTypeNameOrNull("DEVICE_UDI")
        assertThat(result).isNull()
    }

    @Test
    fun fromPermissionTypeNameOrNull_invalidType_returnsNull() {
        val result = fromPermissionTypeNameOrNull("INVALID_TYPE")
        assertThat(result).isNull()
    }

    @Test
    fun fromPermissionTypeNameOrNull_nullInput_returnsNull() {
        val result = fromPermissionTypeNameOrNull(null)
        assertThat(result).isNull()
    }

    @Test
    fun fromPermissionTypeName_validFitnessType_returnsFitnessPermissionType() {
        val result = fromPermissionTypeName("STEPS")
        assertThat(result).isEqualTo(FitnessPermissionType.STEPS)
    }

    @Test
    fun fromPermissionTypeName_validMedicalType_returnsMedicalPermissionType() {
        val result = fromPermissionTypeName("VACCINES")
        assertThat(result).isEqualTo(MedicalPermissionType.VACCINES)
    }

    @Test
    fun fromPermissionTypeName_invalidType_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            fromPermissionTypeName("INVALID_TYPE")
        }
    }

    @Test
    fun fromPermissionTypeName_normalPermission_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) { fromPermissionTypeName("DEVICE_UDI") }
    }
}
