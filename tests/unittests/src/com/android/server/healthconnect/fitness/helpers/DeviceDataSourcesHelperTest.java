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

package com.android.server.healthconnect.fitness.helpers;

import static android.health.connect.datatypes.Device.DEVICE_TYPE_PHONE;
import static android.health.connect.datatypes.Device.DEVICE_TYPE_WATCH;

import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorInt;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorLong;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorString;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getIntegerAndConvertToBoolean;

import static com.google.common.truth.Truth.assertThat;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.health.connect.datatypes.Device;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.SymptomRecord;
import android.health.connect.device.DeviceDataAdvertisement;
import android.health.connect.device.DeviceDataTypeAdvertisement;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.common.metadata.SyntheticPackageNameCreator;
import com.android.server.healthconnect.fitness.recordhelpers.RecordHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.CreateTableRequest;
import com.android.server.healthconnect.storage.request.ReadTableRequest;
import com.android.server.healthconnect.storage.request.UpsertTableRequest;
import com.android.server.healthconnect.storage.utils.StorageUtils;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
@EnableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
public class DeviceDataSourcesHelperTest {

    @Rule public final MockitoRule mockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    private static final String TEST_APP_PACKAGE = "com.test.app";
    private static final String DISPLAY_NAME = "Test Pixel";
    private static final String DEVICE_ID = "1234";

    private DeviceDataSourcesHelper mDeviceDataSourcesHelper;
    private TransactionManager mTransactionManager;
    private HealthConnectMappings mHealthConnectMappings;
    private Device mDevice;
    private SyntheticPackageNameCreator mSyntheticPackageNameCreator;
    private AppInfoHelper mAppInfoHelper;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectInjector healthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mTransactionManager = healthConnectInjector.getTransactionManager();
        mHealthConnectMappings = healthConnectInjector.getHealthConnectMappings();
        mDeviceDataSourcesHelper =
                new DeviceDataSourcesHelper(
                        healthConnectInjector.getDatabaseHelpers(),
                        mTransactionManager,
                        mHealthConnectMappings);
        mDevice =
                new Device.Builder()
                        .setManufacturer("Google")
                        .setModel("Pixel")
                        .setType(DEVICE_TYPE_PHONE)
                        .setDisplayName(DISPLAY_NAME)
                        .build();
        mSyntheticPackageNameCreator = healthConnectInjector.getSyntheticPackageNameCreator();
        mAppInfoHelper = healthConnectInjector.getAppInfoHelper();
    }

    @Test
    public void testTableName() {
        assertThat(DeviceDataSourcesHelper.TABLE_NAME).isEqualTo("device_data_sources_table");
    }

    @Test
    public void testColumnNames() {
        assertThat(DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME).isEqualTo("source_package_name");
        assertThat(DeviceDataSourcesHelper.DATA_TYPE).isEqualTo("data_type");
        assertThat(DeviceDataSourcesHelper.DATA_SUBTYPE).isEqualTo("data_subtype");
        assertThat(DeviceDataSourcesHelper.IS_AVAILABLE).isEqualTo("is_available");
        assertThat(DeviceDataSourcesHelper.IS_USER_ENABLED).isEqualTo("is_user_enabled");
        assertThat(DeviceDataSourcesHelper.IS_VISIBLE_BY_DEFAULT_IN_MATCHMAKING)
                .isEqualTo("is_visible_by_default_in_matchmaking");
    }

    @Test
    public void testGetCreateTableRequest() {
        CreateTableRequest request = DeviceDataSourcesHelper.getCreateTableRequest();

        assertThat(request.getTableName()).isEqualTo(DeviceDataSourcesHelper.TABLE_NAME);
        assertThat(request.getCreateCommand())
                .contains(
                        " FOREIGN KEY ("
                                + RecordHelper.APP_INFO_ID_COLUMN_NAME
                                + ")"
                                + " REFERENCES "
                                + AppInfoHelper.TABLE_NAME
                                + "("
                                + RecordHelper.PRIMARY_COLUMN_NAME
                                + ") ON DELETE CASCADE");
    }

    @Test
    public void testGetColumnInfo() {
        CreateTableRequest request = DeviceDataSourcesHelper.getCreateTableRequest();
        String createCommand = request.getCreateCommand();

        assertThat(createCommand)
                .contains(RecordHelper.PRIMARY_COLUMN_NAME + " " + StorageUtils.PRIMARY);
        assertThat(createCommand)
                .contains(
                        RecordHelper.APP_INFO_ID_COLUMN_NAME + " " + StorageUtils.INTEGER_NOT_NULL);
        assertThat(createCommand)
                .contains(
                        DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME
                                + " "
                                + StorageUtils.TEXT_NOT_NULL);
        assertThat(createCommand)
                .contains(DeviceDataSourcesHelper.DATA_TYPE + " " + StorageUtils.INTEGER_NOT_NULL);
        assertThat(createCommand)
                .contains(DeviceDataSourcesHelper.DATA_SUBTYPE + " " + StorageUtils.INTEGER);
        assertThat(createCommand)
                .contains(
                        DeviceDataSourcesHelper.IS_AVAILABLE + " " + StorageUtils.INTEGER_NOT_NULL);
        assertThat(createCommand)
                .contains(
                        DeviceDataSourcesHelper.IS_USER_ENABLED
                                + " "
                                + StorageUtils.INTEGER_NOT_NULL);
        assertThat(createCommand)
                .contains(
                        DeviceDataSourcesHelper.IS_VISIBLE_BY_DEFAULT_IN_MATCHMAKING
                                + " "
                                + StorageUtils.INTEGER_NOT_NULL);
    }

    @Test
    public void insertOrUpdateDatabase_symptomRecord_entryInserted() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH)
                                        .setAvailable(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                    .isEqualTo(mHealthConnectMappings.getRecordType(SymptomRecord.class));
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_SUBTYPE))
                    .isEqualTo(SymptomRecord.SYMPTOM_TYPE_COUGH);
        }
    }

    @Test
    public void insertOrUpdateDatabase_multipleSymptomRecords_entriesInserted() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_FEVER)
                                        .setAvailable(true)
                                        .setUserEnabled(false)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(2);

            Set<Integer> symptomTypes = new HashSet<>();
            while (cursor.moveToNext()) {
                assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                        .isEqualTo(mHealthConnectMappings.getRecordType(SymptomRecord.class));
                int subtype = getCursorInt(cursor, DeviceDataSourcesHelper.DATA_SUBTYPE);
                boolean userEnabled =
                        getIntegerAndConvertToBoolean(
                                cursor, DeviceDataSourcesHelper.IS_USER_ENABLED);

                symptomTypes.add(subtype);

                if (subtype == SymptomRecord.SYMPTOM_TYPE_COUGH) {
                    assertThat(userEnabled).isTrue();
                } else if (subtype == SymptomRecord.SYMPTOM_TYPE_FEVER) {
                    assertThat(userEnabled).isFalse();
                }
            }
            assertThat(symptomTypes)
                    .containsExactly(
                            SymptomRecord.SYMPTOM_TYPE_COUGH, SymptomRecord.SYMPTOM_TYPE_FEVER);
        }
    }

    @Test
    public void insertOrUpdateDatabase_updateSymptomTypes_deletesUnspecifiedSymptomType() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_FEVER)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(2);
        }

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                    .isEqualTo(mHealthConnectMappings.getRecordType(SymptomRecord.class));
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_SUBTYPE))
                    .isEqualTo(SymptomRecord.SYMPTOM_TYPE_COUGH);
        }
    }

    @Test
    public void insertOrUpdateDatabase_symptomAndNormalRecord_entriesInserted() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(2);
        }

        mDeviceDataSourcesHelper.clearCache();
        List<DeviceDataTypeAdvertisement> dataTypeAdvertisements =
                mDeviceDataSourcesHelper
                        .getDeviceDataTypeAdvertisements()
                        .get(appInfoId)
                        .get(TEST_APP_PACKAGE);
        assertThat(dataTypeAdvertisements).hasSize(2);
        assertThat(
                        dataTypeAdvertisements.stream()
                                .map(DeviceDataTypeAdvertisement::getDataType)
                                .collect(Collectors.toSet()))
                .containsExactly(SymptomRecord.class, StepsRecord.class);
    }

    @Test
    public void testGetMainTableName() {
        assertThat(mDeviceDataSourcesHelper.getMainTableName())
                .isEqualTo(DeviceDataSourcesHelper.TABLE_NAME);
    }

    @Test
    public void insertOrUpdateDatabase_insertNewEntry_entryInserted() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .setVisibleByDefaultInMatchmaking(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            assertThat(getCursorString(cursor, DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME))
                    .isEqualTo(TEST_APP_PACKAGE);
            assertThat(getCursorInt(cursor, RecordHelper.APP_INFO_ID_COLUMN_NAME))
                    .isEqualTo(deviceInfoId);
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                    .isEqualTo(mHealthConnectMappings.getRecordType(StepsRecord.class));
            assertThat(getIntegerAndConvertToBoolean(cursor, DeviceDataSourcesHelper.IS_AVAILABLE))
                    .isTrue();
            assertThat(
                            getIntegerAndConvertToBoolean(
                                    cursor, DeviceDataSourcesHelper.IS_USER_ENABLED))
                    .isTrue();
            assertThat(
                            getIntegerAndConvertToBoolean(
                                    cursor,
                                    DeviceDataSourcesHelper.IS_VISIBLE_BY_DEFAULT_IN_MATCHMAKING))
                    .isTrue();
        }
    }

    @Test
    public void insertOrUpdateDatabase_updateExistingEntry_entryUpdated() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .setVisibleByDefaultInMatchmaking(true)
                                        .build())));
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(false)
                                        .setUserEnabled(false)
                                        .setVisibleByDefaultInMatchmaking(false)
                                        .build())));
        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            assertThat(getCursorString(cursor, DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME))
                    .isEqualTo(TEST_APP_PACKAGE);
            assertThat(getCursorLong(cursor, RecordHelper.APP_INFO_ID_COLUMN_NAME))
                    .isEqualTo(deviceInfoId);
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                    .isEqualTo(mHealthConnectMappings.getRecordType(StepsRecord.class));
            assertThat(getIntegerAndConvertToBoolean(cursor, DeviceDataSourcesHelper.IS_AVAILABLE))
                    .isFalse();
            assertThat(
                            getIntegerAndConvertToBoolean(
                                    cursor, DeviceDataSourcesHelper.IS_USER_ENABLED))
                    .isFalse();
            assertThat(
                            getIntegerAndConvertToBoolean(
                                    cursor,
                                    DeviceDataSourcesHelper.IS_VISIBLE_BY_DEFAULT_IN_MATCHMAKING))
                    .isFalse();
        }
    }

    @Test
    public void insertOrUpdateDatabase_multipleEntries_entriesInserted() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(2);
        }
    }

    @Test
    public void
            insertOrUpdateAdvertisement_twoDevicesWithOverlappingKeyAttribute_updatesCorrectOne() {
        long phoneDeviceInfoId = insertDeviceInfo();
        String phoneSpn =
                mSyntheticPackageNameCreator.createCanonical(DEVICE_TYPE_PHONE, DEVICE_ID);
        long phoneAppInfoId =
                mAppInfoHelper.insertOrUpdateDeviceDataSource(phoneSpn, phoneDeviceInfoId);

        Device watch =
                new Device.Builder()
                        .setManufacturer("Some Manufacturer")
                        .setModel("Some Model")
                        .setType(DEVICE_TYPE_WATCH)
                        .setDisplayName("Some Display Name")
                        .build();

        ContentValues contentValues = new ContentValues();
        contentValues.put(DeviceInfoHelper.MANUFACTURER_COLUMN_NAME, "Some Manufacturer");
        contentValues.put(DeviceInfoHelper.MODEL_COLUMN_NAME, "Some Model");
        contentValues.put(DeviceInfoHelper.DEVICE_TYPE_COLUMN_NAME, DEVICE_TYPE_WATCH);
        long watchDeviceInfoId =
                mTransactionManager.insertOrThrowOnConflict(
                        new UpsertTableRequest(DeviceInfoHelper.TABLE_NAME, contentValues));
        String watchSpn =
                mSyntheticPackageNameCreator.createCanonical(DEVICE_TYPE_WATCH, "some.other.id");
        long watchAppInfoId =
                mAppInfoHelper.insertOrUpdateDeviceDataSource(watchSpn, watchDeviceInfoId);

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                phoneAppInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                "some.package",
                watchAppInfoId,
                new DeviceDataAdvertisement(
                        watch,
                        "some.other.id",
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(
                                                StepsRecord.class) // overlapping key attribute
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                phoneAppInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(
                                                StepsRecord.class) // still overlapping
                                        .setAvailable(true)
                                        .setUserEnabled(false) // Changed
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(2);

            while (cursor.moveToNext()) {
                String packageName =
                        getCursorString(cursor, DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME);
                boolean isEnabled =
                        getIntegerAndConvertToBoolean(
                                cursor, DeviceDataSourcesHelper.IS_USER_ENABLED);

                if (packageName.equals(TEST_APP_PACKAGE)) {
                    assertThat(isEnabled).isFalse(); // Should be updated to false
                } else if (packageName.equals("some.package")) {
                    assertThat(isEnabled).isTrue(); // Should remain true
                }
            }
        }
    }

    @Test
    public void cache_clearedOnClearData() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        mDeviceDataSourcesHelper.clearData(mTransactionManager);

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(0);
        }
    }

    @Test
    public void cache_clearedOnClearCache() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        mDeviceDataSourcesHelper.clearCache();

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));
        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
        }
    }

    @Test
    public void populateDdpCache_readsDbAndPopulatesCache() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        ContentValues contentValues = new ContentValues();
        contentValues.put(DeviceDataSourcesHelper.SOURCE_PACKAGE_NAME, TEST_APP_PACKAGE);
        contentValues.put(RecordHelper.APP_INFO_ID_COLUMN_NAME, deviceInfoId);
        contentValues.put(
                DeviceDataSourcesHelper.DATA_TYPE,
                mHealthConnectMappings.getRecordType(StepsRecord.class));
        contentValues.put(DeviceDataSourcesHelper.DATA_SUBTYPE, 0);
        contentValues.put(DeviceDataSourcesHelper.IS_AVAILABLE, 1);
        contentValues.put(DeviceDataSourcesHelper.IS_USER_ENABLED, 1);
        contentValues.put(DeviceDataSourcesHelper.IS_VISIBLE_BY_DEFAULT_IN_MATCHMAKING, 1);
        mTransactionManager.insertOrThrowOnConflict(
                new UpsertTableRequest(DeviceDataSourcesHelper.TABLE_NAME, contentValues));

        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .setVisibleByDefaultInMatchmaking(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
        }
    }

    @Test
    public void insertOrUpdateAdvertisement_deletesUnspecifiedDataTypes() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        // Update with only StepsRecord, expecting DistanceRecord to be deleted
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .setUserEnabled(true)
                                        .build())));

        try (Cursor cursor =
                mTransactionManager.read(
                        new ReadTableRequest(DeviceDataSourcesHelper.TABLE_NAME))) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            assertThat(getCursorInt(cursor, DeviceDataSourcesHelper.DATA_TYPE))
                    .isEqualTo(mHealthConnectMappings.getRecordType(StepsRecord.class));
        }
    }

    @Test
    public void getAdvertisedDataTypes_returnsCorrectDataTypes() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .build())));

        List<Integer> advertisedDataTypes =
                mDeviceDataSourcesHelper.getAdvertisedDataTypes(TEST_APP_PACKAGE, deviceInfoId);

        assertThat(advertisedDataTypes)
                .containsExactly(
                        mHealthConnectMappings.getRecordType(StepsRecord.class),
                        mHealthConnectMappings.getRecordType(DistanceRecord.class));
    }

    @Test
    public void getAdvertisedDataTypes_noAdvertisements_returnsEmptyList() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        List<Integer> advertisedDataTypes =
                mDeviceDataSourcesHelper.getAdvertisedDataTypes(TEST_APP_PACKAGE, deviceInfoId);

        assertThat(advertisedDataTypes).isEmpty();
    }

    @Test
    public void getAdvertisedDataTypes_differentPackage_returnsEmptyList() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build())));

        List<Integer> advertisedDataTypes =
                mDeviceDataSourcesHelper.getAdvertisedDataTypes("different.package", deviceInfoId);

        assertThat(advertisedDataTypes).isEmpty();
    }

    @Test
    public void getAdvertisedDataTypes_differentDevice_returnsEmptyList() {
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build())));
        String otherCanonicalSpn =
                mSyntheticPackageNameCreator.createCanonical(1, "testOtherDeviceId");
        long otherAppInfoId =
                mAppInfoHelper.insertOrUpdateDeviceDataSource(otherCanonicalSpn, deviceInfoId);

        List<Integer> advertisedDataTypes =
                mDeviceDataSourcesHelper.getAdvertisedDataTypes(TEST_APP_PACKAGE, otherAppInfoId);

        assertThat(advertisedDataTypes).isEmpty();
    }

    @Test
    public void getAllAdvertisedRecordTypes_noAdvertisements_returnsEmptySet() {
        // Verifies that an empty set is returned when no data types have been advertised.
        Set<Integer> advertisedRecordTypes = mDeviceDataSourcesHelper.getAllAdvertisedRecordTypes();
        assertThat(advertisedRecordTypes).isEmpty();
    }

    @Test
    public void getAllAdvertisedRecordTypes_singleAdvertisement_returnsSingleType() {
        // Verifies that a set with a single record type is returned for a single advertisement.
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build())));

        Set<Integer> advertisedRecordTypes = mDeviceDataSourcesHelper.getAllAdvertisedRecordTypes();

        assertThat(advertisedRecordTypes)
                .containsExactly(mHealthConnectMappings.getRecordType(StepsRecord.class));
    }

    @Test
    public void getAllAdvertisedRecordTypes_multipleAdvertisementsSameSource_returnsAllTypes() {
        // Verifies that all advertised record types from a single source are returned.
        long deviceInfoId = insertDeviceInfo();
        String canonicalSpn = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId");
        long appInfoId = mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn, deviceInfoId);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId,
                new DeviceDataAdvertisement(
                        mDevice,
                        DEVICE_ID,
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .build())));

        Set<Integer> advertisedRecordTypes = mDeviceDataSourcesHelper.getAllAdvertisedRecordTypes();

        assertThat(advertisedRecordTypes)
                .containsExactlyElementsIn(
                        Set.of(
                                mHealthConnectMappings.getRecordType(StepsRecord.class),
                                mHealthConnectMappings.getRecordType(DistanceRecord.class)));
    }

    @Test
    public void getAllAdvertisedRecordTypes_multipleAdsDifferentSources_returnsUnionOfTypes() {
        // Verifies that a unique set of all record types is returned from multiple sources,
        // including handling of duplicate types.
        // Setup source 1
        long deviceInfoId1 = insertDeviceInfo();
        String canonicalSpn1 = mSyntheticPackageNameCreator.createCanonical(1, "testDeviceId1");
        long appInfoId1 =
                mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn1, deviceInfoId1);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                TEST_APP_PACKAGE,
                appInfoId1,
                new DeviceDataAdvertisement(
                        mDevice,
                        "deviceId1",
                        Set.of(
                                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                                        .setAvailable(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .build())));

        // Setup source 2
        long deviceInfoId2 = insertDeviceInfo();
        String canonicalSpn2 = mSyntheticPackageNameCreator.createCanonical(2, "testDeviceId2");
        long appInfoId2 =
                mAppInfoHelper.insertOrUpdateDeviceDataSource(canonicalSpn2, deviceInfoId2);
        mDeviceDataSourcesHelper.insertOrUpdateAdvertisement(
                "com.another.app",
                appInfoId2,
                new DeviceDataAdvertisement(
                        mDevice,
                        "deviceId2",
                        Set.of(
                                // This is a duplicate type to test uniqueness
                                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                                        .setAvailable(true)
                                        .build(),
                                new DeviceDataTypeAdvertisement.Builder(HeartRateRecord.class)
                                        .setAvailable(true)
                                        .build())));

        Set<Integer> advertisedRecordTypes = mDeviceDataSourcesHelper.getAllAdvertisedRecordTypes();

        assertThat(advertisedRecordTypes)
                .containsExactlyElementsIn(
                        Set.of(
                                mHealthConnectMappings.getRecordType(StepsRecord.class),
                                mHealthConnectMappings.getRecordType(DistanceRecord.class),
                                mHealthConnectMappings.getRecordType(HeartRateRecord.class)));
    }

    private long insertDeviceInfo() {
        ContentValues contentValues = new ContentValues();
        contentValues.put(DeviceInfoHelper.MANUFACTURER_COLUMN_NAME, "Google");
        contentValues.put(DeviceInfoHelper.MODEL_COLUMN_NAME, "Pixel");
        contentValues.put(DeviceInfoHelper.DEVICE_TYPE_COLUMN_NAME, DEVICE_TYPE_PHONE);
        return (long)
                mTransactionManager.insertOrThrowOnConflict(
                        new UpsertTableRequest(DeviceInfoHelper.TABLE_NAME, contentValues));
    }
}
