package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.OmniFilesApp
import com.example.R

/**
 * Universal Android 8–17+ safe foreground service for long copy/move/extract/compress/Wi-Fi transfer tasks.
 * Calls ServiceCompat.startForeground synchronously inside both onCreate() and onStartCommand().
 */
class FileOpsService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        promoteForeground("OmniFiles active", "Running background task…", 0, true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_UPDATE
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "OmniFiles active"
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: ""
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
        val indeterminate = intent?.getBooleanExtra(EXTRA_INDETERMINATE, true) ?: true

        promoteForeground(title, subtitle, progress, indeterminate)

        if (action == ACTION_STOP) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground(
        title: String,
        subtitle: String,
        progress: Int,
        indeterminate: Boolean
    ) {
        try {
            val notification = buildNotification(title, subtitle, progress, indeterminate)
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else 0
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        } catch (_: Throwable) {
            // Gracefully handle OEM / background start restrictions without crashing
        }
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        return NotificationCompat.Builder(this, OmniFilesApp.CHANNEL_FILE_OPS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progress.coerceIn(0, 100), indeterminate)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 4109
        const val ACTION_UPDATE = "com.example.action.FILE_OPS_UPDATE"
        const val ACTION_STOP = "com.example.action.FILE_OPS_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_INDETERMINATE = "extra_indeterminate"

        fun updateStatus(
            context: Context,
            title: String,
            subtitle: String,
            progressPercent: Int = 0,
            indeterminate: Boolean = true
        ) {
            try {
                val nm = context.getSystemService(NotificationManager::class.java)
                val notif = NotificationCompat.Builder(context, OmniFilesApp.CHANNEL_FILE_OPS)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(subtitle)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
                    .build()
                nm?.notify(NOTIFICATION_ID, notif)
            } catch (_: Throwable) { }
        }

        fun startTask(context: Context, title: String, subtitle: String) {
            try {
                val intent = Intent(context, FileOpsService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) { }
        }

        fun stopTask(context: Context) {
            try {
                val intent = Intent(context, FileOpsService::class.java).apply { action = ACTION_STOP }
                context.startService(intent)
            } catch (_: Throwable) { }
        }
    }
}
