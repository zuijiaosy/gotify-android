package com.lin.gotify.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.model.MessageContentType

/**
 * Markdown 正文渲染与纯文本摘要。移植自 gotify-mac 的 MarkdownRendering.swift（ADR-010）。
 *
 * mac 版的策略是「行级块前缀自己处理 + 行内语法交给系统 AttributedString 解析」。
 * Compose 没有等价的系统解析器，所以行内解析也要自己写——这是本项目唯一从零实现的算法。
 *
 * 支持：加粗、斜体、行内代码、链接、无序列表、ATX 标题（含可选闭合井号）。
 * 不支持（按字面量显示）：表格、嵌套列表、图片、HTML。围栏代码块内一律字面量。
 *
 * 与 mac 版的已知差异：行内强调采用「就近配对」的简化规则，不实现 CommonMark
 * 完整的 left/right-flanking 判定，故 intraword 强调（如 a*b*c）的边缘行为可能不同。
 */
object MarkdownRenderer {

    /** 列表项在详情页显示为圆点；摘要里再去掉 */
    private const val BULLET_PREFIX = "•  "

    private val ESCAPABLE = setOf('\\', '`', '*', '_', '[', ']', '(', ')', '#', '+', '-', '.', '!')

    /**
     * 详情页正文：渲染为带样式的 AnnotatedString。
     * 颜色由调用方从 MaterialTheme 传入，保证深浅色主题都正确。
     */
    fun annotatedBody(
        text: String,
        linkColor: Color = Color(0xFF2A6BB0),
        codeBackground: Color = Color(0x1A808080)
    ): AnnotatedString = buildAnnotatedString {
        var inFence = false
        text.split("\n").forEachIndexed { index, line ->
            if (index > 0) append("\n")
            if (isFenceDelimiter(line)) {
                inFence = !inFence
                append(line)
                return@forEachIndexed
            }
            if (inFence) {
                append(line)
            } else {
                appendLine(line, linkColor, codeBackground)
            }
        }
    }

    /**
     * 列表预览与系统通知横幅：剥掉标记的纯文本（这两处无法渲染样式）。
     *
     * 直接取详情渲染结果的字符，与详情页共用同一条解析路径——mac 版早期摘要另走
     * 一套正则，导致两边对行内代码里的标记、转义符的理解不一致，共用后这类分歧不可能再出现。
     */
    fun plainPreview(text: String): String =
        annotatedBody(text).text
            .split("\n")
            .joinToString("\n") { strippedBullet(it) }

    /** 圆点是给详情页看的视觉标记，纯文本摘要里不需要 */
    private fun strippedBullet(line: String): String {
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = line.drop(indent.length)
        if (!body.startsWith(BULLET_PREFIX)) return line
        return indent + body.drop(BULLET_PREFIX.length)
    }

    /**
     * 围栏代码块内一律按字面量处理：块级标记不转换、行内语法不解析，
     * 否则代码里的 `- ` `# ` 会被当成列表和标题，源码字符被吃掉。
     */
    private fun isFenceDelimiter(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("```") || trimmed.startsWith("~~~")
    }

    // MARK: - 块级

    private fun AnnotatedString.Builder.appendLine(
        line: String,
        linkColor: Color,
        codeBackground: Color
    ) {
        val (content, isHeading) = blockPrefix(line)
        if (isHeading) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInline(content, linkColor, codeBackground)
            }
        } else {
            appendInline(content, linkColor, codeBackground)
        }
    }

    /** 把块级标记转成可直接显示的形式：列表项换成圆点，标题剥掉井号并标记加粗 */
    private fun blockPrefix(line: String): Pair<String, Boolean> {
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = line.drop(indent.length)

        // ATX 标题：1~6 个 # 后跟空格
        val hashes = body.takeWhile { it == '#' }
        if (hashes.length in 1..6) {
            val rest = body.drop(hashes.length)
            if (rest.startsWith(" ")) {
                return (indent + stripAtxClosing(rest.trim())) to true
            }
        }

        // 无序列表：- / * / + 后跟空格
        if (body.length >= 2 && body[0] in "-*+" && body[1] == ' ') {
            return (indent + BULLET_PREFIX + body.drop(2)) to false
        }

        return line to false
    }

    /**
     * ATX 标题的闭合井号是可选语法（`## 标题 ##`），需与开头井号一并去掉，
     * 否则详情、列表和横幅都会残留结尾的 `##`。
     */
    private fun stripAtxClosing(text: String): String {
        val trailing = text.reversed().takeWhile { it == '#' }
        if (trailing.isEmpty()) return text
        val head = text.dropLast(trailing.length)
        // 闭合井号前必须有空格，避免把 "C#" 这类内容误伤
        if (!head.endsWith(" ")) return text
        return head.trim()
    }

    // MARK: - 行内

    /**
     * 就近配对扫描。未闭合的标记按字面量输出，绝不丢内容。
     */
    private fun AnnotatedString.Builder.appendInline(
        text: String,
        linkColor: Color,
        codeBackground: Color
    ) {
        var i = 0
        val literal = StringBuilder()

        fun flush() {
            if (literal.isNotEmpty()) {
                append(literal.toString())
                literal.clear()
            }
        }

        while (i < text.length) {
            val c = text[i]
            when {
                // 转义：\* 输出字面 *
                c == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE -> {
                    literal.append(text[i + 1])
                    i += 2
                }

                // 行内代码：内部不再解析任何标记
                c == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end < 0) {
                        literal.append(c); i++
                    } else {
                        flush()
                        withStyle(
                            SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)
                        ) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    }
                }

                // 加粗（** __）与斜体（* _）
                c == '*' || c == '_' -> {
                    val marker = if (text.startsWith("$c$c", i)) "$c$c" else "$c"
                    val end = if (canOpen(text, i, marker)) {
                        findEmphasisClose(text, i + marker.length, marker)
                    } else -1
                    if (end < 0) {
                        literal.append(c); i++
                    } else {
                        flush()
                        val style = if (marker.length == 2) {
                            SpanStyle(fontWeight = FontWeight.Bold)
                        } else {
                            SpanStyle(fontStyle = FontStyle.Italic)
                        }
                        withStyle(style) {
                            appendInline(text.substring(i + marker.length, end), linkColor, codeBackground)
                        }
                        i = end + marker.length
                    }
                }

                // 链接：[文字](地址)
                c == '[' -> {
                    val close = text.indexOf(']', i + 1)
                    val open = close + 1
                    val end = if (close < 0 || open >= text.length || text[open] != '(') {
                        -1
                    } else {
                        findLinkClose(text, open)
                    }
                    if (end < 0) {
                        literal.append(c); i++
                    } else {
                        flush()
                        withStyle(
                            SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                        ) {
                            appendInline(text.substring(i + 1, close), linkColor, codeBackground)
                        }
                        i = end + 1
                    }
                }

                else -> {
                    literal.append(c); i++
                }
            }
        }
        flush()
    }

    /**
     * 能否在此处开启强调。简化的 CommonMark left-flanking 判定：
     * 标记后不能紧跟空白（"3 * 4" 里的星号不是标记）；`_` 额外不允许词内开启
     * （"snake_case_name" 必须原样输出，而 `*` 的词内强调 "a*b*c" 是允许的）。
     */
    private fun canOpen(text: String, at: Int, marker: String): Boolean {
        val after = text.getOrNull(at + marker.length) ?: return false
        if (after.isWhitespace()) return false
        if (marker[0] == '_') {
            val before = text.getOrNull(at - 1)
            if (before != null && before.isLetterOrDigit()) return false
        }
        return true
    }

    /**
     * 找到合法的闭合标记位置。闭合标记前不能是空白；`_` 的闭合后不能紧跟字母数字。
     * 返回 -1 表示未闭合，调用方按字面量输出。
     */
    private fun findEmphasisClose(text: String, from: Int, marker: String): Int {
        var j = from
        while (j <= text.length - marker.length) {
            if (text.startsWith(marker, j) && j > from) {
                val prev = text.getOrNull(j - 1)
                val next = text.getOrNull(j + marker.length)
                val prevOk = prev != null && !prev.isWhitespace()
                val nextOk = marker[0] != '_' || next == null || !next.isLetterOrDigit()
                if (prevOk && nextOk) return j
            }
            j++
        }
        return -1
    }

    /**
     * 找到链接地址的右括号，按深度配对——维基百科式 URL 自带括号
     * （`https://a.com/a_(b)`），在第一个右括号截断会残留字符。
     */
    private fun findLinkClose(text: String, openParen: Int): Int {
        var depth = 0
        var j = openParen
        while (j < text.length) {
            when (text[j]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return j
                }
            }
            j++
        }
        return -1
    }
}

/** 列表行与通知横幅共用的正文摘要。纯文本消息原样返回。 */
val GotifyMessage.previewText: String
    get() = if (contentType == MessageContentType.MARKDOWN) {
        MarkdownRenderer.plainPreview(message)
    } else {
        message
    }
