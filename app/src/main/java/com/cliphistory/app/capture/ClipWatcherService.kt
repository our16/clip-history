package com.cliphistory.app.capture

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.TextView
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

        private const val PASSIVE_GAP_MS = 1500L
        private const val RECENT_COPY_WINDOW_MS = 10_000L
        private const val LONG_CLICK_WINDOW_MS = 6_000L

        /**
         * 连续点击复制时，每一次点击都要单独入队、单独读取，不能再合并成一次。
         * 这里只把“同一次复制”的辅助信号并掉：预览/提示紧跟点击、或短时间内的重复弱信号。
         */
        private const val SUPPRESS_SUPP_AFTER_EXPLICIT_MS = 250L
        private const val COALESCE_SUPP_MS = 140L
        private const val COALESCE_WEAK_MS = 80L
        private const val COALESCE_STRONG_MS = 40L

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
        private const val T_SYSTEM_OVERLAY = "SYSTEM_OVERLAY"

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
    private var plusOneView: TextView? = null
    private var plusOneAnimator: ValueAnimator? = null

    private data class CaptureHint(
        val trigger: String,
        val source: String?,
        val createdAt: Long,
        val dueAt: Long,
        val passive: Boolean,
    )

    /** 待处理的复制信号队列：按到达顺序逐个读取，不再把连续点击合并成最新一条。 */
    private val hintQueue = ArrayDeque<CaptureHint>()
    private var activeHint: CaptureHint? = null
    private var lastAcceptedHint: CaptureHint? = null
    private var workerRunning = false
    private var pumpRun: Runnable? = null
    private var active = false

    private var lastPassiveAt = 0L
    private var lastExplicitAt = 0L
    private var lastLongClickAt = 0L

    /** 最近一次普通应用内的点击（用于识别不标准的剪贴板预览浮层/系统“已复制”Toast）。 */
    private var lastAppClickAt = 0L
    private var lastAppClickPkg: String? = null

    /** 最近一次本服务读取剪贴板的时刻；用于忽略随后系统弹出的“剪迹正在访问剪贴板”隐私 Toast，避免自我触发循环。 */
    private var lastOwnClipboardReadAt = 0L

    private val homePackages: Set<String> by lazy {
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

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
                requestCapture(T_UNLOCK, source = currentApp, passive = true)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        active = true
        wm = getSystemService(WindowManager::class.java)
        ClipRepository.init(this)
        ClipboardGuard.init(this)
        registerUnlockReceiver()
        CaptureDiag.add("服务", "复制检测服务已连接 v${BuildConfig.VERSION_NAME}")
        requestCapture(T_SERVICE_START, source = null, passive = true)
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
        if (active) CaptureDiag.add("服务", "复制检测服务已断开")
        active = false
        pumpRun?.let { main.removeCallbacks(it) }
        pumpRun = null
        hintQueue.clear()
        activeHint = null
        lastAcceptedHint = null
        workerRunning = false
        removeProbe()
        removePlusOne()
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
        if (pkg != packageName) CaptureDiag.add("事件", eventSummary(event, pkg))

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
        if (pkg != SYSTEMUI && pkg != "android" && !isInputMethod(pkg)) {
            lastAppClickAt = now
            lastAppClickPkg = pkg
        }
        when {
            isCopyLabel(label) -> {
                lastLongClickAt = 0L
                // 每一次带“复制/剪切”字样的点击都算一次新的复制，逐个入队，不能合并。
                requestCapture(T_CLICK_COPY, source = source)
            }
            now - lastLongClickAt in 0L..LONG_CLICK_WINDOW_MS -> {
                // 长按后的第一次点击通常是菜单里的“复制/拷贝”。微信小程序、WebView 的菜单项往往拿不到文字标签，
                // 这里按明确的复制候选处理：入队后等待剪贴板更新，而不是读一次旧内容就结束。
                lastLongClickAt = 0L
                requestCapture(T_LONG_CLICK, source = source)
            }
            looksLikeCopiedMessage(label) -> {
                requestCapture(T_COPIED_TOAST, source = source)
            }
            now - lastExplicitAt < RECENT_COPY_WINDOW_MS &&
                event.className?.toString() != "android.widget.EditText" -> {
                // 系统剪贴板预览还挂着时再次复制，可能不会再弹新窗口，因此把之后的点击也当作候选复制。
                requestCapture(T_RECENT_TAP, source = currentApp ?: source)
            }
        }
    }

    private fun onCopiedMessage(event: AccessibilityEvent, pkg: String) {
        val now = SystemClock.uptimeMillis()
        val text = event.text.joinToString(" ") + " " + (event.contentDescription?.toString() ?: "")
        // 系统在每次读取剪贴板后会弹“剪迹正在访问剪贴板 / 剪迹 pasted from your clipboard”，
        // 这是本服务自己造成的隐私提示，绝不能反过来当成新的复制信号（否则会形成读取→Toast→再读取的循环）。
        if (isOwnClipboardAccessToast(text)) return
        if (looksLikeCopiedMessage(text)) {
            requestCapture(T_COPIED_TOAST, source = if (pkg == SYSTEMUI) currentApp else pkg)
            return
        }
        // 荣耀 MagicOS / 部分系统复制后的提示是 pkg=android 的 Toast，文字不一定包含“已复制”；
        // 只要它紧跟普通应用内的一次点击（≤1.5 秒）、不是本服务刚读取剪贴板后的隐私提示、且不是桌面点击，才作为复制候选。
        val cls = event.className?.toString().orEmpty()
        val systemToast = (pkg == "android" || pkg == SYSTEMUI) &&
            (cls.contains("Toast", ignoreCase = true) || cls.contains("Notification", ignoreCase = true))
        val recentAppClick = now - lastAppClickAt in 0L..1500L
        val clickPkg = lastAppClickPkg
        val clickedHome = clickPkg == null || clickPkg in homePackages
        val justReadByUs = now - lastOwnClipboardReadAt in 0L..800L
        if (systemToast && recentAppClick && !clickedHome && !justReadByUs) {
            requestCapture(T_COPIED_TOAST, source = clickPkg ?: currentApp)
        }
    }

    private fun isOwnClipboardAccessToast(raw: String): Boolean {
        val text = raw.trim().lowercase()
        if (text.isEmpty()) return false
        return text.contains("正在访问剪贴板") ||
            text.contains("访问剪贴板") ||
            text.contains("pasted from your clipboard") ||
            (text.contains("剪迹") && (text.contains("剪贴板") || text.contains("clipboard")))
    }

    /** “已复制 / 复制成功 / 内容已复制 / Copied”等提示文字。限制长度，避免把整页正文误判成提示。 */
    private fun looksLikeCopiedMessage(raw: String): Boolean {
        val text = raw.trim().lowercase()
        if (text.isEmpty() || text.length > 100) return false
        return COPIED_HINTS.any { text.contains(it) } && PASTE_HINTS.none { text.contains(it) }
    }

    private fun onWindowStateChanged(event: AccessibilityEvent, pkg: String) {
        val now = SystemClock.uptimeMillis()
        if (pkg == SYSTEMUI || pkg == "android") {
            if (pkg == SYSTEMUI && isClipboardPreview(event)) {
                requestCapture(T_SYSTEM_PREVIEW, source = currentApp)
            } else if (isOverlayAfterAppClick(event, now)) {
                // MagicOS 等系统的剪贴板预览浮层不是 FrameLayout + 内容文字，只表现为 systemui/android 的小窗口；
                // 只要它紧跟普通应用内的一次点击（≤900ms），就当作可能的复制浮层去读取。
                requestCapture(T_SYSTEM_OVERLAY, source = lastAppClickPkg ?: currentApp)
            }
            return
        }
        if (isInputMethod(pkg) || !isLaunchable(pkg)) return

        // 有些应用（例如微信里的小程序）复制后不弹系统剪贴板预览，而是在自己的窗口里显示“已复制/内容已复制”。
        val message = event.text.joinToString(" ") + " " + (event.contentDescription?.toString() ?: "")
        if (looksLikeCopiedMessage(message)) {
            requestCapture(T_COPIED_TOAST, source = pkg)
        }

        val left = currentApp
        if (pkg != left) {
            currentApp = pkg
            if (!left.isNullOrBlank()) {
                // 切换应用时补读一次：有些复制动作没有产生任何可识别的事件。
                requestCapture(T_APP_SWITCH, source = left, passive = true)
            }
        }
    }

    private fun onWindowsChanged(event: AccessibilityEvent) {
        if (event.windowChanges and AccessibilityEvent.WINDOWS_CHANGE_ADDED != 0 && clipboardWindowShowing()) {
            requestCapture(T_SYSTEM_PREVIEW, source = currentApp)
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
                requestCapture(T_SELECTION_END, source = if (pkg == SYSTEMUI) currentApp else pkg)
            }
        }
    }

    // ---------------- 事件识别辅助 ----------------

    private fun eventSummary(event: AccessibilityEvent, pkg: String): String {
        val type = AccessibilityEvent.eventTypeToString(event.eventType).removePrefix("TYPE_")
        val cls = event.className?.toString()?.substringAfterLast('.') ?: "-"
        val desc = if (event.contentDescription != null) " desc=1" else ""
        val base = "$type pkg=${if (pkg == SYSTEMUI) "systemui" else pkg} cls=$cls text=${event.text.size}$desc"
        // 只对点击/通知/播报事件附带少量界面文字（≤30 字），用于排查复制按钮或“已复制”提示的文案；
        // 绝不记录 WINDOW_STATE_CHANGED 的文字（可能是剪贴板预览里的正文）。
        val raw = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED,
            AccessibilityEvent.TYPE_ANNOUNCEMENT,
            -> (event.text.joinToString(" ") + " " + (event.contentDescription?.toString() ?: ""))
                .trim()
                .replace(Regex("\\s+"), " ")
                .take(30)
            else -> ""
        }
        return if (raw.isEmpty()) base else "$base raw=\"$raw\""
    }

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
        if (sb.length > 80 || visited[0]++ > 20) return
        node.text?.let { sb.append(it).append(' ') }
        node.contentDescription?.let { sb.append(it).append(' ') }
        if (depth >= 3) return
        for (i in 0 until minOf(node.childCount, 8)) {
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

    private fun isOverlayAfterAppClick(event: AccessibilityEvent, now: Long): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return false
        if (now - lastAppClickAt !in 0L..900L) return false
        val cls = event.className?.toString()?.substringAfterLast('.') ?: return false
        if (cls != "FrameLayout" && cls != "RelativeLayout" && cls != "LinearLayout") return false
        val parts = event.text.size + if (event.contentDescription != null) 1 else 0
        return parts <= 2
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

    // ---------------- 复制信号队列与焦点探针 ----------------

    private fun isPassive(trigger: String): Boolean =
        trigger == T_APP_SWITCH || trigger == T_UNLOCK || trigger == T_SERVICE_START

    private fun isStrong(trigger: String): Boolean = trigger == T_CLICK_COPY

    private fun isWeak(trigger: String): Boolean =
        trigger == T_RECENT_TAP || trigger == T_SELECTION_END || trigger == T_LONG_CLICK || trigger == T_SYSTEM_OVERLAY

    private fun isSupplementary(trigger: String): Boolean =
        trigger == T_SYSTEM_PREVIEW || trigger == T_COPIED_TOAST

    private fun triggerDelayMs(trigger: String): Long = when (trigger) {
        // 连续点击时，马上开始探测；第一次读到旧内容会由探针内的短间隔轮询继续重试。
        T_CLICK_COPY -> 0L
        T_SYSTEM_PREVIEW -> 0L
        T_COPIED_TOAST -> 0L
        T_SELECTION_END -> 10L
        T_RECENT_TAP -> 0L
        T_SYSTEM_OVERLAY -> 0L
        T_LONG_CLICK -> 20L
        T_APP_SWITCH -> 450L
        T_UNLOCK -> 550L
        T_SERVICE_START -> 450L
        else -> 0L
    }

    /**
     * 记录一次复制信号。
     *
     * 连续点击复制时，每一次点击都是一个独立信号，按到达顺序排队、逐个读取，不会再合并成“最新一条”。
     * 只有同一次复制产生的辅助信号（例如点击后紧跟的系统剪贴板预览）才会被并掉，
     * 避免同一次复制占用两次探针、拖慢后面的点击。
     *
     * @param source 内容是在哪个应用里复制的，只用于显示“来源”。
     */
    private fun requestCapture(trigger: String, source: String?, passive: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        val passiveTrigger = passive || isPassive(trigger)

        if (passiveTrigger) {
            if (trigger == T_APP_SWITCH || trigger == T_UNLOCK || trigger == T_SERVICE_START) {
                if (now - lastPassiveAt < PASSIVE_GAP_MS) return
                lastPassiveAt = now
            }
            // 有明确的复制信号正在读或排队时，不再用补漏信号插队。
            if (activeHint?.passive == false || hintQueue.any { !it.passive }) return
            val last = lastAcceptedHint
            if (last != null && !last.passive && now - last.createdAt < 600L) return
        } else {
            lastExplicitAt = now
            if (isDuplicateExplicitSignal(trigger, now)) {
                if (BuildConfig.DEBUG) Log.d(TAG, "hint ignore $trigger (duplicate)")
                CaptureDiag.add("信号", "忽略 $trigger（同一次复制）")
                return
            }
            // 明确的复制信号优先：丢掉还没执行的补漏信号，避免拖慢当前读取。
            if (hintQueue.any { it.passive }) hintQueue.removeAll { it.passive }
        }

        val hint = CaptureHint(
            trigger = trigger,
            source = source,
            createdAt = now,
            dueAt = now + triggerDelayMs(trigger),
            passive = passiveTrigger,
        )
        hintQueue.addLast(hint)
        lastAcceptedHint = hint
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "hint enqueue $trigger q=${hintQueue.size} active=${activeHint?.trigger}")
        }
        CaptureDiag.add("信号", "入队 $trigger src=${source ?: "-"} q=${hintQueue.size}")
        pumpQueue()
    }

    /** 只合并“同一次复制”的重复信号；两次真实的复制点击永远不会被合并。 */
    private fun isDuplicateExplicitSignal(trigger: String, now: Long): Boolean {
        val last = lastAcceptedHint ?: return false
        // 补漏信号（切应用/解锁等）只读一次、可能读到旧内容，绝不能反过来压制真正的复制信号。
        if (last.passive) return false
        val age = now - last.createdAt
        if (age < 0L || age > 600L) return false
        return when {
            isSupplementary(trigger) -> when {
                // 预览/提示紧跟“复制”点击时，是同一次复制，点击探针会读到最新内容。
                isStrong(last.trigger) -> age <= SUPPRESS_SUPP_AFTER_EXPLICIT_MS
                // 两条预览/提示挨得很近时合并。
                isSupplementary(last.trigger) -> age < COALESCE_SUPP_MS
                // 弱信号（长按后点击、补漏点击）可能读到旧内容，不能压制之后真正出现的系统预览/“已复制”提示。
                else -> false
            }

            isWeak(trigger) -> isWeak(last.trigger) && age < COALESCE_WEAK_MS
            isStrong(trigger) -> isStrong(last.trigger) && age < COALESCE_STRONG_MS
            else -> false
        }
    }

    private fun pumpQueue() {
        pumpRun?.let { main.removeCallbacks(it) }
        pumpRun = null
        if (!active || workerRunning) return

        val next = hintQueue.firstOrNull() ?: return
        val wait = next.dueAt - SystemClock.uptimeMillis()
        if (wait > 0L) {
            val runnable = Runnable {
                pumpRun = null
                pumpQueue()
            }
            pumpRun = runnable
            main.postDelayed(runnable, wait)
            return
        }

        hintQueue.removeFirst()
        workerRunning = true
        activeHint = next
        performCapture(next) {
            activeHint = null
            workerRunning = false
            if (active) pumpQueue()
        }
    }

    private fun performCapture(hint: CaptureHint, onDone: () -> Unit) {
        // 本应用正好在前台时可以直接读；读不到说明当前没有焦点，再启用 1 像素探针。
        lastOwnClipboardReadAt = SystemClock.uptimeMillis()
        val direct = ClipboardAccess.capture(this, hint.source)
        if (direct != ClipboardAccess.Outcome.NOT_READABLE) {
            if (BuildConfig.DEBUG) Log.d(TAG, "capture ${hint.trigger} direct -> $direct")
            CaptureDiag.add("读取", "${hint.trigger} 直接 -> $direct")
            if (direct == ClipboardAccess.Outcome.STORED) showPlusOne()
            main.post(onDone)
            return
        }
        startProbe(hint, onDone)
    }

    // ---------------- 1 像素焦点探针 ----------------

    private fun startProbe(hint: CaptureHint, onDone: () -> Unit) {
        val view = ProbeView(hint, onDone)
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
            if (BuildConfig.DEBUG) Log.d(TAG, "probe ${hint.trigger} addView failed")
            main.post(onDone)
            return
        }
        // 有的系统上焦点回调来得晚或不来，而剪贴板放行看的是系统认定的焦点：补几次主动尝试。
        // 轮询间隔尽量短，连续点击时才能在下一份内容覆盖剪贴板之前把上一份读走。
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll35", last = false) }, 35)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll80", last = false) }, 80)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll150", last = false) }, 150)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("poll250", last = false) }, 250)
        main.postDelayed({ if (probe === view && !view.done) view.attempt("timeout", last = true) }, 380)
    }

    private inner class ProbeView(
        private val hint: CaptureHint,
        private val onDone: () -> Unit,
    ) : View(this@ClipWatcherService) {

        var done = false
        private var finished = false

        fun attempt(stage: String, last: Boolean) {
            if (done) return
            lastOwnClipboardReadAt = SystemClock.uptimeMillis()
            val outcome = ClipboardAccess.capture(this@ClipWatcherService, hint.source)
            if (BuildConfig.DEBUG) Log.d(TAG, "probe ${hint.trigger} $stage -> $outcome")
            CaptureDiag.add("探针", "${hint.trigger} $stage -> $outcome")
            if (outcome == ClipboardAccess.Outcome.STORED) showPlusOne()
            when (outcome) {
                ClipboardAccess.Outcome.NOT_READABLE -> if (last) finish()
                ClipboardAccess.Outcome.NO_CHANGE -> {
                    // 剪贴板还是旧内容：
                    // - 补漏信号、系统预览/“已复制”提示（剪贴板此时已写完，读到旧内容说明是重复信号），
                    //   或队列里还有下一次点击 → 立即结束，让后续点击尽快读取；
                    // - 队列已空且是明确的点击信号 → 等到超时，给写入较慢的应用留时间。
                    if (last || hint.passive || isSupplementary(hint.trigger) || hintQueue.isNotEmpty()) finish()
                }
                else -> finish()
            }
        }

        fun finish() {
            if (done) return
            done = true
            // 不能在自己的焦点回调里当场移除窗口，否则系统处理焦点变化时可能崩溃。
            main.post {
                if (probe === this) removeProbe()
                if (!finished) {
                    finished = true
                    onDone()
                }
            }
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus || done) return
            attempt("focus", last = false)
        }
    }

    private fun removeProbe() {
        val view = probe ?: return
        probe = null
        runCatching { wm.removeViewImmediate(view) }
    }

    // ---------------- 复制成功 "+1" 悬浮动效 ----------------

    /**
     * 复制检测成功读取到新内容后，在屏幕右侧短暂显示一个 "+1" 悬浮动效。
     * 使用无障碍服务的 TYPE_ACCESSIBILITY_OVERLAY，不需要额外悬浮窗权限，也不抢焦点、不拦截触摸。
     */
    private fun showPlusOne() {
        if (!active) return
        val density = resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density + 0.5f).toInt()

        // 先清空引用再取消旧动画，避免取消回调把窗口移除。
        val oldAnimator = plusOneAnimator
        plusOneAnimator = null
        oldAnimator?.cancel()

        var view = plusOneView
        if (view == null) {
            val pill = TextView(this).apply {
                text = "+1"
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(24f).toFloat()
                    setColor(0xF21F5A49.toInt())
                }
                elevation = dp(6f).toFloat()
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                x = dp(12f)
                y = dp(96f)
                windowAnimations = 0
            }
            val added = runCatching { wm.addView(pill, lp) }.isSuccess
            if (!added) {
                CaptureDiag.add("动效", "+1 悬浮窗添加失败")
                return
            }
            plusOneView = pill
            view = pill
        }

        val target = view
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200L
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                val alpha = when {
                    t < 0.15f -> t / 0.15f
                    t > 0.78f -> (1f - (t - 0.78f) / 0.22f).coerceIn(0f, 1f)
                    else -> 1f
                }
                val out = ((t - 0.15f) / 0.85f).coerceIn(0f, 1f)
                val enter = (t / 0.15f).coerceIn(0f, 1f)
                val scale = if (t < 0.15f) 0.75f + 0.33f * enter else 1.08f - 0.08f * out
                target.alpha = alpha
                target.translationX = dp(16f) * (1f - enter)
                target.translationY = dp(10f) - dp(54f) * out
                target.scaleX = scale
                target.scaleY = scale
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (plusOneAnimator === animation) {
                        plusOneAnimator = null
                        val current = plusOneView
                        plusOneView = null
                        if (current != null) runCatching { wm.removeViewImmediate(current) }
                    }
                }
            })
        }
        plusOneAnimator = animator
        animator.start()
        CaptureDiag.add("动效", "显示 +1")
    }

    private fun removePlusOne() {
        val old = plusOneAnimator
        plusOneAnimator = null
        old?.cancel()
        val current = plusOneView
        plusOneView = null
        if (current != null) runCatching { wm.removeViewImmediate(current) }
    }
}
