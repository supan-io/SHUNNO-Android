package com.shunno.app.auth

import android.net.Uri
import android.util.Base64
import com.shunno.app.Config
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class OAuthClient(private val store: AuthStore) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun buildAuthorizeUrl(): String {
        val verifier = randomUrlSafe(64)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        // Supabase Auth uses the OAuth state value on its server. Do not send a
        // custom state here. PKCE binds this login attempt to this app.
        store.saveVerifier(verifier)

        return Uri.parse("${Config.SUPABASE_URL}/auth/v1/authorize").buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", Config.REDIRECT_URI)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build()
            .toString()
    }

    fun exchangeCode(code: String): Result<Unit> {
        val verifier = store.consumeVerifier()
            ?: return Result.failure(IllegalStateException("Login session expired. Go back and try again."))

        return try {
            val body = JSONObject()
                .put("auth_code", code)
                .put("code_verifier", verifier)
                .toString()
            val request = Request.Builder()
                .url("${Config.SUPABASE_URL}/auth/v1/token?grant_type=pkce")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use Result.failure(
                        IllegalStateException(readError(text, response.code))
                    )
                }
                saveTokenResponse(JSONObject(text))
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Could not finish Google login. Check your internet and try again.")
            )
        }
    }

    fun refreshIfNeeded() {
        if (!store.isLoggedIn() || !store.isExpired()) return
        val refresh = store.getRefreshToken() ?: return

        try {
            val body = JSONObject().put("refresh_token", refresh).toString()
            val request = Request.Builder()
                .url("${Config.SUPABASE_URL}/auth/v1/token?grant_type=refresh_token")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val text = response.body?.string().orEmpty()
                    saveTokenResponse(JSONObject(text))
                }
            }
        } catch (_: Exception) {
            // Keep the local session so old chats still open offline.
        }
    }

    fun logout() {
        val token = store.getAccessToken()
        try {
            if (!token.isNullOrBlank()) {
                val request = Request.Builder()
                    .url("${Config.SUPABASE_URL}/auth/v1/logout")
                    .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(JSON))
                    .build()
                client.newCall(request).execute().close()
            }
        } catch (_: Exception) {
            // Clear local login even when the network call fails.
        } finally {
            store.clearSession()
        }
    }

    private fun saveTokenResponse(json: JSONObject) {
        val access = json.optString("access_token")
        if (access.isBlank()) throw IllegalStateException("Login did not return a session.")

        val refresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
            ?: store.getRefreshToken()
        val expiresAt = if (json.has("expires_at")) {
            json.optLong("expires_at") * 1000L
        } else {
            System.currentTimeMillis() + json.optLong("expires_in", 3600L) * 1000L
        }

        val user = json.optJSONObject("user")
            ?: throw IllegalStateException("Login did not return a user.")
        val userId = user.optString("id")
        if (userId.isBlank()) throw IllegalStateException("Login did not return a user.")

        val email = user.optString("email").takeIf { it.isNotBlank() }
        val metadata = user.optJSONObject("user_metadata")
        val name = metadata?.optString("full_name")?.takeIf { it.isNotBlank() }
            ?: metadata?.optString("name")?.takeIf { it.isNotBlank() }

        store.saveSession(access, refresh, expiresAt, userId, email, name)
    }

    private fun readError(text: String, code: Int): String {
        val message = try {
            val json = JSONObject(text)
            json.optString("msg").takeIf { it.isNotBlank() }
                ?: json.optString("error_description").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        return message ?: "Login failed (HTTP $code)."
    }

    private fun randomUrlSafe(byteCount: Int): String {
        val data = ByteArray(byteCount)
        SecureRandom().nextBytes(data)
        return Base64.encodeToString(
            data,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
