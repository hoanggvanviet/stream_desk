package com.streamdesk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Size
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.VoicePhase
import com.streamdesk.VoiceUi

private val SiriColors = listOf(
    Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F), Color(0xFFFF9F0A),
    Color(0xFF64D2FF), Color(0xFF5E5CE6),
)

/**
 * Phản hồi của trợ lý "Javit ơi": viền màn hình sáng nhiều màu (kiểu Siri trên iOS) khi đang nghe,
 * và viên chữ ở dưới hiện câu đang nói hoặc kết quả. Lúc chờ chỉ có một chấm nhỏ báo micro đang bật.
 */
@Composable
fun VoiceOverlay(ui: VoiceUi, modifier: Modifier = Modifier) {
    val active = ui.phase == VoicePhase.Awake
    val showPill = ui.phase in setOf(VoicePhase.Awake, VoicePhase.Done, VoicePhase.Unknown, VoicePhase.Rejected)

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(active, enter = fadeIn(tween(250)), exit = fadeOut(tween(500))) {
            GlowEdge(Modifier.fillMaxSize())
        }

        // Chấm nhỏ: micro đang nghe câu gọi.
        AnimatedVisibility(
            ui.phase == VoicePhase.Idle,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 8.dp),
        ) {
            Box(Modifier.size(6.dp).background(Color(0xFFFF9F0A).copy(alpha = 0.8f), CircleShape))
        }

        AnimatedVisibility(
            showPill,
            enter = fadeIn(tween(200)) + slideInVertically(Ios.smooth()) { it } + scaleIn(Ios.bouncy(), 0.9f),
            exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { it / 2 } + scaleOut(tween(250), 0.95f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
        ) {
            val dot = when (ui.phase) {
                VoicePhase.Done -> Ios.Green
                VoicePhase.Rejected -> Ios.Red
                VoicePhase.Unknown -> Color(0xFFFF9F0A)
                else -> Color(0xFFBF5AF2)
            }
            Row(
                Modifier
                    .widthIn(max = 560.dp)
                    .glass(RoundedCornerShape(50), Color(0xF02C2C2E))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.phase == VoicePhase.Awake) ListeningOrb(Modifier.size(22.dp))
                else Box(Modifier.size(10.dp).background(dot, CircleShape))
                Spacer(Modifier.width(12.dp))
                AnimatedContent(ui.text, transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) }, label = "voice-text") { t ->
                    Text(
                        t,
                        color = Ios.Label,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Viền sáng chạy vòng quanh mép màn hình. Android 10 không có blur nên vẽ nhiều lớp mờ dần để giả quầng sáng. */
@Composable
private fun GlowEdge(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "glow")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "angle")
    val pulse by t.animateFloat(0.75f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Box(
        modifier.drawBehind {
            val r = 34.dp.toPx()
            val layers = listOf(26.dp to 0.10f, 16.dp to 0.18f, 9.dp to 0.35f, 4.dp to 0.9f)
            for ((w, a) in layers) {
                val px = w.toPx()
                // Gradient quét quanh tâm, xoay bằng ma trận của shader: khung đứng yên, chỉ màu chạy.
                val shader = SweepGradient(
                    center.x, center.y,
                    SiriColors.map { it.copy(alpha = a * pulse).toArgb() }.toIntArray(),
                    null,
                ).apply { setLocalMatrix(Matrix().apply { setRotate(angle, center.x, center.y) }) }
                drawRoundRect(
                    brush = ShaderBrush(shader),
                    topLeft = Offset(px / 2, px / 2),
                    size = Size(size.width - px, size.height - px),
                    cornerRadius = CornerRadius(r),
                    style = Stroke(px),
                )
            }
        },
    )
}

/** Quả cầu nhỏ đổi màu trong viên chữ khi đang nghe. */
@Composable
internal fun ListeningOrb(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "orb")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "orb-angle")
    Box(
        modifier.drawBehind {
            rotate(angle) { drawCircle(Brush.sweepGradient(SiriColors, center)) }
            drawCircle(Color.White.copy(alpha = 0.25f), radius = size.minDimension / 4)
        },
    )
}
