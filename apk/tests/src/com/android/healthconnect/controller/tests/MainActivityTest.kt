package com.android.healthconnect.controller.tests

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.platform.test.flag.junit.SetFlagsRule
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario.launchActivityForResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.healthconnect.controller.MainActivity
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.exportimport.api.ExportStatusViewModel
import com.android.healthconnect.controller.exportimport.api.ScheduledExportUiState
import com.android.healthconnect.controller.exportimport.api.ScheduledExportUiStatus
import com.android.healthconnect.controller.home.HomeViewModel
import com.android.healthconnect.controller.home.HomeViewModel.BannerData
import com.android.healthconnect.controller.migration.MigrationViewModel
import com.android.healthconnect.controller.migration.MigrationViewModel.MigrationFragmentState.WithData
import com.android.healthconnect.controller.migration.api.MigrationRestoreState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiError
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.DataRestoreUiState
import com.android.healthconnect.controller.migration.api.MigrationRestoreState.MigrationUiState
import com.android.healthconnect.controller.onboarding.ConnectedFitnessAppMetadata
import com.android.healthconnect.controller.onboarding.OnboardingViewModel
import com.android.healthconnect.controller.recentaccess.RecentAccessViewModel
import com.android.healthconnect.controller.shared.Constants
import com.android.healthconnect.controller.tests.utils.NOW
import com.android.healthconnect.controller.tests.utils.TEST_APP
import com.android.healthconnect.controller.tests.utils.TEST_APP_2
import com.android.healthconnect.controller.tests.utils.checkTextIsDisplayed
import com.android.healthconnect.controller.tests.utils.setPreferenceSeen
import com.android.healthconnect.controller.tests.utils.showNativeSteps
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @get:Rule val hiltRule = HiltAndroidRule(this)
    @get:Rule val setFlagsRule = SetFlagsRule()

    @BindValue val viewModel: MigrationViewModel = mock()
    @BindValue val exportStatusViewModel: ExportStatusViewModel = mock()
    @BindValue val recentAccessViewModel: RecentAccessViewModel = mock()
    @BindValue val healthConnectLogger: HealthConnectLogger = mock()
    @BindValue val onboardingViewModel: OnboardingViewModel = mock()
    @BindValue val newHomeViewModel: HomeViewModel = mock()

    private lateinit var context: Context

    @Before
    fun setup() {
        hiltRule.inject()
        // Required for aconfig flag reading for tests run on pre V devices
        InstrumentationRegistry.getInstrumentation()
            .getUiAutomation()
            .adoptShellPermissionIdentity(Manifest.permission.READ_DEVICE_CONFIG)
        context = InstrumentationRegistry.getInstrumentation().context
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IDLE,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(exportStatusViewModel.storedScheduledExportStatus).then {
            MutableLiveData(
                ScheduledExportUiStatus.WithData(
                    ScheduledExportUiState(
                        NOW,
                        ScheduledExportUiState.DataExportError.DATA_EXPORT_ERROR_NONE,
                        1,
                    )
                )
            )
        }
        whenever(recentAccessViewModel.recentAccessApps).then {
            MutableLiveData(RecentAccessViewModel.RecentAccessState.WithData(listOf()))
        }
        whenever(onboardingViewModel.connectedApps).then {
            MutableLiveData(
                OnboardingViewModel.OnboardingFragmentState.ZeroAppsConnected(
                    listOf(
                        ConnectedFitnessAppMetadata(TEST_APP, false),
                        ConnectedFitnessAppMetadata(TEST_APP_2, false),
                    )
                )
            )
        }
        whenever(onboardingViewModel.onboardingBannerState).then {
            MediatorLiveData(OnboardingViewModel.OnboardingBannerState.NoOnboardingBanner)
        }

        whenever(newHomeViewModel.homeFragmentState).then {
            MutableStateFlow(HomeViewModel.HomeFragmentState.WithData(emptyList()))
        }
        whenever(newHomeViewModel.showMigrationDialog).then {
            MutableStateFlow(HomeViewModel.MigrationDialog.NoMigrationDialog)
        }
    }

    @Test
    fun homeSettingsIntent_launchesMainActivity() = runTest {
        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Your health apps")
            checkTextIsDisplayed("Your health data")
        }
    }

    @Test
    fun homeSettingsIntent_migrationInProgress_redirectsToMigrationInProgress() = runTest {
        showNativeSteps(context, false)
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IN_PROGRESS,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }

        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Integration in progress")
        }
    }

    @Test
    fun homeSettingsIntent_dataRestoreInProgress_redirectsToRestoreInProgress() = runTest {
        showNativeSteps(context, false)
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.IDLE,
                        dataRestoreState = DataRestoreUiState.IN_PROGRESS,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }

        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Restore in progress")
        }
    }

    @Test
    fun homeSettingsIntent_migrationPending_moduleUpdateSeen_launchesMainActivity() = runTest {
        showNativeSteps(context, false)
        setPreferenceSeen(context, Constants.MODULE_UPDATE_NEEDED_SEEN, true)
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.MODULE_UPGRADE_REQUIRED,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(newHomeViewModel.homeFragmentState).then {
            MutableStateFlow(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = emptyList(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.MigrationBanner)
                        ),
                )
            )
        }

        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Resume integration")
            checkTextIsDisplayed("Your health apps")
            checkTextIsDisplayed("Your health data")
        }
    }

    @Test
    fun homeSettingsIntent_migrationPending_appUpgradeSeen_launchesMainActivity() = runTest {
        showNativeSteps(context, false)
        setPreferenceSeen(context, Constants.APP_UPDATE_NEEDED_SEEN, true)
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.APP_UPGRADE_REQUIRED,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(newHomeViewModel.homeFragmentState).then {
            MutableStateFlow(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = emptyList(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.MigrationBanner)
                        ),
                )
            )
        }

        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Resume integration")
            checkTextIsDisplayed("Your health apps")
            checkTextIsDisplayed("Your health data")
        }
    }

    @Test
    fun homeSettingsIntent_migrationPending_integrationPausedSeen_launchesMainActivity() = runTest {
        showNativeSteps(context, false)
        setPreferenceSeen(context, Constants.INTEGRATION_PAUSED_SEEN_KEY, true)
        whenever(viewModel.migrationState).then {
            MutableLiveData(
                WithData(
                    MigrationRestoreState(
                        migrationUiState = MigrationUiState.ALLOWED_PAUSED,
                        dataRestoreState = DataRestoreUiState.IDLE,
                        dataRestoreError = DataRestoreUiError.ERROR_NONE,
                    )
                )
            )
        }
        whenever(newHomeViewModel.homeFragmentState).then {
            MutableStateFlow(
                HomeViewModel.HomeFragmentState.WithData(
                    connectedApps = emptyList(),
                    bannerState =
                        HomeViewModel.HomeBannerState.ShowBanners(
                            listOf(BannerData.MigrationBanner)
                        ),
                )
            )
        }

        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Resume integration")
            checkTextIsDisplayed("Your health apps")
            checkTextIsDisplayed("Your health data")
        }
    }

    @Test
    fun showHealthPermissionsIntent_withPackageNameExtra_launchesMainActivity() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent(android.health.connect.HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS)
                .apply {
                    component = ComponentName(context, MainActivity::class.java)
                    putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("No compatible apps installed")
        }
    }

    @Test
    fun showHealthPermissionsIntent_withoutPackageNameExtra_staysOnHome() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent(android.health.connect.HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS)
                .apply {
                    component = ComponentName(context, MainActivity::class.java)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

        launchActivityForResult<MainActivity>(startActivityIntent).use {
            checkTextIsDisplayed("Your health apps")
        }
    }

    @Test
    fun onNewIntent_withPackageNameExtra_routesToConnectedApps() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use { scenario ->
            checkTextIsDisplayed("Your health apps")
            scenario.onActivity { activity ->
                val newIntent =
                    Intent(
                            android.health.connect.HealthConnectManager
                                .ACTION_SHOW_HEALTH_PERMISSIONS
                        )
                        .apply { putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName) }
                activity.onNewIntent(newIntent)
            }
            checkTextIsDisplayed("No compatible apps installed")
            scenario.onActivity { activity -> activity.intent = startActivityIntent }
        }
    }

    @Test
    fun onNewIntent_whenAlreadyOnConnectedApps_highlightsAppRow() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent(android.health.connect.HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS)
                .apply {
                    component = ComponentName(context, MainActivity::class.java)
                    putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

        launchActivityForResult<MainActivity>(startActivityIntent).use { scenario ->
            checkTextIsDisplayed("No compatible apps installed")
            scenario.onActivity { activity ->
                val newIntent =
                    Intent(
                            android.health.connect.HealthConnectManager
                                .ACTION_SHOW_HEALTH_PERMISSIONS
                        )
                        .apply { putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP_2.packageName) }
                activity.onNewIntent(newIntent)
            }
            checkTextIsDisplayed("No compatible apps installed")
            scenario.onActivity { activity -> activity.intent = startActivityIntent }
        }
    }

    @Test
    fun onNewIntent_withoutPackageNameExtra_doesNotRoute() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent.makeMainActivity(ComponentName(context, MainActivity::class.java))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        launchActivityForResult<MainActivity>(startActivityIntent).use { scenario ->
            checkTextIsDisplayed("Your health apps")
            scenario.onActivity { activity ->
                val newIntent =
                    Intent(
                        android.health.connect.HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS
                    )
                activity.onNewIntent(newIntent)
            }
            checkTextIsDisplayed("Your health apps")
            scenario.onActivity { activity -> activity.intent = startActivityIntent }
        }
    }

    @Test
    fun activityRecreation_withPackageNameExtra_doesNotReHandleIntent() = runTest {
        showNativeSteps(context, false)
        val startActivityIntent =
            Intent(android.health.connect.HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS)
                .apply {
                    component = ComponentName(context, MainActivity::class.java)
                    putExtra(Intent.EXTRA_PACKAGE_NAME, TEST_APP.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

        launchActivityForResult<MainActivity>(startActivityIntent).use { scenario ->
            checkTextIsDisplayed("No compatible apps installed")
            scenario.onActivity { activity ->
                val navController = activity.findNavController(R.id.nav_host_fragment)
                navController.navigate(R.id.action_connectedApps_to_searchApps)
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val navController = activity.findNavController(R.id.nav_host_fragment)
                assertThat(navController.currentDestination?.id).isEqualTo(R.id.searchConnectedApps)
            }
        }
    }

    @After
    fun tearDown() {
        showNativeSteps(context, false)
        setPreferenceSeen(context, Constants.APP_UPDATE_NEEDED_SEEN, false)
        setPreferenceSeen(context, Constants.MODULE_UPDATE_NEEDED_SEEN, false)
        setPreferenceSeen(context, Constants.INTEGRATION_PAUSED_SEEN_KEY, false)
    }
}
