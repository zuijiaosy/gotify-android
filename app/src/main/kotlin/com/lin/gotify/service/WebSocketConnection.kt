package com.lin.gotify.service

import android.app.AlarmManager
import android.util.Log
import com.lin.gotify.model.GotifyJson
import com.lin.gotify.model.GotifyMessage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.pow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Gotify WebSocket 长连接。**移植自官方 gotify/android 的 WebSocketConnection.kt（ADR-A002）。**
 *
 * 这里的每一处设计都是 Android 平台税，不要"优化"：
 * - readTimeout(0)：长连接不能有读超时
 * - pingInterval(1 分钟)：链路探活，NAT 超时前保活
 * - AlarmManager.setExact(RTC_WAKEUP)：Doze 模式下 Handler.postDelayed 不会触发，
 *   只有 AlarmManager 能把设备唤醒来重连
 * - ID 代际校验（syncExec）：旧连接的回调必须丢弃，否则会串写状态。
 *   与 mac 版 AppModel 的 refreshGeneration 是同一思路
 */
class WebSocketConnection(
    private val baseUrl: String,
    private val token: String,
    private val alarmManager: AlarmManager,
    private val reconnectDelay: Duration = 1.minutes,
    private val onOpen: () -> Unit,
    private val onMessage: (GotifyMessage) -> Unit,
    private val onClose: () -> Unit,
    private val onFailure: (status: String, reconnectIn: Duration) -> Unit,
    private val onReconnected: () -> Unit
) {
    companion object {
        private const val TAG = "GotifyWS"
        private val ID = AtomicLong(0)
    }

    private enum class State { SCHEDULED, CONNECTING, CONNECTED, DISCONNECTED }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(1, TimeUnit.MINUTES)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var state: State? = null
    private var errorCount = 0
    private var alarmCallback: AlarmManager.OnAlarmListener? = null

    /**
     * token 走 query 而非 header：官方客户端如此，经大量用户与各类反向代理验证——
     * 部分代理会剥掉自定义 header，query 参数更鲁棒。
     */
    private fun request(): Request? {
        val url = baseUrl.toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegment("stream")
            ?.addQueryParameter("token", token)
            ?.build() ?: return null
        return Request.Builder().url(url).get().build()
    }

    @Synchronized
    fun start() {
        if (state == State.CONNECTING || state == State.CONNECTED) return
        close()
        state = State.CONNECTING
        val nextId = ID.incrementAndGet()
        val request = request()
        if (request == null) {
            Log.e(TAG, "服务器地址无效，无法建立连接")
            state = State.DISCONNECTED
            return
        }
        Log.i(TAG, "WebSocket($nextId): starting…")
        webSocket = client.newWebSocket(request, Listener(nextId))
    }

    @Synchronized
    fun close() {
        alarmCallback?.let { alarmManager.cancel(it) }
        alarmCallback = null
        webSocket?.let {
            it.close(1000, "")
            closed()
            Log.i(TAG, "WebSocket(${ID.get()}): closing existing connection.")
        }
    }

    @Synchronized
    private fun closed() {
        webSocket = null
        state = State.DISCONNECTED
    }

    fun scheduleReconnectNow(scheduleIn: Duration) = scheduleReconnect(ID.get(), scheduleIn)

    @Synchronized
    private fun scheduleReconnect(id: Long, scheduleIn: Duration) {
        if (state == State.CONNECTING || state == State.CONNECTED) return
        state = State.SCHEDULED

        Log.i(TAG, "WebSocket: scheduling a restart in $scheduleIn (via alarm manager)")
        alarmCallback?.let { alarmManager.cancel(it) }
        val callback = AlarmManager.OnAlarmListener { syncExec(id) { start() } }
        alarmCallback = callback
        alarmManager.setExact(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + scheduleIn.inWholeMilliseconds,
            "gotify-reconnect",
            callback,
            null
        )
    }

    private inner class Listener(private val id: Long) : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            syncExec(id) {
                state = State.CONNECTED
                Log.i(TAG, "WebSocket($id): opened")
                onOpen()
                if (errorCount > 0) {
                    onReconnected()
                    errorCount = 0
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            syncExec(id) {
                // 单条消息解析失败绝不能中断整条流：丢一条好过丢全部
                val message = try {
                    GotifyJson.decodeFromString<GotifyMessage>(text)
                } catch (e: Exception) {
                    Log.e(TAG, "WebSocket($id): 消息解析失败，已跳过", e)
                    return@syncExec
                }
                onMessage(message)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            syncExec(id) {
                if (state == State.CONNECTED) {
                    Log.w(TAG, "WebSocket($id): closed")
                    onClose()
                }
                closed()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.e(TAG, "WebSocket($id): failure ${response?.code ?: ""} ${response?.message ?: ""}", t)
            syncExec(id) {
                closed()
                errorCount++
                // 指数退避，下限 5 秒上限 20 分钟——与官方一致
                var scheduleIn = reconnectDelay * 2.0.pow(errorCount - 1)
                scheduleIn = scheduleIn.coerceIn(5.seconds, 20.minutes)
                onFailure(response?.message ?: "unreachable", scheduleIn)
                scheduleReconnect(id, scheduleIn)
            }
        }
    }

    /** 只有最新一代连接的回调才被执行，旧连接的回调静默丢弃 */
    @Synchronized
    private fun syncExec(id: Long, block: () -> Unit) {
        if (ID.get() == id) block()
    }
}
