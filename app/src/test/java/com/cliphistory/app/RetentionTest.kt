package com.cliphistory.app

import com.cliphistory.app.data.Retention
import com.cliphistory.app.util.TimeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class RetentionTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour

    @Test
    fun `keeps records for exactly three days`() {
        assertFalse(Retention.isExpired(now, now))
        assertFalse(Retention.isExpired(now - 3 * day + 1, now))
        assertTrue(Retention.isExpired(now - 3 * day, now))
        assertTrue(Retention.isExpired(now - 3 * day - 1, now))
    }

    @Test
    fun `remaining time never goes negative`() {
        assertEquals(3 * day, Retention.remainingMs(now, now))
        assertEquals(0L, Retention.remainingMs(now - 4 * day, now))
        assertEquals(2 * day + 3 * hour, Retention.remainingMs(now - day + 3 * hour, now))
    }

    @Test
    fun `remaining label shows days hours and minutes`() {
        assertEquals("剩 3天0小时", TimeText.remaining(now, now))
        assertEquals("剩 2天5小时", TimeText.remaining(now - 19 * hour, now))
        assertEquals("剩 5小时30分", TimeText.remaining(now - 2 * day - 18 * hour - 30 * 60000L, now))
        assertEquals("剩 30分钟", TimeText.remaining(now - 3 * day + 30 * 60000L, now))
        assertEquals("即将清除", TimeText.remaining(now - 3 * day, now))
    }

    @Test
    fun `relative label distinguishes today yesterday and older dates`() {
        val todayAt = ZonedDateTime.of(2026, 12, 27, 9, 5, 0, 0, zone).toInstant().toEpochMilli()
        val yesterdayAt = ZonedDateTime.of(2026, 12, 26, 23, 59, 0, 0, zone).toInstant().toEpochMilli()
        val olderAt = ZonedDateTime.of(2026, 12, 20, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lastYearAt = ZonedDateTime.of(2025, 12, 31, 8, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals("今天 09:05", TimeText.relative(todayAt, now, zone))
        assertEquals("昨天 23:59", TimeText.relative(yesterdayAt, now, zone))
        assertEquals("12月20日 08:00", TimeText.relative(olderAt, now, zone))
        assertEquals("2025年12月31日 08:00", TimeText.relative(lastYearAt, now, zone))
    }

    @Test
    fun `char count label abbreviates large values`() {
        assertEquals("12 字", TimeText.charCountLabel(12))
        assertEquals("9.9 万字", TimeText.charCountLabel(99_999))
        assertEquals("10.0 万字", TimeText.charCountLabel(100_000))
    }
}
