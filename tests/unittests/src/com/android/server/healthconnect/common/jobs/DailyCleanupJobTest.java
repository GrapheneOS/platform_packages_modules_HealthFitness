/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.server.healthconnect.common.jobs;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.Process;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.server.healthconnect.common.accesslog.AccessLogsHelper;
import com.android.server.healthconnect.common.accesslog.AppOpLogsHelper;
import com.android.server.healthconnect.common.accesslog.ReadAccessLogsHelper;
import com.android.server.healthconnect.common.changelog.ChangeLogsHelper;
import com.android.server.healthconnect.common.changelog.ChangeLogsRequestHelper;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.preferences.PreferenceHelper;
import com.android.server.healthconnect.common.preferences.PreferencesManager;
import com.android.server.healthconnect.exportimport.ExportManager;
import com.android.server.healthconnect.fitness.FitnessRecordDeleteHelper;
import com.android.server.healthconnect.fitness.RecordDeleteTableRequest;
import com.android.server.healthconnect.fitness.helpers.HealthDataCategoryPriorityHelper;
import com.android.server.healthconnect.fitness.helpers.RecordDateHelper;
import com.android.server.healthconnect.injector.HealthConnectInjector;
import com.android.server.healthconnect.injector.HealthConnectInjectorImpl;
import com.android.server.healthconnect.migration.MigrationUiStateManager;
import com.android.server.healthconnect.storage.TransactionManager;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class DailyCleanupJobTest {
    private static final String AUTO_DELETE_DURATION_RECORDS_KEY =
            "auto_delete_duration_records_key";

    @Rule public final MockitoRule mMockitoRule = MockitoJUnit.rule();
    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock private PreferenceHelper mPreferenceHelper;
    @Mock private TransactionManager mTransactionManager;
    @Mock private FitnessRecordDeleteHelper mFitnessRecordDeleteHelper;
    @Mock private ExportManager mExportManager;

    @Mock private AppInfoHelper mAppInfoHelper;
    @Mock private AppOpLogsHelper mAppOpLogsHelper;
    @Mock private HealthDataCategoryPriorityHelper mHealthDataCategoryPriorityHelper;
    @Mock private RecordDateHelper mActivityDateHelper;
    @Mock private MigrationUiStateManager mMigrationUiStateManager;
    @Mock Context mContext;

    private HealthConnectInjector mHealthConnectInjector;
    private DailyCleanupJob mDailyCleanupJob;

    @Before
    public void setup() {
        when(mContext.getUser()).thenReturn(Process.myUserHandle());
        when(mContext.getApplicationContext()).thenReturn(mContext);
        mHealthConnectInjector =
                HealthConnectInjectorImpl.newBuilderForTest(mContext)
                        .setHealthDataCategoryPriorityHelper(mHealthDataCategoryPriorityHelper)
                        .setPreferenceHelper(mPreferenceHelper)
                        .setExportManager(mExportManager)
                        .setTransactionManager(mTransactionManager)
                        .setFitnessRecordDeleteHelper(mFitnessRecordDeleteHelper)
                        .setMigrationUiStateManager(mMigrationUiStateManager)
                        .setAppInfoHelper(mAppInfoHelper)
                        .setAppOpLogsHelper(mAppOpLogsHelper)
                        .setActivityDateHelper(mActivityDateHelper)
                        .build();
        mDailyCleanupJob = mHealthConnectInjector.getDailyCleanupJob();
    }

    @Test
    public void testStartDailyCleanup_getPreferenceReturnNull() {
        when(mPreferenceHelper.getPreference(AUTO_DELETE_DURATION_RECORDS_KEY)).thenReturn(null);

        mDailyCleanupJob.startDailyCleanup();

        verifyNoMoreInteractions(mFitnessRecordDeleteHelper);
        verify(mAppInfoHelper).syncAppInfoRecordTypesUsed();
        verify(mHealthDataCategoryPriorityHelper).reSyncHealthDataPriorityTable();
        verify(mActivityDateHelper, times(1)).reSyncForAllRecords();
    }

    @Test
    public void testStartDailyCleanup_getPreferenceReturnNonNull() {
        when(mPreferenceHelper.getPreference(AUTO_DELETE_DURATION_RECORDS_KEY))
                .thenReturn(String.valueOf(30));

        mDailyCleanupJob.startDailyCleanup();

        verify(mFitnessRecordDeleteHelper)
                .deleteRecordsUnrestricted(Mockito.argThat(this::checkTableNamesDeleteRecords));
        verify(mAppInfoHelper).syncAppInfoRecordTypesUsed();
        verify(mHealthDataCategoryPriorityHelper).reSyncHealthDataPriorityTable();
        verify(mActivityDateHelper, times(1)).reSyncForAllRecords();
    }

    private boolean checkTableNamesDeleteRecords(List<RecordDeleteTableRequest> list) {
        Set<String> tableNames = new HashSet<>();
        for (RecordDeleteTableRequest request : list) {
            tableNames.add(request.getTableName());
        }
        return tableNames.equals(getTableNamesForDeletingStaleRecordEntries());
    }

    List<RecordDeleteTableRequest> getDeleteTableRequests(int recordAutoDeletePeriod) {
        List<RecordDeleteTableRequest> deleteTableRequests = new ArrayList<>();

        mHealthConnectInjector
                .getInternalHealthConnectMappings()
                .getRecordHelpers()
                .forEach(
                        (recordHelper) -> {
                            RecordDeleteTableRequest request =
                                    recordHelper.getDeleteRequestForAutoDelete(
                                            recordAutoDeletePeriod);
                            deleteTableRequests.add(request);
                        });

        return deleteTableRequests;
    }

    Set<String> getTableNamesForDeletingStaleRecordEntries() {
        Set<String> tableNames = new HashSet<>();

        for (RecordDeleteTableRequest deleteTableRequest : getDeleteTableRequests(30)) {
            tableNames.add(deleteTableRequest.getTableName());
        }

        return tableNames;
    }

    Set<String> getTableNamesForDeletingStaleChangeLogEntries() {
        Set<String> tableNames = new HashSet<>();

        tableNames.add(ChangeLogsHelper.getDeleteRequestForAutoDelete().getTableName());
        tableNames.add(ChangeLogsRequestHelper.getDeleteRequestForAutoDelete().getTableName());

        return tableNames;
    }

    Set<String> getTableNamesForDeletingStaleAccessLogsEntries() {
        Set<String> tableNames = new HashSet<>();

        tableNames.add(AccessLogsHelper.getDeleteRequestForAutoDelete().getTableName());
        tableNames.add(ReadAccessLogsHelper.getDeleteRequestForAutoDelete().getTableName());

        return tableNames;
    }

    @Test
    public void testStartDailyCleanup_appIconsResizeNotCompleted_callsResize() {
        when(mPreferenceHelper.getPreference(PreferencesManager.APP_ICONS_RESIZE_COMPLETED_KEY))
                .thenReturn("false");
        when(mAppInfoHelper.resizeLargeAppIcons()).thenReturn(true);

        mDailyCleanupJob.startDailyCleanup();

        verify(mAppInfoHelper).resizeLargeAppIcons();
        verify(mPreferenceHelper)
                .insertOrReplacePreference(
                        PreferencesManager.APP_ICONS_RESIZE_COMPLETED_KEY, "true");
    }

    @Test
    public void testStartDailyCleanup_appIconsResizeFailed_doesNotUpdatePreference() {
        when(mPreferenceHelper.getPreference(PreferencesManager.APP_ICONS_RESIZE_COMPLETED_KEY))
                .thenReturn("false");
        when(mAppInfoHelper.resizeLargeAppIcons()).thenReturn(false);

        mDailyCleanupJob.startDailyCleanup();

        verify(mAppInfoHelper).resizeLargeAppIcons();
        verify(mPreferenceHelper, times(0))
                .insertOrReplacePreference(
                        PreferencesManager.APP_ICONS_RESIZE_COMPLETED_KEY, "true");
    }

    @Test
    public void testStartDailyCleanup_appIconsResizeCompleted_doesNotCallResize() {
        when(mPreferenceHelper.getPreference(PreferencesManager.APP_ICONS_RESIZE_COMPLETED_KEY))
                .thenReturn("true");

        mDailyCleanupJob.startDailyCleanup();

        verify(mAppInfoHelper, times(0)).resizeLargeAppIcons();
    }
}
