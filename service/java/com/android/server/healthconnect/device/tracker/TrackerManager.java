/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.server.healthconnect.device.tracker;

import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_ACTIVE_CALORIES_BURNED;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_DISTANCE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;

import android.annotation.Hide;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.health.connect.HealthPermissions;
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.StepsRecord;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.server.healthconnect.device.DeviceDataProviderManager;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Provides functionality for native tracking of data types within Health Connect.
 */
@Hide
public interface TrackerManager {

    record TrackingTypeConfig(
            int recordType,
            List<String> permissions,
            BooleanSupplier flagSupplier,
            Class<? extends Record> recordClass,
            Predicate<Context> isAvailable) {
        /** Returns the preference key for this tracking type. */
        public String getPreferenceKey() {
            return DeviceDataProviderManager.getNativeTrackingPrefKey(recordClass);
        }

        /** Returns whether the flag for this tracking type is enabled. */
        public boolean isFlagEnabled() {
            try {
                return flagSupplier.getAsBoolean();
            } catch (Throwable t) {
                return false;
            }
        }
    }

    List<TrackingTypeConfig> TRACKING_CONFIGS =
            List.of(
                    new TrackingTypeConfig(
                            RECORD_TYPE_STEPS,
                            List.of(HealthPermissions.READ_STEPS),
                            () -> true, // Flag already launched and cleaned up
                            StepsRecord.class,
                            TrackerManager::hasPedometer),
                    new TrackingTypeConfig(
                            RECORD_TYPE_DISTANCE,
                            List.of(HealthPermissions.READ_DISTANCE),
                            AconfigFlagHelper::isDistanceAndCaloriesTrackingEnabled,
                            DistanceRecord.class,
                            TrackerManager::hasPedometer),
                    new TrackingTypeConfig(
                            RECORD_TYPE_ACTIVE_CALORIES_BURNED,
                            List.of(
                                    HealthPermissions.READ_ACTIVE_CALORIES_BURNED,
                                    HealthPermissions.READ_TOTAL_CALORIES_BURNED),
                            AconfigFlagHelper::isDistanceAndCaloriesTrackingEnabled,
                            ActiveCaloriesBurnedRecord.class,
                            TrackerManager::hasPedometer));

    /** Returns the set of native tracking record types supported by the device. */
    static Set<Integer> getNativeTrackingRecordTypes(Context context) {
        return TRACKING_CONFIGS.stream()
                .filter(TrackingTypeConfig::isFlagEnabled)
                .filter(config -> config.isAvailable().test(context))
                .map(config -> config.recordType)
                .collect(Collectors.toSet());
    }

    /** Returns whether the device has a pedometer. */
    private static boolean hasPedometer(Context context) {
        SensorManager sensorManager =
                context.getApplicationContext().getSystemService(SensorManager.class);
        if (sensorManager == null) {
            return false;
        }
        return sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null;
    }

    /**
     * Called at startup or when tracking may need to start or stop. This will start continuous
     * trackers e.g. step tracking if requirements are met and disable continuous trackers if
     * requirements are no longer met e.g. an app with {@code android.permission.health.READ_STEPS}
     * is uninstalled.
     */
    void initializeOrRefresh();

    /**
     * Resets the state of the trackers, unsubscribing from new sensor events and clearing any
     * cached data or pending tasks.
     */
    void clearTracker();

    /** Is the tracker currently running and subscribed to the given record type. */
    boolean isTrackingActive(int recordType);

    /** Has the user explicitly turned off tracking for the given record type. */
    boolean isTrackingExplicitlyDisabled(int recordType);
}
