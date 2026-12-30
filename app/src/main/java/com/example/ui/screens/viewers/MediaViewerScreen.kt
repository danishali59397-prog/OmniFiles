package com.example.ui.screens.viewers

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MediaViewerScreen(
    filePath: String,
    galleryPaths: List<String>,
    displayName: String,
    vaultId: String?,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val category = remember(displayName) { FileItem.categorize(displayName, false) }

    when (category) {
        FileCategory.VIDEO -> VideoPreviewPlayer(filePath, displayName, onBack)
        FileCategory.AUDIO -> AudioPreviewPlayer(filePath, displayName, onBack)
        else -> ImageGalleryViewer(filePath, galleryPaths, displayName, vaultId, vm, onBack)
    }
}

@Composable
private fun ImageGalleryViewer(
    initialPath: String,
    galleryPaths: List<String>,
    displayName: String,
    vaultId: String?,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val startIdx = galleryPaths.indexOf(initialPath).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIdx, pageCount = { galleryPaths.size })

    var rotation by remember { mutableFloatStateOf(0f) }
    var showExif by remember { mutableStateOf(false) }
    var exifLines by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var hasGps by remember { mutableStateOf(false) }

    val activePath = galleryPaths.getOrElse(pagerState.currentPage) { initialPath }

    LaunchedEffect(activePath, showExif) {
        if (showExif && vaultId == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val exif = ExifInterface(activePath)
                    val coords = exif.latLong
                    (coords != null) to listOf(
                        "Dimensions" to "${exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)} × ${exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)}",
                        "Camera" to (exif.getAttribute(ExifInterface.TAG_MODEL) ?: "—"),
                        "Captured" to (exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: "—"),
                        "ISO" to (exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: "—"),
                        "Aperture" to (exif.getAttribute(ExifInterface.TAG_F_NUMBER) ?: "—"),
                        "Exposure" to (exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME) ?: "—"),
                        "GPS" to (coords?.let { "${it[0]}, ${it[1]}" } ?: "None")
                    )
                }.getOrDefault(false to emptyList())
            }
            hasGps = loaded.first
            exifLines = loaded.second
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface.copy(alpha = 0.85f)).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text(
                if (vaultId != null) displayName else File(activePath).name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate")
            }
            if (vaultId == null) {
                IconButton(onClick = { showExif = true }) {
                    Icon(Icons.Rounded.Info, contentDescription = "EXIF metadata")
                }
                IconButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val bmp = BitmapFactory.decodeFile(activePath) ?: error("Cannot decode image")
                            WallpaperManager.getInstance(context).setBitmap(bmp)
                        }.onSuccess { vm.toast("Wallpaper updated") }
                            .onFailure { vm.toast("Failed to set wallpaper") }
                    }
                }) {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = "Set wallpaper")
                }
                IconButton(onClick = {
                    val f = File(activePath)
                    vm.shareFiles(listOf(FileItem(f.absolutePath, f.name, false, f.length(), f.lastModified(), f.extension, FileCategory.IMAGE)))
                }) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share")
                }
            }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            val path = galleryPaths[page]
            var bmp by remember(path, vaultId) { mutableStateOf<Bitmap?>(null) }
            var scale by remember(path) { mutableFloatStateOf(1f) }
            var offsetX by remember(path) { mutableFloatStateOf(0f) }
            var offsetY by remember(path) { mutableFloatStateOf(0f) }

            LaunchedEffect(path, vaultId) {
                bmp = withContext(Dispatchers.IO) {
                    if (vaultId != null) {
                        val entry = vm.prefs.loadVaultEntries().firstOrNull { it.id == vaultId } ?: return@withContext null
                        val bytes = vm.vaultManager.decryptToBytes(entry).getOrNull() ?: return@withContext null
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } else {
                        BitmapFactory.decodeFile(path)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = newScale
                            if (newScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val image = bmp
                if (image != null) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY,
                                rotationZ = rotation
                            )
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
        }
    }

    if (showExif) {
        AlertDialog(
            onDismissRequest = { showExif = false },
            title = { Text("EXIF Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasGps) {
                        Surface(
                            color = CoralRed.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = CoralRed, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("GPS Found — Location metadata exposed", style = MaterialTheme.typography.labelMedium, color = CoralRed)
                            }
                        }
                    }
                    exifLines.forEach { (k, v) ->
                        Row {
                            Text("$k: ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(v, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            dismissButton = {
                if (hasGps && vaultId == null) {
                    TextButton(onClick = {
                        showExif = false
                        vm.navigate(com.example.data.model.AppDestination.ExifCompressor(listOf(activePath)))
                    }) {
                        Text("Scrub GPS", color = CoralRed)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showExif = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun VideoPreviewPlayer(filePath: String, displayName: String, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text(displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.fromFile(File(filePath)))
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setOnPreparedListener { it.isLooping = false; start() }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun AudioPreviewPlayer(filePath: String, displayName: String, onBack: () -> Unit) {
    val player = remember { MediaPlayer() }
    var isPlaying by remember { mutableStateOf(false) }
    var duration by remember { mutableIntStateOf(1) }
    var position by remember { mutableIntStateOf(0) }

    LaunchedEffect(filePath) {
        runCatching {
            player.reset()
            player.setDataSource(filePath)
            player.prepare()
            duration = player.duration.coerceAtLeast(1)
            player.start()
            isPlaying = true
        }
        while (true) {
            if (isPlaying) {
                position = runCatching { player.currentPosition }.getOrDefault(0)
                isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
            }
            delay(250)
        }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { player.release() } }
    }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Text("Audio Player", style = MaterialTheme.typography.titleMedium)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(OledSurfaceContainer)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CyberViolet, modifier = Modifier.size(64.dp))
                Text(displayName, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Slider(
                    value = position.toFloat(),
                    onValueChange = {
                        position = it.toInt()
                        runCatching { player.seekTo(it.toInt()) }
                    },
                    valueRange = 0f..duration.toFloat()
                )
                FilledIconButton(
                    onClick = {
                        if (isPlaying) {
                            player.pause()
                            isPlaying = false
                        } else {
                            player.start()
                            isPlaying = true
                        }
                    },
                    modifier = Modifier.size(60.dp)
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}
