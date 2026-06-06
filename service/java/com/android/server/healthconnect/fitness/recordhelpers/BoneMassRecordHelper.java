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

import static com.android.server.healthconnect.storage.utils.StorageUtils.REAL;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorDouble;

import android.annotation.Hide;
import android.content.ContentValues;
import android.database.Cursor;
import android.health.connect.datatypes.RecordTypeIdentifier;
import android.health.connect.internal.datatypes.BoneMassRecordInternal;
import android.util.Pair;

import java.util.Arrays;
import java.util.List;

/**
 * Helper class for BoneMassRecord.
 */
@Hide
public final class BoneMassRecordHelper extends InstantRecordHelper<BoneMassRecordInternal> {
    private static final String BONE_MASS_RECORD_TABLE_NAME = "bone_mass_record_table";
    private static final String MASS_COLUMN_NAME = "mass";

    public BoneMassRecordHelper() {
        super(RecordTypeIdentifier.RECORD_TYPE_BONE_MASS);
    }

    @Override
    public String getMainTableName() {
        return BONE_MASS_RECORD_TABLE_NAME;
    }

    @Override
    BoneMassRecordInternal populateSpecificRecordValue(Cursor cursor) {
        return new BoneMassRecordInternal().setMass(getCursorDouble(cursor, MASS_COLUMN_NAME));
    }

    @Override
    void populateSpecificContentValues(
            ContentValues contentValues, BoneMassRecordInternal boneMassRecord) {
        contentValues.put(MASS_COLUMN_NAME, boneMassRecord.getMass());
    }

    @Override
    protected List<Pair<String, String>> getInstantRecordColumnInfo() {
        return Arrays.asList(new Pair<>(MASS_COLUMN_NAME, REAL));
    }
}
