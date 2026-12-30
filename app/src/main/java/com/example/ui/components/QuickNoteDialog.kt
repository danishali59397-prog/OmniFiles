package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import com.example.data.engines.NoteToPdfEngine
import com.example.data.engines.QuickNoteFormat
import kotlinx.coroutines.launch

@Composable
fun QuickNoteToPdfDialog(
    outputDir: String,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(QuickNoteFormat.PDF) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Note / Paste to PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Document title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Paste or type text…") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    val clip = clipboard.getText()?.text
                    if (!clip.isNullOrEmpty()) body = if (body.isBlank()) clip else "$body\n$clip"
                }) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste from Clipboard")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickNoteFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.ext.uppercase()) }
                        )
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                enabled = !isSaving && body.isNotBlank(),
                onClick = {
                    isSaving = true
                    scope.launch {
                        NoteToPdfEngine.saveNote(outputDir, title, body, format)
                            .onSuccess { onSaved("Saved ${it.name}"); onDismiss() }
                            .onFailure { onSaved(it.message ?: "Failed to save note"); isSaving = false }
                    }
                }
            ) { Text(if (isSaving) "Saving…" else "Save ${format.ext.uppercase()}") }
        }
    )
}
