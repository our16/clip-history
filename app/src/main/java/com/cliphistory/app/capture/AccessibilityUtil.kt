package com.cliphistory.app.capture

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils

/** 复制检测的三种真实状态：未授权 / 已授权且服务在运行 / 系统显示已授权但服务没连上。 */
enum class CaptureState {
    OFF,
    ON,
    STALE,
}

/** 判断并跳转到系统的无障碍服务开关页面。 */
object AccessibilityUtil {

    fun isWatcherEnabled(context: Context): Boolean {
        val expected = ComponentName(context, ClipWatcherService::class.java)
        val enabled = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
        }.getOrNull() ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component == expected) return true
        }
        return false
    }

    /** 系统设置里已勾选，并且无障碍服务实例确实活着，才算真正开启。 */
    fun captureState(context: Context): CaptureState = when {
        !isWatcherEnabled(context) -> CaptureState.OFF
        ClipWatcherService.instance != null -> CaptureState.ON
        else -> CaptureState.STALE
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
