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

package com.android.server.healthconnect.permission;

import static java.util.Objects.requireNonNull;

import android.annotation.Hide;
import android.annotation.Nullable;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.UserHandle;
import android.os.UserManager;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.injector.HealthConnectInjector;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Listener for permission changes happening across all apps for all users on device.
 */
@Hide
public class HealthConnectPermissionsChangedListener
        implements PackageManager.OnPermissionsChangedListener {

    private final Context mContext;

    private final ConcurrentHashMap<Integer, ScheduledFuture<?>> mPermissionChangeTaskFutures =
            new ConcurrentHashMap<>();

    public HealthConnectPermissionsChangedListener(Context context) {
        mContext = context;
    }

    /**
     * Registers a {@link PackageManager.OnPermissionsChangedListener} that updates first grant
     * times based on permission changes.
     */
    @SuppressLint("MissingPermission")
    public static void registerPermissionsChangeListener(Context context) {
        PackageManager packageManager = context.getPackageManager();
        packageManager.addOnPermissionsChangeListener(
                new HealthConnectPermissionsChangedListener(context));
    }

    @Override
    public void onPermissionsChanged(int uid) {
        UserHandle userHandle = UserHandle.getUserHandleForUid(uid);
        if (isProfile(userHandle)) {
            // Avoid doing work for profiles, which we don't support.
            return;
        }

        Context userContext = mContext.createContextAsUser(userHandle, /* flags= */ 0);
        UserManager userManager = userContext.getSystemService(UserManager.class);
        if (userManager == null || !userManager.isUserRunning(userHandle)) {
            // Avoid doing work or caching injectors for stopped users.
            return;
        }

        HealthConnectInjector injector =
                HealthConnectInjector.getInstanceForUserOrNull(userContext);
        if (injector == null) {
            return;
        }
        FirstGrantTimeManager firstGrantTimeManager = injector.getFirstGrantTimeManager();
        HealthConnectThreadScheduler threadScheduler = injector.getThreadScheduler();

        if (AconfigFlagHelper.isHealthPermissionReaderImprovementsEnabled()) {
            mPermissionChangeTaskFutures.compute(
                    uid,
                    (key, existingFuture) ->
                            updatePermissionTaskFuture(
                                    uid,
                                    userHandle,
                                    existingFuture,
                                    firstGrantTimeManager,
                                    threadScheduler));
        } else {
            firstGrantTimeManager.updateFirstGrantTimesFromPermissionState(
                    userHandle, uid, /* sync= */ false);
        }
    }

    @Nullable
    private ScheduledFuture<?> updatePermissionTaskFuture(
            int uid,
            UserHandle userHandle,
            @Nullable ScheduledFuture<?> existingFuture,
            FirstGrantTimeManager firstGrantTimeManager,
            HealthConnectThreadScheduler threadScheduler) {
        if (existingFuture != null && !existingFuture.isDone()) {
            existingFuture.cancel(false);
        }

        // We save up a reference to the future in an attempt to clean it up from the Map
        // when work is done.
        final AtomicReference<ScheduledFuture<?>> futureRef = new AtomicReference<>();
        ScheduledFuture<?> future =
                // TODO(b/512842727): Have a dedicated executor for delayed tasks and don't
                // re-use the passive tracker here
                threadScheduler
                        .schedulePassiveTrackerTask(
                                () -> {
                                    try {
                                        firstGrantTimeManager
                                                .updateFirstGrantTimesFromPermissionState(
                                                        userHandle, uid, /* sync= */ false);
                                    } finally {
                                        ScheduledFuture<?> currentFuture = futureRef.get();
                                        if (currentFuture != null) {
                                            mPermissionChangeTaskFutures.remove(uid, currentFuture);
                                        }
                                    }
                                },
                                HealthConnectThreadScheduler.CALLBACK_DEBOUNCE_MILLIS)
                        .orElse(null);

        futureRef.set(future);
        return future;
    }

    private boolean isProfile(UserHandle userHandle) {
        Context userContext = mContext.createContextAsUser(userHandle, /* flags= */ 0);
        UserManager userManager = requireNonNull(userContext.getSystemService(UserManager.class));
        return userManager.isProfile();
    }
}
