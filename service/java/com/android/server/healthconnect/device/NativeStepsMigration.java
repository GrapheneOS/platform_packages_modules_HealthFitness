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

import static com.android.server.healthconnect.storage.utils.WhereClauses.LogicalOperator.AND;

import android.annotation.Hide;
import android.content.ContentValues;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.internal.datatypes.AppInfoInternal;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.util.Pair;
import android.util.Slog;

import androidx.annotation.VisibleForTesting;

import com.android.server.healthconnect.common.changelog.ChangeLogsHelper;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.preferences.PreferenceHelper;
import com.android.server.healthconnect.fitness.helpers.DeviceDataProviderMetadataHelper;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.fitness.recordhelpers.StepsRecordHelper;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.UpsertTableRequest;
import com.android.server.healthconnect.storage.utils.WhereClauses;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Utility class responsible for migrating native steps records from the legacy tracking system to
 * the Device Data Provider (DDP) framework.
 *
 * <p><b>Historical Context:</b> When native steps tracking was initially introduced, all records
 * were attributed to the {@code "android"} package (represented by {@link
 * DeviceRecordHelper#DEVICE_DATA_PROVIDER_PACKAGE}). This served as a monolithic source. With the
 * evolution of the Health Connect ecosystem to support multiple devices and distinct data sources,
 * this system transitioned to using <b>Synthetic Package Names (SPNs)</b>. SPNs act as unique,
 * stable identifiers for specific hardware devices, allowing the system to distinguish between
 * steps tracked on a phone versus a wearable or other peripherals.
 *
 * <p><b>Migration Logic:</b> This class transitions all legacy records, contributor metadata, and
 * ranking priorities from the generic "android" package to the SPN associated with the current
 * device. The migration is performed across distinct layers to ensure system-wide consistency:
 *
 * <ul>
 *   <li><b>Data Records:</b> Updates the {@code app_info_id}, {@code device_info_id}, and {@code
 *       ddp_id} foreign keys in the steps table to point to the current device's metadata instead
 *       of the legacy provider.
 *   <li><b>Change Logs:</b> Updates the {@code app_id} foreign key in the change logs table to
 *       point to the current device's ID instead of the legacy provider. We do NOT generate new
 *       Changelogs with this migration.
 *   <li><b>Contributor Metadata:</b> Merges the {@code record_types_used} from the historic package
 *       into the current device's identity. This ensures that the current device inherits the
 *       "contributor" status for steps previously held by the system package.
 *   <li><b>Priority Lists:</b> Scans the {@code ACTIVITY} category priority list and swaps the
 *       historic package name with the current device's SPN, preserving the user's intended data
 *       source ranking.
 * </ul>
 *
 * <p><b>Reliability and Idempotency:</b> The migration is idempotent. It checks {@link
 * #MIGRATION_STATE_PREFERENCE_KEY} before execution; if the migration has already succeeded,
 * subsequent calls return early. Database updates are executed within a transaction to prevent
 * partial migrations. If a critical failure occurs (e.g., the current device has not yet been
 * "advertised" or initialized in the system), an {@link IllegalStateException} is thrown to prevent
 * data corruption.
 */
@Hide
public class NativeStepsMigration {
    private static final String TAG = NativeStepsMigration.class.getSimpleName();
    static final String MIGRATION_STATE_PREFERENCE_KEY = "native_steps_migration_was_done";

    @VisibleForTesting
    public static final String STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY =
            "native_steps_migration_attempts";

    @VisibleForTesting public static final int STEPS_MIGRATION_ATTEMPTS_THRESHOLD = 5;

    private final TransactionManager mTransactionManager;
    private final PreferenceHelper mPreferenceHelper;
    private final DeviceDataProviderMetadataHelper mDeviceDataProviderMetadataHelper;
    private final DeviceDataProviderManager mDeviceDataProviderManager;
    private final AppInfoHelper mAppInfoHelper;
    private final HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;

    public NativeStepsMigration(
            TransactionManager transactionManager,
            PreferenceHelper preferenceHelper,
            DeviceDataProviderMetadataHelper deviceDataProviderMetadataHelper,
            DeviceDataProviderManager deviceDataProviderManager,
            AppInfoHelper appInfoHelper,
            HealthDataCategoryPriorityHelper healthDataCategoryPriorityHelper) {
        mTransactionManager = transactionManager;
        mPreferenceHelper = preferenceHelper;
        mDeviceDataProviderMetadataHelper = deviceDataProviderMetadataHelper;
        mDeviceDataProviderManager = deviceDataProviderManager;
        mAppInfoHelper = appInfoHelper;
        mHealthDataCategoryPriorityHelper = healthDataCategoryPriorityHelper;
    }

    /**
     * Executes the migration of native step records to the SPN-based DDP system.
     *
     * <p>This method coordinates the transition of database records, application metadata, and
     * category priorities. It also clears relevant caches (via {@code appInfoHelper}) to ensure
     * that the system immediately recognizes the updated device identities.
     *
     * @throws IllegalStateException If the current device has not been advertised/initialized in
     *     the system before migration is attempted.
     */
    public void migrate() {
        if (wasAlreadyMigrated()) {
            Slog.d(
                    TAG,
                    "Skipping migration of native steps records - records have already "
                            + "been updated to the Device Data Provider system.");
            return;
        }
        if (getMigrationAttempts() >= STEPS_MIGRATION_ATTEMPTS_THRESHOLD) {
            Slog.d(TAG, "Skipping migration of native steps records - too many failed attempts.");
            return;
        }

        try {
            attemptMigration();
        } catch (Exception e) {
            Slog.e(
                    TAG,
                    "Failed to migrate native steps records to the Device Data"
                            + " Provider system.",
                    e);
            recordFailedMigrationAttempt();
        }
    }

    private void attemptMigration() {
        Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos =
                getPreAndPostMigrationAppInfo();
        AppInfoInternal historicInfo = historicAndNewAppInfos.first;
        if (Objects.isNull(historicInfo)) {
            Slog.d(
                    TAG,
                    "No legacy device package found. Assuming there is nothing to migrate. Marking"
                            + " migration as done.");
            mPreferenceHelper.insertOrReplacePreference(
                    MIGRATION_STATE_PREFERENCE_KEY, String.valueOf(true));
            return;
        }
        ensureCurrentDeviceWasAdvertised(historicAndNewAppInfos);
        Slog.d(TAG, "Initiating native steps migration.");
        // We commit the migration in several transactions to re-use existing functionalities from
        // helpers. However, if users switch throughout migrations, the instances will become
        // different. This could mean that, e.g., the records get migrated under user A but the
        // priority list gets migrated under user B. As each user has their own database, they have
        // unique file paths as well. Thus, we verify that the database stays the same by its
        // filepath. This does not absolutely eliminate the risk of said scenario, but reduces the
        // time windows in which this is possible. See the constructor of HealthConnectContext for
        // details.
        String databasePath = mTransactionManager.getDatabasePath().getPath();
        List<String> outdatedPriorityList =
                mHealthDataCategoryPriorityHelper.syncAndGetPriorityOrder(ACTIVITY);
        Slog.d(TAG, "Native steps migration: Migrating records and their changelogs.");
        migrateRecordsAndChangeLogs(historicAndNewAppInfos, databasePath);
        Slog.d(TAG, "Native steps migration: Migrating contributors.");
        migrateRecordTypesUsed(historicAndNewAppInfos, databasePath);
        Slog.d(TAG, "Native steps migration: Migrating priority list.");
        migratePriorityList(outdatedPriorityList, databasePath);
        ensureSameDatabase(databasePath);
        mPreferenceHelper.insertOrReplacePreference(
                MIGRATION_STATE_PREFERENCE_KEY, String.valueOf(true));
        Slog.d(TAG, "Native steps migration: Migration successful. Finishing.");
    }

    private void migrateRecordsAndChangeLogs(
            Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos,
            String initialDatabasePath) {
        UpsertTableRequest upsertStepsRecordsTableRequest =
                getRecordsMigrationRequest(historicAndNewAppInfos);
        UpsertTableRequest upsertLogsTableRequest =
                getChangeLogsMigrationRequest(historicAndNewAppInfos);
        ensureSameDatabase(initialDatabasePath);
        mTransactionManager.runAsTransaction(
                db -> {
                    long numberOfRowsUpdated =
                            db.update(
                                    upsertStepsRecordsTableRequest.getTable(),
                                    upsertStepsRecordsTableRequest.getContentValues(),
                                    upsertStepsRecordsTableRequest
                                            .getUpdateWhereClauses()
                                            .get(/* withWhereKeyword */ false),
                                    /* WHERE args */ null);
                    Slog.d(
                            TAG,
                            "Migrated "
                                    + numberOfRowsUpdated
                                    + " native steps records from "
                                    + DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE
                                    + " to "
                                    + mDeviceDataProviderManager.getStableCurrentDeviceId());
                    long numberOfLogRowsUpdated =
                            db.update(
                                    upsertLogsTableRequest.getTable(),
                                    upsertLogsTableRequest.getContentValues(),
                                    upsertLogsTableRequest
                                            .getUpdateWhereClauses()
                                            .get(/* withWhereKeyword */ false),
                                    /* WHERE args */ null);
                    Slog.d(
                            TAG,
                            "Migrated "
                                    + numberOfLogRowsUpdated
                                    + " native steps changelogs from "
                                    + DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE
                                    + " to "
                                    + mDeviceDataProviderManager.getStableCurrentDeviceId());
                    if (numberOfRowsUpdated > 0) {
                        mAppInfoHelper.refreshCache();
                    }
                });
    }

    private void migrateRecordTypesUsed(
            Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos,
            String initialDatabasePath) {
        if (Objects.isNull(historicAndNewAppInfos.first)) {
            return;
        }
        Set<Integer> mergedRecordTypesUsed =
                Stream.concat(
                                Stream.ofNullable(historicAndNewAppInfos.first.getRecordTypesUsed())
                                        .flatMap(Set::stream),
                                Stream.ofNullable(
                                                historicAndNewAppInfos.second.getRecordTypesUsed())
                                        .flatMap(Set::stream))
                        .collect(Collectors.toSet());
        ensureSameDatabase(initialDatabasePath);
        mAppInfoHelper.updateAppInfoRecordTypesUsedOnInsert(
                mergedRecordTypesUsed, mDeviceDataProviderManager.getStableCurrentDeviceId());
        mAppInfoHelper.syncAppInfoRecordTypesUsed(
                Set.of(HealthConnectMappings.getInstance().getRecordType(StepsRecord.class)));
    }

    private void migratePriorityList(
            List<String> outdatedPriorityList, String initialDatabasePath) {
        String migratedPackage = mDeviceDataProviderManager.getStableCurrentDeviceId();
        String historicPackage = DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE;
        int historicIndex = outdatedPriorityList.indexOf(historicPackage);
        int migratedIndex = outdatedPriorityList.indexOf(migratedPackage);
        // "android" was not found, nothing to change
        if (historicIndex < 0) {
            return;
        }
        List<String> migratedPriorities;
        // "android" is included but not SPN - replace the existing entry
        if (migratedIndex < 0) {
            migratedPriorities =
                    outdatedPriorityList.stream()
                            .map(
                                    packageName ->
                                            packageName.equals(historicPackage)
                                                    ? migratedPackage
                                                    : packageName)
                            .toList();
        } else {
            // both "android" and SPN are included, remove "android" and move SPN to the higher
            // priority item of the two
            migratedPriorities = new ArrayList<>(outdatedPriorityList);
            migratedPriorities.set(Math.min(historicIndex, migratedIndex), migratedPackage);
            migratedPriorities.set(Math.max(historicIndex, migratedIndex), historicPackage);
            migratedPriorities.remove(historicPackage);
        }
        ensureSameDatabase(initialDatabasePath);
        mHealthDataCategoryPriorityHelper.setPriorityOrder(ACTIVITY, migratedPriorities);
    }

    private boolean wasAlreadyMigrated() {
        String hasMigrated = mPreferenceHelper.getPreference(MIGRATION_STATE_PREFERENCE_KEY);
        if (Objects.isNull(hasMigrated)) {
            return false;
        }
        return Boolean.parseBoolean(hasMigrated);
    }

    private UpsertTableRequest getRecordsMigrationRequest(
            Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos) {
        long healthConnectProviderId =
                mDeviceDataProviderMetadataHelper.getDeviceDataProviderMetadataId(
                        DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE);
        WhereClauses wherePackageIsHistoricDevice =
                new WhereClauses(AND)
                        .addWhereEqualsClause(
                                StepsRecordHelper.APP_INFO_ID_COLUMN_NAME,
                                String.valueOf(historicAndNewAppInfos.first.getId()));
        return new UpsertTableRequest(
                        StepsRecordHelper.STEPS_TABLE_NAME,
                        getRecordsMigrationContentValues(
                                historicAndNewAppInfos.second.getDeviceInfoId(),
                                healthConnectProviderId,
                                historicAndNewAppInfos.second.getId()))
                .setUpdateWhereClauses(wherePackageIsHistoricDevice);
    }

    private UpsertTableRequest getChangeLogsMigrationRequest(
            Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos) {
        WhereClauses wherePackageIsHistoricDevice =
                new WhereClauses(AND)
                        .addWhereEqualsClause(
                                ChangeLogsHelper.APP_ID_COLUMN_NAME,
                                String.valueOf(historicAndNewAppInfos.first.getId()));
        return new UpsertTableRequest(
                        ChangeLogsHelper.TABLE_NAME,
                        getChangeLogsMigrationContentValues(historicAndNewAppInfos.second.getId()))
                .setUpdateWhereClauses(wherePackageIsHistoricDevice);
    }

    private static ContentValues getChangeLogsMigrationContentValues(long appInfoInternalId) {
        ContentValues contentValues = new ContentValues();
        contentValues.put(ChangeLogsHelper.APP_ID_COLUMN_NAME, appInfoInternalId);
        return contentValues;
    }

    private static ContentValues getRecordsMigrationContentValues(
            Long deviceInfoId, long ddpId, long appInfoInternalId) {
        ContentValues contentValues = new ContentValues();
        contentValues.put(StepsRecordHelper.DEVICE_INFO_ID_COLUMN_NAME, deviceInfoId);
        contentValues.put(StepsRecordHelper.DDP_ID_COLUMN_NAME, ddpId);
        contentValues.put(StepsRecordHelper.APP_INFO_ID_COLUMN_NAME, appInfoInternalId);
        Slog.d(TAG, "Native steps migration content values for update request " + contentValues);
        return contentValues;
    }

    private Pair<AppInfoInternal, AppInfoInternal> getPreAndPostMigrationAppInfo() {
        AppInfoInternal historicAppInfo =
                mAppInfoHelper.getAppInfoMap().get(DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE);
        AppInfoInternal migratedCurrentDeviceAppInfo =
                mAppInfoHelper
                        .getAppInfoMap()
                        .get(mDeviceDataProviderManager.getStableCurrentDeviceId());
        return new Pair<>(historicAppInfo, migratedCurrentDeviceAppInfo);
    }

    private void ensureSameDatabase(String initialDatabasePath) {
        String currentDatabasePath = mTransactionManager.getDatabasePath().getPath();
        if (!Objects.equals(initialDatabasePath, currentDatabasePath)) {
            throw new IllegalStateException(
                    "Databases have changed. Aborting native steps migration.");
        }
    }

    private void ensureCurrentDeviceWasAdvertised(
            Pair<AppInfoInternal, AppInfoInternal> historicAndNewAppInfos) {
        long healthConnectProviderId =
                mDeviceDataProviderMetadataHelper.getDeviceDataProviderMetadataId(
                        DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE);
        if (healthConnectProviderId == DEFAULT_LONG
                || Objects.isNull(historicAndNewAppInfos.second)
                || Objects.isNull(historicAndNewAppInfos.second.getDeviceInfoId())) {
            throw new IllegalStateException(
                    "The current device needs to be advertised before the native steps migration"
                            + " can happen.");
        }
    }

    private int getMigrationAttempts() {
        String attempts = mPreferenceHelper.getPreference(STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY);
        if (Objects.isNull(attempts)) {
            return 0;
        }
        return Integer.parseInt(attempts);
    }

    private void recordFailedMigrationAttempt() {
        int currentAttempts = getMigrationAttempts();
        mPreferenceHelper.insertOrReplacePreference(
                STEPS_MIGRATION_ATTEMPTS_PREFERENCE_KEY, String.valueOf(currentAttempts + 1));
    }
}
