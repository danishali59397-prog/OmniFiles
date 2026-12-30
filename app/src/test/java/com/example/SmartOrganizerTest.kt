package com.example

import com.example.data.files.SmartOrganizerRules
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartOrganizerTest {

    private fun file(name: String, isDir: Boolean = false, hidden: Boolean = false) = FileItem(
        path = "/sdcard/Download/$name",
        name = name,
        isDirectory = isDir,
        size = 1024L,
        lastModified = 0L,
        extension = if (isDir) "" else name.substringAfterLast('.', ""),
        category = FileItem.categorize(name, isDir),
        isHidden = hidden
    )

    @Test
    fun targetFolderForFileName_mapsExtensionsCorrectly() {
        assertEquals("APKs", SmartOrganizerRules.targetFolderForFileName("app.xapk"))
        assertEquals("Archives", SmartOrganizerRules.targetFolderForFileName("backup.7z"))
        assertEquals("Documents", SmartOrganizerRules.targetFolderForFileName("invoice.pdf"))
        assertEquals("Images", SmartOrganizerRules.targetFolderForFileName("photo.webp"))
        assertEquals("Videos", SmartOrganizerRules.targetFolderForFileName("clip.mkv"))
        assertEquals("Audio", SmartOrganizerRules.targetFolderForFileName("song.flac"))
        assertNull(SmartOrganizerRules.targetFolderForFileName("unknown.xyz"))
    }

    @Test
    fun buildDryRunPlan_skipsFoldersAndHiddenFiles() {
        val inputs = listOf(
            file("game.apk"),
            file("ExistingFolder", isDir = true),
            file(".secret.jpg", hidden = true),
            file("report.pdf")
        )
        val plan = SmartOrganizerRules.buildDryRunPlan("/sdcard/Download", inputs)
        assertEquals(2, plan.size)
        assertEquals("/sdcard/Download/APKs/game.apk", plan[0].targetPath)
        assertEquals("/sdcard/Download/Documents/report.pdf", plan[1].targetPath)
    }
}
