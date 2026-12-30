package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.SocialMediaBucket
import com.example.data.engines.SocialMediaGroup
import com.example.data.model.FileItem
import com.example.ui.components.FileIconBadge
import com.example.ui.components.FileListRow
import com.example.ui.components.QuickPeekDialog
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
    BackHandler(onBack = onBack)
    val report = state.socialCleanerReport
    var selectedBucket by remember { mutableStateOf<SocialMediaBucket?>(null) }
    var confirmTrashBucket by remember { mutableStateOf<SocialMediaBucket?>(null) }
    var peekTarget by remember { mutableStateOf<FileItem?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (selectedBucket != null) selectedBucket = null else onBack()
            }, modifier = Modifier.testTag("social_cleaner_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    selectedBucket?.let { "${it.source} · ${it.group.label}" } ?: "Social Media Cleaner",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    "WhatsApp & Telegram • Safe Recycle Bin cleanup",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            IconButton(onClick = { vm.scanSocialMedia() }, enabled = !state.isScanningSocial) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
            }
        }

        if (state.isScanningSocial) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }

        val activeBucket = selectedBucket
        if (activeBucket != null) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Button(
                        onClick = { confirmTrashBucket = activeBucket },
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Move All to Recycle Bin (${FormatUtils.formatSize(activeBucket.totalBytes)})")
                    }
                }
                items(activeBucket.files, key = { it.path }) { file ->
                    FileListRow(
                        item = file,
                        isSelected = false,
                        thumbnailLoader = vm.thumbnailLoader,
                        onClick = { vm.onItemClick(file) },
                        onLongClick = { peekTarget = file },
                        onMoreClick = { peekTarget = file }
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
                            .border(1.dp, EmeraldMint.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    ) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = EmeraldMint, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(FormatUtils.formatSize(report.totalBytes), style = MaterialTheme.typography.headlineSmall, color = EmeraldMint)
                                Text(
                                    "${report.totalFiles} files across ${report.scannedSources.joinToString(", ").ifBlank { "WhatsApp & Telegram" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
                items(report.buckets, key = { "${it.source}_${it.group.name}" }) { bucket ->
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
                            .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
                            .clickable { selectedBucket = bucket }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = tint)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${bucket.source} · ${bucket.group.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("${bucket.files.size} items · ${FormatUtils.formatSize(bucket.totalBytes)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        IconButton(onClick = { confirmTrashBucket = bucket }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Move to Trash", tint = CoralRed)
                        }
                    }
                }
                if (!state.isScanningSocial && report.buckets.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "No WhatsApp or Telegram media found (or grant folder access in Settings).",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                }
            }
        }
    }

    confirmTrashBucket?.let { bucket ->
        AlertDialog(
            onDismissRequest = { confirmTrashBucket = null },
            title = { Text("Move to Recycle Bin?") },
            text = {
                Text("Move ${bucket.files.size} ${bucket.source} ${bucket.group.label.lowercase()} (${FormatUtils.formatSize(bucket.totalBytes)}) to Recycle Bin? You can restore them anytime within 30 days.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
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

    peekTarget?.let { target ->
        QuickPeekDialog(
            item = target,
            vm = vm,
            onOpenFull = { vm.onItemClick(target); peekTarget = null },
            onDismiss = { peekTarget = null }
        )
    }
}

@Composable
fun CategoryBrowserScreen(
    title: String,
    state: OmniUiState,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var peekTarget by remember { mutableStateOf<FileItem?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("category_browser_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("${state.categoryItems.size} file(s)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
        if (state.isLoadingCategory) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.categoryItems, key = { it.path }) { item ->
                    FileListRow(
                        item = item,
                        isSelected = false,
                        thumbnailLoader = vm.thumbnailLoader,
                        onClick = { vm.onItemClick(item) },
                        onLongClick = { peekTarget = item },
                        onMoreClick = { peekTarget = item }
                    )
                }
            }
        }
    }

    peekTarget?.let { target ->
        QuickPeekDialog(
            item = target,
            vm = vm,
            onOpenFull = { vm.onItemClick(target); peekTarget = null },
            onDismiss = { peekTarget = null }
        )
    }
}
