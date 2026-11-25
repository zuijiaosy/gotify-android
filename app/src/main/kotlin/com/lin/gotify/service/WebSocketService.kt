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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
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

    // 主线程（onStartCommand / Alarm）、ConnectivityThread、IO 协程都会读写
    @Volatile
    private var connection: WebSocketConnection? = null

    /** 正在进行的建连流程；串行化，避免连点刷新时并发建出多条连接 */
    private var connectJob: Job? = null
    private val connectMutex = Mutex()

    private var networkCallbackRegistered = false

    /** 上一次的默认网络；变了说明旧 socket 绑在已失效的网络上 */
    @Volatile
    private var lastNetwork: Network? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val previous = lastNetwork
            lastNetwork = network
            if (previous != null && previous != network) {
                // Wi-Fi ⇄ 移动网络切换：旧连接状态还是 CONNECTED，start() 会跳过，必须强制重建
                Log.i(TAG, "默认网络切换，强制重连")
                connection?.restart()
            } else {
                Log.i(TAG, "网络可用，尝试重连")
                connection?.start()
            }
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

        val forced = intent?.action == ACTION_RECONNECT
        // 转屏/退后台会让 Activity 重建并再次调 start()，此时若无脑重连
        // 会平白掐断一次连接。只有显式要求重连才重建。
        val existing = connection
        if (existing != null && !forced) {
            // 但若正处于退避等待（最长 20 分钟），用户打开应用时应立即重试：
            // start() 在 CONNECTING/CONNECTED 时是空操作，不会打断现有连接
            Log.i(TAG, "连接已存在，跳过重建")
            existing.start()
            return START_STICKY
        }
        if (!forced && connectJob?.isActive == true) {
            Log.i(TAG, "正在建连，忽略重复启动")
            return START_STICKY
        }

        connectJob?.cancel()
        connectJob = scope.launch {
            connectMutex.withLock {
                // 先摘掉旧连接：若这次 refresh 失败（如 401）不会再建新连接，
                // 留着已关闭的旧对象会让后续 start() 误以为"连接已存在"而永远不再尝试
                connection?.close()
                connection = null
                startPushService()
            }
        }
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
        val newConnection = WebSocketConnection(
            baseUrl = config.serverURL,
            token = config.clientToken,
            alarm = SystemReconnectAlarm(alarmManager),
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
                scope.launch {
                    // 原先只改了通知栏，界面会一直停在「已连接」
                    repository.onStreamDisconnected("连接已断开，正在重连")
                    handleClose()
                }
            },
            onFailure = { status, reconnectIn ->
                val wait = reconnectIn.toChinese()
                notifier.updateForeground("Gotify", "连接失败（$status），${wait}后重试")
                scope.launch { repository.onStreamDisconnected("连接中断，${wait}后自动重试") }
            },
            onReconnected = {
                // onOpen 已经触发补拉，这里只记录
                Log.i(TAG, "WebSocket 重连成功")
            }
        )
        connection = newConnection
        newConnection.start()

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

/** 退避时长的中文展示：Duration.toString() 是 "1m" / "30s"，不适合给用户看 */
private fun Duration.toChinese(): String =
    if (inWholeSeconds < 60) "$inWholeSeconds 秒" else "$inWholeMinutes 分钟"
