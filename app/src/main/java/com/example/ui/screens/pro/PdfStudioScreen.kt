package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.PdfPageFit
import com.example.data.engines.ScanFilter
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private enum class PdfMode(val label: String) {
    MERGE("Merge"),
    SPLIT("Split Pages"),
    IMG_TO_PDF("Images→PDF"),
    PDF_TO_IMG("PDF→Images")
}

@Composable
fun PdfStudioScreen(
    initialPaths: List<String>,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val defaultDir = vm.ui.value.activeTab?.path?.takeIf { File(it).isDirectory } ?: vm.repo.internalRoot

    var mode by remember {
        mutableStateOf(
            when {
                initialPaths.any { it.lowercase().endsWith(".jpg") || it.lowercase().endsWith(".png") || it.lowercase().endsWith(".webp") } -> PdfMode.IMG_TO_PDF
                initialPaths.size == 1 && initialPaths.first().lowercase().endsWith(".pdf") -> PdfMode.SPLIT
                else -> PdfMode.MERGE
            }
        )
    }

    val inputs = remember { mutableStateListOf<String>().apply { addAll(initialPaths) } }
    var pathToAdd by remember { mutableStateOf("") }
    var rangeSpec by remember { mutableStateOf("1-3") }
    var outputName by remember { mutableStateOf("OmniFiles_Output.pdf") }
    var pageFit by remember { mutableStateOf(PdfPageFit.A4) }
    var scanFilter by remember { mutableStateOf(ScanFilter.AUTO_CONTRAST) }
    var exportAsPng by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("PDF Studio", style = MaterialTheme.typography.titleLarge)
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PdfMode.entries.forEach { m ->
                    FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = pathToAdd,
                    onValueChange = { pathToAdd = it },
                    label = { Text("Add file path") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(onClick = {
                    val p = pathToAdd.trim()
                    if (p.isNotEmpty()) { inputs.add(p); pathToAdd = "" }
                }) { Icon(Icons.Rounded.Add, contentDescription = "Add path") }
            }

            if (inputs.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(inputs) { idx, p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceContainer)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}. ${File(p).name}", modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            if (idx > 0) {
                                IconButton(onClick = { val tmp = inputs[idx - 1]; inputs[idx - 1] = p; inputs[idx] = tmp }) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                }
                            }
                            IconButton(onClick = { inputs.removeAt(idx) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp), tint = CoralRed)
                            }
                        }
                    }
                }
            } else {
                Text(
                    "Tip: Select PDFs or images in Explorer → PDF Studio to pre-load them here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            when (mode) {
                PdfMode.MERGE -> OutlinedTextField(value = outputName, onValueChange = { outputName = it }, label = { Text("Output PDF name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                PdfMode.SPLIT -> {
                    OutlinedTextField(value = rangeSpec, onValueChange = { rangeSpec = it }, label = { Text("Page ranges (e.g. 1-3, 5, 8-10)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = outputName, onValueChange = { outputName = it }, label = { Text("Output PDF name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                PdfMode.IMG_TO_PDF -> {
                    OutlinedTextField(value = outputName, onValueChange = { outputName = it }, label = { Text("Output PDF name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PdfPageFit.entries.forEach { f ->
                            FilterChip(selected = pageFit == f, onClick = { pageFit = f }, label = { Text(f.label) })
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScanFilter.entries.forEach { sf ->
                            FilterChip(selected = scanFilter == sf, onClick = { scanFilter = sf }, label = { Text(sf.label) })
                        }
                    }
                }
                PdfMode.PDF_TO_IMG -> {
                    OutlinedTextField(value = rangeSpec, onValueChange = { rangeSpec = it }, label = { Text("Pages (blank = all)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = exportAsPng, onClick = { exportAsPng = true }, label = { Text("PNG") })
                        FilterChip(selected = !exportAsPng, onClick = { exportAsPng = false }, label = { Text("JPEG") })
                    }
                }
            }

            if (activeJob != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { activeJob?.cancel(); activeJob = null; statusMsg = "Cancelled" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = CoralRed)
                }
            } else {
                Button(
                    onClick = {
                        val outPath = "$defaultDir/${outputName.trim().ifEmpty { "output.pdf" }}"
                        activeJob = scope.launch {
                            progress = 0f
                            statusMsg = "Processing…"
                            val res = when (mode) {
                                PdfMode.MERGE -> vm.pdfStudioEngine.mergePdfs(inputs.toList(), outPath) { d, t, msg ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = msg
                                }.map { "Merged → ${it.name}" }
                                PdfMode.SPLIT -> vm.pdfStudioEngine.splitPdf(inputs.firstOrNull().orEmpty(), rangeSpec, outPath) { d, t ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = "Page $d/$t"
                                }.map { "Exported → ${it.name}" }
                                PdfMode.IMG_TO_PDF -> vm.pdfStudioEngine.imagesToPdf(inputs.toList(), outPath, pageFit, scanFilter) { d, t ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = "Image $d/$t"
                                }.map { "Created → ${it.name}" }
                                PdfMode.PDF_TO_IMG -> {
                                    val dir = "$defaultDir/PDF_Pages"
                                    vm.pdfStudioEngine.pdfToImages(inputs.firstOrNull().orEmpty(), dir, rangeSpec, exportAsPng) { d, t ->
                                        progress = d.toFloat() / t.coerceAtLeast(1)
                                        statusMsg = "Exported page $d/$t"
                                    }.map { "Exported $it image(s) to PDF_Pages/" }
                                }
                            }
                            res.onSuccess { statusMsg = it; vm.loadActiveTab() }
                                .onFailure { statusMsg = it.message ?: "Failed" }
                            activeJob = null
                        }
                    },
                    enabled = inputs.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("Run ${mode.label}", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
            if (statusMsg.isNotEmpty()) {
                Text(statusMsg, style = MaterialTheme.typography.labelMedium, color = EmeraldMint)
            }
        }
    }
}
