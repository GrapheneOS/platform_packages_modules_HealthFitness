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

package com.android.server.healthconnect.device.tracker;

import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_ACTIVE_CALORIES_BURNED;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_DISTANCE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;

import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.health.connect.HealthDataCategory;
import android.health.connect.HealthPermissions;
import android.health.connect.common.DeviceUtils;
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord;
import android.health.connect.datatypes.DistanceRecord;
import android.health.connect.datatypes.Record;
import android.health.connect.datatypes.StepsRecord;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Slog;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.internal.annotations.VisibleForTesting;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.common.preferences.PreferenceHelper;
import com.android.server.healthconnect.device.DeviceDataProviderManager;
import com.android.server.healthconnect.device.DeviceDataSourceHelper;
import com.android.server.healthconnect.device.DeviceRecordHelper;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationSender;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;
import java.util.stream.Collectors;

/**
 * Tracker that subscribes to SensorManager pedometer.
 *
 * @hide
 */
public class TrackerManagerImpl implements TrackerManager {

    private static final String TAG = "HealthConnectTrackerManagerImpl";

    private static final int SAMPLING_PERIOD_US = 60_000_000; // 60 seconds in microseconds
    private static final int MAX_REPORT_LATENCY_US = 60_000_000; // 60 seconds in microseconds

    private static final List<TrackingTypeConfig> TRACKING_CONFIGS =
            List.of(
                    new TrackingTypeConfig(
                            RECORD_TYPE_STEPS,
                            List.of(HealthPermissions.READ_STEPS),
                            () -> true, // Flag already launched and cleaned up
                            StepsRecord.class),
                    new TrackingTypeConfig(
                            RECORD_TYPE_DISTANCE,
                            List.of(HealthPermissions.READ_DISTANCE),
                            AconfigFlagHelper::isDistanceAndCaloriesTrackingEnabled,
                            DistanceRecord.class),
                    new TrackingTypeConfig(
                            RECORD_TYPE_ACTIVE_CALORIES_BURNED,
                            List.of(
                                    HealthPermissions.READ_ACTIVE_CALORIES_BURNED,
                                    HealthPermissions.READ_TOTAL_CALORIES_BURNED),
                            AconfigFlagHelper::isDistanceAndCaloriesTrackingEnabled,
                            ActiveCaloriesBurnedRecord.class));

    private record TrackingTypeConfig(
            int recordType,
            List<String> permissions,
            java.util.function.BooleanSupplier flagSupplier,
            Class<? extends Record> recordClass) {
        String getPreferenceKey() {
            return DeviceDataProviderManager.getNativeTrackingPrefKey(recordClass);
        }

        boolean isFlagEnabled() {
            try {
                return flagSupplier.getAsBoolean();
            } catch (Throwable t) {
                return false;
            }
        }
    }

    /**
     * Key that stores if the user has enabled or disabled native tracking for steps.
     *
     * <p>This constant is from the prefix {@code HealthConnectManager#TRACKING_PREFERENCE_PREFIX}
     * and suffix from the {@code RecordTypeIdentifier} for {@code StepsRecord.class}
     *
     * @hide
     */
    private static final String STEP_TRACKING_PREFERENCE_KEY = "TRACKING_PREF_1";

    static final String HAS_DEVICE_PACKAGE_BEEN_APPENDED_TO_PRIORITY_LIST_KEY =
            "has_device_package_been_appended_to_priority_list_key";

    static final String HAS_CURRENT_DEVICE_SPN_BEEN_APPENDED_TO_PRIORITY_LIST_KEY =
            "has_current_device_spn_been_appended_to_priority_list_key";

    private final Context mContext;
    private final HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    private final UserManager mUserManager;
    private final PackageManager mPackageManager;
    private final DeviceUtils mDeviceUtils;
    private final PreferenceHelper mPreferenceHelper;

    private boolean mSubscribed = false;
    private Optional<PackageManager.OnPermissionsChangedListener> mPermissionListenerOptional =
            Optional.empty();
    @Nullable private ScheduledFuture<?> mPermissionChangeTaskFuture = null;

    private NativeStepsNotificationSender mNativeStepsNotificationSender;

    private NativeStepsNotificationStateManager mNativeStepsNotificationStateManager;

    private UserHandle mUserHandle;
    private HealthConnectThreadScheduler mThreadScheduler;

    @VisibleForTesting StepSensorEventListener mListener;
    @Nullable private final DeviceDataProviderManager mDeviceDataProviderManager;

    public TrackerManagerImpl(
            Context context,
            HealthConnectThreadScheduler threadScheduler,
            DeviceRecordHelper deviceRecordHelper,
            DeviceDataSourceHelper deviceDataSourceHelper,
            @Nullable DeviceDataProviderManager deviceDataProviderManager,
            HealthDataCategoryPriorityHelper healthDataCategoryPriorityHelper,
            UserManager userManager,
            DeviceUtils deviceUtils,
            PreferenceHelper preferenceHelper,
            UserHandle userHandle,
            NativeStepsNotificationStateManager nativeStepsNotificationStateManager,
            NativeStepsNotificationSender nativeStepsNotificationSender) {
        mContext = context;
        mHealthDataCategoryPriorityHelper = healthDataCategoryPriorityHelper;
        mDeviceDataProviderManager = deviceDataProviderManager;
        mListener =
                new StepSensorEventListener(
                        mContext,
                        threadScheduler,
                        deviceRecordHelper,
                        deviceDataSourceHelper,
                        mDeviceDataProviderManager);
        mUserManager = userManager;
        mPackageManager = context.getPackageManager();
        mDeviceUtils = deviceUtils;
        mPreferenceHelper = preferenceHelper;
        mNativeStepsNotificationSender = nativeStepsNotificationSender;
        mNativeStepsNotificationStateManager = nativeStepsNotificationStateManager;
        mUserHandle = userHandle;
        mThreadScheduler = threadScheduler;
    }

    @SuppressLint("MissingPermission")
    @Override
    public void initializeOrRefresh() {
        if (TRACKING_CONFIGS.stream().noneMatch(TrackingTypeConfig::isFlagEnabled)) {
            Slog.d(TAG, "No tracking flags enabled. Aborting initialization.");
            return;
        }

        if (!mDeviceUtils.isHealthConnectFullyAvailable(mContext)) {
            // Health Connect runs on some devices (like Wear) for permission management but we
            // don't want to enable passive step tracking for them
            return;
        }

        // Initialization should only be triggered when the user is unlocked.
        if (!mUserManager.isUserUnlocked()) {
            Slog.e(TAG, "User was expected to be unlocked but is not. Aborting initialization.");
            return;
        }

        // Check up front if a step sensor is available. If not, there's no point listening for
        // permission changes.
        if (!isStepSensorAvailable()) {
            Slog.w(TAG, "No step sensor found. Aborting initialization.");
            return;
        }

        refreshTrackerStatus();
    }

    @Override
    public void clearTracker() {
        if (TRACKING_CONFIGS.stream().noneMatch(TrackingTypeConfig::isFlagEnabled)) {
            return;
        }

        if (!mDeviceUtils.isHealthConnectFullyAvailable(mContext)) {
            // Health Connect runs on some devices (like Wear) for permission management but we
            // don't want to enable passive step tracking for them
            return;
        }

        unregisterPermissionListener();
        unsubscribeFromSensorManager();
    }

    @Override
    public boolean isStepTrackingActive() {
        return mSubscribed;
    }

    @Override
    public boolean isStepTrackingExplicitlyDisabled() {
        String stepTrackingPreferenceEnabled =
                mPreferenceHelper.getPreference(STEP_TRACKING_PREFERENCE_KEY);
        return stepTrackingPreferenceEnabled != null
                && !Boolean.parseBoolean(stepTrackingPreferenceEnabled);
    }

    /** Updates the Sensor Manager subscription in case app permissions have changed. */
    // TODO(b/397419957): Call this when an app is uninstalled in case we want to disable tracking
    @SuppressLint("MissingPermission")
    private void refreshTrackerStatus() {
        if (!isAnyTrackingTypeEnabledByUser()) {
            Slog.d(TAG, "All tracking types disabled by user. Aborting initialization.");
            unregisterPermissionListener();
            unsubscribeFromSensorManager();
            return;
        }

        if (mPermissionListenerOptional.isEmpty()) {
            mPermissionListenerOptional = Optional.of(this::onPermissionsChanged);
            mPackageManager.addOnPermissionsChangeListener(mPermissionListenerOptional.get());
        }

        List<Integer> activeRecordTypes = getActiveRecordTypes();
        mListener.setActiveRecordTypes(activeRecordTypes);

        if (activeRecordTypes.isEmpty()) {
            Slog.d(TAG, "No tracking types active. Aborting initialization.");
            unsubscribeFromSensorManager();

            // This notification only needs to be shown for users who have apps that were granted
            // READ_STEPS permission before this feature existed
            mNativeStepsNotificationStateManager.disable();

            return;
        }

        // Normally, this is carried out whenever an app is granted permissions. Since no
        // permissions are involved for step tracking, we need to do it here.
        // This also has the effect of adding the respective package to the app info table.
        // Note: this is idempotent and can be called for every initialization.

        if (AconfigFlagHelper.isDeviceDataProvidersEnabled()
                && !Boolean.parseBoolean(
                        mPreferenceHelper.getPreference(
                                HAS_CURRENT_DEVICE_SPN_BEEN_APPENDED_TO_PRIORITY_LIST_KEY))) {
            Objects.requireNonNull(mDeviceDataProviderManager);

            Slog.d(TAG, "Adding current device spn to app priority list.");
            mHealthDataCategoryPriorityHelper.appendToPriorityList(
                    mDeviceDataProviderManager.getStableCurrentDeviceId(),
                    HealthDataCategory.ACTIVITY,
                    mContext.getUser());

            mPreferenceHelper.insertOrReplacePreference(
                    HAS_CURRENT_DEVICE_SPN_BEEN_APPENDED_TO_PRIORITY_LIST_KEY,
                    Boolean.toString(true));
        }

        if (!AconfigFlagHelper.isDeviceDataProvidersEnabled()
                && !Boolean.parseBoolean(
                        mPreferenceHelper.getPreference(
                                HAS_DEVICE_PACKAGE_BEEN_APPENDED_TO_PRIORITY_LIST_KEY))) {

            Slog.d(TAG, "Adding legacy device data provider package to app priority list.");
            mHealthDataCategoryPriorityHelper.appendToPriorityList(
                    DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE,
                    HealthDataCategory.ACTIVITY,
                    mContext.getUser());

            mPreferenceHelper.insertOrReplacePreference(
                    HAS_DEVICE_PACKAGE_BEEN_APPENDED_TO_PRIORITY_LIST_KEY, Boolean.toString(true));
        }

        if (mUserHandle != null && mNativeStepsNotificationStateManager.isEnabled()) {
            mNativeStepsNotificationSender.sendNotification(mUserHandle);
        }

        subscribeToSensorManager();
    }

    private boolean isAnyTrackingTypeEnabledByUser() {
        return TRACKING_CONFIGS.stream()
                .filter(TrackingTypeConfig::isFlagEnabled)
                .anyMatch(
                        config -> {
                            String preferenceEnabled =
                                    mPreferenceHelper.getPreference(config.getPreferenceKey());
                            return preferenceEnabled == null
                                    || Boolean.parseBoolean(preferenceEnabled);
                        });
    }

    private List<Integer> getActiveRecordTypes() {
        return TRACKING_CONFIGS.stream()
                .filter(this::isTrackingTypeActive)
                .map(config -> config.recordType)
                .collect(Collectors.toList());
    }

    private boolean isTrackingTypeActive(TrackingTypeConfig config) {
        if (!config.isFlagEnabled()) {
            return false;
        }

        String preferenceEnabled = mPreferenceHelper.getPreference(config.getPreferenceKey());
        if (preferenceEnabled != null && !Boolean.parseBoolean(preferenceEnabled)) {
            return false;
        }

        return config.permissions.stream()
                .anyMatch(permission -> !getPackagesHoldingPermission(permission).isEmpty());
    }

    /**
     * Returns the package names of applications which hold the specified permission.
     *
     * @return List of app package names which hold the permission.
     */
    @VisibleForTesting
    List<String> getPackagesHoldingPermission(String permission) {
        List<PackageInfo> packageInfos =
                mPackageManager.getPackagesHoldingPermissions(
                        new String[] {permission}, PackageManager.PackageInfoFlags.of(0));

        if (packageInfos == null) {
            return List.of();
        }

        // Get app package names and filter out any system apps pre-granted the permission as
        // tracking is initialized for them separately.
        return packageInfos.stream()
                .map(info -> info.packageName)
                .filter(packageName -> isUserGrantedPermission(packageName, permission))
                .collect(Collectors.toList());
    }

    /** Checks that the permission is not pre-granted by the system for the specified package. */
    private boolean isUserGrantedPermission(String packageName, String permission) {
        try {
            @SuppressLint("MissingPermission")
            int flag =
                    mPackageManager.getPermissionFlags(permission, packageName, mContext.getUser());
            return (flag & PackageManager.FLAG_PERMISSION_GRANTED_BY_DEFAULT) == 0;
        } catch (IllegalArgumentException e) {
            Slog.e(
                    TAG,
                    "Failed to obtain permission flags. Package likely uninstalled immediately"
                            + " after permission change.",
                    e);
        }
        return false;
    }

    @VisibleForTesting
    void unsubscribeFromSensorManager() {
        if (android.health.connect.Constants.DEBUG) {
            Slog.d(TAG, "Calling unsubscribeFromSensorManager()");
        }

        if (!mSubscribed) {
            return;
        }

        // TODO(b/413703946): Check that the sensor service is always initialised before this call.
        SensorManager sensorManager = mContext.getSystemService(SensorManager.class);
        if (sensorManager == null) {
            Slog.e(TAG, "SensorManager is null");
            return;
        }

        sensorManager.unregisterListener(mListener);
        mListener.reset();
        mSubscribed = false;
    }

    private void subscribeToSensorManager() {
        if (android.health.connect.Constants.DEBUG) {
            Slog.d(TAG, "Calling subscribeToSensorManager()");
        }

        if (mSubscribed) {
            return;
        }

        // TODO(b/413703946): Check that the sensor service is always initialised before this call.
        SensorManager sensorManager = mContext.getSystemService(SensorManager.class);
        if (sensorManager == null) {
            Slog.e(TAG, "SensorManager is null");
            return;
        }

        Sensor stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (stepCounterSensor == null) {
            Slog.d(TAG, "No step sensor found.");
            return;
        }

        boolean subscribeSuccessful =
                sensorManager.registerListener(
                        mListener, stepCounterSensor, SAMPLING_PERIOD_US, MAX_REPORT_LATENCY_US);
        // Flush immediately so that a baseline step count can be set ASAP.
        sensorManager.flush(mListener);

        if (!subscribeSuccessful) {
            Slog.e(TAG, "Failed to subscribe to step sensor");
        }
        mSubscribed = subscribeSuccessful;
    }

    private boolean isStepSensorAvailable() {
        SensorManager sensorManager = mContext.getSystemService(SensorManager.class);
        if (sensorManager == null) {
            return false;
        }
        Sensor stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        return stepCounterSensor != null;
    }

    private void onPermissionsChanged(int uid) {
        if (mPermissionChangeTaskFuture != null && !mPermissionChangeTaskFuture.isDone()) {
            mPermissionChangeTaskFuture.cancel(false);
        }

        // The scheduled delay attempts to debounce spammy calls to this method. When e.g. user
        // switching occurs, the permission change listener will get invoked for potentially every
        // package on the device.
        mPermissionChangeTaskFuture =
                mThreadScheduler
                        .schedulePassiveTrackerTask(
                                () ->
                                        mThreadScheduler.scheduleInternalTask(
                                                () -> {
                                                    try {
                                                        if (android.health.connect.Constants
                                                                .DEBUG) {
                                                            Slog.d(
                                                                    TAG,
                                                                    "Permissions changed,"
                                                                            + " refreshing tracker"
                                                                            + " status");
                                                        }
                                                        // If tracking wasn't enabled and an app
                                                        // gets the READ_STEPS permission,
                                                        // we'll start tracking. If tracking was
                                                        // enabled and READ_STEPS was revoked
                                                        // for all apps, we'll disable tracking.
                                                        initializeOrRefresh();
                                                    } catch (RuntimeException e) {
                                                        Slog.e(
                                                                TAG,
                                                                "Unhandled failure in permissions"
                                                                        + " change listener",
                                                                e);
                                                    }
                                                }),
                                HealthConnectThreadScheduler.CALLBACK_DEBOUNCE_MILLIS)
                        .orElse(null);
    }

    private void unregisterPermissionListener() {
        mPermissionListenerOptional.ifPresent(mPackageManager::removeOnPermissionsChangeListener);
        mPermissionListenerOptional = Optional.empty();
        if (mPermissionChangeTaskFuture != null && !mPermissionChangeTaskFuture.isDone()) {
            mPermissionChangeTaskFuture.cancel(false);
        }
    }
}
