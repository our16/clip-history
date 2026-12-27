package com.cliphistory.app.util

import com.cliphistory.app.data.ClipEntry
import java.util.Locale

/** 批量合并复制相关的纯函数。 */
object TextMerge {

    /** Android 剪贴板走 Binder，单次事务约 1MB；留出余量，避免 TransactionTooLargeException。 */
    const val MAX_CLIPBOARD_BYTES = 700_000
    const val MAX_CLIPBOARD_CHARS = 500_000

    val SEPARATORS: List<Separator> = listOf(
        Separator("换行", "\n"),
        Separator("空行", "\n\n"),
        Separator("空格", " "),
        Separator("直接相连", ""),
    )

    data class Separator(val label: String, val value: String)

    /** 按“复制时间从早到晚”排序；同一毫秒内按 id 升序，结果稳定。 */
    fun chronological(entries: List<ClipEntry>): List<ClipEntry> =
        entries.sortedWith(compareBy<ClipEntry> { it.createdAt }.thenBy { it.id })

    fun merge(texts: List<String>, separator: String): String = texts.joinToString(separator)

    fun clipboardSizeOk(text: String): Boolean =
        text.length <= MAX_CLIPBOARD_CHARS && text.toByteArray(Charsets.UTF_8).size <= MAX_CLIPBOARD_BYTES

    /** 多条关键词（空格分隔）同时命中才返回 true；不区分大小写。 */
    fun filterClips(clips: List<ClipEntry>, query: String): List<ClipEntry> {
        val tokens = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return clips
        return clips.filter { entry ->
            val lower = entry.text.lowercase(Locale.ROOT)
            tokens.all { lower.contains(it) }
        }
    }
}
