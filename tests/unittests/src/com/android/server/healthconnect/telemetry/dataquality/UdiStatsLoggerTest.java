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

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.MockitoAnnotations.openMocks;

import android.health.HealthFitnessStatsLog;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class UdiStatsLoggerTest {
    private static final String TEST_PACKAGE = "test.package";

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Mock private HealthFitnessStatsLog mHealthFitnessStatsLog;

    private UdiStatsLogger mUdiStatsLogger;

    @Before
    public void setUp() throws Exception {
        openMocks(this).close();
        mUdiStatsLogger = new UdiStatsLogger(mHealthFitnessStatsLog);
    }

    @After
    public void tearDown() {
        Mockito.clearInvocations(mHealthFitnessStatsLog);
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_UDI, Flags.FLAG_DEVICE_UDI_DB})
    public void logUdiStats_flagEnabled_logged() {
        List<UdiStatsLogger.UdiStat> stats =
                List.of(new UdiStatsLogger.UdiStat(TEST_PACKAGE, 10, 5));

        mUdiStatsLogger.logUdiStats(stats);

        verify(mHealthFitnessStatsLog)
                .write(HEALTH_CONNECT_UDI_STATS_REPORTED, TEST_PACKAGE, 10, 5);
    }

    @Test
    @DisableFlags({Flags.FLAG_DEVICE_UDI, Flags.FLAG_DEVICE_UDI_DB})
    public void logUdiStats_flagDisabled_noOp() {
        List<UdiStatsLogger.UdiStat> stats =
                List.of(new UdiStatsLogger.UdiStat(TEST_PACKAGE, 10, 5));

        mUdiStatsLogger.logUdiStats(stats);

        verify(mHealthFitnessStatsLog, never())
                .write(eq(HEALTH_CONNECT_UDI_STATS_REPORTED), anyString(), anyInt(), anyInt());
    }
}
