package com.shunno.app.ui

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.VideosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideosActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var repository: VideosRepository
    private lateinit var adapter: VideosAdapter
    private lateinit var videosList: RecyclerView
    private lateinit var emptyState: View
    private var userId: String = ""

    private val pickVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importVideo(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authStore = AuthStore(this)
        repository = VideosRepository(this)

        if (!authStore.isLoggedIn()) {
            goToLogin()
            return
        }
        userId = authStore.getUserId() ?: run {
            goToLogin()
            return
        }

        setContentView(R.layout.activity_videos)
        videosList = findViewById(R.id.videosList)
        emptyState = findViewById(R.id.emptyState)
        val backButton = findViewById<TextView>(R.id.backButton)
        val pickButton = findViewById<MaterialButton>(R.id.pickVideoButton)

        adapter = VideosAdapter { video -> openVideo(video.id) }
        videosList.layoutManager = LinearLayoutManager(this)
        videosList.adapter = adapter

        backButton.setOnClickListener { finish() }
        pickButton.setOnClickListener {
            try {
                pickVideo.launch(arrayOf("video/*"))
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "File picker khola jai nai. Abar try korun. (Could not open the file picker.)",
                    Toast.LENGTH_LONG
                ).show()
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
            loadVideos()
        }
    }

    private fun importVideo(uri: Uri) {
        lifecycleScope.launch {
            val added = withContext(Dispatchers.IO) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Some providers do not offer a lasting permission. Playback may still work.
                }

                var name = "Video"
                var size = 0L
                try {
                    contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                                cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let {
                                    name = it
                                }
                            }
                            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                                size = cursor.getLong(sizeIndex)
                            }
                        }
                    }
                } catch (_: Exception) {
                }

                var duration = 0L
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(this@VideosActivity, uri)
                    duration = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                } catch (_: Exception) {
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }

                try {
                    repository.addVideo(userId, uri.toString(), name, duration, size)
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (added) {
                loadVideos()
            } else {
                Toast.makeText(
                    this@VideosActivity,
                    "Video add hoye nai. Abar try korun. (Could not add the video. Try again.)",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun loadVideos() {
        lifecycleScope.launch {
            val videos = withContext(Dispatchers.IO) {
                repository.getVideos(userId)
            }
            adapter.submit(videos)
            val isEmpty = videos.isEmpty()
            emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            videosList.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }
    }

    private fun openVideo(videoId: Long) {
        startActivity(
            Intent(this, VideoPlayerActivity::class.java)
                .putExtra(VideoPlayerActivity.EXTRA_VIDEO_ID, videoId)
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
