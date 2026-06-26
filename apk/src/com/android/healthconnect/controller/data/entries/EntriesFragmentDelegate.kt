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
package com.android.healthconnect.controller.data.entries

import android.health.connect.MedicalResourceId
import android.os.Bundle
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entrydetails.DataEntryDetailsFragment
import com.android.healthconnect.controller.data.fhir.pretty.PrettyFhirFragment
import com.android.healthconnect.controller.data.fhir.raw.RawFhirFragment.Companion.MEDICAL_RESOURCE_ID_KEY
import com.android.healthconnect.controller.permissions.data.FitnessPermissionType
import com.android.healthconnect.controller.permissions.data.HealthPermissionType
import com.android.healthconnect.controller.permissions.data.MedicalPermissionType
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.PageName
import com.android.healthconnect.controller.utils.navigateSafe

/**
 * Helper class to define different behavior for displaying entries exclusively for apps or for all
 * apps.
 */
abstract class EntriesFragmentDelegate(
    private val navSourceId: Int,
    private val actionDetailsId: Int,
    private val actionRawFhirId: Int,
    private val actionPrettyFhirId: Int,
    private val actionUnitsId: Int,
) {
    abstract fun getViewModel(fragment: EntriesFragment): NewEntriesViewModel

    abstract fun setLoggerPageId(logger: HealthConnectLogger, permissionType: HealthPermissionType)

    fun navigateToDetails(
        fragment: EntriesFragment,
        permissionType: FitnessPermissionType,
        id: String,
        showDataOrigin: Boolean,
    ) {
        fragment
            .findNavController()
            .navigateSafe(
                navSourceId,
                actionDetailsId,
                DataEntryDetailsFragment.createBundle(
                    permissionType,
                    id,
                    showDataOrigin = showDataOrigin,
                ),
            )
    }

    fun navigateToRawFhir(fragment: EntriesFragment, id: MedicalResourceId) {
        fragment
            .findNavController()
            .navigateSafe(
                navSourceId,
                actionRawFhirId,
                Bundle().apply { putParcelable(MEDICAL_RESOURCE_ID_KEY, id) },
            )
    }

    fun navigateToPrettyFhir(
        fragment: EntriesFragment,
        dataEntry: FormattedEntry.FormattedMedicalDataEntry,
    ) {
        fragment
            .findNavController()
            .navigateSafe(
                navSourceId,
                actionPrettyFhirId,
                PrettyFhirFragment.createBundle(
                    header = dataEntry.header,
                    headerA11y = dataEntry.headerA11y,
                    title = dataEntry.title,
                    titleA11y = dataEntry.titleA11y,
                    medicalResourceId = dataEntry.medicalResourceId,
                ),
            )
    }

    fun navigateToUnits(fragment: EntriesFragment) {
        fragment.findNavController().navigateSafe(navSourceId, actionUnitsId)
    }
}

class AllEntriesDelegate :
    EntriesFragmentDelegate(
        navSourceId = R.id.entriesAndAccessFragment,
        actionDetailsId = R.id.action_entriesAndAccessFragment_to_dataEntryDetailsFragment,
        actionRawFhirId = R.id.action_entriesAndAccessFragment_to_rawFhirFragment,
        actionPrettyFhirId = R.id.action_entriesAndAccessFragment_to_prettyFhirFragment,
        actionUnitsId = R.id.action_entriesAndAccess_to_setUnitsFragment,
    ) {

    override fun getViewModel(fragment: EntriesFragment): NewEntriesViewModel {
        return ViewModelProvider(fragment.requireParentFragment())[NewEntriesViewModel::class.java]
    }

    override fun setLoggerPageId(
        logger: HealthConnectLogger,
        permissionType: HealthPermissionType,
    ) {
        when (permissionType) {
            is FitnessPermissionType -> {
                logger.setPageId(PageName.TAB_ENTRIES_PAGE)
            }

            is MedicalPermissionType -> {
                logger.setPageId(PageName.TAB_MEDICAL_ENTRIES_PAGE)
            }

            else -> {
                logger.setPageId(PageName.UNKNOWN_PAGE)
            }
        }
    }
}

class AppEntriesDelegate :
    EntriesFragmentDelegate(
        navSourceId = R.id.entriesFragment,
        actionDetailsId = R.id.action_entriesFragment_to_dataEntryDetailsFragment,
        actionRawFhirId = R.id.action_entriesFragment_to_rawFhirFragment,
        actionPrettyFhirId = R.id.action_entriesFragment_to_prettyFhirFragment,
        actionUnitsId = R.id.action_entriesFragment_to_setUnitsFragment,
    ) {

    override fun getViewModel(fragment: EntriesFragment): NewEntriesViewModel {
        return ViewModelProvider(fragment)[NewEntriesViewModel::class.java]
    }

    override fun setLoggerPageId(
        logger: HealthConnectLogger,
        permissionType: HealthPermissionType,
    ) {
        logger.setPageId(PageName.APP_ENTRIES_PAGE)
    }
}
