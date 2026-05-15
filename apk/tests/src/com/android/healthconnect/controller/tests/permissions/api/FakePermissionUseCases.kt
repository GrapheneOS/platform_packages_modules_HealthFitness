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

package com.android.healthconnect.controller.tests.permissions.api

import android.health.connect.HealthApp
import com.android.healthconnect.controller.permissions.api.GrantHealthPermissionsInput
import com.android.healthconnect.controller.permissions.api.IGetHealthAppsUseCase
import com.android.healthconnect.controller.permissions.api.IGrantHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.IIsBodySensorSplitPermissionAppUseCase
import com.android.healthconnect.controller.permissions.api.IRevokeHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.RevokeHealthPermissionsInput
import com.android.healthconnect.controller.tests.utils.di.FakeUseCase
import kotlinx.coroutines.Dispatchers

class FakeGetHealthAppsUseCase :
    FakeUseCase<Unit, List<HealthApp>>(dispatcher = Dispatchers.Unconfined), IGetHealthAppsUseCase {
    private var healthApps: List<HealthApp> = emptyList()

    fun updateHealthApps(healthApps: List<HealthApp>) {
        this.healthApps = healthApps
    }

    override suspend fun successValue(input: Unit): List<HealthApp> {
        return healthApps
    }

    override fun reset() {
        super.reset()
        healthApps = emptyList()
    }
}

class FakeIsBodySensorSplitPermissionAppUseCase :
    FakeUseCase<String, Boolean>(dispatcher = Dispatchers.Unconfined),
    IIsBodySensorSplitPermissionAppUseCase {
    private var isBodySensorSplitPermissionApp: Boolean = false

    fun updateIsBodySensorSplitPermissionApp(isBodySensorSplitPermissionApp: Boolean) {
        this.isBodySensorSplitPermissionApp = isBodySensorSplitPermissionApp
    }

    override suspend fun successValue(input: String): Boolean {
        return isBodySensorSplitPermissionApp
    }

    override fun reset() {
        super.reset()
        isBodySensorSplitPermissionApp = false
    }
}

class FakeGrantHealthPermissionsUseCase :
    FakeUseCase<GrantHealthPermissionsInput, List<String>>(dispatcher = Dispatchers.Unconfined),
    IGrantHealthPermissionsUseCase {
    private var grantedPermissions: List<String> = emptyList()

    fun updateGrantedPermissions(grantedPermissions: List<String>) {
        this.grantedPermissions = grantedPermissions
    }

    override suspend fun successValue(input: GrantHealthPermissionsInput): List<String> {
        return grantedPermissions
    }

    override fun reset() {
        super.reset()
        grantedPermissions = emptyList()
    }
}

class FakeRevokeHealthPermissionsUseCase :
    FakeUseCase<RevokeHealthPermissionsInput, List<String>>(dispatcher = Dispatchers.Unconfined),
    IRevokeHealthPermissionsUseCase {
    private var revokedPermissions: List<String> = emptyList()

    fun updateRevokedPermissions(revokedPermissions: List<String>) {
        this.revokedPermissions = revokedPermissions
    }

    override suspend fun successValue(input: RevokeHealthPermissionsInput): List<String> {
        return revokedPermissions
    }

    override fun reset() {
        super.reset()
        revokedPermissions = emptyList()
    }
}
