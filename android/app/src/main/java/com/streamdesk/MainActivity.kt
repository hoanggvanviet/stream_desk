package com.streamdesk

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.streamdesk.ui.StreamDeskRoot

class MainActivity : ComponentActivity() {
    private val link get() = (application as App).link

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        // Bàn phím đóng lại thì Android hay hiện lại thanh trạng thái: ẩn lại.
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            if (!insets.isVisible(WindowInsetsCompat.Type.ime()) && insets.isVisible(WindowInsetsCompat.Type.statusBars())) {
                v.removeCallbacks(rehide)
                v.postDelayed(rehide, 1500)
            }
            ViewCompat.onApplyWindowInsets(v, insets)
        }
        setContent { StreamDeskRoot(link) }
    }

    override fun onStart() {
        super.onStart()
        link.start()
        Focus.enter(this)
    }

    override fun onResume() {
        super.onResume()
        Focus.refresh(this) // quay lại từ trang Cài đặt sau khi cấp quyền
        Focus.enter(this)
    }

    override fun onStop() {
        link.stop()
        Focus.exit(this)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private val rehide = Runnable { hideSystemBars() }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
