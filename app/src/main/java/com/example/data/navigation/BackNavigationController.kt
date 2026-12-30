package com.example.data.navigation

/**
 * Pure-JVM strict Back-Stack Priority Controller (unit-tested).
 * Ensures Android predictive back / back button NEVER accidentally exits the app
 * while inside dialogs, selection mode, search, viewers, archives, subfolders, or secondary tabs.
 */
enum class BackTab { HOME, FILES, TOOLS, VAULT, SETTINGS }

data class BackSnapshot(
    val hasModalOpen: Boolean = false,
    val isFileShelfExpanded: Boolean = false,
    val isSelectionMode: Boolean = false,
    val isSearchOpen: Boolean = false,
    val hasSubScreenOpen: Boolean = false,
    val isInsideArchive: Boolean = false,
    val currentPath: String = "",
    val storageRoot: String = "/storage/emulated/0",
    val activeTab: BackTab = BackTab.HOME,
    val lastExitPressMs: Long = 0L
)

sealed class BackAction {
    data object DismissModal : BackAction()
    data object CollapseShelf : BackAction()
    data object ClearSelection : BackAction()
    data object CloseSearch : BackAction()
    data object PopSubScreen : BackAction()
    data object NavigateUpParent : BackAction()
    data object SwitchToHome : BackAction()
    data class WarnExit(val timestampMs: Long) : BackAction()
    data object ExitApp : BackAction()
}

object BackNavigationController {
    const val DOUBLE_BACK_EXIT_WINDOW_MS = 2_000L

    fun resolveBack(snapshot: BackSnapshot, nowMs: Long = System.currentTimeMillis()): BackAction {
        return when {
            snapshot.hasModalOpen -> BackAction.DismissModal
            snapshot.isFileShelfExpanded -> BackAction.CollapseShelf
            snapshot.isSelectionMode -> BackAction.ClearSelection
            snapshot.isSearchOpen -> BackAction.CloseSearch
            snapshot.hasSubScreenOpen -> BackAction.PopSubScreen
            snapshot.activeTab == BackTab.FILES && (snapshot.isInsideArchive || canGoUp(snapshot.currentPath, snapshot.storageRoot)) ->
                BackAction.NavigateUpParent
            snapshot.activeTab != BackTab.HOME -> BackAction.SwitchToHome
            snapshot.lastExitPressMs > 0L && (nowMs - snapshot.lastExitPressMs) <= DOUBLE_BACK_EXIT_WINDOW_MS ->
                BackAction.ExitApp
            else -> BackAction.WarnExit(nowMs)
        }
    }

    fun canGoUp(currentPath: String, storageRoot: String): Boolean {
        val normCurrent = currentPath.trimEnd('/')
        val normRoot = storageRoot.trimEnd('/')
        if (normCurrent.isEmpty() || normCurrent == normRoot || normCurrent == "/") return false
        return normCurrent.contains('/')
    }
}
