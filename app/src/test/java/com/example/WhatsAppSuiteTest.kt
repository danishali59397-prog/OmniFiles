package com.example

import com.example.data.whatsapp.MediaBackupFileMeta
import com.example.data.whatsapp.WaMediaType
import com.example.data.whatsapp.WhatsAppBackupPruner
import com.example.data.whatsapp.WhatsAppConstants
import com.example.data.whatsapp.WhatsAppMessageRecord
import com.example.data.whatsapp.WhatsAppNotificationFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppSuiteTest {

    @Test
    fun allowedPackages_onlyWhatsAppAndBusiness() {
        assertTrue(WhatsAppNotificationFilter.isAllowedPackage("com.whatsapp"))
        assertTrue(WhatsAppNotificationFilter.isAllowedPackage("com.whatsapp.w4b"))
        assertFalse(WhatsAppNotificationFilter.isAllowedPackage("com.org.telegram"))
        assertFalse(WhatsAppNotificationFilter.isAllowedPackage(null))
    }

    @Test
    fun summaryAndSystemNotifications_areFilteredOut() {
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "WhatsApp",
                text = "Checking for new messages",
                isOngoing = false,
                isGroupSummary = false,
                isCallCategory = false
            )
        )
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "WhatsApp",
                text = "5 messages from 3 chats",
                isOngoing = false,
                isGroupSummary = false,
                isCallCategory = false
            )
        )
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "WhatsApp Business",
                text = "2 new messages",
                isOngoing = false,
                isGroupSummary = false,
                isCallCategory = false
            )
        )
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "Ali",
                text = "Ongoing voice call",
                isOngoing = true,
                isGroupSummary = false,
                isCallCategory = true
            )
        )
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "Ali",
                text = "Hello",
                isOngoing = false,
                isGroupSummary = true,
                isCallCategory = false
            )
        )
        assertTrue(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "WhatsApp Web",
                text = "WhatsApp Web is currently active",
                isOngoing = false,
                isGroupSummary = false,
                isCallCategory = false
            )
        )
        assertFalse(
            WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = "Ali",
                text = "Are we still meeting at 6pm?",
                isOngoing = false,
                isGroupSummary = false,
                isCallCategory = false
            )
        )
    }

    @Test
    fun deduplication_rejectsIdenticalConsecutiveMessages() {
        val base = WhatsAppMessageRecord(
            packageName = WhatsAppConstants.PKG_WHATSAPP,
            sender = "Ali",
            chatGroup = "",
            text = "See you soon!",
            timestampMs = 10_000L
        )
        val accepted = WhatsAppNotificationFilter.shouldAcceptAndPrune(emptyList(), base)
        assertNotNull(accepted)
        assertEquals(1, accepted!!.size)

        // Exact duplicate within duplicate window
        val dup = base.copy(timestampMs = 15_000L)
        assertNull(WhatsAppNotificationFilter.shouldAcceptAndPrune(accepted, dup))

        // Different message from same sender is accepted
        val nextMsg = base.copy(text = "I'm outside", timestampMs = 16_000L)
        val updated = WhatsAppNotificationFilter.shouldAcceptAndPrune(accepted, nextMsg)
        assertNotNull(updated)
        assertEquals(2, updated!!.size)
        assertEquals("I'm outside", updated.first().text)
    }

    @Test
    fun messageCap_prunesOldestBeyondMaxCount() {
        val existing = (1..500).map { i ->
            WhatsAppMessageRecord(
                id = i.toLong(),
                packageName = WhatsAppConstants.PKG_WHATSAPP,
                sender = "User$i",
                text = "Message $i",
                timestampMs = i * 1_000L
            )
        }.sortedByDescending { it.timestampMs }

        val incoming = WhatsAppMessageRecord(
            packageName = WhatsAppConstants.PKG_WHATSAPP,
            sender = "NewUser",
            text = "Latest message",
            timestampMs = 501_000L
        )
        val result = WhatsAppNotificationFilter.shouldAcceptAndPrune(existing, incoming, maxCount = 500)
        assertNotNull(result)
        assertEquals(500, result!!.size)
        assertEquals("Latest message", result.first().text)
        assertEquals(2_000L, result.last().timestampMs) // oldest (1_000L) was pruned
    }

    @Test
    fun parseSenderAndGroup_handlesGroupAndDirectTitles() {
        val (grp1, snd1) = WhatsAppNotificationFilter.parseSenderAndGroup("Family: Sara", "Family")
        assertEquals("Family", grp1)
        assertEquals("Sara", snd1)

        val (grp2, snd2) = WhatsAppNotificationFilter.parseSenderAndGroup("Dev Team: Omar", null)
        assertEquals("Dev Team", grp2)
        assertEquals("Omar", snd2)

        val (grp3, snd3) = WhatsAppNotificationFilter.parseSenderAndGroup("Danish", null)
        assertEquals("", grp3)
        assertEquals("Danish", snd3)
    }

    @Test
    fun fifoBackupPruner_deletesOldestFilesUntilWithinCap() {
        val files = listOf(
            MediaBackupFileMeta("/b/new.jpg", sizeBytes = 40L, modifiedMs = 300L),
            MediaBackupFileMeta("/b/old1.jpg", sizeBytes = 35L, modifiedMs = 100L),
            MediaBackupFileMeta("/b/mid.mp4", sizeBytes = 50L, modifiedMs = 200L)
        )
        // Total = 125, cap = 90 -> delete old1 (35) leaves 90 (<= 90)
        val toDelete1 = WhatsAppBackupPruner.computeFilesToDeleteForCap(files, maxBytes = 90L)
        assertEquals(listOf("/b/old1.jpg"), toDelete1.map { it.path })

        // Total = 125, cap = 50 -> delete old1 (35) then mid (50) leaves 40 (<= 50)
        val toDelete2 = WhatsAppBackupPruner.computeFilesToDeleteForCap(files, maxBytes = 50L)
        assertEquals(listOf("/b/old1.jpg", "/b/mid.mp4"), toDelete2.map { it.path })

        // Already under cap -> delete nothing
        val toDeleteNone = WhatsAppBackupPruner.computeFilesToDeleteForCap(files, maxBytes = 200L)
        assertTrue(toDeleteNone.isEmpty())
    }

    @Test
    fun shouldSkipMediaPath_respectsSentNoMediaAndTypes() {
        assertTrue(WhatsAppBackupPruner.shouldSkipMediaPath("/.nomedia", includeSent = true))
        assertTrue(WhatsAppBackupPruner.shouldSkipMediaPath("/.Statuses/a.jpg", includeSent = true))
        assertTrue(WhatsAppBackupPruner.shouldSkipMediaPath("/Private/secret.jpg", includeSent = true))
        assertTrue(WhatsAppBackupPruner.shouldSkipMediaPath("/Sent/IMG-1.jpg", includeSent = false))
        assertFalse(WhatsAppBackupPruner.shouldSkipMediaPath("/Sent/IMG-1.jpg", includeSent = true))
        assertTrue(WhatsAppBackupPruner.shouldSkipMediaPath("/notes.txt", includeSent = true))
        assertFalse(WhatsAppBackupPruner.shouldSkipMediaPath("/202652/PTT-001.opus", includeSent = false))

        assertEquals(WaMediaType.PHOTO, WhatsAppBackupPruner.classifyMediaFile("IMG_01.WEBP"))
        assertEquals(WaMediaType.VIDEO, WhatsAppBackupPruner.classifyMediaFile("VID_02.mp4"))
        assertEquals(WaMediaType.VOICE, WhatsAppBackupPruner.classifyMediaFile("PTT_03.opus"))
        assertNull(WhatsAppBackupPruner.classifyMediaFile("doc.pdf"))
    }

    @Test
    fun timestampFormatting_includesDateAnd12HourTime() {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(2026, java.util.Calendar.DECEMBER, 31, 17, 40, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val utc = java.util.TimeZone.getTimeZone("UTC")
        assertEquals(
            "Dec 31 • 5:40 PM",
            com.example.data.whatsapp.WhatsAppTimeFormatter.formatMessageTimestamp(cal.timeInMillis, timeZone = utc)
        )
        assertEquals(
            "Dec 31, 5:40 PM",
            com.example.data.whatsapp.WhatsAppTimeFormatter.formatHeaderTimestamp(cal.timeInMillis, timeZone = utc)
        )
        assertEquals("12.5 MB", com.example.data.whatsapp.WhatsAppTimeFormatter.formatMbCompact((12.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun zeroDuplicate_sizePlusQuickHashDetectsIdenticalFiles() {
        val tmpDir = kotlin.io.path.createTempDirectory("wa_dedup_test").toFile()
        try {
            val a = java.io.File(tmpDir, "a.jpg").apply { writeBytes(ByteArray(4096) { (it % 251).toByte() }) }
            val b = java.io.File(tmpDir, "b.jpg").apply { writeBytes(ByteArray(4096) { (it % 251).toByte() }) }
            val c = java.io.File(tmpDir, "c.jpg").apply { writeBytes(ByteArray(4096) { ((it + 1) % 251).toByte() }) }
            val d = java.io.File(tmpDir, "d.jpg").apply { writeBytes(ByteArray(4097) { (it % 251).toByte() }) }

            val keyA = com.example.data.whatsapp.MediaDedupKey(a.length(), com.example.data.whatsapp.WhatsAppMediaDedup.computeQuickHash(a))
            val keyB = com.example.data.whatsapp.MediaDedupKey(b.length(), com.example.data.whatsapp.WhatsAppMediaDedup.computeQuickHash(b))
            val keyC = com.example.data.whatsapp.MediaDedupKey(c.length(), com.example.data.whatsapp.WhatsAppMediaDedup.computeQuickHash(c))
            val keyD = com.example.data.whatsapp.MediaDedupKey(d.length(), com.example.data.whatsapp.WhatsAppMediaDedup.computeQuickHash(d))

            assertTrue(com.example.data.whatsapp.WhatsAppMediaDedup.isDuplicate(keyB, listOf(keyA)))
            assertFalse(com.example.data.whatsapp.WhatsAppMediaDedup.isDuplicate(keyC, listOf(keyA)))
            assertFalse(com.example.data.whatsapp.WhatsAppMediaDedup.isDuplicate(keyD, listOf(keyA)))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun fiftyMbFifoCap_andSevenDayRedundantPruning() {
        assertEquals(listOf(50, 100, 250), WhatsAppConstants.STORAGE_CAP_OPTIONS_MB)
        assertEquals(50, WhatsAppConstants.DEFAULT_BACKUP_CAP_MB)

        val mb = 1024L * 1024L
        val files = listOf(
            MediaBackupFileMeta("/b/oldest.jpg", sizeBytes = 20L * mb, modifiedMs = 1_000L),
            MediaBackupFileMeta("/b/mid.opus", sizeBytes = 25L * mb, modifiedMs = 2_000L),
            MediaBackupFileMeta("/b/newest.jpg", sizeBytes = 20L * mb, modifiedMs = 3_000L)
        )
        // Total = 65 MB, 50 MB cap -> delete oldest (20 MB) leaves 45 MB (<= 50 MB)
        val deleted = WhatsAppBackupPruner.computeFilesToDeleteForCap(files, maxBytes = 50L * mb)
        assertEquals(listOf("/b/oldest.jpg"), deleted.map { it.path })

        val now = 20L * 86_400_000L
        val sevenDays = WhatsAppConstants.REDUNDANT_CACHE_MAX_AGE_MS
        val cacheItems = listOf(
            MediaBackupFileMeta("/b/redundant_old.jpg", 100L, modifiedMs = now - sevenDays - 1_000L, originalStillExists = true),
            MediaBackupFileMeta("/b/deleted_old.jpg", 100L, modifiedMs = now - sevenDays - 1_000L, originalStillExists = false),
            MediaBackupFileMeta("/b/redundant_fresh.jpg", 100L, modifiedMs = now - 86_400_000L, originalStillExists = true)
        )
        val pruned = WhatsAppBackupPruner.computeRedundantCopiesToPrune(cacheItems, nowMs = now)
        assertEquals(listOf("/b/redundant_old.jpg"), pruned.map { it.path })
    }

    @Test
    fun mediaMatcher_detectsNotificationHintsAndClosestFile() {
        assertEquals(WaMediaType.PHOTO, com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("📷 Sent a photo"))
        assertEquals(WaMediaType.PHOTO, com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("Sent 3 photos"))
        assertEquals(WaMediaType.VIDEO, com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("Sent a video"))
        assertEquals(WaMediaType.VOICE, com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("🎤 Voice message (0:14)"))
        assertEquals(WaMediaType.VOICE, com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("Audio"))
        assertNull(com.example.data.whatsapp.WhatsAppMediaMatcher.detectMediaHint("See you tomorrow!"))

        val msg = WhatsAppMessageRecord(
            packageName = WhatsAppConstants.PKG_WHATSAPP,
            sender = "Ali",
            text = "Voice message (0:12)",
            timestampMs = 1_000_000L
        )
        val candidates = listOf(
            com.example.data.whatsapp.MediaMatchCandidate("wrong_type", WaMediaType.PHOTO, 1_000_500L),
            com.example.data.whatsapp.MediaMatchCandidate("voice_close", WaMediaType.VOICE, 1_015_000L),
            com.example.data.whatsapp.MediaMatchCandidate("voice_far", WaMediaType.VOICE, 5_000_000L)
        )
        assertEquals("voice_close", com.example.data.whatsapp.WhatsAppMediaMatcher.findBestMatchId(msg, candidates))
    }
}
