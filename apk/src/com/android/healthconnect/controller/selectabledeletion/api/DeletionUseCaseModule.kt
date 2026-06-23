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

package com.android.healthconnect.controller.selectabledeletion.api

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface DeletionUseCaseModule {

    @Binds
    @Singleton
    fun bindsDeleteEntriesUseCase(useCase: DeleteEntriesUseCase): IDeleteEntriesUseCase

    @Binds
    @Singleton
    fun bindsDeleteAllFitnessDataUseCase(
        useCase: DeleteAllFitnessDataUseCase
    ): IDeleteAllFitnessDataUseCase

    @Binds
    @Singleton
    fun bindsDeleteAllMedicalDataUseCase(
        useCase: DeleteAllMedicalDataUseCase
    ): IDeleteAllMedicalDataUseCase

    @Binds
    @Singleton
    fun bindsDeleteAllDataUseCase(useCase: DeleteAllDataUseCase): IDeleteAllDataUseCase

    @Binds
    @Singleton
    fun bindsDeleteAllSymptomsDataFromInactiveAppUseCase(
        useCase: DeleteAllSymptomsDataFromInactiveAppUseCase
    ): IDeleteAllSymptomsDataFromInactiveAppUseCase

    @Binds
    @Singleton
    fun bindsDeleteAppDataUseCase(useCase: DeleteAppDataUseCase): IDeleteAppDataUseCase

    @Binds
    @Singleton
    fun bindsDeleteFitnessPermissionTypesFromAppUseCase(
        useCase: DeleteFitnessPermissionTypesFromAppUseCase
    ): IDeleteFitnessPermissionTypesFromAppUseCase

    @Binds
    @Singleton
    fun bindsDeleteFitnessPermissionTypesUseCase(
        useCase: DeleteFitnessPermissionTypesUseCase
    ): IDeleteFitnessPermissionTypesUseCase

    @Binds
    @Singleton
    fun bindsDeleteMedicalPermissionTypesFromAppUseCase(
        useCase: DeleteMedicalPermissionTypesFromAppUseCase
    ): IDeleteMedicalPermissionTypesFromAppUseCase

    @Binds
    @Singleton
    fun bindsDeleteMedicalPermissionTypesUseCase(
        useCase: DeleteMedicalPermissionTypesUseCase
    ): IDeleteMedicalPermissionTypesUseCase

    @Binds
    @Singleton
    fun bindsDeletePermissionTypesFromAppUseCase(
        useCase: DeletePermissionTypesFromAppUseCase
    ): IDeletePermissionTypesFromAppUseCase

    @Binds
    @Singleton
    fun bindsDeletePermissionTypesUseCase(
        useCase: DeletePermissionTypesUseCase
    ): IDeletePermissionTypesUseCase
}
