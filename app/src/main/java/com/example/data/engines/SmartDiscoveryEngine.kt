package com.example.data.engines

import com.example.data.files.FileRepository.Companion.toFileItem
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class TreemapNode(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)

data class SmartShortcut(
    val label: String,
    val path: String,
    val exists: Boolean
)

data class GhostJunkReport(
    val zeroByteFiles: List<FileItem> = emptyList(),
    val tempLeftovers: List<FileItem> = emptyList(),
    val noMediaFolders: List<FileItem> = emptyList()
) {
    val totalCount: Int get() = zeroByteFiles.size + tempLeftovers.size + noMediaFolders.size
}

data class RecentTimeline(
    val today: List<FileItem> = emptyList(),
    val yesterday: List<FileItem> = emptyList(),
    val thisWeek: List<FileItem> = emptyList()
)

/**
 * Smart Source Hub shortcuts, Recent Timeline, Ghost Junk Radar, and Treemap folder scanner.
 */
class SmartDiscoveryEngine {

    fun buildSmartShortcuts(internalRoot: String): List<SmartShortcut> {
        val candidates = listOf(
            "Downloads" to "$internalRoot/Download",
            "WhatsApp Media" to "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media",
            "Telegram" to "$internalRoot/Telegram",
            "Screenshots" to "$internalRoot/Pictures/Screenshots",
            "Recordings" to "$internalRoot/DCIM/ScreenRecorder",
            "Documents" to "$internalRoot/Documents",
            "APKs" to "$internalRoot/Download/APKs"
        )
        return candidates.map { (label, path) ->
            SmartShortcut(label, path, File(path).exists())
        }
    }

    suspend fun scanTreemapChildren(dirPath: String, maxTiles: Int = 14): List<TreemapNode> =
        withContext(Dispatchers.IO) {
            val dir = File(dirPath)
            val children = dir.listFiles() ?: return@withContext emptyList()
            children
                .filter { it.name != ".OmniTrash" && !it.name.startsWith(".") }
                .map { child ->
                    val sz = if (child.isDirectory) quickDirSize(child) else child.length()
                    TreemapNode(child.name, child.absolutePath, sz, child.isDirectory)
                }
                .filter { it.sizeBytes > 0L }
                .sortedByDescending { it.sizeBytes }
                .take(maxTiles)
        }

    suspend fun scanRecentTimeline(rootPath: String, limit: Int = 100): RecentTimeline =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val dayMs = 86_400_000L
            val weekCutoff = now - 7L * dayMs
            val recent = mutableListOf<FileItem>()
            val stack = ArrayDeque<File>()
            val root = File(rootPath)
            if (!root.exists()) return@withContext RecentTimeline()
            stack.add(root)
            var visited = 0

            while (stack.isNotEmpty() && visited < 6_000) {
                val cur = stack.removeLast()
                val files = cur.listFiles() ?: continue
                for (f in files) {
                    if (f.name == ".OmniTrash" || f.name.startsWith(".")) continue
                    if (f.isDirectory) {
                        if (f.name != "obb" && f.name != "data") stack.add(f)
                    } else {
                        visited++
                        if (f.lastModified() >= weekCutoff) recent.add(f.toFileItem())
                    }
                }
            }
            val sorted = recent.sortedByDescending { it.lastModified }.take(limit)
            val today = sorted.filter { now - it.lastModified < dayMs }
            val yesterday = sorted.filter { (now - it.lastModified) in dayMs until (2L * dayMs) }
            val thisWeek = sorted.filter { (now - it.lastModified) >= (2L * dayMs) }
            RecentTimeline(today, yesterday, thisWeek)
        }

    suspend fun scanGhostJunk(rootPath: String): GhostJunkReport = withContext(Dispatchers.IO) {
        val zeros = mutableListOf<FileItem>()
        val temps = mutableListOf<FileItem>()
        val nomedia = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        val root = File(rootPath)
        if (!root.exists()) return@withContext GhostJunkReport()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < 10_000) {
            val dir = stack.removeLast()
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (f.name == ".OmniTrash") continue
                visited++
                if (f.isDirectory) {
                    if (f.name != "obb" && f.name != "data") stack.add(f)
                } else {
                    when {
                        f.name == ".nomedia" -> nomedia.add(f.toFileItem())
                        f.length() == 0L && zeros.size < 120 -> zeros.add(f.toFileItem())
                        f.extension.lowercase() in setOf("tmp", "bak", "crdownload") && temps.size < 120 -> temps.add(f.toFileItem())
                    }
                }
            }
        }
        GhostJunkReport(zeros, temps, nomedia.take(80))
    }

    private fun quickDirSize(dir: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        var seen = 0
        while (stack.isNotEmpty() && seen < 8_000) {
            val cur = stack.removeLast()
            cur.listFiles()?.forEach { c ->
                seen++
                if (c.isDirectory) stack.add(c) else total += c.length()
            }
        }
        return total
    }
}
