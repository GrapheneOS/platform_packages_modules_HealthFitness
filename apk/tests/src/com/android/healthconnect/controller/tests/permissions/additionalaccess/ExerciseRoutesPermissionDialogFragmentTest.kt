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

package com.android.healthconnect.controller.tests.permissions.additionalaccess

import android.content.Intent.EXTRA_PACKAGE_NAME
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel
import com.android.healthconnect.controller.permissions.additionalaccess.AdditionalAccessViewModel.State
import com.android.healthconnect.controller.permissions.additionalaccess.ExerciseRoutesPermissionDialogFragment
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.ALWAYS_ALLOW
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.ASK_EVERY_TIME
import com.android.healthconnect.controller.permissions.additionalaccess.api.PermissionUiState.NEVER_ALLOW
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.tests.TestActivity
import com.android.healthconnect.controller.tests.utils.InstantTaskExecutorRule
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.launchDialog
import com.android.healthfitness.flags.Flags
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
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
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ExerciseRoutesPermissionDialogFragmentTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var activity: ActivityScenario<TestActivity>

    @BindValue val permissionsViewModel = mock(AppPermissionViewModel::class.java)
    @BindValue val additionalAccessViewModel = mock(AdditionalAccessViewModel::class.java)

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val appInfo =
        AppMetadata(
            TEST_APP_PACKAGE_NAME,
            TEST_APP_NAME,
            context.getDrawable(R.drawable.health_connect_logo),
        )

    @Before
    fun setup() {
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        whenever(permissionsViewModel.appInfo).then { MutableLiveData(appInfo) }
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = NEVER_ALLOW))
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun showDialog_permissionStateGranted_preselectCorrectView() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = ALWAYS_ALLOW))
        }

        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_always_allow))
                    .inRoot(isDialog())
                    .check(matches(isChecked()))
            }
    }

    @Test
    fun showDialog_permissionStateDeclared_preselectCorrectView() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = ASK_EVERY_TIME))
        }

        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_ask)).inRoot(isDialog()).check(matches(isChecked()))
            }
    }

    @Test
    fun showDialog_permissionStateRevoked_preselectCorrectView() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = NEVER_ALLOW))
        }

        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_revoke))
                    .inRoot(isDialog())
                    .check(matches(isChecked()))
            }
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withAllowAll_flagOff_callsUpdateExerciseRouteState() {
        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_always_allow)).inRoot(isDialog()).perform(click())

                verify(additionalAccessViewModel)
                    .updateExerciseRouteState(eq(TEST_APP_PACKAGE_NAME), eq(ALWAYS_ALLOW))
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withAllowAll_flagOn_callsUpdateExerciseRouteStateAndRefreshUi() = runTest {
        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_always_allow)).inRoot(isDialog()).perform(click())

                verify(additionalAccessViewModel)
                    .updateExerciseRouteStateAndRefreshUi(
                        eq(TEST_APP_PACKAGE_NAME),
                        eq(ALWAYS_ALLOW),
                    )
            }
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withAskEveryTime_flagOff_callsUpdateExerciseRouteState() {
        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_ask)).inRoot(isDialog()).perform(click())

                verify(additionalAccessViewModel)
                    .updateExerciseRouteState(eq(TEST_APP_PACKAGE_NAME), eq(ASK_EVERY_TIME))
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withAskEveryTime_flagOn_callsUpdateExerciseRouteStateAndRefreshUi() =
        runTest {
            launchDialog<ExerciseRoutesPermissionDialogFragment>(
                    Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
                )
                .use {
                    onView(withId(R.id.radio_button_ask)).inRoot(isDialog()).perform(click())

                    verify(additionalAccessViewModel)
                        .updateExerciseRouteStateAndRefreshUi(
                            eq(TEST_APP_PACKAGE_NAME),
                            eq(ASK_EVERY_TIME),
                        )
                }
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withRevoke_flagOff_callsUpdateExerciseRouteState() {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = ALWAYS_ALLOW))
        }
        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_revoke)).inRoot(isDialog()).perform(click())

                verify(additionalAccessViewModel)
                    .updateExerciseRouteState(eq(TEST_APP_PACKAGE_NAME), eq(NEVER_ALLOW))
            }
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onOptionSelected_withRevoke_flagOn_callsUpdateExerciseRouteStateAndRefreshUi() = runTest {
        whenever(additionalAccessViewModel.additionalAccessState).then {
            MutableLiveData(State(exerciseRoutePermissionUIState = ALWAYS_ALLOW))
        }
        launchDialog<ExerciseRoutesPermissionDialogFragment>(
                Bundle().apply { putString(EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME) }
            )
            .use {
                onView(withId(R.id.radio_button_revoke)).inRoot(isDialog()).perform(click())

                verify(additionalAccessViewModel)
                    .updateExerciseRouteStateAndRefreshUi(
                        eq(TEST_APP_PACKAGE_NAME),
                        eq(NEVER_ALLOW),
                    )
            }
    }
}
