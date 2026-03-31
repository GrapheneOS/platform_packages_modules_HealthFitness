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

package android.health.connect.common.testing;

import android.content.Context;
import android.health.connect.common.DeviceUtils;

/** Fake implementation of {@link DeviceUtils} for testing. */
public class FakeDeviceUtils implements DeviceUtils {
    private boolean mIsHealthConnectAvailable = true;
    private boolean mDoesHardwareOnlySupportPermissions = false;
    private boolean mIsHardwareSupported = true;
    private boolean mIsProfile = false;

    /** Sets the health connect availability. */
    public void setHealthConnectAvailable(boolean isAvailable) {
        mIsHealthConnectAvailable = isAvailable;
    }

    /** Sets the hardware only support permissions value. */
    public void setDoesHardwareOnlySupportPermissions(boolean doesSupport) {
        mDoesHardwareOnlySupportPermissions = doesSupport;
    }

    /** Sets the hardware supported value. */
    public void setHardwareSupported(boolean isSupported) {
        mIsHardwareSupported = isSupported;
    }

    /** Sets the profile value. */
    public void setIsProfile(boolean isProfile) {
        mIsProfile = isProfile;
    }

    @Override
    public boolean isHealthConnectAvailable(Context context) {
        return mIsHealthConnectAvailable;
    }

    @Override
    public boolean doesHardwareOnlySupportPermissions(Context context) {
        return mDoesHardwareOnlySupportPermissions;
    }

    @Override
    public boolean isHardwareSupported(Context context) {
        return mIsHardwareSupported;
    }

    @Override
    public boolean isProfile(Context context) {
        return mIsProfile;
    }
}
