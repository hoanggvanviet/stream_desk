package com.streamdesk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.LinkState
import com.streamdesk.Mixer
import com.streamdesk.PcLink
import com.streamdesk.Via
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun Channel(
    key: String,
    name: String,
    icon: ImageBitmap?,
    volume: Float,
    muted: Boolean,
    active: Boolean,
    width: Dp,
    onVolume: (Float) -> Unit,
    onMute: () -> Unit,
) {
    // Khi đang kéo, hiển thị giá trị tại chỗ để thanh không bị giật bởi dữ liệu cũ từ PC.
    var local by remember(key) { mutableStateOf<Float?>(null) }
    val releaseJob = remember(key) { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()
    val shown = local ?: volume

    Column(
        Modifier.width(width).fillMaxHeight().padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${(shown * 100).roundToInt()}%",
            color = if (muted) Ios.Tertiary else Ios.Secondary,
            fontFamily = Rounded,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(6.dp))
        IosSlider(
            value = shown,
            muted = muted,
            onPress = { releaseJob[0]?.cancel() },
            onChange = {
                local = it
                onVolume(it)
            },
            onRelease = {
                releaseJob[0] = scope.launch {
                    delay(700)
                    local = null
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { onLight ->
            when {
                key == "master" -> Svg(VolumeSvg, if (onLight) Ios.SymbolOnLight else Ios.Label, Modifier.size(26.dp))
                icon != null -> Image(icon, contentDescription = name, modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))
                else -> Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF48484A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(name.take(1).uppercase(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        MuteButton(muted, onMute)
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            color = if (active) Ios.Label else Ios.Secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Thanh trượt kiểu Control Center: khối bo tròn phủ kính, mức âm lượng tô trắng từ dưới lên,
 * icon nằm bên trong ở đáy. Chạm vào thì phóng to nhẹ (lò xo); kéo quá 0%/100% thì thanh
 * giãn ra rồi bật lại khi thả; rung nhẹ khi chạm mức 0% hoặc 100%.
 * Kéo lên/xuống đổi tương đối (chạm nhầm không làm nhảy âm lượng); vuốt ngang để cuộn danh sách.
 */
@Composable
internal fun IosSlider(
    value: Float,
    muted: Boolean,
    onPress: () -> Unit,
    onChange: (Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onTap: (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(26.dp),
    symbolPadding: Dp = 14.dp,
    showPercent: Boolean = false,
    symbol: @Composable (onLight: Boolean) -> Unit,
) {
    val current by rememberUpdatedState(value)
    val tap by rememberUpdatedState(onTap)
    val change by rememberUpdatedState(onChange)
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var touching by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(if (touching) 1.04f else 1f, Ios.bouncy(), label = "press")
    val stretch = remember { Animatable(0f) } // >0: kéo quá 100%, <0: kéo quá 0%
    val fill by animateFloatAsState(value.coerceIn(0f, 1f), Ios.smooth(), label = "fill")

    Box(
        modifier
            .graphicsLayer {
                val s = stretch.value
                scaleX = pressScale * (1f - abs(s) * 0.25f)
                scaleY = pressScale * (1f + abs(s))
                transformOrigin = if (s >= 0f) TransformOrigin(0.5f, 1f) else TransformOrigin(0.5f, 0f)
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touching = true
                    try {
                        val start = current
                        val first = awaitVerticalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                        if (first == null) {
                            // Chạm nhanh không kéo: coi là bấm (ví dụ mở bảng âm lượng từng app).
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && up.changedToUp() && up.uptimeMillis - down.uptimeMillis < 500) {
                                tap?.let {
                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    it()
                                }
                            }
                            return@awaitEachGesture
                        }
                        press()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        var atEdge = start <= 0f || start >= 1f
                        fun apply(y: Float) {
                            val raw = start - (y - down.position.y) / h
                            val v = raw.coerceIn(0f, 1f)
                            val over = raw - v
                            // Lực cản giảm dần như rubber-band của iOS, tối đa ~7%.
                            scope.launch { stretch.snapTo(0.07f * over / (abs(over) + 0.35f)) }
                            val edge = v <= 0f || v >= 1f
                            if (edge && !atEdge) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            atEdge = edge
                            change(v)
                        }
                        apply(first.position.y)
                        verticalDrag(first.id) { c ->
                            apply(c.position.y)
                            c.consume()
                        }
                        release()
                    } finally {
                        touching = false
                        scope.launch { stretch.animateTo(0f, Ios.bouncy()) }
                    }
                }
            }
            .glass(shape, tint = Color.White.copy(alpha = 0.14f)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(fill)
                .background(if (muted) Color.White.copy(alpha = 0.35f) else Color.White),
        )
        Box(Modifier.padding(bottom = symbolPadding)) {
            symbol(fill > 0.13f && !muted)
        }
        if (showPercent) {
            AnimatedVisibility(
                touching,
                Modifier.align(Alignment.TopCenter).padding(top = symbolPadding),
                enter = fadeIn() + scaleIn(Ios.bouncy(), initialScale = 0.7f),
                exit = fadeOut() + scaleOut(targetScale = 0.7f),
            ) {
                Text(
                    "${(value * 100).roundToInt()}%",
                    color = if (fill > 0.86f && !muted) Ios.SymbolOnLight else Ios.Label,
                    fontFamily = Rounded,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

/** Nút tắt tiếng tròn kiểu Control Center: bật thì nền trắng, nhấn thì lún xuống, icon đổi có nảy. */
@Composable
private fun MuteButton(muted: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, Ios.bouncy(), label = "mute-press")

    Box(
        Modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (muted) Modifier.clip(CircleShape).background(Color.White) else Modifier.glass(CircleShape, Color.White.copy(alpha = 0.14f)),
            )
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(if (muted) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = muted,
            transitionSpec = {
                (scaleIn(Ios.bouncy(), initialScale = 0.4f) + fadeIn(tween(180))) togetherWith
                    (scaleOut(tween(160), targetScale = 0.4f) + fadeOut(tween(120)))
            },
            label = "mute-icon",
        ) { m ->
            if (m) {
                Svg(MuteSvg, Ios.Red, Modifier.size(24.dp))
            } else {
                Svg(VoiceSvg, Ios.Label, Modifier.size(22.dp))
            }
        }
    }
}
