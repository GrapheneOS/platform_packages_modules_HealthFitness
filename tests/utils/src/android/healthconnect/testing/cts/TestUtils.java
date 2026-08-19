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
 */

package android.healthconnect.testing.cts;

import static android.Manifest.permission.PROVIDE_HEALTH_CONNECT_DEVICE_DATA;
import static android.health.connect.HealthConnectDataState.RESTORE_STATE_IDLE;
import static android.health.connect.HealthConnectDataState.RESTORE_STATE_PENDING;
import static android.health.connect.HealthDataCategory.ACTIVITY;
import static android.health.connect.HealthDataCategory.BODY_MEASUREMENTS;
import static android.health.connect.HealthDataCategory.CYCLE_TRACKING;
import static android.health.connect.HealthDataCategory.NUTRITION;
import static android.health.connect.HealthDataCategory.SLEEP;
import static android.health.connect.HealthDataCategory.VITALS;
import static android.health.connect.HealthPermissionCategory.BASAL_METABOLIC_RATE;
import static android.health.connect.HealthPermissionCategory.EXERCISE;
import static android.health.connect.HealthPermissionCategory.HEART_RATE;
import static android.health.connect.HealthPermissionCategory.PLANNED_EXERCISE;
import static android.health.connect.HealthPermissionCategory.STEPS;
import static android.health.connect.HealthPermissions.MANAGE_HEALTH_DATA_PERMISSION;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_CHEST_STRAP;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_CONSUMER_MEDICAL_DEVICE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_FITNESS_BAND;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_FITNESS_EQUIPMENT;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_FITNESS_MACHINE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_GLASSES;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_HEAD_MOUNTED;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_HEARABLE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_METER;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_PHONE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_PORTABLE_COMPUTER;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_RING;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_SCALE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_SMART_DISPLAY;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_UNKNOWN;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_WATCH;
import static android.healthconnect.testing.cts.HealthConnectReceiver.callAndGetResponse;
import static android.healthconnect.testing.cts.HealthConnectReceiver.callAndGetResponseWithShellPermissionIdentity;
import static android.healthconnect.testing.cts.HealthConnectReceiver.outcomeExecutor;
import static android.healthconnect.testing.shared.DataFactory.DEFAULT_LONG;
import static android.healthconnect.testing.shared.DataFactory.buildDevice;
import static android.healthconnect.testing.shared.DataFactory.getDataOrigin;

import static com.android.compatibility.common.util.SystemUtil.eventually;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertThat;

import static java.time.Instant.EPOCH;
import static java.util.Collections.unmodifiableList;
import static java.util.Map.entry;
import static java.util.Objects.requireNonNull;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.health.connect.AggregateRecordsGroupedByDurationResponse;
import android.health.connect.AggregateRecordsGroupedByPeriodResponse;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.AggregateRecordsResponse;
import android.health.connect.ApplicationInfoResponse;
import android.health.connect.DeleteUsingFiltersRequest;
import android.health.connect.DeviceDataSource;
import android.health.connect.DeviceDataSourceInfo;
import android.health.connect.FetchDataOriginsPriorityOrderResponse;
import android.health.connect.GetDeviceDataSourcesResponse;
import android.health.connect.GetMedicalDataSourcesRequest;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthPermissionCategory;
import android.health.connect.InsertRecordsResponse;
import android.health.connect.MatchmakingRequest;
import android.health.connect.ReadRecordsRequest;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.ReadRecordsRequestUsingIds;
import android.health.connect.ReadRecordsResponse;
import android.health.connect.RecordIdFilter;
import android.health.connect.RecordTypeInfoResponse;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.TimeRangeFilter;
import android.health.connect.UpdateDataOriginPriorityOrderRequest;
import android.health.connect.accesslog.AccessLog;
import android.health.connect.changelog.ChangeLogTokenRequest;
import android.health.connect.changelog.ChangeLogTokenResponse;
import android.health.connect.changelog.ChangeLogsRequest;
import android.health.connect.changelog.ChangeLogsResponse;
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord;
import android.health.connect.datatypes.AppInfo;
import android.health.connect.datatypes.BasalBodyTemperatureRecord;
import android.health.connect.datatypes.BasalMetabolicRateRecord;
import android.health.connect.datatypes.BloodGlucoseRecord;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.BodyFatRecord;
import android.health.connect.datatypes.BodyTemperatureRecord;
import android.health.connect.datatypes.BodyWaterMassRecord;
import android.health.connect.datatypes.BoneMassRecord;
import android.health.connect.datatypes.CervicalMucusRecord;
import android.health.connect.datatypes.CyclingPedalingCadenceRecord;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.Device;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.ElevationGainedRecord;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.FloorsClimbedRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord;
import android.health.connect.datatypes.HeightRecord;
import android.health.connect.datatypes.HydrationRecord;
import android.health.connect.datatypes.IntermenstrualBleedingRecord;
import android.health.connect.datatypes.LeanBodyMassRecord;
import android.health.connect.datatypes.MedicalDataSource;
import android.health.connect.datatypes.MenstruationFlowRecord;
import android.health.connect.datatypes.MenstruationPeriodRecord;
import android.health.connect.datatypes.Metadata;
import android.health.connect.datatypes.NutritionRecord;
import android.health.connect.datatypes.OvulationTestRecord;
import android.health.connect.datatypes.OxygenSaturationRecord;
import android.health.connect.datatypes.PlannedExerciseSessionRecord;
import android.health.connect.datatypes.PowerRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.RespiratoryRateRecord;
import android.health.connect.datatypes.RestingHeartRateRecord;
import android.health.connect.datatypes.SexualActivityRecord;
import android.health.connect.datatypes.SkinTemperatureRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.SpeedRecord;
import android.health.connect.datatypes.StepsCadenceRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.SymptomRecord;
import android.health.connect.datatypes.TotalCaloriesBurnedRecord;
import android.health.connect.datatypes.Vo2MaxRecord;
import android.health.connect.datatypes.WeightRecord;
import android.health.connect.datatypes.WheelchairPushesRecord;
import android.health.connect.device.DeviceDataAdvertisement;
import android.health.connect.device.DeviceDataTypeAdvertisement;
import android.health.connect.migration.MigrationEntity;
import android.health.connect.migration.MigrationException;
import android.os.Build;
import android.os.OutcomeReceiver;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class TestUtils {

    private static final String TAG = "HCTestUtils";

    private static final int TIMEOUT_MILLIS = 20000;

    private static final Map<Integer, String> DEVICE_TYPE_TO_DISPLAY_NAME =
            Map.ofEntries(
                    entry(DEVICE_TYPE_UNKNOWN, "unknown"),
                    entry(DEVICE_TYPE_WATCH, "watch"),
                    entry(DEVICE_TYPE_PHONE, "phone"),
                    entry(DEVICE_TYPE_SCALE, "scale"),
                    entry(DEVICE_TYPE_RING, "ring"),
                    entry(DEVICE_TYPE_HEAD_MOUNTED, "head_mounted"),
                    entry(DEVICE_TYPE_FITNESS_BAND, "fitness_band"),
                    entry(DEVICE_TYPE_CHEST_STRAP, "chest_strap"),
                    entry(DEVICE_TYPE_SMART_DISPLAY, "smart_display"),
                    entry(DEVICE_TYPE_CONSUMER_MEDICAL_DEVICE, "consumer_medical_device"),
                    entry(DEVICE_TYPE_GLASSES, "glasses"),
                    entry(DEVICE_TYPE_HEARABLE, "hearable"),
                    entry(DEVICE_TYPE_FITNESS_MACHINE, "fitness_machine"),
                    entry(DEVICE_TYPE_FITNESS_EQUIPMENT, "fitness_equipment"),
                    entry(DEVICE_TYPE_PORTABLE_COMPUTER, "portable_computer"),
                    entry(DEVICE_TYPE_METER, "meter"));

    private static final Pattern MASKED_SPN_PATTERN;

    static {
        String typesRegexSegment = String.join("|", DEVICE_TYPE_TO_DISPLAY_NAME.values());

        String regex =
                String.format(
                        Locale.US,
                        "^com.android.healthconnect\\.(%s)\\.j[0-9a-f]{32}$",
                        typesRegexSegment);

        MASKED_SPN_PATTERN = Pattern.compile(regex);
    }

    private static final Pattern CANONICAL_SPN_PATTERN;

    static {
        String typesRegexSegment = String.join("|", DEVICE_TYPE_TO_DISPLAY_NAME.values());

        String regex =
                String.format(
                        Locale.US,
                        "^com.android.healthconnect\\.(%s)\\.d[0-9a-f]{32}$",
                        typesRegexSegment);

        CANONICAL_SPN_PATTERN = Pattern.compile(regex);
    }

    public static ChangeLogTokenResponse getChangeLogToken(ChangeLogTokenRequest request)
            throws InterruptedException {
        return getChangeLogToken(request, ApplicationProvider.getApplicationContext());
    }

    public static ChangeLogTokenResponse getChangeLogToken(
            ChangeLogTokenRequest request, Context context) throws InterruptedException {
        HealthConnectReceiver<ChangeLogTokenResponse> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context).getChangeLogToken(request, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static String insertRecordAndGetId(Record record) throws InterruptedException {
        return insertRecords(Collections.singletonList(record)).get(0).getMetadata().getId();
    }

    public static String insertRecordAndGetId(Record record, Context context)
            throws InterruptedException {
        return insertRecords(Collections.singletonList(record), context)
                .get(0)
                .getMetadata()
                .getId();
    }

    /**
     * Insert record to the database.
     *
     * @param record record to insert
     * @return inserted record
     */
    public static Record insertRecord(Record record) throws InterruptedException {
        return insertRecords(Collections.singletonList(record)).get(0);
    }

    /**
     * Inserts records to the database.
     *
     * @param records records to insert
     * @return inserted records
     */
    public static List<Record> insertRecords(List<? extends Record> records)
            throws InterruptedException {
        return insertRecords(records, ApplicationProvider.getApplicationContext());
    }

    /**
     * Inserts records to the database.
     *
     * @param records records to insert
     * @return inserted records
     */
    public static List<Record> insertRecords(Record... records) throws InterruptedException {
        return insertRecords(Arrays.asList(records), ApplicationProvider.getApplicationContext());
    }

    /**
     * Inserts records to the database with {@code timeoutSeconds}.
     *
     * @param records records to insert
     * @return inserted records
     */
    public static List<Record> insertRecords(List<? extends Record> records, int timeoutSeconds)
            throws InterruptedException {
        HealthConnectReceiver<InsertRecordsResponse> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(ApplicationProvider.getApplicationContext())
                .insertRecords(unmodifiableList(records), outcomeExecutor(), receiver);
        List<Record> returnedRecords = receiver.getResponse(timeoutSeconds).getRecords();
        assertThat(returnedRecords).hasSize(records.size());
        return returnedRecords;
    }

    /**
     * Inserts records to the database.
     *
     * @param records records to insert.
     * @param context a {@link Context} to obtain {@link HealthConnectManager}.
     * @return inserted records.
     */
    public static List<Record> insertRecords(List<? extends Record> records, Context context)
            throws InterruptedException {
        HealthConnectReceiver<InsertRecordsResponse> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context)
                .insertRecords(unmodifiableList(records), outcomeExecutor(), receiver);
        List<Record> returnedRecords = receiver.getResponse().getRecords();
        assertThat(returnedRecords).hasSize(records.size());
        return returnedRecords;
    }

    /**
     * Returns all records from the `records` list in their original order, but distinct by UUID.
     */
    public static <T extends Record> List<T> distinctByUuid(List<T> records) {
        return records.stream().filter(distinctByUuid()).toList();
    }

    private static Predicate<? super Record> distinctByUuid() {
        Set<String> seen = ConcurrentHashMap.newKeySet();
        return record -> seen.add(record.getMetadata().getId());
    }

    /** Updates the provided records in the database. */
    public static void updateRecords(List<? extends Record> records) throws InterruptedException {
        updateRecords(records, ApplicationProvider.getApplicationContext());
    }

    /** Synchronously updates records in HC. */
    public static void updateRecords(List<? extends Record> records, Context context)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context)
                .updateRecords(unmodifiableList(records), outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    public static ChangeLogsResponse getChangeLogs(ChangeLogsRequest changeLogsRequest)
            throws InterruptedException {
        return getChangeLogs(changeLogsRequest, ApplicationProvider.getApplicationContext());
    }

    public static ChangeLogsResponse getChangeLogs(
            ChangeLogsRequest changeLogsRequest, Context context) throws InterruptedException {
        HealthConnectReceiver<ChangeLogsResponse> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context)
                .getChangeLogs(changeLogsRequest, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    /**
     * Given {@link android.health.connect.HealthPermissions#MANAGE_HEALTH_DATA_PERMISSION}, invokes
     * {@link HealthConnectManager#aggregate} with the given {@code request}.
     */
    public static <T> AggregateRecordsResponse<T> getAggregateResponseWithManagePermission(
            AggregateRecordsRequest<T> request) throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);

        try {
            return getAggregateResponse(request);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static <T> AggregateRecordsResponse<T> getAggregateResponse(
            AggregateRecordsRequest<T> request) throws InterruptedException {
        HealthConnectReceiver<AggregateRecordsResponse<T>> receiver =
                new HealthConnectReceiver<AggregateRecordsResponse<T>>();
        getHealthConnectManager().aggregate(request, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static <T> AggregateRecordsResponse<T> getAggregateResponse(
            AggregateRecordsRequest<T> request, List<Record> recordsToInsert)
            throws InterruptedException {
        if (recordsToInsert != null) {
            insertRecords(recordsToInsert);
        }

        HealthConnectReceiver<AggregateRecordsResponse<T>> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager().aggregate(request, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static <T>
            List<AggregateRecordsGroupedByDurationResponse<T>> getAggregateResponseGroupByDuration(
                    AggregateRecordsRequest<T> request, Duration duration)
                    throws InterruptedException {
        HealthConnectReceiver<List<AggregateRecordsGroupedByDurationResponse<T>>> receiver =
                new HealthConnectReceiver<>();
        getHealthConnectManager()
                .aggregateGroupByDuration(request, duration, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static <T>
            List<AggregateRecordsGroupedByPeriodResponse<T>> getAggregateResponseGroupByPeriod(
                    AggregateRecordsRequest<T> request, Period period) throws InterruptedException {
        HealthConnectReceiver<List<AggregateRecordsGroupedByPeriodResponse<T>>> receiver =
                new HealthConnectReceiver<>();
        getHealthConnectManager()
                .aggregateGroupByPeriod(request, period, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    /**
     * Given {@link android.health.connect.HealthPermissions#MANAGE_HEALTH_DATA_PERMISSION}, invokes
     * {@link HealthConnectManager#readRecords} with the given {@code request}.
     */
    public static <T extends Record> List<T> readRecordsWithManagePermission(
            ReadRecordsRequest<T> request) throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);

        try {
            return readRecords(request);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static <T extends Record> List<T> readRecords(ReadRecordsRequest<T> request)
            throws InterruptedException {
        return getReadRecordsResponse(request).getRecords();
    }

    public static <T extends Record> List<T> readRecords(
            ReadRecordsRequest<T> request, Context context) throws InterruptedException {
        return getReadRecordsResponse(request, context).getRecords();
    }

    public static <T extends Record> ReadRecordsResponse<T> getReadRecordsResponse(
            ReadRecordsRequest<T> request) throws InterruptedException {
        return getReadRecordsResponse(request, ApplicationProvider.getApplicationContext());
    }

    public static <T extends Record> ReadRecordsResponse<T> getReadRecordsResponse(
            ReadRecordsRequest<T> request, Context context) throws InterruptedException {
        assertThat(request.getRecordType()).isNotNull();
        HealthConnectReceiver<ReadRecordsResponse<T>> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context).readRecords(request, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    /**
     * Executes {@code request} and returns the {@link ReadRecordsResponse}. Fails if no response is
     * received within {@code timeoutSeconds}.
     */
    public static <T extends Record> ReadRecordsResponse<T> getReadRecordsResponse(
            ReadRecordsRequest<T> request, int timeoutSeconds) throws InterruptedException {
        return getReadRecordsResponse(
                request, ApplicationProvider.getApplicationContext(), timeoutSeconds);
    }

    /**
     * Executes {@code request} using {@code context} and returns the {@link ReadRecordsResponse}.
     * Fails if no response is received within {@code timeoutSeconds}.
     */
    public static <T extends Record> ReadRecordsResponse<T> getReadRecordsResponse(
            ReadRecordsRequest<T> request, Context context, int timeoutSeconds)
            throws InterruptedException {
        assertThat(request.getRecordType()).isNotNull();
        HealthConnectReceiver<ReadRecordsResponse<T>> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context).readRecords(request, outcomeExecutor(), receiver);
        return receiver.getResponse(timeoutSeconds);
    }

    public static <T extends Record> void assertRecordNotFound(String uuid, Class<T> recordType)
            throws InterruptedException {
        assertThat(
                        readRecords(
                                new ReadRecordsRequestUsingIds.Builder<>(recordType)
                                        .addId(uuid)
                                        .build()))
                .isEmpty();
    }

    public static <T extends Record> void assertRecordFound(String uuid, Class<T> recordType)
            throws InterruptedException {
        assertThat(
                        readRecords(
                                new ReadRecordsRequestUsingIds.Builder<>(recordType)
                                        .addId(uuid)
                                        .build()))
                .isNotEmpty();
    }

    /** Reads all records in the DB for a given {@code recordClass}. */
    public static <T extends Record> List<T> readAllRecords(Class<T> recordClass)
            throws InterruptedException {
        List<T> records = new ArrayList<>();
        ReadRecordsResponse<T> readRecordsResponse =
                readRecordsWithPagination(
                        new ReadRecordsRequestUsingFilters.Builder<>(recordClass).build());
        while (true) {
            records.addAll(readRecordsResponse.getRecords());
            long pageToken = readRecordsResponse.getNextPageToken();
            if (pageToken == -1) {
                break;
            }
            readRecordsResponse =
                    readRecordsWithPagination(
                            new ReadRecordsRequestUsingFilters.Builder<>(recordClass)
                                    .setPageToken(pageToken)
                                    .build());
        }
        return records;
    }

    /** Counts the number of records of the given {@code recordClass} in the DB. */
    public static <T extends Record> int countAllRecords(Class<T> recordClass)
            throws InterruptedException {
        int count = 0;
        long pageToken = DEFAULT_LONG;
        do {
            ReadRecordsResponse<T> response =
                    readRecordsWithPagination(
                            new ReadRecordsRequestUsingFilters.Builder<>(recordClass)
                                    .setPageToken(pageToken)
                                    .build());
            count += response.getRecords().size();
            pageToken = response.getNextPageToken();
        } while (pageToken != DEFAULT_LONG);
        return count;
    }

    public static <T extends Record> ReadRecordsResponse<T> readRecordsWithPagination(
            ReadRecordsRequest<T> request) throws InterruptedException {
        HealthConnectReceiver<ReadRecordsResponse<T>> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager().readRecords(request, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static void setRecordRetentionPeriodInDays(int period) throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
            getHealthConnectManager()
                    .setRecordRetentionPeriodInDays(period, outcomeExecutor(), receiver);
            receiver.verifyNoExceptionOrThrow();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static void verifyDeleteRecords(DeleteUsingFiltersRequest request)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
            getHealthConnectManager().deleteRecords(request, outcomeExecutor(), receiver);
            receiver.verifyNoExceptionOrThrow(30);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Delete all data and state from Health Connect.
     *
     * <p>Note: Despite the name, this test method might not be full proof, and some state might be
     * left around. For example, this doesn't currently change any permissions. If you see any gaps,
     * modify either by adding another API call here, or to the implementation of {@link
     * HealthConnectManager#deleteAllStagedRemoteData()}.
     */
    public static void deleteAllDataFromHealthConnect() throws InterruptedException {
        // Call this first since this resets migration and B&R states, which can otherwise block
        // the other API calls.
        deleteAllStagedRemoteData();

        deleteAllFitnessData();
        deleteAllMedicalData();
    }

    /** Delete all fitness records stored in the Health Connect database. */
    public static void deleteAllFitnessData() throws InterruptedException {
        verifyDeleteRecords(new DeleteUsingFiltersRequest.Builder().build());
    }

    /**
     * Delete all health records (datasources, resources etc) stored in the Health Connect database.
     */
    public static void deleteAllMedicalData() throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<List<MedicalDataSource>> receiver = new HealthConnectReceiver<>();
            HealthConnectManager manager = getHealthConnectManager();
            manager.getMedicalDataSources(
                    new GetMedicalDataSourcesRequest.Builder().build(),
                    outcomeExecutor(),
                    receiver);
            List<MedicalDataSource> dataSources = receiver.getResponse(30);
            for (MedicalDataSource dataSource : dataSources) {
                HealthConnectReceiver<Void> callback = new HealthConnectReceiver<>();
                manager.deleteMedicalDataSourceWithData(
                        dataSource.getId(), outcomeExecutor(), callback);
                callback.verifyNoExceptionOrThrow(30);
            }
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static void verifyDeleteRecords(List<RecordIdFilter> request)
            throws InterruptedException {
        verifyDeleteRecords(request, ApplicationProvider.getApplicationContext());
    }

    public static void verifyDeleteRecords(List<RecordIdFilter> request, Context context)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager(context).deleteRecords(request, outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    public static void verifyDeleteRecords(
            Class<? extends Record> recordType, TimeInstantRangeFilter timeRangeFilter)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager()
                .deleteRecords(recordType, timeRangeFilter, outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    public static void deleteRecordsOfTypes(List<Class<? extends Record>> recordTypes)
            throws InterruptedException {
        for (Class<? extends Record> recordType : recordTypes) {
            deleteRecordsOfType(recordType);
        }
    }

    /**
     * Deletes all records of the specified types written by the test app.
     *
     * @see HealthConnectManager#deleteRecords(Class, TimeRangeFilter, Executor, OutcomeReceiver)
     */
    public static void deleteRecordsOfType(Class<? extends Record> recordType)
            throws InterruptedException {
        TimeRangeFilter allTime = new TimeInstantRangeFilter.Builder().setStartTime(EPOCH).build();
        Void unused =
                callAndGetResponse(
                        (executor, receiver) ->
                                getHealthConnectManager()
                                        .deleteRecords(recordType, allTime, executor, receiver));
    }

    /** Helper function to delete records from the DB using HealthConnectManager. */
    public static void deleteRecords(List<? extends Record> records) throws InterruptedException {
        List<RecordIdFilter> recordIdFilters =
                records.stream()
                        .map(
                                (record ->
                                        RecordIdFilter.fromId(
                                                record.getClass(), record.getMetadata().getId())))
                        .collect(Collectors.toList());
        verifyDeleteRecords(recordIdFilters);
    }

    /** Helper function to delete records from the DB, using HealthConnectManager. */
    public static void deleteRecordsByIdFilter(List<RecordIdFilter> recordIdFilters)
            throws InterruptedException {
        verifyDeleteRecords(recordIdFilters);
    }

    public static List<AccessLog> queryAccessLogs() throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<List<AccessLog>> receiver = new HealthConnectReceiver<>();
            getHealthConnectManager().queryAccessLogs(outcomeExecutor(), receiver);
            return receiver.getResponse();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static Map<Class<? extends Record>, RecordTypeInfoResponse> queryAllRecordTypesInfo()
            throws InterruptedException, NullPointerException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<Map<Class<? extends Record>, RecordTypeInfoResponse>> receiver =
                    new HealthConnectReceiver<>();
            getHealthConnectManager().queryAllRecordTypesInfo(outcomeExecutor(), receiver);
            return receiver.getResponse();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    public static List<LocalDate> getActivityDates(List<Class<? extends Record>> recordTypes)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            HealthConnectReceiver<List<LocalDate>> receiver = new HealthConnectReceiver<>();
            getHealthConnectManager().queryActivityDates(recordTypes, outcomeExecutor(), receiver);
            return receiver.getResponse();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Calls {@link HealthConnectManager#startMigration} ()} with shell permission identity. */
    public static void startMigrationWithShellPermissionIdentity() throws InterruptedException {
        callAndGetResponseWithShellPermissionIdentity(
                MigrationException.class,
                getHealthConnectManager()::startMigration,
                Manifest.permission.MIGRATE_HEALTH_CONNECT_DATA);
    }

    /** Calls {@link HealthConnectManager#writeMigrationData} with shell permission identity. */
    public static void writeMigrationDataWithShellPermissionIdentity(MigrationEntity... entities)
            throws InterruptedException {
        Void unused =
                callAndGetResponseWithShellPermissionIdentity(
                        MigrationException.class,
                        (executor, receiver) ->
                                getHealthConnectManager()
                                        .writeMigrationData(List.of(entities), executor, receiver),
                        Manifest.permission.MIGRATE_HEALTH_CONNECT_DATA);
    }

    /** Calls {@link HealthConnectManager#finishMigration} with shell permission identity. */
    public static void finishMigrationWithShellPermissionIdentity() throws InterruptedException {
        callAndGetResponseWithShellPermissionIdentity(
                MigrationException.class,
                getHealthConnectManager()::finishMigration,
                Manifest.permission.MIGRATE_HEALTH_CONNECT_DATA);
    }

    /** Calls insertMinDataMigrationSdkExtensionVersion with shell permission identity. */
    public static void insertMinDataMigrationSdkExtensionVersionWithShellPermissionIdentity(
            int version) throws InterruptedException {
        Void unused =
                callAndGetResponseWithShellPermissionIdentity(
                        MigrationException.class,
                        (executor, receiver) ->
                                getHealthConnectManager()
                                        .insertMinDataMigrationSdkExtensionVersion(
                                                version, executor, receiver),
                        Manifest.permission.MIGRATE_HEALTH_CONNECT_DATA);
    }

    public static void deleteAllStagedRemoteData() {
        deleteAllStagedRemoteData(getHealthConnectManager());
    }

    public static void deleteAllStagedRemoteData(HealthConnectManager service) {
        runWithShellPermissionIdentity(
                () ->
                        // TODO(b/241542162): Avoid reflection once TestApi can be called from CTS
                        service.getClass().getMethod("deleteAllStagedRemoteData").invoke(service),
                "android.permission.DELETE_STAGED_HEALTH_CONNECT_REMOTE_DATA");
    }

    /** Set lower rate limits for testing */
    public static boolean setLowerRateLimitsForTesting(boolean enabled) {
        HealthConnectManager service = getHealthConnectManager();
        try {
            runWithShellPermissionIdentity(
                    () ->
                            // TODO(b/241542162): Avoid reflection once TestApi can be called from
                            // CTS
                            service.getClass()
                                    .getMethod("setLowerRateLimitsForTesting", boolean.class)
                                    .invoke(service, enabled),
                    "android.permission.DELETE_STAGED_HEALTH_CONNECT_REMOTE_DATA");
            return true;
        } catch (RuntimeException e) {
            // Old versions of the module don't have this API.
            Log.e(TAG, "Couldn't override quota for testing", e);
            return false;
        }
    }

    public static int getHealthConnectDataMigrationState() throws InterruptedException {
        return callAndGetResponseWithShellPermissionIdentity(
                        getHealthConnectManager()::getHealthConnectDataState,
                        MANAGE_HEALTH_DATA_PERMISSION)
                .getDataMigrationState();
    }

    public static int getHealthConnectDataRestoreState() throws InterruptedException {
        return callAndGetResponseWithShellPermissionIdentity(
                        getHealthConnectManager()::getHealthConnectDataState,
                        MANAGE_HEALTH_DATA_PERMISSION)
                .getDataRestoreState();
    }

    /** Forces the restore merge job to run and blocks until complete. */
    public static void triggerMergeAndWaitForCompletion() throws Exception {
        // 1. Wait for the restore to be pending (staging started/done)
        eventually(
                () ->
                        assertThat(getHealthConnectDataRestoreState())
                                .isEqualTo(RESTORE_STATE_PENDING),
                TIMEOUT_MILLIS);

        // 2. Wait for the job to be scheduled in the JobScheduler, then force run it.
        eventually(
                () -> {
                    assertThat(JobUtils.isJobScheduled("BACKUP_RESTORE_JOBS_NAMESPACE")).isTrue();
                    JobUtils.runJobIfScheduled("BACKUP_RESTORE_JOBS_NAMESPACE");
                },
                TIMEOUT_MILLIS);

        // 3. Wait for the restore state to go back to IDLE (meaning merge is done)
        eventually(
                () -> assertThat(getHealthConnectDataRestoreState()).isEqualTo(RESTORE_STATE_IDLE),
                TIMEOUT_MILLIS);
    }

    public static List<AppInfo> getApplicationInfo() throws InterruptedException {
        HealthConnectReceiver<ApplicationInfoResponse> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager().getContributorApplicationsInfo(outcomeExecutor(), receiver);
        return receiver.getResponse().getApplicationInfoList();
    }

    public static <T extends Record> T getRecordById(List<T> list, String id) {
        for (T record : list) {
            if (record.getMetadata().getId().equals(id)) {
                return record;
            }
        }

        throw new AssertionError("Record not found with id: " + id);
    }

    public static void populateAndResetExpectedResponseMap(
            HashMap<Class<? extends Record>, RecordTypeInfoTestResponse> expectedResponseMap) {
        expectedResponseMap.put(
                ElevationGainedRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.ELEVATION_GAINED, new ArrayList<>()));
        expectedResponseMap.put(
                OvulationTestRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING,
                        HealthPermissionCategory.OVULATION_TEST,
                        new ArrayList<>()));
        expectedResponseMap.put(
                DistanceRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.DISTANCE, new ArrayList<>()));
        expectedResponseMap.put(
                SpeedRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.SPEED, new ArrayList<>()));

        expectedResponseMap.put(
                Vo2MaxRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.VO2_MAX, new ArrayList<>()));
        expectedResponseMap.put(
                OxygenSaturationRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.OXYGEN_SATURATION, new ArrayList<>()));
        expectedResponseMap.put(
                TotalCaloriesBurnedRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY,
                        HealthPermissionCategory.TOTAL_CALORIES_BURNED,
                        new ArrayList<>()));
        expectedResponseMap.put(
                HydrationRecord.class,
                new RecordTypeInfoTestResponse(
                        NUTRITION, HealthPermissionCategory.HYDRATION, new ArrayList<>()));
        expectedResponseMap.put(
                StepsRecord.class,
                new RecordTypeInfoTestResponse(ACTIVITY, STEPS, new ArrayList<>()));
        expectedResponseMap.put(
                CervicalMucusRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING,
                        HealthPermissionCategory.CERVICAL_MUCUS,
                        new ArrayList<>()));
        expectedResponseMap.put(
                ExerciseSessionRecord.class,
                new RecordTypeInfoTestResponse(ACTIVITY, EXERCISE, new ArrayList<>()));
        expectedResponseMap.put(
                HeartRateRecord.class,
                new RecordTypeInfoTestResponse(VITALS, HEART_RATE, new ArrayList<>()));
        expectedResponseMap.put(
                RespiratoryRateRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.RESPIRATORY_RATE, new ArrayList<>()));
        expectedResponseMap.put(
                BasalBodyTemperatureRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS,
                        HealthPermissionCategory.BASAL_BODY_TEMPERATURE,
                        new ArrayList<>()));
        expectedResponseMap.put(
                WheelchairPushesRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.WHEELCHAIR_PUSHES, new ArrayList<>()));
        expectedResponseMap.put(
                PowerRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.POWER, new ArrayList<>()));
        expectedResponseMap.put(
                BodyWaterMassRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS,
                        HealthPermissionCategory.BODY_WATER_MASS,
                        new ArrayList<>()));
        expectedResponseMap.put(
                WeightRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS, HealthPermissionCategory.WEIGHT, new ArrayList<>()));
        expectedResponseMap.put(
                BoneMassRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS, HealthPermissionCategory.BONE_MASS, new ArrayList<>()));
        expectedResponseMap.put(
                RestingHeartRateRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.RESTING_HEART_RATE, new ArrayList<>()));
        expectedResponseMap.put(
                SkinTemperatureRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.SKIN_TEMPERATURE, new ArrayList<>()));
        expectedResponseMap.put(
                ActiveCaloriesBurnedRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY,
                        HealthPermissionCategory.ACTIVE_CALORIES_BURNED,
                        new ArrayList<>()));
        expectedResponseMap.put(
                BodyFatRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS, HealthPermissionCategory.BODY_FAT, new ArrayList<>()));
        expectedResponseMap.put(
                BodyTemperatureRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.BODY_TEMPERATURE, new ArrayList<>()));
        expectedResponseMap.put(
                NutritionRecord.class,
                new RecordTypeInfoTestResponse(
                        NUTRITION, HealthPermissionCategory.NUTRITION, new ArrayList<>()));
        expectedResponseMap.put(
                LeanBodyMassRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS,
                        HealthPermissionCategory.LEAN_BODY_MASS,
                        new ArrayList<>()));
        expectedResponseMap.put(
                HeartRateVariabilityRmssdRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS,
                        HealthPermissionCategory.HEART_RATE_VARIABILITY,
                        new ArrayList<>()));
        expectedResponseMap.put(
                MenstruationFlowRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING, HealthPermissionCategory.MENSTRUATION, new ArrayList<>()));
        expectedResponseMap.put(
                BloodGlucoseRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.BLOOD_GLUCOSE, new ArrayList<>()));
        expectedResponseMap.put(
                BloodPressureRecord.class,
                new RecordTypeInfoTestResponse(
                        VITALS, HealthPermissionCategory.BLOOD_PRESSURE, new ArrayList<>()));
        expectedResponseMap.put(
                CyclingPedalingCadenceRecord.class,
                new RecordTypeInfoTestResponse(ACTIVITY, EXERCISE, new ArrayList<>()));
        expectedResponseMap.put(
                IntermenstrualBleedingRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING,
                        HealthPermissionCategory.INTERMENSTRUAL_BLEEDING,
                        new ArrayList<>()));
        expectedResponseMap.put(
                FloorsClimbedRecord.class,
                new RecordTypeInfoTestResponse(
                        ACTIVITY, HealthPermissionCategory.FLOORS_CLIMBED, new ArrayList<>()));
        expectedResponseMap.put(
                StepsCadenceRecord.class,
                new RecordTypeInfoTestResponse(ACTIVITY, STEPS, new ArrayList<>()));
        expectedResponseMap.put(
                HeightRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS, HealthPermissionCategory.HEIGHT, new ArrayList<>()));
        expectedResponseMap.put(
                SexualActivityRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING,
                        HealthPermissionCategory.SEXUAL_ACTIVITY,
                        new ArrayList<>()));
        expectedResponseMap.put(
                MenstruationPeriodRecord.class,
                new RecordTypeInfoTestResponse(
                        CYCLE_TRACKING, HealthPermissionCategory.MENSTRUATION, new ArrayList<>()));
        expectedResponseMap.put(
                SleepSessionRecord.class,
                new RecordTypeInfoTestResponse(
                        SLEEP, HealthPermissionCategory.SLEEP, new ArrayList<>()));
        expectedResponseMap.put(
                BasalMetabolicRateRecord.class,
                new RecordTypeInfoTestResponse(
                        BODY_MEASUREMENTS, BASAL_METABOLIC_RATE, new ArrayList<>()));
        expectedResponseMap.put(
                PlannedExerciseSessionRecord.class,
                new RecordTypeInfoTestResponse(ACTIVITY, PLANNED_EXERCISE, new ArrayList<>()));
    }

    public static FetchDataOriginsPriorityOrderResponse fetchDataOriginsPriorityOrder(
            int dataCategory) throws InterruptedException {
        HealthConnectReceiver<FetchDataOriginsPriorityOrderResponse> receiver =
                new HealthConnectReceiver<>();
        getHealthConnectManager()
                .fetchDataOriginsPriorityOrder(dataCategory, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    public static void updateDataOriginPriorityOrder(UpdateDataOriginPriorityOrderRequest request)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        getHealthConnectManager()
                .updateDataOriginPriorityOrder(request, outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    @NonNull
    public static HealthConnectManager getHealthConnectManager() {
        return getHealthConnectManager(ApplicationProvider.getApplicationContext());
    }

    @NonNull
    public static HealthConnectManager getHealthConnectManager(Context context) {
        return requireNonNull(context.getSystemService(HealthConnectManager.class));
    }

    /** Sets up the priority list for aggregation tests. */
    public static void setupAggregation(String packageName, int dataCategory) {
        try {
            setupAggregation(List.of(packageName), dataCategory);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Sets up the priority list for aggregation tests.
     *
     * <p>This is mainly used to setup priority list for a test app, so a test can read aggregation
     * of data inserted by a test app. It would be nicer if this method take an instance of a test
     * app such as {@code TestAppProxy}, however, it would requires this TestUtils class depends on
     * the dependency where the TestAppProxy comes from, which then would create a dependency cycle
     * because TestAppProxy's dependency is already using this TestUtils class.
     */
    public static void setupAggregation(List<String> packageNames, int dataCategory)
            throws Exception {
        // Add the packageNames inserting the records to the priority list manually
        // Since CTS tests get their permissions granted at install time and skip
        // the Health Connect APIs that would otherwise add the packageName to the priority list
        updatePriorityWithManageHealthDataPermission(dataCategory, packageNames);
        FetchDataOriginsPriorityOrderResponse newPriority =
                getPriorityWithManageHealthDataPermission(dataCategory);
        List<String> newPriorityString =
                newPriority.getDataOriginsPriorityOrder().stream()
                        .map(DataOrigin::getPackageName)
                        .toList();

        assertThat(newPriorityString).isEqualTo(packageNames);
    }

    /** Updates the priority list after getting the MANAGE_HEALTH_DATA permission. */
    public static void updatePriorityWithManageHealthDataPermission(
            int permissionCategory, List<String> packageNames) throws InterruptedException {
        UiAutomation uiAutomation =
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation();

        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        try {
            updatePriority(permissionCategory, packageNames);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Updates the priority list without getting the MANAGE_HEALTH_DATA permission. */
    public static void updatePriority(int permissionCategory, List<String> packageNames)
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectManager service = context.getSystemService(HealthConnectManager.class);
        assertThat(service).isNotNull();

        List<DataOrigin> dataOrigins =
                packageNames.stream()
                        .map(
                                (packageName) ->
                                        new DataOrigin.Builder()
                                                .setPackageName(packageName)
                                                .build())
                        .collect(Collectors.toList());

        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        UpdateDataOriginPriorityOrderRequest updateDataOriginPriorityOrderRequest =
                new UpdateDataOriginPriorityOrderRequest(dataOrigins, permissionCategory);
        service.updateDataOriginPriorityOrder(
                updateDataOriginPriorityOrderRequest, outcomeExecutor(), receiver);

        assertThat(updateDataOriginPriorityOrderRequest.getDataCategory())
                .isEqualTo(permissionCategory);
        assertThat(updateDataOriginPriorityOrderRequest.getDataOriginInOrder()).isNotNull();
        receiver.verifyNoExceptionOrThrow(3);
    }

    /** Gets the contributor applications list after getting the MANAGE_HEALTH_DATA permission. */
    public static List<AppInfo> getContributorApplicationsInfo() throws InterruptedException {
        UiAutomation uiAutomation =
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation();

        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        HealthConnectReceiver<ApplicationInfoResponse> receiver = new HealthConnectReceiver<>();

        try {
            getHealthConnectManager().getContributorApplicationsInfo(outcomeExecutor(), receiver);
            receiver.verifyNoExceptionOrThrow();

        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }

        return receiver.getResponse().getApplicationInfoList();
    }

    /** returns true if the current device has hardware to count steps. */
    public static boolean hasPedometer() {
        Context context = ApplicationProvider.getApplicationContext();
        SensorManager sensorManager = context.getSystemService(SensorManager.class);
        if (sensorManager == null) {
            return false;
        }
        return sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null;
    }

    /** Gets the priority list after getting the MANAGE_HEALTH_DATA permission. */
    public static FetchDataOriginsPriorityOrderResponse getPriorityWithManageHealthDataPermission(
            int permissionCategory) throws InterruptedException {
        UiAutomation uiAutomation =
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation();

        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);
        FetchDataOriginsPriorityOrderResponse response;

        try {
            response = getPriority(permissionCategory);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }

        return response;
    }

    /** Gets the priority list without requesting the MANAGE_HEALTH_DATA permission. */
    public static FetchDataOriginsPriorityOrderResponse getPriority(int permissionCategory)
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectManager service = context.getSystemService(HealthConnectManager.class);
        assertThat(service).isNotNull();

        HealthConnectReceiver<FetchDataOriginsPriorityOrderResponse> receiver =
                new HealthConnectReceiver<>();
        service.fetchDataOriginsPriorityOrder(permissionCategory, outcomeExecutor(), receiver);
        return receiver.getResponse();
    }

    /** Zips given id and records lists to create a list of {@link RecordIdFilter}. */
    public static List<RecordIdFilter> getRecordIdFilters(
            List<String> recordIds, List<Record> records) {
        return IntStream.range(0, recordIds.size())
                .mapToObj(
                        i -> {
                            Class<? extends Record> recordClass = records.get(i).getClass();
                            String id = recordIds.get(i);
                            return RecordIdFilter.fromId(recordClass, id);
                        })
                .toList();
    }

    /** Creates an {@link Instant} representing the given local time yesterday at UTC. */
    public static Instant yesterdayAt(String localTime) {
        return LocalTime.parse(localTime)
                .atDate(LocalDate.now().minusDays(1))
                .toInstant(ZoneOffset.UTC);
    }

    /** Extracts and returns ids of the provided records. */
    public static List<String> getRecordIds(List<? extends Record> records) {
        return records.stream().map(Record::getMetadata).map(Metadata::getId).toList();
    }

    /**
     * Creates a {@link ReadRecordsRequestUsingFilters} with the filters being a {@code clazz} and a
     * list of package names.
     */
    public static <T extends Record>
            ReadRecordsRequestUsingFilters<T> createReadRecordsRequestUsingFilters(
                    Class<T> clazz, Collection<String> packageNameFilters) {
        ReadRecordsRequestUsingFilters.Builder<T> builder =
                new ReadRecordsRequestUsingFilters.Builder<>(clazz);
        for (String packageName : packageNameFilters) {
            builder.addDataOrigins(getDataOrigin(packageName));
        }
        return builder.build();
    }

    /** Creates an {@link Intent} to launch the matching apps flow. */
    public static Intent createMatchmakingIntent(Set<Class<? extends Record>> recordTypes) {
        MatchmakingRequest request =
                new MatchmakingRequest.Builder().addRecordTypes(recordTypes).build();
        return getHealthConnectManager().createMatchmakingIntent(request);
    }

    /** Creates an {@link Intent} to launch the matching apps flow. */
    public static Intent createMatchmakingIntent(
            Set<Class<? extends Record>> recordTypes,
            Set<String> includedDataSources,
            Set<String> excludedDataSources) {
        if (!includedDataSources.isEmpty() && !excludedDataSources.isEmpty()) {
            throw new IllegalStateException("Cannot set both included and excluded data sources");
        }

        Set<DataOrigin> finalIncludedDataSources =
                includedDataSources.stream()
                        .map(pn -> new DataOrigin.Builder().setPackageName(pn).build())
                        .collect(Collectors.toSet());
        Set<DataOrigin> finalExcludedDataSources =
                excludedDataSources.stream()
                        .map(pn -> new DataOrigin.Builder().setPackageName(pn).build())
                        .collect(Collectors.toSet());
        MatchmakingRequest request =
                new MatchmakingRequest.Builder()
                        .addRecordTypes(recordTypes)
                        .setIncludedDataSources(finalIncludedDataSources)
                        .setExcludedDataSources(finalExcludedDataSources)
                        .build();
        return getHealthConnectManager().createMatchmakingIntent(request);
    }

    /** Copies record ids from the one list to another in order. Workaround for b/328228842. */
    // TODO(b/328228842): Avoid using reflection once we have Builder(Record) constructors
    public static void copyRecordIdsViaReflection(
            List<? extends Record> from, List<? extends Record> to) {
        assertThat(from).hasSize(to.size());

        for (int i = 0; i < from.size(); i++) {
            copyRecordIdViaReflection(from.get(i), to.get(i));
        }
    }

    /**
     * Sets value for a field using reflection. This can be used to set fields for immutable class.
     *
     * <p>This method recursively looks for the field in the object's class and its superclasses.
     */
    public static void setFieldValueUsingReflection(Object object, String fieldName, Object value)
            throws NoSuchFieldException, IllegalAccessException {
        Field field = findFieldUsingReflection(object.getClass(), fieldName);
        field.setAccessible(true);
        field.set(object, value);
    }

    /** Calls {@link HealthConnectManager#getCurrentDeviceId} with shell permission identity. */
    public static String[] getDeviceDataProviderPermissions() {
        if (Build.VERSION.SDK_INT >= 37) {
            return new String[] {PROVIDE_HEALTH_CONNECT_DEVICE_DATA};
        }
        return new String[] {MANAGE_HEALTH_DATA_PERMISSION};
    }

    public static String getCurrentDeviceId() throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());
        String response;

        try {
            response = getHealthConnectManager().getCurrentDeviceId();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
        return response;
    }

    /**
     * Returns whether the given String is a Masked Synthetic Package Name, meaning if it's a device
     * identifier for or from an external caller.
     */
    public static boolean isMaskedSyntheticPackageName(String input) {
        return MASKED_SPN_PATTERN.matcher(input).matches();
    }

    /**
     * Returns whether the given String is a canonical Synthetic Package Name, meaning if it's a
     * device identifier that's used internally only. This should always be false for the CTS side,
     * as the identifier must not be leaked to clients, see go/hc-masking.
     */
    public static boolean isCanonicalSyntheticPackageName(String input) {
        return CANONICAL_SPN_PATTERN.matcher(input).matches();
    }

    /**
     * Calls {@link #advertiseDeviceDataSources} for the provided {#code dataType} and default phone
     * device with the provided {@code deviceId}.
     */
    @SuppressLint("MissingPermission")
    public static void advertiseDevice(String deviceId, Class<? extends Record> dataType)
            throws InterruptedException {
        Device device = buildDevice();
        advertiseDevice(deviceId, device, dataType);
    }

    /**
     * Calls {@link #advertiseDeviceDataSources} for the provided {#code dataType}, {@code device}
     * and {@code deviceId}.
     */
    @SuppressLint("MissingPermission")
    public static void advertiseDevice(
            String deviceId, Device device, Class<? extends Record> dataType)
            throws InterruptedException {
        DeviceDataTypeAdvertisement.Builder builder =
                new DeviceDataTypeAdvertisement.Builder(dataType);
        if (SymptomRecord.class.isAssignableFrom(dataType)) {
            builder.setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH);
        }
        Set<DeviceDataTypeAdvertisement> deviceDataTypeAdvertisements = Set.of(builder.build());
        advertiseDevice(deviceId, device, deviceDataTypeAdvertisements);
    }

    /**
     * Calls {@link #advertiseDeviceDataSources} for the provided {#code
     * deviceDataTypeAdvertisements}, {@code device} and {@code deviceId}.
     */
    @SuppressLint("MissingPermission")
    public static void advertiseDevice(
            String deviceId,
            Device device,
            Set<DeviceDataTypeAdvertisement> deviceDataTypeAdvertisements)
            throws InterruptedException {
        DeviceDataAdvertisement advertisement =
                new DeviceDataAdvertisement(device, deviceId, deviceDataTypeAdvertisements);
        HealthConnectReceiver<Void> advertiseReceiver = new HealthConnectReceiver<>();

        advertiseDeviceDataSources(Set.of(advertisement), outcomeExecutor(), advertiseReceiver);
    }

    /**
     * Calls {@link #advertiseDeviceDataSources} for the provided device IDs, creating
     * advertisements for {@link StepsRecord} for each device.
     */
    @SuppressLint("MissingPermission")
    public static void advertiseDevices(Set<String> deviceIds) throws InterruptedException {
        Device device = buildDevice();
        Set<DeviceDataAdvertisement> advertisements =
                deviceIds.stream()
                        .map(
                                deviceId -> {
                                    Set<DeviceDataTypeAdvertisement> dataTypes =
                                            Set.of(
                                                    new DeviceDataTypeAdvertisement.Builder(
                                                                    StepsRecord.class)
                                                            .setAvailable(true)
                                                            .build());
                                    return new DeviceDataAdvertisement(device, deviceId, dataTypes);
                                })
                        .collect(Collectors.toSet());

        HealthConnectReceiver<Void> advertiseReceiver = new HealthConnectReceiver<>();
        advertiseDeviceDataSources(advertisements, outcomeExecutor(), advertiseReceiver);
    }

    /**
     * Calls {@link HealthConnectManager#advertiseDeviceDataSources} with shell permission identity
     * and device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static void advertiseDeviceDataSources(
            Set<DeviceDataAdvertisement> advertisement,
            Executor executor,
            TestOutcomeReceiver<Void, HealthConnectException> callback)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager().advertiseDeviceDataSources(advertisement, executor, callback);
            callback.awaitUnchecked();
            callback.verifyNoExceptionOrThrow();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#insertDeviceRecords} with shell permission identity and
     * device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static void insertDeviceRecords(
            String deviceId,
            List<Record> records,
            Executor executor,
            TestOutcomeReceiver<InsertRecordsResponse, HealthConnectException> callback)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager().insertDeviceRecords(deviceId, records, executor, callback);
            callback.awaitUnchecked();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#insertDeviceRecords} with shell permission identity and
     * device data provider permissions in the default application context.
     */
    public static List<Record> insertDeviceRecords(String deviceId, List<? extends Record> records)
            throws InterruptedException {
        HealthConnectReceiver<InsertRecordsResponse> receiver = new HealthConnectReceiver<>();
        insertDeviceRecords(deviceId, unmodifiableList(records), outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
        List<Record> returnedRecords = receiver.getResponse().getRecords();
        assertThat(returnedRecords).hasSize(records.size());
        return returnedRecords;
    }

    /**
     * Calls {@link HealthConnectManager#updateDeviceRecords} with shell permission identity and
     * device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static void updateDeviceRecords(
            String deviceId,
            List<Record> records,
            Executor executor,
            TestOutcomeReceiver<Void, HealthConnectException> callback)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager().updateDeviceRecords(deviceId, records, executor, callback);
            callback.awaitUnchecked();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#updateDeviceRecords} with shell permission identity and
     * device data provider permissions in the default application context.
     */
    public static void updateDeviceRecords(String deviceId, List<? extends Record> records)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        updateDeviceRecords(deviceId, unmodifiableList(records), outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    /**
     * Calls {@link HealthConnectManager#deleteDeviceRecords} with shell permission identity and
     * device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static void deleteDeviceRecords(
            String deviceId,
            Class<? extends Record> recordType,
            TimeRangeFilter timeRangeFilter,
            Executor executor,
            TestOutcomeReceiver<Void, HealthConnectException> callback)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager()
                    .deleteDeviceRecords(deviceId, recordType, timeRangeFilter, executor, callback);
            callback.awaitUnchecked();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#deleteDeviceRecords} with shell permission identity and
     * device data provider permissions in the default application context.
     */
    public static void deleteDeviceRecords(
            String deviceId, Class<? extends Record> recordType, TimeRangeFilter timeRangeFilter)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        deleteDeviceRecords(deviceId, recordType, timeRangeFilter, outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    /**
     * Calls {@link HealthConnectManager#deleteDeviceRecords} with shell permission identity and
     * device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static void deleteDeviceRecords(
            String deviceId,
            List<RecordIdFilter> recordIds,
            Executor executor,
            TestOutcomeReceiver<Void, HealthConnectException> callback)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager().deleteDeviceRecords(deviceId, recordIds, executor, callback);
            callback.awaitUnchecked();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#deleteDeviceRecords} with shell permission identity and
     * device data provider permissions in the default application context.
     */
    public static void deleteDeviceRecords(String deviceId, List<RecordIdFilter> recordIds)
            throws InterruptedException {
        HealthConnectReceiver<Void> receiver = new HealthConnectReceiver<>();
        deleteDeviceRecords(deviceId, recordIds, outcomeExecutor(), receiver);
        receiver.verifyNoExceptionOrThrow();
    }

    /**
     * Reads a list of records for the specified request. This method utilizes the default
     * application context to retrieve the records.
     */
    public static <T extends Record> List<T> readDeviceRecords(ReadRecordsRequest<T> request)
            throws InterruptedException {
        return getReadDeviceRecordsResponse(request).getRecords();
    }

    /**
     * Reads a list of records for the specified request using the provided Android context. This
     * allows for context-specific configurations when retrieving device records.
     */
    public static <T extends Record> List<T> readDeviceRecords(
            ReadRecordsRequest<T> request, Context context) throws InterruptedException {
        return getReadDeviceRecordsResponse(request, context).getRecords();
    }

    /**
     * Retrieves the full response object containing records for the specified request. This method
     * defaults to using the context provided by {@link
     * ApplicationProvider#getApplicationContext()}.
     */
    public static <T extends Record> ReadRecordsResponse<T> getReadDeviceRecordsResponse(
            ReadRecordsRequest<T> request) throws InterruptedException {
        return getReadDeviceRecordsResponse(request, ApplicationProvider.getApplicationContext());
    }

    /**
     * Retrieves the full response object containing records for the specified request. This allows
     * for context-specific configurations when retrieving device records.
     */
    @SuppressLint("MissingPermission")
    public static <T extends Record> ReadRecordsResponse<T> getReadDeviceRecordsResponse(
            ReadRecordsRequest<T> request, Context context) throws InterruptedException {
        assertThat(request.getRecordType()).isNotNull();
        HealthConnectReceiver<ReadRecordsResponse<T>> receiver = new HealthConnectReceiver<>();

        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            getHealthConnectManager(context)
                    .readDeviceRecords(request, outcomeExecutor(), receiver);
            receiver.awaitUnchecked();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }

        return receiver.getResponse();
    }

    /**
     * Calls {@link HealthConnectManager#getDeviceDataSourceInfos} with shell permission identity
     * and device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static List<DeviceDataSourceInfo> getDeviceDataSourceInfos()
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(MANAGE_HEALTH_DATA_PERMISSION);

        try {
            HealthConnectReceiver<List<DeviceDataSourceInfo>> receiver =
                    new HealthConnectReceiver<>();
            getHealthConnectManager().getDeviceDataSourceInfos(outcomeExecutor(), receiver);
            return receiver.getResponse();
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Calls {@link HealthConnectManager#hasUserEnabledTracking} with shell permission identity and
     * device data provider permissions.
     */
    @SuppressLint("MissingPermission")
    public static boolean hasUserEnabledTracking(Class<? extends Record> recordType)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(getDeviceDataProviderPermissions());

        try {
            return getHealthConnectManager().hasUserEnabledTracking(recordType);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Runs the provided lambda after first adopting the specified shell permission. */
    public static void verifyGetDeviceDataSourcesWithPermission(
            String permission, Consumer<List<DeviceDataSource>> assertions)
            throws InterruptedException {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(permission);
        try {
            List<DeviceDataSource> dataSources =
                    HealthConnectReceiver.<GetDeviceDataSourcesResponse>callAndGetResponse(
                                    (executor, resReceiver) ->
                                            getHealthConnectManager()
                                                    .getDeviceDataSources(executor, resReceiver))
                            .getDeviceDataSources();
            assertions.accept(dataSources);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /** Runs the provided lambda after first adopting the specified shell permission. */
    public static void verifyGetCurrentDeviceDataSourceWithPermission(
            Consumer<DeviceDataSource> assertions, String... permissions)
            throws InterruptedException {
        HealthConnectReceiver<DeviceDataSource> receiver = new HealthConnectReceiver<>();
        getCurrentDeviceDataSource(outcomeExecutor(), receiver, permissions);
        receiver.verifyNoExceptionOrThrow();
        assertions.accept(receiver.getResponse());
    }

    /**
     * Calls {@link HealthConnectManager#getCurrentDeviceDataSource} with shell permission identity.
     */
    @SuppressLint("MissingPermission")
    public static void getCurrentDeviceDataSource(
            Executor executor,
            TestOutcomeReceiver<DeviceDataSource, HealthConnectException> callback,
            String... permissions)
            throws InterruptedException {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(permissions);

        try {
            getHealthConnectManager().getCurrentDeviceDataSource(executor, callback);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    private static Field findFieldUsingReflection(Class<?> type, String fieldName) {
        try {
            return type.getDeclaredField(fieldName);
        } catch (NoSuchFieldException e) {
            // If field isn't present, recursively look for it in the class's superclass.
            Class<?> superClass = type.getSuperclass();
            if (superClass != null) {
                return findFieldUsingReflection(superClass, fieldName);
            }
        }
        throw new IllegalArgumentException("Could not find field " + fieldName);
    }

    // TODO(b/328228842): Avoid using reflection once we have Builder(Record) constructors
    private static void copyRecordIdViaReflection(Record from, Record to) {
        setRecordIdViaReflection(to.getMetadata(), from.getMetadata().getId());
    }

    // TODO(b/328228842): Avoid using reflection once we have Builder(Record) constructors
    private static void setRecordIdViaReflection(Metadata metadata, String id) {
        try {
            Field field = Metadata.class.getDeclaredField("mId");
            boolean isAccessible = field.isAccessible();
            field.setAccessible(true);
            field.set(metadata, id);
            field.setAccessible(isAccessible);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static class RecordTypeInfoTestResponse {
        private final int mRecordTypePermission;
        private final ArrayList<String> mContributingPackages;
        private final int mRecordTypeCategory;

        RecordTypeInfoTestResponse(
                int recordTypeCategory,
                int recordTypePermission,
                ArrayList<String> contributingPackages) {
            mRecordTypeCategory = recordTypeCategory;
            mRecordTypePermission = recordTypePermission;
            mContributingPackages = contributingPackages;
        }

        public int getRecordTypeCategory() {
            return mRecordTypeCategory;
        }

        public int getRecordTypePermission() {
            return mRecordTypePermission;
        }

        public ArrayList<String> getContributingPackages() {
            return mContributingPackages;
        }
    }
}
