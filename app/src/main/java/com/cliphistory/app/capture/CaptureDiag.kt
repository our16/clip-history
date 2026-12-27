package com.cliphistory.app.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagEntry(
    val id: Long,
    val time: String,
    val tag: String,
    val message: String,
)

/**
 * 复制检测诊断记录（仅保存在内存里，最多 240 条）。
 *
 * 只记录事件类型、包名、类名、文字条数、触发来源与读取结果，
 * **绝不记录剪贴板正文或界面文字内容**，方便用户复现“为什么没记下来”时截图反馈。
 */
object CaptureDiag {

    private const val MAX_ENTRIES = 240
    private val lock = Any()
    private val format = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val buffer = ArrayDeque<DiagEntry>()
    private var nextId = 1L

    private val _entries = MutableStateFlow<List<DiagEntry>>(emptyList())
    val entries: StateFlow<List<DiagEntry>> = _entries.asStateFlow()

    fun add(tag: String, message: String) {
        synchronized(lock) {
            val time = format.format(Date())
            buffer.addLast(DiagEntry(nextId++, time, tag, message.take(200)))
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
            _entries.value = buffer.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun snapshotText(): String = synchronized(lock) {
        buffer.joinToString("\n") { "${it.time} [${it.tag}] ${it.message}" }
    }
}
