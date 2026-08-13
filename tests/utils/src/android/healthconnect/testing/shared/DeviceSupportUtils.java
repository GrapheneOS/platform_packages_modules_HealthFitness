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
package android.healthconnect.testing.shared;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.UserManager;

import androidx.test.core.app.ApplicationProvider;

import com.android.healthfitness.beta.Flags;
import com.android.modules.utils.build.SdkLevel;

/**
 * Helper class to check if HealthConnect is supported on this device, to enable tests to be skipped
 * if not.
 */
public class DeviceSupportUtils {

    /** Returns true if the current user is the system user. */
    public static boolean isSystemUser() {
        return Process.myUserHandle().isSystem();
    }

    /** Returns true if the current user is a managed profile (work profile). */
    public static boolean isWorkProfile() {
        return isWorkProfile(ApplicationProvider.getApplicationContext());
    }

    /** Returns true if the current user is a managed profile (work profile). */
    public static boolean isWorkProfile(Context context) {
        UserManager userManager = context.getSystemService(UserManager.class);
        return userManager != null && userManager.isManagedProfile();
    }

    /** Returns true if HealthConnect is fully supported on this device. */
    public static boolean isHealthConnectFullySupported() {
        return isHealthConnectFullySupported(ApplicationProvider.getApplicationContext());
    }

    /** Returns true if HealthConnect is fully supported using information from this context. */
    public static boolean isHealthConnectFullySupported(Context context) {
        return isHardwareSupported(context)
                && !isWatch(context)
                && !isPc(context)
                && !isProfile(context);
    }

    /** Returns true if the current user is a profile. */
    public static boolean isProfile(Context context) {
        UserManager userManager = context.getSystemService(UserManager.class);
        return userManager != null && userManager.isProfile();
    }

    /** Returns true if health permissions are available on this device. */
    public static boolean areHealthPermissionsAvailable() {
        return areHealthPermissionsAvailable(ApplicationProvider.getApplicationContext());
    }

    /** Returns true if health permissions are available using information from this context. */
    public static boolean areHealthPermissionsAvailable(Context context) {
        return isHealthConnectFullySupported(context)
                || (isHardwareSupported(context) && SdkLevel.isAtLeastB());
    }

    private static boolean isHardwareSupported(Context context) {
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

    /** Returns true if this device is a watch. */
    public static boolean isWatch() {
        return isWatch(ApplicationProvider.getApplicationContext());
    }

    /** Returns true if this device is a watch. */
    public static boolean isWatch(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
    }

    /** Returns true if this device is a PC. */
    public static boolean isPc() {
        return isPc(ApplicationProvider.getApplicationContext());
    }

    /** Returns true if this device is a PC. */
    public static boolean isPc(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PC);
    }
}
