package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.files.ThumbnailLoader
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.theme.*

fun categoryColor(category: FileCategory): Color = when (category) {
    FileCategory.FOLDER -> CatFolder
    FileCategory.IMAGE -> CatImage
    FileCategory.VIDEO -> CatVideo
    FileCategory.AUDIO -> CatAudio
    FileCategory.PDF -> CatPdf
    FileCategory.DOCUMENT -> CatDocument
    FileCategory.CODE -> CatCode
    FileCategory.ARCHIVE -> CatArchive
    FileCategory.APK -> CatApk
    FileCategory.OTHER -> CatOther
}

fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.FOLDER -> Icons.Rounded.Folder
    FileCategory.IMAGE -> Icons.Rounded.Image
    FileCategory.VIDEO -> Icons.Rounded.Movie
    FileCategory.AUDIO -> Icons.Rounded.MusicNote
    FileCategory.PDF -> Icons.Rounded.PictureAsPdf
    FileCategory.DOCUMENT -> Icons.Rounded.Description
    FileCategory.CODE -> Icons.Rounded.Code
    FileCategory.ARCHIVE -> Icons.Rounded.FolderZip
    FileCategory.APK -> Icons.Rounded.Android
    FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

@Composable
fun FileIconBadge(
    item: FileItem,
    thumbnailLoader: ThumbnailLoader?,
    size: Dp = 44.dp,
    isScrolling: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val color = categoryColor(item.category)
    val shouldLoadThumb = thumbnailLoader != null && !item.isDirectory && !item.isInsideArchive &&
        (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO || item.extension == "apk")

    var bitmap by remember(item.path, item.lastModified) {
        mutableStateOf(
            if (shouldLoadThumb) thumbnailLoader.getCached("${item.path}@${item.lastModified}") else null
        )
    }

    LaunchedEffect(item.path, item.lastModified, shouldLoadThumb, isScrolling) {
        if (shouldLoadThumb && bitmap == null && !isScrolling) {
            bitmap = thumbnailLoader.loadThumbnail(item)
        }
    }

    val badgeModifier = modifier
        .size(size)
        .clip(RoundedCornerShape(13.dp))
        .background(color.copy(alpha = 0.16f))
        .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }

    Box(
        modifier = badgeModifier,
        contentAlignment = Alignment.Center
    ) {
        val bmp: Bitmap? = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = categoryIcon(item.category),
                contentDescription = item.category.label,
                tint = color,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}
