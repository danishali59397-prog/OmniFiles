package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.data.model.AppDestination
import com.example.data.model.Bookmark
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.OledSurfaceContainer

private data class PaletteAction(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onRun: () -> Unit
)

/**
 * Fast '>' Power Command Palette to jump to any Pro tool or pinned folder in 1 tap.
 */
@Composable
fun CommandPaletteDialog(
    bookmarks: List<Bookmark>,
    onNavigate: (AppDestination) -> Unit,
    onOpenFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }

    val actions = remember(bookmarks) {
        buildList {
            add(PaletteAction("PDF Studio", "Merge, Split, Images→PDF, Scan Filters", Icons.Rounded.PictureAsPdf) { onNavigate(AppDestination.PdfStudio()) })
            add(PaletteAction("EXIF Scrubber & Compressor", "Strip GPS, convert JPEG/PNG/WebP", Icons.Rounded.CleaningServices) { onNavigate(AppDestination.ExifCompressor()) })
            add(PaletteAction("Text / Code Diff", "Compare 2 files side-by-side", Icons.Rounded.Difference) { onNavigate(AppDestination.DiffViewer()) })
            add(PaletteAction("Folder Compare & Sync", "1-way smart sync with dry-run", Icons.Rounded.SyncAlt) { onNavigate(AppDestination.FolderSync()) })
            add(PaletteAction("Media Trimmer & Inspector", "Lossless MP4/M4A trim, frame grab", Icons.Rounded.ContentCut) { onNavigate(AppDestination.MediaToolkit()) })
            add(PaletteAction("Auto-Pilot Rules", "1-tap smart folder rules + Undo", Icons.Rounded.Bolt) { onNavigate(AppDestination.AutoPilot) })
            add(PaletteAction("File Splitter & Shredder", "Split/rejoin + zero-trace shred", Icons.Rounded.Security) { onNavigate(AppDestination.SplitterShredder()) })
            add(PaletteAction("Power Tools & Treemap", "Storage Analyzer, Duplicates, OmniDrop", Icons.Rounded.Handyman) { onNavigate(AppDestination.Tools) })
            add(PaletteAction("Private Vault", "AES-256 hardware-encrypted vault", Icons.Rounded.Lock) { onNavigate(AppDestination.Vault) })
            add(PaletteAction("Settings", "OLED theme, SAF grants, Auto-Updater", Icons.Rounded.Settings) { onNavigate(AppDestination.Settings) })
            bookmarks.forEach { bm ->
                add(PaletteAction("Jump: ${bm.name}", bm.path, Icons.Rounded.Folder) { onOpenFolder(bm.path) })
            }
        }
    }

    val filtered = remember(query, actions) {
        val clean = query.trim().removePrefix(">").trim()
        if (clean.isEmpty()) actions
        else actions.filter { it.title.contains(clean, true) || it.subtitle.contains(clean, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Command Palette") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("> Jump to tool or folder…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.title + it.subtitle }) { act ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceContainer)
                                .clickable {
                                    act.onRun()
                                    onDismiss()
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(act.icon, contentDescription = null, tint = EmeraldMint, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(act.title, style = MaterialTheme.typography.titleSmall)
                                Text(act.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
