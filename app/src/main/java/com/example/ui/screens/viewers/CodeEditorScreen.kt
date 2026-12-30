package com.example.ui.screens.viewers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.state.OmniViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

private const val CHUNK_SIZE_BYTES = 256 * 1024L

@Composable
fun CodeEditorScreen(
    filePath: String,
    displayName: String,
    archivePath: String?,
    archiveEntry: String?,
    vaultId: String?,
    vm: OmniViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val ext = remember(displayName) { displayName.substringAfterLast('.', "").lowercase() }

    var text by remember { mutableStateOf("") }
    var isLoaded by remember { mutableStateOf(false) }
    var isDirty by remember { mutableStateOf(false) }
    var wordWrap by remember { mutableStateOf(true) }
    var markdownPreview by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }

    // Streaming pagination for huge log files
    var fileSize by remember { mutableLongStateOf(0L) }
    var chunkIndex by remember { mutableIntStateOf(0) }
    val isChunked = fileSize > CHUNK_SIZE_BYTES && archivePath == null && vaultId == null

    // Undo / Redo stacks
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    suspend fun loadContent(chunk: Int = 0) {
        withContext(Dispatchers.IO) {
            val loaded = when {
                archivePath != null && archiveEntry != null -> {
                    vm.archiveEngine.readTextFromZipEntry(archivePath, archiveEntry).getOrElse { "Error: ${it.message}" }
                }
                vaultId != null -> {
                    val entry = vm.prefs.loadVaultEntries().firstOrNull { it.id == vaultId }
                    if (entry != null) {
                        vm.vaultManager.decryptToBytes(entry).getOrNull()?.toString(Charsets.UTF_8) ?: "Decrypt failed"
                    } else "Vault entry not found"
                }
                else -> {
                    val f = File(filePath)
                    fileSize = f.length()
                    if (fileSize <= CHUNK_SIZE_BYTES) {
                        runCatching { f.readText(Charsets.UTF_8) }.getOrElse { "Error: ${it.message}" }
                    } else {
                        RandomAccessFile(f, "r").use { raf ->
                            val offset = chunk * CHUNK_SIZE_BYTES
                            raf.seek(offset.coerceAtMost(fileSize))
                            val len = minOf(CHUNK_SIZE_BYTES, (fileSize - offset).coerceAtLeast(0L)).toInt()
                            val buf = ByteArray(len)
                            raf.readFully(buf)
                            String(buf, Charsets.UTF_8)
                        }
                    }
                }
            }
            text = loaded
            isLoaded = true
            isDirty = false
        }
    }

    LaunchedEffect(filePath, archivePath, archiveEntry, vaultId, chunkIndex) {
        loadContent(chunkIndex)
    }

    fun pushEdit(next: String) {
        if (undoStack.size > 40) undoStack.removeAt(0)
        undoStack.add(text)
        redoStack.clear()
        text = next
        isDirty = true
    }

    fun saveFile() {
        scope.launch {
            withContext(Dispatchers.IO) {
                when {
                    archivePath != null && archiveEntry != null -> {
                        vm.archiveEngine.updateTextInZipEntry(archivePath, archiveEntry, text)
                            .onSuccess { vm.toast("Saved inside archive") }
                            .onFailure { vm.toast(it.message ?: "Save failed") }
                    }
                    vaultId != null -> vm.toast("Restore file to edit vault entries")
                    isChunked -> vm.toast("Large streamed logs open read-only")
                    else -> {
                        runCatching { File(filePath).writeText(text, Charsets.UTF_8) }
                            .onSuccess { isDirty = false; vm.toast("Saved $displayName") }
                            .onFailure { vm.toast(it.message ?: "Save failed") }
                    }
                }
            }
        }
    }

    val syntaxTransformation = remember(ext) { SyntaxHighlightTransformation(ext) }
    val lines = remember(text) { text.count { it == '\n' } + 1 }

    Column(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OledSurface)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${if (isDirty) "● " else ""}$displayName",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${ext.uppercase().ifEmpty { "TEXT" }} · $lines lines${if (isChunked) " · Streamed chunk ${chunkIndex + 1}" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (undoStack.isNotEmpty()) {
                IconButton(onClick = {
                    redoStack.add(text)
                    text = undoStack.removeAt(undoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo") }
            }
            if (redoStack.isNotEmpty()) {
                IconButton(onClick = {
                    undoStack.add(text)
                    text = redoStack.removeAt(redoStack.lastIndex)
                }) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo") }
            }
            IconButton(onClick = { showFindBar = !showFindBar }) {
                Icon(Icons.Rounded.FindReplace, contentDescription = "Find & Replace")
            }
            IconButton(onClick = { saveFile() }) {
                Icon(Icons.Rounded.Save, contentDescription = "Save", tint = if (isDirty) EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Secondary Format Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OledSurfaceContainer)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(selected = wordWrap, onClick = { wordWrap = !wordWrap }, label = { Text("Wrap") })
            if (ext == "json") {
                AssistChip(onClick = {
                    runCatching {
                        val trimmed = text.trim()
                        val pretty = if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2)
                        else JSONObject(trimmed).toString(2)
                        pushEdit(pretty)
                    }.onFailure { vm.toast("Invalid JSON") }
                }, label = { Text("Pretty JSON") })
                AssistChip(onClick = {
                    runCatching {
                        val trimmed = text.trim()
                        val mini = if (trimmed.startsWith("[")) JSONArray(trimmed).toString()
                        else JSONObject(trimmed).toString()
                        pushEdit(mini)
                    }.onFailure { vm.toast("Invalid JSON") }
                }, label = { Text("Minify") })
            }
            if (ext in setOf("md", "markdown")) {
                FilterChip(
                    selected = markdownPreview,
                    onClick = { markdownPreview = !markdownPreview },
                    label = { Text("Preview MD") }
                )
            }
            if (isChunked) {
                AssistChip(onClick = { if (chunkIndex > 0) chunkIndex-- }, label = { Text("← Prev 256KB") })
                AssistChip(
                    onClick = { if ((chunkIndex + 1) * CHUNK_SIZE_BYTES < fileSize) chunkIndex++ },
                    label = { Text("Next 256KB →") }
                )
            }
        }

        if (showFindBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OledSurfaceContainer)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = findText, onValueChange = { findText = it },
                    placeholder = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = replaceText, onValueChange = { replaceText = it },
                    placeholder = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    if (findText.isNotEmpty()) pushEdit(text.replace(findText, replaceText))
                }) { Text("All") }
            }
        }

        if (!isLoaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (markdownPreview) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                text.lines().forEach { line ->
                    when {
                        line.startsWith("# ") -> Text(line.removePrefix("# "), style = MaterialTheme.typography.headlineMedium, color = EmeraldMint)
                        line.startsWith("## ") -> Text(line.removePrefix("## "), style = MaterialTheme.typography.titleLarge, color = CobaltBlue)
                        line.startsWith("### ") -> Text(line.removePrefix("### "), style = MaterialTheme.typography.titleMedium)
                        line.startsWith("- ") || line.startsWith("* ") -> Text("• ${line.drop(2)}", style = MaterialTheme.typography.bodyMedium)
                        line.startsWith("> ") -> Text(line.drop(2), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                        else -> Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
                    .padding(vertical = 8.dp)
            ) {
                // Line numbers gutter
                Text(
                    text = (1..lines).joinToString("\n"),
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier)
                        .padding(end = 12.dp)
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { if (!isChunked) pushEdit(it) },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = TextPrimary
                        ),
                        cursorBrush = SolidColor(EmeraldMint),
                        visualTransformation = syntaxTransformation,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private class SyntaxHighlightTransformation(private val ext: String) : VisualTransformation {
    private val keywordRegex = Regex("\\b(fun|val|var|class|object|interface|return|if|else|when|for|while|import|package|public|private|true|false|null|function|const|let|async|await|def|echo|export|SELECT|FROM|WHERE)\\b")
    private val stringRegex = Regex("\"[^\"\\\\]*(?:\\\\.[^\"\\\\]*)*\"|'[^'\\\\]*(?:\\\\.[^'\\\\]*)*'")
    private val commentRegex = Regex("//.*$|#.*$|/\\*.*?\\*/", RegexOption.MULTILINE)
    private val numberRegex = Regex("\\b\\d+(?:\\.\\d+)?\\b")
    private val xmlTagRegex = Regex("</?[a-zA-Z0-9_:-]+|>")
    private val jsonKeyRegex = Regex("\"[^\"]+\"(?=\\s*:)")

    override fun filter(text: AnnotatedString): TransformedText {
        if (text.length > 60_000) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildAnnotatedString {
            append(text.text)
            when (ext) {
                "json" -> {
                    numberRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxNumber), it.range.first, it.range.last + 1) }
                    stringRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxString), it.range.first, it.range.last + 1) }
                    jsonKeyRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxKey, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1) }
                    keywordRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxKeyword), it.range.first, it.range.last + 1) }
                }
                "xml", "html", "htm" -> {
                    xmlTagRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxTag), it.range.first, it.range.last + 1) }
                    stringRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxString), it.range.first, it.range.last + 1) }
                }
                else -> {
                    keywordRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxKeyword), it.range.first, it.range.last + 1) }
                    numberRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxNumber), it.range.first, it.range.last + 1) }
                    stringRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxString), it.range.first, it.range.last + 1) }
                    commentRegex.findAll(text.text).forEach { addStyle(SpanStyle(color = SyntaxComment), it.range.first, it.range.last + 1) }
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
