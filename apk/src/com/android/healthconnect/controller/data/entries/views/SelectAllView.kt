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

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.TextView
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.utils.getA11ySelectionPrefix
import com.android.healthconnect.controller.utils.retriggerFocus
import com.android.healthconnect.controller.utils.setupAccessibilityDelegateForCheckbox
import com.android.healthfitness.flags.AconfigFlagHelper
import com.android.settingslib.widget.SettingsThemeHelper

/**
 * Custom view that displays a "select all" row, styled like a preference.
 *
 * This custom view allows us to render the "Select All" toggle on the entries screen (where the
 * main list uses a paginated RecyclerView instead of a standard PreferenceFragmentCompat). It
 * matches the visual style for padding and background of other preferences.
 */
class SelectAllView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    defStyleRes: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr, defStyleRes) {

    private val selectAllText: TextView
    private val checkBox: CheckBox
    private val preferenceView: View
    private var isChecked = false
    private var listener: ((Boolean) -> Unit)? = null

    init {
        val layout =
            if (SettingsThemeHelper.isExpressiveTheme(context)) {
                R.layout.item_select_all_expressive
            } else {
                R.layout.item_select_all_legacy
            }
        LayoutInflater.from(context).inflate(layout, this, true)

        preferenceView = getChildAt(0)
        selectAllText = findViewById(R.id.select_all_text)
        checkBox = findViewById(R.id.item_checkbox_button)

        checkBox.tag = "checkbox"
        checkBox.contentDescription = null
        checkBox.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        checkBox.isFocusable = false
        checkBox.isClickable = false

        if (
            AconfigFlagHelper.isEntriesPaginationEnabled() &&
                SettingsThemeHelper.isExpressiveTheme(context)
        ) {
            setBackgroundResource(
                com.android.settingslib.widget.theme.R.drawable.settingslib_round_background
            )
        }

        preferenceView.setOnClickListener {
            val nextChecked = !isChecked
            setChecked(nextChecked)
            listener?.invoke(nextChecked)
            retriggerFocus(preferenceView)
        }

        updateAccessibility()
    }

    fun setChecked(checked: Boolean) {
        if (isChecked != checked) {
            isChecked = checked
            checkBox.isChecked = checked
            updateAccessibility()
        }
    }

    fun isChecked(): Boolean = isChecked

    fun setOnCheckedChangeListener(listener: ((Boolean) -> Unit)?) {
        this.listener = listener
    }

    private fun updateAccessibility() {
        val prefix = getA11ySelectionPrefix(context, isChecked)
        preferenceView.contentDescription = "$prefix, ${selectAllText.text}"
        setupAccessibilityDelegateForCheckbox(
            preferenceView,
            isCheckboxState = true,
            isChecked = isChecked,
            actionLabel = context.getString(R.string.a11y_action_select),
        )
    }
}
