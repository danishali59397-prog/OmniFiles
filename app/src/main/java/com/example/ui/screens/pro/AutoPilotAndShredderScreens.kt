package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.AutoPilotMove
import com.example.data.engines.AutoPilotRule
import com.example.data.engines.AutoPilotRulesEngine
import com.example.data.engines.FileSplitterAndShredder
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
fun AutoPilotScreen(
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val root = vm.repo.internalRoot

    var rules by remember {
        mutableStateOf(vm.prefs.loadAutoPilotRules().ifEmpty { AutoPilotRulesEngine.defaultRules(root) })
    }
    var dryRunPlan by remember { mutableStateOf<List<AutoPilotMove>>(emptyList()) }
    var canUndo by remember { mutableStateOf(vm.prefs.loadLastAutoPilotBatch().isNotEmpty()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("autopilot_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Smart Auto-Pilot Rules", style = MaterialTheme.typography.titleLarge)
                Text("Manual 1-tap rules • Zero background battery drain", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            IconButton(onClick = { showAddDialog = true }, modifier = Modifier.testTag("autopilot_add_rule")) {
                Icon(Icons.Rounded.Add, contentDescription = "Add rule")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    scope.launch {
                        val plan = withContext(Dispatchers.IO) { AutoPilotRulesEngine.buildDryRun(rules) }
                        dryRunPlan = plan
                        statusMsg = if (plan.isEmpty()) "All files already match your rules." else "Preview: ${plan.size} file(s) will move."
                    }
                },
                modifier = Modifier.weight(1f).testTag("autopilot_preview")
            ) { Text("Dry-Run Preview") }
            if (dryRunPlan.isNotEmpty()) {
                FilledTonalButton(
                    onClick = {
                        val plan = dryRunPlan
                        scope.launch {
                            val applied = withContext(Dispatchers.IO) { AutoPilotRulesEngine.execute(plan) }
                            vm.prefs.saveLastAutoPilotBatch(applied)
                            canUndo = applied.isNotEmpty()
                            dryRunPlan = emptyList()
                            statusMsg = "Moved ${applied.size} file(s)."
                            vm.loadActiveTab()
                        }
                    },
                    modifier = Modifier.testTag("autopilot_execute")
                ) { Text("Run (${dryRunPlan.size})") }
            }
            if (canUndo) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val last = vm.prefs.loadLastAutoPilotBatch()
                            val restored = withContext(Dispatchers.IO) { AutoPilotRulesEngine.undo(last) }
                            vm.prefs.saveLastAutoPilotBatch(emptyList())
                            canUndo = false
                            statusMsg = "Restored $restored file(s)."
                            vm.loadActiveTab()
                        }
                    },
                    modifier = Modifier.testTag("autopilot_undo")
                ) { Text("Undo") }
            }
        }

        statusMsg?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(rules, key = { it.id }) { rule ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(OledSurfaceContainer)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(rule.name, style = MaterialTheme.typography.titleSmall)
                        Text("From: ${rule.sourceDir}", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("To: ${rule.targetDir}", style = MaterialTheme.typography.labelSmall, color = EmeraldMint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Ext: ${rule.extensionFilter.ifBlank { "Any" }}" + if (rule.minAgeDays > 0) " • Older than ${rule.minAgeDays}d" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltBlue
                        )
                    }
                    IconButton(onClick = {
                        rules = rules.filterNot { it.id == rule.id }
                        vm.prefs.saveAutoPilotRules(rules)
                    }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete rule", tint = CoralRed)
                    }
                }
            }

            if (dryRunPlan.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("Dry-Run Preview", style = MaterialTheme.typography.titleMedium, color = SolarAmber)
                }
                items(dryRunPlan, key = { it.sourcePath }) { move ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledSurface)
                            .padding(10.dp)
                    ) {
                        Text(move.fileName, style = MaterialTheme.typography.bodyMedium)
                        Text("→ ${move.targetPath}", style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var src by remember { mutableStateOf("$root/Download") }
        var dst by remember { mutableStateOf("$root/Documents/Sorted") }
        var exts by remember { mutableStateOf("pdf,docx") }
        var age by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("New Auto-Pilot Rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rule Name") }, singleLine = true)
                    OutlinedTextField(value = src, onValueChange = { src = it }, label = { Text("Source Folder") }, singleLine = true)
                    OutlinedTextField(value = dst, onValueChange = { dst = it }, label = { Text("Target Folder") }, singleLine = true)
                    OutlinedTextField(value = exts, onValueChange = { exts = it }, label = { Text("Extensions (e.g. pdf,apk)") }, singleLine = true)
                    OutlinedTextField(value = age, onValueChange = { age = it.filter(Char::isDigit) }, label = { Text("Min Age (days, 0=any)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val rule = AutoPilotRule(
                        name = name.ifBlank { "Custom Rule" },
                        sourceDir = src.trim(),
                        targetDir = dst.trim(),
                        extensionFilter = exts.trim(),
                        minAgeDays = age.toIntOrNull() ?: 0
                    )
                    rules = rules + rule
                    vm.prefs.saveAutoPilotRules(rules)
                    showAddDialog = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SplitterShredderScreen(
    initialPaths: List<String>,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) }
    val firstInit = initialPaths.firstOrNull().orEmpty()
    var selectedEntry by remember(firstInit) {
        mutableStateOf(firstInit.takeIf { it.isNotBlank() }?.let { PickedFileEntry.fromPath(it) })
    }
    var chunkMb by remember { mutableLongStateOf(100L) }
    var expectedSha by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var isWorking by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var confirmShred by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            selectedEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("splitter_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Splitter & Secure Shredder", style = MaterialTheme.typography.titleLarge)
        }

        PrimaryTabRow(selectedTabIndex = tabIndex, containerColor = OledSurface) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0; statusMsg = null }, text = { Text("Split") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1; statusMsg = null }, text = { Text("Rejoin") })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2; statusMsg = null }, text = { Text("Shred") })
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilePickerRow(
                selectedFiles = listOfNotNull(selectedEntry),
                mimeTypes = arrayOf("*/*"),
                multiple = false,
                buttonLabel = if (tabIndex == 1) "Select First Part (.part001)" else "Select Target File",
                buttonIcon = Icons.Rounded.FileOpen,
                cacheSubDir = "split_picks",
                manualPathLabel = if (tabIndex == 1) "First part (.part001) path" else "Target file path",
                enabled = !isWorking,
                testTagPrefix = "splitter_picker",
                onFilesAdded = { added ->
                    val next = added.firstOrNull() ?: return@FilePickerRow
                    selectedEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    selectedEntry = next
                    statusMsg = null
                },
                onFileRemoved = {
                    selectedEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    selectedEntry = null
                    statusMsg = null
                },
                onError = { statusMsg = it }
            )

            when (tabIndex) {
                0 -> {
                    Text("Chunk Size Preset", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(25L to "25 MB", 100L to "100 MB", 500L to "500 MB", 1900L to "1.9 GB").forEach { (mb, label) ->
                            FilterChip(
                                selected = chunkMb == mb,
                                onClick = { chunkMb = mb },
                                label = { Text(label) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val current = selectedEntry
                            val src = current?.let { File(it.path.trim()) }
                            if (src == null || !src.isFile) { statusMsg = "Select a valid file first."; return@Button }
                            val outDir = if (current.isTempCache) {
                                File(vm.repo.internalRoot, "Download/OmniFiles_Splits").apply { mkdirs() }
                            } else {
                                src.parentFile ?: File(vm.repo.internalRoot, "Download/OmniFiles_Splits").apply { mkdirs() }
                            }
                            isWorking = true
                            progress = 0f
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        FileSplitterAndShredder.splitFile(src, chunkMb * 1024L * 1024L, outputDir = outDir) { done, total ->
                                            progress = done.toFloat() / total
                                        }
                                    }
                                }
                                isWorking = false
                                res.onSuccess {
                                    expectedSha = it.originalSha256
                                    statusMsg = "Split into ${it.parts.size} parts.\nSHA-256: ${it.originalSha256}"
                                    vm.loadActiveTab()
                                }.onFailure { statusMsg = it.message ?: "Split failed" }
                            }
                        },
                        enabled = !isWorking,
                        modifier = Modifier.fillMaxWidth().testTag("splitter_run_split")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Split File")
                    }
                }
                1 -> {
                    OutlinedTextField(
                        value = expectedSha,
                        onValueChange = { expectedSha = it },
                        label = { Text("Expected SHA-256 (optional integrity check)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val first = selectedEntry?.let { File(it.path.trim()) }
                            if (first == null || !first.isFile) { statusMsg = "Select a valid .part001 file."; return@Button }
                            isWorking = true
                            progress = 0f
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        FileSplitterAndShredder.rejoinParts(first, expectedSha256 = expectedSha.ifBlank { null }) { done, total ->
                                            progress = done.toFloat() / total
                                        }
                                    }
                                }
                                isWorking = false
                                res.onSuccess {
                                    statusMsg = "Rejoined ${it.partsCount} parts → ${it.outputFile.name}\nSHA-256: ${it.sha256}"
                                    vm.loadActiveTab()
                                }.onFailure { statusMsg = it.message ?: "Rejoin failed" }
                            }
                        },
                        enabled = !isWorking,
                        modifier = Modifier.fillMaxWidth().testTag("splitter_run_rejoin")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Rejoin & Verify")
                    }
                }
                2 -> {
                    Surface(
                        color = CoralRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = CoralRed)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Zero-Trace Shredder overwrites the file with SecureRandom bytes, then zeros, syncs to flash, and deletes permanently. Files CANNOT be recovered.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralRed
                            )
                        }
                    }
                    if (selectedEntry?.isTempCache == true) {
                        Text(
                            "Tip: Android's file picker returns a read-only copy. Open from Explorer or use manual path entry to shred the original file in place.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SolarAmber
                        )
                    }
                    Button(
                        onClick = {
                            val f = selectedEntry?.let { File(it.path.trim()) }
                            if (f == null || !f.isFile) { statusMsg = "Select a valid file to shred."; return@Button }
                            confirmShred = true
                        },
                        enabled = !isWorking,
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                        modifier = Modifier.fillMaxWidth().testTag("shred_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shred Permanently")
                    }
                }
            }

            if (isWorking) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            statusMsg?.let {
                Surface(color = OledSurfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }

    if (confirmShred) {
        val current = selectedEntry
        val f = current?.let { File(it.path.trim()) }
        if (f != null && f.exists()) {
            AlertDialog(
                onDismissRequest = { confirmShred = false },
                icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = CoralRed) },
                title = { Text("IRREVERSIBLE SHRED") },
                text = {
                    Text(
                        "Permanently overwrite and destroy '${current.displayName}' (${FormatUtils.formatSize(f.length())})? This bypasses Trash and cannot be undone.",
                        fontWeight = FontWeight.Medium
                    )
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed),
                        onClick = {
                            confirmShred = false
                            isWorking = true
                            progress = 0f
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    FileSplitterAndShredder.shredFile(f) { progress = it }
                                }
                                isWorking = false
                                statusMsg = if (ok) "Shredded & destroyed '${current.displayName}'." else "Shred failed."
                                if (ok) selectedEntry = null
                                vm.loadActiveTab()
                            }
                        }
                    ) { Text("Destroy Forever") }
                },
                dismissButton = { TextButton(onClick = { confirmShred = false }) { Text("Cancel") } }
            )
        } else {
            confirmShred = false
        }
    }
}
