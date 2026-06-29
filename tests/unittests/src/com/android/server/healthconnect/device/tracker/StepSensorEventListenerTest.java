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

import static android.health.connect.Constants.DEFAULT_LONG;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_PHONE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_ACTIVE_CALORIES_BURNED;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_DISTANCE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;
import static android.healthconnect.testing.unittest.TaskUtils.waitForAllScheduledTasksToComplete;

import static com.android.server.healthconnect.device.tracker.StepSensorEventListener.MIN_STEPS_PER_SECOND;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorManager;
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.ActiveCaloriesBurnedRecordInternal;
import android.health.connect.internal.datatypes.DistanceRecordInternal;
import android.health.connect.internal.datatypes.RecordInternal;
import android.health.connect.internal.datatypes.StepsRecordInternal;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.mocks.AndroidPackageMocker;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.common.accesslog.AppOpLogsHelper;
import com.android.server.healthconnect.device.DeviceDataSourceHelper;
import com.android.server.healthconnect.device.DeviceRecordHelper;
import com.android.server.healthconnect.device.FakeSerialDeviceDataProviderManager;
import com.android.server.healthconnect.device.FakeSerialDeviceDataSourceHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.storage.HealthConnectContext;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Unit tests for {@link StepSensorEventListener} */
@RunWith(AndroidJUnit4.class)
public class StepSensorEventListenerTest {

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Mock private FirstGrantTimeManager mFirstGrantTimeManager;
    @Mock private HealthPermissionIntentAppsTracker mPermissionIntentAppsTracker;
    @Mock private AppOpLogsHelper mAppOpLogsHelper;

    private static final String TEST_PACKAGE_NAME = "package.name";

    private static final Instant TEST_BOOT_TIME = Instant.ofEpochSecond(1234567890);

    private HealthConnectThreadScheduler mThreadScheduler;
    private FitnessTestUtils mFitnessTestUtils;
    private StepSensorEventListener mStepSensorEventListener;
    private FakeSerialDeviceDataProviderManager mDeviceDataProviderManager;
    private CountDownLatch mCountDownLatch = new CountDownLatch(0);

    @Before
    public void setup() throws PackageManager.NameNotFoundException {
        Context mContext = spy(InstrumentationRegistry.getInstrumentation().getContext());
        AndroidPackageMocker.addToContext(mContext);
        DeviceDataSourceHelper deviceDataSourceHelper = new FakeSerialDeviceDataSourceHelper();
        HealthConnectContext hcContext =
                HealthConnectContext.create(
                        mContext, mContext.getUser(), null, mEnvironmentDataDir.getRoot());
        HealthConnectInjector healthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(mContext)
                        .setFirstGrantTimeManager(mFirstGrantTimeManager)
                        .setHealthPermissionIntentAppsTracker(mPermissionIntentAppsTracker)
                        .setAppOpLogsHelper(mAppOpLogsHelper)
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .setDeviceDataSourceHelper(deviceDataSourceHelper)
                        .setDeviceDataProviderManager(mDeviceDataProviderManager)
                        .build();
        mThreadScheduler = healthConnectInjector.getThreadScheduler();
        DeviceRecordHelper mDeviceRecordHelper = healthConnectInjector.getDeviceRecordHelper();
        mFitnessTestUtils = new FitnessTestUtils(healthConnectInjector);

        mFitnessTestUtils.insertApp(TEST_PACKAGE_NAME);

        if (AconfigFlagHelper.isDeviceDataProvidersEnabled()) {
            mDeviceDataProviderManager =
                    spy(
                            new FakeSerialDeviceDataProviderManager(
                                    hcContext,
                                    healthConnectInjector.getDeviceInfoHelper(),
                                    healthConnectInjector.getAppInfoHelper(),
                                    healthConnectInjector.getDeviceDataSourceHelper(),
                                    healthConnectInjector.getDeviceDataSourcesHelper(),
                                    healthConnectInjector.getDeviceDataProviderMetadataHelper(),
                                    healthConnectInjector.getFitnessRecordUpsertHelper(),
                                    healthConnectInjector.getFitnessRecordReadHelper(),
                                    healthConnectInjector.getFitnessRecordDeleteHelper(),
                                    healthConnectInjector.getSyntheticPackageNameCreator(),
                                    healthConnectInjector.getPreferenceHelper(),
                                    healthConnectInjector.getHealthDataCategoryPriorityHelper(),
                                    healthConnectInjector.getInternalHealthConnectMappings(),
                                    healthConnectInjector.getHealthConnectMappings(),
                                    true));

            mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
            mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        }

        mStepSensorEventListener =
                spy(
                        new StepSensorEventListener(
                                mContext,
                                mThreadScheduler,
                                mDeviceRecordHelper,
                                deviceDataSourceHelper,
                                mDeviceDataProviderManager));

        List<Integer> activeRecordTypes = new ArrayList<>();
        activeRecordTypes.add(RECORD_TYPE_STEPS);
        if (AconfigFlagHelper.isDistanceAndCaloriesTrackingEnabled()) {
            activeRecordTypes.add(RECORD_TYPE_DISTANCE);
            activeRecordTypes.add(RECORD_TYPE_ACTIVE_CALORIES_BURNED);
        }
        mStepSensorEventListener.setActiveRecordTypes(activeRecordTypes);

        mStepSensorEventListener.setWriteCompleteCallbackForTest(this::latchCountDown);
        // Reduce the batching delay to speed up the tests
        when(mStepSensorEventListener.getBatchingDurationMillis()).thenReturn(500L);
        when(mStepSensorEventListener.computeBootTime()).thenReturn(TEST_BOOT_TIME);
    }

    @After
    public void tearDown() throws TimeoutException {
        waitForAllScheduledTasksToComplete(mThreadScheduler);
    }

    @Test
    public void onSensorChanged_doesNotThrow() throws Exception {
        mStepSensorEventListener.onSensorChanged(
                createStepSensorEvent(/* value= */ 1, /* timestamp= */ 1234567890));
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void writeSteps_withDdpFlags_hasDdpSource() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(stepCount, endTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(
                        mDeviceDataProviderManager.getStableCurrentDeviceId(), StepsRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getPackageName())
                .isEqualTo(mDeviceDataProviderManager.getStableCurrentDeviceId());
        assertThat(records.get(0).getDeviceType()).isEqualTo(DEVICE_TYPE_PHONE);
        assertThat(records.get(0).getDeviceDataProviderId()).isEqualTo(1L);
    }

    @Test
    @DisableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void writeSteps_withStepFlags_hasLegacySource() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(stepCount, endTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getPackageName())
                .isEqualTo(DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE);
        assertThat(records.get(0).getDeviceDataProviderId()).isEqualTo(DEFAULT_LONG);
    }

    @Test
    public void onSensorChangedAfterBoot_highCadence_writesStepsSinceBoot() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);
        long expectedStartTimestampNanos = 0;

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(stepCount, endTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(records.get(0), stepCount, expectedStartTimestampNanos, endTimestampNanos);
    }

    @Test
    public void onSensorChangedAfterBoot_lowCadence_writesStepsWithEstimatedStart()
            throws Throwable {
        int stepCount = 10;
        long endTimestampNanos = MINUTES.toNanos(10);
        long expectedStartTimestampNanos = endTimestampNanos - getDurationNanosForSteps(stepCount);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(stepCount, endTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(records.get(0), stepCount, expectedStartTimestampNanos, endTimestampNanos);
    }

    @Test
    public void onSensorChanged_initialDeltaOfZero_setsBaseline() throws Exception {
        int stepCount = 0;
        long endTimestampNanos = MINUTES.toNanos(2);

        triggerStepEvent(stepCount, endTimestampNanos);
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(0);
    }

    @Test
    public void afterBaselineEvent_savesBaselineData() throws Exception {
        setBaselineStepCount(5);

        sleep(MILLISECONDS.toNanos(100));

        assertThat(mStepSensorEventListener.mLastSavedData.sensorValue()).isEqualTo(5);
        assertThat(mStepSensorEventListener.mLastSavedData.sensorTimestampNanos()).isEqualTo(0);
    }

    @Test
    public void onSensorChanged_hasInitialDelta_setsBaselineAndCalculatesDelta() throws Throwable {
        int baselineStepCount = 100;
        long baselineStepCountTimestampNanos = MINUTES.toNanos(1);
        int firstStepCount = 150;
        int expectedStepCountDelta = firstStepCount - baselineStepCount;
        long firstStepCountEndTimestampNanos = baselineStepCountTimestampNanos + MINUTES.toNanos(1);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    triggerStepEvent(baselineStepCount, baselineStepCountTimestampNanos);
                    triggerStepEvent(firstStepCount, firstStepCountEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(
                records.get(0),
                expectedStepCountDelta,
                baselineStepCountTimestampNanos,
                firstStepCountEndTimestampNanos);
    }

    @Test
    public void onSensorChangedTwice_writesTwice() throws Throwable {
        // The first event is always written instantly and the second is written through the
        // scheduled future
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        int secondStepCount = firstStepCount + 5;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;
        long expectedSecondStartTimestampNanos = firstEndTimestampNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(2);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
        // We convert the cumulative step count to deltas and write in the deltas.
        assertRecord(
                records.get(1),
                secondStepCount - firstStepCount,
                expectedSecondStartTimestampNanos,
                secondEndTimestampNanos);
    }

    @Test
    public void onSensorChangedThrice_writesTwice() throws Throwable {
        // The first event is always written instantly and the second and third events are merged
        // and written through the scheduled future
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        int secondStepCount = firstStepCount + 10;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;
        int thirdStepCount = secondStepCount + 5;
        long thirdTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long thirdEndTimestampNanos = secondEndTimestampNanos + thirdTimestampDelayNanos;
        long expectedThirdStartTimestampNanos = firstEndTimestampNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                    triggerStepEvent(thirdStepCount, thirdEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(2);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
        assertRecord(
                records.get(1),
                thirdStepCount - firstStepCount,
                expectedThirdStartTimestampNanos,
                thirdEndTimestampNanos);
    }

    @Test
    public void onSensorChangedTwice_bothStepCountsAreDuplicate_ignoresSecondEvent()
            throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(firstStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
    }

    @Test
    public void onSensorChangedTwice_secondStepCountIsLower_ignoresSecondEvent() throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        int secondStepCount = firstStepCount - 5;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
    }

    @Test
    public void onSensorChangedTwice_bothTimestampsAreDuplicate_ignoresSecondEvent()
            throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        int secondStepCount = firstStepCount + 5;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(secondStepCount, firstEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
    }

    @Test
    public void onSensorChangedTwice_secondTimestampsIsLower_ignoresSecondEvent() throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        long expectedFirstStartTimestampNanos =
                firstEndTimestampNanos - getDurationNanosForSteps(firstStepCount);
        int secondStepCount = firstStepCount + 5;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos - secondTimestampDelayNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);
                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(
                records.get(0),
                firstStepCount,
                expectedFirstStartTimestampNanos,
                firstEndTimestampNanos);
    }

    @Test
    public void onSensorChangedSoonAfterBoot_writesStartTimestampAsBootTime() throws Throwable {
        int stepCount = 10;
        long endTimestampNanos = SECONDS.toNanos(10);
        long expectedStartTimestampNanos = 0;

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(stepCount, endTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(1);
        assertRecord(records.get(0), stepCount, expectedStartTimestampNanos, endTimestampNanos);
    }

    @Test
    public void onSensorChanged_pendingBatchWriteFutureNotEmpty() throws Exception {
        int stepDelta = 10;
        long endTimestampNanos = MINUTES.toNanos(10);

        setBaselineStepCount(0);
        triggerStepEvent(stepDelta, endTimestampNanos);
        // Wait for the scheduled task to instantly process the event and schedule the next write
        mThreadScheduler
                .mPassiveTrackerExecutor
                .submit(
                        () -> {
                            // This runnable will execute after the task triggered by
                            // triggerStepEvent() has been processed by the executor.
                        })
                .get();

        assertThat(mStepSensorEventListener.mPendingBatchWriteFuture).isPresent();
        assertThat(mStepSensorEventListener.mPendingData.sensorValue()).isEqualTo(stepDelta);
        assertThat(mStepSensorEventListener.mPendingData.sensorTimestampNanos())
                .isEqualTo(endTimestampNanos);
    }

    @Test
    public void afterOnSensorChanged_noNewEventsReceived_stopsSchedulingWrites() throws Exception {
        int timeoutBuffer = 100;
        int stepDelta = 10;
        long endTimestampNanos = MINUTES.toNanos(10);
        setBaselineStepCount(0);
        triggerStepEvent(stepDelta, endTimestampNanos);
        // Wait for the future task to be scheduled
        mThreadScheduler.mPassiveTrackerExecutor.submit(() -> {}).get();
        Optional<ScheduledFuture<?>> pendingFutureOptional =
                mStepSensorEventListener.mPendingBatchWriteFuture;
        assertThat(pendingFutureOptional).isPresent();
        ScheduledFuture<?> pendingFuture = pendingFutureOptional.get();

        // Wait for the future task to execute and complete.
        // The task itself is responsible for clearing mPendingBatchWriteFuture through
        // #writeBatchAndScheduleNextWrite.
        pendingFuture.get(
                mStepSensorEventListener.getBatchingDurationMillis() + timeoutBuffer,
                TimeUnit.MILLISECONDS);

        assertThat(mStepSensorEventListener.mPendingBatchWriteFuture).isEmpty();
    }

    @Test
    public void eventSoonAfterPreviousEvent_returnsStartAsEndOfPreviousEvent() {
        int stepDelta = 1;
        long endOfLastDataPointNanos = SECONDS.toNanos(100);
        long endOfCurrentDataPointNanos = endOfLastDataPointNanos + SECONDS.toNanos(50);

        long startTime =
                StepSensorEventListener.estimateStartTime(
                        stepDelta,
                        endOfLastDataPointNanos,
                        endOfCurrentDataPointNanos,
                        /* isDelayedTask= */ true);

        assertThat(startTime).isEqualTo(endOfLastDataPointNanos);
    }

    @Test
    public void eventOneMinuteAfterPreviousEvent_returnsStartAsEndOfPreviousEvent() {
        int stepDelta = 1;
        long endOfLastDataPointNanos = SECONDS.toNanos(100);
        long endOfCurrentDataPointNanos = endOfLastDataPointNanos + MINUTES.toNanos(1);

        long startTime =
                StepSensorEventListener.estimateStartTime(
                        stepDelta,
                        endOfLastDataPointNanos,
                        endOfCurrentDataPointNanos,
                        /* isDelayedTask= */ true);

        assertThat(startTime).isEqualTo(endOfLastDataPointNanos);
    }

    @Test
    public void eventTwoMinutesAfterPreviousEvent_highCadence_returnsStartAsEndOfPreviousEvent() {
        int stepDelta = 90;
        long endOfLastDataPointNanos = SECONDS.toNanos(100);
        long endOfCurrentDataPointNanos = endOfLastDataPointNanos + MINUTES.toNanos(2);

        long startTime =
                StepSensorEventListener.estimateStartTime(
                        stepDelta,
                        endOfLastDataPointNanos,
                        endOfCurrentDataPointNanos,
                        /* isDelayedTask= */ false);

        assertThat(startTime).isEqualTo(endOfLastDataPointNanos);
    }

    @Test
    public void eventTwoMinutesAfterPreviousEvent_lowCadence_returnsEstimatedStartTime() {
        int stepDelta = 1;
        long endOfLastDataPointNanos = SECONDS.toNanos(100);
        long endOfCurrentDataPointNanos = endOfLastDataPointNanos + MINUTES.toNanos(2);

        long startTime =
                StepSensorEventListener.estimateStartTime(
                        stepDelta,
                        endOfLastDataPointNanos,
                        endOfCurrentDataPointNanos,
                        /* isDelayedTask= */ false);

        assertThat(startTime)
                .isEqualTo(endOfCurrentDataPointNanos - getDurationNanosForSteps(stepDelta));
    }

    @Test
    public void eventTwoMinutesAfterPreviousEvent_lowCadence_returnsLongerEstimatedStartTime() {
        int stepDelta = 45; // 30 steps per minute cadence means this would take 1 minute 30 seconds
        long endOfLastDataPointNanos = SECONDS.toNanos(100);
        long endOfCurrentDataPointNanos = endOfLastDataPointNanos + MINUTES.toNanos(2);

        long startTime =
                StepSensorEventListener.estimateStartTime(
                        stepDelta,
                        endOfLastDataPointNanos,
                        endOfCurrentDataPointNanos,
                        /* isDelayedTask= */ false);

        assertThat(startTime).isEqualTo(endOfCurrentDataPointNanos - SECONDS.toNanos(90));
    }

    @Test
    public void onSensorChanged_timeTravelsForwards_writesStepsWithNewTime() throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        int secondStepCount = firstStepCount + 5;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);

                    sleep(secondTimestampDelayNanos);
                    Instant futureBootTime = TEST_BOOT_TIME.plus(10, ChronoUnit.HOURS);
                    when(mStepSensorEventListener.computeBootTime()).thenReturn(futureBootTime);

                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(2);

        StepsRecordInternal firstStepsRecord = (StepsRecordInternal) records.get(0);
        assertThat(firstStepsRecord.getCount()).isEqualTo(10);
        assertThat(firstStepsRecord.getStartTimeInMillis()).isEqualTo(1234568470000L);
        assertThat(firstStepsRecord.getEndTimeInMillis()).isEqualTo(1234568490000L);
        StepsRecordInternal secondStepsRecord = (StepsRecordInternal) records.get(1);
        assertThat(secondStepsRecord.getCount()).isEqualTo(5);
        assertThat(secondStepsRecord.getStartTimeInMillis()).isEqualTo(1234604490000L);
        assertThat(secondStepsRecord.getEndTimeInMillis()).isEqualTo(1234604490100L);
    }

    @Test
    public void onSensorChanged_timeTravelsBackwards_writesStepsWithNewTime() throws Throwable {
        int firstStepCount = 10;
        long firstEndTimestampNanos = MINUTES.toNanos(10);
        int secondStepCount = firstStepCount + 5;
        long secondTimestampDelayNanos = MILLISECONDS.toNanos(100);
        long secondEndTimestampNanos = firstEndTimestampNanos + secondTimestampDelayNanos;

        awaitPassiveSensorTasksComplete(
                3,
                () -> {
                    setBaselineStepCount(0);
                    triggerStepEvent(firstStepCount, firstEndTimestampNanos);

                    sleep(secondTimestampDelayNanos);

                    Instant pastBootTime = TEST_BOOT_TIME.minus(10, ChronoUnit.HOURS);
                    when(mStepSensorEventListener.computeBootTime()).thenReturn(pastBootTime);

                    triggerStepEvent(secondStepCount, secondEndTimestampNanos);
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(TEST_PACKAGE_NAME, StepsRecord.class);

        assertThat(records).hasSize(2);
        StepsRecordInternal earlierStepsRecord = (StepsRecordInternal) records.get(0);
        assertThat(earlierStepsRecord.getCount()).isEqualTo(5);
        assertThat(earlierStepsRecord.getStartTimeInMillis()).isEqualTo(1234532490000L);
        assertThat(earlierStepsRecord.getEndTimeInMillis()).isEqualTo(1234532490100L);
        StepsRecordInternal laterStepsRecord = (StepsRecordInternal) records.get(1);
        assertThat(laterStepsRecord.getCount()).isEqualTo(firstStepCount);
        assertThat(laterStepsRecord.getStartTimeInMillis()).isEqualTo(1234568470000L);
        assertThat(laterStepsRecord.getEndTimeInMillis()).isEqualTo(1234568490000L);
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED
    })
    public void writeDistance_hasDdpSource() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    try {
                        setBaselineStepCount(0);
                        triggerStepEvent(stepCount, endTimestampNanos);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(
                        mDeviceDataProviderManager.getStableCurrentDeviceId(),
                        DistanceRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getPackageName())
                .isEqualTo(mDeviceDataProviderManager.getStableCurrentDeviceId());
        assertThat(records.get(0).getDeviceType()).isEqualTo(DEVICE_TYPE_PHONE);
        assertThat(records.get(0).getDeviceDataProviderId()).isEqualTo(1L);
        DistanceRecordInternal distanceRecord = (DistanceRecordInternal) records.get(0);
        assertThat(distanceRecord.getDistance()).isWithin(0.01).of(62.765);
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED
    })
    public void writeActiveCalories_hasDdpSource() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);

        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    try {
                        setBaselineStepCount(0);
                        triggerStepEvent(stepCount, endTimestampNanos);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(
                        mDeviceDataProviderManager.getStableCurrentDeviceId(),
                        ActiveCaloriesBurnedRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getPackageName())
                .isEqualTo(mDeviceDataProviderManager.getStableCurrentDeviceId());
        assertThat(records.get(0).getDeviceType()).isEqualTo(DEVICE_TYPE_PHONE);
        assertThat(records.get(0).getDeviceDataProviderId()).isEqualTo(1L);
        ActiveCaloriesBurnedRecordInternal caloriesRecord =
                (ActiveCaloriesBurnedRecordInternal) records.get(0);
        assertThat(caloriesRecord.getEnergy()).isWithin(1.0).of(6083.33);
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED
    })
    public void distCalFlagEnabled_noActiveRecordTypes_noRecordsWritten() throws Throwable {
        int stepCount = 100;
        long endTimestampNanos = MINUTES.toNanos(2);

        mStepSensorEventListener.setActiveRecordTypes(List.of());
        awaitPassiveSensorTasksComplete(
                2,
                () -> {
                    try {
                        setBaselineStepCount(0);
                        triggerStepEvent(stepCount, endTimestampNanos);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(
                        mDeviceDataProviderManager.getStableCurrentDeviceId(),
                        ActiveCaloriesBurnedRecord.class);

        assertThat(records).hasSize(0);
    }

    @Test
    public void reset_clearsDataAndCancelsFuture() throws Exception {
        setBaselineStepCount(0);
        triggerStepEvent(10, MINUTES.toNanos(1));
        // Wait for the initial processing to complete and schedule the next write
        mThreadScheduler.mPassiveTrackerExecutor.submit(() -> {}).get();
        assertThat(mStepSensorEventListener.mPendingBatchWriteFuture).isPresent();

        mStepSensorEventListener.reset();

        assertThat(mStepSensorEventListener.mLastSavedData).isEqualTo(null);
        assertThat(mStepSensorEventListener.mPendingData).isEqualTo(null);
        assertThat(mStepSensorEventListener.mPendingBatchWriteFuture).isEmpty();
    }

    @Test
    public void onAccuracyChanged_doesNotThrow() throws Exception {
        mStepSensorEventListener.onAccuracyChanged(
                createSensor(), SensorManager.SENSOR_STATUS_ACCURACY_HIGH);
    }

    private void setBaselineStepCount(int stepCount) throws Exception {
        triggerStepEvent(stepCount, 0);
    }

    private void triggerStepEvent(int stepCount, long timestampNanos) throws Exception {
        mStepSensorEventListener.onSensorChanged(
                createStepSensorEvent(/* value= */ stepCount, /* timestamp= */ timestampNanos));
    }

    private static SensorEvent createStepSensorEvent(int value, long timestamp) throws Exception {
        final Constructor<SensorEvent> constructor =
                SensorEvent.class.getDeclaredConstructor(int.class);
        constructor.setAccessible(true);
        final SensorEvent event = constructor.newInstance(1);
        event.sensor = createSensor();
        event.values[0] = value;
        event.timestamp = timestamp;
        return event;
    }

    private static Sensor createSensor() throws Exception {
        Constructor<Sensor> constr = Sensor.class.getDeclaredConstructor();
        constr.setAccessible(true);
        Sensor sensor = constr.newInstance();
        setSensorType(sensor, Sensor.TYPE_STEP_COUNTER, "Step sensor");
        return sensor;
    }

    private static void setSensorType(Sensor sensor, int type, String strType) throws Exception {
        Method setter = Sensor.class.getDeclaredMethod("setType", Integer.TYPE);
        setter.setAccessible(true);
        setter.invoke(sensor, type);
        if (strType != null) {
            Field f = sensor.getClass().getDeclaredField("mStringType");
            f.setAccessible(true);
            f.set(sensor, strType);
        }
    }

    /**
     * Waits until the passive tracking executor is idle and shut down.
     *
     * <p>This should only be called once in a test, after all step events have been transmitted.
     */
    private void awaitPassiveSensorTasksComplete(int expectedTasks, ThrowingRunnable triggerEvents)
            throws Throwable {
        mCountDownLatch = new CountDownLatch(expectedTasks);
        triggerEvents.run();

        ScheduledThreadPoolExecutor passiveExecutor = mThreadScheduler.mPassiveTrackerExecutor;
        if (!mCountDownLatch.await(10, TimeUnit.SECONDS)) {
            throw new AssertionError(
                    "Timed out while waiting for the expected number of step event writes.");
        }
        // Beware that no new tasks are executed once #shutdown is called so any tasks after this
        // and before #resetThreadPools may be lost.
        passiveExecutor.shutdown();
        boolean successful = passiveExecutor.awaitTermination(10, TimeUnit.SECONDS);
        assertThat(successful).isTrue();
    }

    private void sleep(long nanos) throws InterruptedException {
        Thread.sleep(NANOSECONDS.toMillis(nanos));
    }

    private void assertRecord(
            RecordInternal<?> record,
            int stepCount,
            long startTimestampNanos,
            long endTimestampNanos) {
        StepsRecordInternal stepsRecord = (StepsRecordInternal) record;
        assertThat(stepsRecord.getCount()).isEqualTo(stepCount);
        assertThat(stepsRecord.getStartTimeInMillis())
                .isEqualTo(TEST_BOOT_TIME.plusNanos(startTimestampNanos).toEpochMilli());
        assertThat(stepsRecord.getEndTimeInMillis())
                .isEqualTo(TEST_BOOT_TIME.plusNanos(endTimestampNanos).toEpochMilli());
    }

    /**
     * Returns the time it would take to travel a specified number of steps based on the minimum
     * cadence.
     */
    private long getDurationNanosForSteps(int stepCount) {
        double secondsPerStep = (1 / MIN_STEPS_PER_SECOND);
        return (long) (stepCount * secondsPerStep * SECONDS.toNanos(1));
    }

    private void latchCountDown() {
        mCountDownLatch.countDown();
    }
}
