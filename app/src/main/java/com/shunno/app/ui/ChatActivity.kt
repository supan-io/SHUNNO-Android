package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.Config
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.ChatRepository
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
    private lateinit var titleText: TextView
    private lateinit var typingText: TextView
    private lateinit var errorRow: View
    private lateinit var errorText: TextView
    private lateinit var retryButton: MaterialButton
    private lateinit var messageInput: EditText
    private lateinit var sendButton: MaterialButton

    private var conversationId: Long = -1L
    private var userId: String = ""
    private var sending = false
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
        titleText = findViewById(R.id.titleText)
        typingText = findViewById(R.id.typingText)
        errorRow = findViewById(R.id.errorRow)
        errorText = findViewById(R.id.errorText)
        retryButton = findViewById(R.id.retryButton)
        messageInput = findViewById(R.id.messageInput)
        sendButton = findViewById(R.id.sendButton)

        adapter = MessagesAdapter()
        messagesList.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        messagesList.adapter = adapter

        findViewById<View>(R.id.backButton).setOnClickListener { finish() }
        sendButton.setOnClickListener { sendMessage() }
        retryButton.setOnClickListener { retryLastMessage() }

        if (conversationId > 0L) {
            loadMessages()
        }
    }

    private fun loadMessages() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val messages = repository.getMessages(conversationId, userId)
                val title = repository.getConversation(conversationId, userId)?.title ?: "Chat"
                Pair(messages, title)
            }
            titleText.text = loaded.second
            showMessages(loaded.first)
        }
    }

    private fun showMessages(messages: List<Message>) {
        adapter.submit(messages)
        if (messages.isNotEmpty()) {
            messagesList.post {
                messagesList.scrollToPosition(messages.size - 1)
            }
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
                    val title = repository.getConversation(conversationId, userId)?.title ?: "Chat"
                    val history = repository.getRecentHistory(
                        conversationId,
                        userId,
                        Config.HISTORY_LIMIT
                    )
                    Triple(messages, title, history)
                }
            } catch (_: Exception) {
                typingText.visibility = View.GONE
                sending = false
                updateBusyUi(false)
                messageInput.setText(text)
                showError("Could not save your message. Try again.")
                return@launch
            }

            titleText.text = prepared.second
            showMessages(prepared.first)
            requestReply(text, prepared.third)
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
            chatApi.send(message, history)
        }

        if (result.isSuccess) {
            val reply = result.getOrThrow()
            try {
                val loaded = withContext(Dispatchers.IO) {
                    repository.addMessage(conversationId, userId, "assistant", reply)
                    repository.getMessages(conversationId, userId)
                }
                showMessages(loaded)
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

    private fun updateBusyUi(busy: Boolean) {
        sendButton.isEnabled = !busy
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
