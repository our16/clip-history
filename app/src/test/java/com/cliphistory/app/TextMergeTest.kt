package com.cliphistory.app

import com.cliphistory.app.data.ClipEntry
import com.cliphistory.app.util.TextMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMergeTest {

    private fun clip(id: Long, time: Long, text: String) = ClipEntry(id, text, time, null)

    @Test
    fun `chronological order is oldest first with stable id tie break`() {
        val entries = listOf(
            clip(3, 200, "third"),
            clip(2, 100, "second-b"),
            clip(1, 100, "second-a"),
            clip(4, 300, "fourth"),
        )
        assertEquals(
            listOf("second-a", "second-b", "third", "fourth"),
            TextMerge.chronological(entries).map { it.text },
        )
    }

    @Test
    fun `merge uses the selected separator`() {
        val texts = listOf("第一条", "第二条", "第三条")
        assertEquals("第一条\n第二条\n第三条", TextMerge.merge(texts, "\n"))
        assertEquals("第一条\n\n第二条\n\n第三条", TextMerge.merge(texts, "\n\n"))
        assertEquals("第一条 第二条 第三条", TextMerge.merge(texts, " "))
        assertEquals("第一条第二条第三条", TextMerge.merge(texts, ""))
    }

    @Test
    fun `clipboard size guard rejects texts over the binder safety limit`() {
        assertTrue(TextMerge.clipboardSizeOk("短文本"))
        assertTrue(TextMerge.clipboardSizeOk("a".repeat(TextMerge.MAX_CLIPBOARD_CHARS)))
        assertFalse(TextMerge.clipboardSizeOk("a".repeat(TextMerge.MAX_CLIPBOARD_CHARS + 1)))
        // 30 万个中文字符约 90 万字节，超过 70 万字节的安全线。
        assertFalse(TextMerge.clipboardSizeOk("字".repeat(300_000)))
    }

    @Test
    fun `search requires every space separated keyword`() {
        val entries = listOf(
            clip(1, 1, "第一条：苹果 apple 123"),
            clip(2, 2, "第二条：香蕉 banana 456"),
            clip(3, 3, "第三条：橙子 orange 789"),
        )
        assertEquals(entries, TextMerge.filterClips(entries, "   "))
        assertEquals(listOf(2L), TextMerge.filterClips(entries, "BANANA 456").map { it.id })
        assertEquals(listOf(3L), TextMerge.filterClips(entries, "ORANGE 789").map { it.id })
        assertTrue(TextMerge.filterClips(entries, "apple ORANGE").isEmpty())
        assertTrue(TextMerge.filterClips(entries, "苹果 香蕉").isEmpty())
    }
}
