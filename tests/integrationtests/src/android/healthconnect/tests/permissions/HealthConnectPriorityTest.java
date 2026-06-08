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

package android.healthconnect.tests.permissions;

import static android.healthconnect.testing.cts.PermissionUtils.assertPermissionDenied;
import static android.healthconnect.testing.cts.PermissionUtils.assertPermissionGranted;
import static android.healthconnect.testing.cts.PermissionUtils.resetPermissionFlags;
import static android.healthconnect.testing.cts.TestUtils.deleteAllDataFromHealthConnect;
import static android.healthconnect.testing.cts.TestUtils.deleteAllStagedRemoteData;
import static android.healthconnect.testing.cts.TestUtils.updatePriorityWithManageHealthDataPermission;
import static android.healthconnect.testing.integration.IntegrationTestUtils.fetchPriorityOrder;
import static android.healthconnect.testing.integration.IntegrationTestUtils.getGrantedHealthPermissions;
import static android.healthconnect.testing.integration.IntegrationTestUtils.getHealthPermissionsFlags;
import static android.healthconnect.testing.integration.IntegrationTestUtils.grantHealthPermission;
import static android.healthconnect.testing.integration.IntegrationTestUtils.grantHealthPermissions;
import static android.healthconnect.testing.integration.IntegrationTestUtils.revokeAllHealthPermissions;
import static android.healthconnect.testing.integration.IntegrationTestUtils.revokeHealthPermission;
import static android.healthconnect.testing.integration.IntegrationTestUtils.revokeHealthPermissions;
import static android.healthconnect.testing.integration.IntegrationTestUtils.setHealthPermissionsUserFixedFlagValue;

import static com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.health.connect.HealthDataCategory;
import android.health.connect.HealthPermissions;
import android.healthconnect.testing.cts.PermissionUtils;
import android.healthconnect.testing.cts.TestUtils;
import android.healthconnect.testing.shared.AssumptionCheckerRule;
import android.healthconnect.testing.shared.DeviceSupportUtils;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class HealthConnectPriorityTest {
    private static final String DEFAULT_APP_PACKAGE = "android.healthconnect.test.app";
    private static final String READ_PERM = HealthPermissions.READ_ACTIVE_CALORIES_BURNED;
    private static final String WRITE_PERM = HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED;
    private static final String WRITE_PERM_2 = HealthPermissions.WRITE_EXERCISE;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public AssumptionCheckerRule mSupportedHardwareRule =
            new AssumptionCheckerRule(
                    DeviceSupportUtils::areHealthPermissionsAvailable,
                    "Tests should run on supported hardware only.");

    @Before
    public void setUp() throws Exception {
        deleteAllDataFromHealthConnect();

        for (String permission :
                PermissionUtils.getDeclaredHealthPermissions(DEFAULT_APP_PACKAGE)) {
            PermissionUtils.revokeHealthPermission(DEFAULT_APP_PACKAGE, permission);
            resetPermissionFlags(DEFAULT_APP_PACKAGE, permission);
            assertPermissionDenied(DEFAULT_APP_PACKAGE, permission);
        }
    }

    @After
    public void tearDown() throws InterruptedException {
        deleteAllDataFromHealthConnect();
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

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testRevokeHealthPermission_stillHasWritePermission_doesntRemoveFromPriorityOrder()
            throws Exception {
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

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
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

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
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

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
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        List<String> result =
                revokeHealthPermissions(
                        DEFAULT_APP_PACKAGE, List.of(WRITE_PERM, WRITE_PERM_2), null);

        assertThat(result).containsExactly(WRITE_PERM, WRITE_PERM_2);
        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).isEmpty();
    }

    @Test
    public void testRevokeAllHealthPermissions_removesFromPriorityOrder() throws Exception {
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM);
        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, WRITE_PERM_2);

        updatePriorityWithManageHealthDataPermission(
                HealthDataCategory.ACTIVITY, List.of(DEFAULT_APP_PACKAGE));

        revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);

        assertThat(fetchPriorityOrder(HealthDataCategory.ACTIVITY)).isEmpty();
    }

    @Test
    @RequiresFlagsDisabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testPermissionApis_migrationInProgress_apisBlocked() throws Exception {
        TestUtils.startMigrationWithShellPermissionIdentity();

        // Grant permission
        assertPermissionDenied(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionDenied(DEFAULT_APP_PACKAGE, READ_PERM);
        // Call to clear migration status.
        deleteAllStagedRemoteData();

        // Revoke permission
        TestUtils.startMigrationWithShellPermissionIdentity();

        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);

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
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void testPermissionApis_withBulkApi_migrationInProgress_apisBlocked() throws Exception {
        TestUtils.startMigrationWithShellPermissionIdentity();

        // Grant permission
        assertPermissionDenied(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            grantHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM));
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionDenied(DEFAULT_APP_PACKAGE, READ_PERM);
        // Call to clear migration status.
        deleteAllStagedRemoteData();

        // Revoke permission
        TestUtils.startMigrationWithShellPermissionIdentity();

        PermissionUtils.grantHealthPermission(DEFAULT_APP_PACKAGE, READ_PERM);
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeHealthPermissions(DEFAULT_APP_PACKAGE, List.of(READ_PERM), /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
        try {
            revokeAllHealthPermissions(DEFAULT_APP_PACKAGE, /* reason= */ null);
            fail("Expected IllegalStateException for data sync in progress.");
        } catch (IllegalStateException exception) {
            assertNotNull(exception);
        }
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);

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
        assertPermissionGranted(DEFAULT_APP_PACKAGE, READ_PERM);
    }
}
