package com.example.data.files

import com.example.data.model.TrashItem

/**
 * Pure-JVM expiry helper for the 30-day Trash auto-purge rule.
 */
object TrashExpiryHelper {
    const val THIRTY_DAYS_MS: Long = 30L * 24L * 60L * 60L * 1000L

    fun isExpired(expiresAtMs: Long, nowMs: Long): Boolean = expiresAtMs <= nowMs

    /**
     * Splits [items] into `(expired, keep)` based on [nowMs].
     */
    fun partitionExpired(
        items: List<TrashItem>,
        nowMs: Long
    ): Pair<List<TrashItem>, List<TrashItem>> = items.partition { isExpired(it.expiresAt, nowMs) }
}
