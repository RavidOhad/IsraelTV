package com.israeltv.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_INDEX = "index"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
        private const val INFO_MS = 4_000L
        private const val NUMBER_MS = 1_800L
    }

    private lateinit var playerView: PlayerView
    private lateinit var infoBar: View
    private lateinit var infoNumber: TextView
    private lateinit var infoName: TextView
    private lateinit var infoStatus: TextView
    private lateinit var numberInput: TextView

    private var player: ExoPlayer? = null
    private var index = 0
    private var retried = false
    private val typed = StringBuilder()
    private val handler = Handler(Looper.getMainLooper())

    private val hideInfo = Runnable { infoBar.visibility = View.GONE }
    private val commitNumber = Runnable { jumpToTypedNumber() }

    private val channels get() = ChannelRepository.channels

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        playerView = findViewById(R.id.playerView)
        infoBar = findViewById(R.id.infoBar)
        infoNumber = findViewById(R.id.infoNumber)
        infoName = findViewById(R.id.infoName)
        infoStatus = findViewById(R.id.infoStatus)
        numberInput = findViewById(R.id.numberInput)

        if (channels.isEmpty()) { finish(); return }
        index = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, channels.lastIndex)
    }

    override fun onStart() {
        super.onStart()
        if (channels.isEmpty()) return
        player = ExoPlayer.Builder(this).build().also { p ->
            playerView.player = p
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) {
                        retried = false
                        infoStatus.text = "בשידור חי"
                        handler.removeCallbacks(hideInfo)
                        handler.postDelayed(hideInfo, INFO_MS)
                    }
                }

                override fun onPlayerError(error: PlaybackException) = handleError()
            })
        }
        play(index)
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }

    private fun play(i: Int) {
        index = (i + channels.size) % channels.size
        val ch = channels[index]
        retried = false
        showInfo(ch, getString(R.string.loading))

        if (!ch.hasStream) {
            openWeb(ch)
            return
        }

        val dataSource = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val item = MediaItem.Builder()
            .setUri(ch.stream)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()

        player?.apply {
            setMediaSource(HlsMediaSource.Factory(dataSource).createMediaSource(item))
            prepare()
            playWhenReady = true
        }
    }

    /** ניסיון חוזר אחד, ואחריו מעבר לאתר הרשמי (אם יש) */
    private fun handleError() {
        val ch = channels[index]
        if (!retried) {
            retried = true
            showInfo(ch, getString(R.string.retrying))
            handler.postDelayed({
                player?.apply { prepare(); playWhenReady = true }
            }, 1_500)
            return
        }
        if (ch.hasWeb) {
            Toast.makeText(this, R.string.trying_web, Toast.LENGTH_SHORT).show()
            openWeb(ch)
        } else {
            showInfo(ch, getString(R.string.error_stream), autoHide = false)
        }
    }

    private fun openWeb(ch: Channel) {
        player?.stop()
        if (!ch.hasWeb) {
            showInfo(ch, getString(R.string.error_stream), autoHide = false)
            return
        }
        startActivity(
            Intent(this, WebPlayerActivity::class.java)
                .putExtra(WebPlayerActivity.EXTRA_URL, ch.web)
                .putExtra(WebPlayerActivity.EXTRA_INDEX, index)
        )
        finish()
    }

    private fun showInfo(ch: Channel, status: String, autoHide: Boolean = true) {
        infoNumber.text = ch.number.toString()
        infoName.text = ch.name
        infoStatus.text = status
        infoBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideInfo)
        if (autoHide) handler.postDelayed(hideInfo, INFO_MS * 2)
    }

    private fun jumpToTypedNumber() {
        val n = typed.toString().toIntOrNull()
        typed.clear()
        numberInput.visibility = View.GONE
        val target = channels.indexOfFirst { it.number == n }
        if (target >= 0) play(target)
        else Toast.makeText(this, "אין ערוץ $n", Toast.LENGTH_SHORT).show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> { play(index + 1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> { play(index - 1); return true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_INFO -> {
                showInfo(channels[index], infoStatus.text.toString()); return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                player?.let { it.playWhenReady = !it.playWhenReady }; return true
            }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                typed.append(keyCode - KeyEvent.KEYCODE_0)
                numberInput.text = typed.toString()
                numberInput.visibility = View.VISIBLE
                handler.removeCallbacks(commitNumber)
                if (typed.length >= 3) jumpToTypedNumber() else handler.postDelayed(commitNumber, NUMBER_MS)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
