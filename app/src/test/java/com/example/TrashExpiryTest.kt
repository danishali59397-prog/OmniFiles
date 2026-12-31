package com.example

import com.example.data.files.TrashExpiryHelper
import com.example.data.model.TrashItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashExpiryTest {

    private fun sampleItem(id: String, deletedAt: Long): TrashItem = TrashItem(
        id = id,
        originalPath = "/storage/emulated/0/Download/$id.txt",
        trashPath = "/data/user/0/com.example/files/trash/$id",
        name = "$id.txt",
        size = 1024L,
        isDirectory = false,
        deletedAt = deletedAt
    )

    @Test
    fun isExpired_handlesBoundaryAndOffsets() {
        val now = 1_700_000_000_000L
        assertTrue(TrashExpiryHelper.isExpired(now - 1L, now))
        assertTrue(TrashExpiryHelper.isExpired(now, now))
        assertFalse(TrashExpiryHelper.isExpired(now + 1L, now))
    }

    @Test
    fun partitionExpired_splitsExpiredBoundaryAndFreshItems() {
        val now = 10_000_000_000L
        val thirtyDays = TrashExpiryHelper.THIRTY_DAYS_MS
        val oldItem = sampleItem("old", now - thirtyDays - 5_000L)
        val exactItem = sampleItem("exact", now - thirtyDays)
        val freshItem = sampleItem("fresh", now - thirtyDays + 5_000L)
        val brandNew = sampleItem("new", now)

        val (expired, keep) = TrashExpiryHelper.partitionExpired(
            listOf(oldItem, exactItem, freshItem, brandNew),
            now
        )

        assertEquals(listOf("old", "exact"), expired.map { it.id })
        assertEquals(listOf("fresh", "new"), keep.map { it.id })
    }

    @Test
    fun partitionExpired_emptyListReturnsEmptyPairs() {
        val (expired, keep) = TrashExpiryHelper.partitionExpired(emptyList(), 1_000_000L)
        assertTrue(expired.isEmpty())
        assertTrue(keep.isEmpty())
    }
}
