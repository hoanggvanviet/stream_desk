package com.streamdesk

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf

/**
 * Chế độ tập trung: khi app đang mở thì bật "Không làm phiền" (chặn mọi thông báo,
 * không hiện cửa sổ nổi / biểu tượng, chỉ giữ báo thức), khi thoát app thì trả lại như cũ.
 * Android yêu cầu người dùng tự cấp quyền "Truy cập Không làm phiền" cho app một lần.
 */
object Focus {
    private const val PREFS = "streamdesk"
    private const val KEY_SAVED = "dnd_saved" // đang giữ trạng thái cũ để trả lại
    private const val KEY_FILTER = "dnd_filter"
    private const val KEY_POLICY = "dnd_policy" // priorityCategories,callSenders,messageSenders,visualEffects
    private const val KEY_DISMISSED = "dnd_hint_dismissed"

    /** Đã được cấp quyền chưa (UI dùng để hiện nút xin quyền). */
    val granted = mutableStateOf(false)
    val hintDismissed = mutableStateOf(false)

    fun refresh(context: Context) {
        granted.value = nm(context).isNotificationPolicyAccessGranted
        hintDismissed.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DISMISSED, false)
    }

    fun dismissHint(context: Context) {
        hintDismissed.value = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DISMISSED, true).apply()
    }

    fun openSettings(context: Context) {
        // Mở trong cùng tác vụ với app để bấm "quay lại" là về thẳng app.
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Gọi khi app hiện lên. */
    fun enter(context: Context) {
        refresh(context)
        val nm = nm(context)
        if (!nm.isNotificationPolicyAccessGranted) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Nếu lần trước app bị tắt đột ngột thì trạng thái cũ vẫn đang được giữ: không ghi đè.
        if (!prefs.getBoolean(KEY_SAVED, false)) {
            val p = nm.notificationPolicy
            prefs.edit()
                .putBoolean(KEY_SAVED, true)
                .putInt(KEY_FILTER, nm.currentInterruptionFilter)
                .putString(KEY_POLICY, "${p.priorityCategories},${p.priorityCallSenders},${p.priorityMessageSenders},${p.suppressedVisualEffects}")
                .apply()
        }
        runCatching {
            val all = NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF or
                NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_ON or
                NotificationManager.Policy.SUPPRESSED_EFFECT_FULL_SCREEN_INTENT or
                NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS or
                NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or
                NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE or
                NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT or
                NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST
            // Chỉ cho báo thức và âm thanh media lọt qua; không cuộc gọi, tin nhắn, nhắc nhở.
            nm.notificationPolicy = NotificationManager.Policy(
                NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS or NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA,
                NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                all,
            )
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }
    }

    /** Gọi khi app bị ẩn: trả lại đúng trạng thái trước khi mở app. */
    fun exit(context: Context) {
        val nm = nm(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SAVED, false) || !nm.isNotificationPolicyAccessGranted) return
        runCatching {
            prefs.getString(KEY_POLICY, null)?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 4 }?.let { (c, cs, ms, v) ->
                nm.notificationPolicy = NotificationManager.Policy(c, cs, ms, v)
            }
            nm.setInterruptionFilter(prefs.getInt(KEY_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL))
        }
        prefs.edit().putBoolean(KEY_SAVED, false).apply()
    }

    private fun nm(context: Context) = context.getSystemService(NotificationManager::class.java)
}
