package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.files.ThumbnailLoader
import com.example.data.model.FileItem
import com.example.ui.theme.CoralRed
import com.example.ui.theme.EmeraldMint
import com.example.ui.theme.OledOutlineVariant
import com.example.ui.theme.OledSurfaceContainer
import com.example.utils.FormatUtils

/**
 * Airy, flagship file/folder row with rounded-square semantic icon, subtle divider,
 * optional Quick Peek thumbnail tap, compact density mode, and optional swipe-to-act.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FileListRow(
    item: FileItem,
    isSelected: Boolean,
    thumbnailLoader: ThumbnailLoader?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    isScrolling: Boolean = false,
    isCompact: Boolean = false,
    onBadgeClick: (() -> Unit)? = null,
    swipeEnabled: Boolean = false,
    onSwipeAddToShelf: (() -> Unit)? = null,
    onSwipeDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rowContent: @Composable () -> Unit = {
        val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else Color.Transparent
        val badgeSize = if (isCompact) 36.dp else 44.dp
        val vPad = if (isCompact) 6.dp else 10.dp

        Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(bg)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(start = 12.dp, top = vPad, bottom = vPad, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = if (onBadgeClick != null && !item.isDirectory) {
                        Modifier.clip(RoundedCornerShape(13.dp)).clickable { onBadgeClick() }
                    } else Modifier
                ) {
                    FileIconBadge(item = item, thumbnailLoader = thumbnailLoader, size = badgeSize, isScrolling = isScrolling)
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 4.dp, y = 4.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.background)
                        )
                    }
                }
                Spacer(Modifier.width(if (isCompact) 10.dp else 14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = if (isCompact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                        fontWeight = if (item.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isCompact) Spacer(Modifier.height(2.dp))
                    val meta = buildString {
                        if (item.isDirectory) {
                            append(if (item.childCount >= 0) "${item.childCount} items" else "Folder")
                        } else {
                            append(FormatUtils.formatSize(item.size))
                        }
                        append("  ·  ")
                        append(FormatUtils.formatShortDate(item.lastModified))
                        if (item.isSymlink) append("  ·  symlink")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            HorizontalDivider(
                color = OledOutlineVariant.copy(alpha = 0.65f),
                thickness = 0.6.dp,
                modifier = Modifier.padding(start = if (isCompact) 58.dp else 70.dp, end = 12.dp)
            )
        }
    }

    if (swipeEnabled && !item.isInsideArchive && (onSwipeAddToShelf != null || onSwipeDelete != null)) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                when (value) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        onSwipeAddToShelf?.invoke()
                        false // Snap back gracefully
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        onSwipeDelete?.invoke()
                        false // Confirm via dialog / snap back safely
                    }
                    SwipeToDismissBoxValue.Settled -> true
                }
            }
        )
        SwipeToDismissBox(
            state = dismissState,
            modifier = modifier,
            backgroundContent = {
                val dir = dismissState.dismissDirection
                val bgColor = when (dir) {
                    SwipeToDismissBoxValue.StartToEnd -> EmeraldMint.copy(alpha = 0.18f)
                    SwipeToDismissBoxValue.EndToStart -> CoralRed.copy(alpha = 0.18f)
                    else -> Color.Transparent
                }
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (dir == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End
                ) {
                    if (dir == SwipeToDismissBoxValue.StartToEnd) {
                        Icon(Icons.Rounded.Layers, contentDescription = "Add to Shelf", tint = EmeraldMint)
                        Spacer(Modifier.width(8.dp))
                        Text("Shelf", color = EmeraldMint, style = MaterialTheme.typography.labelLarge)
                    } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                        Text("Delete", color = CoralRed, style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = CoralRed)
                    }
                }
            },
            content = { rowContent() }
        )
    } else {
        Box(modifier = modifier) { rowContent() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCard(
    item: FileItem,
    isSelected: Boolean,
    thumbnailLoader: ThumbnailLoader?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    isScrolling: Boolean = false,
    onBadgeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    else OledSurfaceContainer.copy(alpha = 0.8f)
    val border = if (isSelected) MaterialTheme.colorScheme.primary else OledOutlineVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = if (onBadgeClick != null && !item.isDirectory) {
                Modifier.clip(RoundedCornerShape(13.dp)).clickable { onBadgeClick() }
            } else Modifier
        ) {
            FileIconBadge(item = item, thumbnailLoader = thumbnailLoader, size = 56.dp, isScrolling = isScrolling)
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.background)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (item.isDirectory) {
                if (item.childCount >= 0) "${item.childCount} items" else "Folder"
            } else FormatUtils.formatSize(item.size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
