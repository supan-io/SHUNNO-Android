package com.shunno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.FilesSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FilesActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var settings: FilesSettings
    private lateinit var adapter: FilesAdapter
    private lateinit var filesList: RecyclerView
    private lateinit var emptyState: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptyMessage: TextView
    private lateinit var pathText: TextView
    private lateinit var searchInput: EditText
    private lateinit var pickFolderButton: MaterialButton
    private var userId: String = ""
    private val stack = ArrayList<DocumentFile>()
    private var allEntries: List<FileEntry> = emptyList()

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            saveFolder(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        settings = FilesSettings(this)

        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        userId = authStore.getUserId() ?: run {
            goToLogin()
            return
        }

        setContentView(R.layout.activity_files)
        filesList = findViewById(R.id.filesList)
        emptyState = findViewById(R.id.emptyState)
        emptyTitle = findViewById(R.id.emptyTitle)
        emptyMessage = findViewById(R.id.emptyMessage)
        pathText = findViewById(R.id.pathText)
        searchInput = findViewById(R.id.searchInput)
        pickFolderButton = findViewById(R.id.pickFolderButton)

        val backButton = findViewById<TextView>(R.id.backButton)
        val changeFolderButton = findViewById<TextView>(R.id.changeFolderButton)

        adapter = FilesAdapter(
            onFolderClick = { entry -> enterFolder(entry) },
            onFileMenu = { entry -> showFileMenu(entry) }
        )
        filesList.layoutManager = LinearLayoutManager(this)
        filesList.adapter = adapter

        backButton.setOnClickListener { goUp() }
        changeFolderButton.setOnClickListener { launchFolderPicker() }
        pickFolderButton.setOnClickListener { launchFolderPicker() }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        if (!::adapter.isInitialized) return
        if (stack.isNotEmpty()) {
            loadCurrent()
        } else {
            openSavedFolderOrShowEmpty()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) {
            goUp()
        } else {
            super.onBackPressed()
        }
    }

    private fun launchFolderPicker() {
        try {
            pickFolder.launch(null)
        } catch (_: Exception) {
            showMessage(
                "Folder picker khola jai nai",
                "Folder picker khola jai nai. Abar try korun.\n(Could not open the folder picker. Try again.)"
            )
        }
    }

    private fun saveFolder(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
        }
        settings.setFolderUri(userId, uri.toString())
        val root = DocumentFile.fromTreeUri(this, uri)
        stack.clear()
        if (root == null) {
            showNoFolder("Folder khole jai nai. Abar pick korun.\n(Could not open the folder. Pick it again.)")
            return
        }
        stack.add(root)
        searchInput.setText("")
        searchInput.visibility = View.VISIBLE
        pickFolderButton.visibility = View.GONE
    }

    private fun openSavedFolderOrShowEmpty() {
        val saved = settings.getFolderUri(userId)
        if (saved.isNullOrBlank()) {
            showNoFolder(null)
            return
        }
        val root = DocumentFile.fromTreeUri(this, Uri.parse(saved))
        if (root == null) {
            showNoFolder("Folder access pawa jai nai. Abar pick korun.\n(Could not open the saved folder. Pick it again.)")
            return
        }
        stack.clear()
        stack.add(root)
        searchInput.visibility = View.VISIBLE
        pickFolderButton.visibility = View.GONE
        loadCurrent()
    }

    private fun showNoFolder(error: String?) {
        stack.clear()
        allEntries = emptyList()
        adapter.submit(emptyList())
        filesList.visibility = View.GONE
        emptyState.visibility = View.VISIBLE
        pathText.text = "Kono folder pick kora nai"
        searchInput.visibility = View.GONE
        pickFolderButton.visibility = View.VISIBLE
        if (error != null) {
            emptyTitle.text = "Folder pawa jai nai"
            emptyMessage.text = error
        } else {
            emptyTitle.text = "No folder picked"
            emptyMessage.text =
                "Kono folder pick kora nai.\nPhone theke folder choose korte Pick folder tap korun.\n(Tap Pick folder to choose a folder from your phone.)"
        }
    }

    private fun loadCurrent() {
        val current = stack.lastOrNull() ?: return
        pathText.text = buildPath()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val entries = current.listFiles().mapNotNull { doc ->
                        val name = doc.name ?: return@mapNotNull null
                        val isDir = doc.isDirectory
                        FileEntry(
                            doc = doc,
                            name = name,
                            isDirectory = isDir,
                            size = if (isDir) 0L else doc.length(),
                            modified = doc.lastModified(),
                            mime = doc.type
                        )
                    }.sortedWith(
                        compareBy<FileEntry>({ !it.isDirectory }, { it.name.lowercase() })
                    )
                    Result.success(entries)
                } catch (e: Exception) {
                    Result.failure<List<FileEntry>>(e)
                }
            }
            if (current !== stack.lastOrNull()) return@launch
            result.onSuccess { entries ->
                allEntries = entries
                applyFilter()
            }.onFailure {
                allEntries = emptyList()
                adapter.submit(emptyList())
                filesList.visibility = View.GONE
                emptyState.visibility = View.VISIBLE
                emptyTitle.text = "Folder pora jai nai"
                emptyMessage.text =
                    "Ei folder pora jai nai. Abar try korun ba Change folder tap korun.\n(Could not read this folder. Try again or tap Change folder.)"
            }
        }
    }

    private fun applyFilter() {
        if (!::adapter.isInitialized || stack.isEmpty()) return
        val query = searchInput.text.toString().trim()
        val shown = if (query.isEmpty()) {
            allEntries
        } else {
            allEntries.filter { it.name.contains(query, ignoreCase = true) }
        }
        adapter.submit(shown)
        if (shown.isEmpty()) {
            filesList.visibility = View.GONE
            emptyState.visibility = View.VISIBLE
            if (allEntries.isEmpty()) {
                emptyTitle.text = "Ei folder khali"
                emptyMessage.text = "This folder is empty.\nEi folder e kono file ba folder nai."
            } else {
                emptyTitle.text = "Kichu pawa jai nai"
                emptyMessage.text =
                    "No files match \"$query\".\nOnno nam diye search korun. (Try another name.)"
            }
        } else {
            emptyState.visibility = View.GONE
            filesList.visibility = View.VISIBLE
        }
    }

    private fun buildPath(): String {
        return stack.joinToString(" / ") { it.name ?: "?" }
    }

    private fun enterFolder(entry: FileEntry) {
        stack.add(entry.doc)
        searchInput.setText("")
        loadCurrent()
    }

    private fun goUp() {
        if (stack.size > 1) {
            stack.removeAt(stack.size - 1)
            searchInput.setText("")
            loadCurrent()
        } else {
            finish()
        }
    }

    private fun showFileMenu(entry: FileEntry) {
        val options = arrayOf("Open with another app", "Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openFile(entry)
                    1 -> showRenameDialog(entry)
                    2 -> confirmDelete(entry)
                }
            }
            .show()
    }

    private fun openFile(entry: FileEntry) {
        val mime = entry.mime?.takeIf { it.isNotBlank() } ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(entry.doc.uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (_: Exception) {
            showMessage(
                "File khola jai nai",
                "Ei file khola jai nai. Ei type er file er jonno app pawa jai nai.\n(Cannot open this file. No app found for this file type.)"
            )
        }
    }

    private fun showRenameDialog(entry: FileEntry) {
        val input = EditText(this).apply {
            setText(entry.name)
            setSelection(entry.name.length)
            setSingleLine(true)
        }
        val density = resources.displayMetrics.density
        val container = FrameLayout(this).apply {
            setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Notun nam din (Rename)")
            .setView(container)
            .setPositiveButton("Rename") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty() || newName == entry.name) return@setPositiveButton
                if (newName.contains("/")) {
                    showMessage(
                        "Nam thik nai",
                        "File nam e / dewa jabe na. Onno nam din.\n(A file name cannot contain /.)"
                    )
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            entry.doc.renameTo(newName)
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (ok) {
                        loadCurrent()
                    } else {
                        showMessage(
                            "Rename hoye nai",
                            "Rename hoye nai. Onno nam try korun.\n(Could not rename. Try another name.)"
                        )
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(entry: FileEntry) {
        AlertDialog.Builder(this)
            .setTitle("File delete korben?")
            .setMessage(
                "${entry.name}\n\nEi file delete hoye jabe. Ferot asbe na.\n(Delete this file? It cannot be undone.)"
            )
            .setPositiveButton("Delete") { _, _ -> deleteEntry(entry) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteEntry(entry: FileEntry) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    entry.doc.delete()
                } catch (_: Exception) {
                    false
                }
            }
            if (ok) {
                loadCurrent()
            } else {
                showMessage(
                    "Delete hoye nai",
                    "File delete hoye nai. Abar try korun.\n(Could not delete the file. Try again.)"
                )
            }
        }
    }

    private fun showMessage(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }
}
