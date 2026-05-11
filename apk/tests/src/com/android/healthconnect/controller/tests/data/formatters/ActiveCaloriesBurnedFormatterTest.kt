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
package com.android.healthconnect.controller.tests.data.formatters

import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.units.Energy
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.data.formatters.ActiveCaloriesBurnedFormatter
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.getMetaData
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.units.EnergyUnit
import com.android.healthconnect.controller.units.UnitPreferences
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ActiveCaloriesBurnedFormatterTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @Inject lateinit var formatter: ActiveCaloriesBurnedFormatter
    @Inject lateinit var preferences: UnitPreferences

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        InstrumentationRegistry.getInstrumentation().context.setLocale(Locale.US)
        hiltRule.inject()
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_smallCalories_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        // 200.0 cal = 0.2 kcal (1 significant figure)
        val record = getActiveCaloriesBurnedRecord(calories = 200.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.2 Cal")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_verySmallCalories_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        // 50.0 cal = 0.05 kcal
        val record = getActiveCaloriesBurnedRecord(calories = 50.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.05 Cal")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_tinyCalories_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        // 5.0 cal = 0.005 kcal
        val record = getActiveCaloriesBurnedRecord(calories = 5.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.005 Cal")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyCalories_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        // 0.0125 cal = 0.0000125 kcal
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        assertThat(formatter.formatValue(record)).isEqualTo("0.00001 Cal")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyCalories_franceLocale_returnsFormattedEnergy() = runBlocking {
        InstrumentationRegistry.getInstrumentation().context.setLocale(Locale.FRANCE)
        preferences.energyUnit = EnergyUnit.CALORIE
        // 0.0125 cal = 0.0000125 kcal
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        val actual = formatter.formatValue(record)
        assertThat(actual).startsWith("0,00001")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyCalories_arabicLocale_returnsFormattedEnergy() = runBlocking {
        val arabicIndicLocale = Locale.forLanguageTag("ar-EG")
        InstrumentationRegistry.getInstrumentation().context.setLocale(arabicIndicLocale)
        preferences.energyUnit = EnergyUnit.CALORIE
        // 0.0125 cal = 0.0000125 kcal
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        val actual = formatter.formatValue(record)
        assertThat(actual).contains("٠٫٠٠٠٠")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_smallKiloJoules_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 200.0 cal = 0.8368 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 200.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.8 kJ")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_verySmallKiloJoules_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 50.0 cal = 0.2092 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 50.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.2 kJ")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_tinyKiloJoules_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 5.0 cal = 0.02092 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 5.0)

        assertThat(formatter.formatValue(record)).isEqualTo("0.02 kJ")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyKiloJoules_returnsFormattedEnergyWithOneSigFig() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 0.0125 cal = 0.0523 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        assertThat(formatter.formatValue(record)).isEqualTo("0.00005 kJ")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyKiloJoules_franceLocale_returnsFormattedEnergy() = runBlocking {
        InstrumentationRegistry.getInstrumentation().context.setLocale(Locale.FRANCE)
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 0.0125 cal = 0.0523 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        val actual = formatter.formatValue(record)
        assertThat(actual).startsWith("0,00005")
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    fun formatValue_veryTinyKiloJoules_arabicLocale_returnsFormattedEnergy() = runBlocking {
        val arabicIndicLocale = Locale.forLanguageTag("ar-EG")
        InstrumentationRegistry.getInstrumentation().context.setLocale(arabicIndicLocale)
        preferences.energyUnit = EnergyUnit.KILOJOULE
        // 0.0125 cal = 0.0523 kJ
        val record = getActiveCaloriesBurnedRecord(calories = 0.0125)

        val actual = formatter.formatValue(record)
        assertThat(actual).contains("٠٫٠٠٠٠٥")
    }

    @Test
    fun formatValue_calories_returnsFormattedEnergy() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        val record = getActiveCaloriesBurnedRecord(calories = 3000.0)

        assertThat(formatter.formatValue(record)).isEqualTo("3 Cal")
    }

    @Test
    fun formatValue_kj_returnsFormattedEnergy() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        val record = getActiveCaloriesBurnedRecord(calories = 3107.0)

        assertThat(formatter.formatValue(record)).isEqualTo("13 kJ")
    }

    @Test
    fun formatA11yValue_calories_returnsFormattedEnergy() = runBlocking {
        preferences.energyUnit = EnergyUnit.CALORIE
        val record = getActiveCaloriesBurnedRecord(calories = 13000.0)

        assertThat(formatter.formatA11yValue(record)).isEqualTo("13 calories")
    }

    @Test
    fun formatA11yValue_kj_returnsFormattedEnergy() = runBlocking {
        preferences.energyUnit = EnergyUnit.KILOJOULE
        val record = getActiveCaloriesBurnedRecord(calories = 3107.0)

        assertThat(formatter.formatA11yValue(record)).isEqualTo("13 kilojoules")
    }

    private fun getActiveCaloriesBurnedRecord(calories: Double): ActiveCaloriesBurnedRecord {
        return ActiveCaloriesBurnedRecord.Builder(
                getMetaData(),
                NOW,
                NOW.plusSeconds(1),
                Energy.fromCalories(calories),
            )
            .build()
    }
}
