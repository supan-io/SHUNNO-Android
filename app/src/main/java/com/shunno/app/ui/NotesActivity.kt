package com.shunno.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.Note
import com.shunno.app.data.NotesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NotesActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var repository: NotesRepository
    private lateinit var adapter: NotesAdapter
    private lateinit var notesList: RecyclerView
    private lateinit var emptyState: View
    private var userId: String = ""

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

        setContentView(R.layout.activity_notes)
        notesList = findViewById(R.id.notesList)
        emptyState = findViewById(R.id.emptyState)
        val backButton = findViewById<TextView>(R.id.backButton)
        val newNoteButton = findViewById<MaterialButton>(R.id.newNoteButton)

        adapter = NotesAdapter(
            onClick = { note -> openNote(note.id) },
            onDelete = { note -> confirmDelete(note) }
        )
        notesList.layoutManager = LinearLayoutManager(this)
        notesList.adapter = adapter

        backButton.setOnClickListener { finish() }
        newNoteButton.setOnClickListener { openNote(-1L) }
    }

    override fun onResume() {
        super.onResume()
        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        if (::adapter.isInitialized) {
            loadNotes()
        }
    }

    private fun loadNotes() {
        lifecycleScope.launch {
            val notes = withContext(Dispatchers.IO) {
                repository.getNotes(userId)
            }
            adapter.submit(notes)
            val isEmpty = notes.isEmpty()
            emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            notesList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }
    }

    private fun confirmDelete(note: Note) {
        AlertDialog.Builder(this)
            .setTitle("Note delete korben?")
            .setMessage("Ei note delete hoye jabe. Ferot asbe na.\n(Delete this note? It cannot be undone.)")
            .setPositiveButton("Delete") { _, _ -> deleteNote(note) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteNote(note: Note) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteNote(note.id, userId)
            }
            loadNotes()
        }
    }

    private fun openNote(noteId: Long) {
        startActivity(
            Intent(this, NoteEditorActivity::class.java)
                .putExtra(NoteEditorActivity.EXTRA_NOTE_ID, noteId)
        )
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }
}
