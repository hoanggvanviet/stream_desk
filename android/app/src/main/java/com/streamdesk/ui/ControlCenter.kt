package com.streamdesk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.EnterTransition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.AppChannel
import com.streamdesk.LinkState
import com.streamdesk.Mixer
import com.streamdesk.PcLink
import com.streamdesk.VoiceAction
import com.streamdesk.VoiceAssistant
import com.streamdesk.PlayStatus
import com.streamdesk.SystemState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val IosBlue = Color(0xFF007AFF)
private val SunYellow = Color(0xFFFFCC00)

/** Kích thước chữ tỉ lệ theo ô lưới, để lưới trông giống nhau ở mọi màn hình. */
@Composable
private fun Dp.asSp(): TextUnit = with(LocalDensity.current) { this@asSp.toSp() }

private enum class PowerAction(val cmd: String, val title: String, val message: String, val confirm: String) {
    Sleep("sleep", "Cho máy tính ngủ?", "Bấm nút nguồn trên điện thoại để đánh thức lại.", "Ngủ"),
    Restart("restart", "Khởi động lại máy tính?", "Hãy lưu công việc đang mở trước.", "Khởi động lại"),
    Shutdown("shutdown", "Tắt máy tính?", "Hãy lưu công việc đang mở trước. Có thể bật lại bằng nút nguồn trên điện thoại.", "Tắt máy"),
}

/**
 * Màn điều khiển kiểu Control Center của iOS: lưới ô vuông, gồm khối nguồn (2x2), khối nhạc (2x2),
 * hai thanh dọc âm lượng + độ sáng, nút mic, nút tắt tiếng và viên "Ứng dụng".
 * Nằm ngang: lưới 6x3. Dựng dọc: lưới 4x4.
 */
@Composable
fun MixerScreen(state: LinkState.Connected, mixer: Mixer, icons: Map<String, ImageBitmap>, link: PcLink, voice: VoiceAssistant) {
    val sys by link.system.collectAsState()
    val art by link.art.collectAsState()
    var showApps by remember { mutableStateOf(false) }
    var showPlayer by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<PowerAction?>(null) }

    // Lệnh giọng nói cần mở/đóng màn trong lưới này.
    LaunchedEffect(voice) {
        voice.actions.collect { a ->
            when (a) {
                VoiceAction.OpenPlayer -> { showApps = false; showPlayer = true }
                VoiceAction.CloseOverlays -> { confirm = null; showApps = false; showPlayer = false }
                VoiceAction.AskSleep -> confirm = PowerAction.Sleep
                VoiceAction.AskRestart -> confirm = PowerAction.Restart
                VoiceAction.AskShutdown -> confirm = PowerAction.Shutdown
                else -> {}
            }
        }
    }

    LaunchedEffect(showPlayer) {
        if (!showPlayer) {
            delay(250) // để hiệu ứng đóng chạy xong
            OpenPlayerRequest.fromClock = false
        }
    }
    LaunchedEffect(OpenPlayerRequest.pending) {
        if (OpenPlayerRequest.pending) {
            confirm = null
            showApps = false
            showPlayer = true
            if (OpenPlayerRequest.fromClock) {
                repeat(3) { withFrameNanos { } } // đợi màn phát dựng và vẽ xong vài khung
                OpenPlayerRequest.readyBehindClock = true
            }
            // Xóa cờ sau cùng: đổi khóa sẽ khởi động lại effect này.
            OpenPlayerRequest.pending = false
        }
    }

    BackHandler(enabled = showApps || showPlayer || confirm != null) {
        when {
            confirm != null -> confirm = null
            showApps -> showApps = false
            else -> showPlayer = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val screenH = maxHeight
        val landscape = screenW > screenH
        // Ngang 7x3, dọc 4x5: chừa chỗ cho nút đổi tông sáng/tối và nút bật/tắt trợ lý.
        val cols = if (landscape) 7 else 4
        val rows = if (landscape) 3 else 5
        val gap = 14.dp
        val pad = 18.dp
        val u = minOf(
            (maxWidth - pad * 2 - gap * (cols - 1)) / cols,
            (maxHeight - pad * 2 - gap * (rows - 1)) / rows,
            130.dp,
        )
        fun Modifier.cell(c: Int, r: Int, w: Int = 1, h: Int = 1) = this
            .offset(x = (u + gap) * c, y = (u + gap) * r)
            .size(u * w + gap * (w - 1), u * h + gap * (h - 1))

        Box(
            Modifier
                .align(Alignment.Center)
                .size(u * cols + gap * (cols - 1), u * rows + gap * (rows - 1)),
        ) {
            PowerBlock(u, gap, link, onAsk = { confirm = it }, modifier = Modifier.cell(0, 0, 2, 2))
            MediaBlock(sys, art, u, link, { showPlayer = true }, Modifier.cell(2, 0, 2, 2))

            val sliderH = 3
            val sliderRow = if (landscape) 0 else 2
            val sliderCol = if (landscape) 5 else 2
            SyncedSlider(
                key = "master",
                value = mixer.masterVolume,
                muted = mixer.masterMuted,
                onValue = link::setMasterVolume,
                onTap = { showApps = true },
                u = u,
                modifier = Modifier.cell(sliderCol, sliderRow, 1, sliderH),
            ) { onLight ->
                Svg(if (mixer.masterMuted) MuteSvg else VolumeSvg, if (onLight) IosBlue else Lt.Label, Modifier.size(u * 0.26f))
            }
            SyncedSlider(
                key = "brightness",
                value = sys.brightness ?: 0f,
                muted = false,
                enabled = sys.brightness != null,
                onValue = link::setBrightness,
                onTap = null,
                u = u,
                modifier = Modifier.cell(sliderCol + 1, sliderRow, 1, sliderH),
            ) { onLight ->
                Svg(SunSvg, if (onLight) SunYellow else Lt.Label, Modifier.size(u * 0.27f))
            }

            CcButton(
                on = mixer.micMuted,
                enabled = mixer.micAvailable,
                onClick = { link.setMicMuted(!mixer.micMuted) },
                modifier = Modifier.cell(0, 2),
            ) { on ->
                if (on) Svg(MicOffSvg, Ios.Red, Modifier.size(u * 0.33f)) else Svg(MicSvg, Lt.Label, Modifier.size(u * 0.33f))
            }
            CcButton(
                on = mixer.masterMuted,
                onClick = { link.setMasterMuted(!mixer.masterMuted) },
                modifier = Modifier.cell(1, 2),
            ) { on ->
                if (on) Svg(MuteSvg, Ios.Red, Modifier.size(u * 0.33f)) else Svg(VoiceSvg, Lt.Label, Modifier.size(u * 0.3f))
            }
            AppsPill(
                apps = mixer.apps,
                icons = icons,
                u = u,
                onClick = { showApps = true },
                modifier = if (landscape) Modifier.cell(2, 2, 3, 1) else Modifier.cell(0, 4, 2, 1),
            )

            // Đổi tông sáng/tối của màn điều khiển.
            val context = LocalContext.current
            CcButton(
                on = false,
                onClick = { Tone.toggle(context) },
                modifier = if (landscape) Modifier.cell(4, 0) else Modifier.cell(0, 3),
            ) {
                Svg(ContrastSvg, Lt.Label, Modifier.size(u * 0.3f))
            }
            // Bật/tắt trợ lý "Javit ơi" (tắt thì micro không nghe nữa).
            val voiceOn by voice.enabled.collectAsState()
            CcButton(
                on = voiceOn,
                onClick = { voice.setEnabled(!voiceOn) },
                modifier = if (landscape) Modifier.cell(4, 1) else Modifier.cell(1, 3),
            ) { on ->
                Svg(AssistantSvg, if (on) Color(0xFFBF5AF2) else Lt.Label, Modifier.size(u * 0.32f))
            }
        }

        // Màn "Đang phát": bung ra từ khối nhạc.
        // Mở từ widget trên đồng hồ: màn phát hiện sẵn bên dưới, đồng hồ mờ dần để lộ ra.
        val fromClock = OpenPlayerRequest.fromClock
        AnimatedVisibility(
            showPlayer,
            enter = if (fromClock) EnterTransition.None
            else fadeIn(tween(220)) + scaleIn(Ios.bouncy(), initialScale = 0.9f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.94f),
        ) {
            NowPlaying(link, onClose = {
                OpenPlayerRequest.fromClock = false
                showPlayer = false
            })
        }

        // Bảng âm lượng từng ứng dụng: bật ra từ thanh âm lượng.
        AnimatedVisibility(showApps, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Scrim { showApps = false }
                AppPanel(
                    mixer = mixer,
                    icons = icons,
                    link = link,
                    onClose = { showApps = false },
                    modifier = Modifier
                        .animateEnterExit(
                            enter = scaleIn(Ios.bouncy(), initialScale = 0.82f),
                            exit = scaleOut(tween(200), targetScale = 0.9f),
                        )
                        .padding(18.dp)
                        // Rộng vừa đủ số kênh (Tổng + từng app), không vượt màn hình.
                        .width(minOf(screenW - 36.dp, 88.dp + 84.dp * mixer.apps.size + 28.dp).coerceAtLeast(300.dp))
                        .then(if (landscape) Modifier.fillMaxHeight() else Modifier.height(screenH * 0.62f)),
                )
            }
        }

        // Hộp xác nhận kiểu iOS cho ngủ / khởi động lại / tắt máy.
        val shown = remember { mutableStateOf<PowerAction?>(null) }
        if (confirm != null) shown.value = confirm
        AnimatedVisibility(confirm != null, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            val action = shown.value ?: return@AnimatedVisibility
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Scrim { confirm = null }
                PowerAlert(
                    action = action,
                    onCancel = { confirm = null },
                    onConfirm = {
                        link.power(action.cmd)
                        confirm = null
                    },
                    modifier = Modifier.animateEnterExit(
                        enter = scaleIn(Ios.bouncy(), initialScale = 1.15f),
                        exit = scaleOut(tween(160), targetScale = 0.95f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun Scrim(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lt.Scrim)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    )
}

/** Thanh dọc lớn: giữ giá trị tại chỗ khi kéo để không bị dữ liệu cũ từ PC kéo giật lại. */
@Composable
private fun SyncedSlider(
    key: String,
    value: Float,
    muted: Boolean,
    onValue: (Float) -> Unit,
    onTap: (() -> Unit)?,
    u: Dp,
    modifier: Modifier,
    enabled: Boolean = true,
    symbol: @Composable (onLight: Boolean) -> Unit,
) {
    var local by remember(key) { mutableStateOf<Float?>(null) }
    val releaseJob = remember(key) { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()
    IosSlider(
        value = local ?: value,
        muted = muted,
        onPress = { releaseJob[0]?.cancel() },
        onChange = {
            local = it
            onValue(it)
        },
        onRelease = {
            releaseJob[0] = scope.launch {
                delay(900)
                local = null
            }
        },
        modifier = modifier,
        enabled = enabled,
        onTap = onTap,
        shape = RoundedCornerShape(u * 0.42f),
        symbolPadding = u * 0.2f,
        showPercent = true,
        symbol = symbol,
    )
}

/** Nút tròn của Control Center: bật thì nền trắng bung ra, nhấn thì lún xuống. */
@Composable
private fun CcButton(
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
    content: @Composable (on: Boolean) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, Ios.bouncy(), label = "cc-press")
    val fill by animateFloatAsState(if (on) 1f else 0f, Ios.bouncy(), label = "cc-fill")

    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .lightGlass(CircleShape, Lt.Button)
            .clickable(interaction, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(if (on) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = fill.coerceIn(0f, 1.1f)
                    scaleX = 0.5f + 0.5f * f
                    scaleY = 0.5f + 0.5f * f
                    alpha = fill.coerceIn(0f, 1f)
                }
                .clip(CircleShape)
                .background(Color.White),
        )
        AnimatedContent(
            targetState = on,
            transitionSpec = {
                (scaleIn(Ios.bouncy(), initialScale = 0.4f) + fadeIn(tween(180))) togetherWith
                    (scaleOut(tween(160), targetScale = 0.4f) + fadeOut(tween(120)))
            },
            label = "cc-icon",
        ) { content(it) }
    }
}

/** Khối 2x2 gồm 4 nút nguồn, giống khối kết nối (máy bay, Wi-Fi...) của Control Center. */
@Composable
private fun PowerBlock(u: Dp, gap: Dp, link: PcLink, onAsk: (PowerAction) -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val side = u * 2 + gap
    val p = u * 0.16f
    val d = (side - p * 3) / 2
    var locked by remember { mutableStateOf(false) }
    LaunchedEffect(locked) {
        if (locked) {
            delay(900)
            locked = false
        }
    }
    Column(
        modifier.lightGlass(RoundedCornerShape(u * 0.42f)).padding(p),
        verticalArrangement = Arrangement.spacedBy(p),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(p)) {
            CcButton(
                on = locked,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    link.power("lock")
                    locked = true
                },
                modifier = Modifier.size(d),
            ) { on -> Svg(LockSvg, if (on) Ios.SymbolOnLight else Lt.Label, Modifier.size(d * 0.34f)) }
            CcButton(false, { onAsk(PowerAction.Sleep) }, Modifier.size(d)) {
                Svg(MoonSvg, Lt.Label, Modifier.size(d * 0.34f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(p)) {
            CcButton(false, { onAsk(PowerAction.Restart) }, Modifier.size(d)) {
                Svg(RestartSvg, Lt.Label, Modifier.size(d * 0.36f))
            }
            CcButton(false, { onAsk(PowerAction.Shutdown) }, Modifier.size(d)) {
                Svg(PowerSvg, Lt.Label, Modifier.size(d * 0.34f))
            }
        }
    }
}

/** Khối "Đang phát" 2x2: ảnh bìa, tên bài, nghệ sĩ và 3 nút lùi / phát / tới. */
@Composable
private fun MediaBlock(sys: SystemState, art: ImageBitmap?, u: Dp, link: PcLink, onOpen: () -> Unit, modifier: Modifier) {
    val playing = sys.status == PlayStatus.PLAYING
    val none = sys.status == PlayStatus.NONE || sys.title.isBlank()
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, Ios.bouncy(), label = "media-press")
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .lightGlass(RoundedCornerShape(u * 0.42f))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onOpen()
            }
            .padding(u * 0.18f),
    ) {
        Row {
            Crossfade(art, animationSpec = tween(400), label = "art") { img ->
                val shape = RoundedCornerShape(u * 0.12f)
                if (img != null) {
                    Image(
                        img,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(u * 0.62f).clip(shape),
                    )
                } else {
                    Box(
                        Modifier.size(u * 0.62f).clip(shape).background(Lt.Button),
                        contentAlignment = Alignment.Center,
                    ) { Svg(NoteSvg, Lt.Tertiary, Modifier.size(u * 0.28f)) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (sys.app.isNotBlank()) {
                Text(
                    sys.app.replaceFirstChar { it.uppercase() },
                    color = Lt.Tertiary,
                    fontSize = (u * 0.11f).asSp(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            if (none) "Không phát" else sys.title,
            color = Lt.Label,
            fontSize = (u * 0.155f).asSp(),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = if (Covered.value) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000),
        )
        if (!none && sys.artist.isNotBlank()) {
            Text(
                sys.artist,
                color = Lt.Secondary,
                fontSize = (u * 0.125f).asSp(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(u * 0.1f))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaKey(u * 0.5f, { link.media("prev") }) { Svg(PrevSvg, Lt.Label, Modifier.size(u * 0.25f)) }
            MediaKey(u * 0.56f, { link.media("play_pause") }) {
                AnimatedContent(
                    targetState = playing,
                    transitionSpec = {
                        (scaleIn(Ios.bouncy(), initialScale = 0.5f) + fadeIn()) togetherWith
                            (scaleOut(targetScale = 0.5f) + fadeOut())
                    },
                    label = "play",
                ) { p -> Svg(if (p) PauseSvg else PlaySvg, Lt.Label, Modifier.size(u * 0.3f)) }
            }
            MediaKey(u * 0.5f, { link.media("next") }) { Svg(NextSvg, Lt.Label, Modifier.size(u * 0.25f)) }
        }
    }
}

/** Nút nhạc: nhấn thì hiện quầng tròn mờ và thu nhỏ, như nút trong Control Center. */
@Composable
private fun MediaKey(size: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.82f else 1f, Ios.bouncy(), label = "key")
    val halo by animateFloatAsState(if (pressed) 1f else 0f, tween(120), label = "halo")
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.08f * halo))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Viên "Ứng dụng" 2x1, giống viên "Tập trung": cụm icon app + tên + mũi tên lên/xuống. */
@Composable
private fun AppsPill(apps: List<AppChannel>, icons: Map<String, ImageBitmap>, u: Dp, onClick: () -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, Ios.bouncy(), label = "pill")
    Row(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .lightGlass(RoundedCornerShape(50))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .padding(horizontal = u * 0.2f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shown = apps.take(3)
        val s = u * 0.34f
        Box(Modifier.size(width = s + s * 0.55f * (shown.size - 1).coerceAtLeast(0), height = s)) {
            shown.forEachIndexed { i, app ->
                val img = icons[app.id]
                Box(
                    Modifier
                        .offset(x = s * 0.55f * i)
                        .size(s)
                        .clip(RoundedCornerShape(s * 0.28f))
                        .background(Color(0xFF3A3A3C)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (img != null) {
                        Image(img, contentDescription = null, modifier = Modifier.size(s))
                    } else {
                        Text(app.name.take(1).uppercase(), color = Color.White, fontSize = (s * 0.45f).asSp(), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.width(u * 0.14f))
        Column(Modifier.weight(1f)) {
            Text("Ứng dụng", color = Lt.Label, fontSize = (u * 0.15f).asSp(), fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                if (apps.isEmpty()) "Chưa có âm thanh" else apps.joinToString(", ") { it.name },
                color = Lt.Secondary,
                fontSize = (u * 0.115f).asSp(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Svg(UpDownSvg, Lt.Secondary, Modifier.size(u * 0.22f))
    }
}

/** Bảng âm lượng: kênh Tổng và từng ứng dụng, mỗi kênh một thanh dọc + nút tắt tiếng. */
@Composable
private fun AppPanel(mixer: Mixer, icons: Map<String, ImageBitmap>, link: PcLink, onClose: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .lightGlass(RoundedCornerShape(36.dp), Lt.Sheet)
            .clickable(remember { MutableInteractionSource() }, indication = null) {} // chặn chạm lọt xuống nền
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Âm lượng", color = Lt.Label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f).widthIn(min = 24.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .lightGlass(CircleShape, Lt.Button)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Svg(CloseSvg, Lt.Secondary, Modifier.size(16.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(Modifier.weight(1f).heightIn(min = 120.dp)) {
            item(key = "master") {
                Channel(
                    key = "master",
                    name = "Tổng",
                    icon = null,
                    volume = mixer.masterVolume,
                    muted = mixer.masterMuted,
                    active = true,
                    width = 88.dp,
                    onVolume = link::setMasterVolume,
                    onMute = { link.setMasterMuted(!mixer.masterMuted) },
                )
            }
            items(mixer.apps, key = { it.id }) { app ->
                Channel(
                    key = app.id,
                    name = app.name,
                    icon = icons[app.id],
                    volume = app.volume,
                    muted = app.muted,
                    active = app.active,
                    width = 84.dp,
                    onVolume = { link.setAppVolume(app.id, it) },
                    onMute = { link.setAppMuted(app.id, !app.muted) },
                )
            }
        }
    }
}

/** Hộp thoại kiểu iOS: tiêu đề, lời nhắn, hai nút "Hủy" và hành động màu đỏ. */
@Composable
private fun PowerAlert(action: PowerAction, onCancel: () -> Unit, onConfirm: () -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier
            .width(290.dp)
            .lightGlass(RoundedCornerShape(24.dp), Lt.Sheet)
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(action.title, color = Lt.Label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(action.message, color = Lt.Secondary, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Lt.Divider))
        Row(Modifier.fillMaxWidth().height(48.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable(onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) { Text("Hủy", color = IosBlue, fontSize = 17.sp) }
            Box(Modifier.width(0.5.dp).fillMaxHeight().background(Lt.Divider))
            Box(
                Modifier.weight(1f).fillMaxHeight().clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onConfirm()
                },
                contentAlignment = Alignment.Center,
            ) { Text(action.confirm, color = Ios.Red, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}
