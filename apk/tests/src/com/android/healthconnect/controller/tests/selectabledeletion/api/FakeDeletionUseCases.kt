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

package com.android.healthconnect.controller.tests.selectabledeletion.api

import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteAllSymptomsDataFromInactiveApp
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteEntries
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteHealthPermissionTypes
import com.android.healthconnect.controller.selectabledeletion.api.DeleteAppDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.DeleteFitnessPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.DeleteMedicalPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.DeletePermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAllDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAllFitnessDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAllMedicalDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAllSymptomsDataFromInactiveAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteAppDataUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteEntriesUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteFitnessPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteFitnessPermissionTypesUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteMedicalPermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeleteMedicalPermissionTypesUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeletePermissionTypesFromAppUseCase
import com.android.healthconnect.controller.selectabledeletion.api.IDeletePermissionTypesUseCase
import com.android.healthconnect.controller.tests.utils.di.FakeUseCase
import kotlinx.coroutines.Dispatchers

class FakeDeleteEntriesUseCase :
    FakeUseCase<DeleteEntries, Unit>(dispatcher = Dispatchers.Unconfined), IDeleteEntriesUseCase {

    override suspend fun successValue(input: DeleteEntries) {
        // Deletion use case returns Unit on success
    }
}

class FakeDeleteAllFitnessDataUseCase :
    FakeUseCase<Unit, Unit>(dispatcher = Dispatchers.Unconfined), IDeleteAllFitnessDataUseCase {
    override suspend fun successValue(input: Unit) {}
}

class FakeDeleteAllMedicalDataUseCase :
    FakeUseCase<Unit, Unit>(dispatcher = Dispatchers.Unconfined), IDeleteAllMedicalDataUseCase {
    override suspend fun successValue(input: Unit) {}
}

class FakeDeleteAllDataUseCase :
    FakeUseCase<Unit, Unit>(dispatcher = Dispatchers.Unconfined), IDeleteAllDataUseCase {
    override suspend fun successValue(input: Unit) {}
}

class FakeDeleteAllSymptomsDataFromInactiveAppUseCase :
    FakeUseCase<DeleteAllSymptomsDataFromInactiveApp, Unit>(dispatcher = Dispatchers.Unconfined),
    IDeleteAllSymptomsDataFromInactiveAppUseCase {
    override suspend fun successValue(input: DeleteAllSymptomsDataFromInactiveApp) {}
}

class FakeDeleteAppDataUseCase :
    FakeUseCase<DeleteAppDataUseCase.Input, Unit>(dispatcher = Dispatchers.Unconfined),
    IDeleteAppDataUseCase {
    override suspend fun successValue(input: DeleteAppDataUseCase.Input) {}
}

class FakeDeleteFitnessPermissionTypesFromAppUseCase :
    FakeUseCase<DeleteFitnessPermissionTypesFromAppUseCase.Input, Unit>(
        dispatcher = Dispatchers.Unconfined
    ),
    IDeleteFitnessPermissionTypesFromAppUseCase {
    override suspend fun successValue(input: DeleteFitnessPermissionTypesFromAppUseCase.Input) {}
}

class FakeDeleteFitnessPermissionTypesUseCase :
    FakeUseCase<DeleteHealthPermissionTypes, Unit>(dispatcher = Dispatchers.Unconfined),
    IDeleteFitnessPermissionTypesUseCase {
    override suspend fun successValue(input: DeleteHealthPermissionTypes) {}
}

class FakeDeleteMedicalPermissionTypesFromAppUseCase :
    FakeUseCase<DeleteMedicalPermissionTypesFromAppUseCase.Input, Unit>(
        dispatcher = Dispatchers.Unconfined
    ),
    IDeleteMedicalPermissionTypesFromAppUseCase {
    override suspend fun successValue(input: DeleteMedicalPermissionTypesFromAppUseCase.Input) {}
}

class FakeDeleteMedicalPermissionTypesUseCase :
    FakeUseCase<DeleteHealthPermissionTypes, Unit>(dispatcher = Dispatchers.Unconfined),
    IDeleteMedicalPermissionTypesUseCase {
    override suspend fun successValue(input: DeleteHealthPermissionTypes) {}
}

class FakeDeletePermissionTypesFromAppUseCase :
    FakeUseCase<DeletePermissionTypesFromAppUseCase.Input, Unit>(
        dispatcher = Dispatchers.Unconfined
    ),
    IDeletePermissionTypesFromAppUseCase {
    override suspend fun successValue(input: DeletePermissionTypesFromAppUseCase.Input) {}
}

class FakeDeletePermissionTypesUseCase :
    FakeUseCase<DeleteHealthPermissionTypes, Unit>(dispatcher = Dispatchers.Unconfined),
    IDeletePermissionTypesUseCase {
    override suspend fun successValue(input: DeleteHealthPermissionTypes) {}
}
