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

import static com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager.DISTANCE_CALORIES_NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX;
import static com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager.NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX;
import static com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager.NotificationType;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.UserHandle;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.common.preferences.PreferenceHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.concurrent.TimeoutException;

@RunWith(AndroidJUnit4.class)
public class NativeStepsNotificationStateManagerTest {
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Mock private PreferenceHelper mPreferenceHelper;
    @Mock private UserHandle mUserHandle;

    private NativeStepsNotificationStateManager mNativeStepsNotificationStateManager;

    private static final int USER_ID_INT = (int) (Math.random() * 100);
    private static final String STEPS_PREF_KEY =
            NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX + USER_ID_INT;
    private static final String DIST_CAL_PREF_KEY =
            DISTANCE_CALORIES_NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX + USER_ID_INT;

    @Before
    public void setUp() {
        when(mUserHandle.getIdentifier()).thenReturn(USER_ID_INT);

        mNativeStepsNotificationStateManager =
                new NativeStepsNotificationStateManager(mPreferenceHelper, mUserHandle);
    }

    @After
    public void tearDown() throws TimeoutException {
        clearInvocations(mPreferenceHelper, mUserHandle);
    }

    @Test
    public void setupForUser_preferenceKeyUpdated_steps() {
        int newUserId = USER_ID_INT + 1;
        when(mUserHandle.getIdentifier()).thenReturn(newUserId);
        mNativeStepsNotificationStateManager.setupForUser(mUserHandle);

        String expectedPrefKey = NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX + newUserId;

        clearInvocations(mPreferenceHelper);
        mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS);
        verify(mPreferenceHelper).getPreference(eq(expectedPrefKey));
    }

    @Test
    public void setupForUser_preferenceKeyUpdated_distanceCalories() {
        int newUserId = USER_ID_INT + 1;
        when(mUserHandle.getIdentifier()).thenReturn(newUserId);
        mNativeStepsNotificationStateManager.setupForUser(mUserHandle);

        String expectedPrefKey =
                DISTANCE_CALORIES_NOTIFICATION_STATE_PREFERENCE_KEY_PREFIX + newUserId;

        clearInvocations(mPreferenceHelper);
        mNativeStepsNotificationStateManager.isEnabled(NotificationType.DISTANCE_CALORIES);
        verify(mPreferenceHelper).getPreference(eq(expectedPrefKey));
    }

    @Test
    public void isEnabled_returnsValueFromPreference_steps() {
        setNotificationWasSeenInPreference(STEPS_PREF_KEY, false);
        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS)).isTrue();

        setNotificationWasSeenInPreference(STEPS_PREF_KEY, true);
        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS))
                .isFalse();
    }

    @Test
    public void isEnabled_returnsValueFromPreference_distanceCalories() {
        setNotificationWasSeenInPreference(DIST_CAL_PREF_KEY, false);
        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isTrue();

        setNotificationWasSeenInPreference(DIST_CAL_PREF_KEY, true);
        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isFalse();
    }

    @Test
    public void isEnabled_referenceUnset_returnsTrue_steps() {
        when(mPreferenceHelper.getPreference(eq(STEPS_PREF_KEY))).thenReturn(null);
        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS)).isTrue();
    }

    @Test
    public void isEnabled_referenceUnset_returnsTrue_distanceCalories() {
        when(mPreferenceHelper.getPreference(eq(DIST_CAL_PREF_KEY))).thenReturn(null);
        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isTrue();
    }

    @Test
    public void isEnabled_failedToRead_returnsFalse_steps() {
        when(mPreferenceHelper.getPreference(eq(STEPS_PREF_KEY)))
                .thenThrow(new RuntimeException("test exception"));

        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS))
                .isFalse();
    }

    @Test
    public void isEnabled_failedToRead_returnsFalse_distanceCalories() {
        when(mPreferenceHelper.getPreference(eq(DIST_CAL_PREF_KEY)))
                .thenThrow(new RuntimeException("test exception"));

        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isFalse();
    }

    @Test
    public void disable_keyDoesNotExist_preferenceUpdated_steps() {
        when(mPreferenceHelper.getPreference(eq(STEPS_PREF_KEY))).thenReturn(null);

        mNativeStepsNotificationStateManager.disable(NotificationType.STEPS);

        verify(mPreferenceHelper)
                .insertOrReplacePreference(eq(STEPS_PREF_KEY), eq(String.valueOf(true)));
    }

    @Test
    public void disable_keyDoesNotExist_preferenceUpdated_distanceCalories() {
        when(mPreferenceHelper.getPreference(eq(DIST_CAL_PREF_KEY))).thenReturn(null);

        mNativeStepsNotificationStateManager.disable(NotificationType.DISTANCE_CALORIES);

        verify(mPreferenceHelper)
                .insertOrReplacePreference(eq(DIST_CAL_PREF_KEY), eq(String.valueOf(true)));
    }

    @Test
    public void disable_keyExists_same_preferenceNotUpdated_steps() {
        setNotificationWasSeenInPreference(STEPS_PREF_KEY, true);

        mNativeStepsNotificationStateManager.disable(NotificationType.STEPS);

        verify(mPreferenceHelper, never()).insertOrReplacePreference(eq(STEPS_PREF_KEY), any());
    }

    @Test
    public void disable_keyExists_same_preferenceNotUpdated_distanceCalories() {
        setNotificationWasSeenInPreference(DIST_CAL_PREF_KEY, true);

        mNativeStepsNotificationStateManager.disable(NotificationType.DISTANCE_CALORIES);

        verify(mPreferenceHelper, never()).insertOrReplacePreference(eq(DIST_CAL_PREF_KEY), any());
    }

    private void setNotificationWasSeenInPreference(String key, boolean wasSeen) {
        when(mPreferenceHelper.getPreference(eq(key))).thenReturn(String.valueOf(wasSeen));
    }
}
