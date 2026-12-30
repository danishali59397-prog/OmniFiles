package com.example.utils

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val sizeDf = DecimalFormat("#,##0.#")
    private val dateFormat = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault())
    private val shortDateFormat = SimpleDateFormat("MMM d", Locale.getDefault())

    fun formatSize(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "${sizeDf.format(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024.0) return "${sizeDf.format(mb)} MB"
        val gb = mb / 1024.0
        return "${DecimalFormat("#,##0.##").format(gb)} GB"
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "Unknown"
        return dateFormat.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        if (millis <= 0L) return "—"
        return shortDateFormat.format(Date(millis))
    }

    fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "untitled" }
    }

    fun autoRenamePath(directoryPath: String, fileName: String, exists: (String) -> Boolean): String {
        val base = if (fileName.contains('.') && !fileName.startsWith('.')) {
            fileName.substringBeforeLast('.')
        } else {
            fileName
        }
        val ext = if (fileName.contains('.') && !fileName.startsWith('.')) {
            "." + fileName.substringAfterLast('.')
        } else {
            ""
        }
        var candidate = "$directoryPath/$fileName"
        var index = 1
        while (exists(candidate)) {
            candidate = "$directoryPath/$base ($index)$ext"
            index++
        }
        return candidate
    }
}
