package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.auth.OAuthClient
import com.shunno.app.data.ChatRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ConversationsActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var oauth: OAuthClient
    private lateinit var repository: ChatRepository
    private lateinit var adapter: ConversationsAdapter
    private lateinit var conversationsList: RecyclerView
    private lateinit var emptyState: View
    private lateinit var logoutButton: TextView
    private var userId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        oauth = OAuthClient(authStore)
        repository = ChatRepository(this)

        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        userId = authStore.getUserId() ?: run {
            goToLogin()
            return
        }

        setContentView(R.layout.activity_conversations)
        conversationsList = findViewById(R.id.conversationsList)
        emptyState = findViewById(R.id.emptyState)
        logoutButton = findViewById(R.id.logoutButton)

        val accountText = findViewById<TextView>(R.id.accountText)
        accountText.text = "Signed in as ${authStore.getEmail() ?: "your account"}"

        adapter = ConversationsAdapter { conversation ->
            openChat(conversation.id)
        }
        conversationsList.layoutManager = LinearLayoutManager(this)
        conversationsList.adapter = adapter

        findViewById<View>(R.id.newChatButton).setOnClickListener {
            openChat(-1L)
        }
        findViewById<View>(R.id.notebookButton).setOnClickListener {
            startActivity(Intent(this, NotesActivity::class.java))
        }
        findViewById<View>(R.id.videoButton).setOnClickListener {
            startActivity(Intent(this, VideosActivity::class.java))
        }
        findViewById<View>(R.id.filesButton).setOnClickListener {
            startActivity(Intent(this, FilesActivity::class.java))
        }
        logoutButton.setOnClickListener {
            logoutButton.isEnabled = false
            logout()
        }

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { oauth.refreshIfNeeded() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        if (::adapter.isInitialized) {
            loadConversations()
        }
    }

    private fun loadConversations() {
        lifecycleScope.launch {
            val conversations = withContext(Dispatchers.IO) {
                repository.getConversations(userId)
            }
            adapter.submit(conversations)
            val isEmpty = conversations.isEmpty()
            emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            conversationsList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }
    }

    private fun openChat(conversationId: Long) {
        startActivity(
            Intent(this, ChatActivity::class.java)
                .putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId)
        )
    }

    private fun logout() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                oauth.logout()
            }
            goToLogin()
        }
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }
}
