package com.example

import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.state.MultiSelectHelper
import com.example.ui.state.MultiSelectState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiSelectHelperTest {

    private fun item(name: String, size: Long, path: String = "/storage/emulated/0/$name") = FileItem(
        path = path,
        name = name,
        isDirectory = false,
        size = size,
        lastModified = 1_700_000_000_000L,
        extension = name.substringAfterLast('.', ""),
        category = FileCategory.DOCUMENT
    )

    @Test
    fun enterAndExitSelectionMode() {
        val entered = MultiSelectHelper.enterWith("/a.txt")
        assertTrue(entered.isSelectionMode)
        assertEquals(setOf("/a.txt"), entered.selectedPaths)
        assertEquals(1, entered.selectedCount)
        assertTrue(entered.hasSelection)

        val empty = MultiSelectHelper.enterEmpty()
        assertTrue(empty.isSelectionMode)
        assertEquals(0, empty.selectedCount)
        assertFalse(empty.hasSelection)

        val exited = MultiSelectHelper.exit()
        assertFalse(exited.isSelectionMode)
        assertTrue(exited.selectedPaths.isEmpty())
    }

    @Test
    fun toggleAddsAndRemovesWhileKeepingSelectionMode() {
        val s1 = MultiSelectHelper.enterWith("/a.txt")
        val s2 = MultiSelectHelper.toggle(s1, "/b.txt")
        assertTrue(s2.isSelectionMode)
        assertEquals(setOf("/a.txt", "/b.txt"), s2.selectedPaths)

        val s3 = MultiSelectHelper.toggle(s2, "/a.txt")
        assertTrue(s3.isSelectionMode)
        assertEquals(setOf("/b.txt"), s3.selectedPaths)

        val s4 = MultiSelectHelper.toggle(s3, "/b.txt")
        assertTrue(s4.isSelectionMode)
        assertTrue(s4.selectedPaths.isEmpty())
    }

    @Test
    fun toggleSelectAllSelectsAndDeselectsVisiblePaths() {
        val visible = listOf("/a.jpg", "/b.jpg", "/c.jpg")
        val initial = MultiSelectHelper.enterWith("/a.jpg")
        assertFalse(MultiSelectHelper.allVisibleSelected(initial, visible))

        val selectedAll = MultiSelectHelper.toggleSelectAll(initial, visible)
        assertTrue(selectedAll.isSelectionMode)
        assertTrue(MultiSelectHelper.allVisibleSelected(selectedAll, visible))
        assertEquals(visible.toSet(), selectedAll.selectedPaths)

        val deselectedAll = MultiSelectHelper.toggleSelectAll(selectedAll, visible)
        assertTrue(deselectedAll.isSelectionMode)
        assertFalse(MultiSelectHelper.allVisibleSelected(deselectedAll, visible))
        assertTrue(deselectedAll.selectedPaths.isEmpty())
    }

    @Test
    fun toggleSelectAllWithEmptyListIsSafe() {
        val state = MultiSelectHelper.toggleSelectAll(MultiSelectState(), emptyList())
        assertTrue(state.isSelectionMode)
        assertTrue(state.selectedPaths.isEmpty())
        assertFalse(MultiSelectHelper.allVisibleSelected(state, emptyList()))
    }

    @Test
    fun selectedItemsAndTotalSizeBytesMatchAndClampNegativeSizes() {
        val files = listOf(
            item("a.mp4", 1_000L),
            item("b.mp4", 2_500L),
            item("c.mp4", -100L),
            item("d.mp4", 500L)
        )
        val state = MultiSelectState(
            isSelectionMode = true,
            selectedPaths = setOf(files[0].path, files[1].path, files[2].path, "/missing.mp4")
        )
        val selected = MultiSelectHelper.selectedItems(state, files)
        assertEquals(3, selected.size)
        assertEquals(3_500L, MultiSelectHelper.totalSizeBytes(selected))
    }

    @Test
    fun resetAfterDeleteClearsModeAndPaths() {
        val state = MultiSelectHelper.resetAfterDelete()
        assertFalse(state.isSelectionMode)
        assertEquals(0, state.selectedCount)
        assertFalse(state.hasSelection)
    }
}
