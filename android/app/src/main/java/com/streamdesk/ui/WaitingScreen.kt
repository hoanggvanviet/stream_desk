package com.streamdesk.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.PcLink
import com.streamdesk.WakeOnLan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sau khi bấm, nút giữ trạng thái "đã gửi" (xanh lá, có sóng lan) bao lâu. */
private const val SENT_HOLD_MS = 30_000L

@Composable
fun WaitingScreen(link: PcLink) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var status by remember { mutableStateOf<String?>(null) }
    var sentAt by remember { mutableLongStateOf(0L) }
    val mac = link.mac
    val name = link.pcName
    val enabled = mac != null

    LaunchedEffect(sentAt) {
        if (sentAt != 0L) {
            delay(SENT_HOLD_MS)
            sentAt = 0L
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Đang chờ máy tính", color = Ios.Label, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            if (name != null) "Đang tìm máy tính qua cáp USB hoặc Wi-Fi" else "Cắm cáp USB hoặc dùng chung Wi-Fi với máy tính",
            color = Ios.Secondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))

        PowerButton(sent = sentAt != 0L, enabled = enabled) {
            val target = mac ?: return@PowerButton
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            sentAt = System.currentTimeMillis()
            scope.launch {
                status = try {
                    withContext(Dispatchers.IO) { WakeOnLan.send(target, link.broadcast) }
                    "Đã gửi tín hiệu bật máy. Chờ khoảng 10–30 giây…"
                } catch (e: Exception) {
                    "Gửi tín hiệu thất bại: ${e.message}"
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Bật máy tính", color = if (enabled) Ios.Label else Ios.Tertiary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            status ?: if (enabled) "Điện thoại cần bắt cùng Wi-Fi với máy tính" else "Kết nối với máy tính một lần để app nhớ cách bật máy",
            color = Ios.Secondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Nút nguồn kiểu Control Center: vòng kính lớn, nhấn thì lún xuống (lò xo).
 * Sau khi gửi: nền xanh lá, icon trắng, có các vòng sóng lan ra trong lúc chờ.
 */
@Composable
private fun PowerButton(sent: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, Ios.bouncy(), label = "power-press")
    val bg by animateColorAsState(if (sent) Ios.Green else Color.White.copy(alpha = 0.14f), tween(350), label = "power-bg")
    val iconColor by animateColorAsState(
        when {
            sent -> Color.White
            enabled -> Ios.Label
            else -> Ios.Tertiary
        },
        tween(350),
        label = "power-icon",
    )

    Box(Modifier.size(176.dp), contentAlignment = Alignment.Center) {
        if (sent) {
            val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
                0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "p",
            )
            Canvas(Modifier.size(176.dp)) {
                val base = 59.dp.toPx()
                for (k in 0..1) {
                    val p = (pulse + k * 0.5f) % 1f
                    drawCircle(
                        Ios.Green.copy(alpha = (1f - p) * 0.55f),
                        radius = base + p * (size.minDimension / 2f - base),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
        }
        Box(
            Modifier
                .size(118.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .glass(CircleShape, bg)
                .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Svg(PowerSvg, iconColor, Modifier.size(48.dp))
        }
    }
}
