package com.shunno.app.net

import com.shunno.app.Config
import com.shunno.app.data.HistoryItem
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ChatReply(
    val reply: String,
    val usedSearch: Boolean
)

class ChatApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun send(
        message: String,
        history: List<HistoryItem>,
        search: Boolean = true
    ): Result<ChatReply> {
        return try {
            val historyArray = JSONArray()
            for (item in history) {
                historyArray.put(
                    JSONObject()
                        .put("role", item.role)
                        .put("content", item.content)
                )
            }
            val payload = JSONObject()
                .put("message", message)
                .put("history", historyArray)
                .put("search", search)
                .toString()

            val request = Request.Builder()
                .url(Config.CHAT_API_URL)
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(text)
                } catch (_: Exception) {
                    null
                }

                if (!response.isSuccessful || json == null || !json.optBoolean("success", false)) {
                    val messageFromServer = json?.optString("error")
                        ?.takeIf { it.isNotBlank() }
                        ?: "SHUNNO could not reply. Try again."
                    return@use Result.failure(IllegalStateException(messageFromServer))
                }

                val reply = json.optString("reply").trim()
                if (reply.isEmpty()) {
                    Result.failure(IllegalStateException("SHUNNO sent an empty reply. Try again."))
                } else {
                    Result.success(
                        ChatReply(
                            reply = reply,
                            usedSearch = json.optBoolean("usedSearch", false)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not reach SHUNNO. Check your internet and try again.")
            )
        }
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
