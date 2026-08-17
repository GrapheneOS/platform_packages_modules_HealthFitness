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

import android.content.Intent
import android.health.connect.HealthPermissions.READ_EXERCISE
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.permissions.additionalaccess.DisableExerciseRoutePermissionDialog
import com.android.healthconnect.controller.permissions.app.AppPermissionViewModel
import com.android.healthconnect.controller.permissions.data.HealthPermission.FitnessPermission.Companion.fromPermissionStringOrNull
import com.android.healthconnect.controller.shared.Constants
import com.android.healthconnect.controller.tests.utils.TEST_APP_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.launchDialog
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DisableExerciseRoutePermissionDialogTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val viewModel: AppPermissionViewModel = mock()

    private val bundle =
        Bundle().apply {
            putString(Intent.EXTRA_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)
            putString(Constants.EXTRA_APP_NAME, TEST_APP_NAME)
        }

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun onClick_Yes_callsDisableExercisePermission() {
        launchDialog<DisableExerciseRoutePermissionDialog>(bundle, TAG).use {
            onView(withText(R.string.exercise_permission_dialog_positive_button))
                .inRoot(isDialog())
                .perform(click())

            verify(viewModel).disableExerciseRoutePermission(eq(TEST_APP_PACKAGE_NAME))
            verify(viewModel).hideExerciseRoutePermissionDialog()
        }
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onClick_No_callsHideExerciseRoutePermissionDialog() {
        launchDialog<DisableExerciseRoutePermissionDialog>(bundle, TAG).use {
            onView(withText(R.string.exercise_permission_dialog_negative_button))
                .inRoot(isDialog())
                .perform(click())

            verify(viewModel)
                .updatePermission(
                    eq(TEST_APP_PACKAGE_NAME),
                    eq(fromPermissionStringOrNull(READ_EXERCISE)!!),
                    eq(true),
                )
            verify(viewModel).hideExerciseRoutePermissionDialog()
        }
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun onClick_No_callsHideExerciseRoutePermissionDialog_withReaderImprovements() = runTest {
        launchDialog<DisableExerciseRoutePermissionDialog>(bundle, TAG).use {
            onView(withText(R.string.exercise_permission_dialog_negative_button))
                .inRoot(isDialog())
                .perform(click())

            verify(viewModel)
                .updateFitnessPermissionsAsync(
                    eq(TEST_APP_PACKAGE_NAME),
                    eq(listOf(fromPermissionStringOrNull(READ_EXERCISE)!!)),
                    eq(true),
                )
            verify(viewModel).hideExerciseRoutePermissionDialog()
        }
    }

    @Test
    fun onDismiss_callsHideExerciseRoutePermissionDialog() {
        launchDialog<DisableExerciseRoutePermissionDialog>(bundle, TAG).use {
            onView(withText(R.string.exercise_permission_dialog_negative_button))
                .inRoot(isDialog())
                .perform(click())

            verify(viewModel).hideExerciseRoutePermissionDialog()
        }
    }

    companion object {
        private const val TAG = "DisableExerciseRoutePer"
    }
}
