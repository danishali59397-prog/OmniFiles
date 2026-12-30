package com.example.data.files

import com.example.data.model.CompressionLevel
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel as Zip4jLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Pure JVM helper logic for archive browsing & path safety (tested in unit tests).
 */
object ArchiveHelper {

    data class RawArchiveEntry(
        val path: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long
    )

    fun normalizeEntryPath(path: String): String {
        return path.replace('\\', '/').trim().trimStart('/').trimEnd('/')
    }

    /**
     * Guards against Zip-Slip path traversal attacks when extracting entries.
     */
    fun safeResolveTarget(destDir: File, entryPath: String): File {
        val raw = entryPath.replace('\\', '/')
        if (raw.startsWith("/") || raw.matches(Regex("^[A-Za-z]:.*"))) {
            throw SecurityException("Blocked absolute archive entry path: $entryPath")
        }
        val candidate = File(destDir, raw).canonicalFile
        val base = destDir.canonicalFile
        val basePath = if (base.path.endsWith(File.separator)) base.path else base.path + File.separator
        if (candidate.path != base.path && !candidate.path.startsWith(basePath)) {
            throw SecurityException("Blocked unsafe archive entry path: $entryPath")
        }
        return candidate
    }

    /**
     * Builds direct children list inside [innerFolder] from a flat list of archive entries.
     */
    fun listVirtualChildren(
        entries: List<RawArchiveEntry>,
        innerFolder: String,
        archivePath: String
    ): List<FileItem> {
        val prefix = normalizeEntryPath(innerFolder).let { if (it.isEmpty()) "" else "$it/" }
        val dirs = mutableMapOf<String, Long>()
        val files = mutableListOf<FileItem>()

        for (entry in entries) {
            val norm = normalizeEntryPath(entry.path)
            if (norm.isEmpty()) continue
            if (prefix.isNotEmpty() && !norm.startsWith(prefix)) continue

            val relative = if (prefix.isEmpty()) norm else norm.removePrefix(prefix)
            if (relative.isEmpty()) continue

            val slashIdx = relative.indexOf('/')
            if (slashIdx >= 0) {
                val childDirName = relative.substring(0, slashIdx)
                dirs[childDirName] = maxOf(dirs[childDirName] ?: 0L, entry.lastModified)
            } else if (entry.isDirectory) {
                dirs[relative] = maxOf(dirs[relative] ?: 0L, entry.lastModified)
            } else {
                val fullEntry = if (prefix.isEmpty()) relative else "$prefix$relative"
                files.add(
                    FileItem(
                        path = "$archivePath::$fullEntry",
                        name = relative,
                        isDirectory = false,
                        size = entry.size,
                        lastModified = entry.lastModified,
                        extension = relative.substringAfterLast('.', "").lowercase(),
                        category = FileItem.categorize(relative, false),
                        archivePath = archivePath,
                        entryPath = fullEntry
                    )
                )
            }
        }

        val dirItems = dirs.entries.sortedBy { it.key.lowercase() }.map { (name, modified) ->
            val fullEntry = if (prefix.isEmpty()) name else "$prefix$name"
            FileItem(
                path = "$archivePath::$fullEntry",
                name = name,
                isDirectory = true,
                size = 0L,
                lastModified = modified,
                extension = "",
                category = FileItem.categorize(name, true),
                archivePath = archivePath,
                entryPath = fullEntry
            )
        }
        return dirItems + files.sortedBy { it.name.lowercase() }
    }

    fun isZipFamily(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in setOf("zip", "jar", "apk", "apks", "xapk", "apkm")
    }

    fun isTarGz(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".tar.gz") || lower.endsWith(".tgz")
    }

    fun isTar(path: String): Boolean = path.lowercase().endsWith(".tar")
    fun is7z(path: String): Boolean = path.lowercase().endsWith(".7z")
}

class ArchiveEngine {

    suspend fun listArchiveEntries(
        archivePath: String,
        innerFolder: String,
        password: String? = null
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(archivePath)
            if (!file.exists()) error("Archive not found")
            val raw = when {
                ArchiveHelper.isZipFamily(archivePath) -> {
                    val zip = if (!password.isNullOrEmpty()) ZipFile(file, password.toCharArray()) else ZipFile(file)
                    zip.fileHeaders.map { h ->
                        ArchiveHelper.RawArchiveEntry(
                            path = h.fileName,
                            isDirectory = h.isDirectory,
                            size = h.uncompressedSize,
                            lastModified = h.lastModifiedTimeEpoch
                        )
                    }
                }
                ArchiveHelper.is7z(archivePath) -> {
                    val builder = SevenZFile.builder().setFile(file)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        val list = mutableListOf<ArchiveHelper.RawArchiveEntry>()
                        var entry = sz.nextEntry
                        while (entry != null) {
                            list.add(
                                ArchiveHelper.RawArchiveEntry(
                                    path = entry.name,
                                    isDirectory = entry.isDirectory,
                                    size = entry.size,
                                    lastModified = runCatching { entry.lastModifiedDate.time }.getOrDefault(0L)
                                )
                            )
                            entry = sz.nextEntry
                        }
                        list
                    }
                }
                ArchiveHelper.isTarGz(archivePath) -> {
                    TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(FileInputStream(file)))).use { tis ->
                        readTarEntries(tis)
                    }
                }
                ArchiveHelper.isTar(archivePath) -> {
                    TarArchiveInputStream(BufferedInputStream(FileInputStream(file))).use { tis ->
                        readTarEntries(tis)
                    }
                }
                else -> error("Unsupported archive format")
            }
            ArchiveHelper.listVirtualChildren(raw, innerFolder, archivePath)
        }
    }

    private fun readTarEntries(tis: TarArchiveInputStream): List<ArchiveHelper.RawArchiveEntry> {
        val list = mutableListOf<ArchiveHelper.RawArchiveEntry>()
        var entry = tis.nextEntry
        while (entry != null) {
            list.add(
                ArchiveHelper.RawArchiveEntry(
                    path = entry.name,
                    isDirectory = entry.isDirectory,
                    size = entry.size,
                    lastModified = entry.lastModifiedDate?.time ?: 0L
                )
            )
            entry = tis.nextEntry
        }
        return list
    }

    suspend fun extractArchive(
        archivePath: String,
        destDirPath: String,
        selectedEntries: Set<String>? = null,
        password: String? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(archivePath)
            val dest = File(destDirPath).apply { mkdirs() }
            var count = 0

            when {
                ArchiveHelper.isZipFamily(archivePath) -> {
                    val zip = if (!password.isNullOrEmpty()) ZipFile(file, password.toCharArray()) else ZipFile(file)
                    val headers = zip.fileHeaders.filter { h ->
                        selectedEntries == null || selectedEntries.any { sel ->
                            val normH = ArchiveHelper.normalizeEntryPath(h.fileName)
                            val normS = ArchiveHelper.normalizeEntryPath(sel)
                            normH == normS || normH.startsWith("$normS/")
                        }
                    }
                    val total = headers.size.coerceAtLeast(1)
                    headers.forEachIndexed { idx, h ->
                        val target = runCatching { ArchiveHelper.safeResolveTarget(dest, h.fileName) }.getOrNull()
                        if (target != null) {
                            if (h.isDirectory) {
                                target.mkdirs()
                            } else {
                                val parentDir = target.parentFile ?: dest
                                parentDir.mkdirs()
                                zip.extractFile(h, parentDir.absolutePath, target.name)
                                count++
                            }
                        }
                        onProgress((idx + 1).toFloat() / total, h.fileName)
                    }
                }
                ArchiveHelper.is7z(archivePath) -> {
                    val builder = SevenZFile.builder().setFile(file)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        val buf = ByteArray(64 * 1024)
                        var entry = sz.nextEntry
                        while (entry != null) {
                            val norm = ArchiveHelper.normalizeEntryPath(entry.name)
                            val include = selectedEntries == null || selectedEntries.any { sel ->
                                val ns = ArchiveHelper.normalizeEntryPath(sel)
                                norm == ns || norm.startsWith("$ns/")
                            }
                            if (include) {
                                val target = runCatching { ArchiveHelper.safeResolveTarget(dest, entry.name) }.getOrNull()
                                if (target != null) {
                                    if (entry.isDirectory) {
                                        target.mkdirs()
                                    } else {
                                        target.parentFile?.mkdirs()
                                        FileOutputStream(target).use { out ->
                                            var r: Int
                                            while (sz.read(buf).also { r = it } != -1) {
                                                out.write(buf, 0, r)
                                            }
                                        }
                                        count++
                                    }
                                }
                                onProgress(0.5f, entry.name)
                            }
                            entry = sz.nextEntry
                        }
                    }
                }
                ArchiveHelper.isTarGz(archivePath) || ArchiveHelper.isTar(archivePath) -> {
                    val rawIn = BufferedInputStream(FileInputStream(file))
                    val tarIn = if (ArchiveHelper.isTarGz(archivePath)) {
                        TarArchiveInputStream(GzipCompressorInputStream(rawIn))
                    } else {
                        TarArchiveInputStream(rawIn)
                    }
                    tarIn.use { tis ->
                        val buf = ByteArray(64 * 1024)
                        var entry = tis.nextEntry
                        while (entry != null) {
                            val norm = ArchiveHelper.normalizeEntryPath(entry.name)
                            val include = selectedEntries == null || selectedEntries.any { sel ->
                                val ns = ArchiveHelper.normalizeEntryPath(sel)
                                norm == ns || norm.startsWith("$ns/")
                            }
                            if (include) {
                                val target = runCatching { ArchiveHelper.safeResolveTarget(dest, entry.name) }.getOrNull()
                                if (target != null) {
                                    if (entry.isDirectory) {
                                        target.mkdirs()
                                    } else {
                                        target.parentFile?.mkdirs()
                                        FileOutputStream(target).use { out ->
                                            var r: Int
                                            while (tis.read(buf).also { r = it } != -1) {
                                                out.write(buf, 0, r)
                                            }
                                        }
                                        count++
                                    }
                                }
                                onProgress(0.5f, entry.name)
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
                else -> error("Unsupported archive format")
            }
            count
        }
    }

    suspend fun createZipArchive(
        sources: List<File>,
        outputZipPath: String,
        compressionLevel: CompressionLevel,
        password: String? = null,
        splitSizeBytes: Long = 0L,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = File(outputZipPath)
            outFile.parentFile?.mkdirs()
            val zip = if (!password.isNullOrEmpty()) ZipFile(outFile, password.toCharArray()) else ZipFile(outFile)
            val params = ZipParameters().apply {
                compressionMethod = if (compressionLevel == CompressionLevel.STORE) {
                    CompressionMethod.STORE
                } else {
                    CompressionMethod.DEFLATE
                }
                this.compressionLevel = when (compressionLevel) {
                    CompressionLevel.STORE -> Zip4jLevel.NO_COMPRESSION
                    CompressionLevel.FAST -> Zip4jLevel.FAST
                    CompressionLevel.NORMAL -> Zip4jLevel.NORMAL
                    CompressionLevel.ULTRA -> Zip4jLevel.ULTRA
                }
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            val splitEnabled = splitSizeBytes >= 65_536L
            val total = sources.size.coerceAtLeast(1)
            sources.forEachIndexed { idx, src ->
                onProgress((idx.toFloat()) / total, src.name)
                if (src.isDirectory) {
                    if (splitEnabled && idx == 0) {
                        zip.createSplitZipFileFromFolder(src, params, true, splitSizeBytes)
                    } else {
                        zip.addFolder(src, params)
                    }
                } else {
                    if (splitEnabled && idx == 0 && sources.size == 1) {
                        zip.createSplitZipFile(listOf(src), params, true, splitSizeBytes)
                    } else {
                        zip.addFile(src, params)
                    }
                }
                onProgress((idx + 1).toFloat() / total, src.name)
            }
            outFile
        }
    }

    suspend fun readTextFromZipEntry(
        archivePath: String,
        entryPath: String,
        password: String? = null,
        maxBytes: Int = 2 * 1024 * 1024
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val zip = if (!password.isNullOrEmpty()) ZipFile(archivePath, password.toCharArray()) else ZipFile(archivePath)
            val header = zip.getFileHeader(entryPath) ?: error("Entry not found: $entryPath")
            zip.getInputStream(header).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                var r: Int
                while (input.read(buf).also { r = it } != -1 && total < maxBytes) {
                    val toWrite = minOf(r, maxBytes - total)
                    out.write(buf, 0, toWrite)
                    total += toWrite
                }
                out.toString(Charsets.UTF_8.name())
            }
        }
    }

    suspend fun updateTextInZipEntry(
        archivePath: String,
        entryPath: String,
        newContent: String,
        password: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val zip = if (!password.isNullOrEmpty()) ZipFile(archivePath, password.toCharArray()) else ZipFile(archivePath)
            val params = ZipParameters().apply {
                fileNameInZip = entryPath
                if (!password.isNullOrEmpty()) {
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                }
            }
            zip.addStream(newContent.byteInputStream(Charsets.UTF_8), params)
        }
    }
}
