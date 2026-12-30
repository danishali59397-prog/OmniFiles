package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils

@Composable
fun HomeExplorerScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onRequestRuntimePermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showNewFolder by remember { mutableStateOf(false) }
    var showNewFile by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var propsTarget by remember { mutableStateOf<FileItem?>(null) }
    var extractTarget by remember { mutableStateOf<FileItem?>(null) }
    var showCreateArchive by remember { mutableStateOf(false) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var archivePassPrompt by remember { mutableStateOf<String?>(null) }

    val shelfState by vm.fileShelfState.collectAsState()
    val activeTab = state.activeTab
    val activeTasksCount = state.tasks.count { !it.isDone }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Brand & Quick Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "OmniFiles",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                state.volumes.firstOrNull()?.let { vol ->
                    Text(
                        text = "${FormatUtils.formatSize(vol.freeBytes)} free of ${FormatUtils.formatSize(vol.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (activeTasksCount > 0) {
                IconButton(onClick = { showQueue = true }) {
                    BadgedBox(badge = { Badge { Text("$activeTasksCount") } }) {
                        Icon(Icons.Rounded.Sync, contentDescription = "Queue", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            IconButton(
                onClick = { showCommandPalette = true },
                modifier = Modifier.testTag("command_palette_button")
            ) {
                Icon(Icons.Rounded.Terminal, contentDescription = "Command Palette")
            }
            IconButton(
                onClick = { showSearch = true },
                modifier = Modifier.testTag("search_button")
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Deep Search")
            }
            IconButton(onClick = { vm.toggleDualPane() }) {
                Icon(
                    imageVector = Icons.Rounded.VerticalSplit,
                    contentDescription = "Dual Pane",
                    tint = if (state.dualPaneEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { vm.setViewMode(if (state.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST) }) {
                Icon(
                    imageVector = if (state.viewMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.Rounded.ViewAgenda,
                    contentDescription = "Toggle View"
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
                                if (state.sortOption == opt) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            onClick = {
                                vm.setSortOption(opt)
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        // Storage Permission Onboarding Card
        if (!state.hasStoragePermission) {
            StoragePermissionBanner(
                onGrantAllFiles = { vm.openAllFilesPermissionSettings() },
                onGrantRuntime = onRequestRuntimePermission
            )
        }

        // Browser-Style Multi-Tab Strip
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else OledSurfaceContainer)
                        .border(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else OledOutlineVariant,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { vm.selectTab(idx) }
                        .padding(start = 12.dp, end = if (state.tabs.size > 1) 4.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (tab.archiveFile != null) Icons.Rounded.FolderZip else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (state.tabs.size > 1) {
                        IconButton(onClick = { vm.closeTab(idx) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close tab", modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }
            FilledTonalIconButton(onClick = { vm.addNewTab() }) {
                Icon(Icons.Rounded.Add, contentDescription = "New tab")
            }
        }

        // Quick Bookmarks & Volumes Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            state.volumes.forEach { vol ->
                AssistChip(
                    onClick = { vm.openDirectory(vol.path) },
                    label = { Text(if (vol.isRemovable) vol.name else "Internal") },
                    leadingIcon = {
                        Icon(
                            if (vol.isRemovable) Icons.Rounded.SdCard else Icons.Rounded.Smartphone,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
            state.bookmarks.forEach { bm ->
                AssistChip(
                    onClick = { vm.openDirectory(bm.path, bm.safUri) },
                    label = { Text(bm.name) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                )
            }
        }

        // Breadcrumb Path Bar
        if (activeTab != null) {
            BreadcrumbBar(
                tab = activeTab,
                isBookmarked = state.bookmarks.any { it.path == activeTab.path },
                onBack = { vm.navigateUpInActiveTab() },
                onJump = { vm.openDirectory(it) },
                onJumpArchive = { arch, inner -> vm.openArchive(arch, inner) },
                onToggleBookmark = { vm.toggleBookmarkCurrent() }
            )
        }

        // Multi-Select Action Bar
        if (state.isSelectionMode) {
            SelectionActionBar(
                count = state.selectedPaths.size,
                onSelectAll = { vm.selectAll() },
                onAddToShelf = { vm.addToShelf(vm.getSelectedItems()) },
                onCopy = { vm.copyToClipboard(vm.getSelectedItems(), false) },
                onCut = { vm.copyToClipboard(vm.getSelectedItems(), true) },
                onZip = { showCreateArchive = true },
                onPdfStudio = {
                    val paths = vm.getSelectedItems().filter { !it.isDirectory }.map { it.path }
                    vm.navigate(AppDestination.PdfStudio(paths))
                },
                onExif = {
                    val paths = vm.getSelectedItems().filter { it.category == FileCategory.IMAGE }.map { it.path }
                    vm.navigate(AppDestination.ExifCompressor(paths))
                },
                onCompare = {
                    val sel = vm.getSelectedItems()
                    if (sel.size == 2) {
                        if (sel.all { it.isDirectory }) {
                            vm.navigate(AppDestination.FolderSync(sel[0].path, sel[1].path))
                        } else if (sel.none { it.isDirectory }) {
                            vm.navigate(AppDestination.DiffViewer(sel[0].path, sel[1].path))
                        }
                    }
                },
                onBatchRename = { showBatchRename = true },
                onVault = { vm.moveItemsToVault(vm.getSelectedItems()) },
                onShare = { vm.shareFiles(vm.getSelectedItems()) },
                onDelete = { vm.deleteItems(vm.getSelectedItems()) },
                onClear = { vm.clearSelection() }
            )
        }

        // Floating macOS-style File Shelf Staging Tray
        FileShelfOverlay(
            shelf = shelfState,
            onToggleExpand = { vm.fileShelf.toggleExpanded() },
            onCopyHere = { vm.executeShelfCopyOrMove(isMove = false) },
            onMoveHere = { vm.executeShelfCopyOrMove(isMove = true) },
            onZipShelf = {
                val items = shelfState.items
                if (items.isNotEmpty()) {
                    vm.createZip(items, "shelf_bundle.zip", CompressionLevel.NORMAL, null, 0L)
                    vm.fileShelf.collapse()
                }
            },
            onShareAll = { vm.shareFiles(shelfState.items) },
            onClear = { vm.fileShelf.clear() }
        )

        // Clipboard Paste Banner
        state.clipboard?.let { clip ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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

        // Main File Area (Single or Split Dual-Pane)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.dualPaneEnabled) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top Pane
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        PaneListContent(
                            items = state.currentItems,
                            selectedPaths = state.selectedPaths,
                            isLoading = state.isLoadingDir,
                            error = state.dirError,
                            viewMode = ViewMode.LIST,
                            thumbnailLoader = vm.thumbnailLoader,
                            onItemClick = { vm.onItemClick(it) },
                            onItemLongClick = { vm.toggleSelect(it.path) },
                            onMoreClick = { actionTarget = it },
                            onUnlockArchive = { archivePassPrompt = activeTab?.archiveFile }
                        )
                    }
                    // Divider with instant copy/move trigger
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OledSurface)
                            .border(1.dp, OledOutlineVariant)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Pane 2: ${state.secondaryPath.substringAfterLast('/')}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.isSelectionMode) {
                            TextButton(onClick = { vm.enqueueCopyOrMove(vm.getSelectedItems(), state.secondaryPath, false) }) {
                                Text("Copy ↓")
                            }
                            TextButton(onClick = { vm.enqueueCopyOrMove(vm.getSelectedItems(), state.secondaryPath, true) }) {
                                Text("Move ↓")
                            }
                        }
                        IconButton(onClick = {
                            java.io.File(state.secondaryPath).parentFile?.absolutePath?.let { vm.openSecondaryDirectory(it) }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Pane 2 Up", modifier = Modifier.size(18.dp))
                        }
                    }
                    // Bottom Pane
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.secondaryItems, key = { "p2_${it.path}" }) { item ->
                            FileListRow(
                                item = item,
                                isSelected = false,
                                thumbnailLoader = vm.thumbnailLoader,
                                onClick = {
                                    if (item.isDirectory) vm.openSecondaryDirectory(item.path)
                                    else vm.onItemClick(item)
                                },
                                onLongClick = { vm.toggleSelect(item.path) },
                                onMoreClick = { actionTarget = item }
                            )
                        }
                    }
                }
            } else {
                PaneListContent(
                    items = state.currentItems,
                    selectedPaths = state.selectedPaths,
                    isLoading = state.isLoadingDir,
                    error = state.dirError,
                    viewMode = state.viewMode,
                    thumbnailLoader = vm.thumbnailLoader,
                    onItemClick = { vm.onItemClick(it) },
                    onItemLongClick = {
                        if (state.isSelectionMode && state.lastSelectedAnchor != null) vm.rangeSelectTo(it.path)
                        else vm.toggleSelect(it.path)
                    },
                    onMoreClick = { actionTarget = it },
                    onUnlockArchive = { archivePassPrompt = activeTab?.archiveFile }
                )
            }

            // FAB for Create Folder / File / Archive
            if (activeTab?.archiveFile == null && !state.isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    FloatingActionButton(
                        onClick = { showCreateMenu = true },
                        containerColor = MaterialTheme.colorScheme.primary,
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
                        DropdownMenuItem(
                            text = { Text("Background Queue") },
                            leadingIcon = { Icon(Icons.Rounded.Queue, contentDescription = null) },
                            onClick = { showCreateMenu = false; showQueue = true }
                        )
                    }
                }
            }
        }
    }

    // Context Actions Sheet / Dialog
    actionTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (item.isInsideArchive && item.archivePath != null && item.entryPath != null) {
                        MenuActionRow(Icons.Rounded.Unarchive, "Extract Here") {
                            val dest = java.io.File(item.archivePath).parentFile?.absolutePath ?: vm.repo.internalRoot
                            vm.extractArchiveTo(item.archivePath, dest, setOf(item.entryPath))
                            actionTarget = null
                        }
                    } else {
                        if (item.isArchiveFile) {
                            MenuActionRow(Icons.Rounded.Unarchive, "Extract…") {
                                extractTarget = item
                                actionTarget = null
                            }
                        }
                        MenuActionRow(Icons.Rounded.Layers, "Add to File Shelf") {
                            vm.addToShelf(listOf(item)); actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.ContentCopy, "Copy") {
                            vm.copyToClipboard(listOf(item), false); actionTarget = null
                        }
                        MenuActionRow(Icons.AutoMirrored.Rounded.DriveFileMove, "Move") {
                            vm.copyToClipboard(listOf(item), true); actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.DriveFileRenameOutline, "Rename") {
                            renameTarget = item; actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.FolderZip, "Compress to ZIP") {
                            vm.toggleSelect(item.path); showCreateArchive = true; actionTarget = null
                        }
                        if (!item.isDirectory) {
                            if (item.category == FileCategory.PDF || item.category == FileCategory.IMAGE) {
                                MenuActionRow(Icons.Rounded.PictureAsPdf, "Open in PDF Studio") {
                                    vm.navigate(AppDestination.PdfStudio(listOf(item.path))); actionTarget = null
                                }
                            }
                            if (item.category == FileCategory.IMAGE) {
                                MenuActionRow(Icons.Rounded.CleaningServices, "Scrub EXIF & Compress") {
                                    vm.navigate(AppDestination.ExifCompressor(listOf(item.path))); actionTarget = null
                                }
                            }
                            if (item.category == FileCategory.VIDEO || item.category == FileCategory.AUDIO) {
                                MenuActionRow(Icons.Rounded.ContentCut, "Trim & Inspect Media") {
                                    vm.navigate(AppDestination.MediaToolkit(item.path)); actionTarget = null
                                }
                            }
                            MenuActionRow(Icons.Rounded.CallSplit, "Split / Secure Shred") {
                                vm.navigate(AppDestination.SplitterShredder(listOf(item.path))); actionTarget = null
                            }
                            MenuActionRow(Icons.Rounded.Lock, "Move to Private Vault") {
                                vm.moveItemsToVault(listOf(item)); actionTarget = null
                            }
                            MenuActionRow(Icons.Rounded.DataObject, "Open in Hex Viewer") {
                                vm.navigate(AppDestination.HexViewer(item.path, item.name)); actionTarget = null
                            }
                            MenuActionRow(Icons.Rounded.Share, "Share") {
                                vm.shareFiles(listOf(item)); actionTarget = null
                            }
                        }
                        MenuActionRow(Icons.Rounded.Info, "Properties & Checksums") {
                            propsTarget = item; actionTarget = null
                        }
                        MenuActionRow(Icons.Rounded.Delete, "Delete", tint = CoralRed) {
                            vm.deleteItems(listOf(item)); actionTarget = null
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionTarget = null }) { Text("Close") } }
        )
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
    propsTarget?.let { item ->
        PropertiesHashDialog(item, vm.repo) { propsTarget = null }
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
        }
    }
    if (showBatchRename) {
        BatchRenameDialog(vm.getSelectedItems(), onDismiss = { showBatchRename = false }) { previews ->
            vm.applyBatchRename(previews)
            showBatchRename = false
        }
    }
    archivePassPrompt?.let { arch ->
        TextInputDialog("Archive Password", placeholder = "Enter password", confirmLabel = "Unlock",
            onDismiss = { archivePassPrompt = null },
            onConfirm = { pw -> vm.openArchive(arch, "", pw); archivePassPrompt = null })
    }
    if (showSearch) {
        DeepSearchDialog(
            results = state.searchResults,
            isSearching = state.isSearching,
            thumbnailLoader = vm.thumbnailLoader,
            onSearch = { vm.runDeepSearch(it) },
            onOpenItem = { vm.onItemClick(it) },
            onDismiss = { showSearch = false; vm.clearSearch() }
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
    if (showCommandPalette) {
        CommandPaletteDialog(
            bookmarks = state.bookmarks,
            onNavigate = { vm.navigate(it) },
            onOpenFolder = { vm.openDirectory(it) },
            onDismiss = { showCommandPalette = false }
        )
    }
}

@Composable
private fun StoragePermissionBanner(
    onGrantAllFiles: () -> Unit,
    onGrantRuntime: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(listOf(EmeraldMint.copy(alpha = 0.16f), CobaltBlue.copy(alpha = 0.12f)))
            )
            .border(1.dp, EmeraldMint.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Security, contentDescription = null, tint = EmeraldMint)
            Spacer(Modifier.width(10.dp))
            Text("Enable Full Storage Access", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Grant All Files Access so OmniFiles can browse, extract, encrypt, and organize every folder on your device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) onGrantAllFiles()
                else onGrantRuntime()
            }) {
                Text("Grant Access")
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    tab: BrowserTab,
    isBookmarked: Boolean,
    onBack: () -> Unit,
    onJump: (String) -> Unit,
    onJumpArchive: (String, String) -> Unit,
    onToggleBookmark: () -> Unit
) {
    val segments = remember(tab.path, tab.archiveFile, tab.archiveInnerPath) {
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
            val parts = tab.path.split('/').filter { it.isNotBlank() }
            var acc = ""
            parts.map { p ->
                acc += "/$p"
                p to acc
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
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
                        tint = TextMuted
                    )
                }
            }
        }
        if (tab.archiveFile == null) {
            IconButton(onClick = onToggleBookmark) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "Pin folder",
                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SelectionActionBar(
    count: Int,
    onSelectAll: () -> Unit,
    onAddToShelf: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onZip: () -> Unit,
    onPdfStudio: () -> Unit,
    onExif: () -> Unit,
    onCompare: () -> Unit,
    onBatchRename: () -> Unit,
    onVault: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(OledSurfaceHigh)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClear) { Icon(Icons.Rounded.Close, contentDescription = "Clear") }
        Text("$count", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
        IconButton(onClick = onSelectAll) { Icon(Icons.Rounded.SelectAll, contentDescription = "Select all") }
        IconButton(onClick = onAddToShelf) { Icon(Icons.Rounded.Layers, contentDescription = "Add to File Shelf", tint = EmeraldMint) }
        IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy") }
        IconButton(onClick = onCut) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move") }
        IconButton(onClick = onZip) { Icon(Icons.Rounded.FolderZip, contentDescription = "Zip") }
        IconButton(onClick = onPdfStudio) { Icon(Icons.Rounded.PictureAsPdf, contentDescription = "PDF Studio") }
        IconButton(onClick = onExif) { Icon(Icons.Rounded.CleaningServices, contentDescription = "EXIF & Compress") }
        if (count == 2) {
            IconButton(onClick = onCompare) { Icon(Icons.Rounded.Difference, contentDescription = "Compare") }
        }
        IconButton(onClick = onBatchRename) { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Batch rename") }
        IconButton(onClick = onVault) { Icon(Icons.Rounded.Lock, contentDescription = "Lock in vault") }
        IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, contentDescription = "Share") }
        IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CoralRed) }
    }
}

@Composable
private fun PaneListContent(
    items: List<FileItem>,
    selectedPaths: Set<String>,
    isLoading: Boolean,
    error: String?,
    viewMode: ViewMode,
    thumbnailLoader: com.example.data.files.ThumbnailLoader,
    onItemClick: (FileItem) -> Unit,
    onItemLongClick: (FileItem) -> Unit,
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
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = SolarAmber)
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
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(56.dp), tint = TextMuted)
            Spacer(Modifier.height(12.dp))
            Text("Folder is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Tap + to create a file or folder.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        viewMode == ViewMode.GRID -> {
            val gridState = rememberLazyGridState()
            val isScrolling by remember { derivedStateOf { gridState.isScrollInProgress } }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    items = items,
                    key = { it.path },
                    contentType = { it.category }
                ) { item ->
                    FileGridCard(
                        item = item,
                        isSelected = item.path in selectedPaths,
                        thumbnailLoader = thumbnailLoader,
                        isScrolling = isScrolling,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) }
                    )
                }
            }
        }
        else -> {
            val listState = rememberLazyListState()
            val isScrolling by remember { derivedStateOf { listState.isScrollInProgress } }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(
                    items = items,
                    key = { it.path },
                    contentType = { it.category }
                ) { item ->
                    FileListRow(
                        item = item,
                        isSelected = item.path in selectedPaths,
                        thumbnailLoader = thumbnailLoader,
                        isScrolling = isScrolling,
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
