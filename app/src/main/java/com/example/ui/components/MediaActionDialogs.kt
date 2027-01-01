package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.files.CompressionPreset
import com.example.data.files.PdfAndCompressHelper
import com.example.data.model.FileItem
import com.example.utils.FormatUtils

/**
 * Simple 1-tap Photos-to-PDF filename dialog (saves to Documents/OmniFiles_PDF/).
 */
@Composable
fun PhotosToPdfDialog(
    imageCount: Int,
    onDismiss: () -> Unit,
    onCreate: (fileName: String) -> Unit
) {
    var name by remember { mutableStateOf("Photos_${System.currentTimeMillis() / 1000}") }
    val previewName = PdfAndCompressHelper.sanitizePdfFileName(name)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Create PDF ($imageCount photo${if (imageCount == 1) "" else "s"})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("PDF file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Saves as Documents/OmniFiles_PDF/$previewName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name) }) { Text("Create PDF") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Simple 3-preset Batch Photo Compressor dialog with live estimated savings.
 */
@Composable
fun QuickCompressPhotosDialog(
    imageCount: Int,
    totalBytes: Long,
    onDismiss: () -> Unit,
    onCompress: (preset: CompressionPreset, replaceOriginal: Boolean) -> Unit
) {
    var selected by remember { mutableStateOf(CompressionPreset.BALANCED) }
    var replaceOriginal by remember { mutableStateOf(false) }
    val estSaved = PdfAndCompressHelper.estimateSavingsBytes(totalBytes, selected)
    val estAfter = PdfAndCompressHelper.estimateCompressedBytes(totalBytes, selected)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = { Icon(Icons.Rounded.PhotoSizeSelectLarge, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Compress $imageCount photo${if (imageCount == 1) "" else "s"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CompressionPreset.entries.forEach { preset ->
                    val active = selected == preset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { selected = preset }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = active, onClick = { selected = preset })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            if (totalBytes > 0L) {
                                Text(
                                    "Est. ~${FormatUtils.formatSize(PdfAndCompressHelper.estimateCompressedBytes(totalBytes, preset))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (totalBytes > 0L) {
                    Text(
                        "Current: ${FormatUtils.formatSize(totalBytes)}  →  Est. ~${FormatUtils.formatSize(estAfter)} (save ~${FormatUtils.formatSize(estSaved)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Replace original photos",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = replaceOriginal, onCheckedChange = { replaceOriginal = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onCompress(selected, replaceOriginal) }) { Text("Compress") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Clean, calm file details dialog without intimidating hash/EXIF clutter.
 */
@Composable
fun FileDetailsDialog(
    item: FileItem,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Type", if (item.isDirectory) "Folder" else item.category.label)
                DetailRow(
                    "Size",
                    if (item.isDirectory) (if (item.childCount >= 0) "${item.childCount} items" else "Folder")
                    else FormatUtils.formatSize(item.size)
                )
                DetailRow("Modified", FormatUtils.formatShortDate(item.lastModified))
                if (item.extension.isNotBlank() && !item.isDirectory) {
                    DetailRow("Extension", ".${item.extension.lowercase()}")
                }
                DetailRow("Location", item.path.substringBeforeLast('/', "/"))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
