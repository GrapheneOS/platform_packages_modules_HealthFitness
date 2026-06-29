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

package com.android.server.healthconnect.device.tracker;

import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_ACTIVE_CALORIES_BURNED;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_DISTANCE;
import static android.health.connect.datatypes.RecordTypeIdentifier.RECORD_TYPE_STEPS;
import static android.healthconnect.testing.unittest.TaskUtils.TEST_USER;

import static com.android.server.healthconnect.device.DeviceRecordHelper.DEVICE_DATA_PROVIDER_PACKAGE;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.health.connect.HealthDataCategory;
import android.health.connect.HealthPermissions;
import android.healthconnect.testing.unittest.FakeDeviceUtils;
import android.healthconnect.testing.unittest.mocks.AndroidPackageMocker;
import android.healthconnect.testing.unittest.rules.PersistentTemporaryFolder;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.healthfitness.flags.AconfigFlagHelper;
import com.android.healthfitness.flags.Flags;
import com.android.server.healthconnect.HealthConnectThreadScheduler;
import com.android.server.healthconnect.common.accesslog.AppOpLogsHelper;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.device.DeviceDataSourceHelper;
import com.android.server.healthconnect.device.FakeSerialDeviceDataProviderManager;
import com.android.server.healthconnect.device.FakeSerialDeviceDataSourceHelper;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationSender;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager;
import com.android.server.healthconnect.device.notification.NativeStepsNotificationStateManager.NotificationType;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.permission.FirstGrantTimeManager;
import com.android.server.healthconnect.permission.HealthPermissionIntentAppsTracker;
import com.android.server.healthconnect.storage.HealthConnectContext;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;

/** Unit tests for {@link TrackerManagerImpl} */
@RunWith(AndroidJUnit4.class)
public class TrackerManagerImplTest {

    private static final String TEST_PACKAGE_NAME = "com.test.app";

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final PersistentTemporaryFolder mEnvironmentDataDir = new PersistentTemporaryFolder();

    private Context mContext;
    private PackageManager mPackageManager;
    @Mock private SensorManager mSensorManager;
    private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    @Mock private UserManager mUserManager;
    private AppInfoHelper mAppInfoHelper;
    private HealthConnectInjector mHealthConnectInjector;
    private NativeStepsNotificationStateManager mNativeStepsNotificationStateManager;
    @Mock private NativeStepsNotificationSender mNativeStepsNotificationSender;
    @Mock private HealthConnectThreadScheduler mThreadScheduler;
    private final FakeDeviceUtils mDeviceUtils = new FakeDeviceUtils();
    private FakeSerialDeviceDataProviderManager mDeviceDataProviderManager;
    private TrackerManager mTrackerManager;

    @Before
    public void setup() throws Exception {
        when(mThreadScheduler.schedulePassiveTrackerTask(any(), anyLong()))
                .thenAnswer(
                        invocation -> {
                            ((Runnable) invocation.getArgument(0)).run();
                            return Optional.of(mock(ScheduledFuture.class));
                        });
        mContext = spy(InstrumentationRegistry.getInstrumentation().getContext());
        doReturn(mContext).when(mContext).getApplicationContext();
        AndroidPackageMocker.addToContext(mContext);
        mPackageManager = mContext.getPackageManager();
        when(mContext.getPackageManager()).thenReturn(mPackageManager);
        doReturn(mSensorManager).when(mContext).getSystemService(SensorManager.class);
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(createSensor());
        when(mSensorManager.registerListener(any(), any(), anyInt(), anyInt())).thenReturn(true);
        doReturn(TEST_USER).when(mContext).getUser();
        doReturn(true).when(mUserManager).isUserUnlocked();
        doReturn(true).when(mUserManager).isUserUnlocked(TEST_USER);
        DeviceDataSourceHelper deviceDataSourceHelper = new FakeSerialDeviceDataSourceHelper();
        HealthConnectContext hcContext =
                HealthConnectContext.create(
                        mContext, mContext.getUser(), null, mEnvironmentDataDir.getRoot());
        mHealthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(mContext)
                        .setFirstGrantTimeManager(mock(FirstGrantTimeManager.class))
                        .setHealthPermissionIntentAppsTracker(
                                mock(HealthPermissionIntentAppsTracker.class))
                        .setAppOpLogsHelper(mock(AppOpLogsHelper.class))
                        .setUserManager(mUserManager)
                        .setDeviceUtils(mDeviceUtils)
                        .setThreadScheduler(mThreadScheduler)
                        .setNativeStepsNotificationSender(mNativeStepsNotificationSender)
                        .setDeviceDataSourceHelper(deviceDataSourceHelper)
                        .setDeviceDataProviderManager(mDeviceDataProviderManager)
                        .setEnvironmentDataDirectory(mEnvironmentDataDir.getRoot())
                        .build();
        mAppInfoHelper = mHealthConnectInjector.getAppInfoHelper();
        mHealthDataCategoryPriorityHelper =
                mHealthConnectInjector.getHealthDataCategoryPriorityHelper();
        mNativeStepsNotificationStateManager =
                mHealthConnectInjector.getNativeStepsNotificationStateManager();
        mTrackerManager = mHealthConnectInjector.getTrackerManager();
        if (AconfigFlagHelper.isDeviceDataProvidersEnabled()) {
            mDeviceDataProviderManager =
                    new FakeSerialDeviceDataProviderManager(
                            hcContext,
                            mHealthConnectInjector.getDeviceInfoHelper(),
                            mHealthConnectInjector.getAppInfoHelper(),
                            mHealthConnectInjector.getDeviceDataSourceHelper(),
                            mHealthConnectInjector.getDeviceDataSourcesHelper(),
                            mHealthConnectInjector.getDeviceDataProviderMetadataHelper(),
                            mHealthConnectInjector.getFitnessRecordUpsertHelper(),
                            mHealthConnectInjector.getFitnessRecordReadHelper(),
                            mHealthConnectInjector.getFitnessRecordDeleteHelper(),
                            mHealthConnectInjector.getSyntheticPackageNameCreator(),
                            mHealthConnectInjector.getPreferenceHelper(),
                            mHealthConnectInjector.getHealthDataCategoryPriorityHelper(),
                            mHealthConnectInjector.getInternalHealthConnectMappings(),
                            mHealthConnectInjector.getHealthConnectMappings(),
                            true);
            mDeviceDataProviderManager.initializeOrRefreshCurrentDeviceIds();
            mDeviceDataProviderManager.advertiseCurrentDeviceNativeCapabilities();
            mTrackerManager =
                    new TrackerManagerImpl(
                            mContext,
                            mHealthConnectInjector.getThreadScheduler(),
                            mHealthConnectInjector.getDeviceRecordHelper(),
                            mHealthConnectInjector.getDeviceDataSourceHelper(),
                            mDeviceDataProviderManager,
                            mHealthDataCategoryPriorityHelper,
                            mUserManager,
                            mDeviceUtils,
                            mHealthConnectInjector.getPreferenceHelper(),
                            mContext.getUser(),
                            mHealthConnectInjector.getNativeStepsNotificationStateManager(),
                            mHealthConnectInjector.getNativeStepsNotificationSender());
            clearInvocations(mSensorManager);
        }
    }

    @After
    public void tearDown() throws Exception {
        reset(mContext, mPackageManager, mSensorManager);
    }

    @Test
    public void stepTrackingEnabled_initialize_doesNotThrow() {
        mTrackerManager.initializeOrRefresh();
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void stepTrackingEnabled_withDdpFlags_initialize_doesNotThrow() {
        mTrackerManager.initializeOrRefresh();
    }

    @Test
    public void stepTrackingEnabled_initialize_initializeNotificationPreferenceOnDisable() {
        mTrackerManager.initializeOrRefresh();
        String stepsKey =
                mNativeStepsNotificationStateManager.getPreferenceKey(NotificationType.STEPS);
        assertThat(mHealthConnectInjector.getPreferenceHelper().getPreference(stepsKey))
                .isEqualTo("true");
    }

    @Test
    public void noAppsGrantedReadSteps_noPackagesReturned() {
        List<String> packages =
                ((TrackerManagerImpl) mTrackerManager)
                        .getPackagesHoldingPermission(HealthPermissions.READ_STEPS);

        assertThat(packages).isEmpty();
    }

    @Test
    public void appGrantedReadStepsPermission_isReturnedInList() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);

        List<String> packages =
                ((TrackerManagerImpl) mTrackerManager)
                        .getPackagesHoldingPermission(HealthPermissions.READ_STEPS);

        assertThat(packages).containsExactly(TEST_PACKAGE_NAME);
    }

    @Test
    public void appPregrantedReadStepsPermission_notReturnedInEligibleList() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        setAsPregrantedApp(TEST_PACKAGE_NAME);

        List<String> packages =
                ((TrackerManagerImpl) mTrackerManager)
                        .getPackagesHoldingPermission(HealthPermissions.READ_STEPS);

        assertThat(packages).isEmpty();
    }

    @Test
    public void appHasPermission_deviceHasNoSensor_doesNotSubscribeToSensorManager() {
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(null);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager).getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        // We don't subscribe because there is no step sensor
        verify(mSensorManager, never()).registerListener(any(), any(), anyInt(), anyInt());
    }

    @Test
    public void appHasPermission_deviceHasNoSensor_doesNotRegisterPermissionChangeListener() {
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(null);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager, never()).addOnPermissionsChangeListener(any());
    }

    @Test
    public void
            appHasPermission_sensorManagerUnavailable_doesNotRegisterPermissionChangeListener() {
        doReturn(null).when(mContext).getSystemService(SensorManager.class);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager, never()).addOnPermissionsChangeListener(any());
    }

    @Test
    public void appHasPermission_deviceHasSensor_subscribesToSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
    }

    @Test
    public void
            appHasPermission_stepsPreferenceEnabled_deviceHasNoSensor_doesNotSendNotification() {
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(null);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());
    }

    @Test
    public void
            appHasPermission_hasSensor_stepsPreferenceEnabled_wasSeenPrefUnset_sendsNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        mHealthConnectInjector
                .getPreferenceHelper()
                .removeKey(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS));
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void
            appHasPermission_hasSensor_stepsPreferenceEnabled_wasSeenPrefFalse_sendsNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS),
                        String.valueOf(false));
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void appHasPermission_hasSensor_stepsPreferenceEnabled_wasSeenPrefTrue_noNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS),
                        String.valueOf(true));
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());
    }

    @Test
    public void appHasPermission_deviceHasSensor_stepsPreferenceEnabled_sendsNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void afterInitialSubscribes_doesNotCallSubscribeAgain() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        InOrder inOrderMock = inOrder(mSensorManager);
        inOrderMock
                .verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
        mTrackerManager.initializeOrRefresh();
        inOrderMock
                .verify(mSensorManager, never())
                .registerListener(any(), any(), anyInt(), anyInt());
    }

    @Test
    public void ifNotTracking_doesNotCallUnsubscribe() {
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager, never()).unregisterListener(any(StepSensorEventListener.class));
    }

    @Test
    public void appHasPermission_deviceHasSensor_flushesSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager).flush(any(StepSensorEventListener.class));
    }

    @Test
    public void afterSensorManagerSubscription_appLosesPermission_unsubscribeFromSensorManager()
            throws Exception {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());

        revokeStepsPermissionForAllApps();
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager).unregisterListener(any(StepSensorEventListener.class));
    }

    @Test
    public void healthConnectIsNotFullyAvailable_stepTrackingNotStarted() throws Exception {
        mDeviceUtils.setHealthConnectFullyAvailable(false);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager, never()).registerListener(any(), any(), anyInt(), anyInt());
    }

    @Test
    @DisableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void duringInitialization_legacyDeviceDataPackageAddedToAppPriorityList() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        assertThat(mAppInfoHelper.getAppInfoMap()).isEmpty();
        mTrackerManager.initializeOrRefresh();
        assertThat(mAppInfoHelper.getAppInfoMap()).hasSize(1);
        assertThat(mAppInfoHelper.getAppInfoMap().get(DEVICE_DATA_PROVIDER_PACKAGE)).isNotNull();
    }

    @Test
    @EnableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void duringInitialization_withDdpFlags_deviceDataPackageAddedToAppPriorityList() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        assertThat(
                        mHealthDataCategoryPriorityHelper.getAppIdPriorityOrder(
                                HealthDataCategory.ACTIVITY))
                .isEmpty();
        mTrackerManager.initializeOrRefresh();
        assertThat(mAppInfoHelper.getAppInfoMap()).hasSize(1);
        assertThat(
                        mAppInfoHelper
                                .getAppInfoMap()
                                .get(mDeviceDataProviderManager.getStableCurrentDeviceId()))
                .isNotNull();
        assertThat(mAppInfoHelper.getAppInfoMap().get(DEVICE_DATA_PROVIDER_PACKAGE)).isNull();
        assertThat(
                        mHealthDataCategoryPriorityHelper.getAppIdPriorityOrder(
                                HealthDataCategory.ACTIVITY))
                .hasSize(1);
    }

    @Test
    @DisableFlags({Flags.FLAG_DEVICE_DATA_PROVIDERS_API, Flags.FLAG_DEVICE_DATA_PROVIDERS_DB})
    public void userIsNotUnlocked_stepsTrackingNotStarted() {
        assertThat(mAppInfoHelper.getAppInfoMap()).isEmpty();
        doReturn(false).when(mUserManager).isUserUnlocked();
        mTrackerManager.initializeOrRefresh();
        assertThat(mAppInfoHelper.getAppInfoMap()).isEmpty();
    }

    @Test
    public void onInitialize_addsListenerForPermissionChanges() {
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager)
                .addOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
    }

    @Test
    public void initializeOrRefresh_multipleCalls_onlyAddsPermissionListenerOnce() {
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager)
                .addOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager)
                .addOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
    }

    @Test
    public void initializeOrRefresh_multipleCalls_sendsNotificationOnce() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
        mNativeStepsNotificationStateManager.disable(NotificationType.STEPS);
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void onInitialize_appendsDevicePackageToPriorityList_onlyOnce() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();

        // The first initialize call should add the device package to the priority list.
        mTrackerManager.initializeOrRefresh();
        // Then explicitly remove it.
        mHealthDataCategoryPriorityHelper.setPriorityOrder(HealthDataCategory.ACTIVITY, List.of());
        mTrackerManager.initializeOrRefresh();
        assertThat(
                        mHealthDataCategoryPriorityHelper.getAppIdPriorityOrder(
                                HealthDataCategory.ACTIVITY))
                .isEmpty();
    }

    @Test
    public void onAppPermissionGranted_listenerTriggered_refreshesTrackerStatusAndSubscribes()
            throws Exception {
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());

        grantAppStepsPermission(TEST_PACKAGE_NAME);
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);
        verify(mThreadScheduler).scheduleInternalTask(taskCaptor.capture());
        taskCaptor.getValue().run();

        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
    }

    @Test
    public void onAppPermissionGranted_sensorBecomesUnavailable_doesNotSubscribe() {
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        // Initial state: no apps have permission, so not subscribed yet.
        // Listener should be added.
        manager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        verify(mSensorManager, never())
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());

        // State change: sensor becomes unavailable
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(null);
        grantAppStepsPermission(TEST_PACKAGE_NAME);

        // Trigger listener
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);
        verify(mThreadScheduler).scheduleInternalTask(taskCaptor.capture());
        taskCaptor.getValue().run();

        // Verify we don't subscribe because sensor is unavailable
        verify(mSensorManager, never())
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
    }

    @Test
    public void noApps_doesNotSendNotification_disablesFutureNotifications() {
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());
        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS))
                .isFalse();
    }

    @Test
    public void onAppPermissionGranted_doesNotSendNotification() {
        mTrackerManager.initializeOrRefresh();
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());
    }

    @Test
    public void onAppPermissionRevoked_listenerTriggered_refreshesTrackerStatusAndUnsubscribes()
            throws Exception {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());

        revokeStepsPermissionForAllApps();
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);
        verify(mThreadScheduler).scheduleInternalTask(taskCaptor.capture());
        taskCaptor.getValue().run();

        verify(mSensorManager).unregisterListener(any(StepSensorEventListener.class));
    }

    @Test
    public void onAppPermissionRevoked_listenerTriggered_doesNotRemovePermissionsListener()
            throws Exception {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        TrackerManager manager = mHealthConnectInjector.getTrackerManager();
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());

        revokeStepsPermissionForAllApps();
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);

        verify(mPackageManager, never())
                .removeOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
    }

    @Test
    public void onAppPermissionRevoked_refreshesTrackerStatusAndResetsSensorListener()
            throws Exception {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        StepSensorEventListener listenerMock = mock(StepSensorEventListener.class);
        TrackerManagerImpl manager = (TrackerManagerImpl) mTrackerManager;
        manager.mListener = listenerMock;
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        manager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());

        revokeStepsPermissionForAllApps();
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);
        verify(mThreadScheduler).scheduleInternalTask(taskCaptor.capture());
        taskCaptor.getValue().run();

        verify(listenerMock).reset();
    }

    @Test
    public void withValidSubscription_clearTracker_unsubscribesAndResetsListener() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        StepSensorEventListener listenerMock = mock(StepSensorEventListener.class);
        TrackerManagerImpl manager = (TrackerManagerImpl) mTrackerManager;
        manager.mListener = listenerMock;
        manager.initializeOrRefresh();
        verify(mSensorManager).registerListener(any(), any(), anyInt(), anyInt());

        manager.clearTracker();

        verify(mSensorManager).unregisterListener(listenerMock);
        verify(listenerMock).reset();
    }

    @Test
    public void withValidSubscription_clearTracker_unregisterPermissionListener() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager).registerListener(any(), any(), anyInt(), anyInt());
        mTrackerManager.clearTracker();
        verify(mPackageManager)
                .removeOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
    }

    @Test
    public void exceptionThrownWithinPermissionListener_exceptionCaught() throws Exception {
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());

        when(mPackageManager.getPermissionFlags(any(), any(), any()))
                .thenThrow(new RuntimeException("Something went wrong"));
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);
        verify(mThreadScheduler).scheduleInternalTask(taskCaptor.capture());
        taskCaptor.getValue().run();

        // Verify that the method which we forced to throw was actually called.
        verify(mPackageManager, times(2)).getPermissionFlags(any(), any(), any());
    }

    @Test
    public void onPermissionsChanged_multipleCalls_debounced() {
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        PackageManager.OnPermissionsChangedListener listener = permissionsListenerCaptor.getValue();

        // Override setup stub to not run immediately and return distinct futures
        ScheduledFuture<?> future1 = mock(ScheduledFuture.class);
        ScheduledFuture<?> future2 = mock(ScheduledFuture.class);
        doReturn(Optional.of(future1), Optional.of(future2))
                .when(mThreadScheduler)
                .schedulePassiveTrackerTask(any(), anyLong());

        // First call
        listener.onPermissionsChanged(0);
        verify(mThreadScheduler)
                .schedulePassiveTrackerTask(
                        any(), eq(HealthConnectThreadScheduler.CALLBACK_DEBOUNCE_MILLIS));

        // Second call should cancel the first one
        listener.onPermissionsChanged(0);
        verify(future1).cancel(false);
        verify(mThreadScheduler, times(2)).schedulePassiveTrackerTask(any(), anyLong());
    }

    @Test
    public void onPermissionsChanged_clearTracker_cancelsPendingDebounceTask() {
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());
        PackageManager.OnPermissionsChangedListener listener = permissionsListenerCaptor.getValue();

        ScheduledFuture<?> future = mock(ScheduledFuture.class);
        doReturn(Optional.of(future))
                .when(mThreadScheduler)
                .schedulePassiveTrackerTask(any(), anyLong());

        listener.onPermissionsChanged(0);
        mTrackerManager.clearTracker();

        verify(future).cancel(false);
    }

    @Test
    public void stepTrackingExplicitlyDisabledViaPreference_unsubscribesFromSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference("TRACKING_PREF_1", String.valueOf(false));
        TrackerManagerImpl manager =
                spy((TrackerManagerImpl) mHealthConnectInjector.getTrackerManager());

        manager.initializeOrRefresh();

        verify(manager).unsubscribeFromSensorManager();
    }

    @Test
    public void stepTrackingExplicitlyEnabledViaPreference_doesNotUnsubscribeFromSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference("TRACKING_PREF_1", String.valueOf(true));
        TrackerManagerImpl manager = spy((TrackerManagerImpl) mTrackerManager);
        manager.initializeOrRefresh();

        verify(manager, never()).unsubscribeFromSensorManager();
    }

    @Test
    public void stepTrackingUnsetInPreference_doesNotUnsubscribeFromSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector.getPreferenceHelper().removeKey("TRACKING_PREF_1");
        TrackerManagerImpl manager = spy((TrackerManagerImpl) mTrackerManager);
        manager.initializeOrRefresh();

        verify(manager, never()).unsubscribeFromSensorManager();
    }

    @Test
    public void stepTrackingExplicitlyDisabledViaPreference_doesNotSendNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_STEPS, String.valueOf(false));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_DISTANCE, String.valueOf(false));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_ACTIVE_CALORIES_BURNED,
                        String.valueOf(false));
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());
    }

    @Test
    public void stepTrackingExplicitlyEnabledViaPreference_sendsNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference("TRACKING_PREF_1", String.valueOf(true));
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void stepTrackingUnsetInPreference_sendsNotification() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector.getPreferenceHelper().removeKey("TRACKING_PREF_1");
        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    public void stepTrackingEnabledViaPreference_subscribesToSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference("TRACKING_PREF_1", String.valueOf(true));
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
    }

    @Test
    public void stepTrackingEnabled_preferenceAbsent_subscribesToSensorManager() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager)
                .registerListener(
                        any(StepSensorEventListener.class), any(Sensor.class), anyInt(), anyInt());
    }

    @Test
    public void withValidSubscription_stepTrackingDisabledViaPref_unregistersPermissionListener() {
        grantAppStepsPermission(TEST_PACKAGE_NAME);
        mTrackerManager.initializeOrRefresh();
        verify(mSensorManager).registerListener(any(), any(), anyInt(), anyInt());

        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_STEPS, String.valueOf(false));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_DISTANCE, String.valueOf(false));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        "TRACKING_PREF_" + RECORD_TYPE_ACTIVE_CALORIES_BURNED,
                        String.valueOf(false));
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager)
                .removeOnPermissionsChangeListener(
                        any(PackageManager.OnPermissionsChangedListener.class));
    }

    @Test
    public void onAppPermissionGranted_listenerTriggered_scheduledOnBackgroundThread() {
        ArgumentCaptor<PackageManager.OnPermissionsChangedListener> permissionsListenerCaptor =
                ArgumentCaptor.forClass(PackageManager.OnPermissionsChangedListener.class);
        mTrackerManager.initializeOrRefresh();
        verify(mPackageManager).addOnPermissionsChangeListener(permissionsListenerCaptor.capture());

        grantAppStepsPermission(TEST_PACKAGE_NAME);
        permissionsListenerCaptor.getValue().onPermissionsChanged(/* uid= */ 0);

        verify(mThreadScheduler, times(1)).scheduleInternalTask(any());
    }

    @Test
    public void getNativeTrackingRecordTypes_withSensor_returnsSupportedRecordTypes() {
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER))
                .thenReturn(mock(Sensor.class));
        Set<Integer> recordTypes = TrackerManager.getNativeTrackingRecordTypes(mContext);
        assertThat(recordTypes).contains(RECORD_TYPE_STEPS);
    }

    @Test
    public void getNativeTrackingRecordTypes_noSensor_returnsEmptySet() {
        when(mSensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)).thenReturn(null);
        Set<Integer> recordTypes = TrackerManager.getNativeTrackingRecordTypes(mContext);
        assertThat(recordTypes).isEmpty();
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    public void notification_flagEnabled_legacyStepsSeen_hasDistancePermission_sendsNotification() {
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS),
                        String.valueOf(true));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.DISTANCE_CALORIES),
                        String.valueOf(false));

        grantAppPermission(TEST_PACKAGE_NAME, HealthPermissions.READ_DISTANCE);

        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    public void flagEnabled_stepsSeen_noDistCal_noNotification() {
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS),
                        String.valueOf(true));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.DISTANCE_CALORIES),
                        String.valueOf(false));

        grantAppStepsPermission(TEST_PACKAGE_NAME);

        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());

        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS))
                .isFalse();
        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isFalse();
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    public void notification_flagEnabled_legacyStepsNotSeen_hasStepsPermission_sendsNotification() {
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS),
                        String.valueOf(false));
        mHealthConnectInjector
                .getPreferenceHelper()
                .insertOrReplacePreference(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.DISTANCE_CALORIES),
                        String.valueOf(false));

        grantAppStepsPermission(TEST_PACKAGE_NAME);

        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender).sendNotification(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_DISTANCE_AND_CALORIES_TRACKING_ENABLED)
    public void notification_flagEnabled_newUser_noPermissions_noNotification_disablesBoth() {
        mHealthConnectInjector
                .getPreferenceHelper()
                .removeKey(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.STEPS));
        mHealthConnectInjector
                .getPreferenceHelper()
                .removeKey(
                        mNativeStepsNotificationStateManager.getPreferenceKey(
                                NotificationType.DISTANCE_CALORIES));

        revokeStepsPermissionForAllApps();

        mTrackerManager.initializeOrRefresh();
        verify(mNativeStepsNotificationSender, never()).sendNotification(any());

        assertThat(mNativeStepsNotificationStateManager.isEnabled(NotificationType.STEPS))
                .isFalse();
        assertThat(
                        mNativeStepsNotificationStateManager.isEnabled(
                                NotificationType.DISTANCE_CALORIES))
                .isFalse();
    }

    private void grantAppPermission(String packageName, String permission) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = packageName;

        when(mPackageManager.getPackagesHoldingPermissions(
                        eq(new String[] {permission}), argThat(flag -> (flag.getValue() == 0))))
                .thenReturn(List.of(packageInfo));
    }

    private void grantAppStepsPermission(String packageName) {
        PackageInfo packageInfo = new PackageInfo();
        packageInfo.packageName = packageName;

        when(mPackageManager.getPackagesHoldingPermissions(
                        eq(new String[] {HealthPermissions.READ_STEPS}),
                        argThat(flag -> (flag.getValue() == 0))))
                .thenReturn(List.of(packageInfo));
    }

    private void revokeStepsPermissionForAllApps() {
        when(mPackageManager.getPackagesHoldingPermissions(
                        eq(new String[] {HealthPermissions.READ_STEPS}),
                        argThat(flag -> (flag.getValue() == 0))))
                .thenReturn(List.of());
    }

    private void setAsPregrantedApp(String packageName) {
        when(mPackageManager.getPermissionFlags(
                        eq(HealthPermissions.READ_STEPS), eq(packageName), any()))
                .thenReturn(PackageManager.FLAG_PERMISSION_GRANTED_BY_DEFAULT);
    }

    private static Sensor createSensor() throws Exception {
        Constructor<Sensor> constr = Sensor.class.getDeclaredConstructor();
        constr.setAccessible(true);
        Sensor sensor = constr.newInstance();
        setSensorType(sensor, Sensor.TYPE_STEP_COUNTER, "Step sensor");
        return sensor;
    }

    private static void setSensorType(Sensor sensor, int type, String strType) throws Exception {
        Method setter = Sensor.class.getDeclaredMethod("setType", Integer.TYPE);
        setter.setAccessible(true);
        setter.invoke(sensor, type);
        if (strType != null) {
            Field f = sensor.getClass().getDeclaredField("mStringType");
            f.setAccessible(true);
            f.set(sensor, strType);
        }
    }
}
