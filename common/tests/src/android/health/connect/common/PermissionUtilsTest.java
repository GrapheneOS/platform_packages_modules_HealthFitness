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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.health.connect.HealthConnectManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PermissionUtilsTest {

    private PackageManager mPackageManager;

    @Before
    public void setUp() {
        mPackageManager = mock(PackageManager.class);
    }

    @Test
    public void getHealthPermissionsUsageIntent_nullPackage_returnsIntentWithoutPackage() {
        Intent intent = PermissionUtils.getHealthPermissionsUsageIntent(null);

        assertThat(intent.getAction()).isEqualTo(Intent.ACTION_VIEW_PERMISSION_USAGE);
        assertThat(intent.getCategories())
                .contains(HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS);
        assertThat(intent.getPackage()).isNull();
    }

    @Test
    public void getHealthPermissionsUsageIntent_withPackage_returnsIntentWithPackage() {
        String testPackage = "com.test.app";
        Intent intent = PermissionUtils.getHealthPermissionsUsageIntent(testPackage);

        assertThat(intent.getAction()).isEqualTo(Intent.ACTION_VIEW_PERMISSION_USAGE);
        assertThat(intent.getCategories())
                .contains(HealthConnectManager.CATEGORY_HEALTH_PERMISSIONS);
        assertThat(intent.getPackage()).isEqualTo(testPackage);
    }

    @Test
    public void hasHealthPermissionsUsageIntent_hasActivities_returnsTrue() {
        String testPackage = "com.test.app";
        long flags = PackageManager.MATCH_ALL;

        List<ResolveInfo> mockResolveInfos = List.of(new ResolveInfo());
        when(mPackageManager.queryIntentActivities(
                        any(Intent.class), any(PackageManager.ResolveInfoFlags.class)))
                .thenReturn(mockResolveInfos);

        boolean result =
                PermissionUtils.hasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, flags);

        assertThat(result).isTrue();
    }

    @Test
    public void hasHealthPermissionsUsageIntent_noActivities_returnsFalse() {
        String testPackage = "com.test.app";
        long flags = PackageManager.MATCH_ALL;

        when(mPackageManager.queryIntentActivities(
                        any(Intent.class), any(PackageManager.ResolveInfoFlags.class)))
                .thenReturn(Collections.emptyList());

        boolean result =
                PermissionUtils.hasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, flags);

        assertThat(result).isFalse();
    }
}
