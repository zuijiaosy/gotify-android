package com.lin.gotify.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lin.gotify.R
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.ui.MainActivity
import com.lin.gotify.ui.previewText

/**
 * 系统通知。对标 gotify-mac 的 NotificationService.swift，但在 Android 上是一等公民（ADR-A003）：
 * mac 版放弃通知（ADR-012）的原因是 macOS 签名限制，该约束在 Android 不存在。
 *
 * 优先级到通知重要性的映射沿用 Gotify 官方约定：
 *   0     无提示
 *   1-3   仅状态栏图标
 *   4-7   图标 + 声音
 *   8-10  图标 + 声音 + 震动
 */
class NotificationService(private val context: Context) {

    companion object {
        const val CHANNEL_FOREGROUND = "gotify_foreground"
        private const val CHANNEL_PRIORITY_MIN = "gotify_msg_min"
        private const val CHANNEL_PRIORITY_LOW = "gotify_msg_low"
        private const val CHANNEL_PRIORITY_DEFAULT = "gotify_msg_default"
        private const val CHANNEL_PRIORITY_HIGH = "gotify_msg_high"

        const val FOREGROUND_NOTIFICATION_ID = 1
    }

    private val manager: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels() {
        val channels = listOf(
            // 前台服务的常驻通知声明为 IMPORTANCE_MIN，但注意：系统会把前台服务通知
            // 强制提升到 IMPORTANCE_LOW（实测 dumpsys 显示 importance=2），
            // 所以状态栏仍会有一个常驻图标——这是 Android 的硬性要求，用户必须能看见前台服务。
            // 声明 MIN 仍有意义：它让通知排在通知栏底部且永不发声。
            NotificationChannel(
                CHANNEL_FOREGROUND, "连接状态", NotificationManager.IMPORTANCE_MIN
            ).apply { description = "显示与 Gotify 服务器的连接状态，可在系统设置中调整" },
            NotificationChannel(
                CHANNEL_PRIORITY_MIN, "消息（优先级 0）", NotificationManager.IMPORTANCE_MIN
            ),
            NotificationChannel(
                CHANNEL_PRIORITY_LOW, "消息（优先级 1-3）", NotificationManager.IMPORTANCE_LOW
            ),
            NotificationChannel(
                CHANNEL_PRIORITY_DEFAULT, "消息（优先级 4-7）", NotificationManager.IMPORTANCE_DEFAULT
            ),
            NotificationChannel(
                CHANNEL_PRIORITY_HIGH, "消息（优先级 8-10）", NotificationManager.IMPORTANCE_HIGH
            ).apply { enableVibration(true) }
        )
        manager.createNotificationChannels(channels)
    }

    private fun channelFor(priority: Int): String = when {
        priority >= 8 -> CHANNEL_PRIORITY_HIGH
        priority >= 4 -> CHANNEL_PRIORITY_DEFAULT
        priority >= 1 -> CHANNEL_PRIORITY_LOW
        else -> CHANNEL_PRIORITY_MIN
    }

    /** 调用方保证只对真正新增的消息调用（MessageStore.insert 返回 true） */
    fun notifyMessage(message: GotifyMessage, appName: String, sound: Boolean) {
        if (!hasPermission()) return

        val builder = NotificationCompat.Builder(context, channelFor(message.displayPriority))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$appName: ${message.displayTitle}")
            .setContentText(message.previewText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.previewText))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())

        if (!sound) builder.setSilent(true)

        // 用消息 id 作为通知 id：同一条消息重复投递时覆盖而非叠加
        manager.notify(message.id.toInt(), builder.build())
    }

    fun foregroundNotification(title: String, text: String? = null): Notification =
        NotificationCompat.Builder(context, CHANNEL_FOREGROUND)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .apply { text?.let { setContentText(it) } }
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openAppIntent())
            .build()

    fun updateForeground(title: String, text: String? = null) {
        if (!hasPermission()) return
        manager.notify(FOREGROUND_NOTIFICATION_ID, foregroundNotification(title, text))
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Android 13+ 需要运行时授权；未授权时静默跳过而不是崩溃 */
    private fun hasPermission(): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
}
