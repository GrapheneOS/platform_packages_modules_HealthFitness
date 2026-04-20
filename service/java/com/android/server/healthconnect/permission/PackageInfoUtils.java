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

package com.android.server.healthconnect.permission;

import static android.content.pm.PackageManager.GET_PERMISSIONS;

import static com.android.server.healthconnect.permission.HealthConnectPermissionHelper.OLD_PERMISSIONS_METADATA_KEY;
import static com.android.server.healthconnect.permission.HealthConnectPermissionHelper.OLD_PERMISSIONS_RATIONALE;

import android.annotation.Nullable;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.health.connect.HealthConnectManager;
import android.os.UserHandle;
import android.util.ArraySet;
import android.util.Slog;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Utility class with PackageInfo-related methods for {@link FirstGrantTimeManager}
 *
 * @hide
 */
public final class PackageInfoUtils {
    private static final String TAG = "HCPackageInfoUtils";

    public PackageInfoUtils() {}

    public List<PackageInfo> getPackagesHoldingHealthPermissions(UserHandle user, Context context) {
        // TODO(b/260707328): replace with getPackagesHoldingPermissions
        List<PackageInfo> allInfos =
                getPackageManagerAsUser(context, user)
                        .getInstalledPackages(PackageManager.PackageInfoFlags.of(GET_PERMISSIONS));
        List<PackageInfo> healthAppsInfos = new ArrayList<>();

        for (PackageInfo info : allInfos) {
            if (anyRequestedHealthPermissionGranted(context, info)) {
                healthAppsInfos.add(info);
            }
        }
        return healthAppsInfos;
    }

    /**
     * Returns {@link PackageInfo} for all installed apps that are compatible with Health Connect.
     *
     * <p>Any app that explicitly requests health permissions is assumed to be compatible with
     * Health Connect.
     */
    public List<PackageInfo> getPackagesCompatibleWithHealthConnect(
            Context context, UserHandle user) {
        // Ignore implicit requests resulting from split permissions (eg. legacy apps requesting
        // BODY_SENSORS implicitly requesting READ_HEART_RATE). These can't be used to access
        // Health Connect.
        return getPackagesCompatibleWithHealthConnect(
                context, user, /* includeImplicitPermissions= */ false);
    }

    /**
     * Returns {@link PackageInfo} for all installed apps that are compatible with Health Connect.
     *
     * <p>Any app that requests health permissions is assumed to be compatible with Health Connect.
     *
     * @param includeImplicitPermissions indicates if apps that only have implicit requests for
     *     health permissions should be included.
     */
    public List<PackageInfo> getPackagesCompatibleWithHealthConnect(
            Context context, UserHandle user, boolean includeImplicitPermissions) {
        List<PackageInfo> allInfos =
                getPackageManagerAsUser(context, user)
                        .getInstalledPackages(PackageManager.PackageInfoFlags.of(GET_PERMISSIONS));
        List<PackageInfo> healthAppsInfos = new ArrayList<>();

        for (PackageInfo info : allInfos) {
            if (hasRequestedHealthPermission(context, info, includeImplicitPermissions)) {
                healthAppsInfos.add(info);
            }
        }
        return healthAppsInfos;
    }

    /**
     * Returns {@link PackageInfo} for all installed apps that explicitly request health permissions
     * which are usable outside of Health Connect.
     */
    public List<PackageInfo> getPackagesRequestingSystemHealthPermissions(
            Context context, UserHandle user) {
        List<PackageInfo> allInfos =
                getPackageManagerAsUser(context, user)
                        .getInstalledPackages(PackageManager.PackageInfoFlags.of(GET_PERMISSIONS));

        return allInfos.stream()
                .filter(info -> hasRequestedSystemHealthPermission(context, info))
                .toList();
    }

    /** Wrapper for {@link PackageManager#checkPermission(String, String)}. */
    public int checkPermission(
            Context context, UserHandle user, String permission, String packageName) {
        return getPackageManagerAsUser(context, user).checkPermission(permission, packageName);
    }

    boolean hasGrantedHealthPermissions(String[] packageNames, UserHandle user, Context context) {
        for (String packageName : packageNames) {
            PackageInfo info = getPackageInfoWithPermissionsAsUser(packageName, user, context);
            if (info != null && anyRequestedHealthPermissionGranted(context, info)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    String[] getPackagesForUid(Context context, UserHandle user, int packageUid) {
        return getPackageManagerAsUser(context, user).getPackagesForUid(packageUid);
    }

    String[] getPackagesForUidNonNull(Context context, UserHandle user, int packageUid) {
        String[] packages = getPackagesForUid(context, user, packageUid);
        return packages != null ? packages : new String[] {};
    }

    /**
     * Checks if the given package had any read/write permissions to Health Connect.
     *
     * @param context Context
     * @param packageInfo Package to check
     * @return If the given package is connected to Health Connect.
     */
    private static boolean anyRequestedHealthPermissionGranted(
            Context context, PackageInfo packageInfo) {
        if (packageInfo.requestedPermissions == null) {
            return false;
        }
        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(context);

        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            String currPerm = packageInfo.requestedPermissions[i];
            if (healthPermissions.contains(currPerm)
                    && ((packageInfo.requestedPermissionsFlags[i]
                                    & PackageInfo.REQUESTED_PERMISSION_GRANTED)
                            != 0)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public PackageInfo getPackageInfoWithPermissionsAsUser(
            String packageName, UserHandle user, Context context) {
        try {
            return getPackageManagerAsUser(context, user)
                    .getPackageInfo(
                            packageName, PackageManager.PackageInfoFlags.of(GET_PERMISSIONS));
        } catch (PackageManager.NameNotFoundException e) {
            // App not found.
            Slog.e(TAG, "NameNotFoundException for " + packageName);
            return null;
        }
    }

    @Nullable
    String getSharedUserNameFromUid(int uid, Context context) {
        UserHandle user = UserHandle.getUserHandleForUid(uid);
        PackageManager packageManager = getPackageManagerAsUser(context, user);
        String[] packages = packageManager.getPackagesForUid(uid);
        if (packages == null || packages.length == 0) {
            Slog.e(TAG, "Can't get package names for UID: " + uid);
            return null;
        }
        try {
            PackageInfo info =
                    packageManager.getPackageInfo(
                            packages[0], PackageManager.PackageInfoFlags.of(0));
            return info.sharedUserId;
        } catch (PackageManager.NameNotFoundException e) {
            Slog.e(TAG, "Package " + packages[0] + " not found.");
            return null;
        }
    }

    @Nullable
    Integer getPackageUid(String packageName, UserHandle user, Context context) {
        Integer uid = null;
        try {
            uid =
                    getPackageManagerAsUser(context, user)
                            .getPackageUid(
                                    packageName,
                                    PackageManager.PackageInfoFlags.of(/* flags= */ 0));
        } catch (PackageManager.NameNotFoundException e) {
            Slog.e(TAG, "NameNotFound exception for " + packageName);
        }
        return uid;
    }

    /**
     * Returns the list of health permissions granted to a given package name. It does not check if
     * the given package name is valid.
     */
    public static List<String> getGrantedHealthPermissions(
            Context context, String packageName, UserHandle user) {
        PackageInfo packageInfo =
                getPackageInfoUnchecked(
                        packageName,
                        user,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS),
                        context);

        return getGrantedHealthPermissions(context, packageInfo);
    }

    /** Returns the list of health permissions granted to the given {@link PackageInfo}. */
    public static List<String> getGrantedHealthPermissions(
            Context context, PackageInfo packageInfo) {
        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(context);

        if (packageInfo.requestedPermissions == null) {
            return List.of();
        }

        List<String> grantedHealthPerms = new ArrayList<>(packageInfo.requestedPermissions.length);
        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            String currPerm = packageInfo.requestedPermissions[i];
            if (packageInfo.requestedPermissionsFlags != null
                    && healthPermissions.contains(currPerm)
                    && ((packageInfo.requestedPermissionsFlags[i]
                                    & PackageInfo.REQUESTED_PERMISSION_GRANTED)
                            != 0)) {
                grantedHealthPerms.add(currPerm);
            }
        }
        return grantedHealthPerms;
    }

    /**
     * Returns the list of {@link PackageInfo} for a given package. It does not check if the given
     * package name is valid.
     */
    public static PackageInfo getPackageInfoUnchecked(
            String packageName,
            UserHandle user,
            PackageManager.PackageInfoFlags flags,
            Context context) {
        try {
            return getPackageManagerAsUser(context, user).getPackageInfo(packageName, flags);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalArgumentException("invalid package", e);
        }
    }

    /**
     * Returns the list of requested health permissions for a given package. It does not check if
     * the given package name is valid.
     *
     * @param includeImplicit indicates if apps that only have implicit requests for health
     *     permissions should be included.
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
     * Returns a Collection of packages that have legacy permissions declared, meaning each package
     * has an intent with the legacy androidx rationale and a health_permissions metadata key.
     */
    public static Set<String> getPackagesWithLegacyIntent(Context context, UserHandle user) {
        Intent legacyIntent = new Intent(OLD_PERMISSIONS_RATIONALE);
        List<ResolveInfo> resolveInfos =
                getPackageManagerAsUser(context, user)
                        .queryIntentActivities(legacyIntent, PackageManager.GET_META_DATA);
        Set<String> packages = new ArraySet<>();
        for (ResolveInfo resolveInfo : resolveInfos) {
            if (resolveInfo != null
                    && resolveInfo.activityInfo != null
                    && resolveInfo.activityInfo.metaData != null
                    && resolveInfo.activityInfo.metaData.containsKey(
                            OLD_PERMISSIONS_METADATA_KEY)) {
                packages.add(resolveInfo.activityInfo.packageName);
            }
        }
        return packages;
    }

    private static boolean hasRequestedHealthPermission(
            Context context, PackageInfo packageInfo, boolean includeImplicit) {
        return hasRequestedFromPermissions(
                packageInfo, HealthConnectManager.getHealthPermissions(context), includeImplicit);
    }

    private static boolean hasRequestedSystemHealthPermission(
            Context context, PackageInfo packageInfo) {
        return hasRequestedFromPermissions(
                packageInfo,
                HealthConnectManager.getSystemHealthPermissions(context),
                /* includeImplicit= */ false);
    }

    private static boolean hasRequestedFromPermissions(
            PackageInfo packageInfo, Set<String> permissions, boolean includeImplicit) {
        if (packageInfo == null
                || packageInfo.requestedPermissions == null
                || packageInfo.requestedPermissionsFlags == null) {
            return false;
        }
        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            if (permissions.contains(packageInfo.requestedPermissions[i])
                    && (includeImplicit
                            || isExplicitlyRequested(packageInfo.requestedPermissionsFlags[i]))) {
                return true;
            }
        }
        return false;
    }

    private static PackageManager getPackageManagerAsUser(Context context, UserHandle user) {
        return context.createContextAsUser(user, /* flags */ 0).getPackageManager();
    }

    private static boolean isExplicitlyRequested(int flags) {
        return (flags & PackageInfo.REQUESTED_PERMISSION_IMPLICIT) == 0;
    }

    /**
     * Returns true if the calling package has visibility over the requested package, in this user
     * context.
     *
     * @param callingPackage The calling package name
     * @param requestedPackage The package name that callingPackage wants to get information about
     * @param user The current UserHandle
     * @param context The context
     * @return Whether the callingPackage has visibility over the requestedPackage.
     */
    public boolean hasPackageVisibility(
            String callingPackage, String requestedPackage, UserHandle user, Context context) {
        try {
            return getPackageManagerAsUser(context, user)
                    .canPackageQuery(callingPackage, requestedPackage);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
