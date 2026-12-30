package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.engines.MediaCodecReport
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MediaToolkitScreen(
    filePath: String,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()

    var pathInput by remember(filePath) { mutableStateOf(filePath) }
    var report by remember { mutableStateOf<MediaCodecReport?>(null) }
    var startMs by remember { mutableFloatStateOf(0f) }
    var endMs by remember { mutableFloatStateOf(10_000f) }
    var frameMs by remember { mutableFloatStateOf(1_000f) }
    var isWorking by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    fun inspectFile() {
        val f = File(pathInput.trim())
        if (!f.isFile) {
            statusMsg = "Select a valid video or audio file path."
            return
        }
        isWorking = true
        statusMsg = null
        scope.launch {
            vm.mediaToolkitEngine.inspect(f.absolutePath).onSuccess { r ->
                report = r
                val dur = r.durationMs.coerceAtLeast(1_000L).toFloat()
                startMs = 0f
                endMs = dur
                frameMs = (dur * 0.25f).coerceIn(0f, dur)
            }.onFailure { statusMsg = it.message ?: "Inspection failed" }
            isWorking = false
        }
    }

    LaunchedEffect(filePath) {
        if (filePath.isNotBlank()) inspectFile()
    }

    fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        return "%d:%02d.%d".format(m, s, (ms % 1000) / 100)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("media_toolkit_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Media Toolkit", style = MaterialTheme.typography.titleLarge)
                Text("Lossless trim • Codec inspector • Frame grabber", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = pathInput,
                onValueChange = { pathInput = it },
                label = { Text("Media file path (MP4 / M4A / AAC)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("media_toolkit_path")
            )
            Button(
                onClick = { inspectFile() },
                enabled = !isWorking,
                modifier = Modifier.testTag("media_toolkit_inspect")
            ) {
                Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isWorking) "Working…" else "Inspect Codecs")
            }

            statusMsg?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }

            report?.let { r ->
                val durFloat = r.durationMs.coerceAtLeast(1_000L).toFloat()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(OledSurfaceContainer)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Codec Report", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    InfoPair("Duration", formatMs(r.durationMs))
                    if (r.width > 0 && r.height > 0) InfoPair("Resolution", "${r.width} × ${r.height}")
                    InfoPair("Bitrate", "${r.bitrateBps / 1000} kbps")
                    r.videoMime?.let { InfoPair("Video Codec", it) }
                    r.frameRate?.let { InfoPair("Frame Rate", it) }
                    r.audioMime?.let { InfoPair("Audio Codec", it) }
                    r.sampleRate?.let { InfoPair("Sample Rate", it) }
                }

                // Lossless Trimmer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(OledSurfaceContainer)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Lossless Stream-Copy Trim", style = MaterialTheme.typography.titleMedium)
                    Text("Range: ${formatMs(startMs.toLong())} → ${formatMs(endMs.toLong())}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    RangeSlider(
                        value = startMs..endMs,
                        onValueChange = { range ->
                            startMs = range.start
                            endMs = range.endInclusive.coerceAtLeast(range.start + 500f)
                        },
                        valueRange = 0f..durFloat,
                        modifier = Modifier.testTag("media_trim_slider")
                    )
                    Button(
                        onClick = {
                            val src = File(pathInput.trim())
                            val base = src.nameWithoutExtension
                            val out = File(src.parentFile, "${base}_trim.mp4").absolutePath
                            isWorking = true
                            scope.launch {
                                vm.mediaToolkitEngine.trimLossless(src.absolutePath, out, startMs.toLong(), endMs.toLong())
                                    .onSuccess {
                                        statusMsg = "Saved lossless trim: ${it.name}"
                                        vm.loadActiveTab()
                                        vm.toast("Trimmed → ${it.name}")
                                    }
                                    .onFailure { statusMsg = it.message ?: "Trim failed" }
                                isWorking = false
                            }
                        },
                        enabled = !isWorking && endMs > startMs,
                        modifier = Modifier.fillMaxWidth().testTag("media_trim_button")
                    ) {
                        Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Trim Lossless (No Re-Encode)")
                    }
                }

                // PNG Frame Grabber
                if (r.videoMime != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(OledSurfaceContainer)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Export Video Frame (PNG)", style = MaterialTheme.typography.titleMedium)
                        Text("Timestamp: ${formatMs(frameMs.toLong())}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        Slider(
                            value = frameMs,
                            onValueChange = { frameMs = it },
                            valueRange = 0f..durFloat,
                            modifier = Modifier.testTag("media_frame_slider")
                        )
                        OutlinedButton(
                            onClick = {
                                val src = File(pathInput.trim())
                                val out = File(src.parentFile, "${src.nameWithoutExtension}_frame_${frameMs.toLong()}ms.png").absolutePath
                                isWorking = true
                                scope.launch {
                                    vm.mediaToolkitEngine.grabFrameAsPng(src.absolutePath, frameMs.toLong(), out)
                                        .onSuccess {
                                            statusMsg = "Exported frame: ${it.name}"
                                            vm.loadActiveTab()
                                            vm.toast("Saved ${it.name}")
                                        }
                                        .onFailure { statusMsg = it.message ?: "Frame grab failed" }
                                    isWorking = false
                                }
                            },
                            enabled = !isWorking,
                            modifier = Modifier.fillMaxWidth().testTag("media_grab_frame_button")
                        ) {
                            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Grab Frame as PNG")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPair(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
