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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.permissions.api.HealthPermissionManager
import com.android.healthconnect.controller.permissions.api.IsBodySensorSplitPermissionAppUseCase
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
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
@RunWith(AndroidJUnit4::class)
class IsBodySensorSplitPermissionAppUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    private lateinit var useCase: IsBodySensorSplitPermissionAppUseCase
    private val healthPermissionManager: HealthPermissionManager = mock()

    @Before
    fun setup() {
        useCase = IsBodySensorSplitPermissionAppUseCase(healthPermissionManager, Dispatchers.Main)
    }

    @Test
    fun invoke_success_callsIsBodySensorSplitPermissionApp() = runTest {
        val packageName = "test.package"
        whenever(healthPermissionManager.isBodySensorSplitPermissionApp(packageName))
            .thenReturn(true)

        val result = useCase.invoke(packageName)

        assertThat(result is UseCaseResults.Success).isTrue()
        assertThat((result as UseCaseResults.Success).data).isTrue()
        verify(healthPermissionManager).isBodySensorSplitPermissionApp(packageName)
    }

    @Test
    fun invoke_onFailure_returnsFailed() = runTest {
        val packageName = "test.package"
        val exception = RuntimeException("Error")
        whenever(healthPermissionManager.isBodySensorSplitPermissionApp(packageName))
            .thenThrow(exception)

        val result = useCase.invoke(packageName)

        assertThat(result is UseCaseResults.Failed).isTrue()
        assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
    }
}
