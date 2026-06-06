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

package com.android.server.healthconnect.telemetry.dataquality;

import static android.health.HealthFitnessStatsLog.HEALTH_CONNECT_UDI_STATS_REPORTED;

import static com.android.healthfitness.flags.AconfigFlagHelper.isDeviceUdiEnabled;

import android.annotation.Hide;
import android.health.HealthFitnessStatsLog;
import android.health.connect.device.SyntheticPackageNameMatcher;

import java.util.List;

/**
 * Logs Health Connect device UDI usage info.
 */
@Hide
public final class UdiStatsLogger {

    private final HealthFitnessStatsLog mHealthFitnessStatsLog;

    public UdiStatsLogger(HealthFitnessStatsLog healthFitnessStatsLog) {
        mHealthFitnessStatsLog = healthFitnessStatsLog;
    }

    void logUdiStats(List<UdiStat> stats) {
        if (!isDeviceUdiEnabled()) {
            return;
        }

        for (UdiStat stat : stats) {
            mHealthFitnessStatsLog.write(
                    HEALTH_CONNECT_UDI_STATS_REPORTED,
                    SyntheticPackageNameMatcher.replaceAllCanonicalIn(stat.packageName()),
                    stat.numRecords(),
                    stat.numRecordsWithUdi());
        }
    }

    /**
     * Data class to hold UDI stats.
     *
     * @param packageName The package name of the app that inserted the records.
     * @param numRecords Total number of records inserted from the app.
     * @param numRecordsWithUdi Total number of records contains UDI from the app.
     */
    public record UdiStat(String packageName, int numRecords, int numRecordsWithUdi) {}
}
