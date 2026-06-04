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

import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.SLEEP_SESSION_DURATION_TOTAL;

import static com.android.server.healthconnect.fitness.recordhelpers.SeriesRecordHelper.PARENT_KEY_COLUMN_NAME;
import static com.android.server.healthconnect.storage.utils.StorageUtils.TEXT_NULL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorInt;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorString;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorUUID;
import static com.android.server.healthconnect.storage.utils.WhereClauses.LogicalOperator.AND;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.RecordInternal;
import android.health.connect.internal.datatypes.SleepSessionRecordInternal;
import android.util.Pair;

import androidx.annotation.Nullable;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.fitness.aggregation.AggregateParams;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.CreateTableRequest;
import com.android.server.healthconnect.storage.request.ReadTableRequest;
import com.android.server.healthconnect.storage.request.UpsertTableRequest;
import com.android.server.healthconnect.storage.utils.SqlJoin;
import com.android.server.healthconnect.storage.utils.WhereClauses;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Record helper for Sleep session.
 */
@Hide
public final class SleepSessionRecordHelper
        extends IntervalRecordHelper<SleepSessionRecordInternal> {
    public static final String SLEEP_SESSION_RECORD_TABLE_NAME = "sleep_session_record_table";

    // Sleep session columns names
    private static final String NOTES_COLUMN_NAME = "notes";
    private static final String TITLE_COLUMN_NAME = "title";

    // These weights are assigned based on size of individual sample for each type.
    private static final float SLEEP_STAGE_SAMPLE_WEIGHT = 1.5f;

    public SleepSessionRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_SLEEP_SESSION);
    }

    /** Returns the table name to be created corresponding to this helper */
    @Override
    public String getMainTableName() {
        return SLEEP_SESSION_RECORD_TABLE_NAME;
    }

    @Override
    @Nullable
    AggregateParams getAggregateParams(AggregationType<?> aggregateRequest) {
        if (aggregateRequest.getAggregationTypeIdentifier() == SLEEP_SESSION_DURATION_TOTAL) {
            ArrayList<String> sessionColumns =
                    new ArrayList<>(super.getPriorityAggregationColumnNames());
            sessionColumns.add(SleepStageRecordHelper.getStartTimeColumnName());
            sessionColumns.add(SleepStageRecordHelper.getEndTimeColumnName());
            return new AggregateParams(SLEEP_SESSION_RECORD_TABLE_NAME, sessionColumns)
                    .setJoin(
                            SleepStageRecordHelper.getJoinForDurationAggregation(
                                    getMainTableName()))
                    .setPriorityAggregationExtraParams(
                            new AggregateParams.PriorityAggregationExtraParams(
                                    SleepStageRecordHelper.getStartTimeColumnName(),
                                    SleepStageRecordHelper.getEndTimeColumnName()));
        }
        return null;
    }

    @Override
    SleepSessionRecordInternal populateSpecificRecordValue(Cursor cursor) {
        SleepSessionRecordInternal sleepSessionRecord = new SleepSessionRecordInternal();
        sleepSessionRecord.setNotes(getCursorString(cursor, NOTES_COLUMN_NAME));
        sleepSessionRecord.setTitle(getCursorString(cursor, TITLE_COLUMN_NAME));

        if (!Flags.optimizeChildReads()) {
            UUID uuid = getCursorUUID(cursor, UUID_COLUMN_NAME);
            do {
                // Populate stages from each row.
                sleepSessionRecord.addSleepStage(
                        SleepStageRecordHelper.populateStageIfRecorded(cursor));
            } while (cursor.moveToNext() && uuid.equals(getCursorUUID(cursor, UUID_COLUMN_NAME)));
            // In case we hit another record, move the cursor back to read next record in outer
            // RecordHelper#getInternalRecords loop.
            cursor.moveToPrevious();
        }
        return sleepSessionRecord;
    }

    @Override
    void populateSpecificContentValues(
            ContentValues contentValues, SleepSessionRecordInternal sleepSessionRecord) {
        contentValues.put(NOTES_COLUMN_NAME, sleepSessionRecord.getNotes());
        contentValues.put(TITLE_COLUMN_NAME, sleepSessionRecord.getTitle());
    }

    @Override
    List<CreateTableRequest> getChildTableCreateRequests() {
        return Collections.singletonList(
                SleepStageRecordHelper.getCreateStagesTableRequest(getMainTableName()));
    }

    @Override
    List<UpsertTableRequest> getChildTableUpsertRequests(SleepSessionRecordInternal record) {
        if (record.getSleepStages() != null) {
            return SleepStageRecordHelper.getStagesUpsertRequests(record.getSleepStages());
        }

        return Collections.emptyList();
    }

    @Override
    protected List<Pair<String, String>> getIntervalRecordColumnInfo() {
        return Arrays.asList(
                new Pair<>(NOTES_COLUMN_NAME, TEXT_NULL), new Pair<>(TITLE_COLUMN_NAME, TEXT_NULL));
    }

    @Override
    @Nullable
    SqlJoin getJoinForReadRequest() {
        if (Flags.optimizeChildReads()) {
            return null;
        }
        return SleepStageRecordHelper.getJoinReadRequest(getMainTableName());
    }

    @Override
    public Map<Integer, Integer> getSampleCounts(
            TransactionManager transactionManager, List<Integer> rowIds) {
        if (rowIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Integer, Integer> counts = new HashMap<>();
        WhereClauses whereClauses = new WhereClauses(AND);
        whereClauses.addWhereInIntsClause(PARENT_KEY_COLUMN_NAME, rowIds);

        ReadTableRequest request =
                new ReadTableRequest(SleepStageRecordHelper.getTableName())
                        .setColumnNames(List.of(PARENT_KEY_COLUMN_NAME))
                        .setIncludeCount(true)
                        .setWhereClause(whereClauses)
                        .setGroupByColumns(List.of(PARENT_KEY_COLUMN_NAME));

        try (Cursor cursor = transactionManager.read(request)) {
            while (cursor.moveToNext()) {
                int count = cursor.getInt(1);
                counts.put(cursor.getInt(0), (int) (count * SLEEP_STAGE_SAMPLE_WEIGHT));
            }
        }

        return Collections.unmodifiableMap(counts);
    }

    @Override
    public List<ReadTableRequest> getChildDataReadRequests(
            List<RecordInternal<?>> records,
            String callingPackageName,
            Set<String> grantedExtraReadPermissions,
            boolean isInForeground,
            AppInfoHelper appInfoHelper) {
        if (!Flags.optimizeChildReads() || records.isEmpty()) {
            return Collections.emptyList();
        }

        List<Integer> rowIds = records.stream().map(RecordInternal::getRowId).toList();
        WhereClauses inClause = new WhereClauses(AND);
        inClause.addWhereInIntsClause(PARENT_KEY_COLUMN_NAME, rowIds);

        ReadTableRequest stagesRequest =
                new ReadTableRequest(SleepStageRecordHelper.getTableName());
        stagesRequest.setWhereClause(inClause);

        return Collections.singletonList(stagesRequest);
    }

    @Override
    public void readExtraData(
            List<SleepSessionRecordInternal> internalRecords, Cursor cursorExtraData) {
        if (!Flags.optimizeChildReads()) {
            return;
        }

        // For quick access to records by rowId
        var rowIdToRecordMap =
                new HashMap<Integer, SleepSessionRecordInternal>(internalRecords.size());
        for (SleepSessionRecordInternal record : internalRecords) {
            rowIdToRecordMap.put(record.getRowId(), record);
        }

        while (cursorExtraData.moveToNext()) {
            int rowId = getCursorInt(cursorExtraData, PARENT_KEY_COLUMN_NAME);
            SleepSessionRecordInternal record = rowIdToRecordMap.get(rowId);
            if (record != null) {
                record.addSleepStage(
                        SleepStageRecordHelper.populateStageIfRecorded(cursorExtraData));
            }
        }
    }
}
