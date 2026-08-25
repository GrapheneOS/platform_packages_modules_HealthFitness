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
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_CONDITIONS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_LABORATORY_RESULTS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_MEDICATIONS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_PERSONAL_DETAILS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_PRACTITIONER_DETAILS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_PREGNANCY
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_PROCEDURES
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_SOCIAL_HISTORY
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_VACCINES
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_VISITS
import android.health.connect.HealthPermissions.READ_MEDICAL_DATA_VITAL_SIGNS
import android.health.connect.HealthPermissions.WRITE_MEDICAL_DATA
import android.os.Bundle
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission
import com.android.healthconnect.controller.permissions.data.HealthPermission.MedicalPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.permissions.request.MedicalPermissionsFragment
import com.android.healthconnect.controller.permissions.request.MedicalScreenState
import com.android.healthconnect.controller.permissions.request.PermissionsFragment
import com.android.healthconnect.controller.permissions.request.RequestPermissionViewModel
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.preference.HealthMainSwitchPreference
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.any
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthconnect.controller.tests.utils.setLocale
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.logging.PermissionsElement
import com.android.healthconnect.controller.utils.logging.UIAction
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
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
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MedicalPermissionsFragmentTest {
    @get:Rule val hiltRule = HiltAndroidRule(this)

    @BindValue
    val viewModel: RequestPermissionViewModel = mock(RequestPermissionViewModel::class.java)
    @BindValue val healthConnectLogger: HealthConnectLogger = mock(HealthConnectLogger::class.java)

    private lateinit var context: Context
    private lateinit var appMetadata: AppMetadata
    private lateinit var allMedicalReadPermissions: List<MedicalPermission>
    private lateinit var allMedicalWritePermissions: List<MedicalPermission>
    private lateinit var allMedicalPermissions: List<MedicalPermission>

    @Before
    fun setup() {
        hiltRule.inject()
        context = getInstrumentation().context
        context.setLocale(Locale.US)
        appMetadata =
            AppMetadata(
                TEST_APP_PACKAGE_NAME,
                TEST_APP_NAME,
                context.getDrawable(R.drawable.health_connect_logo)!!,
            )
        allMedicalReadPermissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_CONDITIONS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_LABORATORY_RESULTS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_MEDICATIONS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_PERSONAL_DETAILS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_PRACTITIONER_DETAILS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_PREGNANCY)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_PROCEDURES)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_SOCIAL_HISTORY)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VISITS)!!,
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VITAL_SIGNS)!!,
            )
        allMedicalWritePermissions = listOf(fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!)
        allMedicalPermissions = allMedicalReadPermissions + allMedicalWritePermissions
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(MedicalScreenState.NoMedicalData)
        }
        whenever(viewModel.allMedicalPermissionsGranted).then { MutableLiveData(false) }
        whenever(viewModel.grantedMedicalPermissions).then {
            MutableLiveData(emptySet<MedicalPermission>())
        }
    }

    @After
    fun teardown() {
        reset(healthConnectLogger)
    }

    @Test
    fun medicalReadAndWrite_displaysMedicalCategories() {
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalReadWrite(
                    appMetadata = appMetadata,
                    medicalPermissions = allMedicalPermissions,
                )
            )
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            val aboutMedicalRecords =
                context.getString(R.string.medical_request_about_health_records)
            val privacyPolicy = context.getString(R.string.request_permissions_privacy_policy)

            onView(withText(context.getString(R.string.medical_request_header, TEST_APP_NAME)))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_medical_permissions_data_access_type_read_write))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.medical_request_header_access_info_read_write,
                            aboutMedicalRecords,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            privacyPolicy,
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
        }
    }

    @Test
    fun medicalReadAndWrite_phrUiTelemetryFlagEnabled_phrTelemetry() {
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalReadWrite(
                    appMetadata = appMetadata,
                    medicalPermissions = allMedicalPermissions,
                )
            )
        }
        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            verify(healthConnectLogger, atLeast(1))
                .setPageId(PageName.REQUEST_MEDICAL_PERMISSIONS_PAGE)
            verify(healthConnectLogger).logPageImpression()
            verify(healthConnectLogger, times(13))
                .logImpression(PermissionsElement.PERMISSION_SWITCH)
            verify(healthConnectLogger).logImpression(PermissionsElement.ALLOW_ALL_SWITCH)
        }
    }

    @Test
    fun medicalRead_displaysOnlyReadPermissions() {
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = allMedicalReadPermissions,
                )
            )
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            val aboutMedicalRecords =
                context.getString(R.string.medical_request_about_health_records)
            val privacyPolicy = context.getString(R.string.request_permissions_privacy_policy)

            onView(withText(context.getString(R.string.medical_request_header, TEST_APP_NAME)))
                .check(matches(isDisplayed()))
            onView(withText(R.string.request_medical_permissions_data_access_type_read))
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.medical_request_header_access_info_read,
                            aboutMedicalRecords,
                        )
                    )
                )
                .check(matches(isDisplayed()))
            onView(
                    withText(
                        context.getString(
                            R.string.request_permissions_rationale,
                            TEST_APP_NAME,
                            privacyPolicy,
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
                .perform(RecyclerViewActions.scrollToLastPosition<RecyclerView.ViewHolder>())
            Espresso.onIdle()
            onView(withText(context.getString(R.string.write_permission_category, TEST_APP_NAME)))
                .check(doesNotExist())
            onView(withText(R.string.all_medical_data_uppercase_label)).check(doesNotExist())
        }
    }

    @Test
    fun whenPermissionSwitchIsOn_forReadWrite_correctContentDescriptionIsDisplayed() {
        val writePermission = MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA)
        val readPermission = MedicalPermission(MedicalPermissionType.VACCINES)
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = listOf(writePermission, readPermission),
                )
            )
        }
        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            val allMedicalRecords = context.getString(R.string.all_medical_data_uppercase_label)
            val vaccines = context.getString(R.string.vaccines_uppercase_label)
            val writeAccess = context.getString(R.string.write_access)
            val readAccess = context.getString(R.string.read_access)
            val on = context.getString(R.string.on)

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.all_medical_data_uppercase_label))
                    )
                )
            Espresso.onIdle()
            onView(withText(R.string.all_medical_data_uppercase_label)).perform(click())
            Espresso.onIdle()
            onView(
                    withContentDescription(
                        context.getString(
                            R.string.health_switch_content_description,
                            allMedicalRecords,
                            writeAccess,
                            on,
                        )
                    )
                )
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.vaccines_uppercase_label))
                    )
                )
            Espresso.onIdle()
            onView(withText(R.string.vaccines_uppercase_label)).perform(click())
            Espresso.onIdle()
            onView(
                    withContentDescription(
                        context.getString(
                            R.string.health_switch_content_description,
                            vaccines,
                            readAccess,
                            on,
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun whenPermissionSwitchIsOff_forReadWrite_correctContentDescriptionIsDisplayed() {
        val writePermission = MedicalPermission(MedicalPermissionType.ALL_MEDICAL_DATA)
        val readPermission = MedicalPermission(MedicalPermissionType.VACCINES)
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = listOf(writePermission, readPermission),
                )
            )
        }
        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            val allMedicalRecords = context.getString(R.string.all_medical_data_uppercase_label)
            val vaccines = context.getString(R.string.vaccines_uppercase_label)
            val writeAccess = context.getString(R.string.write_access)
            val readAccess = context.getString(R.string.read_access)
            val off = context.getString(R.string.off)

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.all_medical_data_uppercase_label))
                    )
                )
            Espresso.onIdle()
            onView(
                    withContentDescription(
                        context.getString(
                            R.string.health_switch_content_description,
                            allMedicalRecords,
                            writeAccess,
                            off,
                        )
                    )
                )
                .check(matches(isDisplayed()))

            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.vaccines_uppercase_label))
                    )
                )
            Espresso.onIdle()
            onView(
                    withContentDescription(
                        context.getString(
                            R.string.health_switch_content_description,
                            vaccines,
                            readAccess,
                            off,
                        )
                    )
                )
                .check(matches(isDisplayed()))
        }
    }

    @Test
    fun togglesPermissions_callsUpdatePermissions() {
        val permissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!,
            )
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = permissions,
                )
            )
        }
        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            onView(withId(androidx.preference.R.id.recycler_view))
                .perform(
                    RecyclerViewActions.scrollTo<RecyclerView.ViewHolder>(
                        hasDescendant(withText(R.string.vaccines_uppercase_label))
                    )
                )
            Espresso.onIdle()
            onView(withText(R.string.vaccines_uppercase_label)).perform(click())

            verify(viewModel).updateHealthPermission(any(MedicalPermission::class.java), eq(true))
            verify(healthConnectLogger)
                .logInteraction(PermissionsElement.PERMISSION_SWITCH, UIAction.ACTION_TOGGLE_ON)
        }
    }

    @Test
    fun allowAllToggleOn_updatesAllPermissions() {
        val permissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!,
            )
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = permissions,
                )
            )
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use { activityScenario ->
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
            onView(withText(allowAllPreference?.title?.toString()))
                .perform(scrollTo())
                .perform(click())

            verify(viewModel).updateMedicalPermissions(eq(true))
            verify(healthConnectLogger)
                .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_ON)
        }
    }

    @Test
    fun allowAllToggleOff_updatesAllPermissions() {
        val permissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!,
            )
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = permissions,
                )
            )
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use { activityScenario ->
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
            onView(withText(allowAllPreference?.title?.toString()))
                .perform(scrollTo())
                .perform(click())

            assertThat(viewModel.grantedMedicalPermissions.value).isEmpty()
            verify(healthConnectLogger)
                .logInteraction(PermissionsElement.ALLOW_ALL_SWITCH, UIAction.ACTION_TOGGLE_OFF)
        }
    }

    @Test
    fun allowButton_noMedicalPermissionsSelected_isDisabled() {
        val permissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!,
            )
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = permissions,
                )
            )
        }
        whenever(viewModel.grantedMedicalPermissions).then {
            MutableLiveData(emptySet<MedicalPermission>())
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_allow))
                .check(matches(ViewMatchers.isNotEnabled()))
        }
    }

    @Test
    fun allowButton_medicalPermissionsSelected_isEnabled() {
        val permissions =
            listOf(
                fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!,
                fromPermissionStringOrNull(WRITE_MEDICAL_DATA)!!,
            )
        whenever(viewModel.medicalScreenState).then {
            MutableLiveData(
                MedicalScreenState.ShowMedicalRead(
                    appMetadata = appMetadata,
                    medicalPermissions = permissions,
                )
            )
        }
        whenever(viewModel.grantedMedicalPermissions).then {
            MutableLiveData(setOf(fromPermissionStringOrNull(READ_MEDICAL_DATA_VACCINES)!!))
        }

        launchFragment<MedicalPermissionsFragment>(Bundle()).use {
            onView(withText(R.string.request_permissions_allow))
                .check(matches(ViewMatchers.isEnabled()))
        }
    }
}
