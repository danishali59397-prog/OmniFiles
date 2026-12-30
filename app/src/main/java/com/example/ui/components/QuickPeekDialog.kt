package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.AppDestination
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Floating Instant Quick Peek preview card.
 * Safely decodes images, first PDF page, text snippet, or quick audio snippet without leaving the folder.
 */
@Composable
fun QuickPeekDialog(
    item: FileItem,
    vm: OmniViewModel,
    onOpenFull: () -> Unit,
    onDismiss: () -> Unit
) {
    var previewBitmap by remember(item.path) { mutableStateOf<Bitmap?>(null) }
    var textSnippet by remember(item.path) { mutableStateOf<String?>(null) }
    var pdfPageCount by remember(item.path) { mutableIntStateOf(0) }
    var hasGps by remember(item.path) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(item.path) {
        onDispose {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(item.path) {
        withContext(Dispatchers.IO) {
            when (item.category) {
                FileCategory.IMAGE -> {
                    runCatching {
                        hasGps = ExifInterface(item.path).latLong != null
                    }
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        previewBitmap = BitmapFactory.decodeFile(item.path, opts)
                    }
                }
                FileCategory.PDF -> {
                    runCatching {
                        ParcelFileDescriptor.open(File(item.path), ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                pdfPageCount = renderer.pageCount
                                if (renderer.pageCount > 0) {
                                    renderer.openPage(0).use { page ->
                                        val bmp = Bitmap.createBitmap(
                                            page.width.coerceAtMost(720),
                                            ((page.width.coerceAtMost(720).toFloat() / page.width) * page.height).toInt().coerceAtLeast(1),
                                            Bitmap.Config.ARGB_8888
                                        )
                                        bmp.eraseColor(android.graphics.Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        previewBitmap = bmp
                                    }
                                }
                            }
                        }
                    }
                }
                FileCategory.CODE, FileCategory.OTHER -> {
                    if (item.size in 1L..5_000_000L && item.extension.lowercase() in setOf(
                            "txt", "md", "log", "json", "xml", "kt", "java", "py", "js", "ts", "csv", "yml", "yaml", "ini", "sh"
                        )
                    ) {
                        textSnippet = runCatching {
                            File(item.path).bufferedReader().useLines { seq ->
                                seq.take(36).joinToString("\n")
                            }
                        }.getOrNull()
                    }
                }
                else -> {}
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileIconBadge(item, vm.thumbnailLoader, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${FormatUtils.formatSize(item.size)} · ${FormatUtils.formatShortDate(item.lastModified)}" +
                            if (pdfPageCount > 0) " · $pdfPageCount pages" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasGps) {
                    Surface(color = CoralRed.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = CoralRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("GPS Location Found", style = MaterialTheme.typography.labelMedium, color = CoralRed, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                onDismiss()
                                vm.navigate(AppDestination.ExifCompressor(listOf(item.path)))
                            }) { Text("Scrub", color = CoralRed) }
                        }
                    }
                }

                previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledBlack)
                    )
                }

                textSnippet?.let { snippet ->
                    Surface(color = OledBlack, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = snippet,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = TextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (item.category == FileCategory.AUDIO || item.category == FileCategory.VIDEO) {
                    FilledTonalButton(
                        onClick = {
                            if (isPlaying) {
                                runCatching { player?.pause() }
                                isPlaying = false
                            } else {
                                if (player == null) {
                                    player = runCatching {
                                        MediaPlayer().apply {
                                            setDataSource(item.path)
                                            prepare()
                                            setOnCompletionListener { isPlaying = false }
                                            start()
                                        }
                                    }.getOrNull()
                                    isPlaying = player != null
                                } else {
                                    runCatching { player?.start() }
                                    isPlaying = true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPlaying) "Pause Quick Snippet" else "Play Quick Snippet")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.addToShelf(listOf(item)); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Shelf")
                    }
                    OutlinedButton(onClick = { vm.shareFiles(listOf(item)); onDismiss() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        confirmButton = {
            Button(onClick = onOpenFull) {
                Text("Open Full")
            }
        }
    )
}
