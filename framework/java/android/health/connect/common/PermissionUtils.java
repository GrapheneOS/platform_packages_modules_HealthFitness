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

package android.health.connect.common;

import static android.health.connect.HealthPermissions.READ_HEALTH_DATA_HISTORY;
import static android.health.connect.HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND;
import static android.health.connect.HealthPermissions.WRITE_MEDICAL_DATA;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthPermissions;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.util.ArraySet;

import java.util.Objects;
import java.util.Set;

/**
 * Utility class for health permissions.
 *
 * @hide
 */
public final class PermissionUtils {
    private PermissionUtils() {}

    /**
     * Returns a set of health permissions requested by the given package.
     *
     * @param context The context to use for retrieving health permissions.
     * @param packageInfo The PackageInfo of the package.
     * @param includeImplicit Whether to include implicit permissions.
     */
    public static Set<String> getRequestedHealthPermissions(
            Context context, PackageInfo packageInfo, boolean includeImplicit) {
        if (packageInfo.requestedPermissions == null
                || packageInfo.requestedPermissionsFlags == null) {
            return new ArraySet<>();
        }

        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(context);
        Set<String> declaredPermissions = new ArraySet<>();

        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            if (healthPermissions.contains(packageInfo.requestedPermissions[i])
                    && (includeImplicit
                            || isExplicitlyRequested(packageInfo.requestedPermissionsFlags[i]))) {
                declaredPermissions.add(packageInfo.requestedPermissions[i]);
            }
        }

        return declaredPermissions;
    }

    /**
     * Like {@link #getRequestedHealthPermissions} but filters out invalid additional and normal
     * permissions. I.e., all permissions that would not make sense to display in the frontend.
     *
     * <p>See {@link #filterValidRequestedHealthPermissions} for more details on invalid additional
     * permissions.
     *
     * @param context The context to use for retrieving health permissions.
     * @param packageInfo The PackageInfo of the package.
     * @param includeImplicit Whether to include implicit permissions.
     */
    public static Set<String> getValidRequestedHealthPermissions(
            Context context, PackageInfo packageInfo, boolean includeImplicit) {
        Set<String> requestedHealthPermissions =
                getRequestedHealthPermissions(context, packageInfo, includeImplicit);

        HealthConnectMappings mappings = HealthConnectMappings.getInstance();
        Set<String> medicalPermissions = HealthPermissions.getAllMedicalPermissions();
        Set<String> normalPermissions = HealthPermissions.getNormalHealthPermissions();

        return filterValidRequestedHealthPermissions(
                mappings, requestedHealthPermissions, normalPermissions, medicalPermissions);
    }

    /** Returns true if the given package explicitly requests health permissions in its manifest. */
    public static boolean isPackageRequestingHealthPermissions(
            Context context, @NonNull PackageInfo info, boolean includeImplicit) {
        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(context);
        return hasRequestedFromPermissions(info, healthPermissions, includeImplicit);
    }

    /** Returns true if the given package explicitly requests health permissions in its manifest. */
    public static boolean isPackageRequestingHealthPermissions(
            PackageManager packageManager, String packageName, Context context) {
        try {
            PackageInfo info =
                    packageManager.getPackageInfo(
                            packageName,
                            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS));
            return isPackageRequestingHealthPermissions(
                    context, info, /* includeImplicit= */ false);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * Returns true if the given package info requests any of the provided permissions.
     *
     * @hide
     */
    public static boolean hasRequestedFromPermissions(
            @NonNull PackageInfo info, Set<String> permissions, boolean includeImplicit) {
        if (info.requestedPermissions == null || info.requestedPermissionsFlags == null) {
            return false;
        }
        for (int i = 0; i < info.requestedPermissions.length; i++) {
            if (permissions.contains(info.requestedPermissions[i])
                    && (includeImplicit
                            || isExplicitlyRequested(info.requestedPermissionsFlags[i]))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isExplicitlyRequested(int flags) {
        return (flags & PackageInfo.REQUESTED_PERMISSION_IMPLICIT) == 0;
    }

    /**
     * Returns an Intent with action Intent.ACTION_VIEW_PERMISSION_USAGE and category
     * HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS.
     *
     * @param packageName Optional package name to set on the intent.
     */
    public static Intent getHealthPermissionsUsageIntent(@Nullable String packageName) {
        Intent intent = new Intent(Intent.ACTION_VIEW_PERMISSION_USAGE);
        intent.addCategory(HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS);
        if (packageName != null) {
            intent.setPackage(packageName);
        }
        return intent;
    }

    /**
     * Returns true if the given package supports the health permissions usage intent.
     *
     * @param packageManager The PackageManager to use for querying.
     * @param packageName The package name to check.
     * @param flags The flags to use for querying.
     */
    public static boolean hasHealthPermissionsUsageIntent(
            PackageManager packageManager, String packageName, long flags) {
        Intent intent = getHealthPermissionsUsageIntent(packageName);
        return !packageManager
                .queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
                .isEmpty();
    }

    /**
     * Returns true if all packages in the UID group that request health permissions support the
     * health permissions usage intent.
     */
    public static boolean uidHasHealthPermissionsUsageIntent(
            PackageManager packageManager, String packageName, Context context, long flags) {
        String[] packagesInUid = getPackagesWithSharedUid(packageManager, packageName);
        if (packagesInUid == null) {
            return hasHealthPermissionsUsageIntent(packageManager, packageName, flags);
        }

        boolean groupRequestsHealthPermissions = false;
        for (String pkg : packagesInUid) {
            if (isPackageRequestingHealthPermissions(packageManager, pkg, context)) {
                groupRequestsHealthPermissions = true;
                break;
            }
        }

        if (!groupRequestsHealthPermissions) {
            return true;
        }

        for (String pkg : packagesInUid) {
            if (!hasHealthPermissionsUsageIntent(packageManager, pkg, flags)) {
                return false;
            }
        }
        return true;
    }

    /** Returns all packages sharing the same UID as the provided package. */
    @Nullable
    public static String[] getPackagesWithSharedUid(
            PackageManager packageManager, String packageName) {
        try {
            int uid =
                    packageManager.getPackageUid(
                            packageName, PackageManager.PackageInfoFlags.of(0));
            return packageManager.getPackagesForUid(uid);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Returns the union of all health permissions declared by any package in the same UID. */
    public static Set<String> getDeclaredHealthPermissionsForUid(
            PackageManager packageManager, String packageName, Context context) {
        String[] packagesInUid = getPackagesWithSharedUid(packageManager, packageName);
        if (packagesInUid == null) {
            packagesInUid = new String[] {packageName};
        }

        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(context);
        Set<String> allDeclared = new ArraySet<>();

        for (String pkg : packagesInUid) {
            try {
                PackageInfo info =
                        packageManager.getPackageInfo(
                                pkg,
                                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS));
                if (info.requestedPermissions != null) {
                    for (String perm : info.requestedPermissions) {
                        if (healthPermissions.contains(perm)) {
                            allDeclared.add(perm);
                        }
                    }
                }
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
        }
        return allDeclared;
    }

    /**
     * Finds a package within the same UID as the provided package that explicitly declares the
     * given permission in its manifest.
     *
     * @return The name of the declaring package, or the original packageName if no other declarer
     *     is found or an error occurs.
     */
    public static String getPackageDeclaringPermission(
            PackageManager packageManager, String packageName, String permission) {
        String[] packagesInUid = getPackagesWithSharedUid(packageManager, packageName);
        if (packagesInUid == null) {
            return packageName;
        }

        for (String pkg : packagesInUid) {
            try {
                PackageInfo info =
                        packageManager.getPackageInfo(
                                pkg,
                                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS));
                if (info.requestedPermissions != null) {
                    for (String requestedPermission : info.requestedPermissions) {
                        if (requestedPermission.equals(permission)) {
                            return pkg;
                        }
                    }
                }
            } catch (PackageManager.NameNotFoundException e) {
                // Continue to next package
            }
        }
        return packageName;
    }

    /**
     * Filter requested permissions of {@code info} to only contain health permissions, valid
     * additional permissions, and non-user-hidden permissions.
     *
     * <p>READ_HEALTH_DATA_HISTORY is valid if at least one FITNESS READ permission is declared.
     * READ_HEALTH_DATA_IN_BACKGROUND is valid if at least one HEALTH READ permission is declared.
     */
    private static Set<String> filterValidRequestedHealthPermissions(
            HealthConnectMappings healthConnectMappings,
            Set<String> requestedHealthPermissions,
            Set<String> normalPermissions,
            Set<String> medicalPermissions) {
        ArraySet<String> validPermissions = new ArraySet<>();

        boolean atLeastOneFitnessReadDeclared = false;
        boolean atLeastOneMedicalReadDeclared = false;

        for (String requestedPermission : requestedHealthPermissions) {
            if (healthConnectMappings.isReadPermission(requestedPermission)) {
                atLeastOneFitnessReadDeclared = true;
            } else if (!Objects.equals(requestedPermission, WRITE_MEDICAL_DATA)
                    && medicalPermissions.contains(requestedPermission)) {
                atLeastOneMedicalReadDeclared = true;
            }

            if (atLeastOneFitnessReadDeclared && atLeastOneMedicalReadDeclared) {
                break;
            }
        }

        boolean atLeastOneHealthReadDeclared =
                atLeastOneFitnessReadDeclared || atLeastOneMedicalReadDeclared;

        for (String requestedPermission : requestedHealthPermissions) {
            if (requestedPermission.equals(READ_HEALTH_DATA_HISTORY)
                    && !atLeastOneFitnessReadDeclared) continue;
            if (requestedPermission.equals(READ_HEALTH_DATA_IN_BACKGROUND)
                    && !atLeastOneHealthReadDeclared) continue;
            if (normalPermissions.contains(requestedPermission)) continue;

            validPermissions.add(requestedPermission);
        }

        return validPermissions;
    }
}
