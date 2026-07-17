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

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.paging.PagingDataAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.OnClickEntryListener
import com.android.healthconnect.controller.data.entries.OnClickMedicalEntryListener
import com.android.healthconnect.controller.data.entries.OnSelectEntryListener
import com.android.healthconnect.controller.data.entries.views.EntryItemViewBinder
import com.android.healthconnect.controller.data.entries.views.ExerciseSessionItemViewBinder
import com.android.healthconnect.controller.data.entries.views.MedicalEntryItemViewBinder
import com.android.healthconnect.controller.data.entries.views.PlannedExerciseSessionItemViewBinder
import com.android.healthconnect.controller.data.entries.views.SectionTitleViewBinder
import com.android.healthconnect.controller.data.entries.views.SeriesDataItemViewBinder
import com.android.healthconnect.controller.data.entries.views.SleepSessionItemViewBinder
import com.android.healthconnect.controller.data.entries.views.SymptomItemViewBinder
import com.android.healthconnect.controller.shared.recyclerview.DeletionViewBinder
import com.android.healthconnect.controller.shared.recyclerview.RecyclerViewAdapter.ViewHolder
import com.android.healthconnect.controller.shared.recyclerview.RecyclerViewItemDisplayType.GROUP_ITEM
import com.android.healthconnect.controller.shared.recyclerview.RecyclerViewItemDisplayType.HEADER_ITEM
import com.android.healthconnect.controller.shared.recyclerview.RecyclerViewItemDisplayType.STANDALONE_ITEM
import com.android.healthconnect.controller.shared.recyclerview.SimpleViewBinder
import com.android.healthconnect.controller.shared.recyclerview.ViewBinder
import com.android.settingslib.widget.theme.R

/**
 * A [PagingDataAdapter] for rendering health entries with support for deletion state and optional
 * expressive theme round-corner styling. Use in combination with [ConcatAdapter] for appending or
 * prepending elements to it.
 */
class PagedEntriesAdapter(
    context: Context,
    private val itemClassToItemViewTypeMap: Map<Class<*>, Int>,
    private val itemViewTypeToViewBinderMap: Map<Int, ViewBinder<*, out View>>,
    private val useExpressiveStyle: Boolean = false,
    diffCallback: DiffUtil.ItemCallback<FormattedEntry> = FormattedEntryDiff,
) : PagingDataAdapter<FormattedEntry, ViewHolder>(diffCallback) {

    private var selectionState: SelectionState? = null
    private var normalPaddingStart = 0
    private var groupPaddingStart = 0
    private var normalPaddingEnd = 0
    private var groupPaddingEnd = 0

    init {
        if (useExpressiveStyle) {
            normalPaddingStart =
                context.resources.getDimensionPixelSize(R.dimen.settingslib_expressive_space_small1)
            groupPaddingStart = normalPaddingStart * 2
            normalPaddingEnd =
                context.resources.getDimensionPixelSize(R.dimen.settingslib_expressive_space_small1)
            groupPaddingEnd = normalPaddingEnd * 2

            // When new items are inserted/removed we might need to update the rounded corners
            // at the inserted/removed positions' borders
            registerAdapterDataObserver(
                object : RecyclerView.AdapterDataObserver() {
                    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                        if (positionStart > 0) {
                            notifyItemChanged(positionStart - 1)
                        }
                        if (positionStart + itemCount < this@PagedEntriesAdapter.itemCount) {
                            notifyItemChanged(positionStart + itemCount)
                        }
                    }

                    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
                        if (positionStart > 0) {
                            notifyItemChanged(positionStart - 1)
                        }
                        if (positionStart < this@PagedEntriesAdapter.itemCount) {
                            notifyItemChanged(positionStart)
                        }
                    }
                }
            )
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val viewBinder: ViewBinder<Any, View> =
            checkNotNull(itemViewTypeToViewBinderMap[getItemViewType(position)])
                as ViewBinder<Any, View>
        val item = getItem(position) ?: return

        if (viewBinder is SimpleViewBinder) {
            viewBinder.bind(holder.itemView, item, position)
        } else if (viewBinder is DeletionViewBinder) {
            val selection = selectionState
            val isDeletionMode = selection != null
            val isChecked = selection?.isSelected(item.uuid) == true
            viewBinder.bind(holder.itemView, item, position, isDeletionMode, isChecked)
        }

        if (useExpressiveStyle) {
            updateBackground(holder, position)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val viewBinder = checkNotNull(itemViewTypeToViewBinderMap[viewType])
        return ViewHolder(viewBinder.newView(parent))
    }

    override fun getItemViewType(position: Int): Int {
        val item = getItem(position) ?: throw IllegalStateException("Item at $position is null")
        return checkNotNull(itemClassToItemViewTypeMap[item.javaClass]) {
            "No view type mapped for class ${item.javaClass}"
        }
    }

    private fun getStartEndPadding(backgroundRes: Int): Pair<Int, Int> {
        return when {
            backgroundRes == 0 -> normalPaddingStart to normalPaddingEnd

            // Other items are supposed to have group padding.
            else -> groupPaddingStart to groupPaddingEnd
        }
    }

    fun setSelectionState(selectionState: SelectionState?, lastToggledIndex: Int?) {
        if (this.selectionState == selectionState) {
            return
        }

        if (selectionState == null) {
            updateSelectionState(null)
            return
        }
        val prevAllSelected = this.selectionState?.areAllSelected() == true
        val currAllSelected = selectionState.areAllSelected()

        if (prevAllSelected != currAllSelected) {
            updateSelectionState(selectionState)
        } else {
            val index = lastToggledIndex
            if (index != null) {
                toggleSelection(selectionState, index)
            } else {
                updateSelectionState(selectionState)
            }
        }
    }

    private fun updateSelectionState(selectionState: SelectionState?) {
        this.selectionState = selectionState
        notifyDataSetChanged()
    }

    private fun toggleSelection(selectionState: SelectionState?, index: Int) {
        this.selectionState = selectionState
        notifyItemChanged(index)
    }

    private fun updateBackground(holder: ViewHolder, position: Int) {
        val backgroundRes = getRoundCornerDrawableRes(position)
        val v = holder.itemView
        val paddingTop = v.paddingTop
        val paddingBottom = v.paddingBottom
        v.setBackgroundResource(backgroundRes)
        val (paddingStart, paddingEnd) = getStartEndPadding(backgroundRes)
        v.setPaddingRelative(paddingStart, paddingTop, paddingEnd, paddingBottom)
        v.clipToOutline = backgroundRes != 0
    }

    @DrawableRes
    private fun getRoundCornerDrawableRes(position: Int): Int {
        val item = getItem(position) ?: return 0
        val displayType = item.displayType

        if (displayType == HEADER_ITEM) return 0
        if (displayType == STANDALONE_ITEM) {
            return R.drawable.settingslib_round_background
        }

        if (displayType == GROUP_ITEM) {
            val prevItem = if (position > 0) peek(position - 1) else null
            val nextItem = if (position < itemCount - 1) peek(position + 1) else null

            val isPrevGroup = prevItem?.displayType == GROUP_ITEM
            val isNextGroup = nextItem?.displayType == GROUP_ITEM

            return when {
                !isPrevGroup && isNextGroup -> R.drawable.settingslib_round_background_top
                isPrevGroup && !isNextGroup -> R.drawable.settingslib_round_background_bottom
                !isPrevGroup && !isNextGroup -> R.drawable.settingslib_round_background
                else -> R.drawable.settingslib_round_background_center
            }
        }
        return 0
    }

    class Builder {
        companion object {
            // Base item view type to use when setting a view binder for objects of a specific class
            private const val BASE_ITEM_VIEW_TYPE = 100
        }

        private var nextItemType = BASE_ITEM_VIEW_TYPE
        private val itemClassToItemViewTypeMap: MutableMap<Class<*>, Int> = mutableMapOf()
        private val itemViewTypeToViewBinderMap: MutableMap<Int, ViewBinder<*, out View>> =
            mutableMapOf()
        private var useExpressiveStyle: Boolean = false

        fun <T> setViewBinder(clazz: Class<T>, viewBinder: ViewBinder<T, out View>): Builder {
            itemClassToItemViewTypeMap[clazz] = nextItemType
            itemViewTypeToViewBinderMap[nextItemType] = viewBinder
            nextItemType++
            return this
        }

        fun setUseExpressiveStyle(useExpressiveStyle: Boolean): Builder {
            this.useExpressiveStyle = useExpressiveStyle
            return this
        }

        fun build(context: Context) =
            PagedEntriesAdapter(
                context,
                itemClassToItemViewTypeMap,
                itemViewTypeToViewBinderMap,
                useExpressiveStyle,
            )
    }
}

/**
 * When paging data changes (e.g., loading new pages, item insertion, or item deletion), Paging
 * calculates the list difference based on a FormattedEntryDiff. For health entries, we compare by
 * UUIDs.
 */
object FormattedEntryDiff : DiffUtil.ItemCallback<FormattedEntry>() {
    override fun areItemsTheSame(oldItem: FormattedEntry, newItem: FormattedEntry): Boolean {
        if (oldItem.javaClass != newItem.javaClass) {
            return false
        }
        return if (oldItem.uuid.isNotEmpty()) {
            oldItem.uuid == newItem.uuid
        } else {
            oldItem == newItem
        }
    }

    override fun areContentsTheSame(oldItem: FormattedEntry, newItem: FormattedEntry): Boolean {
        return oldItem == newItem
    }
}

fun PagedEntriesAdapter.Builder.registerHealthBinders(
    clickEntryListener: OnClickEntryListener,
    selectEntryListener: OnSelectEntryListener,
    clickMedicalEntryListener: OnClickMedicalEntryListener,
): PagedEntriesAdapter.Builder {
    return this.setViewBinder(
            FormattedEntry.FormattedDataEntry::class.java,
            EntryItemViewBinder(
                onItemClickedListener = clickEntryListener,
                onSelectEntryListener = selectEntryListener,
            ),
        )
        .setViewBinder(
            FormattedEntry.FormattedMedicalDataEntry::class.java,
            MedicalEntryItemViewBinder(clickMedicalEntryListener),
        )
        .setViewBinder(
            FormattedEntry.SleepSessionEntry::class.java,
            SleepSessionItemViewBinder(clickEntryListener, selectEntryListener),
        )
        .setViewBinder(
            FormattedEntry.ExerciseSessionEntry::class.java,
            ExerciseSessionItemViewBinder(clickEntryListener, selectEntryListener),
        )
        .setViewBinder(
            FormattedEntry.SymptomEntry::class.java,
            SymptomItemViewBinder(
                onSelectEntryListener = selectEntryListener,
                onItemClickedListener = clickEntryListener,
            ),
        )
        .setViewBinder(
            FormattedEntry.SeriesDataEntry::class.java,
            SeriesDataItemViewBinder(clickEntryListener, selectEntryListener),
        )
        .setViewBinder(FormattedEntry.EntryDateSectionHeader::class.java, SectionTitleViewBinder())
        .setViewBinder(
            FormattedEntry.PlannedExerciseSessionEntry::class.java,
            PlannedExerciseSessionItemViewBinder(clickEntryListener, selectEntryListener),
        )
}
