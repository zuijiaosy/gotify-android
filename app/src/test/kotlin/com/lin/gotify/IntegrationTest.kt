package com.lin.gotify

import com.lin.gotify.model.GotifyJson
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.net.GotifyClient
import com.lin.gotify.ui.previewText
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 打真实 Gotify 服务端的集成测试。对标 gotify-mac 的 IntegrationTests.swift。
 *
 * 默认跳过，需显式开启（scripts/e2e.sh 已封装）：
 *   GOTIFY_E2E=1 GOTIFY_CLIENT_TOKEN=xxx GOTIFY_APP_TOKEN=yyy scripts/test.sh
 *
 * Token 只从环境变量读取，绝不写入源码。
 */
class IntegrationTest {

    private val baseUrl = System.getenv("GOTIFY_URL") ?: "http://127.0.0.1:18080"
    private val clientToken = System.getenv("GOTIFY_CLIENT_TOKEN").orEmpty()
    private val appToken = System.getenv("GOTIFY_APP_TOKEN").orEmpty()

    @Before
    fun requireE2E() {
        assumeTrue("未设置 GOTIFY_E2E=1，跳过集成测试", System.getenv("GOTIFY_E2E") == "1")
        assumeTrue("未设置 GOTIFY_CLIENT_TOKEN", clientToken.isNotBlank())
    }

    private fun client() = GotifyClient(baseUrl, clientToken)

    private val http = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()

    /** 直接发到服务端，模拟外部系统推消息 */
    private fun publish(title: String, message: String, priority: Int = 5, markdown: Boolean = false): Long {
        val extras = if (markdown) {
            ""","extras":{"client::display":{"contentType":"text/markdown"}}"""
        } else ""
        val body = """{"title":"$title","message":"$message","priority":$priority$extras}"""
        val request = Request.Builder()
            .url("$baseUrl/message?token=$appToken")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            assertTrue("推送失败 HTTP ${response.code}", response.isSuccessful)
            val text = response.body!!.string()
            return GotifyJson.decodeFromString<GotifyMessage>(text).id
        }
    }

    @Test
    fun `能取到当前用户`() = runBlocking {
        val user = client().currentUser()
        assertTrue("用户名不应为空", user.name.isNotBlank())
    }

    @Test
    fun `能拉取应用列表`() = runBlocking {
        val apps = client().applications()
        assertTrue("应至少有一个应用", apps.isNotEmpty())
        assertNotNull(client().imageUrl(apps.first()))
    }

    @Test
    fun `能拉取消息且按id降序`() = runBlocking {
        val page = client().messages(limit = 10)
        val ids = page.messages.map { it.id }
        assertEquals("服务端返回应已按 id 降序", ids.sortedDescending(), ids)
    }

    @Test
    fun `新推送的消息能被回翻补拉取到`() = runBlocking {
        assumeTrue("未设置 GOTIFY_APP_TOKEN", appToken.isNotBlank())
        val before = client().messages(limit = 1).messages.firstOrNull()?.id ?: 0L
        val newId = publish("集成测试", "回翻补拉验证")
        val newer = client().messagesNewer(afterID = before)
        assertTrue("补拉结果应包含新消息 $newId", newer.any { it.id == newId })
    }

    /**
     * 验证 WebSocket 端点：URL 路径与 token 传递方式必须与服务端一致。
     * 这是最容易写错又最难在单元测试里发现的部分。
     */
    @Test
    fun `WebSocket能连上并收到实时推送`() {
        assumeTrue("未设置 GOTIFY_APP_TOKEN", appToken.isNotBlank())

        val opened = CountDownLatch(1)
        val received = CountDownLatch(1)
        var parsed: GotifyMessage? = null
        var failure: Throwable? = null

        val url = baseUrl.toHttpUrlOrNull()!!.newBuilder()
            .addPathSegment("stream")
            .addQueryParameter("token", clientToken)
            .build()

        val ws = http.newWebSocket(
            Request.Builder().url(url).get().build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = opened.countDown()

                override fun onMessage(webSocket: WebSocket, text: String) {
                    parsed = GotifyJson.decodeFromString<GotifyMessage>(text)
                    received.countDown()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    failure = t
                    opened.countDown()
                    received.countDown()
                }
            }
        )

        try {
            assertTrue("WebSocket 未能在 10 秒内连上", opened.await(10, TimeUnit.SECONDS))
            assertEquals("WebSocket 连接失败", null, failure)

            val title = "实时推送"
            val expectedId = publish(title, "**加粗**正文", priority = 8, markdown = true)

            assertTrue("10 秒内未收到实时消息", received.await(10, TimeUnit.SECONDS))
            val message = parsed!!
            assertEquals(expectedId, message.id)
            assertEquals(title, message.title)
            // Markdown 门控与摘要剥标记在真实数据上也要成立
            assertEquals("加粗正文", message.previewText)
        } finally {
            ws.close(1000, null)
        }
    }
}
