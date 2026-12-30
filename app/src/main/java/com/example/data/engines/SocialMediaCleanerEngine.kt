package com.example.data.engines

import androidx.compose.runtime.Immutable
import com.example.data.files.FileRepository.Companion.toFileItem
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class SocialMediaGroup(val label: String) {
    VIDEOS("Videos"),
    IMAGES("Images"),
    VOICE_NOTES("Voice Notes"),
    SENT_COPIES("Sent Copies"),
    STICKERS("Stickers"),
    DOCUMENTS("Documents")
}

@Immutable
data class SocialMediaBucket(
    val source: String, // "WhatsApp" or "Telegram"
    val group: SocialMediaGroup,
    val files: List<FileItem>,
    val totalBytes: Long
)

@Immutable
data class SocialCleanerReport(
    val buckets: List<SocialMediaBucket> = emptyList(),
    val totalBytes: Long = 0L,
    val totalFiles: Int = 0,
    val scannedSources: List<String> = emptyList()
)

/**
 * Smart WhatsApp & Telegram Media Cleaner.
 * Safely discovers media across scoped Android/media and legacy paths without deleting anything automatically.
 */
class SocialMediaCleanerEngine {

    suspend fun scan(internalRoot: String): SocialCleanerReport = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "WhatsApp" to "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media",
            "WhatsApp" to "$internalRoot/WhatsApp/Media",
            "WhatsApp" to "$internalRoot/Android/media/com.whatsapp.w4b/WhatsApp Business/Media",
            "Telegram" to "$internalRoot/Telegram",
            "Telegram" to "$internalRoot/Android/media/org.telegram.messenger/Telegram",
            "Telegram" to "$internalRoot/Android/data/org.telegram.messenger/files/Telegram"
        )

        val bucketsMap = linkedMapOf<Pair<String, SocialMediaGroup>, MutableList<FileItem>>()
        val foundSources = mutableSetOf<String>()

        candidates.forEach { (source, path) ->
            val rootDir = File(path)
            if (!rootDir.exists() || !rootDir.isDirectory) return@forEach
            foundSources.add(source)
            val stack = ArrayDeque<File>()
            stack.add(rootDir)
            var visited = 0

            while (stack.isNotEmpty() && visited < 15_000) {
                val cur = stack.removeLast()
                val children = cur.listFiles() ?: continue
                for (f in children) {
                    if (f.name == ".OmniTrash" || f.name == ".nomedia") continue
                    if (f.isDirectory) {
                        stack.add(f)
                    } else {
                        visited++
                        val group = classify(source, f.absolutePath, f.extension.lowercase()) ?: continue
                        val list = bucketsMap.getOrPut(source to group) { mutableListOf() }
                        list.add(f.toFileItem())
                    }
                }
            }
        }

        val buckets = bucketsMap.entries
            .map { (key, files) ->
                val sorted = files.sortedByDescending { it.size }
                SocialMediaBucket(
                    source = key.first,
                    group = key.second,
                    files = sorted,
                    totalBytes = sorted.sumOf { it.size }
                )
            }
            .sortedByDescending { it.totalBytes }

        SocialCleanerReport(
            buckets = buckets,
            totalBytes = buckets.sumOf { it.totalBytes },
            totalFiles = buckets.sumOf { it.files.size },
            scannedSources = foundSources.toList()
        )
    }

    private fun classify(source: String, fullPath: String, ext: String): SocialMediaGroup? {
        val lower = fullPath.lowercase()
        if (lower.contains("/sent/") || lower.endsWith("/sent")) return SocialMediaGroup.SENT_COPIES
        if (lower.contains("sticker") || (source == "WhatsApp" && ext == "webp" && lower.contains("stickers"))) {
            return SocialMediaGroup.STICKERS
        }
        if (lower.contains("voice note") || lower.contains("audio") && ext in setOf("opus", "ogg", "amr")) {
            return SocialMediaGroup.VOICE_NOTES
        }
        return when (ext) {
            in FileItem.VIDEO_EXTENSIONS -> SocialMediaGroup.VIDEOS
            in FileItem.IMAGE_EXTENSIONS -> SocialMediaGroup.IMAGES
            in FileItem.DOC_EXTENSIONS, "pdf", "txt", "zip", "rar", "7z" -> SocialMediaGroup.DOCUMENTS
            in FileItem.AUDIO_EXTENSIONS -> SocialMediaGroup.VOICE_NOTES
            else -> null
        }
    }
}
