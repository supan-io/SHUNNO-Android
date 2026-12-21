package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.NotesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NoteEditorActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var repository: NotesRepository
    private lateinit var editor: EditText
    private var noteId: Long = -1L
    private var userId: String = ""
    private var lastSavedContent: String = ""
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        repository = NotesRepository(this)

        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        userId = authStore.getUserId() ?: run {
            goToLogin()
            return
        }
        noteId = intent.getLongExtra(EXTRA_NOTE_ID, -1L)

        setContentView(R.layout.activity_note_editor)
        editor = findViewById(R.id.noteEditor)
        val backButton = findViewById<TextView>(R.id.backButton)
        val saveButton = findViewById<TextView>(R.id.saveButton)

        backButton.setOnClickListener { finish() }
        saveButton.setOnClickListener { saveFromButton() }

        if (savedInstanceState != null) {
            noteId = savedInstanceState.getLong(KEY_NOTE_ID, noteId)
            lastSavedContent = savedInstanceState.getString(KEY_SAVED_CONTENT, "")
            val content = savedInstanceState.getString(KEY_CONTENT, "")
            editor.setText(content)
            editor.setSelection(content.length)
            loaded = true
        } else if (noteId > 0L) {
            loadNote()
        } else {
            lastSavedContent = ""
            loaded = true
            editor.requestFocus()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_NOTE_ID, noteId)
        outState.putString(KEY_CONTENT, editor.text.toString())
        outState.putString(KEY_SAVED_CONTENT, lastSavedContent)
    }

    override fun onPause() {
        super.onPause()
        if (loaded) {
            persistContent()
        }
    }

    private fun loadNote() {
        lifecycleScope.launch {
            val note = withContext(Dispatchers.IO) {
                repository.getNote(noteId, userId)
            }
            if (note == null) {
                noteId = -1L
                lastSavedContent = ""
                loaded = true
                return@launch
            }
            editor.setText(note.content)
            editor.setSelection(note.content.length)
            lastSavedContent = note.content
            loaded = true
        }
    }

    private fun saveFromButton() {
        if (!loaded) return
        if (persistContent()) {
            Toast.makeText(this, "Note save hoyeche. (Note saved.)", Toast.LENGTH_SHORT).show()
            finish()
        } else {
            Toast.makeText(
                this,
                "Save hoye nai. Abar try korun. (Could not save. Try again.)",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun persistContent(): Boolean {
        if (!loaded) return false
        val content = editor.text.toString()
        if (content == lastSavedContent) return true
        if (noteId <= 0L && content.isBlank()) return true
        return try {
            if (noteId <= 0L) {
                noteId = repository.createNote(userId, content)
            } else {
                repository.updateNote(noteId, userId, content)
            }
            lastSavedContent = content
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    companion object {
        const val EXTRA_NOTE_ID = "note_id"
        private const val KEY_NOTE_ID = "note_id"
        private const val KEY_CONTENT = "note_content"
        private const val KEY_SAVED_CONTENT = "saved_content"
    }
}
