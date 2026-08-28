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

package com.android.server.healthconnect;

import static com.android.healthfitness.beta.Flags.multiUserSupport;

import static java.util.Objects.requireNonNull;

import android.annotation.Hide;
import android.annotation.Nullable;
import android.content.Context;
import android.health.connect.common.DeviceUtils;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Slog;

import com.android.healthfitness.flags.Flags;
import com.android.internal.annotations.VisibleForTesting;
import com.android.server.SystemService;
import com.android.server.healthconnect.common.jobs.HealthConnectDailyJobs;
import com.android.server.healthconnect.exportimport.ExportImportJobs;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.migration.MigratorPackageChangesReceiver;
import com.android.server.healthconnect.onboarding.HealthConnectOnboardingReceiver;
import com.android.server.healthconnect.onboarding.OnboardingNotificationJob;
import com.android.server.healthconnect.permission.HealthConnectPermissionsChangedListener;
import com.android.server.healthconnect.permission.PermissionPackageChangesOrchestrator;
import com.android.server.healthconnect.storage.HealthConnectContext;
import com.android.server.healthconnect.telemetry.TelemetryJobService;

/**
 * HealthConnect system service scaffold.
 */
@Hide
public class HealthConnectManagerService extends SystemService {

    private static final String TAG = "HealthConnectManagerService";
    private final boolean mSkipServiceInitialization;
    private final Context mContext;
    private final HealthConnectServiceImpl mHealthConnectService;
    private final UserManager mUserManager;

    private UserHandle mCurrentForegroundUser;

    public HealthConnectManagerService(Context context) {
        this(context, new HealthConnectInjectorImpl(context));
    }

    @VisibleForTesting
    HealthConnectManagerService(Context context, HealthConnectInjector healthConnectInjector) {
        super(context);
        mContext = context;
        HealthConnectInjector.setInstanceForUser(context.getUser(), healthConnectInjector);
        mCurrentForegroundUser = context.getUser();
        mSkipServiceInitialization =
                shouldSkipServiceInitialization(
                        context, getInjector(mCurrentForegroundUser).getDeviceUtils());
        mUserManager = context.getSystemService(UserManager.class);
        mHealthConnectService = getInjector(mCurrentForegroundUser).getHealthConnectServiceImpl();
    }

    private HealthConnectInjector getInjector(UserHandle user) {
        if (multiUserSupport()) {
            Context userContext = getUserContext(mContext, user);
            return HealthConnectInjector.getOrCreateInstanceForUser(userContext);
        }
        return HealthConnectInjector.getOrCreateInstanceForUser(mContext);
    }

    @Override
    public void onStart() {
        if (mSkipServiceInitialization) {
            Slog.w(TAG, "Health Connect is not supported on this device.");
        } else {
            registerEventListeners();
            publishService(Context.HEALTHCONNECT_SERVICE, mHealthConnectService);
        }
    }

    @VisibleForTesting
    protected void publishService(String name, android.os.IBinder service) {
        publishBinderService(name, service);
    }

    @VisibleForTesting
    void registerEventListeners() {
        HealthConnectPermissionsChangedListener.registerPermissionsChangeListener(mContext);
        PermissionPackageChangesOrchestrator.registerBroadcastReceiver(mContext);
        MigratorPackageChangesReceiver.registerBroadcastReceiver(mContext);
        HealthConnectOnboardingReceiver.registerBroadcastReceiver(mContext);
    }

    /**
     * NOTE: Don't put any code that uses DB in onUserSwitching, such code should be part of
     * switchToSetupForUser which is only called once DB is in usable state.
     */
    @Override
    public void onUserSwitching(@Nullable TargetUser from, TargetUser to) {
        if (mSkipServiceInitialization) {
            return;
        }

        if (multiUserSupport()) {
            if (from != null) {
                UserHandle fromUser = from.getUserHandle();
                HealthConnectInjector fromInjector =
                        HealthConnectInjector.getInstanceForUserOrNull(fromUser);
                if (fromInjector != null) {
                    if (mUserManager.isUserUnlocked(fromUser)) {
                        // We need to cancel any pending timers for the foreground user before it
                        // goes into the background.
                        fromInjector.getBackupRestore().cancelAllJobs();
                    }
                    fromInjector.getTrackerManager().clearTracker();

                    // TODO(b/548424801): Evaluate leaving background maintenance and onboarding
                    // jobs scheduled across user switches rather than cancelling on every switch.
                    Context fromContext = getUserContext(mContext, fromUser);
                    HealthConnectDailyJobs.cancelAllJobs(fromContext);
                    OnboardingNotificationJob.cancelAllJobs(fromContext);
                    fromInjector.getDataQualityTelemetryJobScheduler().cancelAllJobs();
                }
            }
        } else {
            HealthConnectInjector injector = getInjector(mCurrentForegroundUser);
            if (from != null && mUserManager.isUserUnlocked(from.getUserHandle())) {
                // We need to cancel any pending timers for the foreground user before it goes
                // into the background.
                injector.getBackupRestore().cancelAllJobs();
            }
            injector.getTrackerManager().clearTracker();

            HealthConnectThreadScheduler threadScheduler = injector.getThreadScheduler();
            threadScheduler.shutdownThreadPools();
            injector.getRateLimiter().clearCache();
            HealthConnectDailyJobs.cancelAllJobs(mContext);
            OnboardingNotificationJob.cancelAllJobs(mContext);
            injector.getDataQualityTelemetryJobScheduler().cancelAllJobs();
            injector.getDatabaseHelpers().clearAllCache();
            injector.getTransactionManager().shutDownCurrentUser();
            injector.getMigrationStateManager().shutDownCurrentUser(mContext);
            threadScheduler.resetThreadPools();
        }

        mCurrentForegroundUser = to.getUserHandle();

        if (mUserManager.isUserUnlocked(to.getUserHandle())) {
            // The user is already in unlocked state, so we should proceed with our setup right now,
            // as we won't be getting a onUserUnlocked callback
            setupForCurrentForegroundUser();
        }
    }

    // NOTE: The only scenario in which onUserUnlocked's code should be triggered is if the
    // foreground user is unlocked. If {@code user} is not a foreground user, the following
    // code should only be triggered when the {@code user} actually gets unlocked. And in
    // such cases onUserSwitching will be triggered for {@code user} and this code will be
    // triggered then.
    @Override
    public void onUserUnlocked(TargetUser user) {
        requireNonNull(user);
        if (mSkipServiceInitialization) {
            return;
        }
        if (!user.getUserHandle().equals(mCurrentForegroundUser)) {
            // Ignore unlocking requests for non-foreground users
            return;
        }

        setupForCurrentForegroundUser();
    }

    @Override
    public void onUserStopped(TargetUser user) {
        requireNonNull(user);
        if (mSkipServiceInitialization) {
            return;
        }
        if (com.android.healthfitness.beta.Flags.multiUserSupport()) {
            HealthConnectInjector injector =
                    HealthConnectInjector.removeInstanceForUser(user.getUserHandle());
            if (injector != null) {
                injector.getThreadScheduler().shutdownThreadPools();
                injector.getTransactionManager().shutDownCurrentUser();
                Context userContext = getUserContext(mContext, user.getUserHandle());
                injector.getMigrationStateManager().shutDownCurrentUser(userContext);
            }
        }
    }

    @Override
    public boolean isUserSupported(TargetUser user) {
        Context userContext = getUserContext(mContext, user.getUserHandle());
        UserManager userManager = userContext.getSystemService(UserManager.class);
        return userManager != null && !userManager.isProfile();
    }

    private void setupForCurrentForegroundUser() {
        if (mSkipServiceInitialization) {
            return;
        }
        Slog.d(TAG, "setupForCurrentForegroundUser: " + mCurrentForegroundUser);
        HealthConnectInjector injector = getInjector(mCurrentForegroundUser);
        Context userContext = getUserContext(mContext, mCurrentForegroundUser);
        HealthConnectContext hcContext =
                HealthConnectContext.create(
                        userContext,
                        mCurrentForegroundUser,
                        /* databaseDirName= */ null,
                        injector.getEnvironmentDataDirectory());

        if (!multiUserSupport()) {
            mHealthConnectService.setupForUser(mCurrentForegroundUser);
            injector.getTransactionManager().setupForUser(hcContext);
            injector.getMigrationStateManager().setupForUser(mCurrentForegroundUser);
            injector.getMigrationBroadcastScheduler().setupForUser(mCurrentForegroundUser);
            injector.getMigrationUiStateManager().setupForUser(mCurrentForegroundUser);
            injector.getOnboardingStateManager().setupForUser(mCurrentForegroundUser);
            injector.getAppInfoHelper().setupForUser(hcContext);
            TelemetryJobService.setupForUser(mCurrentForegroundUser);

            injector.getMatchingAppsManager().setupForUser(hcContext);
            injector.getMatchmakingDenialStateManager().setupForUser(hcContext);
            injector.getDeviceDataProviderManager().setupForUser(hcContext);
            // Clear preferences cache again after the user switching is done as there's a race
            // condition with tasks re-populating the preferences cache between clearing the cache
            // and TransactionManager switching user, see b/355426144.
            injector.getPreferenceHelper().clearCache();
        }

        // TODO(b/342214649): Separate the user-switching logic from initialization logic
        // in these helpers so only initialization runs when multi-user support is enabled.
        injector.getHealthPermissionIntentAppsTracker().setupForUser(mCurrentForegroundUser);
        injector.getBackupRestore().setupForUser(mCurrentForegroundUser);
        injector.getHealthDataCategoryPriorityHelper().setupForUser(hcContext);

        HealthConnectThreadScheduler threadScheduler = injector.getThreadScheduler();
        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        HealthConnectDailyJobs.schedule(userContext);
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to schedule Health Connect daily service.", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        injector.getDataQualityTelemetryJobScheduler().schedule();
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to schedule Health Connect weekly service.", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        injector.getMigrationBroadcastScheduler()
                                .scheduleNewJobs(userContext, injector.getMigrationStateManager());
                    } catch (Exception e) {
                        Slog.e(TAG, "Migration broadcast schedule failed", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        injector.getMigrationStateManager().switchToSetupForUser(userContext);
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to start user unlocked state changes actions", e);
                    }
                });
        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        injector.getPreferenceHelper().initializePreferences();
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to initialize preferences cache", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        ExportImportJobs.schedulePeriodicJobIfNotScheduled(
                                userContext,
                                injector.getExportImportSettingsStorage(),
                                injector.getExportManager());
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to schedule periodic export job.", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        OnboardingNotificationJob.scheduleJobIfNotScheduled(
                                userContext, injector.getResourcesContext());
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to schedule onboarding notification job.", e);
                    }
                });

        threadScheduler.scheduleInternalTask(
                () -> {
                    try {
                        injector.getSyntheticPackageNameCreator().initializeOrGetSalt();
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to initialize salt for synthetic package names", e);
                    }

                    try {
                        injector.getDeviceDataProviderManager()
                                .advertiseCurrentDeviceNativeCapabilities();
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to advertise current device capabilities.", e);
                    }

                    // The steps tracker may want to write steps at startup for which it
                    // requires the current device to have been advertised beforehand.
                    try {
                        injector.getTrackerManager().initializeOrRefresh();
                    } catch (Exception e) {
                        Slog.e(TAG, "Failed to initialize steps tracker.", e);
                    }
                });
    }

    private static boolean shouldSkipServiceInitialization(
            Context context, DeviceUtils deviceUtils) {
        if (!Flags.enableHardwareSupportCheck()) {
            return false;
        }
        return !deviceUtils.areHealthPermissionsAvailable(context);
    }

    private static Context getUserContext(Context context, UserHandle user) {
        if (Process.myUserHandle().equals(user)) {
            return context;
        } else {
            return context.createContextAsUser(user, 0);
        }
    }
}
