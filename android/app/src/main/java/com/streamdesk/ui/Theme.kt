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

/** Màu cho giao diện sáng (màn điều khiển), giống Control Center iOS ở chế độ sáng. */
object Lt {
    val Label = Color(0xFF000000)
    val Secondary = Color(0x993C3C43)
    val Tertiary = Color(0x4D3C3C43)
    val Module = Color(0x8CFFFFFF)   // khối lớn: trắng đục
    val Button = Color(0x14000000)   // nút tròn khi tắt: xám nhạt
    val Track = Color(0x24000000)    // rãnh thanh trượt
    val Sheet = Color(0xF7F7F7FA)    // bảng nổi, hộp hỏi lại
    val Divider = Color(0x29000000)
    val Scrim = Color(0x40000000)
    val Blue = Color(0xFF007AFF)
}

/** Lớp kính sáng: nền trắng đục, viền trắng phía trên, viền xám rất nhạt phía dưới để tách khỏi nền. */
fun Modifier.lightGlass(shape: Shape, tint: Color = Lt.Module): Modifier = this
    .clip(shape)
    .background(tint)
    .border(
        1.dp,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.95f),
            0.6f to Color.White.copy(alpha = 0.35f),
            1f to Color.Black.copy(alpha = 0.06f),
        ),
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

/** Nền tối có các vệt màu hồng/tím trôi chậm, để lớp kính có thứ "nhìn xuyên qua". */
@Composable
fun Wallpaper(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t by rememberInfiniteTransition(label = "wall").animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
    )
    Box(
        modifier
            .fillMaxSize()
            .background(Color(0xFFEDEEF3))
            .drawBehind {
                val w = size.width
                val h = size.height
                fun blob(x: Float, y: Float, r: Float, c: Color) = drawCircle(
                    Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(x, y), radius = r),
                    radius = r,
                    center = Offset(x, y),
                )
                blob(w * (0.15f + 0.10f * t), h * (0.20f + 0.10f * t), maxOf(w, h) * 0.55f, Color(0x80B9D4FF))
                blob(w * (0.90f - 0.12f * t), h * (0.85f - 0.08f * t), maxOf(w, h) * 0.60f, Color(0x66D6CCFF))
                blob(w * (0.55f + 0.08f * t), h * (0.55f - 0.12f * t), maxOf(w, h) * 0.35f, Color(0xCCFFFFFF))
            },
        content = content,
    )
}
