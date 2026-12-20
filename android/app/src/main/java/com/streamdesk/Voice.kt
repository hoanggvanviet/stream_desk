package com.streamdesk

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.SpeakerModel
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.File
import kotlin.math.sqrt

/** Những việc trợ lý nhờ giao diện làm (mở/đóng màn, hỏi lại trước khi tắt máy...). */
enum class VoiceAction { OpenPlayer, CloseOverlays, ShowClock, HideClock, AskSleep, AskRestart, AskShutdown }

enum class VoicePhase { Off, Idle, Awake, Done, Unknown, Rejected }

data class VoiceUi(val phase: VoicePhase = VoicePhase.Off, val text: String = "")

/** Trạng thái cài đặt giọng: [needed] = chưa có mẫu giọng (hiện nút), [active] = đang thu, [done]/[total] = tiến độ. */
data class VoiceSetup(val needed: Boolean = false, val active: Boolean = false, val done: Int = 0, val total: Int = ENROLL_COUNT)

const val ENROLL_COUNT = 5

/**
 * Trợ lý "Javit ơi": nghe liên tục khi app đang mở, nhận dạng ngay trên điện thoại (Vosk, không cần mạng).
 * Chỉ nghe một danh sách từ cố định nên ít nhầm. Nếu có mẫu giọng đã đăng ký thì câu của người khác bị bỏ qua.
 */
class VoiceAssistant(private val context: Context, private val link: PcLink) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("streamdesk", Context.MODE_PRIVATE)

    private val _ui = MutableStateFlow(VoiceUi())
    val ui: StateFlow<VoiceUi> = _ui
    /** Người dùng có bật trợ lý không (nút trên màn điều khiển). Tắt thì không mở micro. */
    private val _enabled = MutableStateFlow(prefs.getBoolean(PREF_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled
    private val _setup = MutableStateFlow(VoiceSetup())
    val setup: StateFlow<VoiceSetup> = _setup
    private val _actions = MutableSharedFlow<VoiceAction>(extraBufferCapacity = 8)
    val actions: SharedFlow<VoiceAction> = _actions

    private var model: Model? = null
    private var spkModel: SpeakerModel? = null
    private var service: SpeechService? = null
    private var wanted = false
    private var loading = false
    private var awakeUntil = 0L

    /** Mẫu giọng của chủ máy (trung bình các vector x-vector), null nếu chưa đăng ký. */
    private var voicePrint: FloatArray? = loadPrint()

    /** Đang thu mẫu giọng: số câu còn cần, và các vector đã thu. */
    private var enrollLeft = 0
    private val enrollVecs = mutableListOf<FloatArray>()

    fun hasMicPermission() =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        prefs.edit().putBoolean(PREF_ENABLED, on).apply()
        if (on) {
            if (wanted) start()
        } else {
            val keep = wanted
            stop()
            wanted = keep
        }
    }

    fun start() {
        wanted = true
        if (!_enabled.value || !hasMicPermission()) return
        if (model == null) {
            load()
            return
        }
        listen()
    }

    fun stop() {
        wanted = false
        service?.stop()
        service?.shutdown()
        service = null
        awakeUntil = 0L
        _ui.value = VoiceUi(VoicePhase.Off)
    }

    private fun load() {
        if (loading) return
        loading = true
        StorageService.unpack(context, "model-vn", "model-vn", { m ->
            model = m
            Thread {
                loadSpeakerModel()
                main.post {
                    loading = false
                    refreshSetup()
                    if (wanted) listen()
                }
            }.start()
        }, { e ->
            loading = false
            Log.e(TAG, "Không nạp được mô hình", e)
        })
    }

    /** Mô hình nhận diện người nói là tùy chọn: có thì kiểm tra giọng, không có thì nghe mọi người. */
    private fun loadSpeakerModel() {
        val has = runCatching { context.assets.list("model-spk")?.isNotEmpty() == true }.getOrDefault(false)
        if (!has) return
        try {
            val dir = File(context.filesDir, "model-spk")
            if (!File(dir, "final.ext.raw").exists()) copyAssets("model-spk", dir)
            spkModel = SpeakerModel(dir.path)
        } catch (e: Exception) {
            Log.e(TAG, "Không nạp được mô hình nhận diện giọng", e)
        }
    }

    private fun copyAssets(src: String, dst: File) {
        val children = context.assets.list(src).orEmpty()
        if (children.isEmpty()) {
            dst.parentFile?.mkdirs()
            context.assets.open(src).use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
        } else {
            dst.mkdirs()
            children.forEach { copyAssets("$src/$it", File(dst, it)) }
        }
    }

    private fun listen() {
        val m = model ?: return
        if (service != null) return
        try {
            val rec = Recognizer(m, SAMPLE_RATE, GRAMMAR)
            spkModel?.let { rec.setSpeakerModel(it) }
            service = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
            _ui.value = VoiceUi(VoicePhase.Idle)
        } catch (e: Exception) {
            Log.e(TAG, "Không mở được micro", e)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            val text = JSONObject(hypothesis ?: return).optString("partial")
            if (text.isBlank()) return
            val awake = SystemClock.uptimeMillis() < awakeUntil
            if (awake || WAKE.containsMatchIn(text)) {
                // Chưa biết có phải giọng chủ máy không (vector giọng chỉ có ở kết quả cuối), nên chỉ hiện chữ.
                _ui.value = VoiceUi(VoicePhase.Awake, stripWake(text).ifBlank { "Đang nghe…" })
            }
        }

        override fun onResult(hypothesis: String?) = handleFinal(hypothesis)
        override fun onFinalResult(hypothesis: String?) = handleFinal(hypothesis)
        override fun onError(exception: Exception?) {
            Log.e(TAG, "Lỗi nhận dạng", exception)
        }

        override fun onTimeout() {}
    }

    private fun handleFinal(hypothesis: String?) {
        val json = JSONObject(hypothesis ?: return)
        val text = json.optString("text").replace("[unk]", "").trim().replace(Regex("\\s+"), " ")
        val frames = json.optInt("spk_frames")
        val spk = json.optJSONArray("spk")?.toFloats()
        if (text.isNotBlank() || frames > 0) Log.i(TAG, "Nghe: \"$text\" (spk_frames=$frames)")

        // Đang cài đặt giọng: mọi câu đủ dài đều là mẫu, không cần nhận đúng chữ.
        if (enrollLeft > 0) {
            if (spk != null && frames >= MIN_ENROLL_FRAMES) enroll(spk)
            return
        }

        if (text.isBlank()) {
            if (_ui.value.phase == VoicePhase.Awake && SystemClock.uptimeMillis() >= awakeUntil) idle()
            return
        }
        val now = SystemClock.uptimeMillis()
        val inSession = now < awakeUntil
        val hasWake = WAKE.containsMatchIn(text)

        if (!inSession) {
            if (!hasWake) {
                if (_ui.value.phase == VoicePhase.Awake) idle()
                return
            }
            // "Javit ơi" là câu mở khóa: chỉ câu này cần đúng giọng chủ máy.
            if (!isOwner(spk, frames)) {
                show(VoicePhase.Rejected, "Không phải giọng chủ máy")
                return
            }
        }

        // Đã mở khóa: ai nói lệnh cũng được, mỗi câu gia hạn phiên thêm SESSION_MS.
        awakeUntil = now + SESSION_MS
        main.removeCallbacks(idleRunnable)
        main.removeCallbacks(clearRunnable)
        main.postDelayed(idleRunnable, SESSION_MS)

        val command = if (hasWake) stripWake(text) else text
        if (command.isBlank()) {
            _ui.value = VoiceUi(VoicePhase.Awake, "Đang nghe…")
            return
        }
        val reply = execute(command)
        _ui.value = VoiceUi(VoicePhase.Awake, reply ?: "Chưa hiểu: \"$command\"")
    }

    private val idleRunnable = Runnable {
        if (SystemClock.uptimeMillis() >= awakeUntil && _ui.value.phase == VoicePhase.Awake) idle()
    }

    private fun idle() {
        awakeUntil = 0L
        _ui.value = VoiceUi(if (service != null) VoicePhase.Idle else VoicePhase.Off)
    }

    private fun show(phase: VoicePhase, text: String) {
        _ui.value = VoiceUi(phase, text)
        main.removeCallbacks(idleRunnable)
        main.removeCallbacks(clearRunnable)
        main.postDelayed(clearRunnable, 2500)
    }

    private val clearRunnable = Runnable { idle() }

    // ---------- Giọng chủ máy ----------

    /** Bấm nút "Cài đặt giọng": người dùng nói "Javit ơi" [ENROLL_COUNT] lần. */
    fun startEnroll() {
        if (spkModel == null) return
        enrollVecs.clear()
        enrollLeft = ENROLL_COUNT
        awakeUntil = 0L
        main.removeCallbacks(clearRunnable)
        _ui.value = VoiceUi(VoicePhase.Idle)
        refreshSetup()
    }

    fun cancelEnroll() {
        enrollLeft = 0
        enrollVecs.clear()
        refreshSetup()
    }

    /** Xóa mẫu giọng: nút cài đặt hiện lại. */
    fun clearVoicePrint() {
        voicePrint = null
        prefs.edit().remove(PREF_PRINT).apply()
        refreshSetup()
    }

    private fun refreshSetup() {
        _setup.value = VoiceSetup(
            needed = spkModel != null && voicePrint == null,
            active = enrollLeft > 0,
            done = if (enrollLeft > 0) ENROLL_COUNT - enrollLeft else 0,
        )
    }

    private fun enroll(v: FloatArray) {
        enrollVecs += v
        enrollLeft--
        if (enrollLeft > 0) {
            refreshSetup()
            return
        }
        val avg = FloatArray(v.size)
        enrollVecs.forEach { e -> for (i in avg.indices) avg[i] += e[i] / enrollVecs.size }
        voicePrint = avg
        prefs.edit().putString(PREF_PRINT, JSONArray(avg.map { it.toDouble() }).toString()).apply()
        // Ghi lại độ giống giữa các mẫu để biết giọng chủ máy ổn định cỡ nào (dùng chỉnh ngưỡng).
        Log.i(TAG, "Mẫu giọng: " + enrollVecs.joinToString { "%.3f".format(cosine(it, avg)) })
        enrollVecs.clear()
        refreshSetup()
        show(VoicePhase.Done, "Đã lưu giọng của bạn")
    }

    private fun isOwner(spk: FloatArray?, frames: Int): Boolean {
        val print = voicePrint ?: return true // chưa đăng ký giọng: ai nói cũng nhận
        if (spkModel == null) return true
        if (spk == null || frames < MIN_SPK_FRAMES) return false
        val sim = cosine(spk, print)
        Log.i(TAG, "Độ giống giọng: %.3f".format(sim))
        return sim >= prefs.getFloat(PREF_THRESHOLD, DEFAULT_THRESHOLD)
    }

    private fun loadPrint(): FloatArray? = prefs.getString(PREF_PRINT, null)?.let { JSONArray(it).toFloats() }

    // ---------- Lệnh ----------

    /** Thực hiện lệnh, trả về câu xác nhận; null nếu không hiểu. */
    private fun execute(heard: String): String? {
        // Ưu tiên câu lệnh đầy đủ dài nhất nằm trong câu nghe được; nếu không có thì đoán theo từ khóa,
        // nhưng khi đoán thì không bao giờ làm các lệnh nguy hiểm (khóa/ngủ/tắt máy/xóa giọng).
        val phrase = COMMANDS.filter { heard.contains(it) }.maxByOrNull { it.length }
        val strict = phrase != null
        val cmd = phrase ?: heard
        if (!strict && DANGER.any { cmd.contains(it) } && !SAFE_HINT.any { cmd.contains(it) }) return null
        val mixer = link.mixer.value
        val sys = link.system.value
        val n = parseNumber(cmd)
        fun has(vararg w: String) = w.any { cmd.contains(it) }
        fun pct(v: Float) = "${(v * 100).toInt()}%"
        fun emit(a: VoiceAction) = _actions.tryEmit(a)

        return when {
            !strict && has("xóa", "khởi", "ngủ", "khóa", "tắt máy") && !has("mic", "mích", "micro", "tiếng", "loa", "nhạc", "sáng") -> null
            has("xóa giọng", "xoá giọng") -> {
                clearVoicePrint()
                "Đã xóa mẫu giọng. Bấm Cài đặt giọng để làm lại"
            }
            has("khởi động lại") -> { emit(VoiceAction.AskRestart); "Khởi động lại? Bấm xác nhận" }
            has("tắt máy") && !has("mic", "mích", "micro") -> { emit(VoiceAction.AskShutdown); "Tắt máy? Bấm xác nhận" }
            has("ngủ") -> { emit(VoiceAction.AskSleep); "Cho máy ngủ? Bấm xác nhận" }
            has("khóa", "khoá") -> { link.power("lock"); "Đã khóa máy" }

            has("mic", "mích", "micro") -> when {
                has("tắt") -> { link.setMicMuted(true); "Đã tắt mic" }
                has("bật", "mở") -> { link.setMicMuted(false); "Đã bật mic" }
                else -> { link.setMicMuted(!mixer.micMuted); if (mixer.micMuted) "Đã bật mic" else "Đã tắt mic" }
            }

            has("độ sáng", "sáng") -> {
                val cur = sys.brightness ?: return "Màn hình không hỗ trợ chỉnh độ sáng"
                val v = when {
                    n != null -> n / 100f
                    has("tăng", "lên") -> cur + 0.15f
                    has("giảm", "xuống", "tối") -> cur - 0.15f
                    else -> return null
                }.coerceIn(0f, 1f)
                link.setBrightness(v)
                "Độ sáng ${pct(v)}"
            }

            has("tắt tiếng", "tắt loa", "câm") -> { link.setMasterMuted(true); "Đã tắt tiếng" }
            has("bật tiếng", "mở tiếng", "bật loa") -> { link.setMasterMuted(false); "Đã bật tiếng" }
            has("âm lượng", "tiếng", "loa", "to lên", "nhỏ lại", "nhỏ xuống") -> {
                val cur = mixer.masterVolume
                val v = when {
                    n != null -> n / 100f
                    has("tăng", "to", "lên") -> cur + 0.1f
                    has("giảm", "nhỏ", "xuống") -> cur - 0.1f
                    has("tối đa") -> 1f
                    else -> return null
                }.coerceIn(0f, 1f)
                if (mixer.masterMuted) link.setMasterMuted(false)
                link.setMasterVolume(v)
                "Âm lượng ${pct(v)}"
            }

            has("bài trước", "lùi") -> { link.media("prev"); "Bài trước" }
            has("bài tiếp", "bài sau", "tiếp theo", "qua bài") -> { link.media("next"); "Bài tiếp theo" }
            has("dừng", "tạm") -> {
                if (sys.status == PlayStatus.PLAYING) link.media("play_pause")
                "Đã dừng nhạc"
            }
            has("danh sách", "mở nhạc", "playlist") -> { emit(VoiceAction.OpenPlayer); "Mở danh sách nhạc" }
            has("phát", "chơi", "tiếp tục", "bật nhạc") -> {
                if (sys.status != PlayStatus.PLAYING) link.media("play_pause")
                "Đang phát nhạc"
            }

            has("đồng hồ") -> { emit(VoiceAction.ShowClock); "Đồng hồ" }
            has("quay lại", "về", "đóng", "thôi", "hủy", "huỷ") -> {
                emit(VoiceAction.HideClock); emit(VoiceAction.CloseOverlays); "Đã đóng"
            }
            else -> null
        }
    }

    companion object {
        private const val TAG = "Voice"
        private const val SAMPLE_RATE = 16000f
        private const val SESSION_MS = 10_000L
        private const val MIN_SPK_FRAMES = 40
        private const val MIN_ENROLL_FRAMES = 50
        const val PREF_PRINT = "voice_print"
        const val PREF_ENABLED = "voice_enabled"
        const val PREF_THRESHOLD = "voice_threshold"
        const val DEFAULT_THRESHOLD = 0.45f

        /** "Javit" với mô hình tiếng Việt nghe thành "gia vít" hoặc "da vít". */
        private val WAKE = Regex("(gia|da|di) vít( ơi)?")

        private fun stripWake(text: String) = text.substringAfterLast("vít").removePrefix(" ơi").trim()

        private val WAKES = listOf("gia vít ơi", "da vít ơi", "gia vít", "da vít")

        private val TENS = listOf(
            "mười", "hai mươi", "ba mươi", "bốn mươi", "năm mươi", "sáu mươi", "bảy mươi", "tám mươi", "chín mươi", "một trăm",
        )

        /** Các câu lệnh đầy đủ. Bộ nhận dạng chỉ được chọn trong các câu này, nên tiếng ồn không bị ghép thành lệnh. */
        private val COMMANDS = listOf(
            "tăng âm lượng", "giảm âm lượng", "to lên", "nhỏ lại", "tăng tiếng", "giảm tiếng", "âm lượng tối đa",
            "tắt tiếng", "bật tiếng", "tắt loa", "bật loa",
            "tắt mic", "bật mic", "tắt mích", "bật mích", "tắt micro", "bật micro",
            "tăng độ sáng", "giảm độ sáng", "độ sáng tối đa",
            "phát nhạc", "bật nhạc", "chơi nhạc", "tiếp tục", "dừng nhạc", "tạm dừng", "dừng",
            "bài tiếp", "bài tiếp theo", "bài sau", "qua bài", "bài trước", "lùi bài",
            "mở danh sách nhạc", "danh sách nhạc", "xem đồng hồ", "đồng hồ", "quay lại", "đóng", "thôi", "hủy",
            "khóa máy", "cho máy ngủ", "tắt máy", "khởi động lại", "xóa giọng",
        ) + TENS.flatMap { listOf("âm lượng $it", "độ sáng $it") }

        private val DANGER = listOf("khóa", "ngủ", "tắt máy", "khởi", "xóa")
        private val SAFE_HINT = listOf("mic", "mích", "micro", "tiếng", "loa", "nhạc", "sáng", "âm lượng")

        private val GRAMMAR = JSONArray(
            WAKES + COMMANDS + WAKES.filter { it.endsWith("ơi") }.flatMap { w -> COMMANDS.map { "$w $it" } } + "[unk]",
        ).toString()

        private val DIGITS = mapOf(
            "không" to 0, "một" to 1, "mốt" to 1, "hai" to 2, "ba" to 3, "bốn" to 4, "tư" to 4,
            "năm" to 5, "lăm" to 5, "sáu" to 6, "bảy" to 7, "tám" to 8, "chín" to 9,
        )

        /** "năm mươi lăm" → 55, "một trăm" → 100, "mười" → 10, "tám" → 8. */
        fun parseNumber(text: String): Int? {
            var total = 0
            var cur = -1
            var tens = false
            var seen = false
            for (t in text.split(" ")) {
                when {
                    t == "trăm" -> { total += (if (cur < 0) 1 else cur) * 100; cur = -1; tens = false; seen = true }
                    t == "mươi" -> { cur = (if (cur < 0) 1 else cur) * 10; tens = true; seen = true }
                    t == "mười" -> { cur = 10; tens = true; seen = true }
                    t in DIGITS -> {
                        val d = DIGITS.getValue(t)
                        cur = if (tens) cur + d else d
                        tens = false
                        seen = true
                    }
                }
            }
            return if (seen) (total + maxOf(cur, 0)).coerceIn(0, 100) else null
        }

        private fun JSONArray.toFloats() = FloatArray(length()) { getDouble(it).toFloat() }

        private fun cosine(a: FloatArray, b: FloatArray): Float {
            var dot = 0f
            var na = 0f
            var nb = 0f
            for (i in 0 until minOf(a.size, b.size)) {
                dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
            }
            return if (na == 0f || nb == 0f) 0f else dot / (sqrt(na) * sqrt(nb))
        }
    }
}
