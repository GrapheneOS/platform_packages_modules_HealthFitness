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

package android.healthconnect.testing.cts;

import static android.Manifest.permission.GRANT_RUNTIME_PERMISSIONS;
import static android.Manifest.permission.PACKAGE_USAGE_STATS;
import static android.Manifest.permission.REVOKE_RUNTIME_PERMISSIONS;
import static android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE;
import static android.content.pm.PackageManager.GET_PERMISSIONS;

import static com.android.compatibility.common.util.SystemUtil.eventually;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.base.Preconditions.checkArgument;
import static com.google.common.truth.Truth.assertThat;

import static java.util.Objects.requireNonNull;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.AttributionSource;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.HealthConnectManager;
import android.os.UserHandle;
import android.permission.PermissionManager;
import android.util.Log;

import androidx.test.core.app.ApplicationProvider;

import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.ThrowingSupplier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Utilities for granting and revoking health permissions in CTS and integration tests.
 *
 * <p>Prefer {@link android.healthconnect.testing.cts.testapphelpers.TestAppRule} over direct use of
 * this class, as that ensures that permissions are in a consistent state before and after tests.
 */
public final class PermissionUtils {

    private static final String TAG = PermissionUtils.class.getSimpleName();

    /** Copy of hidden {@link android.health.connect.HealthPermissions#READ_EXERCISE_ROUTE}. */
    public static final String READ_EXERCISE_ROUTE_PERMISSION =
            "android.permission.health.READ_EXERCISE_ROUTE";

    /**
     * Set of normal-level health permissions which cannot be granted, revoked, or have runtime
     * permission flags modified.
     */
    public static final Set<String> NORMAL_HEALTH_PERMISSIONS =
            Set.of("android.permission.health.WRITE_DEVICE_UDI");

    /** Returns valid Health permissions declared in the Manifest of the given package. */
    public static List<String> getDeclaredHealthPermissions(String packageName) {
        return List.copyOf(getHealthPermissionFlags(packageName).keySet());
    }

    /** Returns all Health permissions that are granted to the specified package. */
    public static List<String> getGrantedHealthPermissions(String packageName) {
        ArrayList<String> permissions = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : getHealthPermissionFlags(packageName).entrySet()) {
            if ((entry.getValue() & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                permissions.add(entry.getKey());
            }
        }
        return permissions;
    }

    /** Grants all health permissions to the app specified by {@code packageName}. */
    public static void grantAllHealthPermissions(String packageName) {
        for (Map.Entry<String, Integer> entry : getHealthPermissionFlags(packageName).entrySet()) {
            if ((entry.getValue() & PackageInfo.REQUESTED_PERMISSION_GRANTED) == 0) {
                grantHealthPermission(packageName, entry.getKey());
            }
        }
    }

    private static Map<String, Integer> getHealthPermissionFlags(String packageName) {
        Context context = ApplicationProvider.getApplicationContext();
        PackageManager packageManager = context.getPackageManager();

        PackageInfo packageInfo = getAppPackageInfo(packageManager, packageName);
        String[] requestedPermissions = packageInfo.requestedPermissions;
        int[] requestedPermissionsFlags = packageInfo.requestedPermissionsFlags;

        if (requestedPermissions == null || requestedPermissionsFlags == null) {
            return Map.of();
        }

        HashMap<String, Integer> flags = new HashMap<>();
        for (int i = 0; i < requestedPermissions.length; i++) {
            if (HealthConnectManager.isHealthPermission(context, requestedPermissions[i])
                    && !NORMAL_HEALTH_PERMISSIONS.contains(requestedPermissions[i])) {
                flags.put(requestedPermissions[i], requestedPermissionsFlags[i]);
            }
        }
        return flags;
    }

    private static PackageInfo getAppPackageInfo(
            PackageManager packageManager, String packageName) {
        return runWithShellPermissionIdentity(
                () ->
                        packageManager.getPackageInfo(
                                packageName, PackageManager.PackageInfoFlags.of(GET_PERMISSIONS)));
    }

    /**
     * Grants the specified health permission to the app specified by {@code packageName}.
     *
     * <p>Permissions are granted via {@link PackageManager#grantRuntimePermission}, as {@link
     * HealthConnectManager#grantHealthPermission} is hidden and so can't be used by CTS. Unlike the
     * {@code HealthConnectManager} method, this does not modify any permission flags.
     */
    @SuppressLint("MissingPermission")
    public static void grantHealthPermission(String packageName, String permission) {
        if (NORMAL_HEALTH_PERMISSIONS.contains(permission)) {
            return;
        }
        Context context = ApplicationProvider.getApplicationContext();
        PackageManager packageManager = context.getPackageManager();
        PermissionManager permissionManager =
                requireNonNull(context.getSystemService(PermissionManager.class));
        UserHandle user = context.getUser();

        Log.v(
                TAG,
                "grantHealthPermission(pkg="
                        + packageName
                        + ", permission="
                        + permission
                        + "): user="
                        + user);
        runWithShellPermissionIdentity(
                () -> packageManager.grantRuntimePermission(packageName, permission, user),
                GRANT_RUNTIME_PERMISSIONS);

        // Ensure grant has taken effect before continuing. This avoids a race where attempting to
        // immediately exercise the permission fails, see b/416359503.
        int uid = getPackageUidUnchecked(packageManager, packageName);
        AttributionSource attributionSource =
                new AttributionSource(uid, packageName, /* attributionTag= */ null);
        Log.v(TAG, "checking attributionSource for uid " + uid);
        eventually(
                () ->
                        assertThat(
                                        permissionManager.checkPermissionForPreflight(
                                                permission, attributionSource))
                                .isEqualTo(PermissionManager.PERMISSION_GRANTED));
    }

    /**
     * Grants the specified health permissions to the app specified by {@code packageName}.
     *
     * <p>Permissions are granted via {@link PackageManager#grantRuntimePermission}, as {@link
     * HealthConnectManager#grantHealthPermission} is hidden and so can't be used by CTS. Unlike the
     * {@code HealthConnectManager} method, this does not modify any permission flags.
     */
    public static void grantHealthPermissions(String packageName, Collection<String> permissions) {
        for (String permission : permissions) {
            grantHealthPermission(packageName, permission);
        }
    }

    /**
     * Revokes the specified health permission from the app specified by {@code packageName}.
     *
     * <p>Permissions are revoked via {@link PackageManager#revokeRuntimePermission}, as {@link
     * HealthConnectManager#revokeHealthPermission} is hidden and so can't be used by CTS. Unlike
     * the {@code HealthConnectManager} method, this does not modify any permission flags.
     *
     * <p>If the app is currently running, it will be killed by the system after the revoke and this
     * method blocks until that has happened.
     */
    @SuppressLint("MissingPermission")
    public static void revokeHealthPermission(String packageName, String permission) {
        if (NORMAL_HEALTH_PERMISSIONS.contains(permission)) {
            return;
        }
        revokeHealthPermission(packageName, permission, /* reason= */ "revokeHealthPermission");
    }

    /**
     * Revokes the specified health permission from the app specified by {@code packageName}.
     *
     * <p>Permissions are revoked via {@link PackageManager#revokeRuntimePermission}, as {@link
     * HealthConnectManager#revokeHealthPermission} is hidden and so can't be used by CTS. Unlike
     * the {@code HealthConnectManager} method, this does not modify any permission flags.
     *
     * <p>If the app is currently running, it will be killed by the system after the revoke and this
     * method blocks until that has happened.
     */
    public static void revokeHealthPermission(
            String packageName, String permission, String reason) {
        revokeHealthPermissions(packageName, List.of(permission), reason);
    }

    /**
     * Revokes the specified health permissions from the app specified by {@code packageName}.
     *
     * <p>Permissions are revoked via {@link PackageManager#revokeRuntimePermission}, as {@link
     * HealthConnectManager#revokeHealthPermission} is hidden and so can't be used by CTS. Unlike
     * the {@code HealthConnectManager} method, this does not modify any permission flags.
     *
     * <p>If the app is currently running, it will be killed by the system after the revoke and this
     * method blocks until that has happened. This does not handle the case where many permissions
     * are revoked, which can lead to multiple asynchronous requests for the app to be killed, see
     * b/433587449.
     */
    @SuppressLint("MissingPermission")
    public static void revokeHealthPermissions(
            String packageName, Collection<String> permissions, String reason) {
        Context context = ApplicationProvider.getApplicationContext();
        checkArgument(
                !context.getPackageName().equals(packageName),
                "Can not be called on self, only on other apps");

        List<String> grantedPermissions = getGrantedHealthPermissions(packageName);
        List<String> permissionsToRevoke =
                grantedPermissions.stream().filter(permissions::contains).toList();
        if (permissionsToRevoke.isEmpty()) {
            return;
        }

        PackageManager packageManager = context.getPackageManager();
        UserHandle user = context.getUser();

        for (String permission : permissionsToRevoke) {
            runWithShellPermissionIdentity(
                    () ->
                            packageManager.revokeRuntimePermission(
                                    packageName, permission, user, reason),
                    REVOKE_RUNTIME_PERMISSIONS);
        }

        // Apps are killed following a revoke. Wait for this to ensure that it doesn't interfere
        // with subsequent interactions with the app.
        waitForNoRunningProcesses(packageName);
    }

    /**
     * Revokes all health permissions from the app specified by {@code packageName}.
     *
     * <p>Permissions are revoked via {@link PackageManager#revokeRuntimePermission}, as {@link
     * HealthConnectManager#revokeAllHealthPermissions} is hidden and so can't be used by CTS.
     * Unlike the {@code HealthConnectManager} method, this does not modify any permission flags.
     *
     * <p>If the app is currently running, it will be killed by the system after the revoke and this
     * method blocks until that has happened. This does not handle the case where many permissions
     * are revoked, which can lead to multiple asynchronous requests for the app to be killed, see
     * b/433587449.
     */
    @SuppressLint("MissingPermission")
    public static void revokeAllHealthPermissions(String packageName, String reason) {
        List<String> permissions = getGrantedHealthPermissions(packageName);
        Log.v(
                TAG,
                "revokeAllHealthPermissions(pkg="
                        + packageName
                        + ", reason="
                        + reason
                        + "): previous permissions were "
                        + permissions);
        if (permissions.isEmpty()) {
            return;
        }

        Context context = ApplicationProvider.getApplicationContext();
        PackageManager packageManager = context.getPackageManager();
        UserHandle user = context.getUser();

        Log.d(TAG, "Revoking " + permissions.size() + " for user " + user);
        runWithShellPermissionIdentity(
                () -> {
                    for (String permission : permissions) {
                        packageManager.revokeRuntimePermission(
                                packageName, permission, user, reason);
                    }
                },
                REVOKE_RUNTIME_PERMISSIONS);

        // Apps are killed following a revoke. Wait for this to ensure that it doesn't interfere
        // with subsequent interactions with the app.
        waitForNoRunningProcesses(packageName);
    }

    /** Flags the permission as USER_FIXED for the duration of the supplier. */
    public static <T> T runWithUserFixedPermission(
            String packageName, String permission, ThrowingSupplier<T> supplier) throws Exception {
        SystemUtil.runShellCommand(
                String.format(
                        "pm set-permission-flags --user %d %s %s user-fixed",
                        UserHandle.myUserId(), packageName, permission));
        try {
            return supplier.get();
        } finally {
            SystemUtil.runShellCommand(
                    String.format(
                            "pm clear-permission-flags --user %d %s %s user-fixed",
                            UserHandle.myUserId(), packageName, permission));
        }
    }

    @SuppressLint("MissingPermission")
    private static void waitForNoRunningProcesses(String packageName) {
        Context context = ApplicationProvider.getApplicationContext();
        ActivityManager activityManager =
                requireNonNull(context.getSystemService(ActivityManager.class));

        runWithShellPermissionIdentity(
                () ->
                        eventually(
                                () ->
                                        assertThat(
                                                        activityManager.getPackageImportance(
                                                                packageName))
                                                .isEqualTo(IMPORTANCE_GONE)),
                PACKAGE_USAGE_STATS);
    }

    private static int getPackageUidUnchecked(PackageManager packageManager, String packageName) {
        try {
            return packageManager.getPackageUid(packageName, /* flags= */ 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new RuntimeException(e);
        }
    }

    /** Resets the USER_SET and USER_FIXED permission flags for the given package and permission. */
    public static void resetPermissionFlags(String packageName, String permission) {
        Context context = ApplicationProvider.getApplicationContext();
        PackageManager packageManager = context.getPackageManager();
        int flags =
                PackageManager.FLAG_PERMISSION_USER_SET | PackageManager.FLAG_PERMISSION_USER_FIXED;
        runWithShellPermissionIdentity(
                () ->
                        packageManager.updatePermissionFlags(
                                permission, packageName, flags, 0, context.getUser()),
                GRANT_RUNTIME_PERMISSIONS);
    }

    /** Asserts that the specified permission is granted to the package. */
    public static void assertPermissionGranted(String packageName, String permission) {
        Context context = ApplicationProvider.getApplicationContext();
        assertThat(context.getPackageManager().checkPermission(permission, packageName))
                .isEqualTo(PackageManager.PERMISSION_GRANTED);
    }

    /** Asserts that the specified permission is not granted to the package. */
    public static void assertPermissionDenied(String packageName, String permission) {
        Context context = ApplicationProvider.getApplicationContext();
        assertThat(context.getPackageManager().checkPermission(permission, packageName))
                .isEqualTo(PackageManager.PERMISSION_DENIED);
    }
}
