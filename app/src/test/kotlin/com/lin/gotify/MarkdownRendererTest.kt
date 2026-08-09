package com.lin.gotify

import com.lin.gotify.model.GotifyJson
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.ui.MarkdownRenderer
import com.lin.gotify.ui.previewText
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 移植自 gotify-mac 的 MarkdownRenderingTests.swift */
class MarkdownRendererTest {

    private val sample = """
        **用户**: zuijiaosy@gmail.com
        - 金额: ¥199
        - 订单号: P2025080912
    """.trimIndent()

    private fun body(text: String): String = MarkdownRenderer.annotatedBody(text).text

    // MARK: - annotatedBody

    @Test
    fun `保留换行`() {
        assertEquals(2, body(sample).count { it == '\n' })
    }

    @Test
    fun `列表前缀转为圆点`() {
        val text = body(sample)
        assertTrue(text.contains("•  金额: ¥199"))
        assertFalse(text.contains("- 金额"))
    }

    @Test
    fun `加粗标记被解析且不残留星号`() {
        val rendered = MarkdownRenderer.annotatedBody("**用户**: a@b.com")
        assertFalse(rendered.text.contains("*"))
        assertTrue(rendered.spanStyles.any { it.item.fontWeight != null })
    }

    @Test
    fun `井号标题剥前缀并整行加粗`() {
        val rendered = MarkdownRenderer.annotatedBody("## 库存预警")
        assertEquals("库存预警", rendered.text)
        assertTrue(rendered.spanStyles.any { it.item.fontWeight != null })
    }

    @Test
    fun `ATX闭合井号一并剥除`() {
        listOf(
            "## 库存预警 ##" to "库存预警",
            "# 标题 #" to "标题",
            "## 语言 C#" to "语言 C#" // 闭合井号前需有空格，不误伤 C#
        ).forEach { (input, expected) ->
            assertEquals(expected, body(input))
            assertEquals(expected, MarkdownRenderer.plainPreview(input))
        }
    }

    @Test
    fun `未闭合标记回退原文不崩溃`() {
        assertTrue(body("金额 ** 未闭合").contains("未闭合"))
    }

    @Test
    fun `纯文本原样输出`() {
        val plain = "服务器磁盘使用率达到 85%"
        assertEquals(plain, body(plain))
    }

    @Test
    fun `空行保留为段落间距`() {
        assertEquals("第一段\n\n第二段", body("第一段\n\n第二段"))
    }

    // MARK: - plainPreview

    @Test
    fun `剥掉加粗与列表标记`() {
        assertEquals(
            "用户: zuijiaosy@gmail.com\n金额: ¥199\n订单号: P2025080912",
            MarkdownRenderer.plainPreview(sample)
        )
    }

    @Test
    fun `链接只保留文字`() {
        assertEquals("详情见后台", MarkdownRenderer.plainPreview("详情见[后台](https://a.com/x)"))
    }

    /** URL 里带括号（维基百科式链接）时不能在第一个右括号截断 */
    @Test
    fun `链接地址含括号不残留字符`() {
        assertEquals("见文档", MarkdownRenderer.plainPreview("见[文档](https://a.com/a_(b))"))
    }

    @Test
    fun `行内代码剥反引号`() {
        assertEquals("订单 P2025 已支付", MarkdownRenderer.plainPreview("订单 `P2025` 已支付"))
    }

    @Test
    fun `不误伤裸下划线与星号`() {
        listOf("user_id: 42", "snake_case_name", "3 * 4 = 12", "2*3 = 6").forEach {
            assertEquals(it, MarkdownRenderer.plainPreview(it))
        }
    }

    /** 摘要与详情共用解析器，两边文本必须始终一致 */
    @Test
    fun `摘要与详情文本始终一致`() {
        listOf("a*b*c", "**加粗**", "`**代码内不加粗**`", """\*转义\*""").forEach {
            assertEquals(body(it), MarkdownRenderer.plainPreview(it))
        }
    }

    @Test
    fun `剥掉单标记斜体`() {
        listOf(
            "*斜体*" to "斜体",
            "_斜体_" to "斜体",
            "金额 *偏低* 请注意" to "金额 偏低 请注意"
        ).forEach { (input, expected) ->
            assertEquals(expected, MarkdownRenderer.plainPreview(input))
        }
    }

    @Test
    fun `摘要不残留任何成对标记`() {
        val raw = "**加粗** 与 *斜体* 与 `代码` 与 [链接](https://a.com)"
        assertEquals("加粗 与 斜体 与 代码 与 链接", MarkdownRenderer.plainPreview(raw))
    }

    @Test
    fun `转义标记输出字面量`() {
        assertEquals("*转义*", MarkdownRenderer.plainPreview("""\*转义\*"""))
    }

    // MARK: - 围栏代码块

    private val fenced = """
        执行以下命令:
        ```
        - rm file
        # 注释
        **不是加粗**
        ```
        完成
    """.trimIndent()

    @Test
    fun `围栏内不转换块级标记`() {
        val rendered = body(fenced)
        assertTrue(rendered.contains("- rm file"))
        assertTrue(rendered.contains("# 注释"))
        assertFalse(rendered.contains("•  rm file"))
    }

    @Test
    fun `围栏内不解析行内语法`() {
        assertTrue(body(fenced).contains("**不是加粗**"))
    }

    @Test
    fun `围栏内摘要不剥标记`() {
        val preview = MarkdownRenderer.plainPreview(fenced)
        assertTrue(preview.contains("- rm file"))
        assertTrue(preview.contains("**不是加粗**"))
    }

    @Test
    fun `围栏结束后恢复正常渲染`() {
        val preview = MarkdownRenderer.plainPreview("```\n- 原样\n```\n- 列表项")
        assertTrue(preview.contains("- 原样"))
        assertTrue(preview.endsWith("列表项"))
        assertFalse(preview.endsWith("- 列表项"))
    }

    // MARK: - previewText 门控

    @Test
    fun `纯文本消息previewText与原文完全一致`() {
        val raw = "**这不是 markdown**\n- 原样显示"
        val message = GotifyMessage(id = 1, appid = 1, title = "t", message = raw)
        assertEquals(raw, message.previewText)
    }

    @Test
    fun `markdown消息previewText剥符号`() {
        val extras = GotifyJson.decodeFromString<JsonObject>(
            """{"client::display":{"contentType":"text/markdown"}}"""
        )
        val message = GotifyMessage(id = 1, appid = 1, title = "t", message = "**金额**: ¥199", extras = extras)
        assertEquals("金额: ¥199", message.previewText)
    }
}
