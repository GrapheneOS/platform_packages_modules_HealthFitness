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

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.core.view.isVisible
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry.SymptomEntry
import com.android.healthconnect.controller.data.entries.OnClickEntryListener
import com.android.healthconnect.controller.data.entries.OnSelectEntryListener
import com.android.healthconnect.controller.shared.recyclerview.DeletionViewBinder
import com.android.healthconnect.controller.utils.getA11ySelectionPrefix
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.logging.HealthConnectLoggerEntryPoint
import com.android.healthconnect.controller.utils.retriggerFocus
import com.android.healthconnect.controller.utils.setupAccessibilityDelegateForCheckbox
import dagger.hilt.android.EntryPointAccessors

// TODO(b/446846882): Refactor view binders so that we have a single view binder for similar entries
//  with notes like symptoms and mindfulness.
// TODO(b/533402841): Refactor view binders to share clickable/selectable logic.
class SymptomItemViewBinder(
    private val onSelectEntryListener: OnSelectEntryListener,
    private val onItemClickedListener: OnClickEntryListener? = null,
) : DeletionViewBinder<SymptomEntry, View> {

    private lateinit var logger: HealthConnectLogger

    override fun newView(parent: ViewGroup): View {
        val context = parent.context.applicationContext
        val hiltEntryPoint =
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                HealthConnectLoggerEntryPoint::class.java,
            )
        logger = hiltEntryPoint.logger()
        val inflater = LayoutInflater.from(parent.context)
        return inflater.inflate(R.layout.item_symptom_entry, parent, false)
    }

    override fun bind(
        view: View,
        data: SymptomEntry,
        index: Int,
        isDeletionState: Boolean,
        isChecked: Boolean,
    ) {
        val header = view.findViewById<TextView>(R.id.item_data_entry_header)
        val title = view.findViewById<TextView>(R.id.item_data_entry_title)
        header.text = data.header
        title.text = data.title

        val notesView = view.findViewById<TextView>(R.id.item_data_entry_notes)
        if (!data.notes.isNullOrBlank()) {
            notesView.text = data.notes
            notesView.visibility = View.VISIBLE
        } else {
            notesView.visibility = View.GONE
        }

        val checkbox = view.findViewById<CheckBox>(R.id.item_checkbox_button)
        checkbox.isVisible = isDeletionState
        checkbox.isChecked = isChecked
        checkbox.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        checkbox.isFocusable = false
        checkbox.isClickable = false
        checkbox.contentDescription = null

        val divider = view.findViewById<View>(R.id.item_data_entry_divider)
        divider.isVisible = false // Always hide for symptom entries

        if (isDeletionState || onItemClickedListener != null) {
            view.isClickable = true
            view.setOnClickListener {
                if (isDeletionState) {
                    logger.logInteraction(logNameWithCheckbox)
                    checkbox.toggle()
                    onSelectEntryListener.onSelectEntry(
                        id = data.uuid,
                        dataType = data.dataType,
                        index = index,
                    )

                    val prefix = getA11ySelectionPrefix(view.context, checkbox.isChecked)
                    view.contentDescription = "$prefix, ${data.headerA11y}, ${data.titleA11y}"
                    retriggerFocus(view)
                } else {
                    logger.logInteraction(logNameWithoutCheckbox)
                    onItemClickedListener?.onItemClicked(data.uuid, index)
                }
            }
        } else {
            view.isClickable = false
            view.setOnClickListener(null)
        }

        if (isDeletionState) {
            val prefix = getA11ySelectionPrefix(view.context, isChecked)
            view.contentDescription = "$prefix, ${data.headerA11y}, ${data.titleA11y}"
        } else {
            view.contentDescription = "${data.headerA11y}, ${data.titleA11y}"
        }
        view.isFocusable = true
        setupAccessibilityDelegateForCheckbox(
            view,
            isDeletionState,
            isChecked,
            view.context.getString(R.string.a11y_action_select),
        )
    }
}
