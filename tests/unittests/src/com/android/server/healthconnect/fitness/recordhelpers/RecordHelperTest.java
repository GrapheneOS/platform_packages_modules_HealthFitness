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

package com.android.server.healthconnect.fitness.recordhelpers;

import static android.health.connect.Constants.MAXIMUM_ALLOWED_CURSOR_COUNT;
import static android.health.connect.PageTokenWrapper.EMPTY_PAGE_TOKEN;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildBloodPressureRecord;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildStepsRecord;

import static com.android.server.healthconnect.fitness.recordhelpers.BloodPressureRecordHelper.BLOOD_PRESSURE_RECORD_TABLE_NAME;
import static com.android.server.healthconnect.fitness.recordhelpers.StepsRecordHelper.STEPS_TABLE_NAME;
import static com.android.server.healthconnect.storage.utils.WhereClauses.LogicalOperator.AND;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;

import android.content.Context;
import android.database.Cursor;
import android.health.connect.PageTokenWrapper;
import android.health.connect.ReadRecordsRequestUsingFilters;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.aidl.ReadRecordsRequestParcel;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.BloodPressureRecordInternal;
import android.health.connect.internal.datatypes.RecordInternal;
import android.health.connect.internal.datatypes.StepsRecordInternal;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.util.Pair;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.fitness.RecordReadTableRequest;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.ReadTableRequest;
import com.android.server.healthconnect.storage.utils.OrderByClause;
import com.android.server.healthconnect.storage.utils.WhereClauses;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class RecordHelperTest {
    private static final String TEST_PACKAGE_NAME = "package.name";

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    private FitnessTestUtils mFitnessTestUtils;

    private TransactionManager mTransactionManager;
    private DeviceInfoHelper mDeviceInfoHelper;
    private AppInfoHelper mAppInfoHelper;

    @Before
    public void setup() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectInjector healthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setFirstGrantTimeManager(mock(FirstGrantTimeManager.class))
                        .setHealthPermissionIntentAppsTracker(
                                mock(HealthPermissionIntentAppsTracker.class))
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mTransactionManager = healthConnectInjector.getTransactionManager();
        mDeviceInfoHelper = healthConnectInjector.getDeviceInfoHelper();
        mAppInfoHelper = healthConnectInjector.getAppInfoHelper();

        mFitnessTestUtils = new FitnessTestUtils(healthConnectInjector);
        mFitnessTestUtils.insertApp(TEST_PACKAGE_NAME);
    }

    @Test
    public void getInternalRecords_insertThenRead_recordReturned() {
        RecordHelper<?> helper = new StepsRecordHelper();
        String uid =
                mFitnessTestUtils
                        .insertRecords(TEST_PACKAGE_NAME, buildStepsRecord(4000, 5000, 100))
                        .get(0);
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            List<RecordInternal<?>> records =
                    helper.getInternalRecords(cursor, mDeviceInfoHelper, mAppInfoHelper);
            assertThat(records).hasSize(1);

            StepsRecordInternal record = (StepsRecordInternal) records.get(0);
            assertThat(record.getUuid()).isEqualTo(UUID.fromString(uid));
            assertThat(record.getStartTimeInMillis()).isEqualTo(4000);
            assertThat(record.getEndTimeInMillis()).isEqualTo(5000);
            assertThat(record.getCount()).isEqualTo(100);
        }
    }

    @Test
    public void getInternalRecords_requestSizeMoreThanRecordNumber_recordsReturned() {
        RecordHelper<?> helper = new StepsRecordHelper();
        String uid =
                mFitnessTestUtils
                        .insertRecords(TEST_PACKAGE_NAME, buildStepsRecord(4000, 5000, 100))
                        .get(0);
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            assertThat(cursor.getCount()).isEqualTo(1);
            List<RecordInternal<?>> records =
                    helper.getInternalRecords(cursor, mDeviceInfoHelper, mAppInfoHelper);
            assertThat(records).hasSize(1);
            assertThat(records.get(0).getUuid()).isEqualTo(UUID.fromString(uid));
        }
    }

    @Test
    public void getInternalRecords_cursorHasTooManyData_throws() {
        RecordHelper<?> helper = new StepsRecordHelper();
        int startTime = 9527;
        List<RecordInternal<?>> records = new ArrayList<>(MAXIMUM_ALLOWED_CURSOR_COUNT + 1);
        for (int i = 0; i <= MAXIMUM_ALLOWED_CURSOR_COUNT; i++) {
            records.add(buildStepsRecord(startTime + i, startTime + i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME, records);

        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            Throwable thrown =
                    assertThrows(
                            IllegalArgumentException.class,
                            () ->
                                    helper.getInternalRecords(
                                            cursor, mDeviceInfoHelper, mAppInfoHelper));
            assertThat(thrown.getMessage()).contains("Too many records in the cursor.");
        }
    }

    @Test
    public void getNextInternalRecordsPageAndToken_zeroOffsetDesc_correctResults() {
        RecordHelper<?> helper = new StepsRecordHelper();
        int pageSize = 1;
        boolean isAscending = false;
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                buildStepsRecord(
                        "client.id1",
                        /* startTimeMillis= */ 4000,
                        /* endTimeMillis= */ 4500,
                        /* stepsCount= */ 1000),
                buildStepsRecord(
                        "client.id2",
                        /* startTimeMillis= */ 6000,
                        /* endTimeMillis= */ 7000,
                        /* stepsCount= */ 500));

        long expectedTimestamp = 4000L;
        int expectedOffset = 0;
        PageTokenWrapper expectedPageToken =
                PageTokenWrapper.of(isAscending, expectedTimestamp, expectedOffset);

        OrderByClause orderByStartTime =
                new OrderByClause().addOrderByClause(helper.getStartTimeColumnName(), isAscending);
        ReadTableRequest request1 =
                new ReadTableRequest(STEPS_TABLE_NAME)
                        .setOrderBy(orderByStartTime)
                        .setLimit(pageSize + 1);
        try (Cursor cursor = mTransactionManager.read(request1)) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page1 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            PageTokenWrapper.ofAscending(isAscending),
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page1.first).hasSize(pageSize);
            assertThat(page1.first.get(0).getClientRecordId()).isEqualTo("client.id2");
            assertThat(page1.second).isEqualTo(expectedPageToken);
        }

        WhereClauses whereClause =
                new WhereClauses(AND)
                        .addWhereLessThanOrEqualClause(
                                helper.getStartTimeColumnName(), expectedTimestamp);
        ReadTableRequest request2 =
                new ReadTableRequest(STEPS_TABLE_NAME)
                        .setOrderBy(orderByStartTime)
                        .setWhereClause(whereClause)
                        .setLimit(pageSize + 1 + expectedOffset);
        try (Cursor cursor = mTransactionManager.read(request2)) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page2 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            expectedPageToken,
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page2.first).hasSize(pageSize);
            assertThat(page2.first.get(0).getClientRecordId()).isEqualTo("client.id1");
            assertThat(page2.second).isEqualTo(EMPTY_PAGE_TOKEN);
        }
    }

    @Test
    public void getNextInternalRecordsPageAndToken_sameStartTimeAsc_correctResults() {
        RecordHelper<?> helper = new StepsRecordHelper();
        int pageSize = 3;
        boolean isAscending = true;
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                // in page 1
                buildStepsRecord(
                        "id1",
                        /* startTimeMillis= */ 3000,
                        /* endTimeMillis= */ 45000,
                        /* stepsCount= */ 1000),
                buildStepsRecord(
                        "id2",
                        /* startTimeMillis= */ 4000,
                        /* endTimeMillis= */ 5000,
                        /* stepsCount= */ 100),
                buildStepsRecord(
                        "id3",
                        /* startTimeMillis= */ 4000,
                        /* endTimeMillis= */ 6000,
                        /* stepsCount= */ 200),
                // in page 2
                buildStepsRecord(
                        "id4",
                        /* startTimeMillis= */ 4000,
                        /* endTimeMillis= */ 7000,
                        /* stepsCount= */ 300),
                buildStepsRecord(
                        "id5",
                        /* startTimeMillis= */ 5000,
                        /* endTimeMillis= */ 6000,
                        /* stepsCount= */ 400),
                buildStepsRecord(
                        "id6",
                        /* startTimeMillis= */ 6000,
                        /* endTimeMillis= */ 7000,
                        /* stepsCount= */ 500));

        long expectedTimestamp = 4000L;
        int expectedOffset = 2;
        PageTokenWrapper expectedPageToken =
                PageTokenWrapper.of(isAscending, expectedTimestamp, expectedOffset);

        TimeInstantRangeFilter filter =
                new TimeInstantRangeFilter.Builder()
                        .setStartTime(Instant.ofEpochMilli(3000))
                        .setEndTime(Instant.ofEpochMilli(10000))
                        .build();
        ReadRecordsRequestUsingFilters<StepsRecord> readRequest1 =
                new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                        .setTimeRangeFilter(filter)
                        .setPageSize(pageSize)
                        .build();
        RecordReadTableRequest request1 =
                getReadTableRequest(helper, readRequest1.toReadRecordsRequestParcel());
        try (Cursor cursor = mTransactionManager.read(request1.getReadTableRequest())) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page1 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            PageTokenWrapper.ofAscending(isAscending),
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page1.first).hasSize(3);
            assertThat(page1.first.get(0).getClientRecordId()).isEqualTo("id1");
            assertThat(page1.first.get(1).getClientRecordId()).isEqualTo("id2");
            assertThat(page1.first.get(2).getClientRecordId()).isEqualTo("id3");
            assertThat(page1.second).isEqualTo(expectedPageToken);
        }

        ReadRecordsRequestUsingFilters<StepsRecord> readRequest2 =
                new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                        .setTimeRangeFilter(filter)
                        .setPageSize(pageSize)
                        .setPageToken(expectedPageToken.encode())
                        .build();
        RecordReadTableRequest request2 =
                getReadTableRequest(helper, readRequest2.toReadRecordsRequestParcel());
        try (Cursor cursor = mTransactionManager.read(request2.getReadTableRequest())) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page2 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            expectedPageToken,
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page2.first).hasSize(pageSize);
            assertThat(page2.first.get(0).getClientRecordId()).isEqualTo("id4");
            assertThat(page2.first.get(1).getClientRecordId()).isEqualTo("id5");
            assertThat(page2.first.get(2).getClientRecordId()).isEqualTo("id6");
            assertThat(page2.second).isEqualTo(EMPTY_PAGE_TOKEN);
        }
    }

    @Test
    public void getNextInternalRecordsPageAndToken_sameStartTimes_calculatesCorrectOffset() {
        RecordHelper<?> helper = new StepsRecordHelper();
        int pageSize = 2;
        boolean isAscending = true;
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                buildStepsRecord("id1", 4000, 5000, 100),
                buildStepsRecord("id2", 4000, 5000, 100),
                buildStepsRecord("id3", 4000, 5000, 100),
                buildStepsRecord("id4", 4000, 5000, 100),
                buildStepsRecord("id5", 4000, 5000, 100));

        long expectedTimestamp = 4000L;
        PageTokenWrapper page1Token = PageTokenWrapper.of(isAscending, expectedTimestamp, 2);

        TimeInstantRangeFilter filter =
                new TimeInstantRangeFilter.Builder()
                        .setStartTime(Instant.ofEpochMilli(3000))
                        .setEndTime(Instant.ofEpochMilli(10000))
                        .build();
        ReadRecordsRequestUsingFilters<StepsRecord> readRequest1 =
                new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                        .setTimeRangeFilter(filter)
                        .setPageSize(pageSize)
                        .build();
        RecordReadTableRequest request1 =
                getReadTableRequest(helper, readRequest1.toReadRecordsRequestParcel());

        // Page 1
        try (Cursor cursor = mTransactionManager.read(request1.getReadTableRequest())) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page1 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            PageTokenWrapper.ofAscending(isAscending),
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page1.first).hasSize(2);
            assertThat(page1.first.get(0).getClientRecordId()).isEqualTo("id1");
            assertThat(page1.first.get(1).getClientRecordId()).isEqualTo("id2");
            assertThat(page1.second).isEqualTo(page1Token);
        }

        // Page 2
        ReadRecordsRequestUsingFilters<StepsRecord> readRequest2 =
                new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                        .setTimeRangeFilter(filter)
                        .setPageSize(pageSize)
                        .setPageToken(page1Token.encode())
                        .build();
        RecordReadTableRequest request2 =
                getReadTableRequest(helper, readRequest2.toReadRecordsRequestParcel());

        PageTokenWrapper page2Token;
        try (Cursor cursor = mTransactionManager.read(request2.getReadTableRequest())) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page2 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            page1Token,
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page2.first).hasSize(2);
            assertThat(page2.first.get(0).getClientRecordId()).isEqualTo("id3");
            assertThat(page2.first.get(1).getClientRecordId()).isEqualTo("id4");
            page2Token = page2.second;
        }

        // Under the bug (b/529607779), page2Token will be identical to page1Token: (4000, 2),
        // which is WRONG (should be (4000, 4)).
        // So the following check will fail if the bug is present because page2Token.offset()
        // is 2 instead of 4.
        assertThat(page2Token.offset()).isEqualTo(4);

        // Page 3 - Should read id5
        ReadRecordsRequestUsingFilters<StepsRecord> readRequest3 =
                new ReadRecordsRequestUsingFilters.Builder<>(StepsRecord.class)
                        .setTimeRangeFilter(filter)
                        .setPageSize(pageSize)
                        .setPageToken(page2Token.encode())
                        .build();
        RecordReadTableRequest request3 =
                getReadTableRequest(helper, readRequest3.toReadRecordsRequestParcel());

        try (Cursor cursor = mTransactionManager.read(request3.getReadTableRequest())) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> page3 =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            pageSize,
                            page2Token,
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            assertThat(page3.first).hasSize(1);
            assertThat(page3.first.get(0).getClientRecordId()).isEqualTo("id5");
            assertThat(page3.second).isEqualTo(EMPTY_PAGE_TOKEN);
        }
    }

    @Test
    public void getNextInternalRecordsPageAndToken_wrongOffsetPageToken_skipSameStartTimeRecords() {
        RecordHelper<?> helper = new StepsRecordHelper();
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                buildStepsRecord("id1", 4000, 5000, 100),
                buildStepsRecord("id2", 5000, 6000, 100));
        PageTokenWrapper incorrectToken = PageTokenWrapper.of(true, 4000, 2);
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            Pair<List<RecordInternal<?>>, PageTokenWrapper> result =
                    helper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            /* requestSize= */ 2,
                            incorrectToken,
                            /* appIdToPackageNameMap= */ null,
                            /* deviceIdToDeviceInfoMap= */ null,
                            mAppInfoHelper);
            // skip the first record, but preserve the second because start time is different
            assertThat(result.first).hasSize(1);
            assertThat(result.first.get(0).getClientRecordId()).isEqualTo("id2");
            assertThat(result.second).isEqualTo(EMPTY_PAGE_TOKEN);
        }
    }

    @Test
    public void skipOffsetRecords_offsetZero_noSkipping() {
        RecordHelper<?> helper = new StepsRecordHelper();
        mFitnessTestUtils.insertRecords(TEST_PACKAGE_NAME, buildStepsRecord(4000, 5000, 100));
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            PageTokenWrapper pageToken = PageTokenWrapper.of(true, 0, 0);
            helper.skipOffsetRecords(cursor, pageToken);
            assertThat(cursor.getPosition()).isEqualTo(-1); // Before first record
        }
    }

    @Test
    public void skipOffsetRecords_offsetSet_sameStartTime_skipsCorrectly() {
        RecordHelper<?> helper = new StepsRecordHelper();
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                buildStepsRecord("id1", 4000, 5000, 100),
                buildStepsRecord("id2", 4000, 5000, 100),
                buildStepsRecord("id3", 4000, 5000, 100));
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            PageTokenWrapper pageToken = PageTokenWrapper.of(true, 4000, 2);
            helper.skipOffsetRecords(cursor, pageToken);
            assertThat(cursor.getPosition()).isEqualTo(1); // Pointing to id2 (index 1)
            cursor.moveToNext();
            assertThat(cursor.getString(cursor.getColumnIndex("client_record_id")))
                    .isEqualTo("id3");
        }
    }

    @Test
    public void skipOffsetRecords_offsetSet_differentStartTime_stopsEarly() {
        RecordHelper<?> helper = new StepsRecordHelper();
        mFitnessTestUtils.insertRecords(
                TEST_PACKAGE_NAME,
                buildStepsRecord("id1", 4000, 5000, 100),
                buildStepsRecord("id2", 5000, 6000, 100));
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            PageTokenWrapper pageToken = PageTokenWrapper.of(true, 4000, 2);
            helper.skipOffsetRecords(cursor, pageToken);
            assertThat(cursor.getPosition())
                    .isEqualTo(0); // Pointing to id1 (index 0) because id2 has different start time
            cursor.moveToNext();
            assertThat(cursor.getString(cursor.getColumnIndex("client_record_id")))
                    .isEqualTo("id2");
        }
    }

    @Test
    public void getInternalRecords_recordTimeForInstantRecords_startTime() {
        RecordHelper<?> helper = new BloodPressureRecordHelper();
        String uid =
                mFitnessTestUtils
                        .insertRecords(TEST_PACKAGE_NAME, buildBloodPressureRecord(4000, 5000, 100))
                        .get(0);
        ReadTableRequest request = new ReadTableRequest(BLOOD_PRESSURE_RECORD_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            List<RecordInternal<?>> records =
                    helper.getInternalRecords(cursor, mDeviceInfoHelper, mAppInfoHelper);
            assertThat(records).hasSize(1);

            BloodPressureRecordInternal record = (BloodPressureRecordInternal) records.get(0);
            assertThat(record.getUuid()).isEqualTo(UUID.fromString(uid));
            assertThat(record.getRecordTime()).isEqualTo(4000);
        }
    }

    @Test
    public void getInternalRecords_recordTimeForIntervalRecords_endTime() {
        RecordHelper<?> helper = new StepsRecordHelper();
        String uid =
                mFitnessTestUtils
                        .insertRecords(TEST_PACKAGE_NAME, buildStepsRecord(4000, 5000, 100))
                        .get(0);
        ReadTableRequest request = new ReadTableRequest(STEPS_TABLE_NAME);
        try (Cursor cursor = mTransactionManager.read(request)) {
            List<RecordInternal<?>> records =
                    helper.getInternalRecords(cursor, mDeviceInfoHelper, mAppInfoHelper);
            assertThat(records).hasSize(1);

            StepsRecordInternal record = (StepsRecordInternal) records.get(0);
            assertThat(record.getUuid()).isEqualTo(UUID.fromString(uid));
            assertThat(record.getStartTimeInMillis()).isEqualTo(4000);
            assertThat(record.getEndTimeInMillis()).isEqualTo(5000);
            assertThat(record.getRecordTime()).isEqualTo(5000);
            assertThat(record.getCount()).isEqualTo(100);
        }
    }

    private RecordReadTableRequest getReadTableRequest(
            RecordHelper<?> helper, ReadRecordsRequestParcel request) {
        return helper.getReadTableRequest(
                request,
                TEST_PACKAGE_NAME,
                /* enforceSelfRead= */ false,
                /* startDateAccess= */ 0,
                /* grantedExtraReadPermissions= */ Set.of(),
                /* grantedGranularPermissions= */ Set.of(),
                /* isInForeground= */ true,
                mAppInfoHelper);
    }
}
