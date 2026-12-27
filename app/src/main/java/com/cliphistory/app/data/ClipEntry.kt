package com.cliphistory.app.data

/** 一条本机保存的复制记录。 */
data class ClipEntry(
    val id: Long,
    val text: String,
    val createdAt: Long,
    val sourcePackage: String?,
)

/** 3 天保留期的纯计算，方便单元测试。 */
object Retention {
    const val DURATION_MS: Long = 3L * 24 * 60 * 60 * 1000

    fun isExpired(createdAt: Long, now: Long): Boolean = now - createdAt >= DURATION_MS

    fun remainingMs(createdAt: Long, now: Long): Long = (createdAt + DURATION_MS - now).coerceAtLeast(0L)
}
