package com.shunno.app.data

import android.content.ContentValues
import android.content.Context

class NotesRepository(context: Context) {
    private val helper = ChatDatabase(context.applicationContext)

    fun getNotes(userId: String): List<Note> {
        val result = ArrayList<Note>()
        helper.readableDatabase.rawQuery(
            "SELECT id, content, created_at, updated_at FROM notes " +
                "WHERE user_id = ? ORDER BY updated_at DESC, id DESC",
            arrayOf(userId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Note(
                        id = cursor.getLong(0),
                        content = cursor.getString(1),
                        createdAt = cursor.getLong(2),
                        updatedAt = cursor.getLong(3)
                    )
                )
            }
        }
        return result
    }

    fun getNote(id: Long, userId: String): Note? {
        helper.readableDatabase.rawQuery(
            "SELECT id, content, created_at, updated_at FROM notes WHERE id = ? AND user_id = ?",
            arrayOf(id.toString(), userId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return Note(
                    id = cursor.getLong(0),
                    content = cursor.getString(1),
                    createdAt = cursor.getLong(2),
                    updatedAt = cursor.getLong(3)
                )
            }
        }
        return null
    }

    fun createNote(userId: String, content: String): Long {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("user_id", userId)
            put("content", content)
            put("created_at", now)
            put("updated_at", now)
        }
        return helper.writableDatabase.insertOrThrow("notes", null, values)
    }

    fun updateNote(id: Long, userId: String, content: String) {
        val values = ContentValues().apply {
            put("content", content)
            put("updated_at", System.currentTimeMillis())
        }
        helper.writableDatabase.update(
            "notes",
            values,
            "id = ? AND user_id = ?",
            arrayOf(id.toString(), userId)
        )
    }

    fun deleteNote(id: Long, userId: String) {
        helper.writableDatabase.delete(
            "notes",
            "id = ? AND user_id = ?",
            arrayOf(id.toString(), userId)
        )
    }
}
