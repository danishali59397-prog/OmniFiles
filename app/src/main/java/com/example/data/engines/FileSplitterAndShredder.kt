package com.example.data.engines

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.SecureRandom

data class SplitResult(
    val parts: List<File>,
    val originalSha256: String
)

data class RejoinResult(
    val outputFile: File,
    val sha256: String,
    val partsCount: Int
)

/**
 * Pure-JVM 64KB streaming Large File Splitter/Joiner & Zero-Trace Secure File Shredder.
 * Never loads full files into memory.
 */
object FileSplitterAndShredder {
    private const val BUFFER_SIZE = 64 * 1024

    fun splitFile(
        sourceFile: File,
        chunkSizeBytes: Long,
        outputDir: File = sourceFile.parentFile ?: File("."),
        onProgress: (bytesDone: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): SplitResult {
        require(sourceFile.exists() && sourceFile.isFile) { "Source file missing" }
        require(chunkSizeBytes >= 1024L) { "Chunk size too small" }
        outputDir.mkdirs()

        val total = sourceFile.length().coerceAtLeast(1L)
        val sha = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        val parts = mutableListOf<File>()
        var bytesDone = 0L
        var partIndex = 1

        FileInputStream(sourceFile).use { input ->
            var remainingInPart = 0L
            var currentOut: FileOutputStream? = null
            try {
                while (true) {
                    if (remainingInPart <= 0L) {
                        currentOut?.close()
                        val partFile = File(outputDir, "${sourceFile.name}.part%03d".format(partIndex))
                        parts.add(partFile)
                        currentOut = FileOutputStream(partFile)
                        remainingInPart = chunkSizeBytes
                        partIndex++
                    }
                    val toRead = minOf(buf.size.toLong(), remainingInPart).toInt()
                    val r = input.read(buf, 0, toRead)
                    if (r == -1) break
                    sha.update(buf, 0, r)
                    currentOut?.write(buf, 0, r)
                    remainingInPart -= r
                    bytesDone += r
                    onProgress(bytesDone, total)
                }
            } finally {
                currentOut?.close()
            }
        }
        return SplitResult(parts, sha.digest().joinToString("") { "%02x".format(it) })
    }

    fun detectPartSet(firstPart: File): List<File> {
        val name = firstPart.name
        val base = name.replace(Regex("\\.part\\d+$"), "")
        if (base == name) return emptyList()
        val parent = firstPart.parentFile ?: return emptyList()
        val pattern = Regex("^${Regex.escape(base)}\\.part(\\d+)$")
        return parent.listFiles()
            ?.mapNotNull { f ->
                val m = pattern.matchEntire(f.name) ?: return@mapNotNull null
                m.groupValues[1].toIntOrNull()?.let { idx -> idx to f }
            }
            ?.sortedBy { it.first }
            ?.map { it.second }
            ?: emptyList()
    }

    fun rejoinParts(
        firstPart: File,
        outputDir: File = firstPart.parentFile ?: File("."),
        expectedSha256: String? = null,
        onProgress: (bytesDone: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): RejoinResult {
        val parts = detectPartSet(firstPart)
        require(parts.isNotEmpty()) { "No .part001 sequence detected" }
        outputDir.mkdirs()

        val restoredName = firstPart.name.replace(Regex("\\.part\\d+$"), "")
        val outFile = File(outputDir, restoredName)
        val total = parts.sumOf { it.length() }.coerceAtLeast(1L)
        val sha = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        var done = 0L

        FileOutputStream(outFile).use { out ->
            parts.forEach { part ->
                FileInputStream(part).use { input ->
                    var r: Int
                    while (input.read(buf).also { r = it } != -1) {
                        sha.update(buf, 0, r)
                        out.write(buf, 0, r)
                        done += r
                        onProgress(done, total)
                    }
                }
            }
        }
        val actualSha = sha.digest().joinToString("") { "%02x".format(it) }
        if (!expectedSha256.isNullOrBlank() && !actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
            outFile.delete()
            error("SHA-256 mismatch after rejoin — integrity check failed")
        }
        return RejoinResult(outFile, actualSha, parts.size)
    }

    /**
     * Zero-trace secure shredder: 64KB streaming SecureRandom overwrite + zero pass + fd.sync() + delete.
     */
    fun shredFile(
        target: File,
        onProgress: (Float) -> Unit = {}
    ): Boolean {
        if (!target.exists() || !target.isFile) return false
        val len = target.length()
        val random = SecureRandom()
        val buf = ByteArray(BUFFER_SIZE)
        val zeros = ByteArray(BUFFER_SIZE)

        RandomAccessFile(target, "rws").use { raf ->
            // Pass 1: SecureRandom overwrite
            var written = 0L
            raf.seek(0L)
            while (written < len) {
                val n = minOf(buf.size.toLong(), len - written).toInt()
                random.nextBytes(buf)
                raf.write(buf, 0, n)
                written += n
                onProgress((written.toFloat() / len.coerceAtLeast(1L)) * 0.5f)
            }
            raf.fd.sync()

            // Pass 2: Zero fill
            written = 0L
            raf.seek(0L)
            while (written < len) {
                val n = minOf(zeros.size.toLong(), len - written).toInt()
                raf.write(zeros, 0, n)
                written += n
                onProgress(0.5f + (written.toFloat() / len.coerceAtLeast(1L)) * 0.5f)
            }
            raf.fd.sync()
        }
        return target.delete()
    }
}
