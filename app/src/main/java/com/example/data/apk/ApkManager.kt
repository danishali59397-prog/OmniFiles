package com.example.data.apk

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import com.example.data.model.ApkMetadata
import com.example.data.model.InstalledAppInfo
import com.example.utils.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "Package installed successfully", Toast.LENGTH_SHORT).show()
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install failed ($status)"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }
}

class ApkManager(private val context: Context) {

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    @Suppress("DEPRECATION")
    suspend fun inspectApkOrBundle(filePath: String): Result<ApkMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            if (!file.exists()) error("File not found")
            val ext = file.extension.lowercase()
            val isBundle = ext in setOf("apks", "xapk", "apkm")

            if (isBundle) {
                val zip = ZipFile(file)
                val apkEntries = zip.fileHeaders.filter { !it.isDirectory && it.fileName.lowercase().endsWith(".apk") }
                val obbEntries = zip.fileHeaders.filter { !it.isDirectory && it.fileName.lowercase().endsWith(".obb") }
                val baseHeader = apkEntries.firstOrNull { it.fileName.contains("base", true) }
                    ?: apkEntries.maxByOrNull { it.uncompressedSize }

                var parsedMeta: ApkMetadata? = null
                if (baseHeader != null) {
                    val tempDir = File(context.cacheDir, "apk_inspect").apply { mkdirs() }
                    val tempApk = File(tempDir, "inspect_base.apk")
                    tempApk.delete()
                    zip.extractFile(baseHeader, tempDir.absolutePath, tempApk.name)
                    parsedMeta = inspectSingleApk(tempApk.absolutePath)
                    tempApk.delete()
                }
                ApkMetadata(
                    filePath = filePath,
                    isSplitBundle = true,
                    bundleEntries = apkEntries.map { it.fileName },
                    obbEntries = obbEntries.map { it.fileName },
                    appName = parsedMeta?.appName ?: file.nameWithoutExtension,
                    packageName = parsedMeta?.packageName ?: "Split Bundle (${apkEntries.size} APKs)",
                    versionName = parsedMeta?.versionName ?: "—",
                    versionCode = parsedMeta?.versionCode ?: 0L,
                    minSdk = parsedMeta?.minSdk ?: 0,
                    targetSdk = parsedMeta?.targetSdk ?: 0,
                    fileSize = file.length(),
                    permissions = parsedMeta?.permissions ?: emptyList(),
                    sha256CertFingerprint = parsedMeta?.sha256CertFingerprint ?: "Unavailable"
                )
            } else {
                inspectSingleApk(filePath)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun inspectSingleApk(apkPath: String): ApkMetadata {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES

        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkPath, flags)
        } ?: error("Invalid or corrupted APK file")

        val appInfo = pkgInfo.applicationInfo
        appInfo?.sourceDir = apkPath
        appInfo?.publicSourceDir = apkPath
        val appName = appInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkgInfo.packageName
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode else pkgInfo.versionCode.toLong()
        val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        val fingerprint = sigBytes?.let { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString(":") { "%02X".format(it) }
        } ?: "Unsigned / Unavailable"

        return ApkMetadata(
            filePath = apkPath,
            isSplitBundle = false,
            appName = appName,
            packageName = pkgInfo.packageName,
            versionName = pkgInfo.versionName ?: "—",
            versionCode = versionCode,
            minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo?.minSdkVersion ?: 0 else 0,
            targetSdk = appInfo?.targetSdkVersion ?: 0,
            fileSize = File(apkPath).length(),
            permissions = pkgInfo.requestedPermissions?.toList() ?: emptyList(),
            sha256CertFingerprint = fingerprint
        )
    }

    suspend fun installPackageOrBundle(
        filePath: String,
        extractObb: Boolean = true,
        onStatus: (String) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            val ext = file.extension.lowercase()
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)

            try {
                if (ext in setOf("apks", "xapk", "apkm")) {
                    onStatus("Reading split bundle…")
                    val zip = ZipFile(file)
                    val apks = zip.fileHeaders.filter { !it.isDirectory && it.fileName.lowercase().endsWith(".apk") }
                    if (apks.isEmpty()) error("No APKs found inside bundle")

                    apks.forEachIndexed { idx, header ->
                        onStatus("Streaming split ${idx + 1}/${apks.size}: ${header.fileName.substringAfterLast('/')}")
                        val safeName = "split_${idx}_${header.fileName.substringAfterLast('/')}"
                        zip.getInputStream(header).use { input ->
                            session.openWrite(safeName, 0, header.uncompressedSize.coerceAtLeast(-1L)).use { out ->
                                input.copyTo(out, 64 * 1024)
                                session.fsync(out)
                            }
                        }
                    }

                    if (extractObb) {
                        val obbBase = File(Environment.getExternalStorageDirectory(), "Android/obb")
                        val obbs = zip.fileHeaders.filter { !it.isDirectory && it.fileName.lowercase().endsWith(".obb") }
                        obbs.forEach { obb ->
                            onStatus("Extracting OBB: ${obb.fileName.substringAfterLast('/')}")
                            val rel = obb.fileName.substringAfter("Android/obb/", "")
                            if (rel.isNotEmpty()) {
                                val target = runCatching {
                                    com.example.data.files.ArchiveHelper.safeResolveTarget(obbBase, rel)
                                }.getOrNull()
                                if (target != null) {
                                    target.parentFile?.mkdirs()
                                    runCatching {
                                        zip.getInputStream(obb).use { input ->
                                            FileOutputStream(target).use { out -> input.copyTo(out, 64 * 1024) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    onStatus("Preparing APK session…")
                    FileInputStream(file).use { input ->
                        session.openWrite(file.name, 0, file.length()).use { out ->
                            input.copyTo(out, 64 * 1024)
                            session.fsync(out)
                        }
                    }
                }

                val callbackIntent = Intent(context, InstallResultReceiver::class.java)
                val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(context, sessionId, callbackIntent, piFlags)
                session.commit(pi.intentSender)
                onStatus("Waiting for system confirmation…")
            } catch (e: Throwable) {
                session.abandon()
                throw e
            } finally {
                session.close()
            }
        }
    }

    @Suppress("DEPRECATION")
    suspend fun listInstalledApps(includeSystem: Boolean): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getInstalledPackages(0)
            }
            packages.mapNotNull { pkg ->
                val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystem && isSystem) return@mapNotNull null
                val apkFile = File(appInfo.sourceDir)
                val splits = appInfo.splitSourceDirs?.toList() ?: emptyList()
                val totalSize = apkFile.length() + splits.sumOf { File(it).length() }
                InstalledAppInfo(
                    appName = pm.getApplicationLabel(appInfo).toString(),
                    packageName = pkg.packageName,
                    versionName = pkg.versionName ?: "—",
                    versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode else pkg.versionCode.toLong(),
                    apkPath = appInfo.sourceDir,
                    splitPaths = splits,
                    totalSize = totalSize,
                    lastUpdateTime = pkg.lastUpdateTime,
                    isSystemApp = isSystem
                )
            }.sortedBy { it.appName.lowercase() }
        }

    suspend fun backupApps(apps: List<InstalledAppInfo>): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val backupDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OmniFiles APKs"
            ).apply { mkdirs() }
            val buf = ByteArray(64 * 1024)
            apps.forEach { app ->
                val safeName = FormatUtils.sanitizeFileName("${app.appName}_v${app.versionName}")
                if (app.splitPaths.isEmpty()) {
                    val dst = File(backupDir, "$safeName.apk")
                    FileInputStream(File(app.apkPath)).use { input ->
                        FileOutputStream(dst).use { out ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                            out.flush()
                        }
                    }
                } else {
                    val dst = File(backupDir, "$safeName.apks")
                    val zip = ZipFile(dst)
                    zip.addFile(File(app.apkPath))
                    app.splitPaths.forEach { split ->
                        val sf = File(split)
                        if (sf.exists()) zip.addFile(sf)
                    }
                }
            }
            backupDir.absolutePath
        }
    }

    suspend fun shareAppApk(app: InstalledAppInfo): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
            val safeName = FormatUtils.sanitizeFileName("${app.appName}_v${app.versionName}")
            val outFile = if (app.splitPaths.isEmpty()) {
                val dst = File(cacheDir, "$safeName.apk")
                val buf = ByteArray(64 * 1024)
                FileInputStream(File(app.apkPath)).use { input ->
                    FileOutputStream(dst).use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                        out.flush()
                    }
                }
                dst
            } else {
                val dst = File(cacheDir, "$safeName.apks")
                dst.delete()
                val zip = ZipFile(dst)
                zip.addFile(File(app.apkPath))
                app.splitPaths.forEach { split ->
                    val sf = File(split)
                    if (sf.exists()) zip.addFile(sf)
                }
                dst
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = if (app.splitPaths.isEmpty()) "application/vnd.android.package-archive" else "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Share ${app.appName} APK").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun launchApp(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
