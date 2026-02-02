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
package com.android.server.healthconnect.fitness;

import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;

import static com.google.common.truth.Truth.assertThat;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.storage.request.DeleteTableRequest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class RecordDeleteTableRequestTest {
    private static final String STEPS_TABLE_NAME = "steps_record_table";
    private static final String UUID_COLUMN_NAME = "uuid";
    private static final String PACKAGE_COLUMN_NAME = "app_info_id";

    @Test
    public void testReadCommand_noExtraColumns() {
        DeleteTableRequest deleteRequest = new DeleteTableRequest(STEPS_TABLE_NAME);
        deleteRequest.setId(UUID_COLUMN_NAME, "id1");
        deleteRequest.setPackageColumnName(PACKAGE_COLUMN_NAME);

        RecordDeleteTableRequest recordDeleteRequest =
                new RecordDeleteTableRequest(deleteRequest, RECORD_TYPE_STEPS);

        String readCommand = recordDeleteRequest.getReadCommand();
        assertThat(readCommand)
                .isEqualTo(
                        "SELECT uuid, app_info_id FROM steps_record_table WHERE uuid IN"
                                + " ('id1')");
    }

    @Test
    public void testReadCommand_withExtraColumns() {
        DeleteTableRequest deleteRequest = new DeleteTableRequest(STEPS_TABLE_NAME);
        deleteRequest.setId(UUID_COLUMN_NAME, "id1");
        deleteRequest.setPackageColumnName(PACKAGE_COLUMN_NAME);
        List<String> extraColumns = List.of("extra_column_1", "extra_column_2");

        RecordDeleteTableRequest recordDeleteRequest =
                new RecordDeleteTableRequest(deleteRequest, RECORD_TYPE_STEPS, extraColumns);

        String readCommand = recordDeleteRequest.getReadCommand();
        assertThat(readCommand)
                .isEqualTo(
                        "SELECT uuid, app_info_id, extra_column_1, extra_column_2 FROM"
                                + " steps_record_table WHERE uuid IN ('id1')");
    }
}
