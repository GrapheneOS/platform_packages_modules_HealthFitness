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
package com.android.server.healthconnect.fitness.recordhelpers;

import static android.health.connect.datatypes.SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN;
import static android.health.connect.datatypes.SymptomRecord.SYMPTOM_TYPE_ACNE;
import static android.health.connect.datatypes.SymptomRecord.SYMPTOM_TYPE_COUGH;
import static android.health.connect.datatypes.SymptomRecord.SYMPTOM_TYPE_WHEEZING;

import static com.android.server.healthconnect.storage.utils.WhereClauses.LogicalOperator.AND;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;

import android.content.Context;
import android.database.Cursor;
import android.health.connect.HealthPermissions;
import android.health.connect.RecordIdFilter;
import android.health.connect.datatypes.SymptomRecord;
import android.health.connect.internal.datatypes.RecordInternal;
import android.health.connect.internal.datatypes.SymptomRecordInternal;
import android.health.connect.internal.datatypes.utils.SymptomTypePermissionMapper;
import android.healthconnect.testing.unittest.FitnessTestUtils;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.ReadTableRequest;
import com.android.server.healthconnect.storage.utils.WhereClauses;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
public class SymptomRecordHelperTest {

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    private SymptomRecordHelper mSymptomRecordHelper;
    private static final String PACKAGE_NAME = "com.my.package";
    private FitnessTestUtils mFitnessTestUtils;
    private TransactionManager mTransactionManager;
    private AppInfoHelper mAppInfoHelper;

    @Before
    public void setUp() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        HealthConnectInjector healthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(context)
                        .setFirstGrantTimeManager(mock(FirstGrantTimeManager.class))
                        .setHealthPermissionIntentAppsTracker(
                                mock(HealthPermissionIntentAppsTracker.class))
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mTransactionManager = healthConnectInjector.getTransactionManager();
        mAppInfoHelper = healthConnectInjector.getAppInfoHelper();
        mFitnessTestUtils = new FitnessTestUtils(healthConnectInjector);
        mFitnessTestUtils.insertApp(PACKAGE_NAME);
        mSymptomRecordHelper = new SymptomRecordHelper();
    }

    @Test
    public void getPerRecordWritePermissions_abdominalPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SYMPTOM_TYPE_ABDOMINAL_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_ABDOMINAL_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_acne_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SYMPTOM_TYPE_ACNE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_ACNE);
    }

    @Test
    public void getPerRecordWritePermissions_backPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BACK_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BACK_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_bloating_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BLOATING);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BLOATING);
    }

    @Test
    public void getPerRecordWritePermissions_brainFog_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BRAIN_FOG);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BRAIN_FOG);
    }

    @Test
    public void getPerRecordWritePermissions_breastTenderness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BREAST_TENDERNESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BREAST_TENDERNESS);
    }

    @Test
    public void getPerRecordWritePermissions_brittleNails_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BRITTLE_NAILS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BRITTLE_NAILS);
    }

    @Test
    public void getPerRecordWritePermissions_burningMouth_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_BURNING_MOUTH);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_BURNING_MOUTH);
    }

    @Test
    public void getPerRecordWritePermissions_chestPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CHEST_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CHEST_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_chestTightness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CHEST_TIGHTNESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CHEST_TIGHTNESS);
    }

    @Test
    public void getPerRecordWritePermissions_chills_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CHILLS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CHILLS);
    }

    @Test
    public void getPerRecordWritePermissions_constipation_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CONSTIPATION);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CONSTIPATION);
    }

    @Test
    public void getPerRecordWritePermissions_cough_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_COUGH);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_COUGH);
    }

    @Test
    public void getPerRecordWritePermissions_cramps_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CRAMPS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CRAMPS);
    }

    @Test
    public void getPerRecordWritePermissions_cravings_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_CRAVINGS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_CRAVINGS);
    }

    @Test
    public void getPerRecordWritePermissions_dehydration_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_DEHYDRATION);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_DEHYDRATION);
    }

    @Test
    public void getPerRecordWritePermissions_diarrhea_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_DIARRHEA);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_DIARRHEA);
    }

    @Test
    public void getPerRecordWritePermissions_difficultySwallowing_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_DIFFICULTY_SWALLOWING);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_DIFFICULTY_SWALLOWING);
    }

    @Test
    public void getPerRecordWritePermissions_dizziness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_DIZZINESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_DIZZINESS);
    }

    @Test
    public void getPerRecordWritePermissions_drySkin_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_DRY_SKIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_DRY_SKIN);
    }

    @Test
    public void getPerRecordWritePermissions_earaches_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_EARACHES);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_EARACHES);
    }

    @Test
    public void getPerRecordWritePermissions_fatigue_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_FATIGUE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_FATIGUE);
    }

    @Test
    public void getPerRecordWritePermissions_fever_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_FEVER);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_FEVER);
    }

    @Test
    public void getPerRecordWritePermissions_generalizedBodyAche_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_GENERALIZED_BODY_ACHE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_GENERALIZED_BODY_ACHE);
    }

    @Test
    public void getPerRecordWritePermissions_hairLoss_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_HAIR_LOSS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_HAIR_LOSS);
    }

    @Test
    public void getPerRecordWritePermissions_headache_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEADACHE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_HEADACHE);
    }

    @Test
    public void getPerRecordWritePermissions_heartburn_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEARTBURN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_HEARTBURN);
    }

    @Test
    public void getPerRecordWritePermissions_heartPalpitations_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEART_PALPITATIONS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_HEART_PALPITATIONS);
    }

    @Test
    public void getPerRecordWritePermissions_hotFlashes_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_HOT_FLASHES);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_HOT_FLASHES);
    }

    @Test
    public void getPerRecordWritePermissions_insomnia_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_INSOMNIA);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_INSOMNIA);
    }

    @Test
    public void getPerRecordWritePermissions_jointPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_JOINT_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_JOINT_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_jointStiffness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_JOINT_STIFFNESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_JOINT_STIFFNESS);
    }

    @Test
    public void getPerRecordWritePermissions_lossOfAppetite_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_LOSS_OF_APPETITE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_LOSS_OF_APPETITE);
    }

    @Test
    public void getPerRecordWritePermissions_lossOfConsciousness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_LOSS_OF_CONSCIOUSNESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_LOSS_OF_CONSCIOUSNESS);
    }

    @Test
    public void getPerRecordWritePermissions_lowerBackPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_LOWER_BACK_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_LOWER_BACK_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_memoryLapse_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_MEMORY_LAPSE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_MEMORY_LAPSE);
    }

    @Test
    public void getPerRecordWritePermissions_moodChange_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_MOOD_CHANGE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_MOOD_CHANGE);
    }

    @Test
    public void getPerRecordWritePermissions_musclePain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_MUSCLE_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_MUSCLE_PAIN);
    }

    @Test
    public void getPerRecordWritePermissions_nausea_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_NAUSEA);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_NAUSEA);
    }

    @Test
    public void getPerRecordWritePermissions_nightSweats_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_NIGHT_SWEATS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_NIGHT_SWEATS);
    }

    @Test
    public void getPerRecordWritePermissions_pelvicPain_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_PELVIC_PAIN);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_PELVIC_PAIN);
    }

    @Test
    public void
            getPerRecordWritePermissions_rapidPoundingOrFlutteringHeartbeat_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_RAPID_POUNDING_OR_FLUTTERING_HEARTBEAT);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(
                        HealthPermissions.WRITE_SYMPTOM_RAPID_POUNDING_OR_FLUTTERING_HEARTBEAT);
    }

    @Test
    public void getPerRecordWritePermissions_reducedCapacityForExercise_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_REDUCED_CAPACITY_FOR_EXERCISE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_REDUCED_CAPACITY_FOR_EXERCISE);
    }

    @Test
    public void getPerRecordWritePermissions_runnyNose_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_RUNNY_NOSE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_RUNNY_NOSE);
    }

    @Test
    public void getPerRecordWritePermissions_shortnessOfBreath_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SHORTNESS_OF_BREATH);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SHORTNESS_OF_BREATH);
    }

    @Test
    public void getPerRecordWritePermissions_skippedHeartbeat_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SKIPPED_HEARTBEAT);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SKIPPED_HEARTBEAT);
    }

    @Test
    public void getPerRecordWritePermissions_sleepiness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SLEEPINESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SLEEPINESS);
    }

    @Test
    public void getPerRecordWritePermissions_sleepChanges_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SLEEP_CHANGES);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SLEEP_CHANGES);
    }

    @Test
    public void getPerRecordWritePermissions_sneezing_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SNEEZING);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SNEEZING);
    }

    @Test
    public void getPerRecordWritePermissions_snore_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SNORE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SNORE);
    }

    @Test
    public void getPerRecordWritePermissions_soreThroat_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_SORE_THROAT);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_SORE_THROAT);
    }

    @Test
    public void getPerRecordWritePermissions_stomachAche_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_STOMACH_ACHE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_STOMACH_ACHE);
    }

    @Test
    public void getPerRecordWritePermissions_stuffyNose_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_STUFFY_NOSE);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_STUFFY_NOSE);
    }

    @Test
    public void getPerRecordWritePermissions_unexplainedWeightChanges_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_UNEXPLAINED_WEIGHT_CHANGES);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_UNEXPLAINED_WEIGHT_CHANGES);
    }

    @Test
    public void getPerRecordWritePermissions_vaginalDryness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_VAGINAL_DRYNESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_VAGINAL_DRYNESS);
    }

    @Test
    public void getPerRecordWritePermissions_vaginalItchiness_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_VAGINAL_ITCHINESS);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_VAGINAL_ITCHINESS);
    }

    @Test
    public void getPerRecordWritePermissions_vomiting_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_VOMITING);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_VOMITING);
    }

    @Test
    public void getPerRecordWritePermissions_waterRetention_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_WATER_RETENTION);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_WATER_RETENTION);
    }

    @Test
    public void getPerRecordWritePermissions_wheezing_returnsCorrectPermission() {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_WHEEZING);
        assertThat(mSymptomRecordHelper.getPerRecordWritePermissions(record))
                .containsExactly(HealthPermissions.WRITE_SYMPTOM_WHEEZING);
    }

    @Test
    public void getGranularReadPermissions_returnsAllReadPermissions() {
        assertThat(mSymptomRecordHelper.getGranularReadPermissions())
                .containsExactly(
                        HealthPermissions.READ_SYMPTOM_ABDOMINAL_PAIN,
                        HealthPermissions.READ_SYMPTOM_ACNE,
                        HealthPermissions.READ_SYMPTOM_BACK_PAIN,
                        HealthPermissions.READ_SYMPTOM_BLOATING,
                        HealthPermissions.READ_SYMPTOM_BRAIN_FOG,
                        HealthPermissions.READ_SYMPTOM_BREAST_TENDERNESS,
                        HealthPermissions.READ_SYMPTOM_BRITTLE_NAILS,
                        HealthPermissions.READ_SYMPTOM_BURNING_MOUTH,
                        HealthPermissions.READ_SYMPTOM_CHEST_PAIN,
                        HealthPermissions.READ_SYMPTOM_CHEST_TIGHTNESS,
                        HealthPermissions.READ_SYMPTOM_CHILLS,
                        HealthPermissions.READ_SYMPTOM_CONSTIPATION,
                        HealthPermissions.READ_SYMPTOM_COUGH,
                        HealthPermissions.READ_SYMPTOM_CRAMPS,
                        HealthPermissions.READ_SYMPTOM_CRAVINGS,
                        HealthPermissions.READ_SYMPTOM_DEHYDRATION,
                        HealthPermissions.READ_SYMPTOM_DIARRHEA,
                        HealthPermissions.READ_SYMPTOM_DIFFICULTY_SWALLOWING,
                        HealthPermissions.READ_SYMPTOM_DIZZINESS,
                        HealthPermissions.READ_SYMPTOM_DRY_SKIN,
                        HealthPermissions.READ_SYMPTOM_EARACHES,
                        HealthPermissions.READ_SYMPTOM_FATIGUE,
                        HealthPermissions.READ_SYMPTOM_FEVER,
                        HealthPermissions.READ_SYMPTOM_GENERALIZED_BODY_ACHE,
                        HealthPermissions.READ_SYMPTOM_HAIR_LOSS,
                        HealthPermissions.READ_SYMPTOM_HEADACHE,
                        HealthPermissions.READ_SYMPTOM_HEARTBURN,
                        HealthPermissions.READ_SYMPTOM_HEART_PALPITATIONS,
                        HealthPermissions.READ_SYMPTOM_HOT_FLASHES,
                        HealthPermissions.READ_SYMPTOM_INSOMNIA,
                        HealthPermissions.READ_SYMPTOM_JOINT_PAIN,
                        HealthPermissions.READ_SYMPTOM_JOINT_STIFFNESS,
                        HealthPermissions.READ_SYMPTOM_LOSS_OF_APPETITE,
                        HealthPermissions.READ_SYMPTOM_LOSS_OF_CONSCIOUSNESS,
                        HealthPermissions.READ_SYMPTOM_LOWER_BACK_PAIN,
                        HealthPermissions.READ_SYMPTOM_MEMORY_LAPSE,
                        HealthPermissions.READ_SYMPTOM_MOOD_CHANGE,
                        HealthPermissions.READ_SYMPTOM_MUSCLE_PAIN,
                        HealthPermissions.READ_SYMPTOM_NAUSEA,
                        HealthPermissions.READ_SYMPTOM_NIGHT_SWEATS,
                        HealthPermissions.READ_SYMPTOM_PELVIC_PAIN,
                        HealthPermissions.READ_SYMPTOM_RAPID_POUNDING_OR_FLUTTERING_HEARTBEAT,
                        HealthPermissions.READ_SYMPTOM_REDUCED_CAPACITY_FOR_EXERCISE,
                        HealthPermissions.READ_SYMPTOM_RUNNY_NOSE,
                        HealthPermissions.READ_SYMPTOM_SHORTNESS_OF_BREATH,
                        HealthPermissions.READ_SYMPTOM_SKIPPED_HEARTBEAT,
                        HealthPermissions.READ_SYMPTOM_SLEEPINESS,
                        HealthPermissions.READ_SYMPTOM_SLEEP_CHANGES,
                        HealthPermissions.READ_SYMPTOM_SNEEZING,
                        HealthPermissions.READ_SYMPTOM_SNORE,
                        HealthPermissions.READ_SYMPTOM_SORE_THROAT,
                        HealthPermissions.READ_SYMPTOM_STOMACH_ACHE,
                        HealthPermissions.READ_SYMPTOM_STUFFY_NOSE,
                        HealthPermissions.READ_SYMPTOM_UNEXPLAINED_WEIGHT_CHANGES,
                        HealthPermissions.READ_SYMPTOM_VAGINAL_DRYNESS,
                        HealthPermissions.READ_SYMPTOM_VAGINAL_ITCHINESS,
                        HealthPermissions.READ_SYMPTOM_VOMITING,
                        HealthPermissions.READ_SYMPTOM_WATER_RETENTION,
                        HealthPermissions.READ_SYMPTOM_WHEEZING);
    }

    @Test
    public void
            testDeleteRecords_withPartialGranularWritePermissions_deletesOnlyPermittedRecords() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SymptomRecord.SYMPTOM_TYPE_WHEEZING);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        String uuidOne = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne).get(0);
        String uuidTwo = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordTwo).get(0);

        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME,
                /* grantedPerRecordWritePermissions= */ Set.of(
                        SymptomTypePermissionMapper.getWritePermission(SYMPTOM_TYPE_WHEEZING)),
                RecordIdFilter.fromId(SymptomRecord.class, uuidOne),
                RecordIdFilter.fromId(SymptomRecord.class, uuidTwo));

        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(PACKAGE_NAME, SymptomRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getUuid().toString()).isEqualTo(uuidTwo);
    }

    @Test
    public void testDeletion_grantBothPermissions_deletesBothRecords() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SYMPTOM_TYPE_WHEEZING);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        String uuidOne = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne).get(0);
        String uuidTwo = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordTwo).get(0);

        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME,
                /* grantedPerRecordWritePermissions= */ Set.of(
                        SymptomTypePermissionMapper.getWritePermission(SYMPTOM_TYPE_WHEEZING),
                        SymptomTypePermissionMapper.getWritePermission(SYMPTOM_TYPE_ACNE)),
                RecordIdFilter.fromId(SymptomRecord.class, uuidOne),
                RecordIdFilter.fromId(SymptomRecord.class, uuidTwo));

        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(PACKAGE_NAME, SymptomRecord.class);

        assertThat(records).hasSize(0);
    }

    @Test
    public void testDeletion_grantZeroPermissions_deletesNoRecords() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SYMPTOM_TYPE_WHEEZING);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        String uuidOne = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne).get(0);
        String uuidTwo = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordTwo).get(0);

        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME,
                /* grantedPerRecordWritePermissions= */ Set.of(),
                RecordIdFilter.fromId(SymptomRecord.class, uuidOne),
                RecordIdFilter.fromId(SymptomRecord.class, uuidTwo));

        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(PACKAGE_NAME, SymptomRecord.class);

        assertThat(records).hasSize(2);
        assertThat(
                        records.stream()
                                .map(recordInternal -> recordInternal.getUuid().toString())
                                .collect(Collectors.toSet()))
                .containsExactly(uuidOne, uuidTwo);
    }

    @Test
    public void testDeletion_grantOneRelevantAndOneIrrelevantPermission_deletesOnlyRelevant() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SYMPTOM_TYPE_WHEEZING);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        String uuidOne = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne).get(0);
        String uuidTwo = mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordTwo).get(0);

        mFitnessTestUtils.deleteRecords(
                PACKAGE_NAME,
                /* grantedPerRecordWritePermissions= */ Set.of(
                        SymptomTypePermissionMapper.getWritePermission(SYMPTOM_TYPE_WHEEZING),
                        SymptomTypePermissionMapper.getWritePermission(SYMPTOM_TYPE_COUGH)),
                RecordIdFilter.fromId(SymptomRecord.class, uuidOne),
                RecordIdFilter.fromId(SymptomRecord.class, uuidTwo));

        List<RecordInternal<?>> records =
                mFitnessTestUtils.readAllRecordsOfType(PACKAGE_NAME, SymptomRecord.class);

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getUuid().toString()).isEqualTo(uuidTwo);
    }

    @Test
    public void enforcePreUpsertChecks_updateNotes_noException() {
        SymptomRecordInternal record = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, record);
        record.setNotes("Testing");

        mSymptomRecordHelper.enforcePreUpsertChecks(List.of(record), mTransactionManager);
        // No exception thrown
    }

    @Test
    public void enforcePreUpsertChecks_updateTemporalType_noException() {
        SymptomRecordInternal record = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, record);
        record.setTemporalType(SymptomRecord.RECORD_TEMPORAL_TYPE_INSTANT);

        mSymptomRecordHelper.enforcePreUpsertChecks(List.of(record), mTransactionManager);
        // No exception thrown
    }

    @Test
    public void enforcePreUpsertChecks_updateCount_noException() {
        SymptomRecordInternal record = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, record);
        record.setCount(4);

        mSymptomRecordHelper.enforcePreUpsertChecks(List.of(record), mTransactionManager);
        // No exception thrown
    }

    @Test
    public void enforcePreUpsertChecks_updateSeverity_noException() {
        SymptomRecordInternal record = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, record);
        record.setSeverity(SymptomRecord.SEVERITY_MILD);

        mSymptomRecordHelper.enforcePreUpsertChecks(List.of(record), mTransactionManager);
        // No exception thrown
    }

    @Test
    public void enforcePreUpsertChecks_updateSymptomType_throwsIllegalArgumentException() {
        SymptomRecordInternal record = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords(PACKAGE_NAME, record);

        record.setSymptomType(SymptomRecord.SYMPTOM_TYPE_ACNE);
        IllegalArgumentException thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                mSymptomRecordHelper.enforcePreUpsertChecks(
                                        List.of(record), mTransactionManager));

        assertThat(thrown).hasMessageThat().isEqualTo("Updating Symptom type is not allowed.");
    }

    @Test
    public void enforcePreUpsertChecks_differentAppInfoId_noException() {
        mFitnessTestUtils.insertApp("com.other.package");
        SymptomRecordInternal existingRecord =
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        mFitnessTestUtils.insertRecords("com.other.package", existingRecord);

        SymptomRecordInternal updateRecord = getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ACNE);
        updateRecord.setUuid(existingRecord.getUuid());
        updateRecord.setPackageName(PACKAGE_NAME);
        mAppInfoHelper.populateAppInfoId(updateRecord, true);

        mSymptomRecordHelper.enforcePreUpsertChecks(List.of(updateRecord), mTransactionManager);
        // No exception thrown because existingRecord belongs to com.other.package, not
        // com.my.package
    }

    @Test
    public void enforcePreUpsertChecks_emptyList_noException() {
        mSymptomRecordHelper.enforcePreUpsertChecks(Collections.emptyList(), mTransactionManager);
        // No exception thrown
    }

    @Test
    public void read_withAbdominalPainPermission_readsOnlyAbdominalPain() {
        mFitnessTestUtils.insertRecords(
                PACKAGE_NAME,
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN),
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ACNE));

        WhereClauses whereClauses = new WhereClauses(AND);
        mSymptomRecordHelper.addCustomReadTableWhereClauses(
                whereClauses,
                Set.of(HealthPermissions.READ_SYMPTOM_ABDOMINAL_PAIN),
                /* enforceSelfRead= */ false);
        ReadTableRequest request =
                new ReadTableRequest(SymptomRecordHelper.TABLE_NAME).setWhereClause(whereClauses);

        try (Cursor cursor = mTransactionManager.read(request)) {
            assertThat(cursor.getCount()).isEqualTo(1);
            cursor.moveToFirst();
            SymptomRecordInternal record = mSymptomRecordHelper.populateSpecificRecordValue(cursor);
            assertThat(record.getSymptomType())
                    .isEqualTo(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN);
        }
    }

    @Test
    public void read_withAllPermissions_readsAll() {
        mFitnessTestUtils.insertRecords(
                PACKAGE_NAME,
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN),
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ACNE));

        WhereClauses whereClauses = new WhereClauses(AND);
        mSymptomRecordHelper.addCustomReadTableWhereClauses(
                whereClauses,
                Set.of(
                        HealthPermissions.READ_SYMPTOM_ABDOMINAL_PAIN,
                        HealthPermissions.READ_SYMPTOM_ACNE),
                /* enforceSelfRead= */ false);
        ReadTableRequest request =
                new ReadTableRequest(SymptomRecordHelper.TABLE_NAME).setWhereClause(whereClauses);

        try (Cursor cursor = mTransactionManager.read(request)) {
            assertThat(cursor.getCount()).isEqualTo(2);
        }
    }

    @Test
    public void read_withNoPermissions_readsNone() {
        mFitnessTestUtils.insertRecords(
                PACKAGE_NAME,
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ABDOMINAL_PAIN),
                getSymptomRecord(SymptomRecord.SYMPTOM_TYPE_ACNE));

        WhereClauses whereClauses = new WhereClauses(AND);
        mSymptomRecordHelper.addCustomReadTableWhereClauses(
                whereClauses, Collections.emptySet(), /* enforceSelfRead= */ false);
        ReadTableRequest request =
                new ReadTableRequest(SymptomRecordHelper.TABLE_NAME).setWhereClause(whereClauses);

        try (Cursor cursor = mTransactionManager.read(request)) {
            assertThat(cursor.getCount()).isEqualTo(0);
        }
    }

    @Test
    public void enforceSelfRead_readBothReadAndWritePermission() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SYMPTOM_TYPE_ABDOMINAL_PAIN);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne, recordTwo);

        WhereClauses whereClauses = new WhereClauses(AND);
        mSymptomRecordHelper.addCustomReadTableWhereClauses(
                whereClauses,
                Set.of(
                        HealthPermissions.READ_SYMPTOM_ABDOMINAL_PAIN,
                        HealthPermissions.WRITE_SYMPTOM_ACNE),
                /* enforceSelfRead= */ true);

        ReadTableRequest request =
                new ReadTableRequest(SymptomRecordHelper.TABLE_NAME).setWhereClause(whereClauses);

        List<Integer> symptomType = new ArrayList<>();
        try (Cursor cursor = mTransactionManager.read(request)) {
            while (cursor.moveToNext()) {
                symptomType.add(
                        mSymptomRecordHelper.populateSpecificRecordValue(cursor).getSymptomType());
            }
        }

        assertThat(symptomType).hasSize(2);
        assertThat(symptomType).containsExactly(SYMPTOM_TYPE_ABDOMINAL_PAIN, SYMPTOM_TYPE_ACNE);
    }

    @Test
    public void doNotEnforceSelfRead_readOnlyReadPermission() {
        SymptomRecordInternal recordOne = new SymptomRecordInternal();
        recordOne.setSymptomType(SYMPTOM_TYPE_ABDOMINAL_PAIN);

        SymptomRecordInternal recordTwo = new SymptomRecordInternal();
        recordTwo.setSymptomType(SYMPTOM_TYPE_ACNE);

        mFitnessTestUtils.insertRecords(PACKAGE_NAME, recordOne, recordTwo);

        WhereClauses whereClauses = new WhereClauses(AND);
        mSymptomRecordHelper.addCustomReadTableWhereClauses(
                whereClauses,
                Set.of(
                        HealthPermissions.READ_SYMPTOM_ABDOMINAL_PAIN,
                        HealthPermissions.WRITE_SYMPTOM_ACNE),
                /* enforceSelfRead= */ false);

        ReadTableRequest request =
                new ReadTableRequest(SymptomRecordHelper.TABLE_NAME).setWhereClause(whereClauses);

        List<Integer> symptomType = new ArrayList<>();
        try (Cursor cursor = mTransactionManager.read(request)) {
            while (cursor.moveToNext()) {
                symptomType.add(
                        mSymptomRecordHelper.populateSpecificRecordValue(cursor).getSymptomType());
            }
        }

        assertThat(symptomType).hasSize(1);
        assertThat(symptomType).containsExactly(SYMPTOM_TYPE_ABDOMINAL_PAIN);
    }

    private SymptomRecordInternal getSymptomRecord(int type) {
        SymptomRecordInternal record = new SymptomRecordInternal();
        record.setSymptomType(type);
        record.setStartTime(Instant.ofEpochMilli(1000).toEpochMilli());
        record.setEndTime(Instant.ofEpochMilli(2000).toEpochMilli());
        return record;
    }
}
