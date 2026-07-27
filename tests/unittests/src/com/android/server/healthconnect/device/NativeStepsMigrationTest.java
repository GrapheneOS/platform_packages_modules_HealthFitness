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

package com.android.server.healthconnect.device;

import static android.health.connect.Constants.DEFAULT_LONG;
import static android.health.connect.HealthDataCategory.ACTIVITY;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_PHONE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_UNKNOWN;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_BLOOD_PRESSURE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildBloodPressureRecord;
import static android.healthconnect.testing.unittest.RecordInternalFactory.buildStepsRecord;

import static com.android.server.healthconnect.device.DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE;
import static com.android.server.healthconnect.device.NativeStepsMigration.MIGRATION_STATE_PREFERENCE_KEY;
import static com.android.server.healthconnect.device.NativeStepsMigration.STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY;
import static com.android.server.healthconnect.device.NativeStepsMigration.STEPS_MIGRATION_ATTEMPTS_THRESHOLD;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorLong;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.health.connect.datatypes.BloodPressureRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.AppInfoInternal;
import android.health.connect.internal.datatypes.RecordInternal;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.mocks.AndroidPackageMocker;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.common.changelog.ChangeLogsHelper;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.preferences.PreferenceHelper;
import com.android.server.healthconnect.fitness.helpers.DeviceDataProviderMetadataHelper;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.fitness.recordhelpers.StepsRecordHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.storage.HealthConnectContext;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.ReadTableRequest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.List;

@RunWith(AndroidJUnit4.class)
@EnableFlags({
    Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
    Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
    com.android.healthfitness.beta.Flags.FLAG_NATIVE_STEPS_RECORDS_MIGRATION,
})
public class NativeStepsMigrationTest {
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final TemporaryFolder mEnvironmentDataDir = new TemporaryFolder();

    private static final String LEGACY_DDP_PACKAGE = DEVICE_DATA_PROVIDER_PACKAGE;

    @Mock private PreferenceHelper mPreferenceHelper;
    private FakeSerialDeviceDataProviderManager mDeviceDataProviderManager;

    private TransactionManager mTransactionManager;
    private AppInfoHelper mAppInfoHelper;
    private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    private DeviceDataProviderMetadataHelper mDeviceDataProviderMetadataHelper;
    private FitnessTestUtils mFitnessTestUtils;
    private HealthConnectInjector mHealthConnectInjector;
    private NativeStepsMigration mNativeStepsMigration;

    @Before
    public void setUp() throws PackageManager.NameNotFoundException {
        Context context = spy(InstrumentationRegistry.getInstrumentation().getContext());
        AndroidPackageMocker.addToContext(context);
        HealthConnectContext hcContext =
                HealthConnectContext.create(
                        context, context.getUser(), null, mEnvironmentDataDir.getRoot());

        HealthConnectThreadScheduler threadScheduler = mock(HealthConnectThreadScheduler.class);
        doAnswer(
                        invocation -> {
                            Runnable runnable = invocation.getArgument(0);
                            runnable.run();
                            return null;
                        })
                .when(threadScheduler)
                .scheduleInternalTask(any(Runnable.class));

        mHealthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setPreferenceHelper(mPreferenceHelper)
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .setDeviceDataProviderManager(mDeviceDataProviderManager)
                        .setDeviceDataSourceHelper(new FakeSerialDeviceDataSourceHelper())
                        .setThreadScheduler(threadScheduler)
                        .build();
        mTransactionManager = spy(mHealthConnectInjector.getTransactionManager());
        mAppInfoHelper = mHealthConnectInjector.getAppInfoHelper();
        mHealthDataCategoryPriorityHelper =
                mHealthConnectInjector.getHealthDataCategoryPriorityHelper();
        mDeviceDataProviderMetadataHelper =
                mHealthConnectInjector.getDeviceDataProviderMetadataHelper();
        mFitnessTestUtils = new FitnessTestUtils(mHealthConnectInjector);

        mDeviceDataProviderManager =
                spy(
                        new FakeSerialDeviceDataProviderManager(
                                hcContext,
                                mHealthConnectInjector.getDeviceInfoHelper(),
                                mHealthConnectInjector.getAppInfoHelper(),
                                mHealthConnectInjector.getDeviceDataSourceHelper(),
                                mHealthConnectInjector.getDeviceDataSourcesHelper(),
                                mHealthConnectInjector.getDeviceDataProviderMetadataHelper(),
                                mHealthConnectInjector.getFitnessRecordUpsertHelper(),
                                mHealthConnectInjector.getFitnessRecordReadHelper(),
                                mHealthConnectInjector.getFitnessRecordDeleteHelper(),
                                mHealthConnectInjector.getSyntheticPackageNameCreator(),
                                mPreferenceHelper,
                                mHealthConnectInjector.getHealthDataCategoryPriorityHelper(),
                                mHealthConnectInjector.getInternalHealthConnectMappings(),
                                mHealthConnectInjector.getHealthConnectMappings(),
                                true));

        mNativeStepsMigration =
                new NativeStepsMigration(
                        mTransactionManager,
                        mPreferenceHelper,
                        mDeviceDataProviderMetadataHelper,
                        mDeviceDataProviderManager,
                        mAppInfoHelper,
                        mHealthDataCategoryPriorityHelper);
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        clearInvocations(mPreferenceHelper);
    }

    @After
    public void tearDown() {
        clearInvocations(mPreferenceHelper);
    }

    @Test
    public void migrate_preferenceSetToTrue_migrationStopsEarly() {
        when(mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY))
                .thenReturn(String.valueOf(true));

        mNativeStepsMigration.migrate();

        verify(mPreferenceHelper).getPreference(MIGRATION_STATE_PREFERENCE_KEY);
        verifyNoInteractions(mTransactionManager);
    }

    @Test
    public void migrate_attemptsExceeded_stopsEarly() {
        when(mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY))
                .thenReturn(String.valueOf(false));
        when(mPreferenceHelper.getPreference(STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY))
                .thenReturn(String.valueOf(STEPS_MIGRATION_ATTEMPTS_THRESHOLD));

        mNativeStepsMigration.migrate();

        verify(mPreferenceHelper).getPreference(STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY);
        verifyNoInteractions(mTransactionManager);
    }

    @Test
    public void migrate_deviceNotAdvertised_failureIncrementsAttempts() {
        when(mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY))
                .thenReturn(String.valueOf(false));
        when(mPreferenceHelper.getPreference(STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY))
                .thenReturn(String.valueOf(0));
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mNativeStepsMigration.migrate();

        verify(mPreferenceHelper)
                .insertOrReplacePreference(
                        STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY, String.valueOf(1));
        verify(mPreferenceHelper, never())
                .insertOrReplacePreference(MIGRATION_STATE_PREFERENCE_KEY, String.valueOf(true));
    }

    @Test
    public void migrate_withNoLegacyEntry_stopsEarly_preferenceSetToTrue() {
        when(mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY))
                .thenReturn(String.valueOf(false));

        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();

        mNativeStepsMigration.migrate();

        verifyNoInteractions(mTransactionManager);
        verify(mPreferenceHelper)
                .insertOrReplacePreference(MIGRATION_STATE_PREFERENCE_KEY, String.valueOf(true));
    }

    @Test
    public void migrate_migrationSucceeds_preferenceSetToTrue() {
        when(mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY))
                .thenReturn(String.valueOf(false));

        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mNativeStepsMigration.migrate();

        verify(mPreferenceHelper)
                .insertOrReplacePreference(MIGRATION_STATE_PREFERENCE_KEY, String.valueOf(true));
    }

    @Test
    public void migrate_recordsMigratedCorrectly() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mFitnessTestUtils.insertRecords(
                DEVICE_DATA_PROVIDER_PACKAGE, buildStepsRecord(1000, 2000, 100));

        AppInfoInternal androidAppInfo =
                mAppInfoHelper.getAppInfoMap().get(DEVICE_DATA_PROVIDER_PACKAGE);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        List<RecordInternal<?>> initialRecords =
                mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);
        assertThat(initialRecords).hasSize(1);
        RecordInternal<?> initialRecord = initialRecords.get(0);

        assertThat(initialRecord.getPackageName()).isEqualTo(DEVICE_DATA_PROVIDER_PACKAGE);
        assertThat(initialRecord.getAppInfoId()).isEqualTo(androidAppInfo.getId());
        assertThat(initialRecord.getDeviceType()).isEqualTo(DEVICE_TYPE_UNKNOWN);
        assertThat(initialRecord.getDeviceDataProviderId()).isEqualTo(DEFAULT_LONG);

        mNativeStepsMigration.migrate();

        List<RecordInternal<?>> migratedRecords =
                mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);
        assertThat(migratedRecords).hasSize(1);
        RecordInternal<?> migratedRecord = migratedRecords.get(0);

        assertThat(migratedRecord.getPackageName())
                .isEqualTo(mDeviceDataProviderManager.getStableCurrentDeviceId());
        assertThat(migratedRecord.getAppInfoId()).isEqualTo(spnAppInfo.getId());
        assertThat(migratedRecord.getDeviceType()).isEqualTo(DEVICE_TYPE_PHONE);
        assertThat(migratedRecord.getDeviceDataProviderId()).isEqualTo(1);

        // Verify DB columns manually to check device_info_id
        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(StepsRecordHelper.STEPS_TABLE_NAME))) {
            assertThat(cursor.moveToFirst()).isTrue();
            assertThat(getCursorLong(cursor, StepsRecordHelper.DEVICE_INFO_ID_COLUMN_NAME))
                    .isEqualTo(1);
        }
    }

    @Test
    public void migrate_otherRecordsUnchanged() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String otherPackage = "package.A";
        mFitnessTestUtils.insertApp(otherPackage);
        mFitnessTestUtils.insertRecords(otherPackage, buildStepsRecord(1000, 2000, 100));

        AppInfoInternal otherPackageAppInfo = mAppInfoHelper.getAppInfoMap().get(otherPackage);

        List<RecordInternal<?>> initialRecords =
                mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);
        assertThat(initialRecords).hasSize(1);
        RecordInternal<?> initialRecord = initialRecords.get(0);

        assertThat(initialRecord.getPackageName()).isEqualTo(otherPackage);
        assertThat(initialRecord.getAppInfoId()).isEqualTo(otherPackageAppInfo.getId());
        assertThat(initialRecord.getDeviceType()).isEqualTo(DEVICE_TYPE_UNKNOWN);
        assertThat(initialRecord.getDeviceDataProviderId()).isEqualTo(DEFAULT_LONG);

        mNativeStepsMigration.migrate();

        List<RecordInternal<?>> postMigrationRecords =
                mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);
        assertThat(postMigrationRecords).hasSize(1);
        RecordInternal<?> postMigrationRecord = postMigrationRecords.get(0);

        assertThat(postMigrationRecord.getPackageName()).isEqualTo(otherPackage);
        assertThat(postMigrationRecord.getAppInfoId()).isEqualTo(otherPackageAppInfo.getId());
        assertThat(postMigrationRecord.getDeviceType()).isEqualTo(DEVICE_TYPE_UNKNOWN);
        assertThat(postMigrationRecord.getDeviceDataProviderId()).isEqualTo(DEFAULT_LONG);

        // Verify DB columns manually to check device_info_id
        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(StepsRecordHelper.STEPS_TABLE_NAME))) {
            assertThat(cursor.moveToFirst()).isTrue();
            assertThat(getCursorLong(cursor, StepsRecordHelper.DEVICE_INFO_ID_COLUMN_NAME))
                    .isNotEqualTo(1);
        }
    }

    @Test
    public void migrate_withAndroidContributingStepsAndSpnNone_switchesRecordTypesUsed() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mFitnessTestUtils.insertRecords(LEGACY_DDP_PACKAGE, buildStepsRecord(1000, 2000, 100));

        // Needed to call so that record types used is set
        mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);

        AppInfoInternal androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).containsExactly(RECORD_TYPE_STEPS);
        assertThat(spnAppInfo.getRecordTypesUsed()).isNull();

        mNativeStepsMigration.migrate();

        androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);
        spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).isNull();
        assertThat(spnAppInfo.getRecordTypesUsed()).containsExactly(RECORD_TYPE_STEPS);
    }

    @Test
    public void migrate_withAndroidAndSpnContributingSteps_mergesRecordTypesUsed() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mFitnessTestUtils.insertRecords(LEGACY_DDP_PACKAGE, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(
                mDeviceDataProviderManager.getStableCurrentDeviceId(),
                buildStepsRecord(3000, 4000, 200));
        mFitnessTestUtils.insertRecords(
                mDeviceDataProviderManager.getStableCurrentDeviceId(),
                buildBloodPressureRecord(100, 1, 1));

        // Needed to call so that record types used is set
        mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);
        mFitnessTestUtils.readAllRecordsOfType("", BloodPressureRecord.class);

        AppInfoInternal androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).containsExactly(RECORD_TYPE_STEPS);
        assertThat(spnAppInfo.getRecordTypesUsed())
                .containsExactly(RECORD_TYPE_STEPS, RECORD_TYPE_BLOOD_PRESSURE);

        mNativeStepsMigration.migrate();

        androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);
        spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).isNull();
        assertThat(spnAppInfo.getRecordTypesUsed())
                .containsExactly(RECORD_TYPE_STEPS, RECORD_TYPE_BLOOD_PRESSURE);
    }

    @Test
    public void migrate_withSpnButNotAndroidContributingSteps_keepsRecordTypesUsedUnchanged() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        mFitnessTestUtils.insertRecords(
                mDeviceDataProviderManager.getStableCurrentDeviceId(),
                buildStepsRecord(3000, 4000, 200));
        mFitnessTestUtils.insertRecords(
                mDeviceDataProviderManager.getStableCurrentDeviceId(),
                buildBloodPressureRecord(100, 1, 1));

        // Needed to call so that record types used is set
        mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);

        AppInfoInternal androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).isNull();
        assertThat(spnAppInfo.getRecordTypesUsed())
                .containsExactly(RECORD_TYPE_STEPS, RECORD_TYPE_BLOOD_PRESSURE);

        mNativeStepsMigration.migrate();

        androidAppInfo = mAppInfoHelper.getAppInfoMap().get(LEGACY_DDP_PACKAGE);
        spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(androidAppInfo.getRecordTypesUsed()).isNull();
        assertThat(spnAppInfo.getRecordTypesUsed())
                .containsExactly(RECORD_TYPE_STEPS, RECORD_TYPE_BLOOD_PRESSURE);
    }

    @Test
    public void migrate_otherContributorsUnchanged() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String otherPackage = "package.A";
        mFitnessTestUtils.insertApp(otherPackage);
        mFitnessTestUtils.insertRecords(otherPackage, buildStepsRecord(1000, 2000, 100));

        // Needed to call so that record types used is set
        mFitnessTestUtils.readAllRecordsOfType("", StepsRecord.class);

        AppInfoInternal otherPackageAppInfo = mAppInfoHelper.getAppInfoMap().get(otherPackage);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(otherPackageAppInfo.getRecordTypesUsed()).containsExactly(RECORD_TYPE_STEPS);
        assertThat(spnAppInfo.getRecordTypesUsed()).isNull();

        mNativeStepsMigration.migrate();

        otherPackageAppInfo = mAppInfoHelper.getAppInfoMap().get(otherPackage);
        spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        assertThat(otherPackageAppInfo.getRecordTypesUsed()).containsExactly(RECORD_TYPE_STEPS);
        assertThat(spnAppInfo.getRecordTypesUsed()).isNull();
    }

    @Test
    public void migrate_changeLogsMigratedCorrectly() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        // Insert records to generate change logs
        mFitnessTestUtils.insertRecords(
                DEVICE_DATA_PROVIDER_PACKAGE, buildStepsRecord(1000, 2000, 100));

        AppInfoInternal androidAppInfo =
                mAppInfoHelper.getAppInfoMap().get(DEVICE_DATA_PROVIDER_PACKAGE);

        AppInfoInternal spnAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());

        try (Cursor cursor =
                mTransactionManager.read(new ReadTableRequest(ChangeLogsHelper.TABLE_NAME))) {
            assertThat(cursor.moveToFirst()).isTrue();
            assertThat(getCursorLong(cursor, ChangeLogsHelper.APP_ID_COLUMN_NAME))
                    .isEqualTo(androidAppInfo.getId());
        }

        mNativeStepsMigration.migrate();

        try (Cursor cursor =
                mTransactionManager.read(new ReadTableRequest(ChangeLogsHelper.TABLE_NAME))) {
            assertThat(cursor.moveToFirst()).isTrue();
            assertThat(getCursorLong(cursor, ChangeLogsHelper.APP_ID_COLUMN_NAME))
                    .isEqualTo(spnAppInfo.getId());
        }
    }

    @Test
    public void migrate_withAndroidButNotSpn_androidReplacedWithSpnInPriorityList() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String packageA = "package.A";
        String packageB = "package.B";

        mFitnessTestUtils.insertApp(packageA);
        mFitnessTestUtils.insertApp(packageB);

        mFitnessTestUtils.insertRecords(packageA, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(packageB, buildStepsRecord(3000, 4000, 100));
        mFitnessTestUtils.insertRecords(LEGACY_DDP_PACKAGE, buildStepsRecord(4000, 5000, 300));

        mHealthDataCategoryPriorityHelper.setPriorityOrder(
                ACTIVITY, List.of(packageA, LEGACY_DDP_PACKAGE, packageB));

        mNativeStepsMigration.migrate();

        List<String> priorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        assertThat(priorityList)
                .containsExactly(
                        packageA, mDeviceDataProviderManager.getStableCurrentDeviceId(), packageB)
                .inOrder();
    }

    @Test
    public void migrate_withAndroidFirstAndThenSpn_spnMovesUpInPriorityList() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String packageA = "package.A";
        String packageB = "package.B";

        mFitnessTestUtils.insertApp(packageA);
        mFitnessTestUtils.insertApp(packageB);

        mFitnessTestUtils.insertRecords(packageA, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(packageB, buildStepsRecord(3000, 4000, 100));
        mFitnessTestUtils.insertRecords(LEGACY_DDP_PACKAGE, buildStepsRecord(5000, 5000, 300));

        mHealthDataCategoryPriorityHelper.setPriorityOrder(
                ACTIVITY,
                List.of(
                        packageA,
                        LEGACY_DDP_PACKAGE,
                        packageB,
                        mDeviceDataProviderManager.getStableCurrentDeviceId()));

        mNativeStepsMigration.migrate();

        List<String> priorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        assertThat(priorityList)
                .containsExactly(
                        packageA, mDeviceDataProviderManager.getStableCurrentDeviceId(), packageB)
                .inOrder();
    }

    @Test
    public void migrate_withSpnFirstAndThenAndroid_removesAndroidFromPriorityList() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String packageA = "package.A";
        String packageB = "package.B";

        mFitnessTestUtils.insertApp(packageA);
        mFitnessTestUtils.insertApp(packageB);

        mFitnessTestUtils.insertRecords(packageA, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(packageB, buildStepsRecord(3000, 4000, 100));
        mFitnessTestUtils.insertRecords(LEGACY_DDP_PACKAGE, buildStepsRecord(5000, 5000, 300));

        mHealthDataCategoryPriorityHelper.setPriorityOrder(
                ACTIVITY,
                List.of(
                        packageA,
                        mDeviceDataProviderManager.getStableCurrentDeviceId(),
                        packageB,
                        LEGACY_DDP_PACKAGE));

        mNativeStepsMigration.migrate();

        List<String> priorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        assertThat(priorityList)
                .containsExactly(
                        packageA, mDeviceDataProviderManager.getStableCurrentDeviceId(), packageB)
                .inOrder();
    }

    @Test
    public void migrate_withSpnButNotAndroid_priorityListDoesNotChange() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String packageA = "package.A";
        String packageB = "package.B";

        mFitnessTestUtils.insertApp(packageA);
        mFitnessTestUtils.insertApp(packageB);

        mFitnessTestUtils.insertRecords(packageA, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(packageB, buildStepsRecord(3000, 4000, 100));

        mHealthDataCategoryPriorityHelper.setPriorityOrder(
                ACTIVITY,
                List.of(packageA, mDeviceDataProviderManager.getStableCurrentDeviceId(), packageB));

        mNativeStepsMigration.migrate();

        List<String> priorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        assertThat(priorityList)
                .containsExactly(
                        packageA, mDeviceDataProviderManager.getStableCurrentDeviceId(), packageB)
                .inOrder();
    }

    @Test
    public void migrate_neitherAndroidOrSpn_priorityListDoesNotChange() {
        mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
        mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
        mFitnessTestUtils.insertApp(LEGACY_DDP_PACKAGE);

        String packageA = "package.A";
        String packageB = "package.B";

        mFitnessTestUtils.insertApp(packageA);
        mFitnessTestUtils.insertApp(packageB);

        mFitnessTestUtils.insertRecords(packageA, buildStepsRecord(1000, 2000, 100));
        mFitnessTestUtils.insertRecords(packageB, buildStepsRecord(3000, 4000, 100));

        mHealthDataCategoryPriorityHelper.setPriorityOrder(ACTIVITY, List.of(packageA, packageB));

        mNativeStepsMigration.migrate();

        List<String> priorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        assertThat(priorityList).containsExactly(packageA, packageB).inOrder();
    }
}
