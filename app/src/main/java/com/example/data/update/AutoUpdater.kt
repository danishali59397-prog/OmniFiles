package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.model.UpdateInfo
import com.example.data.preferences.OmniPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Pure-JVM update verification logic (unit-tested).
 */
object UpdateVerifier {
    fun isTrustedDownloadUrl(url: String, repo: String): Boolean {
        val cleanRepo = repo.trim().trim('/')
        if (cleanRepo.isEmpty() || !cleanRepo.matches(Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$"))) {
            return false
        }
        val requiredPrefix = "https://github.com/$cleanRepo/releases/"
        return url.startsWith(requiredPrefix) && !url.contains("..")
    }

    fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            var r: Int
            while (input.read(buf).also { r = it } != -1) {
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifySha256(expectedHex: String, actualHex: String): Boolean {
        val expected = expectedHex.trim().lowercase()
        val actual = actualHex.trim().lowercase()
        if (expected.length != 64 || actual.length != 64) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
    }

    fun verifyCertFingerprint(installedFp: String?, candidateFp: String?): Boolean {
        if (installedFp.isNullOrBlank() || candidateFp.isNullOrBlank()) return false
        val a = installedFp.trim().lowercase().replace(":", "")
        val b = candidateFp.trim().lowercase().replace(":", "")
        if (a.length < 32 || b.length < 32) return false
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8)
        )
    }
}

class AutoUpdater(
    private val context: Context,
    private val prefs: OmniPrefs
) {
    fun currentRepo(): String = prefs.githubRepoOverride.ifBlank { BuildConfig.GITHUB_REPO }

    suspend fun checkForUpdate(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = currentRepo()
            if (repo.isBlank()) return@runCatching null
            val urlStr = "https://github.com/$repo/releases/download/latest/version.json"
            if (!UpdateVerifier.isTrustedDownloadUrl(urlStr, repo)) error("Invalid GitHub repository format")
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
            }
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode} checking $repo")
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val json = JSONObject(body)
            val remoteCode = json.getInt("versionCode")
            val remoteName = json.optString("versionName", "1.0.$remoteCode")
            val apkName = File(json.optString("apkName", "OmniFiles.apk")).name
            val sha256 = json.optString("sha256", "").trim().lowercase()
            val downloadUrl = "https://github.com/$repo/releases/download/latest/$apkName"
            if (!UpdateVerifier.isTrustedDownloadUrl(downloadUrl, repo)) error("Untrusted release URL")
            UpdateInfo(
                versionCode = remoteCode,
                versionName = remoteName,
                apkName = apkName,
                downloadUrl = downloadUrl,
                sha256 = sha256,
                isNewer = remoteCode > BuildConfig.VERSION_CODE
            )
        }
    }

    suspend fun downloadUpdate(
        info: UpdateInfo,
        onProgress: (Float, Long, Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val repo = currentRepo()
            // Check 1: strict HTTPS GitHub release URL check
            if (!UpdateVerifier.isTrustedDownloadUrl(info.downloadUrl, repo)) {
                error("Rejected untrusted update URL")
            }
            if (info.sha256.length != 64) {
                error("Update metadata is missing a valid SHA-256 checksum")
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, File(info.apkName).name)
            if (outFile.exists()) outFile.delete()

            val conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode != 200) error("Download failed: HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.coerceAtLeast(-1L)
                var done = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { out ->
                        val buf = ByteArray(32 * 1024)
                        var r: Int
                        while (input.read(buf).also { r = it } != -1) {
                            out.write(buf, 0, r)
                            done += r
                            val frac = if (total > 0) done.toFloat() / total else 0f
                            onProgress(frac, done, total)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            // Check 2: SHA-256 checksum verification
            val actualHash = UpdateVerifier.computeSha256(outFile)
            if (!UpdateVerifier.verifySha256(info.sha256, actualHash)) {
                outFile.delete()
                error("Update APK SHA-256 mismatch — download rejected")
            }

            // Check 3: Signing certificate fingerprint match with installed app
            val installedFp = getInstalledCertFingerprint()
            val candidateFp = getArchiveCertFingerprint(outFile.absolutePath)
            if (!UpdateVerifier.verifyCertFingerprint(installedFp, candidateFp)) {
                outFile.delete()
                error("Update APK signing certificate mismatch — download rejected")
            }

            outFile
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledCertFingerprint(): String? {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else PackageManager.GET_SIGNATURES
            val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(context.packageName, flags)
            }
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pkg.signatures?.firstOrNull()?.toByteArray()
            } ?: return null
            MessageDigest.getInstance("SHA-256").digest(sigBytes).joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getArchiveCertFingerprint(apkPath: String): String? {
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else PackageManager.GET_SIGNATURES
            val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, flags)
            } ?: return null
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pkg.signatures?.firstOrNull()?.toByteArray()
            } ?: return null
            MessageDigest.getInstance("SHA-256").digest(sigBytes).joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    fun launchApkInstaller(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
