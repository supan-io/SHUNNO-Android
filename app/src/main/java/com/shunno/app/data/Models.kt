package com.shunno.app.data

data class Conversation(
    val id: Long,
    val title: String,
    val updatedAt: Long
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
