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

package com.android.server.healthconnect.injector;

import android.annotation.Hide;
import android.app.AppOpsManager;
import android.content.Context;
import android.health.HealthFitnessStatsLog;
import android.health.connect.Constants;
import android.health.connect.HealthConnectManager;
import android.health.connect.common.DeviceUtils;
import android.health.connect.common.DeviceUtilsImpl;
import android.health.connect.internal.datatypes.utils.HealthConnectMappings;
import android.health.connect.ratelimiter.RateLimiter;
import android.os.Environment;
import android.os.UserHandle;
import android.os.UserManager;
import android.permission.PermissionManager;

import androidx.annotation.Nullable;

import com.android.server.LocalManagerRegistry;
import com.android.server.appop.AppOpsManagerLocal;
import com.android.server.healthconnect.HealthConnectServiceImpl;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.backuprestore.BackupRestore;
import com.android.server.healthconnect.backuprestore.BackupRestoreLogger;
import com.android.server.healthconnect.backuprestore.CloudBackupManager;
import com.android.server.healthconnect.backuprestore.CloudRestoreManager;
import com.android.server.healthconnect.common.accesslog.AccessLogsHelper;
import com.android.server.healthconnect.common.accesslog.AppOpLogsHelper;
import com.android.server.healthconnect.common.accesslog.ReadAccessLogsHelper;
import com.android.server.healthconnect.common.changelog.ChangeLogsHelper;
import com.android.server.healthconnect.common.changelog.ChangeLogsRequestHelper;
import com.android.server.healthconnect.common.jobs.DailyCleanupJob;
import com.android.server.healthconnect.common.logging.DatabaseStatsCollector;
import com.android.server.healthconnect.common.logging.UsageStatsCollector;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.common.metadata.SyntheticPackageNameCreator;
import com.android.server.healthconnect.common.metadata.SyntheticPackageNameResolver;
import com.android.server.healthconnect.common.preferences.PreferenceHelper;
import com.android.server.healthconnect.common.preferences.PreferencesManager;
import com.android.server.healthconnect.device.DeviceDataProviderDebugUtil;
import com.android.server.healthconnect.device.DeviceDataProviderManager;
import com.android.server.healthconnect.device.DeviceDataSourceHelper;
import com.android.server.healthconnect.device.DeviceRecordHelper;
import com.android.server.healthconnect.device.NativeStepsMigration;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationSender;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager;
import com.android.server.healthconnect.device.tracker.TrackerManager;
import com.android.server.healthconnect.device.tracker.TrackerManagerImpl;
import com.android.server.healthconnect.exportimport.DatabaseMerger;
import com.android.server.healthconnect.exportimport.ExportImportLogger;
import com.android.server.healthconnect.exportimport.ExportImportNotificationFactory;
import com.android.server.healthconnect.exportimport.ExportImportNotificationSender;
import com.android.server.healthconnect.exportimport.ExportImportSettingsStorage;
import com.android.server.healthconnect.exportimport.ExportManager;
import com.android.server.healthconnect.exportimport.ImportManager;
import com.android.server.healthconnect.fitness.FitnessRecordDeleteHelper;
import com.android.server.healthconnect.fitness.FitnessRecordReadHelper;
import com.android.server.healthconnect.fitness.FitnessRecordUpsertHelper;
import com.android.server.healthconnect.fitness.aggregation.FitnessRecordAggregateHelper;
import com.android.server.healthconnect.fitness.helpers.DeviceDataProviderMetadataHelper;
import com.android.server.healthconnect.fitness.helpers.DeviceDataSourcesHelper;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.fitness.helpers.RecordDateHelper;
import com.android.server.healthconnect.fitness.mappings.InternalHealthConnectMappings;
import com.android.server.healthconnect.migration.MigrationBroadcastScheduler;
import com.android.server.healthconnect.migration.MigrationCleaner;
import com.android.server.healthconnect.migration.MigrationEntityHelper;
import com.android.server.healthconnect.migration.MigrationStateManager;
import com.android.server.healthconnect.migration.MigrationUiStateManager;
import com.android.server.healthconnect.migration.MigrationUtils;
import com.android.server.healthconnect.migration.PriorityMigrationHelper;
import com.android.server.healthconnect.migration.notification.HealthConnectResourcesContext;
import com.android.server.healthconnect.migration.notification.MigrationNotificationSender;
import com.android.server.healthconnect.notifications.HealthConnectNotificationSender;
import com.android.server.healthconnect.notifications.NotificationStatsLogger;
import com.android.server.healthconnect.onboarding.OnboardingNotificationSender;
import com.android.server.healthconnect.onboarding.OnboardingNotificationStateManager;
import com.android.server.healthconnect.onboarding.OnboardingStateManager;
import com.android.server.healthconnect.onboarding.matchmaking.MatchmakingDenialStateManager;
import com.android.server.healthconnect.onboarding.matchmaking.MatchmakingManager;
import com.android.server.healthconnect.permission.DataPermissionEnforcer;
import com.android.server.healthconnect.permission.FirstGrantTimeDatastore;
import com.android.server.healthconnect.permission.FirstGrantTimeDatastoreXmlPersistence;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.GrantTimeXmlHelper;
import com.android.server.healthconnect.permission.HealthConnectPermissionHelper;
import com.android.server.healthconnect.permission.HealthConnectPermissionsChangedListener;
import com.android.server.healthconnect.permission.HealthPermissionComplianceEvaluator;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.permission.MedicalDataPermissionEnforcer;
import com.android.server.healthconnect.permission.PackageInfoUtils;
import com.android.server.healthconnect.permission.PermissionPackageChangesOrchestrator;
import com.android.server.healthconnect.phr.storage.MedicalDataSourceHelper;
import com.android.server.healthconnect.phr.storage.MedicalResourceHelper;
import com.android.server.healthconnect.storage.DatabaseHelper.DatabaseHelpers;
import com.android.server.healthconnect.storage.HealthConnectContext;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.telemetry.dataquality.CompletenessStatsCollector;
import com.android.server.healthconnect.telemetry.dataquality.CompletenessStatsLogger;
import com.android.server.healthconnect.telemetry.dataquality.DataGranularityStatsCollector;
import com.android.server.healthconnect.telemetry.dataquality.DataGranularityStatsLogger;
import com.android.server.healthconnect.telemetry.dataquality.DataQualityTelemetryJobScheduler;
import com.android.server.healthconnect.telemetry.dataquality.LatencyMetricsCollector;
import com.android.server.healthconnect.telemetry.dataquality.LatencyMetricsLogger;
import com.android.server.healthconnect.telemetry.dataquality.UdiStatsCollector;
import com.android.server.healthconnect.telemetry.dataquality.UdiStatsLogger;
import com.android.server.healthconnect.utils.TimeSource;
import com.android.server.healthconnect.utils.TimeSourceImpl;

import java.io.File;
import java.time.Clock;
import java.util.Objects;

/**
 * Injector implementation of HealthConnectInjector containing dependencies to be used in production
 * version of the module.
 */
@Hide
public class HealthConnectInjectorImpl extends HealthConnectInjector {

    private final Context mContext;

    private final PackageInfoUtils mPackageInfoUtils;
    private final DeviceUtils mDeviceUtils;
    private final TransactionManager mTransactionManager;
    private final HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    private final PriorityMigrationHelper mPriorityMigrationHelper;
    private final PreferenceHelper mPreferenceHelper;
    private final ExportImportSettingsStorage mExportImportSettingsStorage;
    private final ExportManager mExportManager;
    private final ImportManager mImportManager;
    private final DatabaseMerger mDatabaseMerger;
    private final DataPermissionEnforcer mDataPermissionEnforcer;
    private final MedicalDataPermissionEnforcer mMedicalDataPermissionEnforcer;
    private final MigrationStateManager mMigrationStateManager;

    private final OnboardingStateManager mOnboardingStateManager;
    private final OnboardingNotificationStateManager mOnboardingNotificationStateManager;
    private final OnboardingNotificationSender mOnboardingNotificationSender;
    private final NativeStepsNotificationStateManager mNativeStepsNotificationStateManager;
    private final NativeStepsNotificationSender mNativeStepsNotificationSender;
    private final DeviceInfoHelper mDeviceInfoHelper;
    private final AppInfoHelper mAppInfoHelper;
    private final AppOpLogsHelper mAppOpLogsHelper;
    private final AccessLogsHelper mAccessLogsHelper;
    private final RecordDateHelper mRecordDateHelper;
    private final HealthConnectMappings mHealthConnectMappings;
    private final InternalHealthConnectMappings mInternalHealthConnectMappings;
    private final ChangeLogsHelper mChangeLogsHelper;
    private final ChangeLogsRequestHelper mChangeLogsRequestHelper;
    private final FirstGrantTimeManager mFirstGrantTimeManager;
    private final HealthPermissionIntentAppsTracker mPermissionIntentAppsTracker;
    private final PermissionPackageChangesOrchestrator mPermissionPackageChangesOrchestrator;
    private final HealthConnectPermissionHelper mHealthConnectPermissionHelper;
    private final HealthConnectPermissionsChangedListener mHealthConnectPermissionsChangedListener;
    private final HealthPermissionComplianceEvaluator mComplianceEvaluator;
    private final MigrationCleaner mMigrationCleaner;
    private final TimeSource mTimeSource;
    private final FitnessRecordUpsertHelper mFitnessRecordUpsertHelper;
    private final FitnessRecordReadHelper mFitnessRecordReadHelper;
    private final FitnessRecordDeleteHelper mFitnessRecordDeleteHelper;
    private final FitnessRecordAggregateHelper mFitnessRecordAggregateHelper;
    private final MedicalDataSourceHelper mMedicalDataSourceHelper;
    private final MedicalResourceHelper mMedicalResourceHelper;
    private final MigrationBroadcastScheduler mMigrationBroadcastScheduler;
    private final MigrationUiStateManager mMigrationUiStateManager;
    private final DatabaseHelpers mDatabaseHelpers;
    private final MigrationEntityHelper mMigrationEntityHelper;
    private final BackupRestore mBackupRestore;
    private final PreferencesManager mPreferencesManager;
    private final ReadAccessLogsHelper mReadAccessLogsHelper;
    private final ExportImportNotificationFactory mExportImportNotificationFactory;
    private final HealthConnectNotificationSender mExportImportNotificationSender;
    private final UserManager mUserManager;
    private final AppOpsManagerLocal mAppOpsManagerLocal;
    private final HealthConnectThreadScheduler mThreadScheduler;
    private final DeviceDataSourceHelper mDeviceDataSourceHelper;
    private final File mEnvironmentDataDirectory;
    private final HealthFitnessStatsLog mHealthFitnesssStatsLog;
    private final ExportImportLogger mExportImportLogger;
    private final NotificationStatsLogger mNotificationStatsLogger;
    private final TrackerManager mTrackerManager;
    private final GrantTimeXmlHelper mGrantTimeXmlHelper;
    private final BackupRestoreLogger mBackupRestoreLogger;
    private final FirstGrantTimeDatastore mFirstGrantTimeDatastore;
    private final DeviceRecordHelper mDeviceRecordHelper;
    private final CloudBackupManager mCloudBackupManager;
    private final CloudRestoreManager mCloudRestoreManager;
    private final LatencyMetricsCollector mLatencyMetricsCollector;
    private final LatencyMetricsLogger mLatencyMetricsLogger;
    private final CompletenessStatsLogger mCompletenessStatsLogger;
    private final UdiStatsLogger mUdiStatsLogger;
    private final DataGranularityStatsCollector mDataGranularityStatsCollector;
    private final DataGranularityStatsLogger mDataGranularityStatsLogger;
    private final MatchmakingManager mMatchmakingManager;
    private final MatchmakingDenialStateManager mMatchmakingDenialStateManager;
    private final Clock mClock;
    private final SyntheticPackageNameResolver mSyntheticPackageNameResolver;
    private final DeviceDataSourcesHelper mDeviceDataSourcesHelper;
    private final DeviceDataProviderManager mDeviceDataProviderManager;
    private final NativeStepsMigration mNativeStepsMigration;
    private final SyntheticPackageNameCreator mSyntheticPackageNameCreator;
    private final DeviceDataProviderMetadataHelper mDeviceDataProviderMetadataHelper;
    private final HealthConnectResourcesContext mResourcesContext;
    private final DeviceDataProviderDebugUtil mDeviceDataProviderDebugUtil;
    private final RateLimiter mRateLimiter;
    private final HealthConnectServiceImpl mHealthConnectServiceImpl;

    // Dynamically instantiated (+) test-overridable dependencies.
    @Nullable private final UsageStatsCollector mUsageStatsCollector;
    @Nullable private final DatabaseStatsCollector mDatabaseStatsCollector;

    public HealthConnectInjectorImpl(Context context) {
        this(new Builder(context));
    }

    private HealthConnectInjectorImpl(Builder builder) {
        mContext = builder.mContext;

        // Don't store the user and make it available via the injector, as this user is always
        // the first / system user, and doesn't change after that.
        // Any class that is using this user below are responsible for making sure that they
        // update any reference to user when it changes.
        UserHandle userHandle = builder.mUserHandle;
        mClock = builder.mClock == null ? Clock.systemUTC() : builder.mClock;
        mEnvironmentDataDirectory =
                builder.mEnvironmentDataDirectory == null
                        ? Environment.getDataDirectory()
                        : builder.mEnvironmentDataDirectory;
        mHealthFitnesssStatsLog =
                builder.mStatsLog == null ? new HealthFitnessStatsLog() : builder.mStatsLog;
        mExportImportLogger = new ExportImportLogger(mHealthFitnesssStatsLog);
        mNotificationStatsLogger = new NotificationStatsLogger(mHealthFitnesssStatsLog);
        mBackupRestoreLogger = new BackupRestoreLogger(mHealthFitnesssStatsLog);
        mCompletenessStatsLogger = new CompletenessStatsLogger(mHealthFitnesssStatsLog);
        mUdiStatsLogger = new UdiStatsLogger(mHealthFitnesssStatsLog);

        HealthConnectContext hcContext =
                HealthConnectContext.create(
                        mContext,
                        userHandle,
                        /* databaseDirName= */ null,
                        mEnvironmentDataDirectory);
        mResourcesContext =
                builder.mResourcesContext == null
                        ? new HealthConnectResourcesContext(mContext)
                        : builder.mResourcesContext;

        mDatabaseHelpers = new DatabaseHelpers();
        mInternalHealthConnectMappings = InternalHealthConnectMappings.getInstance();
        mHealthConnectMappings = HealthConnectMappings.getInstance();

        mUserManager =
                builder.mUserManager == null
                        ? mContext.getSystemService(UserManager.class)
                        : builder.mUserManager;
        mTimeSource = builder.mTimeSource == null ? new TimeSourceImpl() : builder.mTimeSource;
        mThreadScheduler =
                builder.mThreadScheduler == null
                        ? new HealthConnectThreadScheduler()
                        : builder.mThreadScheduler;
        mDeviceDataSourceHelper =
                builder.mDeviceDataSourceHelper == null
                        ? new DeviceDataSourceHelper()
                        : builder.mDeviceDataSourceHelper;
        mMigrationEntityHelper =
                builder.mMigrationEntityHelper == null
                        ? new MigrationEntityHelper(mDatabaseHelpers)
                        : builder.mMigrationEntityHelper;
        mExportImportNotificationSender =
                builder.mExportImportNotificationSender == null
                        ? ExportImportNotificationSender.createSender(mContext, mResourcesContext)
                        : builder.mExportImportNotificationSender;

        mTransactionManager =
                builder.mTransactionManager == null
                        ? TransactionManager.create(hcContext)
                        : builder.mTransactionManager;
        mAppInfoHelper =
                builder.mAppInfoHelper == null
                        ? new AppInfoHelper(
                                hcContext,
                                mTransactionManager,
                                mInternalHealthConnectMappings,
                                mDeviceDataSourceHelper,
                                mDatabaseHelpers)
                        : builder.mAppInfoHelper;
        mPackageInfoUtils =
                builder.mPackageInfoUtils == null
                        ? new PackageInfoUtils()
                        : builder.mPackageInfoUtils;
        mDeviceUtils = builder.mDeviceUtils == null ? new DeviceUtilsImpl() : builder.mDeviceUtils;
        mPreferenceHelper =
                builder.mPreferenceHelper == null
                        ? new PreferenceHelper(mTransactionManager, mDatabaseHelpers)
                        : builder.mPreferenceHelper;
        mDeviceDataSourcesHelper =
                builder.mDeviceDataSourcesHelper == null
                        ? new DeviceDataSourcesHelper(
                                mDatabaseHelpers, mTransactionManager, mHealthConnectMappings)
                        : builder.mDeviceDataSourcesHelper;
        mHealthDataCategoryPriorityHelper =
                builder.mHealthDataCategoryPriorityHelper == null
                        ? new HealthDataCategoryPriorityHelper(
                                hcContext,
                                mAppInfoHelper,
                                mTransactionManager,
                                mPreferenceHelper,
                                mPackageInfoUtils,
                                mHealthConnectMappings,
                                mDatabaseHelpers,
                                mThreadScheduler,
                                mUserManager,
                                mDeviceDataSourcesHelper)
                        : builder.mHealthDataCategoryPriorityHelper;
        mPriorityMigrationHelper =
                builder.mPriorityMigrationHelper == null
                        ? new PriorityMigrationHelper(
                                mHealthDataCategoryPriorityHelper,
                                mTransactionManager,
                                mDatabaseHelpers)
                        : builder.mPriorityMigrationHelper;
        mExportImportSettingsStorage =
                builder.mExportImportSettingsStorage == null
                        ? new ExportImportSettingsStorage(mPreferenceHelper)
                        : builder.mExportImportSettingsStorage;
        mExportImportNotificationFactory =
                builder.mExportImportNotificationFactory == null
                        ? new ExportImportNotificationFactory(
                                mContext, mResourcesContext, Constants.NOTIFICATION_CHANNEL_ID)
                        : builder.mExportImportNotificationFactory;
        mExportManager =
                builder.mExportManager == null
                        ? new ExportManager(
                                mContext,
                                Clock.systemUTC(),
                                mExportImportSettingsStorage,
                                mTransactionManager,
                                mExportImportNotificationSender,
                                mEnvironmentDataDirectory,
                                mExportImportLogger,
                                mExportImportNotificationFactory)
                        : builder.mExportManager;
        mMigrationBroadcastScheduler =
                builder.mMigrationBroadcastScheduler == null
                        ? new MigrationBroadcastScheduler(userHandle)
                        : builder.mMigrationBroadcastScheduler;
        MigrationUtils migrationUtils =
                builder.mMigrationUtils == null ? new MigrationUtils() : builder.mMigrationUtils;
        mMigrationStateManager =
                builder.mMigrationStateManager == null
                        ? new MigrationStateManager(
                                userHandle,
                                mPreferenceHelper,
                                mMigrationBroadcastScheduler,
                                mThreadScheduler,
                                migrationUtils)
                        : builder.mMigrationStateManager;
        mDeviceInfoHelper =
                builder.mDeviceInfoHelper == null
                        ? new DeviceInfoHelper(mTransactionManager, mDatabaseHelpers)
                        : builder.mDeviceInfoHelper;
        mAppOpLogsHelper =
                builder.mAppOpLogsHelper == null
                        ? new AppOpLogsHelper(
                                mContext.getSystemService(AppOpsManager.class),
                                mContext,
                                mDeviceUtils,
                                HealthConnectManager.getHealthPermissions(mContext))
                        : builder.mAppOpLogsHelper;
        mAccessLogsHelper =
                builder.mAccessLogsHelper == null
                        ? new AccessLogsHelper(
                                mTransactionManager,
                                mAppInfoHelper,
                                mAppOpLogsHelper,
                                mDatabaseHelpers)
                        : builder.mAccessLogsHelper;
        mReadAccessLogsHelper =
                builder.mReadAccessLogsHelper == null
                        ? new ReadAccessLogsHelper(
                                mAppInfoHelper, mTransactionManager, mDatabaseHelpers)
                        : builder.mReadAccessLogsHelper;
        mRecordDateHelper =
                builder.mActivityDateHelper == null
                        ? new RecordDateHelper(
                                mTransactionManager,
                                mInternalHealthConnectMappings,
                                mDatabaseHelpers)
                        : builder.mActivityDateHelper;
        mChangeLogsHelper =
                builder.mChangeLogsHelper == null
                        ? new ChangeLogsHelper(mTransactionManager, mDatabaseHelpers)
                        : builder.mChangeLogsHelper;
        mChangeLogsRequestHelper =
                builder.mChangeLogsRequestHelper == null
                        ? new ChangeLogsRequestHelper(mTransactionManager, mDatabaseHelpers)
                        : builder.mChangeLogsRequestHelper;
        mPermissionIntentAppsTracker =
                builder.mPermissionIntentAppsTracker == null
                        ? new HealthPermissionIntentAppsTracker(mContext)
                        : builder.mPermissionIntentAppsTracker;
        mGrantTimeXmlHelper = new GrantTimeXmlHelper();
        mFirstGrantTimeDatastore =
                builder.mFirstGrantTimeDatastore == null
                        ? new FirstGrantTimeDatastoreXmlPersistence(
                                mEnvironmentDataDirectory, mGrantTimeXmlHelper)
                        : builder.mFirstGrantTimeDatastore;
        mFirstGrantTimeManager =
                builder.mFirstGrantTimeManager == null
                        ? new FirstGrantTimeManager(
                                mContext,
                                mPermissionIntentAppsTracker,
                                mFirstGrantTimeDatastore,
                                mPackageInfoUtils,
                                mHealthDataCategoryPriorityHelper,
                                mMigrationStateManager,
                                mThreadScheduler)
                        : builder.mFirstGrantTimeManager;
        mMedicalDataSourceHelper =
                builder.mMedicalDataSourceHelper == null
                        ? new MedicalDataSourceHelper(
                                mTransactionManager, mAppInfoHelper, mTimeSource, mAccessLogsHelper)
                        : builder.mMedicalDataSourceHelper;
        mComplianceEvaluator =
                builder.mComplianceEvaluator == null
                        ? new HealthPermissionComplianceEvaluator(
                                mContext, mPackageInfoUtils, mPermissionIntentAppsTracker)
                        : builder.mComplianceEvaluator;
        mHealthConnectPermissionHelper =
                builder.mHealthConnectPermissionHelper == null
                        ? new HealthConnectPermissionHelper(
                                mContext,
                                mContext.getPackageManager(),
                                mPermissionIntentAppsTracker,
                                mFirstGrantTimeManager,
                                mHealthDataCategoryPriorityHelper,
                                mAppInfoHelper,
                                mHealthConnectMappings,
                                mPackageInfoUtils,
                                mDeviceUtils,
                                mMedicalDataSourceHelper,
                                mComplianceEvaluator)
                        : builder.mHealthConnectPermissionHelper;
        mHealthConnectPermissionsChangedListener =
                builder.mHealthConnectPermissionsChangedListener == null
                        ? new HealthConnectPermissionsChangedListener(
                                mContext, mFirstGrantTimeManager, mThreadScheduler)
                        : builder.mHealthConnectPermissionsChangedListener;
        mMigrationCleaner =
                builder.mMigrationCleaner == null
                        ? new MigrationCleaner(
                                mTransactionManager,
                                mPriorityMigrationHelper,
                                mMigrationEntityHelper)
                        : builder.mMigrationCleaner;
        mFitnessRecordUpsertHelper =
                builder.mFitnessRecordUpsertHelper == null
                        ? new FitnessRecordUpsertHelper(
                                mTransactionManager,
                                mDeviceInfoHelper,
                                mAppInfoHelper,
                                mAccessLogsHelper,
                                mRecordDateHelper,
                                mThreadScheduler,
                                mInternalHealthConnectMappings)
                        : builder.mFitnessRecordUpsertHelper;
        mFitnessRecordReadHelper =
                builder.mFitnessRecordReadHelper == null
                        ? new FitnessRecordReadHelper(
                                mDeviceInfoHelper,
                                mAppInfoHelper,
                                mAccessLogsHelper,
                                mReadAccessLogsHelper,
                                mInternalHealthConnectMappings)
                        : builder.mFitnessRecordReadHelper;
        mFitnessRecordDeleteHelper =
                builder.mFitnessRecordDeleteHelper == null
                        ? new FitnessRecordDeleteHelper(
                                mTransactionManager,
                                mAppInfoHelper,
                                mAccessLogsHelper,
                                mRecordDateHelper,
                                mThreadScheduler,
                                mInternalHealthConnectMappings)
                        : builder.mFitnessRecordDeleteHelper;
        mFitnessRecordAggregateHelper =
                builder.mFitnessRecordAggregateHelper == null
                        ? new FitnessRecordAggregateHelper(
                                mTransactionManager,
                                mAppInfoHelper,
                                mHealthDataCategoryPriorityHelper,
                                mAccessLogsHelper,
                                mReadAccessLogsHelper,
                                mInternalHealthConnectMappings)
                        : builder.mFitnessRecordAggregateHelper;
        mMedicalResourceHelper =
                builder.mMedicalResourceHelper == null
                        ? new MedicalResourceHelper(
                                mTransactionManager,
                                mAppInfoHelper,
                                mMedicalDataSourceHelper,
                                mTimeSource,
                                getAccessLogsHelper())
                        : builder.mMedicalResourceHelper;
        mMigrationUiStateManager =
                builder.mMigrationUiStateManager == null
                        ? new MigrationUiStateManager(
                                mContext,
                                userHandle,
                                mMigrationStateManager,
                                new MigrationNotificationSender(mContext, mResourcesContext))
                        : builder.mMigrationUiStateManager;
        mMatchmakingDenialStateManager =
                builder.mMatchmakingDenialStateManager == null
                        ? new MatchmakingDenialStateManager(hcContext, mPreferenceHelper)
                        : builder.mMatchmakingDenialStateManager;
        mSyntheticPackageNameCreator =
                builder.mSyntheticPackageNameCreator == null
                        ? new SyntheticPackageNameCreator(mPreferenceHelper)
                        : builder.mSyntheticPackageNameCreator;
        mDeviceDataProviderMetadataHelper =
                builder.mDeviceDataProviderMetadataHelper == null
                        ? new DeviceDataProviderMetadataHelper(
                                mDatabaseHelpers, mTransactionManager)
                        : builder.mDeviceDataProviderMetadataHelper;
        mDeviceDataProviderManager =
                builder.mDeviceDataProviderManager == null
                        ? new DeviceDataProviderManager(
                                hcContext,
                                mDeviceInfoHelper,
                                mAppInfoHelper,
                                mDeviceDataSourceHelper,
                                mDeviceDataSourcesHelper,
                                mDeviceDataProviderMetadataHelper,
                                mFitnessRecordUpsertHelper,
                                mFitnessRecordReadHelper,
                                mFitnessRecordDeleteHelper,
                                mSyntheticPackageNameCreator,
                                mPreferenceHelper,
                                mHealthDataCategoryPriorityHelper,
                                mInternalHealthConnectMappings,
                                mHealthConnectMappings)
                        : builder.mDeviceDataProviderManager;

        mNativeStepsMigration =
                builder.mNativeStepsMigration == null
                        ? new NativeStepsMigration(
                                mTransactionManager,
                                mPreferenceHelper,
                                mDeviceDataProviderMetadataHelper,
                                mDeviceDataProviderManager,
                                mAppInfoHelper,
                                mHealthDataCategoryPriorityHelper)
                        : builder.mNativeStepsMigration;

        mDatabaseMerger =
                builder.mDatabaseMerger == null
                        ? new DatabaseMerger(
                                mAppInfoHelper,
                                mDeviceInfoHelper,
                                mDeviceDataProviderMetadataHelper,
                                mSyntheticPackageNameCreator,
                                mHealthDataCategoryPriorityHelper,
                                mTransactionManager,
                                mFitnessRecordUpsertHelper,
                                mFitnessRecordReadHelper)
                        : builder.mDatabaseMerger;

        mImportManager =
                builder.mImportManager == null
                        ? new ImportManager(
                                mContext,
                                mExportImportSettingsStorage,
                                mTransactionManager,
                                mClock,
                                mExportImportNotificationSender,
                                mEnvironmentDataDirectory,
                                mExportImportLogger,
                                mExportImportNotificationFactory,
                                mDatabaseMerger)
                        : builder.mImportManager;

        PermissionManager permissionManager = mContext.getSystemService(PermissionManager.class);
        mDataPermissionEnforcer =
                builder.mDataPermissionEnforcer == null
                        ? new DataPermissionEnforcer(
                                permissionManager, mContext, mInternalHealthConnectMappings)
                        : builder.mDataPermissionEnforcer;

        mMedicalDataPermissionEnforcer =
                builder.mMedicalDataPermissionEnforcer == null
                        ? new MedicalDataPermissionEnforcer(permissionManager)
                        : builder.mMedicalDataPermissionEnforcer;

        mBackupRestore =
                new BackupRestore(
                        mFirstGrantTimeManager,
                        mMigrationStateManager,
                        mPreferenceHelper,
                        mTransactionManager,
                        mContext,
                        mThreadScheduler,
                        mEnvironmentDataDirectory,
                        mGrantTimeXmlHelper,
                        mDatabaseMerger);
        mPreferencesManager =
                builder.mPreferencesManager == null
                        ? new PreferencesManager(mPreferenceHelper)
                        : builder.mPreferencesManager;
        mAppOpsManagerLocal =
                builder.mAppOpsManagerLocal == null
                        ? LocalManagerRegistry.getManager(AppOpsManagerLocal.class)
                        : builder.mAppOpsManagerLocal;
        mOnboardingStateManager =
                builder.mOnboardingStateManager == null
                        ? new OnboardingStateManager(
                                mContext,
                                getPreferenceHelper(),
                                getHealthConnectPermissionHelper(),
                                getPackageInfoUtils(),
                                getAppInfoHelper(),
                                getAccessLogsHelper(),
                                userHandle)
                        : builder.mOnboardingStateManager;
        mOnboardingNotificationStateManager =
                builder.mOnboardingNotificationStateManager == null
                        ? new OnboardingNotificationStateManager(getPreferenceHelper(), userHandle)
                        : builder.mOnboardingNotificationStateManager;
        mOnboardingNotificationSender =
                builder.mOnboardingNotificationSender == null
                        ? new OnboardingNotificationSender(
                                mContext,
                                mResourcesContext,
                                mOnboardingNotificationStateManager,
                                mNotificationStatsLogger)
                        : builder.mOnboardingNotificationSender;
        mNativeStepsNotificationStateManager =
                builder.mNativeStepsNotificationStateManager == null
                        ? new NativeStepsNotificationStateManager(getPreferenceHelper(), userHandle)
                        : builder.mNativeStepsNotificationStateManager;
        mNativeStepsNotificationSender =
                builder.mNativeStepsNotificationSender == null
                        ? new NativeStepsNotificationSender(
                                mContext, mResourcesContext, mNativeStepsNotificationStateManager)
                        : builder.mNativeStepsNotificationSender;
        mDeviceRecordHelper =
                new DeviceRecordHelper(mFitnessRecordUpsertHelper, mInternalHealthConnectMappings);
        mTrackerManager =
                builder.mTrackerManager == null
                        ? new TrackerManagerImpl(
                                mContext,
                                mThreadScheduler,
                                mDeviceRecordHelper,
                                mDeviceDataSourceHelper,
                                mDeviceDataProviderManager,
                                mHealthDataCategoryPriorityHelper,
                                mUserManager,
                                mDeviceUtils,
                                mPreferenceHelper,
                                userHandle,
                                mNativeStepsNotificationStateManager,
                                mNativeStepsNotificationSender)
                        : builder.mTrackerManager;
        mPermissionPackageChangesOrchestrator =
                builder.mPermissionPackageChangesOrchestrator == null
                        ? new PermissionPackageChangesOrchestrator(
                                mPermissionIntentAppsTracker,
                                mFirstGrantTimeManager,
                                mTrackerManager,
                                mHealthConnectPermissionHelper,
                                mComplianceEvaluator,
                                userHandle,
                                mHealthDataCategoryPriorityHelper,
                                mThreadScheduler)
                        : builder.mPermissionPackageChangesOrchestrator;
        mCloudBackupManager =
                builder.mCloudBackupManager == null
                        ? new CloudBackupManager(
                                mTransactionManager,
                                mFitnessRecordReadHelper,
                                mAppInfoHelper,
                                mHealthConnectMappings,
                                mInternalHealthConnectMappings,
                                mChangeLogsHelper,
                                mChangeLogsRequestHelper,
                                mHealthDataCategoryPriorityHelper,
                                mPreferenceHelper,
                                Clock.systemUTC(),
                                mBackupRestoreLogger)
                        : builder.mCloudBackupManager;

        mCloudRestoreManager =
                builder.mCloudRestoreManager == null
                        ? new CloudRestoreManager(
                                mTransactionManager,
                                mFitnessRecordUpsertHelper,
                                mFitnessRecordReadHelper,
                                mAppInfoHelper,
                                mHealthDataCategoryPriorityHelper,
                                mPreferenceHelper,
                                Clock.systemUTC(),
                                mBackupRestoreLogger)
                        : builder.mCloudRestoreManager;

        mLatencyMetricsCollector =
                builder.mLatencyMetricsCollector == null
                        ? new LatencyMetricsCollector(mTransactionManager, mAppInfoHelper, mClock)
                        : builder.mLatencyMetricsCollector;
        mLatencyMetricsLogger =
                builder.mLatencyMetricsLogger == null
                        ? new LatencyMetricsLogger(
                                mHealthFitnesssStatsLog, mLatencyMetricsCollector)
                        : builder.mLatencyMetricsLogger;

        mDataGranularityStatsCollector =
                builder.mDataGranularityStatsCollector == null
                        ? new DataGranularityStatsCollector(
                                mTransactionManager, mAppInfoHelper, mClock)
                        : builder.mDataGranularityStatsCollector;

        mDataGranularityStatsLogger =
                builder.mDataGranularityStatsLogger == null
                        ? new DataGranularityStatsLogger(
                                mHealthFitnesssStatsLog, mDataGranularityStatsCollector)
                        : builder.mDataGranularityStatsLogger;

        mSyntheticPackageNameResolver =
                builder.mSyntheticPackageNameResolver == null
                        ? new SyntheticPackageNameResolver(
                                mAppInfoHelper, mDeviceDataProviderManager)
                        : builder.mSyntheticPackageNameResolver;
        mDeviceDataProviderDebugUtil =
                builder.mDeviceDataProviderDebugUtil == null
                        ? new DeviceDataProviderDebugUtil(
                                mDeviceInfoHelper, mAppInfoHelper, mDeviceDataSourcesHelper)
                        : builder.mDeviceDataProviderDebugUtil;
        mMatchmakingManager =
                builder.mMatchmakingManager == null
                        ? new MatchmakingManager(
                                hcContext,
                                mHealthConnectPermissionHelper,
                                mPackageInfoUtils,
                                mHealthConnectMappings,
                                mMatchmakingDenialStateManager,
                                mDeviceDataProviderManager)
                        : builder.mMatchmakingManager;
        mRateLimiter = builder.mRateLimiter == null ? new RateLimiter() : builder.mRateLimiter;
        mDatabaseStatsCollector = builder.mDatabaseStatsCollector;
        mUsageStatsCollector = builder.mUsageStatsCollector;
        mHealthConnectServiceImpl =
                builder.mHealthConnectServiceImpl == null
                        ? new HealthConnectServiceImpl(
                                mContext,
                                mTimeSource,
                                mInternalHealthConnectMappings,
                                mTransactionManager,
                                mHealthConnectPermissionHelper,
                                mFirstGrantTimeManager,
                                mMigrationEntityHelper,
                                mMigrationStateManager,
                                mMigrationUiStateManager,
                                mMigrationCleaner,
                                mOnboardingStateManager,
                                mFitnessRecordUpsertHelper,
                                mFitnessRecordReadHelper,
                                mFitnessRecordDeleteHelper,
                                mFitnessRecordAggregateHelper,
                                mMedicalResourceHelper,
                                mMedicalDataSourceHelper,
                                mExportManager,
                                mExportImportSettingsStorage,
                                mBackupRestore,
                                mAccessLogsHelper,
                                mHealthDataCategoryPriorityHelper,
                                mRecordDateHelper,
                                mChangeLogsHelper,
                                mChangeLogsRequestHelper,
                                mPriorityMigrationHelper,
                                mAppInfoHelper,
                                mDeviceInfoHelper,
                                mPreferenceHelper,
                                mDatabaseHelpers,
                                mPreferencesManager,
                                mAppOpsManagerLocal,
                                mThreadScheduler,
                                mRateLimiter,
                                mHealthFitnesssStatsLog,
                                mBackupRestoreLogger,
                                mTrackerManager,
                                mCloudBackupManager,
                                mCloudRestoreManager,
                                mMatchmakingManager,
                                mSyntheticPackageNameResolver,
                                mDeviceDataSourcesHelper,
                                mDeviceDataProviderManager,
                                mDeviceDataProviderMetadataHelper,
                                mSyntheticPackageNameCreator,
                                mImportManager,
                                mDataPermissionEnforcer,
                                mMedicalDataPermissionEnforcer,
                                mDeviceDataProviderDebugUtil)
                        : builder.mHealthConnectServiceImpl;
    }

    @Override
    public PackageInfoUtils getPackageInfoUtils() {
        return mPackageInfoUtils;
    }

    @Override
    public DeviceUtils getDeviceUtils() {
        return mDeviceUtils;
    }

    @Override
    public TransactionManager getTransactionManager() {
        return mTransactionManager;
    }

    @Override
    public HealthDataCategoryPriorityHelper getHealthDataCategoryPriorityHelper() {
        return mHealthDataCategoryPriorityHelper;
    }

    @Override
    public PriorityMigrationHelper getPriorityMigrationHelper() {
        return mPriorityMigrationHelper;
    }

    @Override
    public PreferenceHelper getPreferenceHelper() {
        return mPreferenceHelper;
    }

    @Override
    public ExportImportSettingsStorage getExportImportSettingsStorage() {
        return mExportImportSettingsStorage;
    }

    @Override
    public ExportManager getExportManager() {
        return mExportManager;
    }

    @Override
    public ImportManager getImportManager() {
        return mImportManager;
    }

    @Override
    public DatabaseMerger getDatabaseMerger() {
        return mDatabaseMerger;
    }

    @Override
    public DataPermissionEnforcer getDataPermissionEnforcer() {
        return mDataPermissionEnforcer;
    }

    @Override
    public MedicalDataPermissionEnforcer getMedicalDataPermissionEnforcer() {
        return mMedicalDataPermissionEnforcer;
    }

    @Override
    public HealthConnectNotificationSender getExportImportNotificationSender() {
        return mExportImportNotificationSender;
    }

    @Override
    public MigrationStateManager getMigrationStateManager() {
        return mMigrationStateManager;
    }

    @Override
    public OnboardingStateManager getOnboardingStateManager() {
        return mOnboardingStateManager;
    }

    @Override
    public OnboardingNotificationStateManager getOnboardingNotificationStateManager() {
        return mOnboardingNotificationStateManager;
    }

    @Override
    public NativeStepsNotificationStateManager getNativeStepsNotificationStateManager() {
        return mNativeStepsNotificationStateManager;
    }

    @Override
    public NativeStepsNotificationSender getNativeStepsNotificationSender() {
        return mNativeStepsNotificationSender;
    }

    @Override
    public OnboardingNotificationSender getOnboardingNotificationSender() {
        return mOnboardingNotificationSender;
    }

    @Override
    public DeviceInfoHelper getDeviceInfoHelper() {
        return mDeviceInfoHelper;
    }

    @Override
    public AppInfoHelper getAppInfoHelper() {
        return mAppInfoHelper;
    }

    @Override
    public AccessLogsHelper getAccessLogsHelper() {
        return mAccessLogsHelper;
    }

    @Override
    public RecordDateHelper getRecordDateHelper() {
        return mRecordDateHelper;
    }

    @Override
    public ChangeLogsHelper getChangeLogsHelper() {
        return mChangeLogsHelper;
    }

    @Override
    public ChangeLogsRequestHelper getChangeLogsRequestHelper() {
        return mChangeLogsRequestHelper;
    }

    @Override
    public HealthConnectMappings getHealthConnectMappings() {
        return mHealthConnectMappings;
    }

    @Override
    public InternalHealthConnectMappings getInternalHealthConnectMappings() {
        return mInternalHealthConnectMappings;
    }

    @Override
    public FirstGrantTimeManager getFirstGrantTimeManager() {
        return mFirstGrantTimeManager;
    }

    @Override
    public FirstGrantTimeDatastore getFirstGrantTimeDatastore() {
        return mFirstGrantTimeDatastore;
    }

    @Override
    public HealthPermissionIntentAppsTracker getHealthPermissionIntentAppsTracker() {
        return mPermissionIntentAppsTracker;
    }

    @Override
    public PermissionPackageChangesOrchestrator getPermissionPackageChangesOrchestrator() {
        return mPermissionPackageChangesOrchestrator;
    }

    @Override
    public HealthConnectPermissionHelper getHealthConnectPermissionHelper() {
        return mHealthConnectPermissionHelper;
    }

    @Override
    public HealthConnectPermissionsChangedListener getHealthConnectPermissionsChangedListener() {
        return mHealthConnectPermissionsChangedListener;
    }

    @Override
    public HealthPermissionComplianceEvaluator getHealthPermissionComplianceEvaluator() {
        return mComplianceEvaluator;
    }

    @Override
    public MigrationCleaner getMigrationCleaner() {
        return mMigrationCleaner;
    }

    @Override
    public FitnessRecordUpsertHelper getFitnessRecordUpsertHelper() {
        return mFitnessRecordUpsertHelper;
    }

    @Override
    public FitnessRecordReadHelper getFitnessRecordReadHelper() {
        return mFitnessRecordReadHelper;
    }

    @Override
    public FitnessRecordDeleteHelper getFitnessRecordDeleteHelper() {
        return mFitnessRecordDeleteHelper;
    }

    @Override
    public FitnessRecordAggregateHelper getFitnessRecordAggregateHelper() {
        return mFitnessRecordAggregateHelper;
    }

    @Override
    public MedicalDataSourceHelper getMedicalDataSourceHelper() {
        return mMedicalDataSourceHelper;
    }

    @Override
    public DeviceRecordHelper getDeviceRecordHelper() {
        return mDeviceRecordHelper;
    }

    @Override
    public MedicalResourceHelper getMedicalResourceHelper() {
        return mMedicalResourceHelper;
    }

    @Override
    public TimeSource getTimeSource() {
        return mTimeSource;
    }

    @Override
    public MigrationBroadcastScheduler getMigrationBroadcastScheduler() {
        return mMigrationBroadcastScheduler;
    }

    @Override
    public MigrationUiStateManager getMigrationUiStateManager() {
        return mMigrationUiStateManager;
    }

    @Override
    public DatabaseHelpers getDatabaseHelpers() {
        return mDatabaseHelpers;
    }

    @Override
    public MigrationEntityHelper getMigrationEntityHelper() {
        return mMigrationEntityHelper;
    }

    @Override
    public BackupRestore getBackupRestore() {
        return mBackupRestore;
    }

    @Override
    public PreferencesManager getPreferencesManager() {
        return mPreferencesManager;
    }

    @Override
    public DailyCleanupJob getDailyCleanupJob() {
        return new DailyCleanupJob(
                getHealthDataCategoryPriorityHelper(),
                getPreferencesManager(),
                getAppInfoHelper(),
                getTransactionManager(),
                getFitnessRecordDeleteHelper(),
                getRecordDateHelper());
    }

    @Override
    public DataGranularityStatsCollector getDataGranularityStatsCollector() {
        return mDataGranularityStatsCollector;
    }

    @Override
    public LatencyMetricsCollector getLatencyMetricsCollector() {
        return mLatencyMetricsCollector;
    }

    @Override
    public LatencyMetricsLogger getLatencyMetricsLogger() {
        return mLatencyMetricsLogger;
    }

    @Override
    public UsageStatsCollector getUsageStatsCollector(HealthConnectContext hcContext) {
        return mUsageStatsCollector == null
                ? new UsageStatsCollector(
                        hcContext,
                        mPreferenceHelper,
                        mPreferencesManager,
                        mAccessLogsHelper,
                        mTimeSource,
                        mMedicalResourceHelper,
                        mMedicalDataSourceHelper,
                        mPackageInfoUtils)
                : mUsageStatsCollector;
    }

    @Override
    public DatabaseStatsCollector getDatabaseStatsCollector() {
        return mDatabaseStatsCollector == null
                ? new DatabaseStatsCollector(mTransactionManager)
                : mDatabaseStatsCollector;
    }

    @Override
    public ReadAccessLogsHelper getReadAccessLogsHelper() {
        return mReadAccessLogsHelper;
    }

    @Override
    public AppOpsManagerLocal getAppOpsManagerLocal() {
        return mAppOpsManagerLocal;
    }

    @Override
    public HealthConnectThreadScheduler getThreadScheduler() {
        return mThreadScheduler;
    }

    @Override
    public RateLimiter getRateLimiter() {
        return mRateLimiter;
    }

    @Override
    public HealthConnectServiceImpl getHealthConnectServiceImpl() {
        return mHealthConnectServiceImpl;
    }

    @Override
    public DeviceDataSourceHelper getDeviceDataSourceHelper() {
        return mDeviceDataSourceHelper;
    }

    @Override
    public File getEnvironmentDataDirectory() {
        return mEnvironmentDataDirectory;
    }

    @Override
    public HealthFitnessStatsLog getHealthFitnessStatsLog() {
        return mHealthFitnesssStatsLog;
    }

    @Override
    public ExportImportLogger getExportImportLogger() {
        return mExportImportLogger;
    }

    public NotificationStatsLogger getNotificationStatsLogger() {
        return mNotificationStatsLogger;
    }

    @Override
    public BackupRestoreLogger getBackupRestoreLogger() {
        return mBackupRestoreLogger;
    }

    @Override
    public CompletenessStatsLogger getCompletenessStatsLogger() {
        return mCompletenessStatsLogger;
    }

    @Override
    public UdiStatsLogger getUdiStatsLogger() {
        return mUdiStatsLogger;
    }

    @Override
    public DataGranularityStatsLogger getDataGranularityStatsLogger() {
        return mDataGranularityStatsLogger;
    }

    @Override
    public TrackerManager getTrackerManager() {
        return mTrackerManager;
    }

    @Override
    public GrantTimeXmlHelper getGrantTimeXmlHelper() {
        return mGrantTimeXmlHelper;
    }

    @Override
    public ExportImportNotificationFactory getExportImportNotificationFactory() {
        return mExportImportNotificationFactory;
    }

    @Override
    public CloudBackupManager getCloudBackupManager() {
        return mCloudBackupManager;
    }

    @Override
    public CloudRestoreManager getCloudRestoreManager() {
        return mCloudRestoreManager;
    }

    @Override
    public MatchmakingManager getMatchingAppsManager() {
        return mMatchmakingManager;
    }

    @Override
    public MatchmakingDenialStateManager getMatchmakingDenialStateManager() {
        return mMatchmakingDenialStateManager;
    }

    @Override
    public DataQualityTelemetryJobScheduler getDataQualityTelemetryJobScheduler() {
        return new DataQualityTelemetryJobScheduler(
                mContext,
                mLatencyMetricsLogger,
                getCompletenessStatsCollector(),
                mCompletenessStatsLogger,
                getUdiStatsCollector(),
                mUdiStatsLogger,
                mDataGranularityStatsLogger);
    }

    @Override
    public CompletenessStatsCollector getCompletenessStatsCollector() {
        return new CompletenessStatsCollector(mTransactionManager, mAppInfoHelper, mClock);
    }

    @Override
    public UdiStatsCollector getUdiStatsCollector() {
        return new UdiStatsCollector(mTransactionManager, mAppInfoHelper, mClock);
    }

    @Override
    public SyntheticPackageNameResolver getSyntheticPackageNameResolver() {
        return mSyntheticPackageNameResolver;
    }

    @Override
    public DeviceDataSourcesHelper getDeviceDataSourcesHelper() {
        return mDeviceDataSourcesHelper;
    }

    @Override
    public DeviceDataProviderManager getDeviceDataProviderManager() {
        return mDeviceDataProviderManager;
    }

    @Override
    public NativeStepsMigration getNativeStepsMigration() {
        return mNativeStepsMigration;
    }

    @Override
    public SyntheticPackageNameCreator getSyntheticPackageNameCreator() {
        return mSyntheticPackageNameCreator;
    }

    @Override
    public DeviceDataProviderMetadataHelper getDeviceDataProviderMetadataHelper() {
        return mDeviceDataProviderMetadataHelper;
    }

    @Override
    public HealthConnectResourcesContext getResourcesContext() {
        return mResourcesContext;
    }

    @Override
    public DeviceDataProviderDebugUtil getDeviceDataProviderDebugUtil() {
        return mDeviceDataProviderDebugUtil;
    }

    @Override
    public void onDestroy() {
        mThreadScheduler.shutdownThreadPools();
        mTransactionManager.shutDownCurrentUser();
        mMigrationStateManager.shutDownCurrentUser(mContext);
    }

    /**
     * Returns a new Builder of Health Connect Injector
     *
     * <p>USE ONLY DURING TESTING.
     */
    public static Builder newBuilderForTest(Context context) {
        return new Builder(context);
    }

    /**
     * Used to build injector.
     *
     * <p>The setters are used only when we need a custom implementation of any dependency which is
     * ONLY for testing. Do not use setters if we need default implementation of a dependency.
     */
    public static class Builder {

        private final Context mContext;
        private final UserHandle mUserHandle;

        @Nullable private PackageInfoUtils mPackageInfoUtils;
        @Nullable private DeviceUtils mDeviceUtils;
        @Nullable private TransactionManager mTransactionManager;
        @Nullable private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
        @Nullable private PriorityMigrationHelper mPriorityMigrationHelper;
        @Nullable private PreferenceHelper mPreferenceHelper;
        @Nullable private ExportImportSettingsStorage mExportImportSettingsStorage;
        @Nullable private ExportManager mExportManager;
        @Nullable private ImportManager mImportManager;
        @Nullable private DatabaseMerger mDatabaseMerger;
        @Nullable private DataPermissionEnforcer mDataPermissionEnforcer;
        @Nullable private MedicalDataPermissionEnforcer mMedicalDataPermissionEnforcer;
        @Nullable private ExportImportNotificationFactory mExportImportNotificationFactory;
        @Nullable private MigrationStateManager mMigrationStateManager;
        @Nullable private DeviceInfoHelper mDeviceInfoHelper;
        @Nullable private AppInfoHelper mAppInfoHelper;
        @Nullable private AppOpLogsHelper mAppOpLogsHelper;
        @Nullable private AccessLogsHelper mAccessLogsHelper;
        @Nullable private RecordDateHelper mActivityDateHelper;
        @Nullable private ChangeLogsHelper mChangeLogsHelper;
        @Nullable private ChangeLogsRequestHelper mChangeLogsRequestHelper;
        @Nullable private FirstGrantTimeManager mFirstGrantTimeManager;
        @Nullable private HealthPermissionIntentAppsTracker mPermissionIntentAppsTracker;
        @Nullable private FirstGrantTimeDatastore mFirstGrantTimeDatastore;

        @Nullable
        private PermissionPackageChangesOrchestrator mPermissionPackageChangesOrchestrator;

        @Nullable private HealthConnectPermissionHelper mHealthConnectPermissionHelper;

        @Nullable
        private HealthConnectPermissionsChangedListener mHealthConnectPermissionsChangedListener;

        @Nullable private HealthPermissionComplianceEvaluator mComplianceEvaluator;
        @Nullable private HealthConnectNotificationSender mExportImportNotificationSender;
        @Nullable private MigrationCleaner mMigrationCleaner;
        @Nullable private TimeSource mTimeSource;
        @Nullable private FitnessRecordUpsertHelper mFitnessRecordUpsertHelper;
        @Nullable private FitnessRecordReadHelper mFitnessRecordReadHelper;
        @Nullable private FitnessRecordDeleteHelper mFitnessRecordDeleteHelper;
        @Nullable private FitnessRecordAggregateHelper mFitnessRecordAggregateHelper;
        @Nullable private MedicalDataSourceHelper mMedicalDataSourceHelper;
        @Nullable private MedicalResourceHelper mMedicalResourceHelper;
        @Nullable private MigrationBroadcastScheduler mMigrationBroadcastScheduler;
        @Nullable private MigrationUiStateManager mMigrationUiStateManager;
        @Nullable private MigrationEntityHelper mMigrationEntityHelper;
        @Nullable private OnboardingStateManager mOnboardingStateManager;
        @Nullable private OnboardingNotificationStateManager mOnboardingNotificationStateManager;
        @Nullable private OnboardingNotificationSender mOnboardingNotificationSender;
        @Nullable private NativeStepsNotificationStateManager mNativeStepsNotificationStateManager;
        @Nullable private NativeStepsNotificationSender mNativeStepsNotificationSender;
        @Nullable private PreferencesManager mPreferencesManager;
        @Nullable private DatabaseStatsCollector mDatabaseStatsCollector;
        @Nullable private UsageStatsCollector mUsageStatsCollector;
        @Nullable private ReadAccessLogsHelper mReadAccessLogsHelper;
        @Nullable private File mEnvironmentDataDirectory;
        @Nullable private AppOpsManagerLocal mAppOpsManagerLocal;
        @Nullable private HealthConnectThreadScheduler mThreadScheduler;
        @Nullable private DeviceDataSourceHelper mDeviceDataSourceHelper;
        @Nullable private HealthFitnessStatsLog mStatsLog;
        @Nullable private TrackerManager mTrackerManager;
        @Nullable private MigrationUtils mMigrationUtils;
        @Nullable private HealthConnectResourcesContext mResourcesContext;
        @Nullable private UserManager mUserManager;
        @Nullable private CloudBackupManager mCloudBackupManager;
        @Nullable private CloudRestoreManager mCloudRestoreManager;
        @Nullable private LatencyMetricsCollector mLatencyMetricsCollector;
        @Nullable private LatencyMetricsLogger mLatencyMetricsLogger;
        @Nullable private DataGranularityStatsCollector mDataGranularityStatsCollector;
        @Nullable private DataGranularityStatsLogger mDataGranularityStatsLogger;
        @Nullable private MatchmakingManager mMatchmakingManager;
        @Nullable private MatchmakingDenialStateManager mMatchmakingDenialStateManager;
        @Nullable private Clock mClock;
        @Nullable private SyntheticPackageNameResolver mSyntheticPackageNameResolver;
        @Nullable private DeviceDataSourcesHelper mDeviceDataSourcesHelper;
        @Nullable private DeviceDataProviderManager mDeviceDataProviderManager;
        @Nullable private NativeStepsMigration mNativeStepsMigration;
        @Nullable private SyntheticPackageNameCreator mSyntheticPackageNameCreator;
        @Nullable private DeviceDataProviderMetadataHelper mDeviceDataProviderMetadataHelper;
        @Nullable private DeviceDataProviderDebugUtil mDeviceDataProviderDebugUtil;
        @Nullable private RateLimiter mRateLimiter;
        @Nullable private HealthConnectServiceImpl mHealthConnectServiceImpl;

        private Builder(Context context) {
            mContext = context;
            mUserHandle = context.getUser();
        }

        /** Set fake or custom {@link PackageInfoUtils} */
        public Builder setPackageInfoUtils(PackageInfoUtils packageInfoUtils) {
            Objects.requireNonNull(packageInfoUtils);
            mPackageInfoUtils = packageInfoUtils;
            return this;
        }

        /** Set fake or custom {@link DeviceUtils} */
        public Builder setDeviceUtils(DeviceUtils deviceUtils) {
            Objects.requireNonNull(deviceUtils);
            mDeviceUtils = deviceUtils;
            return this;
        }

        /** Set fake or custom {@link TransactionManager} */
        public Builder setTransactionManager(TransactionManager transactionManager) {
            Objects.requireNonNull(transactionManager);
            mTransactionManager = transactionManager;
            return this;
        }

        /** Set fake or custom {@link HealthDataCategoryPriorityHelper} */
        public Builder setHealthDataCategoryPriorityHelper(
                HealthDataCategoryPriorityHelper healthDataCategoryPriorityHelper) {
            Objects.requireNonNull(healthDataCategoryPriorityHelper);
            mHealthDataCategoryPriorityHelper = healthDataCategoryPriorityHelper;
            return this;
        }

        /** Set fake or custom {@link PriorityMigrationHelper} */
        public Builder setPriorityMigrationHelper(PriorityMigrationHelper priorityMigrationHelper) {
            Objects.requireNonNull(priorityMigrationHelper);
            mPriorityMigrationHelper = priorityMigrationHelper;
            return this;
        }

        /** Set fake or custom {@link PreferenceHelper} */
        public Builder setPreferenceHelper(PreferenceHelper preferenceHelper) {
            Objects.requireNonNull(preferenceHelper);
            mPreferenceHelper = preferenceHelper;
            return this;
        }

        /** Set fake or custom {@link ExportImportSettingsStorage} */
        public Builder setExportImportSettingsStorage(
                ExportImportSettingsStorage exportImportSettingsStorage) {
            Objects.requireNonNull(exportImportSettingsStorage);
            mExportImportSettingsStorage = exportImportSettingsStorage;
            return this;
        }

        /** Set fake or custom {@link ExportManager} */
        public Builder setExportManager(ExportManager exportManager) {
            Objects.requireNonNull(exportManager);
            mExportManager = exportManager;
            return this;
        }

        /** Set fake or custom {@link ImportManager} */
        public Builder setImportManager(ImportManager importManager) {
            Objects.requireNonNull(importManager);
            mImportManager = importManager;
            return this;
        }

        /** Set fake or custom {@link DatabaseMerger} */
        public Builder setDatabaseMerger(DatabaseMerger databaseMerger) {
            Objects.requireNonNull(databaseMerger);
            mDatabaseMerger = databaseMerger;
            return this;
        }

        /** Set fake or custom {@link DataPermissionEnforcer} */
        public Builder setDataPermissionEnforcer(DataPermissionEnforcer dataPermissionEnforcer) {
            Objects.requireNonNull(dataPermissionEnforcer);
            mDataPermissionEnforcer = dataPermissionEnforcer;
            return this;
        }

        /** Set fake or custom {@link MedicalDataPermissionEnforcer} */
        public Builder setMedicalDataPermissionEnforcer(
                MedicalDataPermissionEnforcer medicalDataPermissionEnforcer) {
            Objects.requireNonNull(medicalDataPermissionEnforcer);
            mMedicalDataPermissionEnforcer = medicalDataPermissionEnforcer;
            return this;
        }

        /** Set fake or custom {@link ExportImportNotificationFactory} */
        public Builder setExportImportNotificationFactory(ExportImportNotificationFactory factory) {
            Objects.requireNonNull(factory);
            mExportImportNotificationFactory = factory;
            return this;
        }

        /** Set fake or custom {@link MigrationStateManager} */
        public Builder setMigrationStateManager(MigrationStateManager migrationStateManager) {
            Objects.requireNonNull(migrationStateManager);
            mMigrationStateManager = migrationStateManager;
            return this;
        }

        /** Set fake or custom {@link DeviceInfoHelper} */
        public Builder setDeviceInfoHelper(DeviceInfoHelper deviceInfoHelper) {
            Objects.requireNonNull(deviceInfoHelper);
            mDeviceInfoHelper = deviceInfoHelper;
            return this;
        }

        /** Set fake or custom {@link AppInfoHelper} */
        public Builder setAppInfoHelper(AppInfoHelper appInfoHelper) {
            Objects.requireNonNull(appInfoHelper);
            mAppInfoHelper = appInfoHelper;
            return this;
        }

        /** Set fake or custom {@link AppOpLogsHelper} */
        public Builder setAppOpLogsHelper(AppOpLogsHelper appOpLogsHelper) {
            Objects.requireNonNull(appOpLogsHelper);
            mAppOpLogsHelper = appOpLogsHelper;
            return this;
        }

        /** Set fake or custom {@link AccessLogsHelper} */
        public Builder setAccessLogsHelper(AccessLogsHelper accessLogsHelper) {
            Objects.requireNonNull(accessLogsHelper);
            mAccessLogsHelper = accessLogsHelper;
            return this;
        }

        /** Set fake or custom {@link RecordDateHelper} */
        public Builder setActivityDateHelper(RecordDateHelper recordDateHelper) {
            Objects.requireNonNull(recordDateHelper);
            mActivityDateHelper = recordDateHelper;
            return this;
        }

        /** Set fake or custom {@link ChangeLogsHelper} */
        public Builder setChangeLogsHelper(ChangeLogsHelper changeLogsHelper) {
            Objects.requireNonNull(changeLogsHelper);
            mChangeLogsHelper = changeLogsHelper;
            return this;
        }

        /** Set fake or custom {@link ChangeLogsRequestHelper} */
        public Builder setChangeLogsRequestHelper(ChangeLogsRequestHelper changeLogsRequestHelper) {
            Objects.requireNonNull(changeLogsRequestHelper);
            mChangeLogsRequestHelper = changeLogsRequestHelper;
            return this;
        }

        /** Set fake or custom {@link FirstGrantTimeManager} */
        public Builder setFirstGrantTimeManager(FirstGrantTimeManager firstGrantTimeManager) {
            Objects.requireNonNull(firstGrantTimeManager);
            mFirstGrantTimeManager = firstGrantTimeManager;
            return this;
        }

        /** Set fake or custom {@link FirstGrantTimeDatastore} */
        public Builder setFirstGrantTimeDatastore(FirstGrantTimeDatastore firstGrantTimeDatastore) {
            Objects.requireNonNull(firstGrantTimeDatastore);
            mFirstGrantTimeDatastore = firstGrantTimeDatastore;
            return this;
        }

        /** Set fake or custom {@link HealthPermissionIntentAppsTracker} */
        public Builder setHealthPermissionIntentAppsTracker(
                HealthPermissionIntentAppsTracker healthPermissionIntentAppsTracker) {
            Objects.requireNonNull(healthPermissionIntentAppsTracker);
            mPermissionIntentAppsTracker = healthPermissionIntentAppsTracker;
            return this;
        }

        /** Set fake or custom {@link PermissionPackageChangesOrchestrator} */
        public Builder setPermissionPackageChangesOrchestrator(
                PermissionPackageChangesOrchestrator permissionPackageChangesOrchestrator) {
            Objects.requireNonNull(permissionPackageChangesOrchestrator);
            mPermissionPackageChangesOrchestrator = permissionPackageChangesOrchestrator;
            return this;
        }

        /** Set fake or custom {@link HealthConnectPermissionHelper} */
        public Builder setHealthConnectPermissionHelper(
                HealthConnectPermissionHelper healthConnectPermissionHelper) {
            Objects.requireNonNull(healthConnectPermissionHelper);
            mHealthConnectPermissionHelper = healthConnectPermissionHelper;
            return this;
        }

        /** Set fake or custom {@link HealthConnectPermissionsChangedListener} */
        public Builder setHealthConnectPermissionsChangedListener(
                HealthConnectPermissionsChangedListener permissionsChangedListener) {
            Objects.requireNonNull(permissionsChangedListener);
            mHealthConnectPermissionsChangedListener = permissionsChangedListener;
            return this;
        }

        /** Set fake or custom {@link HealthPermissionComplianceEvaluator} */
        public Builder setHealthPermissionComplianceEvaluator(
                HealthPermissionComplianceEvaluator complianceEvaluator) {
            Objects.requireNonNull(complianceEvaluator);
            mComplianceEvaluator = complianceEvaluator;
            return this;
        }

        /** Set fake or custom {@link HealthConnectNotificationSender} for export/import. */
        public Builder setExportImportNotificationSender(
                HealthConnectNotificationSender notificationSender) {
            mExportImportNotificationSender = Objects.requireNonNull(notificationSender);
            return this;
        }

        /** Set fake or custom {@link MigrationCleaner} */
        public Builder setMigrationCleaner(MigrationCleaner migrationCleaner) {
            Objects.requireNonNull(migrationCleaner);
            mMigrationCleaner = migrationCleaner;
            return this;
        }

        /** Set fake or custom {@link TimeSource} */
        public Builder setTimeSource(TimeSource timeSource) {
            Objects.requireNonNull(timeSource);
            mTimeSource = timeSource;
            return this;
        }

        /** Set fake or custom {@link FitnessRecordUpsertHelper} */
        public Builder setFitnessRecordUpsertHelper(
                FitnessRecordUpsertHelper fitnessRecordUpsertHelper) {
            Objects.requireNonNull(fitnessRecordUpsertHelper);
            mFitnessRecordUpsertHelper = fitnessRecordUpsertHelper;
            return this;
        }

        /** Set fake or custom {@link FitnessRecordReadHelper} */
        public Builder setFitnessReadRequestHandler(
                FitnessRecordReadHelper fitnessRecordReadHelper) {
            Objects.requireNonNull(fitnessRecordReadHelper);
            mFitnessRecordReadHelper = fitnessRecordReadHelper;
            return this;
        }

        /** Set fake or custom {@link FitnessRecordDeleteHelper} */
        public Builder setFitnessRecordDeleteHelper(
                FitnessRecordDeleteHelper fitnessRecordDeleteHelper) {
            Objects.requireNonNull(fitnessRecordDeleteHelper);
            mFitnessRecordDeleteHelper = fitnessRecordDeleteHelper;
            return this;
        }

        /** Set fake or custom {@link FitnessRecordDeleteHelper} */
        public Builder setFitnessRecordDeleteHelper(
                FitnessRecordAggregateHelper fitnessRecordAggregateHelper) {
            Objects.requireNonNull(fitnessRecordAggregateHelper);
            mFitnessRecordAggregateHelper = fitnessRecordAggregateHelper;
            return this;
        }

        /** Set fake or custom {@link MedicalDataSourceHelper} */
        public Builder setMedicalDataSourceHelper(MedicalDataSourceHelper medicalDataSourceHelper) {
            Objects.requireNonNull(medicalDataSourceHelper);
            mMedicalDataSourceHelper = medicalDataSourceHelper;
            return this;
        }

        /** Set fake or custom {@link MedicalResourceHelper} */
        public Builder setMedicalResourceHelper(MedicalResourceHelper medicalResourceHelper) {
            Objects.requireNonNull(medicalResourceHelper);
            mMedicalResourceHelper = medicalResourceHelper;
            return this;
        }

        /** Set fake or custom {@link MigrationBroadcastScheduler} */
        public Builder setMigrationBroadcastScheduler(
                MigrationBroadcastScheduler migrationBroadcastScheduler) {
            Objects.requireNonNull(migrationBroadcastScheduler);
            mMigrationBroadcastScheduler = migrationBroadcastScheduler;
            return this;
        }

        /** Set fake or custom {@link MigrationUiStateManager} */
        public Builder setMigrationUiStateManager(MigrationUiStateManager migrationUiStateManager) {
            Objects.requireNonNull(migrationUiStateManager);
            mMigrationUiStateManager = migrationUiStateManager;
            return this;
        }

        /** Set fake or custom {@link MigrationEntityHelper} */
        public Builder setMigrationEntityHelper(MigrationEntityHelper migrationEntityHelper) {
            Objects.requireNonNull(migrationEntityHelper);
            mMigrationEntityHelper = migrationEntityHelper;
            return this;
        }

        /** Set fake or custom {@link OnboardingStateManager} */
        public Builder setOnboardingStateManager(OnboardingStateManager onboardingStateManager) {
            Objects.requireNonNull(onboardingStateManager);
            mOnboardingStateManager = onboardingStateManager;
            return this;
        }

        /** Set fake or custom {@link OnboardingNotificationStateManager} */
        public Builder setOnboardingNotificationStateManager(
                OnboardingNotificationStateManager onboardingNotificationStateManager) {
            Objects.requireNonNull(onboardingNotificationStateManager);
            mOnboardingNotificationStateManager = onboardingNotificationStateManager;
            return this;
        }

        /** Set fake or custom {@link OnboardingNotificationSender} */
        public Builder setOnboardingNotificationSender(
                OnboardingNotificationSender onboardingNotificationSender) {
            Objects.requireNonNull(onboardingNotificationSender);
            mOnboardingNotificationSender = onboardingNotificationSender;
            return this;
        }

        /** Set fake or custom {@link NativeStepsNotificationStateManager} */
        public Builder setNativeStepsNotificationStateManager(
                NativeStepsNotificationStateManager nativeStepsNotificationStateManager) {
            Objects.requireNonNull(nativeStepsNotificationStateManager);
            mNativeStepsNotificationStateManager = nativeStepsNotificationStateManager;
            return this;
        }

        /** Set fake or custom {@link NativeStepsNotificationSender} */
        public Builder setNativeStepsNotificationSender(
                NativeStepsNotificationSender nativeStepsNotificationSender) {
            Objects.requireNonNull(nativeStepsNotificationSender);
            mNativeStepsNotificationSender = nativeStepsNotificationSender;
            return this;
        }

        /** Set fake or custom {@link PreferencesManager} */
        public Builder setPreferencesManager(PreferencesManager preferencesManager) {
            Objects.requireNonNull(preferencesManager);
            mPreferencesManager = preferencesManager;
            return this;
        }

        /** Set fake or custom {@link DatabaseStatsCollector} */
        public Builder setDatabaseStatsCollector(DatabaseStatsCollector databaseStatsCollector) {
            Objects.requireNonNull(databaseStatsCollector);
            mDatabaseStatsCollector = databaseStatsCollector;
            return this;
        }

        /** Set fake or custom {@link UsageStatsCollector} */
        public Builder setUsageStatsCollector(UsageStatsCollector usageStatsCollector) {
            Objects.requireNonNull(usageStatsCollector);
            mUsageStatsCollector = usageStatsCollector;
            return this;
        }

        /** Set fake or custom {@link ReadAccessLogsHelper} */
        public Builder setReadAccessLogsHelper(ReadAccessLogsHelper readAccessLogsHelper) {
            Objects.requireNonNull(readAccessLogsHelper);
            mReadAccessLogsHelper = readAccessLogsHelper;
            return this;
        }

        /** Set a custom directory to use instead of {@link Environment#getDataDirectory()}. */
        public Builder setEnvironmentDataDirectory(File environmentDataDirectory) {
            mEnvironmentDataDirectory = Objects.requireNonNull(environmentDataDirectory);
            return this;
        }

        /** Set fake or custom {@link AppOpsManagerLocal}. */
        public Builder setAppOpsManagerLocal(AppOpsManagerLocal appOpsManagerLocal) {
            mAppOpsManagerLocal = Objects.requireNonNull(appOpsManagerLocal);
            return this;
        }

        /** Set fake or custom {@link HealthConnectThreadScheduler}. */
        public Builder setThreadScheduler(HealthConnectThreadScheduler threadScheduler) {
            mThreadScheduler = Objects.requireNonNull(threadScheduler);
            return this;
        }

        /** Set fake or custom {@link DeviceDataSourceHelper}. */
        public Builder setDeviceDataSourceHelper(DeviceDataSourceHelper deviceDataSourceHelper) {
            mDeviceDataSourceHelper = Objects.requireNonNull(deviceDataSourceHelper);
            return this;
        }

        /** Set fake or custom {@link HealthFitnessStatsLog}. */
        public Builder setHealthFitnessStatsLog(HealthFitnessStatsLog statsLog) {
            mStatsLog = Objects.requireNonNull(statsLog);
            return this;
        }

        /** Set fake or custom {@link TrackerManager}. */
        public Builder setTrackerManager(TrackerManager trackerManager) {
            mTrackerManager = Objects.requireNonNull(trackerManager);
            return this;
        }

        /** Set a fake or custom {@link MigrationUtils}. */
        public Builder setMigrationUtils(MigrationUtils migrationUtils) {
            mMigrationUtils = migrationUtils;
            return this;
        }

        /** Set fake or custom {@link TrackerManager}. */
        public Builder setHealthConnectResourcesContext(
                HealthConnectResourcesContext resourcesContext) {
            mResourcesContext = Objects.requireNonNull(resourcesContext);
            return this;
        }

        /** Set fake or custom {@link UserManager}. */
        public Builder setUserManager(UserManager userManager) {
            mUserManager = Objects.requireNonNull(userManager);
            return this;
        }

        /** Set fake or custom {@link MatchmakingManager}. */
        public Builder setMatchingAppsManager(MatchmakingManager matchmakingManager) {
            mMatchmakingManager = Objects.requireNonNull(matchmakingManager);
            return this;
        }

        /** Set fake or custom {@link LatencyMetricsCollector}. */
        public Builder setLatencyMetricsCollector(LatencyMetricsCollector latencyMetricsCollector) {
            mLatencyMetricsCollector = Objects.requireNonNull(latencyMetricsCollector);
            return this;
        }

        /** Set fake or custom {@link LatencyMetricsLogger}. */
        public Builder setLatencyMetricsLogger(LatencyMetricsLogger latencyMetricsLogger) {
            mLatencyMetricsLogger = Objects.requireNonNull(latencyMetricsLogger);
            return this;
        }

        /** Set fake or custom {@link DataGranularityStatsCollector}. */
        public Builder setDataGranularityStatsCollector(
                DataGranularityStatsCollector dataGranularityStatsCollector) {
            mDataGranularityStatsCollector = Objects.requireNonNull(dataGranularityStatsCollector);
            return this;
        }

        /** Set fake or custom {@link DataGranularityStatsLogger}. */
        public Builder setDataGranularityStatsLogger(
                DataGranularityStatsLogger dataGranularityStatsLogger) {
            mDataGranularityStatsLogger = Objects.requireNonNull(dataGranularityStatsLogger);
            return this;
        }

        /** Set fake or custom {@link MatchmakingDenialStateManager}. */
        public Builder setMatchmakingDenialStateManager(
                MatchmakingDenialStateManager matchmakingDenialStateManager) {
            mMatchmakingDenialStateManager = Objects.requireNonNull(matchmakingDenialStateManager);
            return this;
        }

        /** Set fake or custom {@link Clock}. */
        public Builder setClock(Clock clock) {
            mClock = Objects.requireNonNull(clock);
            return this;
        }

        /** Set fake or custom {@link SyntheticPackageNameResolver}. */
        public Builder setSyntheticPackageNameResolver(
                SyntheticPackageNameResolver syntheticPackageNameResolver) {
            mSyntheticPackageNameResolver = syntheticPackageNameResolver;
            return this;
        }

        /** Set fake or custom {@link DeviceDataSourcesHelper}. */
        public Builder setDeviceDataSourcesHelper(DeviceDataSourcesHelper deviceDataSourcesHelper) {
            mDeviceDataSourcesHelper = deviceDataSourcesHelper;
            return this;
        }

        /** Set fake or custom {@link DeviceDataProviderManager}. */
        public Builder setDeviceDataProviderManager(
                DeviceDataProviderManager deviceDataProviderManager) {
            mDeviceDataProviderManager = deviceDataProviderManager;
            return this;
        }

        /** Set fake or custom {@link NativeStepsMigration}. */
        public Builder setNativeStepsMigration(NativeStepsMigration nativeStepsMigration) {
            mNativeStepsMigration = nativeStepsMigration;
            return this;
        }

        /** Set fake or custom {@link SyntheticPackageNameCreator}. */
        public Builder setSyntheticPackageNameCreator(
                SyntheticPackageNameCreator syntheticPackageNameCreator) {
            mSyntheticPackageNameCreator = syntheticPackageNameCreator;
            return this;
        }

        /** Set fake or custom {@link DeviceDataProviderMetadataHelper}. */
        public Builder setDeviceDataProviderMetadataHelper(
                DeviceDataProviderMetadataHelper deviceDataProviderMetadataHelper) {
            mDeviceDataProviderMetadataHelper = deviceDataProviderMetadataHelper;
            return this;
        }

        /** Set fake or custom {@link DeviceDataProviderDebugUtil}. */
        public Builder setDeviceDataProviderDebugUtil(
                DeviceDataProviderDebugUtil deviceDataProviderDebugUtil) {
            mDeviceDataProviderDebugUtil = deviceDataProviderDebugUtil;
            return this;
        }

        /** Set fake or custom {@link RateLimiter}. */
        public Builder setRateLimiter(RateLimiter rateLimiter) {
            mRateLimiter = Objects.requireNonNull(rateLimiter);
            return this;
        }

        /** Set fake or custom {@link HealthConnectServiceImpl}. */
        public Builder setHealthConnectServiceImpl(
                HealthConnectServiceImpl healthConnectServiceImpl) {
            mHealthConnectServiceImpl = Objects.requireNonNull(healthConnectServiceImpl);
            return this;
        }

        /** Build HealthConnectInjector */
        public HealthConnectInjector build() {
            return new HealthConnectInjectorImpl(this);
        }
    }
}
