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
 *
 *
 */

package com.android.healthconnect.controller.data.entries.api

import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectManager
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.MindfulnessSessionRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.TotalCaloriesBurnedRecord
import android.health.connect.datatypes.units.Energy
import android.health.connect.datatypes.units.Length
import androidx.core.os.asOutcomeReceiver
import com.android.healthconnect.controller.data.entries.FormattedEntry.FormattedAggregation
import com.android.healthconnect.controller.data.entries.datenavigation.DateNavigationPeriod
import com.android.healthconnect.controller.data.formatters.DistanceFormatter
import com.android.healthconnect.controller.data.formatters.MindfulnessSessionFormatter
import com.android.healthconnect.controller.data.formatters.SleepSessionFormatter
import com.android.healthconnect.controller.data.formatters.StepsFormatter
import com.android.healthconnect.controller.data.formatters.TotalCaloriesBurnedFormatter
import com.android.healthconnect.controller.devices.api.IGetCurrentDeviceIdUseCase
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.DISTANCE
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.MINDFULNESS
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.SLEEP
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.STEPS
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType.TOTAL_CALORIES_BURNED
import com.android.healthconnect.controller.shared.Constants.DEVICE_DATA_PROVIDER_PACKAGE
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.usecase.BaseUseCase
import com.android.healthconnect.controller.shared.usecase.IoDispatcher
import com.android.healthconnect.controller.shared.usecase.UseCaseContract
import com.android.healthfitness.flags.Flags.deviceDataProvidersApi
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/** Use case to load aggregation data on the Entries screens. */
@Singleton
class LoadDataAggregationsUseCase
@Inject
constructor(
    private val stepsFormatter: StepsFormatter,
    private val totalCaloriesBurnedFormatter: TotalCaloriesBurnedFormatter,
    private val distanceFormatter: DistanceFormatter,
    private val sleepSessionFormatter: SleepSessionFormatter,
    private val mindfulnessSessionFormatter: MindfulnessSessionFormatter,
    private val healthConnectManager: HealthConnectManager?,
    private val appInfoReader: AppInfoReader,
    private val getCurrentDeviceIdUseCase: IGetCurrentDeviceIdUseCase,
    @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
) :
    BaseUseCase<LoadAggregationInput, FormattedAggregation>(dispatcher),
    ILoadDataAggregationsUseCase {

    override suspend fun execute(input: LoadAggregationInput): FormattedAggregation {
        checkNotNull(healthConnectManager) { "Health Connect is not available on this device" }
        val timeFilterRange =
            when (input) {
                is LoadAggregationInput.PeriodAggregation -> {
                    LoadEntriesHelper.getTimeFilter(
                        input.displayedStartTime,
                        input.period,
                        endTimeExclusive = false,
                    )
                }
                is LoadAggregationInput.CustomAggregation -> {
                    LoadEntriesHelper.getTimeFilter(input.startTime, input.endTime)
                }
            }
        val showDataOrigin = input.showDataOrigin
        val results =
            when (input.permissionType) {
                STEPS -> {
                    readAggregations<Long>(
                        timeFilterRange,
                        StepsRecord.STEPS_COUNT_TOTAL,
                        input.packageName,
                        showDataOrigin,
                        input.permissionType,
                    )
                }
                DISTANCE -> {
                    readAggregations<Length>(
                        timeFilterRange,
                        DistanceRecord.DISTANCE_TOTAL,
                        input.packageName,
                        showDataOrigin,
                        input.permissionType,
                    )
                }
                TOTAL_CALORIES_BURNED -> {
                    readAggregations<Energy>(
                        timeFilterRange,
                        TotalCaloriesBurnedRecord.ENERGY_TOTAL,
                        input.packageName,
                        showDataOrigin,
                        input.permissionType,
                    )
                }
                SLEEP -> {
                    readAggregations<Long>(
                        timeFilterRange,
                        SleepSessionRecord.SLEEP_DURATION_TOTAL,
                        input.packageName,
                        showDataOrigin,
                        input.permissionType,
                    )
                }
                MINDFULNESS -> {
                    readAggregations<Long>(
                        timeFilterRange,
                        MindfulnessSessionRecord.MINDFULNESS_DURATION_TOTAL,
                        input.packageName,
                        showDataOrigin,
                        input.permissionType,
                    )
                }
                else ->
                    throw IllegalArgumentException(
                        "${input.permissionType} is not supported for aggregations!"
                    )
            }

        return results
    }

    private suspend fun <T> readAggregations(
        timeFilterRange: TimeInstantRangeFilter,
        aggregationType: AggregationType<T>,
        packageName: String?,
        showDataOrigin: Boolean,
        fitnessPermissionType: FitnessPermissionType,
    ): FormattedAggregation {
        val request =
            AggregateRecordsRequest.Builder<T>(timeFilterRange).addAggregationType(aggregationType)
        if (packageName != null) {
            request.addDataOriginsFilter(DataOrigin.Builder().setPackageName(packageName).build())
        }
        if (deviceDataProvidersApi() && getCurrentDeviceIdUseCase.isCurrentDevice(packageName)) {
            request.addDataOriginsFilter(
                DataOrigin.Builder().setPackageName(DEVICE_DATA_PROVIDER_PACKAGE).build()
            )
        }
        if (deviceDataProvidersApi() && packageName == DEVICE_DATA_PROVIDER_PACKAGE) {
            getCurrentDeviceIdUseCase.getOrNull()?.let {
                request.addDataOriginsFilter(DataOrigin.Builder().setPackageName(it).build())
            }
        }

        val response =
            suspendCancellableCoroutine<AggregateRecordsResponse<T>> { continuation ->
                checkNotNull(healthConnectManager) {
                    "Health Connect is not available on this device"
                }
                healthConnectManager.aggregate(
                    request.build(),
                    dispatcher.asExecutor(),
                    continuation.asOutcomeReceiver(),
                )
            }
        val aggregationResult: T = requireNotNull(response.get(aggregationType))
        val apps = response.getDataOrigins(aggregationType)
        return formatAggregation(aggregationResult, apps, showDataOrigin, fitnessPermissionType)
    }

    private suspend fun <T> formatAggregation(
        aggregationResult: T,
        apps: Set<DataOrigin>,
        showDataOrigin: Boolean,
        fitnessPermissionType: FitnessPermissionType,
    ): FormattedAggregation {
        val contributingApps = getContributingApps(apps, showDataOrigin)
        return when (aggregationResult) {
            is Long -> {
                when (fitnessPermissionType) {
                    STEPS ->
                        FormattedAggregation(
                            aggregation = stepsFormatter.formatUnit(aggregationResult),
                            aggregationA11y = stepsFormatter.formatA11yUnit(aggregationResult),
                            contributingApps = contributingApps,
                        )
                    SLEEP ->
                        FormattedAggregation(
                            aggregation = sleepSessionFormatter.formatUnit(aggregationResult),
                            aggregationA11y =
                                sleepSessionFormatter.formatA11yUnit(aggregationResult),
                            contributingApps = contributingApps,
                        )
                    MINDFULNESS ->
                        FormattedAggregation(
                            aggregation = mindfulnessSessionFormatter.formatUnit(aggregationResult),
                            aggregationA11y =
                                mindfulnessSessionFormatter.formatA11yUnit(aggregationResult),
                            contributingApps = contributingApps,
                        )
                    else -> {
                        throw IllegalArgumentException("Unsupported aggregation type!")
                    }
                }
            }
            is Energy ->
                FormattedAggregation(
                    aggregation = totalCaloriesBurnedFormatter.formatUnit(aggregationResult),
                    aggregationA11y =
                        totalCaloriesBurnedFormatter.formatA11yUnit(aggregationResult),
                    contributingApps = contributingApps,
                )
            is Length ->
                FormattedAggregation(
                    aggregation = distanceFormatter.formatUnit(aggregationResult),
                    aggregationA11y = distanceFormatter.formatA11yUnit(aggregationResult),
                    contributingApps = contributingApps,
                )
            else -> {
                throw IllegalArgumentException("Unsupported aggregation type!")
            }
        }
    }

    private suspend fun getContributingApps(
        apps: Set<DataOrigin>,
        showDataOrigin: Boolean,
    ): String {
        if (!showDataOrigin) {
            return ""
        }

        val shouldFilterOutLegacyDevice =
            deviceDataProvidersApi() &&
                apps.any { getCurrentDeviceIdUseCase.isCurrentDevice(it.packageName) }

        val appsToInclude =
            if (shouldFilterOutLegacyDevice) {
                apps.filterNot { it.packageName == DEVICE_DATA_PROVIDER_PACKAGE }
            } else {
                apps
            }

        return appsToInclude
            .map { appInfoReader.getAppMetadata(it.packageName) }
            .joinToString(", ") { it.appName }
    }
}

sealed class LoadAggregationInput(
    open val permissionType: FitnessPermissionType,
    open val packageName: String?,
    open val showDataOrigin: Boolean,
) {
    /** Aggregation input which uses a [DateNavigationPeriod] to calculate start and end times */
    data class PeriodAggregation(
        override val permissionType: FitnessPermissionType,
        override val packageName: String?,
        val displayedStartTime: Instant,
        val period: DateNavigationPeriod,
        override val showDataOrigin: Boolean,
    ) : LoadAggregationInput(permissionType, packageName, showDataOrigin)

    /** Aggregation input with custom start and end times */
    data class CustomAggregation(
        override val permissionType: FitnessPermissionType,
        override val packageName: String?,
        val startTime: Instant,
        val endTime: Instant,
        override val showDataOrigin: Boolean,
    ) : LoadAggregationInput(permissionType, packageName, showDataOrigin)
}

interface ILoadDataAggregationsUseCase : UseCaseContract<LoadAggregationInput, FormattedAggregation>
