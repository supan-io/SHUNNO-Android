package com.shunno.app.auth

import com.shunno.app.Config
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class EmailAuthClient(private val store: AuthStore) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    data class GuardDecision(
        val allowed: Boolean,
        val reason: String,
        val message: String,
        val retryAfterSeconds: Int
    )

    // Server-side email guard. Call this before sendCode().
    fun checkGuard(email: String): GuardDecision {
        return try {
            val body = JSONObject().put("email", email).toString()
            val request = Request.Builder()
                .url(EmailGuard.GUARD_URL)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(text)
                } catch (_: Exception) {
                    null
                }
                if (json == null || !json.has("allowed")) {
                    return@use GuardDecision(false, "guard_unavailable", EmailGuard.MSG_GUARD_DOWN, 0)
                }
                val allowed = json.optBoolean("allowed", false)
                val reason = json.optString("reason", if (allowed) "ok" else "invalid")
                val message = json.optString("message").takeIf { it.isNotBlank() }
                    ?: defaultGuardMessage(reason)
                GuardDecision(allowed, reason, message, json.optInt("retry_after_seconds", 0))
            }
        } catch (_: Exception) {
            GuardDecision(false, "guard_unavailable", EmailGuard.MSG_GUARD_DOWN, 0)
        }
    }

    private fun defaultGuardMessage(reason: String): String = when (reason) {
        "deleted" -> EmailGuard.MSG_DELETED
        "cooldown" -> EmailGuard.MSG_COOLDOWN
        "daily_limit" -> EmailGuard.MSG_DAILY
        "guard_unavailable" -> EmailGuard.MSG_GUARD_DOWN
        else -> EmailGuard.MSG_INVALID
    }

    fun sendCode(email: String): Result<Unit> {
        return try {
            val body = JSONObject()
                .put("email", email)
                .put("create_user", true)
                .toString()
            val request = Request.Builder()
                .url("${Config.SUPABASE_URL}/auth/v1/otp")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val text = response.body?.string().orEmpty()
                    Result.failure(
                        IllegalStateException(sendErrorMessage(text, response.code))
                    )
                }
            }
        } catch (_: Exception) {
            Result.failure(
                IllegalStateException("Internet connection check kore abar try korun.\n(Check your internet and try again.)")
            )
        }
    }

    fun verifyCode(email: String, code: String): Result<Unit> {
        return try {
            val body = JSONObject()
                .put("type", "email")
                .put("email", email)
                .put("token", code)
                .toString()
            val request = Request.Builder()
                .url("${Config.SUPABASE_URL}/auth/v1/verify")
                .header("apikey", Config.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON))
                .build()

            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use Result.failure(
                        IllegalStateException(verifyErrorMessage(text, response.code))
                    )
                }
                val json = try {
                    JSONObject(text)
                } catch (_: Exception) {
                    null
                } ?: return@use Result.failure(
                    IllegalStateException("Login session thik moto ashe nai. Abar try korun.\n(Login did not return a session.)")
                )
                saveTokenResponse(json)
                Result.success(Unit)
            }
        } catch (e: IllegalStateException) {
            Result.failure(
                IllegalStateException(e.message ?: "Login fail hoyeche. Abar try korun.")
            )
        } catch (_: Exception) {
            Result.failure(
                IllegalStateException("Internet connection check kore abar try korun.\n(Check your internet and try again.)")
            )
        }
    }

    private fun sendErrorMessage(text: String, httpCode: Int): String {
        val (errorCode, message) = readError(text)
        val combined = "$errorCode $message".lowercase()
        return when {
            httpCode == 429 || combined.contains("rate limit") || combined.contains("rate_limit") ||
                combined.contains("too many") ->
                "Onek bar code chawa hoyeche. Kichukkhon opekkha kore abar try korun.\n(Too many attempts. Wait a few minutes and try again.)"

            combined.contains("deleted") ->
                EmailGuard.MSG_DELETED

            combined.contains("provider") || combined.contains("disabled") ||
                combined.contains("signups not allowed") || combined.contains("signup") && combined.contains("disabled") ->
                "Email login ei project e bondho. Supabase dashboard e Email provider on korun.\n(Email login is off in Supabase.)"

            combined.contains("email") && (combined.contains("invalid") || combined.contains("validation")) ->
                "Email address thik nai. Check kore abar try korun.\n(Enter a valid email address.)"

            else -> if (message.isNotBlank()) {
                "Code pathate parlam na: $message\n(Could not send the code. Try again.)"
            } else {
                "Code pathate parlam na. Abar try korun.\n(Could not send the code. Try again.)"
            }
        }
    }

    private fun verifyErrorMessage(text: String, httpCode: Int): String {
        val (errorCode, message) = readError(text)
        val combined = "$errorCode $message".lowercase()
        return when {
            httpCode == 429 || combined.contains("rate limit") || combined.contains("rate_limit") ||
                combined.contains("too many") ->
                "Onek bar try kora hoyeche. Kichukkhon opekkha kore abar try korun.\n(Too many attempts. Wait a few minutes and try again.)"

            combined.contains("expired") || combined.contains("invalid") ||
                combined.contains("otp") || httpCode == 400 || httpCode == 403 ->
                "Code thik nai ba expired. Notun code niye abar try korun.\n(Wrong or expired code. Request a new code and try again.)"

            else -> if (message.isNotBlank()) {
                "Login fail hoyeche: $message\n(Login failed. Try again.)"
            } else {
                "Login fail hoyeche. Abar try korun.\n(Login failed. Try again.)"
            }
        }
    }

    private fun readError(text: String): Pair<String, String> {
        return try {
            val json = JSONObject(text)
            val errorCode = json.optString("error_code")
            val message = json.optString("msg").takeIf { it.isNotBlank() }
                ?: json.optString("error_description").takeIf { it.isNotBlank() }
                ?: ""
            errorCode to message
        } catch (_: Exception) {
            "" to ""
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

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
