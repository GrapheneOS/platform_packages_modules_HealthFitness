/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.healthconnect.controller.tests.exportimport

import android.health.connect.exportimport.ScheduledExportSettings
import android.health.connect.exportimport.ScheduledExportStatus
import android.os.Bundle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.exportimport.ScheduledExportFragment
import com.android.healthconnect.controller.exportimport.api.ExportFrequency
import com.android.healthconnect.controller.exportimport.api.HealthDataExportManager
import com.android.healthconnect.controller.service.HealthDataExportManagerModule
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TestTimeSource
import com.android.healthconnect.controller.tests.utils.checkBoxOf
import com.android.healthconnect.controller.tests.utils.di.FakeHealthDataExportManager
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.utils.LocalDateTimeFormatter
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.ScheduledExportElement
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@HiltAndroidTest
@UninstallModules(HealthDataExportManagerModule::class)
@kotlinx.coroutines.ExperimentalCoroutinesApi
@RunWith(AndroidJUnit4::class)
class ScheduledExportFragmentTest {
    companion object {
        private const val TEST_NEXT_EXPORT_FILE_NAME = "hc.zip"
        private const val TEST_NEXT_EXPORT_APP_NAME = "Dropbox"
        // The fake 'now' is 2022-10-20T07:06:05.432Z.
        private val TEST_LAST_SUCCESSFUL_TIME = Instant.parse("2022-09-20T07:06:05.432Z")
    }

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()

    @BindValue val healthDataExportManager: HealthDataExportManager = FakeHealthDataExportManager()
    private val fakeHealthDataExportManager = healthDataExportManager as FakeHealthDataExportManager

    @BindValue val timeSource = TestTimeSource
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()

    @Before
    fun setup() {
        hiltRule.inject()
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_NEVER.periodInDays)
                .setNextExportAppName(TEST_NEXT_EXPORT_APP_NAME)
                .setNextExportFileName(TEST_NEXT_EXPORT_FILE_NAME)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)
    }

    @After
    fun tearDown() {
        fakeHealthDataExportManager.reset()
    }

    @Test
    fun isDisplayedCorrectly() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .setNextExportAppName(TEST_NEXT_EXPORT_APP_NAME)
                .setNextExportFileName(TEST_NEXT_EXPORT_FILE_NAME)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            onView(withText(targetContext.getString(R.string.automatic_export_switch_text)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.choose_frequency_category)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.frequency_daily)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.frequency_weekly)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.frequency_monthly)))
                .check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.next_export_text)))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        targetContext.getString(R.string.scheduled_export_settings_footer_text)
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        targetContext.getString(
                            R.string.next_export_file_location,
                            TEST_NEXT_EXPORT_APP_NAME,
                            TEST_NEXT_EXPORT_FILE_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun impressionsLogged() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            onView(withText(targetContext.getString(R.string.automatic_export_switch_text)))
                .check(matches(isDisplayed()))
            verify(healthConnectLogger, atLeast(1)).logPageImpression()
            verify(healthConnectLogger)
                .logImpression(ScheduledExportElement.EXPORT_SETTINGS_FREQUENCY_DAILY)
            verify(healthConnectLogger)
                .logImpression(ScheduledExportElement.EXPORT_SETTINGS_FREQUENCY_WEEKLY)
            verify(healthConnectLogger)
                .logImpression(ScheduledExportElement.EXPORT_SETTINGS_FREQUENCY_MONTHLY)
        }
    }

    @Test
    fun whenOnlyAppNameIsAvailable_showsAppName() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .setNextExportAppName(TEST_NEXT_EXPORT_APP_NAME)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            onView(withText("Dropbox")).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenOnlyFileNameIsAvailable_showsFileName() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .setNextExportFileName(TEST_NEXT_EXPORT_FILE_NAME)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            onView(withText("hc.zip")).check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenLastSuccessfulExportDateIsNull_showsNextExportText() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(null)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        launchFragment<ScheduledExportFragment>(Bundle()).use {
            onView(withText(targetContext.getString(R.string.next_export_text)))
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenScheduledTimeIsInFuture_showsNextExportStatus() {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(NOW)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val dateFormatter = LocalDateTimeFormatter(targetContext)
            val expectedDate = dateFormatter.formatLongDate(NOW.plus(1, ChronoUnit.DAYS))
            val expectedText = targetContext.getString(R.string.next_export_time, expectedDate)
            onView(withText(expectedText)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun dailyExport_checkedButtonMatchesExportFrequency() {
        fakeHealthDataExportManager.configureScheduledExport(
            ScheduledExportSettings.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        )
        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.frequency_daily)
            onView(checkBoxOf(label)).check(matches(isChecked()))
        }
    }

    @Test
    fun weeklyExport_checkedButtonMatchesExportFrequency() {
        fakeHealthDataExportManager.configureScheduledExport(
            ScheduledExportSettings.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_WEEKLY.periodInDays)
                .build()
        )
        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.frequency_weekly)
            onView(checkBoxOf(label)).check(matches(isChecked()))
        }
    }

    @Test
    fun monthlyExport_checkedButtonMatchesExportFrequency() {
        fakeHealthDataExportManager.configureScheduledExport(
            ScheduledExportSettings.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_MONTHLY.periodInDays)
                .build()
        )
        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.frequency_monthly)
            onView(checkBoxOf(label)).check(matches(isChecked()))
        }
    }

    @Test
    fun turnsOffControl_offIsDisplayed() = runTest {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.automatic_export_switch_text)
            onView(withText(label)).check(matches(isDisplayed()))
            onView(withText(label)).perform(click())

            advanceUntilIdle()
            assertThat(healthDataExportManager.getScheduledExportPeriodInDays())
                .isEqualTo(ExportFrequency.EXPORT_FREQUENCY_NEVER.periodInDays)
        }
    }

    @Test
    fun turnsOffControl_exportFrequencySectionDoesNotExist() = runTest {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val useScheduledExportLabel =
                targetContext.getString(R.string.automatic_export_switch_text)
            onView(withText(useScheduledExportLabel)).check(matches(isDisplayed()))
            onView(withText(useScheduledExportLabel)).perform(click())
            advanceUntilIdle()

            onView(withText(useScheduledExportLabel)).check(matches(isDisplayed()))
            onView(withText(targetContext.getString(R.string.choose_frequency_category)))
                .check(doesNotExist())
            onView(withText(targetContext.getString(R.string.frequency_daily)))
                .check(doesNotExist())
            onView(withText(targetContext.getString(R.string.frequency_weekly)))
                .check(doesNotExist())
            onView(withText(targetContext.getString(R.string.frequency_monthly)))
                .check(doesNotExist())
        }
    }

    @Test
    fun turnsOffControl_doesNotShowExportStatus() = runTest {
        val scheduledExportStatus =
            ScheduledExportStatus.Builder()
                .setLastSuccessfulExportTime(TEST_LAST_SUCCESSFUL_TIME)
                .setDataExportError(ScheduledExportStatus.DATA_EXPORT_ERROR_NONE)
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        fakeHealthDataExportManager.setScheduledExportStatus(scheduledExportStatus)

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.automatic_export_switch_text)
            onView(withText(label)).check(matches(isDisplayed()))
            onView(withText(label)).perform(click())
            advanceUntilIdle()

            val nextExportText = targetContext.getString(R.string.next_export_text)
            onView(withText(nextExportText)).check(doesNotExist())
        }
    }

    @Test
    fun turnsOffControlAndOnAgain_exportFrequencyNotChanged() = runTest {
        fakeHealthDataExportManager.configureScheduledExport(
            ScheduledExportSettings.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_WEEKLY.periodInDays)
                .build()
        )
        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val label = targetContext.getString(R.string.automatic_export_switch_text)
            onView(withText(label)).check(matches(isDisplayed()))
            onView(withText(label)).perform(click())
            advanceUntilIdle()
            assertThat(healthDataExportManager.getScheduledExportPeriodInDays())
                .isEqualTo(ExportFrequency.EXPORT_FREQUENCY_NEVER.periodInDays)
            onView(withText(label)).check(matches(isDisplayed()))
            onView(withText(label)).perform(click())
            advanceUntilIdle()
            assertThat(healthDataExportManager.getScheduledExportPeriodInDays())
                .isEqualTo(ExportFrequency.EXPORT_FREQUENCY_WEEKLY.periodInDays)
        }
    }

    @Test
    fun selectsAnotherFrequency_updatesExportFrequency() = runTest {
        fakeHealthDataExportManager.configureScheduledExport(
            ScheduledExportSettings.Builder()
                .setPeriodInDays(ExportFrequency.EXPORT_FREQUENCY_DAILY.periodInDays)
                .build()
        )

        launchFragment<ScheduledExportFragment>(Bundle()).use {
            val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
            val dailyLabel = targetContext.getString(R.string.frequency_daily)
            val monthlyLabel = targetContext.getString(R.string.frequency_monthly)
            onView(withText(dailyLabel)).check(matches(isDisplayed()))
            onView(checkBoxOf(dailyLabel)).check(matches(isChecked()))
            onView(withText(monthlyLabel)).check(matches(isDisplayed()))
            onView(withText(monthlyLabel)).perform(click())
            advanceUntilIdle()
            assertThat(fakeHealthDataExportManager.getScheduledExportPeriodInDays())
                .isEqualTo(ExportFrequency.EXPORT_FREQUENCY_MONTHLY.periodInDays)
            verify(healthConnectLogger)
                .logInteraction(ScheduledExportElement.EXPORT_SETTINGS_FREQUENCY_MONTHLY)
        }
    }
}
