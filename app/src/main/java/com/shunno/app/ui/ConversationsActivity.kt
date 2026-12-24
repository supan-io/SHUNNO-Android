package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.shunno.app.R
import com.shunno.app.ThemeManager
import com.shunno.app.auth.AuthStore
import com.shunno.app.auth.OAuthClient
import com.shunno.app.data.ChatRepository
import com.shunno.app.data.ChatSync
import com.shunno.app.data.Conversation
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
    private lateinit var deleteAllButton: TextView
    private lateinit var logoutButton: TextView
    private lateinit var themeToggle: TextView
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
        deleteAllButton = findViewById(R.id.deleteAllButton)
        logoutButton = findViewById(R.id.logoutButton)
        themeToggle = findViewById(R.id.themeToggle)

        val accountText = findViewById<TextView>(R.id.accountText)
        accountText.text = "Signed in as ${authStore.getEmail() ?: "your account"}"

        themeToggle.text = if (ThemeManager.isNight(this)) "☀️" else "🌙"
        themeToggle.setOnClickListener { ThemeManager.toggleTheme(this) }

        adapter = ConversationsAdapter(
            onClick = { conversation -> openChat(conversation.id) },
            onDelete = { conversation -> confirmDeleteConversation(conversation) }
        )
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
        deleteAllButton.setOnClickListener { confirmDeleteAll() }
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
            // Show the local chats at once, then merge the server list when it arrives.
            val local = withContext(Dispatchers.IO) {
                runCatching { repository.getConversations(userId) }.getOrDefault(emptyList())
            }
            showConversations(local)

            withContext(Dispatchers.IO) {
                ChatSync.syncAll(applicationContext)
            }
            val merged = withContext(Dispatchers.IO) {
                runCatching { repository.getConversations(userId) }.getOrDefault(local)
            }
            showConversations(merged)
        }
    }

    private fun showConversations(conversations: List<Conversation>) {
        adapter.submit(conversations)
        val isEmpty = conversations.isEmpty()
        emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        conversationsList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        deleteAllButton.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun confirmDeleteConversation(conversation: Conversation) {
        val title = conversation.title.ifBlank { "New Chat" }
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete chat?")
            .setMessage("Do you want to delete \"$title\"?\nIts messages will be removed from this phone and from your signed-in account.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> deleteConversation(conversation.id) }
            .show()
    }

    private fun deleteConversation(conversationId: Long) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                ChatSync.deleteConversation(applicationContext, conversationId)
            }
            loadConversations()
        }
    }

    private fun confirmDeleteAll() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete all chats?")
            .setMessage("This removes all chats and their messages from this phone and from your signed-in account. This cannot be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete all") { _, _ -> deleteAllConversations() }
            .show()
    }

    private fun deleteAllConversations() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                ChatSync.deleteAll(applicationContext)
            }
            loadConversations()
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
