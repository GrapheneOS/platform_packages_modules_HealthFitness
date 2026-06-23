/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.server.healthconnect.common.changelog;

import static android.health.connect.Constants.DEFAULT_INT;
import static android.health.connect.Constants.DEFAULT_PAGE_SIZE;
import static android.health.connect.Constants.DELETE;
import static android.health.connect.Constants.UPSERT;
import static android.health.connect.datatypes.MedicalResource.MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES;
import static android.health.connect.datatypes.MedicalResource.MEDICAL_RESOURCE_TYPE_VACCINES;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_BLOOD_PRESSURE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_DISTANCE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_HEART_RATE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.DATA_SOURCE_ID;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createAllergyMedicalResource;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createAllergyMedicalResources;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createDifferentVaccineMedicalResource;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createVaccineMedicalResource;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createVaccineMedicalResources;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildBloodPressureRecord;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildStepsRecord;

import static com.android.healthfitness.beta.Flags.FLAG_CHANGE_LOGS_PAGINATION_V2;
import static com.android.healthfitness.beta.Flags.FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2;
import static com.android.healthfitness.flags.Flags.FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING;
import static com.android.healthfitness.flags.Flags.FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING_DB;
import static com.android.healthfitness.flags.Flags.FLAG_CLOUD_BACKUP_AND_RESTORE;
import static com.android.healthfitness.flags.Flags.FLAG_DEVELOPMENT_DATABASE_RW;
import static com.android.healthfitness.flags.Flags.FLAG_PHR_CHANGE_LOGS;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.APP_ID_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.OPERATION_TYPE_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.PER_RECORD_PERMISSION_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.RECORD_TYPE_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.TIME_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.UUIDS_COLUMN_NAME;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.toByteArray;
import static com.android.server.healthconnect.common.changelog.ChangeLogsHelper.toMedicalResourceIdList;
import static com.android.server.healthconnect.storage.utils.StorageUtils.bytesToUuids;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;

import android.content.ContentValues;
import android.content.Context;
import android.health.connect.MedicalResourceId;
import android.health.connect.RecordIdFilter;
import android.health.connect.accesslog.AccessLog;
import android.health.connect.changelog.ChangeLogTokenRequest;
import android.health.connect.changelog.ChangeLogsRequest;
import android.health.connect.changelog.ChangeLogsResponse.DeletedLog;
import android.health.connect.changelog.ChangeLogsResponse.DeletedMedicalResource;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.MedicalDataSource;
import android.health.connect.datatypes.MedicalResource;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.HeartRateRecordInternal;
import android.health.connect.internal.datatypes.RecordInternal;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.PhrTestUtils;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.common.changelog.ChangeLogsHelper.ChangeLogsTableRequests;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.UpsertTableRequest;
import com.android.server.healthconnect.storage.utils.StorageUtils;

import com.google.common.truth.Correspondence;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class ChangeLogsHelperTest {

    private static final String PACKAGE_NAME = "package.name";
    private static final String DATA_SOURCE_NAME = "dataSource";

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    private ChangeLogsHelper mChangeLogsHelper;
    private ChangeLogsRequestHelper mChangeLogsRequestHelper;
    private TransactionManager mTransactionManager;
    private AppInfoHelper mAppInfoHelper;
    private FitnessTestUtils mFitnessTestUtils;
    private PhrTestUtils mPhrTestUtils;
    private MedicalDataSource mDataSource;
    private HealthConnectInjector mHealthConnectInjector;

    @Before
    public void setup() {
        Context context = ApplicationProvider.getApplicationContext();
        mHealthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setFirstGrantTimeManager(mock(FirstGrantTimeManager.class))
                        .setHealthPermissionIntentAppsTracker(
                                mock(HealthPermissionIntentAppsTracker.class))
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mChangeLogsHelper = mHealthConnectInjector.getChangeLogsHelper();
        mChangeLogsRequestHelper = mHealthConnectInjector.getChangeLogsRequestHelper();
        mTransactionManager = mHealthConnectInjector.getTransactionManager();
        mAppInfoHelper = mHealthConnectInjector.getAppInfoHelper();
        mFitnessTestUtils = new FitnessTestUtils(mHealthConnectInjector);
        mFitnessTestUtils.insertApp(PACKAGE_NAME);
        mPhrTestUtils = new PhrTestUtils(mHealthConnectInjector);
        mDataSource = mPhrTestUtils.insertR4MedicalDataSource(DATA_SOURCE_NAME, PACKAGE_NAME);
    }

    @Test
    public void changeLogs_records_getUpsertTableRequests_listLessThanDefaultPageSize() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        UUID uuid1 = UUID.randomUUID();
        UUID uuid2 = UUID.randomUUID();
        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid1);
        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(upsertTableRequestToUuidListCorrespondence(DELETE))
                .containsExactly(List.of(uuid1, uuid2))
                .inOrder();
    }

    @Test
    public void changeLogs_records_getUpsertTableRequests_listMoreThanDefaultPageSize() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        List<UUID> insertedUuids = new ArrayList<>();
        for (int i = 0; i <= DEFAULT_PAGE_SIZE; i++) {
            UUID uuid = UUID.randomUUID();
            tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid);
            insertedUuids.add(uuid);
        }
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(upsertTableRequestToUuidListCorrespondence(DELETE))
                .containsExactly(
                        insertedUuids.subList(0, DEFAULT_PAGE_SIZE),
                        insertedUuids.subList(DEFAULT_PAGE_SIZE, DEFAULT_PAGE_SIZE + 1))
                .inOrder();
    }

    @Test
    public void changeLogs_medicalResources_getUpsertTableRequests_listLessThanDefaultPageSize()
            throws Exception {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        MedicalResourceId medicalResourceId1 = createVaccineMedicalResource(DATA_SOURCE_ID).getId();
        MedicalResourceId medicalResourceId2 =
                createDifferentVaccineMedicalResource(DATA_SOURCE_ID).getId();
        tableRequests.addMedicalResourceInfo(MEDICAL_RESOURCE_TYPE_VACCINES, 0, medicalResourceId1);
        tableRequests.addMedicalResourceInfo(MEDICAL_RESOURCE_TYPE_VACCINES, 0, medicalResourceId2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(
                        upsertTableRequestToMedicalResourceListCorrespondence(DELETE))
                .containsExactly(List.of(medicalResourceId1, medicalResourceId2))
                .inOrder();
    }

    @Test
    public void changeLogs_medicalResources_getUpsertTableRequests_listMoreThanDefaultPageSize()
            throws Exception {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        List<MedicalResourceId> insertedMedicalResourceIds = new ArrayList<>();
        for (int i = 0; i <= DEFAULT_PAGE_SIZE; i++) {
            MedicalResourceId medicalResourceId =
                    createVaccineMedicalResource(DATA_SOURCE_ID).getId();
            tableRequests.addMedicalResourceInfo(
                    MEDICAL_RESOURCE_TYPE_VACCINES, 0, medicalResourceId);
            insertedMedicalResourceIds.add(medicalResourceId);
        }
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(
                        upsertTableRequestToMedicalResourceListCorrespondence(DELETE))
                .containsExactly(
                        insertedMedicalResourceIds.subList(0, DEFAULT_PAGE_SIZE),
                        insertedMedicalResourceIds.subList(
                                DEFAULT_PAGE_SIZE, DEFAULT_PAGE_SIZE + 1))
                .inOrder();
    }

    @Test
    public void changeLogs_records_getUpsertTableRequests_multipleTypes_ofDeletion() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        UUID uuid1 = UUID.randomUUID();
        UUID uuid2 = UUID.randomUUID();
        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid1);
        tableRequests.addRecordInfo(RECORD_TYPE_DISTANCE, 0, uuid2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(upsertTableRequestToUuidListCorrespondence(DELETE))
                .containsExactly(List.of(uuid1), List.of(uuid2))
                .inOrder();
    }

    @Test
    public void changeLogs_records_getUpsertTableRequests_multipleTypes_ofUpsertion() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofUpsertion(Instant.now());
        UUID uuid1 = UUID.randomUUID();
        UUID uuid2 = UUID.randomUUID();
        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid1);
        tableRequests.addRecordInfo(RECORD_TYPE_DISTANCE, 0, uuid2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(upsertTableRequestToUuidListCorrespondence(UPSERT))
                .containsExactly(List.of(uuid1), List.of(uuid2))
                .inOrder();
    }

    @Test
    public void changeLogs_medicalResources_getUpsertTableRequests_multipleTypes_ofDeletion() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofDeletion(Instant.now());
        MedicalResourceId medicalResourceId1 = createVaccineMedicalResource(DATA_SOURCE_ID).getId();
        MedicalResourceId medicalResourceId2 = createAllergyMedicalResource(DATA_SOURCE_ID).getId();
        tableRequests.addMedicalResourceInfo(MEDICAL_RESOURCE_TYPE_VACCINES, 0, medicalResourceId1);
        tableRequests.addMedicalResourceInfo(
                MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES, 0, medicalResourceId2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(
                        upsertTableRequestToMedicalResourceListCorrespondence(DELETE))
                .containsExactly(List.of(medicalResourceId1), List.of(medicalResourceId2))
                .inOrder();
    }

    @Test
    public void changeLogs_medicalResources_getUpsertTableRequests_multipleTypes_ofUpsertion() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofUpsertion(Instant.now());
        MedicalResourceId medicalResourceId1 = createVaccineMedicalResource(DATA_SOURCE_ID).getId();
        MedicalResourceId medicalResourceId2 = createAllergyMedicalResource(DATA_SOURCE_ID).getId();
        tableRequests.addMedicalResourceInfo(MEDICAL_RESOURCE_TYPE_VACCINES, 0, medicalResourceId1);
        tableRequests.addMedicalResourceInfo(
                MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES, 0, medicalResourceId2);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests)
                .comparingElementsUsing(
                        upsertTableRequestToMedicalResourceListCorrespondence(UPSERT))
                .containsExactly(List.of(medicalResourceId1), List.of(medicalResourceId2))
                .inOrder();
    }

    @Test
    public void getRecordTypesWrittenInPast30Days_ignoresOperationsOtherThanUpsert() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().toEpochMilli());
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_DISTANCE,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(20, ChronoUnit.DAYS).toEpochMilli());
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_BLOOD_PRESSURE,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_DELETE,
                /* timeStamp= */ Instant.now().minus(20, ChronoUnit.DAYS).toEpochMilli());

        assertThat(mChangeLogsHelper.getRecordTypesWrittenInPast30Days())
                .containsExactly(RECORD_TYPE_STEPS, RECORD_TYPE_DISTANCE);
    }

    @Test
    public void getRecordTypesWrittenInPast30Days_ignoresDataWrittenMoreThan30DaysAgo() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().toEpochMilli());
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_DISTANCE,
                /* appInfoId= */ 2,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(31, ChronoUnit.DAYS).toEpochMilli());

        assertThat(mChangeLogsHelper.getRecordTypesWrittenInPast30Days())
                .containsExactly(RECORD_TYPE_STEPS);
    }

    @Test
    @DisableFlags(FLAG_CLOUD_BACKUP_AND_RESTORE)
    public void getDeleteRequestForAutoDelete_byDefault_removeChangeLogsMoreThan32DaysOld() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(60, ChronoUnit.DAYS).toEpochMilli());

        mTransactionManager.deleteAll(List.of(ChangeLogsHelper.getDeleteRequestForAutoDelete()));

        assertThat(mChangeLogsHelper.getLatestRowId()).isEqualTo(0);
    }

    @Test
    public void getDeleteRequestForAutoDelete_byDefault_notRemoveChangeLogsLessThan32DaysOld() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(10, ChronoUnit.DAYS).toEpochMilli());

        mTransactionManager.deleteAll(List.of(ChangeLogsHelper.getDeleteRequestForAutoDelete()));

        assertThat(mChangeLogsHelper.getLatestRowId()).isEqualTo(1);
    }

    @Test
    @EnableFlags({
        FLAG_CLOUD_BACKUP_AND_RESTORE,
    })
    public void getDeleteRequestForAutoDelete_doesNotRemoveChangeLogsLessThan90DaysOld() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(60, ChronoUnit.DAYS).toEpochMilli());

        mTransactionManager.deleteAll(List.of(ChangeLogsHelper.getDeleteRequestForAutoDelete()));

        assertThat(mChangeLogsHelper.getLatestRowId()).isEqualTo(1);
    }

    @Test
    @EnableFlags({
        FLAG_CLOUD_BACKUP_AND_RESTORE,
    })
    public void getDeleteRequestForAutoDelete_removeChangeLogsMoreThan90DaysOld() {
        insertRecordChangeLog(
                /* recordType= */ RECORD_TYPE_STEPS,
                /* appInfoId= */ 1,
                /* operationType= */ AccessLog.OperationType.OPERATION_TYPE_UPSERT,
                /* timeStamp= */ Instant.now().minus(120, ChronoUnit.DAYS).toEpochMilli());

        mTransactionManager.deleteAll(List.of(ChangeLogsHelper.getDeleteRequestForAutoDelete()));

        assertThat(mChangeLogsHelper.getLatestRowId()).isEqualTo(0);
    }

    @Test
    public void getChangeLogs_skipsNotRequestedDataTypes() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());
        var insertedRecords =
                mFitnessTestUtils.insertRecords(
                        PACKAGE_NAME,
                        buildStepsRecord(12345, 54321, 100),
                        buildStepsRecord(123456, 654321, 100),
                        buildBloodPressureRecord(12345678, 100, 100));
        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME, RecordIdFilter.fromId(StepsRecord.class, insertedRecords.get(0)));

        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var changeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);

        assertThat(changeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_STEPS,
                                List.of(
                                        UUID.fromString(insertedRecords.get(0)),
                                        UUID.fromString(insertedRecords.get(1)))));
        assertThat(changeLogsResponse.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_CORRESPONDENCE)
                .containsExactly(insertedRecords.get(0));
    }

    @Test
    public void getChangeLogs_returnsChangeLogs() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .addRecordType(BloodPressureRecord.class)
                                .build());
        var insertedRecords =
                mFitnessTestUtils.insertRecords(
                        PACKAGE_NAME,
                        buildStepsRecord(12345, 54321, 100),
                        buildStepsRecord(123456, 654321, 100),
                        buildBloodPressureRecord(12345678, 100, 100));
        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME, RecordIdFilter.fromId(StepsRecord.class, insertedRecords.get(0)));

        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var changeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);

        assertThat(changeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_STEPS,
                                List.of(
                                        UUID.fromString(insertedRecords.get(0)),
                                        UUID.fromString(insertedRecords.get(1))),
                                RECORD_TYPE_BLOOD_PRESSURE,
                                List.of(UUID.fromString(insertedRecords.get(2)))));
        assertThat(changeLogsResponse.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_CORRESPONDENCE)
                .containsExactly(insertedRecords.get(0));
    }

    @Test
    @DisableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2})
    public void getChangeLogs_withPageSize_returnsChangeLogs() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .addRecordType(BloodPressureRecord.class)
                                .build());
        var insertedRecords =
                mFitnessTestUtils.insertRecords(
                        PACKAGE_NAME,
                        buildStepsRecord(12345, 54321, 100),
                        buildStepsRecord(123456, 654321, 100),
                        buildBloodPressureRecord(12345678, 100, 100));
        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME, RecordIdFilter.fromId(StepsRecord.class, insertedRecords.get(0)));

        var firstTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var firstChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        firstTokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(1).build(),
                        mChangeLogsRequestHelper);

        assertThat(firstChangeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_STEPS,
                                List.of(
                                        UUID.fromString(insertedRecords.get(0)),
                                        UUID.fromString(insertedRecords.get(1)))));
        assertThat(firstChangeLogsResponse.getDeletedLogs()).isEmpty();
        assertThat(firstChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(firstChangeLogsResponse.getNextPageToken()).isNotEqualTo(token);

        var secondTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, firstChangeLogsResponse.getNextPageToken());
        var secondChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        secondTokenRequest,
                        new ChangeLogsRequest.Builder(firstChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(secondChangeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_BLOOD_PRESSURE,
                                List.of(UUID.fromString(insertedRecords.get(2)))));
        assertThat(secondChangeLogsResponse.getDeletedLogs()).isEmpty();
        assertThat(secondChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(secondChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(firstChangeLogsResponse.getNextPageToken());

        var thirdTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondChangeLogsResponse.getNextPageToken());
        var thirdChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        thirdTokenRequest,
                        new ChangeLogsRequest.Builder(secondChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(thirdChangeLogsResponse.getRecordTypeToUpsertedUuids()).isEmpty();
        assertThat(thirdChangeLogsResponse.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_CORRESPONDENCE)
                .containsExactly(insertedRecords.get(0));
        assertThat(thirdChangeLogsResponse.hasMorePages()).isFalse();
        assertThat(thirdChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(secondChangeLogsResponse.getNextPageToken());
    }

    @Test
    @EnableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2, FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2})
    public void getChangeLogs_withPageSize_returnsChangeLogs_paginationV2Enabled() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .addRecordType(BloodPressureRecord.class)
                                .build());
        var insertedRecords =
                mFitnessTestUtils.insertRecords(
                        PACKAGE_NAME,
                        buildStepsRecord(12345, 54321, 100),
                        buildStepsRecord(123456, 654321, 100),
                        buildBloodPressureRecord(12345678, 100, 100));
        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME, RecordIdFilter.fromId(StepsRecord.class, insertedRecords.get(0)));

        // Page 1: Should return only the first Steps record
        var firstTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var firstChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        firstTokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(1).build(),
                        mChangeLogsRequestHelper);

        assertThat(firstChangeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_STEPS,
                                List.of(UUID.fromString(insertedRecords.get(0)))));
        assertThat(firstChangeLogsResponse.getDeletedLogs()).isEmpty();
        assertThat(firstChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(firstChangeLogsResponse.getNextPageToken()).isNotEqualTo(token);

        // Page 2: Should return the second Steps record
        var secondTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, firstChangeLogsResponse.getNextPageToken());
        var secondChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        secondTokenRequest,
                        new ChangeLogsRequest.Builder(firstChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(secondChangeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_STEPS,
                                List.of(UUID.fromString(insertedRecords.get(1)))));
        assertThat(secondChangeLogsResponse.getDeletedLogs()).isEmpty();
        assertThat(secondChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(secondChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(firstChangeLogsResponse.getNextPageToken());

        // Page 3: Should return the Blood Pressure record
        var thirdTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondChangeLogsResponse.getNextPageToken());
        var thirdChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        thirdTokenRequest,
                        new ChangeLogsRequest.Builder(secondChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(thirdChangeLogsResponse.getRecordTypeToUpsertedUuids())
                .isEqualTo(
                        Map.of(
                                RECORD_TYPE_BLOOD_PRESSURE,
                                List.of(UUID.fromString(insertedRecords.get(2)))));
        assertThat(thirdChangeLogsResponse.getDeletedLogs()).isEmpty();
        assertThat(thirdChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(thirdChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(secondChangeLogsResponse.getNextPageToken());

        // Page 4: Should return the deleted Steps record
        var fourthTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, thirdChangeLogsResponse.getNextPageToken());
        var fourthChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        fourthTokenRequest,
                        new ChangeLogsRequest.Builder(thirdChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(fourthChangeLogsResponse.getRecordTypeToUpsertedUuids()).isEmpty();
        assertThat(fourthChangeLogsResponse.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_CORRESPONDENCE)
                .containsExactly(insertedRecords.get(0));
        assertThat(fourthChangeLogsResponse.hasMorePages()).isFalse();
    }

    @Test
    @EnableFlags({FLAG_PHR_CHANGE_LOGS})
    public void getChangeLogs_medicalResources_skipsNotRequestedDataTypes() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());
        var insertedResources =
                mPhrTestUtils.upsertResources(
                        List.of(
                                createVaccineMedicalResource(mDataSource.getId()),
                                createDifferentVaccineMedicalResource(mDataSource.getId()),
                                createAllergyMedicalResource(mDataSource.getId())),
                        PACKAGE_NAME);
        mPhrTestUtils.deleteResource(insertedResources.get(0));

        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var changeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);

        assertThat(changeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(
                        insertedResources.get(0).getId(), insertedResources.get(1).getId());
        assertThat(changeLogsResponse.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactly(insertedResources.get(0));
    }

    @Test
    @EnableFlags({FLAG_PHR_CHANGE_LOGS})
    public void getChangeLogs_medicalResources_returnsChangeLogs() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .addMedicalResourceType(
                                        MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES)
                                .build());
        var insertedResources =
                mPhrTestUtils.upsertResources(
                        List.of(
                                createVaccineMedicalResource(mDataSource.getId()),
                                createDifferentVaccineMedicalResource(mDataSource.getId()),
                                createAllergyMedicalResource(mDataSource.getId())),
                        PACKAGE_NAME);
        mPhrTestUtils.deleteResource(insertedResources.get(0));

        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var changeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);

        assertThat(changeLogsResponse.getUpsertedMedicalResourceIds())
                .isEqualTo(insertedResources.stream().map(MedicalResource::getId).toList());
        assertThat(changeLogsResponse.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactly(insertedResources.get(0));
    }

    @Test
    @EnableFlags({FLAG_PHR_CHANGE_LOGS})
    @DisableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2})
    public void getChangeLogs_medicalResources_withPageSize_returnsChangeLogs() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .addMedicalResourceType(
                                        MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES)
                                .build());
        var insertedResources =
                mPhrTestUtils.upsertResources(
                        List.of(
                                createVaccineMedicalResource(mDataSource.getId()),
                                createDifferentVaccineMedicalResource(mDataSource.getId()),
                                createAllergyMedicalResource(mDataSource.getId())),
                        PACKAGE_NAME);
        mPhrTestUtils.deleteResource(insertedResources.get(0));

        // First page (vaccines upsertion)
        var firstTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var firstChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        firstTokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(1).build(),
                        mChangeLogsRequestHelper);

        assertThat(firstChangeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(
                        insertedResources.get(0).getId(), insertedResources.get(1).getId());
        assertThat(firstChangeLogsResponse.getDeletedMedicalResources()).isEmpty();
        assertThat(firstChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(firstChangeLogsResponse.getNextPageToken()).isNotEqualTo(token);

        // Second page (allergies upsertion)
        var secondTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, firstChangeLogsResponse.getNextPageToken());
        var secondChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        secondTokenRequest,
                        new ChangeLogsRequest.Builder(firstChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(secondChangeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(insertedResources.get(2).getId());
        assertThat(secondChangeLogsResponse.getDeletedMedicalResources()).isEmpty();
        assertThat(secondChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(secondChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(firstChangeLogsResponse.getNextPageToken());

        // Third page (deletion)
        var thirdTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondChangeLogsResponse.getNextPageToken());
        var thirdChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        thirdTokenRequest,
                        new ChangeLogsRequest.Builder(secondChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(thirdChangeLogsResponse.getUpsertedMedicalResourceIds()).isEmpty();
        assertThat(thirdChangeLogsResponse.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactly(insertedResources.get(0));
        assertThat(thirdChangeLogsResponse.hasMorePages()).isFalse();
        assertThat(thirdChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(secondChangeLogsResponse.getNextPageToken());
    }

    @Test
    @EnableFlags({
        FLAG_PHR_CHANGE_LOGS,
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void
            getChangeLogs_medicalResources_withPageSize_paginationFixEnabled_returnsChangeLogs() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .addMedicalResourceType(
                                        MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES)
                                .build());
        var insertedResources =
                mPhrTestUtils.upsertResources(
                        List.of(
                                createVaccineMedicalResource(mDataSource.getId()),
                                createDifferentVaccineMedicalResource(mDataSource.getId()),
                                createAllergyMedicalResource(mDataSource.getId())),
                        PACKAGE_NAME);
        mPhrTestUtils.deleteResource(insertedResources.get(0));

        // First page (vaccines upsertion - only first vaccine is returned because pageSize = 1)
        var firstTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var firstChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        firstTokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(1).build(),
                        mChangeLogsRequestHelper);

        assertThat(firstChangeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(insertedResources.get(0).getId());
        assertThat(firstChangeLogsResponse.getDeletedMedicalResources()).isEmpty();
        assertThat(firstChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(firstChangeLogsResponse.getNextPageToken()).isNotEqualTo(token);

        // Second page (vaccines upsertion - second vaccine is returned because pageSize = 1)
        var secondTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, firstChangeLogsResponse.getNextPageToken());
        var secondChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        secondTokenRequest,
                        new ChangeLogsRequest.Builder(firstChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(secondChangeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(insertedResources.get(1).getId());
        assertThat(secondChangeLogsResponse.getDeletedMedicalResources()).isEmpty();
        assertThat(secondChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(secondChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(firstChangeLogsResponse.getNextPageToken());

        // Third page (allergies upsertion)
        var thirdTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondChangeLogsResponse.getNextPageToken());
        var thirdChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        thirdTokenRequest,
                        new ChangeLogsRequest.Builder(secondChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(thirdChangeLogsResponse.getUpsertedMedicalResourceIds())
                .containsExactly(insertedResources.get(2).getId());
        assertThat(thirdChangeLogsResponse.getDeletedMedicalResources()).isEmpty();
        assertThat(thirdChangeLogsResponse.hasMorePages()).isTrue();
        assertThat(thirdChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(secondChangeLogsResponse.getNextPageToken());

        // Fourth page (deletion)
        var fourthTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, thirdChangeLogsResponse.getNextPageToken());
        var fourthChangeLogsResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        fourthTokenRequest,
                        new ChangeLogsRequest.Builder(thirdChangeLogsResponse.getNextPageToken())
                                .setPageSize(1)
                                .build(),
                        mChangeLogsRequestHelper);

        assertThat(fourthChangeLogsResponse.getUpsertedMedicalResourceIds()).isEmpty();
        assertThat(fourthChangeLogsResponse.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactly(insertedResources.get(0));
        assertThat(fourthChangeLogsResponse.hasMorePages()).isFalse();
        assertThat(fourthChangeLogsResponse.getNextPageToken())
                .isNotEqualTo(thirdChangeLogsResponse.getNextPageToken());
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_paginationFixEnabled_slicesRow() {
        // DEFAULT_PAGE_SIZE records in one row
        List<RecordInternal<?>> records = new ArrayList<>();
        for (int i = 0; i < DEFAULT_PAGE_SIZE; i++) {
            records.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Read with small page size, should slice the single database row
        int pageSize = 5;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS))
                .hasSize(pageSize);
        assertThat(response.hasMorePages()).isTrue();
        assertThat(response.getNextPageToken()).isNotEmpty();

        // Check if next token has correct offset
        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isEqualTo(tokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(pageSize);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_paginationFixEnabled_acrossMultipleRows() {
        // Insert 2 rows of DEFAULT_PAGE_SIZE each
        List<RecordInternal<?>> records1 = new ArrayList<>();
        for (int i = 0; i < DEFAULT_PAGE_SIZE; i++) {
            records1.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records1);

        List<RecordInternal<?>> records2 = new ArrayList<>();
        for (int i = 0; i < DEFAULT_PAGE_SIZE; i++) {
            records2.add(buildStepsRecord(1000 + i, 1001 + i, 200));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records2);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Page size exactly DEFAULT_PAGE_SIZE + 5
        // Should consume first row fully and 5 records from second row
        int pageSize = DEFAULT_PAGE_SIZE + 5;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS))
                .hasSize(pageSize);
        assertThat(response.hasMorePages()).isTrue();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        // We fully consumed the first row, so nextChangesToken advanced.
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isGreaterThan(tokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(5);
    }

    @Test
    @DisableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2})
    public void getChangeLogs_paginationFixDisabled_legacyBehavior() {
        List<RecordInternal<?>> records = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            records.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        int pageSize = 5;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        // Legacy behavior returns the whole row even if pageSize is smaller, if it fits in memory.
        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS)).hasSize(10);
        assertThat(response.hasMorePages()).isFalse();
    }

    @Test
    public void toByteArrayAndBack_emptyList_returnsEmptyList() {
        byte[] byteArray = toByteArray(Collections.emptyList());
        List<MedicalResourceId> resultList = toMedicalResourceIdList(byteArray);
        assertThat(resultList).isEmpty();
    }

    @Test
    public void toByteArrayAndBack_singleItem_returnsSameItem() {
        MedicalResourceId resourceId = createVaccineMedicalResource(DATA_SOURCE_ID).getId();
        List<MedicalResourceId> singleItemList = List.of(resourceId);

        byte[] byteArray = toByteArray(singleItemList);
        List<MedicalResourceId> resultList = toMedicalResourceIdList(byteArray);

        assertThat(resultList).isEqualTo(singleItemList);
    }

    @Test
    public void toByteArrayAndBack_multipleItems_returnsSameItems() {
        MedicalResourceId resourceId1 = createVaccineMedicalResource(DATA_SOURCE_ID).getId();
        MedicalResourceId resourceId2 =
                createDifferentVaccineMedicalResource(DATA_SOURCE_ID).getId();
        MedicalResourceId resourceId3 = createAllergyMedicalResource(DATA_SOURCE_ID).getId();
        List<MedicalResourceId> multipleItemList = List.of(resourceId1, resourceId2, resourceId3);

        byte[] byteArray = toByteArray(multipleItemList);
        List<MedicalResourceId> resultList = toMedicalResourceIdList(byteArray);

        assertThat(resultList).isEqualTo(multipleItemList);
    }

    @Test
    public void toMedicalResourceIdList_invalidByteArray_throwsIllegalArgumentException() {
        byte[] invalidByteArray = new byte[] {0x1, 0x2, 0x3};

        assertThrows(
                IllegalArgumentException.class, () -> toMedicalResourceIdList(invalidByteArray));
    }

    @Test
    public void toMedicalResourceIdList_nullByteArray_throwsException() {
        assertThrows(Exception.class, () -> toMedicalResourceIdList(null));
    }

    @Test
    @EnableFlags({
        FLAG_DEVELOPMENT_DATABASE_RW,
        FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING,
        FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING_DB
    })
    public void getUpsertTableRequests_withPerRecordPermission_populatesColumn() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofUpsertion(Instant.now());
        UUID uuid = UUID.randomUUID();
        int perRecordPermission = 10;

        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid, perRecordPermission);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests).hasSize(1);
        assertThat(
                        requests.get(0)
                                .getContentValues()
                                .getAsInteger(PER_RECORD_PERMISSION_COLUMN_NAME))
                .isEqualTo(perRecordPermission);
    }

    @Test
    @EnableFlags({
        FLAG_DEVELOPMENT_DATABASE_RW,
        FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING,
        FLAG_CHANGE_LOGS_GRANULAR_PERMISSIONS_HANDLING_DB
    })
    public void getUpsertTableRequests_withNoPerRecordPermission_doesNotPopulateColumn() {
        ChangeLogsTableRequests tableRequests = ChangeLogsTableRequests.ofUpsertion(Instant.now());
        UUID uuid = UUID.randomUUID();

        tableRequests.addRecordInfo(RECORD_TYPE_STEPS, 0, uuid, DEFAULT_INT);
        List<UpsertTableRequest> requests = tableRequests.getUpsertTableRequests();

        assertThat(requests).hasSize(1);
        assertThat(
                        requests.get(0)
                                .getContentValues()
                                .containsKey(PER_RECORD_PERMISSION_COLUMN_NAME))
                .isFalse();
    }

    private void insertRecordChangeLog(
            @RecordTypeIdentifier.RecordType int recordType,
            int appInfoId,
            @AccessLog.OperationType.OperationTypes int operationType,
            long timeStamp) {
        ContentValues contentValues = new ContentValues();
        contentValues.put(RECORD_TYPE_COLUMN_NAME, recordType);
        contentValues.put(APP_ID_COLUMN_NAME, appInfoId);
        contentValues.put(OPERATION_TYPE_COLUMN_NAME, operationType);
        contentValues.put(TIME_COLUMN_NAME, timeStamp);
        contentValues.put(
                UUIDS_COLUMN_NAME, StorageUtils.getSingleByteArray(Collections.emptyList()));
        mTransactionManager.insertOrThrowOnConflict(
                new UpsertTableRequest(ChangeLogsHelper.TABLE_NAME, contentValues));
    }

    @Test
    @EnableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2, FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2})
    public void getChangeLogs_paginationFixEnabled_rowFullyConsumed_exactlyPageSize() {
        // Row 1: 10 records
        List<RecordInternal<?>> records1 = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            records1.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records1);
        long rowId1 = mChangeLogsHelper.getLatestRowId();

        // Row 2: 5 records
        List<RecordInternal<?>> records2 = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            records2.add(buildStepsRecord(100 + i, 101 + i, 200));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records2);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Request exactly row 1 size
        int pageSize = 10;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS))
                .hasSize(pageSize);
        assertThat(response.hasMorePages()).isTrue();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        // Row 1 fully consumed, token should point to Row 1 with offset 0 (meaning start from row >
        // 1)
        assertThat(nextTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1);
        assertThat(nextTokenRequest.getOffset()).isEqualTo(0);

        // Next call should get the 5 records from Row 2
        var secondResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        nextTokenRequest,
                        new ChangeLogsRequest.Builder(response.getNextPageToken())
                                .setPageSize(pageSize)
                                .build(),
                        mChangeLogsRequestHelper);
        assertThat(secondResponse.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS)).hasSize(5);
        assertThat(secondResponse.hasMorePages()).isFalse();
    }

    @Test
    @EnableFlags({FLAG_CHANGE_LOGS_PAGINATION_V2, FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2})
    public void getChangeLogs_paginationFixEnabled_rowFullyConsumed_lastRow() {
        // Row 1: 10 records
        List<RecordInternal<?>> records = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            records.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records);
        long rowId1 = mChangeLogsHelper.getLatestRowId();

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Request exactly row 1 size
        int pageSize = 10;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS))
                .hasSize(pageSize);
        assertThat(response.hasMorePages()).isFalse();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        assertThat(nextTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1);
        assertThat(nextTokenRequest.getOffset()).isEqualTo(0);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_paginationFixEnabled_partialRowConsumption_exactlyAtEnd() {
        // Row 1: 10 records
        List<RecordInternal<?>> records = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            records.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records);
        long rowId1 = mChangeLogsHelper.getLatestRowId();

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Request 5 records (partial)
        int pageSize = 5;
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token),
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS)).hasSize(5);
        assertThat(response.hasMorePages()).isTrue();

        var nextToken = response.getNextPageToken();
        var nextTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, nextToken);
        assertThat(nextTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1 - 1);
        assertThat(nextTokenRequest.getOffset()).isEqualTo(5);

        // Request remaining 5 records
        var secondResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        nextTokenRequest,
                        new ChangeLogsRequest.Builder(nextToken).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(secondResponse.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS)).hasSize(5);
        assertThat(secondResponse.hasMorePages()).isFalse();

        var lastTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondResponse.getNextPageToken());
        assertThat(lastTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1);
        assertThat(lastTokenRequest.getOffset()).isEqualTo(0);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_deletion_paginationFixEnabled_slicesRow() {
        // Row 1: 10 records
        List<RecordInternal<?>> records = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            records.add(buildStepsRecord(i, i + 1, 100));
        }
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, records);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        // Skip the upsertion row
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var upsertResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);
        assertThat(upsertResponse.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_STEPS))
                .hasSize(10);
        String deletionToken = upsertResponse.getNextPageToken();

        // Delete all records - generates Row 2 with 10 deletes
        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME,
                records.stream()
                        .map(r -> RecordIdFilter.fromId(StepsRecord.class, r.getUuid().toString()))
                        .toArray(RecordIdFilter[]::new));

        // Now we are at the deletion row. Slice it.
        int pageSize = 4;
        var deletionTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, deletionToken);
        var deletionResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        deletionTokenRequest,
                        new ChangeLogsRequest.Builder(deletionToken).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(deletionResponse.getDeletedLogs()).hasSize(pageSize);
        assertThat(deletionResponse.hasMorePages()).isTrue();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, deletionResponse.getNextPageToken());
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isEqualTo(deletionTokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(pageSize);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_PHR_CHANGE_LOGS,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_medicalResources_paginationFixEnabled_slicesRow() {
        // Insert 10 unique medical resources in one row
        List<MedicalResource> resources = createVaccineMedicalResources(10, mDataSource.getId());
        mPhrTestUtils.upsertResources(resources, PACKAGE_NAME);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());

        // Read with small page size, should slice the single database row
        int pageSize = 4;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getUpsertedMedicalResourceIds()).hasSize(pageSize);
        assertThat(response.getUpsertedMedicalResourceIds())
                .containsExactlyElementsIn(
                        resources.stream()
                                .map(MedicalResource::getId)
                                .toList()
                                .subList(0, pageSize))
                .inOrder();
        assertThat(response.hasMorePages()).isTrue();
        assertThat(response.getNextPageToken()).isNotEmpty();

        // Check if next token has correct offset
        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isEqualTo(tokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(pageSize);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_PHR_CHANGE_LOGS,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_medicalResources_paginationFixEnabled_acrossMultipleRows() {
        // Insert 2 rows by making two separate upsert calls
        List<MedicalResource> resources1 = createVaccineMedicalResources(10, mDataSource.getId());
        mPhrTestUtils.upsertResources(resources1, PACKAGE_NAME);

        List<MedicalResource> resources2 = createAllergyMedicalResources(10, mDataSource.getId());
        mPhrTestUtils.upsertResources(resources2, PACKAGE_NAME);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .addMedicalResourceType(
                                        MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES)
                                .build());

        // Page size 15. Should consume first row fully (10) and 5 from second row.
        int pageSize = 15;
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getUpsertedMedicalResourceIds()).hasSize(pageSize);
        assertThat(response.hasMorePages()).isTrue();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, response.getNextPageToken());
        // We fully consumed the first row, so nextChangesToken advanced.
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isGreaterThan(tokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(5);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_PHR_CHANGE_LOGS,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_medicalResources_deletion_paginationFixEnabled_slicesRow() {
        List<MedicalResource> resources = createVaccineMedicalResources(10, mDataSource.getId());
        mPhrTestUtils.upsertResources(resources, PACKAGE_NAME);

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());

        // Skip the upsertion row (Row 1)
        var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
        var upsertResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        tokenRequest,
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);
        assertThat(upsertResponse.getUpsertedMedicalResourceIds()).hasSize(10);
        String deletionToken = upsertResponse.getNextPageToken();

        // Delete all resources - generates Row 2 with 10 deletes
        mHealthConnectInjector
                .getMedicalResourceHelper()
                .deleteMedicalResourcesByIdsWithoutPermissionChecks(
                        resources.stream().map(MedicalResource::getId).toList());

        // Now we are at the deletion row. Slice it.
        int pageSize = 5;
        var deletionTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, deletionToken);
        var deletionResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        deletionTokenRequest,
                        new ChangeLogsRequest.Builder(deletionToken).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(deletionResponse.getDeletedMedicalResources()).hasSize(5);
        assertThat(deletionResponse.hasMorePages()).isTrue();

        var nextTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, deletionResponse.getNextPageToken());
        assertThat(nextTokenRequest.getRowIdChangeLogs())
                .isEqualTo(deletionTokenRequest.getRowIdChangeLogs());
        assertThat(nextTokenRequest.getOffset()).isEqualTo(pageSize);
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_PHR_CHANGE_LOGS,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_medicalResources_partialRowConsumption_exactlyAtEnd() {
        // Row 1: 10 medical resources
        List<MedicalResource> resources = createVaccineMedicalResources(10, mDataSource.getId());
        mPhrTestUtils.upsertResources(resources, PACKAGE_NAME);
        long rowId1 = mChangeLogsHelper.getLatestRowId();

        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());

        // Request 5 records (partial)
        int pageSize = 5;
        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token),
                        new ChangeLogsRequest.Builder(token).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getUpsertedMedicalResourceIds()).hasSize(5);
        assertThat(response.hasMorePages()).isTrue();

        var nextToken = response.getNextPageToken();
        var nextTokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, nextToken);
        assertThat(nextTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1 - 1);
        assertThat(nextTokenRequest.getOffset()).isEqualTo(5);

        // Request remaining 5 records
        var secondResponse =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        nextTokenRequest,
                        new ChangeLogsRequest.Builder(nextToken).setPageSize(pageSize).build(),
                        mChangeLogsRequestHelper);

        assertThat(secondResponse.getUpsertedMedicalResourceIds()).hasSize(5);
        assertThat(secondResponse.hasMorePages()).isFalse();

        var lastTokenRequest =
                mChangeLogsRequestHelper.getRequest(
                        PACKAGE_NAME, secondResponse.getNextPageToken());
        assertThat(lastTokenRequest.getRowIdChangeLogs()).isEqualTo(rowId1);
        assertThat(lastTokenRequest.getOffset()).isEqualTo(0);
    }

    @Test
    public void getChangeLogs_noMoreRecords_returnsSameToken() {
        var token =
                mChangeLogsRequestHelper.getToken(
                        /* latestChangeLogRowId= */ 0,
                        PACKAGE_NAME,
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(StepsRecord.class)
                                .build());

        var response =
                mChangeLogsHelper.getChangeLogs(
                        mAppInfoHelper,
                        mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token),
                        new ChangeLogsRequest.Builder(token).build(),
                        mChangeLogsRequestHelper);

        assertThat(response.getRecordTypeToUpsertedUuids()).isEmpty();
        assertThat(response.getNextPageToken()).isEqualTo(token);
    }

    private static Correspondence<UpsertTableRequest, List<UUID>>
            upsertTableRequestToUuidListCorrespondence(int operationType) {
        return Correspondence.from(
                (upsertTableRequest, uuidList) ->
                        bytesToUuids(
                                                (byte[])
                                                        upsertTableRequest
                                                                .getContentValues()
                                                                .get(UUIDS_COLUMN_NAME))
                                        .equals(uuidList)
                                && upsertTableRequest
                                        .getContentValues()
                                        .get(OPERATION_TYPE_COLUMN_NAME)
                                        .equals(operationType),
                "has matching record ids and operation type");
    }

    private static Correspondence<UpsertTableRequest, List<MedicalResourceId>>
            upsertTableRequestToMedicalResourceListCorrespondence(int operationType) {
        return Correspondence.from(
                (upsertTableRequest, medicalResourceIdList) ->
                        toMedicalResourceIdList(
                                                (byte[])
                                                        upsertTableRequest
                                                                .getContentValues()
                                                                .get(UUIDS_COLUMN_NAME))
                                        .equals(medicalResourceIdList)
                                && upsertTableRequest
                                        .getContentValues()
                                        .get(OPERATION_TYPE_COLUMN_NAME)
                                        .equals(operationType),
                "has matching medical resource ids and operation type");
    }

    @Test
    @EnableFlags({
        FLAG_CHANGE_LOGS_PAGINATION_V2,
        FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2,
        FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void getChangeLogs_limitBySamples_returnsPartialPage() {
        int originalMaxSamples = ChangeLogsHelper.sMaxChangelogSamples;
        ChangeLogsHelper.sMaxChangelogSamples = 10;
        try {
            int samplesPerRecord = 6;

            Set<HeartRateRecordInternal.HeartRateSample> samples1 = new HashSet<>();
            Set<HeartRateRecordInternal.HeartRateSample> samples2 = new HashSet<>();
            for (int i = 0; i < samplesPerRecord; i++) {
                samples1.add(new HeartRateRecordInternal.HeartRateSample(70, 1000L + i));
                samples2.add(new HeartRateRecordInternal.HeartRateSample(80, 3000L + i));
            }

            HeartRateRecordInternal record1 = new HeartRateRecordInternal(samples1);
            record1.setStartTime(1000L);
            record1.setEndTime(2000L);
            record1.setPackageName(PACKAGE_NAME);

            HeartRateRecordInternal record2 = new HeartRateRecordInternal(samples2);
            record2.setStartTime(3000L);
            record2.setEndTime(4000L);
            record2.setPackageName(PACKAGE_NAME);

            mFitnessTestUtils.insertRecords(PACKAGE_NAME, record1, record2);

            var token =
                    mChangeLogsRequestHelper.getToken(
                            /* latestChangeLogRowId= */ 0,
                            PACKAGE_NAME,
                            new ChangeLogTokenRequest.Builder()
                                    .addRecordType(HeartRateRecord.class)
                                    .build());

            var tokenRequest = mChangeLogsRequestHelper.getRequest(PACKAGE_NAME, token);
            var response =
                    mChangeLogsHelper.getChangeLogs(
                            mAppInfoHelper,
                            tokenRequest,
                            new ChangeLogsRequest.Builder(token).setPageSize(10).build(),
                            mChangeLogsRequestHelper);

            // Should only return 1 record (containing 6 samples) because the second record
            // (6 more samples) would exceed sMaxChangelogSamples (10)
            assertThat(response.getRecordTypeToUpsertedUuids().get(RECORD_TYPE_HEART_RATE))
                    .hasSize(1);
            assertThat(response.hasMorePages()).isTrue();
        } finally {
            ChangeLogsHelper.sMaxChangelogSamples = originalMaxSamples;
        }
    }

    private static final Correspondence<DeletedLog, String> DELETED_LOG_CORRESPONDENCE =
            Correspondence.from(
                    (deletedLog, recordId) -> deletedLog.getDeletedRecordId().equals(recordId),
                    "has matching record id");

    private static final Correspondence<DeletedMedicalResource, MedicalResource>
            DELETED_MEDICAL_RESOURCE_CORRESPONDENCE =
                    Correspondence.from(
                            (deletedMedicalResource, medicalResource) ->
                                    deletedMedicalResource
                                                    .getDeletedMedicalResourceId()
                                                    .equals(medicalResource.getId())
                                            && deletedMedicalResource
                                                    .getDataSourceId()
                                                    .equals(medicalResource.getDataSourceId()),
                            "has matching medical resource id and data source id");
}
