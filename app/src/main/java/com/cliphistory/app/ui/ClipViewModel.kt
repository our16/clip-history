package com.cliphistory.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.cliphistory.app.capture.AccessibilityUtil
import com.cliphistory.app.capture.ClipboardAccess
import com.cliphistory.app.data.ClipEntry
import com.cliphistory.app.data.ClipRepository
import kotlinx.coroutines.flow.StateFlow

class ClipViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application

    val clips: StateFlow<List<ClipEntry>> = ClipRepository.clips

    var query by mutableStateOf("")
    var selecting by mutableStateOf(false)
        private set
    var selectedIds by mutableStateOf<List<Long>>(emptyList())
        private set
    var accessibilityEnabled by mutableStateOf(false)
        private set

    fun onResume() {
        accessibilityEnabled = AccessibilityUtil.isWatcherEnabled(app)
        ClipRepository.purgeExpired(app)
    }

    fun housekeeping() {
        ClipRepository.purgeExpired(app)
    }

    /** 在界面重新获得焦点时读取当前剪贴板（也包括未开启无障碍时，打开应用补记一条）。 */
    fun captureCurrentClipboard(): ClipboardAccess.Outcome = ClipboardAccess.capture(app, null)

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
}
