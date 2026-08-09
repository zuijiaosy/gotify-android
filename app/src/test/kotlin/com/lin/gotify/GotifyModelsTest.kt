package com.lin.gotify

import com.lin.gotify.model.GotifyApplication
import com.lin.gotify.model.GotifyJson
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.model.MessageContentType
import com.lin.gotify.model.PagedMessages
import com.lin.gotify.model.PriorityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 移植自 gotify-mac 的 GotifyModelsTests.swift */
class GotifyModelsTest {

    /** 真实服务端响应（Gotify 2.7.3）截取的 fixture */
    private val pagedJson = """
    {
        "paging": {"next": "http://127.0.0.1:18080/message?limit=2&since=3", "size": 2, "since": 3, "limit": 2},
        "messages": [
            {"id": 4, "appid": 1, "message": "每日备份任务执行成功", "title": "定时任务", "priority": 5, "date": "2026-08-08T20:58:09.418750118+08:00"},
            {"id": 3, "appid": 1, "message": "服务器磁盘使用率达到 85%", "title": "磁盘告警", "priority": 8, "date": "2026-08-08T20:58:09+08:00"}
        ]
    }
    """.trimIndent()

    private fun message(json: String) = GotifyJson.decodeFromString<GotifyMessage>(json)

    @Test
    fun `解码真实分页响应`() {
        val page = GotifyJson.decodeFromString<PagedMessages>(pagedJson)
        assertEquals(2, page.messages.size)
        assertEquals(3L, page.paging.since)
        assertEquals(4L, page.messages[0].id)
        assertEquals("定时任务", page.messages[0].title)
        assertEquals(8, page.messages[1].priority)
    }

    @Test
    fun `日期带与不带小数秒都能解析`() {
        val page = GotifyJson.decodeFromString<PagedMessages>(pagedJson)
        val withFraction = page.messages[0].dateTime
        val noFraction = page.messages[1].dateTime
        assertNotNull(withFraction)
        assertNotNull(noFraction)
        // 两条消息时间相同（忽略小数秒）
        assertEquals(withFraction!!.toEpochSecond(), noFraction!!.toEpochSecond())
    }

    /**
     * 与 mac 版的有意差异：mac 版无效日期会抛 DecodingError，
     * 这里 date 保留原始字符串、dateTime 返回 null——日期畸形不该让整条消息丢失。
     */
    @Test
    fun `无效日期不抛错只是无法格式化`() {
        val m = message("""{"id":1,"appid":1,"message":"x","date":"not-a-date"}""")
        assertNull(m.dateTime)
        assertEquals("x", m.message)
    }

    @Test
    fun `缺省字段容错`() {
        val m = message("""{"id":7,"appid":2,"message":"内容","date":"2026-08-08T10:00:00Z"}""")
        assertNull(m.title)
        assertEquals("（无标题）", m.displayTitle)
        assertEquals(0, m.displayPriority)
    }

    @Test
    fun `优先级分档边界`() {
        listOf(
            0 to PriorityTier.LOW, 1 to PriorityTier.NORMAL, 3 to PriorityTier.NORMAL,
            4 to PriorityTier.HIGH, 7 to PriorityTier.HIGH, 8 to PriorityTier.CRITICAL,
            10 to PriorityTier.CRITICAL, -1 to PriorityTier.LOW
        ).forEach { (priority, expected) ->
            assertEquals("priority=$priority", expected, PriorityTier.of(priority))
        }
    }

    @Test
    fun `extras声明markdown时识别为markdown`() {
        val m = message(
            """{"id":9,"appid":1,"message":"**用户**: a@b.com","date":"2026-08-08T10:00:00Z",
               "extras":{"client::display":{"contentType":"text/markdown"}}}"""
        )
        assertEquals(MessageContentType.MARKDOWN, m.contentType)
    }

    @Test
    fun `无extras为纯文本`() {
        val page = GotifyJson.decodeFromString<PagedMessages>(pagedJson)
        assertTrue(page.messages.all { it.contentType == MessageContentType.PLAIN })
    }

    @Test
    fun `有其它extras键但无clientDisplay为纯文本`() {
        val m = message(
            """{"id":1,"appid":1,"message":"x","date":"2026-08-08T10:00:00Z",
               "extras":{"android::action":{"onReceive":{"intentUrl":"x"}}}}"""
        )
        assertEquals(MessageContentType.PLAIN, m.contentType)
    }

    @Test
    fun `contentType大小写与空白不敏感`() {
        listOf("TEXT/MARKDOWN", "Text/Markdown", " text/markdown ").forEach { raw ->
            val m = message(
                """{"id":1,"appid":1,"message":"x","date":"2026-08-08T10:00:00Z",
                   "extras":{"client::display":{"contentType":"$raw"}}}"""
            )
            assertEquals(raw, MessageContentType.MARKDOWN, m.contentType)
        }
    }

    /**
     * extras 畸形绝不能让整条消息解码失败：WebSocket 帧解析失败会导致该消息被静默丢弃。
     * 这正是 extras 用 JsonElement 而非 JsonObject 的原因。
     */
    @Test
    fun `畸形extras降级为纯文本且不抛错`() {
        listOf(
            """"extras":123""",
            """"extras":null""",
            """"extras":"x"""",
            """"extras":[]""",
            """"extras":{"client::display":"x"}""",
            """"extras":{"client::display":{"contentType":5}}""",
            """"extras":{"client::display":{}}"""
        ).forEach { fragment ->
            val m = message("""{"id":1,"appid":1,"message":"x","date":"2026-08-08T10:00:00Z",$fragment}""")
            assertEquals(fragment, MessageContentType.PLAIN, m.contentType)
            assertEquals("x", m.message)
        }
    }

    /** 服务端加了新字段不能导致解码失败 */
    @Test
    fun `未知字段被忽略`() {
        val m = message(
            """{"id":1,"appid":1,"message":"x","date":"2026-08-08T10:00:00Z","brandNewField":{"a":1}}"""
        )
        assertEquals(1L, m.id)
    }

    @Test
    fun `解码应用列表`() {
        val apps = GotifyJson.decodeFromString<List<GotifyApplication>>(
            """[{"id":1,"token":"A9K","name":"测试应用","description":"本地联调用","internal":false,"image":"static/defaultapp.png","defaultPriority":0}]"""
        )
        assertEquals("测试应用", apps.first().name)
        assertEquals("static/defaultapp.png", apps.first().image)
    }
}
