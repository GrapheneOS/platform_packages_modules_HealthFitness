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

package com.android.server.healthconnect.telemetry.dataquality;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.mock;

import android.content.Context;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.RecordInternal;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.RecordInternalFactory;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
@EnableFlags({Flags.FLAG_DEVICE_UDI, Flags.FLAG_DEVICE_UDI_DB})
public class UdiStatsCollectorTest {
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    private static final String TEST_PACKAGE_NAME_1 = "package.name.1";
    private static final String TEST_PACKAGE_NAME_2 = "package.name.2";
    private static final Instant NOW = Instant.parse("2024-07-31T15:39:12Z");
    private FitnessTestUtils mFitnessTestUtils;
    private UdiStatsCollector mUdiStatsCollector;
    private final Clock mFakeClock = Clock.fixed(NOW, ZoneId.of("UTC"));

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectInjector injector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setFirstGrantTimeManager(mock(FirstGrantTimeManager.class))
                        .setHealthPermissionIntentAppsTracker(
                                mock(HealthPermissionIntentAppsTracker.class))
                        .setClock(mFakeClock)
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mFitnessTestUtils = new FitnessTestUtils(injector);
        mFitnessTestUtils.insertApp(TEST_PACKAGE_NAME_1);
        mFitnessTestUtils.insertApp(TEST_PACKAGE_NAME_2);
        mUdiStatsCollector = injector.getUdiStatsCollector();
    }

    @Test
    public void readUdiStats_noRecords_returnsEmpty() {
        assertThat(mUdiStatsCollector.readUdiStats()).isEmpty();
    }

    @Test
    public void readUdiStats_recordsWithUdi_returnsCorrectStats() {
        // Record 1: with UDI
        RecordInternal<StepsRecord> record1 = buildStepsRecord().setUdi("udi1");
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_1, record1);

        // Record 2: without UDI (same app)
        RecordInternal<StepsRecord> record2 =
                RecordInternalFactory.buildStepsRecord(
                        NOW.minusMillis(2000).toEpochMilli(),
                        NOW.minusMillis(1000).toEpochMilli(),
                        456);
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_1, record2);

        // Record 3: with UDI (different app different type)
        RecordInternal<BloodPressureRecord> record3 =
                RecordInternalFactory.buildBloodPressureRecord(
                                NOW.minusMillis(1000).toEpochMilli(), 120.0, 80.0)
                        .setUdi("udi2");
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_2, record3);

        List<UdiStatsLogger.UdiStat> stats = mUdiStatsCollector.readUdiStats();
        assertThat(stats)
                .containsExactly(
                        new UdiStatsLogger.UdiStat(TEST_PACKAGE_NAME_1, 2, 1),
                        new UdiStatsLogger.UdiStat(TEST_PACKAGE_NAME_2, 1, 1));
    }

    @Test
    public void readUdiStats_recordTooOld_isExcludedFromCounts() {
        // Record 1: with UDI, but old
        RecordInternal<StepsRecord> record1 =
                buildStepsRecord()
                        .setUdi("udi1")
                        .setUuid(UUID.randomUUID())
                        .setLastModifiedTime(NOW.minus(10, ChronoUnit.DAYS).toEpochMilli())
                        .setPackageName(TEST_PACKAGE_NAME_1);
        mFitnessTestUtils.insertRecordsUnrestricted(record1);

        // Record 2: with UDI, recent (so the app is considered UDI-related)
        RecordInternal<StepsRecord> record2 = buildStepsRecord().setUdi("udi1");
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_1, record2);

        List<UdiStatsLogger.UdiStat> stats = mUdiStatsCollector.readUdiStats();
        // App is related because of record2. Record1 is too old for the weekly count.
        assertThat(stats).containsExactly(new UdiStatsLogger.UdiStat(TEST_PACKAGE_NAME_1, 1, 1));
    }

    @Test
    public void readUdiStats_appNotRelatedToUdiDevice_isIncludedWithZeroUdiCount() {
        // App 1: record with UDI
        RecordInternal<StepsRecord> record1 = buildStepsRecord().setUdi("udi1");
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_1, record1);

        // App 2: record without UDI (never used a UDI device)
        RecordInternal<StepsRecord> record2 = buildStepsRecord();
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME_2, record2);

        List<UdiStatsLogger.UdiStat> stats = mUdiStatsCollector.readUdiStats();
        assertThat(stats)
                .containsExactly(
                        new UdiStatsLogger.UdiStat(TEST_PACKAGE_NAME_1, 1, 1),
                        new UdiStatsLogger.UdiStat(TEST_PACKAGE_NAME_2, 1, 0));
    }

    private RecordInternal<StepsRecord> buildStepsRecord() {
        return RecordInternalFactory.buildStepsRecord(
                NOW.minusMillis(1000).toEpochMilli(), NOW.toEpochMilli(), 123);
    }
}
