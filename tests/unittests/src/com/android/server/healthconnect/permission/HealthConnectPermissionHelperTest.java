/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.server.healthconnect.permission;

import static android.health.connect.HealthPermissions.MANAGE_HEALTH_PERMISSIONS;

import static com.android.healthfitness.beta.Flags.FLAG_SHARED_UID_SUPPORT;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.Manifest.permission;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionGroupInfo;
import android.content.pm.PermissionInfo;
import android.content.pm.ResolveInfo;
import android.health.connect.HealthApp;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthDataCategory;
import android.health.connect.HealthPermissions;
import android.health.connect.common.DeviceUtils;
import android.health.connect.datatypes.AppInfo;
import android.health.connect.internal.datatypes.AppInfoInternal;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.healthconnect.testing.shared.AssumptionCheckerRule;
import android.healthconnect.testing.shared.DeviceSupportUtils;
import android.healthconnect.testing.unittest.mocks.HealthPermissionsMocker;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.ArrayMap;

import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.phr.storage.MedicalDataSourceHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
public class HealthConnectPermissionHelperTest {
    private static final String TEST_PACKAGE_NAME = "com.android.healthconnect.testapp";
    private static final String HC_PACKAGE_NAME = "com.android.healthconnect";
    private static final UserHandle CURRENT_USER = Process.myUserHandle();

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public AssumptionCheckerRule mSupportedHardwareRule =
            new AssumptionCheckerRule(
                    DeviceSupportUtils::isHealthConnectFullySupported,
                    "Tests should run on supported hardware only.");

    private HealthConnectPermissionHelper mPermissionHelper;
    private final HealthConnectMappings mHealthConnectMappings = new HealthConnectMappings();

    @Mock private Context mContext;
    @Mock private PackageManager mPackageManager;
    @Mock private HealthPermissionIntentAppsTracker mTracker;
    @Mock private FirstGrantTimeManager mFirstGrantTimeManager;
    @Mock private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    @Mock private AppInfoHelper mAppInfoHelper;
    @Mock private PackageInfoUtils mPackageInfoUtils;
    @Mock private DeviceUtils mDeviceUtils;
    @Mock private MedicalDataSourceHelper mMedicalDataSourceHelper;

    private final Map<Integer, String> mUidToPackageMap = new ConcurrentHashMap<>();

    @Before
    public void setUp() throws PackageManager.NameNotFoundException {
        mUidToPackageMap.clear();
        mUidToPackageMap.put(10001, TEST_PACKAGE_NAME);
        when(mMedicalDataSourceHelper.getAllContributorAppInfoIds())
                .thenReturn(Collections.emptySet());
        when(mContext.createContextAsUser(any(), anyInt())).thenReturn(mContext);
        when(mContext.getApplicationContext()).thenReturn(mContext);
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        PermissionGroupInfo info = new PermissionGroupInfo();
        info.packageName = HC_PACKAGE_NAME;
        when(mPackageManager.getPermissionGroupInfo(
                        eq(android.health.connect.HealthPermissions.HEALTH_PERMISSION_GROUP),
                        eq(0)))
                .thenReturn(info);
        when(mPackageInfoUtils.getPackageUid(anyString(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            String pkg = invocation.getArgument(0);
                            if (TEST_PACKAGE_NAME.equals(pkg)) return 10001;
                            int uid = (pkg.hashCode() & Integer.MAX_VALUE);
                            if (uid == 0) uid = 10002;
                            mUidToPackageMap.put(uid, pkg);
                            return uid;
                        });
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), anyInt()))
                .thenAnswer(
                        invocation -> {
                            int uid = invocation.getArgument(2);
                            String pkg = mUidToPackageMap.get(uid);
                            return pkg != null
                                    ? new String[] {pkg}
                                    : new String[] {TEST_PACKAGE_NAME};
                        });
        when(mPackageManager.getPackageUid(anyString(), any(PackageManager.PackageInfoFlags.class)))
                .thenAnswer(
                        invocation -> {
                            String pkg = invocation.getArgument(0);
                            if (TEST_PACKAGE_NAME.equals(pkg)) return 10001;
                            int uid = (pkg.hashCode() & Integer.MAX_VALUE);
                            if (uid == 0) uid = 10002;
                            mUidToPackageMap.put(uid, pkg);
                            return uid;
                        });
        when(mPackageManager.getPackagesForUid(anyInt()))
                .thenAnswer(
                        invocation -> {
                            int uid = invocation.getArgument(0);
                            String pkg = mUidToPackageMap.get(uid);
                            return pkg != null
                                    ? new String[] {pkg}
                                    : new String[] {TEST_PACKAGE_NAME};
                        });
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());
        when(mAppInfoHelper.getPackagesWithRecordTypesOrInIds(any()))
                .thenAnswer(
                        invocation -> {
                            Set<Long> appInfoIds = invocation.getArgument(0);
                            return mAppInfoHelper.getAppInfoMap().values().stream()
                                    .filter(
                                            appInfo ->
                                                    (appInfo.getRecordTypesUsed() != null
                                                                    && !appInfo.getRecordTypesUsed()
                                                                            .isEmpty())
                                                            || (appInfoIds != null
                                                                    && appInfoIds.contains(
                                                                            appInfo.getId())))
                                    .map(AppInfoInternal::getPackageName)
                                    .collect(Collectors.toSet());
                        });

        HealthPermissionComplianceEvaluator complianceEvaluator =
                new HealthPermissionComplianceEvaluator(mContext, mPackageInfoUtils, mTracker);
        mPermissionHelper =
                new HealthConnectPermissionHelper(
                        mContext,
                        mPackageManager,
                        mTracker,
                        mFirstGrantTimeManager,
                        mHealthDataCategoryPriorityHelper,
                        mAppInfoHelper,
                        mHealthConnectMappings,
                        mPackageInfoUtils,
                        mDeviceUtils,
                        mMedicalDataSourceHelper,
                        complianceEvaluator);

        setUpHealthPermissions();
    }

    @After
    public void tearDown() {
        HealthConnectManager.resetHealthPermissionsCache();
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void shouldEnforcePermissionUsageIntent_preBaklava_shouldEnforce() {
        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_watchDevice_shouldNotEnforce()
            throws PackageManager.NameNotFoundException {
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);

        assertFalse(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_noPackageFound_shouldEnforce()
            throws PackageManager.NameNotFoundException {
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenThrow(new PackageManager.NameNotFoundException("Cannot find the app name"));

        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_noHealthPermissions_shouldNotEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions = new String[] {permission.ACTIVITY_RECOGNITION};
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertFalse(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_requestNotFromSplitPermission_shouldEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions = new String[] {HealthPermissions.READ_HEART_RATE};
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_exceptionDuringGetPermissionFlags_shouldEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions = new String[] {HealthPermissions.READ_HEART_RATE};
        // There is a second package lookup during the permission flag query.
        // Simulate the package being uninstalled before this second lookup.
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo)
                .thenThrow(new PackageManager.NameNotFoundException("Cannot find the app name"));
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_hrFromSplitPermission_shouldNotEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        /* targetSdkVersion= */ 34,
                        /* requestedPermissions= */ new String[] {
                            HealthPermissions.READ_HEART_RATE
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertFalse(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void
            shouldEnforcePermissionUsageIntent_hrFromSplitPermission_targetSdk22_shouldNotEnforce()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        /* targetSdkVersion= */ 22,
                        /* requestedPermissions= */ new String[] {
                            HealthPermissions.READ_HEART_RATE
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVIEW_REQUIRED);

        assertFalse(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void
            shouldEnforcePermissionUsageIntent_onePermissionNotFromSplitPermission_shouldEnforce()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_HEART_RATE,
                    HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                };
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void shouldEnforcePermissionUsageIntent_multipleSplitPermissions_shouldNotEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        /* targetSdkVersion= */ 34,
                        /* requestedPermissions= */ new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertFalse(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_noIntentSupport_doesNotGrantPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                TEST_PACKAGE_NAME,
                                HealthPermissions.READ_SKIN_TEMPERATURE,
                                CURRENT_USER));

        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_noIntentSupport_doesNotGrantPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_SKIN_TEMPERATURE),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_noIntentSupport_wear_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(Build.VERSION_CODES.VANILLA_ICE_CREAM, new String[] {});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_noIntentSupport_wear_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(Build.VERSION_CODES.VANILLA_ICE_CREAM, new String[] {});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_supportsRationaleIntent_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_supportsRationaleIntent_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_supportsRationaleIntent_grantsMultiplePermissions()
            throws PackageManager.NameNotFoundException {
        String[] permissions =
                new String[] {
                    HealthPermissions.READ_HEART_RATE,
                    HealthPermissions.READ_OXYGEN_SATURATION,
                    HealthPermissions.READ_STEPS
                };
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo = getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, permissions);
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME, Arrays.asList(permissions), CURRENT_USER);

        assertThat(result).containsExactlyElementsIn(Arrays.asList(permissions));

        Arrays.asList(permissions)
                .forEach(
                        permission -> {
                            verify(mPackageManager)
                                    .grantRuntimePermission(
                                            eq(TEST_PACKAGE_NAME),
                                            eq(permission),
                                            eq(CURRENT_USER));
                            verify(mPackageManager)
                                    .updatePermissionFlags(
                                            eq(permission),
                                            eq(TEST_PACKAGE_NAME),
                                            anyInt(),
                                            eq(PackageManager.FLAG_PERMISSION_USER_SET),
                                            eq(CURRENT_USER));
                        });
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_noIntentSupport_nonSplittablePermission_doesNotGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        // Skin Temperature is not a permission that can be granted via the
        // split permission platform upgrade.
        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                TEST_PACKAGE_NAME,
                                HealthPermissions.READ_SKIN_TEMPERATURE,
                                CURRENT_USER));

        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_noIntentSupport_nonSplittablePermission_doesNotGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        // Skin Temperature is not a permission that can be granted via the
        // split permission platform upgrade.
        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_SKIN_TEMPERATURE),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_noIntentSupport_nonSplittablePermission_doesNotAnyPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_SKIN_TEMPERATURE
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        // Skin Temperature is not a permission that can be granted via the
        // split permission platform upgrade.
        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(
                                HealthPermissions.READ_SKIN_TEMPERATURE,
                                HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        verify(mPackageManager, never())
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_SKIN_TEMPERATURE),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_SKIN_TEMPERATURE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));

        verify(mPackageManager, never())
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_noIntentSupport_partialFlags_doesNotGrantAllPermissions()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_SKIN_TEMPERATURE
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(
                                HealthPermissions.READ_SKIN_TEMPERATURE,
                                HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);

        verify(mPackageManager, never())
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_SKIN_TEMPERATURE),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_SKIN_TEMPERATURE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_noIntentSupport_splittablePermission_baklava_noGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                TEST_PACKAGE_NAME,
                                HealthPermissions.READ_HEART_RATE,
                                CURRENT_USER));

        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_noIntentSupport_splittablePermission_baklava_noGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        verify(mPackageManager, never()).getPermissionFlags(any(), any(), any());

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_noIntentSupport_readHrExplicitlyRequested_doesNotGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                TEST_PACKAGE_NAME,
                                HealthPermissions.READ_HEART_RATE,
                                CURRENT_USER));

        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_noIntentSupport_readHrRequested_doesNotGrantPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_noIntentSupport_readBackgroundRequested_doesNotGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                TEST_PACKAGE_NAME,
                                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                                CURRENT_USER));

        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_noIntentSupport_readBackgroundRequested_doesNotGrantPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).isEmpty();
        assertNoPermissionGranted();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_noIntentSupport_readHrSplitPermission_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_noIntentSupport_readHrSplitPermission_grantsPermission()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_noIntentSupport_readBackgroundSplitPermission_grantsPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_noIntentSupport_readBackgroundSplitPermission_grantsPermission()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_readHeartRate_supportsIntent_outdatedTarget_alsoGrantBodySensors()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(permission.BODY_SENSORS), eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_readHeartRate_supportsIntent_outdatedTarget_grantBodySensors()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(permission.BODY_SENSORS), eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_readHeartRate_noIntentSupport_outdatedTarget_grantBodySensors()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(permission.BODY_SENSORS), eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_readHeartRate_noIntentSupport_outdatedTarget_grantBodySensors()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(permission.BODY_SENSORS), eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHeartRate_postSplitTargetSdk_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHeartRate_postSplitTargetSdk_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHeartRate_bodySensorNotRequested_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHeartRate_bodySensorNotRequested_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHeartRate_olderBuildVersion_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEART_RATE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHeartRate_olderBuildVersion_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHealthDataInBackground_outdatedTarget_grantBodySensors()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHealthDataInBackground_outdatedTarget_grantBodySensors()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHealthDataInBackground_noIntentSupport_grantBodySensors()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHealthDataInBackground_noIntentSupport_grantBodySensors()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(false);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermission_readHealthDataInBackground_postSplitTargetSdk_noBodySensorsSync()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_readHealthDataInBackground_postSplitTargetSdk_noBodySensorsSync()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantPermission_readHealthDataInBackground_bodySensorsBackgroundNotRequested_noSync()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantPermissions_readHealthDataInBackground_bodySensorsBackgroundNotRequested_noSync()
                    throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermission_readHealthDataInBackground_olderPlatform_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.grantHealthPermission(
                TEST_PACKAGE_NAME, HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void grantHealthPermissions_readHealthDataInBackground_olderPlatform_noBodySensorsSync()
            throws PackageManager.NameNotFoundException {
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.grantHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .grantRuntimePermission(any(), eq(permission.BODY_SENSORS_BACKGROUND), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermission_readHeartRate_outdatedTargetSdk_bodySensorsRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEART_RATE,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermissions_readHeartRate_outdatedTargetSdk_bodySensorsRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermission_readHeartRate_postSplitTargetSdk_bodySensorsNotRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA, new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEART_RATE,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermissions_readHeartRate_postSplitTargetSdk_bodySensorsNotRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA, new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermission_readHeartRate_bodySensorsNotRequested_bodySensorsNotRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEART_RATE,
                /* reason= */ null,
                CURRENT_USER);

        int expectedFlag =
                PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED
                        | PackageManager.FLAG_PERMISSION_USER_SET;
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(expectedFlag),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revokeHealthPermissions_readHeartRate_bodySensorsNotRequested_bodySensorsNotRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        int expectedFlag =
                PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED
                        | PackageManager.FLAG_PERMISSION_USER_SET;
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(expectedFlag),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermission_readHeartRate_olderPlatformVersion_bodySensorsNotRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEART_RATE,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermissions_readHeartRate_olderPlatformVersion_bodySensorsNotRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEART_RATE),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEART_RATE);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermission_readHealthDataInBackground_outdatedTarget_revoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeHealthPermissions_readHealthDataInBackground_outdatedTarget_revoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revoke_readHealthDataInBackground_postSplitTargetSdk_bodySensorsBackgroundNotRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revokeReadHealthDataInBackground_postSplitTargetSdk_bodySensorsBackgroundNotRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revoke_readHealthDataInBackground_bodySensorsBackgroundNotRequested_notRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void revokeReadHealthDataInBackground_bodySensorsBackgroundNotRequested_notRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revoke_readHealthDataInBackground_olderPlatformVersion_bodySensorsBackgroundNotRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermission(
                TEST_PACKAGE_NAME,
                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                /* reason= */ null,
                CURRENT_USER);

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revokeReadHealthDataInBackground_olderPlatformVersion_bodySensorsBackgroundNotRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {permission.BODY_SENSORS_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        List<String> result =
                mPermissionHelper.revokeHealthPermissions(
                        TEST_PACKAGE_NAME,
                        List.of(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        /* reason= */ null,
                        CURRENT_USER);

        assertThat(result).containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantHealthPermissions_multipleWritePermissionsSameCategory_batchesPriorityListUpdates()
                    throws PackageManager.NameNotFoundException {
        List<String> permissions =
                List.of(HealthPermissions.WRITE_STEPS, HealthPermissions.WRITE_DISTANCE);
        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER)))
                .thenReturn(true);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, permissions.toArray(new String[0]));
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.grantHealthPermissions(TEST_PACKAGE_NAME, permissions, CURRENT_USER);

        verify(mHealthDataCategoryPriorityHelper, times(1))
                .appendToPriorityList(
                        eq(TEST_PACKAGE_NAME), eq(HealthDataCategory.ACTIVITY), eq(CURRENT_USER));
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revokeHealthPermissions_multipleWritePermissionsSameCategory_batchesPriorityListUpdate()
                    throws PackageManager.NameNotFoundException {
        List<String> permissions =
                List.of(HealthPermissions.WRITE_STEPS, HealthPermissions.WRITE_DISTANCE);
        PackageInfo mockPackageInfo =
                getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, permissions.toArray(new String[0]));
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        mPermissionHelper.revokeHealthPermissions(
                TEST_PACKAGE_NAME, permissions, null, CURRENT_USER);

        verify(mHealthDataCategoryPriorityHelper, times(1))
                .maybeRemoveAppFromPriorityList(
                        eq(TEST_PACKAGE_NAME), eq(HealthDataCategory.ACTIVITY), eq(CURRENT_USER));
    }

    @Test
    public void revokeAllHealthPermissions_noPermissionsGranted() throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE, HealthPermissions.READ_STEPS
                        },
                        new int[] {0, 0});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .isEmpty();
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, "Test reason", CURRENT_USER))
                .isFalse();
    }

    @Test
    public void revokeAllHealthPermissions_revokesHealthPermissions()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void
            revokeAllHealthPermissions_noPermissionsGranted_bodySensorsRequested_bodySensorsRevoked()
                    throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS},
                        new int[] {0, 0});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .isEmpty();
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, "Test reason", CURRENT_USER))
                .isTrue();
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void
            revokeAllHealthPermissions_outdatedTargetSdk_requestsBodySensors_bodySensorsRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(HealthPermissions.READ_HEART_RATE);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void revokeAllHealthPermissions_postSplitTargetSdk_noBodySensorsRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void revokeAllHealthPermissions_bodySensorNotRequested_noBodySensorsRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(HealthPermissions.READ_HEART_RATE);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void revokeAllHealthPermissions_olderPlatform_noBodySensorsRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE, permission.BODY_SENSORS,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(HealthPermissions.READ_HEART_RATE);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void
            revokeAllHealthPermissions_outdatedTargetSdk_requestsBodySensorsBackground_bodySensorsBackgroundRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void revokeAllHealthPermissions_postSplitTargetSdk_noBodySensorsBackgroundRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void
            revokeAllHealthPermissions_bodySensorBackgroundNotRequested_noBodySensorsBackgroundRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(HealthPermissions.READ_HEART_RATE);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void revokeAllHealthPermissions_olderPlatform_noBodySensorsBackgroundRevoked()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            permission.BODY_SENSORS_BACKGROUND,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager, never())
                .revokeRuntimePermission(any(), eq(permission.BODY_SENSORS), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS), any(), anyInt(), anyInt(), any());
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        any(), eq(permission.BODY_SENSORS_BACKGROUND), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND), any(), anyInt(), anyInt(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void
            revokeAllHealthPermissions_outdatedTargetSdk_requestsBodySensorsAndBackground_allBodySensorsPermissionsRevoked()
                    throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                            permission.BODY_SENSORS,
                            permission.BODY_SENSORS_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME),
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(CURRENT_USER),
                        any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(permission.BODY_SENSORS_BACKGROUND),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    public void isRequestingFitnessPermission_whenOneFitnessRequested_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_HEART_RATE,
                    HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                    HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    HealthPermissions.WRITE_STEPS,
                    HealthPermissions.WRITE_MEDICAL_DATA
                };
        when(mPackageManager.getPackageInfo(eq(HC_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertTrue(mPermissionHelper.isRequestingFitnessPermission(mockPackageInfo));
    }

    @Test
    public void isRequestingFitnessPermission_whenNoPermissionsRequested_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions = new String[] {};
        when(mPackageManager.getPackageInfo(eq(HC_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertFalse(mPermissionHelper.isRequestingFitnessPermission(mockPackageInfo));
    }

    @Test
    public void isRequestingFitnessPermission_whenOnlyMedicalAndAdditionalRequested_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_MEDICAL_DATA_PREGNANCY,
                    HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                    HealthPermissions.READ_HEALTH_DATA_HISTORY,
                    HealthPermissions.WRITE_MEDICAL_DATA
                };
        when(mPackageManager.getPackageInfo(eq(HC_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertFalse(mPermissionHelper.isRequestingFitnessPermission(mockPackageInfo));
    }

    @Test
    public void hasGrantedFitnessPermission_whenOneFitnessGranted_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        assertTrue(mPermissionHelper.hasGrantedFitnessPermission(mockPackageInfo));
    }

    @Test
    public void hasGrantedFitnessPermission_whenNoPermissionsGranted_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        },
                        new int[] {0, 0, 0});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        assertFalse(mPermissionHelper.hasGrantedFitnessPermission(mockPackageInfo));
    }

    @Test
    public void hasGrantedFitnessPermission_whenOnlyMedicalAndAdditionalGranted_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        },
                        new int[] {
                            0,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        assertFalse(mPermissionHelper.hasGrantedFitnessPermission(mockPackageInfo));
    }

    @Test
    public void hasDeniedFitnessPermission_whenNoFitnessRequested_returnsFalse() {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        });
        assertFalse(mPermissionHelper.hasDeniedFitnessPermission(mockPackageInfo, CURRENT_USER));
    }

    @Test
    public void hasDeniedFitnessPermission_whenNoFitnessDenied_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.WRITE_BLOOD_PRESSURE,
                        });
        mockPackageInfo.packageName = TEST_PACKAGE_NAME;
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.checkPermission(
                        eq(HealthPermissions.READ_MEDICAL_DATA_VACCINES), any()))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.READ_STEPS), any()))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.WRITE_BLOOD_PRESSURE), any()))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        assertFalse(mPermissionHelper.hasDeniedFitnessPermission(mockPackageInfo, CURRENT_USER));
    }

    @Test
    public void hasDeniedFitnessPermission_whenOneFitnessDeniedUserSet_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.WRITE_BLOOD_PRESSURE,
                        });
        mockPackageInfo.packageName = TEST_PACKAGE_NAME;
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.checkPermission(
                        eq(HealthPermissions.READ_MEDICAL_DATA_VACCINES), any()))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.READ_STEPS), any()))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.WRITE_BLOOD_PRESSURE), any()))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(mPackageManager.getPermissionFlags(eq(HealthPermissions.READ_STEPS), any(), any()))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);
        assertTrue(mPermissionHelper.hasDeniedFitnessPermission(mockPackageInfo, CURRENT_USER));
    }

    @Test
    public void hasDeniedFitnessPermission_whenOneFitnessDeniedUserFixed_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.WRITE_BLOOD_PRESSURE,
                        });
        mockPackageInfo.packageName = TEST_PACKAGE_NAME;
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);
        when(mPackageManager.checkPermission(
                        eq(HealthPermissions.READ_MEDICAL_DATA_VACCINES), any()))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.READ_STEPS), any()))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(eq(HealthPermissions.WRITE_BLOOD_PRESSURE), any()))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(mPackageManager.getPermissionFlags(eq(HealthPermissions.READ_STEPS), any(), any()))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_FIXED);
        assertTrue(mPermissionHelper.hasDeniedFitnessPermission(mockPackageInfo, CURRENT_USER));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_appNotFound_returnsFalse() throws Exception {
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenThrow(new PackageManager.NameNotFoundException());

        assertFalse(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_noDeclaredPermission_returnsFalse()
            throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        /* requestedPermissions= */ null,
                        /* requestedPermissionsFlags= */ null);
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertFalse(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_allPermissionsUserSensitive_returnsFalse()
            throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_SKIN_TEMPERATURE,
                        },
                        new int[] {
                            0, PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED);

        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_SKIN_TEMPERATURE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED);
        when(mPackageManager.checkPermission(
                        eq(HealthPermissions.READ_HEART_RATE), eq(TEST_PACKAGE_NAME)))
                .thenReturn(PackageManager.PERMISSION_DENIED);
        when(mPackageManager.checkPermission(
                        eq(HealthPermissions.READ_SKIN_TEMPERATURE), eq(TEST_PACKAGE_NAME)))
                .thenReturn(PackageManager.PERMISSION_GRANTED);

        assertFalse(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_grantedNonUserSensitivePermission_returnsTrue()
            throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        // lack of permission flags means the permissions are denied/granted non user sensitive

        assertTrue(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_deniedNonUserSensitivePermission_returnsTrue()
            throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_SKIN_TEMPERATURE,
                        },
                        new int[] {
                            0, PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });

        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_SKIN_TEMPERATURE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKED_COMPAT);

        assertTrue(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    public void hasNonUserSensitiveHealthPermission_nonHealthPermission_returnsFalse()
            throws Exception {
        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {"android.permission.CAMERA", "android.permission.INTERNET"},
                        new int[] {
                            0, PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });

        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        // lack of permission flags means the permissions are denied/granted non user sensitive

        assertFalse(
                mPermissionHelper.hasNonUserSensitiveHealthPermission(
                        TEST_PACKAGE_NAME, CURRENT_USER, mContext));
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_UDI, Flags.FLAG_DEVICE_UDI_DB})
    public void revokeAllHealthPermissions_skipsNormalPermissions()
            throws PackageManager.NameNotFoundException {
        String normalPermission = HealthPermissions.WRITE_DEVICE_UDI;
        String dangerousPermission = HealthPermissions.READ_HEART_RATE;

        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            normalPermission, dangerousPermission,
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .containsExactly(dangerousPermission);
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isTrue();

        // Verify dangerous permission was revoked
        verify(mPackageManager)
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(dangerousPermission), eq(CURRENT_USER), any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(dangerousPermission),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));

        // Verify normal permission was NOT revoked
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(normalPermission), eq(CURRENT_USER), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(normalPermission),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_UDI, Flags.FLAG_DEVICE_UDI_DB})
    public void revokeAllHealthPermissions_onlyNormalPermissions_returnsFalseAndDoesNotRevoke()
            throws PackageManager.NameNotFoundException {
        String normalPermission = HealthPermissions.WRITE_DEVICE_UDI;

        PackageInfo mockPackageInfo =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {normalPermission},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        assertThat(mPermissionHelper.getGrantedHealthPermissions(TEST_PACKAGE_NAME, CURRENT_USER))
                .isEmpty();
        assertThat(
                        mPermissionHelper.revokeAllHealthPermissions(
                                TEST_PACKAGE_NAME, /* reason= */ null, CURRENT_USER))
                .isFalse();

        // Verify normal permission was NOT revoked
        verify(mPackageManager, never())
                .revokeRuntimePermission(
                        eq(TEST_PACKAGE_NAME), eq(normalPermission), eq(CURRENT_USER), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(
                        eq(normalPermission),
                        eq(TEST_PACKAGE_NAME),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        eq(CURRENT_USER));
    }

    private void setUpHealthPermissions() throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        // For now add a few of the HealthPermissions just for the test.
        mockPackageInfo.permissions =
                new PermissionInfo[] {
                    createPermissionInfo(HealthPermissions.READ_HEALTH_DATA_HISTORY),
                    createPermissionInfo(HealthPermissions.READ_HEART_RATE),
                    createPermissionInfo(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND),
                    createPermissionInfo(HealthPermissions.READ_SKIN_TEMPERATURE),
                    createPermissionInfo(HealthPermissions.READ_OXYGEN_SATURATION),
                    createPermissionInfo(HealthPermissions.READ_MEDICAL_DATA_VACCINES),
                    createPermissionInfo(HealthPermissions.READ_STEPS),
                    createPermissionInfo(HealthPermissions.WRITE_BLOOD_PRESSURE),
                    createPermissionInfo(HealthPermissions.WRITE_STEPS),
                    createPermissionInfo(HealthPermissions.WRITE_MEDICAL_DATA),
                    createPermissionInfo(
                            HealthPermissions.WRITE_DEVICE_UDI, PermissionInfo.PROTECTION_NORMAL),
                };
        for (PermissionInfo permissionInfo : mockPackageInfo.permissions) {
            when(mPackageManager.getPermissionInfo(eq(permissionInfo.name), anyInt()))
                    .thenReturn(permissionInfo);
        }
        when(mPackageManager.getPackageInfo(eq(HC_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        when(mPackageManager.getPackageUid(eq(TEST_PACKAGE_NAME), any())).thenReturn(1234);
        when(mPackageManager.getPackagesForUid(1234)).thenReturn(new String[] {TEST_PACKAGE_NAME});

    }

    private PackageInfo getMockPackageInfo(
            int targetSdkVersion, @Nullable String[] requestedPermissions) {
        ApplicationInfo appInfo = new ApplicationInfo();
        appInfo.targetSdkVersion = targetSdkVersion;
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.packageName = TEST_PACKAGE_NAME;
        mockPackageInfo.requestedPermissions = requestedPermissions;
        mockPackageInfo.applicationInfo = appInfo;
        return mockPackageInfo;
    }

    private PackageInfo getMockPackageInfo(
            int targetSdkVersion,
            @Nullable String[] requestedPermissions,
            @Nullable int[] requestedPermissionsFlags) {
        PackageInfo mockPackageInfo = getMockPackageInfo(targetSdkVersion, requestedPermissions);
        mockPackageInfo.requestedPermissionsFlags = requestedPermissionsFlags;
        return mockPackageInfo;
    }

    private PermissionInfo createPermissionInfo(String permissionName) {
        return createPermissionInfo(permissionName, PermissionInfo.PROTECTION_DANGEROUS);
    }

    private PermissionInfo createPermissionInfo(String permissionName, int protectionLevel) {
        PermissionInfo permissionInfo = new PermissionInfo();
        permissionInfo.name = permissionName;
        permissionInfo.group = HealthPermissions.HEALTH_PERMISSION_GROUP;
        permissionInfo.protectionLevel = protectionLevel;
        return permissionInfo;
    }

    private void assertNoPermissionGranted() {
        verify(mPackageManager, never()).grantRuntimePermission(any(), any(), any());
        verify(mPackageManager, never())
                .updatePermissionFlags(any(), any(), anyInt(), anyInt(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_noPermission_throwsSecurityException() {
        doThrow(new SecurityException())
                .when(mContext)
                .enforceCallingOrSelfPermission(eq(MANAGE_HEALTH_PERMISSIONS), anyString());

        assertThrows(SecurityException.class, () -> mPermissionHelper.getHealthApps(CURRENT_USER));
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_noApps_returnsEmptyList() {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of());

        assertThat(mPermissionHelper.getHealthApps(CURRENT_USER)).isEmpty();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onNonWear_permissionWithoutIntent_filteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hr_app";
        when(mPackageManager.getPackageInfo(eq("hr_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        // Does NOT support intent
        when(mTracker.supportsPermissionUsageIntent(eq("hr_app"), any())).thenReturn(false);
        // Not from split
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, "hr_app", CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).isEmpty();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onNonWear_permissionWithIntent_notFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hr_app";
        when(mPackageManager.getPackageInfo(eq("hr_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        // Supports intent
        when(mTracker.supportsPermissionUsageIntent(eq("hr_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("hr_app");
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_permissionWithoutIntent_notFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hr_app";
        when(mPackageManager.getPackageInfo(eq("hr_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("hr_app");
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_splitPermissionHrWithoutIntent_onNonWear_notFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.VANILLA_ICE_CREAM,
                        new String[] {HealthPermissions.READ_HEART_RATE},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hr_app";
        when(mPackageManager.getPackageInfo(eq("hr_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        // Does NOT support intent
        when(mTracker.supportsPermissionUsageIntent(eq("hr_app"), any())).thenReturn(false);
        // IS from split
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, "hr_app", CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("hr_app");
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_splitPermissionHrWithoutIntent_onWear_notFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hr_app";
        when(mPackageManager.getPackageInfo(eq("hr_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        // Does NOT support intent
        when(mTracker.supportsPermissionUsageIntent(eq("hr_app"), any())).thenReturn(false);
        // IS from split
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, "hr_app", CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("hr_app");
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_filtersNormalHealthPermissions()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        // WRITE_DEVICE_UDI is normal
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.WRITE_DEVICE_UDI},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hidden_app";
        when(mPackageManager.getPackageInfo(eq("hidden_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("hidden_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            getHealthApps_withNormalAndDangerousPermissions_returnsOnlyDangerousPermissionStatus()
                    throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        // WRITE_DEVICE_UDI is normal, READ_STEPS is dangerous
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.WRITE_DEVICE_UDI, HealthPermissions.READ_STEPS
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "app_with_normal_and_dangerous";
        when(mPackageManager.getPackageInfo(eq("app_with_normal_and_dangerous"), any()))
                .thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("app_with_normal_and_dangerous"), any()))
                .thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList())
                .containsExactly("app_with_normal_and_dangerous");
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_fitnessStatus_none() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_MEDICAL_DATA_VACCINES},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    public void getHealthApps_differentUser_noPermission_throwsSecurityException() {
        UserHandle differentUser = UserHandle.of(CURRENT_USER.getIdentifier() + 1);
        when(mContext.checkCallingOrSelfPermission(
                        eq(android.Manifest.permission.INTERACT_ACROSS_USERS_FULL)))
                .thenReturn(PackageManager.PERMISSION_DENIED);

        assertThrows(SecurityException.class, () -> mPermissionHelper.getHealthApps(differentUser));
    }

    @Test
    public void getHealthApps_differentUser_hasPermission_doesNotThrow() throws Exception {
        UserHandle differentUser = UserHandle.of(CURRENT_USER.getIdentifier() + 1);
        when(mContext.checkCallingOrSelfPermission(
                        eq(android.Manifest.permission.INTERACT_ACROSS_USERS_FULL)))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(Collections.emptyList());
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(differentUser);
        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_fitnessStatus_declared() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {0});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());
        when(mPackageManager.checkPermission(anyString(), eq("app")))
                .thenReturn(PackageManager.PERMISSION_DENIED);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_fitnessStatus_granted() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_medicalStatus_none() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_medicalStatus_declared() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_MEDICAL_DATA_VACCINES},
                        new int[] {0});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());
        when(mPackageManager.checkPermission(anyString(), eq("app")))
                .thenReturn(PackageManager.PERMISSION_DENIED);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_medicalStatus_granted() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_MEDICAL_DATA_VACCINES},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_additionalStatus_none() throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_additionalStatus_declared()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_HISTORY
                        },
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED, 0});
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);
        when(mPackageManager.checkPermission(anyString(), eq("app")))
                .thenReturn(PackageManager.PERMISSION_DENIED);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_additionalStatus_granted()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_HISTORY
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_withNewAndLegacyDefinition_returnsOnlyFitnessPermissionStatus()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "legacy_app";
        when(mPackageManager.getPackageInfo(eq("legacy_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("legacy_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = "legacy_app";
        resolveInfo.activityInfo.metaData = new Bundle();
        resolveInfo.activityInfo.metaData.putInt(
                HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY, 1);
        when(mPackageManager.queryIntentActivities(
                        argThat(
                                intent ->
                                        intent.getAction()
                                                .equals(
                                                        HealthConnectPermissionHelper
                                                                .OLD_PERMISSIONS_RATIONALE)),
                        anyInt()))
                .thenReturn(List.of(resolveInfo));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_nonCompliantHybridApp_returnsLegacyPermissionStatus()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "hybrid_app";
        when(mPackageManager.getPackageInfo(eq("hybrid_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        // App does NOT support the intent (non-compliant)
        when(mTracker.supportsPermissionUsageIntent(eq("hybrid_app"), any())).thenReturn(false);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        setupLegacyIntent("hybrid_app");

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).packageName()).isEqualTo("hybrid_app");
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_compliantHybridApp_noPermissionsGranted_returnsFitnessStatusDeclared()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {
                            0, // Not granted
                        });
        app.packageName = "hybrid_app";
        when(mPackageManager.getPackageInfo(eq("hybrid_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        // App supports the intent (compliant)
        when(mTracker.supportsPermissionUsageIntent(eq("hybrid_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        setupLegacyIntent("hybrid_app");

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).packageName()).isEqualTo("hybrid_app");
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_withOnlyLegacyDefinition_returnsLegacyPermissionStatus()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, new String[] {}, new int[] {});
        app.packageName = "legacy_app";
        when(mPackageManager.getPackageInfo(eq("legacy_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of());
        when(mTracker.supportsPermissionUsageIntent(eq("legacy_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = "legacy_app";
        resolveInfo.activityInfo.metaData = new Bundle();
        resolveInfo.activityInfo.metaData.putInt(
                HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY, 1);
        when(mPackageManager.queryIntentActivities(
                        argThat(
                                intent ->
                                        intent.getAction()
                                                .equals(
                                                        HealthConnectPermissionHelper
                                                                .OLD_PERMISSIONS_RATIONALE)),
                        anyInt()))
                .thenReturn(List.of(resolveInfo));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            getHealthApps_withLegacyDefinitionAndData_returnsLegacyPermissionStatusAndContributor()
                    throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, new String[] {}, new int[] {});
        app.packageName = "legacy_app";
        when(mPackageManager.getPackageInfo(eq("legacy_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of());
        when(mTracker.supportsPermissionUsageIntent(eq("legacy_app"), any())).thenReturn(true);

        // App has contributed data
        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(0, "legacy_app", "app", Set.of(1), 1L);
        appInfoMap.put("legacy_app", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = "legacy_app";
        resolveInfo.activityInfo.metaData = new Bundle();
        resolveInfo.activityInfo.metaData.putInt(
                HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY, 1);
        when(mPackageManager.queryIntentActivities(
                        argThat(
                                intent ->
                                        intent.getAction()
                                                .equals(
                                                        HealthConnectPermissionHelper
                                                                .OLD_PERMISSIONS_RATIONALE)),
                        anyInt()))
                .thenReturn(List.of(resolveInfo));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).isHealthDataContributor()).isTrue();
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_hasNonUserSensitivePermission_setsIsSystemAppToTrue()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "system_app";
        when(mPackageManager.getPackageInfo(eq("system_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("system_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        when(mPackageManager.getPermissionFlags(
                        eq(HealthPermissions.READ_STEPS), eq("system_app"), any()))
                .thenReturn(0);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).isSystem()).isTrue();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_hasOnlyUserSensitivePermissions_setsIsSystemAppToFalse()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED});
        app.packageName = "system_app";
        when(mPackageManager.getPackageInfo(eq("system_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("system_app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        when(mPackageManager.getPermissionFlags(
                        eq(HealthPermissions.READ_STEPS), eq("system_app"), any()))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.get(0).isSystem()).isFalse();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_hasContributedData_setsContributedDataToTrue()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "contributor_app";
        when(mPackageManager.getPackageInfo(eq("contributor_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("contributor_app"), any())).thenReturn(true);

        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(0, "contributor_app", "app", Set.of(1), 1L);
        appInfoMap.put("contributor_app", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).isHealthDataContributor()).isTrue();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_hasNotContributedData_setsContributedDataToFalse()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "contributor_app";
        when(mPackageManager.getPackageInfo(eq("contributor_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("contributor_app"), any())).thenReturn(true);

        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(0, "contributor_app", "app", Set.of(), 1L);
        appInfoMap.put("contributor_app", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).isHealthDataContributor()).isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_onlyMedicalApp_notFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_MEDICAL_DATA_VACCINES},
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "medical_app";
        when(mPackageManager.getPackageInfo(eq("medical_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList())
                .containsExactly("medical_app");
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_backgroundRead_noHealthRead_additionalStatusNone()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.WRITE_STEPS,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_backgroundRead_withFitnessRead_additionalStatusGranted()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_backgroundRead_withMedicalRead_additionalStatusGranted()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());
        when(mPackageManager.getPermissionFlags(anyString(), eq("app"), any())).thenReturn(0);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_readHistory_withFitnessRead_additionalStatusGranted()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_HISTORY
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_readHistory_noRead_additionalStatusNone()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.WRITE_STEPS,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_HISTORY
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_readHistory_withOnlyMedicalRead_additionalStatusNone()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_HEALTH_DATA_HISTORY
                        },
                        new int[] {
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                            PackageInfo.REQUESTED_PERMISSION_GRANTED,
                        });
        app.packageName = "app";
        when(mPackageManager.getPackageInfo(eq("app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("app"), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList()).containsExactly("app");
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @EnableFlags({Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, FLAG_SHARED_UID_SUPPORT})
    public void getHealthApps_inactiveAppWithData_returnsAsInactiveHealthApp()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);

        // No compatible packages installed
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of());

        // Inactive app in database with contributed data
        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(0, "inactive_app", "app", Set.of(1), 1L);
        appInfoMap.put("inactive_app", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        // Compliant check mocks (since it is uninstalled, it is compliant by default)
        when(mPackageInfoUtils.getPackageUid(eq("inactive_app"), any(), any())).thenReturn(null);

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);
        assertThat(result.stream().map(HealthApp::packageName).toList())
                .containsExactly("inactive_app");
        assertThat(result.get(0).isHealthDataContributor()).isTrue();
        assertThat(result.get(0).healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(result.get(0).isSystem()).isFalse();
    }

    @Test
    public void isBodySensorSplitPermissionApp_noPermission_throwsSecurityException() {
        doThrow(new SecurityException())
                .when(mContext)
                .enforceCallingOrSelfPermission(eq(MANAGE_HEALTH_PERMISSIONS), anyString());

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void isBodySensorSplitPermissionApp_preBaklava_returnsFalse() {
        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_noHealthPermissions_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo app = getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, new String[] {});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_packageNotFound_returnsFalse() throws Exception {
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenThrow(new PackageManager.NameNotFoundException());

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_explicitHr_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_USER_SET);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_implicitHr_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isTrue();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_readHrAndBackground_returnsTrue()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        });
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEART_RATE, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isTrue();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_readBackgroundOnly_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                        TEST_PACKAGE_NAME,
                        CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_appInfoNull_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        app.applicationInfo = null;
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    public void isBodySensorSplitPermissionApp_postBaklava_notSplittablePermissions_returnsFalse()
            throws PackageManager.NameNotFoundException {
        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA, new String[] {HealthPermissions.READ_STEPS});
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any())).thenReturn(app);
        when(mPackageManager.getPermissionFlags(
                        HealthPermissions.READ_STEPS, TEST_PACKAGE_NAME, CURRENT_USER))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        assertThat(
                        mPermissionHelper.isBodySensorSplitPermissionApp(
                                TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void grantHealthPermission_sharedUid_routesToDeclarer() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageInfoUtils.getPackageUid(eq(app2), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackageUid(eq(app1), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {app1, app2});
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // Setup rationale intents for both so compliance check passes
        setupIntent(app1, true);
        setupIntent(app2, true);

        when(mTracker.supportsPermissionUsageIntent(eq(app1), any())).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(app2), any())).thenReturn(true);

        mPermissionHelper.grantHealthPermission(app2, HealthPermissions.READ_STEPS, CURRENT_USER);

        // Should grant to app1 (the declarer)
        verify(mPackageManager)
                .grantRuntimePermission(eq(app1), eq(HealthPermissions.READ_STEPS), any());
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void grantHealthPermission_sharedUid_missingIntentOnEmptyPartner_fails()
            throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageInfoUtils.getPackageUid(eq(app2), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackageUid(eq(app1), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {app1, app2});
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS and has intent
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest and MISSING intent
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        setupIntent(app1, true);
        setupIntent(app2, false); // Strict veto triggered here

        when(mTracker.supportsPermissionUsageIntent(eq(app1), any())).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(app2), any())).thenReturn(false);

        try {
            mPermissionHelper.grantHealthPermission(
                    app2, HealthPermissions.READ_STEPS, CURRENT_USER);
            fail("Should have thrown SecurityException due to missing intent on partner app");
        } catch (SecurityException expected) {
            // Success
        }
    }

    @Test
    @DisableFlags(FLAG_SHARED_UID_SUPPORT)
    public void grantHealthPermission_sharedUid_flagOff_standardBehavior() throws Exception {
        String app2 = "app2";
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info2.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        setupIntent(app2, true);
        when(mTracker.supportsPermissionUsageIntent(eq(app2), any())).thenReturn(true);

        mPermissionHelper.grantHealthPermission(app2, HealthPermissions.READ_STEPS, CURRENT_USER);

        // Should grant to app2 (the requester)
        verify(mPackageManager)
                .grantRuntimePermission(eq(app2), eq(HealthPermissions.READ_STEPS), any());
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void revokeHealthPermission_sharedUid_routesToDeclarer() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        mPermissionHelper.revokeHealthPermission(
                app2, HealthPermissions.READ_STEPS, "reason", CURRENT_USER);

        // Should revoke from app1 (the declarer)
        verify(mPackageManager)
                .revokeRuntimePermission(eq(app1), eq(HealthPermissions.READ_STEPS), any(), any());
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void enforceSupportPermissionsUsageIntent_sharedUid_missingPartnerIntent_throws()
            throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});
        when(mPackageInfoUtils.getPackageUid(eq(app1), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {app1, app2});

        // app1 requests health
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {0};
        info1.applicationInfo = new ApplicationInfo();

        // app2 does not request health but is in UID
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;
        info2.applicationInfo = new ApplicationInfo();

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // app1 HAS intent, app2 MISSES intent
        when(mTracker.supportsPermissionUsageIntent(eq(app1), any())).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(app2), any())).thenReturn(false);

        assertThrows(
                SecurityException.class,
                () ->
                        mPermissionHelper.grantHealthPermission(
                                app1, HealthPermissions.READ_STEPS, CURRENT_USER));
    }

    private void setupIntent(String pkgName, boolean hasIntent) {
        if (hasIntent) {
            when(mPackageManager.queryIntentActivities(
                            argThat(
                                    intent ->
                                            intent != null
                                                    && pkgName.equals(intent.getPackage())
                                                    && Intent.ACTION_VIEW_PERMISSION_USAGE.equals(
                                                            intent.getAction())),
                            any(PackageManager.ResolveInfoFlags.class)))
                    .thenReturn(List.of(new ResolveInfo()));
        } else {
            when(mPackageManager.queryIntentActivities(
                            argThat(
                                    intent ->
                                            intent != null
                                                    && pkgName.equals(intent.getPackage())
                                                    && Intent.ACTION_VIEW_PERMISSION_USAGE.equals(
                                                            intent.getAction())),
                            any(PackageManager.ResolveInfoFlags.class)))
                    .thenReturn(Collections.emptyList());
        }
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getHealthApps_sharedUid_partnerAppInheritsStatus() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;

        // Mock packages
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.applicationInfo = new ApplicationInfo();
        info1.applicationInfo.uid = testUid;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.applicationInfo = new ApplicationInfo();
        info2.applicationInfo.uid = testUid;
        info2.requestedPermissions = null;

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), anyBoolean()))
                .thenReturn(List.of(info1, info2));
        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});
        when(mPackageManager.getPackageUid(anyString(), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mTracker.supportsPermissionUsageIntent(anyString(), any())).thenReturn(true);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        // app1 has the grant
        when(mPackageManager.checkPermission(HealthPermissions.READ_STEPS, app1))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        // app2 does NOT have it in manifest, but checkPermission at UID level should return GRANTED
        when(mPackageManager.checkPermission(HealthPermissions.READ_STEPS, app2))
                .thenReturn(PackageManager.PERMISSION_GRANTED);

        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_STEPS), Set.of());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(2);
        HealthApp healthApp1 =
                result.stream().filter(a -> a.packageName().equals(app1)).findFirst().get();
        HealthApp healthApp2 =
                result.stream().filter(a -> a.packageName().equals(app2)).findFirst().get();

        assertThat(healthApp1.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(healthApp2.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPermissionFlags_sharedUid_routesToDeclarer() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS (declarer)
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest (non-declarer)
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // Mock permission flags for app1 (declarer)
        int expectedFlags = PackageManager.FLAG_PERMISSION_USER_SET;
        when(mPackageManager.getPermissionFlags(HealthPermissions.READ_STEPS, app1, CURRENT_USER))
                .thenReturn(expectedFlags);

        // Query flags for app2 (non-declarer)
        int resultFlags =
                mPermissionHelper.getHealthPermissionFlags(
                        app2, CURRENT_USER, HealthPermissions.READ_STEPS);

        assertThat(resultFlags).isEqualTo(expectedFlags);
        verify(mPackageManager)
                .getPermissionFlags(HealthPermissions.READ_STEPS, app1, CURRENT_USER);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getHealthPermissionsFlags_sharedUid_routesToDeclarer() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS (declarer)
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest (non-declarer)
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // Mock permission flags for app1 (declarer)
        int expectedFlags = PackageManager.FLAG_PERMISSION_USER_SET;
        when(mPackageManager.getPermissionFlags(HealthPermissions.READ_STEPS, app1, CURRENT_USER))
                .thenReturn(expectedFlags);

        // Query flags for app2 (non-declarer)
        Map<String, Integer> resultFlags =
                mPermissionHelper.getHealthPermissionsFlags(
                        app2, CURRENT_USER, List.of(HealthPermissions.READ_STEPS));

        assertThat(resultFlags).containsExactly(HealthPermissions.READ_STEPS, expectedFlags);
        verify(mPackageManager)
                .getPermissionFlags(HealthPermissions.READ_STEPS, app1, CURRENT_USER);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void setHealthPermissionsUserFixedFlagValue_sharedUid_routesToDeclarer()
            throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS (declarer)
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest (non-declarer)
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // Set flag on app2 (non-declarer)
        mPermissionHelper.setHealthPermissionsUserFixedFlagValue(
                app2, CURRENT_USER, List.of(HealthPermissions.READ_STEPS), true);

        // Verify it was updated on app1 (declarer)
        verify(mPackageManager)
                .updatePermissionFlags(
                        HealthPermissions.READ_STEPS,
                        app1,
                        PackageManager.FLAG_PERMISSION_USER_FIXED,
                        PackageManager.FLAG_PERMISSION_USER_FIXED,
                        CURRENT_USER);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getHealthPermissionFlags_sharedUid_nonDeclarerDirectCall_doesNotThrow()
            throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;

        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS (declarer)
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        // app2 has empty manifest (non-declarer)
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        // Mock package manager getPackageInfo to simulate targetPackageName fallback to app2:
        // 1st call (during getPackageDeclaringPermission in getTargetPackageName) throws
        // NameNotFoundException for app1
        // 2nd call (during getDeclaredHealthPermissionsForUid in enforceValidHealthPermissions)
        // returns info1 successfully
        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenThrow(new PackageManager.NameNotFoundException())
                .thenReturn(info1);

        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // Mock permission flags for app2 (as target package)
        int expectedFlags = PackageManager.FLAG_PERMISSION_USER_SET;
        when(mPackageManager.getPermissionFlags(HealthPermissions.READ_STEPS, app2, CURRENT_USER))
                .thenReturn(expectedFlags);

        // Query flags for app2. This will fallback to app2 as target package, calling
        // enforceValidHealthPermissions("app2") directly.
        // With the fix, this should NOT throw IllegalArgumentException because
        // enforceValidHealthPermissions is Shared UID aware.
        int resultFlags =
                mPermissionHelper.getHealthPermissionFlags(
                        app2, CURRENT_USER, HealthPermissions.READ_STEPS);

        assertThat(resultFlags).isEqualTo(expectedFlags);
        verify(mPackageManager)
                .getPermissionFlags(HealthPermissions.READ_STEPS, app2, CURRENT_USER);
    }

    @Test
    public void getHealthApps_isContributorAndNoPermissions_returnsHealthApp()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);

        PackageInfo app =
                getMockPackageInfo(Build.VERSION_CODES.BAKLAVA, new String[] {}, new int[] {});
        app.packageName = "contributor_app_no_perms";
        when(mPackageManager.getPackageInfo(eq("contributor_app_no_perms"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of());

        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo =
                new AppInfoInternal(123L, "contributor_app_no_perms", "app", Set.of(), 1L);
        appInfoMap.put("contributor_app_no_perms", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        AppInfo publicAppInfo =
                new AppInfo.Builder("contributor_app_no_perms").setName("app").build();
        when(mAppInfoHelper.getApplicationInfosWithRecordTypesOrInIdsList(any()))
                .thenReturn(List.of(publicAppInfo));
        when(mMedicalDataSourceHelper.getAllContributorAppInfoIds()).thenReturn(Set.of(123L));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo("contributor_app_no_perms");
        assertThat(healthApp.isHealthDataContributor()).isTrue();
        assertThat(healthApp.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    public void getHealthApps_isCompatibleAndContributor_isNotAddedTwice()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);

        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS},
                        new int[] {
                            PackageManager.PERMISSION_GRANTED, PackageManager.PERMISSION_GRANTED
                        });
        app.packageName = "compatible_and_contributor_app";
        when(mPackageManager.getPackageInfo(eq("compatible_and_contributor_app"), any()))
                .thenReturn(app);

        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of(app));
        when(mTracker.supportsPermissionUsageIntent(eq("compatible_and_contributor_app"), any()))
                .thenReturn(true);

        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo =
                new AppInfoInternal(123L, "compatible_and_contributor_app", "app", Set.of(1), 1L);
        appInfoMap.put("compatible_and_contributor_app", appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        AppInfo publicAppInfo =
                new AppInfo.Builder("compatible_and_contributor_app").setName("app").build();
        when(mAppInfoHelper.getApplicationInfosWithRecordTypesOrInIdsList(any()))
                .thenReturn(List.of(publicAppInfo));
        when(mMedicalDataSourceHelper.getAllContributorAppInfoIds()).thenReturn(Set.of(123L));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo("compatible_and_contributor_app");
        assertThat(healthApp.isHealthDataContributor()).isTrue();
    }

    @Test
    public void getHealthApps_uninstalledContributorAndNoPermissions_returnsHealthApp()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);

        String uninstalledApp = "uninstalled_contributor_app";
        // Simulate package not found on package manager (uninstalled)
        when(mPackageManager.getPackageInfo(
                        eq(uninstalledApp), any(PackageManager.PackageInfoFlags.class)))
                .thenThrow(new PackageManager.NameNotFoundException());
        when(mPackageManager.getPackageInfo(eq(uninstalledApp), anyInt()))
                .thenThrow(new PackageManager.NameNotFoundException());

        // Simulate getPackageUid returns null
        when(mPackageInfoUtils.getPackageUid(eq(uninstalledApp), any(), any())).thenReturn(null);

        // Compatible packages list does not include it
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of());

        // It has data
        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(123L, uninstalledApp, "app", Set.of(), 1L);
        appInfoMap.put(uninstalledApp, appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        AppInfo publicAppInfo = new AppInfo.Builder(uninstalledApp).setName("app").build();
        when(mAppInfoHelper.getApplicationInfosWithRecordTypesOrInIdsList(any()))
                .thenReturn(List.of(publicAppInfo));
        when(mMedicalDataSourceHelper.getAllContributorAppInfoIds()).thenReturn(Set.of(123L));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo(uninstalledApp);
        assertThat(healthApp.isHealthDataContributor()).isTrue();
        assertThat(healthApp.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    public void getHealthApps_deviceContributor_isFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(false);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(false);

        String deviceName = "com.android.healthconnect.phone.d926dbcda6b98307b9f0dad66e739530d";

        // Compatible packages list does not include it
        when(mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(any(), any(), eq(true)))
                .thenReturn(List.of());

        // It has data
        ArrayMap<String, AppInfoInternal> appInfoMap = new ArrayMap<>();
        AppInfoInternal appInfo = new AppInfoInternal(124L, deviceName, "device", Set.of(), 1L);
        appInfoMap.put(deviceName, appInfo);
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(appInfoMap);

        AppInfo publicAppInfo = new AppInfo.Builder(deviceName).setName("device").build();
        when(mAppInfoHelper.getApplicationInfosWithRecordTypesOrInIdsList(any()))
                .thenReturn(List.of(publicAppInfo));
        when(mMedicalDataSourceHelper.getAllContributorAppInfoIds()).thenReturn(Set.of(124L));

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).isEmpty();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_nonSystemFitnessPermissionsFilteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE, HealthPermissions.READ_STEPS
                        },
                        new int[] {
                            0, // Declared but not granted
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "hybrid_app";
        when(mPackageManager.getPackageInfo(eq("hybrid_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo("hybrid_app");
        assertThat(healthApp.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
        assertThat(healthApp.healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_appWithMedicalPermissions_medicalStatusNone()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_HEART_RATE
                        },
                        new int[] {
                            0, // Declared but not granted
                            0 // Declared but not granted
                        });
        app.packageName = "medical_app";
        when(mPackageManager.getPackageInfo(eq("medical_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo("medical_app");
        assertThat(healthApp.healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
        assertThat(healthApp.healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_backgroundReadWithValidForegroundPermission_kept()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_HEART_RATE,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        },
                        new int[] {
                            0, // Declared but not granted
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "background_app";
        when(mPackageManager.getPackageInfo(eq("background_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).hasSize(1);
        HealthApp healthApp = result.get(0);
        assertThat(healthApp.packageName()).isEqualTo("background_app");
        assertThat(healthApp.healthPermissionStatus().additionalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED);
        assertThat(healthApp.healthPermissionStatus().fitnessStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_DECLARED);
        assertThat(healthApp.healthPermissionStatus().medicalStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
        assertThat(healthApp.healthPermissionStatus().legacyStatus())
                .isEqualTo(HealthPermissions.PERMISSION_STATUS_NONE);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getHealthApps_onWear_backgroundReadWithoutValidForegroundPermission_filteredOut()
            throws PackageManager.NameNotFoundException {
        when(mDeviceUtils.isWearPermissionsMode(any())).thenReturn(true);
        when(mDeviceUtils.areOnlyHealthPermissionsAvailable(any())).thenReturn(true);
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        HealthPermissionsMocker.setHealthPermissionsCache(
                HealthConnectManager.getHealthPermissions(mContext),
                Set.of(
                        HealthPermissions.READ_HEART_RATE,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        PackageInfo app =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        },
                        new int[] {
                            0, // Declared but not granted
                            PackageInfo.REQUESTED_PERMISSION_GRANTED
                        });
        app.packageName = "background_app";
        when(mPackageManager.getPackageInfo(eq("background_app"), any())).thenReturn(app);

        when(mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(any(), any()))
                .thenReturn(List.of(app));
        when(mAppInfoHelper.getAppInfoMap()).thenReturn(new ArrayMap<>());

        List<HealthApp> result = mPermissionHelper.getHealthApps(CURRENT_USER);

        assertThat(result).isEmpty();
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void revokeAllHealthPermissions_sharedUid_routesToDeclarer() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(new String[] {app1, app2});

        // app1 requests READ_STEPS (declarer) and has it granted
        PackageInfo info1 = new PackageInfo();
        info1.packageName = app1;
        info1.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        info1.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};
        info1.applicationInfo = new ApplicationInfo();
        info1.applicationInfo.targetSdkVersion = Build.VERSION_CODES.BAKLAVA;

        // app2 has empty manifest (non-declarer)
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;
        info2.applicationInfo = new ApplicationInfo();
        info2.applicationInfo.targetSdkVersion = Build.VERSION_CODES.BAKLAVA;

        when(mPackageManager.getPackageInfo(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        // We also need to mock PackageInfoUtils.getPackageUid for app2
        when(mPackageInfoUtils.getPackageUid(eq(app2), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {app1, app2});

        boolean result = mPermissionHelper.revokeAllHealthPermissions(app2, "test", CURRENT_USER);

        assertThat(result).isTrue();

        // Verify it was revoked from app1 (the declarer), not app2
        verify(mPackageManager)
                .revokeRuntimePermission(eq(app1), eq(HealthPermissions.READ_STEPS), any(), any());
        verify(mPackageManager)
                .updatePermissionFlags(
                        eq(HealthPermissions.READ_STEPS),
                        eq(app1),
                        anyInt(),
                        eq(PackageManager.FLAG_PERMISSION_USER_SET),
                        any());
        verify(mPackageManager, never()).revokeRuntimePermission(eq(app2), any(), any(), any());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void shouldEnforcePermissionUsageIntent_standaloneSystemApp_shouldEnforce()
            throws PackageManager.NameNotFoundException {
        PackageInfo mockPackageInfo = new PackageInfo();
        mockPackageInfo.applicationInfo = new ApplicationInfo();
        mockPackageInfo.applicationInfo.flags |= ApplicationInfo.FLAG_SYSTEM;
        mockPackageInfo.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        when(mPackageManager.getPackageInfo(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(mockPackageInfo);

        // Mock PackageInfoUtils.getPackageUid and getPackagesForUidNonNull to simulate standalone
        int testUid = 1234;
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), any(), any()))
                .thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME});

        // Standalone system app should be enforced if it requests health permissions.
        assertTrue(
                mPermissionHelper.shouldEnforcePermissionUsageIntent(
                        TEST_PACKAGE_NAME, CURRENT_USER));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void grantHealthPermission_noIntent_sharedUid_withCompliantSystemApp() throws Exception {
        String app1 = "app1"; // requests permission, no intent support
        String app2 = "app2"; // system app, compliant (has intent support)
        int testUid = 12345;

        // app1 requests READ_SKIN_TEMPERATURE
        PackageInfo info1 =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        info1.packageName = app1;

        // app2 is system app, requests READ_SKIN_TEMPERATURE
        PackageInfo info2 =
                getMockPackageInfo(
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_SKIN_TEMPERATURE});
        info2.packageName = app2;
        info2.applicationInfo.flags |= ApplicationInfo.FLAG_SYSTEM;

        when(mPackageManager.getPackageInfo(eq(app1), any())).thenReturn(info1);
        when(mPackageManager.getPackageInfo(eq(app2), any())).thenReturn(info2);
        when(mPackageManager.getApplicationInfo(eq(app1), any())).thenReturn(info1.applicationInfo);
        when(mPackageManager.getApplicationInfo(eq(app2), any())).thenReturn(info2.applicationInfo);

        // Mock UID group
        when(mPackageInfoUtils.getPackageUid(eq(app1), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackageUid(eq(app2), any(), any())).thenReturn(testUid);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), eq(testUid)))
                .thenReturn(new String[] {app1, app2});

        // app2 (system) supports intent, app1 does not
        when(mTracker.supportsPermissionUsageIntent(eq(app2), eq(CURRENT_USER))).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(app1), eq(CURRENT_USER))).thenReturn(false);

        // We try to grant permission to app1 (which doesn't support intent).
        // It should succeed because it shares UID with compliant system app app2.
        mPermissionHelper.grantHealthPermission(
                app1, HealthPermissions.READ_SKIN_TEMPERATURE, CURRENT_USER);

        verify(mPackageManager)
                .grantRuntimePermission(
                        eq(app1), eq(HealthPermissions.READ_SKIN_TEMPERATURE), eq(CURRENT_USER));
    }

    private void setupLegacyIntent(String packageName) {
        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = packageName;
        resolveInfo.activityInfo.metaData = new Bundle();
        resolveInfo.activityInfo.metaData.putInt(
                HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY, 1);
        when(mPackageManager.queryIntentActivities(
                        argThat(
                                intent ->
                                        intent.getAction()
                                                .equals(
                                                        HealthConnectPermissionHelper
                                                                .OLD_PERMISSIONS_RATIONALE)),
                        anyInt()))
                .thenReturn(List.of(resolveInfo));
    }
}
