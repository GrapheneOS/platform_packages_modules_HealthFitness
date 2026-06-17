/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.selectabledeletion.api

import android.health.connect.DeleteUsingFiltersRequest
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.RecordIdFilter
import android.health.connect.datatypes.DataOrigin
import android.os.OutcomeReceiver
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteEntries
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthfitness.flags.AconfigFlagHelper
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine

/** Use case to delete a list of records by record ID or by time range if all are selected. */
@Singleton
class DeleteEntriesUseCase
@Inject
constructor(
    private val healthConnectManager: HealthConnectManager,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BaseUseCase<DeleteEntries, Unit>(dispatcher), IDeleteEntriesUseCase {

    override suspend fun execute(input: DeleteEntries) {
        if (input.idsToDataTypes.isEmpty()) {
            return
        }
        if (
            AconfigFlagHelper.isEntriesPaginationEnabled() &&
                input.totalEntries == input.idsToDataTypes.size
        ) {
            deleteAllEntriesInRange(input)
        } else {
            deleteSelectedEntries(input)
        }
    }

    private suspend fun deleteAllEntriesInRange(input: DeleteEntries) {
        val builder = DeleteUsingFiltersRequest.Builder()

        val timeFilter =
            LoadEntriesHelper.getTimeFilter(
                startTime = input.startTime,
                period = input.period,
                endTimeExclusive = true,
            )
        builder.setTimeRangeFilter(timeFilter)

        input.idsToDataTypes.values.toSet().forEach { recordType ->
            builder.addRecordType(recordType.java)
        }

        val packageName = input.packageName
        if (packageName != null) {
            builder.addDataOrigin(DataOrigin.Builder().setPackageName(packageName).build())
        }

        deleteRecordsByFilterRequest(builder.build())
    }

    private suspend fun deleteSelectedEntries(input: DeleteEntries) {
        val recordIdFilters =
            input.idsToDataTypes.entries.map { (id, dataType) ->
                RecordIdFilter.fromId(dataType.java, id)
            }
        deleteRecordsByIds(recordIdFilters)
    }

    private suspend fun deleteRecordsByFilterRequest(request: DeleteUsingFiltersRequest) {
        suspendCancellableCoroutine { continuation ->
            healthConnectManager.deleteRecords(
                request,
                Executor { it.run() },
                object : OutcomeReceiver<Void, HealthConnectException> {
                    override fun onResult(result: Void?) {
                        continuation.resume(Unit)
                    }

                    override fun onError(error: HealthConnectException) {
                        continuation.resumeWithException(error)
                    }
                },
            )
        }
    }

    private suspend fun deleteRecordsByIds(recordIdFilters: List<RecordIdFilter>) {
        suspendCancellableCoroutine { continuation ->
            healthConnectManager.deleteRecords(
                recordIdFilters,
                Executor { it.run() },
                object : OutcomeReceiver<Void, HealthConnectException> {
                    override fun onResult(result: Void?) {
                        continuation.resume(Unit)
                    }

                    override fun onError(error: HealthConnectException) {
                        continuation.resumeWithException(error)
                    }
                },
            )
        }
    }
}

interface IDeleteEntriesUseCase : UseCaseContract<DeleteEntries, Unit>
