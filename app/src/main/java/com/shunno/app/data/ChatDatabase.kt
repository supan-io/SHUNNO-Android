package com.shunno.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id TEXT NOT NULL,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                conversation_id INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                used_search INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(conversation_id) REFERENCES conversations(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_conversations_user ON conversations(user_id, updated_at)")
        db.execSQL("CREATE INDEX idx_messages_conversation ON messages(conversation_id, id)")
        db.execSQL(CREATE_NOTES)
        db.execSQL(CREATE_NOTES_INDEX)
        db.execSQL(CREATE_VIDEOS)
        db.execSQL(CREATE_VIDEOS_INDEX)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(CREATE_NOTES)
            db.execSQL(CREATE_NOTES_INDEX)
        }
        if (oldVersion < 3) {
            db.execSQL(CREATE_VIDEOS)
            db.execSQL(CREATE_VIDEOS_INDEX)
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE messages ADD COLUMN used_search INTEGER NOT NULL DEFAULT 0")
        }
    }

    private companion object {
        const val DATABASE_NAME = "shunno_chats.db"
        const val DATABASE_VERSION = 4

        val CREATE_NOTES = """
            CREATE TABLE IF NOT EXISTS notes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent()

        const val CREATE_NOTES_INDEX =
            "CREATE INDEX IF NOT EXISTS idx_notes_user ON notes(user_id, updated_at)"

        val CREATE_VIDEOS = """
            CREATE TABLE IF NOT EXISTS videos (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id TEXT NOT NULL,
                uri TEXT NOT NULL,
                name TEXT NOT NULL,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """.trimIndent()

        const val CREATE_VIDEOS_INDEX =
            "CREATE INDEX IF NOT EXISTS idx_videos_user ON videos(user_id, created_at)"
    }
}
