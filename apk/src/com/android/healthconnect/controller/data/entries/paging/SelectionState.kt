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

/**
 * State representing selected health entries, referenced by their UUID.
 *
 * It supports two modes:
 * - [PartialSelection]: Tracks explicitly selected items.
 * - [AllSelected]: Tracks explicitly deselected items, assuming everything else is selected.
 */
sealed interface SelectionState {
    /** Returns whether the item with the given [id] is currently selected. */
    fun isSelected(id: String): Boolean

    /**
     * Toggles the selection status of [selectedItem].
     *
     * Transitions:
     * - From [PartialSelection] to [AllSelected] if all available items are selected (i.e. selected
     *   items count matches or exceeds [totalItemsCount], which represents the total number of
     *   items in the entire dataset).
     * - From [AllSelected] to [PartialSelection] if all available items are deselected (i.e.
     *   deselected items count matches or exceeds [totalItemsCount]).
     */
    fun toggle(selectedItem: String, totalItemsCount: Int): SelectionState

    /**
     * Selects all items (if [isChecked] is true) or clears the selection (if [isChecked] is false).
     */
    fun selectAll(isChecked: Boolean): SelectionState

    /** Clears all selected items, returning an empty [PartialSelection]. */
    fun clear(): SelectionState

    /** Returns true if all items in the list are currently selected. */
    fun areAllSelected(): Boolean

    /** Returns true if at least one item is currently selected. */
    fun hasSelectedItems(): Boolean

    /**
     * State representing that all items are selected, except for those explicitly stored in
     * [deselectedItems].
     */
    data class AllSelected(val deselectedItems: Set<String> = emptySet()) : SelectionState {
        override fun isSelected(id: String): Boolean = id !in deselectedItems

        override fun toggle(selectedItem: String, totalItemsCount: Int): SelectionState {
            val deselected = deselectedItems.toMutableSet()
            val removed = deselected.remove(selectedItem)
            if (!removed) {
                deselected.add(selectedItem)
            }
            val allDeselected =
                !removed && deselected.size >= totalItemsCount && totalItemsCount > 0
            return if (allDeselected) {
                PartialSelection(emptySet())
            } else {
                AllSelected(deselected)
            }
        }

        override fun selectAll(isChecked: Boolean): SelectionState {
            return if (isChecked) {
                AllSelected(emptySet())
            } else {
                PartialSelection(emptySet())
            }
        }

        override fun clear(): SelectionState = PartialSelection(emptySet())

        override fun areAllSelected(): Boolean = deselectedItems.isEmpty()

        override fun hasSelectedItems(): Boolean = true
    }

    /** State representing that only the items explicitly stored in [selectedItems] are selected. */
    data class PartialSelection(val selectedItems: Set<String> = emptySet()) : SelectionState {
        override fun isSelected(id: String): Boolean = id in selectedItems

        override fun toggle(selectedItem: String, totalItemsCount: Int): SelectionState {
            val selected = selectedItems.toMutableSet()
            val added = selected.add(selectedItem)
            if (!added) {
                selected.remove(selectedItem)
            }
            val allSelected = added && selected.size >= totalItemsCount && totalItemsCount > 0
            return if (allSelected) {
                AllSelected(emptySet())
            } else {
                PartialSelection(selected)
            }
        }

        override fun selectAll(isChecked: Boolean): SelectionState {
            return if (isChecked) {
                AllSelected(emptySet())
            } else {
                PartialSelection(emptySet())
            }
        }

        override fun clear(): SelectionState = PartialSelection(emptySet())

        override fun areAllSelected(): Boolean = false

        override fun hasSelectedItems(): Boolean = selectedItems.isNotEmpty()
    }
}
