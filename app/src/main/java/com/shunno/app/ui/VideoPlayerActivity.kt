package com.shunno.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.google.android.material.button.MaterialButton
import com.shunno.app.R
import com.shunno.app.auth.AuthStore
import com.shunno.app.data.VideosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class VideoPlayerActivity : AppCompatActivity() {
    private lateinit var authStore: AuthStore
    private lateinit var repository: VideosRepository
    private lateinit var playerView: PlayerView
    private lateinit var topBar: View
    private lateinit var bottomBar: View
    private lateinit var errorOverlay: View
    private lateinit var errorText: TextView
    private lateinit var titleText: TextView
    private lateinit var playPauseButton: MaterialButton
    private lateinit var seekBar: SeekBar
    private lateinit var timeText: TextView
    private var player: ExoPlayer? = null
    private var videoId: Long = -1L
    private var userId: String = ""
    private var started = false
    private var userSeeking = false
    private var pendingPosition: Long = 0L
    private var pendingPlayWhenReady: Boolean = true
    private var progressHandler: Handler? = null

    private val progressRunnable = object : Runnable {
        override fun run() {
            val p = player
            if (p != null) {
                val duration = p.duration.coerceAtLeast(0L)
                val position = p.currentPosition.coerceAtLeast(0L)
                if (!userSeeking && duration > 0) {
                    seekBar.progress = ((position * SEEK_MAX) / duration).toInt()
                }
                timeText.text = formatTime(position) + " / " + formatTime(duration)
            }
            progressHandler?.postDelayed(this, 250L)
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
        videoId = intent.getLongExtra(EXTRA_VIDEO_ID, -1L)
        pendingPosition = savedInstanceState?.getLong(KEY_POSITION, 0L) ?: 0L
        pendingPlayWhenReady = savedInstanceState?.getBoolean(KEY_PLAYING, true) ?: true

        setContentView(R.layout.activity_video_player)
        playerView = findViewById(R.id.playerView)
        topBar = findViewById(R.id.topBar)
        bottomBar = findViewById(R.id.bottomBar)
        errorOverlay = findViewById(R.id.errorOverlay)
        errorText = findViewById(R.id.errorText)
        titleText = findViewById(R.id.titleText)
        playPauseButton = findViewById(R.id.playPauseButton)
        seekBar = findViewById(R.id.seekBar)
        timeText = findViewById(R.id.timeText)

        val backButton = findViewById<TextView>(R.id.backButton)
        val errorBackButton = findViewById<MaterialButton>(R.id.errorBackButton)

        backButton.setOnClickListener { finish() }
        errorBackButton.setOnClickListener { finish() }
        playPauseButton.setOnClickListener { togglePlay() }

        seekBar.max = SEEK_MAX
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val p = player ?: return
                val duration = p.duration
                if (duration > 0) {
                    timeText.text =
                        formatTime((duration * progress) / SEEK_MAX) + " / " + formatTime(duration)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar?) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(bar: SeekBar?) {
                userSeeking = false
                val p = player ?: return
                val duration = p.duration
                if (duration > 0) {
                    p.seekTo((duration * (bar?.progress ?: 0)) / SEEK_MAX)
                }
            }
        })

        progressHandler = Handler(Looper.getMainLooper())
    }

    override fun onStart() {
        super.onStart()
        started = true
        progressHandler?.post(progressRunnable)
        preparePlayback()
    }

    override fun onStop() {
        super.onStop()
        started = false
        progressHandler?.removeCallbacksAndMessages(null)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        player?.let { p ->
            pendingPosition = p.currentPosition.coerceAtLeast(0L)
            pendingPlayWhenReady = p.playWhenReady
        }
        releasePlayer()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_POSITION, pendingPosition)
        outState.putBoolean(KEY_PLAYING, pendingPlayWhenReady)
    }

    override fun onDestroy() {
        super.onDestroy()
        progressHandler?.removeCallbacksAndMessages(null)
        releasePlayer()
    }

    private fun preparePlayback() {
        if (videoId <= 0L) {
            showError("Video pawa jai nai. Notun kore pick korun.\n(Video not found. Pick it again.)")
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val video = repository.getVideo(videoId, userId)
                    ?: return@withContext PlaybackResult.Error(
                        "Video pawa jai nai. Notun kore pick korun.\n(Video not found. Pick it again.)"
                    )
                val uri = Uri.parse(video.uri)
                try {
                    contentResolver.openFileDescriptor(uri, "r")?.close()
                        ?: return@withContext PlaybackResult.Error(
                            "Video file pawa jai nai. File delete ba move hoye geche. Abar pick korun.\n(Video file not found. Pick the video again.)"
                        )
                } catch (_: SecurityException) {
                    return@withContext PlaybackResult.Error(
                        "Ei video porar permission nai. Abar pick korun.\n(No permission to read this video. Pick it again.)"
                    )
                } catch (_: Exception) {
                    return@withContext PlaybackResult.Error(
                        "Video file pawa jai nai. File delete ba move hoye geche. Abar pick korun.\n(Video file not found. Pick the video again.)"
                    )
                }
                PlaybackResult.Ready(video.name, uri)
            }
            if (!started) return@launch
            when (result) {
                is PlaybackResult.Ready -> startPlayer(result.name, result.uri)
                is PlaybackResult.Error -> showError(result.message)
            }
        }
    }

    private fun startPlayer(name: String, uri: Uri) {
        titleText.text = name
        errorOverlay.visibility = View.GONE
        playerView.visibility = View.VISIBLE
        topBar.visibility = View.VISIBLE
        bottomBar.visibility = View.VISIBLE

        releasePlayer()
        val exo = ExoPlayer.Builder(this).build()
        player = exo
        playerView.player = exo
        exo.setMediaItem(MediaItem.fromUri(uri), pendingPosition)
        exo.playWhenReady = pendingPlayWhenReady
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    exo.playWhenReady = false
                }
                updatePlayButton()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayButton()
                if (isPlaying) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                showError(playbackErrorMessage(error))
            }
        })
        exo.prepare()
        updatePlayButton()
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0)
        }
        p.playWhenReady = !p.playWhenReady
        updatePlayButton()
    }

    private fun updatePlayButton() {
        playPauseButton.text = if (player?.playWhenReady == true) "Pause" else "Play"
    }

    private fun showError(message: String) {
        errorText.text = message
        errorOverlay.visibility = View.VISIBLE
        playerView.visibility = View.GONE
        topBar.visibility = View.GONE
        bottomBar.visibility = View.GONE
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        releasePlayer()
    }

    private fun releasePlayer() {
        playerView.player = null
        player?.release()
        player = null
    }

    private fun playbackErrorMessage(error: PlaybackException): String {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "Video file pawa jai nai. File delete ba move hoye geche. Abar pick korun.\n(Video file not found. Pick the video again.)"

            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                "Ei video porar permission nai. Abar pick korun.\n(No permission to read this video. Pick it again.)"

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "Ei format chala jabe na. Onno video try korun.\n(Cannot play this format. Try another video.)"

            else ->
                "Video chala jai nai. Abar try korun.\n(Could not play this video. Try again.)"
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    private fun goToLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private sealed class PlaybackResult {
        data class Ready(val name: String, val uri: Uri) : PlaybackResult()
        data class Error(val message: String) : PlaybackResult()
    }

    companion object {
        const val EXTRA_VIDEO_ID = "video_id"
        private const val KEY_POSITION = "position"
        private const val KEY_PLAYING = "playing"
        private const val SEEK_MAX = 1000
    }
}
