package com.shunno.app.data

import android.content.ContentValues
import android.content.Context

class VideosRepository(context: Context) {
    private val helper = ChatDatabase(context.applicationContext)

    fun getVideos(userId: String): List<Video> {
        val result = ArrayList<Video>()
        helper.readableDatabase.rawQuery(
            "SELECT id, uri, name, duration_ms, size_bytes, created_at FROM videos " +
                "WHERE user_id = ? ORDER BY created_at DESC, id DESC",
            arrayOf(userId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    Video(
                        id = cursor.getLong(0),
                        uri = cursor.getString(1),
                        name = cursor.getString(2),
                        durationMs = cursor.getLong(3),
                        sizeBytes = cursor.getLong(4),
                        createdAt = cursor.getLong(5)
                    )
                )
            }
        }
        return result
    }

    fun getVideo(id: Long, userId: String): Video? {
        helper.readableDatabase.rawQuery(
            "SELECT id, uri, name, duration_ms, size_bytes, created_at FROM videos " +
                "WHERE id = ? AND user_id = ?",
            arrayOf(id.toString(), userId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return Video(
                    id = cursor.getLong(0),
                    uri = cursor.getString(1),
                    name = cursor.getString(2),
                    durationMs = cursor.getLong(3),
                    sizeBytes = cursor.getLong(4),
                    createdAt = cursor.getLong(5)
                )
            }
        }
        return null
    }

    fun addVideo(
        userId: String,
        uri: String,
        name: String,
        durationMs: Long,
        sizeBytes: Long
    ): Long {
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        val existingId = db.rawQuery(
            "SELECT id FROM videos WHERE user_id = ? AND uri = ? LIMIT 1",
            arrayOf(userId, uri)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }

        val values = ContentValues().apply {
            put("user_id", userId)
            put("uri", uri)
            put("name", name)
            put("duration_ms", durationMs)
            put("size_bytes", sizeBytes)
            put("created_at", now)
        }
        return if (existingId != null) {
            db.update(
                "videos",
                values,
                "id = ? AND user_id = ?",
                arrayOf(existingId.toString(), userId)
            )
            existingId
        } else {
            db.insertOrThrow("videos", null, values)
        }
    }
}
