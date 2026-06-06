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

package com.android.server.healthconnect.fitness.recordhelpers;

import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.CYCLING_PEDALING_CADENCE_RECORD_RPM_AVG;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.CYCLING_PEDALING_CADENCE_RECORD_RPM_MAX;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.CYCLING_PEDALING_CADENCE_RECORD_RPM_MIN;

import static com.android.server.healthconnect.storage.utils.StorageUtils.INTEGER;
import static com.android.server.healthconnect.storage.utils.StorageUtils.REAL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorDouble;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorLong;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorUUID;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.AggregateResult;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.CyclingPedalingCadenceRecordInternal;
import android.util.Pair;

import androidx.annotation.Nullable;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.fitness.aggregation.AggregateParams;
import com.android.server.healthconnect.storage.utils.SqlJoin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Helper class for CyclingPedalingCadenceRecord.
 */
@Hide
public class CyclingPedalingCadenceRecordHelper
        extends SeriesRecordHelper<
                CyclingPedalingCadenceRecordInternal,
                CyclingPedalingCadenceRecordInternal.CyclingPedalingCadenceRecordSample> {

    public static final String TABLE_NAME = "CyclingPedalingCadenceRecordTable";
    public static final String SERIES_TABLE_NAME = "cycling_pedaling_cadence_record_table";
    public static final int NUM_LOCAL_COLUMNS = 1;
    private static final String REVOLUTIONS_PER_MINUTE_COLUMN_NAME = "revolutions_per_minute";

    public CyclingPedalingCadenceRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_CYCLING_PEDALING_CADENCE);
    }

    @Override
    public String getMainTableName() {
        return TABLE_NAME;
    }

    @Override
    List<Pair<String, String>> getSeriesRecordColumnInfo() {
        ArrayList<Pair<String, String>> columnInfo = new ArrayList<>(NUM_LOCAL_COLUMNS);
        columnInfo.add(new Pair<>(EPOCH_MILLIS_COLUMN_NAME, INTEGER));
        columnInfo.add(new Pair<>(REVOLUTIONS_PER_MINUTE_COLUMN_NAME, REAL));
        return columnInfo;
    }

    @Override
    public String getSeriesDataTableName() {
        return SERIES_TABLE_NAME;
    }

    /** Populates the {@code record} with values specific to datatype */
    @Override
    CyclingPedalingCadenceRecordInternal populateSpecificValues(Cursor seriesTableCursor) {
        if (Flags.optimizeChildReads()) {
            return new CyclingPedalingCadenceRecordInternal(new HashSet<>());
        }

        UUID uuid = getCursorUUID(seriesTableCursor, UUID_COLUMN_NAME);
        HashSet<CyclingPedalingCadenceRecordInternal.CyclingPedalingCadenceRecordSample>
                cyclingPedalingCadenceRecordSampleSet = new HashSet<>();
        do {
            cyclingPedalingCadenceRecordSampleSet.add(extractSample(seriesTableCursor));
        } while (seriesTableCursor.moveToNext()
                && uuid.equals(getCursorUUID(seriesTableCursor, UUID_COLUMN_NAME)));
        // In case we hit another record, move the cursor back to read next record in outer
        // RecordHelper#getInternalRecords loop.
        seriesTableCursor.moveToPrevious();
        return new CyclingPedalingCadenceRecordInternal(cyclingPedalingCadenceRecordSampleSet);
    }

    @Override
    CyclingPedalingCadenceRecordInternal.CyclingPedalingCadenceRecordSample extractSample(
            Cursor cursor) {
        return new CyclingPedalingCadenceRecordInternal.CyclingPedalingCadenceRecordSample(
                getCursorDouble(cursor, REVOLUTIONS_PER_MINUTE_COLUMN_NAME),
                getCursorLong(cursor, EPOCH_MILLIS_COLUMN_NAME));
    }

    @Override
    void populateSampleTo(
            ContentValues contentValues,
            CyclingPedalingCadenceRecordInternal.CyclingPedalingCadenceRecordSample
                    cyclingPedalingCadenceRecord) {
        contentValues.put(
                REVOLUTIONS_PER_MINUTE_COLUMN_NAME,
                cyclingPedalingCadenceRecord.getRevolutionsPerMinute());
        contentValues.put(EPOCH_MILLIS_COLUMN_NAME, cyclingPedalingCadenceRecord.getEpochMillis());
    }

    @Override
    @Nullable
    public final AggregateResult<?> getNoPriorityAggregateResult(
            Cursor results, AggregationType<?> aggregationType, Set<DataOrigin> dataOrigins) {
        switch (aggregationType.getAggregationTypeIdentifier()) {
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_MIN:
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_MAX:
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_AVG:
                return new AggregateResult<>(
                        results.getDouble(
                                results.getColumnIndex(REVOLUTIONS_PER_MINUTE_COLUMN_NAME)),
                        getZoneOffset(results),
                        dataOrigins);
            default:
                return null;
        }
    }

    @Override
    @Nullable
    final AggregateParams getAggregateParams(AggregationType<?> aggregateRequest) {
        switch (aggregateRequest.getAggregationTypeIdentifier()) {
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_MIN:
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_MAX:
            case CYCLING_PEDALING_CADENCE_RECORD_RPM_AVG:
                return new AggregateParams(
                                SERIES_TABLE_NAME,
                                Collections.singletonList(REVOLUTIONS_PER_MINUTE_COLUMN_NAME))
                        .setJoin(
                                new SqlJoin(
                                        SERIES_TABLE_NAME,
                                        TABLE_NAME,
                                        PARENT_KEY_COLUMN_NAME,
                                        PRIMARY_COLUMN_NAME));
            default:
                return null;
        }
    }
}
