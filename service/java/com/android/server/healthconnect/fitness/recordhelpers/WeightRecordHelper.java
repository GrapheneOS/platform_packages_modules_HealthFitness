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

import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.WEIGHT_RECORD_WEIGHT_AVG;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.WEIGHT_RECORD_WEIGHT_MAX;
import static android.health.connect.datatypes.AggregationType.AggregationTypeIdentifier.WEIGHT_RECORD_WEIGHT_MIN;

import static com.android.server.healthconnect.storage.utils.StorageUtils.REAL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorDouble;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.AggregateResult;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.WeightRecordInternal;
import android.util.Pair;

import androidx.annotation.Nullable;

import com.android.server.healthconnect.fitness.aggregation.AggregateParams;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Helper class for WeightRecord.
 */
@Hide
public final class WeightRecordHelper extends InstantRecordHelper<WeightRecordInternal> {
    public static final String WEIGHT_RECORD_TABLE_NAME = "weight_record_table";
    public static final String WEIGHT_COLUMN_NAME = "weight";

    public WeightRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_WEIGHT);
    }

    @Override
    @Nullable
    public AggregateResult<?> getNoPriorityAggregateResult(
            Cursor results, AggregationType<?> aggregationType, Set<DataOrigin> dataOrigins) {
        double aggregateValue;
        switch (aggregationType.getAggregationTypeIdentifier()) {
            case WEIGHT_RECORD_WEIGHT_AVG:
            case WEIGHT_RECORD_WEIGHT_MAX:
            case WEIGHT_RECORD_WEIGHT_MIN:
                aggregateValue = results.getDouble(results.getColumnIndex(WEIGHT_COLUMN_NAME));
                break;
            default:
                return null;
        }
        return new AggregateResult<>(aggregateValue, getZoneOffset(results), dataOrigins);
    }

    @Override
    public String getMainTableName() {
        return WEIGHT_RECORD_TABLE_NAME;
    }

    @Override
    @Nullable
    AggregateParams getAggregateParams(AggregationType<?> aggregateRequest) {
        List<String> columnNames;
        switch (aggregateRequest.getAggregationTypeIdentifier()) {
            case WEIGHT_RECORD_WEIGHT_AVG:
            case WEIGHT_RECORD_WEIGHT_MAX:
            case WEIGHT_RECORD_WEIGHT_MIN:
                columnNames = Collections.singletonList(WEIGHT_COLUMN_NAME);
                break;
            default:
                return null;
        }
        return new AggregateParams(WEIGHT_RECORD_TABLE_NAME, columnNames);
    }

    @Override
    WeightRecordInternal populateSpecificRecordValue(Cursor cursor) {
        return new WeightRecordInternal().setWeight(getCursorDouble(cursor, WEIGHT_COLUMN_NAME));
    }

    @Override
    void populateSpecificContentValues(
            ContentValues contentValues, WeightRecordInternal weightRecord) {
        contentValues.put(WEIGHT_COLUMN_NAME, weightRecord.getWeight());
    }

    @Override
    protected List<Pair<String, String>> getInstantRecordColumnInfo() {
        return Arrays.asList(new Pair<>(WEIGHT_COLUMN_NAME, REAL));
    }
}
