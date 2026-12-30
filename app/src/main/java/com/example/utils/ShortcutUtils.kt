package com.example.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import java.io.File

object ShortcutUtils {
    const val ACTION_OPEN_FOLDER = "com.example.omnifiles.OPEN_FOLDER"
    const val EXTRA_FOLDER_PATH = "extra_folder_path"

    fun pinFolderToHomeScreen(context: Context, folderPath: String, displayName: String): Result<Unit> {
        return runCatching {
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
                error("Launcher does not support pinned shortcuts")
            }
            val safeName = displayName.ifBlank { File(folderPath).name.ifBlank { "Folder" } }.take(24)
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_FOLDER
                putExtra(EXTRA_FOLDER_PATH, folderPath)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val shortcut = ShortcutInfoCompat.Builder(context, "folder_${folderPath.hashCode()}")
                .setShortLabel(safeName)
                .setLongLabel("Open $safeName")
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(launchIntent)
                .build()
            val ok = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            if (!ok) error("Could not request shortcut pin")
        }
    }
}
