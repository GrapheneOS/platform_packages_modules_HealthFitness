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

import android.view.View
import android.widget.CheckBox
import androidx.core.view.isVisible
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.data.entries.FormattedEntry.FormattedDataTypeEntry
import com.android.healthconnect.controller.data.entries.OnClickEntryListener
import com.android.healthconnect.controller.data.entries.OnSelectEntryListener
import com.android.healthconnect.controller.shared.recyclerview.DeletionViewBinder
import com.android.healthconnect.controller.utils.getA11ySelectionPrefix
import com.android.healthconnect.controller.utils.logging.HealthConnectLogger
import com.android.healthconnect.controller.utils.retriggerFocus
import com.android.healthconnect.controller.utils.setupAccessibilityDelegateForCheckbox

/** Binds clickable and selectable logic for data entries in [DeletionViewBinder]. */
fun <T : FormattedDataTypeEntry> DeletionViewBinder<T, *>.bindClickableAndSelectable(
    clickableContainer: View,
    checkBox: CheckBox,
    data: T,
    index: Int,
    isDeletionState: Boolean,
    isChecked: Boolean,
    onItemClickedListener: OnClickEntryListener?,
    onSelectEntryListener: OnSelectEntryListener?,
    logger: HealthConnectLogger,
) {
    if (isDeletionState || (data.isClickable && onItemClickedListener != null)) {
        clickableContainer.isClickable = true
        clickableContainer.setOnClickListener {
            if (isDeletionState) {
                onSelectEntryListener?.onSelectEntry(data.uuid, data.dataType, index)
                checkBox.toggle()
                logger.logInteraction(logNameWithCheckbox)

                val prefix = getA11ySelectionPrefix(clickableContainer.context, checkBox.isChecked)
                clickableContainer.contentDescription =
                    "$prefix, ${data.headerA11y}, ${data.titleA11y}"
                retriggerFocus(clickableContainer)
            } else {
                logger.logInteraction(logNameWithoutCheckbox)
                onItemClickedListener?.onItemClicked(data.uuid, index)
            }
        }
    } else {
        clickableContainer.isClickable = false
        clickableContainer.setOnClickListener(null)
    }

    checkBox.isVisible = isDeletionState
    if (isDeletionState) {
        logger.logImpression(logNameWithCheckbox)
    } else {
        logger.logImpression(logNameWithoutCheckbox)
    }
    checkBox.isChecked = isChecked
    checkBox.tag = if (isDeletionState) "checkbox" else ""
    checkBox.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    checkBox.isFocusable = false
    checkBox.isClickable = false
    checkBox.contentDescription = null

    if (isDeletionState) {
        val prefix = getA11ySelectionPrefix(clickableContainer.context, isChecked)
        clickableContainer.contentDescription = "$prefix, ${data.headerA11y}, ${data.titleA11y}"
    } else {
        clickableContainer.contentDescription = "${data.headerA11y}, ${data.titleA11y}"
    }
    clickableContainer.isFocusable = true
    setupAccessibilityDelegateForCheckbox(
        clickableContainer,
        isDeletionState,
        isChecked,
        clickableContainer.context.getString(R.string.a11y_action_select),
    )
}
