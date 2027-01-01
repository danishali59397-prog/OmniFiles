package com.example.ui.screens

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.files.ExplorerTabManager
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.utils.PathUtils

@Composable
fun HomeExplorerScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onRequestRuntimePermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    var showNewFolder by remember { mutableStateOf(false) }
    var showNewFile by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<FileItem?>(null) }
    var confirmDeleteTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<FileItem?>(null) }
    var extractTarget by remember { mutableStateOf<FileItem?>(null) }
    var showCreateArchive by remember { mutableStateOf(false) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showPhotosToPdf by remember { mutableStateOf(false) }
    var showCompressPhotos by remember { mutableStateOf(false) }
    var archivePassPrompt by remember { mutableStateOf<String?>(null) }
    var manualSelectionMode by remember { mutableStateOf(false) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var pendingConsentPaths by remember { mutableStateOf<List<String>>(emptyList()) }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val ok = res.resultCode == Activity.RESULT_OK
        vm.notifyMediaStoreDeleteCompleted(pendingConsentPaths, ok)
        if (ok) manualSelectionMode = false
        pendingConsentPaths = emptyList()
    }

    val activeTab = state.activeTab
    val activeTasksCount = state.tasks.count { !it.isDone }
    val folderKey = activeTab?.let { if (it.archiveFile != null) "${it.archiveFile}::${it.archiveInnerPath}" else it.path }.orEmpty()
    val useCompactRows = state.listDensity == ListDensity.COMPACT || state.viewMode == ViewMode.COMPACT
    val isInSelectionMode = manualSelectionMode || state.isSelectionMode
    val visiblePaths = remember(state.currentItems) { state.currentItems.map { it.path } }
    val selectedItems = remember(state.selectedPaths, state.currentItems) {
        state.currentItems.filter { it.path in state.selectedPaths }
    }
    val selectedBytes = remember(selectedItems) { selectedItems.sumOf { it.size.coerceAtLeast(0L) } }
    val selectedImages = remember(selectedItems) { selectedItems.filter { it.category == FileCategory.IMAGE } }
    val allVisibleSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedPaths }

    val hasLocalOverlay = showNewFolder || showNewFile || showSearch || showQueue ||
        actionTarget != null || confirmDeleteTarget != null || confirmBulkDelete ||
        renameTarget != null || detailsTarget != null || extractTarget != null ||
        showCreateArchive || showBatchRename || showPhotosToPdf || showCompressPhotos ||
        archivePassPrompt != null || manualSelectionMode || state.isSelectionMode

    BackHandler(enabled = hasLocalOverlay) {
        when {
            confirmBulkDelete -> confirmBulkDelete = false
            showPhotosToPdf -> showPhotosToPdf = false
            showCompressPhotos -> showCompressPhotos = false
            confirmDeleteTarget != null -> confirmDeleteTarget = null
            actionTarget != null -> actionTarget = null
            renameTarget != null -> renameTarget = null
            detailsTarget != null -> detailsTarget = null
            extractTarget != null -> extractTarget = null
            archivePassPrompt != null -> archivePassPrompt = null
            showSearch -> { showSearch = false; vm.setSearchBarOpen(false); vm.clearSearch() }
            showNewFolder -> showNewFolder = false
            showNewFile -> showNewFile = false
            showCreateArchive -> showCreateArchive = false
            showBatchRename -> showBatchRename = false
            showQueue -> showQueue = false
            manualSelectionMode || state.isSelectionMode -> {
                manualSelectionMode = false
                vm.clearSelection()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Dynamic Contextual Selection Top Bar OR Clean Single-Row Top Bar
        if (isInSelectionMode) {
            ContextualSelectionTopBar(
                selectedCount = state.selectedPaths.size,
                allSelected = allVisibleSelected,
                onExit = {
                    manualSelectionMode = false
                    vm.clearSelection()
                },
                onToggleSelectAll = { vm.toggleSelectAll() }
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Files",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                if (activeTasksCount > 0) {
                    IconButton(onClick = { showQueue = true }) {
                        BadgedBox(badge = { Badge { Text("$activeTasksCount") } }) {
                            Icon(Icons.Rounded.Sync, contentDescription = "Active transfers", tint = accent)
                        }
                    }
                }
                IconButton(
                    onClick = { showSearch = true; vm.setSearchBarOpen(true) },
                    modifier = Modifier.testTag("search_button")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search files")
                }
                if (state.currentItems.isNotEmpty()) {
                    IconButton(
                        onClick = { manualSelectionMode = true },
                        modifier = Modifier.testTag("explorer_enter_select")
                    ) {
                        Icon(Icons.Rounded.Checklist, contentDescription = "Select files", tint = accent)
                    }
                }
                IconButton(
                    onClick = {
                        val next = if (state.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID
                        vm.setViewMode(next)
                    },
                    modifier = Modifier.testTag("view_mode_button")
                ) {
                    Icon(
                        imageVector = if (state.viewMode == ViewMode.GRID) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                        contentDescription = "Toggle List or Grid view"
                    )
                }
                Box {
                    IconButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        SortOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = { Text(opt.label) },
                                leadingIcon = {
                                    if (state.sortOption == opt) Icon(Icons.Rounded.Check, contentDescription = null, tint = accent)
                                },
                                onClick = {
                                    vm.setSortOption(opt)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { vm.navigate(AppDestination.Settings) },
                    modifier = Modifier.testTag("files_settings_button")
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }
        }

        // Storage Permission Banner
        if (!state.hasStoragePermission) {
            StoragePermissionBanner(
                onGrantAllFiles = { vm.openAllFilesPermissionSettings() },
                onGrantRuntime = onRequestRuntimePermission
            )
        }

        // Chrome-Style Multi-Tab Folder Strip (up to 5 tabs)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.tabs.forEachIndexed { idx, tab ->
                val active = idx == state.activeTabIndex
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (active) accent.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.surfaceContainer
                        )
                        .border(
                            1.dp,
                            if (active) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { vm.selectTab(idx) }
                        .padding(start = 12.dp, end = if (state.tabs.size > 1) 2.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (tab.archiveFile != null) Icons.Rounded.FolderZip else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 110.dp)
                    )
                    if (state.tabs.size > 1) {
                        IconButton(onClick = { vm.closeTab(idx) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close tab", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
            if (ExplorerTabManager.canAddTab(state.tabs)) {
                FilledTonalIconButton(
                    onClick = { vm.addNewTab() },
                    modifier = Modifier.testTag("explorer_add_tab_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "New tab")
                }
            }
        }

        // Clean Breadcrumb Path Bar
        if (activeTab != null) {
            BreadcrumbBar(
                tab = activeTab,
                internalRoot = vm.repo.internalRoot,
                isBookmarked = state.bookmarks.any { it.path == activeTab.path },
                onBack = { vm.navigateUpInActiveTab() },
                onJump = { vm.openDirectory(it) },
                onJumpArchive = { arch, inner -> vm.openArchive(arch, inner) },
                onToggleBookmark = { vm.toggleBookmarkCurrent() }
            )
        }

        // Persistent Lightweight Clipboard Bar (Copy / Move -> switch tab -> Paste Here)
        state.clipboard?.let { clip ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (clip.isCut) Icons.AutoMirrored.Rounded.DriveFileMove else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${clip.items.size} item(s) to ${if (clip.isCut) "move" else "copy"}",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.clearClipboard() }) { Text("Cancel") }
                Button(onClick = { vm.pasteClipboard() }) {
                    Text(if (clip.isCut) "Move Here" else "Paste Here")
                }
            }
        }

        // Main File List / Grid Area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            PaneListContent(
                folderKey = folderKey,
                savedScrollIndex = state.folderScrollPositions[folderKey] ?: 0,
                onSaveScroll = { k, idx -> vm.saveFolderScrollPosition(k, idx) },
                items = state.currentItems,
                selectedPaths = state.selectedPaths,
                selectionMode = isInSelectionMode,
                isLoading = state.isLoadingDir,
                error = state.dirError,
                viewMode = state.viewMode,
                isCompact = useCompactRows,
                swipeEnabled = state.swipeActionsEnabled && !isInSelectionMode,
                thumbnailLoader = vm.thumbnailLoader,
                onItemClick = { item ->
                    if (isInSelectionMode) vm.toggleSelect(item.path) else vm.onItemClick(item)
                },
                onItemLongClick = {
                    if (state.isSelectionMode && state.lastSelectedAnchor != null) vm.rangeSelectTo(it.path)
                    else vm.toggleSelect(it.path)
                },
                onSwipeDelete = { confirmDeleteTarget = it },
                onMoreClick = { actionTarget = it },
                onUnlockArchive = { archivePassPrompt = activeTab?.archiveFile }
            )

            // Floating Bottom Bulk Action Bar (`Copy`, `Move`, `ZIP`, `Share`, `Delete` + `Make PDF`, `Compress`, `Rename`)
            BulkSelectionBottomBar(
                visible = isInSelectionMode,
                selectedCount = selectedItems.size,
                totalBytes = selectedBytes,
                onDelete = { confirmBulkDelete = true },
                onShare = { vm.shareFiles(selectedItems) },
                onCopy = {
                    vm.copyToClipboard(selectedItems, false)
                    manualSelectionMode = false
                    vm.clearSelection()
                },
                onMove = {
                    vm.copyToClipboard(selectedItems, true)
                    manualSelectionMode = false
                    vm.clearSelection()
                },
                onZip = { showCreateArchive = true },
                onRename = if (selectedItems.size >= 2) ({ showBatchRename = true }) else null,
                onMakePdf = if (selectedImages.isNotEmpty()) ({ showPhotosToPdf = true }) else null,
                onCompressPhotos = if (selectedImages.isNotEmpty()) ({ showCompressPhotos = true }) else null,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // FAB for New Folder / New File
            if (activeTab?.archiveFile == null && !isInSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    FloatingActionButton(
                        onClick = { showCreateMenu = true },
                        containerColor = accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("create_fab")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create")
                    }
                    DropdownMenu(expanded = showCreateMenu, onDismissRequest = { showCreateMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                            onClick = { showCreateMenu = false; showNewFolder = true }
                        )
                        DropdownMenuItem(
                            text = { Text("New File") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null) },
                            onClick = { showCreateMenu = false; showNewFile = true }
                        )
                    }
                }
            }
        }
    }

    // Crisp, Uncluttered Context Menu (`Open`, `Rename`, `Copy`, `Move`, `Compress (ZIP)`, `Share`, `Details`, `Delete`)
    actionTarget?.let { item ->
        if (item.isInsideArchive && item.archivePath != null && item.entryPath != null) {
            AlertDialog(
                onDismissRequest = { actionTarget = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    MenuActionRow(Icons.Rounded.Unarchive, "Extract Here") {
                        val dest = java.io.File(item.archivePath).parentFile?.absolutePath ?: vm.repo.internalRoot
                        vm.extractArchiveTo(item.archivePath, dest, setOf(item.entryPath))
                        actionTarget = null
                    }
                },
                confirmButton = { TextButton(onClick = { actionTarget = null }) { Text("Close") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { actionTarget = null },
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        MenuActionRow(Icons.AutoMirrored.Rounded.OpenInNew, "Open") {
                            vm.onItemClick(item); actionTarget = null
                        }
                        if (item.isArchiveFile) {
                            MenuActionRow(Icons.Rounded.Unarchive, "Extract…") {
                                extractTarget = item; actionTarget = null
                            }
                        }
                        MenuActionRow(Icons.Rounded.DriveFileRenameOutline, "Rename") {
                            renameTarget = item; actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.ContentCopy, "Copy") {
                            vm.copyToClipboard(listOf(item), false); actionTarget = null
                        }
                        MenuActionRow(Icons.AutoMirrored.Rounded.DriveFileMove, "Move") {
                            vm.copyToClipboard(listOf(item), true); actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.FolderZip, "Compress (ZIP)") {
                            vm.toggleSelect(item.path); showCreateArchive = true; actionTarget = null
                        }
                        if (!item.isDirectory) {
                            MenuActionRow(Icons.Rounded.Share, "Share") {
                                vm.shareFiles(listOf(item)); actionTarget = null
                            }
                        }
                        MenuActionRow(Icons.Rounded.Info, "Details") {
                            detailsTarget = item; actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.DeleteOutline, "Delete", tint = errorColor) {
                            vm.deleteItems(listOf(item)); actionTarget = null
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { actionTarget = null }) { Text("Close") } }
            )
        }
    }

    if (showNewFolder) {
        TextInputDialog("New Folder", placeholder = "Folder name", confirmLabel = "Create",
            onDismiss = { showNewFolder = false },
            onConfirm = { vm.createFolder(it); showNewFolder = false })
    }
    if (showNewFile) {
        TextInputDialog("New File", placeholder = "notes.txt", confirmLabel = "Create",
            onDismiss = { showNewFile = false },
            onConfirm = { vm.createFile(it); showNewFile = false })
    }
    renameTarget?.let { item ->
        TextInputDialog("Rename", initialValue = item.name, confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { vm.renameItem(item, it); renameTarget = null })
    }
    detailsTarget?.let { item ->
        FileDetailsDialog(item) { detailsTarget = null }
    }
    extractTarget?.let { item ->
        val defaultDest = java.io.File(item.path).parentFile?.absolutePath ?: vm.repo.internalRoot
        ExtractArchiveDialog(item.name, defaultDest, onDismiss = { extractTarget = null }) { dest, pass ->
            vm.extractArchiveTo(item.path, dest, null, pass)
            extractTarget = null
        }
    }
    if (showCreateArchive) {
        val selected = vm.getSelectedItems()
        val defaultName = if (selected.size == 1) "${selected.first().name.substringBeforeLast('.')}.zip" else "archive.zip"
        CreateArchiveDialog(defaultName, onDismiss = { showCreateArchive = false }) { name, level, pass, split ->
            vm.createZip(selected, name, level, pass, split)
            showCreateArchive = false
            manualSelectionMode = false
        }
    }
    if (showBatchRename) {
        BatchRenameDialog(selectedItems, onDismiss = { showBatchRename = false }) { previews ->
            vm.applyBatchRename(previews)
            showBatchRename = false
            manualSelectionMode = false
        }
    }
    if (showPhotosToPdf) {
        PhotosToPdfDialog(
            imageCount = selectedImages.size,
            onDismiss = { showPhotosToPdf = false },
            onCreate = { fileName ->
                val paths = selectedImages.map { it.path }
                showPhotosToPdf = false
                manualSelectionMode = false
                vm.clearSelection()
                vm.createPhotosPdf(paths, fileName)
            }
        )
    }
    if (showCompressPhotos) {
        val imgBytes = selectedImages.sumOf { it.size.coerceAtLeast(0L) }
        QuickCompressPhotosDialog(
            imageCount = selectedImages.size,
            totalBytes = imgBytes,
            onDismiss = { showCompressPhotos = false },
            onCompress = { preset, replace ->
                val paths = selectedImages.map { it.path }
                showCompressPhotos = false
                manualSelectionMode = false
                vm.clearSelection()
                vm.quickCompressImages(paths, preset, replace)
            }
        )
    }
    archivePassPrompt?.let { arch ->
        TextInputDialog("Archive Password", placeholder = "Enter password", confirmLabel = "Unlock",
            onDismiss = { archivePassPrompt = null },
            onConfirm = { pw -> vm.openArchive(arch, "", pw); archivePassPrompt = null })
    }
    if (confirmBulkDelete) {
        BulkDeleteConfirmDialog(
            count = selectedItems.size,
            totalBytes = selectedBytes,
            onConfirm = {
                val targets = selectedItems
                confirmBulkDelete = false
                vm.bulkDeleteFiles(targets) { result ->
                    if (result.needsMediaStoreConsentUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val req = MediaStore.createDeleteRequest(context.contentResolver, result.needsMediaStoreConsentUris)
                        pendingConsentPaths = targets.map { it.path }
                        deleteConsentLauncher.launch(IntentSenderRequest.Builder(req.intentSender).build())
                    } else {
                        manualSelectionMode = false
                    }
                }
            },
            onDismiss = { confirmBulkDelete = false }
        )
    }
    confirmDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Move to Trash?") },
            text = { Text("Move \"${target.name}\" to Trash? You can undo or restore it for 30 days.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = errorColor),
                    onClick = {
                        vm.deleteItems(listOf(target))
                        confirmDeleteTarget = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteTarget = null }) { Text("Cancel") } }
        )
    }
    if (showSearch) {
        DeepSearchDialog(
            results = state.searchResults,
            isSearching = state.isSearching,
            thumbnailLoader = vm.thumbnailLoader,
            onSearch = { vm.runDeepSearch(it) },
            onOpenItem = { vm.onItemClick(it) },
            onDismiss = { showSearch = false; vm.setSearchBarOpen(false); vm.clearSearch() }
        )
    }
    if (showQueue) {
        OperationQueueDialog(
            tasks = state.tasks,
            onCancel = { vm.cancelTask(it) },
            onClearDone = { vm.clearCompletedTasks() },
            onDismiss = { showQueue = false }
        )
    }
}

@Composable
private fun StoragePermissionBanner(
    onGrantAllFiles: () -> Unit,
    onGrantRuntime: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Security, contentDescription = null, tint = accent)
            Spacer(Modifier.width(10.dp))
            Text("Enable Storage Access", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Grant access so OmniFiles can browse, compress, and manage folders on your device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) onGrantAllFiles()
            else onGrantRuntime()
        }) {
            Text("Grant Access")
        }
    }
}

@Composable
private fun BreadcrumbBar(
    tab: BrowserTab,
    internalRoot: String,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onJump: (String) -> Unit,
    onJumpArchive: (String, String) -> Unit,
    onToggleBookmark: () -> Unit
) {
    val segments = remember(tab.path, tab.archiveFile, tab.archiveInnerPath, internalRoot) {
        if (tab.archiveFile != null) {
            val archName = java.io.File(tab.archiveFile).name
            val innerParts = tab.archiveInnerPath.split('/').filter { it.isNotBlank() }
            buildList {
                add(archName to "")
                var acc = ""
                innerParts.forEach { p ->
                    acc = if (acc.isEmpty()) p else "$acc/$p"
                    add(p to acc)
                }
            }
        } else {
            PathUtils.humanBreadcrumbs(tab.path, internalRoot).map { it.label to it.targetPath }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up one folder")
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            segments.forEachIndexed { idx, (label, target) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            if (tab.archiveFile != null) onJumpArchive(tab.archiveFile, target)
                            else onJump(target)
                        }
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                )
                if (idx < segments.lastIndex) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (tab.archiveFile == null) {
            IconButton(onClick = onToggleBookmark) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "Bookmark folder",
                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PaneListContent(
    folderKey: String,
    savedScrollIndex: Int,
    onSaveScroll: (String, Int) -> Unit,
    items: List<FileItem>,
    selectedPaths: Set<String>,
    selectionMode: Boolean = false,
    isLoading: Boolean,
    error: String?,
    viewMode: ViewMode,
    isCompact: Boolean,
    swipeEnabled: Boolean,
    thumbnailLoader: com.example.data.files.ThumbnailLoader,
    onItemClick: (FileItem) -> Unit,
    onItemLongClick: (FileItem) -> Unit,
    onSwipeDelete: (FileItem) -> Unit,
    onMoreClick: (FileItem) -> Unit,
    onUnlockArchive: () -> Unit
) {
    when {
        isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        error != null -> Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onUnlockArchive) { Text("Enter Archive Password") }
        }
        items.isEmpty() -> Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text("Folder is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Tap + to create a file or folder.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        viewMode == ViewMode.GRID -> {
            val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = savedScrollIndex)
            LaunchedEffect(folderKey, items.size) {
                if (items.isNotEmpty() && savedScrollIndex in items.indices) {
                    gridState.scrollToItem(savedScrollIndex)
                }
            }
            LaunchedEffect(gridState.firstVisibleItemIndex, folderKey) {
                if (folderKey.isNotEmpty()) {
                    onSaveScroll(folderKey, gridState.firstVisibleItemIndex)
                }
            }
            val isScrolling by remember { derivedStateOf { gridState.isScrollInProgress } }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 124.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(
                    items = items,
                    key = { idx, it -> "${idx}_${it.path}" },
                    contentType = { _, it -> it.category }
                ) { _, item ->
                    FileGridCard(
                        item = item,
                        isSelected = item.path in selectedPaths,
                        selectionMode = selectionMode,
                        thumbnailLoader = thumbnailLoader,
                        isScrolling = isScrolling,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) }
                    )
                }
            }
        }
        else -> {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = savedScrollIndex)
            LaunchedEffect(folderKey, items.size) {
                if (items.isNotEmpty() && savedScrollIndex in items.indices) {
                    listState.scrollToItem(savedScrollIndex)
                }
            }
            LaunchedEffect(listState.firstVisibleItemIndex, folderKey) {
                if (folderKey.isNotEmpty()) {
                    onSaveScroll(folderKey, listState.firstVisibleItemIndex)
                }
            }
            val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 2.dp, bottom = 124.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(
                    items = items,
                    key = { idx, it -> "${idx}_${it.path}" },
                    contentType = { _, it -> it.category }
                ) { _, item ->
                    FileListRow(
                        item = item,
                        isSelected = item.path in selectedPaths,
                        selectionMode = selectionMode,
                        thumbnailLoader = thumbnailLoader,
                        isScrolling = isScrolling,
                        isCompact = isCompact,
                        swipeEnabled = swipeEnabled,
                        onSwipeDelete = { onSwipeDelete(item) },
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) },
                        onMoreClick = { onMoreClick(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}
