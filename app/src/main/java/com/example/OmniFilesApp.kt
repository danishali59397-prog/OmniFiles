package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Process
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

class OmniFilesApp : Application() {

    override fun onCreate() {
        super.onCreate()
        installCrashCatcher()
        createNotificationChannels()
        purgeStaleVaultTempFiles()
        startWhatsAppBackupWatcherIfEnabled()
    }

    val waBackupManager: com.example.data.whatsapp.WhatsAppMediaBackupManager by lazy {
        com.example.data.whatsapp.WhatsAppMediaBackupManager(this, com.example.data.preferences.OmniPrefs(this))
    }

    private fun startWhatsAppBackupWatcherIfEnabled() {
        runCatching {
            val prefs = com.example.data.preferences.OmniPrefs(this)
            if (prefs.waAutoBackupEnabled) {
                waBackupManager.startWatching()
            }
        }
    }

    private fun purgeStaleVaultTempFiles() {
        runCatching {
            cacheDir.listFiles { f -> f.name.startsWith("vpdf_") && f.name.endsWith(".pdf") }
                ?.forEach { tf ->
                    runCatching {
                        val len = minOf(tf.length(), 64L * 1024L).toInt()
                        if (len > 0) tf.outputStream().use { it.write(ByteArray(len)) }
                    }
                    tf.delete()
                }
        }
    }

    private fun installCrashCatcher() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val trace = buildString {
                    appendLine("OmniFiles Crash Report")
                    appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(sw.toString())
                }
                val intent = Intent(this, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_STACK_TRACE, trace)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(intent)
                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (_: Throwable) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val fileOpsChannel = NotificationChannel(
                CHANNEL_FILE_OPS,
                getString(R.string.channel_file_ops),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.channel_file_ops_desc)
                setShowBadge(false)
            }
            val omniDropChannel = NotificationChannel(
                CHANNEL_OMNIDROP,
                getString(R.string.channel_omnidrop),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.channel_omnidrop_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(fileOpsChannel)
            nm.createNotificationChannel(omniDropChannel)
        }
    }

    companion object {
        const val CHANNEL_FILE_OPS = "omnifiles_file_ops"
        const val CHANNEL_OMNIDROP = "omnifiles_omnidrop"
    }
}
