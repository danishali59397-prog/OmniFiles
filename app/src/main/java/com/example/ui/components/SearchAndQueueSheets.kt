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
import androidx.compose.ui.unit.dp
import com.example.data.files.ThumbnailLoader
import com.example.data.model.FileItem
import com.example.data.model.FileOpTask
import com.example.data.model.SearchFilter
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.OledOutlineVariant
import com.example.ui.theme.OledSurfaceContainer
import com.example.utils.FormatUtils

@Composable
fun DeepSearchDialog(
    results: List<FileItem>,
    isSearching: Boolean,
    thumbnailLoader: ThumbnailLoader,
    onSearch: (SearchFilter) -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var searchInside by remember { mutableStateOf(false) }
    var extFilter by remember { mutableStateOf("") }
    var minMb by remember { mutableStateOf(0L) }

    LaunchedEffect(query, searchInside, extFilter, minMb) {
        if (query.trim().length >= 2 || extFilter.isNotEmpty() || minMb > 0L) {
            kotlinx.coroutines.delay(250)
            onSearch(SearchFilter(query, searchInside, extFilter, minMb * 1024L * 1024L))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deep Search") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filename or text inside files…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            onSearch(SearchFilter(query, searchInside, extFilter, minMb * 1024L * 1024L))
                        }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = searchInside,
                        onClick = { searchInside = !searchInside },
                        label = { Text("Inside code/logs") }
                    )
                    listOf("", "apk", "pdf", "zip", "mp4", "jpg").forEach { ext ->
                        FilterChip(
                            selected = extFilter == ext,
                            onClick = { extFilter = ext },
                            label = { Text(if (ext.isEmpty()) "All" else ".$ext") }
                        )
                    }
                    FilterChip(
                        selected = minMb == 50L,
                        onClick = { minMb = if (minMb == 50L) 0L else 50L },
                        label = { Text(">50 MB") }
                    )
                }
                Button(
                    onClick = {
                        onSearch(SearchFilter(query, searchInside, extFilter, minMb * 1024L * 1024L))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isSearching) "Searching…" else "Run Search")
                }
                if (isSearching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(results, key = { it.path }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(OledSurfaceContainer)
                                .clickable {
                                    onOpenItem(item)
                                    onDismiss()
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FileIconBadge(item, thumbnailLoader, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    "${FormatUtils.formatSize(item.size)} · ${item.path.substringBeforeLast('/')}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun OperationQueueDialog(
    tasks: List<FileOpTask>,
    onCancel: (String) -> Unit,
    onClearDone: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Background Queue", modifier = Modifier.weight(1f))
                if (tasks.any { it.isDone }) {
                    TextButton(onClick = onClearDone) { Text("Clear") }
                }
            }
        },
        text = {
            if (tasks.isEmpty()) {
                Text("No active or recent operations.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(OledSurfaceContainer)
                                .border(1.dp, OledOutlineVariant, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(task.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                if (!task.isDone) {
                                    IconButton(onClick = { onCancel(task.id) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = CoralRed, modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    Icon(
                                        imageVector = if (task.error != null) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = if (task.error != null) CoralRed else EmeraldMint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (!task.isDone) {
                                LinearProgressIndicator(
                                    progress = { task.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                text = task.error ?: task.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (task.error != null) CoralRed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
