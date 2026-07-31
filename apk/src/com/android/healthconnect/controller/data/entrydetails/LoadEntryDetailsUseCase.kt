/**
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
package com.android.healthconnect.controller.data.entrydetails

import android.content.Context
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingIds
import android.health.connect.ReadRecordsResponse
import android.health.connect.datatypes.Record
import androidx.core.os.asOutcomeReceiver
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntryDetailsFormatter
import com.android.healthconnect.controller.data.formatters.shared.HealthDataEntryFormatter
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.shared.HealthPermissionToDatatypeMapper
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthfitness.beta.Flags.sourceInfoUi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine

class LoadEntryDetailsUseCase
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val healthConnectManager: HealthConnectManager?,
    private val entryFormatter: HealthDataEntryFormatter,
    private val entryDetailsFormatter: HealthDataEntryDetailsFormatter,
    @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
) : BaseUseCase<LoadDataEntryInput, List<FormattedEntry>>(dispatcher) {

    override suspend fun execute(input: LoadDataEntryInput): List<FormattedEntry> {
        checkNotNull(healthConnectManager) { "Health Connect is not available on this device" }
        val dataTypes = HealthPermissionToDatatypeMapper.getDataTypes(input.permissionType)
        val results = dataTypes.map { record -> readDataType(record, input.entryId) }.flatten()
        return if (results.isEmpty()) {
            throw IllegalStateException("Record not found!")
        } else if (results.size > 1) {
            throw IllegalStateException("Multiple records found with the same id: ${input.entryId}")
        } else {
            formatEntry(results[0], input.showDataOrigin)
        }
    }

    private suspend fun readDataType(record: Class<out Record>, id: String): List<Record> {
        val filter = ReadRecordsRequestUsingIds.Builder(record).addId(id).build()
        val response =
            suspendCancellableCoroutine<ReadRecordsResponse<*>> { continuation ->
                checkNotNull(healthConnectManager) {
                    "Health Connect is not available on this device"
                }
                healthConnectManager.readRecords(
                    filter,
                    Runnable::run,
                    continuation.asOutcomeReceiver(),
                )
            }
        return response.records.orEmpty()
    }

    private suspend fun formatEntry(record: Record, showDataOrigin: Boolean): List<FormattedEntry> {
        return buildList {
            if (sourceInfoUi()) {
                // header title
                add(
                    FormattedEntry.FormattedSectionTitle(
                        context.getString(R.string.entry_data_section_title)
                    )
                )
            }
            // header
            add(entryFormatter.format(record, showDataOrigin))
            // details
            addAll(entryDetailsFormatter.formatDetails(record))
        }
    }
}

data class LoadDataEntryInput(
    val permissionType: FitnessPermissionType,
    val entryId: String,
    val showDataOrigin: Boolean,
)
