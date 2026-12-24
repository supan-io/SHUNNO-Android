package com.shunno.app.data

data class Conversation(
    val id: Long,
    val title: String,
    val updatedAt: Long,
    val remoteId: String? = null,
    val pending: Boolean = false
)

data class Message(
    val id: Long,
    val conversationId: Long,
    val role: String,
    val content: String,
    val createdAt: Long,
    val usedSearch: Boolean = false
)

data class HistoryItem(
    val role: String,
    val content: String
)

// One message in the shared Supabase chat format used by the web app.
data class SyncMessage(
    val role: String,
    val content: String,
    val usedSearch: Boolean = false
)

// One row of public.shunno_chats on the server.
data class RemoteChat(
    val id: String,
    val title: String,
    val messages: List<SyncMessage>,
    val updatedAt: Long
)

// A local chat ready to send to the server.
data class ChatSnapshot(
    val conversationId: Long,
    val remoteId: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<SyncMessage>
)

data class Note(
    val id: Long,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long
)

data class Video(
    val id: Long,
    val uri: String,
    val name: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val createdAt: Long
)
