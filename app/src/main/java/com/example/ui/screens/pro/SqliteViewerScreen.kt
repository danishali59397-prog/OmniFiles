package com.example.ui.screens.pro

import android.database.sqlite.SQLiteDatabase
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SqliteTableInfo(val name: String, val rowCount: Long)

private data class SqlitePage(
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
    val hasMore: Boolean = false
)

private fun quoteIdent(name: String): String = "\"${name.replace("\"", "\"\"")}\""

@Composable
fun SqliteViewerScreen(
    filePath: String,
    displayName: String,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var db by remember(filePath) { mutableStateOf<SQLiteDatabase?>(null) }
    var tables by remember { mutableStateOf<List<SqliteTableInfo>>(emptyList()) }
    var selectedTable by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var pageIndex by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf(SqlitePage()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val pageSize = 100

    DisposableEffect(filePath) {
        onDispose {
            runCatching { db?.close() }
        }
    }

    LaunchedEffect(filePath) {
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val opened = SQLiteDatabase.openDatabase(
                    filePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                )
                val list = mutableListOf<SqliteTableInfo>()
                opened.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                    null
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val tName = cursor.getString(0)
                        val count = runCatching {
                            opened.rawQuery("SELECT COUNT(*) FROM ${quoteIdent(tName)}", null).use { c2 ->
                                if (c2.moveToFirst()) c2.getLong(0) else 0L
                            }
                        }.getOrDefault(0L)
                        list.add(SqliteTableInfo(tName, count))
                    }
                }
                opened to list
            }
        }
        res.onSuccess { (opened, list) ->
            db = opened
            tables = list
            selectedTable = list.firstOrNull()?.name
            errorMsg = null
        }.onFailure {
            errorMsg = it.message ?: "Failed to open SQLite database"
        }
        isLoading = false
    }

    LaunchedEffect(db, selectedTable, pageIndex, searchQuery) {
        val database = db ?: return@LaunchedEffect
        val table = selectedTable ?: return@LaunchedEffect
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val qTable = quoteIdent(table)
                val offset = pageIndex * pageSize
                val cols = mutableListOf<String>()
                database.rawQuery("PRAGMA table_info($qTable)", null).use { c ->
                    while (c.moveToNext()) cols.add(c.getString(1))
                }
                val q = searchQuery.trim()
                val whereClause: String
                val args: Array<String>
                if (q.isNotEmpty() && cols.isNotEmpty()) {
                    whereClause = " WHERE " + cols.joinToString(" OR ") { "CAST(${quoteIdent(it)} AS TEXT) LIKE ?" }
                    args = Array(cols.size) { "%$q%" }
                } else {
                    whereClause = ""
                    args = emptyArray()
                }
                val sql = "SELECT * FROM $qTable$whereClause LIMIT ${pageSize + 1} OFFSET $offset"
                val rows = mutableListOf<List<String>>()
                var columnNames: List<String> = cols
                database.rawQuery(sql, args).use { cursor ->
                    if (columnNames.isEmpty()) columnNames = cursor.columnNames.map { it.orEmpty() }
                    while (cursor.moveToNext()) {
                        rows.add((0 until cursor.columnCount).map { idx ->
                            when (cursor.getType(idx)) {
                                android.database.Cursor.FIELD_TYPE_NULL -> "NULL"
                                android.database.Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cursor.getBlob(idx).size}B>"
                                else -> cursor.getString(idx) ?: ""
                            }
                        })
                    }
                }
                val hasMore = rows.size > pageSize
                SqlitePage(columnNames, rows.take(pageSize), hasMore)
            }
        }
        res.onSuccess { page = it; errorMsg = null }
            .onFailure { errorMsg = it.message ?: "Query failed" }
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("sqlite_back")) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Read-only SQLite Browser • ${tables.size} table(s)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }

        if (tables.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tables, key = { it.name }) { t ->
                    FilterChip(
                        selected = selectedTable == t.name,
                        onClick = { selectedTable = t.name; pageIndex = 0 },
                        label = { Text("${t.name} (${t.rowCount})") },
                        modifier = Modifier.testTag("sqlite_table_${t.name}")
                    )
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it; pageIndex = 0 },
            label = { Text("Search rows") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("sqlite_search")
        )

        errorMsg?.let {
            Text(it, color = CoralRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }

        if (isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val hScroll = rememberScrollState()
            Box(modifier = Modifier.weight(1f).fillMaxWidth().horizontalScroll(hScroll)) {
                LazyColumn(modifier = Modifier.fillMaxHeight()) {
                    if (page.columns.isNotEmpty()) {
                        stickyHeader {
                            Row(
                                modifier = Modifier
                                    .background(OledSurfaceContainer)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                page.columns.forEach { col ->
                                    Text(
                                        col,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(136.dp).padding(end = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(page.rows, key = { idx, _ -> idx }) { idx, row ->
                        Row(
                            modifier = Modifier
                                .background(if (idx % 2 == 0) OledBlack else OledSurface)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            row.forEach { cell ->
                                Text(
                                    cell,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(136.dp).padding(end = 8.dp)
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
            TextButton(
                onClick = { if (pageIndex > 0) pageIndex-- },
                enabled = pageIndex > 0,
                modifier = Modifier.testTag("sqlite_prev")
            ) { Text("Previous") }
            Text("Page ${pageIndex + 1} (${pageSize}/page)", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            TextButton(
                onClick = { if (page.hasMore) pageIndex++ },
                enabled = page.hasMore,
                modifier = Modifier.testTag("sqlite_next")
            ) { Text("Next") }
        }
    }
}
