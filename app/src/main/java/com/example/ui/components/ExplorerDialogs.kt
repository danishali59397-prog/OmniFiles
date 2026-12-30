package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.files.BatchRenamerEngine
import com.example.data.files.FileRepository
import com.example.data.model.*
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.OledOutlineVariant
import com.example.ui.theme.OledSurfaceContainer
import com.example.utils.FormatUtils

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String = "",
    placeholder: String = "",
    confirmLabel: String = "Confirm",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                placeholder = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CreateArchiveDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, level: CompressionLevel, password: String?, splitMb: Long) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var level by remember { mutableStateOf(CompressionLevel.NORMAL) }
    var password by remember { mutableStateOf("") }
    var splitMb by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create ZIP Archive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Compression level", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompressionLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = level == lvl,
                            onClick = { level = lvl },
                            label = { Text(lvl.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("AES-256 Password (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = splitMb,
                    onValueChange = { splitMb = it.filter(Char::isDigit) },
                    label = { Text("Split size in MB (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val split = splitMb.toLongOrNull() ?: 0L
                    onCreate(name.trim().ifEmpty { "archive.zip" }, level, password.ifBlank { null }, split)
                }
            ) { Text("Compress") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ExtractArchiveDialog(
    archiveName: String,
    defaultDestDir: String,
    onDismiss: () -> Unit,
    onExtract: (destDir: String, password: String?) -> Unit
) {
    val folderName = archiveName.substringBeforeLast('.')
    var mode by remember { mutableStateOf(0) } // 0 = Here, 1 = Folder/, 2 = Custom
    var customPath by remember { mutableStateOf("$defaultDestDir/$folderName") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extract $archiveName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Here") })
                    FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Folder/") })
                    FilterChip(selected = mode == 2, onClick = { mode = 2 }, label = { Text("Custom") })
                }
                if (mode == 2) {
                    OutlinedTextField(
                        value = customPath,
                        onValueChange = { customPath = it },
                        label = { Text("Destination path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (if encrypted)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dest = when (mode) {
                        0 -> defaultDestDir
                        1 -> "$defaultDestDir/$folderName"
                        else -> customPath.trim().ifEmpty { defaultDestDir }
                    }
                    onExtract(dest, password.ifBlank { null })
                }
            ) { Text("Extract") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun BatchRenameDialog(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onApply: (List<RenamePreview>) -> Unit
) {
    var rule by remember { mutableStateOf(BatchRenameRule()) }
    val previews by remember(items, rule) {
        derivedStateOf { BatchRenamerEngine.preview(items, rule) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Rename (${items.size} items)") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RenameMode.entries.forEach { m ->
                        FilterChip(
                            selected = rule.mode == m,
                            onClick = { rule = rule.copy(mode = m) },
                            label = { Text(m.label) }
                        )
                    }
                }
                when (rule.mode) {
                    RenameMode.PREFIX_SUFFIX -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = rule.prefix,
                                onValueChange = { rule = rule.copy(prefix = it) },
                                label = { Text("Prefix") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = rule.suffix,
                                onValueChange = { rule = rule.copy(suffix = it) },
                                label = { Text("Suffix") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    RenameMode.SEQUENTIAL -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = rule.seqBaseName,
                                onValueChange = { rule = rule.copy(seqBaseName = it) },
                                label = { Text("Base") },
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                            OutlinedTextField(
                                value = rule.seqStart.toString(),
                                onValueChange = { rule = rule.copy(seqStart = it.toIntOrNull() ?: 1) },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                    }
                    RenameMode.FIND_REPLACE -> {
                        OutlinedTextField(
                            value = rule.findText,
                            onValueChange = { rule = rule.copy(findText = it) },
                            label = { Text("Find") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = rule.replaceText,
                            onValueChange = { rule = rule.copy(replaceText = it) },
                            label = { Text("Replace with") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = rule.useRegex,
                                onCheckedChange = { rule = rule.copy(useRegex = it) }
                            )
                            Text("Use Regular Expression", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    RenameMode.CASE -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CaseMode.entries.forEach { c ->
                                FilterChip(
                                    selected = rule.caseMode == c,
                                    onClick = { rule = rule.copy(caseMode = c) },
                                    label = { Text(c.label) }
                                )
                            }
                        }
                    }
                    RenameMode.EXTENSION -> {
                        OutlinedTextField(
                            value = rule.newExtension,
                            onValueChange = { rule = rule.copy(newExtension = it) },
                            label = { Text("New extension (e.g. jpg)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                HorizontalDivider(color = OledOutlineVariant)
                Text("Live Preview", style = MaterialTheme.typography.labelLarge)
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(previews) { p ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(OledSurfaceContainer)
                                .padding(8.dp)
                        ) {
                            Text(p.original.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "→ ${p.newName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (p.hasConflict) CoralRed else EmeraldMint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(previews) }) { Text("Rename All") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PropertiesHashDialog(
    item: FileItem,
    repo: FileRepository,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var folderSize by remember { mutableStateOf<Long?>(null) }
    var symlinkTarget by remember { mutableStateOf<String?>(null) }
    var hashReport by remember { mutableStateOf<HashReport?>(null) }
    var isHashing by remember { mutableStateOf(false) }
    var compareInput by remember { mutableStateOf("") }

    LaunchedEffect(item.path) {
        if (item.isDirectory && !item.isInsideArchive) folderSize = repo.getFolderSize(item.path)
        if (item.isSymlink) symlinkTarget = repo.getSymlinkTarget(item.path)
    }

    LaunchedEffect(isHashing) {
        if (isHashing && !item.isDirectory && !item.isInsideArchive) {
            repo.computeHashes(item.path).onSuccess { hashReport = it }
            isHashing = false
        }
    }

    val matchLabel = remember(compareInput, hashReport) {
        val clean = compareInput.trim().lowercase()
        val r = hashReport ?: return@remember null
        if (clean.isEmpty()) null
        else when (clean) {
            r.md5 -> "MD5 Match ✓"
            r.sha1 -> "SHA-1 Match ✓"
            r.sha256 -> "SHA-256 Match ✓"
            else -> "No Match ✗"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropRow("Path", item.path)
                PropRow("Type", item.category.label)
                PropRow("Size", if (item.isDirectory) (folderSize?.let { FormatUtils.formatSize(it) } ?: "Calculating…") else "${FormatUtils.formatSize(item.size)} (${item.size} B)")
                PropRow("Modified", FormatUtils.formatDate(item.lastModified))
                PropRow("Permissions", "${if (item.isReadable) "r" else "-"}${if (item.isWritable) "w" else "-"}")
                if (symlinkTarget != null) PropRow("Symlink Target", symlinkTarget!!)

                if (!item.isDirectory && !item.isInsideArchive) {
                    HorizontalDivider(color = OledOutlineVariant)
                    if (hashReport == null) {
                        Button(
                            onClick = { isHashing = true },
                            enabled = !isHashing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isHashing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Computing checksums…")
                            } else {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Compute MD5 / SHA-1 / SHA-256")
                            }
                        }
                    } else {
                        val r = hashReport!!
                        HashRow("MD5", r.md5) { clipboard.setText(AnnotatedString(r.md5)) }
                        HashRow("SHA-1", r.sha1) { clipboard.setText(AnnotatedString(r.sha1)) }
                        HashRow("SHA-256", r.sha256) { clipboard.setText(AnnotatedString(r.sha256)) }
                        OutlinedTextField(
                            value = compareInput,
                            onValueChange = { compareInput = it },
                            label = { Text("Paste checksum to verify") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (matchLabel != null) {
                            val ok = matchLabel.contains("Match ✓")
                            Text(
                                matchLabel,
                                color = if (ok) EmeraldMint else CoralRed,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun PropRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun HashRow(label: String, hash: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(OledSurfaceContainer)
            .border(1.dp, OledOutlineVariant, RoundedCornerShape(8.dp))
            .clickable(onClick = onCopy)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(hash, fontFamily = JetBrainsMonoFont, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
