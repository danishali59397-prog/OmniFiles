package com.example.data.whatsapp

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure-JVM constants, models, timestamp formatting, media matching, deduplication,
 * notification filtering, and FIFO/7-day redundant-copy pruner for OmniFiles WhatsApp Suite.
 */
object WhatsAppConstants {
    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val MAX_STORED_MESSAGES = 500
    const val DUPLICATE_WINDOW_MS = 30_000L
    const val STREAM_BUFFER_BYTES = 64 * 1024
    const val QUICK_HASH_SAMPLE_BYTES = 64 * 1024
    const val REDUNDANT_CACHE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    const val DEFAULT_BACKUP_CAP_MB = 50
    val ALLOWED_PACKAGES = setOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)
    val STORAGE_CAP_OPTIONS_MB = listOf(50, 100, 250)

    fun sourceLabel(pkg: String): String = when (pkg) {
        PKG_WHATSAPP_BUSINESS -> "WA Business"
        else -> "WhatsApp"
    }
}

enum class WaMediaType(val folderName: String, val label: String) {
    PHOTO("photos", "Photos"),
    VIDEO("videos", "Videos"),
    VOICE("voice", "Voice Notes")
}

data class WhatsAppMessageRecord(
    val id: Long = 0L,
    val packageName: String,
    val sender: String,
    val chatGroup: String = "",
    val text: String,
    val timestampMs: Long
) {
    val groupKey: String
        get() = chatGroup.ifBlank { sender }.ifBlank { "Unknown" }

    val sourceLabel: String
        get() = WhatsAppConstants.sourceLabel(packageName)
}

data class MediaBackupFileMeta(
    val path: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val originalStillExists: Boolean = false
)

data class MediaDedupKey(
    val sizeBytes: Long,
    val quickHash: String
)

data class MediaMatchCandidate(
    val id: String,
    val mediaType: WaMediaType,
    val modifiedMs: Long
)

object WhatsAppTimeFormatter {
    /**
     * Exact message timestamp: e.g. `Dec 31 • 5:40 PM` in local timezone.
     */
    fun formatMessageTimestamp(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US
    ): String {
        val sdf = SimpleDateFormat("MMM d • h:mm a", locale).apply {
            this.timeZone = timeZone
        }
        return sdf.format(Date(epochMs))
    }

    /**
     * Chat group header timestamp: e.g. `Dec 31, 5:40 PM` in local timezone.
     */
    fun formatHeaderTimestamp(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.US
    ): String {
        val sdf = SimpleDateFormat("MMM d, h:mm a", locale).apply {
            this.timeZone = timeZone
        }
        return sdf.format(Date(epochMs))
    }

    /**
     * Compact MB label for the live storage meter: e.g. `12.4 MB`.
     */
    fun formatMbCompact(bytes: Long): String {
        val mb = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}

object WhatsAppMediaDedup {
    /**
     * Computes a fast, low-memory SHA-256 fingerprint using file length + first 64KB + last 64KB.
     * Avoids reading large videos completely into RAM.
     */
    fun computeQuickHash(file: File): String {
        val len = file.length()
        if (len <= 0L) return ""
        val md = MessageDigest.getInstance("SHA-256")
        // Mix file size into hash digest
        for (shift in 56 downTo 0 step 8) {
            md.update(((len ushr shift) and 0xFF).toByte())
        }
        val sample = WhatsAppConstants.QUICK_HASH_SAMPLE_BYTES
        val buf = ByteArray(minOf(sample.toLong(), len).toInt())
        RandomAccessFile(file, "r").use { raf ->
            val headRead = raf.read(buf)
            if (headRead > 0) md.update(buf, 0, headRead)
            if (len > sample.toLong()) {
                val tailPos = (len - sample.toLong()).coerceAtLeast(0L)
                raf.seek(tailPos)
                val tailRead = raf.read(buf)
                if (tailRead > 0) md.update(buf, 0, tailRead)
            }
        }
        return md.digest().take(8).joinToString("") { "%02x".format(it) }
    }

    fun isDuplicate(
        candidate: MediaDedupKey,
        existing: Collection<MediaDedupKey>
    ): Boolean {
        if (candidate.sizeBytes <= 0L || candidate.quickHash.isEmpty()) return false
        return existing.any {
            it.sizeBytes == candidate.sizeBytes && it.quickHash.equals(candidate.quickHash, ignoreCase = true)
        }
    }
}

object WhatsAppMediaMatcher {
    private val PHOTO_PATTERN = Regex(
        "^(sent\\s+(a|\\d+)\\s+photos?|photo|photos|image|images|gif|sticker|\\d+\\s+photos?)(\\b|:|\\s*\\(|$).*",
        RegexOption.IGNORE_CASE
    )
    private val VIDEO_PATTERN = Regex(
        "^(sent\\s+(a|\\d+)\\s+videos?|video|videos|\\d+\\s+videos?)(\\b|:|\\s*\\(|$).*",
        RegexOption.IGNORE_CASE
    )
    private val VOICE_PATTERN = Regex(
        "^(sent\\s+(a|\\d+)\\s+(voice\\s+(message|note)|audio)|voice\\s+(message|note)|audio|ptt)(\\b|:|\\s*\\(|$).*",
        RegexOption.IGNORE_CASE
    )

    fun detectMediaHint(text: String?): WaMediaType? {
        if (text.isNullOrBlank()) return null
        // Strip leading emojis / punctuation / spaces so "📷 Photo" matches cleanly
        val cleaned = text.trim()
            .dropWhile { !it.isLetterOrDigit() }
            .trim()
        if (cleaned.isEmpty()) return null
        return when {
            VOICE_PATTERN.matches(cleaned) -> WaMediaType.VOICE
            VIDEO_PATTERN.matches(cleaned) -> WaMediaType.VIDEO
            PHOTO_PATTERN.matches(cleaned) -> WaMediaType.PHOTO
            else -> null
        }
    }

    fun findBestMatchId(
        message: WhatsAppMessageRecord,
        candidates: List<MediaMatchCandidate>,
        maxWindowMs: Long = 15L * 60L * 1000L
    ): String? {
        val hintType = detectMediaHint(message.text) ?: return null
        return candidates
            .asSequence()
            .filter { it.mediaType == hintType }
            .map { it to kotlin.math.abs(it.modifiedMs - message.timestampMs) }
            .filter { (_, diff) -> diff <= maxWindowMs }
            .minByOrNull { (_, diff) -> diff }
            ?.first
            ?.id
    }
}

object WhatsAppNotificationFilter {

    private val SUMMARY_PATTERNS = listOf(
        Regex("^\\d+\\s+messages?\\s+from\\s+\\d+\\s+chats?.*$", RegexOption.IGNORE_CASE),
        Regex("^\\d+\\s+new\\s+messages?.*$", RegexOption.IGNORE_CASE),
        Regex("^checking for new messages.*$", RegexOption.IGNORE_CASE),
        Regex("^whatsapp web is (currently )?active.*$", RegexOption.IGNORE_CASE),
        Regex("^backup in progress.*$", RegexOption.IGNORE_CASE),
        Regex("^uploading backup.*$", RegexOption.IGNORE_CASE),
        Regex("^finished backup.*$", RegexOption.IGNORE_CASE),
        Regex("^restoring (media|messages|chat history).*$", RegexOption.IGNORE_CASE),
        Regex("^calling.*$", RegexOption.IGNORE_CASE),
        Regex("^ringing.*$", RegexOption.IGNORE_CASE),
        Regex("^(ongoing|incoming)\\s+(voice|video)\\s+call.*$", RegexOption.IGNORE_CASE),
        Regex("^this app is running in the background.*$", RegexOption.IGNORE_CASE),
        Regex("^linked device.*active.*$", RegexOption.IGNORE_CASE),
        Regex("^tap to learn more.*$", RegexOption.IGNORE_CASE),
        Regex("^waiting for this message.*$", RegexOption.IGNORE_CASE)
    )

    private val SYSTEM_TITLES = setOf(
        "whatsapp",
        "whatsapp business",
        "whatsapp web",
        "chat backup",
        "finished backup",
        "restoring media"
    )

    fun isAllowedPackage(packageName: String?): Boolean =
        packageName != null && packageName in WhatsAppConstants.ALLOWED_PACKAGES

    fun isSystemOrSummaryNotification(
        title: String?,
        text: String?,
        isOngoing: Boolean,
        isGroupSummary: Boolean,
        isCallCategory: Boolean
    ): Boolean {
        if (isOngoing || isGroupSummary || isCallCategory) return true
        val cleanText = text?.trim().orEmpty()
        if (cleanText.isEmpty()) return true
        val cleanTitle = title?.trim().orEmpty()
        val lowerText = cleanText.lowercase()
        val lowerTitle = cleanTitle.lowercase()

        if (SUMMARY_PATTERNS.any { it.matches(cleanText) }) return true
        if (lowerTitle in SYSTEM_TITLES && (
                lowerText.contains("checking for") ||
                    lowerText.contains("new message") ||
                    lowerText.contains("messages from") ||
                    lowerText.contains("backup") ||
                    lowerText.contains("web is") ||
                    lowerText.contains("syncing") ||
                    lowerText.contains("sending") ||
                    lowerText.contains("downloading")
                )
        ) {
            return true
        }
        if (lowerText == "new messages" || lowerText == "new message") return true
        return false
    }

    /**
     * Pure-JVM deduplication & cap helper.
     * Rejects identical consecutive entries for the same sender/group/package
     * (or duplicates within [WhatsAppConstants.DUPLICATE_WINDOW_MS]), and returns
     * the pruned list newest-first capped at [maxCount].
     */
    fun shouldAcceptAndPrune(
        existingNewestFirst: List<WhatsAppMessageRecord>,
        candidate: WhatsAppMessageRecord,
        maxCount: Int = WhatsAppConstants.MAX_STORED_MESSAGES
    ): List<WhatsAppMessageRecord>? {
        val normText = candidate.text.trim()
        val normSender = candidate.sender.trim()
        val normGroup = candidate.chatGroup.trim()
        if (normText.isEmpty()) return null

        val lastForChat = existingNewestFirst.firstOrNull {
            it.packageName == candidate.packageName &&
                it.groupKey.equals(candidate.groupKey, ignoreCase = true) &&
                it.sender.equals(normSender, ignoreCase = true)
        }
        if (lastForChat != null &&
            lastForChat.text.trim() == normText &&
            kotlin.math.abs(candidate.timestampMs - lastForChat.timestampMs) <= WhatsAppConstants.DUPLICATE_WINDOW_MS
        ) {
            return null
        }

        val head = existingNewestFirst.firstOrNull()
        if (head != null &&
            head.packageName == candidate.packageName &&
            head.sender.equals(normSender, ignoreCase = true) &&
            head.chatGroup.equals(normGroup, ignoreCase = true) &&
            head.text.trim() == normText
        ) {
            return null
        }

        val normalized = candidate.copy(
            sender = normSender.ifBlank { "Unknown" },
            chatGroup = normGroup,
            text = normText
        )
        return (listOf(normalized) + existingNewestFirst)
            .sortedByDescending { it.timestampMs }
            .take(maxCount.coerceAtLeast(1))
    }

    /**
     * Splits a MessagingStyle / notification title like "Family Group: Ali" into (group, sender).
     */
    fun parseSenderAndGroup(
        rawTitle: String?,
        conversationTitle: String?
    ): Pair<String, String> {
        val conv = conversationTitle?.trim().orEmpty()
        val title = rawTitle?.trim().orEmpty()
        if (conv.isNotEmpty() && title.isNotEmpty()) {
            val sender = if (title.startsWith("$conv:")) {
                title.removePrefix("$conv:").trim()
            } else {
                title
            }
            return conv to sender.ifBlank { conv }
        }
        val colonIdx = title.indexOf(':')
        if (colonIdx in 1 until title.lastIndex) {
            val grp = title.substring(0, colonIdx).trim()
            val snd = title.substring(colonIdx + 1).trim()
            if (grp.isNotEmpty() && snd.isNotEmpty()) {
                return grp to snd
            }
        }
        return "" to title.ifBlank { "Unknown" }
    }
}

object WhatsAppBackupPruner {

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")
    private val VIDEO_EXTS = setOf("mp4", "3gp", "mkv", "mov", "webm")
    private val VOICE_EXTS = setOf("opus", "ogg", "m4a", "aac", "mp3", "amr", "wav")

    fun shouldSkipMediaPath(relativePath: String, includeSent: Boolean): Boolean {
        val norm = relativePath.replace('\\', '/').lowercase()
        val name = norm.substringAfterLast('/')
        if (name.isEmpty() || name.startsWith(".") || name == ".nomedia") return true
        val segments = norm.split('/')
        if (segments.any { it.equals(".statuses", ignoreCase = true) || it.equals("private", ignoreCase = true) }) {
            return true
        }
        if (!includeSent && segments.any { it.equals("sent", ignoreCase = true) }) {
            return true
        }
        return classifyMediaFile(name) == null
    }

    fun classifyMediaFile(fileName: String): WaMediaType? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            ext in IMAGE_EXTS -> WaMediaType.PHOTO
            ext in VIDEO_EXTS -> WaMediaType.VIDEO
            ext in VOICE_EXTS -> WaMediaType.VOICE
            else -> null
        }
    }

    /**
     * Auto-prunes redundant cached copies that are STILL safely present in WhatsApp's folder
     * AND older than [maxAgeMs] (default: 7 days).
     */
    fun computeRedundantCopiesToPrune(
        files: List<MediaBackupFileMeta>,
        nowMs: Long,
        maxAgeMs: Long = WhatsAppConstants.REDUNDANT_CACHE_MAX_AGE_MS
    ): List<MediaBackupFileMeta> {
        val cutoff = nowMs - maxAgeMs.coerceAtLeast(0L)
        return files.filter { it.originalStillExists && it.modifiedMs <= cutoff }
    }

    /**
     * Returns oldest-first files to delete (FIFO) so total retained size <= [maxBytes].
     * Pure-JVM and safe for unit testing.
     */
    fun computeFilesToDeleteForCap(
        files: List<MediaBackupFileMeta>,
        maxBytes: Long
    ): List<MediaBackupFileMeta> {
        val safeCap = maxBytes.coerceAtLeast(0L)
        var total = files.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (total <= safeCap) return emptyList()

        val sortedOldestFirst = files.sortedWith(compareBy<MediaBackupFileMeta> { it.modifiedMs }.thenBy { it.path })
        val toDelete = mutableListOf<MediaBackupFileMeta>()
        for (file in sortedOldestFirst) {
            if (total <= safeCap) break
            toDelete.add(file)
            total -= file.sizeBytes.coerceAtLeast(0L)
        }
        return toDelete
    }
}
