package com.example.ui.screens.viewers

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.ui.state.OmniViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun PdfViewerScreen(
    filePath: String,
    displayName: String,
    vaultId: String?,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var invertDark by remember { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pageCount by remember { mutableIntStateOf(0) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var secureTempFile by remember { mutableStateOf<File?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(filePath, vaultId) {
        withContext(Dispatchers.IO) {
            runCatching {
                val targetFile = if (vaultId != null) {
                    val entry = vm.prefs.loadVaultEntries().firstOrNull { it.id == vaultId }
                        ?: error("Vault entry missing")
                    val bytes = vm.vaultManager.decryptToBytes(entry).getOrThrow()
                    File.createTempFile("vpdf_", ".pdf", context.cacheDir).also { tf ->
                        FileOutputStream(tf).use { it.write(bytes) }
                        secureTempFile = tf
                    }
                } else File(filePath)

                val descriptor = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdf = PdfRenderer(descriptor)
                pfd = descriptor
                renderer = pdf
                pageCount = pdf.pageCount
            }.onFailure { errorMsg = it.message ?: "Unable to open PDF" }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            secureTempFile?.let { tf ->
                runCatching {
                    val zeros = ByteArray(minOf(tf.length().toInt(), 64 * 1024))
                    FileOutputStream(tf).use { it.write(zeros) }
                }
                tf.delete()
            }
        }
    }

    val invertFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -0.88f, 0f, 0f, 0f, 232f,
                    0f, -0.88f, 0f, 0f, 235f,
                    0f, 0f, -0.86f, 0f, 238f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    val currentPage by remember { derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceAtLeast(1) } }
    val sharePdf: () -> Unit = {
        runCatching {
            val file = secureTempFile ?: File(filePath)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share PDF"))
        }.onFailure {
            vm.toast("Unable to share PDF: ${it.message ?: "error"}")
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pageCount > 0) {
                    Text(
                        "$currentPage / $pageCount · ${(scale * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = { invertDark = !invertDark }) {
                Icon(
                    imageVector = if (invertDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Toggle soft dark page invert",
                    tint = if (invertDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (vaultId == null) {
                IconButton(onClick = sharePdf) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
                }
            }
        }

        when {
            errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
            }
            renderer == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            else -> {
                val activeRenderer = renderer!!
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 3.2f)
                            }
                        },
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(count = pageCount, key = { idx -> "pdf_page_$idx" }) { index ->
                        var pageBitmap by remember(index) { mutableStateOf<Bitmap?>(null) }
                        LaunchedEffect(index) {
                            pageBitmap = withContext(Dispatchers.IO) {
                                synchronized(activeRenderer) {
                                    activeRenderer.openPage(index).use { page ->
                                        val w = (page.width * 2).coerceAtMost(1440)
                                        val h = (page.height * (w.toFloat() / page.width)).toInt().coerceAtLeast(1)
                                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                        bmp.eraseColor(Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        bmp
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(scale.coerceAtLeast(1f))
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                .background(if (invertDark) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = pageBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF page ${index + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    colorFilter = if (invertDark) invertFilter else null,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Box(Modifier.fillMaxWidth().height(340.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                if (pageCount > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$currentPage", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { target ->
                                scope.launch { listState.scrollToItem((target.toInt() - 1).coerceIn(0, pageCount - 1)) }
                            },
                            valueRange = 1f..pageCount.toFloat(),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text("$pageCount", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
