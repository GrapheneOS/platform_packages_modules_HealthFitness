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
package com.android.healthconnect.controller.data.entries.views

import android.view.ViewGroup
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.OnClickSelectAllListener
import com.android.healthconnect.controller.shared.recyclerview.DeletionViewBinder
import com.android.healthconnect.controller.utils.logging.EntriesElement
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.HealthConnectLoggerEntryPoint
import com.android.healthfitness.flags.AconfigFlagHelper
import dagger.hilt.android.EntryPointAccessors

class SelectAllViewBinder(private val onClickSelectAllListener: OnClickSelectAllListener) :
    DeletionViewBinder<FormattedEntry.SelectAllHeader, SelectAllView> {
    private lateinit var logger: HealthConnectLogger
    private val logName = EntriesElement.SELECT_ALL_BUTTON

    override fun newView(parent: ViewGroup): SelectAllView {
        val context = parent.context.applicationContext
        val hiltEntryPoint =
            EntryPointAccessors.fromApplication(context, HealthConnectLoggerEntryPoint::class.java)
        logger = hiltEntryPoint.logger()
        val view = SelectAllView(parent.context)
        view.layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )

        return view
    }

    override fun bind(
        view: SelectAllView,
        data: FormattedEntry.SelectAllHeader,
        index: Int,
        isDeletionState: Boolean,
        isChecked: Boolean,
    ) {
        if (!AconfigFlagHelper.isEntriesPaginationEnabled()) {
            logger.logImpression(logName)
        }

        view.setChecked(isChecked)
        view.setOnCheckedChangeListener { checked ->
            logger.logInteraction(logName)
            onClickSelectAllListener.onClicked(checked)
        }
    }
}
