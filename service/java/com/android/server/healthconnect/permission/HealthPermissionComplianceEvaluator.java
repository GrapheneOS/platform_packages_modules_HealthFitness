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

import static android.content.pm.PackageManager.GET_PERMISSIONS;

import android.annotation.Hide;
import android.annotation.Nullable;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.HealthPermissions;
import android.health.connect.common.PermissionUtils;
import android.os.Binder;
import android.os.Build;
import android.os.UserHandle;
import android.util.Slog;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.modules.utils.build.SdkLevel;

import java.util.Collection;
import java.util.Set;

/**
 * Evaluates permission compliance and intent requirement enforcement for packages, particularly
 * supporting Shared UID groups.
 */
@Hide
public class HealthPermissionComplianceEvaluator {
    private static final String TAG = "HealthPermissionComplianceEvaluator";

    private final Context mContext;
    private final PackageManager mPackageManager;
    private final PackageInfoUtils mPackageInfoUtils;
    private final HealthPermissionIntentAppsTracker mPermissionIntentAppsTracker;

    public HealthPermissionComplianceEvaluator(
            Context context,
            PackageInfoUtils packageInfoUtils,
            HealthPermissionIntentAppsTracker permissionIntentAppsTracker) {
        mContext = context;
        mPackageManager = context.getPackageManager();
        mPackageInfoUtils = packageInfoUtils;
        mPermissionIntentAppsTracker = permissionIntentAppsTracker;
    }

    /**
     * Returns true if the UID group associated with {@code packageName} is fully compliant (i.e.,
     * every package in the group that is subject to the intent requirement has a rationale intent).
     */
    public boolean isUidGroupCompliant(String packageName, UserHandle user) {
        return isUidGroupCompliant(packageName, user, /* permissionName= */ null);
    }

    /**
     * Returns true if the UID group associated with {@code packageName} is compliant for the given
     * {@code permissionName} (i.e., every package in the group that is subject to the intent
     * requirement for this permission has a rationale intent).
     */
    public boolean isUidGroupCompliant(
            String packageName, UserHandle user, @Nullable String permissionName) {
        try {
            String[] packagesInUid = getPackagesForUid(packageName, user);
            return isUidGroupCompliant(packagesInUid, user, permissionName);
        } catch (Exception e) {
            Slog.e(TAG, "Error checking UID compliance for " + packageName, e);
            return false;
        }
    }

    /**
     * Returns true if the UID group associated with {@code packagesInUid} is compliant for the
     * given {@code permissionName}.
     */
    public boolean isUidGroupCompliant(
            String[] packagesInUid, UserHandle user, @Nullable String permissionName) {
        try {
            if (!shouldEnforcePermissionUsageIntentForUidGroup(
                    packagesInUid, user, permissionName)) {
                return true;
            }

            PackageManager userPm = mContext.createContextAsUser(user, 0).getPackageManager();
            for (String pkg : packagesInUid) {
                if (PermissionUtils.isSystemApp(userPm, pkg)
                        && mPermissionIntentAppsTracker.supportsPermissionUsageIntent(pkg, user)) {
                    // One compliant system app is sufficient to exempt the UID group.
                    return true;
                }
            }

            for (String pkg : packagesInUid) {
                // If the group requires enforcement, ALL packages in the group must be compliant.
                if (!mPermissionIntentAppsTracker.supportsPermissionUsageIntent(pkg, user)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            Slog.e(TAG, "Error checking UID compliance internal", e);
            return false;
        }
    }

    /** Returns true if we should enforce permission usage intent for this package. */
    public boolean shouldEnforcePermissionUsageIntent(String packageName, UserHandle userHandle) {
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            String[] packages = getPackagesForUid(packageName, userHandle);
            return shouldEnforcePermissionUsageIntentForUidGroup(
                    packages, userHandle, /* permissionName= */ null);
        }
        return shouldEnforcePermissionUsageIntentForPackage(packageName, userHandle);
    }

    /**
     * Returns whether we should enforce the permission usage intent for the given package and
     * permission.
     */
    public boolean shouldEnforcePermissionUsageIntent(
            String packageName, UserHandle userHandle, @Nullable String permissionName) {
        if (permissionName == null) {
            return shouldEnforcePermissionUsageIntent(packageName, userHandle);
        }
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            String[] packages = getPackagesForUid(packageName, userHandle);
            return shouldEnforcePermissionUsageIntentForUidGroup(
                    packages, userHandle, permissionName);
        }
        return shouldEnforcePermissionUsageIntentForPackage(
                packageName, userHandle, permissionName);
    }

    private boolean shouldEnforcePermissionUsageIntentForUidGroup(
            String[] packagesInUid, UserHandle userHandle, @Nullable String permissionName) {
        for (String pkg : packagesInUid) {
            if (permissionName == null) {
                if (shouldEnforcePermissionUsageIntentForPackage(pkg, userHandle)) {
                    return true;
                }
            } else {
                if (shouldEnforcePermissionUsageIntentForPackage(pkg, userHandle, permissionName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean shouldEnforcePermissionUsageIntentForPackage(
            String packageName, UserHandle userHandle) {
        // When body sensors split permission is not enabled, enforce permission usage intent.
        if (!SdkLevel.isAtLeastB()) {
            return true;
        }
        // The rationale intent is not currently required on Wear devices.
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            return false;
        }
        PackageInfo packageInfo;
        try {
            packageInfo =
                    PackageInfoUtils.getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            return true;
        }
        return shouldEnforcePermissionUsageIntentForPackage(packageInfo, userHandle);
    }

    private boolean shouldEnforcePermissionUsageIntentForPackage(
            PackageInfo packageInfo, UserHandle userHandle) {
        // When body sensors split permission is not enabled, enforce permission usage intent.
        if (!SdkLevel.isAtLeastB()) {
            return true;
        }
        // The rationale intent is not currently required on Wear devices.
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            return false;
        }
        return isPackageExplicitlyRequestingHealthPermission(packageInfo, userHandle);
    }

    /**
     * Returns true if we should enforce permission usage intent for this package specifically, for
     * the given permission, without looking at other packages in its shared UID group.
     */
    private boolean shouldEnforcePermissionUsageIntentForPackage(
            String packageName, UserHandle userHandle, String permissionName) {
        // When body sensors split permission is not enabled, enforce permission usage intent.
        if (!SdkLevel.isAtLeastB()) {
            return true;
        }
        // The rationale intent is not currently required on Wear devices.
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            return false;
        }
        PackageInfo packageInfo;
        try {
            packageInfo =
                    PackageInfoUtils.getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            return true;
        }
        return shouldEnforcePermissionUsageIntentForPackage(
                packageInfo, userHandle, permissionName);
    }

    private boolean shouldEnforcePermissionUsageIntentForPackage(
            PackageInfo packageInfo, UserHandle userHandle, String permissionName) {
        // When body sensors split permission is not enabled, enforce permission usage intent.
        if (!SdkLevel.isAtLeastB()) {
            return true;
        }
        // The rationale intent is not currently required on Wear devices.
        if (mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)) {
            return false;
        }
        if (isRequestingSplitPermission(packageInfo, permissionName, userHandle)) {
            return false;
        }
        return isPackageExplicitlyRequestingHealthPermission(packageInfo, userHandle);
    }

    private boolean isRequestingSplitPermission(
            PackageInfo packageInfo, String permissionName, UserHandle userHandle) {
        if (!permissionName.equals(HealthPermissions.READ_HEART_RATE)
                && !permissionName.equals(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)) {
            return false;
        }

        if (packageInfo == null || packageInfo.applicationInfo == null) {
            return false;
        }

        int targetSdkVersion = packageInfo.applicationInfo.targetSdkVersion;
        if (targetSdkVersion >= Build.VERSION_CODES.BAKLAVA) {
            return false;
        }

        long identityToken = Binder.clearCallingIdentity();
        int permissionFlag = 0;
        try {
            permissionFlag =
                    mPackageManager.getPermissionFlags(
                            permissionName, packageInfo.packageName, userHandle);
        } catch (IllegalArgumentException | SecurityException e) {
            return false;
        } finally {
            Binder.restoreCallingIdentity(identityToken);
        }
        return PermissionUtils.isFromSplitPermission(permissionFlag, targetSdkVersion);
    }

    /** Returns true if the app is a body sensor split permission app. */
    public boolean isBodySensorSplitPermissionApp(String packageName, UserHandle userHandle) {
        if (!SdkLevel.isAtLeastB()) {
            return false;
        }
        PackageInfo packageInfo;
        try {
            packageInfo =
                    PackageInfoUtils.getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (isPackageExplicitlyRequestingHealthPermission(packageInfo, userHandle)) {
            return false;
        }
        Set<String> requestedHealthPermissions =
                PackageInfoUtils.getRequestedHealthPermissions(
                        mContext, packageInfo, /* includeImplicit= */ true);
        return !requestedHealthPermissions.isEmpty();
    }

    /**
     * Returns whether the package is explicitly requesting any health permissions. An app is
     * explicitly requesting if it requests at least one health permission that is not a split
     * permission.
     */
    public boolean isPackageExplicitlyRequestingHealthPermission(
            String packageName, UserHandle user) {
        PackageInfo packageInfo;
        try {
            packageInfo =
                    PackageInfoUtils.getPackageInfoUnchecked(
                            packageName,
                            user,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            return true;
        }
        return isPackageExplicitlyRequestingHealthPermission(packageInfo, user);
    }

    /**
     * Returns if the package explicitly requests health permissions using pre-fetched PackageInfo.
     */
    private boolean isPackageExplicitlyRequestingHealthPermission(
            PackageInfo packageInfo, UserHandle user) {
        Set<String> requestedHealthPermissions =
                PackageInfoUtils.getRequestedHealthPermissions(
                        mContext, packageInfo, /* includeImplicit= */ true);

        if (requestedHealthPermissions.isEmpty()) {
            return false;
        }
        if (packageInfo.applicationInfo == null
                || !canPotentiallyBeSplitPermissions(requestedHealthPermissions)) {
            return true;
        }

        int targetSdkVersion = packageInfo.applicationInfo.targetSdkVersion;
        PackageManager pm = mContext.createContextAsUser(user, 0).getPackageManager();
        long identityToken = Binder.clearCallingIdentity();
        try {
            return requestedHealthPermissions.stream()
                    .anyMatch(
                            requestedPermission -> {
                                int flags = 0;
                                try {
                                    flags =
                                            pm.getPermissionFlags(
                                                    requestedPermission,
                                                    packageInfo.packageName,
                                                    user);
                                } catch (IllegalArgumentException | SecurityException e) {
                                    // If getPermissionFlags fails, default to 0 flags
                                }
                                return !PermissionUtils.isFromSplitPermission(
                                        flags, targetSdkVersion);
                            });
        } finally {
            Binder.restoreCallingIdentity(identityToken);
        }
    }

    private String[] getPackagesForUid(String packageName, UserHandle userHandle) {
        Integer uid = mPackageInfoUtils.getPackageUid(packageName, userHandle, mContext);
        if (uid != null) {
            String[] packages =
                    mPackageInfoUtils.getPackagesForUidNonNull(mContext, userHandle, uid);
            if (packages != null && packages.length > 0) {
                return packages;
            }
        }
        return new String[] {packageName};
    }

    private static boolean canPotentiallyBeSplitPermissions(Collection<String> permissions) {
        return (permissions.size() == 1 && permissions.contains(HealthPermissions.READ_HEART_RATE))
                || (permissions.size() == 2
                        && permissions.contains(HealthPermissions.READ_HEART_RATE)
                        && permissions.contains(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));
    }
}
