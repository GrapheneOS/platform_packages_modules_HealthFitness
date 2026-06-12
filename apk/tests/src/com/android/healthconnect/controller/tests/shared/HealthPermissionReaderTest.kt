/*
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.healthconnect.controller.tests.shared

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED
import android.content.pm.PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED
import android.content.pm.ResolveInfo
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.HealthPermissions.MANAGE_HEALTH_PERMISSIONS
import android.health.connect.HealthPermissions.READ_PLANNED_EXERCISE
import android.health.connect.HealthPermissions.READ_SKIN_TEMPERATURE
import android.health.connect.HealthPermissions.WRITE_DEVICE_UDI
import android.health.connect.HealthPermissions.WRITE_PLANNED_EXERCISE
import android.health.connect.HealthPermissions.WRITE_SKIN_TEMPERATURE
import android.healthconnect.testing.unittest.mocks.HealthPermissionsMocker
import android.os.Build
import android.os.Process
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity
import com.android.healthconnect.controller.permissions.api.GetHealthPermissionsFlagsUseCase
import com.android.healthconnect.controller.permissions.api.SetHealthPermissionsUserFixedFlagValueUseCase
import com.android.healthconnect.controller.permissions.data.HealthPermission
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppPermissionsType.COMBINED_PERMISSIONS
import com.android.healthconnect.controller.shared.app.AppPermissionsType.FITNESS_PERMISSIONS_ONLY
import com.android.healthconnect.controller.shared.app.AppPermissionsType.MEDICAL_PERMISSIONS_ONLY
import com.android.healthconnect.controller.tests.utils.BODY_SENSORS_AND_HEALTH_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.BODY_SENSORS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.NO_PERMISSIONS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_2
import com.android.healthconnect.controller.tests.utils.UNSUPPORTED_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.WEAR_TEST_APP_PACKAGE_NAME
import com.android.healthfitness.flags.AconfigFlagHelper
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HealthPermissionReaderTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)

    @get:Rule val setFlagsRule = SetFlagsRule()

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Inject lateinit var permissionReader: HealthPermissionReader
    private lateinit var context: Context

    private val mockContext: Context = mock()
    private val mockPackageManager: PackageManager = mock()
    private val getHealthPermissionsFlagsUseCase: GetHealthPermissionsFlagsUseCase = mock()
    private val setHealthPermissionsUserFixedFlagValueUseCase:
        SetHealthPermissionsUserFixedFlagValueUseCase =
        mock()

    private val appsWithIntent = mutableSetOf<String>()

    @Before
    fun setup() {
        runWithShellPermissionIdentity({ hiltRule.inject() }, MANAGE_HEALTH_PERMISSIONS)
        context = InstrumentationRegistry.getInstrumentation().context
        appsWithIntent.clear()
    }

    @After
    fun tearDown() {
        HealthConnectManager.resetHealthPermissionsCache()
    }

    @Test
    fun getValidHealthPermissions_returnsAllHealthAndAdditionalPermissions() = runTest {
        assertThat(permissionReader.getValidHealthPermissions(TEST_APP_PACKAGE_NAME))
            .containsExactly(
                HealthPermissions.READ_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.READ_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                HealthPermissions.READ_SLEEP.toHealthPermission(),
                HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                HealthPermission.AdditionalPermission.READ_EXERCISE_ROUTES,
                HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_HISTORY,
                HealthPermissions.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_CONDITIONS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_LABORATORY_RESULTS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_MEDICATIONS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_PERSONAL_DETAILS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_PRACTITIONER_DETAILS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_PREGNANCY.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_PROCEDURES.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_SOCIAL_HISTORY.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_VACCINES.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_VISITS.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_VITAL_SIGNS.toHealthPermission(),
                HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                HealthPermissions.READ_SKIN_TEMPERATURE.toHealthPermission(),
                HealthPermissions.WRITE_SKIN_TEMPERATURE.toHealthPermission(),
                HealthPermissions.READ_PLANNED_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_PLANNED_EXERCISE.toHealthPermission(),
            )
    }

    @Test
    fun getDeclaredHealthPermissions_returnsAllHealthAndAdditionalPermissions() {
        assertThat(permissionReader.getDeclaredHealthPermissions(TEST_APP_PACKAGE_NAME))
            .containsExactly(
                HealthPermissions.READ_ACTIVE_CALORIES_BURNED,
                HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED,
                HealthPermissions.READ_EXERCISE,
                HealthPermissions.WRITE_EXERCISE,
                HealthPermissions.READ_SLEEP,
                HealthPermissions.WRITE_SLEEP,
                HealthPermissions.READ_EXERCISE_ROUTES,
                HealthPermissions.WRITE_EXERCISE_ROUTE,
                HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
                HealthPermissions.READ_MEDICAL_DATA_ALLERGIES_INTOLERANCES,
                HealthPermissions.READ_MEDICAL_DATA_CONDITIONS,
                HealthPermissions.READ_MEDICAL_DATA_LABORATORY_RESULTS,
                HealthPermissions.READ_MEDICAL_DATA_MEDICATIONS,
                HealthPermissions.READ_MEDICAL_DATA_PERSONAL_DETAILS,
                HealthPermissions.READ_MEDICAL_DATA_PRACTITIONER_DETAILS,
                HealthPermissions.READ_MEDICAL_DATA_PREGNANCY,
                HealthPermissions.READ_MEDICAL_DATA_PROCEDURES,
                HealthPermissions.READ_MEDICAL_DATA_SOCIAL_HISTORY,
                HealthPermissions.READ_MEDICAL_DATA_VACCINES,
                HealthPermissions.READ_MEDICAL_DATA_VISITS,
                HealthPermissions.READ_MEDICAL_DATA_VITAL_SIGNS,
                HealthPermissions.WRITE_MEDICAL_DATA,
                HealthPermissions.READ_SKIN_TEMPERATURE,
                HealthPermissions.WRITE_SKIN_TEMPERATURE,
                HealthPermissions.READ_PLANNED_EXERCISE,
                HealthPermissions.WRITE_PLANNED_EXERCISE,
                HealthPermissions.READ_HEALTH_DATA_HISTORY,
            )
    }

    @Test
    fun getHealthPermissions_activityIntensityFlagsEnabled_returnsPermissions() {
        assertThat(permissionReader.getHealthPermissions())
            .containsAtLeast(
                HealthPermissions.READ_ACTIVITY_INTENSITY,
                HealthPermissions.WRITE_ACTIVITY_INTENSITY,
            )
    }

    @RequiresFlagsEnabled(Flags.FLAG_ALCOHOL_CONSUMPTION)
    @Test
    fun getHealthPermissions_alcoholConsumptionFlagsEnabled_returnsPermissions() {
        assertThat(permissionReader.getHealthPermissions())
            .containsAtLeast(
                HealthPermissions.READ_ALCOHOL_CONSUMPTION,
                HealthPermissions.WRITE_ALCOHOL_CONSUMPTION,
            )
    }

    @RequiresFlagsDisabled(Flags.FLAG_ALCOHOL_CONSUMPTION)
    @Test
    fun getHealthPermissions_alcoholConsumptionFlagDisabled_doesNotReturnPermissions() {
        assertThat(permissionReader.getHealthPermissions())
            .containsNoneOf(
                HealthPermissions.READ_ALCOHOL_CONSUMPTION,
                HealthPermissions.WRITE_ALCOHOL_CONSUMPTION,
            )
    }

    @RequiresFlagsEnabled(Flags.FLAG_CYCLE_PHASES_FLAG)
    @Test
    fun getHealthPermissions_cyclePhasesEnabled_returnsPermissions() {
        assumeTrue(
            "Skipping tests because cycle phases is disabled",
            AconfigFlagHelper.isCyclePhasesEnabled(),
        )
        assertThat(permissionReader.getHealthPermissions())
            .containsAtLeast(
                HealthPermissions.READ_MENSTRUAL_CYCLE_PHASE,
                HealthPermissions.WRITE_MENSTRUAL_CYCLE_PHASE,
            )
    }

    @RequiresFlagsDisabled(Flags.FLAG_CYCLE_PHASES_FLAG)
    @Test
    fun getHealthPermissions_cyclePhasesDisabled_doesNotReturnPermissions() {
        assumeFalse(
            "Skipping tests because cycle phases is enabled",
            AconfigFlagHelper.isCyclePhasesEnabled(),
        )
        assertThat(permissionReader.getHealthPermissions())
            .containsNoneOf(
                HealthPermissions.READ_MENSTRUAL_CYCLE_PHASE,
                HealthPermissions.WRITE_MENSTRUAL_CYCLE_PHASE,
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun isRationalIntentDeclared_withIntent_returnsTrue() {
        assertThat(permissionReader.isRationaleIntentDeclared(TEST_APP_PACKAGE_NAME)).isTrue()
    }

    @Test
    @DisableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun isRationalIntentDeclared_noIntent_returnsTrue() {
        assertThat(permissionReader.isRationaleIntentDeclared(UNSUPPORTED_TEST_APP_PACKAGE_NAME))
            .isFalse()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_handHeldDevices_returnsSupportedApps() = runTest {
        assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
        runWithShellPermissionIdentity(
            {
                assertThat(permissionReader.getAppsWithHealthPermissions().keys)
                    .containsAtLeast(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2)
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_handHeldDevices_replaceBodySensors_returnsSplitPermissionApps() =
        runTest {
            assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
            runWithShellPermissionIdentity(
                {
                    assertThat(permissionReader.getAppsWithHealthPermissions().keys)
                        .containsAtLeast(
                            TEST_APP_PACKAGE_NAME,
                            TEST_APP_PACKAGE_NAME_2,
                            BODY_SENSORS_TEST_APP_PACKAGE_NAME,
                        )
                },
                MANAGE_HEALTH_PERMISSIONS,
            )
        }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_handHeldDevices_returnWithIsSystemApp() = runTest {
        assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
        clearFlag(
            BODY_SENSORS_TEST_APP_PACKAGE_NAME,
            HealthPermissions.READ_HEART_RATE,
            FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED,
        )
        clearFlag(
            BODY_SENSORS_TEST_APP_PACKAGE_NAME,
            HealthPermissions.READ_HEART_RATE,
            FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED,
        )
        clearFlag(
            BODY_SENSORS_TEST_APP_PACKAGE_NAME,
            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
            FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED,
        )
        clearFlag(
            BODY_SENSORS_TEST_APP_PACKAGE_NAME,
            HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND,
            FLAG_PERMISSION_USER_SENSITIVE_WHEN_DENIED,
        )

        runWithShellPermissionIdentity(
            {
                val appsWithHealthPermissions = permissionReader.getAppsWithHealthPermissions()
                assertThat(appsWithHealthPermissions)
                    .containsEntry(BODY_SENSORS_TEST_APP_PACKAGE_NAME, true)
                assertThat(appsWithHealthPermissions).containsEntry(TEST_APP_PACKAGE_NAME, false)
                assertThat(appsWithHealthPermissions).containsEntry(TEST_APP_PACKAGE_NAME_2, false)
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_returnsDistinctApps() = runTest {
        runWithShellPermissionIdentity(
            {
                val apps = permissionReader.getAppsWithHealthPermissions().keys
                assertThat(ArrayList(apps)).isEqualTo(apps.distinct())
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_handHeldDevices_doesNotReturnUnsupportedOrSplitPermissionApps() =
        runTest {
            assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))

            val healthApps: MutableList<String> = mutableListOf()
            runWithShellPermissionIdentity(
                { healthApps.addAll(permissionReader.getAppsWithHealthPermissions().keys) },
                MANAGE_HEALTH_PERMISSIONS,
            )
            assertThat(healthApps).doesNotContain(UNSUPPORTED_TEST_APP_PACKAGE_NAME)
            assertThat(healthApps).doesNotContain(BODY_SENSORS_TEST_APP_PACKAGE_NAME)
        }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_handHeldDevices_doesNotReturnUnsupportedApps() = runTest {
        assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
        runWithShellPermissionIdentity(
            {
                assertThat(permissionReader.getAppsWithHealthPermissions().keys)
                    .doesNotContain(UNSUPPORTED_TEST_APP_PACKAGE_NAME)
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS, Flags.FLAG_SHARED_UID_SUPPORT)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithHealthPermissions_returnAppsRequestingHealthPermissions_wearDevices() = runTest {
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))

        runWithShellPermissionIdentity(
            {
                val wearAppsWithHealthPermissions =
                    permissionReader.getAppsWithHealthPermissions().keys
                assertThat(wearAppsWithHealthPermissions)
                    .containsAtLeast(
                        TEST_APP_PACKAGE_NAME,
                        TEST_APP_PACKAGE_NAME_2,
                        BODY_SENSORS_TEST_APP_PACKAGE_NAME, // Test split permissiom from
                        // BODY_SENSORS
                        WEAR_TEST_APP_PACKAGE_NAME,
                    )
                // An app is not considered a wear app with health permissions if not requesting a
                // system
                // health permission, regardless of declaring an intent filter
                assertThat(wearAppsWithHealthPermissions)
                    .doesNotContain(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME)
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(maxSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_preBaklava_notSplitPermissionApp() = runTest {
        runWithShellPermissionIdentity(
            {
                assertThat(
                        permissionReader.isBodySensorSplitPermissionApp(
                            BODY_SENSORS_TEST_APP_PACKAGE_NAME
                        )
                    )
                    .isFalse()
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_postBaklava_readHrApp_notSplitPermissionApp() = runTest {
        runWithShellPermissionIdentity(
            {
                assertThat(
                        permissionReader.isBodySensorSplitPermissionApp(WEAR_TEST_APP_PACKAGE_NAME)
                    )
                    .isFalse()
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_postBaklava_bodySensorAndBackgroundApp_returnsSplitPermissionApp() =
        runTest {
            runWithShellPermissionIdentity(
                {
                    assertThat(
                            permissionReader.isBodySensorSplitPermissionApp(
                                BODY_SENSORS_TEST_APP_PACKAGE_NAME
                            )
                        )
                        .isTrue()
                },
                MANAGE_HEALTH_PERMISSIONS,
            )
        }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_postBaklava_returnsNotSplitPermissionApp() = runTest {
        runWithShellPermissionIdentity(
            {
                assertThat(permissionReader.isBodySensorSplitPermissionApp(TEST_APP_PACKAGE_NAME))
                    .isFalse()
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_postBaklava_bodySensorAndHealthApp_notSplitPermissionApp() =
        runTest {
            runWithShellPermissionIdentity(
                {
                    assertThat(
                            permissionReader.isBodySensorSplitPermissionApp(
                                BODY_SENSORS_AND_HEALTH_TEST_APP_PACKAGE_NAME
                            )
                        )
                        .isFalse()
                },
                MANAGE_HEALTH_PERMISSIONS,
            )
        }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun isBodySensorSplitPermissionApp_returnsSplitPermissionApp() = runTest {
        assumeFalse(context.packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH))
        runWithShellPermissionIdentity(
            {
                assertThat(permissionReader.getAppsWithHealthPermissions().keys)
                    .containsAtLeast(
                        TEST_APP_PACKAGE_NAME,
                        TEST_APP_PACKAGE_NAME_2,
                        BODY_SENSORS_TEST_APP_PACKAGE_NAME,
                    )
            },
            MANAGE_HEALTH_PERMISSIONS,
        )
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    fun getSystemHealthPermissions_returnSystemHealthPermissions() = runTest {
        assertThat(permissionReader.getSystemHealthPermissions())
            .containsExactly(
                HealthPermissions.READ_HEART_RATE,
                HealthPermissions.READ_OXYGEN_SATURATION,
                HealthPermissions.READ_SKIN_TEMPERATURE,
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithFitnessPermissions_returnsSupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithFitnessPermissions())
            .containsAtLeast(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithFitnessPermissions_returnsDistinctApps() = runTest {
        val apps = permissionReader.getAppsWithFitnessPermissions()
        assertThat(apps).isEqualTo(apps.distinct())
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithFitnessPermissions_doesNotReturnUnsupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithFitnessPermissions())
            .doesNotContain(UNSUPPORTED_TEST_APP_PACKAGE_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithFitnessPermissions_doesNotReturnMedicalPermissionApps() = runTest {
        assertThat(permissionReader.getAppsWithFitnessPermissions())
            .doesNotContain(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithMedicalPermissions_returnsSupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithMedicalPermissions())
            .containsAtLeast(TEST_APP_PACKAGE_NAME, MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithMedicalPermissions_returnsDistinctApps() = runTest {
        val apps = permissionReader.getAppsWithMedicalPermissions()
        assertThat(apps).isEqualTo(apps.distinct())
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithMedicalPermissions_doesNotReturnUnsupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithMedicalPermissions())
            .doesNotContain(UNSUPPORTED_TEST_APP_PACKAGE_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithOldHealthPermissions_returnsOldSupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithOldHealthPermissions())
            .contains(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithOldHealthPermissions_returnsDistinctApps() = runTest {
        val apps = permissionReader.getAppsWithOldHealthPermissions()
        assertThat(apps).isEqualTo(apps.distinct())
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithOldHealthPermissions_doesNotReturnAppsWithNewPermissions() = runTest {
        assertThat(permissionReader.getAppsWithOldHealthPermissions())
            .containsNoneOf(TEST_APP_PACKAGE_NAME, TEST_APP_PACKAGE_NAME_2)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    // TODO(b/516739915): Remove test app installation if test removal results in unused callers
    fun getAppsWithOldHealthPermissions_doesNotReturnUnsupportedApps() = runTest {
        assertThat(permissionReader.getAppsWithOldHealthPermissions())
            .doesNotContain(UNSUPPORTED_TEST_APP_PACKAGE_NAME)
    }

    @Test
    fun shouldHidePermission_whenFeatureEnabled_returnsFalse() = runTest {
        assertThat(permissionReader.shouldHidePermission(READ_SKIN_TEMPERATURE)).isFalse()
        assertThat(permissionReader.shouldHidePermission(WRITE_SKIN_TEMPERATURE)).isFalse()

        assertThat(permissionReader.shouldHidePermission(READ_PLANNED_EXERCISE)).isFalse()
        assertThat(permissionReader.shouldHidePermission(WRITE_PLANNED_EXERCISE)).isFalse()
    }

    @Test
    fun shouldHidePermission_deviceUdi_returnsTrue() = runTest {
        assertThat(permissionReader.shouldHidePermission(WRITE_DEVICE_UDI)).isTrue()
    }

    @Test
    fun maybeFilterOutAdditionalIfNotValid_fitnessReadDeclared_doesNotChangeList() {
        val declaredPermissions =
            listOf(
                HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                HealthPermissions.READ_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                HealthPermissions.READ_SLEEP.toHealthPermission(),
                HealthPermissions.READ_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_VACCINES.toHealthPermission(),
                HealthPermission.AdditionalPermission.READ_EXERCISE_ROUTES,
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_HISTORY,
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
            )
        val result = permissionReader.maybeFilterOutAdditionalIfNotValid(declaredPermissions)
        assertThat(result).containsExactlyElementsIn(declaredPermissions)
    }

    @Test
    fun maybeFilterOutAdditionalIfNotValid_noReadDeclared_filtersOutHistoryAndBackground() {
        val declaredPermissions =
            listOf(
                HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_HISTORY,
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
            )
        val result = permissionReader.maybeFilterOutAdditionalIfNotValid(declaredPermissions)
        assertThat(result)
            .containsExactlyElementsIn(
                listOf(
                    HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                    HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                    HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                    HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                    HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                )
            )
    }

    @Test
    fun maybeFilterOutAdditionalIfNotValid_noFitnessReadDeclared_filtersOutHistory() {
        val declaredPermissions =
            listOf(
                HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                HealthPermissions.READ_MEDICAL_DATA_VACCINES.toHealthPermission(),
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_HISTORY,
                HealthPermission.AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
            )
        val result = permissionReader.maybeFilterOutAdditionalIfNotValid(declaredPermissions)
        assertThat(result)
            .containsExactlyElementsIn(
                listOf(
                    HealthPermissions.WRITE_EXERCISE_ROUTE.toHealthPermission(),
                    HealthPermissions.WRITE_EXERCISE.toHealthPermission(),
                    HealthPermissions.WRITE_SLEEP.toHealthPermission(),
                    HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED.toHealthPermission(),
                    HealthPermissions.WRITE_MEDICAL_DATA.toHealthPermission(),
                    HealthPermissions.READ_MEDICAL_DATA_VACCINES.toHealthPermission(),
                    HealthPermission.AdditionalPermission.READ_HEALTH_DATA_IN_BACKGROUND,
                )
            )
    }

    @Test
    fun getAppPermissionsType_returnsCombinedPermissions() = runTest {
        assertThat(permissionReader.getAppPermissionsType(TEST_APP_PACKAGE_NAME))
            .isEqualTo(COMBINED_PERMISSIONS)
    }

    @Test
    fun getAppPermissionsType_medicalPermissionsOnlyApp_returnsMedicalPermissions() = runTest {
        assertThat(
                permissionReader.getAppPermissionsType(MEDICAL_PERMISSIONS_TEST_APP_PACKAGE_NAME)
            )
            .isEqualTo(MEDICAL_PERMISSIONS_ONLY)
    }

    @Test
    fun getAppPermissionsType_noPermissions_returnsFitnessPermissions() = runTest {
        assertThat(permissionReader.getAppPermissionsType(NO_PERMISSIONS_TEST_APP_PACKAGE_NAME))
            .isEqualTo(FITNESS_PERMISSIONS_ONLY)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun getDeclaredHealthPermissions_sharedUid_aggregatesAcrossUid() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        setupPackage(pkg1, arrayOf(HealthPermissions.READ_STEPS))
        setupPackage(pkg2, arrayOf(HealthPermissions.WRITE_STEPS))

        val result = permissionReader.getDeclaredHealthPermissions(pkg1)
        assertThat(result)
            .containsExactly(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun isRationaleIntentDeclared_sharedUid_returnsFalseIfAnyAppLacksIt() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        setupPackage(pkg1, emptyArray(), hasIntent = false)
        setupPackage(pkg2, emptyArray(), hasIntent = true)

        assertThat(permissionReader.isRationaleIntentDeclared(pkg1)).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun getAppsWithHealthPermissions_sharedUid_selectiveVeto_hidesGroupIfIntentMissing() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        // pkg1 requests READ_STEPS but has NO intent
        setupPackage(pkg1, arrayOf(HealthPermissions.READ_STEPS), hasIntent = false)
        // pkg2 has intent but no health permissions
        setupPackage(pkg2, emptyArray(), hasIntent = true)

        whenever(mockPackageManager.getInstalledPackagesAsUser(any<Int>(), any<Int>()))
            .thenReturn(
                listOf(
                    getPackageInfo(pkg1, arrayOf(HealthPermissions.READ_STEPS)),
                    getPackageInfo(pkg2, emptyArray()),
                )
            )

        val result = permissionReader.getAppsWithHealthPermissions()
        // pkg1 requests health permissions but lacks intent -> Veto group
        assertThat(result).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun getAppsWithHealthPermissions_sharedUid_selectiveVeto_hidesGroupIfPartnerLacksIntent() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        // pkg1 requests READ_STEPS and HAS intent
        setupPackage(pkg1, arrayOf(HealthPermissions.READ_STEPS), hasIntent = true)
        // pkg2 has NO health permissions and lacks intent
        setupPackage(pkg2, emptyArray(), hasIntent = false)

        whenever(mockPackageManager.getInstalledPackagesAsUser(any<Int>(), any<Int>()))
            .thenReturn(
                listOf(
                    getPackageInfo(pkg1, arrayOf(HealthPermissions.READ_STEPS)),
                    getPackageInfo(pkg2, emptyArray()),
                )
            )

        val result = permissionReader.getAppsWithHealthPermissions()
        // pkg2 is in the same UID group, requests nothing, but lacks intent -> Veto group
        assertThat(result).isEmpty()
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun getAppsWithHealthPermissions_sharedUid_inheritance_addsNonHealthApp() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        // pkg1 requests READ_STEPS and HAS intent
        setupPackage(pkg1, arrayOf(HealthPermissions.READ_STEPS), hasIntent = true)
        // pkg2 has NO health permissions but HAS intent
        setupPackage(pkg2, emptyArray(), hasIntent = true)

        whenever(mockPackageManager.getInstalledPackagesAsUser(any<Int>(), any<Int>()))
            .thenReturn(
                listOf(
                    getPackageInfo(pkg1, arrayOf(HealthPermissions.READ_STEPS)),
                    getPackageInfo(pkg2, emptyArray()),
                )
            )

        // Mock flags for isSystem check
        whenever(getHealthPermissionsFlagsUseCase(eq(pkg1), any()))
            .thenReturn(mapOf(HealthPermissions.READ_STEPS to 0))

        val result = permissionReader.getAppsWithHealthPermissions()
        // Both apps should be added via inheritance
        assertThat(result.keys).containsExactly(pkg1, pkg2)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT)
    fun getAppsWithHealthPermissions_sharedUid_systemAppExemption_showsAllPackages() {
        val systemPkg = "com.google.android.gms"
        val partnerPkg = "com.google.android.gms.partner"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(systemPkg, partnerPkg))

        // systemPkg is system app, requests READ_STEPS, and HAS intent
        setupPackage(systemPkg, arrayOf(HealthPermissions.READ_STEPS), hasIntent = true)
        // partnerPkg is NOT system app, requests nothing, and lacks intent
        setupPackage(partnerPkg, emptyArray(), hasIntent = false)

        whenever(mockPackageManager.getInstalledPackagesAsUser(any<Int>(), any<Int>()))
            .thenReturn(
                listOf(
                    getPackageInfo(systemPkg, arrayOf(HealthPermissions.READ_STEPS)),
                    getPackageInfo(partnerPkg, emptyArray()),
                )
            )

        // Mock flags for isSystem check (non-user sensitive)
        // We make it user-sensitive so it is shown in the UI
        whenever(getHealthPermissionsFlagsUseCase(eq(systemPkg), any()))
            .thenReturn(
                mapOf(
                    HealthPermissions.READ_STEPS to
                        PackageManager.FLAG_PERMISSION_USER_SENSITIVE_WHEN_GRANTED
                )
            )

        val systemAi =
            android.content.pm.ApplicationInfo().apply {
                flags = flags or android.content.pm.ApplicationInfo.FLAG_SYSTEM
            }
        val partnerAi = android.content.pm.ApplicationInfo()

        whenever(
                mockPackageManager.getApplicationInfo(
                    eq(systemPkg),
                    any<PackageManager.ApplicationInfoFlags>(),
                )
            )
            .thenReturn(systemAi)
        whenever(mockPackageManager.getApplicationInfo(eq(systemPkg), any<Int>()))
            .thenReturn(systemAi)
        whenever(
                mockPackageManager.getApplicationInfo(
                    eq(partnerPkg),
                    any<PackageManager.ApplicationInfoFlags>(),
                )
            )
            .thenReturn(partnerAi)
        whenever(mockPackageManager.getApplicationInfo(eq(partnerPkg), any<Int>()))
            .thenReturn(partnerAi)

        val result = permissionReader.getAppsWithHealthPermissions()

        // Both system app and partner should be shown
        assertThat(result.keys).containsExactly(systemPkg, partnerPkg)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHARED_UID_SUPPORT, Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun getValidHealthPermissions_sharedUid_aggregatesAcrossUid() {
        val pkg1 = "pkg1"
        val pkg2 = "pkg2"
        val testUid = 12345

        setupMockedReader()
        setupSharedUid(testUid, listOf(pkg1, pkg2))
        setupPackage(pkg1, arrayOf(HealthPermissions.READ_STEPS))
        setupPackage(pkg2, arrayOf(HealthPermissions.WRITE_STEPS))

        val result = permissionReader.getValidHealthPermissions(pkg1)
        assertThat(result)
            .containsExactly(
                HealthPermissions.READ_STEPS.toHealthPermission(),
                HealthPermissions.WRITE_STEPS.toHealthPermission(),
            )
    }

    private fun setupMockedReader() {
        whenever(mockContext.packageManager).thenReturn(mockPackageManager)
        whenever(mockContext.applicationContext).thenReturn(mockContext)

        HealthPermissionsMocker.mockPackageManagerPermissions(mockPackageManager)
        HealthPermissionsMocker.setHealthPermissionsCache(
            setOf(HealthPermissions.READ_STEPS, HealthPermissions.WRITE_STEPS),
            emptySet(),
        )

        whenever(
                mockPackageManager.queryIntentActivities(
                    any<Intent>(),
                    any<PackageManager.ResolveInfoFlags>(),
                )
            )
            .thenAnswer { invocation ->
                val intent = invocation.getArgument<Intent>(0)
                val targetPkg = intent.getPackage()
                if (targetPkg != null && appsWithIntent.contains(targetPkg)) {
                    listOf(
                        ResolveInfo().apply {
                            activityInfo =
                                ActivityInfo().apply {
                                    this.packageName = targetPkg
                                    this.name = "RationaleActivity"
                                }
                        }
                    )
                } else if (targetPkg == null) {
                    // Global query -> return all compliant packages
                    appsWithIntent.map { pkg ->
                        ResolveInfo().apply {
                            activityInfo =
                                ActivityInfo().apply {
                                    this.packageName = pkg
                                    this.name = "RationaleActivity"
                                }
                        }
                    }
                } else {
                    emptyList<ResolveInfo>()
                }
            }

        permissionReader =
            HealthPermissionReader(
                mockContext,
                setHealthPermissionsUserFixedFlagValueUseCase,
                getHealthPermissionsFlagsUseCase,
            )
    }

    private fun setupSharedUid(uid: Int, packages: List<String>) {
        packages.forEach { pkg ->
            whenever(
                    mockPackageManager.getPackageUid(
                        eq(pkg),
                        any<PackageManager.PackageInfoFlags>(),
                    )
                )
                .thenReturn(uid)
            whenever(mockPackageManager.getPackageUid(eq(pkg), any<Int>())).thenReturn(uid)
        }
        whenever(mockPackageManager.getPackagesForUid(uid)).thenReturn(packages.toTypedArray())
    }

    private fun setupPackage(
        packageName: String,
        permissions: Array<String>,
        hasIntent: Boolean = false,
    ) {
        if (hasIntent) {
            appsWithIntent.add(packageName)
        } else {
            appsWithIntent.remove(packageName)
        }
        val info = getPackageInfo(packageName, permissions)
        whenever(
                mockPackageManager.getPackageInfo(
                    eq(packageName),
                    any<PackageManager.PackageInfoFlags>(),
                )
            )
            .thenReturn(info)
    }

    private fun getPackageInfo(packageName: String, permissions: Array<String>): PackageInfo {
        return PackageInfo().apply {
            this.packageName = packageName
            this.requestedPermissions = permissions
            this.requestedPermissionsFlags = IntArray(permissions.size) { 0 }
            this.applicationInfo =
                ApplicationInfo().apply {
                    this.packageName = packageName
                    this.uid = 12345
                }
        }
    }

    private fun String.toHealthPermission(): HealthPermission {
        return HealthPermission.fromPermissionString(this)
    }

    private fun clearFlag(app: String, permission: String, flag: Int) {
        runWithShellPermissionIdentity {
            context.packageManager.updatePermissionFlags(
                permission,
                app,
                flag,
                0,
                Process.myUserHandle(),
            )
        }
    }
}
