package com.cliphistory.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliphistory.app.BuildConfig
import java.util.Locale

/** 检查更新 / 下载 / 校验 / 安装的对话框。 */
@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
) {
    val info = state.info
    val dismissible = state.phase != UpdatePhase.DOWNLOADING && state.phase != UpdatePhase.VERIFYING
    val progress = state.progress.coerceIn(0f, 1f)

    AlertDialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        title = {
            Text(
                text = when (state.phase) {
                    UpdatePhase.AVAILABLE -> "发现新版本 v${info?.versionName.orEmpty()}"
                    UpdatePhase.DOWNLOADING -> "正在下载 v${info?.versionName.orEmpty()}"
                    UpdatePhase.VERIFYING -> "正在校验安装包"
                    UpdatePhase.READY -> "准备安装 v${info?.versionName.orEmpty()}"
                    UpdatePhase.ERROR -> "更新未完成"
                    UpdatePhase.IDLE -> "检查更新"
                },
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column {
                when (state.phase) {
                    UpdatePhase.AVAILABLE -> {
                        if (info != null) {
                            Text(
                                text = "当前版本 v${BuildConfig.VERSION_NAME} · 新版本 ${formatBytes(info.size)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (info.notes.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                info.notes.forEach { note ->
                                    Row(modifier = Modifier.padding(bottom = 4.dp)) {
                                        Text(
                                            text = "· ",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "更新包将从 GitHub Releases 或国内加速镜像下载，并校验 SHA-256、包名与版本号，然后交给系统安装器确认安装。",
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    UpdatePhase.DOWNLOADING -> {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "正在下载… ${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (info != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "共 ${formatBytes(info.size)} · 优先使用国内加速镜像",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    UpdatePhase.VERIFYING -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "正在校验 SHA-256、包名与版本号…",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    UpdatePhase.READY -> {
                        Text(
                            text = "新版本已下载并通过校验。点击“安装”后请在系统安装界面确认。\n" +
                                "如果系统提示不允许安装未知应用，请按引导开启“允许来自此来源的应用”，返回后再点“安装”。\n" +
                                "安装完成后，Android 可能会关闭无障碍服务；请重新打开剪迹，在设置里重新开启一次「剪迹 · 复制检测」。",
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        )
                    }

                    UpdatePhase.ERROR -> {
                        Text(
                            text = state.message ?: "下载或校验失败",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "请检查网络后重试；也可以从 GitHub Releases 手动下载最新安装包。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    UpdatePhase.IDLE -> Unit
                }
            }
        },
        confirmButton = {
            when (state.phase) {
                UpdatePhase.AVAILABLE -> TextButton(onClick = onDownload) { Text("立即更新") }
                UpdatePhase.DOWNLOADING -> TextButton(onClick = onCancelDownload) { Text("取消下载") }
                UpdatePhase.READY -> TextButton(onClick = onInstall) { Text("安装") }
                UpdatePhase.ERROR -> TextButton(onClick = onDownload) { Text("重试") }
                else -> Unit
            }
        },
        dismissButton = {
            if (dismissible) {
                TextButton(onClick = onDismiss) {
                    Text(if (state.phase == UpdatePhase.READY) "稍后" else "关闭")
                }
            }
        },
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "大小未知"
    bytes >= 1024L * 1024L -> String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
}
