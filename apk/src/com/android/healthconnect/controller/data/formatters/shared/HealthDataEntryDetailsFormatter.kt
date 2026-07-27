/*
 * Copyright (C) 2023 The Android Open Source Project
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
 *
 *
 */

package com.android.healthconnect.controller.data.formatters.shared

import android.content.Context
import android.health.connect.datatypes.AlcoholConsumptionRecord
import android.health.connect.datatypes.CyclingPedalingCadenceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.PlannedExerciseSessionRecord
import android.health.connect.datatypes.PowerRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SkinTemperatureRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.SpeedRecord
import android.health.connect.datatypes.StepsCadenceRecord
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.formatters.AlcoholConsumptionFormatter
import com.android.healthconnect.controller.data.formatters.CyclingPedalingCadenceFormatter
import com.android.healthconnect.controller.data.formatters.ExerciseSessionFormatter
import com.android.healthconnect.controller.data.formatters.HeartRateFormatter
import com.android.healthconnect.controller.data.formatters.PlannedExerciseSessionRecordFormatter
import com.android.healthconnect.controller.data.formatters.PowerFormatter
import com.android.healthconnect.controller.data.formatters.SkinTemperatureFormatter
import com.android.healthconnect.controller.data.formatters.SleepSessionFormatter
import com.android.healthconnect.controller.data.formatters.SpeedFormatter
import com.android.healthconnect.controller.data.formatters.StepsCadenceFormatter
import com.android.healthfitness.beta.Flags.sourceInfoUi
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HealthDataEntryDetailsFormatter
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val sleepSessionFormatter: SleepSessionFormatter,
    private val exerciseSessionFormatter: ExerciseSessionFormatter,
    private val heartRateFormatter: HeartRateFormatter,
    private val speedRecordFormatter: SpeedFormatter,
    private val stepsCadenceFormatter: StepsCadenceFormatter,
    private val powerFormatter: PowerFormatter,
    private val cyclingPedalingCadenceFormatter: CyclingPedalingCadenceFormatter,
    private val skinTemperatureFormatter: SkinTemperatureFormatter,
    private val plannedExerciseSessionRecordFormatter: PlannedExerciseSessionRecordFormatter,
    private val alcoholConsumptionFormatter: AlcoholConsumptionFormatter,
    private val sourceInfoFormatter: HealthDataEntrySourceInfoFormatter,
) {
    suspend fun formatDetails(record: Record): List<FormattedEntry> {
        val recordSpecificDetails =
            when (record) {
                is SleepSessionRecord -> sleepSessionFormatter.formatRecordDetails(record)
                is ExerciseSessionRecord -> exerciseSessionFormatter.formatRecordDetails(record)
                is HeartRateRecord -> heartRateFormatter.formatRecordDetails(record)
                is SpeedRecord -> speedRecordFormatter.formatRecordDetails(record)
                is StepsCadenceRecord -> stepsCadenceFormatter.formatRecordDetails(record)
                is PowerRecord -> powerFormatter.formatRecordDetails(record)
                is CyclingPedalingCadenceRecord ->
                    cyclingPedalingCadenceFormatter.formatRecordDetails(record)
                is SkinTemperatureRecord -> skinTemperatureFormatter.formatRecordDetails(record)
                is PlannedExerciseSessionRecord ->
                    plannedExerciseSessionRecordFormatter.formatRecordDetails(record)
                is AlcoholConsumptionRecord ->
                    alcoholConsumptionFormatter.formatRecordDetails(record)
                else -> emptyList()
            }

        return buildList {
            if (recordSpecificDetails.isNotEmpty()) {
                addAll(recordSpecificDetails)
            }
            if (sourceInfoUi()) {
                addAll(sourceInfoFormatter.formatSourceInfo(record))
            }
        }
    }
}
