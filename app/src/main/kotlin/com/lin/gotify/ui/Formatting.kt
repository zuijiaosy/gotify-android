package com.lin.gotify.ui

import com.lin.gotify.model.GotifyMessage
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

private val timeOfDay = DateTimeFormatter.ofPattern("HH:mm")
private val monthDay = DateTimeFormatter.ofPattern("MM-dd")
private val fullStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** 列表行的相对时间；日期解析失败时返回空串而不是崩溃 */
val GotifyMessage.relativeTime: String
    get() {
        val time = dateTime ?: return ""
        val now = OffsetDateTime.now()
        val minutes = Duration.between(time, now).toMinutes()
        return when {
            minutes < 1 -> "刚刚"
            minutes < 60 -> "$minutes 分钟前"
            time.toLocalDate() == LocalDate.now() -> time.format(timeOfDay)
            else -> time.format(monthDay)
        }
    }

/** 详情页的完整时间戳 */
val GotifyMessage.fullTime: String
    get() = dateTime?.format(fullStamp) ?: date
