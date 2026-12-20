package com.streamdesk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.VoiceAssistant
import com.streamdesk.VoiceSetup

private val Blue = Color(0xFF0A84FF)

/**
 * Nút "Cài đặt giọng" ở trên cùng (chỉ hiện khi chưa có mẫu giọng) và hộp hướng dẫn nói "Javit ơi" 5 lần.
 * Cài xong thì cả hai biến mất.
 */
@Composable
fun VoiceSetupUi(setup: VoiceSetup, voice: VoiceAssistant, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            setup.needed && !setup.active,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn() + slideInVertically(Ios.bouncy()) { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .glass(CircleShape, Color(0xE61C1C1E))
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Svg(MicSvg, Color(0xFFBF5AF2), Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Trợ lý chưa biết giọng bạn", color = Ios.Label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Blue)
                        .clickable { voice.startEnroll() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) { Text("Cài đặt giọng", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        AnimatedVisibility(setup.active, enter = fadeIn(tween(200)), exit = fadeOut(tween(250))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .pointerInput(Unit) { detectTapGestures { } },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .animateEnterExit(enter = scaleIn(Ios.bouncy(), 0.85f), exit = scaleOut(tween(200), 0.95f))
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 380.dp)
                        .glass(RoundedCornerShape(28.dp), Color(0xF52C2C2E))
                        .padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ListeningOrb(Modifier.size(56.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("Cài đặt giọng", color = Ios.Label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Nói \"Javit ơi\" ${setup.total} lần,\nmỗi lần nghỉ khoảng 1 giây.",
                        color = Ios.Secondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(setup.total) { i -> ProgressDot(filled = i < setup.done) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("${setup.done}/${setup.total}", color = Ios.Secondary, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .clickable { voice.cancelEnroll() }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) { Text("Hủy", color = Blue, fontSize = 16.sp) }
                }
            }
        }
    }
}

@Composable
private fun ProgressDot(filled: Boolean) {
    val color by animateColorAsState(if (filled) Ios.Green else Color.White.copy(alpha = 0.18f), tween(250), label = "dot")
    val scale by animateFloatAsState(if (filled) 1f else 0.8f, Ios.bouncy(), label = "dot-scale")
    Box(Modifier.size(16.dp).scale(scale).background(color, CircleShape))
}
