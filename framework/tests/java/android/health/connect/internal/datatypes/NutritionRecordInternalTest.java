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

package android.health.connect.internal.datatypes;

import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_NUTRITION;

import static com.google.common.truth.Truth.assertThat;

import android.os.Parcel;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.UUID;

@RunWith(AndroidJUnit4.class)
public class NutritionRecordInternalTest {

    @Test
    public void writeToParcel_populateUsing_allFieldsSet() {
        UUID uuid = UUID.randomUUID();
        NutritionRecordInternal internalRecord =
                (NutritionRecordInternal)
                        new NutritionRecordInternal()
                                .setUnsaturatedFat(1.0)
                                .setPotassium(2.0)
                                .setThiamin(3.0)
                                .setMealType(1)
                                .setTransFat(4.0)
                                .setManganese(5.0)
                                .setEnergyFromFat(6.0)
                                .setCaffeine(7.0)
                                .setDietaryFiber(8.0)
                                .setSelenium(9.0)
                                .setVitaminB6(10.0)
                                .setProtein(11.0)
                                .setChloride(12.0)
                                .setCholesterol(13.0)
                                .setCopper(14.0)
                                .setIodine(15.0)
                                .setVitaminB12(16.0)
                                .setZinc(17.0)
                                .setRiboflavin(18.0)
                                .setEnergy(19.0)
                                .setMolybdenum(20.0)
                                .setPhosphorus(21.0)
                                .setChromium(22.0)
                                .setTotalFat(23.0)
                                .setCalcium(24.0)
                                .setVitaminC(25.0)
                                .setVitaminE(26.0)
                                .setBiotin(27.0)
                                .setVitaminD(28.0)
                                .setNiacin(29.0)
                                .setMagnesium(30.0)
                                .setTotalCarbohydrate(31.0)
                                .setVitaminK(32.0)
                                .setPolyunsaturatedFat(33.0)
                                .setSaturatedFat(34.0)
                                .setSodium(35.0)
                                .setFolate(36.0)
                                .setMonounsaturatedFat(37.0)
                                .setPantothenicAcid(38.0)
                                .setMealName("lunch")
                                .setIron(39.0)
                                .setVitaminA(40.0)
                                .setFolicAcid(41.0)
                                .setSugar(42.0)
                                .setStartTime(1357924680)
                                .setEndTime(1357924681)
                                .setStartZoneOffset(-2 * 3600)
                                .setEndZoneOffset(-2 * 3600)
                                .setAppInfoId(123)
                                .setAppName("app.name")
                                .setClientRecordId("client-record-id")
                                .setClientRecordVersion(567)
                                .setDeviceInfoId(8)
                                .setDeviceType(1)
                                .setLastModifiedTime(9012345)
                                .setManufacturer("manufacturer")
                                .setModel("model")
                                .setPackageName("package.name")
                                .setRecordingMethod(1)
                                .setRowId(468)
                                .setUuid(uuid);

        Parcel parcel = Parcel.obtain();
        internalRecord.writeToParcel(parcel);
        parcel.setDataPosition(0);
        NutritionRecordInternal decodedRecord = new NutritionRecordInternal(parcel);
        parcel.recycle();

        assertThat(decodedRecord.getRecordType()).isEqualTo(RECORD_TYPE_NUTRITION);
        assertThat(decodedRecord.getUnsaturatedFat()).isEqualTo(1.0);
        assertThat(decodedRecord.getPotassium()).isEqualTo(2.0);
        assertThat(decodedRecord.getThiamin()).isEqualTo(3.0);
        assertThat(decodedRecord.getMealType()).isEqualTo(1);
        assertThat(decodedRecord.getTransFat()).isEqualTo(4.0);
        assertThat(decodedRecord.getManganese()).isEqualTo(5.0);
        assertThat(decodedRecord.getEnergyFromFat()).isEqualTo(6.0);
        assertThat(decodedRecord.getCaffeine()).isEqualTo(7.0);
        assertThat(decodedRecord.getDietaryFiber()).isEqualTo(8.0);
        assertThat(decodedRecord.getSelenium()).isEqualTo(9.0);
        assertThat(decodedRecord.getVitaminB6()).isEqualTo(10.0);
        assertThat(decodedRecord.getProtein()).isEqualTo(11.0);
        assertThat(decodedRecord.getChloride()).isEqualTo(12.0);
        assertThat(decodedRecord.getCholesterol()).isEqualTo(13.0);
        assertThat(decodedRecord.getCopper()).isEqualTo(14.0);
        assertThat(decodedRecord.getIodine()).isEqualTo(15.0);
        assertThat(decodedRecord.getVitaminB12()).isEqualTo(16.0);
        assertThat(decodedRecord.getZinc()).isEqualTo(17.0);
        assertThat(decodedRecord.getRiboflavin()).isEqualTo(18.0);
        assertThat(decodedRecord.getEnergy()).isEqualTo(19.0);
        assertThat(decodedRecord.getMolybdenum()).isEqualTo(20.0);
        assertThat(decodedRecord.getPhosphorus()).isEqualTo(21.0);
        assertThat(decodedRecord.getChromium()).isEqualTo(22.0);
        assertThat(decodedRecord.getTotalFat()).isEqualTo(23.0);
        assertThat(decodedRecord.getCalcium()).isEqualTo(24.0);
        assertThat(decodedRecord.getVitaminC()).isEqualTo(25.0);
        assertThat(decodedRecord.getVitaminE()).isEqualTo(26.0);
        assertThat(decodedRecord.getBiotin()).isEqualTo(27.0);
        assertThat(decodedRecord.getVitaminD()).isEqualTo(28.0);
        assertThat(decodedRecord.getNiacin()).isEqualTo(29.0);
        assertThat(decodedRecord.getMagnesium()).isEqualTo(30.0);
        assertThat(decodedRecord.getTotalCarbohydrate()).isEqualTo(31.0);
        assertThat(decodedRecord.getVitaminK()).isEqualTo(32.0);
        assertThat(decodedRecord.getPolyunsaturatedFat()).isEqualTo(33.0);
        assertThat(decodedRecord.getSaturatedFat()).isEqualTo(34.0);
        assertThat(decodedRecord.getSodium()).isEqualTo(35.0);
        assertThat(decodedRecord.getFolate()).isEqualTo(36.0);
        assertThat(decodedRecord.getMonounsaturatedFat()).isEqualTo(37.0);
        assertThat(decodedRecord.getPantothenicAcid()).isEqualTo(38.0);
        assertThat(decodedRecord.getMealName()).isEqualTo("lunch");
        assertThat(decodedRecord.getIron()).isEqualTo(39.0);
        assertThat(decodedRecord.getVitaminA()).isEqualTo(40.0);
        assertThat(decodedRecord.getFolicAcid()).isEqualTo(41.0);
        assertThat(decodedRecord.getSugar()).isEqualTo(42.0);

        assertThat(decodedRecord.getStartTimeInMillis()).isEqualTo(1357924680);
        assertThat(decodedRecord.getEndTimeInMillis()).isEqualTo(1357924681);
        assertThat(decodedRecord.getStartZoneOffsetInSeconds()).isEqualTo(-2 * 3600);
        assertThat(decodedRecord.getEndZoneOffsetInSeconds()).isEqualTo(-2 * 3600);
        assertThat(decodedRecord.getAppName()).isEqualTo("app.name");
        assertThat(decodedRecord.getClientRecordId()).isEqualTo("client-record-id");
        assertThat(decodedRecord.getClientRecordVersion()).isEqualTo(567);
        assertThat(decodedRecord.getDeviceType()).isEqualTo(1);
        assertThat(decodedRecord.getLastModifiedTime()).isEqualTo(9012345);
        assertThat(decodedRecord.getManufacturer()).isEqualTo("manufacturer");
        assertThat(decodedRecord.getModel()).isEqualTo("model");
        assertThat(decodedRecord.getPackageName()).isEqualTo("package.name");
        assertThat(decodedRecord.getRecordingMethod()).isEqualTo(1);
        assertThat(decodedRecord.getUuid()).isEqualTo(uuid);
    }

    @Test
    public void writeToParcel_populateUsing_optionalFieldsNotSet() {
        UUID uuid = UUID.randomUUID();
        NutritionRecordInternal internalRecord =
                (NutritionRecordInternal)
                        new NutritionRecordInternal().setPackageName("package.name").setUuid(uuid);

        Parcel parcel = Parcel.obtain();
        internalRecord.writeToParcel(parcel);
        parcel.setDataPosition(0);
        NutritionRecordInternal decodedRecord = new NutritionRecordInternal(parcel);
        parcel.recycle();

        assertThat(decodedRecord.getRecordType()).isEqualTo(RECORD_TYPE_NUTRITION);
        assertThat(decodedRecord.getUnsaturatedFat()).isNull();
        assertThat(decodedRecord.getPotassium()).isNull();
        assertThat(decodedRecord.getThiamin()).isNull();
        assertThat(decodedRecord.getMealType()).isEqualTo(0);
        assertThat(decodedRecord.getTransFat()).isNull();
        assertThat(decodedRecord.getMealName()).isNull();

        assertThat(decodedRecord.getPackageName()).isEqualTo("package.name");
        assertThat(decodedRecord.getUuid()).isEqualTo(uuid);
    }
}
