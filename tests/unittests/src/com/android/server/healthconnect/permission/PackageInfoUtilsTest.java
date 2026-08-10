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

package com.android.server.healthconnect.permission;

import static com.android.healthfitness.beta.Flags.FLAG_SHARED_UID_SUPPORT;
import static com.android.server.healthconnect.permission.HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY;
import static com.android.server.healthconnect.permission.HealthConnectPermissionHelper.OLD_PERMISSIONS_RATIONALE;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthPermissions;
import android.healthconnect.testing.unittest.mocks.HealthPermissionsMocker;
import android.os.Bundle;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.flags.Flags;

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
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class PackageInfoUtilsTest {

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    private static final String TEST_PACKAGE_NAME = "com.test.package";

    @Mock private Context mContext;
    @Mock private Context mUserContext;
    @Mock private PackageManager mPackageManager;
    @Mock private UserHandle mUserHandle;

    @Before
    public void setUp() throws Exception {
        when(mContext.createContextAsUser(any(UserHandle.class), anyInt()))
                .thenReturn(mUserContext);
        when(mUserContext.getPackageManager()).thenReturn(mPackageManager);
        when(mContext.getApplicationContext()).thenReturn(mContext);
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        HealthPermissionsMocker.mockPackageManagerPermissions(mPackageManager);
    }

    @After
    public void tearDown() {
        HealthConnectManager.resetHealthPermissionsCache();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getPackagesRequestingSystem_returnsOnlySystemHealthPermissionsApps()
            throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT), Set.of(HealthPermissions.WRITE_HEIGHT));

        PackageInfo healthApp = new PackageInfo();
        healthApp.packageName = "health.app";
        healthApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        healthApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo systemApp = new PackageInfo();
        systemApp.packageName = "system.app";
        systemApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        systemApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getInstalledPackages(any())).thenReturn(List.of(healthApp, systemApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesRequestingSystemHealthPermissions(
                        mContext, mUserHandle);

        assertThat(result).containsExactly(systemApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @DisableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatibleWithHealthConnect_returnsAllApps() throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT),
                Set.of(HealthPermissions.WRITE_HEIGHT));

        PackageInfo healthApp = new PackageInfo();
        healthApp.packageName = "health.app";
        healthApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        healthApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo systemApp = new PackageInfo();
        systemApp.packageName = "system.app";
        systemApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        systemApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getInstalledPackages(any())).thenReturn(List.of(healthApp, systemApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ true);

        assertThat(result).containsExactly(healthApp, systemApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatibleWithHealthConnect_returnsAllApps_sharedUid() throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT),
                Set.of(HealthPermissions.WRITE_HEIGHT));

        PackageInfo healthApp = new PackageInfo();
        healthApp.applicationInfo = new ApplicationInfo();
        healthApp.applicationInfo.uid = 1000;
        healthApp.packageName = "health.app";
        healthApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        healthApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo systemApp = new PackageInfo();
        systemApp.applicationInfo = new ApplicationInfo();
        systemApp.applicationInfo.uid = 1001;
        systemApp.packageName = "system.app";
        systemApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        systemApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getInstalledPackages(any())).thenReturn(List.of(healthApp, systemApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ true);

        assertThat(result).containsExactly(healthApp, systemApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @DisableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatibleWithHealthConnect_filtersImplicit_whenIncludeImplicitFalse()
            throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT), Set.of());

        PackageInfo explicitApp = new PackageInfo();
        explicitApp.packageName = "explicit.app";
        explicitApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        explicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo implicitApp = new PackageInfo();
        implicitApp.packageName = "implicit.app";
        implicitApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        implicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_IMPLICIT};

        when(mPackageManager.getInstalledPackages(any()))
                .thenReturn(List.of(explicitApp, implicitApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ false);

        assertThat(result).containsExactly(explicitApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatible_filtersImplicit_sharedUid() throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT), Set.of());

        PackageInfo explicitApp = new PackageInfo();
        explicitApp.applicationInfo = new ApplicationInfo();
        explicitApp.applicationInfo.uid = 1000;
        explicitApp.packageName = "explicit.app";
        explicitApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        explicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo implicitApp = new PackageInfo();
        implicitApp.applicationInfo = new ApplicationInfo();
        implicitApp.applicationInfo.uid = 1001;
        implicitApp.packageName = "implicit.app";
        implicitApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        implicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_IMPLICIT};

        when(mPackageManager.getInstalledPackages(any()))
                .thenReturn(List.of(explicitApp, implicitApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ false);

        assertThat(result).containsExactly(explicitApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @DisableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatibleWithHealthConnect_includeImplicit_whenIncludeImplicitTrue()
            throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT), Set.of());

        PackageInfo explicitApp = new PackageInfo();
        explicitApp.packageName = "explicit.app";
        explicitApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        explicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo implicitApp = new PackageInfo();
        implicitApp.packageName = "implicit.app";
        implicitApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        implicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_IMPLICIT};

        when(mPackageManager.getInstalledPackages(any()))
                .thenReturn(List.of(explicitApp, implicitApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ true);

        assertThat(result).containsExactly(implicitApp, explicitApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getPackagesCompatible_includeImplicit_sharedUid() throws Exception {
        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT), Set.of());

        PackageInfo explicitApp = new PackageInfo();
        explicitApp.applicationInfo = new ApplicationInfo();
        explicitApp.applicationInfo.uid = 1000;
        explicitApp.packageName = "explicit.app";
        explicitApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        explicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo implicitApp = new PackageInfo();
        implicitApp.applicationInfo = new ApplicationInfo();
        implicitApp.applicationInfo.uid = 1001;
        implicitApp.packageName = "implicit.app";
        implicitApp.requestedPermissions = new String[] {HealthPermissions.WRITE_HEIGHT};
        implicitApp.requestedPermissionsFlags =
                new int[] {PackageInfo.REQUESTED_PERMISSION_IMPLICIT};

        when(mPackageManager.getInstalledPackages(any()))
                .thenReturn(List.of(explicitApp, implicitApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesCompatibleWithHealthConnect(
                        mContext, mUserHandle, /* includeImplicitPermissions= */ true);

        assertThat(result).containsExactly(implicitApp, explicitApp);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getRequestedHealthPermissions_nullRequestedPermissions_returnsEmptySet() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions = null;
        assertThat(PackageInfoUtils.getRequestedHealthPermissions(mContext, packageInfo, true))
                .isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getRequestedHealthPermissions_filtersNonHealthPermissions() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_HEIGHT, "android.permission.READ_CONTACTS",
                };
        packageInfo.requestedPermissionsFlags =
                new int[] {
                    PackageInfo.REQUESTED_PERMISSION_GRANTED,
                    PackageInfo.REQUESTED_PERMISSION_GRANTED,
                };

        assertThat(PackageInfoUtils.getRequestedHealthPermissions(mContext, packageInfo, true))
                .containsExactly(HealthPermissions.READ_HEIGHT);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getRequestedHealthPermissions_includeImplicitTrue_returnsAllHealthPermissions() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT,
                };
        packageInfo.requestedPermissionsFlags =
                new int[] {
                    PackageInfo.REQUESTED_PERMISSION_GRANTED,
                    PackageInfo.REQUESTED_PERMISSION_IMPLICIT,
                };

        assertThat(PackageInfoUtils.getRequestedHealthPermissions(mContext, packageInfo, true))
                .containsExactly(HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getRequestedHealthPermissions_includeImplicitFalse_returnsOnlyExplicit() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions =
                new String[] {
                    HealthPermissions.READ_HEIGHT, HealthPermissions.WRITE_HEIGHT,
                };
        packageInfo.requestedPermissionsFlags =
                new int[] {
                    PackageInfo.REQUESTED_PERMISSION_GRANTED,
                    PackageInfo.REQUESTED_PERMISSION_IMPLICIT,
                };

        assertThat(PackageInfoUtils.getRequestedHealthPermissions(mContext, packageInfo, false))
                .containsExactly(HealthPermissions.READ_HEIGHT);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getPackagesWithLegacyIntent_noIntent_returnsEmptySet() {
        when(mPackageManager.queryIntentActivities(
                        argThat(intent -> intent.getAction().equals(OLD_PERMISSIONS_RATIONALE)),
                        anyInt()))
                .thenReturn(Collections.emptyList());

        assertThat(PackageInfoUtils.getPackagesWithLegacyIntent(mContext, mUserHandle)).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getPackagesWithLegacyIntent_withIntentAndMetadata_returnsPackage()
            throws PackageManager.NameNotFoundException {
        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = TEST_PACKAGE_NAME;
        resolveInfo.activityInfo.metaData = new Bundle();
        resolveInfo.activityInfo.metaData.putInt(OLD_PERMISSIONS_METADATA_KEY, 1);

        when(mPackageManager.queryIntentActivities(
                        argThat(intent -> intent.getAction().equals(OLD_PERMISSIONS_RATIONALE)),
                        eq(PackageManager.GET_META_DATA)))
                .thenReturn(List.of(resolveInfo));

        mockPackageInfo(TEST_PACKAGE_NAME);

        assertThat(
                        PackageInfoUtils.getPackagesWithLegacyIntent(mContext, mUserHandle).stream()
                                .map(packageInfo -> packageInfo.packageName)
                                .toList())
                .containsExactly(TEST_PACKAGE_NAME);
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getPackagesWithLegacyIntent_withIntentButEmptyMetadata_returnsEmptySet() {
        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = TEST_PACKAGE_NAME;
        resolveInfo.activityInfo.metaData = new Bundle();
        // no metaData key

        when(mPackageManager.queryIntentActivities(
                        argThat(intent -> intent.getAction().equals(OLD_PERMISSIONS_RATIONALE)),
                        eq(PackageManager.GET_META_DATA)))
                .thenReturn(List.of(resolveInfo));

        assertThat(PackageInfoUtils.getPackagesWithLegacyIntent(mContext, mUserHandle)).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void getPackagesWithLegacyIntent_withIntentButNoMetadata_returnsEmptySet() {
        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = TEST_PACKAGE_NAME;
        // no metaData

        when(mPackageManager.queryIntentActivities(
                        argThat(intent -> intent.getAction().equals(OLD_PERMISSIONS_RATIONALE)),
                        eq(PackageManager.GET_META_DATA)))
                .thenReturn(List.of(resolveInfo));

        assertThat(PackageInfoUtils.getPackagesWithLegacyIntent(mContext, mUserHandle)).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void hasLegacyPermission_multipleResults_returnsTrueIfAnyMatch()
            throws PackageManager.NameNotFoundException {
        ResolveInfo resolveInfo1 = new ResolveInfo();
        resolveInfo1.activityInfo = new ActivityInfo();
        resolveInfo1.activityInfo.packageName = "other.package";
        resolveInfo1.activityInfo.metaData = new Bundle();
        resolveInfo1.activityInfo.metaData.putInt(OLD_PERMISSIONS_METADATA_KEY, 1);

        ResolveInfo resolveInfo2 = new ResolveInfo();
        resolveInfo2.activityInfo = new ActivityInfo();
        resolveInfo2.activityInfo.packageName = TEST_PACKAGE_NAME;
        resolveInfo2.activityInfo.metaData = new Bundle();
        resolveInfo2.activityInfo.metaData.putInt(OLD_PERMISSIONS_METADATA_KEY, 1);

        ResolveInfo resolveInfo3 = new ResolveInfo();
        resolveInfo3.activityInfo = new ActivityInfo();
        resolveInfo3.activityInfo.packageName = "no.metadata.package";

        when(mPackageManager.queryIntentActivities(
                        argThat(intent -> intent.getAction().equals(OLD_PERMISSIONS_RATIONALE)),
                        eq(PackageManager.GET_META_DATA)))
                .thenReturn(List.of(resolveInfo1, resolveInfo2, resolveInfo3));

        mockPackageInfo("other.package");
        mockPackageInfo(TEST_PACKAGE_NAME);
        mockPackageInfo("no.metadata.package");

        assertThat(
                        PackageInfoUtils.getPackagesWithLegacyIntent(mContext, mUserHandle).stream()
                                .map(packageInfo -> packageInfo.packageName)
                                .toList())
                .containsExactly("other.package", TEST_PACKAGE_NAME);
    }

    @Test
    @EnableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getGrantedHealthPermissions_flagOn_checksDeclarerGrantStatus() throws Exception {
        String app1 = "app1";
        String app2 = "app2";
        int testUid = 12345;
        when(mPackageManager.getPackageUid(eq(app1), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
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

        HealthPermissionsMocker.setHealthPermissionsCache(
                Set.of(HealthPermissions.READ_STEPS), Set.of());

        // app1 has the grant
        when(mPackageManager.checkPermission(HealthPermissions.READ_STEPS, app1))
                .thenReturn(PackageManager.PERMISSION_GRANTED);

        // Checking grants for app2 (empty manifest)
        List<String> result =
                PackageInfoUtils.getGrantedHealthPermissions(mContext, app2, mUserHandle);

        assertThat(result).containsExactly(HealthPermissions.READ_STEPS);
    }

    @Test
    @DisableFlags(FLAG_SHARED_UID_SUPPORT)
    public void getGrantedHealthPermissions_flagOff_standardBehavior() throws Exception {
        String app2 = "app2";

        // app2 has empty manifest
        PackageInfo info2 = new PackageInfo();
        info2.packageName = app2;
        info2.requestedPermissions = null;

        when(mPackageManager.getPackageInfo(eq(app2), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        List<String> result =
                PackageInfoUtils.getGrantedHealthPermissions(mContext, app2, mUserHandle);

        assertThat(result).isEmpty();
    }

    private void mockPackageInfo(String packageName) throws PackageManager.NameNotFoundException {
        PackageInfo testPackageInfo = new PackageInfo();
        testPackageInfo.packageName = packageName;
        when(mPackageManager.getPackageInfo(eq(packageName), any())).thenReturn(testPackageInfo);
    }

    @Test
    public void
            getPackagesHoldingHealthPermissions_appOnlyHoldingNormalHealthPermissions_notReturned()
                    throws Exception {
        PackageInfo normalApp = new PackageInfo();
        normalApp.packageName = "normal.app";
        normalApp.requestedPermissions = new String[] {HealthPermissions.WRITE_DEVICE_UDI};
        normalApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        PackageInfo healthApp = new PackageInfo();
        healthApp.packageName = "health.app";
        healthApp.requestedPermissions = new String[] {HealthPermissions.READ_HEIGHT};
        healthApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getInstalledPackages(any())).thenReturn(List.of(normalApp, healthApp));

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        List<PackageInfo> result =
                packageInfoUtils.getPackagesHoldingHealthPermissions(mUserHandle, mContext);

        assertThat(result).containsExactly(healthApp);
    }

    @Test
    public void hasGrantedHealthPermissions_appOnlyHoldingNormalHealthPermissions_returnsFalse()
            throws Exception {
        PackageInfo normalApp = new PackageInfo();
        normalApp.packageName = "normal.app";
        normalApp.requestedPermissions = new String[] {HealthPermissions.WRITE_DEVICE_UDI};
        normalApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        when(mPackageManager.getPackageInfo(eq("normal.app"), any())).thenReturn(normalApp);

        PackageInfoUtils packageInfoUtils = new PackageInfoUtils();
        boolean result =
                packageInfoUtils.hasGrantedHealthPermissions(
                        new String[] {"normal.app"}, mUserHandle, mContext);

        assertThat(result).isFalse();
    }

    @Test
    public void getGrantedHealthPermissions_appOnlyHoldingNormalHealthPermissions_notReturned()
            throws Exception {
        PackageInfo normalApp = new PackageInfo();
        normalApp.packageName = "normal.app";
        normalApp.requestedPermissions = new String[] {HealthPermissions.WRITE_DEVICE_UDI};
        normalApp.requestedPermissionsFlags = new int[] {PackageInfo.REQUESTED_PERMISSION_GRANTED};

        List<String> result = PackageInfoUtils.getGrantedHealthPermissions(mContext, normalApp);

        assertThat(result).isEmpty();
    }
}
