package com.lin.gotify.ui

import com.lin.gotify.model.GotifyMessage
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

private val timeOfDay = DateTimeFormatter.ofPattern("HH:mm")
private val monthDayTime = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val fullStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** 列表行的时间：一小时内用相对说法，更早一律精确到分钟；日期解析失败时返回空串而不是崩溃 */
val GotifyMessage.relativeTime: String
    get() {
        val time = dateTime ?: return ""
        val now = OffsetDateTime.now()
        val minutes = Duration.between(time, now).toMinutes()
        val today = LocalDate.now()
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "$minutes 分钟前"
            time.toLocalDate() == today -> time.format(timeOfDay)
            time.toLocalDate().year == today.year -> time.format(monthDayTime)
            else -> time.format(fullStamp)
        }
    }

/** 详情页的完整时间戳 */
val GotifyMessage.fullTime: String
    get() = dateTime?.format(fullStamp) ?: date
