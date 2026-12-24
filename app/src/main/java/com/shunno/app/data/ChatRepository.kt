package com.shunno.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import java.util.UUID

class ChatRepository(context: Context) {
    internal val helper = ChatDatabase(context.applicationContext)

    private fun readConversation(cursor: Cursor): Conversation = Conversation(
        id = cursor.getLong(0),
        title = cursor.getString(1),
        updatedAt = cursor.getLong(2),
        remoteId = if (cursor.isNull(3)) null else cursor.getString(3),
        pending = cursor.getInt(4) != 0
    )

    fun getConversations(userId: String): List<Conversation> {
        val result = ArrayList<Conversation>()
        helper.readableDatabase.rawQuery(
            "SELECT id, title, updated_at, remote_id, pending FROM conversations " +
                "WHERE user_id = ? ORDER BY updated_at DESC",
            arrayOf(userId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readConversation(cursor))
            }
        }
        return result
    }

    fun createConversation(userId: String, title: String): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("user_id", userId)
            put("title", title)
            put("created_at", now)
            put("updated_at", now)
            put("remote_id", UUID.randomUUID().toString())
            put("pending", 1)
        }
        return helper.writableDatabase.insertOrThrow("conversations", null, values)
    }

    fun getConversation(id: Long, userId: String): Conversation? {
        helper.readableDatabase.rawQuery(
            "SELECT id, title, updated_at, remote_id, pending FROM conversations " +
                "WHERE id = ? AND user_id = ?",
            arrayOf(id.toString(), userId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return readConversation(cursor)
            }
        }
        return null
    }

    fun getMessages(conversationId: Long, userId: String): List<Message> {
        val result = ArrayList<Message>()
        helper.readableDatabase.rawQuery(
            "SELECT m.id, m.conversation_id, m.role, m.content, m.created_at, m.used_search " +
                "FROM messages m INNER JOIN conversations c ON c.id = m.conversation_id " +
                "WHERE m.conversation_id = ? AND c.user_id = ? ORDER BY m.id ASC",
            arrayOf(conversationId.toString(), userId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Message(
                        id = cursor.getLong(0),
                        conversationId = cursor.getLong(1),
                        role = cursor.getString(2),
                        content = cursor.getString(3),
                        createdAt = cursor.getLong(4),
                        usedSearch = cursor.getInt(5) != 0
                    )
                )
            }
        }
        return result
    }

    fun getRecentHistory(conversationId: Long, userId: String, limit: Int): List<HistoryItem> {
        val result = ArrayList<HistoryItem>()
        helper.readableDatabase.rawQuery(
            "SELECT m.role, m.content FROM messages m " +
                "INNER JOIN conversations c ON c.id = m.conversation_id " +
                "WHERE m.conversation_id = ? AND c.user_id = ? " +
                "ORDER BY m.id DESC LIMIT ?",
            arrayOf(conversationId.toString(), userId, limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(HistoryItem(role = cursor.getString(0), content = cursor.getString(1)))
            }
        }
        result.reverse()
        return result
    }

    fun addMessage(
        conversationId: Long,
        userId: String,
        role: String,
        content: String,
        usedSearch: Boolean = false
    ): Long {
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("conversation_id", conversationId)
                put("role", role)
                put("content", content)
                put("created_at", now)
                put("used_search", if (usedSearch) 1 else 0)
            }
            val messageId = db.insertOrThrow("messages", null, values)

            val updated = ContentValues().apply {
                put("updated_at", now)
                put("pending", 1)
            }
            val count = db.update(
                "conversations",
                updated,
                "id = ? AND user_id = ?",
                arrayOf(conversationId.toString(), userId)
            )
            if (count == 0) {
                throw IllegalStateException("Conversation not found.")
            }

            db.setTransactionSuccessful()
            return messageId
        } finally {
            db.endTransaction()
        }
    }

    fun deleteConversation(conversationId: Long, userId: String): Boolean {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "messages",
                "conversation_id = ? AND conversation_id IN " +
                    "(SELECT id FROM conversations WHERE id = ? AND user_id = ?)",
                arrayOf(conversationId.toString(), conversationId.toString(), userId)
            )
            val removed = db.delete(
                "conversations",
                "id = ? AND user_id = ?",
                arrayOf(conversationId.toString(), userId)
            )
            db.setTransactionSuccessful()
            return removed > 0
        } finally {
            db.endTransaction()
        }
    }

    fun deleteAllConversations(userId: String): Int {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "messages",
                "conversation_id IN (SELECT id FROM conversations WHERE user_id = ?)",
                arrayOf(userId)
            )
            val removed = db.delete("conversations", "user_id = ?", arrayOf(userId))
            db.setTransactionSuccessful()
            return removed
        } finally {
            db.endTransaction()
        }
    }

    fun titleFromMessage(text: String): String {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        return if (clean.length <= 40) clean else clean.substring(0, 40).trimEnd() + "..."
    }

    fun getRemoteIds(userId: String): List<String> {
        val result = ArrayList<String>()
        helper.readableDatabase.rawQuery(
            "SELECT remote_id FROM conversations WHERE user_id = ? " +
                "AND remote_id IS NOT NULL AND remote_id <> ''",
            arrayOf(userId)
        ).use { cursor -> while (cursor.moveToNext()) result.add(cursor.getString(0)) }
        return result
    }

    fun getRemoteId(conversationId: Long, userId: String): String? {
        helper.readableDatabase.rawQuery(
            "SELECT remote_id FROM conversations WHERE id = ? AND user_id = ?",
            arrayOf(conversationId.toString(), userId)
        ).use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0)?.takeIf { it.isNotBlank() }
            }
        }
        return null
    }
}
