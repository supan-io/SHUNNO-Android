package com.shunno.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.util.UUID

// SQLite helpers for chat sync. See ChatSync for when they are called.

// Old local chats have no server id. Give them one so they can be pushed once.
fun ChatRepository.assignMissingRemoteIds(userId: String) {
    val db = helper.writableDatabase
    db.beginTransaction()
    try {
        val missing = ArrayList<Long>()
        db.rawQuery(
            "SELECT id FROM conversations WHERE user_id = ? " +
                "AND (remote_id IS NULL OR remote_id = '')",
            arrayOf(userId)
        ).use { cursor -> while (cursor.moveToNext()) missing.add(cursor.getLong(0)) }
        for (id in missing) {
            val values = ContentValues().apply {
                put("remote_id", UUID.randomUUID().toString())
                put("pending", 1)
            }
            db.update(
                "conversations",
                values,
                "id = ? AND user_id = ?",
                arrayOf(id.toString(), userId)
            )
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

fun ChatRepository.getPendingSnapshots(userId: String): List<ChatSnapshot> {
    val ids = ArrayList<Long>()
    helper.readableDatabase.rawQuery(
        "SELECT id FROM conversations WHERE user_id = ? AND pending = 1 ORDER BY updated_at ASC",
        arrayOf(userId)
    ).use { cursor -> while (cursor.moveToNext()) ids.add(cursor.getLong(0)) }
    val result = ArrayList<ChatSnapshot>()
    for (id in ids) {
        val snapshot = getSnapshot(id, userId)
        if (snapshot != null) result.add(snapshot)
    }
    return result
}

fun ChatRepository.getSnapshot(conversationId: Long, userId: String): ChatSnapshot? {
    val conversation = getConversation(conversationId, userId) ?: return null
    var remoteId = conversation.remoteId
    if (remoteId.isNullOrBlank()) {
        remoteId = UUID.randomUUID().toString()
        val values = ContentValues().apply {
            put("remote_id", remoteId)
            put("pending", 1)
        }
        helper.writableDatabase.update(
            "conversations",
            values,
            "id = ? AND user_id = ?",
            arrayOf(conversationId.toString(), userId)
        )
    }
    val messages = ArrayList<SyncMessage>()
    helper.readableDatabase.rawQuery(
        "SELECT role, content, used_search FROM messages " +
            "WHERE conversation_id = ? ORDER BY id ASC",
        arrayOf(conversationId.toString())
    ).use { cursor ->
        while (cursor.moveToNext()) {
            messages.add(
                SyncMessage(
                    role = cursor.getString(0),
                    content = cursor.getString(1),
                    usedSearch = cursor.getInt(2) != 0
                )
            )
        }
    }
    return ChatSnapshot(
        conversationId = conversationId,
        remoteId = remoteId,
        title = conversation.title.ifBlank { "New Chat" },
        updatedAt = conversation.updatedAt,
        messages = messages
    )
}

// Clear the pending flag only when no newer message arrived while the push was running.
fun ChatRepository.markSynced(remoteId: String, pushedUpdatedAt: Long) {
    val values = ContentValues().apply { put("pending", 0) }
    helper.writableDatabase.update(
        "conversations",
        values,
        "remote_id = ? AND pending = 1 AND updated_at <= ?",
        arrayOf(remoteId, pushedUpdatedAt.toString())
    )
}

// Copy one server chat into the local database (insert new, or update if the web changed it).
fun ChatRepository.applyServerChat(chat: RemoteChat, userId: String) {
    val db = helper.writableDatabase
    db.beginTransaction()
    try {
        var localId = -1L
        var localPending = false
        var localUpdatedAt = 0L
        db.rawQuery(
            "SELECT id, pending, updated_at FROM conversations " +
                "WHERE remote_id = ? AND user_id = ?",
            arrayOf(chat.id, userId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                localId = cursor.getLong(0)
                localPending = cursor.getInt(1) != 0
                localUpdatedAt = cursor.getLong(2)
            }
        }
        if (localId < 0L) {
            val values = ContentValues().apply {
                put("user_id", userId)
                put("title", chat.title.ifBlank { "New Chat" })
                put("created_at", chat.updatedAt)
                put("updated_at", chat.updatedAt)
                put("remote_id", chat.id)
                put("pending", 0)
            }
            localId = db.insertOrThrow("conversations", null, values)
            insertRemoteMessages(db, localId, chat)
        } else if (!localPending && localUpdatedAt != chat.updatedAt) {
            // Local chat has no unsent change, so the server copy is the newest one.
            val values = ContentValues().apply {
                put("title", chat.title.ifBlank { "New Chat" })
                put("updated_at", chat.updatedAt)
            }
            db.update("conversations", values, "id = ?", arrayOf(localId.toString()))
            db.delete("messages", "conversation_id = ?", arrayOf(localId.toString()))
            insertRemoteMessages(db, localId, chat)
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

private fun insertRemoteMessages(db: SQLiteDatabase, conversationId: Long, chat: RemoteChat) {
    for (item in chat.messages) {
        val values = ContentValues().apply {
            put("conversation_id", conversationId)
            put("role", item.role)
            put("content", item.content)
            put("created_at", chat.updatedAt)
            put("used_search", if (item.usedSearch) 1 else 0)
        }
        db.insertOrThrow("messages", null, values)
    }
}

// Drop local copies of chats that are no longer on the server (deleted on the web).
// Chats with unsent local changes (pending = 1) are never dropped here.
fun ChatRepository.deleteLocalNotOnServer(userId: String, serverIds: Set<String>) {
    val db = helper.writableDatabase
    db.beginTransaction()
    try {
        val stale = ArrayList<Long>()
        db.rawQuery(
            "SELECT id, remote_id FROM conversations " +
                "WHERE user_id = ? AND pending = 0 AND remote_id IS NOT NULL",
            arrayOf(userId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val remoteId = cursor.getString(1)
                if (!remoteId.isNullOrBlank() && remoteId !in serverIds) {
                    stale.add(cursor.getLong(0))
                }
            }
        }
        for (id in stale) {
            db.delete("messages", "conversation_id = ?", arrayOf(id.toString()))
            db.delete("conversations", "id = ?", arrayOf(id.toString()))
        }
        db.setTransactionSuccessful()
    } finally {
        db.endTransaction()
    }
}

// Remember a server delete that failed so the chat does not come back on the next sync.
fun ChatRepository.queuePendingDelete(remoteId: String) {
    val values = ContentValues().apply {
        put("remote_id", remoteId)
        put("created_at", System.currentTimeMillis())
    }
    helper.writableDatabase.insertWithOnConflict(
        "pending_deletes",
        null,
        values,
        SQLiteDatabase.CONFLICT_IGNORE
    )
}

fun ChatRepository.getPendingDeletes(): List<String> {
    val result = ArrayList<String>()
    helper.readableDatabase.rawQuery(
        "SELECT remote_id FROM pending_deletes ORDER BY created_at ASC",
        null
    ).use { cursor -> while (cursor.moveToNext()) result.add(cursor.getString(0)) }
    return result
}

fun ChatRepository.clearPendingDelete(remoteId: String) {
    helper.writableDatabase.delete("pending_deletes", "remote_id = ?", arrayOf(remoteId))
}
