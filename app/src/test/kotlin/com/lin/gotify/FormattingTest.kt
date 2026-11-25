package com.lin.gotify

import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.model.PriorityTier
import com.lin.gotify.ui.compactPreview
import com.lin.gotify.ui.fullTime
import com.lin.gotify.ui.label
import com.lin.gotify.ui.relativeTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/** 列表行时间：一小时内说相对时间，更早一律精确到分钟 */
class FormattingTest {

    private fun msgAt(time: OffsetDateTime) =
        GotifyMessage(id = 1, date = time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME))

    @Test
    fun `一小时内用相对说法`() {
        val now = OffsetDateTime.now()
        assertEquals("刚刚", msgAt(now).relativeTime)
        assertEquals("30 分钟前", msgAt(now.minusMinutes(30)).relativeTime)
    }

    @Test
    fun `今天更早的消息只留时分`() {
        val now = OffsetDateTime.now()
        // 凌晨两点前跑测试时没有"今天且超过一小时"的时刻可构造
        assumeTrue(now.hour >= 2)
        val time = now.minusHours(2)
        assertEquals(time.format(DateTimeFormatter.ofPattern("HH:mm")), msgAt(time).relativeTime)
    }

    @Test
    fun `今年更早的消息带月日和时分`() {
        val now = OffsetDateTime.now()
        // 1 月 1 日当天没有"同年的更早日期"可构造
        assumeTrue(now.dayOfYear > 1)
        val time = now.minusDays(1)
        assertEquals(time.format(DateTimeFormatter.ofPattern("MM-dd HH:mm")), msgAt(time).relativeTime)
    }

    @Test
    fun `跨年的消息带完整年月日和时分`() {
        val time = OffsetDateTime.now().minusYears(1)
        assertEquals(
            time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
            msgAt(time).relativeTime
        )
    }

    @Test
    fun `日期无法解析时返回空串`() {
        assertEquals("", GotifyMessage(id = 1, date = "not-a-date").relativeTime)
    }

    /** 服务端多为 UTC，直接按原偏移格式化会慢 8 小时 */
    @Test
    fun `UTC 时间戳换算到设备时区`() {
        val original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
        try {
            val m = GotifyMessage(id = 1, date = "2026-01-02T10:00:00Z")
            assertEquals("2026-01-02 18:00", m.fullTime)
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `列表行同样按设备时区判断今天`() {
        val now = OffsetDateTime.now()
        assumeTrue(now.hour >= 2)
        val local = now.minusHours(2)
        val fromServer = local.withOffsetSameInstant(ZoneOffset.UTC)
        assertEquals(
            local.format(DateTimeFormatter.ofPattern("HH:mm")),
            msgAt(fromServer).relativeTime
        )
    }

    @Test
    fun `摘要清理空行与多余缩进`() {
        assertEquals(
            "第一行\n第二行",
            "\n  第一行  \n\n   \n第二行\n".compactPreview()
        )
        assertEquals("", "   \n\t\n ".compactPreview())
    }

    @Test
    fun `优先级中文标签映射完整`() {
        assertEquals("紧急", PriorityTier.CRITICAL.label)
        assertEquals("高", PriorityTier.HIGH.label)
        assertEquals("普通", PriorityTier.NORMAL.label)
        assertEquals("低", PriorityTier.LOW.label)
    }
}
