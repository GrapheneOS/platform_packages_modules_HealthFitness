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

package com.android.healthconnect.controller.tests.data.entries.paging

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.healthconnect.controller.data.entries.paging.SelectionState.AllSelected
import com.android.healthconnect.controller.data.entries.paging.SelectionState.PartialSelection
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelectionStateTest {

    @Test
    fun partialSelection_initialState() {
        val state = PartialSelection()

        assertThat(state.selectedItems).isEmpty()
        assertThat(state.isSelected("id1")).isFalse()
        assertThat(state.areAllSelected()).isFalse()
        assertThat(state.hasSelectedItems()).isFalse()
    }

    @Test
    fun partialSelection_toggleNewItem_addsToSelection() {
        val state = PartialSelection()

        val newState = state.toggle("id1", totalItemsCount = 5) as PartialSelection

        assertThat(newState.selectedItems).containsExactly("id1")
        assertThat(newState.isSelected("id1")).isTrue()
        assertThat(newState.isSelected("id2")).isFalse()
        assertThat(newState.areAllSelected()).isFalse()
        assertThat(newState.hasSelectedItems()).isTrue()
    }

    @Test
    fun partialSelection_deselectItem_removesFromSelection() {
        val state = PartialSelection(setOf("id1", "id2"))

        val stateAfterDeselect = state.toggle("id1", totalItemsCount = 5) as PartialSelection

        assertThat(stateAfterDeselect.selectedItems).containsExactly("id2")
        assertThat(stateAfterDeselect.isSelected("id1")).isFalse()
        assertThat(stateAfterDeselect.isSelected("id2")).isTrue()
        assertThat(stateAfterDeselect.areAllSelected()).isFalse()
        assertThat(stateAfterDeselect.hasSelectedItems()).isTrue()
    }

    @Test
    fun partialSelection_toggleAllItems_transitionsToAllSelected() {
        val state = PartialSelection(setOf("id1"))

        val newState = state.toggle("id2", totalItemsCount = 2)

        assertThat(newState).isInstanceOf(AllSelected::class.java)
        val allSelectedState = newState as AllSelected
        assertThat(allSelectedState.deselectedItems).isEmpty()
        assertThat(allSelectedState.areAllSelected()).isTrue()
        assertThat(allSelectedState.hasSelectedItems()).isTrue()
    }

    @Test
    fun partialSelection_toggleAllItems_withZeroLoadedItems_doesNotTransition() {
        val state = PartialSelection(setOf("id1"))

        val newState = state.toggle("id2", totalItemsCount = 0) as PartialSelection

        assertThat(newState.selectedItems).containsExactly("id1", "id2")
    }

    @Test
    fun partialSelection_selectAllTrue_transitionsToAllSelected() {
        val state = PartialSelection(setOf("id1"))

        val newState = state.selectAll(isChecked = true) as AllSelected

        assertThat(newState.deselectedItems).isEmpty()
        assertThat(newState.areAllSelected()).isTrue()
    }

    @Test
    fun partialSelection_selectAllFalse_keepsPartialSelectionEmpty() {
        val state = PartialSelection(setOf("id1"))

        val newState = state.selectAll(isChecked = false) as PartialSelection

        assertThat(newState.selectedItems).isEmpty()
        assertThat(newState.hasSelectedItems()).isFalse()
    }

    @Test
    fun partialSelection_clear_returnsEmptyPartialSelection() {
        val state = PartialSelection(setOf("id1", "id2"))

        val newState = state.clear() as PartialSelection

        assertThat(newState.selectedItems).isEmpty()
        assertThat(newState.hasSelectedItems()).isFalse()
    }

    @Test
    fun allSelected_initialState() {
        val state = AllSelected()

        assertThat(state.deselectedItems).isEmpty()
        assertThat(state.isSelected("any_id")).isTrue()
        assertThat(state.areAllSelected()).isTrue()
        assertThat(state.hasSelectedItems()).isTrue()
    }

    @Test
    fun allSelected_toggleItem_deselectsIt() {
        val state = AllSelected()

        val newState = state.toggle("id1", totalItemsCount = 5) as AllSelected

        assertThat(newState.deselectedItems).containsExactly("id1")
        assertThat(newState.isSelected("id1")).isFalse()
        assertThat(newState.isSelected("id2")).isTrue()
        assertThat(newState.areAllSelected()).isFalse()
        assertThat(newState.hasSelectedItems()).isTrue()
    }

    @Test
    fun allSelected_toggleDeselectedItem_reselectsIt() {
        val state = AllSelected(setOf("id1", "id2"))

        val newState = state.toggle("id1", totalItemsCount = 5) as AllSelected

        assertThat(newState.deselectedItems).containsExactly("id2")
        assertThat(newState.isSelected("id1")).isTrue()
        assertThat(newState.isSelected("id2")).isFalse()
        assertThat(newState.areAllSelected()).isFalse()
    }

    @Test
    fun allSelected_selectAllTrue_returnsAllSelectedWithNoDeselected() {
        val state = AllSelected(setOf("id1"))

        val newState = state.selectAll(isChecked = true) as AllSelected

        assertThat(newState.deselectedItems).isEmpty()
        assertThat(newState.areAllSelected()).isTrue()
    }

    @Test
    fun allSelected_selectAllFalse_transitionsToEmptyPartialSelection() {
        val state = AllSelected(setOf("id1"))

        val newState = state.selectAll(isChecked = false) as PartialSelection

        assertThat(newState.selectedItems).isEmpty()
        assertThat(newState.hasSelectedItems()).isFalse()
    }

    @Test
    fun allSelected_clear_transitionsToEmptyPartialSelection() {
        val state = AllSelected(setOf("id1"))

        val newState = state.clear() as PartialSelection

        assertThat(newState.selectedItems).isEmpty()
        assertThat(newState.hasSelectedItems()).isFalse()
    }

    @Test
    fun allSelected_deselectAllItems_transitionsToEmptyPartialSelection() {
        val state = AllSelected(setOf("id1"))

        val newState = state.toggle("id2", totalItemsCount = 2)

        assertThat(newState).isInstanceOf(PartialSelection::class.java)
        val partialState = newState as PartialSelection
        assertThat(partialState.selectedItems).isEmpty()
        assertThat(partialState.hasSelectedItems()).isFalse()
    }

    @Test
    fun allSelected_deselectAllItems_withZeroLoadedItems_doesNotTransition() {
        val state = AllSelected(setOf("id1"))

        val newState = state.toggle("id2", totalItemsCount = 0) as AllSelected

        assertThat(newState.deselectedItems).containsExactly("id1", "id2")
    }

    @Test
    fun partialSelection_deselectItem_withStaleTotalItemsCount_doesNotTransition() {
        val state = PartialSelection(setOf("id1", "id2", "id3", "id4"))

        val newState = state.toggle("id4", totalItemsCount = 3)

        assertThat(newState).isInstanceOf(PartialSelection::class.java)
        val partialState = newState as PartialSelection
        assertThat(partialState.selectedItems).containsExactly("id1", "id2", "id3")
    }

    @Test
    fun allSelected_selectItem_withStaleTotalItemsCount_doesNotTransition() {
        val state = AllSelected(setOf("id1", "id2"))

        val newState = state.toggle("id2", totalItemsCount = 1)

        assertThat(newState).isInstanceOf(AllSelected::class.java)
        val allSelectedState = newState as AllSelected
        assertThat(allSelectedState.deselectedItems).containsExactly("id1")
    }
}
