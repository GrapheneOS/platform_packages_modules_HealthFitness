/*
 * Copyright (C) 2024 The Android Open Source Project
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
package com.android.healthconnect.controller.tests.permissions.connectedapps

import android.content.Context
import android.health.connect.HealthApp
import android.health.connect.HealthApp.HealthPermissionStatus
import android.health.connect.HealthPermissions.PERMISSION_STATUS_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_GRANTED_AND_DECLARED
import android.health.connect.HealthPermissions.PERMISSION_STATUS_NONE
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.permissions.connectedapps.LoadHealthPermissionApps
import com.android.healthconnect.controller.shared.HealthPermissionReader
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.app.AppPermissionsType.COMBINED_PERMISSIONS
import com.android.healthconnect.controller.shared.app.AppPermissionsType.FITNESS_PERMISSIONS_ONLY
import com.android.healthconnect.controller.shared.app.AppPermissionsType.MEDICAL_PERMISSIONS_ONLY
import com.android.healthconnect.controller.shared.app.ConnectedAppMetadata
import com.android.healthconnect.controller.shared.app.ConnectedAppStatus
import com.android.healthconnect.controller.shared.usecase.UseCaseResults
import com.android.healthconnect.controller.tests.permissions.api.FakeGetHealthAppsUseCase
import com.android.healthconnect.controller.tests.utils.FakeUseCaseRule
import com.android.healthconnect.controller.tests.utils.OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_2
import com.android.healthconnect.controller.tests.utils.TEST_APP_PACKAGE_NAME_3
import com.android.healthconnect.controller.tests.utils.createFakeAppInfoReader
import com.android.healthconnect.controller.tests.utils.di.FakeGetContributorAppInfoUseCase
import com.android.healthconnect.controller.tests.utils.di.FakeGetGrantedHealthPermissionsUseCase
import com.android.healthconnect.controller.tests.utils.di.FakeQueryRecentAccessLogsUseCase
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever

@ExperimentalCoroutinesApi
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LoadHealthPermissionAppsTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val fakeUseCaseRule = FakeUseCaseRule()
    private lateinit var context: Context

    private val testDispatcher = UnconfinedTestDispatcher()

    private val healthPermissionReader: HealthPermissionReader =
        Mockito.mock(HealthPermissionReader::class.java)
    private val loadGrantedHealthPermissionsUseCase = FakeGetGrantedHealthPermissionsUseCase()
    private val getContributorAppInfoUseCase = FakeGetContributorAppInfoUseCase()
    private val queryRecentAccessLogsUseCase = FakeQueryRecentAccessLogsUseCase()
    private val getHealthAppsUseCase = fakeUseCaseRule.watch(FakeGetHealthAppsUseCase())
    @BindValue lateinit var appInfoReader: AppInfoReader

    private lateinit var loadHealthPermissionApps: LoadHealthPermissionApps

    @Before
    fun setup() = runTest {
        appInfoReader = createFakeAppInfoReader()
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        context = InstrumentationRegistry.getInstrumentation().context
        whenever(healthPermissionReader.isRationaleIntentDeclared(any())).thenReturn(true)
        whenever(healthPermissionReader.isGroupRequestingHealthPermissions(any())).thenReturn(true)
        loadHealthPermissionApps =
            LoadHealthPermissionApps(
                healthPermissionReader,
                loadGrantedHealthPermissionsUseCase,
                getContributorAppInfoUseCase,
                queryRecentAccessLogsUseCase,
                getHealthAppsUseCase,
                appInfoReader,
                Dispatchers.Main,
            )
    }

    @After
    fun tearDown() {
        loadGrantedHealthPermissionsUseCase.reset()
        getContributorAppInfoUseCase.reset()
        queryRecentAccessLogsUseCase.reset()
        Dispatchers.resetMain()
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithHealthPermissions_correctlyCategorisedAsAllowedOrDenied() = runTest {
        // appsWithHealthPermissions
        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenReturn(mapOf(TEST_APP_PACKAGE_NAME to false, TEST_APP_PACKAGE_NAME_2 to true))
        loadGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf("PERM_1", "PERM_2"),
        )
        loadGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME_2, listOf())

        // appsWithData
        getContributorAppInfoUseCase.setAppInfo(emptyMap())

        // recentAccess
        queryRecentAccessLogsUseCase.recentAccessMap(emptyMap())

        // old permission apps
        whenever(healthPermissionReader.getAppsWithOldHealthPermissions()).thenReturn(listOf())

        // appPermissionsType
        whenever(healthPermissionReader.getAppPermissionsType(any()))
            .thenReturn(FITNESS_PERMISSIONS_ONLY)

        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        val testAppMetadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME)
        val testApp2Metadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_2)
        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        assertThat((connectedAppsList as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedAppMetadata(
                        testAppMetadata,
                        status = ConnectedAppStatus.ALLOWED,
                        healthUsageLastAccess = null,
                        isSystem = false,
                    ),
                    ConnectedAppMetadata(
                        testApp2Metadata,
                        status = ConnectedAppStatus.DENIED,
                        healthUsageLastAccess = null,
                        isSystem = true,
                    ),
                )
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithData_butNoHealthPermissions_correctlyCategorisedAsInactive() = runTest {
        // appsWithHealthPermissions
        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenReturn(mapOf(TEST_APP_PACKAGE_NAME to false))
        loadGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf("PERM_1", "PERM_2"),
        )
        val testAppMetadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME)
        val testApp2Metadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_2)

        // appsWithData
        getContributorAppInfoUseCase.setAppInfo(mapOf(TEST_APP_PACKAGE_NAME_2 to testApp2Metadata))

        // recentAccess
        queryRecentAccessLogsUseCase.recentAccessMap(emptyMap())

        // old permission apps
        whenever(healthPermissionReader.getAppsWithOldHealthPermissions()).thenReturn(listOf())

        // appPermissionsType
        whenever(healthPermissionReader.getAppPermissionsType(any()))
            .thenReturn(FITNESS_PERMISSIONS_ONLY)

        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        assertThat((connectedAppsList as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedAppMetadata(
                        testAppMetadata,
                        status = ConnectedAppStatus.ALLOWED,
                        healthUsageLastAccess = null,
                    ),
                    ConnectedAppMetadata(
                        testApp2Metadata,
                        status = ConnectedAppStatus.INACTIVE,
                        healthUsageLastAccess = null,
                    ),
                )
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithData_uninstalled_noRationale_stillCategorisedAsInactive() = runTest {
        val uninstalledApp = "uninstalled.app.package"
        val uninstalledAppMetadata =
            ConnectedAppMetadata(
                AppMetadata(packageName = uninstalledApp, appName = "Uninstalled App", icon = null),
                status = ConnectedAppStatus.INACTIVE,
            )
        whenever(appInfoReader.getAppMetadata(eq(uninstalledApp)))
            .thenReturn(uninstalledAppMetadata.appMetadata)
        whenever(appInfoReader.isAppInstalled(eq(uninstalledApp))).thenReturn(false)

        whenever(healthPermissionReader.getAppsWithHealthPermissions()).thenReturn(emptyMap())
        getContributorAppInfoUseCase.setAppInfo(
            mapOf(uninstalledApp to uninstalledAppMetadata.appMetadata)
        )
        whenever(healthPermissionReader.isRationaleIntentDeclared(eq(uninstalledApp)))
            .thenReturn(false)
        whenever(healthPermissionReader.getAppPermissionsType(any()))
            .thenReturn(FITNESS_PERMISSIONS_ONLY)

        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        assertThat((connectedAppsList as UseCaseResults.Success).data)
            .containsExactly(uninstalledAppMetadata)
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithOldHealthPermissions_withoutNewPermissions_correctlyCategorisedAsNeedsUpdate() =
        runTest {
            // appsWithHealthPermissions
            whenever(healthPermissionReader.getAppsWithHealthPermissions())
                .thenReturn(mapOf(TEST_APP_PACKAGE_NAME to false))
            loadGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf())
            val testAppMetadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME)
            val oldTestAppMetadata =
                appInfoReader.getAppMetadata(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME)

            // appsWithData
            getContributorAppInfoUseCase.setAppInfo(emptyMap())

            // recentAccess
            queryRecentAccessLogsUseCase.recentAccessMap(emptyMap())

            // old permission apps
            whenever(healthPermissionReader.getAppsWithOldHealthPermissions())
                .thenReturn(listOf(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME))

            // appPermissionsType
            whenever(healthPermissionReader.getAppPermissionsType(any()))
                .thenReturn(FITNESS_PERMISSIONS_ONLY)

            val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
            assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
            assertThat((connectedAppsList as UseCaseResults.Success).data)
                .containsExactlyElementsIn(
                    listOf(
                        ConnectedAppMetadata(
                            testAppMetadata,
                            status = ConnectedAppStatus.DENIED,
                            healthUsageLastAccess = null,
                        ),
                        ConnectedAppMetadata(
                            oldTestAppMetadata,
                            status = ConnectedAppStatus.NEEDS_UPDATE,
                            healthUsageLastAccess = null,
                        ),
                    )
                )
        }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithOldHealthPermissions_andNewPermissions_correctlyCategorisedAsAllowed() = runTest {
        // appsWithHealthPermissions
        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenReturn(
                mapOf(
                    TEST_APP_PACKAGE_NAME to false,
                    OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME to false,
                )
            )
        loadGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME, listOf("PERM_1"))
        loadGrantedHealthPermissionsUseCase.updateData(
            OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME,
            listOf("PERM_1"),
        )
        val testAppMetadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME)
        val oldTestAppMetadata = appInfoReader.getAppMetadata(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME)

        // appsWithData
        getContributorAppInfoUseCase.setAppInfo(emptyMap())

        // recentAccess
        queryRecentAccessLogsUseCase.recentAccessMap(emptyMap())

        // old permission apps
        whenever(healthPermissionReader.getAppsWithOldHealthPermissions())
            .thenReturn(listOf(OLD_PERMISSIONS_TEST_APP_PACKAGE_NAME))

        // appPermissionsType
        whenever(healthPermissionReader.getAppPermissionsType(any()))
            .thenReturn(FITNESS_PERMISSIONS_ONLY)

        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        assertThat((connectedAppsList as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedAppMetadata(
                        testAppMetadata,
                        status = ConnectedAppStatus.ALLOWED,
                        healthUsageLastAccess = null,
                    ),
                    ConnectedAppMetadata(
                        oldTestAppMetadata,
                        status = ConnectedAppStatus.ALLOWED,
                        healthUsageLastAccess = null,
                    ),
                )
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun appsWithMedicalPermissions_correctlyReturnsAppPermissionsTypes() = runTest {
        // appsWithHealthPermissions
        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenReturn(
                mapOf(
                    TEST_APP_PACKAGE_NAME to false,
                    TEST_APP_PACKAGE_NAME_2 to false,
                    TEST_APP_PACKAGE_NAME_3 to false,
                )
            )
        loadGrantedHealthPermissionsUseCase.updateData(
            TEST_APP_PACKAGE_NAME,
            listOf("PERM_1", "PERM_2"),
        )
        loadGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME_2, listOf())
        loadGrantedHealthPermissionsUseCase.updateData(TEST_APP_PACKAGE_NAME_3, listOf())

        // appsWithData
        getContributorAppInfoUseCase.setAppInfo(emptyMap())

        // recentAccess
        queryRecentAccessLogsUseCase.recentAccessMap(emptyMap())

        // old permission apps
        whenever(healthPermissionReader.getAppsWithOldHealthPermissions()).thenReturn(listOf())

        // appPermissionsType
        whenever(healthPermissionReader.getAppPermissionsType(TEST_APP_PACKAGE_NAME))
            .thenReturn(FITNESS_PERMISSIONS_ONLY)
        whenever(healthPermissionReader.getAppPermissionsType(TEST_APP_PACKAGE_NAME_2))
            .thenReturn(MEDICAL_PERMISSIONS_ONLY)
        whenever(healthPermissionReader.getAppPermissionsType(TEST_APP_PACKAGE_NAME_3))
            .thenReturn(COMBINED_PERMISSIONS)

        val testAppMetadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME)
        val testApp2Metadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_2)
        val testApp3Metadata = appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_3)
        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        assertThat((connectedAppsList as UseCaseResults.Success).data)
            .containsExactlyElementsIn(
                listOf(
                    ConnectedAppMetadata(
                        testAppMetadata,
                        status = ConnectedAppStatus.ALLOWED,
                        permissionsType = FITNESS_PERMISSIONS_ONLY,
                        healthUsageLastAccess = null,
                    ),
                    ConnectedAppMetadata(
                        testApp2Metadata,
                        status = ConnectedAppStatus.DENIED,
                        permissionsType = MEDICAL_PERMISSIONS_ONLY,
                        healthUsageLastAccess = null,
                    ),
                    ConnectedAppMetadata(
                        testApp3Metadata,
                        status = ConnectedAppStatus.DENIED,
                        permissionsType = COMBINED_PERMISSIONS,
                        healthUsageLastAccess = null,
                    ),
                )
            )
    }

    @Test
    @DisableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun whenErrorThrownByHealthPermissionReader_returnsUseCaseError() = runTest {
        whenever(healthPermissionReader.getAppsWithHealthPermissions())
            .thenThrow(RuntimeException())
        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Failed).isTrue()
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withEitherFitnessOrMedical_allowed_eitherFitnessOrMedicalTypeOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                ),
                HealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    /* isSystem = */ true,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                ),
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                ),
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_2),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = MEDICAL_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = true,
                ),
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessOrMedicalOnlyDeclared_withNoData_denied_combined() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_DECLARED,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = COMBINED_PERMISSIONS,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withNeitherFitnessOrMedical_withNoData_denied_fitnessOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withNeitherStatus_withData_inactive_fitnessOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.INACTIVE,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withData_additionalStatusDeclared_othersNone_inactive() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_DECLARED,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.INACTIVE,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withData_fitnessStatusDeclared_othersNone_denied() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withData_medicalStatusDeclared_othersNone_denied() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_DECLARED,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = MEDICAL_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withLegacyAndData_inactive_fitnessOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_DECLARED,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.INACTIVE,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withLegacyAndNoData_needsUpdate_fitnessOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_DECLARED,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.NEEDS_UPDATE,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withData_fitnessDeclared_legacyDeclared_needsUpdate() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_DECLARED,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withNoData_fitnessDeclared_legacyDeclared_needsUpdate() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_DECLARED,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.DENIED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessAndLegacy_allowedPrioritized_fitnessOnly() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withFitnessAndMedical_allowed_combined() = runTest {
        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                )
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = COMBINED_PERMISSIONS,
                    healthUsageLastAccess = null,
                    isSystem = false,
                )
            ),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_withRecentAccess_mapsToCorrectPackage() = runTest {
        val now = Instant.now()

        assertHealthAppsToConnectedAppMetadata(
            listOf(
                HealthApp(
                    TEST_APP_PACKAGE_NAME,
                    /* isSystem = */ false,
                    /* isHealthDataContributor = */ true,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* medicalStatus= */ PERMISSION_STATUS_NONE,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                ),
                HealthApp(
                    TEST_APP_PACKAGE_NAME_2,
                    /* isSystem = */ true,
                    /* isHealthDataContributor = */ false,
                    HealthPermissionStatus(
                        /* fitnessStatus= */ PERMISSION_STATUS_NONE,
                        /* medicalStatus= */ PERMISSION_STATUS_GRANTED_AND_DECLARED,
                        /* additionalStatus= */ PERMISSION_STATUS_NONE,
                        /* legacyStatus= */ PERMISSION_STATUS_NONE,
                    ),
                ),
            ),
            listOf(
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = FITNESS_PERMISSIONS_ONLY,
                    healthUsageLastAccess = now,
                    isSystem = false,
                ),
                ConnectedAppMetadata(
                    appInfoReader.getAppMetadata(TEST_APP_PACKAGE_NAME_2),
                    status = ConnectedAppStatus.ALLOWED,
                    permissionsType = MEDICAL_PERMISSIONS_ONLY,
                    healthUsageLastAccess = null,
                    isSystem = true,
                ),
            ),
            mapOf(TEST_APP_PACKAGE_NAME to now),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_HEALTH_PERMISSION_READER_IMPROVEMENTS)
    fun execute_whenGetHealthAppsUseCaseFails_loadHealthPermissionAppsFails() = runTest {
        getHealthAppsUseCase.setForceFail(true)
        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)
        assertThat(connectedAppsList is UseCaseResults.Failed).isTrue()
    }

    private suspend fun assertHealthAppsToConnectedAppMetadata(
        givenHealthApps: List<HealthApp>,
        expectedConnectedApps: List<ConnectedAppMetadata>,
        recentAccessMap: Map<String, Instant> = emptyMap(),
    ) {
        getHealthAppsUseCase.updateHealthApps(givenHealthApps)
        queryRecentAccessLogsUseCase.recentAccessMap(recentAccessMap)

        val connectedAppsList = loadHealthPermissionApps.invoke(Unit)

        assertThat(connectedAppsList is UseCaseResults.Success).isTrue()
        val result = (connectedAppsList as UseCaseResults.Success).data

        assertThat(result).containsExactlyElementsIn(expectedConnectedApps)
    }
}
