package com.cliphistory.app.util

import com.cliphistory.app.data.Retention
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 列表里的时间文案。 */
object TimeText {

    private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm")

    fun clock(timestamp: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(timestamp).atZone(zone).format(HOUR_MINUTE)

    fun relative(timestamp: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val then = Instant.ofEpochMilli(timestamp).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val date = then.toLocalDate()
        val hm = then.format(HOUR_MINUTE)
        return when {
            date == today -> "今天 $hm"
            date == today.minusDays(1) -> "昨天 $hm"
            date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日 $hm"
            else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日 $hm"
        }
    }

    fun remaining(createdAt: Long, now: Long): String {
        val ms = Retention.remainingMs(createdAt, now)
        val totalMinutes = ms / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0L -> "剩 ${days}天${hours}小时"
            hours > 0L -> "剩 ${hours}小时${minutes}分"
            minutes > 0L -> "剩 ${minutes}分钟"
            else -> "即将清除"
        }
    }

    fun charCountLabel(length: Int): String = when {
        length >= 10_000 -> "${length / 10_000}.${(length % 10_000) / 1_000} 万字"
        else -> "$length 字"
    }
}
