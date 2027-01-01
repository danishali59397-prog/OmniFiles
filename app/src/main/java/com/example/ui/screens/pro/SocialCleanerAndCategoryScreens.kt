package com.example.ui.screens.pro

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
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
import com.example.data.engines.SocialMediaBucket
import com.example.data.engines.SocialMediaGroup
import com.example.data.model.AppDestination
import com.example.data.model.CompressionLevel
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.BatchRenameDialog
import com.example.ui.components.BulkDeleteConfirmDialog
import com.example.ui.components.BulkSelectionBottomBar
import com.example.ui.components.ContextualSelectionTopBar
import com.example.ui.components.CreateArchiveDialog
import com.example.ui.components.FileDetailsDialog
import com.example.ui.components.FileListRow
import com.example.ui.components.PhotosToPdfDialog
import com.example.ui.components.QuickCompressPhotosDialog
import com.example.ui.components.TextInputDialog
import com.example.ui.state.MultiSelectHelper
import com.example.ui.state.MultiSelectState
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils

@Composable
fun SocialCleanerScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val report = state.socialCleanerReport
    val accent = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    var selectedBucket by remember { mutableStateOf<SocialMediaBucket?>(null) }
    var confirmTrashBucket by remember { mutableStateOf<SocialMediaBucket?>(null) }
    var menuTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var multiSelect by remember { mutableStateOf(MultiSelectState()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var showPhotosToPdf by remember { mutableStateOf(false) }
    var showCompressPhotos by remember { mutableStateOf(false) }
    var pendingConsentPaths by remember { mutableStateOf<List<String>>(emptyList()) }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val ok = res.resultCode == Activity.RESULT_OK
        vm.notifyMediaStoreDeleteCompleted(pendingConsentPaths, ok)
        if (ok) {
            multiSelect = MultiSelectHelper.resetAfterDelete()
            vm.scanSocialMedia()
            selectedBucket = null
        }
        pendingConsentPaths = emptyList()
    }

    val activeBucket = selectedBucket
    val bucketFiles = activeBucket?.files.orEmpty()
    val visiblePaths = remember(bucketFiles) { bucketFiles.map { it.path } }
    val selectedItems = remember(multiSelect, bucketFiles) { MultiSelectHelper.selectedItems(multiSelect, bucketFiles) }
    val selectedBytes = remember(selectedItems) { MultiSelectHelper.totalSizeBytes(selectedItems) }
    val selectedImages = remember(selectedItems) { selectedItems.filter { it.category == FileCategory.IMAGE } }

    BackHandler {
        when {
            confirmBulkDelete -> confirmBulkDelete = false
            showPhotosToPdf -> showPhotosToPdf = false
            showCompressPhotos -> showCompressPhotos = false
            menuTarget != null -> menuTarget = null
            detailsTarget != null -> detailsTarget = null
            renameTarget != null -> renameTarget = null
            multiSelect.isSelectionMode -> multiSelect = MultiSelectHelper.exit()
            selectedBucket != null -> selectedBucket = null
            else -> onBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (activeBucket != null && multiSelect.isSelectionMode) {
                ContextualSelectionTopBar(
                    selectedCount = multiSelect.selectedCount,
                    allSelected = MultiSelectHelper.allVisibleSelected(multiSelect, visiblePaths),
                    onExit = { multiSelect = MultiSelectHelper.exit() },
                    onToggleSelectAll = { multiSelect = MultiSelectHelper.toggleSelectAll(multiSelect, visiblePaths) }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        if (selectedBucket != null) {
                            selectedBucket = null
                            multiSelect = MultiSelectHelper.exit()
                        } else onBack()
                    }, modifier = Modifier.testTag("social_cleaner_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            selectedBucket?.let { "${it.source} · ${it.group.label}" } ?: "WhatsApp Cleaner",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            "WhatsApp & Telegram · Safe Trash cleanup",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (activeBucket != null && bucketFiles.isNotEmpty()) {
                        IconButton(
                            onClick = { multiSelect = MultiSelectHelper.enterEmpty() },
                            modifier = Modifier.testTag("social_enter_select")
                        ) {
                            Icon(Icons.Rounded.Checklist, contentDescription = "Select files", tint = accent)
                        }
                    }
                    IconButton(onClick = { vm.scanSocialMedia() }, enabled = !state.isScanningSocial) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
                    }
                }
            }

            if (state.isScanningSocial) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }

            if (activeBucket != null) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!multiSelect.isSelectionMode) {
                        item {
                            Button(
                                onClick = { confirmTrashBucket = activeBucket },
                                colors = ButtonDefaults.buttonColors(containerColor = errorColor),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move All to Trash (${FormatUtils.formatSize(activeBucket.totalBytes)})")
                            }
                        }
                    }
                    itemsIndexed(bucketFiles, key = { idx, file -> "${idx}_${file.path}" }) { _, file ->
                        FileListRow(
                            item = file,
                            isSelected = file.path in multiSelect.selectedPaths,
                            selectionMode = multiSelect.isSelectionMode,
                            thumbnailLoader = vm.thumbnailLoader,
                            onClick = {
                                if (multiSelect.isSelectionMode) {
                                    multiSelect = MultiSelectHelper.toggle(multiSelect, file.path)
                                } else {
                                    vm.onItemClick(file)
                                }
                            },
                            onLongClick = {
                                multiSelect = if (multiSelect.isSelectionMode) {
                                    MultiSelectHelper.toggle(multiSelect, file.path)
                                } else {
                                    MultiSelectHelper.enterWith(file.path)
                                }
                            },
                            onMoreClick = { menuTarget = file }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        ) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(FormatUtils.formatSize(report.totalBytes), style = MaterialTheme.typography.headlineSmall, color = accent)
                                    Text(
                                        "${report.totalFiles} files across ${report.scannedSources.joinToString(", ").ifBlank { "WhatsApp & Telegram" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(report.buckets, key = { idx, b -> "${idx}_${b.source}_${b.group.name}" }) { _, bucket ->
                        val (icon, tint) = when (bucket.group) {
                            SocialMediaGroup.VIDEOS -> Icons.Rounded.Movie to CatVideo
                            SocialMediaGroup.IMAGES -> Icons.Rounded.Image to CatImage
                            SocialMediaGroup.VOICE_NOTES -> Icons.Rounded.Mic to CatAudio
                            SocialMediaGroup.SENT_COPIES -> Icons.Rounded.Outbox to SolarAmber
                            SocialMediaGroup.STICKERS -> Icons.Rounded.EmojiEmotions to CyberViolet
                            SocialMediaGroup.DOCUMENTS -> Icons.Rounded.Description to CatDocument
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                                .clickable {
                                    selectedBucket = bucket
                                    multiSelect = MultiSelectHelper.exit()
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = tint)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${bucket.source} · ${bucket.group.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                Text("${bucket.files.size} items · ${FormatUtils.formatSize(bucket.totalBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { confirmTrashBucket = bucket }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Trash", tint = errorColor)
                            }
                        }
                    }
                    if (!state.isScanningSocial && report.buckets.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    "No WhatsApp or Telegram media found (or grant folder access in Settings).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (activeBucket != null) {
            BulkSelectionBottomBar(
                visible = multiSelect.isSelectionMode,
                selectedCount = selectedItems.size,
                totalBytes = selectedBytes,
                onDelete = { confirmBulkDelete = true },
                onShare = { vm.shareFiles(selectedItems) },
                onCopy = {
                    vm.copyToClipboard(selectedItems, false)
                    multiSelect = MultiSelectHelper.exit()
                    vm.navigate(AppDestination.Explorer)
                },
                onMove = {
                    vm.copyToClipboard(selectedItems, true)
                    multiSelect = MultiSelectHelper.exit()
                    vm.navigate(AppDestination.Explorer)
                },
                onMakePdf = if (selectedImages.isNotEmpty()) ({ showPhotosToPdf = true }) else null,
                onCompressPhotos = if (selectedImages.isNotEmpty()) ({ showCompressPhotos = true }) else null,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }

    if (showPhotosToPdf) {
        PhotosToPdfDialog(
            imageCount = selectedImages.size,
            onDismiss = { showPhotosToPdf = false },
            onCreate = { fileName ->
                val paths = selectedImages.map { it.path }
                showPhotosToPdf = false
                multiSelect = MultiSelectHelper.exit()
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
                multiSelect = MultiSelectHelper.exit()
                vm.quickCompressImages(paths, preset, replace) { vm.scanSocialMedia() }
            }
        )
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
                        val deletedSet = result.deletedPaths.toSet()
                        activeBucket?.let { b ->
                            val remaining = b.files.filterNot { it.path in deletedSet }
                            selectedBucket = if (remaining.isEmpty()) null else b.copy(
                                files = remaining,
                                totalBytes = remaining.sumOf { it.size }
                            )
                        }
                        multiSelect = MultiSelectHelper.resetAfterDelete()
                        vm.scanSocialMedia()
                    }
                }
            },
            onDismiss = { confirmBulkDelete = false }
        )
    }

    confirmTrashBucket?.let { bucket ->
        AlertDialog(
            onDismissRequest = { confirmTrashBucket = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Move to Trash?") },
            text = {
                Text("Move ${bucket.files.size} ${bucket.source} ${bucket.group.label.lowercase()} (${FormatUtils.formatSize(bucket.totalBytes)}) to Trash? You can restore them anytime within 30 days.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = errorColor),
                    onClick = {
                        confirmTrashBucket = null
                        vm.deleteItems(bucket.files, permanent = false)
                        selectedBucket = null
                        vm.scanSocialMedia()
                    }
                ) { Text("Move to Trash") }
            },
            dismissButton = { TextButton(onClick = { confirmTrashBucket = null }) { Text("Cancel") } }
        )
    }

    menuTarget?.let { item ->
        SimpleItemMenuDialog(
            item = item,
            onOpen = { vm.onItemClick(item); menuTarget = null },
            onRename = { renameTarget = item; menuTarget = null },
            onCopy = { vm.copyToClipboard(listOf(item), false); menuTarget = null; vm.navigate(AppDestination.Explorer) },
            onMove = { vm.copyToClipboard(listOf(item), true); menuTarget = null; vm.navigate(AppDestination.Explorer) },
            onZip = null,
            onShare = { vm.shareFiles(listOf(item)); menuTarget = null },
            onDetails = { detailsTarget = item; menuTarget = null },
            onDelete = { vm.deleteItems(listOf(item)); menuTarget = null; vm.scanSocialMedia() },
            onDismiss = { menuTarget = null }
        )
    }
    renameTarget?.let { item ->
        TextInputDialog("Rename", initialValue = item.name, confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { vm.renameItem(item, it); renameTarget = null; vm.scanSocialMedia() })
    }
    detailsTarget?.let { item -> FileDetailsDialog(item) { detailsTarget = null } }
}

@Composable
fun CategoryBrowserScreen(
    title: String,
    state: OmniUiState,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary

    var menuTarget by remember { mutableStateOf<FileItem?>(null) }
    var detailsTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var zipTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showPhotosToPdf by remember { mutableStateOf(false) }
    var showCompressPhotos by remember { mutableStateOf(false) }
    var multiSelect by remember { mutableStateOf(MultiSelectState()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var pendingConsentPaths by remember { mutableStateOf<List<String>>(emptyList()) }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val ok = res.resultCode == Activity.RESULT_OK
        vm.notifyMediaStoreDeleteCompleted(pendingConsentPaths, ok)
        if (ok) multiSelect = MultiSelectHelper.resetAfterDelete()
        pendingConsentPaths = emptyList()
    }

    val visibleItems = state.categoryItems
    val visiblePaths = remember(visibleItems) { visibleItems.map { it.path } }
    val selectedItems = remember(multiSelect, visibleItems) { MultiSelectHelper.selectedItems(multiSelect, visibleItems) }
    val selectedBytes = remember(selectedItems) { MultiSelectHelper.totalSizeBytes(selectedItems) }
    val selectedImages = remember(selectedItems) { selectedItems.filter { it.category == FileCategory.IMAGE } }

    BackHandler {
        when {
            confirmBulkDelete -> confirmBulkDelete = false
            showPhotosToPdf -> showPhotosToPdf = false
            showCompressPhotos -> showCompressPhotos = false
            showBatchRename -> showBatchRename = false
            zipTargets != null -> zipTargets = null
            menuTarget != null -> menuTarget = null
            detailsTarget != null -> detailsTarget = null
            renameTarget != null -> renameTarget = null
            multiSelect.isSelectionMode -> multiSelect = MultiSelectHelper.exit()
            else -> onBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (multiSelect.isSelectionMode) {
                ContextualSelectionTopBar(
                    selectedCount = multiSelect.selectedCount,
                    allSelected = MultiSelectHelper.allVisibleSelected(multiSelect, visiblePaths),
                    onExit = { multiSelect = MultiSelectHelper.exit() },
                    onToggleSelectAll = { multiSelect = MultiSelectHelper.toggleSelectAll(multiSelect, visiblePaths) }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("category_browser_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Text("${visibleItems.size} file(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (visibleItems.isNotEmpty()) {
                        IconButton(
                            onClick = { multiSelect = MultiSelectHelper.enterEmpty() },
                            modifier = Modifier.testTag("category_enter_select")
                        ) {
                            Icon(Icons.Rounded.Checklist, contentDescription = "Select files", tint = accent)
                        }
                    }
                }
            }

            if (state.isLoadingCategory) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            } else if (visibleItems.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No files found in $title.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 128.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(visibleItems, key = { idx, item -> "${idx}_${item.path}" }) { _, item ->
                        FileListRow(
                            item = item,
                            isSelected = item.path in multiSelect.selectedPaths,
                            selectionMode = multiSelect.isSelectionMode,
                            thumbnailLoader = vm.thumbnailLoader,
                            onClick = {
                                if (multiSelect.isSelectionMode) {
                                    multiSelect = MultiSelectHelper.toggle(multiSelect, item.path)
                                } else {
                                    vm.onItemClick(item)
                                }
                            },
                            onLongClick = {
                                multiSelect = if (multiSelect.isSelectionMode) {
                                    MultiSelectHelper.toggle(multiSelect, item.path)
                                } else {
                                    MultiSelectHelper.enterWith(item.path)
                                }
                            },
                            onMoreClick = { menuTarget = item }
                        )
                    }
                }
            }
        }

        BulkSelectionBottomBar(
            visible = multiSelect.isSelectionMode,
            selectedCount = selectedItems.size,
            totalBytes = selectedBytes,
            onDelete = { confirmBulkDelete = true },
            onShare = { vm.shareFiles(selectedItems) },
            onCopy = {
                vm.copyToClipboard(selectedItems, false)
                multiSelect = MultiSelectHelper.exit()
                vm.navigate(AppDestination.Explorer)
            },
            onMove = {
                vm.copyToClipboard(selectedItems, true)
                multiSelect = MultiSelectHelper.exit()
                vm.navigate(AppDestination.Explorer)
            },
            onZip = { zipTargets = selectedItems },
            onRename = if (selectedItems.size >= 2) ({ showBatchRename = true }) else null,
            onMakePdf = if (selectedImages.isNotEmpty()) ({ showPhotosToPdf = true }) else null,
            onCompressPhotos = if (selectedImages.isNotEmpty()) ({ showCompressPhotos = true }) else null,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    if (showPhotosToPdf) {
        PhotosToPdfDialog(
            imageCount = selectedImages.size,
            onDismiss = { showPhotosToPdf = false },
            onCreate = { fileName ->
                val paths = selectedImages.map { it.path }
                showPhotosToPdf = false
                multiSelect = MultiSelectHelper.exit()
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
                multiSelect = MultiSelectHelper.exit()
                vm.quickCompressImages(paths, preset, replace)
            }
        )
    }

    if (showBatchRename) {
        BatchRenameDialog(
            items = selectedItems,
            onDismiss = { showBatchRename = false },
            onApply = { previews ->
                vm.applyBatchRename(previews)
                showBatchRename = false
                multiSelect = MultiSelectHelper.exit()
            }
        )
    }

    zipTargets?.let { targets ->
        val defaultName = if (targets.size == 1) "${targets.first().name.substringBeforeLast('.')}.zip" else "archive.zip"
        CreateArchiveDialog(defaultName, onDismiss = { zipTargets = null }) { name, level, pass, split ->
            vm.createZip(targets, name, level, pass, split)
            zipTargets = null
            multiSelect = MultiSelectHelper.exit()
        }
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
                        multiSelect = MultiSelectHelper.resetAfterDelete()
                    }
                }
            },
            onDismiss = { confirmBulkDelete = false }
        )
    }

    menuTarget?.let { item ->
        SimpleItemMenuDialog(
            item = item,
            onOpen = { vm.onItemClick(item); menuTarget = null },
            onRename = { renameTarget = item; menuTarget = null },
            onCopy = { vm.copyToClipboard(listOf(item), false); menuTarget = null; vm.navigate(AppDestination.Explorer) },
            onMove = { vm.copyToClipboard(listOf(item), true); menuTarget = null; vm.navigate(AppDestination.Explorer) },
            onZip = { zipTargets = listOf(item); menuTarget = null },
            onShare = { vm.shareFiles(listOf(item)); menuTarget = null },
            onDetails = { detailsTarget = item; menuTarget = null },
            onDelete = { vm.deleteItems(listOf(item)); menuTarget = null },
            onDismiss = { menuTarget = null }
        )
    }
    renameTarget?.let { item ->
        TextInputDialog("Rename", initialValue = item.name, confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { vm.renameItem(item, it); renameTarget = null })
    }
    detailsTarget?.let { item -> FileDetailsDialog(item) { detailsTarget = null } }
}

@Composable
internal fun SimpleItemMenuDialog(
    item: FileItem,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onZip: (() -> Unit)?,
    onShare: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SimpleMenuLine(Icons.AutoMirrored.Rounded.OpenInNew, "Open", onOpen)
                SimpleMenuLine(Icons.Rounded.DriveFileRenameOutline, "Rename", onRename)
                SimpleMenuLine(Icons.Rounded.ContentCopy, "Copy", onCopy)
                SimpleMenuLine(Icons.AutoMirrored.Rounded.DriveFileMove, "Move", onMove)
                if (onZip != null) SimpleMenuLine(Icons.Rounded.FolderZip, "Compress (ZIP)", onZip)
                SimpleMenuLine(Icons.Rounded.Share, "Share", onShare)
                SimpleMenuLine(Icons.Rounded.Info, "Details", onDetails)
                SimpleMenuLine(Icons.Rounded.DeleteOutline, "Delete", onDelete, tint = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun SimpleMenuLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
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
