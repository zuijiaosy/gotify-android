package com.lin.gotify.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 开机自启：不重启服务的话，重启手机后就再也收不到消息，直到用户手动打开应用 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // 刻意不在这里读配置判断是否已配置：onReceive 跑在主线程，读 DataStore 要 IO；
        // 而且 Android 12+ 要求前台服务在 receiver 的生命周期内同步启动，异步读完再启动可能超窗。
        // 未配置的情况由 WebSocketService 自己 stopSelf 处理。
        WebSocketService.start(context)
    }
}
