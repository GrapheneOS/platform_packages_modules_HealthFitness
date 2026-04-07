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

package android.health.connect.common;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.UserManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import com.android.modules.utils.build.SdkLevel;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceUtilsTest {
    private Context mContext;
    private PackageManager mPackageManager;
    private UserManager mUserManager;
    private DeviceUtils mDeviceUtils;

    @Before
    public void setUp() {
        mContext = mock(Context.class);
        mPackageManager = mock(PackageManager.class);
        mUserManager = mock(UserManager.class);
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        when(mContext.getSystemService(UserManager.class)).thenReturn(mUserManager);
        mDeviceUtils = new DeviceUtilsImpl();
    }

    @Test
    public void isHardwareSupported_noSpecialFeatures_returnsTrue() {
        when(mPackageManager.hasSystemFeature(anyString())).thenReturn(false);
        assertThat(mDeviceUtils.isHardwareSupported(mContext)).isTrue();
    }

    @Test
    public void isHardwareSupported_embedded_returnsFalse() {
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_EMBEDDED)).thenReturn(true);
        assertThat(mDeviceUtils.isHardwareSupported(mContext)).isFalse();
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void isHardwareSupported_watch_preBaklava_returnsFalse() {
        Assume.assumeFalse(SdkLevel.isAtLeastB());
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        assertThat(mDeviceUtils.isHardwareSupported(mContext)).isFalse();
    }

    @Test
    public void isHardwareSupported_watch_baklava_returnsTrue() {
        Assume.assumeTrue(SdkLevel.isAtLeastB());
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)).thenReturn(true);
        assertThat(mDeviceUtils.isHardwareSupported(mContext)).isTrue();
    }

    @Test
    public void isProfile_whenUserManagerIsProfile_returnsTrue() {
        when(mUserManager.isProfile()).thenReturn(true);
        assertThat(mDeviceUtils.isProfile(mContext)).isTrue();
    }

    @Test
    public void isProfile_whenUserManagerIsNotProfile_returnsFalse() {
        when(mUserManager.isProfile()).thenReturn(false);
        assertThat(mDeviceUtils.isProfile(mContext)).isFalse();
    }

    @Test
    public void isHealthConnectAvailable_hardwareSupported_notProfile_returnsTrue() {
        when(mPackageManager.hasSystemFeature(anyString())).thenReturn(false);
        when(mUserManager.isProfile()).thenReturn(false);
        assertThat(mDeviceUtils.isHealthConnectAvailable(mContext)).isTrue();
    }

    @Test
    public void isHealthConnectAvailable_hardwareSupported_isProfile_returnsFalse() {
        when(mPackageManager.hasSystemFeature(anyString())).thenReturn(false);
        when(mUserManager.isProfile()).thenReturn(true);
        assertThat(mDeviceUtils.isHealthConnectAvailable(mContext)).isFalse();
    }

    @Test
    public void isHealthConnectAvailable_hardwareNotSupported_notProfile_returnsFalse() {
        when(mPackageManager.hasSystemFeature(PackageManager.FEATURE_EMBEDDED)).thenReturn(true);
        when(mUserManager.isProfile()).thenReturn(false);
        assertThat(mDeviceUtils.isHealthConnectAvailable(mContext)).isFalse();
    }
}
