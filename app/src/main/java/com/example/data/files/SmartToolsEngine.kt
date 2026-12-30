package com.example.data.files

import com.example.data.files.FileRepository.Companion.toFileItem
import com.example.data.files.FileRepository.Companion.toHex
import com.example.data.model.BatchRenameRule
import com.example.data.model.CaseMode
import com.example.data.model.DuplicateGroup
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.OrganizerHistoryBatch
import com.example.data.model.OrganizerMove
import com.example.data.model.RenameMode
import com.example.data.model.RenamePreview
import com.example.data.model.StorageBreakdown
import com.example.data.preferences.OmniPrefs
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Pure JVM smart tool engines (Batch Renamer, Organizer Rules, Duplicate Scanner logic).
 */
object BatchRenamerEngine {
    fun preview(items: List<FileItem>, rule: BatchRenameRule): List<RenamePreview> {
        val used = mutableSetOf<String>()
        return items.mapIndexed { index, item ->
            val rawName = computeNewName(item, rule, index)
            val clean = FormatUtils.sanitizeFileName(rawName)
            val conflict = clean.lowercase() in used
            used.add(clean.lowercase())
            RenamePreview(item, clean, conflict)
        }
    }

    private fun computeNewName(item: FileItem, rule: BatchRenameRule, index: Int): String {
        val hasExt = !item.isDirectory && item.name.contains('.') && !item.name.startsWith('.')
        val base = if (hasExt) item.name.substringBeforeLast('.') else item.name
        val ext = if (hasExt) item.name.substringAfterLast('.') else ""
        val dotExt = if (ext.isNotEmpty()) ".$ext" else ""

        return when (rule.mode) {
            RenameMode.PREFIX_SUFFIX -> "${rule.prefix}$base${rule.suffix}$dotExt"
            RenameMode.SEQUENTIAL -> {
                val num = (rule.seqStart + index).toString().padStart(rule.seqPadding.coerceIn(1, 6), '0')
                val prefixBase = rule.seqBaseName.ifBlank { "file" }
                "${prefixBase}_$num$dotExt"
            }
            RenameMode.FIND_REPLACE -> {
                if (rule.findText.isEmpty()) item.name
                else if (rule.useRegex) {
                    runCatching { item.name.replace(Regex(rule.findText), rule.replaceText) }.getOrDefault(item.name)
                } else {
                    item.name.replace(rule.findText, rule.replaceText)
                }
            }
            RenameMode.CASE -> {
                val converted = when (rule.caseMode) {
                    CaseMode.LOWER -> base.lowercase()
                    CaseMode.UPPER -> base.uppercase()
                    CaseMode.TITLE -> base.split(Regex("[\\s_-]+"))
                        .filter { it.isNotEmpty() }
                        .joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
                    CaseMode.SNAKE -> base.replace(Regex("[\\s-]+"), "_")
                        .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
                        .lowercase()
                }
                "$converted${dotExt.lowercase()}"
            }
            RenameMode.EXTENSION -> {
                if (item.isDirectory) item.name
                else {
                    val cleanExt = rule.newExtension.trim().removePrefix(".")
                    if (cleanExt.isEmpty()) base else "$base.$cleanExt"
                }
            }
        }
    }
}

object SmartOrganizerRules {
    fun targetFolderForFileName(fileName: String): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            ext in FileItem.APK_EXTENSIONS -> "APKs"
            ext in FileItem.ARCHIVE_EXTENSIONS -> "Archives"
            ext in FileItem.PDF_EXTENSIONS || ext in FileItem.DOC_EXTENSIONS || ext in setOf("txt", "md", "csv") -> "Documents"
            ext in FileItem.IMAGE_EXTENSIONS -> "Images"
            ext in FileItem.VIDEO_EXTENSIONS -> "Videos"
            ext in FileItem.AUDIO_EXTENSIONS -> "Audio"
            else -> null
        }
    }

    fun buildDryRunPlan(downloadsDir: String, files: List<FileItem>): List<OrganizerMove> {
        return files
            .filter { !it.isDirectory && !it.isHidden }
            .mapNotNull { file ->
                val folder = targetFolderForFileName(file.name) ?: return@mapNotNull null
                val target = "$downloadsDir/$folder/${file.name}"
                OrganizerMove(
                    sourcePath = file.path,
                    targetPath = target,
                    fileName = file.name,
                    targetFolder = folder,
                    size = file.size
                )
            }
    }
}

object DuplicateMatcher {
    /**
     * Pure-JVM 3-stage duplicate detection:
     * 1) exact byte size
     * 2) partial 8KB hash
     * 3) full SHA-256 hash
     */
    fun findDuplicates(
        files: List<File>,
        onProgress: (stage: String, done: Int, total: Int) -> Unit = { _, _, _ -> }
    ): List<DuplicateGroup> {
        // Stage 1: Group by exact byte size (skip 0-byte empty files)
        onProgress("Grouping by file size…", 0, files.size)
        val bySize = files.filter { it.isFile && it.length() > 0L }.groupBy { it.length() }
            .filterValues { it.size >= 2 }

        val stage1Candidates = bySize.values.flatten()
        if (stage1Candidates.isEmpty()) return emptyList()

        // Stage 2: Partial 8KB hash
        val byPartial = mutableMapOf<String, MutableList<File>>()
        stage1Candidates.forEachIndexed { idx, file ->
            onProgress("Quick-hashing ${file.name}", idx + 1, stage1Candidates.size)
            val hash = runCatching { partialHash8Kb(file) }.getOrNull() ?: return@forEachIndexed
            val key = "${file.length()}:$hash"
            byPartial.getOrPut(key) { mutableListOf() }.add(file)
        }

        val stage2Candidates = byPartial.values.filter { it.size >= 2 }.flatten()
        if (stage2Candidates.isEmpty()) return emptyList()

        // Stage 3: Full SHA-256
        val byFullHash = mutableMapOf<String, MutableList<File>>()
        stage2Candidates.forEachIndexed { idx, file ->
            onProgress("Verifying SHA-256: ${file.name}", idx + 1, stage2Candidates.size)
            val hash = runCatching { fullSha256(file) }.getOrNull() ?: return@forEachIndexed
            byFullHash.getOrPut(hash) { mutableListOf() }.add(file)
        }

        return byFullHash
            .filterValues { it.size >= 2 }
            .map { (sha, dupes) ->
                DuplicateGroup(
                    sha256 = sha,
                    fileSize = dupes.first().length(),
                    files = dupes.sortedBy { it.lastModified() }.map { it.toFileItem() }
                )
            }
            .sortedByDescending { it.wastedBytes }
    }

    private fun partialHash8Kb(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(8 * 1024)
        FileInputStream(file).use { input ->
            val r = input.read(buf)
            if (r > 0) md.update(buf, 0, r)
        }
        return md.digest().toHex()
    }

    private fun fullSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            var r: Int
            while (input.read(buf).also { r = it } != -1) {
                md.update(buf, 0, r)
            }
        }
        return md.digest().toHex()
    }
}

class SmartToolsEngine(private val prefs: OmniPrefs) {

    suspend fun analyzeStorage(
        rootPath: String,
        onProgress: (Int) -> Unit = {}
    ): StorageBreakdown = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists()) return@withContext StorageBreakdown()

        val catSizes = mutableMapOf<FileCategory, Long>()
        val largeFiles = mutableListOf<FileItem>()
        val emptyFolders = mutableListOf<FileItem>()
        val staleApks = mutableListOf<FileItem>()
        val staleCutoff = System.currentTimeMillis() - 14L * 86_400_000L
        var totalUsed = 0L
        var scanned = 0

        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir.absolutePath != rootPath && !dir.name.startsWith(".")) {
                emptyFolders.add(dir.toFileItem())
                continue
            }
            for (child in children) {
                if (child.name == ".OmniTrash") continue
                if (child.isDirectory) {
                    if (child.name != "Android" || child.parentFile?.absolutePath == rootPath) {
                        stack.add(child)
                    }
                } else {
                    val len = child.length()
                    totalUsed += len
                    val cat = FileItem.categorize(child.name, false)
                    catSizes[cat] = (catSizes[cat] ?: 0L) + len
                    if (len >= 50L * 1024L * 1024L) {
                        largeFiles.add(child.toFileItem())
                    }
                    if (child.extension.lowercase() in FileItem.APK_EXTENSIONS &&
                        child.lastModified() < staleCutoff
                    ) {
                        staleApks.add(child.toFileItem())
                    }
                    scanned++
                    if (scanned % 250 == 0) onProgress(scanned)
                }
            }
        }

        StorageBreakdown(
            totalUsed = totalUsed,
            byCategory = catSizes,
            largeFiles = largeFiles.sortedByDescending { it.size }.take(30),
            emptyFolders = emptyFolders.take(100),
            staleApks = staleApks.sortedByDescending { it.size }.take(50),
            isScanning = false,
            scannedCount = scanned
        )
    }

    suspend fun scanDuplicates(
        rootPath: String,
        onProgress: (String, Int, Int) -> Unit
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val allFiles = mutableListOf<File>()
        val stack = ArrayDeque<File>()
        val root = File(rootPath)
        if (!root.exists()) return@withContext emptyList()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (f in children) {
                if (f.name == ".OmniTrash" || f.name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (f.name != "obb" && f.name != "data") stack.add(f)
                } else if (f.length() >= 1024L) {
                    allFiles.add(f)
                }
            }
        }
        DuplicateMatcher.findDuplicates(allFiles, onProgress)
    }

    suspend fun previewDownloadsOrganizer(downloadsPath: String): List<OrganizerMove> =
        withContext(Dispatchers.IO) {
            val dir = File(downloadsPath)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            val files = dir.listFiles()?.filter { it.isFile }?.map { it.toFileItem() } ?: emptyList()
            SmartOrganizerRules.buildDryRunPlan(downloadsPath, files)
        }

    suspend fun executeDownloadsOrganizer(moves: List<OrganizerMove>): Result<OrganizerHistoryBatch> =
        withContext(Dispatchers.IO) {
            runCatching {
                val applied = mutableListOf<Pair<String, String>>()
                for (move in moves) {
                    val src = File(move.sourcePath)
                    if (!src.exists()) continue
                    val targetParent = File(move.targetPath).parentFile ?: continue
                    targetParent.mkdirs()
                    val dstPath = FormatUtils.autoRenamePath(targetParent.absolutePath, src.name) { File(it).exists() }
                    val dst = File(dstPath)
                    if (src.renameTo(dst)) {
                        applied.add(src.absolutePath to dst.absolutePath)
                    }
                }
                val batch = OrganizerHistoryBatch(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    moves = applied
                )
                prefs.saveLastOrganizerBatch(batch)
                batch
            }
        }

    suspend fun undoLastOrganizerBatch(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val batch = prefs.loadLastOrganizerBatch() ?: error("Nothing to undo")
            var restored = 0
            for ((src, dst) in batch.moves.reversed()) {
                val movedFile = File(dst)
                val originalFile = File(src)
                if (movedFile.exists()) {
                    originalFile.parentFile?.mkdirs()
                    if (movedFile.renameTo(originalFile)) restored++
                }
            }
            prefs.saveLastOrganizerBatch(null)
            restored
        }
    }

    suspend fun applyBatchRename(previews: List<RenamePreview>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                var renamed = 0
                previews.forEach { p ->
                    if (p.hasConflict || p.original.name == p.newName) return@forEach
                    val src = File(p.original.path)
                    val dst = File(src.parentFile, p.newName)
                    if (src.exists() && !dst.exists() && src.renameTo(dst)) renamed++
                }
                renamed
            }
        }
}
