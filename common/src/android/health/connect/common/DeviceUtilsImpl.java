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

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.UserManager;

import com.android.modules.utils.build.SdkLevel;

/** Implementation of {@link DeviceUtils}. */
public class DeviceUtilsImpl implements DeviceUtils {

    @Override
    public boolean isHealthConnectAvailable(Context context) {
        return isHardwareSupported(context) && !isProfile(context);
    }

    @Override
    public boolean doesHardwareOnlySupportPermissions(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_WATCH) && SdkLevel.isAtLeastB();
    }

    @Override
    public boolean isHardwareSupported(Context context) {
        if (doesHardwareOnlySupportPermissions(context)) {
            return true;
        }

        PackageManager pm = context.getPackageManager();
        return (!pm.hasSystemFeature(PackageManager.FEATURE_EMBEDDED)
                && !pm.hasSystemFeature(PackageManager.FEATURE_WATCH)
                && !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                && !pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
                && !pm.hasSystemFeature(PackageManager.FEATURE_PC));
    }

    @Override
    public boolean isProfile(Context context) {
        UserManager userManager = context.getSystemService(UserManager.class);
        return userManager.isProfile();
    }
}
