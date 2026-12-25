package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.Config
import com.shunno.app.R
import com.shunno.app.ThemeManager
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.ChatRepository
import com.shunno.app.data.ChatSync
import com.shunno.app.data.HistoryItem
import com.shunno.app.data.Message
import com.shunno.app.net.ChatApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var repository: ChatRepository
    private lateinit var chatApi: ChatApi
    private lateinit var adapter: MessagesAdapter
    private lateinit var messagesList: RecyclerView
    private lateinit var welcomeState: View
    private lateinit var typingText: TextView
    private lateinit var errorRow: View
    private lateinit var errorText: TextView
    private lateinit var retryButton: MaterialButton
    private lateinit var messageInput: EditText
    private lateinit var sendButton: TextView
    private lateinit var searchToggle: TextView
    private lateinit var themeToggle: TextView

    private var conversationId: Long = -1L
    private var userId: String = ""
    private var sending = false
    private var searchEnabled = true
    private var lastFailedMessage: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        userId = authStore.getUserId() ?: run {
            goToLogin()
            return
        }

        conversationId = intent.getLongExtra(EXTRA_CONVERSATION_ID, -1L)
        repository = ChatRepository(this)
        chatApi = ChatApi()

        setContentView(R.layout.activity_chat)
        messagesList = findViewById(R.id.messagesList)
        welcomeState = findViewById(R.id.welcomeState)
        typingText = findViewById(R.id.typingText)
        errorRow = findViewById(R.id.errorRow)
        errorText = findViewById(R.id.errorText)
        retryButton = findViewById(R.id.retryButton)
        messageInput = findViewById(R.id.messageInput)
        sendButton = findViewById(R.id.sendButton)
        searchToggle = findViewById(R.id.searchToggle)
        themeToggle = findViewById(R.id.themeToggle)

        adapter = MessagesAdapter()
        messagesList.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        messagesList.adapter = adapter

        findViewById<View>(R.id.backButton).setOnClickListener { finish() }
        sendButton.setOnClickListener { sendMessage() }
        retryButton.setOnClickListener { retryLastMessage() }

        themeToggle.text = if (ThemeManager.isNight(this)) "☀️" else "🌙"
        themeToggle.setOnClickListener { ThemeManager.toggleTheme(this) }

        searchEnabled = ThemeManager.isSearchEnabled(this)
        applySearchToggle()
        searchToggle.setOnClickListener {
            searchEnabled = !searchEnabled
            ThemeManager.setSearchEnabled(this, searchEnabled)
            applySearchToggle()
        }

        if (conversationId > 0L) {
            loadMessages()
        } else {
            welcomeState.visibility = View.VISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        // If the open chat was deleted from the list, go back to a fresh chat.
        if (conversationId > 0L && ::repository.isInitialized) {
            lifecycleScope.launch {
                val exists = withContext(Dispatchers.IO) {
                    runCatching { repository.getConversation(conversationId, userId) }.getOrNull() != null
                }
                if (!exists && conversationId > 0L && !sending) {
                    resetConversation()
                }
            }
        }
    }

    private fun applySearchToggle() {
        searchToggle.setBackgroundResource(
            if (searchEnabled) R.drawable.bg_pill_search_on else R.drawable.bg_pill_search_off
        )
        searchToggle.setTextColor(
            ContextCompat.getColor(this, if (searchEnabled) R.color.white else R.color.shunno_text)
        )
        searchToggle.alpha = if (searchEnabled) 1f else 0.6f
    }

    private fun resetConversation() {
        conversationId = -1L
        lastFailedMessage = null
        hideError()
        typingText.visibility = View.GONE
        adapter.submit(emptyList())
        welcomeState.visibility = View.VISIBLE
    }

    private fun loadMessages() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val conversation = repository.getConversation(conversationId, userId)
                    if (conversation == null) {
                        null
                    } else {
                        repository.getMessages(conversationId, userId)
                    }
                }.getOrNull()
            }
            if (loaded == null) {
                resetConversation()
            } else {
                showMessages(loaded)
            }
        }
    }

    private fun showMessages(messages: List<Message>, animateId: Long = -1L) {
        adapter.submit(messages)
        welcomeState.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE
        if (messages.isNotEmpty()) {
            val lastIndex = messages.size - 1
            messagesList.post {
                messagesList.scrollToPosition(lastIndex)
                if (animateId > 0L) startReplyAnimationAt(lastIndex, 0)
            }
        }
    }

    // Start the pen reveal on the new AI reply once its view is laid out.
    private fun startReplyAnimationAt(position: Int, attempt: Int) {
        val holder = messagesList.findViewHolderForAdapterPosition(position)
        val textView = holder?.itemView?.findViewById<View>(R.id.messageText)
        val inkView = textView as? InkRevealTextView
        if (inkView != null) {
            inkView.startWriting()
        } else if (attempt < 10) {
            messagesList.postOnAnimation { startReplyAnimationAt(position, attempt + 1) }
        }
    }

    private fun sendMessage() {
        val text = messageInput.text.toString().trim()
        if (text.isEmpty() || sending) return

        lastFailedMessage = null
        hideError()
        messageInput.setText("")
        sending = true
        updateBusyUi(true)
        typingText.visibility = View.VISIBLE

        lifecycleScope.launch {
            val prepared = try {
                withContext(Dispatchers.IO) {
                    if (conversationId <= 0L) {
                        conversationId = repository.createConversation(
                            userId,
                            repository.titleFromMessage(text)
                        )
                    }
                    repository.addMessage(conversationId, userId, "user", text)
                    val messages = repository.getMessages(conversationId, userId)
                    val history = repository.getRecentHistory(
                        conversationId,
                        userId,
                        Config.HISTORY_LIMIT
                    )
                    Pair(messages, history)
                }
            } catch (_: Exception) {
                typingText.visibility = View.GONE
                sending = false
                updateBusyUi(false)
                messageInput.setText(text)
                showError("Could not save your message. Try again.")
                return@launch
            }

            showMessages(prepared.first)
            pushCurrentChat()
            requestReply(text, prepared.second)
        }
    }

    private fun retryLastMessage() {
        val text = lastFailedMessage ?: return
        if (sending || conversationId <= 0L) return

        sending = true
        updateBusyUi(true)
        lifecycleScope.launch {
            val history = try {
                withContext(Dispatchers.IO) {
                    repository.getRecentHistory(conversationId, userId, Config.HISTORY_LIMIT)
                }
            } catch (_: Exception) {
                sending = false
                updateBusyUi(false)
                showError("Could not load the chat. Try again.")
                return@launch
            }
            requestReply(text, history)
        }
    }

    private suspend fun requestReply(message: String, history: List<HistoryItem>) {
        hideError()
        typingText.visibility = View.VISIBLE

        val result = withContext(Dispatchers.IO) {
            chatApi.send(message, history, searchEnabled)
        }

        if (result.isSuccess) {
            val reply = result.getOrThrow()
            try {
                val saved = withContext(Dispatchers.IO) {
                    val newId = repository.addMessage(
                        conversationId,
                        userId,
                        "assistant",
                        reply.reply,
                        reply.usedSearch
                    )
                    Pair(newId, repository.getMessages(conversationId, userId))
                }
                // Only the new reply gets the pen animation; loaded chats stay still.
                showMessages(saved.second, animateId = saved.first)
                pushCurrentChat()
                lastFailedMessage = null
            } catch (_: Exception) {
                lastFailedMessage = message
                showError("The reply could not be saved. Tap Retry.")
            }
        } else {
            lastFailedMessage = message
            showError(
                result.exceptionOrNull()?.message
                    ?: "SHUNNO did not reply. Check your internet and try again."
            )
        }

        typingText.visibility = View.GONE
        sending = false
        updateBusyUi(false)
    }

    // Send the chat to Supabase in the background. Errors stay quiet and local data is kept.
    private fun pushCurrentChat() {
        val id = conversationId
        if (id <= 0L) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { ChatSync.pushConversation(applicationContext, id) }
            }
        }
    }

    private fun updateBusyUi(busy: Boolean) {
        sendButton.isEnabled = !busy
        sendButton.alpha = if (busy) 0.5f else 1f
        retryButton.isEnabled = !busy
    }

    private fun hideError() {
        errorRow.visibility = View.GONE
    }

    private fun showError(message: String) {
        errorText.text = message
        errorRow.visibility = View.VISIBLE
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "conversation_id"
    }
}
