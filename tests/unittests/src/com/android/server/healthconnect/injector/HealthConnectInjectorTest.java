/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.server.healthconnect.injector;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.healthfitness.beta.Flags;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.onboarding.OnboardingStateManager;
import com.android.server.healthconnect.permission.PackageInfoUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@RunWith(AndroidJUnit4.class)
public class HealthConnectInjectorTest {

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private PackageInfoUtils mPackageInfoUtils;
    @Mock private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;

    @Mock private OnboardingStateManager mOnboardingStateManager;

    private Context mContext;
    private HealthConnectInjectorImpl.Builder mBuilder;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mContext = InstrumentationRegistry.getContext();
        mBuilder = HealthConnectInjectorImpl.newBuilderForTest(mContext);
        HealthConnectInjector.resetInstanceForTest();
    }

    @After
    public void tearDown() {
        HealthConnectInjector.resetInstanceForTest();
    }

    @Test
    public void setFakePackageInfoUtils_injectorReturnsFakePackageInfoUtils() {
        HealthConnectInjector healthConnectInjector =
                mBuilder.setPackageInfoUtils(mPackageInfoUtils).build();

        assertThat(healthConnectInjector.getPackageInfoUtils()).isEqualTo(mPackageInfoUtils);
    }

    @Test
    public void testProductionInjector_injectorReturnsOriginalPackageInfoUtils() {
        HealthConnectInjector healthConnectInjector = mBuilder.build();

        assertThat(healthConnectInjector.getPackageInfoUtils()).isNotEqualTo(mPackageInfoUtils);
    }

    @Test
    public void
            setFakeHealthDataCategoryPriorityHelper_injectorReturnsFakeHealthDataCategoryPriorityHelper() {
        HealthConnectInjector healthConnectInjector =
                mBuilder.setHealthDataCategoryPriorityHelper(mHealthDataCategoryPriorityHelper)
                        .build();

        assertThat(healthConnectInjector.getHealthDataCategoryPriorityHelper())
                .isEqualTo(mHealthDataCategoryPriorityHelper);
    }

    @Test
    public void testProductionInjector_injectorReturnsOriginalHealthDataCategoryPriorityHelper() {
        HealthConnectInjector healthConnectInjector = mBuilder.build();

        assertThat(healthConnectInjector.getHealthDataCategoryPriorityHelper())
                .isNotEqualTo(mHealthDataCategoryPriorityHelper);
    }

    @Test
    public void getOnboardingStateManager_fakeProvided_returnsFake() {
        HealthConnectInjector healthConnectInjector =
                mBuilder.setOnboardingStateManager(mOnboardingStateManager).build();

        assertThat(healthConnectInjector.getOnboardingStateManager())
                .isEqualTo(mOnboardingStateManager);
    }

    @Test
    public void getOnboardingStateManager_noFakeProvided_returnsRealImpl() {
        HealthConnectInjector healthConnectInjector = mBuilder.build();

        assertThat(healthConnectInjector.getOnboardingStateManager())
                .isNotEqualTo(mOnboardingStateManager);
    }

    @Test
    @EnableFlags(Flags.FLAG_MULTI_USER_SUPPORT)
    public void getOrCreateInstanceForUser_flagEnabled_returnsPerUserInstance() {
        Context userContext0 = mock(Context.class);
        Context userContext10 = mock(Context.class);
        when(userContext0.getUser()).thenReturn(UserHandle.of(0));
        when(userContext10.getUser()).thenReturn(UserHandle.of(10));

        HealthConnectInjector injector0 = mock(HealthConnectInjector.class);
        HealthConnectInjector injector10 = mock(HealthConnectInjector.class);

        HealthConnectInjector.setInstanceForUser(UserHandle.of(0), injector0);
        HealthConnectInjector.setInstanceForUser(UserHandle.of(10), injector10);

        assertThat(HealthConnectInjector.getOrCreateInstanceForUser(userContext0))
                .isSameInstanceAs(injector0);
        assertThat(HealthConnectInjector.getOrCreateInstanceForUser(userContext10))
                .isSameInstanceAs(injector10);
    }

    @Test
    @DisableFlags(Flags.FLAG_MULTI_USER_SUPPORT)
    public void getOrCreateInstanceForUser_flagDisabled_returnsSingletonInstance() {
        Context userContext0 = mock(Context.class);
        Context userContext10 = mock(Context.class);
        when(userContext0.getUser()).thenReturn(UserHandle.of(0));
        when(userContext10.getUser()).thenReturn(UserHandle.of(10));

        HealthConnectInjector injector = mock(HealthConnectInjector.class);
        HealthConnectInjector.setInstanceForUser(UserHandle.of(0), injector);

        assertThat(HealthConnectInjector.getOrCreateInstanceForUser(userContext0))
                .isSameInstanceAs(injector);
        assertThat(HealthConnectInjector.getOrCreateInstanceForUser(userContext10))
                .isSameInstanceAs(injector);
    }

    @Test
    @EnableFlags(Flags.FLAG_MULTI_USER_SUPPORT)
    public void removeInstanceForUser_flagEnabled_callsOnDestroy() {
        HealthConnectInjector mockInjector = mock(HealthConnectInjector.class);
        HealthConnectInjector.setInstanceForUser(UserHandle.of(10), mockInjector);

        HealthConnectInjector.removeInstanceForUser(UserHandle.of(10));

        verify(mockInjector).onDestroy();
    }

    @Test
    @DisableFlags(Flags.FLAG_MULTI_USER_SUPPORT)
    public void removeInstanceForUser_flagDisabled_doesNotCallOnDestroy() {
        HealthConnectInjector mockInjector = mock(HealthConnectInjector.class);
        HealthConnectInjector.setInstanceForUser(UserHandle.of(10), mockInjector);

        HealthConnectInjector.removeInstanceForUser(UserHandle.of(10));

        verify(mockInjector, never()).onDestroy();
    }
}
