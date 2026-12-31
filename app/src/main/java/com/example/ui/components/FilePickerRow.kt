package com.example.ui.components

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.OledOutlineVariant
import com.example.ui.theme.OledSurfaceContainer
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Represents a file chosen via SAF document picker OR pre-loaded from Explorer.
 */
data class PickedFileEntry(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val isTempCache: Boolean = false
) {
    companion object {
        fun fromPath(path: String): PickedFileEntry {
            val f = File(path)
            return PickedFileEntry(
                path = path,
                displayName = f.name.ifBlank { path },
                sizeBytes = if (f.exists()) f.length() else 0L,
                isTempCache = false
            )
        }
    }
}

/**
 * Reusable SAF file picker with removable chips (name + size) and optional manual path entry.
 * Copies selected `content://` URIs safely on Dispatchers.IO using a 64KB buffer for Android 11–17+.
 */
@Composable
fun FilePickerRow(
    selectedFiles: List<PickedFileEntry>,
    mimeTypes: Array<String>,
    multiple: Boolean,
    buttonLabel: String,
    buttonIcon: ImageVector = Icons.Rounded.FileOpen,
    cacheSubDir: String = "tool_picks",
    manualPathLabel: String = "Or enter file path manually",
    allowManualPath: Boolean = true,
    enabled: Boolean = true,
    testTagPrefix: String = "file_picker",
    onFilesAdded: (List<PickedFileEntry>) -> Unit,
    onFileRemoved: (Int) -> Unit,
    onClearAll: (() -> Unit)? = null,
    onError: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isImporting by remember { mutableStateOf(false) }
    var showManual by remember { mutableStateOf(false) }
    var manualPath by remember { mutableStateOf("") }

    val multiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            val entries = copyUrisToTempCache(context, uris, cacheSubDir)
            isImporting = false
            if (entries.isNotEmpty()) {
                onFilesAdded(entries)
            } else {
                onError?.invoke("Could not read selected file(s)")
            }
        }
    }

    val singleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            val entries = copyUrisToTempCache(context, listOf(uri), cacheSubDir)
            isImporting = false
            if (entries.isNotEmpty()) {
                onFilesAdded(entries)
            } else {
                onError?.invoke("Could not read selected file")
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (multiple) multiLauncher.launch(mimeTypes)
                    else singleLauncher.launch(mimeTypes)
                },
                enabled = enabled && !isImporting,
                modifier = Modifier.weight(1f).height(48.dp).testTag("${testTagPrefix}_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(buttonIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isImporting) "Loading…" else buttonLabel,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (allowManualPath) {
                FilledTonalIconButton(
                    onClick = { showManual = !showManual },
                    modifier = Modifier.testTag("${testTagPrefix}_manual_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "Manual path entry",
                        tint = if (showManual) EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        AnimatedVisibility(visible = allowManualPath && showManual) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = manualPath,
                    onValueChange = { manualPath = it },
                    label = { Text(manualPathLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("${testTagPrefix}_manual_input")
                )
                FilledTonalIconButton(
                    onClick = {
                        val trimmed = manualPath.trim()
                        if (trimmed.isNotEmpty()) {
                            onFilesAdded(listOf(PickedFileEntry.fromPath(trimmed)))
                            manualPath = ""
                        }
                    },
                    enabled = manualPath.isNotBlank()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add path")
                }
            }
        }

        if (selectedFiles.isNotEmpty()) {
            if (multiple && selectedFiles.size > 1 && onClearAll != null) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Selected (${selectedFiles.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearAll) { Text("Clear all", color = CoralRed) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                selectedFiles.forEachIndexed { idx, entry ->
                    val sizeStr = if (entry.sizeBytes > 0L) " · ${FormatUtils.formatSize(entry.sizeBytes)}" else ""
                    Surface(
                        color = OledSurfaceContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, OledOutlineVariant, RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.InsertDriveFile,
                                contentDescription = null,
                                tint = EmeraldMint,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${entry.displayName}$sizeStr",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onFileRemoved(idx) }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove ${entry.displayName}",
                                    tint = CoralRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

suspend fun copyUrisToTempCache(
    context: Context,
    uris: List<Uri>,
    subDir: String
): List<PickedFileEntry> = withContext(Dispatchers.IO) {
    val cacheDir = File(context.cacheDir, subDir).apply { mkdirs() }
    val buffer = ByteArray(64 * 1024)
    val out = mutableListOf<PickedFileEntry>()
    for (uri in uris) {
        val (rawName, rawSize) = querySafMeta(context, uri)
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file_${System.currentTimeMillis()}" }
        val target = File(cacheDir, "${System.nanoTime()}_$safeName")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
                true
            } ?: false
        }.getOrDefault(false)
        if (ok && target.exists() && target.length() > 0L) {
            out.add(
                PickedFileEntry(
                    path = target.absolutePath,
                    displayName = rawName.ifBlank { safeName },
                    sizeBytes = if (rawSize > 0L) rawSize else target.length(),
                    isTempCache = true
                )
            )
        } else {
            target.delete()
        }
    }
    out
}

private fun querySafMeta(context: Context, uri: Uri): Pair<String, Long> {
    var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    var size = 0L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
                if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
            }
        }
    }
    return name to size
}
