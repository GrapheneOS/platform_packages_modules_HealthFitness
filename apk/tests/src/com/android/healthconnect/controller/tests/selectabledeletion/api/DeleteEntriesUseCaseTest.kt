/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.tests.selectabledeletion.api

import android.health.connect.DeleteUsingFiltersRequest
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.RecordIdFilter
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.StepsCadenceRecord
import android.health.connect.datatypes.StepsRecord
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.data.entries.api.LoadEntriesHelper
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.selectabledeletion.DeletionType.DeleteEntries
import com.android.healthconnect.controller.selectabledeletion.api.DeleteEntriesUseCase
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthfitness.beta.Flags.FLAG_ENTRIES_PAGINATION
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.MockitoAnnotations
import org.mockito.invocation.InvocationOnMock
import org.mockito.kotlin.any

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DeleteEntryUseCaseTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    private lateinit var useCase: DeleteEntriesUseCase
    var manager: HealthConnectManager = mock(HealthConnectManager::class.java)

    @Captor lateinit var listCaptor: ArgumentCaptor<List<RecordIdFilter>>
    @Captor lateinit var deleteRequestCaptor: ArgumentCaptor<DeleteUsingFiltersRequest>

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        useCase = DeleteEntriesUseCase(manager, Dispatchers.Main)
    }

    @Test
    @DisableFlags(FLAG_ENTRIES_PAGINATION)
    fun invoke_deleteAllEntries_flagDisabled_callsHealthManagerWithIds() = runTest {
        doAnswer(prepareAnswer())
            .`when`(manager)
            .deleteRecords(any<List<RecordIdFilter>>(), any(), any())

        useCase.invoke(
            DeleteEntries(
                mapOf("test_id1" to StepsRecord::class, "test_id2" to StepsCadenceRecord::class),
                4,
                period = DateNavigationPeriod.PERIOD_DAY,
                startTime = Instant.now(),
            )
        )

        verify(manager).deleteRecords(listCaptor.capture(), any(), any())
        assertThat(listCaptor.value[0].id).isEqualTo("test_id1")
        assertThat(listCaptor.value[0].recordType).isEqualTo(StepsRecord::class.java)
        assertThat(listCaptor.value[1].id).isEqualTo("test_id2")
        assertThat(listCaptor.value[1].recordType).isEqualTo(StepsCadenceRecord::class.java)
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun invoke_deleteSomeEntries_flagEnabled_callsHealthManagerWithIds() = runTest {
        doAnswer(prepareAnswer())
            .`when`(manager)
            .deleteRecords(any<List<RecordIdFilter>>(), any(), any())

        useCase.invoke(
            DeleteEntries(
                mapOf("test_id1" to StepsRecord::class, "test_id2" to StepsCadenceRecord::class),
                4,
                period = DateNavigationPeriod.PERIOD_DAY,
                startTime = Instant.now(),
            )
        )

        verify(manager).deleteRecords(listCaptor.capture(), any(), any())
        assertThat(listCaptor.value[0].id).isEqualTo("test_id1")
        assertThat(listCaptor.value[0].recordType).isEqualTo(StepsRecord::class.java)
        assertThat(listCaptor.value[1].id).isEqualTo("test_id2")
        assertThat(listCaptor.value[1].recordType).isEqualTo(StepsCadenceRecord::class.java)
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun invoke_deleteAllEntries_callsHealthManagerWithDeleteFiltersRequest() = runTest {
        doAnswer(prepareAnswer())
            .`when`(manager)
            .deleteRecords(any<DeleteUsingFiltersRequest>(), any(), any())

        val startTime = Instant.parse("2026-06-15T00:00:00Z")
        useCase.invoke(
            DeleteEntries(
                mapOf("test_id1" to StepsRecord::class, "test_id2" to StepsCadenceRecord::class),
                2,
                period = DateNavigationPeriod.PERIOD_DAY,
                startTime = startTime,
                packageName = "test.package",
            )
        )

        verify(manager).deleteRecords(deleteRequestCaptor.capture(), any(), any())

        val request = deleteRequestCaptor.value
        assertThat(request.recordTypes)
            .containsExactly(StepsRecord::class.java, StepsCadenceRecord::class.java)

        val expectedFilter =
            LoadEntriesHelper.getTimeFilter(startTime, DateNavigationPeriod.PERIOD_DAY, true)

        val timeRangeFilter = request.timeRangeFilter as TimeInstantRangeFilter
        assertThat(timeRangeFilter).isEqualTo(expectedFilter)

        assertThat(request.dataOrigins)
            .containsExactly(DataOrigin.Builder().setPackageName("test.package").build())
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun invoke_deleteAllEntries_nullPackageName_callsHealthManagerWithoutDataOrigin() = runTest {
        doAnswer(prepareAnswer())
            .`when`(manager)
            .deleteRecords(any<DeleteUsingFiltersRequest>(), any(), any())

        val startTime = Instant.parse("2026-06-15T00:00:00Z")
        useCase.invoke(
            DeleteEntries(
                mapOf("test_id1" to StepsRecord::class),
                1,
                period = DateNavigationPeriod.PERIOD_DAY,
                startTime = startTime,
                packageName = null,
            )
        )

        verify(manager).deleteRecords(deleteRequestCaptor.capture(), any(), any())

        val request = deleteRequestCaptor.value
        assertThat(request.recordTypes).containsExactly(StepsRecord::class.java)
        assertThat(request.dataOrigins).isEmpty()
    }

    @Test
    fun invoke_deleteSomeEntries_onFailure_returnsFailed() = runTest {
        val exception =
            HealthConnectException(HealthConnectException.ERROR_INTERNAL, "Internal Error")
        doAnswer(prepareAnswerWithException(exception))
            .`when`(manager)
            .deleteRecords(any<List<RecordIdFilter>>(), any(), any())

        val result =
            useCase.invoke(
                DeleteEntries(
                    mapOf("test_id1" to StepsRecord::class),
                    4,
                    period = DateNavigationPeriod.PERIOD_DAY,
                    startTime = Instant.now(),
                )
            )

        assertThat(result is UseCaseResults.Failed).isTrue()
        assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
    }

    @Test
    @EnableFlags(FLAG_ENTRIES_PAGINATION)
    fun invoke_deleteAllEntries_onFailure_returnsFailed() = runTest {
        val exception =
            HealthConnectException(HealthConnectException.ERROR_INTERNAL, "Internal Error")
        doAnswer(prepareAnswerWithException(exception))
            .`when`(manager)
            .deleteRecords(any<DeleteUsingFiltersRequest>(), any(), any())

        val result =
            useCase.invoke(
                DeleteEntries(
                    mapOf("test_id1" to StepsRecord::class),
                    1,
                    period = DateNavigationPeriod.PERIOD_DAY,
                    startTime = Instant.now(),
                )
            )

        assertThat(result is UseCaseResults.Failed).isTrue()
        assertThat((result as UseCaseResults.Failed).exception).isEqualTo(exception)
    }

    private fun prepareAnswer(): (InvocationOnMock) -> Nothing? {
        return { invocation: InvocationOnMock ->
            val receiver = invocation.arguments[2] as android.os.OutcomeReceiver<*, *>
            (receiver as android.os.OutcomeReceiver<Void?, Throwable>).onResult(null)
            null
        }
    }

    private fun prepareAnswerWithException(exception: Exception): (InvocationOnMock) -> Nothing? {
        return { invocation: InvocationOnMock ->
            val receiver = invocation.arguments[2] as android.os.OutcomeReceiver<*, *>
            (receiver as android.os.OutcomeReceiver<Void?, Throwable>).onError(exception)
            null
        }
    }
}
