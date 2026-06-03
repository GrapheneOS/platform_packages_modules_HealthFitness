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

import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.HEART_RATE_RECORD_BPM_AVG;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.HEART_RATE_RECORD_BPM_MAX;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.HEART_RATE_RECORD_BPM_MIN;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.HEART_RATE_RECORD_MEASUREMENTS_COUNT;

import static com.android.server.healthconnect.storage.utils.StorageUtils.INTEGER;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorInt;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorLong;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorUUID;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.AggregateResult;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.HeartRateRecordInternal;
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
 * Helper class for HeartRateRecord.
 */
@Hide
public class HeartRateRecordHelper
        extends SeriesRecordHelper<
                HeartRateRecordInternal, HeartRateRecordInternal.HeartRateSample> {

    public static final String TABLE_NAME = "heart_rate_record_table";
    public static final String SERIES_TABLE_NAME = "heart_rate_record_series_table";
    public static final int NUM_LOCAL_COLUMNS = 2;
    private static final String BEATS_PER_MINUTE_COLUMN_NAME = "beats_per_minute";

    public HeartRateRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_HEART_RATE);
    }

    @Override
    @Nullable
    public final AggregateResult<?> getNoPriorityAggregateResult(
            Cursor results, AggregationType<?> aggregationType, Set<DataOrigin> dataOrigins) {
        switch (aggregationType.getAggregationTypeIdentifier()) {
            case HEART_RATE_RECORD_BPM_MAX:
            case HEART_RATE_RECORD_BPM_MIN:
            case HEART_RATE_RECORD_BPM_AVG:
            case HEART_RATE_RECORD_MEASUREMENTS_COUNT:
                return new AggregateResult<>(
                        results.getLong(results.getColumnIndex(BEATS_PER_MINUTE_COLUMN_NAME)),
                        getZoneOffset(results),
                        dataOrigins);
            default:
                return null;
        }
    }

    @Override
    public final String getMainTableName() {
        return TABLE_NAME;
    }

    @Override
    @Nullable
    final AggregateParams getAggregateParams(AggregationType<?> aggregateRequest) {
        switch (aggregateRequest.getAggregationTypeIdentifier()) {
            case HEART_RATE_RECORD_BPM_MAX:
            case HEART_RATE_RECORD_BPM_MIN:
            case HEART_RATE_RECORD_BPM_AVG:
            case HEART_RATE_RECORD_MEASUREMENTS_COUNT:
                return new AggregateParams(
                                SERIES_TABLE_NAME,
                                Collections.singletonList(BEATS_PER_MINUTE_COLUMN_NAME))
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

    @Override
    final List<Pair<String, String>> getSeriesRecordColumnInfo() {
        List<Pair<String, String>> columnInfo = new ArrayList<>(NUM_LOCAL_COLUMNS);
        columnInfo.add(new Pair<>(BEATS_PER_MINUTE_COLUMN_NAME, INTEGER));
        columnInfo.add(new Pair<>(EPOCH_MILLIS_COLUMN_NAME, INTEGER));
        return columnInfo;
    }

    @Override
    public String getSeriesDataTableName() {
        return SERIES_TABLE_NAME;
    }

    @Override
    HeartRateRecordInternal populateSpecificValues(Cursor seriesTableCursor) {
        if (Flags.optimizeChildReads()) {
            return new HeartRateRecordInternal(new HashSet<>());
        }

        HashSet<HeartRateRecordInternal.HeartRateSample> heartRateSamplesSet = new HashSet<>();
        UUID uuid = getCursorUUID(seriesTableCursor, UUID_COLUMN_NAME);
        do {
            heartRateSamplesSet.add(extractSample(seriesTableCursor));
        } while (seriesTableCursor.moveToNext()
                && uuid.equals(getCursorUUID(seriesTableCursor, UUID_COLUMN_NAME)));
        // In case we hit another record, move the cursor back to read next record in outer
        // RecordHelper#getInternalRecords loop.
        seriesTableCursor.moveToPrevious();
        return new HeartRateRecordInternal(heartRateSamplesSet);
    }

    @Override
    HeartRateRecordInternal.HeartRateSample extractSample(Cursor cursor) {
        return new HeartRateRecordInternal.HeartRateSample(
                getCursorInt(cursor, BEATS_PER_MINUTE_COLUMN_NAME),
                getCursorLong(cursor, EPOCH_MILLIS_COLUMN_NAME));
    }

    @Override
    final void populateSampleTo(
            ContentValues contentValues, HeartRateRecordInternal.HeartRateSample heartRateSample) {
        contentValues.put(BEATS_PER_MINUTE_COLUMN_NAME, heartRateSample.getBeatsPerMinute());
        contentValues.put(EPOCH_MILLIS_COLUMN_NAME, heartRateSample.getEpochMillis());
    }
}
