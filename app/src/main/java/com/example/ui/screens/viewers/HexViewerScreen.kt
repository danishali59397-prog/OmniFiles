package com.example.ui.screens.viewers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

private const val HEX_PAGE_SIZE = 2048 // 2KB per page = 128 lines of 16 bytes

@Composable
fun HexViewerScreen(
    filePath: String,
    displayName: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var page by remember { mutableIntStateOf(0) }
    var totalSize by remember { mutableLongStateOf(0L) }
    var dump by remember { mutableStateOf("") }

    LaunchedEffect(filePath, page) {
        dump = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(filePath)
                totalSize = f.length()
                val offset = page.toLong() * HEX_PAGE_SIZE
                if (offset >= totalSize) return@runCatching "(End of file)"
                RandomAccessFile(f, "r").use { raf ->
                    raf.seek(offset)
                    val len = minOf(HEX_PAGE_SIZE.toLong(), totalSize - offset).toInt()
                    val buf = ByteArray(len)
                    raf.readFully(buf)
                    buildString {
                        var i = 0
                        while (i < len) {
                            append("%08X  ".format(offset + i))
                            val ascii = StringBuilder()
                            for (j in 0 until 16) {
                                if (i + j < len) {
                                    val b = buf[i + j].toInt() and 0xFF
                                    append("%02X ".format(b))
                                    ascii.append(if (b in 32..126) b.toChar() else '.')
                                } else {
                                    append("   ")
                                }
                                if (j == 7) append(' ')
                            }
                            append(" |")
                            append(ascii)
                            append("|\n")
                            i += 16
                        }
                    }
                }
            }.getOrElse { "Error: ${it.message}" }
        }
    }

    val totalPages = ((totalSize + HEX_PAGE_SIZE - 1) / HEX_PAGE_SIZE).coerceAtLeast(1L)

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(OledSurface).padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("HEX · $displayName", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${FormatUtils.formatSize(totalSize)} · Page ${page + 1}/$totalPages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { if (page > 0) page-- }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous page")
            }
            IconButton(onClick = { if (page + 1 < totalPages) page++ }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Next page")
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = dump,
                fontFamily = JetBrainsMonoFont,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = EmeraldMint
            )
        }
    }
}
