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
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class BackedUpMediaItem(
    val file: File,
    val name: String,
    val originalName: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mediaType: WaMediaType
)

/**
 * Lightweight, user-toggleable Smart Media Backup watcher (OFF by default).
 * Copies newly downloaded WhatsApp Images, Videos, and Voice Notes into app-private
 * `filesDir/wa_backup/` using 64KB streaming I/O with FIFO storage cap enforcement.
 */
class WhatsAppMediaBackupManager(
    context: Context,
    private val prefs: OmniPrefs
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backupRoot = File(appContext.filesDir, "wa_backup")
    private val observers = mutableListOf<FileObserver>()
    private val lock = Any()

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private val internalRoot: String
        get() = Environment.getExternalStorageDirectory().absolutePath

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
                targetDirs.add(folder)
                if (folder.name.contains("Voice Notes", ignoreCase = true)) {
                    // Voice Notes store files in weekly subfolders (e.g., 202652)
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
     * Lightweight low-power scan copying any new downloaded files from the last 14 days
     * (bounded file count to stay fast on 4GB RAM / 64GB storage devices).
     */
    suspend fun scanAndBackupNewFiles(maxAgeDays: Int = 14): Int = withContext(Dispatchers.IO) {
        if (!prefs.waAutoBackupEnabled) return@withContext 0
        val cutoffMs = System.currentTimeMillis() - (maxAgeDays * 86_400_000L)
        val includeSent = prefs.waBackupIncludeSent
        var copied = 0
        var scanned = 0
        val maxScanned = 800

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
        enforceCapLocked()
        if (copied > 0) _changes.value = _changes.value + 1
        copied
    }

    private fun backupSingleFile(source: File, rootPath: String): Boolean {
        if (!source.exists() || !source.isFile || source.length() <= 0L) return false
        val rel = source.absolutePath.removePrefix(rootPath)
        if (WhatsAppBackupPruner.shouldSkipMediaPath(rel, prefs.waBackupIncludeSent)) return false
        val type = WhatsAppBackupPruner.classifyMediaFile(source.name) ?: return false

        val destDir = dirFor(type)
        val safeName = source.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val keyPrefix = "${(source.absolutePath.hashCode().toUInt().toString(16))}_"
        val destFile = File(destDir, "$keyPrefix$safeName")
        if (destFile.exists() && destFile.length() == source.length()) return false

        val tempFile = File(destDir, ".tmp_$keyPrefix$safeName")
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
            enforceCapLocked()
            _changes.value = _changes.value + 1
        }
        return ok
    }

    suspend fun enforceCapNow(): Int = withContext(Dispatchers.IO) {
        val deleted = enforceCapLocked()
        if (deleted > 0) _changes.value = _changes.value + 1
        deleted
    }

    private fun enforceCapLocked(): Int {
        synchronized(lock) {
            val maxBytes = prefs.waBackupCapMb.coerceIn(50, 2048).toLong() * 1024L * 1024L
            val allFiles = listAllBackupFilesRaw()
            val metas = allFiles.map { MediaBackupFileMeta(it.absolutePath, it.length(), it.lastModified()) }
            val toDelete = WhatsAppBackupPruner.computeFilesToDeleteForCap(metas, maxBytes)
            var count = 0
            for (meta in toDelete) {
                if (File(meta.path).delete()) count++
            }
            return count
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

    suspend fun listBackedUpMedia(): List<BackedUpMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<BackedUpMediaItem>()
        for (type in WaMediaType.entries) {
            val dir = File(backupRoot, type.folderName)
            val files = dir.listFiles { f -> f.isFile && !f.name.startsWith(".tmp_") } ?: continue
            for (f in files) {
                val display = f.name.substringAfter('_', f.name)
                items.add(
                    BackedUpMediaItem(
                        file = f,
                        name = f.name,
                        originalName = display,
                        sizeBytes = f.length(),
                        lastModifiedMs = f.lastModified(),
                        mediaType = type
                    )
                )
            }
        }
        items.sortedByDescending { it.lastModifiedMs }
    }

    suspend fun getUsedBytes(): Long = withContext(Dispatchers.IO) {
        listAllBackupFilesRaw().sumOf { it.length() }
    }

    suspend fun deleteBackupItem(item: BackedUpMediaItem): Boolean = withContext(Dispatchers.IO) {
        val ok = item.file.delete()
        if (ok) _changes.value = _changes.value + 1
        ok
    }

    suspend fun clearAllBackups(): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (f in listAllBackupFilesRaw()) {
            if (f.delete()) deleted++
        }
        if (deleted > 0) _changes.value = _changes.value + 1
        deleted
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
