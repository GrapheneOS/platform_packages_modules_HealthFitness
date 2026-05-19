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

package com.android.server.healthconnect.fitness;

import static android.health.connect.Constants.DEFAULT_LONG;

import static com.android.server.healthconnect.fitness.recordhelpers.RecordHelper.MAX_SERIES_SAMPLES_PER_READ;
import static com.android.server.healthconnect.storage.utils.StorageUtils.getCursorInt;

import android.annotation.Nullable;
import android.database.Cursor;
import android.health.connect.PageTokenWrapper;
import android.health.connect.ReadRecordsRequestUsingIds;
import android.health.connect.aidl.ReadRecordsRequestParcel;
import android.health.connect.internal.datatypes.RecordInternal;
import android.util.Pair;

import com.android.healthfitness.beta.Flags;
import com.android.server.healthconnect.common.accesslog.AccessLogsHelper;
import com.android.server.healthconnect.common.accesslog.ReadAccessLogsHelper;
import com.android.server.healthconnect.common.metadata.AppInfoHelper;
import com.android.server.healthconnect.common.metadata.DeviceInfoHelper;
import com.android.server.healthconnect.fitness.mappings.InternalHealthConnectMappings;
import com.android.server.healthconnect.fitness.recordhelpers.RecordHelper;
import com.android.server.healthconnect.storage.TransactionManager;
import com.android.server.healthconnect.storage.request.ReadTableRequest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Read FitnessRecords from the database based on the given request, using the TransactionManager.
 *
 * <p>FitnessRecord refers to any of the record types defined in {@link
 * android.health.connect.datatypes.RecordTypeIdentifier};
 *
 * @hide
 */
public class FitnessRecordReadHelper {
    public static final String TYPE_NOT_PRESENT_PACKAGE_NAME = "package_name";

    private final DeviceInfoHelper mDeviceInfoHelper;
    private final AppInfoHelper mAppInfoHelper;
    private final AccessLogsHelper mAccessLogsHelper;
    private final ReadAccessLogsHelper mReadAccessLogsHelper;
    private final InternalHealthConnectMappings mInternalHealthConnectMappings;

    // TODO(b/479508495): Inject transactionManager once this bug is fixed.
    public FitnessRecordReadHelper(
            DeviceInfoHelper deviceInfoHelper,
            AppInfoHelper appInfoHelper,
            AccessLogsHelper accessLogsHelper,
            ReadAccessLogsHelper readAccessLogsHelper,
            InternalHealthConnectMappings internalHealthConnectMappings) {
        mDeviceInfoHelper = deviceInfoHelper;
        mAppInfoHelper = appInfoHelper;
        mAccessLogsHelper = accessLogsHelper;
        mReadAccessLogsHelper = readAccessLogsHelper;
        mInternalHealthConnectMappings = internalHealthConnectMappings;
    }

    /**
     * Reads and returns a list of records for the given request, along with the next page token.
     *
     * @param transactionManager The TransactionManager to be used to perform this request.
     * @param callingPackageName The package name of the app making this request. This can be empty
     *     for internal calls.
     * @param request The read request describing what to read.
     * @param grantedExtraReadPermissions List of permissions granted to this app to read associated
     *     data.
     * @param grantedGranularPermissions A set of granted granular permissions for the read
     *     operation. These will be used to filter data in cases where a record type is associated
     *     with multiple permissions, ensuring only data permitted based on these permissions is
     *     returned.
     * @param startDateAccessMillis The earliest time this app is allowed to read from.
     * @param isInForeground If the calling app is in the foreground.
     * @param shouldRecordAccessLog If access logs should be recorded for this call.
     * @param enforceSelfRead Whether returned data should be filtered for data written by the
     *     calling app.
     * @return A pair containing the list of records for this request, along with the page token.
     */
    public Pair<List<RecordInternal<?>>, PageTokenWrapper> readRecords(
            TransactionManager transactionManager,
            String callingPackageName,
            ReadRecordsRequestParcel request,
            Set<String> grantedExtraReadPermissions,
            Set<String> grantedGranularPermissions,
            long startDateAccessMillis,
            boolean isInForeground,
            boolean shouldRecordAccessLog,
            boolean enforceSelfRead) {
        return readRecords(
                transactionManager,
                callingPackageName,
                request,
                grantedExtraReadPermissions,
                grantedGranularPermissions,
                startDateAccessMillis,
                isInForeground,
                shouldRecordAccessLog,
                enforceSelfRead,
                null,
                null);
    }

    private Pair<List<RecordInternal<?>>, PageTokenWrapper> readRecords(
            TransactionManager transactionManager,
            String callingPackageName,
            ReadRecordsRequestParcel request,
            Set<String> grantedExtraReadPermissions,
            Set<String> grantedGranularPermissions,
            long startDateAccessMillis,
            boolean isInForeground,
            boolean shouldRecordAccessLog,
            boolean enforceSelfRead,
            @Nullable Map<Long, String> appIdToPackageNameMap,
            @Nullable Map<Long, DeviceInfoHelper.DeviceInfo> deviceIdToDeviceInfoMap) {
        int recordTypeId = request.getRecordType();
        RecordHelper<?> recordHelper = mInternalHealthConnectMappings.getRecordHelper(recordTypeId);
        RecordReadTableRequest readTableRequest =
                recordHelper.getReadTableRequest(
                        request,
                        callingPackageName,
                        enforceSelfRead,
                        startDateAccessMillis,
                        grantedExtraReadPermissions,
                        grantedGranularPermissions,
                        isInForeground,
                        mAppInfoHelper);

        if (request.getRecordIdFiltersParcel() != null) {
            List<RecordInternal<?>> recordInternals = new ArrayList<>();
            try (Cursor cursor = transactionManager.read(readTableRequest.getReadTableRequest())) {
                List<RecordInternal<?>> internalRecords =
                        recordHelper.getInternalRecords(cursor, mDeviceInfoHelper, mAppInfoHelper);
                populateInternalRecordsWithChildData(
                        transactionManager,
                        internalRecords,
                        recordHelper,
                        callingPackageName,
                        grantedExtraReadPermissions,
                        isInForeground);
                recordInternals.addAll(internalRecords);
            }

            maybeRecordAccessLogs(
                    transactionManager,
                    callingPackageName,
                    Set.of(recordTypeId),
                    recordInternals,
                    shouldRecordAccessLog);

            return Pair.create(recordInternals, PageTokenWrapper.EMPTY_PAGE_TOKEN);
        }

        PageTokenWrapper pageToken =
                PageTokenWrapper.from(request.getPageToken(), request.isAscending());
        int pageSize = request.getPageSize();

        Pair<List<RecordInternal<?>>, PageTokenWrapper> readResult;
        try (Cursor cursor = transactionManager.read(readTableRequest.getReadTableRequest())) {
            int adjustedPageSize =
                    getAdjustedPageSize(
                            transactionManager, recordHelper, cursor, pageSize, pageToken);

            readResult =
                    recordHelper.getNextInternalRecordsPageAndToken(
                            mDeviceInfoHelper,
                            cursor,
                            adjustedPageSize,
                            pageToken,
                            appIdToPackageNameMap,
                            deviceIdToDeviceInfoMap,
                            mAppInfoHelper);
            populateInternalRecordsWithChildData(
                    transactionManager,
                    readResult.first,
                    recordHelper,
                    callingPackageName,
                    grantedExtraReadPermissions,
                    isInForeground);
        }

        maybeRecordAccessLogs(
                transactionManager,
                callingPackageName,
                Set.of(recordTypeId),
                readResult.first,
                shouldRecordAccessLog);

        return readResult;
    }

    private int getAdjustedPageSize(
            TransactionManager transactionManager,
            RecordHelper<?> recordHelper,
            Cursor cursor,
            int requestSize,
            PageTokenWrapper pageToken) {
        if (!Flags.dynamicReadsV2()) {
            return requestSize;
        }

        // Store cursor position as we want to reset it once we have read the rowIds. We do this
        // before offset as the skipOffsetRecords is called again in
        // getNextInternalRecordsPageAndToken
        int initialPosition = cursor.getPosition();
        recordHelper.skipOffsetRecords(cursor, pageToken);

        // Collect up to requestSize record row IDs from the current position.
        List<Integer> rowIds = new ArrayList<>();
        while (cursor.moveToNext() && rowIds.size() < requestSize) {
            rowIds.add(getCursorInt(cursor, RecordHelper.PRIMARY_COLUMN_NAME));
        }

        // Query sample counts for the collected row IDs.
        Map<Integer, Integer> sampleCounts =
                recordHelper.getSampleCounts(transactionManager, rowIds);

        if (sampleCounts.isEmpty()) {
            cursor.moveToPosition(initialPosition);
            return requestSize;
        }

        int adjustedPageSize = 0;
        int currentTotalSamples = 0;

        // Determine how many records fit within the sample limit.
        for (Integer rowId : rowIds) {
            int samples = sampleCounts.getOrDefault(rowId, 0);
            if (adjustedPageSize > 0
                    && currentTotalSamples + samples > MAX_SERIES_SAMPLES_PER_READ) {
                break;
            }
            currentTotalSamples += samples;
            adjustedPageSize++;
        }

        // Restore cursor position.
        cursor.moveToPosition(initialPosition);
        return adjustedPageSize;
    }

    /**
     * Reads and returns a list of records for the given request, along with the next page token.
     *
     * <p>This method is used for internal use cases, and aims to remove any possible checks to
     * maximise the data read.
     *
     * @param appIdToPackageNameMap Map of app info id to package name. If this is not present,
     *     package name is read using AppInfoHelper.
     * @param deviceIdToDeviceInfoMap Map of device id to device info. If this is not present,
     *     device info is read using DeviceInfoHelper.
     */
    // TODO(b/479508495): the maps are not consistently used and should be removed.
    public Pair<List<RecordInternal<?>>, PageTokenWrapper> readRecordsUnrestricted(
            TransactionManager transactionManager,
            ReadRecordsRequestParcel request,
            @Nullable Map<Long, String> appIdToPackageNameMap,
            @Nullable Map<Long, DeviceInfoHelper.DeviceInfo> deviceIdToDeviceInfoMap) {
        // Passing in empty package name is a hacky solution here.
        // This method uses the package name to read extra data based on
        // grantedExtraReadPermissions. Since the extra read permissions contains all permissions,
        // this package name doesn't get used for this call.
        String callingPackageName = "";
        // Include all permissions so that we read all the data.
        Set<String> grantedExtraReadPermissions =
                new HashSet<>(
                        mInternalHealthConnectMappings
                                .getRecordHelper(request.getRecordType())
                                .getExtraReadPermissions());

        Set<String> grantedGranularReadPermissions =
                new HashSet<>(
                        mInternalHealthConnectMappings
                                .getRecordHelper(request.getRecordType())
                                .getGranularReadPermissions());

        return readRecords(
                transactionManager,
                callingPackageName,
                request,
                grantedExtraReadPermissions,
                grantedGranularReadPermissions,
                /* startDateAccessMillis= */ DEFAULT_LONG,
                // Pass in caller as foreground so that all data is read.
                /* isInForeground= */ true,
                // Don't record access logs for internal reads.
                /* shouldRecordAccessLog= */ false,
                /* enforceSelfRead= */ false,
                appIdToPackageNameMap,
                deviceIdToDeviceInfoMap);
    }

    /**
     * Reads and returns a list of records for the given record ids.
     *
     * @param transactionManager The TransactionManager to be used to perform this request.
     * @param callingPackageName The package name of the app making this request. This can be empty
     *     for internal calls.
     * @param recordTypeToUuids A map from record types to the list of UUIDs of that record type to
     *     be read.
     * @param grantedExtraReadPermissions List of permissions granted to this app to read associated
     *     data.
     * @param grantedGranularPermissions A set of granted granular permissions for the read
     *     operation.
     * @param startDateAccessMillis The earliest time this app is allowed to read from.
     * @param isInForeground If the calling app is in the foreground.
     * @param shouldRecordAccessLog If access logs should be recorded for this call.
     * @return A list of records for this request.
     */
    public List<RecordInternal<?>> readRecords(
            TransactionManager transactionManager,
            String callingPackageName,
            Map<Integer, List<UUID>> recordTypeToUuids,
            Set<String> grantedExtraReadPermissions,
            Set<String> grantedGranularPermissions,
            long startDateAccessMillis,
            boolean isInForeground,
            boolean shouldRecordAccessLog) {
        List<RecordInternal<?>> allRecords = new ArrayList<>();
        recordTypeToUuids.forEach(
                (recordType, uuids) -> {
                    if (!uuids.isEmpty()) {
                        ReadRecordsRequestUsingIds.Builder<?> builder =
                                new ReadRecordsRequestUsingIds.Builder<>(
                                        mInternalHealthConnectMappings
                                                .getExternalMappings()
                                                .getRecordIdToExternalRecordClassMap()
                                                .get(recordType));
                        for (UUID uuid : uuids) {
                            builder.addId(uuid.toString());
                        }
                        ReadRecordsRequestParcel request =
                                builder.build().toReadRecordsRequestParcel();

                        Pair<List<RecordInternal<?>>, PageTokenWrapper> result =
                                readRecords(
                                        transactionManager,
                                        callingPackageName,
                                        request,
                                        grantedExtraReadPermissions,
                                        grantedGranularPermissions,
                                        startDateAccessMillis,
                                        isInForeground,
                                        shouldRecordAccessLog,
                                        /* enforceSelfRead= */ false);
                        // Page Token is always empty for requests with ID Filters.
                        allRecords.addAll(result.first);
                    }
                });

        return allRecords;
    }

    /**
     * Reads and returns a list of records for the given record ids.
     *
     * <p>This method is used for internal use cases, and aims to remove any possible checks to
     * maximise the data read.
     */
    public List<RecordInternal<?>> readRecordsUnrestricted(
            TransactionManager transactionManager, Map<Integer, List<UUID>> recordTypeToUuids) {
        // Passing in empty package name is a hacky solution here.
        // This method uses the package name to read extra data based on
        // grantedExtraReadPermissions. Since the extra read permissions contains all permissions,
        // this package name doesn't get used for this call.
        String callingPackageName = "";
        // Include all permissions so that we read all the data.
        Set<String> grantedExtraReadPermissions =
                recordTypeToUuids.keySet().stream()
                        .map(mInternalHealthConnectMappings::getRecordHelper)
                        .flatMap(recordHelper -> recordHelper.getExtraReadPermissions().stream())
                        .collect(Collectors.toSet());

        Set<String> grantedGranularReadPermissions =
                recordTypeToUuids.keySet().stream()
                        .map(mInternalHealthConnectMappings::getRecordHelper)
                        .flatMap(recordHelper -> recordHelper.getGranularReadPermissions().stream())
                        .collect(Collectors.toSet());

        return readRecords(
                transactionManager,
                callingPackageName,
                recordTypeToUuids,
                grantedExtraReadPermissions,
                grantedGranularReadPermissions,
                /* startDateAccessMillis= */ DEFAULT_LONG,
                // Pass in caller as foreground so that all data is read.
                /* isInForeground= */ true,
                // Don't record access logs for internal reads.
                /* shouldRecordAccessLog= */ false);
    }

    private void maybeRecordAccessLogs(
            TransactionManager transactionManager,
            String callingPackageName,
            Set<Integer> recordTypeIds,
            List<RecordInternal<?>> recordInternals,
            boolean shouldRecordAccessLog) {
        if (!shouldRecordAccessLog) {
            return;
        }
        transactionManager.runWithoutTransaction(
                db -> {
                    mReadAccessLogsHelper.recordAccessLogForNonAggregationReads(
                            db,
                            callingPackageName,
                            /* readTimeStamp= */ Instant.now().toEpochMilli(),
                            recordInternals);
                });
        transactionManager.runWithoutTransaction(
                db -> {
                    mAccessLogsHelper.recordReadAccessLog(db, callingPackageName, recordTypeIds);
                });
    }

    /**
     * Do extra sql requests to populate optional extra data. Used to populate {@link
     * android.health.connect.internal.datatypes.ExerciseRouteInternal}.
     */
    private void populateInternalRecordsWithChildData(
            TransactionManager transactionManager,
            List<RecordInternal<?>> records,
            RecordHelper<?> recordHelper,
            String callingPackageName,
            Set<String> grantedExtraReadPermissions,
            boolean isInForeground) {
        List<ReadTableRequest> childRequests =
                recordHelper.getChildDataReadRequests(
                        records,
                        callingPackageName,
                        grantedExtraReadPermissions,
                        isInForeground,
                        mAppInfoHelper);
        for (ReadTableRequest childRequest : childRequests) {
            try (Cursor childCursor = transactionManager.read(childRequest)) {
                recordHelper.updateInternalRecordsWithExtraFields(records, childCursor);
            }
        }
    }
}
