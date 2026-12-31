package com.example.ui.screens.whatsapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.whatsapp.BackedUpMediaItem
import com.example.data.whatsapp.MediaMatchCandidate
import com.example.data.whatsapp.WaMediaType
import com.example.data.whatsapp.WhatsAppConstants
import com.example.data.whatsapp.WhatsAppIntentHelper
import com.example.data.whatsapp.WhatsAppMediaMatcher
import com.example.data.whatsapp.WhatsAppMessageRecord
import com.example.data.whatsapp.WhatsAppStatusItem
import com.example.data.whatsapp.WhatsAppTimeFormatter
import com.example.ui.theme.*
import com.example.utils.FormatUtils

private enum class WaSuiteTab(val label: String) {
    STATUSES("Statuses"),
    MESSAGES("Messages"),
    RECOVERED("Recovered")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppSuiteScreen(
    onBack: () -> Unit,
    suiteVm: WhatsAppSuiteViewModel = viewModel()
) {
    val state by suiteVm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(WaSuiteTab.STATUSES) }
    var statusFilterVideos by remember { mutableStateOf(false) }
    var backupFilterType by remember { mutableStateOf(WaMediaType.PHOTO) }
    var setupExpanded by remember { mutableStateOf(false) }
    var showOpenMenu by remember { mutableStateOf(false) }
    var previewStatus by remember { mutableStateOf<WhatsAppStatusItem?>(null) }
    var previewBackup by remember { mutableStateOf<BackedUpMediaItem?>(null) }
    var confirmClearMessages by remember { mutableStateOf(false) }
    var confirmClearBackups by remember { mutableStateOf(false) }

    // Refresh live permissions when returning from Android Settings / SAF picker
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                suiteVm.refreshPermissionsAndStatus()
                suiteVm.loadMessages()
                suiteVm.loadBackups()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.bannerMessage) {
        val msg = state.bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        suiteVm.clearBanner()
    }

    val safLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        suiteVm.onStatusTreePicked(result.data?.data)
    }

    val hasLocalDialog = previewStatus != null || previewBackup != null || confirmClearMessages || confirmClearBackups
    BackHandler(enabled = true) {
        when {
            previewStatus != null -> previewStatus = null
            previewBackup != null -> previewBackup = null
            confirmClearMessages -> confirmClearMessages = false
            confirmClearBackups -> confirmClearBackups = false
            else -> onBack()
        }
    }

    val bothConnected = state.hasStatusAccess && state.hasNotificationAccess

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .imePadding()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Top Header with Direct WhatsApp / WA Business Quick Jump
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (!hasLocalDialog) onBack() },
                    modifier = Modifier.testTag("wa_suite_back")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WhatsApp Suite",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "100% offline · local only",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldMint
                    )
                }
                Box {
                    FilledTonalButton(
                        onClick = {
                            if (state.hasWhatsApp && state.hasWhatsAppBusiness) {
                                showOpenMenu = true
                            } else {
                                val ok = WhatsAppIntentHelper.openWhatsApp(context, preferBusiness = state.hasWhatsAppBusiness && !state.hasWhatsApp)
                                if (!ok) suiteVm.showToast("WhatsApp is not installed")
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("wa_open_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open WA", style = MaterialTheme.typography.labelLarge)
                    }
                    DropdownMenu(expanded = showOpenMenu, onDismissRequest = { showOpenMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Open WhatsApp") },
                            onClick = {
                                showOpenMenu = false
                                WhatsAppIntentHelper.openWhatsApp(context, preferBusiness = false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open WA Business") },
                            onClick = {
                                showOpenMenu = false
                                WhatsAppIntentHelper.openWhatsApp(context, preferBusiness = true)
                            }
                        )
                    }
                }
                IconButton(
                    onClick = {
                        suiteVm.refreshPermissionsAndStatus()
                        suiteVm.loadMessages()
                        suiteVm.loadBackups()
                    },
                    modifier = Modifier.testTag("wa_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                }
            }

            // 1-Tap Auto-Setup Wizard Card (compact checklist; collapses once both connected)
            SetupWizardCard(
                hasStatusAccess = state.hasStatusAccess,
                hasNotificationAccess = state.hasNotificationAccess,
                hasBusiness = state.hasWhatsAppBusiness,
                expanded = !bothConnected || setupExpanded,
                onToggleExpand = { setupExpanded = !setupExpanded },
                onEnableStatusFolder = {
                    runCatching { safLauncher.launch(WhatsAppIntentHelper.createStatusFolderPickerIntent(false)) }
                        .onFailure { suiteVm.showToast("Could not open folder picker") }
                },
                onEnableBusinessFolder = {
                    runCatching { safLauncher.launch(WhatsAppIntentHelper.createStatusFolderPickerIntent(true)) }
                        .onFailure { suiteVm.showToast("Could not open folder picker") }
                },
                onEnableNotificationAccess = {
                    if (!WhatsAppIntentHelper.openNotificationListenerSettings(context)) {
                        suiteVm.showToast("Open Android Settings → Notification access")
                    }
                }
            )

            // Primary 3-Tab Switcher
            PrimaryTabRow(
                selectedTabIndex = activeTab.ordinal,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                WaSuiteTab.entries.forEach { tab ->
                    val badgeCount = when (tab) {
                        WaSuiteTab.STATUSES -> state.statuses.size
                        WaSuiteTab.MESSAGES -> state.messages.size
                        WaSuiteTab.RECOVERED -> state.backedUpItems.size
                    }
                    Tab(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        text = {
                            Text(
                                text = if (badgeCount > 0) "${tab.label} ($badgeCount)" else tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("wa_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Tab Body
            when (activeTab) {
                WaSuiteTab.STATUSES -> StatusSaverTab(
                    statuses = state.statuses,
                    isLoading = state.isLoadingStatuses,
                    filterVideos = statusFilterVideos,
                    onFilterChange = { statusFilterVideos = it },
                    onRefresh = { suiteVm.refreshStatuses() },
                    onSelect = { previewStatus = it },
                    onSave = { suiteVm.saveStatus(it) },
                    onRepost = { item ->
                        val ok = WhatsAppIntentHelper.shareOrRepost(
                            context = context,
                            file = item.file,
                            sourceUri = item.contentUri,
                            mimeType = if (item.isVideo) "video/*" else "image/*",
                            targetWhatsApp = true,
                            preferBusiness = item.sourceLabel == "WA Business"
                        )
                        if (!ok) suiteVm.showToast("Could not share status")
                    }
                )

                WaSuiteTab.MESSAGES -> MessagesReaderTab(
                    messages = state.messages,
                    mediaItems = state.backedUpItems,
                    query = state.messageQuery,
                    hasNotificationAccess = state.hasNotificationAccess,
                    onQueryChange = { suiteVm.setMessageQuery(it) },
                    onEnableAccess = { WhatsAppIntentHelper.openNotificationListenerSettings(context) },
                    onCopy = { text ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("WhatsApp Message", text))
                        suiteVm.showToast("Message copied")
                    },
                    onShare = { text, targetWa ->
                        WhatsAppIntentHelper.shareOrRepost(
                            context = context,
                            text = text,
                            mimeType = "text/plain",
                            targetWhatsApp = targetWa
                        )
                    },
                    onPreviewMedia = { previewBackup = it },
                    onRestoreMedia = { suiteVm.restoreBackup(it) },
                    onShareMedia = { item ->
                        val mime = when (item.mediaType) {
                            WaMediaType.PHOTO -> "image/*"
                            WaMediaType.VIDEO -> "video/*"
                            WaMediaType.VOICE -> "audio/*"
                        }
                        WhatsAppIntentHelper.shareOrRepost(
                            context = context,
                            file = item.file,
                            mimeType = mime,
                            targetWhatsApp = false
                        )
                    },
                    onDeleteGroup = { suiteVm.deleteMessageGroup(it) },
                    onClearAll = { confirmClearMessages = true }
                )

                WaSuiteTab.RECOVERED -> RecoveredMediaTab(
                    autoBackupEnabled = state.autoBackupEnabled,
                    capMb = state.backupCapMb,
                    includeSent = state.backupIncludeSent,
                    photosEnabled = state.backupPhotosEnabled,
                    voiceEnabled = state.backupVoiceEnabled,
                    videosEnabled = state.backupVideosEnabled,
                    usedBytes = state.backupUsedBytes,
                    isScanning = state.isScanningBackup,
                    items = state.backedUpItems,
                    selectedType = backupFilterType,
                    onTypeChange = { backupFilterType = it },
                    onToggleAutoBackup = { suiteVm.setAutoBackupEnabled(it) },
                    onCapSelected = { suiteVm.setBackupCapMb(it) },
                    onToggleIncludeSent = { suiteVm.setIncludeSent(it) },
                    onToggleBackupType = { type, enabled -> suiteVm.setBackupTypeEnabled(type, enabled) },
                    onScanNow = { suiteVm.scanMediaBackupNow(silent = false) },
                    onClearAll = { confirmClearBackups = true },
                    onSelect = { previewBackup = it },
                    onRestore = { suiteVm.restoreBackup(it) },
                    onDelete = { suiteVm.deleteBackup(it) }
                )
            }
        }
    }

    // Preview Dialogs
    previewStatus?.let { item ->
        WhatsAppMediaPreviewDialog(
            title = item.name,
            sizeBytes = item.sizeBytes,
            mediaType = item.mediaType,
            file = item.file,
            contentUri = item.contentUri,
            saveLabel = "Save",
            onSave = { suiteVm.saveStatus(item) },
            onRepostWa = {
                WhatsAppIntentHelper.shareOrRepost(
                    context = context,
                    file = item.file,
                    sourceUri = item.contentUri,
                    mimeType = if (item.isVideo) "video/*" else "image/*",
                    targetWhatsApp = true,
                    preferBusiness = item.sourceLabel == "WA Business"
                )
            },
            onShare = {
                WhatsAppIntentHelper.shareOrRepost(
                    context = context,
                    file = item.file,
                    sourceUri = item.contentUri,
                    mimeType = if (item.isVideo) "video/*" else "image/*",
                    targetWhatsApp = false
                )
            },
            onDismiss = { previewStatus = null }
        )
    }

    previewBackup?.let { item ->
        val mime = when (item.mediaType) {
            WaMediaType.PHOTO -> "image/*"
            WaMediaType.VIDEO -> "video/*"
            WaMediaType.VOICE -> "audio/*"
        }
        WhatsAppMediaPreviewDialog(
            title = item.originalName,
            sizeBytes = item.sizeBytes,
            mediaType = item.mediaType,
            file = item.file,
            contentUri = null,
            saveLabel = "Restore",
            onSave = { suiteVm.restoreBackup(item) },
            onRepostWa = {
                WhatsAppIntentHelper.shareOrRepost(
                    context = context,
                    file = item.file,
                    mimeType = mime,
                    targetWhatsApp = true
                )
            },
            onShare = {
                WhatsAppIntentHelper.shareOrRepost(
                    context = context,
                    file = item.file,
                    mimeType = mime,
                    targetWhatsApp = false
                )
            },
            onDelete = if (!item.isLiveReference) {
                {
                    suiteVm.deleteBackup(item)
                    previewBackup = null
                }
            } else null,
            onDismiss = { previewBackup = null }
        )
    }

    if (confirmClearMessages) {
        AlertDialog(
            onDismissRequest = { confirmClearMessages = false },
            title = { Text("Clear saved messages?") },
            text = { Text("This deletes all locally captured WhatsApp notification logs on this device.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                    onClick = { confirmClearMessages = false; suiteVm.clearAllMessages() }
                ) { Text("Clear All") }
            },
            dismissButton = { TextButton(onClick = { confirmClearMessages = false }) { Text("Cancel") } }
        )
    }

    if (confirmClearBackups) {
        AlertDialog(
            onDismissRequest = { confirmClearBackups = false },
            title = { Text("Clear backup cache?") },
            text = { Text("Delete all cached copies inside OmniFiles private storage to free space? Your original files in WhatsApp folders will NOT be deleted.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                    onClick = { confirmClearBackups = false; suiteVm.clearAllBackups() }
                ) { Text("Clear Cache") }
            },
            dismissButton = { TextButton(onClick = { confirmClearBackups = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SetupWizardCard(
    hasStatusAccess: Boolean,
    hasNotificationAccess: Boolean,
    hasBusiness: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEnableStatusFolder: () -> Unit,
    onEnableBusinessFolder: () -> Unit,
    onEnableNotificationAccess: () -> Unit
) {
    val bothOk = hasStatusAccess && hasNotificationAccess
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(OledSurfaceContainer)
            .border(
                1.dp,
                if (bothOk) EmeraldMint.copy(alpha = 0.35f) else SolarAmber.copy(alpha = 0.45f),
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { if (bothOk) onToggleExpand() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (bothOk) Icons.Rounded.VerifiedUser else Icons.Rounded.Tune,
                contentDescription = null,
                tint = if (bothOk) EmeraldMint else SolarAmber,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (bothOk) "Setup Complete · All Connected" else "1-Tap Auto-Setup Checklist",
                style = MaterialTheme.typography.titleSmall,
                color = if (bothOk) EmeraldMint else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (bothOk) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle checklist",
                    tint = TextMuted
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                SetupChecklistRow(
                    title = "Status Folder Access",
                    subtitle = "Grant .Statuses folder once (persisted)",
                    connected = hasStatusAccess,
                    onClick = onEnableStatusFolder
                )
                if (hasBusiness) {
                    TextButton(
                        onClick = onEnableBusinessFolder,
                        modifier = Modifier.padding(start = 24.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Also add WA Business .Statuses")
                    }
                }
                SetupChecklistRow(
                    title = "Notification Access",
                    subtitle = "Capture deleted messages (works screen off)",
                    connected = hasNotificationAccess,
                    onClick = onEnableNotificationAccess
                )
            }
        }
    }
}

@Composable
private fun SetupChecklistRow(
    title: String,
    subtitle: String,
    connected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (connected) EmeraldMint else SolarAmber,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (connected) "Connected" else "Enable",
            style = MaterialTheme.typography.labelMedium,
            color = if (connected) EmeraldMint else MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusSaverTab(
    statuses: List<WhatsAppStatusItem>,
    isLoading: Boolean,
    filterVideos: Boolean,
    onFilterChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSelect: (WhatsAppStatusItem) -> Unit,
    onSave: (WhatsAppStatusItem) -> Unit,
    onRepost: (WhatsAppStatusItem) -> Unit
) {
    val imagesCount = statuses.count { !it.isVideo }
    val videosCount = statuses.count { it.isVideo }
    val filtered = remember(statuses, filterVideos) {
        statuses.filter { it.isVideo == filterVideos }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !filterVideos,
                onClick = { onFilterChange(false) },
                label = { Text("Images ($imagesCount)") },
                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = filterVideos,
                onClick = { onFilterChange(true) },
                label = { Text("Videos ($videosCount)") },
                leadingIcon = { Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            if (filterVideos) Icons.Rounded.VideoLibrary else Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(52.dp)
                        )
                        Text(
                            "No ${if (filterVideos) "video" else "image"} statuses found",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "View a status in WhatsApp first, then pull to refresh here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(148.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { item ->
                        MediaGridTile(
                            key = item.id,
                            file = item.file,
                            contentUri = item.contentUri,
                            isVideo = item.isVideo,
                            badgeLabel = item.sourceLabel,
                            sizeLabel = FormatUtils.formatSize(item.sizeBytes),
                            onClick = { onSelect(item) },
                            onPrimaryAction = { onSave(item) },
                            primaryIcon = Icons.Rounded.Download,
                            primaryDesc = "Save to gallery",
                            onSecondaryAction = { onRepost(item) },
                            secondaryIcon = Icons.AutoMirrored.Rounded.Send,
                            secondaryDesc = "Repost to WhatsApp"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessagesReaderTab(
    messages: List<WhatsAppMessageRecord>,
    mediaItems: List<BackedUpMediaItem>,
    query: String,
    hasNotificationAccess: Boolean,
    onQueryChange: (String) -> Unit,
    onEnableAccess: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String, Boolean) -> Unit,
    onPreviewMedia: (BackedUpMediaItem) -> Unit,
    onRestoreMedia: (BackedUpMediaItem) -> Unit,
    onShareMedia: (BackedUpMediaItem) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onClearAll: () -> Unit
) {
    val grouped = remember(messages) {
        messages.groupBy { it.groupKey }.entries.sortedByDescending { e -> e.value.maxOf { it.timestampMs } }
    }
    val mediaByPath = remember(mediaItems) { mediaItems.associateBy { it.file.absolutePath } }
    val matchCandidates = remember(mediaItems) {
        mediaItems.map { MediaMatchCandidate(it.file.absolutePath, it.mediaType, it.lastModifiedMs) }
    }
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search sender or text…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (messages.isNotEmpty()) {
                IconButton(onClick = onClearAll, modifier = Modifier.testTag("wa_clear_messages")) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history", tint = CoralRed)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Saves non-muted text notifications locally (max 500 messages). Works even when the screen is off.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Spacer(Modifier.height(8.dp))

        if (grouped.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.MarkChatUnread, contentDescription = null, tint = TextMuted, modifier = Modifier.size(48.dp))
                    Text(
                        if (hasNotificationAccess) "No captured messages yet" else "Enable Notification Access",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (hasNotificationAccess) "Incoming WhatsApp text notifications will appear here automatically."
                        else "Turn on Notification Access so OmniFiles can keep a local copy even if a sender deletes a message.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                    if (!hasNotificationAccess) {
                        Button(onClick = onEnableAccess) { Text("Enable Notification Access") }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(grouped, key = { it.key }) { (groupKey, groupMsgs) ->
                    val isExpanded = groupKey in expandedGroups || grouped.size == 1 || query.isNotBlank()
                    val latest = groupMsgs.first()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(OledSurfaceContainer)
                            .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedGroups = if (isExpanded) expandedGroups - groupKey else expandedGroups + groupKey
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldMint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = groupKey.take(1).uppercase(),
                                    color = EmeraldMint,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(groupKey, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${groupMsgs.size} msg • ${latest.sourceLabel} • ${WhatsAppTimeFormatter.formatHeaderTimestamp(latest.timestampMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onDeleteGroup(groupKey) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete chat log", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                            Icon(
                                if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = TextMuted
                            )
                        }
                        if (!isExpanded) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                latest.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = OledOutlineVariant.copy(alpha = 0.6f))
                            Spacer(Modifier.height(6.dp))
                            groupMsgs.forEach { msg ->
                                val mediaHint = remember(msg.text) { WhatsAppMediaMatcher.detectMediaHint(msg.text) }
                                val matchedMedia = remember(msg.id, msg.timestampMs, msg.text, matchCandidates) {
                                    if (mediaHint != null) {
                                        WhatsAppMediaMatcher.findBestMatchId(msg, matchCandidates)?.let { mediaByPath[it] }
                                    } else null
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)
                                ) {
                                    if (msg.chatGroup.isNotBlank() && msg.sender != msg.chatGroup) {
                                        Text(msg.sender, style = MaterialTheme.typography.labelSmall, color = EmeraldMint)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (mediaHint != null) {
                                            Icon(
                                                imageVector = when (mediaHint) {
                                                    WaMediaType.PHOTO -> Icons.Rounded.Image
                                                    WaMediaType.VIDEO -> Icons.Rounded.Movie
                                                    WaMediaType.VOICE -> Icons.Rounded.GraphicEq
                                                },
                                                contentDescription = mediaHint.label,
                                                tint = if (matchedMedia != null) EmeraldMint else TextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(msg.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    }
                                    if (matchedMedia != null) {
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 6.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(OledSurfaceContainer)
                                                .border(1.dp, OledOutlineVariant, RoundedCornerShape(10.dp))
                                                .clickable { onPreviewMedia(matchedMedia) }
                                                .padding(start = 10.dp, end = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = matchedMedia.originalName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (matchedMedia.isLiveReference) "Live • ${FormatUtils.formatSize(matchedMedia.sizeBytes)}"
                                                    else "Recovered • ${FormatUtils.formatSize(matchedMedia.sizeBytes)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (matchedMedia.isLiveReference) CobaltBlue else EmeraldMint
                                                )
                                            }
                                            IconButton(onClick = { onPreviewMedia(matchedMedia) }) {
                                                Icon(
                                                    imageVector = if (matchedMedia.mediaType == WaMediaType.PHOTO) Icons.Rounded.Visibility else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (matchedMedia.mediaType == WaMediaType.PHOTO) "Preview" else "Play",
                                                    tint = EmeraldMint,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(onClick = { onRestoreMedia(matchedMedia) }) {
                                                Icon(Icons.Rounded.Download, contentDescription = "Restore", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onShareMedia(matchedMedia) }) {
                                                Icon(Icons.Rounded.Share, contentDescription = "Share media", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            WhatsAppTimeFormatter.formatMessageTimestamp(msg.timestampMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { onCopy(msg.text) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onShare(msg.text, true) }) {
                                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Repost to WA", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onShare(msg.text, false) }) {
                                            Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveredMediaTab(
    autoBackupEnabled: Boolean,
    capMb: Int,
    includeSent: Boolean,
    photosEnabled: Boolean,
    voiceEnabled: Boolean,
    videosEnabled: Boolean,
    usedBytes: Long,
    isScanning: Boolean,
    items: List<BackedUpMediaItem>,
    selectedType: WaMediaType,
    onTypeChange: (WaMediaType) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onCapSelected: (Int) -> Unit,
    onToggleIncludeSent: (Boolean) -> Unit,
    onToggleBackupType: (WaMediaType, Boolean) -> Unit,
    onScanNow: () -> Unit,
    onClearAll: () -> Unit,
    onSelect: (BackedUpMediaItem) -> Unit,
    onRestore: (BackedUpMediaItem) -> Unit,
    onDelete: (BackedUpMediaItem) -> Unit
) {
    val capBytes = capMb.toLong() * 1024L * 1024L
    val progress = (usedBytes.toFloat() / capBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val filtered = remember(items, selectedType) { items.filter { it.mediaType == selectedType } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(OledSurfaceContainer)
                    .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Zero-Waste Auto-Backup", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Dedup + 7-day auto-prune · OFF by default",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Switch(
                        checked = autoBackupEnabled,
                        onCheckedChange = onToggleAutoBackup,
                        modifier = Modifier.testTag("wa_autobackup_switch")
                    )
                }
                Text("Backup Types", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = photosEnabled,
                        onClick = { onToggleBackupType(WaMediaType.PHOTO, !photosEnabled) },
                        label = { Text("Photos") }
                    )
                    FilterChip(
                        selected = voiceEnabled,
                        onClick = { onToggleBackupType(WaMediaType.VOICE, !voiceEnabled) },
                        label = { Text("Voice Notes") }
                    )
                    FilterChip(
                        selected = videosEnabled,
                        onClick = { onToggleBackupType(WaMediaType.VIDEO, !videosEnabled) },
                        label = { Text("Videos") }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Cap:", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    WhatsAppConstants.STORAGE_CAP_OPTIONS_MB.forEach { mb ->
                        FilterChip(
                            selected = capMb == mb,
                            onClick = { onCapSelected(mb) },
                            label = { Text("$mb MB") }
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Used Space: ${WhatsAppTimeFormatter.formatMbCompact(usedBytes)} / $capMb MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (progress > 0.85f) CoralRed else TextMuted,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onToggleIncludeSent(!includeSent) }) {
                        Text(if (includeSent) "Sent: Included" else "Sent: Skipped", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onScanNow,
                        enabled = autoBackupEnabled && !isScanning,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isScanning) "Scanning…" else "Scan Now")
                    }
                    OutlinedButton(
                        onClick = onClearAll,
                        enabled = usedBytes > 0L,
                        modifier = Modifier.testTag("wa_clear_cache_button")
                    ) {
                        Text("Clear Cache", color = if (usedBytes > 0L) CoralRed else TextMuted)
                    }
                }
                Text(
                    "Recovers media downloaded to your device while Auto-Backup is ON. Media deleted before download or View Once files cannot be recovered without root.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WaMediaType.entries.forEach { type ->
                    val count = items.count { it.mediaType == type }
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { onTypeChange(type) },
                        label = { Text("${type.label} ($count)") }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (autoBackupEnabled) "No ${selectedType.label.lowercase()} found yet."
                        else "Turn on Auto-Backup above to protect newly downloaded media.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(filtered, key = { it.file.absolutePath }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OledSurfaceContainer)
                        .clickable { onSelect(item) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.mediaType == WaMediaType.VOICE) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CyberViolet.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CyberViolet)
                        }
                    } else {
                        CachedThumbBox(
                            cacheKey = item.file.absolutePath,
                            file = item.file,
                            contentUri = null,
                            isVideo = item.mediaType == WaMediaType.VIDEO,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.originalName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${FormatUtils.formatSize(item.sizeBytes)} · ${WhatsAppTimeFormatter.formatHeaderTimestamp(item.lastModifiedMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = if (item.isLiveReference) "Live" else "Recovered",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.isLiveReference) CobaltBlue else EmeraldMint,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = { onRestore(item) }) {
                        Icon(Icons.Rounded.Download, contentDescription = "Restore", tint = EmeraldMint)
                    }
                    if (!item.isLiveReference) {
                        IconButton(onClick = { onDelete(item) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete cached copy", tint = CoralRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaGridTile(
    key: String,
    file: java.io.File?,
    contentUri: android.net.Uri?,
    isVideo: Boolean,
    badgeLabel: String,
    sizeLabel: String,
    onClick: () -> Unit,
    onPrimaryAction: () -> Unit,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    primaryDesc: String,
    onSecondaryAction: () -> Unit,
    secondaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    secondaryDesc: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(OledSurfaceContainer)
            .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(Color.Black)
        ) {
            CachedThumbBox(
                cacheKey = key,
                file = file,
                contentUri = contentUri,
                isVideo = isVideo,
                modifier = Modifier.fillMaxSize()
            )
            if (isVideo) {
                Icon(
                    Icons.Rounded.PlayCircleFilled,
                    contentDescription = "Video",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(38.dp).align(Alignment.Center)
                )
            }
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
            ) {
                Text(
                    badgeLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                sizeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onSecondaryAction) {
                Icon(secondaryIcon, contentDescription = secondaryDesc, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onPrimaryAction) {
                Icon(primaryIcon, contentDescription = primaryDesc, tint = EmeraldMint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun CachedThumbBox(
    cacheKey: String,
    file: java.io.File?,
    contentUri: android.net.Uri?,
    isVideo: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bmp by remember(cacheKey) { mutableStateOf<Bitmap?>(WhatsAppThumbCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (bmp == null) {
            bmp = WhatsAppThumbCache.load(context, cacheKey, file, contentUri, isVideo)
        }
    }
    Box(modifier = modifier.background(OledSurfaceHigh), contentAlignment = Alignment.Center) {
        val loaded = bmp
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (isVideo) Icons.Rounded.Movie else Icons.Rounded.Image,
                contentDescription = null,
                tint = TextMuted
            )
        }
    }
}
