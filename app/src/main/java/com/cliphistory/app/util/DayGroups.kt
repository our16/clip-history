package com.cliphistory.app.util

import com.cliphistory.app.data.ClipEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 某一天及其记录，用于列表按天分组。 */
data class DayGroup(
    val date: LocalDate,
    val label: String,
    val clips: List<ClipEntry>,
)

/** 把复制记录按本地日期分组：日期从新到旧，同一天内按复制时间从新到旧。 */
object DayGroups {

    private val WEEKDAYS = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun group(
        clips: List<ClipEntry>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DayGroup> {
        if (clips.isEmpty()) return emptyList()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return clips
            .groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
            .entries
            .sortedByDescending { it.key }
            .map { (date, list) ->
                DayGroup(
                    date = date,
                    label = label(date, today),
                    clips = list.sortedWith(
                        compareByDescending<ClipEntry> { it.createdAt }.thenByDescending { it.id }
                    ),
                )
            }
    }

    fun label(date: LocalDate, today: LocalDate): String = when {
        date == today -> "今天"
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日 ${weekday(date)}"
        else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日 ${weekday(date)}"
    }

    fun weekday(date: LocalDate): String = WEEKDAYS[date.dayOfWeek.value - 1]
}
