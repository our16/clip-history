package com.cliphistory.app.ui

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cliphistory.app.BuildConfig
import com.cliphistory.app.capture.AccessibilityUtil
import com.cliphistory.app.capture.CaptureState
import com.cliphistory.app.capture.ClipboardAccess
import com.cliphistory.app.data.ClipEntry
import com.cliphistory.app.data.ClipRepository
import com.cliphistory.app.update.UpdateInstaller
import com.cliphistory.app.update.UpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class ClipViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application

    val clips: StateFlow<List<ClipEntry>> = ClipRepository.clips

    var query by mutableStateOf("")
    var selecting by mutableStateOf(false)
        private set
    var selectedIds by mutableStateOf<List<Long>>(emptyList())
        private set

    /** 复制检测的真实状态：未授权 / 已授权且服务运行中 / 系统显示已授权但服务未连上。 */
    var captureState by mutableStateOf(CaptureState.OFF)
        private set
    private var stateCheckJob: Job? = null

    // ---------------- 检查更新 ----------------

    private val updatePrefs = app.getSharedPreferences("update_check", Context.MODE_PRIVATE)
    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()
    private val _updateMessage = MutableStateFlow<String?>(null)
    val updateMessage: StateFlow<String?> = _updateMessage.asStateFlow()
    private var updateJob: Job? = null

    fun onResume() {
        refreshCaptureState()
        ClipRepository.purgeExpired(app)
        // 无障碍服务可能比 Activity 稍晚被系统拉起，做两次延迟复查，避免误报“未运行”。
        stateCheckJob?.cancel()
        stateCheckJob = viewModelScope.launch {
            delay(450)
            refreshCaptureState()
            if (captureState == CaptureState.STALE) {
                delay(1300)
                refreshCaptureState()
            }
        }
    }

    fun refreshCaptureState() {
        captureState = AccessibilityUtil.captureState(app)
    }

    fun housekeeping() {
        ClipRepository.purgeExpired(app)
        refreshCaptureState()
    }

    /** 在界面重新获得焦点时读取当前剪贴板（也包括未开启无障碍时，打开应用补记一条）。 */
    fun captureCurrentClipboard(): ClipboardAccess.Outcome = ClipboardAccess.capture(app, null)

    /** 每次打开应用最多自动检查一次更新（24 小时内不重复联网）；无更新或失败时不打扰。 */
    fun autoCheckForUpdates() {
        val now = System.currentTimeMillis()
        val last = updatePrefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        if (now - last < AUTO_CHECK_INTERVAL_MS) return
        if (_updateState.value.visible) return
        checkForUpdatesInternal(manual = false)
    }

    /** 手动“检查更新”：无论结果如何都会给出提示。 */
    fun checkForUpdates() {
        checkForUpdatesInternal(manual = true)
    }

    private fun checkForUpdatesInternal(manual: Boolean) {
        if (updateJob?.isActive == true) {
            if (manual) _updateMessage.value = "正在检查或下载更新，请稍候"
            return
        }
        updatePrefs.edit().putLong(KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()).apply()
        updateJob = viewModelScope.launch {
            UpdateRepository.fetchLatest()
                .onSuccess { info ->
                    if (info.versionCode > BuildConfig.VERSION_CODE.toLong()) {
                        if (info.minSdk > Build.VERSION.SDK_INT) {
                            if (manual) {
                                _updateMessage.value = "发现 v${info.versionName}，但需要 Android API ${info.minSdk} 及以上"
                            }
                        } else {
                            _updateState.value = UpdateUiState(
                                visible = true,
                                phase = UpdatePhase.AVAILABLE,
                                info = info,
                                manual = manual,
                            )
                        }
                    } else if (manual) {
                        _updateMessage.value = "已是最新版本（v${BuildConfig.VERSION_NAME}）"
                    }
                }
                .onFailure { e ->
                    if (manual) _updateMessage.value = "检查更新失败：${e.message ?: "网络不可用"}"
                }
        }
    }

    fun consumeUpdateMessage() {
        _updateMessage.value = null
    }

    /** 开始下载；会依次尝试索引里的镜像地址，并校验大小与 SHA-256。 */
    fun downloadUpdate() {
        val current = _updateState.value
        val info = current.info ?: return
        updateJob?.cancel()
        _updateState.value = current.copy(
            phase = UpdatePhase.DOWNLOADING,
            progress = 0f,
            message = null,
            file = null,
        )
        updateJob = viewModelScope.launch {
            val dir = File(app.cacheDir, "updates")
            UpdateRepository.download(info, dir) { progress ->
                val snapshot = _updateState.value
                if (snapshot.phase == UpdatePhase.DOWNLOADING) {
                    _updateState.value = snapshot.copy(progress = progress.coerceIn(0f, 1f))
                }
            }.onSuccess { file ->
                _updateState.value = _updateState.value.copy(phase = UpdatePhase.VERIFYING)
                val valid = UpdateRepository.validateApk(app, file, info)
                if (valid) {
                    _updateState.value = _updateState.value.copy(
                        phase = UpdatePhase.READY,
                        progress = 1f,
                        file = file,
                        message = null,
                    )
                } else {
                    file.delete()
                    _updateState.value = _updateState.value.copy(
                        phase = UpdatePhase.ERROR,
                        progress = 0f,
                        file = null,
                        message = "安装包校验失败（包名或版本不符），请重试",
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) return@onFailure
                _updateState.value = _updateState.value.copy(
                    phase = UpdatePhase.ERROR,
                    progress = 0f,
                    file = null,
                    message = "下载失败：${e.message ?: "请检查网络"}",
                )
            }
        }
    }

    fun cancelDownload() {
        updateJob?.cancel()
        updateJob = null
        val snapshot = _updateState.value
        if (snapshot.phase == UpdatePhase.DOWNLOADING || snapshot.phase == UpdatePhase.VERIFYING) {
            _updateState.value = snapshot.copy(
                phase = UpdatePhase.AVAILABLE,
                progress = 0f,
                file = null,
                message = null,
            )
        }
    }

    fun dismissUpdate() {
        val snapshot = _updateState.value
        if (snapshot.phase == UpdatePhase.DOWNLOADING || snapshot.phase == UpdatePhase.VERIFYING) return
        _updateState.value = UpdateUiState()
    }

    /** 调起系统安装器；需要 Activity Context 才能打开“安装未知应用”设置页。 */
    fun installUpdate(context: Context) {
        val file = _updateState.value.file ?: return
        val launched = UpdateInstaller.install(context, file)
        if (!launched) {
            _updateMessage.value = "请在系统设置中允许“剪迹”安装未知应用，返回后再点“安装”"
        }
    }

    // ---------------- 多选与合并 ----------------

    fun startSelection(initialId: Long? = null) {
        selecting = true
        selectedIds = if (initialId != null) listOf(initialId) else emptyList()
    }

    fun toggleSelection(id: Long) {
        if (!selecting) selecting = true
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    /** 全选当前可见结果；顺序为复制时间从早到晚，和默认合并顺序一致。 */
    fun toggleSelectAll(visible: List<ClipEntry>) {
        val chronological = visible.sortedWith(compareBy<ClipEntry> { it.createdAt }.thenBy { it.id }).map { it.id }
        selectedIds = if (chronological.isNotEmpty() && selectedIds.toSet() == chronological.toSet()) {
            emptyList()
        } else {
            chronological
        }
    }

    fun pruneSelection(existing: List<ClipEntry>) {
        if (selectedIds.isEmpty()) return
        val valid = existing.map { it.id }.toSet()
        val pruned = selectedIds.filter { it in valid }
        if (pruned.size != selectedIds.size) selectedIds = pruned
    }

    fun deleteSelected() {
        val ids = selectedIds.toSet()
        ClipRepository.delete(app, ids)
        exitSelection()
    }

    fun clearAll() {
        ClipRepository.clear(app)
        exitSelection()
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptyList()
    }

    fun copyText(text: String, merged: Boolean): Boolean = ClipboardAccess.copyInternal(app, text, merged)

    private companion object {
        const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val KEY_LAST_UPDATE_CHECK = "last_check"
    }
}
