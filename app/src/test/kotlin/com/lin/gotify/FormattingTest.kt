package com.lin.gotify

import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.ui.relativeTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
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
}
