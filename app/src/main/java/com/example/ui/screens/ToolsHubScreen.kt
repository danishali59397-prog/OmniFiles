package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.data.model.AppDestination
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.transfer.OmniDropServer
import com.example.ui.components.StorageTreemapCanvas
import com.example.ui.components.categoryColor
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils

private enum class ToolPane { HUB, ANALYZER, DUPLICATES, ORGANIZER, TRASH, OMNIDROP, APPS, RECENT, GHOST_JUNK }

@Composable
fun ToolsHubScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    modifier: Modifier = Modifier
) {
    var activePane by remember { mutableStateOf(ToolPane.HUB) }
    val dropState by vm.omniDropState.collectAsState()

    BackHandler(enabled = activePane != ToolPane.HUB) {
        activePane = ToolPane.HUB
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activePane != ToolPane.HUB) {
                IconButton(onClick = { activePane = ToolPane.HUB }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
            Text(
                text = when (activePane) {
                    ToolPane.HUB -> "Power Tools"
                    ToolPane.ANALYZER -> "Storage Analyzer"
                    ToolPane.DUPLICATES -> "Duplicate Finder"
                    ToolPane.ORGANIZER -> "Downloads Organizer"
                    ToolPane.TRASH -> "Recycle Bin"
                    ToolPane.OMNIDROP -> "OmniDrop Wi-Fi"
                    ToolPane.APPS -> "Installed Apps Hub"
                    ToolPane.RECENT -> "Recent Timeline"
                    ToolPane.GHOST_JUNK -> "Ghost Junk Radar"
                },
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            if (activePane == ToolPane.HUB) {
                IconButton(onClick = { vm.navigate(AppDestination.Settings) }) {
                    BadgedBox(
                        badge = {
                            if (state.updateInfo?.isNewer == true) {
                                Badge(containerColor = MaterialTheme.colorScheme.primary)
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            }
        }

        when (activePane) {
            ToolPane.HUB -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (state.smartShortcuts.isNotEmpty()) {
                    item {
                        Text("Smart Source Hub", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.smartShortcuts.filter { it.exists }, key = { it.path }) { sc ->
                                AssistChip(
                                    onClick = {
                                        vm.openDirectory(sc.path)
                                        vm.navigate(AppDestination.Explorer)
                                    },
                                    label = { Text(sc.label) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.FolderSpecial, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldMint)
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    Text("Flagship Pro Studio", style = MaterialTheme.typography.titleSmall, color = EmeraldMint)
                }
                item {
                    ToolCard(
                        title = "WhatsApp Suite",
                        subtitle = "Status Saver, Deleted Messages Reader & Media Backup (100% offline)",
                        icon = Icons.Rounded.Forum,
                        accent = EmeraldMint
                    ) {
                        vm.navigate(AppDestination.WhatsAppSuite)
                    }
                }
                item {
                    ToolCard("Social Media Cleaner", "Clean WhatsApp & Telegram media safely via Recycle Bin", Icons.Rounded.CleaningServices, CatImage) {
                        vm.navigate(AppDestination.SocialCleaner)
                    }
                }
                item {
                    ToolCard("PDF Studio (Offline)", "Merge, Split ranges, Images→PDF with Scan Filters, PDF→Images", Icons.Rounded.PictureAsPdf, CatPdf) {
                        vm.navigate(AppDestination.PdfStudio())
                    }
                }
                item {
                    ToolCard("EXIF Scrubber & Compressor", "Strip GPS/camera tags, batch resize & WebP/JPEG/PNG convert", Icons.Rounded.CleaningServices, EmeraldMint) {
                        vm.navigate(AppDestination.ExifCompressor())
                    }
                }
                item {
                    ToolCard("Text & Code Diff Viewer", "Color-coded line diff with Jump to Next Change", Icons.Rounded.Difference, CobaltBlue) {
                        vm.navigate(AppDestination.DiffViewer())
                    }
                }
                item {
                    ToolCard("Folder Compare & Smart Sync", "Compare two folders with safe 1-way dry-run sync", Icons.Rounded.SyncAlt, CyberViolet) {
                        vm.navigate(AppDestination.FolderSync())
                    }
                }
                item {
                    ToolCard("Media Trimmer & Inspector", "Lossless MP4/M4A trim, codec report, PNG frame grabber", Icons.Rounded.ContentCut, CoralRed) {
                        vm.navigate(AppDestination.MediaToolkit())
                    }
                }
                item {
                    ToolCard("Smart Auto-Pilot Rules", "1-tap manual sorting rules with Dry-Run & Undo", Icons.Rounded.Bolt, SolarAmber) {
                        vm.navigate(AppDestination.AutoPilot)
                    }
                }
                item {
                    ToolCard("Splitter & Secure Shredder", "64KB streaming split/rejoin + SHA-256 + zero-trace shred", Icons.AutoMirrored.Rounded.CallSplit, CoralRed) {
                        vm.navigate(AppDestination.SplitterShredder())
                    }
                }
                item {
                    Text("Discovery & System Utilities", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
                }
                item {
                    ToolCard("Recent Timeline", "Files modified Today, Yesterday & This Week", Icons.Rounded.History, CobaltBlue) {
                        activePane = ToolPane.RECENT
                        vm.scanRecentTimeline()
                    }
                }
                item {
                    ToolCard("Ghost Junk Radar", "0-byte files, leftover .tmp/.bak/.crdownload & .nomedia", Icons.Rounded.Radar, SolarAmber) {
                        activePane = ToolPane.GHOST_JUNK
                        vm.scanGhostJunk()
                    }
                }
                item {
                    ToolCard("Storage Analyzer & Treemap", "Interactive Treemap, category breakdown, >50MB & stale APKs", Icons.Rounded.DonutLarge, CobaltBlue) {
                        activePane = ToolPane.ANALYZER
                        if (state.storageBreakdown.byCategory.isEmpty()) vm.runStorageAnalyzer()
                        vm.scanTreemap(vm.repo.internalRoot)
                    }
                }
                item {
                    ToolCard("SHA-256 Duplicate Finder", "3-stage byte/8KB/SHA-256 scanner with Smart Select", Icons.Rounded.FilterNone, EmeraldMint) {
                        activePane = ToolPane.DUPLICATES
                    }
                }
                item {
                    ToolCard("Smart Downloads Organizer", "Auto-sort Downloads into clean subfolders with 1-tap Undo", Icons.Rounded.AutoAwesome, SolarAmber) {
                        activePane = ToolPane.ORGANIZER
                        vm.previewDownloadsOrganizer()
                    }
                }
                item {
                    ToolCard("OmniDrop Wi-Fi v2", if (dropState.isRunning) "LIVE · ${dropState.url}" else "64KB streaming + QR + LAN Clipboard Sync", Icons.Rounded.WifiTethering, CyberViolet) {
                        activePane = ToolPane.OMNIDROP
                    }
                }
                item {
                    ToolCard("Installed Apps Hub", "Search, sort, and batch backup APKs/split bundles", Icons.Rounded.Apps, CatApk) {
                        activePane = ToolPane.APPS
                        if (state.installedApps.isEmpty()) vm.loadInstalledApps()
                    }
                }
                item {
                    ToolCard("Recycle Bin (.OmniTrash)", "${state.trashItems.size} item(s) · 30-day auto-expiry", Icons.Rounded.DeleteSweep, CoralRed) {
                        activePane = ToolPane.TRASH
                    }
                }
                item {
                    ToolCard("Private Vault (AES-256)", "Hardware-encrypted storage with Biometric/PIN lock", Icons.Rounded.EnhancedEncryption, EmeraldMint) {
                        vm.navigate(AppDestination.Vault)
                    }
                }
            }

            ToolPane.ANALYZER -> StorageAnalyzerPane(state, vm)
            ToolPane.DUPLICATES -> DuplicateFinderPane(state, vm)
            ToolPane.ORGANIZER -> OrganizerPane(state, vm)
            ToolPane.TRASH -> TrashPane(state, vm)
            ToolPane.OMNIDROP -> OmniDropPane(state, dropState, vm)
            ToolPane.APPS -> AppsHubPane(state, vm)
            ToolPane.RECENT -> RecentTimelinePane(state, vm)
            ToolPane.GHOST_JUNK -> GhostJunkPane(state, vm)
        }
    }
}

@Composable
private fun ToolCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OledSurfaceContainer)
            .border(1.dp, OledOutlineVariant, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
    }
}

@Composable
private fun StorageAnalyzerPane(state: OmniUiState, vm: OmniViewModel) {
    val bd = state.storageBreakdown
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.runStorageAnalyzer()
                        vm.scanTreemap(state.treemapRootPath.ifBlank { vm.repo.internalRoot })
                    },
                    enabled = !bd.isScanning,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (bd.isScanning) "Scanning (${bd.scannedCount})…" else "Rescan Storage")
                }
                if (state.treemapRootPath.isNotBlank() && state.treemapRootPath != vm.repo.internalRoot) {
                    OutlinedButton(onClick = { vm.scanTreemap(vm.repo.internalRoot) }) {
                        Text("Root")
                    }
                }
            }
        }
        if (state.treemapNodes.isNotEmpty()) {
            item {
                StorageTreemapCanvas(
                    nodes = state.treemapNodes,
                    onNodeTap = { node ->
                        if (node.isDirectory) {
                            vm.openDirectory(node.path)
                            vm.scanTreemap(node.path)
                        } else {
                            val parent = java.io.File(node.path).parentFile?.absolutePath ?: vm.repo.internalRoot
                            vm.openDirectory(parent)
                            vm.navigate(AppDestination.Explorer)
                        }
                    }
                )
            }
        }
        if (bd.totalUsed > 0L) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(OledSurfaceContainer)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Scanned: ${FormatUtils.formatSize(bd.totalUsed)}", style = MaterialTheme.typography.titleMedium)
                    val entries = bd.byCategory.entries.sortedByDescending { it.value }
                    Canvas(modifier = Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp))) {
                        var x = 0f
                        entries.forEach { (cat, bytes) ->
                            val w = (bytes.toFloat() / bd.totalUsed) * size.width
                            drawRect(categoryColor(cat), topLeft = Offset(x, 0f), size = Size(w, size.height))
                            x += w
                        }
                    }
                    entries.forEach { (cat, bytes) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(categoryColor(cat)))
                            Spacer(Modifier.width(8.dp))
                            Text(cat.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Text(FormatUtils.formatSize(bytes), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        if (bd.largeFiles.isNotEmpty()) {
            item { Text("Largest Files (>50 MB)", style = MaterialTheme.typography.titleMedium) }
            items(bd.largeFiles.take(15)) { file ->
                SimpleCleanupRow(file.name, FormatUtils.formatSize(file.size), CoralRed) {
                    vm.deleteItems(listOf(file))
                }
            }
        }
        if (bd.staleApks.isNotEmpty()) {
            item { Text("Stale APKs (>14 days)", style = MaterialTheme.typography.titleMedium) }
            items(bd.staleApks) { apk ->
                SimpleCleanupRow(apk.name, FormatUtils.formatSize(apk.size), SolarAmber) {
                    vm.deleteItems(listOf(apk))
                }
            }
        }
        if (bd.emptyFolders.isNotEmpty()) {
            item {
                var confirmCleanEmpty by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Empty Folders (${bd.emptyFolders.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmCleanEmpty = true }) {
                        Text("Clean All", color = CoralRed)
                    }
                }
                if (confirmCleanEmpty) {
                    AlertDialog(
                        onDismissRequest = { confirmCleanEmpty = false },
                        title = { Text("Delete empty folders?") },
                        text = { Text("Permanently remove ${bd.emptyFolders.size} empty folder(s)?") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    confirmCleanEmpty = false
                                    vm.deleteItems(bd.emptyFolders, permanent = true)
                                    vm.runStorageAnalyzer()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                            ) { Text("Delete") }
                        },
                        dismissButton = { TextButton(onClick = { confirmCleanEmpty = false }) { Text("Cancel") } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SimpleCleanupRow(name: String, meta: String, accent: Color, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OledSurfaceContainer)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, style = MaterialTheme.typography.labelSmall, color = accent)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = CoralRed)
        }
    }
}

@Composable
private fun DuplicateFinderPane(state: OmniUiState, vm: OmniViewModel) {
    val totalWasted = state.duplicateGroups.sumOf { it.wastedBytes }
    val selectedToClean = remember { mutableStateListOf<FileItem>() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.runDuplicateFinder() },
                enabled = !state.isScanningDuplicates,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (state.isScanningDuplicates) "Scanning…" else "Scan Duplicates")
            }
            if (state.duplicateGroups.isNotEmpty()) {
                OutlinedButton(onClick = {
                    selectedToClean.clear()
                    state.duplicateGroups.forEach { g -> selectedToClean.addAll(g.files.drop(1)) }
                }) {
                    Text("Smart Select")
                }
            }
        }
        if (state.duplicateStatus.isNotEmpty()) {
            Text(
                "${state.duplicateStatus}${if (totalWasted > 0) " · ${FormatUtils.formatSize(totalWasted)} wasted" else ""}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (selectedToClean.isNotEmpty()) {
            var confirmDupes by remember { mutableStateOf(false) }
            Button(
                onClick = { confirmDupes = true },
                colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clean ${selectedToClean.size} Selected (${FormatUtils.formatSize(selectedToClean.sumOf { it.size })})")
            }
            if (confirmDupes) {
                AlertDialog(
                    onDismissRequest = { confirmDupes = false },
                    title = { Text("Delete duplicate files?") },
                    text = { Text("Permanently remove ${selectedToClean.size} selected duplicate file(s)?") },
                    confirmButton = {
                        Button(
                            onClick = {
                                confirmDupes = false
                                vm.deleteDuplicateFiles(selectedToClean.toList())
                                selectedToClean.clear()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                        ) { Text("Delete") }
                    },
                    dismissButton = { TextButton(onClick = { confirmDupes = false }) { Text("Cancel") } }
                )
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.duplicateGroups, key = { it.sha256 }) { group ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OledSurfaceContainer)
                        .border(1.dp, OledOutlineVariant, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "${group.files.size} copies · ${FormatUtils.formatSize(group.fileSize)} each · SHA-256 ${group.sha256.take(10)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldMint
                    )
                    group.files.forEachIndexed { idx, file ->
                        val checked = selectedToClean.any { it.path == file.path }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (checked) selectedToClean.removeAll { it.path == file.path }
                                else selectedToClean.add(file)
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = {
                                if (it) selectedToClean.add(file) else selectedToClean.removeAll { f -> f.path == file.path }
                            })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.path, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (idx == 0) {
                                Text("KEEP", style = MaterialTheme.typography.labelSmall, color = EmeraldMint)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrganizerPane(state: OmniUiState, vm: OmniViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Preview sorting loose files in Downloads/ into APKs/, Archives/, Documents/, Images/, Videos/, and Audio/.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.previewDownloadsOrganizer() }, modifier = Modifier.weight(1f)) {
                Text("Dry-Run Preview")
            }
            if (state.canUndoOrganizer) {
                OutlinedButton(onClick = { vm.undoDownloadsOrganizer() }) { Text("Undo Last") }
            }
        }
        if (state.organizerPlan.isNotEmpty()) {
            Button(
                onClick = { vm.executeDownloadsOrganizer() },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Apply ${state.organizerPlan.size} Moves", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.organizerPlan) { move ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(OledSurfaceContainer)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(move.fileName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Text("→ ${move.targetFolder}/", style = MaterialTheme.typography.labelMedium, color = SolarAmber)
                }
            }
        }
    }
}

@Composable
private fun TrashPane(state: OmniUiState, vm: OmniViewModel) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.trashItems.isNotEmpty()) {
            OutlinedButton(
                onClick = { confirmEmptyTrash = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Empty Trash (${state.trashItems.size})", color = CoralRed)
            }
        }
        if (confirmEmptyTrash) {
            AlertDialog(
                onDismissRequest = { confirmEmptyTrash = false },
                title = { Text("Empty Recycle Bin?") },
                text = { Text("Permanently delete all ${state.trashItems.size} item(s) in Trash? This cannot be undone.") },
                confirmButton = {
                    Button(
                        onClick = { confirmEmptyTrash = false; vm.deleteTrashPermanently(state.trashItems) },
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                    ) { Text("Empty") }
                },
                dismissButton = { TextButton(onClick = { confirmEmptyTrash = false }) { Text("Cancel") } }
            )
        }
        if (state.trashItems.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Recycle Bin is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(state.trashItems, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledSurfaceContainer)
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${FormatUtils.formatSize(item.size)} · ${item.daysRemaining}d left", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        IconButton(onClick = { vm.restoreTrashItem(item) }) {
                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore", tint = EmeraldMint)
                        }
                        IconButton(onClick = { vm.deleteTrashPermanently(listOf(item)) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete forever", tint = CoralRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OmniDropPane(
    state: OmniUiState,
    dropState: com.example.data.transfer.OmniDropState,
    vm: OmniViewModel
) {
    val context = LocalContext.current
    val copyToClipboard: (String) -> Unit = { text ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("OmniDrop", text))
    }
    var pinInput by remember { mutableStateOf(state.omniDropPin) }
    val qrBitmap: Bitmap? = remember(dropState.url) {
        if (dropState.isRunning && dropState.url.isNotEmpty()) OmniDropServer.generateQrBitmap(dropState.url, 420)
        else null
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            OutlinedTextField(
                value = pinInput,
                onValueChange = { if (it.length <= 6) pinInput = it.filter(Char::isDigit) },
                label = { Text("Custom 4–6 digit PIN (blank = random)") },
                singleLine = true,
                enabled = !dropState.isRunning,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Button(
                onClick = {
                    if (dropState.isRunning) vm.stopOmniDrop() else vm.startOmniDrop(pinInput)
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (dropState.isRunning) CoralRed else EmeraldMint),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(if (dropState.isRunning) Icons.Rounded.Stop else Icons.Rounded.WifiTethering, contentDescription = null, tint = Color.Black)
                Spacer(Modifier.width(8.dp))
                Text(if (dropState.isRunning) "Stop OmniDrop Server" else "Start OmniDrop Server", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        if (dropState.isRunning) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(OledSurfaceContainer)
                        .border(1.dp, EmeraldMint.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    qrBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "OmniDrop QR Code",
                            modifier = Modifier.size(190.dp).clip(RoundedCornerShape(14.dp))
                        )
                    }
                    Text(dropState.url, style = MaterialTheme.typography.titleLarge, color = EmeraldMint)
                    if (dropState.sessionPin.isNotEmpty()) {
                        Text(
                            "Session PIN: ${dropState.sessionPin}",
                            style = MaterialTheme.typography.titleMedium,
                            color = SolarAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "Open this URL on any PC, Mac, or phone on the same Wi-Fi and enter the PIN to browse & transfer files. Auto-stops after 15m idle.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = {
                        copyToClipboard(dropState.url)
                        vm.toast("URL copied")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Address")
                    }
                    Text("${dropState.transferCount} transfers · ${dropState.lastEvent}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
            item {
                var clipDraft by remember { mutableStateOf(dropState.clipboardText) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(OledSurfaceContainer)
                        .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("LAN Clipboard Sync", style = MaterialTheme.typography.titleSmall, color = EmeraldMint)
                    if (dropState.clipboardText.isNotEmpty()) {
                        Text(
                            "Latest from LAN: ${dropState.clipboardText}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedTextField(
                        value = clipDraft,
                        onValueChange = { clipDraft = it },
                        label = { Text("Text to push to browser") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            vm.omniDropServer.updateClipboard(clipDraft)
                            vm.toast("Pushed to LAN clipboard")
                        }) { Text("Push Text") }
                        if (dropState.clipboardText.isNotEmpty()) {
                            OutlinedButton(onClick = {
                                copyToClipboard(dropState.clipboardText)
                                vm.toast("Copied LAN clipboard")
                            }) { Text("Copy Latest") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsHubPane(state: OmniUiState, vm: OmniViewModel) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var sortBySize by remember { mutableStateOf(true) }

    val filtered = remember(state.installedApps, query, sortBySize) {
        state.installedApps
            .filter { query.isBlank() || it.appName.contains(query, true) || it.packageName.contains(query, true) }
            .let { list -> if (sortBySize) list.sortedByDescending { it.totalSize } else list.sortedByDescending { it.lastUpdateTime } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search installed apps…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = sortBySize, onClick = { sortBySize = true }, label = { Text("Size") })
            FilterChip(selected = !sortBySize, onClick = { sortBySize = false }, label = { Text("Recent") })
            FilterChip(
                selected = state.showSystemApps,
                onClick = { vm.loadInstalledApps(!state.showSystemApps) },
                label = { Text("System Apps") }
            )
        }
        if (state.isLoadingApps) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filtered, key = { it.packageName }) { app ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OledSurfaceContainer)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${app.packageName} · v${app.versionName} · ${FormatUtils.formatSize(app.totalSize)}", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = { vm.backupApps(listOf(app)) }) { Text("Backup APK") }
                        TextButton(onClick = {
                            scope.launch {
                                vm.apkManager.shareAppApk(app).onFailure {
                                    vm.toast("Share failed: ${it.message ?: "error"}")
                                }
                            }
                        }) { Text("Share APK") }
                        TextButton(onClick = { vm.apkManager.launchApp(app.packageName) }) { Text("Open") }
                        TextButton(onClick = { vm.apkManager.openAppInfo(app.packageName) }) { Text("Info") }
                        if (!app.isSystemApp) {
                            TextButton(onClick = { vm.apkManager.uninstallApp(app.packageName) }) { Text("Uninstall", color = CoralRed) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentTimelinePane(state: OmniUiState, vm: OmniViewModel) {
    val tl = state.recentTimeline
    if (state.isLoadingRecent) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (tl.today.isNotEmpty()) {
            item { Text("Today (${tl.today.size})", style = MaterialTheme.typography.titleSmall, color = EmeraldMint) }
            items(tl.today, key = { "t_${it.path}" }) { f ->
                RecentItemRow(f) { vm.onItemClick(f) }
            }
        }
        if (tl.yesterday.isNotEmpty()) {
            item { Text("Yesterday (${tl.yesterday.size})", style = MaterialTheme.typography.titleSmall, color = CobaltBlue) }
            items(tl.yesterday, key = { "y_${it.path}" }) { f ->
                RecentItemRow(f) { vm.onItemClick(f) }
            }
        }
        if (tl.thisWeek.isNotEmpty()) {
            item { Text("This Week (${tl.thisWeek.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary) }
            items(tl.thisWeek, key = { "w_${it.path}" }) { f ->
                RecentItemRow(f) { vm.onItemClick(f) }
            }
        }
        if (tl.today.isEmpty() && tl.yesterday.isEmpty() && tl.thisWeek.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No recent files found in the last 7 days.", color = TextMuted)
                }
            }
        }
    }
}

@Composable
private fun RecentItemRow(item: FileItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OledSurfaceContainer)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${FormatUtils.formatSize(item.size)} · ${FormatUtils.formatShortDate(item.lastModified)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted)
    }
}

@Composable
private fun GhostJunkPane(state: OmniUiState, vm: OmniViewModel) {
    val gj = state.ghostJunk
    var confirmClean by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.scanGhostJunk() },
                enabled = !state.isScanningGhostJunk,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (state.isScanningGhostJunk) "Scanning…" else "Rescan Junk")
            }
            if (gj.zeroByteFiles.isNotEmpty() || gj.tempLeftovers.isNotEmpty()) {
                Button(
                    onClick = { confirmClean = true },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed)
                ) {
                    Text("Clean (${gj.zeroByteFiles.size + gj.tempLeftovers.size})")
                }
            }
        }

        if (confirmClean) {
            val targets = gj.zeroByteFiles + gj.tempLeftovers
            AlertDialog(
                onDismissRequest = { confirmClean = false },
                title = { Text("Delete Ghost Junk?") },
                text = { Text("Permanently remove ${targets.size} 0-byte and leftover .tmp/.bak/.crdownload files? (.nomedia markers are kept safe for review.)") },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                        onClick = {
                            confirmClean = false
                            vm.cleanGhostJunkFiles(targets)
                        }
                    ) { Text("Clean Now") }
                },
                dismissButton = { TextButton(onClick = { confirmClean = false }) { Text("Cancel") } }
            )
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (gj.zeroByteFiles.isNotEmpty()) {
                item { Text("0-Byte Files (${gj.zeroByteFiles.size})", style = MaterialTheme.typography.titleSmall, color = SolarAmber) }
                items(gj.zeroByteFiles, key = { "z_${it.path}" }) { f ->
                    SimpleCleanupRow(f.name, f.path, SolarAmber) { vm.cleanGhostJunkFiles(listOf(f)) }
                }
            }
            if (gj.tempLeftovers.isNotEmpty()) {
                item { Text("Temp Leftovers (${gj.tempLeftovers.size})", style = MaterialTheme.typography.titleSmall, color = CoralRed) }
                items(gj.tempLeftovers, key = { "tmp_${it.path}" }) { f ->
                    SimpleCleanupRow(f.name, FormatUtils.formatSize(f.size), CoralRed) { vm.cleanGhostJunkFiles(listOf(f)) }
                }
            }
            if (gj.noMediaFolders.isNotEmpty()) {
                item { Text(".nomedia Markers (${gj.noMediaFolders.size})", style = MaterialTheme.typography.titleSmall, color = TextSecondary) }
                items(gj.noMediaFolders, key = { "nm_${it.path}" }) { f ->
                    SimpleCleanupRow(f.name, f.path.substringBeforeLast('/'), TextMuted) { vm.cleanGhostJunkFiles(listOf(f)) }
                }
            }
            if (!state.isScanningGhostJunk && gj.totalCount == 0) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("Zero ghost junk detected!", color = EmeraldMint)
                    }
                }
            }
        }
    }
}
