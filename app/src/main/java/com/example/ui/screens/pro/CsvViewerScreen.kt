package com.example.ui.screens.pro

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.engines.CsvParser
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class CsvPageData(
    val headers: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val hasMore: Boolean = false
)

@Composable
fun CsvViewerScreen(
    filePath: String,
    displayName: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val pageSize = 100
    var searchQuery by remember { mutableStateOf("") }
    var pageIndex by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf(CsvPageData()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(filePath, pageIndex, searchQuery) {
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val delim = CsvParser.delimiterForFile(displayName)
                val q = searchQuery.trim().lowercase()
                val startRow = pageIndex * pageSize
                var headers: List<String> = emptyList()
                val rows = mutableListOf<List<String>>()
                var matchIdx = 0
                var hasMore = false

                File(filePath).bufferedReader().useLines { seq ->
                    for ((lineNum, rawLine) in seq.withIndex()) {
                        if (lineNum == 0) {
                            headers = CsvParser.parseLine(rawLine, delim)
                            continue
                        }
                        if (q.isNotEmpty() && !rawLine.lowercase().contains(q)) continue
                        if (matchIdx < startRow) {
                            matchIdx++
                            continue
                        }
                        if (rows.size >= pageSize) {
                            hasMore = true
                            break
                        }
                        rows.add(CsvParser.parseLine(rawLine, delim))
                        matchIdx++
                    }
                }
                CsvPageData(headers, rows, hasMore)
            }
        }
        res.onSuccess { data = it; errorMsg = null }
            .onFailure { errorMsg = it.message ?: "Failed to parse CSV" }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("csv_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Spreadsheet Viewer • ${data.headers.size} column(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it; pageIndex = 0 },
            label = { Text("Search rows") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("csv_search")
        )

        errorMsg?.let { Text(it, color = CoralRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp)) }

        if (isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val hScroll = rememberScrollState()
            Box(modifier = Modifier.weight(1f).fillMaxWidth().horizontalScroll(hScroll)) {
                LazyColumn(modifier = Modifier.fillMaxHeight()) {
                    if (data.headers.isNotEmpty()) {
                        stickyHeader {
                            Row(
                                modifier = Modifier
                                    .background(OledSurfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    "#",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = TextMuted,
                                    modifier = Modifier.width(44.dp)
                                )
                                data.headers.forEach { h ->
                                    Text(
                                        h,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(140.dp).padding(end = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(data.rows, key = { idx, _ -> idx }) { idx, row ->
                        Row(
                            modifier = Modifier
                                .background(if (idx % 2 == 0) OledBlack else OledSurface)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                "${pageIndex * pageSize + idx + 1}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = TextMuted,
                                modifier = Modifier.width(44.dp)
                            )
                            val colCount = maxOf(data.headers.size, row.size)
                            for (c in 0 until colCount) {
                                Text(
                                    row.getOrElse(c) { "" },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(140.dp).padding(end = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OledSurface)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0, modifier = Modifier.testTag("csv_prev")) {
                Text("Previous")
            }
            Text("Page ${pageIndex + 1} (${pageSize}/page)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            TextButton(onClick = { if (data.hasMore) pageIndex++ }, enabled = data.hasMore, modifier = Modifier.testTag("csv_next")) {
                Text("Next")
            }
        }
    }
}
