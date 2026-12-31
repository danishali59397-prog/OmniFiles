package com.example.data.whatsapp

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Compact, 100% offline SQLite store for captured WhatsApp notifications.
 * Automatically capped at [WhatsAppConstants.MAX_STORED_MESSAGES] (500 rows) for 64GB storage safety.
 */
class WhatsAppMessageStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_MESSAGES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_PACKAGE TEXT NOT NULL,
                $COL_SENDER TEXT NOT NULL,
                $COL_GROUP TEXT NOT NULL DEFAULT '',
                $COL_TEXT TEXT NOT NULL,
                $COL_TIMESTAMP INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_wa_msg_ts ON $TABLE_MESSAGES($COL_TIMESTAMP DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_MESSAGES")
        onCreate(db)
    }

    @Synchronized
    fun insertIfNew(record: WhatsAppMessageRecord): Boolean {
        val db = writableDatabase
        // Fetch most recent 25 rows to deduplicate cleanly without scanning the full table
        val recent = queryMessages(limit = 25)
        if (WhatsAppNotificationFilter.shouldAcceptAndPrune(recent, record) == null) {
            return false
        }
        val values = ContentValues().apply {
            put(COL_PACKAGE, record.packageName)
            put(COL_SENDER, record.sender.trim().ifBlank { "Unknown" })
            put(COL_GROUP, record.chatGroup.trim())
            put(COL_TEXT, record.text.trim())
            put(COL_TIMESTAMP, record.timestampMs)
        }
        val rowId = db.insert(TABLE_MESSAGES, null, values)
        if (rowId == -1L) return false

        // Enforce strict 500-message cap (FIFO prune oldest entries)
        db.execSQL(
            """
            DELETE FROM $TABLE_MESSAGES
            WHERE $COL_ID NOT IN (
                SELECT $COL_ID FROM $TABLE_MESSAGES
                ORDER BY $COL_TIMESTAMP DESC, $COL_ID DESC
                LIMIT ${WhatsAppConstants.MAX_STORED_MESSAGES}
            )
            """.trimIndent()
        )
        bumpRevision()
        return true
    }

    @Synchronized
    fun queryMessages(
        search: String = "",
        limit: Int = WhatsAppConstants.MAX_STORED_MESSAGES
    ): List<WhatsAppMessageRecord> {
        val db = readableDatabase
        val safeLimit = limit.coerceIn(1, WhatsAppConstants.MAX_STORED_MESSAGES)
        val trimmed = search.trim()
        val cursor = if (trimmed.isEmpty()) {
            db.query(
                TABLE_MESSAGES,
                arrayOf(COL_ID, COL_PACKAGE, COL_SENDER, COL_GROUP, COL_TEXT, COL_TIMESTAMP),
                null,
                null,
                null,
                null,
                "$COL_TIMESTAMP DESC, $COL_ID DESC",
                safeLimit.toString()
            )
        } else {
            val like = "%$trimmed%"
            db.query(
                TABLE_MESSAGES,
                arrayOf(COL_ID, COL_PACKAGE, COL_SENDER, COL_GROUP, COL_TEXT, COL_TIMESTAMP),
                "$COL_SENDER LIKE ? OR $COL_GROUP LIKE ? OR $COL_TEXT LIKE ?",
                arrayOf(like, like, like),
                null,
                null,
                "$COL_TIMESTAMP DESC, $COL_ID DESC",
                safeLimit.toString()
            )
        }
        return cursor.use { c ->
            val result = ArrayList<WhatsAppMessageRecord>(c.count)
            while (c.moveToNext()) {
                result.add(
                    WhatsAppMessageRecord(
                        id = c.getLong(0),
                        packageName = c.getString(1),
                        sender = c.getString(2),
                        chatGroup = c.getString(3),
                        text = c.getString(4),
                        timestampMs = c.getLong(5)
                    )
                )
            }
            result
        }
    }

    @Synchronized
    fun deleteById(id: Long) {
        writableDatabase.delete(TABLE_MESSAGES, "$COL_ID = ?", arrayOf(id.toString()))
        bumpRevision()
    }

    @Synchronized
    fun deleteGroup(groupKey: String) {
        writableDatabase.delete(
            TABLE_MESSAGES,
            "$COL_GROUP = ? OR ($COL_GROUP = '' AND $COL_SENDER = ?)",
            arrayOf(groupKey, groupKey)
        )
        bumpRevision()
    }

    @Synchronized
    fun clearAll() {
        writableDatabase.delete(TABLE_MESSAGES, null, null)
        bumpRevision()
    }

    @Synchronized
    fun count(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_MESSAGES", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    companion object {
        private const val DB_NAME = "omnifiles_wa_messages.db"
        private const val DB_VERSION = 1
        private const val TABLE_MESSAGES = "captured_messages"
        private const val COL_ID = "id"
        private const val COL_PACKAGE = "pkg"
        private const val COL_SENDER = "sender"
        private const val COL_GROUP = "chat_group"
        private const val COL_TEXT = "msg_text"
        private const val COL_TIMESTAMP = "ts"

        private val _revision = MutableStateFlow(0)
        val revision: StateFlow<Int> = _revision.asStateFlow()

        private fun bumpRevision() {
            _revision.value = _revision.value + 1
        }
    }
}
