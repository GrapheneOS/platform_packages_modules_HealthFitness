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

package android.healthconnect.tests.permissions;

import static android.Manifest.permission.BODY_SENSORS;
import static android.Manifest.permission.BODY_SENSORS_BACKGROUND;
import static android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED;
import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED;
import static android.health.connect.HealthPermissions.MANAGE_HEALTH_DATA_PERMISSION;
import static android.health.connect.HealthPermissions.MANAGE_HEALTH_PERMISSIONS;
import static android.health.connect.HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND;
import static android.health.connect.HealthPermissions.READ_HEART_RATE;
import static android.healthconnect.testing.cts.HealthConnectReceiver.callAndGetResponseWithShellPermissionIdentity;
import static android.healthconnect.testing.cts.TestUtils.deleteAllDataFromHealthConnect;
import static android.healthconnect.testing.cts.TestUtils.deleteAllStagedRemoteData;
import static android.healthconnect.testing.cts.TestUtils.updatePriorityWithManageHealthDataPermission;
import static android.healthconnect.testing.integration.IntegrationTestUtils.grantHealthPermissions;
import static android.healthconnect.testing.integration.IntegrationTestUtils.revokeHealthPermissions;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.FetchDataOriginsPriorityOrderResponse;
import android.health.connect.HealthApp;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthDataCategory;
import android.health.connect.HealthPermissions;
import android.health.connect.datatypes.DataOrigin;
import android.healthconnect.testing.cts.PermissionUtils;
import android.healthconnect.testing.cts.TestUtils;
import android.healthconnect.testing.shared.AssumptionCheckerRule;
import android.healthconnect.testing.shared.DeviceSupportUtils;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import com.android.compatibility.common.util.FeatureUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Integration tests for {@link HealthConnectManager} Permission-related APIs.
 *
 * <p><b>Note:</b> These tests operate while holding {@link
 * HealthPermissions.MANAGE_HEALTH_PERMISSIONS}. For tests asserting that non-holders of the
 * permission cannot call the APIs, please see {@link
 * android.healthconnect.tests.withoutmanagepermissions.HealthConnectWithoutManagePermissionsTest}.
 *
 * <p><b>Note:</b> Since we need to hold the aforementioned permission, this test needs to be signed
 * with the same certificate as the HealthConnect module. Therefore, <b>we skip this test when it
 * cannot hold {@link HealthPermissions.MANAGE_HEALTH_PERMISSIONS}. The primary use of these tests
 * is therefore during development, when we are building from source rather than using
 * prebuilts</b>. Additionally, this test can run as a presubmit on the main (master) branch where
 * modules are always built from source.
 *
 * <p><b>Build/Install/Run:</b> {@code atest HealthFitnessIntegrationTests}.
 */
@RunWith(AndroidJUnit4.class)
public class HealthConnectWithManagePermissionsTest {
    private static final String DEFAULT_APP_PACKAGE = "android.healthconnect.test.app";
    private static final String NO_USAGE_INTENT_APP_PACKAGE = "android.healthconnect.test.app2";
    private static final String INEXISTENT_APP_PACKAGE = "my.invalid.package.name";
    private static final String REQUESTING_READ_HEART_RATE_APP_PACKAGE =
            "android.healthconnect.test.app4";
    private static final String REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE =
            "android.healthconnect.test.app5";

    private static final String OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME =
            "android.healthconnect.test.app6";
    private static final String NO_PERMISSIONS_TEST_APP_PACKAGE_NAME =
            "android.healthconnect.test.app7";
    private static final String MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME =
            "android.healthconnect.test.app8";
    private static final String WEAR_TEST_APP_PACKAGE_NAME = "android.healthconnect.test.app9";
    private static final String READ_PERM = HealthPermissions.READ_ACTIVE_CALORIES_BURNED;
    private static final String WRITE_PERM = HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED;
    private static final String WRITE_PERM_2 = HealthPermissions.WRITE_EXERCISE;
    private static final String UNDECLARED_PERM = HealthPermissions.READ_DISTANCE;
    private static final String INVALID_PERM = "android.permission.health.MY_INVALID_PERM";
    private static final String NON_HEALTH_PERM = Manifest.permission.ACCESS_COARSE_LOCATION;

    private Context mContext;
    private HealthConnectManager mHealthConnectManager;
    private PackageManager mPackageManager;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public AssumptionCheckerRule mSupportedHardwareRule =
            new AssumptionCheckerRule(
                    DeviceSupportUtils::areHealthPermissionsAvailable,
                    "Tests should run on supported hardware only.");

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mHealthConnectManager =
                runWithShellPermissionIdentity(
                        () -> mContext.getSystemService(HealthConnectManager.class),
                        MANAGE_HEALTH_PERMISSIONS);
        deleteAllDataFromHealthConnect();

        mPackageManager = mContext.getPackageManager();
        for (String permission :
                PermissionUtils.getDeclaredHealthPermissions(DEFAULT_APP_PACKAGE)) {
            revokePermissionViaPackageManager(DEFAULT_APP_PACKAGE, permission);
            resetPermissionFlags(DEFAULT_APP_PACKAGE, permission);
            assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, permission);
        }
    }

    @After
    public void tearDown() throws InterruptedException {
        deleteAllDataFromHealthConnect();
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_appHasPermissionDeclared_success() throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);

        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_appHasPermissionDeclared_success() throws Exception {
        List<String> result = grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertThat(result).containsExactly(READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_appHasPermissionDeclared_flagUserSetEnabled()
            throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_appHasPermissionDeclared_flagUserSetEnabled()
            throws Exception {
        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_revokeTwiceThenGrant_flagUserSetEnabled()
            throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);

        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        permissionsFlags = getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_revokeTwiceThenGrant_flagUserSetEnabled()
            throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);

        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
        permissionsFlags = getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_writePermission_addsToPriorityOrder() throws Exception {
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);

        updatePriorityWithManageHealthDataPermission(HealthDataCategory.ACTIVITY, List.of());

        grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).contains(DEFAULT_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_writePermission_addsToPriorityOrder() throws Exception {
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);

        updatePriorityWithManageHealthDataPermission(HealthDataCategory.ACTIVITY, List.of());

        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(WRITE_PERM));

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).contains(DEFAULT_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_readPermission_doesntAddToPriorityOrder()
            throws Exception {
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);

        updatePriorityWithManageHealthDataPermission(HealthDataCategory.ACTIVITY, List.of());

        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_readPermission_doesntAddToPriorityOrder()
            throws Exception {
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);

        updatePriorityWithManageHealthDataPermission(HealthDataCategory.ACTIVITY, List.of());

        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .doesNotContain(DEFAULT_APP_PACKAGE);
    }

    @Test(expected = SecurityException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            testGrantHealthPermission_usageIntentNotSupported_nonWatch_throwsIllegalArgumentException()
                    throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        grantHealthPermission(NO_USAGE_INTENT_APP_PACKAGE, READ_PERM);
        fail("Expected SecurityException due to undeclared health permissions usage intent.");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_usageIntentNotSupported_nonWatch_notGranted()
            throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<String> result =
                grantHealthPermissions(NO_USAGE_INTENT_APP_PACKAGE, List.of(READ_PERM));
        assertThat(result).isEmpty();
        assertPermNotGrantedForApp(NO_USAGE_INTENT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_usageIntentNotSupported_watch_succeeds()
            throws Exception {
        assumeTrue(FeatureUtil.isWatch());
        grantHealthPermission(NO_USAGE_INTENT_APP_PACKAGE, READ_PERM);
        assertPermGrantedForApp(NO_USAGE_INTENT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_usageIntentNotSupported_watch_succeeds()
            throws Exception {
        assumeTrue(FeatureUtil.isWatch());
        grantHealthPermissions(NO_USAGE_INTENT_APP_PACKAGE, List.of(READ_PERM));
        assertPermGrantedForApp(NO_USAGE_INTENT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_permissionAlreadyGranted_success() throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        // Let's regrant it
        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);

        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_permissionAlreadyGranted_success() throws Exception {
        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        // Let's regrant it
        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_appHasPermissionNotDeclared_notGranted()
            throws Exception {
        try {
            grantHealthPermission(DEFAULT_APP_PACKAGE, UNDECLARED_PERM);
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // 1) On V and above, this situation should not result in an exception
                // 2) On U, it may result in an exception prior to b/322033581.
                // This test currently ensures that if it throws on V (thus going against (1)),
                // we will propagate the exception to fail the test, as expected.
                throw e;
            }
        }
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, UNDECLARED_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_appHasPermissionNotDeclared_notGranted()
            throws Exception {
        List<String> result = grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(UNDECLARED_PERM));
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // 1) On V and above, trying to grant an undeclared permission should not result in an
            // exception
            // 2) On U, it may result in an exception prior to b/322033581.
            // This test currently ensures that if it throws on V (thus going against (1)),
            // we will propagate the exception to fail the test, as expected.
            assertThat(result).containsExactly(UNDECLARED_PERM);
        }
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, UNDECLARED_PERM);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_invalidPermission_throwsIllegalArgumentException()
            throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, INVALID_PERM);
        fail("Expected IllegalArgumentException due to invalid permission.");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_invalidPermission_notGranted() throws Exception {
        List<String> result = grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(INVALID_PERM));
        assertThat(result).isEmpty();
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, INVALID_PERM);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_nonHealthPermission_throwsIllegalArgumentException()
            throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, NON_HEALTH_PERM);
        fail("Expected IllegalArgumentException due to non-health permission.");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_nonHealthPermission_notGranted() throws Exception {
        List<String> result = grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(NON_HEALTH_PERM));
        assertThat(result).isEmpty();
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, NON_HEALTH_PERM);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        grantHealthPermission(INEXISTENT_APP_PACKAGE, READ_PERM);
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        grantHealthPermissions(INEXISTENT_APP_PACKAGE, List.of(READ_PERM));
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_nullPermission_throwsNPE() throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, /* permissionName= */ null);
        fail("Expected NullPointerException due to null permission.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_nullPermission_throwsNPE() throws Exception {
        grantHealthPermissions(DEFAULT_APP_PACKAGE, null);
        fail("Expected NullPointerException due to null permission.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermission_nullPackageName_throwsNPE() throws Exception {
        grantHealthPermission(/* packageName= */ null, READ_PERM);
        fail("Expected NullPointerException due to null package.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_nullPackageName_throwsNPE() throws Exception {
        grantHealthPermissions(/* packageName= */ null, List.of(READ_PERM));
        fail("Expected NullPointerException due to null package.");
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantPermission_readHeartRate_isFromSplitPermission_alsoGrantBodySensor()
            throws Exception {
        revokePermissionViaPackageManager(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
        assertPermNotGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
        grantHealthPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE);

        assertPermGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE);
        assertPermGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantPermissions_readHeartRate_isFromSplitPermission_alsoGrantBodySensor()
            throws Exception {
        revokePermissionViaPackageManager(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
        assertPermNotGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
        grantHealthPermissions(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, List.of(READ_HEART_RATE));

        assertPermGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE);
        assertPermGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantPermission_readHealthBackground_isSplitPermission_alsoGrantBodySensorBackground()
                    throws Exception {
        revokePermissionViaPackageManager(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
        assertPermNotGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
        grantHealthPermission(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);

        assertPermGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantPermissions_readHealthBackground_isSplitPermission_alsoGrantBodySensorBackground()
                    throws Exception {
        revokePermissionViaPackageManager(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
        assertPermNotGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
        grantHealthPermissions(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                List.of(READ_HEALTH_DATA_IN_BACKGROUND));

        assertPermGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokePermission_readHeartRate_isFromSplitPermission_alsoRevokeBodySensor()
            throws Exception {
        grantHealthPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE);
        revokeHealthPermission(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE, /* reason= */ null);
        assertPermNotGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEART_RATE);
        assertPermNotGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            revokePermission_readHealthBackground_isSplitPermission_alsoRevokeBodySensorBackground()
                    throws Exception {
        grantHealthPermission(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        revokeHealthPermission(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                READ_HEALTH_DATA_IN_BACKGROUND,
                /* reason= */ null);

        assertPermNotGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermNotGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testRevokeAllHealthPermissions_isFromSplitPermission_alsoRevokeBodySensors()
            throws Exception {
        grantPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
        revokeAllHealthPermissions(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, /* reason= */ null);
        assertPermNotGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void
            testRevokeAllHealthPermissions_isFromSplitPermission_alsoRevokeBodySensorsBackground()
                    throws Exception {
        grantPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
        revokeAllHealthPermissions(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, /* reason= */ null);

        assertPermNotGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testRevokeAllHealthPermissions_flagDisabled_notRevokeBodySensors()
            throws Exception {
        grantPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);

        revokeAllHealthPermissions(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, /* reason= */ null);

        assertPermGrantedForApp(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testRevokeAllHealthPermissions_flagDisabled_notRevokeBodySensorsBackground()
            throws Exception {
        grantPermission(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);

        revokeAllHealthPermissions(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, /* reason= */ null);

        assertPermGrantedForApp(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantPermission_readHeartRate_notFromSplitPermission_notGrantBodySensor()
            throws Exception {
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS);
        grantHealthPermission(REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEART_RATE);
        assertPermGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEART_RATE);
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantPermissions_readHeartRate_notFromSplitPermission_notGrantBodySensor()
            throws Exception {
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS);
        List<String> result =
                grantHealthPermissions(
                        REQUESTING_READ_HEART_RATE_APP_PACKAGE, List.of(READ_HEART_RATE));

        assertThat(result).containsExactly(READ_HEART_RATE);
        assertPermGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEART_RATE);
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            testGrantPermission_readHealthBackground_notFromSplitPermission_notGrantBodySensorBackground()
                    throws Exception {
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS_BACKGROUND);

        grantHealthPermission(
                REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);

        assertPermGrantedForApp(
                REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            grantPermissions_readHealthBackground_notSplitPermission_notGrantBodySensorBackground()
                    throws Exception {
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS_BACKGROUND);

        List<String> result =
                grantHealthPermissions(
                        REQUESTING_READ_HEART_RATE_APP_PACKAGE,
                        List.of(READ_HEALTH_DATA_IN_BACKGROUND));

        assertThat(result).containsExactly(READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermGrantedForApp(
                REQUESTING_READ_HEART_RATE_APP_PACKAGE, READ_HEALTH_DATA_IN_BACKGROUND);
        assertPermNotGrantedForApp(REQUESTING_READ_HEART_RATE_APP_PACKAGE, BODY_SENSORS_BACKGROUND);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_appHasPermissionGranted_success() throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);

        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_appHasPermissionGranted_success() throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);

        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);

        assertThat(result).containsExactly(READ_PERM);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_firstRevoke_flagUserSetEnabled() throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_firstRevoke_flagUserSetEnabled() throws Exception {
        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
        assertThat(result).containsExactly(READ_PERM);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_grantThenRevoke_flagUserSetEnabled() throws Exception {
        grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_grantThenRevoke_flagUserSetEnabled() throws Exception {
        grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
        assertThat(result).containsExactly(READ_PERM);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_SET);
        assertFlagsNotSet(
                permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_secondRevoke_flagUserFixedEnabled() throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_secondSequentialRevoke_flagUserFixedEnabled()
            throws Exception {
        List<String> resultOne =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
        assertThat(resultOne).containsExactly(READ_PERM);
        List<String> resultTwo =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
        assertThat(resultTwo).containsExactly(READ_PERM);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_revokeTwice_flagUserFixedEnabled() throws Exception {
        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM, READ_PERM), /* reason= */ null);
        assertThat(result).containsExactly(READ_PERM, READ_PERM);
        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM));

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_success() throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);

        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_success() throws Exception {
        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);

        assertThat(result).containsExactly(READ_PERM);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_stillHasWritePermission_doesntRemoveFromPriorityOrder()
            throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        revokeHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM, /* reason= */ null);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .containsExactly(DEFAULT_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_stillHasWritePermission_doesntRemoveFromPriorityOrder()
            throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        List<String> result =
                revokeHealthPermissions(DEFAULT_APP_PACKAGE, List.of(WRITE_PERM), null);

        assertThat(result).containsExactly(WRITE_PERM);
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY))
                .containsExactly(DEFAULT_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_noRemainingWritePermission_removesFromPriorityOrder()
            throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        revokeHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM, /* reason= */ null);
        revokeHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2, /* reason= */ null);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).isEmpty();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_noRemainingWritePermission_removesFromPriorityOrder()
            throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(WRITE_PERM, WRITE_PERM_2), null);

        assertThat(result).containsExactly(WRITE_PERM, WRITE_PERM_2);
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).isEmpty();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_invalidPermission_throwsIllegalArgumentException()
            throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, INVALID_PERM, /* reason= */ null);
        fail("Expected IllegalArgumentException due to invalid permission.");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_invalidPermission_notRevoked() throws Exception {
        List<String> result =
                revokeHealthPermissions(DEFAULT_APP_PACKAGE, List.of(INVALID_PERM), null);

        assertThat(result).isEmpty();
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, INVALID_PERM);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_nonHealthPermission_throwsIllegalArgumentException()
            throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, NON_HEALTH_PERM, /* reason= */ null);
        fail("Expected IllegalArgumentException due to non-health permission.");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_nonHealthPermission_notRevoked() throws Exception {
        List<String> result =
                revokeHealthPermissions(DEFAULT_APP_PACKAGE, List.of(NON_HEALTH_PERM), null);

        assertThat(result).isEmpty();
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, NON_HEALTH_PERM);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        revokeHealthPermission(INEXISTENT_APP_PACKAGE, READ_PERM, /* reason= */ null);
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        revokeHealthPermissions(INEXISTENT_APP_PACKAGE, List.of(READ_PERM), null);
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_nullPermission_throwsNPE() throws Exception {
        revokeHealthPermission(DEFAULT_APP_PACKAGE, /* permissionName= */ null, /* reason= */ null);
        fail("Expected NullPointerException due to null permission.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_nullPermission_throwsNPE() throws Exception {
        revokeHealthPermissions(DEFAULT_APP_PACKAGE, /* permissionNames= */ null, null);
        fail("Expected NullPointerException due to null permission.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_nullPackageName_throwsNPE() throws Exception {
        revokeHealthPermission(/* packageName= */ null, READ_PERM, /* reason= */ null);
        fail("Expected NullPointerException due to null package.");
    }

    @Test(expected = NullPointerException.class)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermissions_nullPackageName_throwsNPE() throws Exception {
        revokeHealthPermissions(/* packageName= */ null, List.of(READ_PERM), null);
        fail("Expected NullPointerException due to null package.");
    }

    @Test
    public void testGetGrantedHealthPermissions_appHasNoPermissionGranted_emptyList()
            throws Exception {
        List<String> grantedPerms = getGrantedHealthPermissions(DEFAULT_APP_PACKAGE);

        assertThat(grantedPerms.size()).isEqualTo(0);
    }

    @Test
    public void testGetGrantedHealthPermissions_appHasPermissionsGranted_success()
            throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);

        List<String> grantedPerms = getGrantedHealthPermissions(DEFAULT_APP_PACKAGE);

        assertThat(grantedPerms)
                .containsExactlyElementsIn(Arrays.asList(new String[] {READ_PERM, WRITE_PERM}));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testGetGrantedHealthPermissions_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        getGrantedHealthPermissions(INEXISTENT_APP_PACKAGE);
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = NullPointerException.class)
    public void testGetGrantedHealthPermissions_nullPackageName_throwsNPE() throws Exception {
        getGrantedHealthPermissions(/* packageName= */ null);
        fail("Expected NullPointerException due to null package.");
    }

    @Test
    public void testGetHealthPermissionsFlags_returnsFlags() {
        int permFlags =
                PackageManager.FLAG_PERMISSION_USER_SET
                        | PackageManager.FLAG_PERMISSION_AUTO_REVOKED;

        int perm2Flags = PackageManager.FLAG_PERMISSION_USER_FIXED;
        updatePermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM, permFlags);
        updatePermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM, perm2Flags);

        Map<String, Integer> permissionsFlags =
                getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM));

        assertThat(permissionsFlags.keySet()).containsExactly(READ_PERM, WRITE_PERM);
        assertFlagsSet(permissionsFlags.get(READ_PERM), permFlags);
        assertFlagsSet(permissionsFlags.get(WRITE_PERM), perm2Flags);
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testIsBodySensorSplitPermissionApp_preBaklava_isFalse() throws Exception {
        boolean result =
                runWithShellPermissionIdentity(
                        () ->
                                mHealthConnectManager.isBodySensorSplitPermissionApp(
                                        REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        assertThat(result).isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testIsBodySensorSplitPermissionApp_postBaklava_bodySensor_isTrue()
            throws Exception {
        boolean result =
                runWithShellPermissionIdentity(
                        () ->
                                mHealthConnectManager.isBodySensorSplitPermissionApp(
                                        REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        assertThat(result).isTrue();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testIsBodySensorSplitPermissionApp_postBaklava_readHrApp_isFalse()
            throws Exception {
        boolean result =
                runWithShellPermissionIdentity(
                        () ->
                                mHealthConnectManager.isBodySensorSplitPermissionApp(
                                        REQUESTING_READ_HEART_RATE_APP_PACKAGE),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        assertThat(result).isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testIsBodySensorSplitPermissionApp_postBaklava_standardApp_isFalse()
            throws Exception {
        boolean result =
                runWithShellPermissionIdentity(
                        () ->
                                mHealthConnectManager.isBodySensorSplitPermissionApp(
                                        DEFAULT_APP_PACKAGE),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        assertThat(result).isFalse();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGetHealthApps_returnsDistinctAppsWithHealthPermissions() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> packageNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(packageNames)
                .containsAtLeast(
                        DEFAULT_APP_PACKAGE,
                        REQUESTING_READ_HEART_RATE_APP_PACKAGE,
                        OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME,
                        MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME);
        assertThat(packageNames).doesNotContain(NO_PERMISSIONS_TEST_APP_PACKAGE_NAME);
        assertThat(packageNames).isEqualTo(packageNames.stream().distinct().toList());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testGetHealthApps_withBodySensors_postBaklava_isIncludedAndFitness()
            throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> fitnessApps =
                apps.stream()
                        .filter(
                                app ->
                                        app.healthPermissionStatus().fitnessStatus()
                                                != HealthPermissions.PERMISSION_STATUS_NONE)
                        .map(HealthApp::packageName)
                        .toList();

        assertThat(fitnessApps).contains(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testGetHealthApps_withBodySensors_preBaklava_isExcluded() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);

        List<String> appNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(appNames).doesNotContain(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGetHealthApps_fitnessPermissions_doesNotReturnMedical() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> fitnessApps =
                apps.stream()
                        .filter(
                                app ->
                                        app.healthPermissionStatus().fitnessStatus()
                                                != HealthPermissions.PERMISSION_STATUS_NONE)
                        .map(HealthApp::packageName)
                        .toList();

        assertThat(fitnessApps)
                .containsAtLeast(DEFAULT_APP_PACKAGE, REQUESTING_READ_HEART_RATE_APP_PACKAGE);
        assertThat(fitnessApps).doesNotContain(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME);
        assertThat(fitnessApps).doesNotContain(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGetHealthApps_oldHealthPermissions_returnsOldSupportedApps() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> oldApps =
                apps.stream()
                        .filter(
                                app ->
                                        app.healthPermissionStatus().legacyStatus()
                                                != HealthPermissions.PERMISSION_STATUS_NONE)
                        .map(HealthApp::packageName)
                        .toList();

        assertThat(oldApps).contains(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME);
        assertThat(oldApps).doesNotContain(DEFAULT_APP_PACKAGE);
        assertThat(oldApps).doesNotContain(REQUESTING_READ_HEART_RATE_APP_PACKAGE);
        assertThat(oldApps).doesNotContain(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
        assertThat(oldApps).doesNotContain(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGetHealthApps_medicalPermissions_doesNotReturnFitnessApps() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> medicalApps =
                apps.stream()
                        .filter(
                                app ->
                                        app.healthPermissionStatus().medicalStatus()
                                                != HealthPermissions.PERMISSION_STATUS_NONE)
                        .map(HealthApp::packageName)
                        .toList();

        assertThat(medicalApps).contains(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME);
        assertThat(medicalApps).doesNotContain(DEFAULT_APP_PACKAGE);
        assertThat(medicalApps).doesNotContain(REQUESTING_READ_HEART_RATE_APP_PACKAGE);
        assertThat(medicalApps).doesNotContain(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
        assertThat(medicalApps).doesNotContain(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testGetHealthApps_withSystemApp_isIncludedAndMarkedAsSystem() throws Exception {
        assumeFalse(FeatureUtil.isWatch());

        clearFlag(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                READ_HEART_RATE,
                FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED);
        clearFlag(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                READ_HEART_RATE,
                FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED);

        clearFlag(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                READ_HEALTH_DATA_IN_BACKGROUND,
                FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED);
        clearFlag(
                REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                READ_HEALTH_DATA_IN_BACKGROUND,
                FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED);

        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);

        List<String> systemApps =
                apps.stream().filter(HealthApp::isSystem).map(HealthApp::packageName).toList();

        assertThat(systemApps).contains(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testGetHealthApps_returnsAppsRequestingHealthPermissions_wearDevices()
            throws Exception {
        assumeTrue(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> packageNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(packageNames)
                .containsAtLeast(
                        DEFAULT_APP_PACKAGE,
                        NO_USAGE_INTENT_APP_PACKAGE,
                        REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE,
                        REQUESTING_READ_HEART_RATE_APP_PACKAGE,
                        WEAR_TEST_APP_PACKAGE_NAME);
        // An app is not considered a wear app with health permissions if not requesting a system
        // health permission, regardless of declaring an intent filter
        assertThat(packageNames).doesNotContain(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGetHealthApps_handHeldDevices_doesNotReturnUnsupportedApps() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> packageNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(packageNames).doesNotContain(NO_USAGE_INTENT_APP_PACKAGE);
        assertThat(packageNames).doesNotContain(NO_PERMISSIONS_TEST_APP_PACKAGE_NAME);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testGetHealthApps_preBaklava_doesNotReturnSplitPermissionApp() throws Exception {
        assumeFalse(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> packageNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(packageNames).doesNotContain(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testGetHealthApps_fromBaklava_returnsSplitPermissionApp() throws Exception {
        assumeTrue(FeatureUtil.isWatch());
        List<HealthApp> apps =
                runWithShellPermissionIdentity(
                        () -> mHealthConnectManager.getHealthApps(),
                        HealthPermissions.MANAGE_HEALTH_PERMISSIONS);
        List<String> packageNames = apps.stream().map(HealthApp::packageName).toList();

        assertThat(packageNames).contains(REQUESTING_BODY_SENSORS_LEGACY_APP_PACKAGE);
    }

    @Test
    public void testGetHealthPermissionsFlags_invalidPermission_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        getHealthPermissionsFlags(
                                DEFAULT_APP_PACKAGE, List.of(INVALID_PERM, READ_PERM, WRITE_PERM)));
    }

    @Test
    public void testGetHealthPermissionsFlags_nonHealthPermission_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        getHealthPermissionsFlags(
                                DEFAULT_APP_PACKAGE,
                                List.of(READ_PERM, NON_HEALTH_PERM, WRITE_PERM)));
    }

    @Test
    public void testGetHealthPermissionsFlags_undeclaredPermissions_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        getHealthPermissionsFlags(
                                DEFAULT_APP_PACKAGE,
                                List.of(READ_PERM, WRITE_PERM, UNDECLARED_PERM)));
    }

    @Test
    public void testGetHealthPermissionsFlags_emptyPermissions_returnsEmptyMap() {
        assertThat(getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, List.of())).isEmpty();
    }

    @Test
    public void testGetHealthPermissionsFlags_invalidPackage_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        getHealthPermissionsFlags(
                                INEXISTENT_APP_PACKAGE, List.of(READ_PERM, READ_PERM)));
    }

    @Test
    public void testGetHealthPermissionsFlags_nullPackage_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> getHealthPermissionsFlags(null, List.of(READ_PERM, READ_PERM)));
    }

    @Test
    public void testGetHealthPermissionsFlags_nullPermissions_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> getHealthPermissionsFlags(DEFAULT_APP_PACKAGE, null));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_false_resetsUserFixedFlagToZero() {
        updatePermissionsFlagsViaPackageManager(
                DEFAULT_APP_PACKAGE,
                READ_PERM,
                PackageManager.FLAG_PERMISSION_USER_SET
                        | PackageManager.FLAG_PERMISSION_USER_FIXED
                        | PackageManager.FLAG_PERMISSION_AUTO_REVOKED);
        int permFlags = getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        updatePermissionsFlagsViaPackageManager(
                DEFAULT_APP_PACKAGE, WRITE_PERM, PackageManager.FLAG_PERMISSION_USER_FIXED);
        int perm2Flags = getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);

        setHealthPermissionsUserFixedFlagValue(
                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM), false);

        assertThat(getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM))
                .isEqualTo(permFlags & ~PackageManager.FLAG_PERMISSION_USER_FIXED);
        assertThat(getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM))
                .isEqualTo(perm2Flags & ~PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_true_setsUserFixedFlag() {
        updatePermissionsFlagsViaPackageManager(
                DEFAULT_APP_PACKAGE,
                READ_PERM,
                PackageManager.FLAG_PERMISSION_USER_SET
                        | PackageManager.FLAG_PERMISSION_AUTO_REVOKED);
        int permFlags = getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        updatePermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM, 0);
        int perm2Flags = getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);

        setHealthPermissionsUserFixedFlagValue(
                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM), true);

        assertThat(getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM))
                .isEqualTo(permFlags | PackageManager.FLAG_PERMISSION_USER_FIXED);
        assertThat(getPermissionsFlagsViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM))
                .isEqualTo(perm2Flags | PackageManager.FLAG_PERMISSION_USER_FIXED);
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_invalidPermission_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                DEFAULT_APP_PACKAGE,
                                List.of(INVALID_PERM, READ_PERM, WRITE_PERM),
                                false));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_nonHealthPermission_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                DEFAULT_APP_PACKAGE,
                                List.of(READ_PERM, NON_HEALTH_PERM, WRITE_PERM),
                                true));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_undeclaredPermissions_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                DEFAULT_APP_PACKAGE,
                                List.of(READ_PERM, WRITE_PERM, UNDECLARED_PERM),
                                false));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_emptyPermissions_doesNotThrow() {
        setHealthPermissionsUserFixedFlagValue(DEFAULT_APP_PACKAGE, List.of(), true);
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_invalidPackage_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                INEXISTENT_APP_PACKAGE, List.of(READ_PERM, READ_PERM), false));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_nullPackage_throwsException() {
        assertThrows(
                NullPointerException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                null, List.of(READ_PERM, READ_PERM), true));
    }

    @Test
    public void testSetHealthPermissionsUserFixedFlagValue_nullPermissions_throwsException() {
        assertThrows(
                NullPointerException.class,
                () -> setHealthPermissionsUserFixedFlagValue(DEFAULT_APP_PACKAGE, null, false));
    }

    @Test
    public void testRevokeAllHealthPermissions_appHasNoPermissionsGranted_success()
            throws Exception {
        revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);

        assertThat(getGrantedHealthPermissions(DEFAULT_APP_PACKAGE).size()).isEqualTo(0);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, WRITE_PERM);
    }

    @Test
    public void testRevokeAllHealthPermissions_appHasPermissionsGranted_success() throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);

        revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);

        assertThat(getGrantedHealthPermissions(DEFAULT_APP_PACKAGE).size()).isEqualTo(0);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, WRITE_PERM);
    }

    @Test
    public void testRevokeAllHealthPermissions_removesFromPriorityOrder() throws Exception {
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM);
        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).isEmpty();
    }

    @Test(expected = IllegalArgumentException.class)
    public void testRevokeAllHealthPermissions_invalidPackageName_throwsIllegalArgumentException()
            throws Exception {
        revokeAllHealthPermissions(INEXISTENT_APP_PACKAGE, /* reason= */ null);
        fail("Expected IllegalArgumentException due to invalid package.");
    }

    @Test(expected = NullPointerException.class)
    public void testRevokeAllHealthPermissions_nullPackageName_throwsNPE() throws Exception {
        revokeAllHealthPermissions(/* packageName= */ null, /* reason= */ null);
        fail("Expected NullPointerException due to null package.");
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testPermissionApis_migrationInProgress_apisBlocked() throws Exception {
        assumeTrue(DeviceSupportUtils.isHealthConnectFullySupported());
        TestUtils.startMigrationWithShellPermissionIdentity();

        // Grant permission
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        // Call to clear migration status.
        deleteAllStagedRemoteData();

        // Revoke permission
        TestUtils.startMigrationWithShellPermissionIdentity();

        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);

        // getGrantedHealthPermissions
        try {
            assertThat(getGrantedHealthPermissions(DEFAULT_APP_PACKAGE)).isEmpty();
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }

        assertThrows(
                IllegalStateException.class,
                () ->
                        getHealthPermissionsFlags(
                                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM)));

        assertThrows(
                IllegalStateException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM), false));

        TestUtils.finishMigrationWithShellPermissionIdentity();
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testPermissionApis_withBulkApi_migrationInProgress_apisBlocked() throws Exception {
        assumeTrue(DeviceSupportUtils.isHealthConnectFullySupported());
        TestUtils.startMigrationWithShellPermissionIdentity();

        // Grant permission
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        // Call to clear migration status.
        deleteAllStagedRemoteData();

        // Revoke permission
        TestUtils.startMigrationWithShellPermissionIdentity();

        grantPermissionViaPackageManager(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);

        // getGrantedHealthPermissions
        try {
            assertThat(getGrantedHealthPermissions(DEFAULT_APP_PACKAGE)).isEmpty();
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }

        assertThrows(
                IllegalStateException.class,
                () ->
                        getHealthPermissionsFlags(
                                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM)));

        assertThrows(
                IllegalStateException.class,
                () ->
                        setHealthPermissionsUserFixedFlagValue(
                                DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM), false));

        TestUtils.finishMigrationWithShellPermissionIdentity();
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_multiplePermissions_success() throws Exception {
        List<String> result =
                grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM, WRITE_PERM));

        assertThat(result).containsExactly(READ_PERM, WRITE_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, WRITE_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testGrantHealthPermissions_multiplePermissions_oneInvalid_othersGranted()
            throws Exception {
        List<String> result =
                grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(INVALID_PERM, READ_PERM));

        assertThat(result).containsExactly(READ_PERM);
        assertPermGrantedForApp(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermNotGrantedForApp(DEFAULT_APP_PACKAGE, INVALID_PERM);
    }

    private void grantPermissionViaPackageManager(String packageName, String permName) {
        runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .grantRuntimePermission(packageName, permName, mContext.getUser()),
                Manifest.permission.GRANT_RUNTIME_PERMISSIONS);
    }

    private void revokePermissionViaPackageManager(String packageName, String permName) {
        runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .revokeRuntimePermission(
                                        packageName,
                                        permName,
                                        mContext.getUser(),
                                        /* reason= */ null),
                Manifest.permission.REVOKE_RUNTIME_PERMISSIONS);
    }

    private int getPermissionsFlagsViaPackageManager(String packageName, String permName) {
        return runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .getPermissionFlags(permName, packageName, mContext.getUser()),
                Manifest.permission.GRANT_RUNTIME_PERMISSIONS);
    }

    private void resetPermissionFlags(String packageName, String permName) {
        updatePermissionsFlagsViaPackageManager(packageName, permName, /* flags= */ 0);
    }

    private void updatePermissionsFlagsViaPackageManager(
            String packageName, String permName, int flags) {
        int mask =
                PackageManager.FLAG_PERMISSION_USER_SET
                        | PackageManager.FLAG_PERMISSION_USER_FIXED
                        | PackageManager.FLAG_PERMISSION_AUTO_REVOKED;

        runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .updatePermissionFlags(
                                        permName, packageName, mask, flags, mContext.getUser()),
                Manifest.permission.GRANT_RUNTIME_PERMISSIONS);
    }

    private void clearFlag(String packageName, String permName, int flag) {
        runWithShellPermissionIdentity(
                () ->
                        mContext.getPackageManager()
                                .updatePermissionFlags(
                                        permName, packageName, flag, 0, mContext.getUser()),
                Manifest.permission.GRANT_RUNTIME_PERMISSIONS);
    }

    private void assertPermGrantedForApp(String packageName, String permName) {
        assertThat(mContext.getPackageManager().checkPermission(permName, packageName))
                .isEqualTo(PackageManager.PERMISSION_GRANTED);
    }

    private void assertPermNotGrantedForApp(String packageName, String permName) {
        assertThat(mContext.getPackageManager().checkPermission(permName, packageName))
                .isEqualTo(PackageManager.PERMISSION_DENIED);
    }

    private void grantHealthPermission(String packageName, String permissionName) {
        try {
            runWithShellPermissionIdentity(
                    () -> {
                        mHealthConnectManager.grantHealthPermission(packageName, permissionName);
                    },
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private void grantPermission(String packageName, String permissionName) {
        try {
            runWithShellPermissionIdentity(
                    () -> {
                        mPackageManager.grantRuntimePermission(
                                packageName, permissionName, mContext.getUser());
                    },
                    GRANT_RUNTIME_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private void revokeHealthPermission(String packageName, String permissionName, String reason) {
        try {
            runWithShellPermissionIdentity(
                    () -> {
                        mHealthConnectManager.revokeHealthPermission(
                                packageName, permissionName, reason);
                    },
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private void revokeAllHealthPermissions(String packageName, String reason) {
        try {
            runWithShellPermissionIdentity(
                    () -> {
                        mHealthConnectManager.revokeAllHealthPermissions(packageName, reason);
                    },
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private List<String> getGrantedHealthPermissions(String packageName) {
        try {
            return runWithShellPermissionIdentity(
                    () -> {
                        return mHealthConnectManager.getGrantedHealthPermissions(packageName);
                    },
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private Map<String, Integer> getHealthPermissionsFlags(
            String packageName, List<String> permissions) {
        try {
            return runWithShellPermissionIdentity(
                    () -> mHealthConnectManager.getHealthPermissionsFlags(packageName, permissions),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private void setHealthPermissionsUserFixedFlagValue(
            String packageName, List<String> permissions, boolean value) {
        try {
            runWithShellPermissionIdentity(
                    () ->
                            mHealthConnectManager.setHealthPermissionsUserFixedFlagValue(
                                    packageName, permissions, value),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    private List<String> fetchPriorityOrder(int dataCategory) throws Exception {
        FetchDataOriginsPriorityOrderResponse response =
                callAndGetResponseWithShellPermissionIdentity(
                        (receiver, executor) ->
                                mHealthConnectManager.fetchDataOriginsPriorityOrder(
                                        dataCategory, receiver, executor),
                        MANAGE_HEALTH_DATA_PERMISSION);
        return response.getDataOriginsPriorityOrder().stream()
                .map(DataOrigin::getPackageName)
                .toList();
    }

    private static void assertFlagsSet(int actualFlags, int expectedFlags) {
        assertThat((actualFlags & expectedFlags)).isEqualTo(expectedFlags);
    }

    private static void assertFlagsNotSet(int actualFlags, int expectedFlagsNotSet) {
        assertThat((actualFlags & expectedFlagsNotSet)).isEqualTo(0);
    }
}
