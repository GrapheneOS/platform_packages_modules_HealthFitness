/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 *
 */

package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.content.Intent.EXTRA_PACKAGE_NAME
import android.content.pm.PackageManager.FLAG_PERMISSION_USER_SET
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.app.FitnessAppFragment
import com.android.healthconnect.controller.permissions.data.HealthPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.service.HealthManagerModule
import com.android.healthconnect.controller.service.HealthPermissionManagerModule
import com.android.healthconnect.controller.shared.Constants.EXTRA_APP_NAME
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.clickOnRecyclerViewItemWithText
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.launchFragment
import com.android.healthfitness.flags.Flags
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@UninstallModules(HealthPermissionManagerModule::class, HealthManagerModule::class)
@RunWith(AndroidJUnit4::class)
class MockedFitnessAppFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val manager: HealthConnectManager = mock()
    @BindValue val healthPermissionManager: HealthPermissionManager = mock()
    @BindValue val healthPermissionReader: HealthPermissionReader = mock()
    @BindValue lateinit var appInfoReader: AppInfoReader

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() = runTest {
        Dispatchers.setMain(testDispatcher)
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()

        whenever(healthPermissionReader.getValidHealthPermissions(TEST_APP_PACKAGE_NAME))
            .thenReturn(
                listOf(
                    fromPermissionStringOrNull(HealthPermissions.READ_EXERCISE)!!,
                    fromPermissionStringOrNull(HealthPermissions.READ_HEART_RATE)!!,
                    fromPermissionStringOrNull(HealthPermissions.READ_EXERCISE_ROUTES)!!,
                    fromPermissionStringOrNull(HealthPermissions.WRITE_STEPS)!!,
                    fromPermissionStringOrNull(HealthPermissions.READ_HEALTH_DATA_HISTORY)!!,
                )
            )
    }

    @After
    fun tearDown() {
        Mockito.reset(healthPermissionManager)
        Mockito.reset(healthPermissionReader)
        Dispatchers.resetMain()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAlwaysAllow_revokeExercise_notLastReadPermission_showsDialog_readerFlagOff() {
        whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
            .thenReturn(
                listOf(
                    HealthPermissions.READ_EXERCISE,
                    HealthPermissions.READ_HEART_RATE,
                    HealthPermissions.READ_EXERCISE_ROUTES,
                )
            )

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText("Activity")
                onView(withText("Exercise")).perform(scrollTo()).perform(click())

                // check for dialog
                onView(withText("Disable both data types?"))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            "$TEST_APP_NAME requires exercise access in order for exercise routes to be enabled"
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Yes")).inRoot(isDialog()).perform(click())

                verify(healthPermissionManager)
                    .revokeHealthPermission(TEST_APP_PACKAGE_NAME, HealthPermissions.READ_EXERCISE)
                verify(healthPermissionManager)
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                    )
                verify(healthPermissionManager, never())
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAlwaysAllow_revokeExercise_notLastReadPermission_showsDialog_readerFlagOn() =
        runTest {
            whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
                .thenReturn(
                    listOf(
                        HealthPermissions.READ_EXERCISE,
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                    )
                )

            whenever(healthPermissionManager.revokeHealthPermissions(any(), any())).thenAnswer {
                invocation ->
                invocation.arguments[1]
            }

            launchFragment<FitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    clickOnRecyclerViewItemWithText("Activity")
                    onView(withText("Exercise")).perform(scrollTo()).perform(click())

                    onView(withText("Yes")).inRoot(isDialog()).perform(click())

                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_EXERCISE),
                        )
                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_EXERCISE_ROUTES),
                        )
                    verify(healthPermissionManager, never())
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_HEALTH_DATA_HISTORY),
                        )
                }
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAlwaysAllow_revokeExercise_lastReadPermission_showsDialog_readerFlagOff() {
        var revokeCalled = false
        whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
            .thenAnswer {
                if (revokeCalled) {
                    listOf(
                        HealthPermissions.READ_EXERCISE,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
                } else {
                    listOf(
                        HealthPermissions.READ_EXERCISE,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
                }
            }

        // After revoking ER, do not return it in granted permissions anymore as this will trigger
        // calling the revoke API again
        whenever(
                healthPermissionManager.revokeHealthPermission(
                    TEST_APP_PACKAGE_NAME,
                    HealthPermissions.READ_EXERCISE_ROUTES,
                )
            )
            .then {
                revokeCalled = true
                null
            }

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText("Activity")
                onView(withText("Exercise")).perform(scrollTo()).perform(click())

                // check for dialog
                onView(withText("Disable both data types?"))
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(
                        withText(
                            "$TEST_APP_NAME requires exercise access in order for exercise routes to be enabled"
                        )
                    )
                    .inRoot(isDialog())
                    .check(matches(isDisplayed()))
                onView(withText("Yes")).inRoot(isDialog()).perform(click())

                verify(healthPermissionManager)
                    .revokeHealthPermission(TEST_APP_PACKAGE_NAME, HealthPermissions.READ_EXERCISE)
                verify(healthPermissionManager)
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                    )
                verify(healthPermissionManager)
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAlwaysAllow_revokeExercise_lastReadPermission_showsDialog_readerFlagOn() =
        runTest {
            whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
                .thenReturn(
                    listOf(
                        HealthPermissions.READ_EXERCISE,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
                )

            whenever(healthPermissionManager.revokeHealthPermissions(any(), any())).thenAnswer {
                invocation ->
                invocation.arguments[1]
            }

            launchFragment<FitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    clickOnRecyclerViewItemWithText("Activity")
                    onView(withText("Exercise")).perform(scrollTo()).perform(click())

                    onView(withText("Yes")).inRoot(isDialog()).perform(click())

                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_EXERCISE),
                        )
                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(
                                HealthPermissions.READ_EXERCISE_ROUTES,
                                HealthPermissions.READ_HEALTH_DATA_HISTORY,
                            ),
                        )
                }
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAskEveryTime_revokeExercise_lastReadPermission_doesNotShowDialog_flagOff() {
        whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
            .thenReturn(
                listOf(HealthPermissions.READ_EXERCISE, HealthPermissions.READ_HEALTH_DATA_HISTORY)
            )

        whenever(
                healthPermissionManager.getHealthPermissionsFlags(
                    TEST_APP_PACKAGE_NAME,
                    listOf(HealthPermissions.READ_EXERCISE_ROUTES, HealthPermissions.READ_EXERCISE),
                )
            )
            .thenReturn(
                mapOf(
                    HealthPermissions.READ_EXERCISE_ROUTES to FLAG_PERMISSION_USER_SET,
                    HealthPermissions.READ_EXERCISE to FLAG_PERMISSION_USER_SET,
                )
            )

        launchFragment<FitnessAppFragment>(
                Bundle().apply {
                    putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                    putString(EXTRA_APP_NAME, TEST_APP_NAME)
                }
            )
            .use {
                clickOnRecyclerViewItemWithText("Activity")
                onView(withText("Exercise")).perform(scrollTo()).perform(click())

                // check for dialog
                onView(withText("Disable both data types?")).check(doesNotExist())

                verify(healthPermissionManager)
                    .revokeHealthPermission(TEST_APP_PACKAGE_NAME, HealthPermissions.READ_EXERCISE)
                verify(healthPermissionManager, never())
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_EXERCISE_ROUTES,
                    )
                verify(healthPermissionManager)
                    .revokeHealthPermission(
                        TEST_APP_PACKAGE_NAME,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun exerciseRoutesAskEveryTime_revokeExercise_lastReadPermission_doesNotShowDialog_flagOn() =
        runTest {
            whenever(healthPermissionManager.getGrantedHealthPermissions(TEST_APP_PACKAGE_NAME))
                .thenReturn(
                    listOf(
                        HealthPermissions.READ_EXERCISE,
                        HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    )
                )

            whenever(healthPermissionManager.revokeHealthPermissions(any(), any())).thenAnswer {
                invocation ->
                invocation.arguments[1]
            }

            whenever(
                    healthPermissionManager.getHealthPermissionsFlags(
                        TEST_APP_PACKAGE_NAME,
                        listOf(
                            HealthPermissions.READ_EXERCISE_ROUTES,
                            HealthPermissions.READ_EXERCISE,
                        ),
                    )
                )
                .thenReturn(
                    mapOf(
                        HealthPermissions.READ_EXERCISE_ROUTES to FLAG_PERMISSION_USER_SET,
                        HealthPermissions.READ_EXERCISE to FLAG_PERMISSION_USER_SET,
                    )
                )

            launchFragment<FitnessAppFragment>(
                    Bundle().apply {
                        putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
                        putString(EXTRA_APP_NAME, TEST_APP_NAME)
                    }
                )
                .use {
                    clickOnRecyclerViewItemWithText("Activity")
                    onView(withText("Exercise")).perform(scrollTo()).perform(click())

                    // check for dialog
                    onView(withText("Disable both data types?")).check(doesNotExist())

                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_EXERCISE),
                        )
                    verify(healthPermissionManager, never())
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_EXERCISE_ROUTES),
                        )
                    verify(healthPermissionManager)
                        .revokeHealthPermissions(
                            TEST_APP_PACKAGE_NAME,
                            listOf(HealthPermissions.READ_HEALTH_DATA_HISTORY),
                        )
                }
        }
}
