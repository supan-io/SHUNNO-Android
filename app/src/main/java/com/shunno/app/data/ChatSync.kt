package com.shunno.app.data

import android.content.Context
import com.shunno.app.auth.AuthStore
import com.shunno.app.auth.OAuthClient
import com.shunno.app.net.ChatSyncApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Syncs chats with public.shunno_chats in Supabase (the same table the web app uses).
// SQLite stays the offline copy. Every function is quiet on errors: the chat UI keeps working.
// No polling: sync runs when the chat list opens, and writes run on send and delete.
object ChatSync {
    private val mutex = Mutex()

    // Load local chats first, then push unsent local changes and pull the server list.
    suspend fun syncAll(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { syncAllLocked(context) }
        }
    }

    // Push one chat after a message is saved.
    suspend fun pushConversation(context: Context, conversationId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val auth = AuthStore(context)
                if (!auth.isLoggedIn()) return@runCatching
                val userId = auth.getUserId() ?: return@runCatching
                val token = freshToken(auth) ?: return@runCatching
                val repository = ChatRepository(context)
                val snapshot = repository.getSnapshot(conversationId, userId) ?: return@runCatching
                if (ChatSyncApi().upsertChat(token, userId, snapshot)) {
                    repository.markSynced(snapshot.remoteId, snapshot.updatedAt)
                }
            }
        }
    }

    // Delete one chat on the phone first, then on the server. A failed server delete is retried later.
    suspend fun deleteConversation(context: Context, conversationId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val auth = AuthStore(context)
                val userId = auth.getUserId() ?: return@runCatching
                val repository = ChatRepository(context)
                val remoteId = repository.getRemoteId(conversationId, userId)
                repository.deleteConversation(conversationId, userId)
                if (remoteId.isNullOrBlank()) return@runCatching
                val token = if (auth.isLoggedIn()) freshToken(auth) else null
                if (token == null || !ChatSyncApi().deleteChat(token, userId, remoteId)) {
                    repository.queuePendingDelete(remoteId)
                }
            }
        }
    }

    suspend fun deleteAll(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val auth = AuthStore(context)
                val userId = auth.getUserId() ?: return@runCatching
                val repository = ChatRepository(context)
                val remoteIds = repository.getRemoteIds(userId)
                repository.deleteAllConversations(userId)
                if (remoteIds.isEmpty()) return@runCatching
                val token = if (auth.isLoggedIn()) freshToken(auth) else null
                if (token == null || !ChatSyncApi().deleteAllChats(token, userId)) {
                    remoteIds.forEach { repository.queuePendingDelete(it) }
                }
            }
        }
    }

    private fun syncAllLocked(context: Context) {
        val auth = AuthStore(context)
        if (!auth.isLoggedIn()) return
        val userId = auth.getUserId() ?: return
        val token = freshToken(auth) ?: return
        val repository = ChatRepository(context)
        val api = ChatSyncApi()

        // 1. Finish deletes that failed earlier (for example while offline).
        val pendingDeletes = repository.getPendingDeletes().toMutableSet()
        for (remoteId in pendingDeletes.toList()) {
            if (api.deleteChat(token, userId, remoteId)) {
                repository.clearPendingDelete(remoteId)
                pendingDeletes.remove(remoteId)
            }
        }

        // 2. Push local chats that changed on this phone (new chats, new messages, old local chats).
        repository.assignMissingRemoteIds(userId)
        for (snapshot in repository.getPendingSnapshots(userId)) {
            if (api.upsertChat(token, userId, snapshot)) {
                repository.markSynced(snapshot.remoteId, snapshot.updatedAt)
            }
        }

        // 3. Pull the server list. If it fails, keep local data and try again next time.
        val remoteChats = api.listChats(token) ?: return
        for (chat in remoteChats) {
            if (chat.id in pendingDeletes) continue
            repository.applyServerChat(chat, userId)
        }

        // 4. Remove local copies of chats that were deleted on the web.
        repository.deleteLocalNotOnServer(userId, remoteChats.map { it.id }.toSet())
    }

    private fun freshToken(auth: AuthStore): String? {
        if (!auth.isLoggedIn()) return null
        if (auth.isExpired()) {
            runCatching { OAuthClient(auth).refreshIfNeeded() }
        }
        return auth.getAccessToken()?.takeIf { it.isNotBlank() }
    }
}
