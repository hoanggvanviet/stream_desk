package com.streamdesk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/**
 * Đồng hồ kiểu StandBy của iPhone: chữ số bo tròn rất đậm màu hồng, xếp sát chồng lên nhau,
 * hai chấm hồng nhạt nằm đè ở giữa. Ngang: "21:30" trên một dòng; dọc: giờ trên, phút dưới.
 */
@Composable
fun StandByClock(modifier: Modifier = Modifier, palette: StandByPalette = StandByPalette.White) {
    CompositionLocalProvider(LocalPalette provides palette) { StandByContent(modifier) }
}

@Composable
private fun StandByContent(modifier: Modifier) {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }
    val hh = "%02d".format(now.hour)
    val mm = "%02d".format(now.minute)
    val footer = now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.ENGLISH) + " " + now.dayOfMonth

    BoxWithConstraints(modifier.background(Color.Black)) {
        val landscape = maxWidth > maxHeight
        // em = cỡ chữ (dp). Mỗi chữ số rộng ~0.62em, chồng lên nhau 0.07em.
        val em: Dp = if (landscape) {
            minOf(maxWidth * 0.94f / 2.35f, maxHeight * 0.92f)
        } else {
            minOf(maxWidth * 0.92f / 1.2f, maxHeight * 0.9f / 1.62f)
        }

        Box(Modifier.align(Alignment.Center)) {
            if (landscape) {
                Overlap(spacing = -em * 0.07f, vertical = false) {
                    Digit(hh[0], em)
                    Digit(hh[1], em)
                    Colon(em, vertical = true, modifier = Modifier.zIndex(10f))
                    Digit(mm[0], em)
                    Digit(mm[1], em)
                }
            } else {
                Overlap(spacing = -em * 0.16f, vertical = true) {
                    Overlap(spacing = -em * 0.07f, vertical = false) {
                        Digit(hh[0], em)
                        Digit(hh[1], em)
                    }
                    Colon(em, vertical = false, modifier = Modifier.zIndex(10f))
                    Overlap(spacing = -em * 0.07f, vertical = false) {
                        Digit(mm[0], em)
                        Digit(mm[1], em)
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(LocalPalette.current.dot))
            Spacer(Modifier.width(7.dp))
            Text(footer, color = Ios.Secondary, fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

/** Một chữ số: khi đổi thì số cũ trượt lên mờ đi, số mới nảy lên từ dưới (kiểu numericText của iOS). */
@Composable
private fun Digit(d: Char, em: Dp) {
    val density = LocalDensity.current
    val fontSize = with(density) { em.toSp() }
    val strokePx = with(density) { em.toPx() * 0.07f }
    Box(Modifier.size(width = em * 0.62f, height = em * 0.78f), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = d,
            transitionSpec = {
                (slideInVertically(Ios.bouncy()) { it / 2 } + fadeIn(tween(260)) + scaleIn(Ios.bouncy(), 0.8f)) togetherWith
                    (slideOutVertically(tween(260)) { -it / 2 } + fadeOut(tween(200)) + scaleOut(tween(260), 0.8f)) using
                    SizeTransform(clip = false)
            },
            modifier = Modifier.wrapContentSize(unbounded = true),
            label = "digit",
        ) { c ->
            Box(contentAlignment = Alignment.Center) {
                val base = TextStyle(
                    fontFamily = Rounded,
                    fontWeight = FontWeight.Black,
                    fontSize = fontSize,
                    lineHeight = fontSize,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                )
                // Viền đen mảnh tách các chữ số chồng lên nhau, như trên StandBy.
                Text(c.toString(), style = base.copy(color = Color.Black, drawStyle = Stroke(width = strokePx)), softWrap = false)
                Text(c.toString(), style = base.copy(color = LocalPalette.current.digit, drawStyle = Fill), softWrap = false)
            }
        }
    }
}

@Composable
private fun Colon(em: Dp, vertical: Boolean, modifier: Modifier = Modifier) {
    val dot = em * 0.15f
    val gap = em * 0.2f
    Box(modifier.size(if (vertical) em * 0.05f else em, if (vertical) em else em * 0.05f), contentAlignment = Alignment.Center) {
        Layout(content = {
            Box(Modifier.size(dot).clip(CircleShape).background(LocalPalette.current.colon))
            Box(Modifier.size(dot).clip(CircleShape).background(LocalPalette.current.colon))
        }) { measurables, _ ->
            val ps = measurables.map { it.measure(Constraints()) }
            val g = gap.roundToPx()
            layout(0, 0) {
                val d = ps[0].width
                if (vertical) {
                    ps[0].place(-d / 2, -g - d / 2)
                    ps[1].place(-d / 2, g - d / 2)
                } else {
                    ps[0].place(-g - d / 2, -d / 2)
                    ps[1].place(g - d / 2, -d / 2)
                }
            }
        }
    }
}

/** Xếp các phần tử theo hàng (hoặc cột) với khoảng cách có thể âm để chúng chồng lên nhau. */
@Composable
private fun Overlap(spacing: Dp, vertical: Boolean, content: @Composable () -> Unit) {
    Layout(content) { measurables, _ ->
        val ps = measurables.map { it.measure(Constraints()) }
        val sp = spacing.roundToPx()
        if (vertical) {
            val w = ps.maxOf { it.width }
            val h = ps.sumOf { it.height } + sp * (ps.size - 1)
            layout(w, h) {
                var y = 0
                ps.forEach {
                    it.place((w - it.width) / 2, y)
                    y += it.height + sp
                }
            }
        } else {
            val w = ps.sumOf { it.width } + sp * (ps.size - 1)
            val h = ps.maxOf { it.height }
            layout(w, h) {
                var x = 0
                ps.forEach {
                    it.place(x, (h - it.height) / 2)
                    x += it.width + sp
                }
            }
        }
    }
}

/** Bảng màu của đồng hồ StandBy: chữ số, hai chấm, chấm cạnh ngày. */
class StandByPalette(val digit: Color, val colon: Color, val dot: Color) {
    companion object {
        // Tông trắng: hai chấm xám để vẫn tách khỏi chữ số khi đè lên nhau.
        val White = StandByPalette(Color(0xFFF2F2F7), Color(0xFF8E8E93), Color(0xFFF2F2F7))
        val Pink = StandByPalette(Ios.Pink, Ios.PinkLight, Ios.Pink)
    }
}

private val LocalPalette = staticCompositionLocalOf { StandByPalette.White }
