package com.cliphistory.app.capture

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.cliphistory.app.BuildConfig
import com.cliphistory.app.data.ClipRepository

/**
 * 复制检测服务（无障碍服务）。
 *
 * Android 10 起，普通后台应用无法读取剪贴板，也收不到剪贴板变化监听。
 * 本服务只做三件事：
 * 1. 通过无障碍事件判断“用户可能刚刚复制了”（点了复制/剪切、系统剪贴板预览出现、
 *    “已复制”提示、选区消失、切换应用后补读等）；
 * 2. 在需要一个可获焦窗口时，弹出一个 1×1 像素、不可触摸、不弹出输入法的透明探针，
 *    在它获得焦点的一瞬间读取剪贴板，然后立刻移除；
 * 3. 把读到的文本交给 [ClipRepository] 保存，3 天后自动清除；本应用自己写入的内容会被跳过。
 *
 * 服务不记录按键、不保存界面文字、不联网。
 * 焦点探针思路参考了 ClipDock（MIT）与 Cupy 的公开实现，详见 THIRD_PARTY_NOTICES.md。
 */
class ClipWatcherService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ClipWatcherService? = null
            private set

        private const val TAG = "ClipHistory"
        private const val SYSTEMUI = "com.android.systemui"

        private const val MIN_GAP_MS = 350L
        private const val PASSIVE_GAP_MS = 1500L
        private const val RECENT_COPY_WINDOW_MS = 10_000L
        private const val LONG_CLICK_WINDOW_MS = 6_000L

        // 触发来源
        private const val T_CLICK_COPY = "CLICK_COPY"
        private const val T_SYSTEM_PREVIEW = "SYSTEM_PREVIEW"
        private const val T_COPIED_TOAST = "COPIED_TOAST"
        private const val T_SELECTION_END = "SELECTION_END"
        private const val T_RECENT_TAP = "RECENT_TAP"
        private const val T_LONG_CLICK = "LONG_CLICK"
        private const val T_APP_SWITCH = "APP_SWITCH"
        private const val T_UNLOCK = "UNLOCK"
        private const val T_SERVICE_START = "SERVICE_START"

        private val COPY_CJK = listOf("复制", "拷贝", "剪切", "複製", "拷貝", "剪下", "コピー", "복사")
        private val COPY_LATIN = listOf(
            "copy", "cut", "copiar", "cortar", "copier", "couper", "kopieren", "copia", "taglia",
        )
        private val COPIED_HINTS = listOf(
            "已复制", "复制成功", "已拷贝", "已剪切", "已複製", "copied", "copié", "kopiert",
            "copiato", "скопирован", "복사되었", "コピーしました",
        )
        private val PASTE_HINTS = listOf("粘贴", "貼上", "pasted", "paste", "eingefügt", "collé", "incollato", "pegado")

        /** 系统界面里这些窗口同样是无标题的 FrameLayout，但不是剪贴板预览，不能触发探针。 */
        private val SYSTEM_OVERLAY_HINTS = listOf(
            "notification shade", "quick settings", "volume", "power menu", "recent apps", "recents",
            "screenshot", "screen record", "status bar", "通知栏", "通知抽屉", "快捷设置", "音量",
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var probe: ProbeView? = null

    private var pendingRun: Runnable? = null
    private var pendingTrigger = ""
    private var pendingSource: String? = null
    private var pendingDue = 0L
    private var lastProbeAt = 0L
    private var lastPassiveAt = 0L
    private var lastExplicitAt = 0L
    private var lastLongClickAt = 0L

    /** 最近一个前台用户应用（不含系统界面、输入法和本应用）。 */
    private var currentApp: String? = null
    private val launchableCache = HashMap<String, Boolean>()

    private var selectionPackage: String? = null
    private var selectionLength = 0
    private var selectionHash = 0
    private var selectionActive = false

    private var receiverRegistered = false
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                requestCapture(T_UNLOCK, 700, source = currentApp, passive = true)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WindowManager::class.java)
        ClipRepository.init(this)
        ClipboardGuard.init(this)
        registerUnlockReceiver()
        requestCapture(T_SERVICE_START, 600, source = null, passive = true)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        pendingRun?.let { main.removeCallbacks(it) }
        pendingRun = null
        removeProbe()
        if (receiverRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            receiverRegistered = false
        }
        if (instance === this) instance = null
    }

    private fun registerUnlockReceiver() {
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(unlockReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    // ---------------- 无障碍事件 ----------------

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (BuildConfig.DEBUG) debugEvent(event, pkg)

        if (pkg == packageName) {
            // 回到本应用时清掉“上一个应用”，离开本应用时就不会把本应用自己写剪贴板的行为当成用户复制。
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) currentApp = null
            return
        }

        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onViewClicked(event, pkg, now)
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> lastLongClickAt = now
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            AccessibilityEvent.TYPE_ANNOUNCEMENT,
            -> onCopiedMessage(event, pkg)

            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onWindowStateChanged(event, pkg)
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> onWindowsChanged(event)
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> onSelectionChanged(event, pkg)
        }
    }

    private fun onViewClicked(event: AccessibilityEvent, pkg: String, now: Long) {
        val label = clickLabel(event)
        val source = if (pkg == SYSTEMUI) currentApp else pkg
        when {
            isCopyLabel(label) -> {
                lastLongClickAt = 0L
                requestCapture(T_CLICK_COPY, 260, source = source)
            }
            now - lastLongClickAt in 0L..LONG_CLICK_WINDOW_MS -> {
                // 长按菜单里的“复制”往往只有图标、没有文字，长按后的第一次点击也读一次。
                lastLongClickAt = 0L
                requestCapture(T_LONG_CLICK, 320, source = source, passive = true)
            }
            now - lastExplicitAt < RECENT_COPY_WINDOW_MS &&
                event.className?.toString() != "android.widget.EditText" -> {
                // 系统剪贴板预览还挂着时再次复制，可能不会再弹新窗口。
                requestCapture(T_RECENT_TAP, 240, source = currentApp ?: source)
            }
        }
    }

    private fun onCopiedMessage(event: AccessibilityEvent, pkg: String) {
        val text = event.text.joinToString(" ").lowercase()
        if (text.isBlank()) return
        val copied = COPIED_HINTS.any { text.contains(it) }
        val pasted = PASTE_HINTS.any { text.contains(it) }
        if (copied && !pasted) {
            requestCapture(T_COPIED_TOAST, 110, source = if (pkg == SYSTEMUI) currentApp else pkg)
        }
    }

    private fun onWindowStateChanged(event: AccessibilityEvent, pkg: String) {
        if (pkg == SYSTEMUI) {
            if (isClipboardPreview(event)) {
                requestCapture(T_SYSTEM_PREVIEW, 90, source = currentApp)
            }
            return
        }
        if (isInputMethod(pkg) || !isLaunchable(pkg)) return

        val left = currentApp
        if (pkg != left) {
            currentApp = pkg
            if (!left.isNullOrBlank()) {
                // 切换应用时补读一次：有些复制动作没有产生任何可识别的事件。
                requestCapture(T_APP_SWITCH, 600, source = left, passive = true)
            }
        }
    }

    private fun onWindowsChanged(event: AccessibilityEvent) {
        if (event.windowChanges and AccessibilityEvent.WINDOWS_CHANGE_ADDED != 0 && clipboardWindowShowing()) {
            requestCapture(T_SYSTEM_PREVIEW, 100, source = currentApp)
        }
    }

    /**
     * 选中的文字消失、但整段文字没变：多半是点了选择工具栏上的“复制”。
     * 这里只把“该读剪贴板了”作为信号，不会把事件里的文字直接存下来。
     */
    private fun onSelectionChanged(event: AccessibilityEvent, pkg: String) {
        val full = event.text.firstOrNull()?.toString()
        val from = event.fromIndex
        val to = event.toIndex
        if (from >= 0 && to >= 0 && from != to) {
            if (!event.isPassword && full != null) {
                selectionActive = true
                selectionPackage = pkg
                selectionLength = full.length
                selectionHash = full.hashCode()
            } else {
                selectionActive = false
            }
        } else if (selectionActive) {
            selectionActive = false
            if (!event.isPassword && full != null && pkg == selectionPackage &&
                full.length == selectionLength && full.hashCode() == selectionHash
            ) {
                requestCapture(T_SELECTION_END, 300, source = if (pkg == SYSTEMUI) currentApp else pkg)
            }
        }
    }

    // ---------------- 事件识别辅助 ----------------

    private fun debugEvent(event: AccessibilityEvent, pkg: String) {
        if (pkg != SYSTEMUI && pkg != "com.android.chrome") return
        val type = AccessibilityEvent.eventTypeToString(event.eventType).removePrefix("TYPE_")
        // 只输出事件类型、包名、类名和文字条数；任何剪贴板内容都不写日志。
        Log.d(TAG, "event $type pkg=$pkg cls=${event.className} texts=${event.text.size}")
    }

    /** 被点控件的文字/描述；控件本身没有文字时向下找两层。 */
    private fun clickLabel(event: AccessibilityEvent): String {
        val sb = StringBuilder()
        event.text.forEach { sb.append(it).append(' ') }
        event.contentDescription?.let { sb.append(it).append(' ') }
        if (sb.isBlank()) {
            runCatching {
                event.source?.let { collectLabel(it, 0, sb, IntArray(1)) }
            }
        }
        return sb.toString().trim()
    }

    private fun collectLabel(node: AccessibilityNodeInfo, depth: Int, sb: StringBuilder, visited: IntArray) {
        if (sb.length > 80 || visited[0]++ > 12) return
        node.text?.let { sb.append(it).append(' ') }
        node.contentDescription?.let { sb.append(it).append(' ') }
        if (depth >= 2) return
        for (i in 0 until minOf(node.childCount, 6)) {
            node.getChild(i)?.let { collectLabel(it, depth + 1, sb, visited) }
        }
    }

    private fun isCopyLabel(label: String): Boolean {
        if (label.isBlank() || label.length > 40) return false
        if (COPY_CJK.any { label.contains(it) }) return true
        val words = label.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return words.any { it in COPY_LATIN }
    }

    private fun isClipboardPreview(event: AccessibilityEvent): Boolean {
        val cls = event.className?.toString().orEmpty()
        if (cls.contains("clipboard", ignoreCase = true)) return true
        if (clipboardWindowShowing()) return true

        val texts = event.text.map { it.toString() }
        val desc = event.contentDescription?.toString()
        val joined = (texts + listOfNotNull(desc)).joinToString(" ").lowercase()

        // 某些系统会把“已复制”提示作为系统界面的窗口事件发出来。
        if (joined.isNotBlank()) {
            val copied = COPIED_HINTS.any { joined.contains(it) }
            val pasted = PASTE_HINTS.any { joined.contains(it) }
            if (copied && !pasted) return true
        }

        // Android 13+ 的剪贴板预览：SystemUI 的无标题 FrameLayout，事件文字通常就是刚复制的内容（1~2 条）。
        // 通知栏、音量条等也是无标题 FrameLayout，必须靠文字特征排除，否则每次下拉通知栏都会多读一次剪贴板。
        if (cls == "android.widget.FrameLayout") {
            val parts = texts + listOfNotNull(desc)
            val wordCount = parts.size
            val looksLikeOtherOverlay = parts.any { part ->
                SYSTEM_OVERLAY_HINTS.any { hint -> part.contains(hint, ignoreCase = true) }
            }
            if (wordCount in 1..2 && !looksLikeOtherOverlay) return true
        }
        return false
    }

    private fun clipboardWindowShowing(): Boolean = runCatching {
        windows.any { it.title?.toString()?.contains("clipboard", ignoreCase = true) == true }
    }.getOrDefault(false)

    private fun isInputMethod(pkg: String): Boolean {
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return ime != null && ime.substringBefore('/') == pkg
    }

    private fun isLaunchable(pkg: String): Boolean = launchableCache.getOrPut(pkg) {
        runCatching { packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
    }

    // ---------------- 触发与防抖 ----------------

    private fun isPassive(trigger: String): Boolean =
        trigger == T_APP_SWITCH || trigger == T_UNLOCK || trigger == T_SERVICE_START || trigger == T_LONG_CLICK

    /**
     * 请求读一次剪贴板。短时间内的多个信号合并成一次；明确的复制信号会顶替补漏信号。
     *
     * @param delay 延迟多久读。给源应用留出把内容真正写进剪贴板的时间。
     * @param source 内容是在哪个应用里复制的，只用于显示“来源”。
     */
    private fun requestCapture(trigger: String, delay: Long, source: String?, passive: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        val passiveTrigger = passive || isPassive(trigger)
        if (passiveTrigger) {
            if (trigger == T_APP_SWITCH || trigger == T_UNLOCK || trigger == T_SERVICE_START) {
                if (now - lastPassiveAt < PASSIVE_GAP_MS) return
                lastPassiveAt = now
            }
            if (pendingRun != null && !isPassive(pendingTrigger)) return
        } else {
            lastExplicitAt = now
        }

        val due = maxOf(now + delay, lastProbeAt + MIN_GAP_MS)
        val pending = pendingRun
        if (pending != null) {
            if (!passiveTrigger && isPassive(pendingTrigger)) {
                pendingTrigger = trigger
                pendingSource = source
            }
            if (due > pendingDue) {
                pendingDue = due
                main.removeCallbacks(pending)
                main.postAtTime(pending, pendingDue)
            }
            return
        }

        pendingTrigger = trigger
        pendingSource = source
        pendingDue = due
        val runnable = Runnable {
            pendingRun = null
            val t = pendingTrigger
            val s = pendingSource
            pendingSource = null
            performCapture(t, s)
        }
        pendingRun = runnable
        main.postAtTime(runnable, pendingDue)
    }

    private fun performCapture(trigger: String, source: String?) {
        if (probe != null) return
        lastProbeAt = SystemClock.uptimeMillis()

        // 本应用正好在前台时可以直接读；读不到说明当前没有焦点，再启用 1 像素探针。
        val direct = ClipboardAccess.capture(this, source)
        if (direct != ClipboardAccess.Outcome.NOT_READABLE) {
            if (BuildConfig.DEBUG) Log.d(TAG, "capture $trigger direct -> $direct")
            return
        }
        startProbe(trigger, source)
    }

    // ---------------- 1 像素焦点探针 ----------------

    private fun startProbe(trigger: String, source: String?) {
        val view = ProbeView(trigger, source)
        val lp = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            windowAnimations = 0
        }
        probe = view
        val added = runCatching { wm.addView(view, lp) }.isSuccess
        if (!added) {
            probe = null
            if (BuildConfig.DEBUG) Log.d(TAG, "probe $trigger addView failed")
            return
        }
        // 有的系统上焦点回调来得晚或不来，而剪贴板放行看的是系统认定的焦点：补几次主动尝试。
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll140", last = false) }, 140)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll320", last = false) }, 320)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("timeout", last = true) }, 700)
    }

    private inner class ProbeView(
        private val trigger: String,
        private val source: String?,
    ) : View(this@ClipWatcherService) {

        var done = false

        fun attempt(stage: String, last: Boolean) {
            if (done) return
            val outcome = ClipboardAccess.capture(this@ClipWatcherService, source)
            if (BuildConfig.DEBUG) Log.d(TAG, "probe $trigger $stage -> $outcome")
            when (outcome) {
                // 探针刚拿到焦点时剪贴板可能还是旧内容，再等一小会儿；最后一次仍无变化就结束。
                ClipboardAccess.Outcome.NOT_READABLE,
                ClipboardAccess.Outcome.NO_CHANGE,
                -> if (last) finish()
                else -> finish()
            }
        }

        fun finish() {
            if (done) return
            done = true
            // 不能在自己的焦点回调里当场移除窗口，否则系统处理焦点变化时可能崩溃。
            main.post { if (probe === this) removeProbe() }
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus || done) return
            attempt("focus", last = false)
            main.postDelayed({ if (!done) attempt("focus+160", last = true) }, 160)
        }
    }

    private fun removeProbe() {
        val view = probe ?: return
        probe = null
        runCatching { wm.removeViewImmediate(view) }
    }
}
