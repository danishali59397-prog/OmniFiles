package com.example.data.whatsapp

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.example.data.preferences.OmniPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class WhatsAppStatusItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isVideo: Boolean,
    val sourceLabel: String,
    val file: File? = null,
    val contentUri: Uri? = null
) {
    val mediaType: WaMediaType get() = if (isVideo) WaMediaType.VIDEO else WaMediaType.PHOTO
}

/**
 * Scans .Statuses folders for both WhatsApp and WhatsApp Business via:
 * 1) Persisted SAF DocumentTree URIs (Android 11-17+ compliant)
 * 2) Direct File paths fallback (legacy Android <11 or All Files Access granted)
 */
class WhatsAppStatusRepository(
    private val context: Context,
    private val prefs: OmniPrefs
) {
    private val internalRoot: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    private val directStatusDirs: List<Pair<String, String>>
        get() = listOf(
            "WhatsApp" to "$internalRoot/Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
            "WA Business" to "$internalRoot/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
            "WhatsApp" to "$internalRoot/WhatsApp/Media/.Statuses",
            "WA Business" to "$internalRoot/WhatsApp Business/Media/.Statuses"
        )

    fun hasPersistedSafAccess(): Boolean {
        val persisted = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()
        return prefs.loadWaStatusTreeUris().any { it in persisted }
    }

    fun hasDirectFolderAccess(): Boolean {
        return directStatusDirs.any { (_, path) ->
            val dir = File(path)
            dir.exists() && dir.isDirectory && dir.canRead()
        }
    }

    fun hasStatusAccess(): Boolean = hasPersistedSafAccess() || hasDirectFolderAccess()

    suspend fun loadStatuses(): List<WhatsAppStatusItem> = withContext(Dispatchers.IO) {
        val seenKeys = HashSet<String>()
        val results = ArrayList<WhatsAppStatusItem>()

        // 1) Persisted SAF trees (works cleanly without MANAGE_EXTERNAL_STORAGE on Android 11-17+)
        val persistedSet = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission }
            .map { it.uri.toString() }
            .toSet()

        for (uriStr in prefs.loadWaStatusTreeUris()) {
            if (uriStr !in persistedSet) continue
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: continue
            val rootDoc = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull() ?: continue
            val label = if (uriStr.contains("w4b", ignoreCase = true) || uriStr.contains("Business", ignoreCase = true)) {
                "WA Business"
            } else {
                "WhatsApp"
            }
            val candidateDirs = resolveStatusDocuments(rootDoc)
            for ((dirLabel, dirDoc) in candidateDirs) {
                val files = runCatching { dirDoc.listFiles() }.getOrNull() ?: continue
                for (doc in files) {
                    if (!doc.isFile) continue
                    val name = doc.name ?: continue
                    val mediaType = WhatsAppBackupPruner.classifyMediaFile(name) ?: continue
                    if (mediaType != WaMediaType.PHOTO && mediaType != WaMediaType.VIDEO) continue
                    val size = doc.length()
                    if (size <= 0L) continue
                    val key = "${name.lowercase()}_$size"
                    if (!seenKeys.add(key)) continue
                    results.add(
                        WhatsAppStatusItem(
                            id = doc.uri.toString(),
                            name = name,
                            sizeBytes = size,
                            lastModifiedMs = doc.lastModified(),
                            isVideo = mediaType == WaMediaType.VIDEO,
                            sourceLabel = dirLabel.ifBlank { label },
                            contentUri = doc.uri
                        )
                    )
                }
            }
        }

        // 2) Direct File path fallback (covers both WA and WA Business automatically if readable)
        for ((label, path) in directStatusDirs) {
            val dir = File(path)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (!f.isFile || f.name.startsWith(".")) continue
                val mediaType = WhatsAppBackupPruner.classifyMediaFile(f.name) ?: continue
                if (mediaType != WaMediaType.PHOTO && mediaType != WaMediaType.VIDEO) continue
                val size = f.length()
                if (size <= 0L) continue
                val key = "${f.name.lowercase()}_$size"
                if (!seenKeys.add(key)) continue
                results.add(
                    WhatsAppStatusItem(
                        id = f.absolutePath,
                        name = f.name,
                        sizeBytes = size,
                        lastModifiedMs = f.lastModified(),
                        isVideo = mediaType == WaMediaType.VIDEO,
                        sourceLabel = label,
                        file = f
                    )
                )
            }
        }

        results.sortedByDescending { it.lastModifiedMs }
    }

    /**
     * Handles users selecting `.Statuses` directly OR a parent folder like `Media`, `WhatsApp`,
     * or `Android/media/com.whatsapp`.
     */
    private fun resolveStatusDocuments(root: DocumentFile): List<Pair<String, DocumentFile>> {
        val name = root.name.orEmpty()
        if (name.equals(".Statuses", ignoreCase = true)) {
            return listOf("" to root)
        }
        val found = mutableListOf<Pair<String, DocumentFile>>()
        val directPaths = listOf(
            "" to listOf(".Statuses"),
            "" to listOf("Media", ".Statuses"),
            "WhatsApp" to listOf("WhatsApp", "Media", ".Statuses"),
            "WA Business" to listOf("WhatsApp Business", "Media", ".Statuses"),
            "WhatsApp" to listOf("com.whatsapp", "WhatsApp", "Media", ".Statuses"),
            "WA Business" to listOf("com.whatsapp.w4b", "WhatsApp Business", "Media", ".Statuses")
        )
        for ((label, steps) in directPaths) {
            var cur: DocumentFile? = root
            for (step in steps) {
                cur = runCatching { cur?.findFile(step) }.getOrNull()
                if (cur == null) break
            }
            if (cur != null && cur.isDirectory) {
                found.add(label to cur)
            }
        }
        return if (found.isNotEmpty()) found else listOf("" to root)
    }
}
