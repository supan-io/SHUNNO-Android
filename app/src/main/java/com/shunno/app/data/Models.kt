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
    val createdAt: Long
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
