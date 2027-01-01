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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.example.ui.components.DeepSearchDialog
import com.example.ui.components.FileIconBadge
import com.example.ui.state.OmniUiState
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils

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
    var showSearch by remember { mutableStateOf(false) }

    val primaryVolume = state.volumes.firstOrNull()
    val animatedUsed by animateFloatAsState(
        targetValue = primaryVolume?.usedFraction ?: 0f,
        animationSpec = tween(durationMillis = 650),
        label = "storage_gauge"
    )

    val docsCount = (state.homeCategoryCounts[FileCategory.DOCUMENT]?.first ?: 0) +
        (state.homeCategoryCounts[FileCategory.PDF]?.first ?: 0) +
        (state.homeCategoryCounts[FileCategory.CODE]?.first ?: 0)
    val docsBytes = (state.homeCategoryCounts[FileCategory.DOCUMENT]?.second ?: 0L) +
        (state.homeCategoryCounts[FileCategory.PDF]?.second ?: 0L) +
        (state.homeCategoryCounts[FileCategory.CODE]?.second ?: 0L)

    val catCards = remember(state.homeCategoryCounts, state.downloadsCountSize, state.installedApps.size) {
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
                CatDownload
            ) {
                vm.openDirectory("${vm.repo.internalRoot}/Download")
                vm.navigate(AppDestination.Explorer)
            },
            HomeCatCard(
                "Apps",
                if (state.installedApps.isEmpty()) "Backup & Share" else "${state.installedApps.size} installed",
                Icons.Rounded.Apps,
                CatApk
            ) {
                vm.loadInstalledApps()
                vm.navigate(AppDestination.InstalledApps)
            }
        )
    }

    val accent = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Compact Top Search Bar + Clean Settings Icon
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { showSearch = true; vm.setSearchBarOpen(true) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("home_search_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = secondaryColor, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Search files, PDFs, APKs...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { vm.navigate(AppDestination.Settings) },
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (state.updateInfo?.isNewer == true) {
                                Badge(containerColor = accent)
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        // Permission banner when needed
        if (!state.hasStoragePermission) {
            item {
                Surface(
                    color = accent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = accent)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Storage Access", style = MaterialTheme.typography.titleSmall)
                            Text("Browse folders, PDFs & clean storage", style = MaterialTheme.typography.labelSmall, color = secondaryColor)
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

        // 2. Calm Storage Overview Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(18.dp)
                    .testTag("home_storage_hero"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                            val pad = 4.dp.toPx()
                            val sz = Size(size.width - pad * 2, size.height - pad * 2)
                            drawArc(
                                color = trackColor,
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
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Internal Storage",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        primaryVolume?.let { vol ->
                            val used = (vol.totalBytes - vol.freeBytes).coerceAtLeast(0L)
                            Text(
                                text = "${FormatUtils.formatSize(used)} used  ·  ${FormatUtils.formatSize(vol.freeBytes)} free",
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                progress = { animatedUsed },
                                color = accent,
                                trackColor = trackColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        } ?: Text("Tap Analyze to inspect storage", style = MaterialTheme.typography.bodySmall, color = secondaryColor)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    FilledTonalButton(
                        onClick = {
                            vm.navigate(AppDestination.Tools)
                            vm.runStorageAnalyzer()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Analyze & Clean")
                    }
                }
            }
        }

        // 3. Clean 4x2 Category Grid (12.dp spacing, 16.dp rounded cards)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Categories",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                for (rowIdx in 0 until 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (colIdx in 0 until 2) {
                            val card = catCards[rowIdx * 2 + colIdx]
                            CategoryTile(card = card, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 4. Compact Quick Access Row (Internal Storage, WhatsApp Cleaner, Trash, Vault)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Quick Access",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickPill("Internal Storage", Icons.Rounded.Smartphone, accent) {
                        vm.openDirectory(vm.repo.internalRoot)
                        vm.navigate(AppDestination.Explorer)
                    }
                    QuickPill("WhatsApp Cleaner", Icons.Rounded.CleaningServices, CatImage) {
                        vm.navigate(AppDestination.SocialCleaner)
                    }
                    QuickPill("Trash", Icons.Rounded.DeleteOutline, CoralRed) {
                        vm.navigate(AppDestination.TrashBin)
                    }
                    QuickPill("Vault", Icons.Rounded.Lock, CatDocument) {
                        vm.navigate(AppDestination.Vault)
                    }
                }
            }
        }

        // 5. Clean Recent Files List (crisp 2-line hierarchy + subtle dividers)
        if (state.homeRecentFiles.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent Files",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.navigate(AppDestination.CategoryBrowser("RECENT", "Recent Files")) }) {
                        Text("See All")
                    }
                }
            }
            itemsIndexed(
                items = state.homeRecentFiles.take(8),
                key = { idx, it -> "recent_${idx}_${it.path}" }
            ) { idx, file ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.onItemClick(file) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileIconBadge(
                            item = file,
                            thumbnailLoader = vm.thumbnailLoader,
                            size = 44.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                file.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${FormatUtils.formatSize(file.size)}  •  ${FormatUtils.formatShortDate(file.lastModified)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryColor,
                                maxLines = 1
                            )
                        }
                    }
                    if (idx < minOf(state.homeRecentFiles.size, 8) - 1) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(start = 68.dp, end = 12.dp)
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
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
}

@Composable
private fun CategoryTile(card: HomeCatCard, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = card.onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(card.color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(card.icon, contentDescription = card.title, tint = card.color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                card.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                card.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}
