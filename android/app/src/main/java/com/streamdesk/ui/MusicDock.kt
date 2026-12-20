package com.streamdesk.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.PcLink
import com.streamdesk.PlayStatus
import com.streamdesk.Thumbs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val PREF_OPEN = "clock_music_open"
private val GAP = 14.dp

/** Trượt ra/vào êm, không nảy: nhanh lúc đầu, chậm dần khi tới nơi. */
private val SLIDE = tween<Float>(420, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

/** Kéo widget nhạc từ màn đồng hồ: delta (px) dương là kéo về phía mở. */
class DockDrag(val horizontal: Boolean, val onDelta: (Float) -> Unit, val onEnd: () -> Unit)

/**
 * Màn đồng hồ có thêm widget nhạc khi máy tính đang mở nhạc.
 * Ngang: widget ở bên phải; dọc: ở dưới. Vuốt từ phải sang trái ở bất kỳ đâu để hiện, vuốt ngược lại (hoặc kéo widget ra mép) để ẩn,
 * đồng hồ tự thu nhỏ nhường chỗ.
 */
@Composable
fun ClockWithMusic(
    link: PcLink,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    clock: @Composable (area: Modifier, drag: DockDrag) -> Unit,
) {
    val prefs = LocalContext.current.getSharedPreferences("streamdesk", Context.MODE_PRIVATE)
    val sys by link.system.collectAsState()
    val hasMusic = sys.status != PlayStatus.NONE && sys.title.isNotBlank()
    var open by remember { mutableStateOf(prefs.getBoolean(PREF_OPEN, true)) }
    val reveal = remember { Animatable(if (hasMusic && open) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    fun setOpen(v: Boolean) {
        if (v != open) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        open = v
        prefs.edit().putBoolean(PREF_OPEN, v).apply()
        scope.launch { reveal.animateTo(if (v) 1f else 0f, SLIDE) }
    }
    LaunchedEffect(hasMusic) { reveal.animateTo(if (hasMusic && open) 1f else 0f, SLIDE) }

    // Kéo tới đâu widget theo tới đó; thả tay thì tự đi tiếp hoặc trượt về (xem settle).
    var dragPx by remember { mutableFloatStateOf(1f) }
    fun dragBy(delta: Float) {
        if (!hasMusic) return
        scope.launch { reveal.snapTo((reveal.value + delta / dragPx).coerceIn(0f, 1f)) }
    }
    fun settle() {
        if (!hasMusic) return
        // Kéo quá 30% quãng đường rồi thả: widget tự đi tiếp đến hết; chưa tới thì trượt về.
        val v = if (open) reveal.value > 0.7f else reveal.value >= 0.3f
        if (v == open) scope.launch { reveal.animateTo(if (v) 1f else 0f, SLIDE) } else setOpen(v)
    }

    BoxWithConstraints(modifier.background(Color.Black)) {
        val landscape = maxWidth > maxHeight
        val panelMain: Dp = if (landscape) minOf(320.dp, maxWidth * 0.42f) else maxWidth - GAP * 2
        val panelCross: Dp = if (landscape) minOf(maxHeight - GAP * 2, 300.dp) else minOf(250.dp, maxHeight * 0.4f)
        val travel = panelMain.takeIf { landscape } ?: panelCross
        // Quãng kéo bằng 1/2 hành trình của widget: widget đi nhanh gấp đôi ngón tay.
        dragPx = with(LocalDensity.current) { travel.toPx() } / 2f
        val r = reveal.value.coerceIn(0f, 1f)
        val taken = (travel + GAP * 2) * r.coerceAtMost(1f)

        clock(
            if (landscape) Modifier.fillMaxHeight().width(maxWidth - taken)
            else Modifier.fillMaxWidth().height(maxHeight - taken),
            DockDrag(horizontal = landscape, onDelta = ::dragBy, onEnd = ::settle),
        )

        if (hasMusic || reveal.value > 0.01f) {
            val density = LocalDensity.current
            val hidden = with(density) { (travel + GAP).toPx() }
            val shift = (hidden * (1f - r)).roundToInt()

            Box(
                Modifier
                    .align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter)
                    .offset { if (landscape) IntOffset(shift, 0) else IntOffset(0, shift) }
                    .padding(GAP)
                    .then(if (landscape) Modifier.width(panelMain).height(panelCross) else Modifier.fillMaxWidth().height(panelCross)),
            ) {
                MusicWidget(
                    link,
                    landscape,
                    Modifier.fillMaxSize().pointerInput(landscape, dragPx) {
                        if (landscape) {
                            detectHorizontalDragGestures(onDragEnd = ::settle, onDragCancel = ::settle) { c, dx ->
                                c.consume()
                                dragBy(-dx)
                            }
                        } else {
                            detectVerticalDragGestures(onDragEnd = ::settle, onDragCancel = ::settle) { c, dy ->
                                c.consume()
                                dragBy(-dy)
                            }
                        }
                    }
                        // Chạm vào widget (ngoài các nút) thì mở màn Đang phát.
                        .pointerInput(Unit) {
                            detectTapGestures {
                                // Dựng màn phát bên dưới trước; màn điều khiển báo xong thì đồng hồ mới mờ đi.
                                OpenPlayerRequest.fromClock = true
                                OpenPlayerRequest.pending = true
                                Covered.value = false
                            }
                        },
                )
            }

        }
    }
}

/** Widget "Đang phát": nền là ảnh bìa nhòe, ảnh bìa nhỏ, tên bài, nút điều khiển, âm lượng tổng. */
@Composable
private fun MusicWidget(link: PcLink, landscape: Boolean, modifier: Modifier) {
    val sys by link.system.collectAsState()
    val art by link.art.collectAsState()
    val ytm by link.ytm.collectAsState()
    val mixer by link.mixer.collectAsState()
    val thumb = ytm.items.getOrNull(ytm.current)?.thumb
    val remote by produceState(thumb?.let { Thumbs.cached(it) }, thumb) { value = thumb?.let { Thumbs.load(it) } }
    val cover = art ?: remote
    val blurred = remember(cover) { cover?.let { blur(it) } }
    val playing = sys.status == PlayStatus.PLAYING
    val shape = RoundedCornerShape(28.dp)

    Box(modifier.clip(shape).background(Color(0xFF1C1C1E))) {
        Crossfade(blurred, animationSpec = tween(500), label = "dock-bg") { b ->
            if (b != null) {
                Image(b, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize())
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)))
        Box(Modifier.fillMaxSize().lightGlassBorder(shape))

        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(if (landscape) 58.dp else 52.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.12f))) {
                    Crossfade(cover, animationSpec = tween(400), label = "dock-art") { c ->
                        if (c != null) Image(c, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Svg(NoteSvg, Color.White.copy(alpha = 0.45f), Modifier.fillMaxSize().padding(14.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        sys.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500),
                    )
                    Text(sys.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                DockKey(48.dp, { link.media("prev") }) { Svg(PrevSvg, Color.White, Modifier.size(28.dp)) }
                DockKey(58.dp, { link.media("play_pause") }) {
                    AnimatedContent(
                        playing,
                        transitionSpec = { (scaleIn(Ios.bouncy(), 0.5f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut()) },
                        label = "dock-pp",
                    ) { p -> Svg(if (p) PauseSvg else PlaySvg, Color.White, Modifier.size(36.dp)) }
                }
                DockKey(48.dp, { link.media("next") }) { Svg(NextSvg, Color.White, Modifier.size(28.dp)) }
            }
            DockVolume(mixer.masterVolume, mixer.masterMuted, link)
        }
    }
}

/** Làm nhòe ảnh bìa: thu nhỏ còn vài điểm ảnh rồi phóng to lại (Android 10 chưa có blur cho Compose). */
private fun blur(img: ImageBitmap): ImageBitmap = runCatching {
    val src = img.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    val tiny = Bitmap.createScaledBitmap(src, 10, 10, true)
    Bitmap.createScaledBitmap(tiny, 120, 120, true).asImageBitmap()
}.getOrDefault(img)

private fun Modifier.lightGlassBorder(shape: RoundedCornerShape): Modifier = border(
    1.dp,
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.35f),
        0.5f to Color.White.copy(alpha = 0.06f),
        1f to Color.White.copy(alpha = 0.14f),
    ),
    shape,
)

@Composable
private fun DockKey(size: Dp, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else 1f, Ios.bouncy(), label = "dk")
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (pressed) 0.16f else 0f))
            .clickable(interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** Thanh âm lượng tổng của máy tính: loa nhỏ – thanh – loa to. */
@Composable
private fun DockVolume(volume: Float, muted: Boolean, link: PcLink) {
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(volume) }
    val value = if (dragging) local else volume
    val h by animateDpAsState(if (dragging) 10.dp else 6.dp, Ios.bouncy(), label = "dv-h")
    fun set(v: Float) {
        local = v.coerceIn(0f, 1f)
        link.setMasterVolume(local)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).clickable { link.setMasterMuted(!muted) }, contentAlignment = Alignment.Center) {
            Svg(if (muted) MuteSvg else VoiceSvg, if (muted) Ios.Red else Color.White.copy(alpha = 0.7f), Modifier.size(15.dp))
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .weight(1f)
                .height(26.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { o ->
                            local = volume
                            dragging = true
                            set(o.x / size.width)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { c, dx ->
                        c.consume()
                        set(local + dx / size.width)
                    }
                }
                .pointerInput(Unit) { detectTapGestures { o -> set(o.x / size.width) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth(value).fillMaxHeight().background(if (muted) Color.White.copy(alpha = 0.4f) else Color.White))
            }
        }
        Spacer(Modifier.width(6.dp))
        Svg(VolumeSvg, Color.White.copy(alpha = 0.7f), Modifier.size(17.dp))
    }
}
