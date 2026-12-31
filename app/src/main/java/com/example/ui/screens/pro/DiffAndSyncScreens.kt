package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.engines.DiffResult
import com.example.data.engines.DiffType
import com.example.data.engines.FolderCompareReport
import com.example.data.engines.FolderSyncEngine
import com.example.data.engines.SyncStatus
import com.example.data.engines.TextDiffEngine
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
fun DiffViewerScreen(
    leftPath: String,
    rightPath: String,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var leftEntry by remember(leftPath) {
        mutableStateOf(leftPath.takeIf { it.isNotBlank() }?.let { PickedFileEntry.fromPath(it) })
    }
    var rightEntry by remember(rightPath) {
        mutableStateOf(rightPath.takeIf { it.isNotBlank() }?.let { PickedFileEntry.fromPath(it) })
    }
    var diff by remember { mutableStateOf<DiffResult?>(null) }
    var isComputing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var changeCursor by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            leftEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
            rightEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
        }
    }

    fun compute(lPath: String = leftEntry?.path.orEmpty(), rPath: String = rightEntry?.path.orEmpty()) {
        val l = File(lPath.trim())
        val r = File(rPath.trim())
        if (!l.isFile || !r.isFile) {
            errorMsg = "Select two valid files to compare."
            return
        }
        errorMsg = null
        isComputing = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { TextDiffEngine.diffFiles(l, r) }
            }
            isComputing = false
            res.onSuccess {
                diff = it
                changeCursor = 0
            }.onFailure { errorMsg = it.message ?: "Diff failed" }
        }
    }

    LaunchedEffect(leftPath, rightPath) {
        if (leftPath.isNotBlank() && rightPath.isNotBlank()) compute(leftPath, rightPath)
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("diff_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Text & Code Diff", style = MaterialTheme.typography.titleLarge)
                diff?.let {
                    Text(
                        "+${it.addedCount} added  -${it.removedCount} removed" +
                            if (it.wasTruncated) "  (first ${TextDiffEngine.MAX_DIFF_LINES} lines)" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            if ((diff?.changeIndices?.isNotEmpty()) == true) {
                TextButton(
                    onClick = {
                        val indices = diff?.changeIndices ?: return@TextButton
                        val target = indices[changeCursor % indices.size]
                        changeCursor = (changeCursor + 1) % indices.size
                        scope.launch { listState.animateScrollToItem(target) }
                    },
                    modifier = Modifier.testTag("diff_next_change")
                ) {
                    Text("Next Change")
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilePickerRow(
                selectedFiles = listOfNotNull(leftEntry),
                mimeTypes = arrayOf("*/*"),
                multiple = false,
                buttonLabel = "Select Original (Left) File",
                buttonIcon = Icons.Rounded.Description,
                cacheSubDir = "diff_picks",
                manualPathLabel = "Original (Left) file path",
                enabled = !isComputing,
                testTagPrefix = "diff_left_picker",
                onFilesAdded = { added ->
                    val next = added.firstOrNull() ?: return@FilePickerRow
                    leftEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    leftEntry = next
                    errorMsg = null
                },
                onFileRemoved = {
                    leftEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    leftEntry = null
                    diff = null
                },
                onError = { errorMsg = it }
            )
            FilePickerRow(
                selectedFiles = listOfNotNull(rightEntry),
                mimeTypes = arrayOf("*/*"),
                multiple = false,
                buttonLabel = "Select Modified (Right) File",
                buttonIcon = Icons.Rounded.Difference,
                cacheSubDir = "diff_picks",
                manualPathLabel = "Modified (Right) file path",
                enabled = !isComputing,
                testTagPrefix = "diff_right_picker",
                onFilesAdded = { added ->
                    val next = added.firstOrNull() ?: return@FilePickerRow
                    rightEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    rightEntry = next
                    errorMsg = null
                },
                onFileRemoved = {
                    rightEntry?.takeIf { it.isTempCache }?.let { runCatching { File(it.path).delete() } }
                    rightEntry = null
                    diff = null
                },
                onError = { errorMsg = it }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { compute() },
                    enabled = !isComputing && leftEntry != null && rightEntry != null,
                    modifier = Modifier.testTag("diff_compare_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isComputing) "Comparing…" else "Compare")
                }
            }
            errorMsg?.let { Text(it, color = CoralRed, style = MaterialTheme.typography.bodySmall) }
        }

        Spacer(Modifier.height(10.dp))

        val currentDiff = diff
        if (isComputing) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (currentDiff != null) {
            if (currentDiff.addedCount == 0 && currentDiff.removedCount == 0) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldMint, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Files are identical", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState())
                ) {
                    itemsIndexed(currentDiff.lines, key = { idx, _ -> idx }) { _, line ->
                        val bg = when (line.type) {
                            DiffType.ADDED -> Color(0xFF0E2F24)
                            DiffType.REMOVED -> Color(0xFF34161A)
                            DiffType.SAME -> Color.Transparent
                        }
                        val fg = when (line.type) {
                            DiffType.ADDED -> Color(0xFF6EF7C5)
                            DiffType.REMOVED -> Color(0xFFFF8F9B)
                            DiffType.SAME -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        }
                        val prefix = when (line.type) {
                            DiffType.ADDED -> "+"
                            DiffType.REMOVED -> "-"
                            DiffType.SAME -> " "
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(bg)
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (line.leftLineNum?.toString() ?: "").padStart(4, ' '),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = TextMuted,
                                modifier = Modifier.width(38.dp)
                            )
                            Text(
                                text = (line.rightLineNum?.toString() ?: "").padStart(4, ' '),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = TextMuted,
                                modifier = Modifier.width(38.dp)
                            )
                            Text(
                                text = "$prefix ${line.text}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = fg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FolderSyncScreen(
    leftDir: String,
    rightDir: String,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()

    var leftInput by remember(leftDir) {
        mutableStateOf(leftDir.ifBlank { vm.ui.value.activeTab?.path.orEmpty() })
    }
    var rightInput by remember(rightDir) {
        mutableStateOf(rightDir.ifBlank { vm.ui.value.secondaryPath })
    }
    var report by remember { mutableStateOf<FolderCompareReport?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var confirmSync by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    fun runCompare() {
        val l = File(leftInput.trim())
        val r = File(rightInput.trim())
        if (!l.isDirectory || !r.isDirectory) {
            statusMsg = "Both paths must be existing folders."
            return
        }
        isWorking = true
        statusMsg = null
        scope.launch {
            val res = withContext(Dispatchers.IO) { FolderSyncEngine.compare(l, r) }
            report = res
            isWorking = false
        }
    }

    LaunchedEffect(leftDir, rightDir) {
        if (leftDir.isNotBlank() && rightDir.isNotBlank()) runCompare()
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("sync_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Folder Compare & Sync", style = MaterialTheme.typography.titleLarge)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = leftInput,
                onValueChange = { leftInput = it },
                label = { Text("Source (Left) folder") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sync_left_input")
            )
            OutlinedTextField(
                value = rightInput,
                onValueChange = { rightInput = it },
                label = { Text("Target (Right) folder") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("sync_right_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { runCompare() },
                    enabled = !isWorking,
                    modifier = Modifier.testTag("sync_compare_button")
                ) {
                    Icon(Icons.Rounded.Difference, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Compare")
                }
                val r = report
                val pendingSync = r?.let { rep ->
                    rep.entries.count {
                        it.status == SyncStatus.ONLY_LEFT ||
                            (it.status == SyncStatus.MODIFIED && it.leftModified >= it.rightModified)
                    }
                } ?: 0
                if (pendingSync > 0) {
                    OutlinedButton(
                        onClick = { confirmSync = true },
                        enabled = !isWorking,
                        modifier = Modifier.testTag("sync_run_button")
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync $pendingSync →")
                    }
                }
            }
            statusMsg?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }

            report?.let { rep ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(onClick = {}, label = { Text("Left Only: ${rep.onlyLeftCount}") })
                    AssistChip(onClick = {}, label = { Text("Modified: ${rep.modifiedCount}") })
                    AssistChip(onClick = {}, label = { Text("Right Only: ${rep.onlyRightCount}") })
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (isWorking) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val entries = report?.entries?.filter { it.status != SyncStatus.SAME }.orEmpty()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(entries, key = { _, e -> e.relativePath }) { _, e ->
                    val (badge, color) = when (e.status) {
                        SyncStatus.ONLY_LEFT -> "ONLY LEFT" to EmeraldMint
                        SyncStatus.ONLY_RIGHT -> "ONLY RIGHT" to CobaltBlue
                        SyncStatus.MODIFIED -> "MODIFIED" to SolarAmber
                        SyncStatus.SAME -> "SAME" to TextMuted
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledSurfaceContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(e.relativePath, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "L: ${FormatUtils.formatSize(e.leftSize)}  •  R: ${FormatUtils.formatSize(e.rightSize)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                        Surface(
                            color = color.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                badge,
                                color = color,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                if (report != null && entries.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("Both folders are in sync!", style = MaterialTheme.typography.titleMedium, color = EmeraldMint)
                        }
                    }
                }
            }
        }
    }

    if (confirmSync && report != null) {
        AlertDialog(
            onDismissRequest = { confirmSync = false },
            title = { Text("Confirm 1-Way Smart Sync") },
            text = { Text("Copy missing and newer files from Left to Right? Existing files in Right that only exist there will NOT be deleted.") },
            confirmButton = {
                Button(onClick = {
                    confirmSync = false
                    isWorking = true
                    val rep = report ?: return@Button
                    scope.launch {
                        val synced = withContext(Dispatchers.IO) { FolderSyncEngine.syncLeftToRight(rep) }
                        vm.loadActiveTab()
                        statusMsg = "Synced $synced file(s) safely."
                        runCompare()
                    }
                }) { Text("Sync Now") }
            },
            dismissButton = { TextButton(onClick = { confirmSync = false }) { Text("Cancel") } }
        )
    }
}
