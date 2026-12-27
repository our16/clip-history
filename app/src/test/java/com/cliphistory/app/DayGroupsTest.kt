package com.cliphistory.app

import com.cliphistory.app.data.ClipEntry
import com.cliphistory.app.util.DayGroups
import com.cliphistory.app.util.TimeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DayGroupsTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = at(2026, 12, 27, 12, 0)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun clip(id: Long, time: Long, text: String = "clip-$id") = ClipEntry(id, text, time, null)

    @Test
    fun `groups clips by local day newest first with readable labels`() {
        val clips = listOf(
            clip(2, at(2026, 12, 27, 11, 0)),
            clip(1, at(2026, 12, 27, 9, 0)),
            clip(3, at(2026, 12, 26, 23, 59)),
            clip(5, at(2026, 12, 24, 9, 0)),
            clip(4, at(2026, 12, 24, 8, 0)),
            clip(6, at(2025, 12, 31, 8, 0)),
        )

        val groups = DayGroups.group(clips, now, zone)

        assertEquals(listOf("今天", "昨天", "12月24日 周四", "2025年12月31日 周三"), groups.map { it.label })
        assertEquals(listOf(2, 1, 2, 1), groups.map { it.clips.size })
        assertEquals(listOf(2L, 1L), groups[0].clips.map { it.id })
        assertEquals(listOf(3L), groups[1].clips.map { it.id })
        assertEquals(listOf(5L, 4L), groups[2].clips.map { it.id })
        assertEquals(listOf(6L), groups[3].clips.map { it.id })
    }

    @Test
    fun `new year boundary still uses today and yesterday labels`() {
        val newYearNow = at(2027, 1, 1, 0, 30)
        val clips = listOf(
            clip(1, at(2027, 1, 1, 0, 10)),
            clip(2, at(2026, 12, 31, 23, 50)),
        )
        val groups = DayGroups.group(clips, newYearNow, zone)
        assertEquals(listOf("今天", "昨天"), groups.map { it.label })
    }

    @Test
    fun `empty input produces no groups`() {
        assertTrue(DayGroups.group(emptyList(), now, zone).isEmpty())
    }

    @Test
    fun `clock label only shows hours and minutes`() {
        assertEquals("09:05", TimeText.clock(at(2026, 12, 27, 9, 5), zone))
        assertEquals("23:59", TimeText.clock(at(2026, 12, 26, 23, 59), zone))
    }
}
