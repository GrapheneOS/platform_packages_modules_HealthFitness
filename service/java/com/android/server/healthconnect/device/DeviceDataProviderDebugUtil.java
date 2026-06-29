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

package com.android.server.healthconnect.device;

import android.annotation.FlaggedApi;
import android.annotation.Hide;
import android.health.connect.device.DeviceDataTypeAdvertisement;
import android.health.connect.internal.datatypes.AppInfoInternal;
import android.os.Build;

import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper.DeviceInfo;
import com.android.server.healthconnect.fitness.helpers.DeviceDataSourcesHelper;

import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Hide
@FlaggedApi(Flags.FLAG_DDP_DEBUG_UTIL)
public class DeviceDataProviderDebugUtil {
    private final DeviceInfoHelper mDeviceInfoHelper;
    private final AppInfoHelper mAppInfoHelper;
    private final DeviceDataSourcesHelper mDeviceDataSourcesHelper;

    public DeviceDataProviderDebugUtil(
            DeviceInfoHelper deviceInfoHelper,
            AppInfoHelper appInfoHelper,
            DeviceDataSourcesHelper deviceDataSourcesHelper) {
        mDeviceInfoHelper = deviceInfoHelper;
        mAppInfoHelper = appInfoHelper;
        mDeviceDataSourcesHelper = deviceDataSourcesHelper;
    }

    /** Dumps device data sources database information in bug reports or for debugging. */
    @Hide
    public void dump(PrintWriter pw) {
        if (!Flags.ddpDebugUtil() || "user".equals(Build.TYPE)) {
            return;
        }

        // TODO(b/452314599): print device data providers

        // fetch device info lookup
        Map<Long, DeviceInfo> deviceInfoMap = mDeviceInfoHelper.getIdDeviceInfoMap();
        Map<Long, Map<String, List<DeviceDataTypeAdvertisement>>> appInfoIdToDdpAds =
                mDeviceDataSourcesHelper.getDeviceDataTypeAdvertisements();

        pw.println("Health Connect device data sources info");
        if (appInfoIdToDdpAds.isEmpty()) {
            pw.println("No apps");
            return;
        }

        for (Long appInfoId : appInfoIdToDdpAds.keySet()) {
            AppInfoInternal appInfo = mAppInfoHelper.getAppInfoFromId(appInfoId);
            if (appInfo == null) {
                continue;
            }
            pw.printf(Locale.ROOT, "  App info id: %d%n", appInfo.getId());
            pw.printf(Locale.ROOT, "  App name: %s%n", appInfo.getName());
            pw.printf(Locale.ROOT, "  Package name: %s%n", appInfo.getPackageName());
            pw.printf(Locale.ROOT, "  Record types used: %s%n%n", appInfo.getRecordTypesUsed());
            if (appInfo.getDeviceInfoId() != null) {
                DeviceInfo deviceInfo = deviceInfoMap.get(appInfo.getDeviceInfoId());
                if (deviceInfo != null) {
                    pw.printf(Locale.ROOT, "  Device info id: %d%n", appInfo.getDeviceInfoId());
                    pw.printf(Locale.ROOT, "  Display name: %s%n", deviceInfo.getDisplayName());
                    pw.printf(Locale.ROOT, "  Model: %s%n", deviceInfo.getModel());
                    pw.printf(Locale.ROOT, "  Device type: %d%n", deviceInfo.getDeviceType());
                    pw.printf(Locale.ROOT, "  Manufacturer: %s%n", deviceInfo.getManufacturer());
                    pw.printf(Locale.ROOT, "  Device id: %s%n%n", deviceInfo.getDeviceId());
                }
            }
        }
    }
}
