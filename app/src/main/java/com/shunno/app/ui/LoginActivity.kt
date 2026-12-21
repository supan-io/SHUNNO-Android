package com.shunno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.auth.OAuthClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var oauth: OAuthClient
    private lateinit var googleButton: MaterialButton
    private lateinit var loginProgress: ProgressBar
    private lateinit var statusText: TextView
    private var handlingCallback = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        oauth = OAuthClient(authStore)

        setContentView(R.layout.activity_login)
        googleButton = findViewById(R.id.googleButton)
        loginProgress = findViewById(R.id.loginProgress)
        statusText = findViewById(R.id.statusText)

        googleButton.setOnClickListener { startGoogleLogin() }

        val fromCallback = handleCallback(intent)
        if (!fromCallback && authStore.isLoggedIn()) {
            openChats()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallback(intent)
    }

    private fun handleCallback(intent: Intent): Boolean {
        val data = intent.data ?: return false
        if (data.scheme != "shunno" || data.host != "auth-callback") return false
        if (handlingCallback) return true

        val error = data.getQueryParameter("error_description")
            ?: data.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            showError("Google login did not finish: $error")
            return true
        }

        val code = data.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            showError("Login did not return a code. Check the Supabase return link and try again.")
            return true
        }

        handlingCallback = true
        setBusy(true)
        val state = data.getQueryParameter("state")
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                oauth.exchangeCode(code, state)
            }
            handlingCallback = false
            result.onSuccess {
                openChats()
            }.onFailure {
                showError(it.message ?: "Could not finish Google login. Try again.")
            }
        }
        return true
    }

    private fun startGoogleLogin() {
        hideError()
        try {
            val url = oauth.buildAuthorizeUrl()
            try {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .setUrlBarHidingEnabled(true)
                    .build()
                    .launchUrl(this, Uri.parse(url))
            } catch (_: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        } catch (_: Exception) {
            showError("No browser found. Install Chrome or another browser and try again.")
        }
    }

    private fun setBusy(busy: Boolean) {
        googleButton.isEnabled = !busy
        googleButton.text = if (busy) "Signing in..." else "Continue with Google"
        loginProgress.visibility = if (busy) View.VISIBLE else View.GONE
    }

    private fun hideError() {
        statusText.visibility = View.GONE
    }

    private fun showError(message: String) {
        handlingCallback = false
        setBusy(false)
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    private fun openChats() {
        startActivity(Intent(this, ConversationsActivity::class.java))
        finish()
    }
}
