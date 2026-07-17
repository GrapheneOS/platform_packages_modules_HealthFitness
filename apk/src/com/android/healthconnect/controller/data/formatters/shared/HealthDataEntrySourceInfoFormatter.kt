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

package com.android.healthconnect.controller.data.formatters.shared

import android.content.Context
import android.health.connect.datatypes.Device
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.Record
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.shared.app.AppInfoReader
import com.android.healthconnect.controller.utils.toDeviceTypeString
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Formatter for building Source Info formatted entries for any Health Connect record. */
@Singleton
class HealthDataEntrySourceInfoFormatter
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val appInfoReader: AppInfoReader,
) {

    suspend fun formatSourceInfo(record: Record): List<FormattedEntry> {
        val metadata = record.metadata
        return buildList {
            add(
                FormattedEntry.FormattedSectionTitle(
                    context.getString(R.string.source_info_section_title)
                )
            )

            formatRecordingMethod(metadata.recordingMethod)?.let { method ->
                add(
                    FormattedEntry.FormattedSessionDetail(
                        uuid = metadata.id,
                        header = context.getString(R.string.recording_method_label),
                        headerA11y = context.getString(R.string.recording_method_label),
                        title = method,
                        titleA11y = method,
                    )
                )
            }

            formatDeviceType(metadata.device?.type ?: Device.DEVICE_TYPE_UNKNOWN)?.let { type ->
                add(
                    FormattedEntry.FormattedSessionDetail(
                        uuid = metadata.id,
                        header = context.getString(R.string.device_type_label),
                        headerA11y = context.getString(R.string.device_type_label),
                        title = type,
                        titleA11y = type,
                    )
                )
            }

            formatDeviceModel(metadata.device)?.let { model ->
                add(
                    FormattedEntry.FormattedSessionDetail(
                        uuid = metadata.id,
                        header = context.getString(R.string.device_model_label),
                        headerA11y = context.getString(R.string.device_model_label),
                        title = model,
                        titleA11y = model,
                    )
                )
            }

            metadata.device
                ?.displayName
                ?.takeIf { it.isNotBlank() }
                ?.let { displayName ->
                    add(
                        FormattedEntry.FormattedSessionDetail(
                            uuid = metadata.id,
                            header = context.getString(R.string.device_name_label),
                            headerA11y = context.getString(R.string.device_name_label),
                            title = displayName,
                            titleA11y = displayName,
                        )
                    )
                }

            metadata.device
                ?.udi
                ?.takeIf { it.isNotBlank() }
                ?.let { udi ->
                    add(
                        FormattedEntry.FormattedSessionDetail(
                            uuid = metadata.id,
                            header = context.getString(R.string.device_udi_label),
                            headerA11y = context.getString(R.string.device_udi_label),
                            title = udi,
                            titleA11y = udi,
                        )
                    )
                }
        }
    }

    fun formatDeviceModel(device: Device?): String? {
        val manufacturer = device?.manufacturer?.trim()?.takeIf { it.isNotEmpty() }
        val model = device?.model?.trim()?.takeIf { it.isNotEmpty() }

        return when {
            manufacturer != null && model != null -> {
                if (model.startsWith(manufacturer, ignoreCase = true)) model
                else "$manufacturer $model"
            }
            else -> model ?: manufacturer
        }
    }

    fun formatDeviceType(type: Int): String? =
        if (type == Device.DEVICE_TYPE_UNKNOWN) null else type.toDeviceTypeString(context)

    fun formatRecordingMethod(recordingMethod: Int): String? {
        val resId =
            when (recordingMethod) {
                Metadata.RECORDING_METHOD_ACTIVELY_RECORDED -> R.string.recording_method_active
                Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED ->
                    R.string.recording_method_automatic
                Metadata.RECORDING_METHOD_MANUAL_ENTRY -> R.string.recording_method_manual
                else -> return null
            }
        return context.getString(resId)
    }
}
