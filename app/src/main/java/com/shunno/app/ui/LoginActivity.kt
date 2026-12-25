package com.shunno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.auth.EmailAuthClient
import com.shunno.app.auth.EmailGuard
import com.shunno.app.auth.OAuthClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var oauth: OAuthClient
    private lateinit var emailAuth: EmailAuthClient
    private lateinit var googleButton: MaterialButton
    private lateinit var loginProgress: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var emailStepGroup: View
    private lateinit var codeStepGroup: View
    private lateinit var emailInput: EditText
    private lateinit var emailSendButton: MaterialButton
    private lateinit var codeInput: EditText
    private lateinit var codeHintText: TextView
    private lateinit var verifyButton: MaterialButton
    private lateinit var changeEmailButton: TextView
    private var handlingCallback = false
    private var busy = false
    private var pendingEmail: String? = null
    private var cooldownUntil = 0L
    private var cooldownNote: String? = null
    private val cooldownHandler = Handler(Looper.getMainLooper())
    private val cooldownTicker = object : Runnable {
        override fun run() {
            val leftMs = cooldownUntil - System.currentTimeMillis()
            if (pendingEmail == null) return
            if (leftMs <= 0L) {
                codeHintText.text = codeHintBase() +
                    "\nEkhon notun code pathate paren.\n(You can send a new code now.)"
                return
            }
            val total = ((leftMs + 999) / 1000).toInt()
            val clock = String.format("%02d:%02d", total / 60, total % 60)
            val note = cooldownNote?.let { "$it " } ?: ""
            codeHintText.text = codeHintBase() +
                "\n${note}New code in $clock"
            cooldownHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Shunno)
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        oauth = OAuthClient(authStore)
        emailAuth = EmailAuthClient(authStore)

        setContentView(R.layout.activity_login)
        googleButton = findViewById(R.id.googleButton)
        loginProgress = findViewById(R.id.loginProgress)
        statusText = findViewById(R.id.statusText)
        emailStepGroup = findViewById(R.id.emailStepGroup)
        codeStepGroup = findViewById(R.id.codeStepGroup)
        emailInput = findViewById(R.id.emailInput)
        emailSendButton = findViewById(R.id.emailSendButton)
        codeInput = findViewById(R.id.codeInput)
        codeHintText = findViewById(R.id.codeHintText)
        verifyButton = findViewById(R.id.verifyButton)
        changeEmailButton = findViewById(R.id.changeEmailButton)

        googleButton.setOnClickListener { startGoogleLogin() }
        emailSendButton.setOnClickListener { sendEmailCode() }
        verifyButton.setOnClickListener { verifyEmailCode() }
        changeEmailButton.setOnClickListener { showEmailStep() }
        emailInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                sendEmailCode()
                true
            } else {
                false
            }
        }
        codeInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                verifyEmailCode()
                true
            } else {
                false
            }
        }

        val fromCallback = handleCallback(intent)
        val savedEmail = savedInstanceState?.getString(KEY_PENDING_EMAIL)
        if (!fromCallback && authStore.isLoggedIn()) {
            openChats()
        } else if (!fromCallback && savedEmail != null) {
            showCodeStep(savedEmail)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallback(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingEmail?.let { outState.putString(KEY_PENDING_EMAIL, it) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!busy && !handlingCallback && codeStepGroup.visibility == View.VISIBLE) {
            showEmailStep()
        } else {
            super.onBackPressed()
        }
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
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                oauth.exchangeCode(code)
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

    private fun sendEmailCode() {
        if (busy || handlingCallback) return
        hideError()
        val email = emailInput.text.toString().trim()
        val check = EmailGuard.validate(email)
        if (!check.ok) {
            showError(check.message)
            return
        }
        setBusy(true)
        lifecycleScope.launch {
            // Server-side guard: rules are enforced by Supabase, not only here.
            val guard = withContext(Dispatchers.IO) {
                emailAuth.checkGuard(email)
            }
            if (!guard.allowed) {
                setBusy(false)
                if (guard.reason == "cooldown") {
                    showCodeStep(email, guard.retryAfterSeconds, guard.message)
                } else {
                    showError(guard.message)
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                emailAuth.sendCode(email)
            }
            setBusy(false)
            result.onSuccess {
                showCodeStep(email, 15 * 60, null)
            }.onFailure {
                showError(it.message ?: "Code pathate parlam na. Abar try korun.")
            }
        }
    }

    private fun verifyEmailCode() {
        if (busy || handlingCallback) return
        hideError()
        val email = pendingEmail
        if (email == null) {
            showEmailStep()
            return
        }
        val code = codeInput.text.toString().trim()
        if (code.length != 6 || !code.all { it.isDigit() }) {
            showError("6 digit code din. Email check kore code abar dekhen.\n(Enter the 6-digit code from your email.)")
            return
        }
        setBusy(true)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                emailAuth.verifyCode(email, code)
            }
            setBusy(false)
            result.onSuccess {
                openChats()
            }.onFailure {
                showError(it.message ?: "Code thik nai. Abar try korun.")
            }
        }
    }

    private fun codeHintBase(): String =
        "Code pathano hoyeche:\n${pendingEmail.orEmpty()}\nEmail check kore 6 digit code din.\n(Enter the 6-digit code from your email.)"

    private fun showCodeStep(email: String, cooldownSeconds: Int = 0, note: String? = null) {
        pendingEmail = email
        emailStepGroup.visibility = View.GONE
        codeStepGroup.visibility = View.VISIBLE
        codeHintText.text = codeHintBase()
        codeInput.setText("")
        hideError()
        codeInput.requestFocus()
        stopCooldown()
        if (cooldownSeconds > 0) {
            cooldownNote = note
            cooldownUntil = System.currentTimeMillis() + cooldownSeconds * 1000L
            cooldownHandler.post(cooldownTicker)
        }
    }

    private fun stopCooldown() {
        cooldownHandler.removeCallbacks(cooldownTicker)
        cooldownUntil = 0L
        cooldownNote = null
    }

    private fun showEmailStep() {
        if (busy || handlingCallback) return
        stopCooldown()
        pendingEmail = null
        codeStepGroup.visibility = View.GONE
        emailStepGroup.visibility = View.VISIBLE
        codeInput.setText("")
        hideError()
    }

    private fun setBusy(active: Boolean) {
        busy = active
        googleButton.isEnabled = !active
        googleButton.text = if (active && handlingCallback) "Signing in..." else "Continue with Google"
        emailSendButton.isEnabled = !active
        verifyButton.isEnabled = !active
        changeEmailButton.isEnabled = !active
        emailInput.isEnabled = !active
        codeInput.isEnabled = !active
        loginProgress.visibility = if (active) View.VISIBLE else View.GONE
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
        stopCooldown()
        startActivity(Intent(this, ConversationsActivity::class.java))
        finish()
    }

    private companion object {
        const val KEY_PENDING_EMAIL = "pending_email"
    }
}
