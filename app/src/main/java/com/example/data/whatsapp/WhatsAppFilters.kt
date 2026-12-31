package com.example.data.whatsapp

/**
 * Pure-JVM constants, models, notification filtering, deduplication, and FIFO cap pruner
 * for the offline OmniFiles WhatsApp Suite.
 */
object WhatsAppConstants {
    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val MAX_STORED_MESSAGES = 500
    const val DUPLICATE_WINDOW_MS = 30_000L
    const val STREAM_BUFFER_BYTES = 64 * 1024
    val ALLOWED_PACKAGES = setOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)
    val STORAGE_CAP_OPTIONS_MB = listOf(100, 250, 500)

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
    val modifiedMs: Long
)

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

        // Drop generic "WhatsApp: 3 messages from 2 chats" or bare summary titles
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

        // Also drop exact consecutive head duplicate regardless of short timestamp jitter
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
