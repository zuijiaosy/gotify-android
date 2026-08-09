package com.lin.gotify.data

import com.lin.gotify.model.GotifyApplication
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.net.GotifyClient
import com.lin.gotify.net.GotifyError
import com.lin.gotify.notify.NotificationService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ConnectionState {
    data object Checking : ConnectionState
    data class Unconfigured(val hint: String) : ConnectionState
    data class Connected(val user: String) : ConnectionState
    data class Reconnecting(val hint: String) : ConnectionState
    data class Failed(val hint: String) : ConnectionState
}

data class UiState(
    val connection: ConnectionState = ConnectionState.Checking,
    val messages: List<GotifyMessage> = emptyList(),
    val apps: Map<Long, GotifyApplication> = emptyMap(),
    val config: AppConfig = AppConfig()
) {
    val statusText: String
        get() = when (val c = connection) {
            is ConnectionState.Checking -> "检查中…"
            is ConnectionState.Unconfigured -> c.hint
            // 用户名可能为空（验证用户失败但流仍在重连），此时不显示尾巴上的冒号
            is ConnectionState.Connected -> if (c.user.isBlank()) "已连接" else "已连接：${c.user}"
            is ConnectionState.Reconnecting -> c.hint
            is ConnectionState.Failed -> c.hint
        }

    val hasUnread: Boolean
        get() = (messages.firstOrNull()?.id ?: 0L) > config.lastReadMessageID

    fun isUnread(message: GotifyMessage): Boolean = message.id > config.lastReadMessageID

    fun appName(appid: Long): String = apps[appid]?.name ?: "应用 $appid"
}

/**
 * 唯一数据源，Application 级单例。移植自 gotify-mac 的 AppModel.swift 的状态部分。
 *
 * 与 mac 版的架构差异：mac 版 AppModel 同时驱动 WebSocket，因为进程常驻；
 * Android 上 Activity 会销毁重建，连接必须由 WebSocketService 驱动，
 * Service 把流事件转发到这里，UI 只观察 [state]。
 *
 * 所有状态变更都在 [mutex] 内串行执行——mac 版靠 @MainActor + generation 校验做到这点，
 * 这里用互斥锁更直接：流事件与手动刷新不会交错写状态。
 */
class GotifyRepository(
    private val settings: AppSettings,
    private val notifier: NotificationService
) {
    private val mutex = Mutex()
    private val store = MessageStore()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var client: GotifyClient? = null
    private var userName = ""
    private var lastIdentity: String? = null

    /**
     * 通知基线：id 大于基线的补拉消息都是新消息，要通知。
     * null = 初始加载失败、基线未知，此时退化为 pendingStreamNotifyIDs 补偿。
     */
    private var notifyBaseline: Long? = null

    /**
     * 空仓库补拉合并进来的消息 id：按历史消息处理不通知，但其中随后出现
     * 缓冲流事件的（说明是补拉期间刚到达的新消息）须补发通知恰好一次。
     */
    private val pendingStreamNotifyIDs = mutableSetOf<Long>()

    val currentClient: GotifyClient?
        get() = client

    /**
     * 重读配置、验证连接、加载应用与消息。返回 true 表示可以启动实时流。
     * 对应 mac 版 AppModel.refresh()。
     */
    suspend fun refresh(): Boolean = mutex.withLock {
        val config = settings.current()
        publish(config = config, connection = ConnectionState.Checking)

        if (config.identity != lastIdentity) {
            // 旧服务器的消息/应用/水位线对新服务器毫无意义，全部作废。
            // 首次启动 lastIdentity 为 null 也走本分支，须跳过归零，
            // 否则每次启动都会清掉持久化的已读水位线
            store.clear()
            pendingStreamNotifyIDs.clear()
            notifyBaseline = null
            var effective = config
            if (lastIdentity != null && config.lastReadMessageID != 0L) {
                settings.update { it.copy(lastReadMessageID = 0L) }
                effective = config.copy(lastReadMessageID = 0L)
            }
            lastIdentity = config.identity
            publish(config = effective, apps = emptyMap())
        }

        if (!config.isConfigured) {
            client = null
            publish(connection = ConnectionState.Unconfigured("未配置：请先填写服务器地址与 Client Token"))
            return@withLock false
        }

        val newClient = GotifyClient(config.serverURL, config.clientToken)
        client = newClient

        try {
            userName = newClient.currentUser().name
            publish(connection = ConnectionState.Connected(userName))
        } catch (e: GotifyError.Unauthorized) {
            publish(connection = ConnectionState.Failed("Token 无效（401）"))
            return@withLock false
        } catch (e: GotifyError.Http) {
            publish(connection = ConnectionState.Failed("连接失败：HTTP ${e.code}，稍后自动重试"))
            return@withLock true // 5xx 等瞬时错误交给流的重连退避
        } catch (e: Exception) {
            publish(connection = ConnectionState.Failed("无法连接服务器，稍后自动重试"))
            return@withLock true
        }

        // 同一身份重复 refresh 时保留旧基线：流取消间隙到达的消息也要通知
        val priorBaseline = notifyBaseline
        val fresh = loadInitial(newClient)
        if (fresh != null) {
            if (priorBaseline != null) {
                fresh.filter { it.id > priorBaseline }.sortedBy { it.id }.forEach { notifyIfEnabled(it) }
            }
            // 加载成功即知道服务器此刻的消息上界（空历史时为 0）
            notifyBaseline = store.maxKnownID
        } else {
            notifyBaseline = null
            publish(connection = ConnectionState.Reconnecting("消息加载失败，等待实时流补拉"))
        }
        true
    }

    /** 实时流连上：REST 补拉断线期间遗漏的消息。对应 mac 版 startStream 的 .connected 分支 */
    suspend fun onStreamConnected() = mutex.withLock {
        val client = this.client ?: return@withLock
        publish(connection = ConnectionState.Connected(userName))

        val maxID = store.maxKnownID
        var backfill: List<GotifyMessage>? = null
        // 瞬时失败重试三次；空仓库时直接拉最新页，否则从最新页回翻
        for (attempt in 0 until 3) {
            backfill = try {
                if (maxID > 0) client.messagesNewer(maxID) else client.messages(limit = 100).messages
            } catch (_: Exception) {
                null
            }
            if (backfill != null) break
            delay(2000L * (attempt + 1))
        }

        if (state.value.apps.isEmpty()) reloadApps(client)

        if (backfill == null) {
            // 实时流仍在，仅补拉失败：提示手动刷新，不中断连接
            publish(connection = ConnectionState.Reconnecting("消息补拉失败，请点右上角刷新"))
            return@withLock
        }

        val fresh = store.merge(backfill)
        // 补拉中出现未知 appid（断线期间新建的应用）先重拉元数据，列表和通知才有正确应用名
        if (fresh.any { state.value.apps[it.appid] == null }) reloadApps(client)

        val baseline = notifyBaseline
        if (baseline != null) {
            // 基线已知：id 大于基线的都是新消息，补发通知；与缓冲流事件互斥恰好一次
            fresh.filter { it.id > baseline }.sortedBy { it.id }.forEach { notifyIfEnabled(it) }
        } else {
            // 基线未知（初始加载失败）：补拉内容新旧莫辨，不直接通知；
            // 其中随后出现缓冲流事件的由 onStreamMessage 补发
            pendingStreamNotifyIDs.clear()
            pendingStreamNotifyIDs.addAll(fresh.map { it.id })
        }
        notifyBaseline = store.maxKnownID
        publish()
    }

    /** 收到实时消息。对应 mac 版 .message 分支 */
    suspend fun onStreamMessage(message: GotifyMessage) = mutex.withLock {
        val isNew = store.insert(message)
        val compensate = !isNew && pendingStreamNotifyIDs.remove(message.id)
        if (isNew || compensate) {
            if (state.value.apps[message.appid] == null) {
                client?.let { reloadApps(it) }
            }
            notifyIfEnabled(message)
        }
        // 刻意不在这里更新 notifyBaseline：null 表示"基线未知"，是 pendingStreamNotifyIDs
        // 补偿机制的开关，在这里赋值会把它关掉。基线只由 onStreamConnected 末尾统一推进。
        publish()
    }

    suspend fun onStreamDisconnected(reason: String) = mutex.withLock {
        publish(connection = ConnectionState.Reconnecting(reason))
    }

    /** 把水位线推到当前最大消息 id：之后到达的消息才算未读（ADR-011） */
    suspend fun markAllRead() = mutex.withLock {
        val newest = store.maxKnownID
        settings.update { it.copy(lastReadMessageID = newest) }
        publish(config = settings.current())
    }

    suspend fun reloadConfig() = mutex.withLock {
        publish(config = settings.current())
    }

    /** 返回本次合并进仓库的新消息；null 表示消息列表加载失败 */
    private suspend fun loadInitial(client: GotifyClient): List<GotifyMessage>? {
        reloadApps(client)
        val page = try {
            client.messages(limit = 100)
        } catch (_: Exception) {
            return null
        }
        val fresh = store.merge(page.messages)
        publish()
        return fresh
    }

    private suspend fun reloadApps(client: GotifyClient) {
        val list = try {
            client.applications()
        } catch (_: Exception) {
            return
        }
        publish(apps = list.associateBy { it.id })
    }

    /** 所有新消息通知的统一出口：用户级开关与声音偏好在此生效 */
    private fun notifyIfEnabled(message: GotifyMessage) {
        val config = _state.value.config
        if (!config.notificationsEnabled) return
        notifier.notifyMessage(
            message = message,
            appName = _state.value.appName(message.appid),
            sound = config.soundEnabled
        )
    }

    private fun publish(
        connection: ConnectionState? = null,
        config: AppConfig? = null,
        apps: Map<Long, GotifyApplication>? = null
    ) {
        _state.value = _state.value.copy(
            connection = connection ?: _state.value.connection,
            config = config ?: _state.value.config,
            apps = apps ?: _state.value.apps,
            messages = store.messages
        )
    }
}
