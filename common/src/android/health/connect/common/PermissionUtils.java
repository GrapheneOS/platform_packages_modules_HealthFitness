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

import android.annotation.Nullable;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.health.connect.HealthConnectManager;

/**
 * Utility class for health permissions.
 *
 * @hide
 */
public final class PermissionUtils {
    private PermissionUtils() {}

    /**
     * Returns an Intent with action Intent.ACTION_VIEW_PERMISSION_USAGE and category
     * HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS.
     *
     * @param packageName Optional package name to set on the intent.
     */
    public static Intent getHealthPermissionsUsageIntent(@Nullable String packageName) {
        Intent intent = new Intent(Intent.ACTION_VIEW_PERMISSION_USAGE);
        intent.addCategory(HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS);
        if (packageName != null) {
            intent.setPackage(packageName);
        }
        return intent;
    }

    /**
     * Returns true if the given package supports the health permissions usage intent.
     *
     * @param packageManager The PackageManager to use for querying.
     * @param packageName The package name to check.
     * @param flags The flags to use for querying.
     */
    public static boolean hasHealthPermissionsUsageIntent(
            PackageManager packageManager, String packageName, long flags) {
        Intent intent = getHealthPermissionsUsageIntent(packageName);
        return !packageManager
                .queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
                .isEmpty();
    }
}
