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
package com.android.healthconnect.controller.service

import android.content.Context
import android.health.connect.HealthConnectManager
import com.android.healthconnect.controller.exportimport.api.HealthDataExportManager
import com.android.healthconnect.controller.exportimport.api.IUpdateExportSettingsUseCase
import com.android.healthconnect.controller.exportimport.api.UpdateExportSettingsUseCase
import com.android.healthconnect.controller.migration.api.LoadMigrationRestoreStateUseCase
import com.android.healthconnect.controller.migration.api.MigrationRestoreState
import com.android.healthconnect.controller.onboarding.ILoadFitnessPermissionAppsUseCase
import com.android.healthconnect.controller.onboarding.LoadFitnessPermissionAppsUseCase
import com.android.healthconnect.controller.onboarding.api.LoadOnboardingStateUseCase
import com.android.healthconnect.controller.onboarding.api.OnboardingState
import com.android.healthconnect.controller.permissions.api.GetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.api.GetHealthAppsUseCase
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.api.IGetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.permissions.app.ILoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.app.LoadAppPermissionsStatusUseCase
import com.android.healthconnect.controller.permissions.connectedapps.ILoadHealthPermissionApps
import com.android.healthconnect.controller.permissions.connectedapps.LoadHealthPermissionApps
import com.android.healthconnect.controller.permissions.shared.IQueryRecentAccessLogsUseCase
import com.android.healthconnect.controller.permissions.shared.QueryRecentAccessLogsUseCase
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.GetContributorAppInfoUseCase
import com.android.healthconnect.controller.shared.app.IGetContributorAppInfoUseCase
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher

@Module
@InstallIn(SingletonComponent::class)
interface UseCaseModule {

    @Binds
    fun bindLoadFitnessPermissionAppsUseCase(
        useCase: LoadFitnessPermissionAppsUseCase
    ): ILoadFitnessPermissionAppsUseCase

    @Binds
    fun bindLoadOnboardingStateUseCase(
        useCase: LoadOnboardingStateUseCase
    ): BaseUseCase<Unit, OnboardingState>

    @Binds
    fun bindLoadMigrationRestoreStateUseCase(
        useCase: LoadMigrationRestoreStateUseCase
    ): BaseUseCase<Unit, MigrationRestoreState>

    @Binds
    fun bindLoadHealthPermissionAppsUseCase(
        useCase: LoadHealthPermissionApps
    ): ILoadHealthPermissionApps

    @Binds
    fun bindLoadAppPermissionsStatusUseCase(
        useCase: LoadAppPermissionsStatusUseCase
    ): ILoadAppPermissionsStatusUseCase

    @Binds
    fun bindGetGrantedHealthPermissionsUseCase(
        useCase: GetGrantedHealthPermissionsUseCase
    ): IGetGrantedHealthPermissionsUseCase

    @Binds
    fun bindQueryRecentAccessLogsUseCase(
        useCase: QueryRecentAccessLogsUseCase
    ): IQueryRecentAccessLogsUseCase

    @Binds
    fun bindGetContributorAppInfoUseCase(
        useCase: GetContributorAppInfoUseCase
    ): IGetContributorAppInfoUseCase

    @Binds
    fun bindUpdateExportSettingsUseCase(
        useCase: UpdateExportSettingsUseCase
    ): IUpdateExportSettingsUseCase
}
