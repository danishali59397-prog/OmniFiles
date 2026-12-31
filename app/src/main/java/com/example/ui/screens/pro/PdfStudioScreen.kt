package com.example.ui.screens.pro

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.PdfPageFit
import com.example.data.engines.ScanFilter
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private enum class PdfMode(val label: String) {
    MERGE("Merge"),
    SPLIT("Split Pages"),
    IMG_TO_PDF("Images→PDF"),
    PDF_TO_IMG("PDF→Images")
}

private data class PickedPdfInput(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val isTempCache: Boolean = false
)

@Composable
fun PdfStudioScreen(
    initialPaths: List<String>,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultDir = vm.ui.value.activeTab?.path?.takeIf { File(it).isDirectory } ?: vm.repo.internalRoot

    var mode by remember {
        mutableStateOf(
            when {
                initialPaths.any {
                    val lower = it.lowercase()
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
                } -> PdfMode.IMG_TO_PDF
                initialPaths.size == 1 && initialPaths.first().lowercase().endsWith(".pdf") -> PdfMode.SPLIT
                else -> PdfMode.MERGE
            }
        )
    }

    val inputs = remember {
        mutableStateListOf<PickedPdfInput>().apply {
            initialPaths.forEach { p ->
                val f = File(p)
                add(PickedPdfInput(path = p, displayName = f.name.ifBlank { p }, sizeBytes = if (f.exists()) f.length() else 0L))
            }
        }
    }

    var showManualPath by remember { mutableStateOf(false) }
    var pathToAdd by remember { mutableStateOf("") }
    var rangeSpec by remember { mutableStateOf("1-3") }
    var outputName by remember { mutableStateOf("OmniFiles_Output.pdf") }
    var pageFit by remember { mutableStateOf(PdfPageFit.A4) }
    var scanFilter by remember { mutableStateOf(ScanFilter.AUTO_CONTRAST) }
    var exportAsPng by remember { mutableStateOf(true) }
    var isImporting by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }
    var isErrorStatus by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    // Clean up any temporary SAF-imported cache files when leaving PDF Studio
    DisposableEffect(Unit) {
        onDispose {
            inputs.filter { it.isTempCache }.forEach { runCatching { File(it.path).delete() } }
        }
    }

    fun validationMessageFor(targetMode: PdfMode, list: List<PickedPdfInput>): String? = when (targetMode) {
        PdfMode.MERGE -> if (list.size < 2) "Select at least 2 PDF files to merge" else null
        PdfMode.SPLIT -> if (list.isEmpty()) "Select a PDF file first" else null
        PdfMode.PDF_TO_IMG -> if (list.isEmpty()) "Select a PDF file first" else null
        PdfMode.IMG_TO_PDF -> if (list.isEmpty()) "Select at least 1 image" else null
    }

    val pickMultipleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            isErrorStatus = false
            statusMsg = "Adding ${uris.size} file(s)…"
            val imported = copyUrisToCache(context, uris)
            val existingNames = inputs.map { it.displayName to it.sizeBytes }.toSet()
            imported.forEach { item ->
                if ((item.displayName to item.sizeBytes) !in existingNames) {
                    inputs.add(item)
                }
            }
            isImporting = false
            statusMsg = if (imported.isNotEmpty()) "Added ${imported.size} file(s)" else "Could not read selected file(s)"
            isErrorStatus = imported.isEmpty()
        }
    }

    val pickSingleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            isErrorStatus = false
            statusMsg = "Loading PDF…"
            val imported = copyUrisToCache(context, listOf(uri))
            if (imported.isNotEmpty()) {
                inputs.filter { it.isTempCache }.forEach { runCatching { File(it.path).delete() } }
                inputs.clear()
                inputs.add(imported.first())
                statusMsg = "Selected ${imported.first().displayName}"
                isErrorStatus = false
            } else {
                statusMsg = "Could not read selected PDF"
                isErrorStatus = true
            }
            isImporting = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_studio_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("PDF Studio", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(
                onClick = { showManualPath = !showManualPath },
                modifier = Modifier.testTag("pdf_studio_manual_toggle")
            ) {
                Icon(
                    imageVector = Icons.Rounded.EditNote,
                    contentDescription = "Enter file path manually",
                    tint = if (showManualPath) EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mode Chips
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PdfMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = {
                            if (mode != m) {
                                mode = m
                                statusMsg = ""
                                isErrorStatus = false
                            }
                        },
                        label = { Text(m.label) },
                        modifier = Modifier.testTag("pdf_mode_${m.name.lowercase()}")
                    )
                }
            }

            // Prominent Direct SAF Picker Button
            val pickerLabel = when (mode) {
                PdfMode.MERGE -> "Select PDFs"
                PdfMode.IMG_TO_PDF -> "Select Images"
                PdfMode.SPLIT, PdfMode.PDF_TO_IMG -> "Select PDF"
            }
            val pickerIcon = when (mode) {
                PdfMode.IMG_TO_PDF -> Icons.Rounded.PhotoLibrary
                else -> Icons.Rounded.FileOpen
            }

            Button(
                onClick = {
                    when (mode) {
                        PdfMode.MERGE -> pickMultipleLauncher.launch(arrayOf("application/pdf"))
                        PdfMode.IMG_TO_PDF -> pickMultipleLauncher.launch(arrayOf("image/*"))
                        PdfMode.SPLIT, PdfMode.PDF_TO_IMG -> pickSingleLauncher.launch(arrayOf("application/pdf"))
                    }
                },
                enabled = !isImporting && activeJob == null,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pdf_studio_pick_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(pickerIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isImporting) "Loading…" else pickerLabel,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Optional collapsible manual path entry for power users
            AnimatedVisibility(visible = showManualPath) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = pathToAdd,
                        onValueChange = { pathToAdd = it },
                        label = { Text("Add file path manually") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(onClick = {
                        val p = pathToAdd.trim()
                        if (p.isNotEmpty()) {
                            val f = File(p)
                            inputs.add(PickedPdfInput(p, f.name.ifBlank { p }, if (f.exists()) f.length() else 0L))
                            pathToAdd = ""
                            statusMsg = ""
                            isErrorStatus = false
                        }
                    }) { Icon(Icons.Rounded.Add, contentDescription = "Add path") }
                }
            }

            // Selected Files as Removable Chips with File Name & Size
            if (inputs.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Selected (${inputs.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (inputs.size > 1) {
                        TextButton(onClick = {
                            inputs.filter { it.isTempCache }.forEach { runCatching { File(it.path).delete() } }
                            inputs.clear()
                            statusMsg = ""
                            isErrorStatus = false
                        }) {
                            Text("Clear all", color = CoralRed)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    inputs.forEachIndexed { idx, item ->
                        val sizeText = if (item.sizeBytes > 0L) FormatUtils.formatSize(item.sizeBytes) else ""
                        val labelText = buildString {
                            if (mode == PdfMode.MERGE || mode == PdfMode.IMG_TO_PDF) append("${idx + 1}. ")
                            append(item.displayName)
                            if (sizeText.isNotEmpty()) append(" · $sizeText")
                        }
                        Surface(
                            color = OledSurfaceContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, OledOutlineVariant, RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (mode == PdfMode.IMG_TO_PDF) Icons.Rounded.Image else Icons.Rounded.PictureAsPdf,
                                    contentDescription = null,
                                    tint = if (mode == PdfMode.IMG_TO_PDF) CatImage else CatPdf,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = labelText,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (idx > 0 && (mode == PdfMode.MERGE || mode == PdfMode.IMG_TO_PDF)) {
                                    IconButton(onClick = {
                                        val tmp = inputs[idx - 1]
                                        inputs[idx - 1] = item
                                        inputs[idx] = tmp
                                    }) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                    }
                                }
                                IconButton(onClick = {
                                    if (item.isTempCache) runCatching { File(item.path).delete() }
                                    inputs.removeAt(idx)
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${item.displayName}", modifier = Modifier.size(18.dp), tint = CoralRed)
                                }
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = OledSurfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, OledOutlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = validationMessageFor(mode, inputs).orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Tap $pickerLabel above, or select files in Explorer → PDF Studio to pre-load them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            }

            // Mode-specific options
            when (mode) {
                PdfMode.MERGE -> OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output PDF name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                PdfMode.SPLIT -> {
                    OutlinedTextField(
                        value = rangeSpec,
                        onValueChange = { rangeSpec = it },
                        label = { Text("Page ranges (e.g. 1-3, 5, 8-10)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Output PDF name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                PdfMode.IMG_TO_PDF -> {
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Output PDF name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                    OutlinedTextField(
                        value = rangeSpec,
                        onValueChange = { rangeSpec = it },
                        label = { Text("Pages (blank = all)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = exportAsPng, onClick = { exportAsPng = true }, label = { Text("PNG") })
                        FilterChip(selected = !exportAsPng, onClick = { exportAsPng = false }, label = { Text("JPEG") })
                    }
                }
            }

            if (activeJob != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(
                    onClick = { activeJob?.cancel(); activeJob = null; statusMsg = "Cancelled"; isErrorStatus = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel", color = CoralRed)
                }
            } else {
                Button(
                    onClick = {
                        val validationErr = validationMessageFor(mode, inputs)
                        if (validationErr != null) {
                            statusMsg = validationErr
                            isErrorStatus = true
                            return@Button
                        }
                        val outPath = "$defaultDir/${outputName.trim().ifEmpty { "output.pdf" }}"
                        val paths = inputs.map { it.path }
                        activeJob = scope.launch {
                            progress = 0f
                            isErrorStatus = false
                            statusMsg = "Processing…"
                            val res = when (mode) {
                                PdfMode.MERGE -> vm.pdfStudioEngine.mergePdfs(paths, outPath) { d, t, msg ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = msg
                                }.map { "Merged → ${it.name}" }
                                PdfMode.SPLIT -> vm.pdfStudioEngine.splitPdf(paths.first(), rangeSpec, outPath) { d, t ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = "Page $d/$t"
                                }.map { "Exported → ${it.name}" }
                                PdfMode.IMG_TO_PDF -> vm.pdfStudioEngine.imagesToPdf(paths, outPath, pageFit, scanFilter) { d, t ->
                                    progress = d.toFloat() / t.coerceAtLeast(1)
                                    statusMsg = "Image $d/$t"
                                }.map { "Created → ${it.name}" }
                                PdfMode.PDF_TO_IMG -> {
                                    val dir = "$defaultDir/PDF_Pages"
                                    vm.pdfStudioEngine.pdfToImages(paths.first(), dir, rangeSpec, exportAsPng) { d, t ->
                                        progress = d.toFloat() / t.coerceAtLeast(1)
                                        statusMsg = "Exported page $d/$t"
                                    }.map { "Exported $it image(s) to PDF_Pages/" }
                                }
                            }
                            res.onSuccess {
                                statusMsg = it
                                isErrorStatus = false
                                vm.loadActiveTab()
                            }.onFailure {
                                statusMsg = it.message ?: "Failed"
                                isErrorStatus = true
                            }
                            activeJob = null
                        }
                    },
                    enabled = !isImporting,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("pdf_studio_run_button")
                ) {
                    Text("Run ${mode.label}", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
            if (statusMsg.isNotEmpty()) {
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isErrorStatus) CoralRed else EmeraldMint
                )
            }
        }
    }
}

private suspend fun copyUrisToCache(context: Context, uris: List<Uri>): List<PickedPdfInput> = withContext(Dispatchers.IO) {
    val cacheDir = File(context.cacheDir, "pdf_studio_picks").apply { mkdirs() }
    val buffer = ByteArray(64 * 1024)
    val result = mutableListOf<PickedPdfInput>()
    for (uri in uris) {
        val meta = queryUriMeta(context, uri)
        val safeName = meta.first.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file_${System.currentTimeMillis()}" }
        val target = File(cacheDir, "${System.nanoTime()}_$safeName")
        val copied = runCatching {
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
        if (copied && target.exists() && target.length() > 0L) {
            result.add(
                PickedPdfInput(
                    path = target.absolutePath,
                    displayName = meta.first.ifBlank { safeName },
                    sizeBytes = if (meta.second > 0L) meta.second else target.length(),
                    isTempCache = true
                )
            )
        } else {
            target.delete()
        }
    }
    result
}

private fun queryUriMeta(context: Context, uri: Uri): Pair<String, Long> {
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
