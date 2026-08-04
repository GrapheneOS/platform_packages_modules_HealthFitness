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
 *
 *
 */
package com.android.healthconnect.controller.tests.shared.app

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ApplicationInfoFlags
import android.content.pm.PackageManager.NameNotFoundException
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.shared.app.AppMetadata
import com.android.healthconnect.controller.shared.app.IGetContributorAppInfoUseCase
import com.android.healthconnect.controller.tests.utils.DEVICE_DATA_PROVIDER_PACKAGE_NAME
import com.android.healthconnect.controller.tests.utils.di.FakeGetContributorAppInfoUseCase
import com.android.healthfitness.flags.Flags
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

private const val PACKAGE_NAME = "com.example.test"
private const val STORED_LABEL = "Stored label"
private const val PACKAGE_MANAGER_LABEL = "PackageManager label"
private const val DEVICE_DATA_PROVIDER_LABEL = "Device data provider label"
private const val TEST_SYNTHETIC_PACKAGE =
    "com.android.healthconnect.watch.jae97b731dde83745b62b9111deee3456"

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AppInfoReaderTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private val mockPackageManager = mock<PackageManager>()
    private val mockContext =
        mock<Context>() { on { getPackageManager() } doReturn mockPackageManager }
    private val testDispatcher = UnconfinedTestDispatcher()
    private val getContributorAppInfoUseCase = FakeGetContributorAppInfoUseCase()
    private val appInfoReader =
        AppInfoReader(mockContext, getContributorAppInfoUseCase, testDispatcher)
    private val emptyGetContributorAppInfoUseCase = FakeGetContributorAppInfoUseCase()
    private val emptyInfoReader =
        AppInfoReader(mockContext, emptyGetContributorAppInfoUseCase, testDispatcher)
    private val mockUseCase = mock<IGetContributorAppInfoUseCase>()
    private val appInfoReaderWithMockUseCase =
        AppInfoReader(mockContext, mockUseCase, testDispatcher)

    @Before
    fun setup() {
        whenever(mockContext.contentResolver)
            .doReturn(InstrumentationRegistry.getInstrumentation().targetContext.contentResolver)
        getContributorAppInfoUseCase.setAppInfo(
            mapOf(
                PACKAGE_NAME to
                    AppMetadata(packageName = PACKAGE_NAME, appName = STORED_LABEL, icon = null),
                DEVICE_DATA_PROVIDER_PACKAGE_NAME to
                    AppMetadata(
                        packageName = DEVICE_DATA_PROVIDER_PACKAGE_NAME,
                        appName = DEVICE_DATA_PROVIDER_LABEL,
                        icon = null,
                    ),
                TEST_SYNTHETIC_PACKAGE to
                    AppMetadata(
                        packageName = TEST_SYNTHETIC_PACKAGE,
                        appName = "Some device",
                        icon = null,
                    ),
            )
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_legacy_syntheticPackage_notCached() = runBlocking {
        val oldMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(oldMetaData.appName).isEqualTo("Some device")

        getContributorAppInfoUseCase.setAppInfo(
            mapOf(
                TEST_SYNTHETIC_PACKAGE to
                    AppMetadata(
                        packageName = TEST_SYNTHETIC_PACKAGE,
                        appName = "My fancy device",
                        icon = null,
                    )
            )
        )

        val newMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(newMetaData.appName).isEqualTo("My fancy device")
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_syntheticPackage_notCached() = runBlocking {
        val oldMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(oldMetaData.appName).isEqualTo("Some device")

        getContributorAppInfoUseCase.setAppInfo(
            mapOf(
                TEST_SYNTHETIC_PACKAGE to
                    AppMetadata(
                        packageName = TEST_SYNTHETIC_PACKAGE,
                        appName = "My fancy device",
                        icon = null,
                    )
            )
        )

        val newMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(newMetaData.appName).isEqualTo("My fancy device")
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_legacy_syntheticPackage_packageManagerNotCalled(): Unit = runBlocking {
        val oldMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(oldMetaData.appName).isEqualTo("Some device")

        verify(mockPackageManager, never()).getApplicationInfo(any(), any<ApplicationInfoFlags>())
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_syntheticPackage_packageManagerNotCalled(): Unit = runBlocking {
        val oldMetaData = appInfoReader.getAppMetadata(TEST_SYNTHETIC_PACKAGE)
        assertThat(oldMetaData.appName).isEqualTo("Some device")

        verify(mockPackageManager, never()).getApplicationInfo(any(), any<ApplicationInfoFlags>())
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun uninstalledApp_legacy_returnsMetadataFromStorage() = runBlocking {
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                NameNotFoundException()
            on { getApplicationIcon(PACKAGE_NAME) } doThrow NameNotFoundException()
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(STORED_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun uninstalledApp_returnsMetadataFromStorage() = runBlocking {
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                NameNotFoundException()
            on { getApplicationIcon(PACKAGE_NAME) } doThrow NameNotFoundException()
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(STORED_LABEL)
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun enabledApp_legacy_returnsMetadataFromPackageManager() = runBlocking {
        val applicationInfo =
            ApplicationInfo().apply() {
                packageName = PACKAGE_NAME
                enabled = true
            }
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                applicationInfo
            on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun enabledApp_returnsMetadataFromPackageManager() = runBlocking {
        val applicationInfo =
            ApplicationInfo().apply() {
                packageName = PACKAGE_NAME
                enabled = true
            }
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                applicationInfo
            on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun disabledApp_legacy_returnsMetadataFromPackageManager() = runBlocking {
        val applicationInfo =
            ApplicationInfo().apply() {
                packageName = PACKAGE_NAME
                enabled = false
            }
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                applicationInfo
            on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun disabledApp_returnsMetadataFromPackageManager() = runBlocking {
        val applicationInfo =
            ApplicationInfo().apply() {
                packageName = PACKAGE_NAME
                enabled = false
            }
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                applicationInfo
            on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
        }

        val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
        assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
        assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_legacy_returnsMetadataFromStorage() {
        runBlocking {
            val appMetadata = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo(DEVICE_DATA_PROVIDER_LABEL)
            verify(mockPackageManager, never()).getApplicationLabel(any())
            verify(mockPackageManager, never())
                .getApplicationIcon(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_returnsMetadataFromStorage() {
        runBlocking {
            val appMetadata = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo(DEVICE_DATA_PROVIDER_LABEL)
            verify(mockPackageManager, never()).getApplicationLabel(any())
            verify(mockPackageManager, never())
                .getApplicationIcon(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_legacy_returnsUpdatedDeviceName() {
        runBlocking {
            val oldMetaData = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(oldMetaData.appName).isEqualTo(DEVICE_DATA_PROVIDER_LABEL)

            Settings.Global.putString(
                mockContext.contentResolver,
                Settings.Global.DEVICE_NAME,
                "A New Phone",
            )

            val newMetaData = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(newMetaData.appName).isEqualTo("A New Phone")
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_returnsUpdatedDeviceName() {
        runBlocking {
            val oldMetaData = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(oldMetaData.appName).isEqualTo(DEVICE_DATA_PROVIDER_LABEL)

            Settings.Global.putString(
                mockContext.contentResolver,
                Settings.Global.DEVICE_NAME,
                "A New Phone",
            )

            val newMetaData = appInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(newMetaData.appName).isEqualTo("A New Phone")
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_legacy_fallbackData_containsDeviceName() {
        runBlocking {
            Settings.Global.putString(
                mockContext.contentResolver,
                Settings.Global.DEVICE_NAME,
                "Pixel 9a",
            )

            val appMetadata = emptyInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo("Pixel 9a")
            assertThat(appMetadata.icon).isEqualTo(null)
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun deviceDataProviderPackage_fallbackData_containsDeviceName() {
        runBlocking {
            Settings.Global.putString(
                mockContext.contentResolver,
                Settings.Global.DEVICE_NAME,
                "Pixel 9a",
            )

            val appMetadata = emptyInfoReader.getAppMetadata(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(DEVICE_DATA_PROVIDER_PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo("Pixel 9a")
            assertThat(appMetadata.icon).isEqualTo(null)
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun regularPackage_legacy_fallbackData_containsEmptyName() {
        runBlocking {
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                    NameNotFoundException()
                on { getApplicationIcon(PACKAGE_NAME) } doThrow NameNotFoundException()
            }

            val appMetadata = emptyInfoReader.getAppMetadata(PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo("")
            assertThat(appMetadata.icon).isEqualTo(null)
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun regularPackage_fallbackData_containsEmptyName() {
        runBlocking {
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                    NameNotFoundException()
                on { getApplicationIcon(PACKAGE_NAME) } doThrow NameNotFoundException()
            }

            val appMetadata = emptyInfoReader.getAppMetadata(PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
            assertThat(appMetadata.appName).isEqualTo("")
            assertThat(appMetadata.icon).isEqualTo(null)
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun regularPackage_legacy_usesPackageManagerFirst() {
        runBlocking {
            val applicationInfo =
                ApplicationInfo().apply() {
                    packageName = PACKAGE_NAME
                    enabled = true
                }
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                    applicationInfo
                on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
            }

            val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
            // Verifies it's not STORED_LABEL
            assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun regularPackage_usesPackageManagerFirst() {
        runBlocking {
            val applicationInfo =
                ApplicationInfo().apply() {
                    packageName = PACKAGE_NAME
                    enabled = true
                }
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doReturn
                    applicationInfo
                on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
            }

            val appMetadata = appInfoReader.getAppMetadata(PACKAGE_NAME)
            assertThat(appMetadata.packageName).isEqualTo(PACKAGE_NAME)
            // Verifies it's not STORED_LABEL
            assertThat(appMetadata.appName).isEqualTo(PACKAGE_MANAGER_LABEL)
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    @DisableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_legacy_ddpFlagOn_regularPackage_isCached() = runBlocking {
        assertRegularPackageIsCached()
    }

    @Test
    @EnableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_ddpFlagOn_regularPackage_isCached() = runBlocking {
        assertRegularPackageIsCached()
    }

    @Test
    @DisableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_legacy_ddpFlagOff_regularPackage_isCached() = runBlocking {
        assertRegularPackageIsCached()
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    @DisableFlags(Flags.FLAG_DEVICE_DATA_PROVIDERS_API)
    fun getAppMetadata_ddpFlagOff_regularPackage_isCached() = runBlocking {
        assertRegularPackageIsCached()
    }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_concurrentCalls_invokesUseCaseOnlyOnce() =
        runTest(testDispatcher) {
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                    NameNotFoundException()
            }
            val appMetadata =
                AppMetadata(packageName = PACKAGE_NAME, appName = STORED_LABEL, icon = null)

            whenever(mockUseCase.invoke()).thenAnswer { mapOf(PACKAGE_NAME to appMetadata) }

            val deferred1 = async { appInfoReaderWithMockUseCase.getAppMetadata(PACKAGE_NAME) }
            val deferred2 = async { appInfoReaderWithMockUseCase.getAppMetadata(PACKAGE_NAME) }

            val result1 = deferred1.await()
            val result2 = deferred2.await()

            verify(mockUseCase, times(1)).invoke()
            assertThat(result1).isEqualTo(appMetadata)
            assertThat(result2).isEqualTo(appMetadata)
        }

    @Test
    @EnableFlags(Flags.FLAG_APP_INFO_READER_IMPROVEMENTS)
    fun getAppMetadata_concurrentCalls_invokesPackageManagerOnlyOnce(): Unit =
        runTest(testDispatcher) {
            val applicationInfo =
                ApplicationInfo().apply {
                    packageName = PACKAGE_NAME
                    enabled = true
                }
            mockPackageManager.stub {
                on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doAnswer
                    {
                        applicationInfo
                    }
                on { getApplicationLabel(applicationInfo) } doReturn PACKAGE_MANAGER_LABEL
            }

            val deferred1 = async { appInfoReader.getAppMetadata(PACKAGE_NAME) }
            val deferred2 = async { appInfoReader.getAppMetadata(PACKAGE_NAME) }

            deferred1.await()
            deferred2.await()

            verify(mockPackageManager, times(1))
                .getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>())
        }

    private suspend fun assertRegularPackageIsCached() {
        // Arrange: Force fallback to use case and setup mock response
        mockPackageManager.stub {
            on { getApplicationInfo(eq(PACKAGE_NAME), any<ApplicationInfoFlags>()) } doThrow
                NameNotFoundException()
        }
        val appMetadata =
            AppMetadata(packageName = PACKAGE_NAME, appName = STORED_LABEL, icon = null)
        whenever(mockUseCase.invoke()).thenReturn(mapOf(PACKAGE_NAME to appMetadata))

        // Act: Call the method twice to test caching
        val firstResult = appInfoReaderWithMockUseCase.getAppMetadata(PACKAGE_NAME)
        val secondResult = appInfoReaderWithMockUseCase.getAppMetadata(PACKAGE_NAME)

        // Assert: Verify the use case was only invoked once, and results are correct
        verify(mockUseCase).invoke()
        assertThat(firstResult).isEqualTo(appMetadata)
        assertThat(secondResult).isEqualTo(appMetadata)
    }
}
