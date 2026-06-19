/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.healthconnect.cts.changelogs;

import static android.health.connect.datatypes.FhirResource.FHIR_RESOURCE_TYPE_IMMUNIZATION;
import static android.health.connect.datatypes.MedicalResource.MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES;
import static android.health.connect.datatypes.MedicalResource.MEDICAL_RESOURCE_TYPE_MEDICATIONS;
import static android.health.connect.datatypes.MedicalResource.MEDICAL_RESOURCE_TYPE_VACCINES;
import static android.healthconnect.testing.cts.TestUtils.deleteAllDataFromHealthConnect;
import static android.healthconnect.testing.cts.TestUtils.deleteRecords;
import static android.healthconnect.testing.cts.TestUtils.deleteRecordsByIdFilter;
import static android.healthconnect.testing.cts.TestUtils.getChangeLogToken;
import static android.healthconnect.testing.cts.TestUtils.getChangeLogs;
import static android.healthconnect.testing.cts.TestUtils.insertRecord;
import static android.healthconnect.testing.cts.TestUtils.insertRecordAndGetId;
import static android.healthconnect.testing.cts.TestUtils.insertRecords;
import static android.healthconnect.testing.cts.TestUtils.readRecords;
import static android.healthconnect.testing.cts.TestUtils.updateRecords;
import static android.healthconnect.testing.shared.DataFactory.buildExerciseSession;
import static android.healthconnect.testing.shared.DataFactory.generateMetadata;
import static android.healthconnect.testing.shared.DataFactory.getBasalMetabolicRateRecord;
import static android.healthconnect.testing.shared.DataFactory.getChangeLogTokenRequestForTestRecordTypes;
import static android.healthconnect.testing.shared.DataFactory.getDataOrigin;
import static android.healthconnect.testing.shared.DataFactory.getDistanceRecord;
import static android.healthconnect.testing.shared.DataFactory.getHeartRateRecord;
import static android.healthconnect.testing.shared.DataFactory.getMetadataForId;
import static android.healthconnect.testing.shared.DataFactory.getStepsRecord;
import static android.healthconnect.testing.shared.DataFactory.getTestRecords;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.DATA_SOURCE_ID;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.FHIR_RESOURCE_ID_IMMUNIZATION;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createAllergyMedicalResource;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.createVaccineMedicalResource;
import static android.healthconnect.testing.shared.phr.PhrDataFactory.getCreateMedicalDataSourceRequest;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import static java.time.temporal.ChronoUnit.DAYS;
import static java.time.temporal.ChronoUnit.HOURS;
import static java.time.temporal.ChronoUnit.MILLIS;
import static java.time.temporal.ChronoUnit.MINUTES;

import android.content.Context;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.MedicalResourceId;
import android.health.connect.ReadRecordsRequestUsingIds;
import android.health.connect.RecordIdFilter;
import android.health.connect.changelog.ChangeLogTokenRequest;
import android.health.connect.changelog.ChangeLogTokenResponse;
import android.health.connect.changelog.ChangeLogsRequest;
import android.health.connect.changelog.ChangeLogsResponse;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.ExerciseRoute;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.InstantRecord;
import android.health.connect.datatypes.IntervalRecord;
import android.health.connect.datatypes.MedicalResource;
import android.health.connect.datatypes.Metadata;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.StepsRecord;
import android.healthconnect.testing.cts.PermissionUtils;
import android.healthconnect.testing.cts.PhrCtsTestUtils;
import android.healthconnect.testing.cts.TestUtils;
import android.healthconnect.testing.cts.testapphelpers.TestAppProxy;
import android.healthconnect.testing.shared.AssumptionCheckerRule;
import android.healthconnect.testing.shared.DeviceSupportUtils;
import android.healthconnect.testing.shared.recordfactory.ExerciseSessionRecordFactory;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.beta.Flags;

import com.google.common.collect.ImmutableList;
import com.google.common.truth.Correspondence;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** CTS test for API provided by HealthConnectManager. */
@AppModeFull(reason = "HealthConnectManager is not accessible to instant apps")
@RunWith(AndroidJUnit4.class)
public class HealthConnectChangeLogsTests {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final String mPackageName = mContext.getPackageName();

    private PhrCtsTestUtils mPhrCtsTestUtils;

    private static final TestAppProxy APP_A_WITH_READ_WRITE_PERMS =
            TestAppProxy.forPackageName("android.healthconnect.cts.testapp.readWritePerms.A");

    private static final Correspondence<ChangeLogsResponse.DeletedLog, Record>
            DELETED_LOG_TO_RECORD_CORRESPONDENCE =
                    Correspondence.from(
                            (deletedLog, record) ->
                                    deletedLog
                                            .getDeletedRecordId()
                                            .equals(record.getMetadata().getId()),
                            "has matching id");

    private static final Correspondence<ChangeLogsResponse.DeletedLog, String>
            DELETED_LOG_TO_STRING_ID_CORRESPONDENCE =
                    Correspondence.from(
                            (deletedLog, stringId) ->
                                    deletedLog.getDeletedRecordId().equals(stringId),
                            "has matching string id");

    private static final Correspondence<ChangeLogsResponse.DeletedMedicalResource, MedicalResource>
            DELETED_MEDICAL_RESOURCE_CORRESPONDENCE =
                    Correspondence.from(
                            (deletedMedicalResource, medicalResource) ->
                                    deletedMedicalResource
                                            .getDeletedMedicalResourceId()
                                            .equals(medicalResource.getId()),
                            "has matching medical resource id");

    private static final Correspondence<StepsRecord, StepsRecord> STEPS_RECORD_CORRESPONDENCE =
            Correspondence.from(
                    (record1, record2) ->
                            record1.getMetadata().getId().equals(record2.getMetadata().getId())
                                    && Objects.equals(
                                            record1.getMetadata().getClientRecordId(),
                                            record2.getMetadata().getClientRecordId())
                                    && record1.getCount() == record2.getCount(),
                    "has same id, same client id and same count");

    @Rule
    public AssumptionCheckerRule mSupportedHardwareRule =
            new AssumptionCheckerRule(
                    DeviceSupportUtils::isHealthConnectFullySupported,
                    "Tests should run on supported hardware only.");

    @Before
    public void setUp() throws Exception {
        HealthConnectManager manager = TestUtils.getHealthConnectManager();
        mPhrCtsTestUtils = new PhrCtsTestUtils(manager);
    }

    @After
    public void tearDown() throws InterruptedException {
        deleteAllDataFromHealthConnect();
    }

    @Test
    public void testGetChangeLogToken_forRecord_hasFieldsSet() {
        var dataOriginFilter = new DataOrigin.Builder().setPackageName("package.name").build();
        ChangeLogTokenRequest changeLogTokenRequest =
                new ChangeLogTokenRequest.Builder()
                        .addRecordType(StepsRecord.class)
                        .addDataOriginFilter(dataOriginFilter)
                        .build();

        assertThat(changeLogTokenRequest.getRecordTypes()).containsExactly(StepsRecord.class);
        assertThat(changeLogTokenRequest.getMedicalResourceTypes()).isEmpty();
        assertThat(changeLogTokenRequest.getDataOriginFilters()).containsExactly(dataOriginFilter);
    }

    @Test
    public void testGetChangeLogToken_forMedicalResource_hasFieldsSet() {
        var dataOriginFilter = new DataOrigin.Builder().setPackageName("package.name").build();
        ChangeLogTokenRequest changeLogTokenRequest =
                new ChangeLogTokenRequest.Builder()
                        .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_MEDICATIONS)
                        .addDataOriginFilter(dataOriginFilter)
                        .build();

        assertThat(changeLogTokenRequest.getRecordTypes()).isEmpty();
        assertThat(changeLogTokenRequest.getMedicalResourceTypes())
                .containsExactly(MEDICAL_RESOURCE_TYPE_MEDICATIONS);
        assertThat(changeLogTokenRequest.getDataOriginFilters()).containsExactly(dataOriginFilter);
    }

    @Test
    public void testGetChangeLogTokenRequest_emptyBothTypes_throwsException() {
        Throwable thrown =
                assertThrows(
                        IllegalStateException.class,
                        () -> new ChangeLogTokenRequest.Builder().build());
        assertThat(thrown)
                .hasMessageThat()
                .contains("At least one Record type or Medical Resource type must be set");
    }

    @Test
    public void testGetChangeLogTokenRequest_setBothTypes_throwsException_beforeBuild() {
        Throwable thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new ChangeLogTokenRequest.Builder()
                                        .addRecordType(StepsRecord.class)
                                        .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_MEDICATIONS));
        assertThat(thrown)
                .hasMessageThat()
                .contains("Record types and Medical Resource types can't both be set");
    }

    @Test
    public void testGetChangeLogTokenRequest_superRecordTypes_throwsException() {
        String errorMessage = "Requested record types must not contain any of ";
        Throwable thrown =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                new ChangeLogTokenRequest.Builder()
                                        .addRecordType(Record.class)
                                        .build());
        assertThat(thrown)
                .hasMessageThat()
                .isEqualTo(errorMessage + "[android.health.connect.datatypes.Record]");

        thrown =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                new ChangeLogTokenRequest.Builder()
                                        .addRecordType(HeartRateRecord.class)
                                        .addRecordType(InstantRecord.class)
                                        .addRecordType(IntervalRecord.class)
                                        .addRecordType(StepsRecord.class)
                                        .build());
        assertThat(thrown).hasMessageThat().startsWith(errorMessage);

        assertThat(thrown)
                .hasMessageThat()
                .contains("android.health.connect.datatypes.InstantRecord");
        assertThat(thrown)
                .hasMessageThat()
                .contains("android.health.connect.datatypes.IntervalRecord");

        assertThat(thrown)
                .hasMessageThat()
                .doesNotContain("android.health.connect.datatypes.HeartRateRecord");
        assertThat(thrown)
                .hasMessageThat()
                .doesNotContain("android.health.connect.datatypes.StepsRecord");
    }

    @Test
    public void testGetChangeLogs_hasFieldsSet() throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        assertThat(changeLogsRequest.getToken()).isEqualTo(tokenResponse.getToken());
        assertThat(changeLogsRequest.getPageSize()).isEqualTo(1000);
    }

    @Test
    public void testGetChangeLogsRequest_pageSizeOutOfBounds_throwsException()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());

        Throwable thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new ChangeLogsRequest.Builder(tokenResponse.getToken())
                                        .setPageSize(5001)
                                        .build());
        assertThat(thrown).hasMessageThat().isEqualTo("Maximum page size: 5000, requested: 5001");

        thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new ChangeLogsRequest.Builder(tokenResponse.getToken())
                                        .setPageSize(0)
                                        .build());
        assertThat(thrown).hasMessageThat().isEqualTo("Minimum page size: 1, requested: 0");

        thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new ChangeLogsRequest.Builder(tokenResponse.getToken())
                                        .setPageSize(-1)
                                        .build());
        assertThat(thrown).hasMessageThat().isEqualTo("Minimum page size: 1, requested: -1");
    }

    @Test
    public void testGetChangeLogsRequest_pageSizeWithinBounds_succeeds()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());

        assertThat(
                        new ChangeLogsRequest.Builder(tokenResponse.getToken())
                                .setPageSize(1)
                                .build()
                                .getPageSize())
                .isEqualTo(1);
        assertThat(
                        new ChangeLogsRequest.Builder(tokenResponse.getToken())
                                .setPageSize(5000)
                                .build()
                                .getPageSize())
                .isEqualTo(5000);
    }

    @Test
    public void testChangeLogs_invalidToken_throwsException() {
        Throwable thrown =
                assertThrows(
                        HealthConnectException.class,
                        () -> getChangeLogs(new ChangeLogsRequest.Builder("abc").build()));
        assertThat(thrown).hasMessageThat().contains("Invalid token");

        thrown =
                assertThrows(
                        HealthConnectException.class,
                        () -> getChangeLogs(new ChangeLogsRequest.Builder("").build()));
        assertThat(thrown).hasMessageThat().contains("Invalid token");
    }

    @Test
    public void testChangeLogs_noOperations_returnsEmptyChangelogs() throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_noOperations_returnsEmptyChangelogs_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestMedicalResourceTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_returnsUpsertedLogsOnly() throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords = insertRecords(getTestRecords());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).containsExactlyElementsIn(testRecords);
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_returnsUpsertedLogsOnly_phr() throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestMedicalResourceTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();
        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources())
                .containsExactlyElementsIn(testMedicalResources);
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_filterNonExistingDataOrigin_returnsEmptyLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        getChangeLogTokenRequestForTestRecordTypes()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder().setPackageName("random").build())
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        insertRecords(getTestRecords());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_filterNonExistingDataOrigin_returnsEmptyLogs_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        getChangeLogTokenRequestForTestMedicalResourceTypes()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder().setPackageName("random").build())
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();
        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDelete_filterNonExistingDataOrigin_returnsEmptyLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        getChangeLogTokenRequestForTestRecordTypes()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder().setPackageName("random").build())
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords = getTestRecords();
        List<Record> insertedRecords = insertRecords(testRecords);
        deleteRecords(insertedRecords);
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDelete_filterNonExistingDataOrigin_returnsEmptyLogs_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        getChangeLogTokenRequestForTestMedicalResourceTypes()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder().setPackageName("random").build())
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);
        mPhrCtsTestUtils.deleteResources(
                testMedicalResources.stream().map(MedicalResource::getId).toList());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_filterRecordType_returnsUpsertedLogs()
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder()
                                                .setPackageName(context.getPackageName())
                                                .build())
                                .addRecordType(StepsRecord.class)
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords = ImmutableList.of(getStepsRecord(), getHeartRateRecord());
        StepsRecord stepsRecord = (StepsRecord) insertRecords(testRecords).get(0);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).containsExactly(stepsRecord);
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_filterMedicalResourceType_returnsUpsertedLogs_phr()
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder()
                                                .setPackageName(context.getPackageName())
                                                .build())
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();
        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        MedicalResource vaccineMedicalResource =
                mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources).get(0);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).containsExactly(vaccineMedicalResource);
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDeleteDataById_returnsDeletedLogsOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords = insertRecords(getTestRecords());
        deleteRecords(testRecords);
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_RECORD_CORRESPONDENCE)
                .containsExactlyElementsIn(testRecords);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDeleteDataById_returnsDeletedLogsOnly_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestMedicalResourceTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);
        mPhrCtsTestUtils.deleteResources(
                testMedicalResources.stream().map(MedicalResource::getId).toList());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactlyElementsIn(testMedicalResources);
    }

    @Test
    public void testChangeLogs_insertAndDeleteByClientId_returnsDeletedLogsOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        StepsRecord stepsRecord = getStepsRecord(/* steps= */ 10, "stepsId");
        Record insertedRecord = insertRecord(stepsRecord);
        deleteRecordsByIdFilter(
                ImmutableList.of(RecordIdFilter.fromClientRecordId(StepsRecord.class, "stepsId")));
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_RECORD_CORRESPONDENCE)
                .containsExactly(insertedRecord);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertOldRecords_returnsAllUpsertedLogs_whenSelfRead()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        StepsRecord stepsRecord45DaysAgo = getStepsRecord_minusDays(45);
        StepsRecord stepsRecord20DaysAgo = getStepsRecord_minusDays(20);
        StepsRecord stepsRecord5DaysAgo = getStepsRecord_minusDays(5);
        List<Record> insertedRecords =
                insertRecords(
                        ImmutableList.of(
                                stepsRecord45DaysAgo, stepsRecord20DaysAgo, stepsRecord5DaysAgo));
        List<StepsRecord> expectedRecords =
                readRecords(
                        new ReadRecordsRequestUsingIds.Builder<>(StepsRecord.class)
                                .addId(insertedRecords.get(0).getMetadata().getId())
                                .addId(insertedRecords.get(1).getMetadata().getId())
                                .addId(insertedRecords.get(2).getMetadata().getId())
                                .build());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).containsExactlyElementsIn(expectedRecords);
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_otherAppInsertsOldRecords_doesNotReturnLogs() throws Exception {
        PermissionUtils.grantAllHealthPermissions(APP_A_WITH_READ_WRITE_PERMS.getPackageName());
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        StepsRecord stepsRecord45DaysAgo = getStepsRecord_minusDays(45);
        StepsRecord stepsRecord5DaysAgo = getStepsRecord_minusDays(5);
        List<String> insertedIds =
                APP_A_WITH_READ_WRITE_PERMS.insertRecords(
                        List.of(stepsRecord45DaysAgo, stepsRecord5DaysAgo));

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).hasSize(1);
        assertThat(response.getUpsertedRecords().get(0).getMetadata().getId())
                .isEqualTo(insertedIds.get(1));
    }

    @Test
    public void testChangeLogs_insertAndDeleteOldRecords_returnsAllDeletedLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords =
                insertRecords(
                        ImmutableList.of(
                                getStepsRecord_minusDays(45),
                                getStepsRecord_minusDays(20),
                                getStepsRecord_minusDays(5)));
        deleteRecords(testRecords);
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_RECORD_CORRESPONDENCE)
                .containsExactlyElementsIn(testRecords);
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDelete_recordFilter_onlyReturnsDeletedLogsForRecordType()
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder()
                                                .setPackageName(context.getPackageName())
                                                .build())
                                .addRecordType(StepsRecord.class)
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecords =
                insertRecords(ImmutableList.of(getStepsRecord(), getHeartRateRecord()));
        deleteRecords(testRecords);
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        StepsRecord stepsRecord = (StepsRecord) testRecords.get(0);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_RECORD_CORRESPONDENCE)
                .containsExactly(stepsRecord);
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndDelete_onlyReturnsDeletedLogsForMedicalResourceType()
            throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addDataOriginFilter(
                                        new DataOrigin.Builder()
                                                .setPackageName(context.getPackageName())
                                                .build())
                                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                                .build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);
        mPhrCtsTestUtils.deleteResources(
                testMedicalResources.stream().map(MedicalResource::getId).toList());
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources())
                .comparingElementsUsing(DELETED_MEDICAL_RESOURCE_CORRESPONDENCE)
                .containsExactly(testMedicalResources.get(0));
    }

    @Test
    public void testChangeLogs_insertAndUpdateById_returnsUpdateChangeLogOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        Metadata insertedRecordMetadata =
                insertRecords(
                                ImmutableList.of(
                                        getStepsRecord(
                                                /* steps= */ 10, new Metadata.Builder().build())))
                        .get(0)
                        .getMetadata();

        updateRecords(ImmutableList.of(getStepsRecord(/* steps= */ 123, insertedRecordMetadata)));
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords())
                .comparingElementsUsing(STEPS_RECORD_CORRESPONDENCE)
                .containsExactly(getStepsRecord(/* steps= */ 123, insertedRecordMetadata));
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertAndUpdateByClientId_returnsUpdateChangeLogOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();
        Metadata insertedRecordMetadata =
                insertRecords(ImmutableList.of(getStepsRecord(/* steps= */ 10, "stepsId")))
                        .get(0)
                        .getMetadata();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords())
                .comparingElementsUsing(STEPS_RECORD_CORRESPONDENCE)
                .containsExactly(getStepsRecord(/* steps= */ 10, insertedRecordMetadata));

        updateRecords(ImmutableList.of(getStepsRecord(/* steps= */ 123, "stepsId")));
        response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords())
                .comparingElementsUsing(STEPS_RECORD_CORRESPONDENCE)
                .containsExactly(getStepsRecord(/* steps= */ 123, insertedRecordMetadata));
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_updateByInsertingWithSameTimestamps_expectCorrectChangeLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();
        Instant startTime = Instant.now();
        Instant endTime = startTime.plusSeconds(1_000);
        // Insert a StepsRecord with startTime and endTime.
        Metadata insertedRecordMetadata =
                insertRecords(ImmutableList.of(getStepsRecord(/* steps= */ 10, startTime, endTime)))
                        .get(0)
                        .getMetadata();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords())
                .comparingElementsUsing(STEPS_RECORD_CORRESPONDENCE)
                .containsExactly(getStepsRecord(/* steps= */ 10, insertedRecordMetadata));

        // Insert another StepsRecord with the same startTime and endTime but different step count.
        // This insert is supposed to update the previous insert due to having the same dedupe hash,
        // see StorageUtils#getDedupeByteBuffer().
        insertRecords(ImmutableList.of(getStepsRecord(/* steps= */ 11, startTime, endTime)));

        response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords())
                .comparingElementsUsing(STEPS_RECORD_CORRESPONDENCE)
                .containsExactly(getStepsRecord(/* steps= */ 11, insertedRecordMetadata));
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertUpdateAndDeleteById_returnsDeleteChangeLogOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        Metadata insertedRecordMetadata =
                insertRecords(
                                ImmutableList.of(
                                        getStepsRecord(
                                                /* steps= */ 10, new Metadata.Builder().build())))
                        .get(0)
                        .getMetadata();
        assertThat(insertedRecordMetadata.getClientRecordId()).isNull();
        updateRecords(ImmutableList.of(getStepsRecord(/* steps= */ 123, insertedRecordMetadata)));
        deleteRecords(ImmutableList.of(getStepsRecord(/* steps= */ 123, insertedRecordMetadata)));
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_STRING_ID_CORRESPONDENCE)
                .containsExactly(insertedRecordMetadata.getId());
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insertUpdateAndDeleteByClientId_returnsDeleteChangeLogOnly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        String insertedRecordId = insertRecordAndGetId(getStepsRecord(/* steps= */ 10, "stepsId"));
        updateRecords(ImmutableList.of(getStepsRecord(/* steps= */ 123, "stepsId")));
        deleteRecordsByIdFilter(
                ImmutableList.of(RecordIdFilter.fromClientRecordId(StepsRecord.class, "stepsId")));
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs())
                .comparingElementsUsing(DELETED_LOG_TO_STRING_ID_CORRESPONDENCE)
                .containsExactly(insertedRecordId);
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_noOperations_withPageSize_returnsEmptyChangeLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_noOperations_withPageSize_returnsEmptyChangeLogs_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestMedicalResourceTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_withPageSize_doesNotExceedPageSize()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        List<Record> testRecords = insertRecords(getTestRecords());

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).containsExactly(testRecords.get(0));
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources()).isEmpty();
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_withPageSize_doesNotExceedPageSize_phr()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestMedicalResourceTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();
        var dataSource = mPhrCtsTestUtils.createDataSource(getCreateMedicalDataSourceRequest());
        List<MedicalResource> testMedicalResources = getTestMedicalResources(dataSource.getId());
        mPhrCtsTestUtils.upsertMedicalResources(testMedicalResources);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);

        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.getDeletedLogs()).isEmpty();
        assertThat(response.getUpsertedMedicalResources())
                .containsExactly(testMedicalResources.get(0));
        assertThat(response.getDeletedMedicalResources()).isEmpty();
    }

    @Test
    public void testChangeLogs_insert_withPageSize_paginatesThroughAllChangeLogs()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        List<Record> testRecord =
                ImmutableList.of(
                        getStepsRecord(),
                        getHeartRateRecord(),
                        getBasalMetabolicRateRecord(),
                        buildExerciseSession());
        insertRecords(testRecord);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.hasMorePages()).isTrue();
        assertThat(response.getUpsertedRecords()).hasSize(1);

        ChangeLogsRequest nextChangeLogsRequest =
                new ChangeLogsRequest.Builder(response.getNextChangesToken())
                        .setPageSize(1)
                        .build();
        ChangeLogsResponse nextResponse = getChangeLogs(nextChangeLogsRequest);

        assertThat(response.getUpsertedRecords()).hasSize(1);
        assertThat(nextResponse.hasMorePages()).isTrue();
        assertThat(nextResponse.getNextChangesToken()).isNotEqualTo(response.getNextChangesToken());

        nextChangeLogsRequest =
                new ChangeLogsRequest.Builder(nextResponse.getNextChangesToken()).build();
        nextResponse = getChangeLogs(nextChangeLogsRequest);

        assertThat(nextResponse.getUpsertedRecords()).hasSize(2);
        assertThat(nextResponse.hasMorePages()).isFalse();
    }

    // Test added for b/271607816 to make sure that getChangeLogs() method returns the requested
    // changelog token as nextPageToken in the response when it is the end of page.
    // ( i.e. hasMoreRecords is false)
    @Test
    public void testChangeLogs_checkToken_hasMorePages_False() throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());
        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).build();

        List<Record> testRecord = getTestRecords();
        insertRecords(testRecord);

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords().size()).isEqualTo(testRecord.size());
        assertThat(response.hasMorePages()).isFalse();

        ChangeLogsRequest newChangeLogsRequest =
                new ChangeLogsRequest.Builder(response.getNextChangesToken())
                        .setPageSize(2)
                        .build();
        ChangeLogsResponse newResponse = getChangeLogs(newChangeLogsRequest);

        assertThat(newResponse.getUpsertedRecords()).isEmpty();
        assertThat(newResponse.hasMorePages()).isFalse();
        assertThat(newResponse.getNextChangesToken()).isEqualTo(newChangeLogsRequest.getToken());
    }

    @Test
    public void testChangeLogs_operationCombinations_expectCorrectChangeLogs() throws Exception {
        Instant yesterday = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(MILLIS);

        // insert some unrelated records
        insertRecords(getTestRecords());
        StepsRecord preExistingStepsRecord =
                getStepsRecord(
                        /* steps= */ 3456,
                        yesterday.plus(4, HOURS),
                        yesterday.plus(5, HOURS),
                        /* clientId= */ "preExistingStepsRecord");
        String preExistingStepsId = insertRecordAndGetId(preExistingStepsRecord);
        StepsRecord updatedPreExistingStepsRecord =
                new StepsRecord.Builder(
                                getMetadataForId(preExistingStepsId, getDataOrigin(mPackageName)),
                                preExistingStepsRecord.getStartTime(),
                                preExistingStepsRecord.getEndTime(),
                                6543)
                        .build();
        String preExistingRecordId = insertRecordAndGetId(getDistanceRecord());
        // then get changes token. The above records shouldn't be included in the change logs.
        String changeToken =
                getChangeLogToken(
                                getChangeLogTokenRequestForTestRecordTypes()
                                        .addRecordType(DistanceRecord.class)
                                        .build())
                        .getToken();

        ImmutableList.Builder<Record> recordBuilder = ImmutableList.builder();
        for (int i = 0; i < 50; i++) {
            recordBuilder.add(
                    getStepsRecord(
                            i + 100,
                            yesterday.plus(i, MINUTES),
                            yesterday.plus(i + 1, MINUTES),
                            "stepsId_" + i));
        }
        for (int i = 0; i < 50; i++) {
            int heartRate = (int) (Math.random() * 30) + 80;
            recordBuilder.add(
                    getHeartRateRecord(heartRate, yesterday.plus(i, MINUTES), "heartRateId_" + i));
        }
        List<Record> records = insertRecords(recordBuilder.build());

        StepsRecord stepsRecordToUpdate = (StepsRecord) records.get(2);
        StepsRecord updatedStepsRecord =
                new StepsRecord.Builder(
                                getMetadataForId(
                                        stepsRecordToUpdate.getMetadata().getId(),
                                        getDataOrigin(mPackageName)), // workaround for b/325029194
                                stepsRecordToUpdate.getStartTime(),
                                stepsRecordToUpdate.getEndTime(),
                                /* count= */ 9876)
                        .build();
        HeartRateRecord heartRateRecordToUpdate = (HeartRateRecord) records.get(68);
        HeartRateRecord updatedHeartRateRecord =
                new HeartRateRecord.Builder(
                                getMetadataForId(
                                        heartRateRecordToUpdate.getMetadata().getId(),
                                        getDataOrigin(mPackageName)),
                                heartRateRecordToUpdate.getStartTime(),
                                heartRateRecordToUpdate.getEndTime(),
                                List.of(
                                        new HeartRateRecord.HeartRateSample(
                                                150, heartRateRecordToUpdate.getStartTime())))
                        .build();
        // Update steps record, only the updated value should appear in upsert change log
        updateRecords(
                List.of(updatedPreExistingStepsRecord, updatedStepsRecord, updatedHeartRateRecord));

        deleteRecordsByIdFilter(
                List.of(
                        // Delete updated HR record, it should not appear in upsert change log
                        RecordIdFilter.fromId(
                                HeartRateRecord.class,
                                updatedHeartRateRecord.getMetadata().getId()),
                        RecordIdFilter.fromClientRecordId(
                                StepsRecord.class,
                                records.get(6).getMetadata().getClientRecordId()),
                        RecordIdFilter.fromId(DistanceRecord.class, preExistingRecordId)));
        List<String> expectedDeletedIds =
                List.of(
                        updatedHeartRateRecord.getMetadata().getId(),
                        records.get(6).getMetadata().getId(),
                        preExistingRecordId);

        ChangeLogsResponse response =
                getChangeLogs(new ChangeLogsRequest.Builder(changeToken).build());
        List<String> updatedIdsFromLog =
                response.getUpsertedRecords().stream()
                        .map(log -> log.getMetadata().getId())
                        .toList();
        List<String> deletedIdsFromLog =
                response.getDeletedLogs().stream()
                        .map(ChangeLogsResponse.DeletedLog::getDeletedRecordId)
                        .collect(Collectors.toList());

        // inserted 50*2 - deleted 2 + updated pre-existing 1
        assertThat(response.getUpsertedRecords()).hasSize(99);
        assertThat(updatedIdsFromLog).doesNotContain(updatedHeartRateRecord.getMetadata().getId());
        assertThat(response.getUpsertedRecords()).contains(updatedPreExistingStepsRecord);
        assertThat(response.getUpsertedRecords()).doesNotContain(stepsRecordToUpdate);
        assertThat(response.getUpsertedRecords()).contains(updatedStepsRecord);
        assertThat(deletedIdsFromLog).containsExactlyElementsIn(expectedDeletedIds);
    }

    @Test
    public void testDeletedLog_hasFieldsSet() {
        var id = UUID.randomUUID().toString();
        var time = Instant.ofEpochMilli(1234567890);

        var deletedLog = new ChangeLogsResponse.DeletedLog(id, time);

        assertThat(deletedLog.getDeletedRecordId()).isEqualTo(id);
        assertThat(deletedLog.getDeletedTime()).isEqualTo(time);
    }

    @Test
    public void testDeletedMedicalResource_hasFieldsSet() {
        var id =
                new MedicalResourceId(
                        DATA_SOURCE_ID,
                        FHIR_RESOURCE_TYPE_IMMUNIZATION,
                        FHIR_RESOURCE_ID_IMMUNIZATION);
        var time = Instant.ofEpochMilli(1234567890);

        var deletedMedicalResource = new ChangeLogsResponse.DeletedMedicalResource(id, time);

        assertThat(deletedMedicalResource.getDeletedMedicalResourceId()).isEqualTo(id);
        assertThat(deletedMedicalResource.getDataSourceId()).isEqualTo(DATA_SOURCE_ID);
        assertThat(deletedMedicalResource.getDeletedTime()).isEqualTo(time);
    }

    @Test
    @RequiresFlagsEnabled({
        Flags.FLAG_CHANGE_LOGS_PAGINATION_V2,
        Flags.FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2
    })
    public void changeLogs_multipleRecordsInSingleTransaction_paginatedCorrectly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());

        List<Record> testRecords =
                List.of(
                        getStepsRecord_minusDays(3),
                        getStepsRecord_minusDays(2),
                        getStepsRecord_minusDays(1));
        insertRecords(testRecords);

        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        // Page 1
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(1);
        assertThat(response.hasMorePages()).isTrue();

        // Page 2 - read with size 2 for variation, should return remaining 2 records
        changeLogsRequest =
                new ChangeLogsRequest.Builder(response.getNextChangesToken())
                        .setPageSize(2)
                        .build();
        response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(2);
        assertThat(response.hasMorePages()).isFalse();
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_CHANGE_LOGS_PAGINATION_V2)
    public void changeLogs_multipleRecordsInSingleTransaction_flagDisabled_returnsAllRecords()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(getChangeLogTokenRequestForTestRecordTypes().build());

        List<Record> testRecords =
                List.of(
                        getStepsRecord_minusDays(3),
                        getStepsRecord_minusDays(2),
                        getStepsRecord_minusDays(1));
        insertRecords(testRecords);

        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(1).build();

        // Should return all 3 records because they are in the same transaction row
        // and pagination v2 is disabled
        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(3);
        assertThat(response.hasMorePages()).isFalse();

        // Next page should be empty
        changeLogsRequest =
                new ChangeLogsRequest.Builder(response.getNextChangesToken())
                        .setPageSize(1)
                        .build();
        response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).isEmpty();
        assertThat(response.hasMorePages()).isFalse();
    }

    private static StepsRecord getStepsRecord_minusDays(int days) {
        return new StepsRecord.Builder(
                        generateMetadata(),
                        Instant.now().minus(days, ChronoUnit.DAYS).truncatedTo(MILLIS),
                        Instant.now()
                                .minus(days, ChronoUnit.DAYS)
                                .plusMillis(1000)
                                .truncatedTo(MILLIS),
                        10)
                .build();
    }

    @Test
    @RequiresFlagsEnabled({
        Flags.FLAG_CHANGE_LOGS_PAGINATION_V2,
        Flags.FLAG_CHANGE_LOGS_ROW_OFFSET_DB_V2
    })
    public void changeLogs_sampleCountExceedsLimit_paginatedCorrectly()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(ExerciseSessionRecord.class)
                                .build());

        Instant startTime = Instant.now().minus(20, DAYS);
        List<ExerciseSessionRecord> records = new ArrayList<>();
        // 15000 locations * 3 weight = 45000 weight per record.
        // 6 records * 45000 = 270000 > 250000 limit.
        for (int i = 0; i < 6; i++) {
            Instant recordStart = startTime.plus(i * 2, DAYS);
            ExerciseRoute route =
                    ExerciseSessionRecordFactory.getRouteWithNLocations(recordStart, 15000);
            records.add(
                    ExerciseSessionRecordFactory.getExerciseSessionWithRoute(
                            "ex_id_" + i, recordStart, route));
        }

        for (ExerciseSessionRecord record : records) {
            insertRecords(List.of(record));
        }

        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(10).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(5);
        List<String> clientIds =
                response.getUpsertedRecords().stream()
                        .map(r -> r.getMetadata().getClientRecordId())
                        .toList();
        assertThat(clientIds)
                .containsExactly("ex_id_0", "ex_id_1", "ex_id_2", "ex_id_3", "ex_id_4");
        assertThat(response.hasMorePages()).isTrue();

        changeLogsRequest =
                new ChangeLogsRequest.Builder(response.getNextChangesToken())
                        .setPageSize(10)
                        .build();
        response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(1);
        assertThat(response.getUpsertedRecords().get(0).getMetadata().getClientRecordId())
                .isEqualTo("ex_id_5");
        assertThat(response.hasMorePages()).isFalse();
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_CHANGE_LOGS_PAGINATION_V2)
    public void changeLogs_sampleCountExceedsLimit_flagDisabled_returnsAllRecords()
            throws InterruptedException {
        ChangeLogTokenResponse tokenResponse =
                getChangeLogToken(
                        new ChangeLogTokenRequest.Builder()
                                .addRecordType(ExerciseSessionRecord.class)
                                .build());

        Instant startTime = Instant.now().minus(20, DAYS);
        List<ExerciseSessionRecord> records = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Instant recordStart = startTime.plus(i * 2, DAYS);
            ExerciseRoute route =
                    ExerciseSessionRecordFactory.getRouteWithNLocations(recordStart, 15000);
            records.add(
                    ExerciseSessionRecordFactory.getExerciseSessionWithRoute(
                            "ex_id_" + i, recordStart, route));
        }

        for (ExerciseSessionRecord record : records) {
            insertRecords(List.of(record));
        }

        ChangeLogsRequest changeLogsRequest =
                new ChangeLogsRequest.Builder(tokenResponse.getToken()).setPageSize(10).build();

        ChangeLogsResponse response = getChangeLogs(changeLogsRequest);
        assertThat(response.getUpsertedRecords()).hasSize(6);
        List<String> clientIds =
                response.getUpsertedRecords().stream()
                        .map(r -> r.getMetadata().getClientRecordId())
                        .toList();
        assertThat(clientIds)
                .containsExactly("ex_id_0", "ex_id_1", "ex_id_2", "ex_id_3", "ex_id_4", "ex_id_5");
        assertThat(response.hasMorePages()).isFalse();
    }

    private static List<MedicalResource> getTestMedicalResources(String dataSourceId) {
        return List.of(
                createVaccineMedicalResource(dataSourceId),
                createAllergyMedicalResource(dataSourceId));
    }

    private static ChangeLogTokenRequest.Builder
            getChangeLogTokenRequestForTestMedicalResourceTypes() {
        return new ChangeLogTokenRequest.Builder()
                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_VACCINES)
                .addMedicalResourceType(MEDICAL_RESOURCE_TYPE_ALLERGIES_INTOLERANCES);
    }
}
