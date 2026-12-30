package com.example

import com.example.data.navigation.BackAction
import com.example.data.navigation.BackNavigationController
import com.example.data.navigation.BackSnapshot
import com.example.data.navigation.BackTab
import com.example.utils.PathUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAndPathTest {

    private val root = "/storage/emulated/0"

    @Test
    fun backPriority_modalBeatsShelfSelectionAndSearch() {
        val snap = BackSnapshot(
            hasModalOpen = true,
            isFileShelfExpanded = true,
            isSelectionMode = true,
            isSearchOpen = true,
            hasSubScreenOpen = true,
            isInsideArchive = true,
            currentPath = "$root/Downloads/test",
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.DismissModal, BackNavigationController.resolveBack(snap, 1000L))
    }

    @Test
    fun backPriority_shelfBeatsSelectionAndSearch() {
        val snap = BackSnapshot(
            isFileShelfExpanded = true,
            isSelectionMode = true,
            isSearchOpen = true,
            hasSubScreenOpen = true,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.CollapseShelf, BackNavigationController.resolveBack(snap, 1000L))
    }

    @Test
    fun backPriority_selectionBeatsSearchAndSubScreen() {
        val snap = BackSnapshot(
            isSelectionMode = true,
            isSearchOpen = true,
            hasSubScreenOpen = true,
            currentPath = "$root/Music",
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.ClearSelection, BackNavigationController.resolveBack(snap, 1000L))
    }

    @Test
    fun backPriority_searchBeatsSubScreenAndParentFolder() {
        val snap = BackSnapshot(
            isSearchOpen = true,
            hasSubScreenOpen = true,
            currentPath = "$root/Documents",
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.CloseSearch, BackNavigationController.resolveBack(snap, 1000L))
    }

    @Test
    fun backPriority_subScreenBeatsFolderNavigation() {
        val snap = BackSnapshot(
            hasSubScreenOpen = true,
            isInsideArchive = true,
            currentPath = "$root/Alarms/system_buzomob",
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.PopSubScreen, BackNavigationController.resolveBack(snap, 1000L))
    }

    @Test
    fun backPriority_filesSubfolderAndArchiveNavigateUp() {
        val subfolderSnap = BackSnapshot(
            currentPath = "$root/Alarms/system_buzomob",
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.NavigateUpParent, BackNavigationController.resolveBack(subfolderSnap, 1000L))

        val archiveAtRootSnap = BackSnapshot(
            isInsideArchive = true,
            currentPath = root,
            storageRoot = root,
            activeTab = BackTab.FILES
        )
        assertEquals(BackAction.NavigateUpParent, BackNavigationController.resolveBack(archiveAtRootSnap, 1000L))
    }

    @Test
    fun backPriority_secondaryTabsAndFilesRootSwitchToHome() {
        assertEquals(
            BackAction.SwitchToHome,
            BackNavigationController.resolveBack(
                BackSnapshot(currentPath = root, storageRoot = root, activeTab = BackTab.FILES),
                1000L
            )
        )
        assertEquals(
            BackAction.SwitchToHome,
            BackNavigationController.resolveBack(
                BackSnapshot(activeTab = BackTab.TOOLS),
                1000L
            )
        )
        assertEquals(
            BackAction.SwitchToHome,
            BackNavigationController.resolveBack(
                BackSnapshot(activeTab = BackTab.VAULT),
                1000L
            )
        )
        assertEquals(
            BackAction.SwitchToHome,
            BackNavigationController.resolveBack(
                BackSnapshot(activeTab = BackTab.SETTINGS),
                1000L
            )
        )
    }

    @Test
    fun backPriority_homeRootDoubleBackExitGuard() {
        val first = BackNavigationController.resolveBack(
            BackSnapshot(activeTab = BackTab.HOME, lastExitPressMs = 0L),
            nowMs = 5_000L
        )
        assertEquals(BackAction.WarnExit(5_000L), first)

        // Second press within 2 seconds exits
        val second = BackNavigationController.resolveBack(
            BackSnapshot(activeTab = BackTab.HOME, lastExitPressMs = 5_000L),
            nowMs = 6_500L
        )
        assertEquals(BackAction.ExitApp, second)

        // Second press after window expires warns again
        val expired = BackNavigationController.resolveBack(
            BackSnapshot(activeTab = BackTab.HOME, lastExitPressMs = 5_000L),
            nowMs = 7_500L
        )
        assertEquals(BackAction.WarnExit(7_500L), expired)
    }

    @Test
    fun canGoUp_handlesRootTrailingSlashAndNestedPaths() {
        assertFalse(BackNavigationController.canGoUp("", root))
        assertFalse(BackNavigationController.canGoUp(root, root))
        assertFalse(BackNavigationController.canGoUp("$root/", root))
        assertFalse(BackNavigationController.canGoUp("/", root))
        assertTrue(BackNavigationController.canGoUp("$root/Download", root))
        assertTrue(BackNavigationController.canGoUp("$root/Alarms/ringtones", root))
    }

    @Test
    fun pathUtils_humanBreadcrumbsFormatsInternalStorage() {
        val rootCrumbs = PathUtils.humanBreadcrumbs(root, root)
        assertEquals(1, rootCrumbs.size)
        assertEquals("Internal", rootCrumbs[0].label)
        assertEquals(root, rootCrumbs[0].targetPath)

        val nested = PathUtils.humanBreadcrumbs("$root/Alarms/system_buzomob", root)
        assertEquals(listOf("Internal", "Alarms", "system_buzomob"), nested.map { it.label })
        assertEquals(
            listOf(root, "$root/Alarms", "$root/Alarms/system_buzomob"),
            nested.map { it.targetPath }
        )
    }

    @Test
    fun pathUtils_parentPathStaysWithinInternalRoot() {
        assertEquals(root, PathUtils.parentPath(root, root))
        assertEquals(root, PathUtils.parentPath("$root/Download", root))
        assertEquals("$root/Alarms", PathUtils.parentPath("$root/Alarms/system_buzomob", root))
    }
}
