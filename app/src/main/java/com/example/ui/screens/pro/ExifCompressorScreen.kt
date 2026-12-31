package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.ExifAuditReport
import com.example.data.engines.ResolutionCap
import com.example.data.engines.TargetImageFormat
import com.example.ui.components.FilePickerRow
import com.example.ui.components.PickedFileEntry
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ExifCompressorScreen(
    initialPaths: List<String>,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val selectedFiles = remember {
        mutableStateListOf<PickedFileEntry>().apply {
            initialPaths.forEach { add(PickedFileEntry.fromPath(it)) }
        }
    }
    var reports by remember { mutableStateOf<List<ExifAuditReport>>(emptyList()) }
    var backupBeforeStrip by remember { mutableStateOf(true) }
    var format by remember { mutableStateOf(TargetImageFormat.WEBP) }
    var quality by remember { mutableFloatStateOf(80f) }
    var cap by remember { mutableStateOf(ResolutionCap.P1080) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            selectedFiles.filter { it.isTempCache }.forEach { runCatching { File(it.path).delete() } }
        }
    }

    val currentPaths by remember { derivedStateOf { selectedFiles.map { it.path } } }

    LaunchedEffect(currentPaths) {
        reports = if (currentPaths.isNotEmpty()) {
            vm.exifEngine.inspectExif(currentPaths)
        } else {
            emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("EXIF Scrubber & Compressor", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilePickerRow(
                selectedFiles = selectedFiles,
                mimeTypes = arrayOf("image/*"),
                multiple = true,
                buttonLabel = "Select Images",
                buttonIcon = Icons.Rounded.PhotoLibrary,
                cacheSubDir = "exif_picks",
                manualPathLabel = "Add image path manually",
                enabled = !busy,
                testTagPrefix = "exif_picker",
                onFilesAdded = { added ->
                    val existing = selectedFiles.map { it.displayName to it.sizeBytes }.toSet()
                    added.forEach { entry ->
                        if ((entry.displayName to entry.sizeBytes) !in existing) {
                            selectedFiles.add(entry)
                        } else if (entry.isTempCache) {
                            runCatching { File(entry.path).delete() }
                        }
                    }
                    status = ""
                },
                onFileRemoved = { idx ->
                    val removed = selectedFiles.removeAt(idx)
                    if (removed.isTempCache) runCatching { File(removed.path).delete() }
                },
                onClearAll = {
                    selectedFiles.filter { it.isTempCache }.forEach { runCatching { File(it.path).delete() } }
                    selectedFiles.clear()
                    status = ""
                },
                onError = { status = it }
            )

            if (reports.isEmpty() && selectedFiles.isEmpty()) {
                Text(
                    "Pick 1 or more images above (or open from Explorer) to inspect hidden GPS metadata, strip EXIF, or batch compress/convert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else if (reports.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reports.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceContainer)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (r.hasGps) Icons.Rounded.GpsFixed else Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = if (r.hasGps) CoralRed else EmeraldMint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    if (r.hasGps) "GPS Found: ${r.gpsSummary}" else (r.deviceModel ?: "No GPS detected"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (r.hasGps) CoralRed else TextMuted
                                )
                            }
                            Text(FormatUtils.formatSize(r.sizeBytes), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Backup originals to EXIF_Backups/", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Switch(checked = backupBeforeStrip, onCheckedChange = { backupBeforeStrip = it })
            }
            Button(
                onClick = {
                    val snapshot = selectedFiles.toList()
                    val paths = snapshot.map { it.path }
                    val hasTemp = snapshot.any { it.isTempCache }
                    busy = true
                    scope.launch {
                        vm.exifEngine.stripExifMetadata(paths, backupBeforeStrip && !hasTemp) { d, t -> status = "Stripped $d/$t…" }
                            .onSuccess { count ->
                                if (hasTemp) {
                                    val cleanDir = File(vm.repo.internalRoot, "Download/OmniFiles_Clean").apply { mkdirs() }
                                    withContext(Dispatchers.IO) {
                                        snapshot.filter { it.isTempCache }.forEach { entry ->
                                            val src = File(entry.path)
                                            if (src.isFile) {
                                                src.copyTo(File(cleanDir, "clean_${entry.displayName}"), overwrite = true)
                                            }
                                        }
                                    }
                                    status = "Stripped EXIF from $count image(s) → Download/OmniFiles_Clean/"
                                } else {
                                    status = "Stripped EXIF from $count image(s)"
                                }
                                reports = vm.exifEngine.inspectExif(paths)
                                vm.loadActiveTab()
                            }
                            .onFailure { status = it.message ?: "Strip failed" }
                        busy = false
                    }
                },
                enabled = selectedFiles.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Strip All EXIF & GPS Metadata") }

            HorizontalDivider(color = OledOutlineVariant)
            Text("Batch Compress & Convert", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TargetImageFormat.entries.forEach { f ->
                    FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ResolutionCap.entries.forEach { c ->
                    FilterChip(selected = cap == c, onClick = { cap = c }, label = { Text(c.label) })
                }
            }
            Text("Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(value = quality, onValueChange = { quality = it }, valueRange = 20f..100f)

            Button(
                onClick = {
                    val snapshot = selectedFiles.toList()
                    val paths = snapshot.map { it.path }
                    val outDir = if (snapshot.any { it.isTempCache }) {
                        File(vm.repo.internalRoot, "Download/OmniFiles_Compressed")
                    } else null
                    busy = true
                    scope.launch {
                        vm.exifEngine.batchCompress(paths, format, quality.toInt(), cap, outputDir = outDir) { d, t ->
                            status = "Compressing $d/$t…"
                        }
                            .onSuccess { res ->
                                val folderLabel = if (outDir != null) "Download/OmniFiles_Compressed/" else "OmniFiles_Compressed/"
                                status = "Saved ${FormatUtils.formatSize(res.savedBytes)} (${FormatUtils.formatSize(res.beforeBytes)} → ${FormatUtils.formatSize(res.afterBytes)}) in $folderLabel"
                                vm.loadActiveTab()
                            }
                            .onFailure { status = it.message ?: "Compress failed" }
                        busy = false
                    }
                },
                enabled = selectedFiles.isNotEmpty() && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Compress ${selectedFiles.size} Image(s)", color = Color.Black, fontWeight = FontWeight.Bold) }

            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.labelMedium, color = EmeraldMint)
            }
        }
    }
}
