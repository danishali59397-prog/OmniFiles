package com.example.data.whatsapp

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Safe Android intent helpers for opening WhatsApp/WA Business, reposting/sharing,
 * pre-hinted SAF status folder picking, and MediaStore gallery saving (64KB streaming).
 */
object WhatsAppIntentHelper {

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun hasWhatsApp(context: Context): Boolean = isPackageInstalled(context, WhatsAppConstants.PKG_WHATSAPP)
    fun hasWhatsAppBusiness(context: Context): Boolean = isPackageInstalled(context, WhatsAppConstants.PKG_WHATSAPP_BUSINESS)

    fun openWhatsApp(context: Context, preferBusiness: Boolean = false): Boolean {
        val candidates = if (preferBusiness) {
            listOf(WhatsAppConstants.PKG_WHATSAPP_BUSINESS, WhatsAppConstants.PKG_WHATSAPP)
        } else {
            listOf(WhatsAppConstants.PKG_WHATSAPP, WhatsAppConstants.PKG_WHATSAPP_BUSINESS)
        }
        for (pkg in candidates) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching { context.startActivity(intent); true }.getOrDefault(false)
            }
        }
        return false
    }

    fun openNotificationListenerSettings(context: Context): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun createStatusFolderPickerIntent(forBusiness: Boolean = false): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val relPath = if (forBusiness) {
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
            } else {
                "Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
            }
            val docId = "primary:$relPath"
            val initialUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                docId
            )
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
        }
        return intent
    }

    fun resolveShareUri(context: Context, file: File?, sourceUri: Uri?): Uri? {
        if (sourceUri != null && sourceUri.scheme == "content") return sourceUri
        if (file != null && file.exists()) {
            return runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
        }
        return sourceUri
    }

    fun shareOrRepost(
        context: Context,
        file: File? = null,
        sourceUri: Uri? = null,
        text: String? = null,
        mimeType: String = if (file != null || sourceUri != null) "*/*" else "text/plain",
        targetWhatsApp: Boolean = false,
        preferBusiness: Boolean = false
    ): Boolean {
        val sendUri = if (file != null || sourceUri != null) resolveShareUri(context, file, sourceUri) else null
        if (sendUri == null && text.isNullOrBlank()) return false

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            if (sendUri != null) {
                putExtra(Intent.EXTRA_STREAM, sendUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (!text.isNullOrBlank()) {
                putExtra(Intent.EXTRA_TEXT, text)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (targetWhatsApp) {
            val pkg = when {
                preferBusiness && hasWhatsAppBusiness(context) -> WhatsAppConstants.PKG_WHATSAPP_BUSINESS
                !preferBusiness && hasWhatsApp(context) -> WhatsAppConstants.PKG_WHATSAPP
                hasWhatsAppBusiness(context) -> WhatsAppConstants.PKG_WHATSAPP_BUSINESS
                hasWhatsApp(context) -> WhatsAppConstants.PKG_WHATSAPP
                else -> null
            }
            if (pkg != null) {
                val targeted = Intent(baseIntent).apply { setPackage(pkg) }
                if (runCatching { context.startActivity(targeted) }.isSuccess) {
                    return true
                }
            }
        }

        // Graceful fallback to Android Share Sheet
        return runCatching {
            val chooser = Intent.createChooser(baseIntent, "Share via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    suspend fun saveMediaToGallery(
        context: Context,
        sourceFile: File?,
        sourceUri: Uri?,
        displayName: String,
        mediaType: WaMediaType,
        subFolderName: String = "OmniFiles Status"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank {
                "omnifiles_${System.currentTimeMillis()}"
            }
            val mimeType = when (mediaType) {
                WaMediaType.PHOTO -> when (cleanName.substringAfterLast('.', "").lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    else -> "image/jpeg"
                }
                WaMediaType.VIDEO -> when (cleanName.substringAfterLast('.', "").lowercase()) {
                    "mkv" -> "video/x-matroska"
                    "webm" -> "video/webm"
                    "3gp" -> "video/3gpp"
                    else -> "video/mp4"
                }
                WaMediaType.VOICE -> when (cleanName.substringAfterLast('.', "").lowercase()) {
                    "mp3" -> "audio/mpeg"
                    "m4a" -> "audio/mp4"
                    "wav" -> "audio/wav"
                    "aac" -> "audio/aac"
                    else -> "audio/ogg"
                }
            }

            val inputStream = when {
                sourceFile != null && sourceFile.exists() -> FileInputStream(sourceFile)
                sourceUri != null -> context.contentResolver.openInputStream(sourceUri)
                else -> null
            } ?: error("Source file could not be opened")

            inputStream.use { input ->
                val buf = ByteArray(WhatsAppConstants.STREAM_BUFFER_BYTES)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val (collection, baseDir) = when (mediaType) {
                        WaMediaType.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
                        WaMediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
                        WaMediaType.VOICE -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MUSIC
                    }
                    val relPath = "$baseDir/$subFolderName"
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val outUri = resolver.insert(collection, values) ?: error("Could not create MediaStore entry")
                    try {
                        resolver.openOutputStream(outUri)?.use { out ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                            out.flush()
                        } ?: error("Could not open output stream")
                        values.clear()
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        resolver.update(outUri, values, null, null)
                    } catch (t: Throwable) {
                        resolver.delete(outUri, null, null)
                        throw t
                    }
                    relPath
                } else {
                    val baseDir = when (mediaType) {
                        WaMediaType.PHOTO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                        WaMediaType.VIDEO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                        WaMediaType.VOICE -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                    }
                    val targetDir = File(baseDir, subFolderName).apply { mkdirs() }
                    val target = uniqueFile(targetDir, cleanName)
                    FileOutputStream(target).use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                        out.flush()
                    }
                    android.media.MediaScannerConnection.scanFile(
                        context, arrayOf(target.absolutePath), arrayOf(mimeType), null
                    )
                    targetDir.name
                }
            }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists()) {
            f = File(dir, "${stem}_$i$ext")
            i++
        }
        return f
    }
}
