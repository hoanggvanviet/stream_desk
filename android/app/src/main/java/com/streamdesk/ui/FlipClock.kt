package com.streamdesk.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

private val CardTop = Color(0xFF222222)
private val CardBottom = Color(0xFF1B1B1B)
private val Digit = Color(0xFFE4E4E4)

/** Đồng hồ lật: dọc thì giờ trên / phút dưới, ngang thì nằm cạnh nhau. Thứ + ngày ở góc thẻ phút. */
@Composable
fun FlipClock(modifier: Modifier = Modifier) {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }
    val hh = "%02d".format(now.hour)
    val mm = "%02d".format(now.minute)
    val day = now.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.ENGLISH).lowercase()
    val date = "%02d".format(now.dayOfMonth)

    BoxWithConstraints(modifier.background(Color.Black).padding(14.dp)) {
        val landscape = maxWidth > maxHeight
        val gap = 14.dp
        if (landscape) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                FlipCard(hh, Modifier.weight(1f).fillMaxHeight())
                MinuteCard(mm, day, date, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                FlipCard(hh, Modifier.weight(1f).fillMaxWidth())
                MinuteCard(mm, day, date, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MinuteCard(mm: String, day: String, date: String, modifier: Modifier) {
    Box(modifier) {
        FlipCard(mm, Modifier.fillMaxSize())
        Text(
            day,
            color = Color(0xFFBDBDBD),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 12.dp),
        )
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            date.forEach { c ->
                FlipCard(
                    c.toString(),
                    Modifier.size(width = 26.dp, height = 36.dp),
                    corner = 4.dp,
                    hinge = 1.dp,
                    top = Color(0xFF0E0E0E),
                    bottom = Color(0xFF0A0A0A),
                )
            }
        }
    }
}

/** Một thẻ số lật. Khi giá trị đổi: nửa trên cũ gập xuống, nửa dưới mới hạ vào chỗ. */
@Composable
fun FlipCard(
    value: String,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    hinge: Dp = 3.dp,
    top: Color = CardTop,
    bottom: Color = CardBottom,
) {
    var current by remember { mutableStateOf(value) }
    var previous by remember { mutableStateOf(value) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(value) {
        if (value != current) {
            previous = current
            current = value
            progress.snapTo(0f)
            progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        }
    }

    BoxWithConstraints(modifier) {
        val full = maxHeight
        val density = LocalDensity.current
        val fontSize: TextUnit = with(density) {
            val byHeight = maxHeight.toPx() * 0.78f
            val byWidth = maxWidth.toPx() / (0.62f * value.length + 0.12f)
            minOf(byHeight, byWidth).toSp()
        }
        val p = progress.value

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CardHalf(current, top = true, full, fontSize, corner, top)
                if (p < 0.5f) {
                    CardHalf(
                        previous, top = true, full, fontSize, corner, top,
                        Modifier
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, 1f)
                                rotationX = -180f * p
                                cameraDistance = 24f * density.density
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(Color.Black.copy(alpha = 0.5f * p * 2f))
                            },
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                CardHalf(if (p >= 1f) current else previous, top = false, full, fontSize, corner, bottom)
                if (p >= 0.5f && p < 1f) {
                    CardHalf(
                        current, top = false, full, fontSize, corner, bottom,
                        Modifier
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                rotationX = 180f * (1f - p)
                                cameraDistance = 24f * density.density
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(Color.Black.copy(alpha = 0.4f * (1f - p) * 2f))
                            },
                    )
                }
            }
        }
        // Khe bản lề giữa hai nửa.
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(hinge).background(Color.Black))
    }
}

@Composable
private fun CardHalf(
    text: String,
    top: Boolean,
    full: Dp,
    fontSize: TextUnit,
    corner: Dp,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    val shape = if (top) {
        RoundedCornerShape(topStart = corner, topEnd = corner)
    } else {
        RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
    }
    Box(modifier.fillMaxSize().clip(shape).background(bg)) {
        // Vẽ cả con số với chiều cao đầy đủ, rồi cắt lấy nửa trên hoặc nửa dưới.
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom, unbounded = true)
                .height(full),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                color = Digit,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
                softWrap = false,
                maxLines = 1,
            )
        }
    }
}
