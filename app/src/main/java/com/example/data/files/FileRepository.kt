package com.example.data.files

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.system.Os
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.ConflictAction
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.HashReport
import com.example.data.model.SearchFilter
import com.example.data.model.SortOption
import com.example.data.model.StorageVolumeInfo
import com.example.data.model.TrashItem
import com.example.data.preferences.OmniPrefs
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

class FileRepository(
    private val context: Context,
    private val prefs: OmniPrefs
) {
    val internalRoot: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    private val trashDir: File
        get() = File(internalRoot, ".OmniTrash").apply { if (!exists()) mkdirs() }

    suspend fun getStorageVolumes(): List<StorageVolumeInfo> = withContext(Dispatchers.IO) {
        val result = mutableListOf<StorageVolumeInfo>()
        runCatching {
            val root = Environment.getExternalStorageDirectory()
            val stat = StatFs(root.absolutePath)
            result.add(
                StorageVolumeInfo(
                    name = "Internal Storage",
                    path = root.absolutePath,
                    totalBytes = stat.totalBytes,
                    freeBytes = stat.availableBytes,
                    isRemovable = false
                )
            )
        }
        runCatching {
            val sm = context.getSystemService(StorageManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                sm?.storageVolumes?.filter { it.isRemovable }?.forEach { vol ->
                    val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        vol.directory?.absolutePath
                    } else null
                    if (path != null) {
                        val stat = StatFs(path)
                        result.add(
                            StorageVolumeInfo(
                                name = vol.getDescription(context) ?: "SD / USB Drive",
                                path = path,
                                totalBytes = stat.totalBytes,
                                freeBytes = stat.availableBytes,
                                isRemovable = true
                            )
                        )
                    }
                }
            }
        }
        result
    }

    suspend fun listDirectory(
        path: String,
        showHidden: Boolean,
        sortOption: SortOption,
        safTreeUri: String? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (safTreeUri != null) {
            return@withContext listSafDirectory(safTreeUri, showHidden, sortOption)
        }
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
        val children = dir.listFiles() ?: return@withContext emptyList()
        val mapped = children
            .filter { showHidden || !it.name.startsWith(".") }
            .map { file -> file.toFileItem() }
        sortItems(mapped, sortOption)
    }

    private fun listSafDirectory(
        treeUriString: String,
        showHidden: Boolean,
        sortOption: SortOption
    ): List<FileItem> {
        val treeUri = Uri.parse(treeUriString)
        val doc = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val mapped = doc.listFiles()
            .filter { showHidden || !(it.name ?: "").startsWith(".") }
            .mapNotNull { child ->
                val name = child.name ?: return@mapNotNull null
                val isDir = child.isDirectory
                FileItem(
                    path = child.uri.toString(),
                    name = name,
                    isDirectory = isDir,
                    size = if (isDir) 0L else child.length(),
                    lastModified = child.lastModified(),
                    extension = if (isDir) "" else name.substringAfterLast('.', "").lowercase(),
                    category = FileItem.categorize(name, isDir),
                    isHidden = name.startsWith("."),
                    isReadable = child.canRead(),
                    isWritable = child.canWrite(),
                    safUri = child.uri
                )
            }
        return sortItems(mapped, sortOption)
    }

    fun sortItems(items: List<FileItem>, sortOption: SortOption): List<FileItem> {
        val dirs = items.filter { it.isDirectory }
        val files = items.filterNot { it.isDirectory }
        val comparator: Comparator<FileItem> = when (sortOption) {
            SortOption.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortOption.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortOption.DATE_DESC -> compareByDescending { it.lastModified }
            SortOption.DATE_ASC -> compareBy { it.lastModified }
            SortOption.SIZE_DESC -> compareByDescending { it.size }
            SortOption.SIZE_ASC -> compareBy { it.size }
            SortOption.TYPE -> compareBy<FileItem> { it.extension.lowercase() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        return dirs.sortedWith(comparator) + files.sortedWith(comparator)
    }

    suspend fun createFolder(parentPath: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = FormatUtils.sanitizeFileName(name)
            val target = File(parentPath, clean)
            if (target.exists()) error("Folder '$clean' already exists")
            if (!target.mkdirs()) error("Could not create folder '$clean'")
            target
        }
    }

    suspend fun createFile(parentPath: String, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = FormatUtils.sanitizeFileName(name)
            val target = File(parentPath, clean)
            if (target.exists()) error("File '$clean' already exists")
            if (!target.createNewFile()) error("Could not create file '$clean'")
            target
        }
    }

    suspend fun renameFile(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(path)
            if (!source.exists()) error("Item no longer exists")
            val clean = FormatUtils.sanitizeFileName(newName)
            val target = File(source.parentFile, clean)
            if (target.exists() && target.absolutePath != source.absolutePath) {
                error("'$clean' already exists")
            }
            if (!source.renameTo(target)) error("Rename failed")
            target
        }
    }

    suspend fun moveToTrash(items: List<FileItem>): Result<List<TrashItem>> = withContext(Dispatchers.IO) {
        runCatching {
            purgeExpiredTrash()
            val existing = prefs.loadTrashItems().toMutableList()
            val added = mutableListOf<TrashItem>()
            for (item in items) {
                val src = File(item.path)
                if (!src.exists()) continue
                val id = UUID.randomUUID().toString()
                val dst = File(trashDir, "${id}_${src.name}")
                val moved = src.renameTo(dst)
                if (!moved) {
                    copyRecursive(src, dst) { _, _ -> }
                    src.deleteRecursively()
                }
                val trashItem = TrashItem(
                    id = id,
                    originalPath = src.absolutePath,
                    trashPath = dst.absolutePath,
                    name = src.name,
                    size = if (dst.isDirectory) dirSize(dst) else dst.length(),
                    isDirectory = dst.isDirectory,
                    deletedAt = System.currentTimeMillis()
                )
                added.add(trashItem)
                existing.add(0, trashItem)
            }
            prefs.saveTrashItems(existing)
            added
        }
    }

    suspend fun restoreTrashItem(item: TrashItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(item.trashPath)
            val targetParent = File(item.originalPath).parentFile ?: File(internalRoot)
            targetParent.mkdirs()
            val targetPath = FormatUtils.autoRenamePath(targetParent.absolutePath, item.name) { File(it).exists() }
            val dst = File(targetPath)
            if (src.exists()) {
                if (!src.renameTo(dst)) {
                    copyRecursive(src, dst) { _, _ -> }
                    src.deleteRecursively()
                }
            }
            val updated = prefs.loadTrashItems().filterNot { it.id == item.id }
            prefs.saveTrashItems(updated)
            dst.absolutePath
        }
    }

    suspend fun restoreAllTrash(items: List<TrashItem>): Int = withContext(Dispatchers.IO) {
        var count = 0
        items.forEach {
            if (restoreTrashItem(it).isSuccess) count++
        }
        count
    }

    suspend fun deleteTrashPermanently(items: List<TrashItem>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val ids = items.map { it.id }.toSet()
            items.forEach { File(it.trashPath).deleteRecursively() }
            prefs.saveTrashItems(prefs.loadTrashItems().filterNot { it.id in ids })
        }
    }

    suspend fun deletePermanently(items: List<FileItem>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            items.forEach { item ->
                val f = File(item.path)
                if (f.exists() && f.deleteRecursively()) count++
            }
            count
        }
    }

    data class BulkDeleteResult(
        val deletedPaths: List<String>,
        val failedPaths: List<String>,
        val needsMediaStoreConsentUris: List<Uri>
    )

    /**
     * Deletes files strictly on Dispatchers.IO using:
     * 1) Direct `File.deleteRecursively()` (works when All-Files access is granted or for app-owned files),
     * 2) `ContentResolver.delete()` via MediaStore URI lookup,
     * 3) Collects Android 11+ URIs requiring `MediaStore.createDeleteRequest()` confirmation.
     */
    suspend fun deleteFilesSmart(items: List<FileItem>): BulkDeleteResult = withContext(Dispatchers.IO) {
        val deleted = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val consentUris = mutableListOf<Uri>()

        for (item in items) {
            val f = File(item.path)
            if (!f.exists() && item.safUri == null) {
                deleted.add(item.path)
                continue
            }

            // 1. Direct File deletion
            val directOk = runCatching { f.exists() && f.deleteRecursively() }.getOrDefault(false)
            if (directOk || !f.exists()) {
                deleted.add(item.path)
                continue
            }

            // 2. Fallback to SAF URI or MediaStore ContentResolver delete
            val uri = item.safUri ?: resolveMediaStoreUri(f)
            if (uri == null) {
                failed.add(item.path)
                continue
            }

            var needsConsent = false
            val crDeleted = runCatching {
                context.contentResolver.delete(uri, null, null) > 0
            }.getOrElse { err ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && err is RecoverableSecurityException) {
                    needsConsent = true
                } else if (err is SecurityException && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    needsConsent = true
                }
                false
            }

            if (crDeleted || !f.exists()) {
                deleted.add(item.path)
            } else if (needsConsent || Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                consentUris.add(uri)
            } else {
                failed.add(item.path)
            }
        }
        BulkDeleteResult(deleted, failed, consentUris)
    }

    @Suppress("DEPRECATION")
    private fun resolveMediaStoreUri(file: File): Uri? {
        val path = file.absolutePath
        val collections = buildList<Uri> {
            val ext = file.extension.lowercase()
            if (ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic")) {
                add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            } else if (ext in setOf("mp4", "mkv", "mov", "avi", "webm", "3gp")) {
                add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            } else if (ext in setOf("mp3", "m4a", "wav", "ogg", "opus", "aac", "flac")) {
                add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            }
            add(MediaStore.Files.getContentUri("external"))
        }
        for (collection in collections) {
            val uri = runCatching {
                context.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DATA} = ?",
                    arrayOf(path),
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val id = c.getLong(0)
                        ContentUris.withAppendedId(collection, id)
                    } else null
                }
            }.getOrNull()
            if (uri != null) return uri
        }
        return null
    }

    suspend fun purgeExpiredTrash() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val all = prefs.loadTrashItems()
        val (expired, keep) = TrashExpiryHelper.partitionExpired(all, now)
        if (expired.isNotEmpty()) {
            expired.forEach { File(it.trashPath).deleteRecursively() }
            prefs.saveTrashItems(keep)
        }
    }

    suspend fun copyOrMove(
        sources: List<FileItem>,
        targetDirPath: String,
        isMove: Boolean,
        conflictAction: ConflictAction,
        onProgress: (bytesDone: Long, totalBytes: Long, currentName: String) -> Unit,
        isCancelled: () -> Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = File(targetDirPath)
            if (!targetDir.exists()) targetDir.mkdirs()
            val totalBytes = sources.sumOf { f ->
                val file = File(f.path)
                if (file.isDirectory) dirSize(file) else file.length()
            }
            var bytesDone = 0L
            var completed = 0

            for (item in sources) {
                if (isCancelled()) error("Operation cancelled")
                val src = File(item.path)
                if (!src.exists()) continue

                var dst = File(targetDir, src.name)
                if (dst.canonicalPath == src.canonicalPath) continue
                if (dst.exists()) {
                    when (conflictAction) {
                        ConflictAction.SKIP -> continue
                        ConflictAction.OVERWRITE -> dst.deleteRecursively()
                        ConflictAction.AUTO_RENAME, ConflictAction.ASK -> {
                            dst = File(FormatUtils.autoRenamePath(targetDir.absolutePath, src.name) { File(it).exists() })
                        }
                    }
                }

                // Prevent moving a folder into itself
                if (src.isDirectory && dst.canonicalPath.startsWith(src.canonicalPath + File.separator)) {
                    error("Cannot move a folder into itself")
                }

                if (isMove && src.renameTo(dst)) {
                    bytesDone += if (dst.isDirectory) dirSize(dst) else dst.length()
                    onProgress(bytesDone, totalBytes.coerceAtLeast(1L), src.name)
                    completed++
                } else {
                    copyRecursive(src, dst) { delta, name ->
                        bytesDone += delta
                        onProgress(bytesDone, totalBytes.coerceAtLeast(1L), name)
                        if (isCancelled()) throw InterruptedException("Cancelled")
                    }
                    if (isMove) src.deleteRecursively()
                    completed++
                }
            }
            completed
        }
    }

    private fun copyRecursive(src: File, dst: File, onBytes: (Long, String) -> Unit) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name), onBytes)
            }
        } else {
            dst.parentFile?.mkdirs()
            val buffer = ByteArray(64 * 1024)
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        onBytes(read.toLong(), src.name)
                    }
                }
            }
        }
    }

    suspend fun computeHashes(filePath: String, onProgress: (Float) -> Unit = {}): Result<HashReport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists() || !file.isFile) error("File not found")
                val md5 = MessageDigest.getInstance("MD5")
                val sha1 = MessageDigest.getInstance("SHA-1")
                val sha256 = MessageDigest.getInstance("SHA-256")
                val total = file.length().coerceAtLeast(1L)
                var done = 0L
                val buf = ByteArray(64 * 1024)
                FileInputStream(file).use { input ->
                    var r: Int
                    while (input.read(buf).also { r = it } != -1) {
                        md5.update(buf, 0, r)
                        sha1.update(buf, 0, r)
                        sha256.update(buf, 0, r)
                        done += r
                        onProgress(done.toFloat() / total)
                    }
                }
                HashReport(
                    md5 = md5.digest().toHex(),
                    sha1 = sha1.digest().toHex(),
                    sha256 = sha256.digest().toHex()
                )
            }
        }

    suspend fun deepSearch(
        rootPath: String,
        filter: SearchFilter,
        maxResults: Int = 250
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists()) return@withContext emptyList()
        val query = filter.query.trim().lowercase()
        val extFilter = filter.extensionFilter.trim().lowercase().removePrefix(".")
        val cutoff = if (filter.maxAgeDays > 0) {
            System.currentTimeMillis() - filter.maxAgeDays * 86_400_000L
        } else 0L

        val results = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty() && results.size < maxResults) {
            val dir = stack.removeLast()
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (results.size >= maxResults) break
                if (f.name == ".OmniTrash") continue
                if (f.isDirectory) {
                    stack.add(f)
                    if (query.isNotEmpty() && extFilter.isEmpty() && filter.minSizeBytes == 0L &&
                        f.name.lowercase().contains(query) &&
                        (cutoff == 0L || f.lastModified() >= cutoff)
                    ) {
                        results.add(f.toFileItem())
                    }
                } else {
                    val ext = f.extension.lowercase()
                    if (extFilter.isNotEmpty() && ext != extFilter) continue
                    if (filter.minSizeBytes > 0 && f.length() < filter.minSizeBytes) continue
                    if (cutoff > 0 && f.lastModified() < cutoff) continue

                    val nameMatch = query.isEmpty() || f.name.lowercase().contains(query)
                    if (nameMatch) {
                        results.add(f.toFileItem())
                    } else if (filter.searchInsideFiles &&
                        f.length() in 1L..(4L * 1024L * 1024L) &&
                        ext in FileItem.CODE_EXTENSIONS
                    ) {
                        val contentMatch = runCatching {
                            f.bufferedReader().useLines { lines ->
                                lines.any { it.lowercase().contains(query) }
                            }
                        }.getOrDefault(false)
                        if (contentMatch) results.add(f.toFileItem())
                    }
                }
            }
        }
        results
    }

    suspend fun getSymlinkTarget(path: String): String? = withContext(Dispatchers.IO) {
        runCatching { Os.readlink(path) }.getOrNull()
    }

    suspend fun getFolderSize(path: String): Long = withContext(Dispatchers.IO) {
        dirSize(File(path))
    }

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            cur.listFiles()?.forEach { child ->
                if (child.isDirectory) stack.add(child) else total += child.length()
            }
        }
        return total
    }

    companion object {
        fun File.toFileItem(): FileItem {
            val isDir = isDirectory
            val symlink = runCatching { canonicalPath != absolutePath }.getOrDefault(false)
            return FileItem(
                path = absolutePath,
                name = name,
                isDirectory = isDir,
                size = if (isDir) 0L else length(),
                lastModified = lastModified(),
                extension = if (isDir) "" else name.substringAfterLast('.', "").lowercase(),
                category = FileItem.categorize(name, isDir),
                childCount = if (isDir) (list()?.size ?: -1) else -1,
                isHidden = name.startsWith("."),
                isSymlink = symlink,
                isReadable = canRead(),
                isWritable = canWrite()
            )
        }

        fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    }
}
