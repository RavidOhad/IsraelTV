package com.israeltv.app

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var grid: RecyclerView
    private lateinit var clock: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val adapter = ChannelAdapter { openChannel(it) }

    private val clockTick = object : Runnable {
        override fun run() {
            clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            handler.postDelayed(this, 15_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        grid = findViewById(R.id.grid)
        clock = findViewById(R.id.clock)
        grid.layoutManager = GridLayoutManager(this, 4)
        grid.adapter = adapter

        findViewById<Button>(R.id.settingsBtn).setOnClickListener { showSettings() }
        reload()
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockTick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockTick)
    }

    private fun reload() {
        thread {
            val ok = ChannelRepository.load(applicationContext)
            runOnUiThread {
                adapter.submit(ChannelRepository.channels)
                if (!ok) Toast.makeText(this, R.string.playlist_failed, Toast.LENGTH_LONG).show()
                grid.post { grid.getChildAt(0)?.findViewById<View>(R.id.card)?.requestFocus() }
            }
        }
    }

    private fun openChannel(index: Int) {
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, index))
    }

    private fun showSettings() {
        val input = EditText(this).apply {
            setText(ChannelRepository.playlistUrl(this@MainActivity))
            hint = "https://example.com/playlist.m3u"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.playlist_title)
            .setMessage(R.string.playlist_msg)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                ChannelRepository.setPlaylistUrl(this, input.text.toString())
                reload()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** כפתור התפריט בשלט פותח את ההגדרות */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showSettings(); return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

class ChannelAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    private var items: List<Channel> = emptyList()

    fun submit(list: List<Channel>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val card: View = v.findViewById(R.id.card)
        val badge: TextView = v.findViewById(R.id.badge)
        val name: TextView = v.findViewById(R.id.name)
        val category: TextView = v.findViewById(R.id.category)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_channel, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val ch = items[position]
        h.badge.text = ch.number.toString()
        (h.badge.background.mutate() as? GradientDrawable)?.setColor(ch.color)
        h.name.text = ch.name
        h.category.text = ch.category
        h.card.setOnClickListener { onClick(h.bindingAdapterPosition) }
        h.card.setOnFocusChangeListener { v, has ->
            val s = if (has) 1.08f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
    }
}
