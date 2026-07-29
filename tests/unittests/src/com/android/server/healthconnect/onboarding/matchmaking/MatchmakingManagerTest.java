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
package com.android.server.healthconnect.onboarding.matchmaking;

import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_FIXED;
import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_SET;
import static android.content.pm.PackageManager.PERMISSION_DENIED;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;
import static android.health.connect.HealthDataCategory.ACTIVITY;
import static android.health.connect.HealthDataCategory.CYCLE_TRACKING;
import static android.health.connect.HealthDataCategory.NUTRITION;
import static android.health.connect.HealthDataCategory.SLEEP;
import static android.health.connect.HealthDataCategory.VITALS;
import static android.health.connect.HealthPermissions.READ_DISTANCE;
import static android.health.connect.HealthPermissions.READ_HEART_RATE;
import static android.health.connect.HealthPermissions.READ_SLEEP;
import static android.health.connect.HealthPermissions.READ_STEPS;
import static android.health.connect.HealthPermissions.READ_SYMPTOM_ACNE;
import static android.health.connect.HealthPermissions.READ_SYMPTOM_FATIGUE;
import static android.health.connect.HealthPermissions.READ_SYMPTOM_HEADACHE;
import static android.health.connect.HealthPermissions.READ_SYMPTOM_NAUSEA;
import static android.health.connect.HealthPermissions.WRITE_DISTANCE;
import static android.health.connect.HealthPermissions.WRITE_EXERCISE;
import static android.health.connect.HealthPermissions.WRITE_HEART_RATE;
import static android.health.connect.HealthPermissions.WRITE_MENSTRUATION;
import static android.health.connect.HealthPermissions.WRITE_NUTRITION;
import static android.health.connect.HealthPermissions.WRITE_SLEEP;
import static android.health.connect.HealthPermissions.WRITE_STEPS;
import static android.health.connect.HealthPermissions.WRITE_SYMPTOM_ACNE;
import static android.health.connect.HealthPermissions.WRITE_SYMPTOM_FATIGUE;
import static android.health.connect.HealthPermissions.WRITE_SYMPTOM_HEADACHE;
import static android.health.connect.HealthPermissions.WRITE_SYMPTOM_NAUSEA;

import static com.android.healthfitness.beta.Flags.FLAG_SHARED_UID_SUPPORT;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.DeviceDataProviderInfo;
import android.health.connect.DeviceDataSourceInfo;
import android.health.connect.HealthApp;
import android.health.connect.MatchmakingRequest;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.Device;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.HeartRateRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.SkinTemperatureRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.StepsRecord;
import android.health.connect.datatypes.SymptomRecord;
import android.health.connect.device.DeviceDataTypeAdvertisement;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.device.DeviceDataProviderManager;
import com.android.server.healthconnect.permission.HealthConnectPermissionHelper;
import com.android.server.healthconnect.permission.PackageInfoUtils;
import com.android.server.healthconnect.storage.HealthConnectContext;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Test class for the {@link MatchmakingManager} class. */
@RunWith(AndroidJUnit4.class)
public class MatchmakingManagerTest {

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private HealthConnectPermissionHelper mHealthConnectPermissionHelper;
    @Mock private PackageInfoUtils mPackageInfoUtils;
    @Mock private MatchmakingDenialStateManager mMatchmakingDenialStateManager;
    @Mock private Context mMockContext;
    @Mock private Context mMockBaseContext;
    @Mock private PackageManager mMockPackageManager;

    private final HealthConnectMappings mHealthConnectMappings = new HealthConnectMappings();

    private MatchmakingManager mMatchmakingManager;
    @Mock private DeviceDataProviderManager mDeviceDataProviderManager;

    private static final String PACKAGE_NAME = "com.example.app";
    private static final String PACKAGE_NAME_2 = "com.example.app2";
    private static final String PACKAGE_NAME_3 = "com.example.app3";

    private static final String DEVICE_PACKAGE_NAME = "device.package.name";
    private static final String DEVICE_PACKAGE_NAME_2 = "device.package.name2";
    private static final String DEVICE_PACKAGE_NAME_3 = "device.package.name3";

    private static final String DEVICE_DATA_PROVIDER_PACKAGE_NAME = "ddp.package.name";
    private static final String DEVICE_DATA_PROVIDER_PACKAGE_NAME_2 = "ddp.package.name2";
    private static final String DEVICE_DATA_PROVIDER_PACKAGE_NAME_3 = "ddp.package.name3";

    private static final String DEVICE_ID = "device.id";
    private static final String DEVICE_ID_2 = "device.id2";
    private static final String DEVICE_ID_3 = "device.id3";

    @Before
    public void setUp() throws PackageManager.NameNotFoundException {
        Context context = InstrumentationRegistry.getTargetContext();
        when(mMockContext.createContextAsUser(any(UserHandle.class), anyInt()))
                .thenReturn(mMockBaseContext);
        when(mMockBaseContext.getPackageManager()).thenReturn(mMockPackageManager);
        when(mMockBaseContext.getUser()).thenReturn(context.getUser());

        HealthConnectContext userContext =
                HealthConnectContext.create(mMockContext, context.getUser(), null, null);
        mMatchmakingManager =
                new MatchmakingManager(
                        userContext,
                        mHealthConnectPermissionHelper,
                        mPackageInfoUtils,
                        mHealthConnectMappings,
                        mMatchmakingDenialStateManager,
                        mDeviceDataProviderManager);
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(anyString(), anyString(), anyInt()))
                .thenReturn(false);

        when(mMockPackageManager.getPackageUid(anyString(), any()))
                .thenAnswer(invocation -> Math.abs(invocation.getArgument(0).hashCode()));
        when(mMockPackageManager.getPackagesForUid(anyInt())).thenReturn(null);
    }

    @After
    public void tearDown() {
        clearInvocations(mHealthConnectPermissionHelper, mPackageInfoUtils);
    }

    @Test
    public void constructor_initializesFields() {
        assertThat(mMatchmakingManager).isNotNull();
    }

    @Test
    public void fetchMatchingApps_noReadPermissionsRequested_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_noMatchingWritePermission_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));

        PackageInfo nonMatchingApp =
                createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(nonMatchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_matchExists_returnsMatchingApp() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_matchExists_paused_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY))
                .thenReturn(true);
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_systemAppWouldMatch_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ true);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_matchingWritePermissionAlreadyGranted_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_GRANTED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_matchingWritePermissionUserFixed_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, FLAG_PERMISSION_USER_FIXED);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_matchingWritePermissionUserSet_returnsMatchingApp() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, FLAG_PERMISSION_USER_SET);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void
            fetchMatchingApps_querySymptomsRecordType_noMatchForSymptomPermission_returnsEmpty() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE));
        // Writing app can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_SYMPTOM_HEADACHE, WRITE_SYMPTOM_NAUSEA});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, 0);

        // SYMPTOMS requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Set.of(SymptomRecord.class), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_querySymptomsRecordType_matchExists_returnMatchingApp() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE));
        // Writing app 1 can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_SYMPTOM_HEADACHE, WRITE_SYMPTOM_NAUSEA});
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, 0);

        // Writing app 2 can write SYMPTOM_ACNE and SYMPTOM_FATIGUE
        PackageInfo matchingApp2 =
                createPackageInfo(
                        PACKAGE_NAME_3, new String[] {WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp, matchingApp2));
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_SYMPTOM_ACNE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_SYMPTOM_ACNE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_SYMPTOM_FATIGUE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_SYMPTOM_FATIGUE, 0);

        // SYMPTOMS requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Set.of(SymptomRecord.class), PACKAGE_NAME);

        assertThat(result)
                .containsExactly(
                        PACKAGE_NAME_3, ImmutableSet.of(WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE));
    }

    @Test
    public void fetchMatchingApps_queryMixedRecordTypes_matchExists_returnMatchingApp() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE, READ_SLEEP
        mockCallerApp(
                PACKAGE_NAME,
                ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE, READ_SLEEP));
        // Writing app 1 can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA and SLEEP
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_SYMPTOM_HEADACHE, WRITE_SYMPTOM_NAUSEA, WRITE_SLEEP});
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_HEADACHE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_NAUSEA, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SLEEP, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SLEEP, 0);

        // Writing app 2 can write SYMPTOM_ACNE and SYMPTOM_FATIGUE
        PackageInfo matchingApp2 =
                createPackageInfo(
                        PACKAGE_NAME_3, new String[] {WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp, matchingApp2));
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_SYMPTOM_ACNE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_SYMPTOM_ACNE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_SYMPTOM_FATIGUE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_SYMPTOM_FATIGUE, 0);

        // SYMPTOMS and SLEEP requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(SymptomRecord.class, SleepSessionRecord.class), PACKAGE_NAME);

        assertThat(result)
                .containsExactly(
                        PACKAGE_NAME_2, ImmutableSet.of(WRITE_SLEEP),
                        PACKAGE_NAME_3, ImmutableSet.of(WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE));
    }

    @Test
    @EnableFlags({com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS})
    public void fetchMatchingApps_discoverReaders_querySymptoms_noPermissionMatch_returnsEmpty() {
        // Calling app advertised WRITE_SYMPTOM_HEADACHE, WRITE_SYMPTOM_NAUSEA
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpSymptomAdvertisements(
                PACKAGE_NAME,
                List.of(SymptomRecord.SYMPTOM_TYPE_HEADACHE, SymptomRecord.SYMPTOM_TYPE_NAUSEA));

        // Reading app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2, new String[] {READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_SYMPTOM_ACNE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_SYMPTOM_ACNE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_SYMPTOM_FATIGUE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_SYMPTOM_FATIGUE, 0);

        // SYMPTOMS requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(SymptomRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS})
    public void fetchMatchingApps_discoverReaders_querySymptoms_matchExists_returnsApp() {
        // Calling app advertised WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpSymptomAdvertisements(
                PACKAGE_NAME,
                List.of(SymptomRecord.SYMPTOM_TYPE_ACNE, SymptomRecord.SYMPTOM_TYPE_FATIGUE));

        // Reading app 1 can read READ_SYMPTOM_HEADACHE and READ_SYMPTOM_NAUSEA
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2, new String[] {READ_SYMPTOM_HEADACHE, READ_SYMPTOM_NAUSEA});
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_SYMPTOM_HEADACHE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_SYMPTOM_HEADACHE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_SYMPTOM_NAUSEA, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_SYMPTOM_NAUSEA, 0);

        // Reading app 2 can read READ_SYMPTOM_ACNE and READ_SYMPTOM_FATIGUE
        PackageInfo matchingApp2 =
                createPackageInfo(
                        PACKAGE_NAME_3, new String[] {READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp, matchingApp2));
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, READ_SYMPTOM_ACNE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, READ_SYMPTOM_ACNE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_3, READ_SYMPTOM_FATIGUE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, READ_SYMPTOM_FATIGUE, 0);

        // SYMPTOMS requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(SymptomRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result)
                .containsExactly(
                        PACKAGE_NAME_3, ImmutableSet.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE));
    }

    @Test
    @EnableFlags({com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS})
    public void fetchMatchingApps_mixedSymptomPermissions_directionDeterminesMatch() {
        // Calling app has mixed permissions: reads ACNE, writes FATIGUE
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SYMPTOM_ACNE));
        mockDdpSymptomAdvertisements(PACKAGE_NAME, List.of(SymptomRecord.SYMPTOM_TYPE_FATIGUE));

        // App 1 is a writer: writes ACNE (matches caller's READ)
        PackageInfo appWriter =
                createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_SYMPTOM_ACNE});
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SYMPTOM_ACNE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SYMPTOM_ACNE, 0);

        // App 2 is a reader: reads FATIGUE (matches caller's WRITE)
        PackageInfo appReader =
                createPackageInfo(PACKAGE_NAME_3, new String[] {READ_SYMPTOM_FATIGUE});
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, READ_SYMPTOM_FATIGUE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, READ_SYMPTOM_FATIGUE, 0);

        mockCompatibleHealthConnectApps(ImmutableList.of(appWriter, appReader));

        // Case 1: Discover Writers (caller reads -> matches writers)
        Map<String, Set<String>> resultWriters =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(SymptomRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_WRITERS);
        assertThat(resultWriters)
                .containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_SYMPTOM_ACNE));

        // Case 2: Discover Readers (caller writes -> matches readers)
        Map<String, Set<String>> resultReaders =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(SymptomRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);
        assertThat(resultReaders)
                .containsExactly(PACKAGE_NAME_3, ImmutableSet.of(READ_SYMPTOM_FATIGUE));
    }

    @Test
    public void fetchMatchingApps_queryOneRecordType_matchExists_returnMatchingApp() {
        // Calling app can read HEART_RATE, DISTANCE and STEPS.
        mockCallerApp(
                PACKAGE_NAME,
                ImmutableList.of(
                        READ_HEART_RATE, READ_DISTANCE, READ_STEPS, WRITE_STEPS, WRITE_DISTANCE));
        // Writing app could write HEART_RATE, DISTANCE and STEPS.
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_STEPS, READ_STEPS, WRITE_DISTANCE, WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_DISTANCE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_DISTANCE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);

        // STEPS requested.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Set.of(StepsRecord.class), PACKAGE_NAME);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_queryMultipleRecordTypes_matchExists_returnMatchingApp() {
        // Calling app can read HEART_RATE, DISTANCE and STEPS.
        mockCallerApp(
                PACKAGE_NAME,
                ImmutableList.of(
                        READ_HEART_RATE, READ_DISTANCE, READ_STEPS, WRITE_STEPS, WRITE_DISTANCE));
        // Writing app could write HEART_RATE, DISTANCE and STEPS.
        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_STEPS, READ_STEPS, WRITE_DISTANCE, WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_DISTANCE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_DISTANCE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);

        Set<Class<? extends Record>> queriedRecordTypes =
                Set.of(
                        StepsRecord.class,
                        ExerciseSessionRecord.class,
                        SkinTemperatureRecord.class,
                        HeartRateRecord.class,
                        DistanceRecord.class);
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(queriedRecordTypes, PACKAGE_NAME);

        assertThat(result)
                .containsExactly(
                        PACKAGE_NAME_2,
                        ImmutableSet.of(WRITE_STEPS, WRITE_DISTANCE, WRITE_HEART_RATE));
    }

    @Test
    public void fetchMatchingApps_multipleWritingApps_oneMatching_returnMatchingApp() {
        // Calling app can read HEART_RATE and DISTANCE.
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_HEART_RATE, READ_DISTANCE));

        PackageInfo matchingApp =
                createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_HEART_RATE});
        PackageInfo nonMatchingApp = createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp, nonMatchingApp));

        // Matching app could write HEART_RATE.
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);

        // Non matching app could write STEPS.
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_STEPS, 0);

        // Querying STEPS, DISTANCE, HEART_RATE.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(StepsRecord.class, DistanceRecord.class, HeartRateRecord.class),
                        PACKAGE_NAME);

        // Match exists for HEART_RATE.
        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_HEART_RATE));
    }

    @Test
    public void fetchMatchingApps_multipleWritingApps_multipleMatching_returnMatchingApps() {
        // Calling app can read HEART_RATE and DISTANCE.
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_HEART_RATE, READ_DISTANCE, READ_STEPS));

        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_HEART_RATE, WRITE_STEPS, READ_DISTANCE});
        PackageInfo matchingApp2 = createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_DISTANCE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp, matchingApp2));

        // Matching app could write HEART_RATE.
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        // Matching app 2 could write DISTANCE.
        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_DISTANCE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_DISTANCE, 0);

        // Querying STEPS, DISTANCE, HEART_RATE.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(StepsRecord.class, DistanceRecord.class, HeartRateRecord.class),
                        PACKAGE_NAME);

        // Match exists for HEART_RATE.
        assertThat(result)
                .containsExactly(
                        PACKAGE_NAME_2,
                        ImmutableSet.of(WRITE_HEART_RATE, WRITE_STEPS),
                        PACKAGE_NAME_3,
                        ImmutableSet.of(WRITE_DISTANCE));
    }

    @Test
    public void fetchMatchingApps_oneAppMorePermissions_oneUserFixed_returnsFilteredPermissions() {
        // Calling app can read HEART_RATE and DISTANCE.
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE, READ_DISTANCE));

        PackageInfo matchingApp =
                createPackageInfo(
                        PACKAGE_NAME_2,
                        new String[] {WRITE_HEART_RATE, WRITE_STEPS, WRITE_DISTANCE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));

        // Matching app could write HEART_RATE and DISTANCE.
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_HEART_RATE, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_DISTANCE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_DISTANCE, FLAG_PERMISSION_USER_FIXED);

        // Querying DISTANCE, HEART_RATE, and STEPS.
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(DistanceRecord.class, HeartRateRecord.class, StepsRecord.class),
                        PACKAGE_NAME);

        // Match exists for HEART_RATE.
        assertThat(result)
                .containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_HEART_RATE, WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_oneCategoryPaused_returnsSuggestionsForOtherCategories() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_SLEEP));
        // Matchmaking is paused for ACTIVITY category.
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY))
                .thenReturn(true);
        PackageInfo matchingApp =
                createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS, WRITE_SLEEP});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SLEEP, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SLEEP, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        // STEPS is filtered out as ACTIVITY category is paused.
        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_SLEEP));
    }

    @Test
    public void fetchMatchingApps_allCategoriesPaused_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_SLEEP));
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        eq(PACKAGE_NAME), eq(PACKAGE_NAME_2), anyInt()))
                .thenReturn(true);
        PackageInfo matchingApp =
                createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS, WRITE_SLEEP});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_SLEEP, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_SLEEP, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_matchExists_returnsMatchingApp() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpAdvertisementsForRecordTypes(PACKAGE_NAME, List.of(StepsRecord.class));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(READ_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_advertisementDisabled_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        DeviceDataTypeAdvertisement stepsAd = createAdvertisement(StepsRecord.class, false);
        mockDdpAdvertisements(PACKAGE_NAME, List.of(stepsAd));

        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_noAdvertisement_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(WRITE_STEPS));
        mockDdpAdvertisements(PACKAGE_NAME, List.of());

        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_doesNotMatchOtherDdpAdvertisements() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpAdvertisementsForRecordTypes(PACKAGE_NAME, List.of(StepsRecord.class));

        mockDdpAdvertisementsForRecordTypes(PACKAGE_NAME_3, List.of(HeartRateRecord.class));

        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_HEART_RATE, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_takesIntersection() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpAdvertisementsForRecordTypes(
                PACKAGE_NAME, List.of(StepsRecord.class, HeartRateRecord.class));

        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_HEART_RATE, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(READ_HEART_RATE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_candidateIsWriter_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpAdvertisementsForRecordTypes(PACKAGE_NAME, List.of(StepsRecord.class));

        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW,
        com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS
    })
    public void fetchMatchingApps_discoverReaders_queryRecordType_matchExists_returnsApp() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());
        mockDdpAdvertisementsForRecordTypes(
                PACKAGE_NAME, List.of(StepsRecord.class, HeartRateRecord.class));
        PackageInfo matchingApp =
                createPackageInfo(PACKAGE_NAME_2, new String[] {READ_STEPS, READ_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_STEPS, 0);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_HEART_RATE, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Set.of(StepsRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(READ_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    @DisableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void fetchMatchingApps_discoverReaders_flagDisabled_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(WRITE_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {READ_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, READ_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, READ_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of(),
                        MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_includeAndExcludeFiltersProvided_throws() {
        Set<DataOrigin> includeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME).build(),
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build());
        Set<DataOrigin> excludeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(PACKAGE_NAME_3).build());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mMatchmakingManager.fetchMatchingApps(
                                Collections.emptySet(),
                                PACKAGE_NAME,
                                includeDataSources,
                                excludeDataSources,
                                android.health.connect.MatchmakingRequest
                                        .MATCHMAKING_MODE_DISCOVER_WRITERS));
    }

    @Test
    public void fetchMatchingApps_includeFilterProvided_returnsOnlyAppsInIncludeFilter() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, true);
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, true);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> includeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        includeDataSources,
                        Set.of(),
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_includeFilterProvided_noMatchingAppsReturned() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, true);
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, true);
        mockPackageVisibility(PACKAGE_NAME, "another.package.name", true);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> includeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName("another.package.name").build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        includeDataSources,
                        Set.of(),
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_includeFilterProvided_hidesPackagesWithoutVisibility() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, true);
        // No visibility over this package, so do not return it as a match
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, false);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> includeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        includeDataSources,
                        Set.of(),
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_excludeFilterProvided_skipsAppsInFilter() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, true);
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, true);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> excludeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        excludeDataSources,
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).containsExactly(PACKAGE_NAME_3, ImmutableSet.of(WRITE_HEART_RATE));
    }

    @Test
    public void fetchMatchingApps_excludeFilterProvided_noMatchingApps() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, true);
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, true);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> excludeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build(),
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_3).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        excludeDataSources,
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_excludeFilterProvided_returnsPackagesWithoutVisibility() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_HEART_RATE));

        PackageInfo matchingApp1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo matchingApp2 =
                createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_HEART_RATE});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp1, matchingApp2));
        // No visibility over PACKAGE_NAME_2, so even if it's present in the exclude filter, we will
        // return it as a match
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_2, false);
        mockPackageVisibility(PACKAGE_NAME, PACKAGE_NAME_3, true);

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_HEART_RATE, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_HEART_RATE, 0);

        Set<DataOrigin> excludeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build(),
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_3).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(
                        Collections.emptySet(),
                        PACKAGE_NAME,
                        Set.of(),
                        excludeDataSources,
                        android.health.connect.MatchmakingRequest
                                .MATCHMAKING_MODE_DISCOVER_WRITERS);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_includeAndExcludeFiltersProvided_throws() {
        Set<DataOrigin> includeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME).build(),
                        new DataOrigin.Builder().setPackageName(PACKAGE_NAME_2).build());
        Set<DataOrigin> excludeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(PACKAGE_NAME_3).build());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        mMatchmakingManager.fetchMatchingDevices(
                                Collections.emptySet(),
                                PACKAGE_NAME,
                                includeDataSources,
                                excludeDataSources));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_noReadPermissionsRequested_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, Collections.emptyList());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_noMatchingWritePermissions_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SLEEP));

        Device device = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin = new DataOrigin.Builder().setPackageName("device.package").build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class).build();

        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement));

        DeviceDataSourceInfo nonMatchingDeviceInfo =
                new DeviceDataSourceInfo(origin, device, true, List.of(providerInfo));

        mockCompatibleDevices(ImmutableList.of(nonMatchingDeviceInfo));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());

        assertThat(result).isEmpty();
    }

    // TODO (b/462180668) fetchMatchingDevices_noMatchingWritePermissionsForSymptom_returnsEmpty

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_noDevicesExist_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SLEEP));
        mockCompatibleDevices(ImmutableList.of());
        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());

        assertThat(result).isEmpty();
    }

    @Test
    @DisableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    public void fetchMatchingDevices_flagOff_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SLEEP));
        Device device = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class).build();

        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement));

        DeviceDataSourceInfo nonMatchingDeviceInfo =
                new DeviceDataSourceInfo(origin, device, true, List.of(providerInfo));

        mockCompatibleDevices(ImmutableList.of(nonMatchingDeviceInfo));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_matchingWritePermissionsAreUserEnabled_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE));
        Device device = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(true)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(true)
                        .build();

        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo =
                new DeviceDataSourceInfo(origin, device, true, List.of(providerInfo));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result).isEmpty();
    }

    // TODO (b/466983701)
    // fetchMatchingDevices_matchingWritePermissionsNotVisibleByDefault_noIncludeFilter_returnsEmpty
    // TODO (b/466983701)
    // fetchMatchingDevices_matchingWritePermissionsNotVisibleByDefault_withIncludeFilter_returnsMatch

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_matchExists_returnsMatchingDevice() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE));
        Device device = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo =
                new DeviceDataSourceInfo(origin, device, true, List.of(providerInfo));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(DEVICE_PACKAGE_NAME, Set.of(WRITE_STEPS, WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_matchExists_paused_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE));
        Device device = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo =
                new DeviceDataSourceInfo(origin, device, true, List.of(providerInfo));
        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo));
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, DEVICE_PACKAGE_NAME, ACTIVITY))
                .thenReturn(true);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_matchExists_oneCategoryPaused_returnsMatchingDevices() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE, READ_SLEEP));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement sleepAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SleepSessionRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(sleepAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, DEVICE_PACKAGE_NAME, ACTIVITY))
                .thenReturn(false);
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, DEVICE_PACKAGE_NAME_2, SLEEP))
                .thenReturn(true);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(DEVICE_PACKAGE_NAME, Set.of(WRITE_DISTANCE, WRITE_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void
            fetchMatchingDevices_matchExists_oneCategoryPausedForDevice_returnsMatchingPermissions() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE, READ_SLEEP));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement sleepAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SleepSessionRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(sleepAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(
                        origin1, device1, true, List.of(providerInfo1, providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1));
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, DEVICE_PACKAGE_NAME, ACTIVITY))
                .thenReturn(false);
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        PACKAGE_NAME, DEVICE_PACKAGE_NAME, SLEEP))
                .thenReturn(true);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(DEVICE_PACKAGE_NAME, Set.of(WRITE_DISTANCE, WRITE_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_queryOneRecordType_multipleMatches_returnsMatchingDevices() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME,
                        Set.of(WRITE_DISTANCE),
                        DEVICE_PACKAGE_NAME_2,
                        Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void
            fetchMatchingDevices_querySymptomsRecordType_noMatchForSymptomPermission_returnsEmpty() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE));
        // Writing device can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement symptomHeadacheAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEADACHE)
                        .build();
        DeviceDataTypeAdvertisement symptomNauseaAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_NAUSEA)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(symptomHeadacheAdvertisement, symptomNauseaAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Set.of(SymptomRecord.class), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_querySymptomRecordType_matchExists_returnMatchingDevice() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE));
        // Writing device 1 can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA and STEPS
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement symptomHeadacheAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEADACHE)
                        .build();
        DeviceDataTypeAdvertisement symptomNauseaAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_NAUSEA)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(symptomHeadacheAdvertisement, symptomNauseaAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataTypeAdvertisement symptomAcneAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_ACNE)
                        .build();
        DeviceDataTypeAdvertisement symptomFatigueAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_FATIGUE)
                        .build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(symptomAcneAdvertisement, symptomFatigueAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Set.of(SymptomRecord.class), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME_2, Set.of(WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void
            fetchMatchingDevices_queryAllRecordTypes_filtersOutAdvertisementsNotVisibleByDefault() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE, READ_STEPS));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .setVisibleByDefaultInMatchmaking(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .setVisibleByDefaultInMatchmaking(true)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME,
                        Set.of(WRITE_DISTANCE),
                        DEVICE_PACKAGE_NAME_2,
                        Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void
            fetchMatchingDevices_querySpecificRecordTypes_includesAdvertisementsNotVisibleByDefault() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE, READ_STEPS));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .setVisibleByDefaultInMatchmaking(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .setVisibleByDefaultInMatchmaking(true)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Set.of(StepsRecord.class, DistanceRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME,
                        Set.of(WRITE_DISTANCE, WRITE_STEPS),
                        DEVICE_PACKAGE_NAME_2,
                        Set.of(WRITE_DISTANCE, WRITE_STEPS));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_queryMixedRecordType_matchExists_returnMatchingDevices() {
        // Calling app can read READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE, READ_STEPS
        mockCallerApp(
                PACKAGE_NAME,
                ImmutableList.of(READ_SYMPTOM_ACNE, READ_SYMPTOM_FATIGUE, READ_STEPS));
        // Writing device 1 can write SYMPTOM_HEADACHE and SYMPTOM_NAUSEA and STEPS
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement symptomHeadacheAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_HEADACHE)
                        .build();
        DeviceDataTypeAdvertisement symptomNauseaAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_NAUSEA)
                        .build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(
                                symptomHeadacheAdvertisement,
                                symptomNauseaAdvertisement,
                                stepsAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataTypeAdvertisement symptomAcneAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_ACNE)
                        .build();
        DeviceDataTypeAdvertisement symptomFatigueAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                        .setUserEnabled(false)
                        .setSymptomType(SymptomRecord.SYMPTOM_TYPE_FATIGUE)
                        .build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(symptomAcneAdvertisement, symptomFatigueAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Set.of(SymptomRecord.class, StepsRecord.class),
                        PACKAGE_NAME,
                        Set.of(),
                        Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME, Set.of(WRITE_STEPS),
                        DEVICE_PACKAGE_NAME_2, Set.of(WRITE_SYMPTOM_ACNE, WRITE_SYMPTOM_FATIGUE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_multipleDDPsPerDevice_returnsMatchingDevices() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME,
                        Set.of(WRITE_STEPS),
                        DEVICE_PACKAGE_NAME_2,
                        Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_multipleDDPsPerDevice_excludesDeviceWhenNoMatchingDDP() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS, READ_SLEEP));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(true)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement sleepAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(SleepSessionRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(distanceAdvertisement));

        Device device3 = new Device.Builder().setManufacturer("Man3").build();
        DataOrigin origin3 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_3).build();
        DeviceDataProviderInfo providerInfo3 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_3,
                        DEVICE_ID_3,
                        "",
                        "",
                        ImmutableSet.of(sleepAdvertisement));

        // Should not return because the DDP steps config is already enabled
        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        // Should not return because DPP does not have matching permissions
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));
        // Should return because DDP is a match
        DeviceDataSourceInfo matchingDeviceInfo3 =
                new DeviceDataSourceInfo(origin3, device3, true, List.of(providerInfo3));

        mockCompatibleDevices(
                ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2, matchingDeviceInfo3));

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), Set.of());
        assertThat(result).containsExactly(DEVICE_PACKAGE_NAME_3, Set.of(WRITE_SLEEP));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_includeOneDataSource_matchExists() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        // Should not return because not in the include filter
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        DataOrigin includeDataSource =
                new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(includeDataSource), Set.of());
        assertThat(result).containsExactly(DEVICE_PACKAGE_NAME, Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_includeMultipleDataSources_matchExists() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        Set<DataOrigin> includeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build(),
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, includeDataSources, Set.of());
        assertThat(result)
                .containsExactly(
                        DEVICE_PACKAGE_NAME,
                        Set.of(WRITE_DISTANCE),
                        DEVICE_PACKAGE_NAME_2,
                        Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_includeMultipleDataSources_noMatch() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        Set<DataOrigin> includeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_3).build(),
                        new DataOrigin.Builder().setPackageName("some.other.device").build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, includeDataSources, Set.of());
        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_excludeOneDataSource_returnsMatches() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        Set<DataOrigin> excludeDataSources =
                Set.of(new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), excludeDataSources);
        assertThat(result).containsExactly(DEVICE_PACKAGE_NAME, Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_excludeMultipleDataSources_returnsMatches() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        Set<DataOrigin> excludeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build(),
                        new DataOrigin.Builder().setPackageName("another.device").build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), excludeDataSources);
        assertThat(result).containsExactly(DEVICE_PACKAGE_NAME_2, Set.of(WRITE_DISTANCE));
    }

    @Test
    @EnableFlags({
        Flags.FLAG_DEVICE_DATA_PROVIDERS_API,
        Flags.FLAG_DEVICE_DATA_PROVIDERS_DB,
        Flags.FLAG_DEVELOPMENT_DATABASE_RW
    })
    public void fetchMatchingDevices_excludeMultipleDataSources_returnsEmpty() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_DISTANCE));
        Device device1 = new Device.Builder().setManufacturer("Man1").build();
        DataOrigin origin1 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build();
        DeviceDataTypeAdvertisement stepsAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(StepsRecord.class)
                        .setUserEnabled(false)
                        .build();
        DeviceDataTypeAdvertisement distanceAdvertisement =
                new DeviceDataTypeAdvertisement.Builder(DistanceRecord.class)
                        .setUserEnabled(false)
                        .build();

        DeviceDataProviderInfo providerInfo1 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        DEVICE_ID,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        Device device2 = new Device.Builder().setManufacturer("Man2").build();
        DataOrigin origin2 = new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build();

        DeviceDataProviderInfo providerInfo2 =
                new DeviceDataProviderInfo(
                        DEVICE_DATA_PROVIDER_PACKAGE_NAME_2,
                        DEVICE_ID_2,
                        "",
                        "",
                        ImmutableSet.of(stepsAdvertisement, distanceAdvertisement));

        DeviceDataSourceInfo matchingDeviceInfo1 =
                new DeviceDataSourceInfo(origin1, device1, true, List.of(providerInfo1));
        DeviceDataSourceInfo matchingDeviceInfo2 =
                new DeviceDataSourceInfo(origin2, device2, true, List.of(providerInfo2));

        mockCompatibleDevices(ImmutableList.of(matchingDeviceInfo1, matchingDeviceInfo2));
        Set<DataOrigin> excludeDataSources =
                Set.of(
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME).build(),
                        new DataOrigin.Builder().setPackageName(DEVICE_PACKAGE_NAME_2).build());

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingDevices(
                        Collections.emptySet(), PACKAGE_NAME, Set.of(), excludeDataSources);
        assertThat(result).isEmpty();
    }

    @Test
    public void recordMatchmakingDenial_callsDenialManager() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME, Map.of(PACKAGE_NAME_2, List.of(WRITE_EXERCISE)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
    }

    @Test
    public void recordMatchmakingDenial_sleepCategory_callsDenialManager() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME, Map.of(PACKAGE_NAME_2, List.of(WRITE_SLEEP)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, SLEEP);
    }

    @Test
    public void recordMatchmakingDenial_multiplePermissionsSameCategory_callsDenialManagerOnce() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME, Map.of(PACKAGE_NAME_2, List.of(WRITE_EXERCISE, WRITE_STEPS)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
    }

    @Test
    public void recordMatchmakingDenial_duplicatePermissionsSameCategory_callsDenialManagerOnce() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME,
                Map.of(
                        PACKAGE_NAME_2,
                        List.of(WRITE_EXERCISE, WRITE_STEPS, WRITE_EXERCISE, WRITE_EXERCISE)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
    }

    @Test
    public void recordMatchmakingDenial_multipleCategories_callsForEachCategory() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME,
                Map.of(
                        PACKAGE_NAME_2,
                        List.of(
                                WRITE_EXERCISE,
                                WRITE_SLEEP,
                                WRITE_MENSTRUATION,
                                WRITE_HEART_RATE,
                                WRITE_NUTRITION)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, SLEEP);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, CYCLE_TRACKING);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, VITALS);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, NUTRITION);
    }

    @Test
    public void recordMatchmakingDenial_multipleMatchingApps_callsForEachApp() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME,
                Map.of(
                        PACKAGE_NAME_2,
                        List.of(WRITE_EXERCISE, WRITE_SLEEP),
                        PACKAGE_NAME_3,
                        List.of(WRITE_EXERCISE, WRITE_SLEEP)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, SLEEP);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_3, ACTIVITY);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_3, SLEEP);
    }

    @Test
    @DisableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void recordMatchmakingDenial_filtersNonWritePermissions() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME, Map.of(PACKAGE_NAME_2, List.of(WRITE_EXERCISE, READ_SLEEP)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
        verify(mMatchmakingDenialStateManager, never())
                .recordMatchmakingDenial(any(), any(), eq(SLEEP));
    }

    @Test
    @EnableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void recordMatchmakingDenial_matchmakingReadsEnabled_doesNotFilterReadPermissions() {
        mMatchmakingManager.recordMatchmakingDenial(
                PACKAGE_NAME, Map.of(PACKAGE_NAME_2, List.of(WRITE_EXERCISE, READ_SLEEP)));

        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, ACTIVITY);
        verify(mMatchmakingDenialStateManager)
                .recordMatchmakingDenial(PACKAGE_NAME, PACKAGE_NAME_2, SLEEP);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void fetchMatchingApps_sharedUid_candidateExcludesNonDeclaringPartner() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));

        PackageInfo candidate1 = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo candidate2 = createPackageInfo(PACKAGE_NAME_3, new String[] {});

        mockCompatibleHealthConnectApps(ImmutableList.of(candidate1, candidate2));

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_STEPS, 0);

        mockSharedUidGroup(PACKAGE_NAME_2, PACKAGE_NAME_3);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void fetchMatchingApps_sharedUid_callerPartnersFilteredOut() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));

        PackageInfo candidate = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});
        PackageInfo callerPartner = createPackageInfo(PACKAGE_NAME_3, new String[] {WRITE_STEPS});

        mockCompatibleHealthConnectApps(ImmutableList.of(candidate, callerPartner));

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        mockAppSystemStatus(PACKAGE_NAME_3, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_3, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_3, WRITE_STEPS, 0);

        mockSharedUidGroup(PACKAGE_NAME, PACKAGE_NAME_3);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).containsExactly(PACKAGE_NAME_2, ImmutableSet.of(WRITE_STEPS));
    }

    @Test
    public void fetchMatchingApps_readingPackageFilteredOut() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME, new String[] {WRITE_STEPS});
        mockCompatibleHealthConnectApps(ImmutableList.of(matchingApp));
        mockAppSystemStatus(PACKAGE_NAME, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    public void fetchMatchingApps_nonCompliantAppFilteredOut() {
        mockCallerApp(PACKAGE_NAME, ImmutableList.of(READ_STEPS));
        PackageInfo matchingApp = createPackageInfo(PACKAGE_NAME_2, new String[] {WRITE_STEPS});

        // Mock compatible apps to include it
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any()))
                .thenReturn(List.of(matchingApp));

        // Mock valid health apps to NOT include it (simulating non-compliance)
        when(mHealthConnectPermissionHelper.getHealthAppsWithoutPermissionCheck(any()))
                .thenReturn(Collections.emptyList());

        mockAppSystemStatus(PACKAGE_NAME_2, /* isSystemApp= */ false);
        mockPermissionCheckResult(PACKAGE_NAME_2, WRITE_STEPS, PERMISSION_DENIED);
        mockHealthPermissionFlags(PACKAGE_NAME_2, WRITE_STEPS, 0);

        Map<String, Set<String>> result =
                mMatchmakingManager.fetchMatchingApps(Collections.emptySet(), PACKAGE_NAME);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void getUnpausedPermissions_flagEnabled_paused_filtersReadPermissions() {
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        eq(PACKAGE_NAME), eq(PACKAGE_NAME_2), eq(ACTIVITY)))
                .thenReturn(true);

        Set<String> result =
                mMatchmakingManager.getUnpausedPermissions(
                        Set.of(READ_STEPS), PACKAGE_NAME, PACKAGE_NAME_2);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void getUnpausedPermissions_flagEnabled_notPaused_returnsReadPermissions() {
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        eq(PACKAGE_NAME), eq(PACKAGE_NAME_2), eq(ACTIVITY)))
                .thenReturn(false);

        Set<String> result =
                mMatchmakingManager.getUnpausedPermissions(
                        Set.of(READ_STEPS), PACKAGE_NAME, PACKAGE_NAME_2);

        assertThat(result).containsExactly(READ_STEPS);
    }

    @Test
    @DisableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void getUnpausedPermissions_flagDisabled_returnsEmptyForReadPermissions() {
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        eq(PACKAGE_NAME), eq(PACKAGE_NAME_2), eq(ACTIVITY)))
                .thenReturn(false);

        Set<String> result =
                mMatchmakingManager.getUnpausedPermissions(
                        Set.of(READ_STEPS), PACKAGE_NAME, PACKAGE_NAME_2);

        assertThat(result).isEmpty();
    }

    @Test
    @DisableFlags(com.android.healthfitness.beta.Flags.FLAG_MATCHMAKING_READS)
    public void getUnpausedPermissions_flagDisabled_mixedPermissions_filtersReadPermissions() {
        when(mMatchmakingDenialStateManager.isMatchmakingPaused(
                        eq(PACKAGE_NAME), eq(PACKAGE_NAME_2), eq(ACTIVITY)))
                .thenReturn(false);

        Set<String> result =
                mMatchmakingManager.getUnpausedPermissions(
                        Set.of(WRITE_EXERCISE, READ_STEPS), PACKAGE_NAME, PACKAGE_NAME_2);

        assertThat(result).containsExactly(WRITE_EXERCISE);
    }

    private void mockCallerApp(String packageName, List<String> permissions) {
        when(mHealthConnectPermissionHelper.getGrantedHealthPermissions(eq(packageName), any()))
                .thenReturn(permissions);
    }

    private void mockDdpAdvertisements(
            String packageName, List<DeviceDataTypeAdvertisement> advertisements) {
        DeviceDataProviderInfo providerInfo =
                new DeviceDataProviderInfo(
                        packageName, DEVICE_ID, "", "", ImmutableSet.copyOf(advertisements));
        when(mDeviceDataProviderManager.getDeviceDataProviderInfos(packageName))
                .thenReturn(ImmutableList.of(providerInfo));
    }

    private void mockDdpAdvertisementsForRecordTypes(
            String packageName, List<Class<? extends Record>> recordTypes) {
        List<DeviceDataTypeAdvertisement> ads =
                recordTypes.stream()
                        .map(
                                recordType -> {
                                    if (recordType.equals(SymptomRecord.class)) {
                                        throw new UnsupportedOperationException(
                                                "Use mockDdpAdvertisements with"
                                                        + " DeviceDataTypeAdvertisement for"
                                                        + " SymptomRecord");
                                    }
                                    return createAdvertisement(recordType, true);
                                })
                        .toList();
        mockDdpAdvertisements(packageName, ads);
    }

    private void mockDdpSymptomAdvertisements(String packageName, List<Integer> symptomTypes) {
        List<DeviceDataTypeAdvertisement> ads =
                symptomTypes.stream().map(st -> createSymptomAdvertisement(st, true)).toList();
        mockDdpAdvertisements(packageName, ads);
    }

    private DeviceDataTypeAdvertisement createAdvertisement(
            Class<? extends Record> recordType, boolean enabled) {
        return new DeviceDataTypeAdvertisement.Builder(recordType).setUserEnabled(enabled).build();
    }

    private DeviceDataTypeAdvertisement createSymptomAdvertisement(
            int symptomType, boolean enabled) {
        return new DeviceDataTypeAdvertisement.Builder(SymptomRecord.class)
                .setSymptomType(symptomType)
                .setUserEnabled(enabled)
                .build();
    }

    private void mockCompatibleHealthConnectApps(List<PackageInfo> apps) {
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any()))
                .thenReturn(apps);
        apps.forEach(
                app ->
                        when(mPackageInfoUtils.getPackageInfoWithPermissionsAsUser(
                                        eq(app.packageName), any(), any()))
                                .thenReturn(app));

        List<HealthApp> healthApps =
                apps.stream()
                        .map(
                                pkg ->
                                        new HealthApp(
                                                pkg.packageName,
                                                false,
                                                false,
                                                new HealthApp.HealthPermissionStatus(0, 0, 0, 0)))
                        .toList();
        when(mHealthConnectPermissionHelper.getHealthAppsWithoutPermissionCheck(any()))
                .thenReturn(healthApps);

        apps.forEach(
                app ->
                        when(mHealthConnectPermissionHelper.isRequestingFitnessPermission(app))
                                .thenReturn(true));
    }

    private void mockCompatibleDevices(List<DeviceDataSourceInfo> devices) {
        when(mDeviceDataProviderManager.getDeviceDataSourceInfos()).thenReturn(devices);
    }

    private void mockPackageVisibility(
            String callingPackage, String requestedPackage, boolean hasVisibility) {
        when(mPackageInfoUtils.hasPackageVisibility(
                        eq(callingPackage), eq(requestedPackage), any(), any()))
                .thenReturn(hasVisibility);
    }

    private void mockAppSystemStatus(String packageName, boolean isSystemApp) {
        when(mHealthConnectPermissionHelper.hasNonUserSensitiveHealthPermission(
                        eq(packageName), any(), any()))
                .thenReturn(isSystemApp);
    }

    private void mockPermissionCheckResult(String packageName, String permission, int result) {
        when(mPackageInfoUtils.checkPermission(any(), any(), eq(permission), eq(packageName)))
                .thenReturn(result);
    }

    private void mockHealthPermissionFlags(String packageName, String permission, int flags) {
        when(mHealthConnectPermissionHelper.getHealthPermissionFlags(
                        eq(packageName), any(), eq(permission)))
                .thenReturn(flags);
    }

    private PackageInfo createPackageInfo(String packageName, String[] requestedPermissions) {
        PackageInfo pkgInfo = new PackageInfo();
        pkgInfo.packageName = packageName;
        pkgInfo.firstInstallTime = 0;
        pkgInfo.requestedPermissions = requestedPermissions;
        return pkgInfo;
    }

    private void mockSharedUidGroup(String... packageNames) {
        try {
            int uid = Math.abs(packageNames[0].hashCode());
            for (String pkg : packageNames) {
                when(mMockPackageManager.getPackageUid(
                                eq(pkg), any(PackageManager.PackageInfoFlags.class)))
                        .thenReturn(uid);
            }
            when(mMockPackageManager.getPackagesForUid(uid)).thenReturn(packageNames);
        } catch (PackageManager.NameNotFoundException e) {
            throw new RuntimeException(e);
        }
    }
}
