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

package android.healthconnect.testing.unittest;

import android.content.Context;
import android.health.connect.common.DeviceUtils;

/** Fake implementation of {@link DeviceUtils} for testing. */
public class FakeDeviceUtils implements DeviceUtils {
    private boolean mIsHealthConnectFullyAvailable = true;
    private boolean mAreHealthPermissionsAvailable = true;
    private boolean mIsWearPermissionsMode = false;
    private boolean mIsProfile = false;
    private boolean mIsSystemUser = true;

    /** Sets the health connect fully available value. */
    public void setHealthConnectFullyAvailable(boolean isAvailable) {
        mIsHealthConnectFullyAvailable = isAvailable;
    }

    /** Sets the health connect permissions available value. */
    public void setAreHealthPermissionsAvailable(boolean areAvailable) {
        mAreHealthPermissionsAvailable = areAvailable;
    }

    /** Sets the watch only mode value. */
    public void setWearPermissionsMode(boolean isMode) {
        mIsWearPermissionsMode = isMode;
    }

    /** Sets the profile value. */
    public void setIsProfile(boolean isProfile) {
        mIsProfile = isProfile;
    }

    /** Sets the system user value. */
    public void setIsSystemUser(boolean isSystemUser) {
        mIsSystemUser = isSystemUser;
    }

    @Override
    public boolean isHealthConnectFullyAvailable(Context context) {
        return mIsHealthConnectFullyAvailable;
    }

    @Override
    public boolean areHealthPermissionsAvailable(Context context) {
        return mAreHealthPermissionsAvailable;
    }

    @Override
    public boolean areOnlyHealthPermissionsAvailable(Context context) {
        return mAreHealthPermissionsAvailable && !mIsHealthConnectFullyAvailable;
    }

    @Override
    public boolean isWearPermissionsMode(Context context) {
        return mIsWearPermissionsMode;
    }

    @Override
    public boolean isProfile(Context context) {
        return mIsProfile;
    }

    @Override
    public boolean isSystemUser(Context context) {
        return mIsSystemUser;
    }
}
