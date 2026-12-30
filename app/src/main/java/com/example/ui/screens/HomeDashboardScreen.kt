package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AppDestination
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.CommandPaletteDialog
import com.example.ui.components.DeepSearchDialog
import com.example.ui.components.FileIconBadge
import com.example.ui.components.QuickPeekDialog
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import java.io.File

private data class HomeCatCard(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Color,
    val onClick: () -> Unit
)

@Composable
fun HomeDashboardScreen(
    state: OmniUiState,
    vm: OmniViewModel,
    onRequestRuntimePermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCommandPalette by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var quickPeekTarget by remember { mutableStateOf<FileItem?>(null) }

    val primaryVolume = state.volumes.firstOrNull()
    val animatedUsed by animateFloatAsState(
        targetValue = primaryVolume?.usedFraction ?: 0f,
        animationSpec = tween(durationMillis = 700),
        label = "storage_gauge"
    )

    val docsCount = (state.homeCategoryCounts[FileCategory.DOCUMENT]?.first ?: 0) +
        (state.homeCategoryCounts[FileCategory.PDF]?.first ?: 0) +
        (state.homeCategoryCounts[FileCategory.CODE]?.first ?: 0)
    val docsBytes = (state.homeCategoryCounts[FileCategory.DOCUMENT]?.second ?: 0L) +
        (state.homeCategoryCounts[FileCategory.PDF]?.second ?: 0L) +
        (state.homeCategoryCounts[FileCategory.CODE]?.second ?: 0L)

    val catCards = remember(state.homeCategoryCounts, state.downloadsCountSize, state.homeRecentFiles.size) {
        fun meta(cat: FileCategory): String {
            val pair = state.homeCategoryCounts[cat] ?: (0 to 0L)
            return if (pair.first == 0) "Empty" else "${pair.first} · ${FormatUtils.formatSize(pair.second)}"
        }
        listOf(
            HomeCatCard("Images", meta(FileCategory.IMAGE), Icons.Rounded.Image, CatImage) {
                vm.navigate(AppDestination.CategoryBrowser("IMAGE", "Images"))
            },
            HomeCatCard("Videos", meta(FileCategory.VIDEO), Icons.Rounded.Movie, CatVideo) {
                vm.navigate(AppDestination.CategoryBrowser("VIDEO", "Videos"))
            },
            HomeCatCard("Audio", meta(FileCategory.AUDIO), Icons.Rounded.MusicNote, CatAudio) {
                vm.navigate(AppDestination.CategoryBrowser("AUDIO", "Audio"))
            },
            HomeCatCard(
                "Documents",
                if (docsCount == 0) "PDFs & Notes" else "$docsCount · ${FormatUtils.formatSize(docsBytes)}",
                Icons.Rounded.Description,
                CatDocument
            ) {
                vm.navigate(AppDestination.CategoryBrowser("DOCUMENT", "Documents"))
            },
            HomeCatCard("APKs", meta(FileCategory.APK), Icons.Rounded.Android, CatApk) {
                vm.navigate(AppDestination.CategoryBrowser("APK", "APKs"))
            },
            HomeCatCard("Archives", meta(FileCategory.ARCHIVE), Icons.Rounded.FolderZip, CatArchive) {
                vm.navigate(AppDestination.CategoryBrowser("ARCHIVE", "Archives"))
            },
            HomeCatCard(
                "Downloads",
                if (state.downloadsCountSize.first == 0) "Open folder"
                else "${state.downloadsCountSize.first} · ${FormatUtils.formatSize(state.downloadsCountSize.second)}",
                Icons.Rounded.Download,
                CobaltBlue
            ) {
                vm.openDirectory("${vm.repo.internalRoot}/Download")
                vm.navigate(AppDestination.Explorer)
            },
            HomeCatCard(
                "Recent",
                if (state.homeRecentFiles.isEmpty()) "Last 7 days" else "${state.homeRecentFiles.size}+ latest",
                Icons.Rounded.History,
                SolarAmber
            ) {
                vm.navigate(AppDestination.CategoryBrowser("RECENT", "Recent Files"))
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Single-row clean header with Settings & Update dot
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OmniFiles",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconButton(
                    onClick = { showSearch = true; vm.setSearchBarOpen(true) },
                    modifier = Modifier.testTag("home_search_button")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search")
                }
                IconButton(
                    onClick = { showCommandPalette = true },
                    modifier = Modifier.testTag("home_palette_button")
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = "Command Palette")
                }
                IconButton(
                    onClick = { vm.navigate(AppDestination.Settings) },
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (state.updateInfo?.isNewer == true) {
                                Badge(containerColor = MaterialTheme.colorScheme.primary)
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            }
        }

        // Permission banner when needed
        if (!state.hasStoragePermission) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Storage Access", style = MaterialTheme.typography.titleSmall)
                            Text("Unlock folders, archives & cleaner", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        Button(onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                vm.openAllFilesPermissionSettings()
                            } else onRequestRuntimePermission()
                        }) { Text("Grant") }
                    }
                }
            }
        }

        // Storage Health Hero Card
        item {
            val accent = MaterialTheme.colorScheme.primary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainer,
                                accent.copy(alpha = 0.14f)
                            )
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(24.dp))
                    .clickable {
                        vm.navigate(AppDestination.Tools)
                        vm.runStorageAnalyzer()
                        vm.scanTreemap(vm.repo.internalRoot)
                    }
                    .padding(18.dp)
                    .testTag("home_storage_hero"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
                        val pad = 4.dp.toPx()
                        val sz = Size(size.width - pad * 2, size.height - pad * 2)
                        drawArc(
                            color = OledOutline,
                            startAngle = 140f,
                            sweepAngle = 260f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = sz,
                            style = stroke
                        )
                        drawArc(
                            color = accent,
                            startAngle = 140f,
                            sweepAngle = 260f * animatedUsed.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = sz,
                            style = stroke
                        )
                    }
                    Text(
                        text = "${(animatedUsed * 100).toInt()}%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Internal Storage",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    primaryVolume?.let { vol ->
                        Text(
                            text = "${FormatUtils.formatSize(vol.freeBytes)} Free • ${FormatUtils.formatSize(vol.totalBytes)} Total",
                            style = MaterialTheme.typography.bodySmall,
                            color = accent,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { animatedUsed },
                            color = accent,
                            trackColor = OledOutline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    } ?: Text("Tap to analyze storage", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        "Tap for Treemap & Junk Analyzer →",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
            }
        }

        // 2x4 Vibrant Category Cards Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                for (rowIdx in 0 until 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (colIdx in 0 until 2) {
                            val card = catCards[rowIdx * 2 + colIdx]
                            CategoryTile(card = card, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Smart Quick Access Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Quick Access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val root = vm.repo.internalRoot
                    QuickPill("Internal Storage", Icons.Rounded.Smartphone, MaterialTheme.colorScheme.primary) {
                        vm.openDirectory(root)
                        vm.navigate(AppDestination.Explorer)
                    }
                    QuickPill("WhatsApp Cleaner", Icons.Rounded.CleaningServices, EmeraldMint) {
                        vm.navigate(AppDestination.SocialCleaner)
                    }
                    QuickPill("Telegram", Icons.Rounded.Send, CobaltBlue) {
                        val tg = listOf(
                            "$root/Telegram",
                            "$root/Android/media/org.telegram.messenger/Telegram"
                        ).firstOrNull { File(it).exists() }
                        if (tg != null) {
                            vm.openDirectory(tg)
                            vm.navigate(AppDestination.Explorer)
                        } else {
                            vm.navigate(AppDestination.SocialCleaner)
                        }
                    }
                    QuickPill("Screenshots", Icons.Rounded.Screenshot, CyberViolet) {
                        val path = "$root/Pictures/Screenshots"
                        vm.openDirectory(if (File(path).exists()) path else "$root/DCIM/Screenshots")
                        vm.navigate(AppDestination.Explorer)
                    }
                    QuickPill("Favorites", Icons.Rounded.Bookmark, SolarAmber) {
                        val first = state.bookmarks.firstOrNull()?.path ?: root
                        vm.openDirectory(first)
                        vm.navigate(AppDestination.Explorer)
                    }
                    QuickPill("Recycle Bin", Icons.Rounded.DeleteSweep, CoralRed) {
                        vm.navigate(AppDestination.Tools)
                    }
                }
            }
        }

        // Recent Files Horizontal Strip
        if (state.homeRecentFiles.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recent Files",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { vm.navigate(AppDestination.CategoryBrowser("RECENT", "Recent Files")) }) {
                            Text("See All")
                        }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(state.homeRecentFiles, key = { it.path }) { file ->
                            Column(
                                modifier = Modifier
                                    .width(126.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .clickable { vm.onItemClick(file) }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(modifier = Modifier.clickable { quickPeekTarget = file }) {
                                    FileIconBadge(
                                        item = file,
                                        thumbnailLoader = vm.thumbnailLoader,
                                        size = 48.dp
                                    )
                                }
                                Text(
                                    file.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    FormatUtils.formatSize(file.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    quickPeekTarget?.let { target ->
        QuickPeekDialog(
            item = target,
            vm = vm,
            onOpenFull = { vm.onItemClick(target); quickPeekTarget = null },
            onDismiss = { quickPeekTarget = null }
        )
    }

    if (showSearch) {
        DeepSearchDialog(
            results = state.searchResults,
            isSearching = state.isSearching,
            thumbnailLoader = vm.thumbnailLoader,
            onSearch = { vm.runDeepSearch(it) },
            onOpenItem = { vm.onItemClick(it) },
            onDismiss = { showSearch = false; vm.setSearchBarOpen(false) }
        )
    }

    if (showCommandPalette) {
        CommandPaletteDialog(
            bookmarks = state.bookmarks,
            onNavigate = { vm.navigate(it) },
            onOpenFolder = { vm.openDirectory(it); vm.navigate(AppDestination.Explorer) },
            onDismiss = { showCommandPalette = false }
        )
    }
}

@Composable
private fun CategoryTile(card: HomeCatCard, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, OledOutlineVariant, RoundedCornerShape(18.dp))
            .clickable(onClick = card.onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(card.color.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(card.icon, contentDescription = card.title, tint = card.color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                card.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                card.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickPill(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, OledOutlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
