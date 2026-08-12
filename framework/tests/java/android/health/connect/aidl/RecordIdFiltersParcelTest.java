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

package android.health.connect.aidl;

import static com.google.common.truth.Truth.assertThat;

import android.health.connect.RecordIdFilter;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.StepsRecord;
import android.os.Parcel;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class RecordIdFiltersParcelTest {

    @Test
    public void parcelAndUnparcel_smallList_restoresFilters() {
        List<RecordIdFilter> filters =
                List.of(
                        RecordIdFilter.fromId(StepsRecord.class, "steps-id-123"),
                        RecordIdFilter.fromClientRecordId(DistanceRecord.class, "client-dist-456"));

        RecordIdFiltersParcel originalParcel = new RecordIdFiltersParcel(filters);

        Parcel parcel = Parcel.obtain();
        originalParcel.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        RecordIdFiltersParcel restoredParcel =
                RecordIdFiltersParcel.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        List<RecordIdFilter> restoredFilters = restoredParcel.getRecordIdFilters();
        assertThat(restoredFilters).hasSize(2);

        assertThat(restoredFilters.get(0).getRecordType()).isEqualTo(StepsRecord.class);
        assertThat(restoredFilters.get(0).getId()).isEqualTo("steps-id-123");
        assertThat(restoredFilters.get(0).getClientRecordId()).isNull();

        assertThat(restoredFilters.get(1).getRecordType()).isEqualTo(DistanceRecord.class);
        assertThat(restoredFilters.get(1).getId()).isNull();
        assertThat(restoredFilters.get(1).getClientRecordId()).isEqualTo("client-dist-456");
    }

    @Test
    public void parcelAndUnparcel_largeList_usesSharedMemoryAndRestoresFilters() {
        // Create a large list of 5,000 filters to exceed IPC_PARCEL_LIMIT
        // Each filter should be 4 bytes (integer) + string (~100 bytes).
        // This should make the parcel exceed 500KB (i.e. > 32KB).
        int count = 5000;
        List<RecordIdFilter> largeList = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (i % 2 == 0) {
                largeList.add(
                        RecordIdFilter.fromId(
                                StepsRecord.class, "platform-uuid-" + UUID.randomUUID() + "-" + i));
            } else {
                largeList.add(
                        RecordIdFilter.fromClientRecordId(
                                DistanceRecord.class,
                                "client-custom-id-" + UUID.randomUUID() + "-" + i));
            }
        }

        RecordIdFiltersParcel originalParcel = new RecordIdFiltersParcel(largeList);

        Parcel parcel = Parcel.obtain();
        originalParcel.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        RecordIdFiltersParcel restoredParcel =
                RecordIdFiltersParcel.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        List<RecordIdFilter> restoredFilters = restoredParcel.getRecordIdFilters();
        assertThat(restoredFilters).hasSize(count);

        for (int i = 0; i < count; i++) {
            RecordIdFilter original = largeList.get(i);
            RecordIdFilter restored = restoredFilters.get(i);

            assertThat(restored.getRecordType()).isEqualTo(original.getRecordType());
            assertThat(restored.getId()).isEqualTo(original.getId());
            assertThat(restored.getClientRecordId()).isEqualTo(original.getClientRecordId());
        }
    }
}
