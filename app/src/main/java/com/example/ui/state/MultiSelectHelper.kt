package com.example.ui.state

import com.example.data.model.FileItem

/**
 * Pure-JVM lightweight multi-select state helper keyed only by file path/URI strings.
 * Safe for unit testing and low-RAM scrolling across large file lists.
 */
data class MultiSelectState(
    val isSelectionMode: Boolean = false,
    val selectedPaths: Set<String> = emptySet()
) {
    val selectedCount: Int get() = selectedPaths.size
    val hasSelection: Boolean get() = selectedPaths.isNotEmpty()
}

object MultiSelectHelper {

    fun enterWith(path: String): MultiSelectState =
        MultiSelectState(isSelectionMode = true, selectedPaths = setOf(path))

    fun enterEmpty(): MultiSelectState =
        MultiSelectState(isSelectionMode = true, selectedPaths = emptySet())

    fun exit(): MultiSelectState = MultiSelectState()

    fun toggle(state: MultiSelectState, path: String): MultiSelectState {
        val next = if (path in state.selectedPaths) state.selectedPaths - path else state.selectedPaths + path
        return state.copy(isSelectionMode = true, selectedPaths = next)
    }

    fun allVisibleSelected(state: MultiSelectState, visiblePaths: List<String>): Boolean =
        visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedPaths }

    fun toggleSelectAll(state: MultiSelectState, visiblePaths: List<String>): MultiSelectState {
        if (visiblePaths.isEmpty()) return state.copy(isSelectionMode = true, selectedPaths = emptySet())
        val next = if (allVisibleSelected(state, visiblePaths)) emptySet() else visiblePaths.toSet()
        return state.copy(isSelectionMode = true, selectedPaths = next)
    }

    fun selectedItems(state: MultiSelectState, visibleItems: List<FileItem>): List<FileItem> {
        if (state.selectedPaths.isEmpty()) return emptyList()
        return visibleItems.filter { it.path in state.selectedPaths }
    }

    fun totalSizeBytes(items: List<FileItem>): Long =
        items.sumOf { it.size.coerceAtLeast(0L) }

    fun resetAfterDelete(): MultiSelectState = MultiSelectState()
}
