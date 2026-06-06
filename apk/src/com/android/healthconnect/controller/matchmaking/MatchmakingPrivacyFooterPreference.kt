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

package com.android.healthconnect.controller.matchmaking

import android.content.Context
import android.util.AttributeSet
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.android.healthconnect.controller.R
import com.android.healthconnect.controller.utils.convertTextViewIntoLink

class MatchmakingPrivacyFooterPreference
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    defStyleRes: Int = 0,
) : Preference(context, attrs, defStyleAttr, defStyleRes) {

    private var appName: String? = null
    private var onRationaleLinkClicked: () -> Unit = {}

    init {
        layoutResource = R.layout.matchmaking_privacy_footer
        isSelectable = false
    }

    fun setAppName(appName: String, onRationaleLinkClicked: () -> Unit) {
        this.appName = appName
        this.onRationaleLinkClicked = onRationaleLinkClicked
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val summaryView = holder.findViewById(R.id.summary) as TextView

        appName?.let {
            val policyString = context.getString(R.string.request_permissions_privacy_policy)
            val rationaleText =
                context.resources.getString(R.string.app_privacy_policy_footer, it, policyString)

            var start = rationaleText.indexOf(policyString)
            var end = start + policyString.length

            if (start == -1) {
                // Translated string may have omitted the positional argument used to inject the
                // policy string, which would lead to it being absent here. Given this is a
                // fallback for rare scenarios, we linkify the entire string.
                start = 0
                end = rationaleText.length
            }

            convertTextViewIntoLink(summaryView, rationaleText, start, end) {
                onRationaleLinkClicked()
            }
        }
        summaryView.isClickable = false
        summaryView.isFocusable = false
    }
}
