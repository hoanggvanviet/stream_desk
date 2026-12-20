package com.streamdesk.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streamdesk.R

/** Nunito (bo tròn, rất đậm): gần với font số SF Rounded của StandBy trên iPhone. */
val Rounded = FontFamily(
    Font(R.font.nunito, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(1000))),
    Font(R.font.nunito, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
    Font(R.font.nunito, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.nunito, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
)

object Ios {
    val Pink = Color(0xFFE0457B)
    val PinkLight = Color(0xFFF6C1D2)
    val Green = Color(0xFF30D158)
    val Red = Color(0xFFFF453A)
    val Label = Color(0xFFFFFFFF)
    val Secondary = Color(0x99EBEBF5) // secondaryLabel (dark)
    val Tertiary = Color(0x4DEBEBF5)
    val SymbolOnLight = Color(0xFF3A3A3C)

    /** Lò xo kiểu iOS: nảy nhẹ, dừng nhanh. */
    fun <T> bouncy() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    fun <T> smooth() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
}

/** Tông màu của màn điều khiển: sáng hoặc tối. Đọc trong lúc vẽ nên đổi là giao diện tự vẽ lại. */
object Tone {
    private const val PREF = "tone"
    var dark by mutableStateOf(false)
        private set

    fun load(context: Context) {
        dark = context.getSharedPreferences("streamdesk", Context.MODE_PRIVATE).getString(PREF, "light") == "dark"
    }

    fun toggle(context: Context) {
        dark = !dark
        context.getSharedPreferences("streamdesk", Context.MODE_PRIVATE).edit()
            .putString(PREF, if (dark) "dark" else "light").apply()
    }
}

/** Màu của màn điều khiển theo tông hiện tại (giống Control Center iOS ở chế độ sáng / tối). */
object Lt {
    private inline fun pick(light: Long, dark: Long) = Color(if (Tone.dark) dark else light)
    val Label get() = pick(0xFF000000, 0xFFFFFFFF)
    val Secondary get() = pick(0x993C3C43, 0x99EBEBF5)
    val Tertiary get() = pick(0x4D3C3C43, 0x4DEBEBF5)
    val Module get() = pick(0x8CFFFFFF, 0x1FFFFFFF)   // khối lớn
    val Button get() = pick(0x14000000, 0x24FFFFFF)   // nút tròn khi tắt
    val Track get() = pick(0x24000000, 0x24FFFFFF)    // rãnh thanh trượt
    val Sheet get() = pick(0xF7F7F7FA, 0xF52C2C2E)    // bảng nổi, hộp hỏi lại
    val Divider get() = pick(0x29000000, 0x2EFFFFFF)
    val Scrim get() = pick(0x40000000, 0xB8000000)
    val Blue get() = pick(0xFF007AFF, 0xFF0A84FF)
}

/** Lớp kính của màn điều khiển: viền sáng phía trên mờ dần xuống dưới. */
fun Modifier.lightGlass(shape: Shape, tint: Color = Lt.Module): Modifier = this
    .clip(shape)
    .background(tint)
    .border(
        1.dp,
        if (Tone.dark) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.40f),
                0.5f to Color.White.copy(alpha = 0.08f),
                1f to Color.White.copy(alpha = 0.16f),
            )
        } else {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.95f),
                0.6f to Color.White.copy(alpha = 0.35f),
                1f to Color.Black.copy(alpha = 0.06f),
            )
        },
        shape,
    )

/**
 * Lớp "kính" kiểu Liquid Glass: nền trắng trong suốt, viền sáng phía trên mờ dần xuống dưới,
 * và một vệt sáng ở mép trên.
 */
fun Modifier.glass(shape: Shape, tint: Color = Color.White.copy(alpha = 0.10f)): Modifier = this
    .clip(shape)
    .background(tint)
    .background(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.10f),
            0.35f to Color.Transparent,
        ),
    )
    .border(
        1.dp,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.45f),
            0.5f to Color.White.copy(alpha = 0.08f),
            1f to Color.White.copy(alpha = 0.18f),
        ),
        shape,
    )

/** Yêu cầu mở màn Đang phát từ nơi khác (vd. chạm widget nhạc trên đồng hồ); màn điều khiển nhận rồi xóa. */
object OpenPlayerRequest {
    var pending by mutableStateOf(false)

    /** Đang chuyển từ đồng hồ sang màn Đang phát: đồng hồ mờ dần để lộ màn phát đã nằm sẵn bên dưới. */
    var fromClock by mutableStateOf(false)

    /** Màn phát đã dựng xong bên dưới đồng hồ: giờ mới cho đồng hồ mờ đi (tránh giật khung đầu). */
    var readyBehindClock by mutableStateOf(false)
}

/** Đường cong chuyển cảnh kiểu iOS: nhanh lúc đầu, chậm dần, không nảy. */
val EaseOutSoft = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** true khi màn điều khiển đang bị đồng hồ che kín: tạm dừng các chuyển động chạy liên tục bên dưới. */
object Covered {
    var value by mutableStateOf(false)
}

/** Nền có các vầng sáng trôi chậm (sáng: xanh/tím nhạt; tối: xám xanh), để lớp kính có thứ "nhìn xuyên qua". */
@Composable
fun Wallpaper(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    // Trôi qua lại 24 giây mỗi chiều; dừng khi màn này bị che (đồng hồ) để không vẽ lại vô ích.
    val drift = remember { Animatable(0f) }
    val covered = Covered.value
    LaunchedEffect(covered) {
        if (covered) return@LaunchedEffect
        while (true) {
            val target = if (drift.value < 0.5f) 1f else 0f
            drift.animateTo(target, tween((24_000 * kotlin.math.abs(target - drift.value)).toInt().coerceAtLeast(1), easing = LinearEasing))
        }
    }
    val t = drift.value
    Box(
        modifier
            .fillMaxSize()
            .background(if (Tone.dark) Color(0xFF0B0B0D) else Color(0xFFEDEEF3))
            .drawBehind {
                val w = size.width
                val h = size.height
                fun blob(x: Float, y: Float, r: Float, c: Color) = drawCircle(
                    Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(x, y), radius = r),
                    radius = r,
                    center = Offset(x, y),
                )
                val dark = Tone.dark
                blob(w * (0.15f + 0.10f * t), h * (0.20f + 0.10f * t), maxOf(w, h) * 0.55f, Color(if (dark) 0x553A4766L else 0x80B9D4FFL))
                blob(w * (0.90f - 0.12f * t), h * (0.85f - 0.08f * t), maxOf(w, h) * 0.60f, Color(if (dark) 0x44454A5CL else 0x66D6CCFFL))
                blob(w * (0.55f + 0.08f * t), h * (0.55f - 0.12f * t), maxOf(w, h) * 0.35f, Color(if (dark) 0x1AFFFFFFL else 0xCCFFFFFFL))
            },
        content = content,
    )
}
