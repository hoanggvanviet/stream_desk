package com.streamdesk

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AppChannel(
    val id: String,
    val name: String,
    val volume: Float,
    val muted: Boolean,
    val active: Boolean,
)

data class Mixer(
    val masterVolume: Float = 0f,
    val masterMuted: Boolean = false,
    val apps: List<AppChannel> = emptyList(),
    val micAvailable: Boolean = false,
    val micMuted: Boolean = false,
)

enum class PlayStatus { NONE, PLAYING, PAUSED }

data class SystemState(
    val status: PlayStatus = PlayStatus.NONE,
    val title: String = "",
    val artist: String = "",
    val app: String = "",
    /** 0..1, null nếu màn hình không hỗ trợ chỉnh độ sáng. */
    val brightness: Float? = null,
)

enum class Via { USB, WIFI }

sealed interface LinkState {
    data object Searching : LinkState
    data class Connected(val via: Via, val pcName: String) : LinkState
}

/** Kết nối tới chương trình Stream Desk trên PC: ưu tiên cáp USB (adb reverse), sau đó Wi-Fi. */
class PcLink(context: Context) {
    private val prefs = context.getSharedPreferences("streamdesk", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(4, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<LinkState>(LinkState.Searching)
    val state: StateFlow<LinkState> = _state
    private val _mixer = MutableStateFlow(Mixer())
    val mixer: StateFlow<Mixer> = _mixer
    private val _icons = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val icons: StateFlow<Map<String, ImageBitmap>> = _icons
    private val _system = MutableStateFlow(SystemState())
    val system: StateFlow<SystemState> = _system
    private val _art = MutableStateFlow<ImageBitmap?>(null)
    val art: StateFlow<ImageBitmap?> = _art
    private val _ytm = MutableStateFlow(YtmQueue())
    val ytm: StateFlow<YtmQueue> = _ytm
    private val _ytmPos = MutableStateFlow(YtmPos())
    val ytmPos: StateFlow<YtmPos> = _ytmPos
    private val _results = MutableStateFlow(YtmResults())
    val results: StateFlow<YtmResults> = _results

    @Volatile private var socket: WebSocket? = null
    private var loopJob: Job? = null
    private val pendingVolume = ConcurrentHashMap<String, JSONObject>()

    val pcName: String? get() = prefs.getString(KEY_NAME, null)
    val mac: String? get() = prefs.getString(KEY_MAC, null)
    val broadcast: String? get() = prefs.getString(KEY_BROADCAST, null)

    init {
        // Gộp các lệnh kéo thanh âm lượng: tối đa ~25 lần/giây cho mỗi kênh.
        scope.launch {
            while (true) {
                delay(40)
                val ws = socket ?: continue
                for (key in pendingVolume.keys.toList()) {
                    pendingVolume.remove(key)?.let { ws.send(it.toString()) }
                }
            }
        }
    }

    fun start() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch { connectLoop() }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        socket?.cancel()
        socket = null
        _state.value = LinkState.Searching
    }

    // ---------- lệnh gửi lên PC ----------

    fun setMasterVolume(v: Float) {
        pendingVolume["master"] = JSONObject().put("type", "set_master").put("volume", v.toDouble())
    }

    fun setAppVolume(id: String, v: Float) {
        pendingVolume["app:$id"] = JSONObject().put("type", "set_app").put("id", id).put("volume", v.toDouble())
    }

    fun setMasterMuted(muted: Boolean) {
        _mixer.update { it.copy(masterMuted = muted) }
        socket?.send(JSONObject().put("type", "set_master").put("muted", muted).toString())
    }

    fun setMicMuted(muted: Boolean) {
        _mixer.update { it.copy(micMuted = muted) }
        socket?.send(JSONObject().put("type", "set_mic").put("muted", muted).toString())
    }

    fun setBrightness(v: Float) {
        _system.update { it.copy(brightness = v) }
        pendingVolume["brightness"] = JSONObject().put("type", "set_brightness").put("value", v.toDouble())
    }

    private fun ytmCmd(o: JSONObject) {
        socket?.send(o.put("type", "ytm_cmd").toString())
    }

    fun playQueue(index: Int, vid: String) {
        _ytm.update { it.copy(current = index) }
        ytmCmd(JSONObject().put("action", "play_queue").put("index", index).put("vid", vid))
    }

    fun playVideo(vid: String) = ytmCmd(JSONObject().put("action", "play_video").put("vid", vid))

    fun playPlaylist(id: String) = ytmCmd(JSONObject().put("action", "play_playlist").put("id", id))

    fun seek(sec: Int) {
        _ytmPos.update { it.copy(pos = sec) }
        ytmCmd(JSONObject().put("action", "seek").put("pos", sec))
    }

    fun search(q: String) {
        if (q.isBlank()) return
        _results.value = YtmResults(q = q, loading = true)
        socket?.send(JSONObject().put("type", "ytm_search").put("q", q).toString())
    }

    /** Xóa từ khóa và kết quả tìm kiếm cũ. */
    fun clearSearch() {
        _results.value = YtmResults()
    }

    /** play_pause, next, prev */
    fun media(action: String) {
        if (action == "play_pause") {
            _system.update {
                it.copy(status = if (it.status == PlayStatus.PLAYING) PlayStatus.PAUSED else PlayStatus.PLAYING)
            }
        }
        socket?.send(JSONObject().put("type", "media").put("action", action).toString())
    }

    /** lock, sleep, restart, shutdown */
    fun power(action: String) {
        socket?.send(JSONObject().put("type", "power").put("action", action).toString())
    }

    fun setAppMuted(id: String, muted: Boolean) {
        _mixer.update { m -> m.copy(apps = m.apps.map { if (it.id == id) it.copy(muted = muted) else it }) }
        socket?.send(JSONObject().put("type", "set_app").put("id", id).put("muted", muted).toString())
    }

    // ---------- kết nối ----------

    private suspend fun connectLoop() {
        while (currentCoroutineContext().isActive) {
            if (session("127.0.0.1", Via.USB)) continue
            val hosts = listOfNotNull(discover(), prefs.getString(KEY_HOST, null)).distinct()
            var ok = false
            for (h in hosts) {
                if (session(h, Via.WIFI)) {
                    ok = true
                    break
                }
            }
            if (!ok) delay(1500)
        }
    }

    /** Tìm PC trong mạng Wi-Fi bằng gói UDP broadcast. */
    private fun discover(): String? = try {
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 1200
            val data = DISCOVERY_MAGIC.toByteArray()
            val targets = listOfNotNull("255.255.255.255", broadcast)
            for (t in targets) {
                runCatching { s.send(DatagramPacket(data, data.size, InetAddress.getByName(t), DISCOVERY_PORT)) }
            }
            val buf = ByteArray(512)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            val j = JSONObject(String(p.data, 0, p.length))
            if (j.optString("app") == "streamdesk") p.address.hostAddress else null
        }
    } catch (e: Exception) {
        null
    }

    /** Kết nối tới một host; trả về true nếu đã kết nối được (và nay đã ngắt). */
    private suspend fun session(host: String, via: Via): Boolean {
        val opened = CompletableDeferred<Boolean>()
        val closed = CompletableDeferred<Unit>()
        val request = Request.Builder().url("ws://$host:$WS_PORT").build()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { handle(text, via) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                opened.complete(false)
                closed.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.complete(false)
                closed.complete(Unit)
            }
        })
        val ok = withTimeoutOrNull(3000) { opened.await() } ?: false
        if (!ok) {
            ws.cancel()
            return false
        }
        socket = ws
        if (via == Via.WIFI) prefs.edit().putString(KEY_HOST, host).apply()
        _state.value = LinkState.Connected(via, pcName ?: "Máy tính")
        try {
            closed.await()
        } finally {
            if (socket === ws) socket = null
            ws.cancel()
            _state.value = LinkState.Searching
        }
        return true
    }

    private fun handle(text: String, via: Via) {
        val j = JSONObject(text)
        when (j.optString("type")) {
            "hello" -> {
                val name = j.optString("name", "Máy tính")
                prefs.edit().apply {
                    putString(KEY_NAME, name)
                    if (!j.isNull("mac")) putString(KEY_MAC, j.getString("mac"))
                    if (!j.isNull("broadcast")) putString(KEY_BROADCAST, j.getString("broadcast"))
                }.apply()
                _state.value = LinkState.Connected(via, name)
            }

            "state" -> {
                val m = j.getJSONObject("master")
                val arr = j.getJSONArray("apps")
                val apps = (0 until arr.length()).map { i ->
                    val a = arr.getJSONObject(i)
                    AppChannel(
                        id = a.getString("id"),
                        name = a.getString("name"),
                        volume = a.getDouble("volume").toFloat(),
                        muted = a.getBoolean("muted"),
                        active = a.optBoolean("active"),
                    )
                }
                val mic = j.optJSONObject("mic")
                _mixer.value = Mixer(
                    m.getDouble("volume").toFloat(),
                    m.getBoolean("muted"),
                    apps,
                    micAvailable = mic?.optBoolean("available") ?: false,
                    micMuted = mic?.optBoolean("muted") ?: false,
                )
            }

            "system" -> {
                val media = j.getJSONObject("media")
                _system.value = SystemState(
                    status = when (media.optString("status")) {
                        "playing" -> PlayStatus.PLAYING
                        "paused" -> PlayStatus.PAUSED
                        else -> PlayStatus.NONE
                    },
                    title = media.optString("title"),
                    artist = media.optString("artist"),
                    app = media.optString("app"),
                    brightness = if (j.isNull("brightness")) null else j.getDouble("brightness").toFloat(),
                )
            }

            "ytm_queue" -> _ytm.value = j.toQueue()

            "ytm_pos" -> _ytmPos.value = YtmPos(j.optInt("pos"), j.optInt("dur"), j.optBoolean("paused", true))

            "ytm_results" -> if (j.optString("q") == _results.value.q) {
                _results.value = YtmResults(j.optString("q"), j.optJSONArray("items").tracks(), false, j.optBoolean("error"))
            }

            "art" -> {
                _art.value = if (j.isNull("data")) {
                    null
                } else {
                    val bytes = Base64.decode(j.getString("data"), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }

            "icon" -> {
                val bytes = Base64.decode(j.getString("png"), Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
                _icons.update { it + (j.getString("id") to bmp.asImageBitmap()) }
            }
        }
    }

    companion object {
        const val WS_PORT = 8765
        const val DISCOVERY_PORT = 8766
        const val DISCOVERY_MAGIC = "STREAMDESK_DISCOVER"
        private const val KEY_HOST = "host"
        private const val KEY_NAME = "name"
        private const val KEY_MAC = "mac"
        private const val KEY_BROADCAST = "broadcast"
    }
}
