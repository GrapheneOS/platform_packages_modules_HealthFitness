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

/** Utility methods for device information. */
public interface DeviceUtils {
    /** Returns true if health connect is available on the device. */
    boolean isHealthConnectAvailable(Context context);

    /** Returns true if the device only supports health connect permissions. */
    boolean doesHardwareOnlySupportPermissions(Context context);

    /** Returns true if the hardware is supported for health connect. */
    boolean isHardwareSupported(Context context);

    /** Returns true if the current user is a profile. */
    boolean isProfile(Context context);
}
