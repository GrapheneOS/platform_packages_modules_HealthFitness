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

import android.annotation.Hide;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.UserManager;

import com.android.healthfitness.beta.Flags;
import com.android.modules.utils.build.SdkLevel;

/** Implementation of {@link DeviceUtils}. */
@Hide
public class DeviceUtilsImpl implements DeviceUtils {

    @Override
    public boolean isHealthConnectFullyAvailable(Context context) {
        return isHardwareSupported(context)
                && !isWatch(context)
                && !isPc(context)
                && !isProfile(context);
    }

    @Override
    public boolean areHealthPermissionsAvailable(Context context) {
        return isHealthConnectFullyAvailable(context)
                || (isHardwareSupported(context) && SdkLevel.isAtLeastB());
    }

    @Override
    public boolean areOnlyHealthPermissionsAvailable(Context context) {
        return areHealthPermissionsAvailable(context) && !isHealthConnectFullyAvailable(context);
    }

    @Override
    public boolean isWearPermissionsMode(Context context) {
        return isWatch(context) && SdkLevel.isAtLeastB();
    }

    @Override
    public boolean isProfile(Context context) {
        UserManager userManager = context.getSystemService(UserManager.class);
        return userManager.isProfile();
    }

    @Override
    public boolean isSystemUser(Context context) {
        UserManager userManager = context.getSystemService(UserManager.class);
        return userManager.isSystemUser();
    }

    private boolean isHardwareSupported(Context context) {
        PackageManager pm = context.getPackageManager();

        // These platforms are never supported.
        if (pm.hasSystemFeature(PackageManager.FEATURE_EMBEDDED)
                || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
            return false;
        }

        // For PCs, support depends on the profile fix flag.
        if (pm.hasSystemFeature(PackageManager.FEATURE_PC)) {
            return Flags.deviceUtilsProfileFix();
        }

        // All other platforms are supported.
        return true;
    }

    private boolean isWatch(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
    }

    private boolean isPc(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PC);
    }
}
