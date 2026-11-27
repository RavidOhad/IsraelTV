package com.israeltv.app

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class Channel(
    val number: Int,
    val name: String,
    val category: String,
    val color: Int,
    /** קישור HLS ישיר (m3u8). ריק = אין שידור ישיר, משתמשים באתר */
    val stream: String,
    /** עמוד השידור החי באתר הרשמי – גיבוי אם השידור הישיר נכשל */
    val web: String,
) {
    val hasStream get() = stream.isNotBlank()
    val hasWeb get() = web.isNotBlank()
}

/** מחזיק את רשימת הערוצים בזיכרון כדי שגם הנגן יוכל לעבור ביניהם */
object ChannelRepository {

    private const val PREFS = "settings"
    private const val KEY_PLAYLIST = "playlist_url"

    @Volatile
    var channels: List<Channel> = emptyList()
        private set

    fun playlistUrl(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PLAYLIST, "") ?: ""

    fun setPlaylistUrl(ctx: Context, url: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_PLAYLIST, url.trim()).apply()
    }

    /** טוען את הערוצים המובנים + רשימת M3U אופציונלית. רץ ברקע. מחזיר true אם הרשימה הנוספת נטענה (או לא הוגדרה) */
    fun load(ctx: Context): Boolean {
        val builtIn = loadBuiltIn(ctx)
        var extra = emptyList<Channel>()
        var ok = true
        val url = playlistUrl(ctx)
        if (url.isNotBlank()) {
            try {
                val used = builtIn.map { it.number }.toMutableSet()
                extra = parseM3u(download(url), used)
            } catch (e: Exception) {
                ok = false
            }
        }
        channels = (builtIn + extra).sortedBy { it.number }
        return ok
    }

    private fun loadBuiltIn(ctx: Context): List<Channel> {
        val text = ctx.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val arr = JSONArray(text)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Channel(
                number = o.getInt("number"),
                name = o.getString("name"),
                category = o.optString("category"),
                color = parseColor(o.optString("color")),
                stream = o.optString("stream"),
                web = o.optString("web"),
            )
        }
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", PlayerActivity.USER_AGENT)
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    /** מפענח רשימת M3U פשוטה (#EXTINF ואחריו קישור) */
    private fun parseM3u(text: String, used: MutableSet<Int>): List<Channel> {
        val result = mutableListOf<Channel>()
        var pendingName: String? = null
        var pendingGroup = ""
        var pendingNumber: Int? = null
        var next = 200
        val palette = listOf("#455A64", "#00796B", "#5E35B1", "#C2185B", "#EF6C00", "#1565C0")

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingName = line.substringAfterLast(',').trim()
                pendingGroup = Regex("group-title=\"([^\"]*)\"").find(line)?.groupValues?.get(1) ?: ""
                pendingNumber = Regex("tvg-chno=\"(\\d+)\"").find(line)?.groupValues?.get(1)?.toIntOrNull()
            } else if (line.isNotEmpty() && !line.startsWith("#") && pendingName != null) {
                var num = pendingNumber ?: next
                while (num in used) num++
                used += num
                if (num >= next) next = num + 1
                result += Channel(
                    number = num,
                    name = pendingName,
                    category = pendingGroup.ifBlank { "רשימה נוספת" },
                    color = parseColor(palette[result.size % palette.size]),
                    stream = line,
                    web = "",
                )
                pendingName = null
            }
        }
        return result
    }

    private fun parseColor(s: String): Int =
        try { Color.parseColor(s) } catch (e: Exception) { Color.parseColor("#455A64") }
}
