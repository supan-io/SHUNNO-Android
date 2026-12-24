package com.shunno.app.net

import android.net.Uri
import com.shunno.app.Config
import com.shunno.app.data.ChatSnapshot
import com.shunno.app.data.RemoteChat
import com.shunno.app.data.SyncMessage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

// Small REST client for public.shunno_chats (the table the web app uses).
// Row level security on Supabase checks that user_id equals the signed-in user.
class ChatSyncApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val tableUrl = "${Config.SUPABASE_URL}/rest/v1/shunno_chats"

    // Returns null when the call fails (offline, expired token, server error).
    fun listChats(token: String): List<RemoteChat>? {
        return try {
            val request = Request.Builder()
                .url("$tableUrl?select=id,title,messages,updated_at&order=updated_at.desc")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val text = response.body?.string().orEmpty()
                val array = JSONArray(text)
                val result = ArrayList<RemoteChat>(array.length())
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val id = json.optString("id")
                    if (id.isBlank()) continue
                    val messages = ArrayList<SyncMessage>()
                    val messageArray = json.optJSONArray("messages")
                    if (messageArray != null) {
                        for (j in 0 until messageArray.length()) {
                            val item = messageArray.optJSONObject(j) ?: continue
                            val role = item.optString("role")
                            val content = item.optString("content")
                            if (role.isBlank() && content.isBlank()) continue
                            messages.add(
                                SyncMessage(
                                    role = if (role == "user") "user" else "assistant",
                                    content = content,
                                    usedSearch = item.optBoolean("usedSearch", false)
                                )
                            )
                        }
                    }
                    result.add(
                        RemoteChat(
                            id = id,
                            title = json.optString("title").ifBlank { "New Chat" },
                            messages = messages,
                            updatedAt = parseTime(json.optString("updated_at"))
                        )
                    )
                }
                result
            }
        } catch (_: Exception) {
            null
        }
    }

    fun upsertChat(token: String, userId: String, chat: ChatSnapshot): Boolean {
        return try {
            val messages = JSONArray()
            for (item in chat.messages) {
                val message = JSONObject()
                    .put("role", item.role)
                    .put("content", item.content)
                if (item.usedSearch) message.put("usedSearch", true)
                messages.put(message)
            }
            val row = JSONObject()
                .put("id", chat.remoteId)
                .put("user_id", userId)
                .put("title", chat.title.ifBlank { "New Chat" })
                .put("messages", messages)
                .put("updated_at", Instant.ofEpochMilli(chat.updatedAt).toString())
            val body = JSONArray().put(row).toString()

            val request = Request.Builder()
                .url("$tableUrl?on_conflict=id")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(body.toRequestBody(JSON))
                .build()
            client.newCall(request).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteChat(token: String, userId: String, remoteId: String): Boolean {
        return try {
            val request = Request.Builder()
                .url("$tableUrl?id=eq.${Uri.encode(remoteId)}&user_id=eq.${Uri.encode(userId)}")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(request).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteAllChats(token: String, userId: String): Boolean {
        return try {
            val request = Request.Builder()
                .url("$tableUrl?user_id=eq.${Uri.encode(userId)}")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(request).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    private fun parseTime(text: String): Long {
        if (text.isBlank()) return 0L
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrElse {
            runCatching {
                OffsetDateTime.parse(text).toInstant().toEpochMilli()
            }.getOrDefault(0L)
        }
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
