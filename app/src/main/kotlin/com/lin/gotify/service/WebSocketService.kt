package com.lin.gotify.service

import android.app.AlarmManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.lin.gotify.gotifyApp
import com.lin.gotify.net.GotifyError
import com.lin.gotify.notify.NotificationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * 前台服务：持有 WebSocket 长连接，把流事件转发给 GotifyRepository。
 * 结构移植自官方 gotify/android 的 WebSocketService（ADR-A002）。
 *
 * 必须是前台服务：Android 8+ 会杀掉后台进程，普通 Service 撑不过息屏。
 * 代价是通知栏一条常驻通知，已用 IMPORTANCE_MIN 让它沉底。
 */
class WebSocketService : Service() {

    companion object {
        private const val TAG = "GotifyService"
        private const val ACTION_RECONNECT = "com.lin.gotify.action.RECONNECT"

        /** 确保服务在运行。已有连接时不打断——Activity 每次重建都会调这里 */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, WebSocketService::class.java)
            )
        }

        /** 强制重建连接：改了服务器地址/Token，或用户手动点刷新 */
        fun reconnect(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WebSocketService::class.java).setAction(ACTION_RECONNECT)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WebSocketService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: WebSocketConnection? = null
    private var networkCallbackRegistered = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Log.i(TAG, "网络恢复，尝试重连")
            connection?.start()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            Log.i(TAG, "网络属性变化，尝试重连")
            connection?.start()
        }
    }

    private val notifier: NotificationService
        get() = gotifyApp.notifier

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须在 5 秒内调用 startForeground，网络操作要放到后面异步做
        startForegroundCompat()

        // 转屏/退后台会让 Activity 重建并再次调 start()，此时若无脑重连
        // 会平白掐断一次连接。只有显式要求重连才重建。
        if (connection != null && intent?.action != ACTION_RECONNECT) {
            Log.i(TAG, "连接已存在，忽略重复启动")
            return START_STICKY
        }

        connection?.close()
        scope.launch { startPushService() }
        // START_STICKY：进程被系统回收后自动重建（官方同款）
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification = notifier.foregroundNotification("Gotify", "正在连接…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationService.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationService.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private suspend fun startPushService() {
        val repository = gotifyApp.repository
        val shouldConnect = repository.refresh()
        val config = gotifyApp.settings.current()

        // 完全没配置就别赖在通知栏：停掉服务，等用户填完设置再由 Activity 拉起
        if (!config.isConfigured) {
            Log.i(TAG, "未配置服务器，停止服务")
            stopSelf()
            return
        }
        if (!shouldConnect) {
            // 已配置但连不上（如 Token 401），保留通知提示用户去处理
            notifier.updateForeground("Gotify", "连接失败，请检查服务器地址与 Token")
            return
        }

        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        connection = WebSocketConnection(
            baseUrl = config.serverURL,
            token = config.clientToken,
            alarmManager = alarmManager,
            onOpen = {
                notifier.updateForeground("Gotify", "已连接")
                // 首次连上与重连都要补拉：refresh 与流建立之间的间隙可能漏消息
                scope.launch { repository.onStreamConnected() }
            },
            onMessage = { message ->
                scope.launch { repository.onStreamMessage(message) }
            },
            onClose = {
                notifier.updateForeground("Gotify", "连接已断开，正在重连")
                scope.launch { handleClose() }
            },
            onFailure = { status, reconnectIn ->
                notifier.updateForeground("Gotify", "连接失败（$status），$reconnectIn 后重试")
                scope.launch { repository.onStreamDisconnected("连接中断，稍后重连") }
            },
            onReconnected = {
                // onOpen 已经触发补拉，这里只记录
                Log.i(TAG, "WebSocket 重连成功")
            }
        )
        connection?.start()

        if (!networkCallbackRegistered) {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.registerDefaultNetworkCallback(networkCallback) }
                .onSuccess { networkCallbackRegistered = true }
                .onFailure { Log.e(TAG, "注册网络回调失败", it) }
        }
    }

    /**
     * 连接被关闭时先确认 Token 是否还有效：401 说明用户在服务端删了 Token，
     * 此时无脑重连只会空转，应提示用户。移植自官方实现。
     */
    private suspend fun handleClose() {
        val client = gotifyApp.repository.currentClient ?: return
        try {
            client.currentUser()
            connection?.scheduleReconnectNow(15.seconds)
        } catch (_: GotifyError.Unauthorized) {
            notifier.updateForeground("需要重新配置", "Token 已失效，请在应用内更新")
            gotifyApp.repository.onStreamDisconnected("Token 已失效（401）")
        } catch (_: Exception) {
            // 其它错误说明只是网络问题，照常重连
            connection?.scheduleReconnectNow(15.seconds)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        connection?.close()
        if (networkCallbackRegistered) {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        scope.cancel()
        Log.w(TAG, "WebSocketService destroyed")
    }
}
