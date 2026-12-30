package com.example.data.engines

import androidx.compose.runtime.Immutable
import com.example.data.model.FileItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class FileShelfSnapshot(
    val items: List<FileItem> = emptyList(),
    val isExpanded: Boolean = false
) {
    val count: Int get() = items.size
    val totalBytes: Long get() = items.sumOf { it.size }
    val isEmpty: Boolean get() = items.isEmpty()
}

/**
 * macOS Yoink-style floating multi-folder staging tray.
 */
class FileShelfState {
    private val _state = MutableStateFlow(FileShelfSnapshot())
    val state: StateFlow<FileShelfSnapshot> = _state.asStateFlow()

    fun addItems(newItems: List<FileItem>) {
        if (newItems.isEmpty()) return
        _state.update { cur ->
            val byPath = cur.items.associateBy { it.path }.toMutableMap()
            newItems.forEach { if (!it.isInsideArchive) byPath[it.path] = it }
            cur.copy(items = byPath.values.toList())
        }
    }

    fun removeItem(path: String) {
        _state.update { cur ->
            cur.copy(items = cur.items.filterNot { it.path == path })
        }
    }

    fun toggleExpanded() {
        _state.update { it.copy(isExpanded = !it.isExpanded) }
    }

    fun collapse() {
        _state.update { it.copy(isExpanded = false) }
    }

    fun clear() {
        _state.value = FileShelfSnapshot()
    }
}
