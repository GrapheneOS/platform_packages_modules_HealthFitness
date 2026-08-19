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

import static com.android.healthfitness.flags.Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.injector.HealthConnectInjector;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

@RunWith(AndroidJUnit4.class)
public class HealthConnectPermissionsChangedListenerTest {
    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();
    private HealthConnectPermissionsChangedListener mHealthConnectPermissionsChangedListener;
    @Mock FirstGrantTimeManager mFirstGrantTimeManager;
    @Mock Context mContext;
    @Mock Context mProfileContext;
    @Mock PackageManager mPackageManager;
    @Mock UserManager mUserManager;
    @Mock HealthConnectThreadScheduler mThreadScheduler;

    @Before
    public void setUp() throws PackageManager.NameNotFoundException {
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        when(mContext.getSystemService(UserManager.class)).thenReturn(mUserManager);
        when(mUserManager.isUserRunning(any())).thenReturn(true);
        when(mContext.getUser()).thenReturn(Process.myUserHandle());
        when(mContext.createContextAsUser(any(), anyInt())).thenReturn(mContext);

        HealthConnectInjector mockInjector = mock(HealthConnectInjector.class);
        when(mockInjector.getFirstGrantTimeManager()).thenReturn(mFirstGrantTimeManager);
        when(mockInjector.getThreadScheduler()).thenReturn(mThreadScheduler);
        HealthConnectInjector.setInstanceForUser(Process.myUserHandle(), mockInjector);

        mHealthConnectPermissionsChangedListener =
                new HealthConnectPermissionsChangedListener(mContext);

        when(mThreadScheduler.schedulePassiveTrackerTask(any(), anyLong()))
                .thenReturn(Optional.empty());
    }

    @After
    public void tearDown() {
        HealthConnectInjector.resetInstanceForTest();
    }

    @Test
    public void registerPermissionsChangeListener_testListenerRegistered() {
        HealthConnectPermissionsChangedListener.registerPermissionsChangeListener(mContext);

        verify(mPackageManager, times(1))
                .addOnPermissionsChangeListener(any(HealthConnectPermissionsChangedListener.class));
    }

    @Test
    @DisableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void onPermissionsChanged_testUpdateFirstGrantTimesFromPermissionStateInvoked() {
        UserHandle currentUser = Process.myUserHandle();
        int uid = Process.myUid();
        when(mContext.getSystemService(UserManager.class)).thenReturn(mUserManager);

        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid);

        verify(mFirstGrantTimeManager, times(1))
                .updateFirstGrantTimesFromPermissionState(eq(currentUser), eq(uid), eq(false));
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void
            onPermissionsChanged_testDebouncedUpdateFirstGrantTimesFromPermissionStateInvoked() {
        UserHandle currentUser = Process.myUserHandle();
        int uid = Process.myUid();
        when(mContext.getSystemService(UserManager.class)).thenReturn(mUserManager);

        // Make the mock scheduler execute the task immediately
        when(mThreadScheduler.schedulePassiveTrackerTask(any(), anyLong()))
                .thenAnswer(
                        invocation -> {
                            Runnable task = invocation.getArgument(0);
                            task.run();
                            return Optional.empty();
                        });

        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid);

        verify(mThreadScheduler, times(1))
                .schedulePassiveTrackerTask(
                        any(), eq(HealthConnectThreadScheduler.CALLBACK_DEBOUNCE_MILLIS));

        verify(mFirstGrantTimeManager, times(1))
                .updateFirstGrantTimesFromPermissionState(eq(currentUser), eq(uid), eq(false));
    }

    @Test
    @EnableFlags(FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    public void onPermissionsChanged_multipleUids_independentDebouncing() {
        int uid1 = Process.myUserHandle().getUid(1);
        int uid2 = Process.myUserHandle().getUid(2);
        when(mContext.getSystemService(UserManager.class)).thenReturn(mUserManager);

        ScheduledFuture<?> future1 = mock(ScheduledFuture.class);
        ScheduledFuture<?> future2 = mock(ScheduledFuture.class);

        when(mThreadScheduler.schedulePassiveTrackerTask(any(), anyLong()))
                .thenReturn(Optional.of(future1))
                .thenReturn(Optional.of(future2));

        // First call for uid1
        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid1);
        // Second call for uid2 - should NOT cancel uid1's task
        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid2);

        verify(future1, times(0)).cancel(anyBoolean());
        verify(future2, times(0)).cancel(anyBoolean());

        // Third call for uid1 - SHOULD cancel uid1's previous task
        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid1);

        verify(future1, times(1)).cancel(false);
        verify(future2, times(0)).cancel(anyBoolean());
    }

    @Test
    public void onPermissionsChanged_ignoresProfiles() {
        UserHandle profile = UserHandle.of(999);
        int uid = profile.getUid(/* appId= */ 1);
        when(mContext.createContextAsUser(profile, /* flags= */ 0)).thenReturn(mProfileContext);
        when(mProfileContext.getSystemService(UserManager.class)).thenReturn(mUserManager);
        when(mUserManager.isProfile()).thenReturn(true);

        mHealthConnectPermissionsChangedListener.onPermissionsChanged(uid);

        verifyNoInteractions(mFirstGrantTimeManager);
    }
}
