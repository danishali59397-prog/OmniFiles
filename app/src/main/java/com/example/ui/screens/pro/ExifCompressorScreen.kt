package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GpsFixed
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
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun ExifCompressorScreen(
    initialPaths: List<String>,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var reports by remember { mutableStateOf<List<ExifAuditReport>>(emptyList()) }
    var backupBeforeStrip by remember { mutableStateOf(true) }
    var format by remember { mutableStateOf(TargetImageFormat.WEBP) }
    var quality by remember { mutableFloatStateOf(80f) }
    var cap by remember { mutableStateOf(ResolutionCap.P1080) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(initialPaths) {
        if (initialPaths.isNotEmpty()) {
            reports = vm.exifEngine.inspectExif(initialPaths)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("EXIF Scrubber & Compressor", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (reports.isEmpty()) {
                Text(
                    "Select 1 or more images in Explorer → EXIF & Compress to inspect hidden GPS metadata, strip EXIF, or batch compress/convert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f, fill = false).heightIn(max = 200.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(reports, key = { it.path }) { r ->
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
                    busy = true
                    scope.launch {
                        vm.exifEngine.stripExifMetadata(initialPaths, backupBeforeStrip) { d, t -> status = "Stripped $d/$t…" }
                            .onSuccess { status = "Stripped EXIF from $it image(s)"; reports = vm.exifEngine.inspectExif(initialPaths); vm.loadActiveTab() }
                            .onFailure { status = it.message ?: "Strip failed" }
                        busy = false
                    }
                },
                enabled = initialPaths.isNotEmpty() && !busy,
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
                    busy = true
                    scope.launch {
                        vm.exifEngine.batchCompress(initialPaths, format, quality.toInt(), cap) { d, t -> status = "Compressing $d/$t…" }
                            .onSuccess { res ->
                                status = "Saved ${FormatUtils.formatSize(res.savedBytes)} (${FormatUtils.formatSize(res.beforeBytes)} → ${FormatUtils.formatSize(res.afterBytes)}) in OmniFiles_Compressed/"
                                vm.loadActiveTab()
                            }
                            .onFailure { status = it.message ?: "Compress failed" }
                        busy = false
                    }
                },
                enabled = initialPaths.isNotEmpty() && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Compress ${initialPaths.size} Image(s)", color = Color.Black, fontWeight = FontWeight.Bold) }

            if (status.isNotEmpty()) {
                Text(status, style = MaterialTheme.typography.labelMedium, color = EmeraldMint)
            }
        }
    }
}
