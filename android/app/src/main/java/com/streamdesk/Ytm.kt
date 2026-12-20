package com.streamdesk

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Tên hiển thị của nguồn nhạc. */
fun sourceName(source: String) = when (source) {
    "yt" -> "YouTube"
    "sc" -> "SoundCloud"
    else -> "YouTube Music"
}

/** Một bài trong hàng chờ / kết quả tìm kiếm (YouTube Music, YouTube hoặc SoundCloud). */
data class Track(val vid: String, val title: String, val artist: String, val len: String, val thumb: String)

data class Playlist(val id: String, val title: String, val sub: String)

/** Trạng thái do extension Chrome gửi về. available = false khi chưa mở YouTube Music / chưa cài extension. */
data class YtmQueue(
    val available: Boolean = false,
    /** ytm = YouTube Music, yt = YouTube, sc = SoundCloud. */
    val source: String = "ytm",
    val items: List<Track> = emptyList(),
    val current: Int = -1,
    val playlists: List<Playlist> = emptyList(),
)

data class YtmPos(val pos: Int = 0, val dur: Int = 0, val paused: Boolean = true)

data class YtmResults(val q: String = "", val items: List<Track> = emptyList(), val loading: Boolean = false, val error: Boolean = false)

internal fun JSONArray?.tracks(): List<Track> {
    if (this == null) return emptyList()
    return (0 until length()).map {
        val o = getJSONObject(it)
        Track(o.optString("vid"), o.optString("title"), o.optString("artist"), o.optString("len"), o.optString("thumb"))
    }
}

internal fun JSONObject.toQueue() = YtmQueue(
    available = optBoolean("available"),
    source = optString("source", "ytm").ifBlank { "ytm" },
    items = optJSONArray("items").tracks(),
    current = optInt("current", -1),
    playlists = optJSONArray("playlists")?.let { a ->
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Playlist(o.optString("id"), o.optString("title"), o.optString("sub"))
        }
    } ?: emptyList(),
)

/** Tải ảnh bìa nhỏ từ internet, có bộ nhớ đệm. */
object Thumbs {
    private val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    private val cache = LruCache<String, ImageBitmap>(160)

    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    val bytes = r.body.bytes()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }.getOrNull()?.also { cache.put(url, it) }
        }
    }
}
