package com.example.data.whatsapp

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import com.example.data.preferences.OmniPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class BackedUpMediaItem(
    val file: File,
    val name: String,
    val originalName: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mediaType: WaMediaType,
    val isLiveReference: Boolean = false,
    val originalPath: String? = null
) {
    /** True when the original WhatsApp file was deleted and this copy is recovered from cache. */
    val isRecoveredDeleted: Boolean
        get() = !isLiveReference && (originalPath == null || !File(originalPath).exists())
}

private data class BackupIndexEntry(
    val originalPath: String,
    val sizeBytes: Long,
    val quickHash: String,
    val cachedAtMs: Long
)

/**
 * Zero-waste, user-toggleable Smart Media Backup watcher (OFF by default).
 * - Deduplicates by file size + quick SHA-256 hash so no file is copied twice.
 * - Auto-prunes redundant cache copies still present in WhatsApp after 7 days.
 * - Links live files directly to WhatsApp's original path (zero duplicate storage).
 * - Enforces compact FIFO caps (50 MB default / 100 MB / 250 MB) and per-type toggles.
 */
class WhatsAppMediaBackupManager(
    context: Context,
    private val prefs: OmniPrefs
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backupRoot = File(appContext.filesDir, "wa_backup")
    private val indexFile = File(backupRoot, "backup_index.json")
    private val observers = mutableListOf<FileObserver>()
    private val lock = Any()

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private val internalRoot: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    private fun isTypeEnabled(type: WaMediaType): Boolean = when (type) {
        WaMediaType.PHOTO -> prefs.waBackupPhotosEnabled
        WaMediaType.VOICE -> prefs.waBackupVoiceEnabled
        WaMediaType.VIDEO -> prefs.waBackupVideosEnabled
    }

    private fun watchedFolders(): List<File> = listOf(
        "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images",
        "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video",
        "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes",
        "$internalRoot/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Images",
        "$internalRoot/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Video",
        "$internalRoot/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Voice Notes",
        "$internalRoot/WhatsApp/Media/WhatsApp Images",
        "$internalRoot/WhatsApp/Media/WhatsApp Video",
        "$internalRoot/WhatsApp/Media/WhatsApp Voice Notes",
        "$internalRoot/WhatsApp Business/Media/WhatsApp Business Images",
        "$internalRoot/WhatsApp Business/Media/WhatsApp Business Video",
        "$internalRoot/WhatsApp Business/Media/WhatsApp Business Voice Notes"
    ).map { File(it) }.filter { it.exists() && it.isDirectory && it.canRead() }

    private fun dirFor(type: WaMediaType): File = File(backupRoot, type.folderName).apply { mkdirs() }

    private fun loadIndexLocked(): MutableMap<String, BackupIndexEntry> {
        val map = mutableMapOf<String, BackupIndexEntry>()
        if (!indexFile.exists()) return map
        runCatching {
            val obj = JSONObject(indexFile.readText())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = obj.optJSONObject(key) ?: continue
                map[key] = BackupIndexEntry(
                    originalPath = item.optString("orig"),
                    sizeBytes = item.optLong("size", 0L),
                    quickHash = item.optString("hash"),
                    cachedAtMs = item.optLong("cachedAt", 0L)
                )
            }
        }
        return map
    }

    private fun saveIndexLocked(index: Map<String, BackupIndexEntry>) {
        runCatching {
            backupRoot.mkdirs()
            val obj = JSONObject()
            index.forEach { (key, entry) ->
                obj.put(
                    key,
                    JSONObject().apply {
                        put("orig", entry.originalPath)
                        put("size", entry.sizeBytes)
                        put("hash", entry.quickHash)
                        put("cachedAt", entry.cachedAtMs)
                    }
                )
            }
            val tmp = File(backupRoot, ".tmp_index.json")
            tmp.writeText(obj.toString())
            if (indexFile.exists()) indexFile.delete()
            tmp.renameTo(indexFile)
        }
    }

    fun syncWatcherState() {
        if (prefs.waAutoBackupEnabled) startWatching() else stopWatching()
    }

    fun startWatching() {
        synchronized(lock) {
            stopWatchingLocked()
            if (!prefs.waAutoBackupEnabled) return
            val includeSent = prefs.waBackupIncludeSent
            val targetDirs = mutableListOf<File>()
            for (folder in watchedFolders()) {
                val isImages = folder.name.contains("Images", ignoreCase = true)
                val isVideos = folder.name.contains("Video", ignoreCase = true)
                val isVoice = folder.name.contains("Voice Notes", ignoreCase = true)
                if (isImages && !prefs.waBackupPhotosEnabled) continue
                if (isVideos && !prefs.waBackupVideosEnabled) continue
                if (isVoice && !prefs.waBackupVoiceEnabled) continue

                targetDirs.add(folder)
                if (isVoice) {
                    folder.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }
                        ?.sortedByDescending { it.lastModified() }
                        ?.take(6)
                        ?.let { targetDirs.addAll(it) }
                }
                if (includeSent) {
                    val sentDir = File(folder, "Sent")
                    if (sentDir.exists() && sentDir.isDirectory) targetDirs.add(sentDir)
                }
            }
            val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO
            for (dir in targetDirs.distinctBy { it.absolutePath }) {
                val obs = createObserver(dir, mask)
                if (obs != null) {
                    runCatching {
                        obs.startWatching()
                        observers.add(obs)
                    }
                }
            }
        }
    }

    fun stopWatching() {
        synchronized(lock) {
            stopWatchingLocked()
        }
    }

    private fun stopWatchingLocked() {
        observers.forEach { runCatching { it.stopWatching() } }
        observers.clear()
    }

    private fun createObserver(dir: File, mask: Int): FileObserver? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : FileObserver(dir, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        if (path == null || !prefs.waAutoBackupEnabled) return
                        scope.launch {
                            backupSingleFile(File(dir, path), dir.absolutePath)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                object : FileObserver(dir.absolutePath, mask) {
                    override fun onEvent(event: Int, path: String?) {
                        if (path == null || !prefs.waAutoBackupEnabled) return
                        scope.launch {
                            backupSingleFile(File(dir, path), dir.absolutePath)
                        }
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * Zero-waste scan:
     * - Auto-prunes redundant cached copies that still exist in WhatsApp and are > 7 days old.
     * - Copies only new files from the last 7 days matching enabled type toggles & dedup checks.
     */
    suspend fun scanAndBackupNewFiles(maxAgeDays: Int = 7): Int = withContext(Dispatchers.IO) {
        if (!prefs.waAutoBackupEnabled) {
            pruneRedundantAndEnforceCapLocked()
            return@withContext 0
        }
        val cutoffMs = System.currentTimeMillis() - (maxAgeDays * 86_400_000L)
        val includeSent = prefs.waBackupIncludeSent
        var copied = 0
        var scanned = 0
        val maxScanned = 600

        for (rootDir in watchedFolders()) {
            val stack = ArrayDeque<File>()
            stack.add(rootDir)
            while (stack.isNotEmpty() && scanned < maxScanned) {
                val cur = stack.removeLast()
                val relDir = cur.absolutePath.removePrefix(rootDir.absolutePath)
                if (!includeSent && relDir.split(File.separatorChar).any { it.equals("Sent", ignoreCase = true) }) {
                    continue
                }
                if (relDir.split(File.separatorChar).any { it.equals("Private", ignoreCase = true) }) {
                    continue
                }
                val children = cur.listFiles() ?: continue
                for (f in children) {
                    if (f.isDirectory) {
                        if (!f.name.startsWith(".") && (includeSent || !f.name.equals("Sent", ignoreCase = true))) {
                            stack.add(f)
                        }
                    } else {
                        scanned++
                        if (f.lastModified() >= cutoffMs) {
                            if (backupSingleFile(f, rootDir.absolutePath)) {
                                copied++
                            }
                        }
                    }
                }
            }
        }
        val pruned = pruneRedundantAndEnforceCapLocked()
        if (copied > 0 || pruned > 0) _changes.value = _changes.value + 1
        copied
    }

    private fun backupSingleFile(source: File, rootPath: String): Boolean {
        if (!source.exists() || !source.isFile || source.length() <= 0L) return false
        val rel = source.absolutePath.removePrefix(rootPath)
        if (WhatsAppBackupPruner.shouldSkipMediaPath(rel, prefs.waBackupIncludeSent)) return false
        val type = WhatsAppBackupPruner.classifyMediaFile(source.name) ?: return false
        if (!isTypeEnabled(type)) return false

        val quickHash = runCatching { WhatsAppMediaDedup.computeQuickHash(source) }.getOrDefault("")
        if (quickHash.isEmpty()) return false
        val srcSize = source.length()

        synchronized(lock) {
            val index = loadIndexLocked()
            val existingKeys = index.values.map { MediaDedupKey(it.sizeBytes, it.quickHash) }
            if (WhatsAppMediaDedup.isDuplicate(MediaDedupKey(srcSize, quickHash), existingKeys)) {
                return false
            }

            val destDir = dirFor(type)
            val safeName = source.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val keyName = "${quickHash}_$safeName"
            val destFile = File(destDir, keyName)
            if (destFile.exists() && destFile.length() == srcSize) {
                index[keyName] = BackupIndexEntry(source.absolutePath, srcSize, quickHash, System.currentTimeMillis())
                saveIndexLocked(index)
                return false
            }

            val tempFile = File(destDir, ".tmp_$keyName")
            val ok = runCatching {
                val buf = ByteArray(WhatsAppConstants.STREAM_BUFFER_BYTES)
                FileInputStream(source).use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                        }
                        output.flush()
                    }
                }
                if (destFile.exists()) destFile.delete()
                tempFile.renameTo(destFile)
            }.getOrElse {
                tempFile.delete()
                false
            }
            if (ok) {
                index[keyName] = BackupIndexEntry(
                    originalPath = source.absolutePath,
                    sizeBytes = destFile.length(),
                    quickHash = quickHash,
                    cachedAtMs = System.currentTimeMillis()
                )
                saveIndexLocked(index)
                pruneRedundantAndEnforceCapLocked(index)
                _changes.value = _changes.value + 1
            }
            return ok
        }
    }

    suspend fun enforceCapNow(): Int = withContext(Dispatchers.IO) {
        val deleted = pruneRedundantAndEnforceCapLocked()
        if (deleted > 0) _changes.value = _changes.value + 1
        deleted
    }

    private fun pruneRedundantAndEnforceCapLocked(existingIndex: MutableMap<String, BackupIndexEntry>? = null): Int {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val index = existingIndex ?: loadIndexLocked()
            val allFiles = listAllBackupFilesRaw()
            val existingNames = allFiles.map { it.name }.toSet()

            // Remove stale index entries whose cache file no longer exists
            val staleKeys = index.keys.filterNot { it in existingNames }
            var indexChanged = staleKeys.isNotEmpty()
            staleKeys.forEach { index.remove(it) }

            val metas = allFiles.map { f ->
                val entry = index[f.name]
                val origExists = entry?.originalPath?.takeIf { it.isNotBlank() }?.let { File(it).exists() } ?: false
                MediaBackupFileMeta(
                    path = f.absolutePath,
                    sizeBytes = f.length(),
                    modifiedMs = entry?.cachedAtMs?.takeIf { it > 0L } ?: f.lastModified(),
                    originalStillExists = origExists
                )
            }

            var deletedCount = 0
            // 1. Auto-prune redundant cache copies still safely in WhatsApp folder and > 7 days old
            val redundant = WhatsAppBackupPruner.computeRedundantCopiesToPrune(metas, now)
            val deletedPaths = mutableSetOf<String>()
            for (meta in redundant) {
                val f = File(meta.path)
                if (f.delete()) {
                    deletedPaths.add(meta.path)
                    index.remove(f.name)
                    deletedCount++
                    indexChanged = true
                }
            }

            // 2. Enforce FIFO storage cap (50 / 100 / 250 MB)
            val maxBytes = prefs.waBackupCapMb.coerceIn(50, 250).toLong() * 1024L * 1024L
            val remaining = metas.filterNot { it.path in deletedPaths }
            val overCap = WhatsAppBackupPruner.computeFilesToDeleteForCap(remaining, maxBytes)
            for (meta in overCap) {
                val f = File(meta.path)
                if (f.delete()) {
                    index.remove(f.name)
                    deletedCount++
                    indexChanged = true
                }
            }

            if (indexChanged) saveIndexLocked(index)
            return deletedCount
        }
    }

    private fun listAllBackupFilesRaw(): List<File> {
        val list = mutableListOf<File>()
        WaMediaType.entries.forEach { type ->
            val dir = File(backupRoot, type.folderName)
            dir.listFiles { f -> f.isFile && !f.name.startsWith(".tmp_") }?.let { list.addAll(it) }
        }
        return list
    }

    /**
     * Returns a deduplicated merged list:
     * - Live WhatsApp files linked directly by original path (0 extra storage).
     * - Recovered deleted copies from `filesDir/wa_backup/` (where original was deleted).
     */
    suspend fun listBackedUpMedia(): List<BackedUpMediaItem> = withContext(Dispatchers.IO) {
        pruneRedundantAndEnforceCapLocked()
        val index = synchronized(lock) { loadIndexLocked() }
        val items = mutableListOf<BackedUpMediaItem>()
        val representedOriginalPaths = mutableSetOf<String>()
        val representedKeys = mutableSetOf<MediaDedupKey>()

        // 1. Cached items from wa_backup/ — prefer live original path when it still exists
        for (type in WaMediaType.entries) {
            val dir = File(backupRoot, type.folderName)
            val files = dir.listFiles { f -> f.isFile && !f.name.startsWith(".tmp_") } ?: continue
            for (f in files) {
                val entry = index[f.name]
                val origFile = entry?.originalPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                val origAlive = origFile != null && origFile.exists() && origFile.isFile
                val display = f.name.substringAfter('_', f.name)
                if (entry != null && entry.quickHash.isNotEmpty()) {
                    representedKeys.add(MediaDedupKey(entry.sizeBytes, entry.quickHash))
                }
                if (origAlive) {
                    representedOriginalPaths.add(origFile.absolutePath)
                    items.add(
                        BackedUpMediaItem(
                            file = origFile,
                            name = origFile.name,
                            originalName = origFile.name,
                            sizeBytes = origFile.length(),
                            lastModifiedMs = origFile.lastModified(),
                            mediaType = type,
                            isLiveReference = true,
                            originalPath = origFile.absolutePath
                        )
                    )
                } else {
                    items.add(
                        BackedUpMediaItem(
                            file = f,
                            name = f.name,
                            originalName = display,
                            sizeBytes = f.length(),
                            lastModifiedMs = entry?.cachedAtMs?.takeIf { it > 0L } ?: f.lastModified(),
                            mediaType = type,
                            isLiveReference = false,
                            originalPath = entry?.originalPath
                        )
                    )
                }
            }
        }

        // 2. Append recent live files directly from WhatsApp folders (no duplicate copy made!)
        val liveCutoffMs = System.currentTimeMillis() - (14L * 86_400_000L)
        val includeSent = prefs.waBackupIncludeSent
        var liveScanned = 0
        val maxLive = 150
        for (rootDir in watchedFolders()) {
            val stack = ArrayDeque<File>()
            stack.add(rootDir)
            while (stack.isNotEmpty() && liveScanned < maxLive) {
                val cur = stack.removeLast()
                val relDir = cur.absolutePath.removePrefix(rootDir.absolutePath)
                if (!includeSent && relDir.split(File.separatorChar).any { it.equals("Sent", ignoreCase = true) }) {
                    continue
                }
                if (relDir.split(File.separatorChar).any { it.equals("Private", ignoreCase = true) }) {
                    continue
                }
                val children = cur.listFiles()?.sortedByDescending { it.lastModified() } ?: continue
                for (f in children) {
                    if (f.isDirectory) {
                        if (!f.name.startsWith(".") && (includeSent || !f.name.equals("Sent", ignoreCase = true))) {
                            stack.add(f)
                        }
                    } else {
                        if (f.absolutePath in representedOriginalPaths) continue
                        val rel = f.absolutePath.removePrefix(rootDir.absolutePath)
                        if (WhatsAppBackupPruner.shouldSkipMediaPath(rel, includeSent)) continue
                        val type = WhatsAppBackupPruner.classifyMediaFile(f.name) ?: continue
                        if (!isTypeEnabled(type)) continue
                        if (f.lastModified() < liveCutoffMs) continue
                        liveScanned++
                        // Skip if identical bytes already represented by a cached entry
                        if (representedKeys.any { it.sizeBytes == f.length() }) {
                            val h = runCatching { WhatsAppMediaDedup.computeQuickHash(f) }.getOrDefault("")
                            if (h.isNotEmpty() && WhatsAppMediaDedup.isDuplicate(MediaDedupKey(f.length(), h), representedKeys)) {
                                continue
                            }
                        }
                        representedOriginalPaths.add(f.absolutePath)
                        items.add(
                            BackedUpMediaItem(
                                file = f,
                                name = f.name,
                                originalName = f.name,
                                sizeBytes = f.length(),
                                lastModifiedMs = f.lastModified(),
                                mediaType = type,
                                isLiveReference = true,
                                originalPath = f.absolutePath
                            )
                        )
                        if (liveScanned >= maxLive) break
                    }
                }
            }
        }

        items.sortedByDescending { it.lastModifiedMs }
    }

    suspend fun getUsedBytes(): Long = withContext(Dispatchers.IO) {
        listAllBackupFilesRaw().sumOf { it.length() }
    }

    suspend fun deleteBackupItem(item: BackedUpMediaItem): Boolean = withContext(Dispatchers.IO) {
        if (item.isLiveReference) return@withContext false
        synchronized(lock) {
            val ok = item.file.delete()
            if (ok) {
                val index = loadIndexLocked()
                if (index.remove(item.file.name) != null) {
                    saveIndexLocked(index)
                }
                _changes.value = _changes.value + 1
            }
            ok
        }
    }

    suspend fun clearAllBackups(): Int = withContext(Dispatchers.IO) {
        synchronized(lock) {
            var deleted = 0
            for (f in listAllBackupFilesRaw()) {
                if (f.delete()) deleted++
            }
            if (indexFile.exists()) indexFile.delete()
            if (deleted > 0) _changes.value = _changes.value + 1
            deleted
        }
    }

    suspend fun restoreToGallery(item: BackedUpMediaItem): Result<String> {
        return WhatsAppIntentHelper.saveMediaToGallery(
            context = appContext,
            sourceFile = item.file,
            sourceUri = null,
            displayName = item.originalName,
            mediaType = item.mediaType,
            subFolderName = "OmniFiles Recovered"
        )
    }
}
