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

import static android.Manifest.permission.INTERACT_ACROSS_USERS_FULL;
import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED;
import static android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED;
import static android.content.pm.PackageManager.GET_PERMISSIONS;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;
import static android.health.connect.HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND;
import static android.health.connect.HealthPermissions.READ_HEART_RATE;
import static android.health.connect.common.PermissionUtils.getRequestedHealthPermissions;

import static com.android.server.healthconnect.permission.PackageInfoUtils.getPackageInfoUnchecked;

import android.annotation.Hide;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.health.connect.HealthApp;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthPermissions;
import android.health.connect.common.DeviceUtils;
import android.health.connect.common.PermissionUtils;
import android.health.connect.device.SyntheticPackageNameMatcher;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.os.Binder;
import android.os.Build;
import android.os.UserHandle;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Slog;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.healthfitness.flags.Flags;
import com.android.internal.annotations.VisibleForTesting;
import com.android.modules.utils.build.SdkLevel;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.phr.storage.MedicalDataSourceHelper;

import java.time.Instant;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A handler for HealthConnect permission-related logic. */
@Hide
public final class HealthConnectPermissionHelper {
    private static final Period GRANT_TIME_TO_START_ACCESS_DATE_PERIOD = Period.ofDays(30);
    private static final String TAG = "HealthConnectPermissionHelper";
    private static final String UNKNOWN_REASON = "Unknown Reason";

    public static final String OLD_PERMISSIONS_RATIONALE =
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE";
    public static final String OLD_PERMISSIONS_METADATA_KEY = "health_permissions";

    private static final int MASK_PERMISSION_FLAGS =
            PackageManager.FLAG_PERMISSION_USER_SET
                    | PackageManager.FLAG_PERMISSION_USER_FIXED
                    | PackageManager.FLAG_PERMISSION_AUTO_REVOKED;

    private final Context mContext;
    private final PackageManager mPackageManager;
    private final HealthPermissionIntentAppsTracker mPermissionIntentAppsTracker;
    private final FirstGrantTimeManager mFirstGrantTimeManager;
    private final HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    private final AppInfoHelper mAppInfoHelper;
    private final HealthConnectMappings mHealthConnectMappings;
    private final PackageInfoUtils mPackageInfoUtils;
    private final DeviceUtils mDeviceUtils;
    private final MedicalDataSourceHelper mMedicalDataSourceHelper;

    /**
     * Constructs a {@link HealthConnectPermissionHelper}.
     *
     * @param context the service context.
     * @param packageManager a {@link PackageManager} instance.
     * @param permissionIntentTracker a {@link
     *     com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker} instance
     *     that tracks apps allowed to request health permissions.
     */
    public HealthConnectPermissionHelper(
            Context context,
            PackageManager packageManager,
            HealthPermissionIntentAppsTracker permissionIntentTracker,
            FirstGrantTimeManager firstGrantTimeManager,
            HealthDataCategoryPriorityHelper healthDataCategoryPriorityHelper,
            AppInfoHelper appInfoHelper,
            HealthConnectMappings healthConnectMappings,
            PackageInfoUtils packageInfoUtils,
            DeviceUtils deviceUtils,
            MedicalDataSourceHelper medicalDataSourceHelper) {
        mContext = context;
        mPackageManager = packageManager;
        mPermissionIntentAppsTracker = permissionIntentTracker;
        mFirstGrantTimeManager = firstGrantTimeManager;
        mHealthDataCategoryPriorityHelper = healthDataCategoryPriorityHelper;
        mAppInfoHelper = appInfoHelper;
        mHealthConnectMappings = healthConnectMappings;
        mPackageInfoUtils = packageInfoUtils;
        mDeviceUtils = deviceUtils;
        mMedicalDataSourceHelper = medicalDataSourceHelper;
    }

    /**
     * Returns true if the UID group associated with {@code packageName} is fully compliant (i.e.,
     * every package in the group has a rationale intent).
     */
    @VisibleForTesting
    boolean isUidGroupCompliant(String packageName, UserHandle user) {
        return isUidGroupCompliant(packageName, user, Collections.emptySet());
    }

    // TODO(b/520375815): Consolidate this with PermissionUtils.uidHasHealthPermissionsUsageIntent
    // as they serve the same purpose but have slight implementation differences.
    @VisibleForTesting
    boolean isUidGroupCompliant(
            String packageName, UserHandle user, Collection<PackageInfo> packagesWithLegacyIntent) {
        try {
            Integer uid = mPackageInfoUtils.getPackageUid(packageName, user, mContext);
            if (uid == null) {
                if (shouldEnforcePermissionUsageIntentForPackage(packageName, user)) {
                    if (isLegacyPackage(packageName, packagesWithLegacyIntent)) {
                        return true;
                    }
                    return mPermissionIntentAppsTracker.supportsPermissionUsageIntent(
                            packageName, user);
                }
                return true;
            }
            String[] packagesInUid =
                    mPackageInfoUtils.getPackagesForUidNonNull(mContext, user, uid);
            for (String pkg : packagesInUid) {
                // Only enforce if the package is subject to the intent requirement
                // (e.g. any app in its UID group explicitly requests health permissions)
                if (shouldEnforcePermissionUsageIntent(pkg, user)) {
                    if (isLegacyPackage(pkg, packagesWithLegacyIntent)) {
                        continue;
                    }
                    if (!mPermissionIntentAppsTracker.supportsPermissionUsageIntent(pkg, user)) {
                        if (sharesUidWithCompliantSystemApp(pkg, user)) {
                            continue;
                        }
                        return false;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            Slog.e(TAG, "Error checking UID compliance for " + packageName, e);
            return false;
        }
    }

    boolean isLegacyPackage(String packageName, Collection<PackageInfo> packagesWithLegacyIntent) {
        for (PackageInfo info : packagesWithLegacyIntent) {
            if (info.packageName.equals(packageName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * See {@link HealthConnectManager#grantHealthPermission}.
     *
     * <p>NOTE: Once permission grant is successful, the package name will also be appended to the
     * end of the priority list corresponding to {@code permissionName}'s health permission
     * category.
     */
    public void grantHealthPermission(String packageName, String permissionName, UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "grantHealthPermission");
        enforceValidHealthPermission(permissionName);
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        enforceSupportPermissionsUsageIntent(packageName, checkedUser, permissionName);

        final long token = Binder.clearCallingIdentity();
        try {
            if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
                String targetPackageName = getTargetPackageName(packageName, permissionName);
                grantInternal(targetPackageName, permissionName, checkedUser, user);
                if (!targetPackageName.equals(packageName)) {
                    mAppInfoHelper.getOrInsertAppInfoId(packageName);
                }
            } else {
                grantInternal(packageName, permissionName, checkedUser, user);
            }
            addToPriorityListIfRequired(packageName, permissionName, user);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /**
     * See {@link HealthConnectManager#grantHealthPermissions}.
     *
     * <p>NOTE: Once permission grant is successful, the package name will also be appended to the
     * end of the priority list corresponding to the {@code permissionNames}' health permission
     * categories.
     */
    public List<String> grantHealthPermissions(
            String packageName, List<String> permissionNames, UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "grantHealthPermissions");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);

        List<String> result = new ArrayList<>();
        final long token = Binder.clearCallingIdentity();
        try {
            mAppInfoHelper.getOrInsertAppInfoId(packageName);

            Set<Integer> categoriesToAppend = new ArraySet<>();
            for (String permissionName : permissionNames) {
                try {
                    grantHealthPermissionInternal(packageName, permissionName, checkedUser, user);
                    result.add(permissionName);
                    if (mHealthConnectMappings.isWritePermission(permissionName)) {
                        categoriesToAppend.add(
                                mHealthConnectMappings.getHealthDataCategoryForWritePermission(
                                        permissionName));
                    }
                } catch (SecurityException | IllegalArgumentException e) {
                    Slog.e(
                            TAG,
                            "Grant was unsuccessful for permission "
                                    + permissionName
                                    + " to package "
                                    + packageName
                                    + ": "
                                    + e.getMessage());
                }
            }

            for (int category : categoriesToAppend) {
                mHealthDataCategoryPriorityHelper.appendToPriorityList(packageName, category, user);
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return result;
    }

    /** See {@link HealthConnectManager#revokeHealthPermission}. */
    public void revokeHealthPermission(
            String packageName, String permissionName, @Nullable String reason, UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "revokeHealthPermission");
        enforceValidHealthPermission(permissionName);
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);

        final long token = Binder.clearCallingIdentity();
        try {
            if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
                String targetPackageName = getTargetPackageName(packageName, permissionName);
                revokeInternal(
                        mContext, targetPackageName, permissionName, reason, checkedUser, user);
            } else {
                revokeInternal(mContext, packageName, permissionName, reason, checkedUser, user);
            }

            removeFromPriorityListIfRequired(packageName, permissionName, user);

        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private void grantInternal(
            String targetPackageName,
            String permissionName,
            UserHandle checkedUser,
            UserHandle originalUser) {
        mPackageManager.grantRuntimePermission(targetPackageName, permissionName, checkedUser);
        mPackageManager.updatePermissionFlags(
                permissionName,
                targetPackageName,
                MASK_PERMISSION_FLAGS,
                PackageManager.FLAG_PERMISSION_USER_SET,
                checkedUser);

        // If is split permission, automatically grant BODY_SENSORS or BACKGROUND.
        if ((permissionName.equals(READ_HEART_RATE)
                        || permissionName.equals(READ_HEALTH_DATA_IN_BACKGROUND))
                && isAppRequestingPermissionWithOutdatedTargetSdk(
                        targetPackageName,
                        originalUser,
                        toLegacyPermission(permissionName),
                        Build.VERSION_CODES.BAKLAVA)) {
            grantRuntimePermissionAndUpdateFlags(
                    targetPackageName,
                    originalUser,
                    toLegacyPermission(permissionName),
                    PackageManager.FLAG_PERMISSION_USER_SET);
        }
        mAppInfoHelper.getOrInsertAppInfoId(targetPackageName);
    }

    private void revokeInternal(
            Context context,
            String targetPackageName,
            String permissionName,
            @Nullable String reason,
            UserHandle checkedUser,
            UserHandle originalUser) {
        // checkPermission doesn't have a variant that accepts user, get the packageManager for
        // the user.
        Context userContext = context.createContextAsUser(checkedUser, /* flags */ 0);
        boolean isAlreadyDenied =
                userContext.getPackageManager().checkPermission(permissionName, targetPackageName)
                        == PackageManager.PERMISSION_DENIED;
        int permissionFlags =
                mPackageManager.getPermissionFlags(permissionName, targetPackageName, checkedUser);
        if (!isAlreadyDenied) {
            revokeRuntimePermission(targetPackageName, checkedUser, permissionName, reason);
        }

        if (isAlreadyDenied && (permissionFlags & PackageManager.FLAG_PERMISSION_USER_SET) != 0) {
            permissionFlags = permissionFlags | PackageManager.FLAG_PERMISSION_USER_FIXED;
        } else {
            permissionFlags = permissionFlags | PackageManager.FLAG_PERMISSION_USER_SET;
        }
        permissionFlags = permissionFlags & ~PackageManager.FLAG_PERMISSION_AUTO_REVOKED;
        mPackageManager.updatePermissionFlags(
                permissionName,
                targetPackageName,
                MASK_PERMISSION_FLAGS,
                permissionFlags,
                checkedUser);

        // If is from split permission, automatically revoke BODY_SENSORS or BACKGROUND.
        if ((permissionName.equals(READ_HEART_RATE)
                        || permissionName.equals(READ_HEALTH_DATA_IN_BACKGROUND))
                && isAppRequestingPermissionWithOutdatedTargetSdk(
                        targetPackageName,
                        originalUser,
                        toLegacyPermission(permissionName),
                        Build.VERSION_CODES.BAKLAVA)) {
            revokeRuntimePermissionAndUpdateFlags(
                    targetPackageName,
                    originalUser,
                    toLegacyPermission(permissionName),
                    permissionFlags,
                    reason);
        }
    }

    /** See {@link HealthConnectManager#revokeHealthPermissions}. */
    public List<String> revokeHealthPermissions(
            String packageName,
            List<String> permissionNames,
            @Nullable String reason,
            UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "revokeHealthPermissions");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);

        List<String> result = new ArrayList<>();
        final long token = Binder.clearCallingIdentity();
        try {
            Context userContext = mContext.createContextAsUser(checkedUser, /* flags */ 0);
            Set<Integer> categoriesToRemove = new ArraySet<>();
            for (String permissionName : permissionNames) {
                try {
                    revokeHealthPermissionInternal(
                            userContext, packageName, permissionName, reason, checkedUser, user);
                    result.add(permissionName);
                    if (mHealthConnectMappings.isWritePermission(permissionName)) {
                        categoriesToRemove.add(
                                mHealthConnectMappings.getHealthDataCategoryForWritePermission(
                                        permissionName));
                    }
                } catch (SecurityException | IllegalArgumentException e) {
                    Slog.e(
                            TAG,
                            "Revoke was unsuccessful for permission "
                                    + permissionName
                                    + " to package "
                                    + packageName
                                    + ": "
                                    + e.getMessage());
                }
            }

            for (int category : categoriesToRemove) {
                mHealthDataCategoryPriorityHelper.maybeRemoveAppFromPriorityList(
                        packageName, category, user);
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return result;
    }

    /**
     * See {@link HealthConnectManager#revokeAllHealthPermissions}.
     *
     * @return {@code true} if any health permissions were revoked, {@code false} otherwise
     */
    public boolean revokeAllHealthPermissions(
            String packageName, @Nullable String reason, UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "revokeAllHealthPermissions");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        final long token = Binder.clearCallingIdentity();
        try {
            return revokeAllHealthPermissionsUnchecked(packageName, checkedUser, reason);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /** See {@link HealthConnectManager#getGrantedHealthPermissions}. */
    public List<String> getGrantedHealthPermissions(String packageName, UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "getGrantedHealthPermissions");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        final long token = Binder.clearCallingIdentity();
        try {
            return PackageInfoUtils.getGrantedHealthPermissions(mContext, packageName, checkedUser);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /** See {@link HealthConnectManager#getHealthPermissionsFlags(String, List)}. */
    public Map<String, Integer> getHealthPermissionsFlags(
            String packageName, UserHandle user, Collection<String> permissions) {
        enforceManageHealthPermissions(/* message= */ "getHealthPermissionsFlags");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        final long token = Binder.clearCallingIdentity();
        try {
            return getHealthPermissionsFlagsUnchecked(packageName, checkedUser, permissions);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /** See {@link HealthConnectManager#getHealthPermissionsFlags(String, List)}. */
    public int getHealthPermissionFlags(String packageName, UserHandle user, String permission) {
        enforceManageHealthPermissions(/* message= */ "getHealthPermissionFlags");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        final long token = Binder.clearCallingIdentity();
        int flag;
        try {
            String targetPackageName = getTargetPackageName(packageName, permission);
            enforceValidHealthPermissions(targetPackageName, user, List.of(permission));
            flag = mPackageManager.getPermissionFlags(permission, targetPackageName, user);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        return flag;
    }

    /** See {@link HealthConnectManager#setHealthPermissionsUserFixedFlagValue(String, List)}. */
    public void setHealthPermissionsUserFixedFlagValue(
            String packageName, UserHandle user, List<String> permissions, boolean value) {
        enforceManageHealthPermissions(/* message= */ "setHealthPermissionsUserFixedFlagValue");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);
        final long token = Binder.clearCallingIdentity();
        try {
            setHealthPermissionsUserFixedFlagValueUnchecked(
                    packageName, checkedUser, permissions, value);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /**
     * Returns a list of apps that are considered health apps on the system. For wear devices, this
     * will entail apps that request permissions from {@link
     * HealthConnectManager#getSystemHealthPermissions(Context)}, while devices that have Health
     * Connect available will return compatible apps.
     *
     * <p>An app is considered compatible if it meets the following criteria:
     *
     * <ul>
     *   <li>The app declares health-related permissions in its manifest as defined in {@link
     *       HealthConnectManager#getHealthPermissions(Context)}.
     *   <li>The app must have a valid composition of permissions. This filters out apps that only
     *       request "additional" permissions without requesting the underlying data type
     *       permissions they modify (e.g. requesting {@link
     *       HealthPermissions#READ_HEALTH_DATA_IN_BACKGROUND} without requesting any specific data
     *       type READ permission), see {@link #filterValidRequestedHealthPermissions}.
     *   <li>If the app explicitly requests health permissions, it must also support the {@link
     *       android.content.Intent#ACTION_VIEW_PERMISSION_USAGE} intent with the {@link
     *       HealthConnectManager#CATEGORY_HEALTH_PERMISSIONS} category. Apps that only hold health
     *       permissions implicitly as a result of a platform migration (e.g. the body sensors split
     *       permission) are exempted from this requirement until they explicitly request a health
     *       permission.
     *   <li>The app has data in Health Connect.
     * </ul>
     *
     * <p>The returned {@link HealthApp} objects contain metadata such as whether the app is a
     * system app, whether it has already contributed data to Health Connect, and the grant status
     * of its various health permissions (fitness, medical, additional, and legacy).
     *
     * @param user the user for which to return the health apps
     * @return a list of {@link HealthApp} objects representing compatible applications
     */
    @Hide
    public List<HealthApp> getHealthApps(UserHandle user) {
        enforceManageHealthPermissions(/* message= */ "getHealthApps");
        return getHealthAppsWithoutPermissionCheck(user);
    }

    /** Returns all apps that have at least one Health Connect permission. */
    public List<HealthApp> getHealthAppsWithoutPermissionCheck(UserHandle user) {
        List<HealthApp> validPackages = new ArrayList<>();

        final long token = Binder.clearCallingIdentity();
        try {
            boolean onlySupportsSystemHealthPermissions =
                    Flags.deviceUtilsProfileFix()
                            ? mDeviceUtils.areOnlyHealthPermissionsAvailable(mContext)
                            : mDeviceUtils.isWearPermissionsMode(mContext);
            Set<PackageInfo> packagesWithLegacyIntent =
                    onlySupportsSystemHealthPermissions
                            ? Collections.emptySet()
                            : PackageInfoUtils.getPackagesWithLegacyIntent(mContext, user);

            List<PackageInfo> packagesWithPermissions =
                    getPackagesWithPermissions(
                            packagesWithLegacyIntent, onlySupportsSystemHealthPermissions, user);

            Set<Long> appIdsWithPhrData = mMedicalDataSourceHelper.getAllContributorAppInfoIds();
            Set<String> appsWithData =
                    mAppInfoHelper.getPackagesWithRecordTypesOrInIds(appIdsWithPhrData);

            addCompatiblePackages(
                    user,
                    packagesWithPermissions,
                    packagesWithLegacyIntent,
                    appsWithData,
                    onlySupportsSystemHealthPermissions,
                    validPackages);

            // Also add packages that have contributed data to Health Connect but no longer declare
            // permissions nor an intent, or were uninstalled
            addDisconnectedPackagesWithData(appsWithData, validPackages);
        } finally {
            Binder.restoreCallingIdentity(token);
        }

        return validPackages;
    }

    private void addDisconnectedPackagesWithData(
            Collection<String> appsWithData, Collection<HealthApp> validPackages) {
        Set<String> processedPackages =
                validPackages.stream().map(HealthApp::packageName).collect(Collectors.toSet());

        for (String appWithData : appsWithData) {
            if (processedPackages.contains(appWithData)) {
                continue;
            }
            if (SyntheticPackageNameMatcher.matches(appWithData)) {
                continue;
            }

            validPackages.add(
                    new HealthApp(
                            appWithData,
                            false, /* irrelevant for uninstalled apps */
                            /* isHealthDataContributor= */ true,
                            new HealthApp.HealthPermissionStatus(
                                    HealthPermissions.PERMISSION_STATUS_NONE,
                                    HealthPermissions.PERMISSION_STATUS_NONE,
                                    HealthPermissions.PERMISSION_STATUS_NONE,
                                    HealthPermissions.PERMISSION_STATUS_NONE)));
        }
    }

    private void addCompatiblePackages(
            UserHandle user,
            List<PackageInfo> packagesWithPermissions,
            Set<PackageInfo> packagesWithLegacyIntent,
            Collection<String> appsWithData,
            boolean onlySupportsSystemHealthPermissions,
            List<HealthApp> validPackages) {
        Set<String> medicalPermissions = HealthPermissions.getAllMedicalPermissions();
        Set<String> additionalPermissions = HealthPermissions.getAllAdditionalPermissions();
        Map<Integer, Map<String, Integer>> uidToPackageFlags =
                computeUidToPackageFlags(packagesWithPermissions);

        for (PackageInfo packageInfo : packagesWithPermissions) {
            Set<String> validPermissions;
            Map<String, Integer> packageFlags = Collections.emptyMap();
            if (AconfigFlagHelper.isSharedUidSupportEnabled()
                    && packageInfo.applicationInfo != null) {
                // For Shared UID, we use the union of all valid health permissions in the UID
                // group to determine if an app has a valid permissions' composition. This
                // ensures partner apps that inherit access via the shared UID remain visible in
                // the UI for transparency, even if their individual manifest declarations would
                // otherwise be filtered out as invalid.
                validPermissions =
                        PermissionUtils.getValidRequestedHealthPermissionsForUid(
                                mPackageManager,
                                packageInfo.packageName,
                                mContext,
                                /* filterSystemPermissions= */ onlySupportsSystemHealthPermissions);
                packageFlags =
                        uidToPackageFlags.getOrDefault(
                                packageInfo.applicationInfo.uid, Collections.emptyMap());
            } else {
                validPermissions =
                        PermissionUtils.getValidRequestedHealthPermissions(
                                mContext,
                                packageInfo,
                                /* includeImplicit= */ true,
                                /* filterSystemPermissions= */ onlySupportsSystemHealthPermissions);
            }

            boolean isLegacyPackage = isLegacyPackage(packageInfo, packagesWithLegacyIntent);

            // All devices require that the app has at least one valid health permission
            // (excluding legacy apps).
            if (!isLegacyPackage && validPermissions.isEmpty()) {
                continue;
            }


            validPackages.add(
                    getHealthApp(
                            packageInfo,
                            user,
                            validPermissions,
                            medicalPermissions,
                            additionalPermissions,
                            appsWithData.contains(packageInfo.packageName),
                            isLegacyPackage,
                            packageFlags));
        }
    }

    private List<PackageInfo> getPackagesWithPermissions(
            Collection<PackageInfo> packagesWithLegacyIntent,
            boolean onlySupportsSystemHealthPermissions,
            UserHandle user) {
        List<PackageInfo> compatiblePackages;
        if (onlySupportsSystemHealthPermissions) {
            compatiblePackages =
                    mPackageInfoUtils.getPackagesRequestingSystemHealthPermissions(mContext, user);
        } else {
            compatiblePackages =
                    mPackageInfoUtils.getPackagesCompatibleWithHealthConnect(
                            mContext, user, /* includeImplicitPermissions= */ true);

            if (!packagesWithLegacyIntent.isEmpty()) {
                // Add all legacy packages, ensuring there are no duplications for hybrid cases
                // that use both the legacy intent and permission declarations
                compatiblePackages =
                        new ArrayList<>(
                                Stream.concat(
                                                compatiblePackages.stream(),
                                                packagesWithLegacyIntent.stream())
                                        .collect(
                                                Collectors.toMap(
                                                        packageInfo -> packageInfo.packageName,
                                                        packageInfo -> packageInfo,
                                                        (existing, replacement) -> existing))
                                        .values());
            }
        }

        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            // Selective Veto Policy: Hide the entire shared UID group early if it is not fully
            // compliant.
            compatiblePackages =
                    compatiblePackages.stream()
                            .filter(
                                    packageInfo ->
                                            packageInfo.applicationInfo != null
                                                    && isUidGroupCompliant(
                                                            packageInfo.packageName,
                                                            user,
                                                            packagesWithLegacyIntent))
                            .toList();
        } else {
            // Standard Intent Compliance Veto: Filter out non-compliant packages when the shared
            // UID support flag is disabled.
            compatiblePackages =
                    compatiblePackages.stream()
                            .filter(
                                    packageInfo ->
                                            mDeviceUtils.isWearPermissionsMode(mContext)
                                                    || isLegacyPackage(
                                                            packageInfo, packagesWithLegacyIntent)
                                                    || !shouldEnforcePermissionUsageIntent(
                                                            packageInfo.packageName, user)
                                                    || mPermissionIntentAppsTracker
                                                            .supportsPermissionUsageIntent(
                                                                    packageInfo.packageName, user))
                            .toList();
        }

        return compatiblePackages;
    }

    private static boolean isLegacyPackage(
            PackageInfo packageInfo, Collection<PackageInfo> packagesWithLegacyIntent) {
        for (PackageInfo legacyPackage : packagesWithLegacyIntent) {
            if (packageInfo.packageName.equals(legacyPackage.packageName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns whether the app is considered a "split-permission" app (i.e. an app that is only
     * using health permissions as a result of a split-permission auto-migration of the legacy
     * body-sensor permission).
     */
    public boolean isBodySensorSplitPermissionApp(String packageName, UserHandle userHandle) {
        enforceManageHealthPermissions(/* message= */ "isBodySensorSplitPermissionApp");

        if (!SdkLevel.isAtLeastB()) {
            return false;
        }

        PackageInfo packageInfo;
        try {
            packageInfo =
                    getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, be conservative and assume they
            // are explicitly requesting a health permission.
            return false;
        }

        Set<String> requestedHealthPermissions =
                getRequestedHealthPermissions(mContext, packageInfo, /* includeImplicit= */ true);

        if (requestedHealthPermissions.isEmpty()) {
            return false;
        }

        return !isPackageExplicitlyRequestingHealthPermission(
                packageName, userHandle, packageInfo, requestedHealthPermissions);
    }

    /**
     * Returns {@code true} if there is at least one granted permission for the provided {@code
     * packageName}, {@code false} otherwise.
     */
    public boolean hasGrantedHealthPermissions(String packageName, UserHandle user) {
        return !getGrantedHealthPermissions(packageName, user).isEmpty();
    }

    /**
     * Returns the date from which an app can read / write health data. See {@link
     * HealthConnectManager#getHealthDataHistoricalAccessStartDate}
     */
    public Optional<Instant> getHealthDataStartDateAccess(String packageName, UserHandle user)
            throws IllegalArgumentException {
        enforceManageHealthPermissions(/* message= */ "getHealthDataStartDateAccess");
        UserHandle checkedUser = UserHandle.of(handleIncomingUser(user.getIdentifier()));
        enforceValidPackage(packageName, checkedUser);

        return mFirstGrantTimeManager
                .getFirstGrantTime(packageName, checkedUser)
                .map(grantTime -> grantTime.minus(GRANT_TIME_TO_START_ACCESS_DATE_PERIOD))
                .or(Optional::empty);
    }

    /**
     * Same as {@link #getHealthDataStartDateAccess(String, UserHandle)} except this method also
     * throws {@link IllegalAccessException} if health permission is in an incorrect state where
     * first grant time can't be fetched.
     */
    public Instant getHealthDataStartDateAccessOrThrow(String packageName, UserHandle user) {
        Optional<Instant> startDateAccess = getHealthDataStartDateAccess(packageName, user);
        if (startDateAccess.isEmpty()) {
            throwExceptionIncorrectPermissionState();
        }
        return startDateAccess.get();
    }

    /**
     * Returns whether the given package is explicitly requesting health permissions (i.e. not as a
     * result of a split permission platform migration).
     */
    private boolean isPackageExplicitlyRequestingHealthPermission(
            String packageName, UserHandle userHandle) {
        PackageInfo packageInfo;
        try {
            packageInfo =
                    getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, be conservative and assume they
            // are explicitly requesting a health permission.
            return true;
        }

        Set<String> requestedHealthPermissions =
                getRequestedHealthPermissions(mContext, packageInfo, /* includeImplicit= */ true);

        return isPackageExplicitlyRequestingHealthPermission(
                packageName, userHandle, packageInfo, requestedHealthPermissions);
    }

    /**
     * Returns whether the given package is explicitly requesting health permissions (i.e. not as a
     * result of a split permission platform migration).
     */
    private boolean isPackageExplicitlyRequestingHealthPermission(
            String packageName,
            UserHandle userHandle,
            PackageInfo packageInfo,
            Collection<String> requestedHealthPermissions) {
        if (requestedHealthPermissions.isEmpty()) {
            return false;
        }

        if (packageInfo.applicationInfo == null
                || !canPotentiallyBeSplitPermissions(requestedHealthPermissions)) {
            return true;
        }

        // Check the permission flags to see if these permissions are requested
        // as a result of a split-permission due to a platform upgrade.
        Map<String, Integer> permissionFlags;
        try {
            permissionFlags =
                    getHealthPermissionsFlags(packageName, userHandle, requestedHealthPermissions);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, assume it's asking for the health
            // permissions explicitly.
            return true;
        }

        // Permissions that aren't from split permission are explicitly
        // requested by the app.
        int targetSdkVersion = packageInfo.applicationInfo.targetSdkVersion;
        return requestedHealthPermissions.stream()
                .anyMatch(
                        requestedPermission ->
                                !isFromSplitPermission(
                                        permissionFlags.getOrDefault(requestedPermission, 0),
                                        targetSdkVersion));
    }

    /**
     * Returns whether or not the given {@code packageName} has any health permission automatically
     * granted or denied by the system.
     */
    public boolean hasNonUserSensitiveHealthPermission(
            String packageName, UserHandle user, Context context) {
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            // An app in a Shared UID group is considered a "system app" if any health permission
            // granted to the group is non-user-sensitive.
            List<String> aggregatedPermissions =
                    PermissionUtils.getDeclaredHealthPermissionsForUid(
                            mPackageManager, packageName, mContext);
            for (String permission : aggregatedPermissions) {
                int permissionFlag = getHealthPermissionFlags(packageName, user, permission);
                boolean isGranted =
                        mPackageManager.checkPermission(permission, packageName)
                                == PERMISSION_GRANTED;
                if (!isUserSensitive(isGranted, permissionFlag)) {
                    return true;
                }
            }
            return false;
        }

        PackageInfo app;
        try {
            app =
                    getPackageInfoUnchecked(
                            packageName,
                            user,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            context);
        } catch (IllegalArgumentException e) {
            Slog.w(TAG, "Invalid package name " + packageName);
            return false;
        }

        String[] declaredPermissions = app.requestedPermissions;
        int[] packageFlags = app.requestedPermissionsFlags;
        if (declaredPermissions == null || packageFlags == null) {
            return false;
        }

        Set<String> healthPermissions = HealthConnectManager.getHealthPermissions(mContext);
        int permissionCnt = declaredPermissions.length;
        for (int i = 0; i < permissionCnt; i++) {
            int packageFlag = packageFlags[i];
            String permission = declaredPermissions[i];
            if (!healthPermissions.contains(permission)) {
                continue;
            }

            int permissionFlag = getHealthPermissionFlags(packageName, user, permission);
            boolean isPermissionGranted = isPermissionGranted(packageFlag, permissionFlag);

            if (!isUserSensitive(isPermissionGranted, permissionFlag)) {
                // if an app has any non-user-sensitive permission, it's considered a system app
                return true;
            }
        }
        return false;
    }

    private static boolean isPermissionGranted(int packageFlag, int permissionFlag) {
        return (packageFlag & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                && (permissionFlag & PackageManager.FLAG_PERMISSION_REVOKED_COMPAT) == 0;
    }

    private boolean isUserSensitive(boolean isGranted, int permissionFlag) {
        return isGranted
                ? (permissionFlag & FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED) != 0
                : (permissionFlag & FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED) != 0;
    }

    /** Returns the health app object for a given package and user within the defined sets. */
    private HealthApp getHealthApp(
            PackageInfo packageInfo,
            UserHandle user,
            Set<String> validRequestedHealthPermissions,
            Set<String> medicalPermissions,
            Set<String> additionalPermissions,
            boolean hasContributedData,
            boolean hasLegacyPermission,
            Map<String, Integer> packageFlags) {
        int fitnessStatus = HealthPermissions.PERMISSION_STATUS_NONE;
        int medicalStatus = HealthPermissions.PERMISSION_STATUS_NONE;
        int additionalStatus = HealthPermissions.PERMISSION_STATUS_NONE;
        int legacyStatus = HealthPermissions.PERMISSION_STATUS_NONE;

        boolean isSystem = false;

        if (hasLegacyPermission) {
            legacyStatus = HealthPermissions.PERMISSION_STATUS_DECLARED;
        }

        if (!AconfigFlagHelper.isSharedUidSupportEnabled()
                && (packageInfo.requestedPermissions == null
                        || packageInfo.requestedPermissionsFlags == null)) {
            return new HealthApp(
                    packageInfo.packageName,
                    isSystem,
                    hasContributedData,
                    new HealthApp.HealthPermissionStatus(
                            fitnessStatus, medicalStatus, additionalStatus, legacyStatus));
        }

        Map<String, Integer> validPermissionFlags =
                getHealthPermissionsFlagsForFixedSet(
                        packageInfo.packageName, user, validRequestedHealthPermissions);

        Map<String, Integer> packageFlagsToUse = packageFlags;
        if (!AconfigFlagHelper.isSharedUidSupportEnabled()) {
            packageFlagsToUse = new ArrayMap<>();
            if (packageInfo.requestedPermissions != null) {
                for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
                    packageFlagsToUse.put(
                            packageInfo.requestedPermissions[i],
                            packageInfo.requestedPermissionsFlags[i]);
                }
            }
        }

        for (String permission : validRequestedHealthPermissions) {
            int permissionFlag = validPermissionFlags.getOrDefault(permission, 0);
            int packageFlag = packageFlagsToUse.getOrDefault(permission, 0);
            // isPermissionGranted is used for both paths now. For Shared UID, packageFlagsToUse is
            // pre-aggregated upfront across the UID group to avoid slow system checkPermission
            // calls.
            boolean isGranted = isPermissionGranted(packageFlag, permissionFlag);
            isSystem = isSystem || !isUserSensitive(isGranted, permissionFlag);

            if (mHealthConnectMappings.isFitnessPermission(permission)) {
                fitnessStatus = updateStatus(fitnessStatus, isGranted);
            } else if (medicalPermissions.contains(permission)) {
                medicalStatus = updateStatus(medicalStatus, isGranted);
            } else if (additionalPermissions.contains(permission)) {
                additionalStatus = updateStatus(additionalStatus, isGranted);
            }
        }

        return new HealthApp(
                packageInfo.packageName,
                isSystem,
                hasContributedData,
                new HealthApp.HealthPermissionStatus(
                        fitnessStatus, medicalStatus, additionalStatus, legacyStatus));
    }

    private boolean sharesUidWithCompliantSystemApp(String packageName, UserHandle userHandle) {
        Integer uid = mPackageInfoUtils.getPackageUid(packageName, userHandle, mContext);
        if (uid == null) {
            return false;
        }
        String[] packages = mPackageInfoUtils.getPackagesForUidNonNull(mContext, userHandle, uid);
        if (packages.length <= 1) {
            return false;
        }
        PackageManager userPm = mContext.createContextAsUser(userHandle, 0).getPackageManager();
        for (String pkg : packages) {
            if (PermissionUtils.isSystemApp(userPm, pkg)
                    && mPermissionIntentAppsTracker.supportsPermissionUsageIntent(
                            pkg, userHandle)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if we should enforce permission usage intent for this package specifically,
     * without looking at other packages in its shared UID group.
     */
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

        // We only need to enforce the rationale intent if the app is explicitly
        // requesting at least one health permission. If the app isn't
        // requesting any health permissions, or is only requesting them as a
        // result of a split permission platform migration, then we don't need
        // to enforce the rationale intent.
        return isPackageExplicitlyRequestingHealthPermission(packageName, userHandle);
    }

    /** Returns true if we should enforce permission usage intent for this package. */
    public boolean shouldEnforcePermissionUsageIntent(String packageName, UserHandle userHandle) {
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            Integer uid = mPackageInfoUtils.getPackageUid(packageName, userHandle, mContext);
            if (uid != null) {
                String[] packages =
                        mPackageInfoUtils.getPackagesForUidNonNull(mContext, userHandle, uid);
                // If any app in the group explicitly requests a health permission, the entire group
                // is subject to transparency requirements.
                for (String pkg : packages) {
                    if (shouldEnforcePermissionUsageIntentForPackage(pkg, userHandle)) {
                        return true;
                    }
                }
                return false;
            }
        }

        return shouldEnforcePermissionUsageIntentForPackage(packageName, userHandle);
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

        // When flag is enabled, and is requesting split permission, do not enforce
        // permission usage intent on Phone.
        return !isRequestingSplitPermission(packageName, userHandle, permissionName);
    }

    /**
     * Returns true if we should enforce permission usage intent for the given package to be granted
     * the given permission.
     */
    private boolean shouldEnforcePermissionUsageIntent(
            String packageName, UserHandle userHandle, String permissionName) {
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            Integer uid = mPackageInfoUtils.getPackageUid(packageName, userHandle, mContext);
            if (uid != null) {
                String[] packages =
                        mPackageInfoUtils.getPackagesForUidNonNull(mContext, userHandle, uid);
                for (String pkg : packages) {
                    try {
                        PackageInfo info =
                                getPackageInfoUnchecked(
                                        pkg,
                                        userHandle,
                                        PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                                        mContext);
                        if (info.requestedPermissions != null
                                && Arrays.asList(info.requestedPermissions).contains(permissionName)
                                && shouldEnforcePermissionUsageIntentForPackage(
                                        pkg, userHandle, permissionName)) {
                            // Explicitly requested by at least one package in the UID group.
                            return true;
                        }
                    } catch (IllegalArgumentException e) {
                        // Skip missing package
                    }
                }
                return false;
            }
        }

        return shouldEnforcePermissionUsageIntentForPackage(
                packageName, userHandle, permissionName);
    }

    /**
     * Returns true if {@code permissionFlag} indicates the permission is implicit from permission
     * split.
     */
    public static boolean isFromSplitPermission(int permissionFlag, int targetSdk) {
        return (targetSdk >= Build.VERSION_CODES.M)
                ? (permissionFlag & PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED) != 0
                : (permissionFlag & PackageManager.FLAG_PERMISSION_REVIEW_REQUIRED) != 0;
    }

    private void grantHealthPermissionInternal(
            String packageName,
            String permissionName,
            UserHandle checkedUser,
            UserHandle originalUser) {
        enforceValidHealthPermission(permissionName);
        enforceSupportPermissionsUsageIntent(packageName, checkedUser, permissionName);

        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            String targetPackageName = getTargetPackageName(packageName, permissionName);
            grantInternal(targetPackageName, permissionName, checkedUser, originalUser);
        } else {
            grantInternal(packageName, permissionName, checkedUser, originalUser);
        }
    }

    private void revokeHealthPermissionInternal(
            Context context,
            String packageName,
            String permissionName,
            @Nullable String reason,
            UserHandle checkedUser,
            UserHandle originalUser) {
        enforceValidHealthPermission(permissionName);

        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            String targetPackageName = getTargetPackageName(packageName, permissionName);
            revokeInternal(
                    context, targetPackageName, permissionName, reason, checkedUser, originalUser);
        } else {
            revokeInternal(context, packageName, permissionName, reason, checkedUser, originalUser);
        }
    }

    private static boolean canPotentiallyBeSplitPermissions(Collection<String> permissions) {
        return (permissions.size() == 1 && permissions.contains(HealthPermissions.READ_HEART_RATE))
                || (permissions.size() == 2
                        && permissions.contains(HealthPermissions.READ_HEART_RATE)
                        && permissions.contains(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));
    }

    /**
     * Returns true if the app is requesting the given permission as a result of a split-permission
     * platform migration.
     */
    private boolean isRequestingSplitPermission(
            String packageName, UserHandle userHandle, String permissionName) {
        // BODY_SENSORS split permission.
        if (!permissionName.equals(HealthPermissions.READ_HEART_RATE)
                && !permissionName.equals(HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND)) {
            return false;
        }

        PackageInfo packageInfo;
        try {
            packageInfo =
                    getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, default to consider as not containing split
            // permission.
            return false;
        }

        // BODY_SENSORS permission split only applies to apps targeting SDK < B.
        int targetSdkVersion = packageInfo.applicationInfo.targetSdkVersion;
        if (targetSdkVersion >= Build.VERSION_CODES.BAKLAVA) {
            return false;
        }

        // Check the permission flags to see if these permissions are requested
        // as a result of a split-permission due to a platform upgrade.
        List<String> permissionsToCheck = List.of(permissionName);
        Map<String, Integer> permissionFlags;
        try {
            permissionFlags =
                    getHealthPermissionsFlags(packageName, userHandle, permissionsToCheck);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, default to consider as not containing split
            // permission.
            return false;
        }

        // Check if given permission is from a split-permission.
        int permissionFlag = permissionFlags.getOrDefault(permissionName, 0);
        return isFromSplitPermission(permissionFlag, targetSdkVersion);
    }

    /**
     * Returns true if an app declares at least one fitness permission in its manifest. A fitness
     * permission is a permission that is not medical and not additional.
     */
    public boolean isRequestingFitnessPermission(PackageInfo packageInfo) {
        if (packageInfo == null || packageInfo.requestedPermissions == null) {
            return false;
        }

        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            String currentPermission = packageInfo.requestedPermissions[i];
            if (mHealthConnectMappings.isFitnessPermission(currentPermission)) {
                // A health permission that is not medical or additional is a fitness permission
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if an app was granted at least one fitness permission. A fitness permission is a
     * permission that is not medical and not additional.
     */
    public boolean hasGrantedFitnessPermission(PackageInfo packageInfo) {
        List<String> grantedHealthPermissions =
                PackageInfoUtils.getGrantedHealthPermissions(mContext, packageInfo);

        for (String permission : grantedHealthPermissions) {
            if (mHealthConnectMappings.isFitnessPermission(permission)) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return true if {@code packageInfo} has a USER_SET or USER_FIXED fitness permission.
     */
    public boolean hasDeniedFitnessPermission(PackageInfo packageInfo, UserHandle userHandle) {
        if (packageInfo == null || packageInfo.requestedPermissions == null) {
            return false;
        }

        for (int i = 0; i < packageInfo.requestedPermissions.length; i++) {
            String currentPermission = packageInfo.requestedPermissions[i];
            if (mHealthConnectMappings.isFitnessPermission(currentPermission)) {
                boolean isAlreadyDenied =
                        mPackageManager.checkPermission(currentPermission, packageInfo.packageName)
                                == PackageManager.PERMISSION_DENIED;
                int permissionFlags =
                        getHealthPermissionFlags(
                                packageInfo.packageName, userHandle, currentPermission);
                if (isAlreadyDenied
                        && ((permissionFlags & PackageManager.FLAG_PERMISSION_USER_SET) != 0
                                || (permissionFlags & PackageManager.FLAG_PERMISSION_USER_FIXED)
                                        != 0)) {
                    // If the permission is denied and the flags are USER_SET or USER_FIXED,
                    // the permission has been explicitly denied by the user
                    return true;
                }
            }
        }
        return false;
    }

    /** Returns if the app is targeting SDK 35 and requesting the given permission. */
    private boolean isAppRequestingPermissionWithOutdatedTargetSdk(
            String packageName, UserHandle userHandle, String permission, int buildVersion) {
        if (!SdkLevel.isAtLeastB()) {
            return false;
        }

        // Only applies if current build is the same or newer than build version.
        if (Build.VERSION.SDK_INT < buildVersion) {
            return false;
        }

        PackageInfo packageInfo;
        try {
            packageInfo =
                    getPackageInfoUnchecked(
                            packageName,
                            userHandle,
                            PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                            mContext);
        } catch (IllegalArgumentException e) {
            // If the package can't be found, default to consider as not containing split
            // permission.
            return false;
        }

        // If the app is targeting the given build version or newer, then they
        // are not using an outdated target SDK.
        if (packageInfo.applicationInfo.targetSdkVersion >= buildVersion) {
            return false;
        }

        Set<String> requestedPermissions = new ArraySet<>(packageInfo.requestedPermissions);
        return requestedPermissions.contains(permission);
    }

    private void throwExceptionIncorrectPermissionState() {
        throw new IllegalStateException(
                "Incorrect health permission state, likely"
                        + " because the calling application's manifest does not specify handling "
                        + Intent.ACTION_VIEW_PERMISSION_USAGE
                        + " with "
                        + HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS);
    }

    private String getTargetPackageName(String packageName, String permissionName) {
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            return PermissionUtils.getPackageDeclaringPermission(
                    mPackageManager, packageName, permissionName);
        }
        return packageName;
    }

    private void addToPriorityListIfRequired(
            String packageName, String permissionName, UserHandle user) {
        if (mHealthConnectMappings.isWritePermission(permissionName)) {
            mHealthDataCategoryPriorityHelper.appendToPriorityList(
                    packageName,
                    mHealthConnectMappings.getHealthDataCategoryForWritePermission(permissionName),
                    user);
        }
    }

    private void removeFromPriorityListIfRequired(
            String packageName, String permissionName, UserHandle user) {
        if (mHealthConnectMappings.isWritePermission(permissionName)) {
            mHealthDataCategoryPriorityHelper.maybeRemoveAppFromPriorityList(
                    packageName,
                    mHealthConnectMappings.getHealthDataCategoryForWritePermission(permissionName),
                    user);
        }
    }

    private Map<String, Integer> getHealthPermissionsFlagsUnchecked(
            String packageName, UserHandle user, Collection<String> permissions) {
        Map<String, Integer> result = new ArrayMap<>();

        for (String permission : permissions) {
            String targetPackageName = getTargetPackageName(packageName, permission);
            enforceValidHealthPermissions(targetPackageName, user, List.of(permission));
            result.put(
                    permission,
                    mPackageManager.getPermissionFlags(permission, targetPackageName, user));
        }

        return result;
    }

    private Map<String, Integer> getHealthPermissionsFlagsForFixedSet(
            String packageName, UserHandle user, Set<String> validHealthPermissions) {
        Map<String, Integer> result = new ArrayMap<>();

        // Permission flags are synchronized across all packages in a shared UID group.
        for (String permission : validHealthPermissions) {
            String targetPackageName = getTargetPackageName(packageName, permission);
            result.put(
                    permission,
                    mPackageManager.getPermissionFlags(permission, targetPackageName, user));
        }

        return result;
    }

    private void setHealthPermissionsUserFixedFlagValueUnchecked(
            String packageName, UserHandle user, List<String> permissions, boolean value) {
        int flagMask = PackageManager.FLAG_PERMISSION_USER_FIXED;
        int flagValues = value ? PackageManager.FLAG_PERMISSION_USER_FIXED : 0;

        for (String permission : permissions) {
            String targetPackageName = getTargetPackageName(packageName, permission);
            enforceValidHealthPermissions(targetPackageName, user, List.of(permission));
            mPackageManager.updatePermissionFlags(
                    permission, targetPackageName, flagMask, flagValues, user);
        }
    }

    private boolean revokeAllHealthPermissionsUnchecked(
            String packageName, UserHandle user, @Nullable String reason) {
        List<String> grantedHealthPermissions =
                PackageInfoUtils.getGrantedHealthPermissions(mContext, packageName, user);
        for (String perm : grantedHealthPermissions) {
            PermissionInfo permissionInfo;
            try {
                permissionInfo = mPackageManager.getPermissionInfo(perm, 0);
            } catch (PackageManager.NameNotFoundException e) {
                Slog.w(TAG, "Permission " + perm + " not found for package " + packageName);
                continue;
            }
            if ((permissionInfo.getProtection() & PermissionInfo.PROTECTION_MASK_BASE)
                    == PermissionInfo.PROTECTION_NORMAL) {
                continue;
            }
            String targetPackageName = getTargetPackageName(packageName, perm);
            revokeRuntimePermission(targetPackageName, user, perm, reason);
            mPackageManager.updatePermissionFlags(
                    perm,
                    targetPackageName,
                    MASK_PERMISSION_FLAGS,
                    PackageManager.FLAG_PERMISSION_USER_SET,
                    user);
            removeFromPriorityListIfRequired(targetPackageName, perm, user);
        }
        boolean revoked = !grantedHealthPermissions.isEmpty();
        // If for legacy app, automatically deny BODY_SENSORS and BACKGROUND.
        String bodySensorsTargetPackage =
                getTargetPackageName(packageName, android.Manifest.permission.BODY_SENSORS);
        if (isAppRequestingPermissionWithOutdatedTargetSdk(
                bodySensorsTargetPackage,
                user,
                android.Manifest.permission.BODY_SENSORS,
                Build.VERSION_CODES.BAKLAVA)) {
            revoked |=
                    revokeRuntimePermissionAndUpdateFlags(
                            bodySensorsTargetPackage,
                            user,
                            android.Manifest.permission.BODY_SENSORS,
                            PackageManager.FLAG_PERMISSION_USER_SET,
                            reason);
        }
        String bgBodySensorsTargetPackage =
                getTargetPackageName(
                        packageName, android.Manifest.permission.BODY_SENSORS_BACKGROUND);
        if (isAppRequestingPermissionWithOutdatedTargetSdk(
                bgBodySensorsTargetPackage,
                user,
                android.Manifest.permission.BODY_SENSORS_BACKGROUND,
                Build.VERSION_CODES.BAKLAVA)) {
            revoked |=
                    revokeRuntimePermissionAndUpdateFlags(
                            bgBodySensorsTargetPackage,
                            user,
                            android.Manifest.permission.BODY_SENSORS_BACKGROUND,
                            PackageManager.FLAG_PERMISSION_USER_SET,
                            reason);
        }
        return revoked;
    }

    private void revokeRuntimePermission(
            String packageName, UserHandle user, String permission, @Nullable String reason) {
        mPackageManager.revokeRuntimePermission(
                packageName, permission, user, reason == null ? UNKNOWN_REASON : reason);
    }

    private void enforceValidHealthPermission(String permissionName) {
        if (!HealthConnectManager.getHealthPermissions(mContext).contains(permissionName)) {
            throw new IllegalArgumentException("invalid health permission " + permissionName);
        }
    }

    private void enforceValidPackage(String packageName, UserHandle user) {
        getPackageInfoUnchecked(packageName, user, PackageManager.PackageInfoFlags.of(0), mContext);
    }

    private void enforceManageHealthPermissions(String message) {
        mContext.enforceCallingOrSelfPermission(
                HealthPermissions.MANAGE_HEALTH_PERMISSIONS, message);
    }

    private void enforceSupportPermissionsUsageIntent(
            String packageName, UserHandle userHandle, String permission) {
        if (!shouldEnforcePermissionUsageIntent(packageName, userHandle, permission)) {
            return;
        }

        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            Integer uid = mPackageInfoUtils.getPackageUid(packageName, userHandle, mContext);
            String[] packagesInUid =
                    (uid == null)
                            ? new String[] {packageName}
                            : mPackageInfoUtils.getPackagesForUidNonNull(mContext, userHandle, uid);

            for (String pkg : packagesInUid) {
                // Only enforce if the package is subject to the intent requirement
                // (e.g. any app in its UID group explicitly requests the permission)
                if (shouldEnforcePermissionUsageIntent(pkg, userHandle, permission)) {
                    if (!mPermissionIntentAppsTracker.supportsPermissionUsageIntent(
                            pkg, userHandle)) {
                        // Exempt packages that share a UID with a compliant system app.
                        if (sharesUidWithCompliantSystemApp(pkg, userHandle)) {
                            continue;
                        }
                        throw new SecurityException(
                                "Package "
                                        + pkg
                                        + " in shared UID group for "
                                        + packageName
                                        + " lacks a rationale intent.");
                    }
                }
            }
        } else {
            if (!mPermissionIntentAppsTracker.supportsPermissionUsageIntent(
                    packageName, userHandle)) {
                throw new SecurityException(
                        "Package "
                                + packageName
                                + " for "
                                + userHandle.toString()
                                + " doesn't support health permissions usage intent.");
            }
        }
    }

    /**
     * Checks input user id and converts it to positive id if needed, returns converted user id.
     *
     * @throws java.lang.SecurityException if the caller is affecting different users without
     *     holding the {@link INTERACT_ACROSS_USERS_FULL} permission.
     */
    private int handleIncomingUser(int userId) {
        int callingUserId = UserHandle.getUserHandleForUid(Binder.getCallingUid()).getIdentifier();
        if (userId == callingUserId) {
            return userId;
        }

        boolean canInteractAcrossUsersFull =
                mContext.checkCallingOrSelfPermission(INTERACT_ACROSS_USERS_FULL)
                        == PERMISSION_GRANTED;
        if (canInteractAcrossUsersFull) {
            // If the UserHandle.CURRENT has been passed (negative value),
            // convert it to positive userId.
            if (userId == UserHandle.CURRENT.getIdentifier()) {
                return ActivityManager.getCurrentUser();
            }
            return userId;
        }

        throw new SecurityException(
                "Permission denied. Need to run as either the calling user id ("
                        + callingUserId
                        + "), or with "
                        + INTERACT_ACROSS_USERS_FULL
                        + " permission");
    }

    private void enforceValidHealthPermissions(
            String packageName, UserHandle user, Collection<String> permissions) {
        PackageInfo packageInfo =
                getPackageInfoUnchecked(
                        packageName,
                        user,
                        PackageManager.PackageInfoFlags.of(GET_PERMISSIONS),
                        mContext);

        Set<String> requestedPermissions;
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            requestedPermissions =
                    new ArraySet<>(
                            PermissionUtils.getDeclaredHealthPermissionsForUid(
                                    mPackageManager, packageName, mContext));
        } else {
            requestedPermissions =
                    packageInfo.requestedPermissions != null
                            ? new ArraySet<>(packageInfo.requestedPermissions)
                            : new ArraySet<>();
        }

        for (String permission : permissions) {
            if (!requestedPermissions.contains(permission)) {
                throw new IllegalArgumentException(
                        "undeclared permission " + permission + " for package " + packageName);
            }

            enforceValidHealthPermission(permission);
        }
    }

    /** Sync permission granted status and flag between BODY_SENSORS and READ_HEART_RATE. */
    private void grantRuntimePermissionAndUpdateFlags(
            String packageName, UserHandle user, String legacyPermission, int permissionFlags) {
        mPackageManager.grantRuntimePermission(packageName, legacyPermission, user);
        mPackageManager.updatePermissionFlags(
                legacyPermission, packageName, MASK_PERMISSION_FLAGS, permissionFlags, user);
    }

    private Map<Integer, Map<String, Integer>> computeUidToPackageFlags(
            Collection<PackageInfo> compatiblePackages) {
        Map<Integer, Map<String, Integer>> result = new ArrayMap<>();
        if (AconfigFlagHelper.isSharedUidSupportEnabled()) {
            for (PackageInfo info : compatiblePackages) {
                if (info.applicationInfo != null && info.requestedPermissions != null) {
                    int uid = info.applicationInfo.uid;
                    Map<String, Integer> flags = result.computeIfAbsent(uid, k -> new ArrayMap<>());
                    for (int i = 0; i < info.requestedPermissions.length; i++) {
                        String perm = info.requestedPermissions[i];
                        int flag = info.requestedPermissionsFlags[i];
                        flags.merge(perm, flag, (oldVal, newVal) -> oldVal | newVal);
                    }
                }
            }
        }
        return result;
    }

    /** Sync permission denied status and flag between BODY_SENSORS and READ_HEART_RATE. */
    private boolean revokeRuntimePermissionAndUpdateFlags(
            String packageName,
            UserHandle user,
            String legacyPermission,
            int permissionFlags,
            @Nullable String reason) {
        boolean revoked = false;
        if (mPackageManager.checkPermission(legacyPermission, packageName)
                != PackageManager.PERMISSION_DENIED) {
            mPackageManager.revokeRuntimePermission(packageName, legacyPermission, user, reason);
            revoked = true;
        }
        mPackageManager.updatePermissionFlags(
                legacyPermission, packageName, MASK_PERMISSION_FLAGS, permissionFlags, user);
        return revoked;
    }

    /**
     * Returns legacy body sensor permission for split heart rate permission.
     *
     * @throws IllegalArgumentException if {@code permissionName} is neither READ_HEART_RATE nor
     *     READ_HEALTH_DATE_IN_BACKGROUND
     */
    private static String toLegacyPermission(String permissionName)
            throws IllegalArgumentException {
        if (permissionName.equals(READ_HEART_RATE)) {
            return android.Manifest.permission.BODY_SENSORS;
        }
        if (permissionName.equals(READ_HEALTH_DATA_IN_BACKGROUND)) {
            return android.Manifest.permission.BODY_SENSORS_BACKGROUND;
        }
        throw new IllegalArgumentException(
                "toLegacyPermission() encounters unexpected permission "
                        + permissionName
                        + ", should be one of READ_HEART_RATE and READ_HEALTH_DATA_IN_BACKGROUND");
    }

    /**
     * Returns the new, appropriate status based on the {@code previousState} and whether the
     * permission {@code isGranted}.
     */
    @Hide
    @HealthPermissions.PermissionStatus
    private static int updateStatus(
            @HealthPermissions.PermissionStatus int previousState, boolean isGranted) {
        if (isGranted) {
            return HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED;
        } else if (previousState == HealthPermissions.PERMISSION_STATUS_NONE) {
            return HealthPermissions.PERMISSION_STATUS_DECLARED;
        }
        return previousState;
    }
}
