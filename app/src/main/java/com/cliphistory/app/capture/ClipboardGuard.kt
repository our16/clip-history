package com.cliphistory.app.capture

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.security.MessageDigest

/**
 * 剪贴板读写状态的持久化标记。
 *
 * 关键点：本应用自己写入剪贴板的内容（单条复制 / 批量合并复制）绝不能再次进入历史。
 * 这里同时记录三种指纹，任何手机系统上只要命中一种就会跳过：
 * 1. ClipData extras 里的 [KEY_OURS] 标记；
 * 2. 本应用写入后系统分配的 ClipDescription.timestamp；
 * 3. timestamp 不可用时，最近 5 秒内写入文本的 SHA-256。
 */
object ClipboardGuard {

    const val KEY_OURS = "com.cliphistory.app.extra.OURS"
    const val KEY_MERGED = "com.cliphistory.app.extra.MERGED"
    const val KEY_SENSITIVE = "android.content.extra.IS_SENSITIVE"

    private const val PREFS = "clipboard_guard"
    private const val KEY_LAST_READ_TS = "last_read_ts"
    private const val KEY_OWN_TS = "own_ts"
    private const val KEY_OWN_HASH = "own_hash"
    private const val KEY_OWN_AT = "own_at"
    private const val OWN_HASH_WINDOW_MS = 5_000L

    @Volatile
    private var initialized = false
    private lateinit var prefs: SharedPreferences

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        initialized = true
    }

    fun lastReadTimestamp(): Long = prefs.getLong(KEY_LAST_READ_TS, 0L)

    fun rememberRead(timestamp: Long) {
        if (timestamp > 0L && timestamp != lastReadTimestamp()) {
            prefs.edit().putLong(KEY_LAST_READ_TS, timestamp).apply()
        }
    }

    fun ownTimestamp(): Long = prefs.getLong(KEY_OWN_TS, 0L)

    /** 本应用写入剪贴板之后调用。 */
    fun markOwnWrite(timestamp: Long, text: String) {
        val editor = prefs.edit()
            .putString(KEY_OWN_HASH, sha256(text))
            .putLong(KEY_OWN_AT, SystemClock.elapsedRealtime())
        if (timestamp > 0L) {
            editor.putLong(KEY_OWN_TS, timestamp)
            editor.putLong(KEY_LAST_READ_TS, timestamp)
        }
        editor.apply()
    }

    /** 仅在系统不提供 timestamp 时作为兜底；只对最近 5 秒内本应用写入的文本生效。 */
    fun isRecentOwnText(text: String): Boolean {
        val hash = prefs.getString(KEY_OWN_HASH, null) ?: return false
        val at = prefs.getLong(KEY_OWN_AT, 0L)
        if (at == 0L || SystemClock.elapsedRealtime() - at > OWN_HASH_WINDOW_MS) return false
        return hash == sha256(text)
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) out.append("%02x".format(b))
        return out.toString()
    }
}
