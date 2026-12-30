package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.engines.FileShelfSnapshot
import com.example.ui.theme.*
import com.example.utils.FormatUtils

/**
 * macOS Yoink-style collapsible File Shelf pill & action tray.
 */
@Composable
fun FileShelfOverlay(
    shelf: FileShelfSnapshot,
    onToggleExpand: () -> Unit,
    onCopyHere: () -> Unit,
    onMoveHere: () -> Unit,
    onZipShelf: () -> Unit,
    onShareAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (shelf.isEmpty) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(OledSurfaceHigh)
            .border(1.dp, EmeraldMint.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Layers, contentDescription = "File Shelf", tint = EmeraldMint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Shelf · ${shelf.count} item(s) · ${FormatUtils.formatSize(shelf.totalBytes)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (shelf.isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "Expand Shelf",
                tint = EmeraldMint
            )
        }
        AnimatedVisibility(visible = shelf.isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(onClick = onCopyHere) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Here")
                }
                Button(onClick = onMoveHere, colors = ButtonDefaults.buttonColors(containerColor = EmeraldMint)) {
                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Move Here", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onZipShelf) {
                    Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ZIP")
                }
                OutlinedButton(onClick = onShareAll) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
                TextButton(onClick = onClear) {
                    Text("Clear", color = CoralRed)
                }
            }
        }
    }
}
