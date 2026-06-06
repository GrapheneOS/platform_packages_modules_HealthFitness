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

import static com.android.healthfitness.flags.AconfigFlagHelper.isDeviceUdiEnabled;
import static com.android.server.healthconnect.common.metadata.DeviceInfoHelper.UDI_COLUMN_NAME;
import static com.android.server.healthconnect.fitness.recordhelpers.RecordHelper.APP_INFO_ID_COLUMN_NAME;
import static com.android.server.healthconnect.fitness.recordhelpers.RecordHelper.DEVICE_INFO_ID_COLUMN_NAME;
import static com.android.server.healthconnect.fitness.recordhelpers.RecordHelper.LAST_MODIFIED_TIME_COLUMN_NAME;
import static com.android.server.healthconnect.storage.utils.StorageUtils.COUNT_ALL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorLong;
import static com.android.server.healthconnect.telemetry.dataquality.DataQualityUtils.getPackageName;

import android.annotation.Hide;
import android.database.Cursor;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.util.Slog;

import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.fitness.mappings.InternalHealthConnectMappings;
import com.android.server.healthconnect.fitness.recordhelpers.RecordHelper;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.ReadTableRequest;
import com.android.server.healthconnect.storage.utils.WhereClauses;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A class to collect Health Connect device UDI stats.
 */
@Hide
public final class UdiStatsCollector {
    private static final String TAG = "UdiStatsCollector";
    private static final HealthConnectMappings HEALTH_CONNECT_MAPPINGS =
            HealthConnectMappings.getInstance();
    private static final InternalHealthConnectMappings INTERNAL_HEALTH_CONNECT_MAPPINGS =
            InternalHealthConnectMappings.getInstance();

    private final TransactionManager mTransactionManager;
    private final AppInfoHelper mAppInfoHelper;
    private final Clock mClock;

    public UdiStatsCollector(
            TransactionManager transactionManager, AppInfoHelper appInfoHelper, Clock clock) {
        mTransactionManager = transactionManager;
        mAppInfoHelper = appInfoHelper;
        mClock = clock;
    }

    /** Reads UDI stats for all apps that have written records in the last week. */
    public List<UdiStatsLogger.UdiStat> readUdiStats() {
        if (!isDeviceUdiEnabled()) {
            return List.of();
        }

        Map<Long, AppUdiStats> appStatsMap = new HashMap<>();
        readWeeklyAppDeviceInfoPairsAndAggregate(appStatsMap);

        List<UdiStatsLogger.UdiStat> result = new ArrayList<>();
        for (Map.Entry<Long, AppUdiStats> entry : appStatsMap.entrySet()) {
            getPackageName(mAppInfoHelper, entry.getKey())
                    .ifPresent(
                            packageName ->
                                    result.add(
                                            new UdiStatsLogger.UdiStat(
                                                    packageName,
                                                    entry.getValue().numRecords,
                                                    entry.getValue().numRecordsWithUdi)));
        }

        return result;
    }

    private void readWeeklyAppDeviceInfoPairsAndAggregate(Map<Long, AppUdiStats> appStatsMap) {
        Set<Long> udiDeviceIds = readUdiDeviceInfoIds();
        String udiIdsString =
                udiDeviceIds.isEmpty()
                        ? "-1"
                        : udiDeviceIds.stream()
                                .map(Object::toString)
                                .collect(Collectors.joining(","));
        String udiCountExpression =
                "SUM(CASE WHEN "
                        + DEVICE_INFO_ID_COLUMN_NAME
                        + " IN ("
                        + udiIdsString
                        + ") THEN 1 ELSE 0 END) AS numRecordsWithUdi";

        long weekAgoMillis = mClock.instant().minus(7, ChronoUnit.DAYS).toEpochMilli();
        WhereClauses whereClause =
                new WhereClauses(WhereClauses.LogicalOperator.AND)
                        .addWhereLaterThanTimeClause(LAST_MODIFIED_TIME_COLUMN_NAME, weekAgoMillis);

        List<ReadTableRequest> requests =
                HEALTH_CONNECT_MAPPINGS.getAllRecordTypeIdentifiers().stream()
                        .map(
                                recordType ->
                                        new ReadTableRequest(
                                                        INTERNAL_HEALTH_CONNECT_MAPPINGS
                                                                .getRecordHelper(recordType)
                                                                .getMainTableName())
                                                .setColumnNames(
                                                        List.of(
                                                                APP_INFO_ID_COLUMN_NAME,
                                                                udiCountExpression))
                                                .setIncludeCount(true)
                                                .setGroupByColumns(List.of(APP_INFO_ID_COLUMN_NAME))
                                                .setWhereClause(whereClause))
                        .toList();

        if (requests.isEmpty()) {
            return;
        }

        ReadTableRequest unionRequest = requests.get(0);
        if (requests.size() > 1) {
            unionRequest.setUnionReadRequests(requests.subList(1, requests.size()));
        }

        try (Cursor cursor = mTransactionManager.read(unionRequest)) {
            while (cursor.moveToNext()) {
                long appId = getCursorLong(cursor, APP_INFO_ID_COLUMN_NAME);
                int numRecords = (int) getCursorLong(cursor, COUNT_ALL);
                int numRecordsWithUdi = (int) getCursorLong(cursor, "numRecordsWithUdi");

                appStatsMap.compute(
                        appId,
                        (id, stats) ->
                                stats == null
                                        ? new AppUdiStats(numRecords, numRecordsWithUdi)
                                        : new AppUdiStats(
                                                stats.numRecords + numRecords,
                                                stats.numRecordsWithUdi + numRecordsWithUdi));
            }
        } catch (Exception e) {
            Slog.e(TAG, "Failed to read weekly UDI stats", e);
        }
    }

    private Set<Long> readUdiDeviceInfoIds() {
        Set<Long> ids = new HashSet<>();
        ReadTableRequest request =
                new ReadTableRequest(DeviceInfoHelper.TABLE_NAME)
                        .setColumnNames(List.of(RecordHelper.PRIMARY_COLUMN_NAME))
                        .setWhereClause(
                                new WhereClauses(WhereClauses.LogicalOperator.AND)
                                        .addWhereNotNullClause(UDI_COLUMN_NAME));
        try (Cursor cursor = mTransactionManager.read(request)) {
            while (cursor.moveToNext()) {
                ids.add(getCursorLong(cursor, RecordHelper.PRIMARY_COLUMN_NAME));
            }
        } catch (Exception e) {
            Slog.e(TAG, "Failed to read UDI device info ids", e);
        }
        return ids;
    }

    private record AppUdiStats(int numRecords, int numRecordsWithUdi) {}
}
