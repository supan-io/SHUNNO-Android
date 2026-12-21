package com.shunno.app.auth

import android.content.Context
import android.content.SharedPreferences

class AuthStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("shunno_auth", Context.MODE_PRIVATE)

    fun isLoggedIn(): Boolean =
        !getAccessToken().isNullOrEmpty() && !getUserId().isNullOrEmpty()

    fun getAccessToken(): String? = prefs.getString(KEY_ACCESS_TOKEN, null)

    fun getRefreshToken(): String? = prefs.getString(KEY_REFRESH_TOKEN, null)

    fun getUserId(): String? = prefs.getString(KEY_USER_ID, null)

    fun getEmail(): String? = prefs.getString(KEY_EMAIL, null)

    fun getName(): String? = prefs.getString(KEY_NAME, null)

    fun getExpiresAt(): Long = prefs.getLong(KEY_EXPIRES_AT, 0L)

    fun isExpired(): Boolean = getExpiresAt() <= System.currentTimeMillis() + 60_000L

    fun savePkce(state: String, verifier: String) {
        prefs.edit()
            .putString(KEY_OAUTH_STATE, state)
            .putString(KEY_OAUTH_VERIFIER, verifier)
            .apply()
    }

    fun consumeVerifier(state: String?): String? {
        val savedState = prefs.getString(KEY_OAUTH_STATE, null)
        val verifier = prefs.getString(KEY_OAUTH_VERIFIER, null)
        prefs.edit()
            .remove(KEY_OAUTH_STATE)
            .remove(KEY_OAUTH_VERIFIER)
            .apply()
        return if (savedState != null && savedState == state) verifier else null
    }

    fun saveSession(
        accessToken: String,
        refreshToken: String?,
        expiresAt: Long,
        userId: String,
        email: String?,
        name: String?
    ) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_EXPIRES_AT, expiresAt)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_EMAIL, email)
            .putString(KEY_NAME, name)
            .apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .remove(KEY_NAME)
            .remove(KEY_OAUTH_STATE)
            .remove(KEY_OAUTH_VERIFIER)
            .apply()
    }

    private companion object {
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_USER_ID = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_OAUTH_STATE = "oauth_state"
        const val KEY_OAUTH_VERIFIER = "oauth_verifier"
    }
}
