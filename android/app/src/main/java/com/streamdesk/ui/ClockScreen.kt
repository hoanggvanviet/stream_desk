package com.streamdesk.ui

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.PcLink
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max

/** Các kiểu đồng hồ, đổi bằng cách vuốt 2 ngón. */
private enum class ClockStyle { StandBy, StandByPink, Flip }

private const val PREF_STYLE = "clock_style"

/**
 * Màn đồng hồ: vuốt 2 ngón (ngang hoặc dọc) để đổi kiểu, chạm 1 lần để về màn điều khiển.
 */
@Composable
fun ClockScreen(link: PcLink, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.getSharedPreferences("streamdesk", Context.MODE_PRIVATE)
    val haptic = LocalHapticFeedback.current
    val styles = ClockStyle.entries
    var index by remember {
        mutableIntStateOf(styles.indexOfFirst { it.name == prefs.getString(PREF_STYLE, null) }.coerceAtLeast(0))
    }
    var direction by remember { mutableIntStateOf(1) }
    val exit by rememberUpdatedState(onExit)

    fun switchStyle(step: Int) {
        direction = step
        index = (index + step + styles.size) % styles.size
        prefs.edit().putString(PREF_STYLE, styles[index].name).apply()
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    ClockWithMusic(link, onExit, modifier) { clockArea, dock ->
    val dockDrag by rememberUpdatedState(dock)
    Box(
        clockArea.pointerInput(Unit) {
            val swipeMin = 60.dp.toPx()
            val tapSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                var maxFingers = 1
                var start: Offset? = null
                var last: Offset? = null
                var moved = 0f
                var lastOne = down.position
                var dragging = false // 1 ngón đang kéo widget nhạc
                do {
                    val ev = awaitPointerEvent()
                    val pressed = ev.changes.filter { it.pressed }
                    maxFingers = max(maxFingers, pressed.size)
                    if (pressed.size >= 2) {
                        val c = Offset(pressed.map { it.position.x }.average().toFloat(), pressed.map { it.position.y }.average().toFloat())
                        if (start == null) start = c
                        last = c
                    } else if (pressed.size == 1) {
                        val p0 = pressed[0].position
                        moved = max(moved, (p0 - down.position).getDistance())
                        if (maxFingers == 1) {
                            val d = p0 - down.position
                            if (!dragging && moved > tapSlop) {
                                // Chỉ kéo theo trục của widget: ngang khi để ngang, dọc khi để dọc.
                                dragging = if (dockDrag.horizontal) abs(d.x) > abs(d.y) else abs(d.y) > abs(d.x)
                            }
                            if (dragging) {
                                val step = p0 - lastOne
                                dockDrag.onDelta(if (dockDrag.horizontal) -step.x else -step.y)
                            }
                        }
                        lastOne = p0
                    }
                    ev.changes.forEach { it.consume() }
                } while (ev.changes.any { it.pressed })
                if (dragging) dockDrag.onEnd()

                val s = start
                val l = last
                if (maxFingers >= 2 && s != null && l != null) {
                    val d = l - s
                    when {
                        abs(d.x) >= abs(d.y) && abs(d.x) > swipeMin -> switchStyle(if (d.x < 0) 1 else -1)
                        abs(d.y) > swipeMin -> switchStyle(if (d.y < 0) 1 else -1)
                    }
                } else if (maxFingers == 1 && moved < tapSlop) {
                    exit()
                }
            }
        },
    ) {
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val dir = direction
                (slideInHorizontally(Ios.smooth()) { it * dir / 3 } + fadeIn(tween(350)) + scaleIn(Ios.smooth(), 0.92f)) togetherWith
                    (slideOutHorizontally(tween(300)) { -it * dir / 3 } + fadeOut(tween(250)) + scaleOut(tween(300), 0.92f))
            },
            label = "clock-style",
        ) { i ->
            when (styles[i]) {
                ClockStyle.StandBy -> StandByClock(Modifier.fillMaxSize(), StandByPalette.White)
                ClockStyle.StandByPink -> StandByClock(Modifier.fillMaxSize(), StandByPalette.Pink)
                ClockStyle.Flip -> FlipClock(Modifier.fillMaxSize())
            }
        }
    }
    }
}
