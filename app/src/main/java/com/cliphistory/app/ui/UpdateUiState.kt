package com.cliphistory.app.ui

import com.cliphistory.app.update.UpdateInfo
import java.io.File

enum class UpdatePhase {
    IDLE,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY,
    ERROR,
}

data class UpdateUiState(
    val visible: Boolean = false,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val info: UpdateInfo? = null,
    val progress: Float = 0f,
    val message: String? = null,
    val file: File? = null,
    val manual: Boolean = false,
)
