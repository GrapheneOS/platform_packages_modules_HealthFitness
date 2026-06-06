/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.healthconnect.controller.tests.permissions.api

import android.health.connect.HealthApp
import android.health.connect.HealthPermissions
import android.platform.test.annotations.EnableFlags
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.api.GetHealthAppsUseCase
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@HiltAndroidTest
@EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
@RunWith(AndroidJUnit4::class)
class GetHealthAppsUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    private lateinit var useCase: GetHealthAppsUseCase
    private val healthPermissionManager: HealthPermissionManager = mock()

    @Before
    fun setup() {
        useCase = GetHealthAppsUseCase(healthPermissionManager, Dispatchers.Main)
    }

    @Test
    fun invoke_success_callsGetHealthApps() = runTest {
        val healthApp =
            HealthApp(
                "test.package",
                false,
                true,
                HealthApp.HealthPermissionStatus(
                    HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED,
                    HealthPermissions.PERMISSION_STATUS_NONE,
                    HealthPermissions.PERMISSION_STATUS_NONE,
                    HealthPermissions.PERMISSION_STATUS_NONE,
                ),
            )
        val healthApps = listOf(healthApp)
        whenever(healthPermissionManager.getHealthApps()).thenReturn(healthApps)

        val result = useCase.invoke(Unit)

        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data).isEqualTo(healthApps)
        verify(healthPermissionManager).getHealthApps()
    }

    @Test
    fun invoke_onFailure_returnsFailed() = runTest {
        val exception = RuntimeException("Error")
        whenever(healthPermissionManager.getHealthApps()).thenThrow(exception)

        val result = useCase.invoke(Unit)

        assertThat(result is UseCaseResults.Failed).isTrue()
        assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
    }
}
