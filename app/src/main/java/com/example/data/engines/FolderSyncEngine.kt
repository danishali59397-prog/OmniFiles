package com.example.data.engines

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class SyncStatus { ONLY_LEFT, ONLY_RIGHT, MODIFIED, SAME }

data class SyncEntry(
    val relativePath: String,
    val status: SyncStatus,
    val leftSize: Long,
    val rightSize: Long,
    val leftModified: Long,
    val rightModified: Long
)

data class FolderCompareReport(
    val leftDir: String,
    val rightDir: String,
    val entries: List<SyncEntry>
) {
    val onlyLeftCount: Int get() = entries.count { it.status == SyncStatus.ONLY_LEFT }
    val onlyRightCount: Int get() = entries.count { it.status == SyncStatus.ONLY_RIGHT }
    val modifiedCount: Int get() = entries.count { it.status == SyncStatus.MODIFIED }
}

/**
 * Pure-JVM Folder Compare & 1-Way Smart Sync engine (unit-tested).
 * Uses 64KB streaming copy when executing sync plans.
 */
object FolderSyncEngine {

    fun compare(leftDir: File, rightDir: File): FolderCompareReport {
        val leftMap = collectRelativeFiles(leftDir)
        val rightMap = collectRelativeFiles(rightDir)
        val allKeys = (leftMap.keys + rightMap.keys).toSortedSet()

        val entries = allKeys.map { rel ->
            val l = leftMap[rel]
            val r = rightMap[rel]
            val status = when {
                l != null && r == null -> SyncStatus.ONLY_LEFT
                l == null && r != null -> SyncStatus.ONLY_RIGHT
                l != null && r != null && (l.length() != r.length() || kotlin.math.abs(l.lastModified() - r.lastModified()) > 2000L) ->
                    SyncStatus.MODIFIED
                else -> SyncStatus.SAME
            }
            SyncEntry(
                relativePath = rel,
                status = status,
                leftSize = l?.length() ?: 0L,
                rightSize = r?.length() ?: 0L,
                leftModified = l?.lastModified() ?: 0L,
                rightModified = r?.lastModified() ?: 0L
            )
        }
        return FolderCompareReport(leftDir.absolutePath, rightDir.absolutePath, entries)
    }

    /**
     * Safe 1-way sync: copies missing (ONLY_LEFT) and newer (MODIFIED where left is newer) files to rightDir.
     */
    fun syncLeftToRight(report: FolderCompareReport): Int {
        val leftRoot = File(report.leftDir)
        val rightRoot = File(report.rightDir).apply { mkdirs() }
        val buf = ByteArray(64 * 1024)
        var synced = 0

        report.entries.forEach { entry ->
            val shouldCopy = entry.status == SyncStatus.ONLY_LEFT ||
                (entry.status == SyncStatus.MODIFIED && entry.leftModified >= entry.rightModified)
            if (!shouldCopy) return@forEach
            val src = File(leftRoot, entry.relativePath)
            val dst = File(rightRoot, entry.relativePath)
            if (!src.exists() || !src.isFile) return@forEach
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { out ->
                    var r: Int
                    while (input.read(buf).also { r = it } != -1) out.write(buf, 0, r)
                }
            }
            dst.setLastModified(src.lastModified())
            synced++
        }
        return synced
    }

    private fun collectRelativeFiles(root: File): Map<String, File> {
        if (!root.exists() || !root.isDirectory) return emptyMap()
        val baseLen = root.absolutePath.trimEnd(File.separatorChar).length + 1
        val map = mutableMapOf<String, File>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            dir.listFiles()?.forEach { child ->
                if (child.name == ".OmniTrash") return@forEach
                if (child.isDirectory) stack.add(child)
                else {
                    val rel = child.absolutePath.drop(baseLen).replace(File.separatorChar, '/')
                    map[rel] = child
                }
            }
        }
        return map
    }
}
