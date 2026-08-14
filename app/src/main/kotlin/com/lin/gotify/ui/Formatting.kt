package com.lin.gotify.ui

import com.lin.gotify.model.GotifyMessage
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val timeOfDay = DateTimeFormatter.ofPattern("HH:mm")
private val monthDayTime = DateTimeFormatter.ofPattern("MM-dd HH:mm")
private val fullStamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/**
 * date 里带的是服务端自己的时区偏移（官方镜像默认 UTC），显示前必须换算到设备时区。
 * 直接 format 原始 OffsetDateTime 会把服务器墙上时间当成本地时间，UTC 服务端就会慢 8 小时。
 */
private val GotifyMessage.localTime: ZonedDateTime?
    get() = dateTime?.atZoneSameInstant(ZoneId.systemDefault())

/** 列表行的时间：一小时内用相对说法，更早一律精确到分钟；日期解析失败时返回空串而不是崩溃 */
val GotifyMessage.relativeTime: String
    get() {
        val time = localTime ?: return ""
        val minutes = Duration.between(time, ZonedDateTime.now()).toMinutes()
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
    get() = localTime?.format(fullStamp) ?: date
