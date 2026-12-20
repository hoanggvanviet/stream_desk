package com.streamdesk.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.streamdesk.LinkState
import com.streamdesk.PcLink
import com.streamdesk.VoiceAction
import com.streamdesk.VoiceAssistant
import com.streamdesk.VoicePhase
import kotlinx.coroutines.delay

/** Sau bao lâu không chạm thì chuyển sang đồng hồ. */
private const val IDLE_MS = 20_000L

@Composable
fun StreamDeskRoot(link: PcLink, voice: VoiceAssistant) {
    val state by link.state.collectAsState()
    val mixer by link.mixer.collectAsState()
    val icons by link.icons.collectAsState()

    var lastTouch by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var showClock by remember { mutableStateOf(false) }

    LaunchedEffect(voice) {
        voice.actions.collect { a ->
            when (a) {
                VoiceAction.ShowClock -> showClock = true
                VoiceAction.HideClock -> showClock = false
                VoiceAction.OpenPlayer, VoiceAction.AskSleep, VoiceAction.AskRestart, VoiceAction.AskShutdown -> showClock = false
                else -> {}
            }
        }
    }
    // Đang ra lệnh bằng giọng thì coi như có người dùng: đếm lại 20 giây.
    val voiceUi by voice.ui.collectAsState()
    LaunchedEffect(voiceUi) { if (voiceUi.phase != VoicePhase.Idle && voiceUi.phase != VoicePhase.Off) lastTouch = SystemClock.uptimeMillis() }

    val setup by voice.setup.collectAsState()
    val hold = holdIdle.value || setup.active
    LaunchedEffect(lastTouch, showClock, hold) {
        if (!showClock && !hold) {
            delay(IDLE_MS)
            showClock = true
        }
    }

    Wallpaper(
        Modifier
            // Ghi nhận mọi lần chạm (không "nuốt" sự kiện) để đếm lại 20 giây.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        lastTouch = SystemClock.uptimeMillis()
                    }
                }
            }
            // Chạm 2 lần vào chỗ trống (không trúng nút/thanh trượt nào) → sang đồng hồ.
            // Đọc ở pass Final: nút đã xử lý trước, nên chạm trúng nút thì bị bỏ qua.
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                var lastTapUp = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    var ok = !down.isConsumed
                    var upAt = -1L
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Final)
                        if (ev.changes.count { it.pressed } > 1) ok = false
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if ((c.position - down.position).getDistance() > slop) ok = false
                        if (!c.pressed) {
                            if (c.isConsumed) ok = false
                            upAt = c.uptimeMillis
                            break
                        }
                    }
                    if (ok && upAt >= 0 && upAt - down.uptimeMillis < 300) {
                        if (upAt - lastTapUp < 350) {
                            lastTapUp = 0L
                            showClock = true
                        } else {
                            lastTapUp = upAt
                        }
                    } else {
                        lastTapUp = 0L
                    }
                }
            },
    ) {
        // Khi đồng hồ đã che kín: không vẽ màn điều khiển bên dưới (vẫn giữ nguyên trạng thái của nó).
        Crossfade(
            targetState = state is LinkState.Connected,
            animationSpec = tween(400),
            label = "screen",
            modifier = Modifier.drawWithContent { if (!Covered.value) drawContent() },
        ) { connected ->
            val s = state
            if (connected && s is LinkState.Connected) {
                MixerScreen(s, mixer, icons, link, voice)
            } else {
                WaitingScreen(link)
            }
        }

        FocusHint(Modifier.align(androidx.compose.ui.Alignment.TopCenter))

        LaunchedEffect(OpenPlayerRequest.readyBehindClock) {
            if (OpenPlayerRequest.readyBehindClock) {
                OpenPlayerRequest.readyBehindClock = false
                showClock = false
            }
        }
        LaunchedEffect(showClock) {
            // Đợi đồng hồ hiện xong rồi mới dừng chuyển động bên dưới.
            if (showClock) delay(800)
            Covered.value = showClock
        }
        AnimatedVisibility(
            visible = showClock,
            enter = fadeIn(tween(700)) + scaleIn(Ios.smooth(), initialScale = 1.08f),
            exit = if (OpenPlayerRequest.fromClock) fadeOut(tween(380, easing = EaseOutSoft)) + scaleOut(tween(380, easing = EaseOutSoft), targetScale = 1.05f)
            else fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 1.04f),
        ) {
            ClockScreen(link, onExit = { showClock = false }, modifier = Modifier.fillMaxSize())
        }

        VoiceOverlay(voiceUi)
        VoiceSetupUi(setup, voice)
    }
}
