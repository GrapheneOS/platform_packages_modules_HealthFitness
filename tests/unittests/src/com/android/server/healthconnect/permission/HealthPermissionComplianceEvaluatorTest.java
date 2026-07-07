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

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.HealthPermissions;
import android.healthconnect.testing.unittest.mocks.HealthPermissionsMocker;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.modules.utils.build.SdkLevel;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

@RunWith(AndroidJUnit4.class)
public class HealthPermissionComplianceEvaluatorTest {
    private static final String TEST_PACKAGE_NAME = "com.example.test";
    private static final String PARTNER_PACKAGE_NAME = "com.example.partner";
    private static final UserHandle CURRENT_USER = Process.myUserHandle();
    private static final int TEST_UID = 12345;

    @Rule public final MockitoRule mockitoRule = MockitoJUnit.rule();

    @Mock private Context mContext;
    @Mock private PackageManager mPackageManager;
    @Mock private PackageInfoUtils mPackageInfoUtils;
    @Mock private HealthPermissionIntentAppsTracker mTracker;

    private HealthPermissionComplianceEvaluator mEvaluator;

    @Before
    public void setUp() throws Exception {
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        when(mContext.getApplicationContext()).thenReturn(mContext);
        when(mContext.createContextAsUser(any(), anyInt())).thenReturn(mContext);
        when(mPackageInfoUtils.getPackageUid(anyString(), any(), any())).thenReturn(null);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), any(), anyInt()))
                .thenReturn(new String[0]);

        HealthPermissionsMocker.mockPackageManagerPermissions(mPackageManager);

        mEvaluator = new HealthPermissionComplianceEvaluator(mContext, mPackageInfoUtils, mTracker);
    }

    @Test
    public void testIsUidGroupCompliant_uidNull_returnsFalse() throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(null);

        assertThat(mEvaluator.isUidGroupCompliant(TEST_PACKAGE_NAME, CURRENT_USER)).isFalse();
    }

    @Test
    public void testIsUidGroupCompliant_uidNotNull_allPartnersCompliant_returnsTrue()
            throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME, PARTNER_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        PackageInfo partnerInfo =
                getMockPackageInfo(
                        PARTNER_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.WRITE_STEPS});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());
        doReturn(partnerInfo).when(mPackageManager).getPackageInfo(eq(PARTNER_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any())).thenReturn(true);
        when(mTracker.supportsPermissionUsageIntent(eq(PARTNER_PACKAGE_NAME), any()))
                .thenReturn(true);

        assertThat(mEvaluator.isUidGroupCompliant(TEST_PACKAGE_NAME, CURRENT_USER)).isTrue();
    }

    @Test
    public void testIsUidGroupCompliant_uidNotNull_partnerLacksIntent_returnsFalse()
            throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME, PARTNER_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        PackageInfo partnerInfo =
                getMockPackageInfo(
                        PARTNER_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.WRITE_STEPS});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());
        doReturn(partnerInfo).when(mPackageManager).getPackageInfo(eq(PARTNER_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any())).thenReturn(true);
        // Partner has no rationale intent!
        when(mTracker.supportsPermissionUsageIntent(eq(PARTNER_PACKAGE_NAME), any()))
                .thenReturn(false);

        assertThat(mEvaluator.isUidGroupCompliant(TEST_PACKAGE_NAME, CURRENT_USER)).isFalse();
    }

    @Test
    public void testIsUidGroupCompliant_3Arg_singlePackageCompliant_returnsTrue() throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any())).thenReturn(true);

        assertThat(
                        mEvaluator.isUidGroupCompliant(
                                TEST_PACKAGE_NAME, CURRENT_USER, HealthPermissions.READ_STEPS))
                .isTrue();
    }

    @Test
    public void testIsUidGroupCompliant_3Arg_singlePackageNonCompliant_returnsFalse()
            throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(false);

        assertThat(
                        mEvaluator.isUidGroupCompliant(
                                TEST_PACKAGE_NAME, CURRENT_USER, HealthPermissions.READ_STEPS))
                .isFalse();
    }

    @Test
    public void testIsUidGroupCompliant_3Arg_partnerLacksIntent_returnsFalse() throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME, PARTNER_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        PackageInfo partnerInfo =
                getMockPackageInfo(
                        PARTNER_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());
        doReturn(partnerInfo).when(mPackageManager).getPackageInfo(eq(PARTNER_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any())).thenReturn(true);
        // Partner has no rationale intent!
        when(mTracker.supportsPermissionUsageIntent(eq(PARTNER_PACKAGE_NAME), any()))
                .thenReturn(false);

        assertThat(
                        mEvaluator.isUidGroupCompliant(
                                TEST_PACKAGE_NAME, CURRENT_USER, HealthPermissions.READ_STEPS))
                .isFalse();
    }

    @Test
    public void testIsUidGroupCompliant_partnerRequestsNothing_lacksIntent_returnsFalse()
            throws Exception {
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME, PARTNER_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {HealthPermissions.READ_STEPS});
        PackageInfo partnerInfo =
                getMockPackageInfo(
                        PARTNER_PACKAGE_NAME,
                        Build.VERSION_CODES.BAKLAVA,
                        new String[] {}); // Requests nothing!
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());
        doReturn(partnerInfo).when(mPackageManager).getPackageInfo(eq(PARTNER_PACKAGE_NAME), any());

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any())).thenReturn(true);
        // Partner has no rationale intent!
        when(mTracker.supportsPermissionUsageIntent(eq(PARTNER_PACKAGE_NAME), any()))
                .thenReturn(false);

        assertThat(mEvaluator.isUidGroupCompliant(TEST_PACKAGE_NAME, CURRENT_USER)).isFalse();
        assertThat(
                        mEvaluator.isUidGroupCompliant(
                                TEST_PACKAGE_NAME, CURRENT_USER, HealthPermissions.READ_STEPS))
                .isFalse();
    }

    @Test
    public void testIsUidGroupCompliant_partnerPackageDoesNotRequireEnforcement_returnsTrue()
            throws Exception {
        assumeTrue(SdkLevel.isAtLeastB());
        when(mPackageInfoUtils.getPackageUid(eq(TEST_PACKAGE_NAME), eq(CURRENT_USER), any()))
                .thenReturn(TEST_UID);
        when(mPackageInfoUtils.getPackagesForUidNonNull(any(), eq(CURRENT_USER), eq(TEST_UID)))
                .thenReturn(new String[] {TEST_PACKAGE_NAME});

        PackageInfo testInfo =
                getMockPackageInfo(
                        TEST_PACKAGE_NAME,
                        Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                        new String[] {HealthPermissions.READ_HEART_RATE});
        doReturn(testInfo).when(mPackageManager).getPackageInfo(eq(TEST_PACKAGE_NAME), any());

        when(mPackageManager.getPermissionFlags(
                        eq(HealthPermissions.READ_HEART_RATE), eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED);

        when(mTracker.supportsPermissionUsageIntent(eq(TEST_PACKAGE_NAME), any()))
                .thenReturn(false);

        assertThat(
                        mEvaluator.isUidGroupCompliant(
                                TEST_PACKAGE_NAME, CURRENT_USER, HealthPermissions.READ_HEART_RATE))
                .isTrue();
    }

    @Test
    public void testShouldEnforcePermissionUsageIntent_isWatch_returnsFalse() {
        assumeTrue(SdkLevel.isAtLeastB());
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        assertThat(mEvaluator.shouldEnforcePermissionUsageIntent(TEST_PACKAGE_NAME, CURRENT_USER))
                .isFalse();
    }

    private PackageInfo getMockPackageInfo(
            String packageName, int targetSdkVersion, String[] requestedPermissions) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = packageName;
        packageInfo.applicationInfo = new ApplicationInfo();
        packageInfo.applicationInfo.targetSdkVersion = targetSdkVersion;
        packageInfo.requestedPermissions = requestedPermissions;
        packageInfo.requestedPermissionsFlags = new int[requestedPermissions.length];
        for (int i = 0; i < requestedPermissions.length; i++) {
            packageInfo.requestedPermissionsFlags[i] = PackageInfo.REQUESTED_PERMISSION_GRANTED;
        }
        return packageInfo;
    }
}
