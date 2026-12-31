package com.example.ui.screens.whatsapp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.whatsapp.WaMediaType
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun WhatsAppMediaPreviewDialog(
    title: String,
    sizeBytes: Long,
    mediaType: WaMediaType,
    file: File?,
    contentUri: Uri?,
    saveLabel: String,
    onSave: () -> Unit,
    onRepostWa: () -> Unit,
    onShare: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var previewBitmap by remember(file?.absolutePath, contentUri) { mutableStateOf<Bitmap?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(false) }

    DisposableEffect(file?.absolutePath, contentUri) {
        onDispose {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(file?.absolutePath, contentUri, mediaType) {
        if (mediaType == WaMediaType.PHOTO) {
            previewBitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    when {
                        file != null && file.exists() -> BitmapFactory.decodeFile(file.absolutePath, bounds)
                        contentUri != null -> context.contentResolver.openInputStream(contentUri)?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                    }
                    var sample = 1
                    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                    while (maxDim / (sample * 2) >= 1080) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    when {
                        file != null && file.exists() -> BitmapFactory.decodeFile(file.absolutePath, opts)
                        contentUri != null -> context.contentResolver.openInputStream(contentUri)?.use {
                            BitmapFactory.decodeStream(it, null, opts)
                        }
                        else -> null
                    }
                }.getOrNull()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${mediaType.label} · ${FormatUtils.formatSize(sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (mediaType) {
                    WaMediaType.PHOTO -> {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    WaMediaType.VIDEO -> {
                        val playUri = contentUri ?: file?.let { Uri.fromFile(it) }
                        if (playUri != null) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        val controller = MediaController(ctx)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setVideoURI(playUri)
                                        setOnPreparedListener { mp ->
                                            mp.isLooping = true
                                            start()
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.Black)
                            )
                        }
                    }

                    WaMediaType.VOICE -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        if (isPlaying) {
                                            runCatching { player?.pause() }
                                            isPlaying = false
                                        } else {
                                            if (player == null) {
                                                player = runCatching {
                                                    MediaPlayer().apply {
                                                        when {
                                                            file != null && file.exists() -> setDataSource(file.absolutePath)
                                                            contentUri != null -> setDataSource(context, contentUri)
                                                        }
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
                                    }
                                ) {
                                    Icon(
                                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isPlaying) "Pause Voice Note" else "Play Voice Note")
                                }
                            }
                        }
                    }
                }

                // Action Row: Save/Restore + Repost to WA + Share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onSave, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(saveLabel, maxLines = 1)
                    }
                    FilledTonalButton(onClick = onRepostWa, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Repost", maxLines = 1)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                    if (onDelete != null) {
                        OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
