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

import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.HYDRATION_RECORD_VOLUME_TOTAL;

import static com.android.server.healthconnect.storage.utils.StorageUtils.REAL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorDouble;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.AggregateResult;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.HydrationRecordInternal;
import android.util.Pair;

import androidx.annotation.Nullable;

import com.android.server.healthconnect.fitness.aggregation.AggregateParams;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Helper class for HydrationRecord.
 */
@Hide
public final class HydrationRecordHelper extends IntervalRecordHelper<HydrationRecordInternal> {
    private static final String HYDRATION_RECORD_TABLE_NAME = "hydration_record_table";
    private static final String VOLUME_COLUMN_NAME = "volume";

    public HydrationRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_HYDRATION);
    }

    @Override
    @Nullable
    public AggregateResult<?> getNoPriorityAggregateResult(
            Cursor results, AggregationType<?> aggregationType, Set<DataOrigin> dataOrigins) {
        switch (aggregationType.getAggregationTypeIdentifier()) {
            case HYDRATION_RECORD_VOLUME_TOTAL:
                return new AggregateResult<>(
                        results.getDouble(results.getColumnIndex(VOLUME_COLUMN_NAME)),
                        getZoneOffset(results),
                        dataOrigins);

            default:
                return null;
        }
    }

    @Override
    public String getMainTableName() {
        return HYDRATION_RECORD_TABLE_NAME;
    }

    @Override
    HydrationRecordInternal populateSpecificRecordValue(Cursor cursor) {
        return new HydrationRecordInternal().setVolume(getCursorDouble(cursor, VOLUME_COLUMN_NAME));
    }

    @Override
    @Nullable
    AggregateParams getAggregateParams(AggregationType<?> aggregateRequest) {
        switch (aggregateRequest.getAggregationTypeIdentifier()) {
            case HYDRATION_RECORD_VOLUME_TOTAL:
                return new AggregateParams(
                        HYDRATION_RECORD_TABLE_NAME, Collections.singletonList(VOLUME_COLUMN_NAME));
            default:
                return null;
        }
    }

    @Override
    void populateSpecificContentValues(
            ContentValues contentValues, HydrationRecordInternal hydrationRecord) {
        contentValues.put(VOLUME_COLUMN_NAME, hydrationRecord.getVolume());
    }

    @Override
    protected List<Pair<String, String>> getIntervalRecordColumnInfo() {
        return Collections.singletonList(new Pair<>(VOLUME_COLUMN_NAME, REAL));
    }
}
