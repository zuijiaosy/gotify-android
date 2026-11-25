package com.lin.gotify

import com.lin.gotify.service.ReconnectAlarm
import com.lin.gotify.service.WebSocketConnection
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 断线重连的回归测试（ADR-A011）。用 MockWebServer 复现真实发生过的两种"连不回来"：
 * 握手卡死永远停在 CONNECTING、服务端主动关闭后迟迟收不到回调。
 */
class WebSocketConnectionTest {

    private lateinit var server: MockWebServer
    private val alarm = FakeAlarm()
    private val opened = AtomicInteger()
    private val openLatch = CountDownLatch(1)
    private val closeLatch = CountDownLatch(1)
    private val failureLatch = CountDownLatch(1)
    private var connection: WebSocketConnection? = null

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        connection?.close()
        server.shutdown()
    }

    private fun connection(handshakeTimeout: Duration = 30.seconds) = WebSocketConnection(
        baseUrl = server.url("/").toString().trimEnd('/'),
        token = "test-token",
        alarm = alarm,
        handshakeTimeout = handshakeTimeout,
        onOpen = { opened.incrementAndGet(); openLatch.countDown() },
        onMessage = {},
        onClose = { closeLatch.countDown() },
        onFailure = { _, _ -> failureLatch.countDown() },
        onReconnected = {}
    ).also { connection = it }

    /** 服务端回应客户端的 close，否则 MockWebServer.shutdown 会一直等 */
    private open class EchoCloseListener : WebSocketListener() {
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    private fun upgrade(listener: WebSocketListener = EchoCloseListener()) =
        server.enqueue(MockResponse().withWebSocketUpgrade(listener))

    @Test
    fun `握手无响应时超时失败并排重连，而不是永远卡在连接中`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        connection(handshakeTimeout = 1.seconds).start()

        assertTrue("握手超时应触发 onFailure", failureLatch.await(5, TimeUnit.SECONDS))
        waitUntil { alarm.scheduled != null }
        assertEquals(0, opened.get())
    }

    @Test
    fun `服务端主动关闭能立即回调，而不是等ping超时`() {
        upgrade(object : EchoCloseListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.close(1001, "server restart")
            }
        })
        connection().start()

        assertTrue(openLatch.await(5, TimeUnit.SECONDS))
        // ping 间隔是 1 分钟；5 秒内收到说明走的是 close 握手而不是 ping 超时
        assertTrue("服务端 close 应很快回调 onClose", closeLatch.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `退避等待中调用start会立即重连并取消Alarm`() {
        server.enqueue(MockResponse().setResponseCode(502))
        upgrade()
        val conn = connection()
        conn.start()
        assertTrue(failureLatch.await(5, TimeUnit.SECONDS))
        waitUntil { alarm.scheduled != null }

        conn.start()

        assertTrue("应立即连上，不等 Alarm", openLatch.await(5, TimeUnit.SECONDS))
        assertEquals(null, alarm.scheduled)
    }

    @Test
    fun `restart在已连接时也会重建连接`() {
        upgrade()
        upgrade()
        val conn = connection()
        conn.start()
        assertTrue(openLatch.await(5, TimeUnit.SECONDS))

        conn.restart()

        waitUntil { opened.get() == 2 }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `主动关闭后旧连接的回调不会再排重连`() {
        // 握手挂住，随后主动 close：cancel 引发的异步 onFailure 必须被丢弃
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val conn = connection()
        conn.start()
        waitUntil { server.requestCount == 1 }

        conn.close()

        assertFalse(failureLatch.await(1, TimeUnit.SECONDS))
        assertEquals(null, alarm.scheduled)
    }

    private fun waitUntil(timeoutMs: Long = 5000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "等待超时" }
            Thread.sleep(20)
        }
    }

    private class FakeAlarm : ReconnectAlarm {
        @Volatile
        var scheduled: Long? = null

        override fun schedule(delayMillis: Long, onFire: () -> Unit) {
            scheduled = delayMillis
        }

        override fun cancel() {
            scheduled = null
        }
    }
}
