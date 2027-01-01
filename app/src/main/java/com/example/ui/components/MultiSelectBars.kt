package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.utils.FormatUtils

/**
 * Calm Slate & Sage contextual top bar displayed when Multi-Select Mode is active.
 */
@Composable
fun ContextualSelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    onExit: () -> Unit,
    onToggleSelectAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onExit,
            modifier = Modifier.testTag("selection_exit_button")
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Exit selection mode")
        }
        Text(
            text = "$selectedCount selected",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            modifier = Modifier.weight(1f).padding(start = 4.dp)
        )
        TextButton(
            onClick = onToggleSelectAll,
            modifier = Modifier.heightIn(min = 48.dp).testTag("selection_toggle_all_button")
        ) {
            Icon(
                imageVector = if (allSelected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (allSelected) "Deselect All" else "Select All",
                color = accent,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * Clean floating bottom bulk action bar (Copy, Move, ZIP, Share, Delete + optional image/rename actions).
 * Zero Shelf clutter.
 */
@Composable
fun BulkSelectionBottomBar(
    visible: Boolean,
    selectedCount: Int,
    totalBytes: Long,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onCopy: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onZip: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onMakePdf: (() -> Unit)? = null,
    onCompressPhotos: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error

    AnimatedVisibility(
        visible = visible && selectedCount > 0,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (onMakePdf != null || onCompressPhotos != null || (onRename != null && selectedCount >= 2)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onMakePdf != null) {
                        AssistChip(
                            onClick = onMakePdf,
                            label = { Text("Make PDF") },
                            leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.testTag("bulk_make_pdf_chip")
                        )
                    }
                    if (onCompressPhotos != null) {
                        AssistChip(
                            onClick = onCompressPhotos,
                            label = { Text("Compress") },
                            leadingIcon = { Icon(Icons.Rounded.PhotoSizeSelectLarge, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.testTag("bulk_compress_chip")
                        )
                    }
                    if (onRename != null && selectedCount >= 2) {
                        AssistChip(
                            onClick = onRename,
                            label = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.testTag("bulk_rename_chip")
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onCopy != null) {
                        BulkActionButton(Icons.Rounded.ContentCopy, "Copy", MaterialTheme.colorScheme.onSurface, "bulk_copy_button", onCopy)
                    }
                    if (onMove != null) {
                        BulkActionButton(Icons.AutoMirrored.Rounded.DriveFileMove, "Move", MaterialTheme.colorScheme.onSurface, "bulk_move_button", onMove)
                    }
                    if (onZip != null) {
                        BulkActionButton(Icons.Rounded.FolderZip, "ZIP", accent, "bulk_zip_button", onZip)
                    }
                    BulkActionButton(Icons.Rounded.Share, "Share", MaterialTheme.colorScheme.onSurface, "bulk_share_button", onShare)
                    BulkActionButton(
                        Icons.Rounded.Delete,
                        if (totalBytes > 0L) "Delete · ${FormatUtils.formatSize(totalBytes)}" else "Delete",
                        errorColor,
                        "bulk_delete_button",
                        onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .widthIn(min = 66.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 10.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/**
 * Calm eye-comfort confirmation dialog for bulk file deletion.
 */
@Composable
fun BulkDeleteConfirmDialog(
    count: Int,
    totalBytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val errorColor = MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = errorColor) },
        title = {
            Text(
                text = "Delete $count file(s) (${FormatUtils.formatSize(totalBytes)})?",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Text(
                text = "Selected file(s) will be permanently removed from your device. This action cannot be undone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = errorColor),
                modifier = Modifier.testTag("bulk_delete_confirm_button")
            ) {
                Text("Delete", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
