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
 */
package com.android.healthconnect.controller.tests.datasources

import android.health.connect.HealthDataCategory
import android.os.Bundle
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasSibling
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.datasources.AggregationCardInfo
import com.android.healthconnect.controller.datasources.DataSourcesFragment
import com.android.healthconnect.controller.datasources.DataSourcesViewModel
import com.android.healthconnect.controller.datasources.DataSourcesViewModel.AggregationCardsState
import com.android.healthconnect.controller.datasources.DataSourcesViewModel.DataSourcesAndAggregationsInfo
import com.android.healthconnect.controller.datasources.DataSourcesViewModel.PotentialAppSourcesState
import com.android.healthconnect.controller.datasources.DataSourcesViewModel.PriorityListState
import com.android.healthconnect.controller.navigation.CATEGORY_KEY
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.lowercaseTitle
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.uppercaseTitle
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.app.AppUtils
import com.android.healthconnect.controller.shared.app.AppUtilsModule
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_3
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME_3
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeAppUtils
import com.android.healthconnect.controller.tests.utils.hasIndirectSibling
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.utils.LocalDateTimeFormatter
import com.android.healthconnect.controller.utils.logging.DataSourcesElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@UninstallModules(AppUtilsModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DataSourcesFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    @BindValue val dataSourcesViewModel: DataSourcesViewModel = mock()
    @BindValue val appUtils: AppUtils = FakeAppUtils()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()

    @Before
    fun setup() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        hiltRule.inject()
        whenever(dataSourcesViewModel.getCurrentSelection()).then { HealthDataCategory.ACTIVITY }
        whenever(dataSourcesViewModel.shouldShowAddAnAppButton).then { MutableLiveData(false) }
    }

    @After
    fun tearDown() {
        (appUtils as FakeAppUtils).reset()
        reset(healthConnectLogger)
    }

    @Test
    fun dataSourcesFragmentLogging_impressionsLogged() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState =
                        PotentialAppSourcesState.WithData(true, listOf(TEST_APP_3)),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.STEPS,
                                    FormattedEntry.FormattedAggregation(
                                        "1234 steps",
                                        "1234 steps",
                                        "TestApp",
                                    ),
                                    Instant.parse("2022-10-19T07:06:05.432Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.STEPS,
                            FormattedEntry.FormattedAggregation(
                                "1234 steps",
                                "1234 steps",
                                "TestApp",
                            ),
                            Instant.parse("2022-10-19T07:06:05.432Z"),
                        )
                    ),
                )
            )
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                onIdle()
                verify(healthConnectLogger, atLeast(1)).setPageId(PageName.DATA_SOURCES_PAGE)
                verify(healthConnectLogger).logPageImpression()
                verify(healthConnectLogger).logImpression(DataSourcesElement.DATA_TOTALS_CARD)
                verify(healthConnectLogger).logImpression(DataSourcesElement.DATA_TYPE_SPINNER)
                verify(healthConnectLogger, times(2))
                    .logImpression(DataSourcesElement.APP_SOURCE_BUTTON)
                verify(healthConnectLogger, times(2))
                    .logImpression(DataSourcesElement.OPEN_APP_SOURCE_MENU_BUTTON)
                verify(healthConnectLogger).logImpression(DataSourcesElement.ADD_AN_APP_BUTTON)
            }
    }

    @Test
    fun twoActivitySources_noDataTotals_isDisplayed() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState = AggregationCardsState.WithData(true, listOf()),
                )
            )
        }
        whenever(dataSourcesViewModel.getPriorityList()).then { listOf(TEST_APP, TEST_APP_2) }
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.WithData(true, listOf()))
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                onIdle()
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(doesNotExist())
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(doesNotExist())
                onView(withText(expectedFooter)).check(matches(isDisplayed()))
                verifyTestApp()
                verifyTestApp2()
                verify(healthConnectLogger, atLeast(1)).setPageId(PageName.DATA_SOURCES_PAGE)
                verify(healthConnectLogger, atLeast(1)).logPageImpression()
            }
    }

    @Test
    fun twoActivitySources_oneDataTotal_withinLastYear_isDisplayed() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.STEPS,
                                    FormattedEntry.FormattedAggregation(
                                        "1234 steps",
                                        "1234 steps",
                                        "TestApp",
                                    ),
                                    Instant.parse("2022-10-19T07:06:05.432Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.STEPS,
                            FormattedEntry.FormattedAggregation(
                                "1234 steps",
                                "1234 steps",
                                "TestApp",
                            ),
                            Instant.parse("2022-10-19T07:06:05.432Z"),
                        )
                    ),
                )
            )
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val dateFormatter = LocalDateTimeFormatter(targetContext)
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDate =
                    dateFormatter.formatShortDate(Instant.parse("2022-10-19T07:06:05.432Z"))
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
                onView(withText("1234 steps")).check(matches(isDisplayed()))
                onView(withText(expectedDate)).check(matches(isDisplayed()))
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(doesNotExist())
                onView(withText(expectedFooter)).check(matches(isDisplayed()))

                verifyTestApp()
                verifyTestApp2()
            }
    }

    @Test
    fun oneActivityDataTotal_olderThanOneYear_displaysYear() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.STEPS,
                                    FormattedEntry.FormattedAggregation(
                                        "1234 steps",
                                        "1234 steps",
                                        "TestApp",
                                    ),
                                    Instant.parse("2020-10-19T07:06:05.432Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.STEPS,
                            FormattedEntry.FormattedAggregation(
                                "1234 steps",
                                "1234 steps",
                                "TestApp",
                            ),
                            Instant.parse("2020-10-19T07:06:05.432Z"),
                        )
                    ),
                )
            )
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val dateFormatter = LocalDateTimeFormatter(targetContext)
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDate =
                    dateFormatter.formatLongDate(Instant.parse("2020-10-19T07:06:05.432Z"))

                onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
                onView(withText("1234 steps")).check(matches(isDisplayed()))
                onView(withText(expectedDate)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun twoSleepSources_oneDataTotal_withinLastYear_isDisplayed() {
        whenever(dataSourcesViewModel.getCurrentSelection()).then { HealthDataCategory.SLEEP }
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.SLEEP,
                                    FormattedEntry.FormattedAggregation(
                                        "11h 5m",
                                        "11h 5m",
                                        "TestApp",
                                    ),
                                    Instant.parse("2022-10-18T21:00:00.00Z"),
                                    Instant.parse("2022-10-19T08:05:00.00Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.SLEEP,
                            FormattedEntry.FormattedAggregation("11h 5m", "11h 5m", "TestApp"),
                            Instant.parse("2022-10-18T21:00:00.00Z"),
                            Instant.parse("2022-10-19T08:05:00.00Z"),
                        )
                    ),
                )
            )
        }

        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.SLEEP) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val dateFormatter = LocalDateTimeFormatter(targetContext)
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.SLEEP.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDateRange =
                    dateFormatter.formatDateRangeWithoutYear(
                        Instant.parse("2022-10-18T21:00:00.00Z"),
                        Instant.parse("2022-10-19T08:05:00.00Z"),
                    )
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
                onView(withText("11h 5m")).check(matches(isDisplayed()))
                onView(withText(expectedDateRange)).check(matches(isDisplayed()))
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(doesNotExist())
                onView(withText(expectedFooter)).check(matches(isDisplayed()))
                verifyTestApp()
                verifyTestApp2()
            }
    }

    @Test
    fun twoSleepSources_oneDataTotal_olderThanOneYear_isDisplayed() {
        whenever(dataSourcesViewModel.getCurrentSelection()).then { HealthDataCategory.SLEEP }
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.SLEEP,
                                    FormattedEntry.FormattedAggregation(
                                        "11h 5m",
                                        "11h 5m",
                                        "TestApp",
                                    ),
                                    Instant.parse("2020-10-18T21:00:00.00Z"),
                                    Instant.parse("2020-10-19T08:05:00.00Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.SLEEP,
                            FormattedEntry.FormattedAggregation("11h 5m", "11h 5m", "TestApp"),
                            Instant.parse("2020-10-18T21:00:00.00Z"),
                            Instant.parse("2020-10-19T08:05:00.00Z"),
                        )
                    ),
                )
            )
        }

        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.SLEEP) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val dateFormatter = LocalDateTimeFormatter(targetContext)
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.SLEEP.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDateRange =
                    dateFormatter.formatDateRangeWithYear(
                        Instant.parse("2020-10-18T21:00:00.00Z"),
                        Instant.parse("2020-10-19T08:05:00.00Z"),
                    )
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
                onView(withText("11h 5m")).check(matches(isDisplayed()))
                onView(withText(expectedDateRange)).check(matches(isDisplayed()))
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(doesNotExist())
                onView(withText(expectedFooter)).check(matches(isDisplayed()))
                verifyTestApp()
                verifyTestApp2()
            }
    }

    @Test
    fun twoSleepSources_oneDataTotal_startTimeOlderThanOneYear_endTimeWithinLastYear_isDisplayed() {
        whenever(dataSourcesViewModel.getCurrentSelection()).then { HealthDataCategory.SLEEP }
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.SLEEP,
                                    FormattedEntry.FormattedAggregation(
                                        "11h 5m",
                                        "11h 5m",
                                        "TestApp",
                                    ),
                                    Instant.parse("2020-12-31T21:00:00.00Z"),
                                    Instant.parse("2021-01-01T08:05:00.00Z"),
                                )
                            ),
                        ),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.SLEEP,
                            FormattedEntry.FormattedAggregation("11h 5m", "11h 5m", "TestApp"),
                            Instant.parse("2020-12-31T21:00:00.00Z"),
                            Instant.parse("2021-01-01T08:05:00.00Z"),
                        )
                    ),
                )
            )
        }

        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.SLEEP) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val dateFormatter = LocalDateTimeFormatter(targetContext)
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.SLEEP.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDateRange =
                    dateFormatter.formatDateRangeWithYear(
                        Instant.parse("2020-12-31T21:00:00.00Z"),
                        Instant.parse("2021-01-01T08:05:00.00Z"),
                    )
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
                onView(withText("11h 5m")).check(matches(isDisplayed()))
                onView(withText(expectedDateRange)).check(matches(isDisplayed()))
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(doesNotExist())
                onView(withText(expectedFooter)).check(matches(isDisplayed()))
                verifyTestApp()
                verifyTestApp2()
            }
    }

    @Test
    fun noSources_displaysEmptyState() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState = PriorityListState.WithData(true, listOf()),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState = AggregationCardsState.WithData(true, listOf()),
                )
            )
        }
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.WithData(true, listOf()))
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
                val expectedEmptyHeader = targetContext.getString(R.string.data_sources_empty_state)
                val categoryLabel =
                    targetContext.getString(HealthDataCategory.ACTIVITY.lowercaseTitle())
                val expectedEmptyFooter =
                    targetContext.getString(R.string.data_sources_empty_state_footer, categoryLabel)
                val expectedHelpLink = targetContext.getString(R.string.data_sources_help_link)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedEmptyHeader)).check(matches(isDisplayed()))
                onView(withText(expectedEmptyFooter)).check(matches(isDisplayed()))
                onView(withText(expectedHelpLink)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun addAnApp_shownWhenPotentialAppsExist() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState =
                        PotentialAppSourcesState.WithData(true, listOf(TEST_APP_3)),
                    aggregationCardsState = AggregationCardsState.WithData(true, listOf()),
                )
            )
        }
        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.WithData(true, listOf()))
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                onIdle()
                val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
                val expectedTitle =
                    targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
                val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
                val expectedDataSources = targetContext.getString(R.string.app_sources_header)
                val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
                val expectedFooter = targetContext.getString(R.string.data_sources_footer)

                onView(withText(expectedTitle)).check(matches(isDisplayed()))
                onView(withText(expectedDataTotals)).check(doesNotExist())
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
                onView(withText(expectedAddDataSource)).check(matches(isDisplayed()))
                onView(withText(expectedFooter)).check(matches(isDisplayed()))

                verifyTestApp()
                verifyTestApp2()
            }
    }

    @Test
    fun appOnPriorityList_whenDefaultApp_showsAsDeviceDefault() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val expectedTitle = targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
        val expectedDataTotals = targetContext.getString(R.string.data_totals_header)
        val expectedDataSources = targetContext.getString(R.string.app_sources_header)
        val expectedAddDataSource = targetContext.getString(R.string.data_sources_add_app)
        val expectedFooter = targetContext.getString(R.string.data_sources_footer)
        val expectedDefaultSummary = targetContext.getString(R.string.default_app_summary)

        (appUtils as FakeAppUtils).setDefaultApp(TEST_APP_PACKAGE_NAME)
        launchFragment(listOf(TEST_APP, TEST_APP_2)).use {
            onIdle()

            onView(withText(expectedTitle)).check(matches(isDisplayed()))
            onView(withText(expectedDataTotals)).check(matches(isDisplayed()))
            onView(withText(expectedDataSources)).check(matches(isDisplayed()))
            onView(withText(expectedAddDataSource)).check(doesNotExist())
            onView(withText(expectedFooter)).perform(scrollTo()).check(matches(isDisplayed()))

            onView(
                    allOf(
                        withText(TEST_APP_NAME),
                        hasIndirectSibling(withText("1")),
                        hasSibling(withText(expectedDefaultSummary)),
                    )
                )
                .perform(scrollTo())
                .check(matches(isDisplayed()))

            onView(
                    allOf(
                        withText(TEST_APP_NAME_2),
                        hasIndirectSibling(withText("2")),
                        hasSibling(not(withText(expectedDefaultSummary))),
                    )
                )
                .perform(scrollTo())
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun atLeastOneSourceLoading_showsLoading() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState =
                        PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState = AggregationCardsState.Loading(true),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.Loading(false))
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use { onView(withId(R.id.progress_indicator)).check(matches(isDisplayed())) }
    }

    @Test
    fun atLeastOneSourceLoadingFailed_showsError() {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState = PriorityListState.LoadingFailed(true),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState = AggregationCardsState.WithData(true, listOf()),
                )
            )
        }

        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(listOf(TEST_APP, TEST_APP_2))
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.WithData(true, listOf()))
        }
        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                onIdle()

                onView(withId(R.id.error_view)).check(matches(isDisplayed()))
            }
    }

    @Test
    fun clickOnTopAppSource_menuHasCorrectOptions() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val contentDesc =
            targetContext.getString(R.string.see_actions_button_content_description, TEST_APP_NAME)
        val expectedMoveUp = targetContext.getString(R.string.move_up)
        val expectedMoveDown = targetContext.getString(R.string.move_down)
        val expectedRemove = targetContext.getString(R.string.remove)

        launchFragment(listOf(TEST_APP, TEST_APP_2, TEST_APP_3)).use {
            onView(withContentDescription(contentDesc)).perform(scrollTo()).perform(click())
            onIdle()

            verify(healthConnectLogger)
                .logInteraction(DataSourcesElement.OPEN_APP_SOURCE_MENU_BUTTON)
            onView(withText(expectedMoveUp)).check(doesNotExist())
            onView(withText(expectedMoveDown)).check(matches(isDisplayed()))
            onView(withText(expectedRemove)).check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.MOVE_APP_SOURCE_DOWN_MENU_BUTTON)
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.REMOVE_APP_SOURCE_MENU_BUTTON)
        }
    }

    @Test
    fun clickOnMiddleAppSource_menuHasCorrectOptions() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val contentDesc =
            targetContext.getString(
                R.string.see_actions_button_content_description,
                TEST_APP_NAME_2,
            )
        val expectedMoveUp = targetContext.getString(R.string.move_up)
        val expectedMoveDown = targetContext.getString(R.string.move_down)
        val expectedRemove = targetContext.getString(R.string.remove)

        launchFragment(listOf(TEST_APP, TEST_APP_2, TEST_APP_3)).use {
            onView(withContentDescription(contentDesc)).perform(scrollTo()).perform(click())
            onIdle()

            verify(healthConnectLogger)
                .logInteraction(DataSourcesElement.OPEN_APP_SOURCE_MENU_BUTTON)
            onView(withText(expectedMoveUp)).check(matches(isDisplayed()))
            onView(withText(expectedMoveDown)).check(matches(isDisplayed()))
            onView(withText(expectedRemove)).check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.MOVE_APP_SOURCE_UP_MENU_BUTTON)
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.MOVE_APP_SOURCE_DOWN_MENU_BUTTON)
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.REMOVE_APP_SOURCE_MENU_BUTTON)
        }
    }

    @Test
    fun clickOnBottomAppSource_menuHasCorrectOptions() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val contentDesc =
            targetContext.getString(
                R.string.see_actions_button_content_description,
                TEST_APP_NAME_3,
            )
        val expectedMoveUp = targetContext.getString(R.string.move_up)
        val expectedRemove = targetContext.getString(R.string.remove)

        launchFragment(listOf(TEST_APP, TEST_APP_2, TEST_APP_3)).use {
            onView(withContentDescription(contentDesc)).perform(scrollTo()).perform(click())
            onIdle()

            verify(healthConnectLogger)
                .logInteraction(DataSourcesElement.OPEN_APP_SOURCE_MENU_BUTTON)
            onView(withText(expectedMoveUp)).check(matches(isDisplayed()))
            onView(withText("Move down")).check(doesNotExist())
            onView(withText(expectedRemove)).check(matches(isDisplayed()))
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.MOVE_APP_SOURCE_UP_MENU_BUTTON)
            verify(healthConnectLogger)
                .logImpression(DataSourcesElement.REMOVE_APP_SOURCE_MENU_BUTTON)
        }
    }

    @Test
    fun switchingCategory_fromEmptyToWithData_removesEmptyState() {
        val dataSourcesLiveData = MutableLiveData<DataSourcesAndAggregationsInfo>()
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val expectedActivityTitle =
            targetContext.getString(HealthDataCategory.ACTIVITY.uppercaseTitle())
        val expectedSleepTitle = targetContext.getString(HealthDataCategory.SLEEP.uppercaseTitle())
        val expectedEmptyHeader = targetContext.getString(R.string.data_sources_empty_state)
        val expectedDataSources = targetContext.getString(R.string.app_sources_header)

        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo)
            .thenReturn(dataSourcesLiveData)
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(AggregationCardsState.WithData(true, listOf()))
        }

        val emptyData =
            DataSourcesAndAggregationsInfo(
                priorityListState = PriorityListState.WithData(true, listOf()),
                potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                aggregationCardsState = AggregationCardsState.WithData(true, listOf()),
            )

        val withData =
            DataSourcesAndAggregationsInfo(
                priorityListState = PriorityListState.WithData(true, listOf(TEST_APP, TEST_APP_2)),
                potentialAppSourcesState =
                    PotentialAppSourcesState.WithData(true, listOf(TEST_APP_3)),
                aggregationCardsState =
                    AggregationCardsState.WithData(
                        true,
                        listOf(
                            AggregationCardInfo(
                                FitnessPermissionType.STEPS,
                                FormattedEntry.FormattedAggregation(
                                    "1234 steps",
                                    "1234 steps",
                                    "TestApp",
                                ),
                                Instant.parse("2022-10-19T07:06:05.432Z"),
                            )
                        ),
                    ),
            )
        whenever(dataSourcesViewModel.loadData(HealthDataCategory.ACTIVITY)).then {
            dataSourcesLiveData.postValue(emptyData)
        }
        whenever(dataSourcesViewModel.loadData(HealthDataCategory.SLEEP)).then {
            dataSourcesLiveData.postValue(withData)
        }

        launchFragment<DataSourcesFragment>(
                Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
            )
            .use {
                onIdle()
                onView(withText(expectedEmptyHeader)).check(matches(isDisplayed()))

                onView(withId(android.R.id.text1)).perform(click())
                onView(withText(expectedSleepTitle)).perform(click())
                onIdle()

                onView(withText(expectedEmptyHeader)).check(doesNotExist())
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))

                whenever(dataSourcesViewModel.loadData(HealthDataCategory.ACTIVITY)).then {
                    dataSourcesLiveData.postValue(withData)
                }

                onView(withId(android.R.id.text1)).perform(click())
                onView(withText(expectedActivityTitle)).perform(click())
                onIdle()

                onView(withText(expectedEmptyHeader)).check(doesNotExist())
                onView(withText(expectedDataSources)).check(matches(isDisplayed()))
            }
    }

    private fun launchFragment(priorityList: List<AppMetadata>): ActivityScenario<TestActivity> {
        whenever(dataSourcesViewModel.dataSourcesAndAggregationsInfo).then {
            MutableLiveData(
                DataSourcesAndAggregationsInfo(
                    priorityListState = PriorityListState.WithData(true, priorityList),
                    potentialAppSourcesState = PotentialAppSourcesState.WithData(true, listOf()),
                    aggregationCardsState =
                        AggregationCardsState.WithData(
                            true,
                            listOf(
                                AggregationCardInfo(
                                    FitnessPermissionType.STEPS,
                                    FormattedEntry.FormattedAggregation(
                                        "1234 steps",
                                        "1234 steps",
                                        "TestApp",
                                    ),
                                    Instant.parse("2022-10-19T07:06:05.432Z"),
                                )
                            ),
                        ),
                )
            )
        }
        whenever(dataSourcesViewModel.getPriorityList()).thenReturn(priorityList)
        whenever(dataSourcesViewModel.updatedAggregationCardsData).then {
            MutableLiveData(
                AggregationCardsState.WithData(
                    true,
                    listOf(
                        AggregationCardInfo(
                            FitnessPermissionType.STEPS,
                            FormattedEntry.FormattedAggregation(
                                "1234 steps",
                                "1234 steps",
                                "TestApp",
                            ),
                            Instant.parse("2022-10-19T07:06:05.432Z"),
                        )
                    ),
                )
            )
        }
        return launchFragment<DataSourcesFragment>(
            Bundle().apply { putInt(CATEGORY_KEY, HealthDataCategory.ACTIVITY) }
        )
    }

    private fun verifyTestApp() {
        onView(allOf(withText(TEST_APP_NAME), hasIndirectSibling(withText("1"))))
            .perform(scrollTo())
            .check(matches(isDisplayed()))
    }

    private fun verifyTestApp2() {
        onView(allOf(withText(TEST_APP_NAME_2), hasIndirectSibling(withText("2"))))
            .perform(scrollTo())
            .check(matches(isDisplayed()))
    }
}
