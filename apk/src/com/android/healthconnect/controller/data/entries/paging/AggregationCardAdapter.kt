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

package com.android.healthconnect.controller.data.entries.paging

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.views.AggregationViewBinder
import com.android.healthconnect.controller.shared.recyclerview.RecyclerViewAdapter.ViewHolder
import com.android.settingslib.widget.theme.R

/**
 * An [RecyclerView.Adapter] that appends an aggregation view in a paged list of entries. Use in
 * combination with [ConcatAdapter].
 */
class AggregationCardAdapter(
    private val aggregationViewBinder: AggregationViewBinder,
    private val useExpressiveStyle: Boolean = false,
) : RecyclerView.Adapter<ViewHolder>() {

    private var aggregationEntry: FormattedEntry.FormattedAggregation? = null

    fun setCard(item: FormattedEntry.FormattedAggregation?) {
        val previousItem = aggregationEntry
        aggregationEntry = item

        if (previousItem == item) return

        if (previousItem == null && item != null) {
            notifyItemInserted(0)
        } else if (previousItem != null && item == null) {
            notifyItemRemoved(0)
        } else if (item != null) {
            notifyItemChanged(0)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view =
            when (viewType) {
                TYPE_AGGREGATION -> aggregationViewBinder.newView(parent)
                else -> throw IllegalArgumentException("Unknown view type $viewType")
            }
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = aggregationEntry ?: return
        when (getItemViewType(position)) {
            TYPE_AGGREGATION -> {
                aggregationViewBinder.bind(holder.itemView, item, position)
                if (useExpressiveStyle) {
                    updateBackground(holder.itemView)
                }
            }
        }
    }

    private fun updateBackground(view: View) {
        val context = view.context
        val backgroundRes = R.drawable.settingslib_round_background
        view.setBackgroundResource(backgroundRes)
        val normalPaddingStart =
            context.resources.getDimensionPixelSize(R.dimen.settingslib_expressive_space_small1)
        val groupPaddingStart = normalPaddingStart * 2
        val normalPaddingEnd =
            context.resources.getDimensionPixelSize(R.dimen.settingslib_expressive_space_small1)
        val groupPaddingEnd = normalPaddingEnd * 2

        view.setPaddingRelative(
            groupPaddingStart,
            view.paddingTop,
            groupPaddingEnd,
            view.paddingBottom,
        )
        view.clipToOutline = true
    }

    override fun getItemCount(): Int = if (aggregationEntry != null) 1 else 0

    override fun getItemViewType(position: Int): Int {
        if (position == 0 && aggregationEntry != null) {
            return TYPE_AGGREGATION
        }
        throw IllegalStateException("Invalid position $position")
    }

    companion object {
        private const val TYPE_AGGREGATION = 1
    }
}
