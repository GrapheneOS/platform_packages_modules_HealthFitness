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
import androidx.paging.CombinedLoadStates
import androidx.paging.PagingData
import androidx.recyclerview.widget.ConcatAdapter
import com.android.healthconnect.controller.data.entries.FormattedEntry
import com.android.healthconnect.controller.data.entries.FormattedEntry.FormattedDataTypeEntry
import com.android.healthconnect.controller.data.entries.OnClickEntryListener
import com.android.healthconnect.controller.data.entries.OnClickMedicalEntryListener
import com.android.healthconnect.controller.data.entries.OnSelectEntryListener
import com.android.healthconnect.controller.data.entries.views.AggregationViewBinder
import com.android.healthconnect.controller.shared.DataType
import java.time.Instant

/**
 * A composite adapter managing aggregation, paged entries, and loading states. It serves as the
 * single point of contact for
 * 1. showing/hiding aggregation information at the top of the list
 * 2. showing/hiding checkboxes used for deletion
 * 3. showing/hiding loading at the end of the list.
 */
class NewEntriesAdapter(
    context: Context,
    clickEntryListener: OnClickEntryListener,
    selectEntryListener: OnSelectEntryListener,
    clickMedicalEntryListener: OnClickMedicalEntryListener,
    useExpressiveStyle: Boolean,
) {

    private var lastToggledIndex: Int? = null

    private val selectEntryListenerWrapper =
        object : OnSelectEntryListener {
            override fun onSelectEntry(
                id: String,
                dataType: DataType,
                index: Int,
                startTime: Instant?,
                endTime: Instant?,
            ) {
                lastToggledIndex = index
                selectEntryListener.onSelectEntry(id, dataType, index, startTime, endTime)
            }
        }

    private val aggregationCardAdapter =
        AggregationCardAdapter(AggregationViewBinder(), useExpressiveStyle)
    private val pagedEntriesAdapter =
        PagedEntriesAdapter.Builder()
            .registerHealthBinders(
                clickEntryListener = clickEntryListener,
                selectEntryListener = selectEntryListenerWrapper,
                clickMedicalEntryListener = clickMedicalEntryListener,
            )
            .setUseExpressiveStyle(useExpressiveStyle)
            .build(context)
    private val loadingIconAdapter = LoadingIconAdapter()

    val adapter = ConcatAdapter(aggregationCardAdapter, pagedEntriesAdapter, loadingIconAdapter)

    init {
        pagedEntriesAdapter.addLoadStateListener { loadStates ->
            loadingIconAdapter.loadState = loadStates.append
        }
    }

    val pagedHealthEntries: List<FormattedDataTypeEntry>
        get() = pagedEntriesAdapter.snapshot().items.filterIsInstance<FormattedDataTypeEntry>()

    val pagedItemCount: Int
        get() = pagedEntriesAdapter.itemCount

    suspend fun submitData(pagingData: PagingData<FormattedEntry>) {
        pagedEntriesAdapter.submitData(pagingData)
    }

    fun setSelectionState(selectionState: SelectionState?) {
        pagedEntriesAdapter.setSelectionState(selectionState, lastToggledIndex)
        lastToggledIndex = null
    }


    fun setAggregationCard(item: FormattedEntry.FormattedAggregation?) {
        aggregationCardAdapter.setCard(item)
    }

    fun refresh() {
        pagedEntriesAdapter.refresh()
    }

    fun addLoadStateListener(listener: (CombinedLoadStates) -> Unit) {
        pagedEntriesAdapter.addLoadStateListener(listener)
    }

    fun removeLoadStateListener(listener: (CombinedLoadStates) -> Unit) {
        pagedEntriesAdapter.removeLoadStateListener(listener)
    }
}
