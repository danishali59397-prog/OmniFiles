package com.example.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class FileCategory(val label: String) {
    FOLDER("Folder"),
    IMAGE("Images"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    PDF("PDF"),
    DOCUMENT("Documents"),
    CODE("Code"),
    ARCHIVE("Archives"),
    APK("APKs"),
    OTHER("Other")
}

enum class SortOption(val label: String) {
    NAME_ASC("Name A–Z"),
    NAME_DESC("Name Z–A"),
    DATE_DESC("Newest"),
    DATE_ASC("Oldest"),
    SIZE_DESC("Largest"),
    SIZE_ASC("Smallest"),
    TYPE("Type")
}

enum class ViewMode { LIST, COMPACT, GRID }

enum class ListDensity(val label: String) {
    COMFORTABLE("Comfortable"),
    COMPACT("Compact")
}

enum class ConflictAction { ASK, OVERWRITE, SKIP, AUTO_RENAME }

enum class CompressionLevel(val label: String, val zip4jCode: Int) {
    STORE("Store (0%)", 0),
    FAST("Fast", 3),
    NORMAL("Normal", 5),
    ULTRA("Ultra (Max)", 9)
}

@Immutable
data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val extension: String,
    val category: FileCategory,
    val childCount: Int = -1,
    val isHidden: Boolean = false,
    val isSymlink: Boolean = false,
    val isReadable: Boolean = true,
    val isWritable: Boolean = true,
    val archivePath: String? = null, // non-null when browsing inside an archive
    val entryPath: String? = null,   // internal entry path inside the archive
    val safUri: Uri? = null          // non-null when backed by SAF DocumentFile
) {
    val isInsideArchive: Boolean get() = archivePath != null
    val isArchiveFile: Boolean get() = !isDirectory && extension.lowercase() in ARCHIVE_EXTENSIONS
    val isApkBundle: Boolean get() = !isDirectory && extension.lowercase() in APK_EXTENSIONS

    companion object {
        val ARCHIVE_EXTENSIONS = setOf("zip", "jar", "tar", "tgz", "gz", "7z", "bz2", "xz")
        val APK_EXTENSIONS = setOf("apk", "apks", "xapk", "apkm")
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg")
        val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts")
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "wav", "flac", "ogg", "opus", "aac", "amr")
        val PDF_EXTENSIONS = setOf("pdf")
        val CODE_EXTENSIONS = setOf(
            "kt", "kts", "java", "xml", "json", "html", "htm", "css", "js", "jsx", "ts", "tsx",
            "py", "sh", "bash", "yml", "yaml", "toml", "gradle", "properties", "sql", "c", "cpp",
            "h", "hpp", "rs", "go", "swift", "dart", "md", "markdown", "log", "txt", "ini", "conf",
            "csv", "env", "gitignore", "pro"
        )
        val DOC_EXTENSIONS = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "rtf", "epub")

        fun categorize(name: String, isDir: Boolean): FileCategory {
            if (isDir) return FileCategory.FOLDER
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext in IMAGE_EXTENSIONS -> FileCategory.IMAGE
                ext in VIDEO_EXTENSIONS -> FileCategory.VIDEO
                ext in AUDIO_EXTENSIONS -> FileCategory.AUDIO
                ext in PDF_EXTENSIONS -> FileCategory.PDF
                ext in APK_EXTENSIONS -> FileCategory.APK
                ext in ARCHIVE_EXTENSIONS -> FileCategory.ARCHIVE
                ext in CODE_EXTENSIONS -> FileCategory.CODE
                ext in DOC_EXTENSIONS -> FileCategory.DOCUMENT
                else -> FileCategory.OTHER
            }
        }
    }
}

data class BrowserTab(
    val id: String,
    val title: String,
    val path: String,
    val archiveFile: String? = null,
    val archiveInnerPath: String = "",
    val safTreeUri: String? = null,
    val scrollIndex: Int = 0
)

data class Bookmark(
    val name: String,
    val path: String,
    val safUri: String? = null
)

data class TrashItem(
    val id: String,
    val originalPath: String,
    val trashPath: String,
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
    val deletedAt: Long
) {
    val expiresAt: Long get() = deletedAt + 30L * 24L * 60L * 60L * 1000L
    val daysRemaining: Int get() = ((expiresAt - System.currentTimeMillis()) / (24L * 60L * 60L * 1000L)).coerceAtLeast(0).toInt()
}

data class FileOpTask(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val progress: Float = 0f,
    val bytesDone: Long = 0L,
    val totalBytes: Long = 0L,
    val isIndeterminate: Boolean = false,
    val isPaused: Boolean = false,
    val isCancelled: Boolean = false,
    val isDone: Boolean = false,
    val error: String? = null
)

data class StorageVolumeInfo(
    val name: String,
    val path: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean = false
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0) (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class StorageBreakdown(
    val totalUsed: Long = 0L,
    val byCategory: Map<FileCategory, Long> = emptyMap(),
    val largeFiles: List<FileItem> = emptyList(),
    val emptyFolders: List<FileItem> = emptyList(),
    val staleApks: List<FileItem> = emptyList(),
    val isScanning: Boolean = false,
    val scannedCount: Int = 0
)

data class DuplicateGroup(
    val sha256: String,
    val fileSize: Long,
    val files: List<FileItem>
) {
    val wastedBytes: Long get() = fileSize * (files.size - 1).coerceAtLeast(0)
}

data class OrganizerMove(
    val sourcePath: String,
    val targetPath: String,
    val fileName: String,
    val targetFolder: String,
    val size: Long
)

data class OrganizerHistoryBatch(
    val id: String,
    val timestamp: Long,
    val moves: List<Pair<String, String>> // (source, target)
)

enum class RenameMode(val label: String) {
    PREFIX_SUFFIX("Prefix/Suffix"),
    SEQUENTIAL("Sequential"),
    FIND_REPLACE("Find & Replace"),
    CASE("Change Case"),
    EXTENSION("Extension Swap")
}

enum class CaseMode(val label: String) {
    LOWER("lowercase"),
    UPPER("UPPERCASE"),
    TITLE("Title Case"),
    SNAKE("snake_case")
}

data class BatchRenameRule(
    val mode: RenameMode = RenameMode.PREFIX_SUFFIX,
    val prefix: String = "",
    val suffix: String = "",
    val seqBaseName: String = "file",
    val seqStart: Int = 1,
    val seqPadding: Int = 3,
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val caseMode: CaseMode = CaseMode.LOWER,
    val newExtension: String = ""
)

data class RenamePreview(
    val original: FileItem,
    val newName: String,
    val hasConflict: Boolean = false
)

data class ApkMetadata(
    val filePath: String,
    val isSplitBundle: Boolean,
    val bundleEntries: List<String> = emptyList(),
    val obbEntries: List<String> = emptyList(),
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val fileSize: Long,
    val permissions: List<String>,
    val sha256CertFingerprint: String
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val splitPaths: List<String>,
    val totalSize: Long,
    val lastUpdateTime: Long,
    val isSystemApp: Boolean
)

data class VaultEntry(
    val id: String,
    val originalName: String,
    val originalPath: String,
    val category: FileCategory,
    val originalSize: Long,
    val encryptedFileName: String,
    val ivBase64: String,
    val addedAt: Long
)

data class HashReport(
    val md5: String,
    val sha1: String,
    val sha256: String
)

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkName: String,
    val downloadUrl: String,
    val sha256: String,
    val isNewer: Boolean
)

data class SearchFilter(
    val query: String = "",
    val searchInsideFiles: Boolean = false,
    val extensionFilter: String = "",
    val minSizeBytes: Long = 0L,
    val maxAgeDays: Int = 0
)

data class ConflictPrompt(
    val sourceName: String,
    val targetPath: String,
    val sourceSize: Long,
    val targetSize: Long
)

sealed class AppDestination {
    data object Home : AppDestination()
    data object Explorer : AppDestination()
    data object Tools : AppDestination()
    data object Vault : AppDestination()
    data object Settings : AppDestination()
    data object SocialCleaner : AppDestination()
    data object WhatsAppSuite : AppDestination()
    data class CategoryBrowser(val categoryKey: String, val title: String) : AppDestination()
    data class PdfViewer(val filePath: String, val displayName: String, val vaultId: String? = null) : AppDestination()
    data class CodeEditor(val filePath: String, val displayName: String, val archivePath: String? = null, val archiveEntry: String? = null, val vaultId: String? = null) : AppDestination()
    data class HexViewer(val filePath: String, val displayName: String) : AppDestination()
    data class MediaViewer(val filePath: String, val galleryPaths: List<String>, val displayName: String, val vaultId: String? = null) : AppDestination()
    data class ApkInspector(val filePath: String) : AppDestination()
    data class PdfStudio(val initialPaths: List<String> = emptyList()) : AppDestination()
    data class ExifCompressor(val initialPaths: List<String> = emptyList()) : AppDestination()
    data class DiffViewer(val leftPath: String = "", val rightPath: String = "") : AppDestination()
    data class FolderSync(val leftDir: String = "", val rightDir: String = "") : AppDestination()
    data class SqliteViewer(val filePath: String, val displayName: String) : AppDestination()
    data class CsvViewer(val filePath: String, val displayName: String) : AppDestination()
    data class MediaToolkit(val filePath: String = "") : AppDestination()
    data class SplitterShredder(val initialPaths: List<String> = emptyList()) : AppDestination()
    data object AutoPilot : AppDestination()
    data object InstalledApps : AppDestination()
    data object TrashBin : AppDestination()
}

data class PendingClipboard(
    val items: List<FileItem>,
    val isCut: Boolean
)
