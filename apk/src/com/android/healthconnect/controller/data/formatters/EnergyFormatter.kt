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
package com.android.healthconnect.controller.data.formatters

import android.content.Context
import android.health.connect.datatypes.units.Energy
import android.icu.number.NumberFormatter
import android.icu.number.Precision
import android.icu.text.MessageFormat.format
import androidx.annotation.StringRes
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.units.EnergyConverter.convertToJoules
import com.android.healthconnect.controller.units.EnergyUnit
import com.android.healthconnect.controller.units.EnergyUnit.CALORIE
import com.android.healthconnect.controller.units.EnergyUnit.KILOJOULE
import com.android.healthconnect.controller.units.UnitPreferences
import com.android.healthfitness.flags.AconfigFlagHelper
import java.util.Locale
import kotlin.math.roundToInt

/** Format energy strings (calories and kj) */
object EnergyFormatter {
    fun formatEnergyValue(
        context: Context,
        energy: Energy,
        unitPreferences: UnitPreferences,
    ): String {
        val res =
            when (unitPreferences.energyUnit) {
                CALORIE -> R.string.calories
                KILOJOULE -> R.string.kj
            }
        return formatEnergy(context, res, energy, unitPreferences.energyUnit)
    }

    fun formatEnergyA11yValue(
        context: Context,
        energy: Energy,
        unitPreferences: UnitPreferences,
    ): String {
        val res =
            when (unitPreferences.energyUnit) {
                CALORIE -> R.string.calories_long
                KILOJOULE -> R.string.kj_long
            }
        return formatEnergy(context, res, energy, unitPreferences.energyUnit)
    }

    private fun formatEnergy(
        context: Context,
        @StringRes res: Int,
        energy: Energy,
        energyUnit: EnergyUnit,
    ): String {
        val value =
            when (energyUnit) {
                CALORIE -> energy.inCalories / 1000.0
                KILOJOULE -> convertToJoules(energy.inCalories) / 1000.0
            }

        val (count, formattedString) =
            if (
                AconfigFlagHelper.isDistanceAndCaloriesTrackingEnabled() &&
                    value > 0.0 &&
                    value < 1.0
            ) {
                // Use high precision for values between 0.0 and 1.0 to ensure they are readable
                formatHighPrecision(value)
            } else {
                // Use integer rounding for values >= 1.0
                formatStandard(value)
            }

        return format(
            context.getString(res),
            mapOf("count" to count, "formatted_count" to formattedString),
        )
    }

    private fun formatHighPrecision(value: Double): Pair<Double, String> {
        val formattedNumber =
            NumberFormatter.with()
                .locale(Locale.getDefault())
                .precision(Precision.maxSignificantDigits(1))
                .format(value)
        return Pair(formattedNumber.toBigDecimal().toDouble(), formattedNumber.toString())
    }

    private fun formatStandard(value: Double): Pair<Int, String> {
        val roundedInt = value.roundToInt()
        val formattedString =
            NumberFormatter.with().locale(Locale.getDefault()).format(roundedInt).toString()
        return Pair(roundedInt, formattedString)
    }
}
