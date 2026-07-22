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
package android.healthconnect.testing.integration;

import static android.health.connect.HealthPermissions.MANAGE_HEALTH_DATA_PERMISSION;
import static android.health.connect.HealthPermissions.MANAGE_HEALTH_PERMISSIONS;
import static android.healthconnect.testing.cts.HealthConnectReceiver.callAndGetResponseWithShellPermissionIdentity;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static java.util.Objects.requireNonNull;

import android.content.Context;
import android.health.connect.FetchDataOriginsPriorityOrderResponse;
import android.health.connect.HealthConnectManager;
import android.health.connect.datatypes.DataOrigin;

import androidx.test.core.app.ApplicationProvider;

import java.util.List;
import java.util.Map;

/** Helper class able to call hidden HealthConnectManager APIs */
public class IntegrationTestUtils {
    /** Calls {@link HealthConnectManager#grantHealthPermissions} with shell permission identity. */
    public static List<String> grantHealthPermissions(
            String packageName, List<String> permissionNames) {
        try {
            return runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .grantHealthPermissions(packageName, permissionNames),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /**
     * Calls {@link HealthConnectManager#revokeHealthPermissions} with shell permission identity.
     */
    public static List<String> revokeHealthPermissions(
            String packageName, List<String> permissionNames, String reason) {
        try {
            return runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .revokeHealthPermissions(packageName, permissionNames, reason),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            // runWithShellPermissionIdentity wraps and rethrows all exceptions as RuntimeException,
            // but we need the original RuntimeException if there is one.
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Grants a health permission using the privileged HealthConnectManager system API. */
    public static void grantHealthPermission(String packageName, String permissionName) {
        try {
            runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .grantHealthPermission(packageName, permissionName),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Revokes a health permission using the privileged HealthConnectManager system API. */
    public static void revokeHealthPermission(
            String packageName, String permissionName, String reason) {
        try {
            runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .revokeHealthPermission(packageName, permissionName, reason),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Revokes all health permissions using the privileged HealthConnectManager system API. */
    public static void revokeAllHealthPermissions(String packageName, String reason) {
        try {
            runWithShellPermissionIdentity(
                    () -> getHealthConnectManager().revokeAllHealthPermissions(packageName, reason),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Queries granted health permissions using the privileged HealthConnectManager system API. */
    public static List<String> getGrantedHealthPermissions(String packageName) {
        try {
            return runWithShellPermissionIdentity(
                    () -> getHealthConnectManager().getGrantedHealthPermissions(packageName),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Queries health permissions flags using the privileged HealthConnectManager system API. */
    public static Map<String, Integer> getHealthPermissionsFlags(
            String packageName, List<String> permissions) {
        try {
            return runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .getHealthPermissionsFlags(packageName, permissions),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Sets user fixed flag values using the privileged HealthConnectManager system API. */
    public static void setHealthPermissionsUserFixedFlagValue(
            String packageName, List<String> permissions, boolean value) {
        try {
            runWithShellPermissionIdentity(
                    () ->
                            getHealthConnectManager()
                                    .setHealthPermissionsUserFixedFlagValue(
                                            packageName, permissions, value),
                    MANAGE_HEALTH_PERMISSIONS);
        } catch (RuntimeException e) {
            final Throwable cause = e.getCause();
            throw cause instanceof RuntimeException ? (RuntimeException) cause : e;
        }
    }

    /** Fetches data origins priority order with shell permission identity. */
    public static List<String> fetchPriorityOrder(int dataCategory) throws Exception {
        FetchDataOriginsPriorityOrderResponse response =
                callAndGetResponseWithShellPermissionIdentity(
                        (executor, receiver) ->
                                getHealthConnectManager()
                                        .fetchDataOriginsPriorityOrder(
                                                dataCategory, executor, receiver),
                        MANAGE_HEALTH_DATA_PERMISSION);
        return response.getDataOriginsPriorityOrder().stream()
                .map(DataOrigin::getPackageName)
                .toList();
    }

    private static HealthConnectManager getHealthConnectManager() {
        return getHealthConnectManager(ApplicationProvider.getApplicationContext());
    }

    private static HealthConnectManager getHealthConnectManager(Context context) {
        return requireNonNull(context.getSystemService(HealthConnectManager.class));
    }
}
