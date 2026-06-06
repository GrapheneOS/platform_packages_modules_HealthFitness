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
package com.android.server.healthconnect.device.notification;

import android.annotation.Hide;
import android.health.connect.Constants;
import android.os.UserHandle;
import android.util.Slog;

import androidx.annotation.VisibleForTesting;

import com.android.server.healthconnect.common.preferences.PreferenceHelper;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Maintains the state of the native steps/metrics notifications, and decides whether they should be
 * sent to the user again.
 *
 * @hide
 */
@Hide
// TODO(b/506959863): Rename this file to NativeDataNotificationStateManager
public final class NativeStepsNotificationStateManager {
    private static final String TAG = NativeStepsNotificationStateManager.class.getSimpleName();

    public enum NotificationType {
        STEPS,
        DISTANCE_CALORIES
    }

    @VisibleForTesting
    static final String NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX =
            "native_steps_notification_was_seen_";

    @VisibleForTesting
    static final String DISTANCE_CALORIES_NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX =
            "native_distance_calories_notification_was_seen_";

    private final PreferenceHelper mPreferenceHelper;
    private final ReentrantReadWriteLock mStatesLock = new ReentrantReadWriteLock(true);
    private UserHandle mUserHandle;

    public NativeStepsNotificationStateManager(
            PreferenceHelper preferenceHelper, UserHandle userHandle) {
        mPreferenceHelper = preferenceHelper;
        mUserHandle = userHandle;
    }

    /** Set the notification type to seen */
    public void disable(NotificationType type) {
        updateNotificationWasSeen(getPrefix(type), true);
    }

    /** Return if notification type can still be displayed */
    public boolean isEnabled(NotificationType type) {
        return !getWasSeen(getPrefix(type));
    }

    private String getPrefix(NotificationType type) {
        switch (type) {
            case STEPS:
                return NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX;
            case DISTANCE_CALORIES:
                return DISTANCE_CALORIES_NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX;
            default:
                throw new IllegalArgumentException("Unknown notification type: " + type);
        }
    }

    private boolean getWasSeen(String prefix) {
        mStatesLock.readLock().lock();
        try {
            String wasSeenString = mPreferenceHelper.getPreference(getPreferenceKey(prefix));
            if (Objects.isNull(wasSeenString)) {
                return false;
            }
            return Boolean.parseBoolean(wasSeenString);
        } catch (Exception e) {
            Slog.e(TAG, "Failed to read native steps notification preference.");
            return true;
        } finally {
            mStatesLock.readLock().unlock();
        }
    }

    private void updateNotificationWasSeen(String prefix, boolean newState) {
        if (preferenceKeyExists(prefix) && newState == getWasSeen(prefix)) {
            if (Constants.DEBUG) {
                Slog.d(TAG, "The new state is the same as the current state: " + newState);
            }
            return;
        }

        mStatesLock.writeLock().lock();
        try {
            mPreferenceHelper.insertOrReplacePreference(
                    getPreferenceKey(prefix), String.valueOf(newState));
        } finally {
            mStatesLock.writeLock().unlock();
        }
    }

    private boolean preferenceKeyExists(String prefix) {
        mStatesLock.readLock().lock();
        try {
            String wasSeenString = mPreferenceHelper.getPreference(getPreferenceKey(prefix));
            return Objects.nonNull(wasSeenString);
        } catch (Exception e) {
            Slog.e(TAG, "Failed to read native steps notification preference.");
            return false;
        } finally {
            mStatesLock.readLock().unlock();
        }
    }

    /** Initialize new with new user */
    @VisibleForTesting
    public void setupForUser(UserHandle userHandle) {
        mStatesLock.writeLock().lock();
        try {
            mUserHandle = userHandle;
        } finally {
            mStatesLock.writeLock().unlock();
        }
    }

    @VisibleForTesting
    public String getPreferenceKey(NotificationType type) {
        return getPreferenceKey(getPrefix(type));
    }

    private String getPreferenceKey(String prefix) {
        return prefix + mUserHandle.getIdentifier();
    }
}
