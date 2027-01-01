package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.CatApk
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val appIconCache = LruCache<String, Bitmap>(64)

private fun drawableToBitmap(drawable: Drawable, sizePx: Int = 96): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bmp
}

@Composable
fun InstalledAppsScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var sortBySize by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        if (state.installedApps.isEmpty()) vm.loadInstalledApps(false)
    }

    val filtered = remember(state.installedApps, query, sortBySize) {
        state.installedApps
            .filter {
                query.isBlank() ||
                    it.appName.contains(query, ignoreCase = true) ||
                    it.packageName.contains(query, ignoreCase = true)
            }
            .let { list ->
                if (sortBySize) list.sortedByDescending { it.totalSize }
                else list.sortedBy { it.appName.lowercase() }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Installed Apps", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${filtered.size} app(s) · Backup & Share APKs",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search apps...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = sortBySize, onClick = { sortBySize = true }, label = { Text("Sort: Size") })
            FilterChip(selected = !sortBySize, onClick = { sortBySize = false }, label = { Text("Sort: Name") })
            FilterChip(
                selected = state.showSystemApps,
                onClick = { vm.loadInstalledApps(!state.showSystemApps) },
                label = { Text("System Apps") }
            )
        }
        if (state.isLoadingApps) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            itemsIndexed(filtered, key = { idx, app -> "${idx}_${app.packageName}" }) { _, app ->
                var iconBmp by remember(app.packageName) { mutableStateOf(appIconCache.get(app.packageName)) }
                LaunchedEffect(app.packageName) {
                    if (iconBmp == null) {
                        val loaded = withContext(Dispatchers.IO) {
                            runCatching {
                                val drawable = context.packageManager.getApplicationIcon(app.packageName)
                                drawableToBitmap(drawable).also { appIconCache.put(app.packageName, it) }
                            }.getOrNull()
                        }
                        if (loaded != null) iconBmp = loaded
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CatApk.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = iconBmp
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = app.appName,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Icon(Icons.Rounded.Android, contentDescription = null, tint = CatApk, modifier = Modifier.size(24.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                app.appName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "v${app.versionName}  ·  ${FormatUtils.formatSize(app.totalSize)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { vm.backupApps(listOf(app)) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup APK")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    vm.apkManager.shareAppApk(app).onFailure {
                                        vm.toast("Share failed: ${it.message ?: "error"}")
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share APK")
                        }
                        TextButton(
                            onClick = { vm.apkManager.openAppInfo(app.packageName) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("App Info")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrashBinScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var confirmEmpty by remember { mutableStateOf(false) }
    val errorColor = MaterialTheme.colorScheme.error
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Trash", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${state.trashItems.size} item(s) · Auto-clears after 30 days",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.trashItems.isNotEmpty()) {
                TextButton(onClick = { confirmEmpty = true }) {
                    Text("Empty", color = errorColor)
                }
            }
        }

        if (state.trashItems.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Trash is empty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                itemsIndexed(state.trashItems, key = { idx, item -> "${idx}_${item.id}" }) { _, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatSize(item.size)} · ${item.daysRemaining}d left",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { vm.restoreTrashItem(item) }) {
                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore", tint = accent)
                        }
                        IconButton(onClick = { vm.deleteTrashPermanently(listOf(item)) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete forever", tint = errorColor)
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Empty Trash?") },
            text = { Text("Permanently delete all ${state.trashItems.size} item(s) in Trash? This cannot be undone.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = errorColor),
                    onClick = {
                        confirmEmpty = false
                        vm.deleteTrashPermanently(state.trashItems)
                    }
                ) { Text("Empty") }
            },
            dismissButton = { TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") } }
        )
    }
}
