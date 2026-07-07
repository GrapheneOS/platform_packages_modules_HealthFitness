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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.health.connect.HealthConnectManager;
import android.health.connect.HealthPermissions;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class PermissionUtilsTest {

    private PackageManager mPackageManager;
    private Context mContext;
    private MockedStatic<HealthConnectManager> mHealthConnectManagerMock;

    @Before
    public void setUp() {
        mPackageManager = mock(PackageManager.class);
        mContext = mock(Context.class);
        mHealthConnectManagerMock = mockStatic(HealthConnectManager.class);
    }

    @After
    public void tearDown() {
        mHealthConnectManagerMock.close();
    }

    @Test
    public void getValidRequestedHealthPermissions_fitnessReadPresent_historyIncluded() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_HISTORY
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.READ_STEPS,
                                HealthPermissions.READ_HEALTH_DATA_HISTORY));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result)
                .containsExactly(
                        HealthPermissions.READ_STEPS, HealthPermissions.READ_HEALTH_DATA_HISTORY);
    }

    @Test
    public void getValidRequestedHealthPermissions_noFitnessRead_historyFiltered() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.WRITE_STEPS,
                            HealthPermissions.READ_HEALTH_DATA_HISTORY
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.WRITE_STEPS,
                                HealthPermissions.READ_HEALTH_DATA_HISTORY));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result).containsExactly(HealthPermissions.WRITE_STEPS);
    }

    @Test
    public void getValidRequestedHealthPermissions_fitnessReadPresent_backgroundIncluded() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.READ_STEPS,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.READ_STEPS,
                                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result)
                .containsExactly(
                        HealthPermissions.READ_STEPS,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
    }

    @Test
    public void getValidRequestedHealthPermissions_medicalReadPresent_backgroundIncluded() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result)
                .containsExactly(
                        HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                        HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND);
    }

    @Test
    public void getValidRequestedHealthPermissions_noRead_backgroundFiltered() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.WRITE_STEPS,
                            HealthPermissions.WRITE_MEDICAL_DATA,
                            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.WRITE_STEPS,
                                HealthPermissions.WRITE_MEDICAL_DATA,
                                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result)
                .containsExactly(
                        HealthPermissions.WRITE_STEPS, HealthPermissions.WRITE_MEDICAL_DATA);
    }

    @Test
    public void getValidRequestedHealthPermissions_onlyMedicalReadPresent_historyFiltered() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                            HealthPermissions.READ_HEALTH_DATA_HISTORY
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                                HealthPermissions.READ_HEALTH_DATA_HISTORY));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result).containsExactly(HealthPermissions.READ_MEDICAL_DATA_VACCINES);
    }

    @Test
    public void getValidRequestedHealthPermissions_normalPermission_filtered() {
        PackageInfo packageInfo =
                createPackageInfo(
                        new String[] {
                            HealthPermissions.READ_STEPS, HealthPermissions.WRITE_DEVICE_UDI
                        });
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_DEVICE_UDI));

        Set<String> result =
                PermissionUtils.getValidRequestedHealthPermissions(mContext, packageInfo, false);

        assertThat(result).containsExactly(HealthPermissions.READ_STEPS);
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

    @Test
    public void getPackagesWithSharedUid_validPackage_returnsPackages() throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] expectedPackages = new String[] {"com.test.app", "com.test.app2"};

        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(expectedPackages);

        String[] result = PermissionUtils.getPackagesWithSharedUid(mPackageManager, testPackage);

        assertThat(result).isEqualTo(expectedPackages);
    }

    @Test
    public void getPackagesWithSharedUid_noOtherPackages_returnsSelf() throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;

        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(null);

        String[] result = PermissionUtils.getPackagesWithSharedUid(mPackageManager, testPackage);

        assertThat(result).isEqualTo(new String[] {testPackage});
    }

    @Test
    public void getPackagesWithSharedUid_packageNotFound_returnsSelf() throws Exception {
        String testPackage = "com.test.app";

        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenThrow(new PackageManager.NameNotFoundException());

        String[] result = PermissionUtils.getPackagesWithSharedUid(mPackageManager, testPackage);

        assertThat(result).isEqualTo(new String[] {testPackage});
    }

    @Test
    public void isPackageRequestingHealthPermissions_requestsHealth_returnsTrue() throws Exception {
        String testPackage = "com.test.app";
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        packageInfo.requestedPermissionsFlags = new int[] {0};
        when(mPackageManager.getPackageInfo(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(packageInfo);
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        boolean result =
                PermissionUtils.isPackageRequestingHealthPermissions(
                        mPackageManager, testPackage, mContext);

        assertThat(result).isTrue();
    }

    @Test
    public void isPackageRequestingHealthPermissions_noHealth_returnsFalse() throws Exception {
        String testPackage = "com.test.app";
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions = new String[] {"android.permission.INTERNET"};
        packageInfo.requestedPermissionsFlags = new int[] {0};
        when(mPackageManager.getPackageInfo(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(packageInfo);
        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        boolean result =
                PermissionUtils.isPackageRequestingHealthPermissions(
                        mPackageManager, testPackage, mContext);

        assertThat(result).isFalse();
    }

    @Test
    public void uidHasHealthPermissionsUsageIntent_missingIntentOnNonDeclaringPartner_returnsFalse()
            throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 requests health and HAS usage intent
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, true);
        // pkg2 does NOT request health, and DOES NOT have usage intent
        setupPackage(mPackageManager, "pkg2", new String[] {}, false);

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        boolean result =
                PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, mContext, 0);

        assertThat(result).isFalse();
    }

    @Test
    public void uidHasHealthPermissionsUsageIntent_containsCompliantSystemApp_returnsTrue()
            throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 is system app and HAS usage intent
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, true);
        android.content.pm.ApplicationInfo ai1 = new android.content.pm.ApplicationInfo();
        ai1.flags |= android.content.pm.ApplicationInfo.FLAG_SYSTEM;
        when(mPackageManager.getApplicationInfo(
                        eq("pkg1"), any(PackageManager.ApplicationInfoFlags.class)))
                .thenReturn(ai1);

        // pkg2 is NOT system app and DOES NOT have usage intent
        setupPackage(mPackageManager, "pkg2", new String[] {}, false);
        android.content.pm.ApplicationInfo ai2 = new android.content.pm.ApplicationInfo();
        when(mPackageManager.getApplicationInfo(
                        eq("pkg2"), any(PackageManager.ApplicationInfoFlags.class)))
                .thenReturn(ai2);

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        boolean result =
                PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, mContext, 0);

        assertThat(result).isTrue();
    }

    @Test
    public void uidHasHealthPermissionsUsageIntent_allPackagesHaveIntent_returnsTrue()
            throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // All packages have the intent
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, true);
        setupPackage(mPackageManager, "pkg2", new String[] {}, true);

        boolean result =
                PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, mContext, 0);

        assertThat(result).isTrue();
    }

    @Test
    public void uidHasHealthPermissionsUsageIntent_anyPackageMissingIntent_returnsFalse()
            throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2", "pkg3"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 and pkg2 have intent, but pkg3 (empty manifest) is missing it
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, true);
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.WRITE_STEPS}, true);
        setupPackage(mPackageManager, "pkg3", new String[] {}, false);

        boolean result =
                PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, mContext, 0);

        assertThat(result).isFalse();
    }

    @Test
    public void uidHasHealthPermissionsUsageIntent_missingIntent_returnsFalse() throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 requests health and HAS usage intent
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, true);
        // pkg2 requests health and DOES NOT have usage intent
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.READ_STEPS}, false);

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        boolean result =
                PermissionUtils.uidHasHealthPermissionsUsageIntent(
                        mPackageManager, testPackage, mContext, 0);

        assertThat(result).isFalse();
    }

    @Test
    public void getPackageDeclaringUsageIntentInUid_hasIntent_returnsPackage() throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        setupPackage(mPackageManager, "pkg1", new String[0], false);
        setupPackage(mPackageManager, "pkg2", new String[0], true);

        String result =
                PermissionUtils.getPackageDeclaringUsageIntentInUid(
                        mPackageManager, testPackage, 0);
        assertThat(result).isEqualTo("pkg2");
    }

    @Test
    public void getPackageDeclaringUsageIntentInUid_noIntent_returnsNull() throws Exception {
        String testPackage = "com.test.app";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        setupPackage(mPackageManager, "pkg1", new String[0], false);
        setupPackage(mPackageManager, "pkg2", new String[0], false);

        String result =
                PermissionUtils.getPackageDeclaringUsageIntentInUid(
                        mPackageManager, testPackage, 0);
        assertThat(result).isNull();
    }

    @Test
    public void getPackageDeclaringPermission_findsDeclarer_returnsPackage() throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 does not declare it
        setupPackage(mPackageManager, "pkg1", new String[] {}, false);
        // pkg2 declares it
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.READ_STEPS}, false);

        String result =
                PermissionUtils.getPackageDeclaringPermission(
                        mPackageManager, testPackage, HealthPermissions.READ_STEPS);

        assertThat(result).isEqualTo("pkg2");
    }

    @Test
    public void getDeclaredHealthPermissionsForUid_aggregatesAcrossUid() throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 requests READ_STEPS
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, false);
        // pkg2 requests WRITE_STEPS
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.WRITE_STEPS}, false);

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS));

        List<String> result =
                PermissionUtils.getDeclaredHealthPermissionsForUid(
                        mPackageManager, testPackage, mContext);

        assertThat(result)
                .containsExactly(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS);
    }

    @Test
    public void getGrantedHealthPermissionsForUid_aggregatesAcrossUid() throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);

        // pkg1 has READ_STEPS GRANTED
        PackageInfo info1 = createPackageInfo(new String[] {HealthPermissions.READ_STEPS});
        info1.requestedPermissionsFlags[0] = PackageInfo.REQUESTED_PERMISSION_GRANTED;
        when(mPackageManager.getPackageInfo(eq("pkg1"), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info1);

        // pkg2 has WRITE_STEPS GRANTED
        PackageInfo info2 = createPackageInfo(new String[] {HealthPermissions.WRITE_STEPS});
        info2.requestedPermissionsFlags[0] = PackageInfo.REQUESTED_PERMISSION_GRANTED;
        when(mPackageManager.getPackageInfo(eq("pkg2"), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info2);

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS));

        List<String> result =
                PermissionUtils.getGrantedHealthPermissionsForUid(
                        mPackageManager, testPackage, mContext);

        assertThat(result)
                .containsExactly(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS);
    }

    @Test
    public void getPackageDeclaringPermission_inputPackageDeclares_returnsInputPackage()
            throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);
        // Both pkg1 and pkg2 declare the permission
        setupPackage(mPackageManager, "pkg1", new String[] {HealthPermissions.READ_STEPS}, false);
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.READ_STEPS}, false);
        String result =
                PermissionUtils.getPackageDeclaringPermission(
                        mPackageManager, testPackage, HealthPermissions.READ_STEPS);
        // Verifies that the input package is preferred when multiple packages declare the
        // permission
        assertThat(result).isEqualTo("pkg1");
    }

    @Test
    public void getPackageDeclaringPermission_inputPackageNotFound_searchesOtherPackages()
            throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);
        // pkg1 throws NameNotFoundException
        when(mPackageManager.getPackageInfo(eq("pkg1"), any(PackageManager.PackageInfoFlags.class)))
                .thenThrow(new PackageManager.NameNotFoundException());
        // pkg2 declares the permission
        setupPackage(mPackageManager, "pkg2", new String[] {HealthPermissions.READ_STEPS}, false);
        String result =
                PermissionUtils.getPackageDeclaringPermission(
                        mPackageManager, testPackage, HealthPermissions.READ_STEPS);
        // Verifies that it falls back to searching other packages if the input package is not found
        assertThat(result).isEqualTo("pkg2");
    }

    @Test
    public void getPackageDeclaringPermission_noPackageDeclares_returnsInputPackage()
            throws Exception {
        String testPackage = "pkg1";
        int testUid = 12345;
        String[] packages = new String[] {"pkg1", "pkg2"};
        when(mPackageManager.getPackageUid(
                        eq(testPackage), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(testUid);
        when(mPackageManager.getPackagesForUid(testUid)).thenReturn(packages);
        // Neither pkg1 nor pkg2 declares the permission
        setupPackage(mPackageManager, "pkg1", new String[] {}, false);
        setupPackage(mPackageManager, "pkg2", new String[] {}, false);
        String result =
                PermissionUtils.getPackageDeclaringPermission(
                        mPackageManager, testPackage, HealthPermissions.READ_STEPS);
        // Verifies that it returns the original package name if no declarer is found
        assertThat(result).isEqualTo("pkg1");
    }

    @Test
    public void getUidToPermissionsMap_aggregatesCorrectly() {
        // App A (UID 1)
        PackageInfo infoA = createPackageInfo(new String[] {HealthPermissions.READ_STEPS});
        infoA.applicationInfo = new android.content.pm.ApplicationInfo();
        infoA.applicationInfo.uid = 1;

        // App B (UID 1)
        PackageInfo infoB = createPackageInfo(new String[] {HealthPermissions.WRITE_STEPS});
        infoB.applicationInfo = new android.content.pm.ApplicationInfo();
        infoB.applicationInfo.uid = 1;

        // App C (UID 2)
        PackageInfo infoC = createPackageInfo(new String[] {HealthPermissions.READ_SLEEP});
        infoC.applicationInfo = new android.content.pm.ApplicationInfo();
        infoC.applicationInfo.uid = 2;

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(
                        Set.of(
                                HealthPermissions.READ_STEPS,
                                HealthPermissions.WRITE_STEPS,
                                HealthPermissions.READ_SLEEP));

        Map<Integer, Set<String>> result =
                PermissionUtils.getUidToPermissionsMap(List.of(infoA, infoB, infoC), mContext);

        assertThat(result).hasSize(2);
        assertThat(result.get(1))
                .containsExactly(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS);
        assertThat(result.get(2)).containsExactly(HealthPermissions.READ_SLEEP);
    }

    @Test
    public void isFromSplitPermission_preM_reviewRequired_returnsTrue() {
        int flags = PackageManager.FLAG_PERMISSION_REVIEW_REQUIRED;
        assertThat(PermissionUtils.isFromSplitPermission(flags, Build.VERSION_CODES.LOLLIPOP))
                .isTrue();
    }

    @Test
    public void isFromSplitPermission_postM_revokeWhenRequested_returnsTrue() {
        int flags = PackageManager.FLAG_PERMISSION_REVOKE_WHEN_REQUESTED;
        assertThat(PermissionUtils.isFromSplitPermission(flags, Build.VERSION_CODES.M)).isTrue();
    }

    @Test
    public void isFromSplitPermission_notSplit_returnsFalse() {
        int flags = 0;
        assertThat(PermissionUtils.isFromSplitPermission(flags, Build.VERSION_CODES.M)).isFalse();
    }

    private void setupPackage(PackageManager pm, String pkgName, String[] perms, boolean hasIntent)
            throws Exception {
        PackageInfo info = new PackageInfo();
        info.requestedPermissions = perms;
        info.requestedPermissionsFlags = new int[perms.length];
        when(pm.getPackageInfo(eq(pkgName), any(PackageManager.PackageInfoFlags.class)))
                .thenReturn(info);

        if (hasIntent) {
            when(pm.queryIntentActivities(
                            argThat(
                                    intent ->
                                            intent != null
                                                    && pkgName.equals(intent.getPackage())
                                                    && Intent.ACTION_VIEW_PERMISSION_USAGE.equals(
                                                            intent.getAction())),
                            any(PackageManager.ResolveInfoFlags.class)))
                    .thenReturn(List.of(new ResolveInfo()));
        } else {
            when(pm.queryIntentActivities(
                            argThat(
                                    intent ->
                                            intent != null
                                                    && pkgName.equals(intent.getPackage())
                                                    && Intent.ACTION_VIEW_PERMISSION_USAGE.equals(
                                                            intent.getAction())),
                            any(PackageManager.ResolveInfoFlags.class)))
                    .thenReturn(Collections.emptyList());
        }
    }

    @Test
    public void getRequestedHealthPermissions_flagsNullIncludeImplicit_returnsPermissions() {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions = new String[] {HealthPermissions.READ_STEPS};
        packageInfo.requestedPermissionsFlags = null;

        when(HealthConnectManager.getHealthPermissions(mContext))
                .thenReturn(Set.of(HealthPermissions.READ_STEPS));

        Set<String> result =
                PermissionUtils.getRequestedHealthPermissions(mContext, packageInfo, true);

        assertThat(result).containsExactly(HealthPermissions.READ_STEPS);
    }

    private PackageInfo createPackageInfo(String[] requestedPermissions) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.requestedPermissions = requestedPermissions;
        packageInfo.requestedPermissionsFlags = new int[requestedPermissions.length];
        return packageInfo;
    }
}
