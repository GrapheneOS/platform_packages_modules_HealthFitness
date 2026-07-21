/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.server.healthconnect.onboarding.matchmaking;

import static android.content.pm.PackageManager.PERMISSION_DENIED;

import android.annotation.Hide;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.health.connect.DeviceDataProviderInfo;
import android.health.connect.DeviceDataSourceInfo;
import android.health.connect.HealthApp;
import android.health.connect.HealthDataCategory;
import android.health.connect.MatchmakingRequest;
import android.health.connect.common.PermissionUtils;
import android.health.connect.datatypes.DataOrigin;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.SymptomRecord;
import android.health.connect.device.DeviceDataTypeAdvertisement;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.health.connect.internal.datatypes.utils.SymptomTypePermissionMapper;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.server.healthconnect.device.DeviceDataProviderManager;
import com.android.server.healthconnect.permission.HealthConnectPermissionHelper;
import com.android.server.healthconnect.permission.PackageInfoUtils;
import com.android.server.healthconnect.storage.HealthConnectContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Manages the logic for determining and displaying matching data sources for a calling app. */
@Hide
public final class MatchmakingManager {
    private static final String TAG = MatchmakingManager.class.getSimpleName();

    private final HealthConnectPermissionHelper mHealthConnectPermissionHelper;
    private final PackageInfoUtils mPackageInfoUtils;
    private final HealthConnectMappings mHealthConnectMappings;

    @GuardedBy("this")
    private HealthConnectContext mUserContext;

    private final MatchmakingDenialStateManager mMatchmakingDenialStateManager;

    private final DeviceDataProviderManager mDeviceDataProviderManager;

    public MatchmakingManager(
            HealthConnectContext userContext,
            HealthConnectPermissionHelper healthConnectPermissionHelper,
            PackageInfoUtils packageInfoUtils,
            HealthConnectMappings healthConnectMappings,
            MatchmakingDenialStateManager matchmakingDenialStateManager,
            DeviceDataProviderManager deviceDataProviderManager) {
        mUserContext = userContext;
        mHealthConnectPermissionHelper = healthConnectPermissionHelper;
        mPackageInfoUtils = packageInfoUtils;
        mHealthConnectMappings = healthConnectMappings;
        mMatchmakingDenialStateManager = matchmakingDenialStateManager;
        mDeviceDataProviderManager = deviceDataProviderManager;
    }

    /** Setup MatchingAppsManager for the given user. */
    public synchronized void setupForUser(HealthConnectContext userContext) {
        mUserContext = userContext;
    }

    /**
     * Returns all matching applications and their matching permissions for a given package name
     * based on: its granted read permissions, a set of specified record types, a set of data
     * sources to include or a set of data sources to exclude.
     *
     * <p>Returns an empty map if matchmaking is paused for the package.
     *
     * @param recordTypes A {@link Set} of {@link Class} objects extending {@link
     *     android.health.connect.datatypes.Record}, representing the specific types of health
     *     records to consider. If this set is empty, all granted read permissions for the package
     *     are considered.
     * @param packageName The name of the package for which to check if matching applications should
     *     be shown.
     * @param includeDataSources A {@link Set} of {@link DataOrigin} objects to limit the
     *     matchmaking to. Matchmaking will only consider data sources from this list. Cannot be set
     *     at the same time as excludeDataSources.
     * @param excludeDataSources A {@link Set} of {@link DataOrigin} objects to exclude from
     *     matchmaking. Matching data sources included in this list will not be shown. Cannot be set
     *     at the same time as includeDataSources.
     */
    public Map<String, Set<String>> fetchMatchingApps(
            Set<Class<? extends Record>> recordTypes,
            String packageName,
            Set<DataOrigin> includeDataSources,
            Set<DataOrigin> excludeDataSources,
            @MatchmakingRequest.MatchmakingMode int matchmakingMode) {

        if (!includeDataSources.isEmpty() && !excludeDataSources.isEmpty()) {
            throw new IllegalArgumentException(
                    "Cannot set both includeDataSources and excludeDataSources");
        }
        // filter include/exclude based on visibility
        Set<DataOrigin> includeDataSourcesFiltered =
                filterDataSourceByVisibility(includeDataSources, packageName);
        Set<DataOrigin> excludeDataSourcesFiltered =
                filterDataSourceByVisibility(excludeDataSources, packageName);

        synchronized (this) {
            Set<String> permissions =
                    getPermissionsToMatch(recordTypes, packageName, matchmakingMode);
            if (permissions.isEmpty()) {
                return Map.of();
            }
            return getAllAvailableApps(
                    permissions,
                    packageName,
                    includeDataSourcesFiltered,
                    excludeDataSourcesFiltered);
        }
    }

    /**
     * Returns all matching applications for a given package name based on its granted permissions
     * and a set of specified record types.
     */
    public Map<String, Set<String>> fetchMatchingApps(
            Set<Class<? extends Record>> recordTypes, String packageName) {
        return fetchMatchingApps(
                recordTypes,
                packageName,
                Set.of(),
                Set.of(),
                MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_WRITERS);
    }

    /**
     * Returns all matching devices and their matching permissions (configs) for a given package
     * name based on: its granted read permissions, a set of specified record types, a set of data
     * sources to include or a set of data sources to exclude.
     *
     * <p>Returns an empty map if matchmaking is paused for the device.
     *
     * @param recordTypes A {@link Set} of {@link Class} objects extending {@link
     *     android.health.connect.datatypes.Record}, representing the specific types of health
     *     records to consider. If this set is empty, all granted read permissions for the package
     *     are considered.
     * @param packageName The name of the package for which to check if matching applications should
     *     be shown.
     * @param includeDataSources A {@link Set} of {@link DataOrigin} objects to limit the
     *     matchmaking to. Matchmaking will only consider data sources from this list. Cannot be set
     *     at the same time as excludeDataSources.
     * @param excludeDataSources A {@link Set} of {@link DataOrigin} objects to exclude from
     *     matchmaking. Matching data sources included in this list will not be shown. Cannot be set
     *     at the same time as includeDataSources.
     */
    public Map<String, Set<String>> fetchMatchingDevices(
            Set<Class<? extends Record>> recordTypes,
            String packageName,
            Set<DataOrigin> includeDataSources,
            Set<DataOrigin> excludeDataSources) {
        if (!includeDataSources.isEmpty() && !excludeDataSources.isEmpty()) {
            throw new IllegalArgumentException(
                    "Cannot set both includeDataSources and excludeDataSources");
        }
        synchronized (this) {
            Set<String> writePermissions =
                    getPermissionsToMatch(
                            recordTypes,
                            packageName,
                            MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_WRITERS);
            if (writePermissions.isEmpty()) {
                return Map.of();
            }
            if (!AconfigFlagHelper.isDeviceDataProvidersEnabled()) {
                return Map.of();
            }
            boolean recordTypesExplicitlyRequested = !recordTypes.isEmpty();
            return getAllAvailableWritingDevicesMap(
                    writePermissions,
                    packageName,
                    includeDataSources,
                    excludeDataSources,
                    recordTypesExplicitlyRequested);
        }
    }

    /** Increments the denial counter for the given package and permissions. */
    public void recordMatchmakingDenial(
            String callingPackageName, Map<String, List<String>> deniedApps) {
        for (Map.Entry<String, List<String>> entry : deniedApps.entrySet()) {
            String matchingPackageName = entry.getKey();
            List<String> permissions = entry.getValue();
            Set<Integer> categories =
                    AconfigFlagHelper.isMatchmakingReadsEnabled()
                            ? getUniqueCategories(permissions)
                            : getUniqueWriteCategories(permissions);
            for (int category : categories) {
                mMatchmakingDenialStateManager.recordMatchmakingDenial(
                        callingPackageName, matchingPackageName, category);
            }
        }
    }

    private Set<Integer> getUniqueWriteCategories(Collection<String> permissions) {
        return permissions.stream()
                .distinct()
                .filter(mHealthConnectMappings::isWritePermission)
                .map(mHealthConnectMappings::getHealthDataCategoryForWritePermission)
                .filter(category -> category != HealthDataCategory.UNKNOWN)
                .collect(Collectors.toSet());
    }

    private Set<Integer> getUniqueCategories(Collection<String> permissions) {
        return permissions.stream()
                .distinct()
                .map(mHealthConnectMappings::getHealthDataCategoryForPermission)
                .filter(category -> category != HealthDataCategory.UNKNOWN)
                .collect(Collectors.toSet());
    }

    private Set<String> getPermissionsToMatch(
            Set<Class<? extends Record>> recordTypes,
            String packageName,
            @MatchmakingRequest.MatchmakingMode int matchmakingMode) {
        Set<String> callerPermissions =
                getCallerPermissionsToMatch(recordTypes, packageName, matchmakingMode);
        return mapPermissions(callerPermissions, matchmakingMode);
    }

    private Set<String> getCallerPermissionsToMatch(
            Set<Class<? extends Record>> recordTypes,
            String packageName,
            @MatchmakingRequest.MatchmakingMode int matchmakingMode) {
        boolean isRead = matchmakingMode == MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_WRITERS;

        if (!isRead) {
            // TODO(b/536779426): Support granular symptom types for Matchmaking Reads
            return getGrantedDevicePermissions(recordTypes, packageName);
        }

        Set<String> permissionsFilter =
                recordTypes.stream()
                        .map(mHealthConnectMappings::getRecordType)
                        .flatMap(
                                recordType ->
                                        mHealthConnectMappings
                                                .getHealthPermissionCategoriesForRecordType(
                                                        recordType)
                                                .stream())
                        .map(mHealthConnectMappings::getHealthReadPermission)
                        .collect(Collectors.toSet());

        return getGrantedPermissions(permissionsFilter, packageName, /* isRead= */ true);
    }

    private synchronized Set<String> getGrantedDevicePermissions(
            Set<Class<? extends Record>> recordTypes, String ddpPackageName) {
        List<DeviceDataProviderInfo> allCallerProviderInfos =
                mDeviceDataProviderManager.getDeviceDataProviderInfos(ddpPackageName);

        Set<String> aggregatedWritePermissions = new HashSet<>();

        for (DeviceDataProviderInfo specificAdInfo : allCallerProviderInfos) {
            Set<DeviceDataTypeAdvertisement> typeAds =
                    specificAdInfo.getDeviceDataTypeAdvertisements();
            for (DeviceDataTypeAdvertisement typeAd : typeAds) {
                if (!typeAd.isUserEnabled()) {
                    continue;
                }

                Class<? extends Record> dataType = typeAd.getDataType();
                if (!recordTypes.isEmpty() && !recordTypes.contains(dataType)) {
                    continue;
                }

                aggregatedWritePermissions.addAll(getWritePermissionsForAdvertisement(typeAd));
            }
        }

        return aggregatedWritePermissions;
    }

    private synchronized Set<String> getGrantedPermissions(
            Set<String> permissionFilter, String packageName, boolean isRead) {
        return mHealthConnectPermissionHelper
                .getGrantedHealthPermissions(packageName, mUserContext.getUser())
                .stream()
                .filter(
                        permission ->
                                isRead
                                        ? mHealthConnectMappings.isReadPermission(permission)
                                        : mHealthConnectMappings.isWritePermission(permission))
                .filter(
                        permission ->
                                permissionFilter.isEmpty() || permissionFilter.contains(permission))
                .collect(Collectors.toSet());
    }

    private Set<String> getWritePermissionsForAdvertisement(DeviceDataTypeAdvertisement ad) {
        if (ad.getDataType().equals(SymptomRecord.class)) {
            return Set.of(SymptomTypePermissionMapper.getWritePermission(ad.getSymptomType()));
        } else {
            return getWritePermissionsFromRecordTypes(Set.of(ad.getDataType()));
        }
    }

    private Set<String> mapPermissions(
            Set<String> permissions, @MatchmakingRequest.MatchmakingMode int matchmakingMode) {
        boolean mapToRead = matchmakingMode == MatchmakingRequest.MATCHMAKING_MODE_DISCOVER_READERS;
        return permissions.stream()
                .map(
                        permission ->
                                mapToRead
                                        ? mHealthConnectMappings
                                                .getReadPermissionForWritePermission(permission)
                                        : mHealthConnectMappings
                                                .getWritePermissionForReadPermission(permission))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private Set<DataOrigin> filterDataSourceByVisibility(
            Set<DataOrigin> dataSourceList, String callerPackageName) {
        return dataSourceList.stream()
                .filter(
                        dataOrigin ->
                                mPackageInfoUtils.hasPackageVisibility(
                                        callerPackageName,
                                        dataOrigin.getPackageName(),
                                        mUserContext.getUser(),
                                        mUserContext))
                .collect(Collectors.toSet());
    }

    /**
     * Retrieves a {@link Map} of all available apps and their grantable permissions that match the
     * matchmaking criteria.
     *
     * @param permissions A {@link Set} of permissions ({@link String}) for which to check matches
     * @param callerPackageName The calling app package name
     * @param includeDataSources A filtered {@link Set} of {@link DataOrigin} to include in the
     *     matchmaking checks, that the {@code callerPackageName} has visibility over.
     * @param excludeDataSources A filtered {@link Set} of {@link DataOrigin} to exclude from the
     *     matchmaking checks, that the {@code callerPackageName} has visibility over. {@code
     *     includeDataSources} and {@code excludeDataSources} cannot both be set simultaneously.
     * @return A {@link Map} where keys are the package names of available apps, and values are a
     *     {@link Set} of their grantable permissions.
     */
    private synchronized Map<String, Set<String>> getAllAvailableApps(
            Set<String> permissions,
            String callerPackageName,
            Set<DataOrigin> includeDataSources,
            Set<DataOrigin> excludeDataSources) {
        if (permissions.isEmpty()) {
            return Map.of();
        }

        List<String> callerUidPackagesList =
                AconfigFlagHelper.isSharedUidSupportEnabled()
                        ? Arrays.asList(
                                PermissionUtils.getPackagesWithSharedUid(
                                        mUserContext.getPackageManager(), callerPackageName))
                        : List.of(callerPackageName);

        return getCompatibleApps(permissions).stream()
                .filter(packageInfo -> !callerUidPackagesList.contains(packageInfo.packageName))
                .filter(includeExcludeFilter(includeDataSources, excludeDataSources))
                .map(
                        packageInfo -> {
                            Set<String> unpausedPermissions =
                                    getUnpausedPermissions(
                                            permissions,
                                            callerPackageName,
                                            packageInfo.packageName);
                            if (unpausedPermissions.isEmpty()) {
                                return Map.entry(packageInfo.packageName, Set.<String>of());
                            }
                            Set<String> grantablePermissions =
                                    allGrantablePermissions(unpausedPermissions, packageInfo);
                            return Map.entry(packageInfo.packageName, grantablePermissions);
                        })
                .filter(entry -> !entry.getValue().isEmpty())
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private boolean dataSourceListContains(Set<DataOrigin> dataSourceList, DataOrigin dataOrigin) {
        return dataSourceList.contains(dataOrigin);
    }

    private boolean dataSourceListContains(Set<DataOrigin> dataSourceList, String packageName) {
        return dataSourceList.stream()
                .map(origin -> origin.getPackageName())
                .collect(Collectors.toSet())
                .contains(packageName);
    }

    private Predicate<PackageInfo> includeExcludeFilter(
            Set<DataOrigin> includeDataSources, Set<DataOrigin> excludeDataSources) {
        return packageInfo -> {
            if (includeDataSources.isEmpty() && excludeDataSources.isEmpty()) {
                // With no include/exclude filters set we consider all packages
                return true;
            } else if (includeDataSources.isEmpty()) {
                return !dataSourceListContains(excludeDataSources, packageInfo.packageName);
            } else { // if (excludeDataSources.isEmpty())
                return dataSourceListContains(includeDataSources, packageInfo.packageName);
            }
        };
    }

    private Predicate<DeviceDataSourceInfo> includeExcludeFilterForDevices(
            Set<DataOrigin> includeDataSources, Set<DataOrigin> excludeDataSources) {
        return deviceDataSourceInfo -> {
            if (includeDataSources.isEmpty() && excludeDataSources.isEmpty()) {
                // With no include/exclude filters set we consider all packages
                return true;
            } else if (includeDataSources.isEmpty()) {
                return !dataSourceListContains(
                        excludeDataSources, deviceDataSourceInfo.getDeviceDataOrigin());
            } else { // if (excludeDataSources.isEmpty())
                return dataSourceListContains(
                        includeDataSources, deviceDataSourceInfo.getDeviceDataOrigin());
            }
        };
    }

    /**
     * Retrieves a {@link Map} of all available writing devices and their associated Device Data
     * Providers' configs that match the matchmaking criteria.
     *
     * @param writePermissions A {@link Set} of write permissions({@link String}) for which to check
     *     matches
     * @param callerPackageName The calling app package name
     * @param includeDataSources A filtered {@link Set} of {@link DataOrigin} to include in the
     *     matchmaking checks.
     * @param excludeDataSources A filtered {@link Set} of {@link DataOrigin} to exclude from the
     *     matchmaking checks. {@code includeDataSources} and {@code excludeDataSources} cannot both
     *     be set simultaneously.
     * @return A {@link Map} where keys are device package names ({@link String}) derived from
     *     {@link DeviceDataSourceInfo.DataOrigin#getPackageName()}, and values are a {@link Set} of
     *     matching write permissions ({@link String}), representing the union of all matching DDP
     *     write permissions for that device.
     */
    private synchronized Map<String, Set<String>> getAllAvailableWritingDevicesMap(
            Set<String> writePermissions,
            String callerPackageName,
            Set<DataOrigin> includeDataSources,
            Set<DataOrigin> excludeDataSources,
            boolean recordTypesExplicitlyRequested) {
        if (writePermissions.isEmpty()) {
            return Map.of();
        }

        List<DeviceDataSourceInfo> deviceInfos =
                mDeviceDataProviderManager.getDeviceDataSourceInfos();

        if (deviceInfos.isEmpty()) {
            return Map.of();
        }

        return deviceInfos.stream()
                .filter(includeExcludeFilterForDevices(includeDataSources, excludeDataSources))
                .map(
                        deviceDataSourceInfo -> {
                            Set<String> writePermissionsForDevice =
                                    getMatchingWritePermissionsForDevice(
                                            deviceDataSourceInfo,
                                            writePermissions,
                                            recordTypesExplicitlyRequested);

                            Set<String> unpausedWritePermissionsForDevice =
                                    getUnpausedPermissionsForDevice(
                                            writePermissionsForDevice,
                                            callerPackageName,
                                            deviceDataSourceInfo);

                            return Map.entry(
                                    deviceDataSourceInfo.getDeviceDataOrigin().getPackageName(),
                                    unpausedWritePermissionsForDevice);
                        })
                .filter(entry -> !entry.getValue().isEmpty())
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Examines all available Device Data Providers (DDPs) for an unpaused device and aggregates a
     * {@link Set} of all write configs ({@link String}) that match the request.
     *
     * @param deviceDataSourceInfo The {@link DeviceDataSourceInfo} for the device.
     * @param writePermissions A {@link Set} of requested write permissions ({@link String}).
     * @param recordTypesExplicitlyRequested A boolean representing whether the record types were
     *     explicitly requested for Matchmaking, or whether Matchmaking was launched with an empty,
     *     catch-all set of records
     * @return The union of all matching write config ({@link String}) across all DDPs associated
     *     with this device.
     */
    private Set<String> getMatchingWritePermissionsForDevice(
            DeviceDataSourceInfo deviceDataSourceInfo,
            Set<String> writePermissions,
            boolean recordTypesExplicitlyRequested) {

        return deviceDataSourceInfo.getDeviceDataProviderInfos().stream()
                .flatMap(
                        deviceDataProviderInfo ->
                                getMatchingWritePermissionsForDDP(
                                        deviceDataProviderInfo,
                                        writePermissions,
                                        recordTypesExplicitlyRequested)
                                        .stream())
                .collect(Collectors.toSet());
    }

    private Set<String> getMatchingWritePermissionsForDDP(
            DeviceDataProviderInfo ddp,
            Set<String> requestedWritePermissions,
            boolean recordTypesExplicitlyRequested) {
        // Partition the advertisements to symptom and non-symptom
        Map<Boolean, List<DeviceDataTypeAdvertisement>> partitionedAds =
                ddp.getDeviceDataTypeAdvertisements().stream()
                        .filter(Predicate.not(DeviceDataTypeAdvertisement::isUserEnabled))
                        // Do not match this advertisement if this record type was not specifically
                        // requested
                        .filter(
                                deviceAdv -> {
                                    if (!recordTypesExplicitlyRequested) {
                                        return deviceAdv.isVisibleByDefaultInMatchmaking();
                                    }
                                    return true;
                                })
                        .collect(
                                Collectors.partitioningBy(
                                        ad -> ad.getDataType().equals(SymptomRecord.class)));

        // Process non-symptoms
        Set<Class<? extends Record>> nonSymptomClasses =
                partitionedAds.getOrDefault(false, List.of()).stream()
                        .map(DeviceDataTypeAdvertisement::getDataType)
                        .collect(Collectors.toSet());
        // Transform the non-symptom Class<? extends Record> to write permissions
        Set<String> availableWriteConfigs =
                new HashSet<>(getWritePermissionsFromRecordTypes(nonSymptomClasses));

        // Process symptoms
        partitionedAds
                .getOrDefault(true, List.of())
                .forEach(
                        ad -> {
                            int type = ad.getSymptomType();
                            String symptomPermission =
                                    SymptomTypePermissionMapper.getWritePermission(type);
                            availableWriteConfigs.add(symptomPermission);
                        });

        // Return only those configs that match the request
        return availableWriteConfigs.stream()
                .filter(requestedWritePermissions::contains)
                .collect(Collectors.toSet());
    }

    private Set<String> getWritePermissionsFromRecordTypes(
            Set<Class<? extends Record>> recordTypes) {
        return recordTypes.stream()
                .map(mHealthConnectMappings::getRecordType)
                .flatMap(
                        recordType ->
                                mHealthConnectMappings
                                        .getHealthPermissionCategoriesForRecordType(recordType)
                                        .stream())
                .map(mHealthConnectMappings::getHealthWritePermission)
                .collect(Collectors.toSet());
    }

    @VisibleForTesting
    Set<String> getUnpausedPermissions(
            Set<String> permissions, String callerPackageName, String matchingPackageName) {
        Set<Integer> categories =
                AconfigFlagHelper.isMatchmakingReadsEnabled()
                        ? getUniqueCategories(permissions)
                        : getUniqueWriteCategories(permissions);

        Set<Integer> unpausedDataCategories =
                categories.stream()
                        .filter(
                                category ->
                                        !mMatchmakingDenialStateManager.isMatchmakingPaused(
                                                callerPackageName, matchingPackageName, category))
                        .collect(Collectors.toSet());

        Function<String, Integer> permissionToCategoryMapper =
                AconfigFlagHelper.isMatchmakingReadsEnabled()
                        ? mHealthConnectMappings::getHealthDataCategoryForPermission
                        : mHealthConnectMappings::getHealthDataCategoryForWritePermission;

        return permissions.stream()
                .filter(
                        permission ->
                                unpausedDataCategories.contains(
                                        permissionToCategoryMapper.apply(permission)))
                .collect(Collectors.toSet());
    }

    private Set<String> getUnpausedPermissionsForDevice(
            Set<String> permissions, String callerPackageName, DeviceDataSourceInfo device) {
        return getUnpausedPermissions(
                permissions, callerPackageName, device.getDeviceDataOrigin().getPackageName());
    }

    private Set<String> allGrantablePermissions(Set<String> permissions, PackageInfo packageInfo) {
        Set<String> permissionsToCheck =
                packageInfo.requestedPermissions != null
                        ? new HashSet<>(Arrays.asList(packageInfo.requestedPermissions))
                        : Set.of();
        return permissionsToCheck.stream()
                .filter(permissionFilter(permissions, packageInfo))
                .collect(Collectors.toSet());
    }

    private Predicate<String> permissionFilter(Set<String> permissions, PackageInfo packageInfo) {
        return permission ->
                permissions.contains(permission)
                        && isDenied(packageInfo, permission)
                        && !isUserFixed(packageInfo, permission);
    }

    private synchronized boolean isDenied(PackageInfo packageInfo, String permission) {
        return mPackageInfoUtils.checkPermission(
                        mUserContext, mUserContext.getUser(), permission, packageInfo.packageName)
                == PERMISSION_DENIED;
    }

    private synchronized boolean isUserFixed(PackageInfo packageInfo, String permission) {
        int flags =
                mHealthConnectPermissionHelper.getHealthPermissionFlags(
                        packageInfo.packageName, mUserContext.getUser(), permission);
        return (flags & PackageManager.FLAG_PERMISSION_USER_FIXED) != 0;
    }

    private boolean hasDeclaredAnyOfPermissions(PackageInfo packageInfo, Set<String> permissions) {
        if (packageInfo.requestedPermissions == null) {
            return false;
        }
        for (String perm : packageInfo.requestedPermissions) {
            if (permissions.contains(perm)) {
                return true;
            }
        }
        return false;
    }

    private synchronized List<PackageInfo> getCompatibleApps(Set<String> permissions) {
        Set<String> validPackageNames =
                mHealthConnectPermissionHelper
                        .getHealthAppsWithoutPermissionCheck(mUserContext.getUser())
                        .stream()
                        .map(HealthApp::packageName)
                        .collect(Collectors.toSet());

        List<PackageInfo> result = new ArrayList<>();
        for (String packageName : validPackageNames) {
            PackageInfo info =
                    mPackageInfoUtils.getPackageInfoWithPermissionsAsUser(
                            packageName, mUserContext.getUser(), mUserContext);
            if (info != null
                    && !isSystemApp(info.packageName)
                    && hasDeclaredAnyOfPermissions(info, permissions)) {
                result.add(info);
            }
        }
        return result;
    }

    private synchronized boolean isSystemApp(String packageName) {
        return mHealthConnectPermissionHelper.hasNonUserSensitiveHealthPermission(
                packageName, mUserContext.getUser(), mUserContext);
    }
}
