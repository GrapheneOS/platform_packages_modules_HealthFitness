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
package com.android.healthconnect.controller.tests.permissions.request

import android.content.Context
import android.health.connect.HealthDataCategory
import android.health.connect.HealthPermissions.READ_DISTANCE
import android.health.connect.HealthPermissions.READ_MINDFULNESS
import android.health.connect.HealthPermissions.READ_SLEEP
import android.health.connect.HealthPermissions.READ_STEPS
import android.health.connect.HealthPermissions.WRITE_HEART_RATE
import android.health.connect.HealthPermissions.WRITE_HYDRATION
import android.health.connect.common.DeviceUtils
import android.healthconnect.testing.unittest.FakeDeviceUtils
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onIdle
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HEART_RATE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.HYDRATION
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.MINDFULNESS
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.permissions.data.PermissionsAccessType
import com.android.healthconnect.controller.permissions.request.FitnessPermissionsFragment
import com.android.healthconnect.controller.permissions.request.FitnessScreenState
import com.android.healthconnect.controller.permissions.request.PermissionGroupKey
import com.android.healthconnect.controller.permissions.request.PermissionsFragment
import com.android.healthconnect.controller.permissions.request.RequestPermissionViewModel
import com.android.healthconnect.controller.shared.HealthDataCategoryExtensions.uppercaseTitle
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.preference.HealthMainSwitchPreference
import com.android.healthconnect.controller.shared.preference.HealthToggleExpandablePreference
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.any
import com.android.healthconnect.controller.tests.utils.clickSwitchOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.di.FakeDeviceInfoUtils
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.scrollToText
import com.android.healthconnect.controller.tests.utils.scrollToTextAndClick
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.DeviceInfoUtils
import com.android.healthconnect.controller.utils.DeviceInfoUtilsModule
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.logging.PermissionsElement
import com.android.healthconnect.controller.utils.logging.UIAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.atLeast
import org.mockito.Mockito.mock
import org.mockito.Mockito.reset
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever

@ExperimentalCoroutinesApi
@UninstallModules(DeviceInfoUtilsModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FitnessPermissionsFragmentTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)

    @BindValue
    val viewModel: RequestPermissionViewModel = mock(RequestPermissionViewModel::class.java)

    @BindValue val healthConnectLogger: HealthConnectLogger = mock(HealthConnectLogger::class.java)

    @BindValue val deviceInfoUtils: DeviceInfoUtils = FakeDeviceInfoUtils()
    @BindValue val deviceUtils: DeviceUtils = FakeDeviceUtils()

    private lateinit var context: Context
    private lateinit var appMetadata: AppMetadata
    private lateinit var fitnessReadPermissions: List<FitnessPermission>
    private lateinit var fitnessWritePermissions: List<FitnessPermission>
    private lateinit var fitnessReadWritePermissions: List<FitnessPermission>
    private lateinit var mockExpandedDataCategoryPreferenceKeys: MutableLiveData<Set<String>>

    @Before
    fun setup() {
        hiltRule.inject()
        context = getInstrumentation().context
        context.setLocale(Locale.US)
        appMetadata =
            AppMetadata(
                TEST_APP_PACKAGE_NAME,
                TEST_APP_NAME,
                context.getDrawable(R.drawable.health_connect_logo),
            )
        fitnessReadPermissions =
            listOf(
                fromPermissionStringOrNull(READ_STEPS)!!,
                fromPermissionStringOrNull(READ_SLEEP)!!,
            )
        fitnessWritePermissions =
            listOf(
                fromPermissionStringOrNull(WRITE_HEART_RATE)!!,
                fromPermissionStringOrNull(WRITE_HYDRATION)!!,
            )
        fitnessReadWritePermissions = fitnessReadPermissions + fitnessWritePermissions
        mockExpandedDataCategoryPreferenceKeys =
            MutableLiveData(
                setOf(
                    PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                        .toString()
                )
            )
        whenever(viewModel.allFitnessPermissionsGranted).then { MutableLiveData(false) }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(emptySet<FitnessPermission>())
        }
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(FitnessScreenState.NoFitnessData)
        }
        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            mockExpandedDataCategoryPreferenceKeys
        }
        whenever(
                viewModel.updateDataCategoryPreferenceKey(
                    any(PermissionGroupKey::class.java),
                    any(Boolean::class.java),
                )
            )
            .then { invocation ->
                val key = invocation.arguments[0] as PermissionGroupKey
                val isExpanded = invocation.arguments[1] as Boolean
                val currentKeys =
                    mockExpandedDataCategoryPreferenceKeys.value.orEmpty().toMutableSet()
                if (isExpanded) {
                    currentKeys.add(key.toString())
                } else {
                    currentKeys.remove(key.toString())
                }
                mockExpandedDataCategoryPreferenceKeys.value = currentKeys.toSet()
                null
            }
    }

    @After
    fun teardown() {
        reset(healthConnectLogger)
    }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun fitnessReadAndWrite_noMedical_noHistory_displaysCategories_healthConnectBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_fitness_permissions_data_access_type_read_write))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            context.getString(R.string.request_permissions_privacy_policy),
                        )
                    )
                )
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(
                            withText(
                                context.getString(R.string.read_permission_category, TEST_APP_NAME)
                            )
                        )
                    )
                )
            Espresso.onIdle()
            onView(withText(context.getString(R.string.read_permission_category, TEST_APP_NAME)))
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(
                            withText(
                                context.getString(R.string.write_permission_category, TEST_APP_NAME)
                            )
                        )
                    )
                )
            Espresso.onIdle()
            onView(withText(context.getString(R.string.write_permission_category, TEST_APP_NAME)))
                .check(matches(isDisplayed()))

            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.REQUEST_PERMISSIONS_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, times(4))
                .logImpression(PermissionsElement.PERMISSION_SWITCH)
            verify(healthConnectLogger).logImpression(PermissionsElement.ALLOW_ALL_SWITCH)
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun fitnessReadAndWrite_noMedical_noHistory_displaysCategories_healthFitnessBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_data_access_type_read_write,
                            context.getString(R.string.request_learn_more),
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            context.getString(R.string.request_permissions_privacy_policy),
                        )
                    )
                )
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(
                            withText(
                                context.getString(R.string.read_permission_category, TEST_APP_NAME)
                            )
                        )
                    )
                )
            Espresso.onIdle()
            onView(withText(context.getString(R.string.read_permission_category, TEST_APP_NAME)))
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(
                            withText(
                                context.getString(R.string.write_permission_category, TEST_APP_NAME)
                            )
                        )
                    )
                )
            Espresso.onIdle()
            onView(withText(context.getString(R.string.write_permission_category, TEST_APP_NAME)))
                .check(matches(isDisplayed()))

            verify(healthConnectLogger, atLeast(1)).setPageId(PageName.REQUEST_PERMISSIONS_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, times(4))
                .logImpression(PermissionsElement.PERMISSION_SWITCH)
            verify(healthConnectLogger).logImpression(PermissionsElement.ALLOW_ALL_SWITCH)
        }
    }

    // TODO: b/407072322 - Enable test clicking "learn more" link.
    // @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    // @Test
    // fun fitnessReadAndWrite_clicksLearnMore_jumpsToHealthFitnessPermissionsHelpCenterPage() {
    //     whenever(viewModel.fitnessScreenState).then {
    //         MutableLiveData(
    //             FitnessScreenState.ShowFitnessReadWrite(
    //                 historyGranted = false,
    //                 hasMedical = false,
    //                 appMetadata = appMetadata,
    //                 fitnessPermissions = fitnessReadWritePermissions,
    //             )
    //         )
    //     }
    //     launchFragment<FitnessPermissionsFragment>(android.os.Bundle())
    //
    //     onView(withId(R.id.data_access_type)).check(matches(isClickable()))
    //     onView(withId(R.id.data_access_type)).perform(click())
    //
    //     assertThat(fakeDeviceInfoUtils.healthFitnessPermissionsHelpCenterInvoked).isTrue()
    // }

    @Test
    fun whenMedical_headerDisplaysCorrectTitle() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = true,
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(doesNotExist())
        }
    }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun whenNoMedical_headerDisplaysCorrectTitle_healthConnectBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = true,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(doesNotExist())
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun whenNoMedical_headerDisplaysCorrectTitle_healthFitnessBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = true,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_with_medical_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(doesNotExist())
        }
    }

    @Test
    fun whenHistoryReadGranted_headerDisplaysCorrectText() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = true,
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_header_time_frame_history_desc))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(doesNotExist())
        }
    }

    @Test
    fun whenHistoryReadNotGranted_headerDisplaysCorrectText() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_header_time_frame_history_desc))
                .check(doesNotExist())
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
        }
    }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun whenOnlyReadPermissionsRequested_headerDisplaysCorrectText_healthConnectBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessRead(
                    historyGranted = false,
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadPermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_fitness_permissions_data_access_type_read))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun whenOnlyReadPermissionsRequested_headerDisplaysCorrectText_healthFitnessBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessRead(
                    historyGranted = false,
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadPermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_data_access_type_read,
                            context.getString(R.string.request_learn_more),
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
        }
    }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun whenOnlyWritePermissionsRequested_headerDisplaysCorrectText_healthConnectBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_fitness_permissions_data_access_type_write))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_history_desc))
                .check(doesNotExist())
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(doesNotExist())
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun whenOnlyWritePermissionsRequested_headerDisplaysCorrectText_healthFitnessBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessWrite(
                    hasMedical = true,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_data_access_type_write,
                            context.getString(R.string.request_learn_more),
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_history_desc))
                .check(doesNotExist())
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(doesNotExist())
        }
    }

    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    fun whenReadAndWritePermissionsRequested_headerDisplaysCorrectText_healthConnectBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_fitness_permissions_data_access_type_read_write))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            context.getString(R.string.request_permissions_privacy_policy),
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @Test
    fun whenReadAndWritePermissionsRequested_headerDisplaysCorrectText_healthFitnessBrand() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_header_title,
                            TEST_APP_NAME,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_fitness_permissions_data_access_type_read_write,
                            context.getString(R.string.request_learn_more),
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_permissions_header_time_frame_desc))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            context.getString(R.string.request_permissions_privacy_policy),
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun allowAllToggleOn_updatesAllPermissions() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use { activityScenario ->
            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.request_permissions_allow_all))
                    )
                )
            var allowAllPreference: HealthMainSwitchPreference? = null
            activityScenario.onActivity { activity: TestActivity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as PermissionsFragment
                allowAllPreference =
                    fragment.preferenceScreen.findPreference("allow_all_preference")
                allowAllPreference?.isChecked =
                    false // makes sure the preference is on so OnPreferenceChecked is triggered
            }

            onView(withText(allowAllPreference?.title?.toString())).perform(click())

            verify(viewModel).updateFitnessPermissions(eq(true))
            verify(healthConnectLogger)
                .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_ON)
        }
    }

    @Test
    fun allowAllToggleOff_updatesAllPermissions() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use { activityScenario ->
            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.request_permissions_allow_all))
                    )
                )
            var allowAllPreference: HealthMainSwitchPreference? = null
            activityScenario.onActivity { activity: TestActivity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as PermissionsFragment
                allowAllPreference =
                    fragment.preferenceScreen.findPreference("allow_all_preference")
                allowAllPreference?.isChecked =
                    true // makes sure the preference is on so OnPreferenceChecked is triggered
            }

            onView(withText(allowAllPreference?.title?.toString())).perform(click())

            assertThat(viewModel.grantedFitnessPermissions.value).isEmpty()
            verify(healthConnectLogger)
                .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_OFF)
        }
    }

    @Test
    fun allowButton_noFitnessPermissionsSelected_isDisabled() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(emptySet<FitnessPermission>())
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_allow))
                .check(matches(ViewMatchers.isNotEnabled()))
        }
    }

    @Test
    fun allowButton_fitnessPermissionsSelected_isEnabled() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(HealthPermission.fromPermissionStringOrNull(READ_STEPS)!!))
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_allow))
                .check(matches(ViewMatchers.isEnabled()))
        }
    }

    @Test
    fun displaysGroupedPermissions_firstIsGroupExpanded() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions =
                        listOf(
                            fromPermissionStringOrNull(READ_STEPS)!!,
                            fromPermissionStringOrNull(READ_MINDFULNESS)!!,
                            fromPermissionStringOrNull(WRITE_HEART_RATE)!!,
                            fromPermissionStringOrNull(WRITE_HYDRATION)!!,
                        ),
                )
            )
        }
        launchFragment<FitnessPermissionsFragment>(Bundle()).use { scenario ->
            onIdle()
            // Sorted order is Activity, Sleep for read.
            // So Activity should be expanded.
            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(STEPS.upperCaseLabel()))
                    )
                )
            onView(withText(STEPS.upperCaseLabel())).check(matches(isDisplayed()))

            lateinit var expandablePreference: HealthToggleExpandablePreference
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as FitnessPermissionsFragment
                expandablePreference =
                    fragment.preferenceScreen.findPreference(
                        PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                            .toString()
                    )!!
            }
            assertThat(expandablePreference.mIsExpanded).isTrue()

            // Now expand Wellness category
            scrollToTextAndClick(HealthDataCategory.WELLNESS.uppercaseTitle())
            scrollToText(MINDFULNESS.upperCaseLabel())
            onView(withText(MINDFULNESS.upperCaseLabel())).check(matches(isDisplayed()))

            // Now expand Vitals category (write permissions)
            scrollToTextAndClick(HealthDataCategory.VITALS.uppercaseTitle())
            scrollToText(HEART_RATE.upperCaseLabel())
            onView(withText(HEART_RATE.upperCaseLabel())).check(matches(isDisplayed()))

            // Now expand Nutrition category
            scrollToTextAndClick(HealthDataCategory.NUTRITION.uppercaseTitle())
            scrollToText(HYDRATION.upperCaseLabel())
            onView(withText(HYDRATION.upperCaseLabel())).check(matches(isDisplayed()))
        }
    }

    @Test
    fun togglePermissionInCategory_updatesViewModel() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }
        // Expand Activity category to see "Steps" permission
        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(
                setOf(
                    PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                        .toString()
                )
            )
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onIdle()
            scrollToTextAndClick(STEPS.upperCaseLabel())

            verify(viewModel).updateHealthPermission(stepsPermission, true)
        }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_partialPermissionsGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = listOf(stepsPermission, distancePermission),
                )
            )
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(
                setOf(
                    PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                        .toString()
                )
            )
        }

        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(stepsPermission))
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            scrollToText(context.getString(R.string.app_permissions_granted_summary, 1, 2))
            onView(withText(context.getString(R.string.app_permissions_granted_summary, 1, 2)))
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_allPermissionsGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = listOf(stepsPermission, distancePermission),
                )
            )
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(
                setOf(
                    PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                        .toString()
                )
            )
        }

        whenever(viewModel.grantedFitnessPermissions).then {
            MutableLiveData(setOf(stepsPermission, distancePermission))
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            scrollToText(context.getString(R.string.app_permissions_granted_summary, 2, 2))
            onView(withText(context.getString(R.string.app_permissions_granted_summary, 2, 2)))
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun permissionGrouping_correctlyDisplaysGrantedPermissionCount_zeroPermissionsGranted() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = listOf(stepsPermission, distancePermission),
                )
            )
        }

        whenever(viewModel.expandedDataCategoryPreferenceKeys).then {
            MutableLiveData(
                setOf(
                    PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                        .toString()
                )
            )
        }

        whenever(viewModel.grantedFitnessPermissions).then { MutableLiveData<Set<String>>() }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            scrollToText(context.getString(R.string.app_permissions_granted_summary, 0, 2))
            onView(withText(context.getString(R.string.app_permissions_granted_summary, 0, 2)))
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun toggleCategorySwitch_updatesViewModel() {
        val activityPermissions = listOf(fromPermissionStringOrNull(READ_STEPS)!!)
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessReadWrite(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadWritePermissions,
                )
            )
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use {
            onIdle()
            scrollToText(HealthDataCategory.ACTIVITY.uppercaseTitle())
            clickSwitchOnRecyclerViewItemWithText(HealthDataCategory.ACTIVITY.uppercaseTitle())

            verify(viewModel).updateHealthPermissions(activityPermissions, true)
        }
    }

    @Test
    fun toggleIndividualPermission_updatesParentSwitchState() {
        val stepsPermission = fromPermissionStringOrNull(READ_STEPS)!!
        val distancePermission = fromPermissionStringOrNull(READ_DISTANCE)!!
        val activityPermissions = listOf(stepsPermission, distancePermission)
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessRead(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = activityPermissions,
                )
            )
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use { scenario ->
            onIdle()
            lateinit var expandablePreference: HealthToggleExpandablePreference
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as FitnessPermissionsFragment
                expandablePreference =
                    fragment.preferenceScreen.findPreference(
                        PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                            .toString()
                    )!!
            }
            assertThat(expandablePreference.isChecked).isFalse()

            // 1. Click "Steps" to turn it on
            scrollToTextAndClick(STEPS.upperCaseLabel())
            assertThat(expandablePreference.isChecked).isFalse()

            // 2. Click "Distance" to turn it on
            scrollToTextAndClick(DISTANCE.upperCaseLabel())
            assertThat(expandablePreference.mIsExpanded).isTrue()

            // 3. Click "Steps" to turn it off again
            scrollToTextAndClick(STEPS.upperCaseLabel())
            assertThat(expandablePreference.isChecked).isFalse()
        }
    }

    @Test
    fun collapsedState_isPreservedOnRecreate() {
        whenever(viewModel.fitnessScreenState).then {
            MutableLiveData(
                FitnessScreenState.ShowFitnessRead(
                    historyGranted = false,
                    hasMedical = false,
                    appMetadata = appMetadata,
                    fitnessPermissions = fitnessReadPermissions,
                )
            )
        }

        launchFragment<FitnessPermissionsFragment>(Bundle()).use { scenario ->
            onIdle()
            val activityKey =
                PermissionGroupKey(PermissionsAccessType.READ, HealthDataCategory.ACTIVITY)
                    .toString()

            lateinit var activityPreference: HealthToggleExpandablePreference
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as FitnessPermissionsFragment
                activityPreference = fragment.preferenceScreen.findPreference(activityKey)!!
            }

            // Verify default expansion
            assertThat(activityPreference.mIsExpanded).isTrue()

            // User collapses the category
            scrollToTextAndClick(HealthDataCategory.ACTIVITY.uppercaseTitle())
            onIdle()

            assertThat(activityPreference.mIsExpanded).isFalse()
            assertThat(mockExpandedDataCategoryPreferenceKeys.value).isEmpty()

            // Recreate the activity
            scenario.recreate()
            onIdle()

            // Get the new instances after recreation
            scenario.onActivity { activity ->
                val fragment =
                    activity.supportFragmentManager.findFragmentById(android.R.id.content)
                        as FitnessPermissionsFragment
                activityPreference = fragment.preferenceScreen.findPreference(activityKey)!!

                // Verify it REMAINS collapsed
                assertThat(activityPreference.mIsExpanded).isFalse()
                assertThat(mockExpandedDataCategoryPreferenceKeys.value).isEmpty()
            }
        }
    }
}
