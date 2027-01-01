package com.example.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.apk.ApkManager
import com.example.data.engines.ExifScrubberAndCompressor
import com.example.data.engines.FileShelfSnapshot
import com.example.data.engines.FileShelfState
import com.example.data.engines.GhostJunkReport
import com.example.data.engines.MediaToolkitEngine
import com.example.data.engines.PdfStudioEngine
import com.example.data.engines.RecentTimeline
import com.example.data.engines.SmartDiscoveryEngine
import com.example.data.engines.SmartShortcut
import com.example.data.engines.SocialCleanerReport
import com.example.data.engines.SocialMediaCleanerEngine
import com.example.data.engines.TreemapNode
import com.example.data.files.ArchiveEngine
import com.example.data.files.ArchiveHelper
import com.example.data.files.CompressionPreset
import com.example.data.files.ExplorerTabManager
import com.example.data.files.FileRepository
import com.example.data.files.PdfAndCompressHelper
import com.example.data.files.SmartToolsEngine
import com.example.data.files.ThumbnailLoader
import com.example.data.navigation.BackAction
import com.example.data.navigation.BackNavigationController
import com.example.data.navigation.BackSnapshot
import com.example.data.navigation.BackTab
import com.example.data.model.AppDestination
import com.example.data.model.Bookmark
import com.example.data.model.BrowserTab
import com.example.data.model.CompressionLevel
import com.example.data.model.ConflictAction
import com.example.data.model.ConflictPrompt
import com.example.data.model.DuplicateGroup
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.ListDensity
import com.example.data.model.FileOpTask
import com.example.data.model.HashReport
import com.example.data.model.InstalledAppInfo
import com.example.data.model.OrganizerMove
import com.example.data.model.PendingClipboard
import com.example.data.model.RenamePreview
import com.example.data.model.SearchFilter
import com.example.data.model.SortOption
import com.example.data.model.StorageBreakdown
import com.example.data.model.StorageVolumeInfo
import com.example.data.model.TrashItem
import com.example.data.model.UpdateInfo
import com.example.data.model.VaultEntry
import com.example.data.model.ViewMode
import com.example.data.preferences.OmniPrefs
import com.example.data.transfer.OmniDropServer
import com.example.data.transfer.OmniDropState
import com.example.data.update.AutoUpdater
import com.example.data.vault.VaultManager
import com.example.service.FileOpsService
import com.example.ui.theme.OmniAccent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class OmniUiState(
    val hasStoragePermission: Boolean = false,
    val destination: AppDestination = AppDestination.Home,
    val backStack: List<AppDestination> = emptyList(),
    // Appearance & prefs
    val accent: OmniAccent = OmniAccent.EMERALD,
    val pureOledBlack: Boolean = true,
    val useLightMode: Boolean = false,
    val useDynamicColor: Boolean = false,
    val showHiddenFiles: Boolean = false,
    val useTrashOnDelete: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val listDensity: ListDensity = ListDensity.COMFORTABLE,
    val swipeActionsEnabled: Boolean = true,
    val sortOption: SortOption = SortOption.NAME_ASC,
    // Explorer
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabIndex: Int = 0,
    val currentItems: List<FileItem> = emptyList(),
    val isLoadingDir: Boolean = false,
    val dirError: String? = null,
    val folderScrollPositions: Map<String, Int> = emptyMap(),
    val isSearchBarOpen: Boolean = false,
    // Dual-pane
    val dualPaneEnabled: Boolean = false,
    val secondaryPath: String = "",
    val secondaryItems: List<FileItem> = emptyList(),
    // Selection & clipboard
    val selectedPaths: Set<String> = emptySet(),
    val lastSelectedAnchor: String? = null,
    val clipboard: PendingClipboard? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val safGrants: List<String> = emptyList(),
    // Operations queue & dialogs
    val tasks: List<FileOpTask> = emptyList(),
    val conflictPrompt: ConflictPrompt? = null,
    val snackbarMessage: String? = null,
    val lastCreatedPdfPath: String? = null,
    val lastTrashBatch: List<TrashItem> = emptyList(),
    // Trash & Vault
    val trashItems: List<TrashItem> = emptyList(),
    val vaultEntries: List<VaultEntry> = emptyList(),
    val isVaultUnlocked: Boolean = false,
    val hasVaultPin: Boolean = false,
    // Smart Tools
    val storageBreakdown: StorageBreakdown = StorageBreakdown(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val duplicateStatus: String = "",
    val isScanningDuplicates: Boolean = false,
    val organizerPlan: List<OrganizerMove> = emptyList(),
    val canUndoOrganizer: Boolean = false,
    // Search
    val searchResults: List<FileItem> = emptyList(),
    val isSearching: Boolean = false,
    // Apps Hub
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val showSystemApps: Boolean = false,
    // OmniDrop
    val omniDropPin: String = "",
    // Auto-Updater
    val updateInfo: UpdateInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val isDownloadingUpdate: Boolean = false,
    val updateStatusMessage: String = "",
    val githubRepoOverride: String = "",
    // Smart Discovery & Treemap
    val smartShortcuts: List<SmartShortcut> = emptyList(),
    val recentTimeline: RecentTimeline = RecentTimeline(),
    val isLoadingRecent: Boolean = false,
    val ghostJunk: GhostJunkReport = GhostJunkReport(),
    val isScanningGhostJunk: Boolean = false,
    val treemapNodes: List<TreemapNode> = emptyList(),
    val treemapRootPath: String = "",
    // Home Dashboard & Social Cleaner
    val homeCategoryCounts: Map<FileCategory, Pair<Int, Long>> = emptyMap(),
    val downloadsCountSize: Pair<Int, Long> = 0 to 0L,
    val homeRecentFiles: List<FileItem> = emptyList(),
    val isLoadingHomeStats: Boolean = false,
    val socialCleanerReport: SocialCleanerReport = SocialCleanerReport(),
    val isScanningSocial: Boolean = false,
    val categoryItems: List<FileItem> = emptyList(),
    val isLoadingCategory: Boolean = false
) {
    val activeTab: BrowserTab? get() = tabs.getOrNull(activeTabIndex)
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()
}

class OmniViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = OmniPrefs(app)
    val repo = FileRepository(app, prefs)
    val archiveEngine = ArchiveEngine()
    val thumbnailLoader = ThumbnailLoader(app)
    val smartTools = SmartToolsEngine(prefs)
    val apkManager = ApkManager(app)
    val vaultManager = VaultManager(app, prefs)
    val omniDropServer = OmniDropServer()
    val autoUpdater = AutoUpdater(app, prefs)

    // Lazy-instantiated Pro engines to keep startup lean on 2GB-4GB RAM devices
    val pdfStudioEngine by lazy { PdfStudioEngine() }
    val exifEngine by lazy { ExifScrubberAndCompressor() }
    val mediaToolkitEngine by lazy { MediaToolkitEngine() }
    val smartDiscoveryEngine by lazy { SmartDiscoveryEngine() }
    val socialCleanerEngine by lazy { SocialMediaCleanerEngine() }
    val fileShelf by lazy { FileShelfState() }

    val omniDropState: StateFlow<OmniDropState> = omniDropServer.state
    val fileShelfState: StateFlow<FileShelfSnapshot> get() = fileShelf.state

    private val _ui = MutableStateFlow(OmniUiState())
    val ui: StateFlow<OmniUiState> = _ui.asStateFlow()

    private val activeOpFlags = mutableMapOf<String, Boolean>() // taskId -> cancelled
    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var pendingArchivePassword: String? = null
    private var lastExitPressMs: Long = 0L

    init {
        val root = repo.internalRoot
        val initialTabs = prefs.loadTabs(root)
        _ui.value = OmniUiState(
            hasStoragePermission = checkStoragePermission(),
            accent = prefs.accent,
            pureOledBlack = prefs.pureOledBlack,
            useLightMode = prefs.useLightMode,
            useDynamicColor = prefs.useDynamicColor,
            showHiddenFiles = prefs.showHiddenFiles,
            useTrashOnDelete = prefs.useTrashOnDelete,
            viewMode = prefs.viewMode,
            listDensity = prefs.listDensity,
            swipeActionsEnabled = prefs.swipeActionsEnabled,
            sortOption = prefs.sortOption,
            tabs = initialTabs,
            secondaryPath = File(root, "Download").takeIf { it.exists() }?.absolutePath ?: root,
            bookmarks = prefs.loadBookmarks().ifEmpty { defaultBookmarks(root) },
            safGrants = prefs.loadSafGrants(),
            trashItems = prefs.loadTrashItems(),
            vaultEntries = prefs.loadVaultEntries(),
            hasVaultPin = prefs.hasVaultPin,
            canUndoOrganizer = prefs.loadLastOrganizerBatch() != null,
            omniDropPin = prefs.omniDropPin,
            githubRepoOverride = prefs.githubRepoOverride,
            smartShortcuts = smartDiscoveryEngine.buildSmartShortcuts(root),
            treemapRootPath = root
        )
        refreshVolumes()
        loadActiveTab()
        loadSecondaryPane()
        refreshHomeDashboard()
        checkForUpdatesSilently()
    }

    private fun defaultBookmarks(root: String): List<Bookmark> = listOf(
        Bookmark("Downloads", "$root/Download"),
        Bookmark("DCIM", "$root/DCIM"),
        Bookmark("Documents", "$root/Documents"),
        Bookmark("Pictures", "$root/Pictures"),
        Bookmark("Music", "$root/Music"),
        Bookmark("Movies", "$root/Movies")
    )

    fun checkStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val ctx = getApplication<Application>()
            ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun onPermissionChanged() {
        val granted = checkStoragePermission()
        _ui.update { it.copy(hasStoragePermission = granted) }
        if (granted) {
            refreshVolumes()
            loadActiveTab()
            loadSecondaryPane()
            refreshHomeDashboard()
        }
    }

    fun refreshVolumes() {
        viewModelScope.launch {
            val vols = repo.getStorageVolumes()
            _ui.update { it.copy(volumes = vols) }
        }
    }

    // Navigation
    fun navigate(dest: AppDestination) {
        _ui.update { state ->
            val isTopTab = dest is AppDestination.Home ||
                dest is AppDestination.Explorer ||
                dest is AppDestination.Tools ||
                dest is AppDestination.Vault
            if (isTopTab) {
                state.copy(destination = dest, backStack = emptyList(), isSearchBarOpen = false)
            } else {
                val nextStack = if (state.destination == dest) state.backStack else state.backStack + state.destination
                state.copy(destination = dest, backStack = nextStack)
            }
        }
        if (dest is AppDestination.Vault) {
            _ui.update { it.copy(vaultEntries = prefs.loadVaultEntries(), hasVaultPin = prefs.hasVaultPin) }
        }
        if (dest is AppDestination.Home && _ui.value.homeCategoryCounts.isEmpty()) {
            refreshHomeDashboard()
        }
        if (dest is AppDestination.SocialCleaner && _ui.value.socialCleanerReport.buckets.isEmpty()) {
            scanSocialMedia()
        }
        if (dest is AppDestination.CategoryBrowser) {
            loadCategoryItems(dest.categoryKey)
        }
    }

    fun openFolderFromShortcut(path: String) {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return
        openDirectory(dir.absolutePath)
        navigate(AppDestination.Explorer)
    }

    fun saveFolderScrollPosition(folderPath: String, index: Int) {
        if (folderPath.isBlank()) return
        val current = _ui.value.folderScrollPositions[folderPath]
        if (current == index) return
        _ui.update { it.copy(folderScrollPositions = it.folderScrollPositions + (folderPath to index)) }
    }

    fun setSearchBarOpen(open: Boolean) {
        _ui.update { it.copy(isSearchBarOpen = open) }
        if (!open) clearSearch()
    }

    /**
     * Unified strict 7-level priority back handler.
     * Returns true if consumed; returns false ONLY when double-back-to-exit allows finishing the Activity.
     */
    fun handleBackPress(hasModalOpen: Boolean = false, nowMs: Long = System.currentTimeMillis()): Boolean {
        val state = _ui.value
        val activeTab = state.activeTab
        val backTab = when (state.destination) {
            is AppDestination.Home -> BackTab.HOME
            is AppDestination.Explorer -> BackTab.FILES
            is AppDestination.Tools -> BackTab.TOOLS
            is AppDestination.Vault -> BackTab.VAULT
            else -> BackTab.SETTINGS
        }
        val snapshot = BackSnapshot(
            hasModalOpen = hasModalOpen,
            isFileShelfExpanded = fileShelf.state.value.isExpanded,
            isSelectionMode = state.isSelectionMode,
            isSearchOpen = state.isSearchBarOpen,
            hasSubScreenOpen = state.backStack.isNotEmpty(),
            isInsideArchive = activeTab?.archiveFile != null,
            currentPath = activeTab?.path.orEmpty(),
            storageRoot = repo.internalRoot,
            activeTab = backTab,
            lastExitPressMs = lastExitPressMs
        )
        return when (val action = BackNavigationController.resolveBack(snapshot, nowMs)) {
            BackAction.DismissModal -> true
            BackAction.CollapseShelf -> {
                fileShelf.collapse()
                true
            }
            BackAction.ClearSelection -> {
                clearSelection()
                true
            }
            BackAction.CloseSearch -> {
                setSearchBarOpen(false)
                true
            }
            BackAction.PopSubScreen -> {
                val prev = state.backStack.lastOrNull() ?: AppDestination.Home
                _ui.update { it.copy(destination = prev, backStack = it.backStack.dropLast(1)) }
                true
            }
            BackAction.NavigateUpParent -> {
                navigateUpInActiveTab()
                true
            }
            BackAction.SwitchToHome -> {
                _ui.update { it.copy(destination = AppDestination.Home, backStack = emptyList()) }
                true
            }
            is BackAction.WarnExit -> {
                lastExitPressMs = action.timestampMs
                toast("Press back again to exit")
                true
            }
            BackAction.ExitApp -> false
        }
    }

    fun popBack(): Boolean = handleBackPress(hasModalOpen = false)

    // Tabs & Browsing (Chrome-style, max 5 tabs)
    fun selectTab(index: Int) {
        val nextIdx = ExplorerTabManager.selectTab(_ui.value.tabs, index, _ui.value.activeTabIndex)
        if (nextIdx == _ui.value.activeTabIndex && index !in _ui.value.tabs.indices) return
        _ui.update { it.copy(activeTabIndex = nextIdx, selectedPaths = emptySet()) }
        loadActiveTab()
    }

    fun addNewTab(path: String = repo.internalRoot) {
        val current = _ui.value.tabs
        if (!ExplorerTabManager.canAddTab(current)) {
            toast("Maximum ${ExplorerTabManager.MAX_TABS} tabs open")
            return
        }
        val title = if (path == repo.internalRoot) "Internal" else File(path).name.ifBlank { "Internal" }
        val nextState = ExplorerTabManager.addTab(current, path = path, title = title)
        prefs.saveTabs(nextState.tabs)
        _ui.update { it.copy(tabs = nextState.tabs, activeTabIndex = nextState.activeTabIndex, selectedPaths = emptySet()) }
        loadActiveTab()
    }

    fun closeTab(index: Int) {
        val nextState = ExplorerTabManager.closeTab(_ui.value.tabs, _ui.value.activeTabIndex, index)
        if (nextState.tabs.size == _ui.value.tabs.size) return
        prefs.saveTabs(nextState.tabs)
        _ui.update { it.copy(tabs = nextState.tabs, activeTabIndex = nextState.activeTabIndex, selectedPaths = emptySet()) }
        loadActiveTab()
    }

    fun openDirectory(path: String, safTreeUri: String? = null) {
        val title = if (path == repo.internalRoot) "Internal" else File(path).name.ifBlank { path }
        updateActiveTab {
            it.copy(title = title, path = path, archiveFile = null, archiveInnerPath = "", safTreeUri = safTreeUri)
        }
        pendingArchivePassword = null
        loadActiveTab()
    }

    fun openArchive(archivePath: String, innerPath: String = "", password: String? = null) {
        if (password != null) pendingArchivePassword = password
        val name = File(archivePath).name
        updateActiveTab {
            it.copy(title = name, archiveFile = archivePath, archiveInnerPath = innerPath)
        }
        loadActiveTab()
    }

    fun navigateUpInActiveTab() {
        val tab = _ui.value.activeTab ?: return
        if (tab.archiveFile != null) {
            val norm = ArchiveHelper.normalizeEntryPath(tab.archiveInnerPath)
            if (norm.isEmpty()) {
                // Exit archive back to parent folder
                val parent = File(tab.archiveFile).parentFile?.absolutePath ?: repo.internalRoot
                openDirectory(parent)
            } else {
                val parentInner = norm.substringBeforeLast('/', "")
                openArchive(tab.archiveFile, parentInner)
            }
        } else {
            val parent = File(tab.path).parentFile?.absolutePath ?: return
            openDirectory(parent)
        }
    }

    private fun updateActiveTab(transform: (BrowserTab) -> BrowserTab) {
        _ui.update { state ->
            val updated = state.tabs.mapIndexed { idx, t -> if (idx == state.activeTabIndex) transform(t) else t }
            prefs.saveTabs(updated)
            state.copy(tabs = updated, selectedPaths = emptySet())
        }
    }

    fun loadActiveTab() {
        val tab = _ui.value.activeTab ?: return
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _ui.update { it.copy(isLoadingDir = true, dirError = null) }
            if (tab.archiveFile != null) {
                val res = archiveEngine.listArchiveEntries(tab.archiveFile, tab.archiveInnerPath, pendingArchivePassword)
                res.onSuccess { items ->
                    _ui.update { it.copy(currentItems = items, isLoadingDir = false, dirError = null) }
                }.onFailure { err ->
                    _ui.update { it.copy(currentItems = emptyList(), isLoadingDir = false, dirError = err.message ?: "Failed to open archive") }
                }
            } else {
                val items = repo.listDirectory(tab.path, _ui.value.showHiddenFiles, _ui.value.sortOption, tab.safTreeUri)
                _ui.update { it.copy(currentItems = items, isLoadingDir = false, dirError = null) }
            }
        }
    }

    // Dual-pane
    fun toggleDualPane() {
        _ui.update { it.copy(dualPaneEnabled = !it.dualPaneEnabled) }
        if (_ui.value.dualPaneEnabled) loadSecondaryPane()
    }

    fun openSecondaryDirectory(path: String) {
        _ui.update { it.copy(secondaryPath = path) }
        loadSecondaryPane()
    }

    fun loadSecondaryPane() {
        viewModelScope.launch {
            val items = repo.listDirectory(_ui.value.secondaryPath, _ui.value.showHiddenFiles, _ui.value.sortOption)
            _ui.update { it.copy(secondaryItems = items) }
        }
    }

    // Opening files in built-in viewers
    fun onItemClick(item: FileItem) {
        if (_ui.value.isSelectionMode) {
            toggleSelect(item.path)
            return
        }
        if (item.isDirectory) {
            if (item.isInsideArchive && item.archivePath != null) {
                openArchive(item.archivePath, item.entryPath ?: "")
            } else {
                openDirectory(item.path, item.safUri?.toString())
            }
            return
        }
        if (item.isInsideArchive && item.archivePath != null && item.entryPath != null) {
            if (item.category == FileCategory.CODE || item.category == FileCategory.OTHER) {
                navigate(
                    AppDestination.CodeEditor(
                        filePath = item.path,
                        displayName = item.name,
                        archivePath = item.archivePath,
                        archiveEntry = item.entryPath
                    )
                )
            } else {
                toast("Extract file to view ${item.extension.uppercase()}")
            }
            return
        }
        when {
            item.isApkBundle -> navigate(AppDestination.ApkInspector(item.path))
            item.isArchiveFile -> openArchive(item.path)
            item.category == FileCategory.PDF -> navigate(AppDestination.PdfViewer(item.path, item.name))
            item.extension.lowercase() in setOf("db", "sqlite", "sqlite3") -> {
                navigate(AppDestination.SqliteViewer(item.path, item.name))
            }
            item.extension.lowercase() in setOf("csv", "tsv") -> {
                navigate(AppDestination.CsvViewer(item.path, item.name))
            }
            item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO || item.category == FileCategory.AUDIO -> {
                val siblings = _ui.value.currentItems.filter {
                    !it.isDirectory && it.category == item.category && !it.isInsideArchive
                }.map { it.path }.ifEmpty { listOf(item.path) }
                navigate(AppDestination.MediaViewer(item.path, siblings, item.name))
            }
            item.category == FileCategory.CODE || item.extension in setOf("txt", "md", "log", "json", "xml") -> {
                navigate(AppDestination.CodeEditor(item.path, item.name))
            }
            else -> navigate(AppDestination.HexViewer(item.path, item.name))
        }
    }

    // Selection
    fun toggleSelect(path: String) {
        _ui.update { state ->
            val next = if (path in state.selectedPaths) state.selectedPaths - path else state.selectedPaths + path
            state.copy(selectedPaths = next, lastSelectedAnchor = path)
        }
    }

    fun rangeSelectTo(targetPath: String) {
        val items = _ui.value.currentItems
        val anchor = _ui.value.lastSelectedAnchor ?: run {
            toggleSelect(targetPath)
            return
        }
        val aIdx = items.indexOfFirst { it.path == anchor }
        val bIdx = items.indexOfFirst { it.path == targetPath }
        if (aIdx == -1 || bIdx == -1) {
            toggleSelect(targetPath)
            return
        }
        val range = if (aIdx <= bIdx) aIdx..bIdx else bIdx..aIdx
        val rangePaths = range.map { items[it].path }.toSet()
        _ui.update { it.copy(selectedPaths = it.selectedPaths + rangePaths, lastSelectedAnchor = targetPath) }
    }

    fun selectAll() {
        _ui.update { it.copy(selectedPaths = it.currentItems.map { item -> item.path }.toSet()) }
    }

    fun toggleSelectAll() {
        _ui.update { state ->
            val allPaths = state.currentItems.map { it.path }
            val allSelected = allPaths.isNotEmpty() && allPaths.all { it in state.selectedPaths }
            state.copy(selectedPaths = if (allSelected) emptySet() else allPaths.toSet())
        }
    }

    fun clearSelection() {
        _ui.update { it.copy(selectedPaths = emptySet(), lastSelectedAnchor = null) }
    }

    fun getSelectedItems(): List<FileItem> {
        val sel = _ui.value.selectedPaths
        return _ui.value.currentItems.filter { it.path in sel }
    }

    // Bookmarks & SAF
    fun toggleBookmarkCurrent() {
        val tab = _ui.value.activeTab ?: return
        if (tab.archiveFile != null) return
        val existing = _ui.value.bookmarks
        val updated = if (existing.any { it.path == tab.path }) {
            existing.filterNot { it.path == tab.path }
        } else {
            existing + Bookmark(tab.title, tab.path, tab.safTreeUri)
        }
        prefs.saveBookmarks(updated)
        _ui.update { it.copy(bookmarks = updated) }
        toast(if (updated.size > existing.size) "Pinned folder" else "Unpinned folder")
    }

    fun addSafGrant(uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, flags)
        }
        prefs.addSafGrant(uri.toString())
        _ui.update { it.copy(safGrants = prefs.loadSafGrants()) }
        toast("Folder access granted")
    }

    // File Ops
    fun copyToClipboard(items: List<FileItem>, isCut: Boolean) {
        _ui.update { it.copy(clipboard = PendingClipboard(items, isCut), selectedPaths = emptySet()) }
        toast("${items.size} item(s) ready to ${if (isCut) "move" else "copy"}")
    }

    fun clearClipboard() {
        _ui.update { it.copy(clipboard = null) }
    }

    fun pasteClipboard(targetDirPath: String? = null, resolution: ConflictAction = ConflictAction.AUTO_RENAME) {
        val clip = _ui.value.clipboard ?: return
        val dest = targetDirPath ?: _ui.value.activeTab?.path ?: return
        enqueueCopyOrMove(clip.items, dest, clip.isCut, resolution)
        if (clip.isCut) _ui.update { it.copy(clipboard = null) }
    }

    fun enqueueCopyOrMove(
        items: List<FileItem>,
        destDir: String,
        isMove: Boolean,
        conflictAction: ConflictAction = ConflictAction.AUTO_RENAME
    ) {
        val taskId = UUID.randomUUID().toString()
        val label = if (isMove) "Moving" else "Copying"
        val task = FileOpTask(taskId, "$label ${items.size} item(s)", "Preparing…")
        activeOpFlags[taskId] = false
        _ui.update { it.copy(tasks = listOf(task) + it.tasks) }

        viewModelScope.launch {
            FileOpsService.startTask(getApplication(), "$label files", "${items.size} item(s)")
            val res = repo.copyOrMove(
                sources = items,
                targetDirPath = destDir,
                isMove = isMove,
                conflictAction = conflictAction,
                onProgress = { done, total, name ->
                    val frac = if (total > 0) done.toFloat() / total else 0f
                    updateTask(taskId) { it.copy(progress = frac, bytesDone = done, totalBytes = total, subtitle = name) }
                    FileOpsService.updateStatus(getApplication(), "$label $name", "${(frac * 100).toInt()}%", (frac * 100).toInt(), false)
                },
                isCancelled = { activeOpFlags[taskId] == true }
            )
            FileOpsService.stopTask(getApplication())
            res.onSuccess { count ->
                updateTask(taskId) { it.copy(progress = 1f, isDone = true, subtitle = "Completed $count item(s)") }
                loadActiveTab()
                if (_ui.value.dualPaneEnabled) loadSecondaryPane()
                refreshVolumes()
            }.onFailure { err ->
                updateTask(taskId) { it.copy(isCancelled = activeOpFlags[taskId] == true, error = err.message, isDone = true) }
            }
        }
    }

    fun cancelTask(taskId: String) {
        activeOpFlags[taskId] = true
        updateTask(taskId) { it.copy(isCancelled = true, subtitle = "Cancelling…") }
    }

    fun clearCompletedTasks() {
        _ui.update { it.copy(tasks = it.tasks.filterNot { t -> t.isDone }) }
    }

    private fun updateTask(id: String, transform: (FileOpTask) -> FileOpTask) {
        _ui.update { state ->
            state.copy(tasks = state.tasks.map { if (it.id == id) transform(it) else it })
        }
    }

    fun createFolder(name: String) {
        val path = _ui.value.activeTab?.path ?: return
        viewModelScope.launch {
            repo.createFolder(path, name).onSuccess {
                loadActiveTab()
                toast("Created folder '$name'")
            }.onFailure { toast(it.message ?: "Failed") }
        }
    }

    fun createFile(name: String) {
        val path = _ui.value.activeTab?.path ?: return
        viewModelScope.launch {
            repo.createFile(path, name).onSuccess {
                loadActiveTab()
                toast("Created file '$name'")
            }.onFailure { toast(it.message ?: "Failed") }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            repo.renameFile(item.path, newName).onSuccess {
                loadActiveTab()
                toast("Renamed to $newName")
            }.onFailure { toast(it.message ?: "Rename failed") }
        }
    }

    fun deleteItems(items: List<FileItem>, permanent: Boolean = !_ui.value.useTrashOnDelete) {
        viewModelScope.launch {
            if (permanent) {
                repo.deletePermanently(items).onSuccess {
                    _ui.update { it.copy(selectedPaths = emptySet()) }
                    loadActiveTab()
                    refreshVolumes()
                    toast("Permanently deleted $it item(s)")
                }
            } else {
                repo.moveToTrash(items).onSuccess { trashed ->
                    _ui.update {
                        it.copy(
                            selectedPaths = emptySet(),
                            trashItems = prefs.loadTrashItems(),
                            lastTrashBatch = trashed,
                            snackbarMessage = "Moved ${trashed.size} item(s) to Trash"
                        )
                    }
                    loadActiveTab()
                    refreshVolumes()
                }.onFailure { toast(it.message ?: "Delete failed") }
            }
        }
    }

    fun bulkDeleteFiles(
        items: List<FileItem>,
        onResult: (com.example.data.files.FileRepository.BulkDeleteResult) -> Unit = {}
    ) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val result = repo.deleteFilesSmart(items)
            val deletedSet = result.deletedPaths.toSet()
            _ui.update { state ->
                state.copy(
                    selectedPaths = state.selectedPaths - deletedSet,
                    categoryItems = state.categoryItems.filterNot { it.path in deletedSet }
                )
            }
            if (result.deletedPaths.isNotEmpty()) {
                loadActiveTab()
                refreshVolumes()
                refreshHomeDashboard()
            }
            if (result.needsMediaStoreConsentUris.isEmpty()) {
                val msg = when {
                    result.deletedPaths.isNotEmpty() && result.failedPaths.isNotEmpty() ->
                        "Deleted ${result.deletedPaths.size} file(s) (${result.failedPaths.size} failed)"
                    result.deletedPaths.isNotEmpty() ->
                        "Deleted ${result.deletedPaths.size} file(s)"
                    else -> "Could not delete selected file(s)"
                }
                toast(msg)
            }
            onResult(result)
        }
    }

    fun notifyMediaStoreDeleteCompleted(deletedPaths: List<String>, succeeded: Boolean) {
        if (succeeded && deletedPaths.isNotEmpty()) {
            val deletedSet = deletedPaths.toSet()
            _ui.update { state ->
                state.copy(
                    selectedPaths = state.selectedPaths - deletedSet,
                    categoryItems = state.categoryItems.filterNot { it.path in deletedSet }
                )
            }
            loadActiveTab()
            refreshVolumes()
            refreshHomeDashboard()
            toast("Deleted ${deletedPaths.size} file(s)")
        } else if (!succeeded) {
            toast("Delete cancelled")
        }
    }

    fun undoLastTrash() {
        val batch = _ui.value.lastTrashBatch
        if (batch.isEmpty()) return
        viewModelScope.launch {
            val restored = repo.restoreAllTrash(batch)
            _ui.update {
                it.copy(
                    trashItems = prefs.loadTrashItems(),
                    lastTrashBatch = emptyList(),
                    snackbarMessage = "Restored $restored item(s)"
                )
            }
            loadActiveTab()
        }
    }

    fun restoreTrashItem(item: TrashItem) {
        viewModelScope.launch {
            repo.restoreTrashItem(item).onSuccess {
                _ui.update { it.copy(trashItems = prefs.loadTrashItems()) }
                loadActiveTab()
                toast("Restored ${item.name}")
            }
        }
    }

    fun deleteTrashPermanently(items: List<TrashItem>) {
        viewModelScope.launch {
            repo.deleteTrashPermanently(items).onSuccess {
                _ui.update { it.copy(trashItems = prefs.loadTrashItems()) }
                toast("Trash cleared")
            }
        }
    }

    // Archive Actions
    fun extractArchiveTo(
        archivePath: String,
        destDir: String,
        selectedEntries: Set<String>? = null,
        password: String? = null
    ) {
        val taskId = UUID.randomUUID().toString()
        _ui.update { it.copy(tasks = listOf(FileOpTask(taskId, "Extracting ${File(archivePath).name}", "Starting…")) + it.tasks) }
        viewModelScope.launch {
            FileOpsService.startTask(getApplication(), "Extracting archive", File(archivePath).name)
            val res = archiveEngine.extractArchive(archivePath, destDir, selectedEntries, password) { frac, name ->
                updateTask(taskId) { it.copy(progress = frac, subtitle = name) }
                FileOpsService.updateStatus(getApplication(), "Extracting", name, (frac * 100).toInt(), false)
            }
            FileOpsService.stopTask(getApplication())
            res.onSuccess { count ->
                updateTask(taskId) { it.copy(progress = 1f, isDone = true, subtitle = "Extracted $count files") }
                loadActiveTab()
                toast("Extracted $count files")
            }.onFailure { err ->
                updateTask(taskId) { it.copy(isDone = true, error = err.message ?: "Extraction failed") }
                toast(err.message ?: "Extraction failed")
            }
        }
    }

    fun createZip(
        items: List<FileItem>,
        outputName: String,
        level: CompressionLevel,
        password: String?,
        splitSizeMb: Long
    ) {
        val dir = _ui.value.activeTab?.path ?: return
        val cleanName = if (outputName.lowercase().endsWith(".zip")) outputName else "$outputName.zip"
        val outputPath = "$dir/$cleanName"
        val taskId = UUID.randomUUID().toString()
        _ui.update { it.copy(tasks = listOf(FileOpTask(taskId, "Compressing $cleanName", "Preparing…")) + it.tasks) }
        viewModelScope.launch {
            FileOpsService.startTask(getApplication(), "Compressing", cleanName)
            val res = archiveEngine.createZipArchive(
                sources = items.map { File(it.path) },
                outputZipPath = outputPath,
                compressionLevel = level,
                password = password?.takeIf { it.isNotEmpty() },
                splitSizeBytes = splitSizeMb * 1024L * 1024L
            ) { frac, name ->
                updateTask(taskId) { it.copy(progress = frac, subtitle = name) }
                FileOpsService.updateStatus(getApplication(), "Compressing $cleanName", name, (frac * 100).toInt(), false)
            }
            FileOpsService.stopTask(getApplication())
            res.onSuccess {
                updateTask(taskId) { it.copy(progress = 1f, isDone = true, subtitle = "Saved $cleanName") }
                clearSelection()
                loadActiveTab()
                toast("Created $cleanName")
            }.onFailure { err ->
                updateTask(taskId) { it.copy(isDone = true, error = err.message) }
                toast(err.message ?: "Compression failed")
            }
        }
    }

    // Batch rename
    fun applyBatchRename(previews: List<RenamePreview>) {
        viewModelScope.launch {
            smartTools.applyBatchRename(previews).onSuccess { count ->
                clearSelection()
                loadActiveTab()
                toast("Renamed $count file(s)")
            }
        }
    }

    // Smart Tools
    fun runStorageAnalyzer() {
        viewModelScope.launch {
            _ui.update { it.copy(storageBreakdown = it.storageBreakdown.copy(isScanning = true, scannedCount = 0)) }
            val result = smartTools.analyzeStorage(repo.internalRoot) { count ->
                _ui.update { it.copy(storageBreakdown = it.storageBreakdown.copy(scannedCount = count)) }
            }
            _ui.update { it.copy(storageBreakdown = result) }
        }
    }

    fun runDuplicateFinder() {
        if (_ui.value.isScanningDuplicates) return
        viewModelScope.launch {
            _ui.update { it.copy(isScanningDuplicates = true, duplicateStatus = "Starting 3-stage SHA-256 scan…") }
            val groups = smartTools.scanDuplicates(repo.internalRoot) { stage, done, total ->
                _ui.update { it.copy(duplicateStatus = if (total > 0) "$stage ($done/$total)" else stage) }
            }
            _ui.update {
                it.copy(
                    isScanningDuplicates = false,
                    duplicateGroups = groups,
                    duplicateStatus = if (groups.isEmpty()) "No duplicates found" else "${groups.size} duplicate group(s)"
                )
            }
        }
    }

    fun deleteDuplicateFiles(items: List<FileItem>) {
        viewModelScope.launch {
            repo.deletePermanently(items).onSuccess { count ->
                toast("Cleaned $count duplicate(s)")
                runDuplicateFinder()
                refreshVolumes()
            }
        }
    }

    fun previewDownloadsOrganizer() {
        viewModelScope.launch {
            val dl = File(repo.internalRoot, "Download").absolutePath
            val plan = smartTools.previewDownloadsOrganizer(dl)
            _ui.update { it.copy(organizerPlan = plan) }
            if (plan.isEmpty()) toast("Downloads folder is already organized!")
        }
    }

    fun executeDownloadsOrganizer() {
        val plan = _ui.value.organizerPlan
        if (plan.isEmpty()) return
        viewModelScope.launch {
            smartTools.executeDownloadsOrganizer(plan).onSuccess { batch ->
                _ui.update { it.copy(organizerPlan = emptyList(), canUndoOrganizer = true) }
                loadActiveTab()
                toast("Organized ${batch.moves.size} file(s)")
            }
        }
    }

    fun undoDownloadsOrganizer() {
        viewModelScope.launch {
            smartTools.undoLastOrganizerBatch().onSuccess { count ->
                _ui.update { it.copy(canUndoOrganizer = false) }
                loadActiveTab()
                toast("Undid $count move(s)")
            }
        }
    }

    // Search
    fun runDeepSearch(filter: SearchFilter) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _ui.update { it.copy(isSearching = true) }
            val root = _ui.value.activeTab?.path ?: repo.internalRoot
            val results = repo.deepSearch(root, filter)
            _ui.update { it.copy(searchResults = results, isSearching = false) }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _ui.update { it.copy(searchResults = emptyList(), isSearching = false) }
    }

    // Installed Apps Hub
    fun loadInstalledApps(includeSystem: Boolean = _ui.value.showSystemApps) {
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingApps = true, showSystemApps = includeSystem) }
            val apps = apkManager.listInstalledApps(includeSystem)
            _ui.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun backupApps(apps: List<InstalledAppInfo>) {
        viewModelScope.launch {
            apkManager.backupApps(apps).onSuccess { dir ->
                toast("Backed up ${apps.size} app(s) to $dir")
            }.onFailure { toast(it.message ?: "Backup failed") }
        }
    }

    // Vault
    fun setVaultPin(pin: String) {
        prefs.setVaultPin(pin)
        _ui.update { it.copy(hasVaultPin = true, isVaultUnlocked = true) }
    }

    fun unlockVaultWithPin(pin: String): Boolean {
        val ok = prefs.verifyVaultPin(pin)
        if (ok) _ui.update { it.copy(isVaultUnlocked = true, vaultEntries = prefs.loadVaultEntries()) }
        return ok
    }

    fun unlockVaultBiometric() {
        _ui.update { it.copy(isVaultUnlocked = true, vaultEntries = prefs.loadVaultEntries()) }
    }

    fun lockVault() {
        _ui.update { it.copy(isVaultUnlocked = false) }
    }

    fun moveItemsToVault(items: List<FileItem>) {
        viewModelScope.launch {
            vaultManager.lockFilesIntoVault(items).onSuccess { added ->
                _ui.update { it.copy(vaultEntries = prefs.loadVaultEntries(), selectedPaths = emptySet()) }
                loadActiveTab()
                toast("Encrypted ${added.size} file(s) in Vault")
            }.onFailure { toast(it.message ?: "Vault encryption failed") }
        }
    }

    fun restoreVaultEntry(entry: VaultEntry) {
        viewModelScope.launch {
            vaultManager.restoreEntry(entry).onSuccess {
                _ui.update { it.copy(vaultEntries = prefs.loadVaultEntries()) }
                loadActiveTab()
                toast("Restored ${entry.originalName}")
            }
        }
    }

    fun deleteVaultEntry(entry: VaultEntry) {
        viewModelScope.launch {
            vaultManager.deleteEntryPermanently(entry).onSuccess {
                _ui.update { it.copy(vaultEntries = prefs.loadVaultEntries()) }
                toast("Removed from Vault")
            }
        }
    }

    // OmniDrop
    fun startOmniDrop(pin: String) {
        prefs.omniDropPin = pin
        _ui.update { it.copy(omniDropPin = pin) }
        val root = _ui.value.activeTab?.path?.takeIf { File(it).isDirectory } ?: repo.internalRoot
        omniDropServer.start(root, pin).onSuccess { url ->
            FileOpsService.startTask(getApplication(), "OmniDrop Running", url)
            toast("OmniDrop active at $url")
        }.onFailure { toast(it.message ?: "Failed to start OmniDrop") }
    }

    fun stopOmniDrop() {
        omniDropServer.stop()
        FileOpsService.stopTask(getApplication())
    }

    // Auto-Updater
    fun checkForUpdatesSilently() {
        if (autoUpdater.currentRepo().isBlank()) return
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            _ui.update { it.copy(isCheckingUpdate = true, updateStatusMessage = "Checking GitHub Releases…") }
            autoUpdater.checkForUpdate().onSuccess { info ->
                val msg = when {
                    info == null -> "Set owner/repo or push to GitHub to enable auto-updates"
                    info.isNewer -> "Update available: v${info.versionName}"
                    else -> "Up to date (v${info.versionName})"
                }
                _ui.update { it.copy(updateInfo = info, isCheckingUpdate = false, updateStatusMessage = msg) }
                if (manual && info != null && info.isNewer) toast(msg)
            }.onFailure { err ->
                _ui.update { it.copy(isCheckingUpdate = false, updateStatusMessage = err.message ?: "Check failed") }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _ui.value.updateInfo ?: return
        if (!apkManager.canInstallPackages()) {
            apkManager.openInstallPermissionSettings()
            toast("Grant 'Install unknown apps' to update")
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isDownloadingUpdate = true, updateDownloadProgress = 0f, updateStatusMessage = "Downloading ${info.apkName}…") }
            autoUpdater.downloadUpdate(info) { frac, _, _ ->
                _ui.update { it.copy(updateDownloadProgress = frac) }
            }.onSuccess { file ->
                _ui.update { it.copy(isDownloadingUpdate = false, updateStatusMessage = "Installing…") }
                autoUpdater.launchApkInstaller(file)
            }.onFailure { err ->
                _ui.update { it.copy(isDownloadingUpdate = false, updateStatusMessage = err.message ?: "Download failed") }
            }
        }
    }

    // Settings mutations
    fun setAccent(accent: OmniAccent) {
        prefs.accent = accent
        _ui.update { it.copy(accent = accent) }
    }

    fun setPureOledBlack(enabled: Boolean) {
        prefs.pureOledBlack = enabled
        _ui.update { it.copy(pureOledBlack = enabled) }
    }

    fun setUseLightMode(enabled: Boolean) {
        prefs.useLightMode = enabled
        _ui.update { it.copy(useLightMode = enabled) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.useDynamicColor = enabled
        _ui.update { it.copy(useDynamicColor = enabled) }
    }

    fun openCreatedPdf() {
        val path = _ui.value.lastCreatedPdfPath ?: return
        _ui.update { it.copy(lastCreatedPdfPath = null) }
        navigate(AppDestination.PdfViewer(path, File(path).name))
    }

    fun createPhotosPdf(
        imagePaths: List<String>,
        rawFileName: String,
        onComplete: (Result<File>) -> Unit = {}
    ) {
        if (imagePaths.isEmpty()) {
            toast("Select at least 1 image")
            return
        }
        viewModelScope.launch {
            val outDir = File(repo.internalRoot, "Documents/OmniFiles_PDF").apply { mkdirs() }
            val fileName = PdfAndCompressHelper.sanitizePdfFileName(rawFileName)
            val target = File(outDir, fileName)
            val res = pdfStudioEngine.imagesToPdf(
                imagePaths = imagePaths,
                outputPath = target.absolutePath,
                fit = com.example.data.engines.PdfPageFit.A4,
                filter = com.example.data.engines.ScanFilter.ORIGINAL
            )
            res.onSuccess { pdfFile ->
                _ui.update {
                    it.copy(
                        lastCreatedPdfPath = pdfFile.absolutePath,
                        snackbarMessage = "Saved ${pdfFile.name} to Documents/OmniFiles_PDF"
                    )
                }
                refreshHomeDashboard()
                loadActiveTab()
            }.onFailure { err ->
                toast("PDF failed: ${err.message ?: "error"}")
            }
            onComplete(res)
        }
    }

    fun quickCompressImages(
        imagePaths: List<String>,
        preset: CompressionPreset,
        replaceOriginal: Boolean = false,
        onComplete: (Result<com.example.data.engines.BatchCompressResult>) -> Unit = {}
    ) {
        if (imagePaths.isEmpty()) {
            toast("Select at least 1 image")
            return
        }
        viewModelScope.launch {
            val cap = when (preset) {
                CompressionPreset.HIGH_QUALITY -> com.example.data.engines.ResolutionCap.P1080
                CompressionPreset.BALANCED -> com.example.data.engines.ResolutionCap.P720
                CompressionPreset.SMALL_SIZE -> com.example.data.engines.ResolutionCap.P720
            }
            val firstParent = File(imagePaths.first()).parentFile ?: File(repo.internalRoot, "Pictures")
            val outDir = if (replaceOriginal) {
                File(firstParent, ".omnifiles_cmp_tmp").apply { mkdirs() }
            } else {
                File(firstParent, "OmniFiles_Compressed").apply { mkdirs() }
            }
            val res = exifEngine.batchCompress(
                paths = imagePaths,
                format = com.example.data.engines.TargetImageFormat.JPEG,
                quality = preset.quality,
                cap = cap,
                outputDir = outDir
            )
            res.onSuccess { r ->
                if (replaceOriginal) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        imagePaths.forEach { p ->
                            val src = File(p)
                            val candidate = File(outDir, "${src.nameWithoutExtension}.jpg")
                            if (candidate.exists() && candidate.length() > 0L) {
                                val dest = if (src.extension.lowercase() in setOf("jpg", "jpeg")) src
                                else File(src.parentFile, "${src.nameWithoutExtension}.jpg")
                                if (candidate.copyTo(dest, overwrite = true).exists()) {
                                    if (dest.absolutePath != src.absolutePath) src.delete()
                                }
                                candidate.delete()
                            }
                        }
                        outDir.delete()
                    }
                }
                toast("Compressed ${r.processedCount} photo(s) · saved ${com.example.utils.FormatUtils.formatSize(r.savedBytes)}")
                refreshHomeDashboard()
                loadActiveTab()
            }.onFailure { err ->
                if (replaceOriginal) outDir.deleteRecursively()
                toast("Compression failed: ${err.message ?: "error"}")
            }
            onComplete(res)
        }
    }

    fun setShowHidden(show: Boolean) {
        prefs.showHiddenFiles = show
        _ui.update { it.copy(showHiddenFiles = show) }
        loadActiveTab()
        if (_ui.value.dualPaneEnabled) loadSecondaryPane()
    }

    fun setUseTrash(use: Boolean) {
        prefs.useTrashOnDelete = use
        _ui.update { it.copy(useTrashOnDelete = use) }
    }

    fun setViewMode(mode: ViewMode) {
        prefs.viewMode = mode
        _ui.update { it.copy(viewMode = mode) }
    }

    fun setListDensity(density: ListDensity) {
        prefs.listDensity = density
        _ui.update { it.copy(listDensity = density) }
    }

    fun setSwipeActionsEnabled(enabled: Boolean) {
        prefs.swipeActionsEnabled = enabled
        _ui.update { it.copy(swipeActionsEnabled = enabled) }
    }

    fun setSortOption(option: SortOption) {
        prefs.sortOption = option
        _ui.update { it.copy(sortOption = option) }
        loadActiveTab()
        if (_ui.value.dualPaneEnabled) loadSecondaryPane()
    }

    fun setGithubRepoOverride(repoStr: String) {
        prefs.githubRepoOverride = repoStr
        _ui.update { it.copy(githubRepoOverride = repoStr.trim()) }
    }

    fun shareFiles(items: List<FileItem>) {
        val ctx = getApplication<Application>()
        runCatching {
            val uris = ArrayList(items.mapNotNull { item ->
                val f = File(item.path)
                if (f.exists() && f.isFile) {
                    FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                } else null
            })
            if (uris.isEmpty()) return
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(Intent.createChooser(intent, "Share via").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { toast("Unable to share") }
    }

    fun openAllFilesPermissionSettings() {
        val ctx = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${ctx.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { ctx.startActivity(intent) }.onFailure {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun toast(msg: String) {
        _ui.update { it.copy(snackbarMessage = msg) }
    }

    // Smart Discovery, Treemap & File Shelf
    fun addToShelf(items: List<FileItem>) {
        fileShelf.addItems(items)
        _ui.update { it.copy(selectedPaths = emptySet()) }
        toast("Added ${items.size} item(s) to File Shelf")
    }

    fun executeShelfCopyOrMove(isMove: Boolean) {
        val items = fileShelf.state.value.items
        val dest = _ui.value.activeTab?.path ?: return
        if (items.isEmpty()) return
        enqueueCopyOrMove(items, dest, isMove)
        if (isMove) fileShelf.clear() else fileShelf.collapse()
    }

    fun scanTreemap(path: String = _ui.value.treemapRootPath.ifBlank { repo.internalRoot }) {
        viewModelScope.launch {
            val nodes = smartDiscoveryEngine.scanTreemapChildren(path)
            _ui.update { it.copy(treemapNodes = nodes, treemapRootPath = path) }
        }
    }

    fun scanRecentTimeline() {
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingRecent = true) }
            val timeline = smartDiscoveryEngine.scanRecentTimeline(repo.internalRoot)
            _ui.update { it.copy(recentTimeline = timeline, isLoadingRecent = false) }
        }
    }

    fun scanGhostJunk() {
        viewModelScope.launch {
            _ui.update { it.copy(isScanningGhostJunk = true) }
            val report = smartDiscoveryEngine.scanGhostJunk(repo.internalRoot)
            _ui.update { it.copy(ghostJunk = report, isScanningGhostJunk = false) }
        }
    }

    fun cleanGhostJunkFiles(files: List<FileItem>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            repo.deletePermanently(files).onSuccess { count ->
                toast("Cleaned $count junk file(s)")
                scanGhostJunk()
                refreshVolumes()
            }
        }
    }

    fun refreshHomeDashboard() {
        if (_ui.value.isLoadingHomeStats) return
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingHomeStats = true) }
            val root = repo.internalRoot
            val stats = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val counts = mutableMapOf<FileCategory, Pair<Int, Long>>()
                val recents = mutableListOf<FileItem>()
                val dlDir = File(root, "Download")
                var dlCount = 0
                var dlSize = 0L
                val stack = ArrayDeque<File>()
                val rootFile = File(root)
                if (rootFile.exists()) {
                    stack.add(rootFile)
                    var visited = 0
                    while (stack.isNotEmpty() && visited < 12_000) {
                        val cur = stack.removeLast()
                        val files = cur.listFiles() ?: continue
                        for (f in files) {
                            if (f.name == ".OmniTrash" || f.name.startsWith(".")) continue
                            if (f.isDirectory) {
                                if (f.name != "obb" && f.name != "data") stack.add(f)
                            } else {
                                visited++
                                val cat = FileItem.categorize(f.name, false)
                                val len = f.length()
                                val prev = counts[cat] ?: (0 to 0L)
                                counts[cat] = (prev.first + 1) to (prev.second + len)
                                if (f.parentFile?.absolutePath == dlDir.absolutePath) {
                                    dlCount++
                                    dlSize += len
                                }
                                if (recents.size < 400 || f.lastModified() > (recents.lastOrNull()?.lastModified ?: 0L)) {
                                    recents.add(
                                        FileItem(
                                            path = f.absolutePath,
                                            name = f.name,
                                            isDirectory = false,
                                            size = len,
                                            lastModified = f.lastModified(),
                                            extension = f.extension.lowercase(),
                                            category = cat
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                Triple(counts, dlCount to dlSize, recents.sortedByDescending { it.lastModified }.take(18))
            }
            _ui.update {
                it.copy(
                    homeCategoryCounts = stats.first,
                    downloadsCountSize = stats.second,
                    homeRecentFiles = stats.third,
                    isLoadingHomeStats = false
                )
            }
        }
    }

    fun scanSocialMedia() {
        if (_ui.value.isScanningSocial) return
        viewModelScope.launch {
            _ui.update { it.copy(isScanningSocial = true) }
            val report = socialCleanerEngine.scan(repo.internalRoot)
            _ui.update { it.copy(socialCleanerReport = report, isScanningSocial = false) }
        }
    }

    fun loadCategoryItems(categoryKey: String) {
        viewModelScope.launch {
            _ui.update { it.copy(isLoadingCategory = true, categoryItems = emptyList()) }
            val root = repo.internalRoot
            val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (categoryKey == "RECENT") {
                    smartDiscoveryEngine.scanRecentTimeline(root, limit = 120).let { it.today + it.yesterday + it.thisWeek }
                } else {
                    val targetCat = runCatching { FileCategory.valueOf(categoryKey) }.getOrNull()
                    val found = mutableListOf<FileItem>()
                    val stack = ArrayDeque<File>()
                    val rootFile = File(root)
                    if (rootFile.exists() && targetCat != null) {
                        stack.add(rootFile)
                        var visited = 0
                        while (stack.isNotEmpty() && visited < 12_000 && found.size < 250) {
                            val cur = stack.removeLast()
                            val files = cur.listFiles() ?: continue
                            for (f in files) {
                                if (f.name == ".OmniTrash" || f.name.startsWith(".")) continue
                                if (f.isDirectory) {
                                    if (f.name != "obb" && f.name != "data") stack.add(f)
                                } else {
                                    visited++
                                    val cat = FileItem.categorize(f.name, false)
                                    val matches = if (targetCat == FileCategory.DOCUMENT) {
                                        cat == FileCategory.DOCUMENT || cat == FileCategory.PDF || cat == FileCategory.CODE
                                    } else cat == targetCat
                                    if (matches) {
                                        found.add(
                                            FileItem(
                                                path = f.absolutePath,
                                                name = f.name,
                                                isDirectory = false,
                                                size = f.length(),
                                                lastModified = f.lastModified(),
                                                extension = f.extension.lowercase(),
                                                category = cat
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    found.sortedByDescending { it.lastModified }
                }
            }
            _ui.update { it.copy(categoryItems = items, isLoadingCategory = false) }
        }
    }

    fun clearSnackbar() {
        _ui.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        omniDropServer.stop()
        super.onCleared()
    }
}
