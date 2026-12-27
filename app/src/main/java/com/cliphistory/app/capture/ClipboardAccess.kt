package com.cliphistory.app.capture

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.util.Log
import com.cliphistory.app.BuildConfig
import com.cliphistory.app.data.ClipRepository

/**
 * 读写系统剪贴板，并负责“本应用写入的内容不再入历史”的过滤。
 *
 * Android 10 起，只有拥有输入焦点的窗口或默认输入法才能读取剪贴板。
 * 这里不申请任何特殊权限：调用方要么是前台的 MainActivity，要么是临时获得焦点的 1 像素探针。
 */
object ClipboardAccess {

    private const val TAG = "ClipHistory"

    enum class Outcome {
        STORED,       // 已读取，并交给仓库写入（下方列表会刷新）
        NO_CHANGE,    // 剪贴板还是上次读过的内容
        OWN_WRITE,    // 本应用自己写入的内容，跳过
        EMPTY,        // 剪贴板为空或只有空白
        NOT_TEXT,     // 图片、文件等非文本内容
        SENSITIVE,    // 来源应用标记为敏感（密码等）
        TOO_LONG,     // 超过单条长度上限
        NOT_READABLE, // 当前没有读取权限（没有焦点）
    }

    /**
     * 读取当前剪贴板并处理。
     *
     * 只有真正成功读到 ClipData 才会更新“上次读取时间戳”；读不到时返回 [Outcome.NOT_READABLE]，
     * 不会错误地把某条内容标记为已读。
     */
    fun capture(context: Context, sourcePackage: String?): Outcome {
        ClipboardGuard.init(context)
        ClipRepository.init(context)
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return Outcome.NOT_READABLE

        val description = runCatching { manager.primaryClipDescription }.getOrNull()
            ?: return Outcome.NOT_READABLE
        val timestamp = description.timestamp
        if (timestamp > 0L && timestamp == ClipboardGuard.lastReadTimestamp()) return Outcome.NO_CHANGE

        val extras = description.extras
        if (extras?.getBoolean(ClipboardGuard.KEY_OURS, false) == true) {
            ClipboardGuard.rememberRead(timestamp)
            return Outcome.OWN_WRITE
        }
        if (timestamp > 0L && timestamp == ClipboardGuard.ownTimestamp()) {
            ClipboardGuard.rememberRead(timestamp)
            return Outcome.OWN_WRITE
        }

        val clip = runCatching { manager.primaryClip }.getOrNull() ?: return Outcome.NOT_READABLE
        if (clip.itemCount <= 0) {
            ClipboardGuard.rememberRead(timestamp)
            return Outcome.EMPTY
        }

        val item = clip.getItemAt(0)
        val hasText = clip.description.hasMimeType("text/plain") ||
            clip.description.hasMimeType("text/html") ||
            item.text != null ||
            item.htmlText != null
        if (!hasText) {
            ClipboardGuard.rememberRead(timestamp)
            return Outcome.NOT_TEXT
        }

        val text = runCatching {
            item.text?.toString() ?: item.htmlText?.toString() ?: item.coerceToText(context)?.toString()
        }.getOrNull()
        if (text.isNullOrBlank()) {
            ClipboardGuard.rememberRead(timestamp)
            return Outcome.EMPTY
        }

        // 先记为“已读”，再交给仓库，避免多个触发信号把同一条内容重复处理。
        ClipboardGuard.rememberRead(timestamp)

        if (timestamp <= 0L && ClipboardGuard.isRecentOwnText(text)) return Outcome.OWN_WRITE

        if (extras?.getBoolean(ClipboardGuard.KEY_SENSITIVE, false) == true) return Outcome.SENSITIVE
        if (text.length > ClipRepository.MAX_TEXT_CHARS) return Outcome.TOO_LONG

        ClipRepository.add(context, text, sourcePackage)
        return Outcome.STORED
    }

    /**
     * 本应用主动写入剪贴板（单条复制或批量合并复制）。
     *
     * 写入的 ClipData 带 [ClipboardGuard.KEY_OURS] 标记，并记录系统时间戳；
     * 后台探针之后无论何时再读到它，都会识别为 [Outcome.OWN_WRITE] 并跳过。
     *
     * @return 系统是否接受了这次写入（内容过大或被系统拒绝时返回 false）
     */
    fun copyInternal(context: Context, text: String, merged: Boolean): Boolean {
        ClipboardGuard.init(context)
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText("剪迹", text).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipboardGuard.KEY_OURS, true)
                if (merged) putBoolean(ClipboardGuard.KEY_MERGED, true)
            }
        }
        val ok = runCatching { manager.setPrimaryClip(clip) }.isSuccess
        if (!ok) return false
        val timestamp = runCatching { manager.primaryClipDescription?.timestamp }.getOrNull() ?: 0L
        ClipboardGuard.markOwnWrite(timestamp, text)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "copyInternal merged=$merged chars=${text.length} ts=$timestamp")
        }
        return true
    }
}
