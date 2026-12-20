package com.streamdesk.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamdesk.Focus

/** Viên nhắc ở trên cùng: xin quyền "Không làm phiền" để chặn thông báo khi đang mở app. */
@Composable
fun FocusHint(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val granted by Focus.granted
    val dismissed by Focus.hintDismissed
    AnimatedVisibility(
        !granted && !dismissed,
        modifier = modifier,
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
            Svg(MoonSvg, Color(0xFFBF5AF2), Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Chặn thông báo khi mở app", color = Ios.Label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF0A84FF))
                    .clickable { Focus.openSettings(context) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) { Text("Cấp quyền", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.size(30.dp).clip(CircleShape).clickable { Focus.dismissHint(context) },
                contentAlignment = Alignment.Center,
            ) { Svg(CloseSvg, Ios.Secondary, Modifier.size(14.dp)) }
        }
    }
}
