package com.cliphistory.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliphistory.app.BuildConfig
import com.cliphistory.app.R
import com.cliphistory.app.capture.AccessibilityUtil
import com.cliphistory.app.capture.CaptureDiag
import com.cliphistory.app.capture.CaptureState
import com.cliphistory.app.capture.ClipboardAccess
import com.cliphistory.app.capture.DiagEntry
import com.cliphistory.app.data.ClipEntry
import com.cliphistory.app.util.AppLabels
import com.cliphistory.app.util.DayGroups
import com.cliphistory.app.util.TextMerge
import com.cliphistory.app.util.TimeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryApp(vm: ClipViewModel) {
    val context = LocalContext.current
    val clips by vm.clips.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    val updateMessage by vm.updateMessage.collectAsStateWithLifecycle()
    val diagEntries by CaptureDiag.entries.collectAsStateWithLifecycle()
    val filtered = remember(clips, vm.query) { TextMerge.filterClips(clips, vm.query) }
    val labels = remember { AppLabels(context.applicationContext) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showDiagDialog by remember { mutableStateOf(false) }
    var mergeSheetOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val dayGroups = remember(filtered, now) { DayGroups.group(filtered, now) }

    BackHandler(enabled = vm.selecting) { vm.exitSelection() }
    LaunchedEffect(clips) {
        if (clips.isEmpty()) vm.exitSelection() else vm.pruneSelection(clips)
    }
    LaunchedEffect(notice) {
        val current = notice
        if (current != null) {
            delay(4500)
            if (notice == current) notice = null
        }
    }
    LaunchedEffect(Unit) {
        vm.autoCheckForUpdates()
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
            vm.housekeeping()
        }
    }

    fun message(text: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }

    LaunchedEffect(updateMessage) {
        val text = updateMessage ?: return@LaunchedEffect
        message(text)
        vm.consumeUpdateMessage()
    }

    fun syncNow() {
        when (vm.captureCurrentClipboard()) {
            ClipboardAccess.Outcome.STORED -> message("已读取当前剪贴板")
            ClipboardAccess.Outcome.NO_CHANGE, ClipboardAccess.Outcome.OWN_WRITE -> message("没有新的复制内容")
            ClipboardAccess.Outcome.EMPTY -> message("剪贴板里没有文字")
            ClipboardAccess.Outcome.NOT_TEXT -> message("当前剪贴板不是文字")
            ClipboardAccess.Outcome.SENSITIVE -> message("已跳过标记为敏感的内容")
            ClipboardAccess.Outcome.TOO_LONG -> message("内容过长，未记录")
            ClipboardAccess.Outcome.NOT_READABLE -> message("暂时无法读取剪贴板，请再试一次")
        }
    }

    fun copyOne(entry: ClipEntry) {
        if (!TextMerge.clipboardSizeOk(entry.text)) {
            message("这条内容过大，无法写入剪贴板")
            return
        }
        if (vm.copyText(entry.text, merged = false)) {
            notice = "已复制到剪贴板，未新增历史记录"
        } else {
            message("复制失败，请重试")
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (vm.selecting) {
                SelectionTopBar(
                    count = vm.selectedIds.size,
                    hasItems = filtered.isNotEmpty(),
                    allSelected = filtered.isNotEmpty() && vm.selectedIds.toSet() == filtered.map { it.id }.toSet(),
                    onClose = { vm.exitSelection() },
                    onToggleAll = { vm.toggleSelectAll(filtered) },
                )
            } else {
                MainTopBar(
                    menuOpen = menuOpen,
                    hasClips = clips.isNotEmpty(),
                    onMenuOpen = { menuOpen = true },
                    onMenuDismiss = { menuOpen = false },
                    onStartSelection = {
                        menuOpen = false
                        vm.query = ""
                        vm.startSelection()
                    },
                    onClearAll = {
                        menuOpen = false
                        showClearDialog = true
                    },
                    onCheckUpdate = {
                        menuOpen = false
                        vm.checkForUpdates()
                    },
                    onDiagnostics = {
                        menuOpen = false
                        showDiagDialog = true
                    },
                    onHelp = {
                        menuOpen = false
                        showHelpDialog = true
                    },
                )
            }
        },
        bottomBar = {
            if (vm.selecting) {
                SelectionBottomBar(
                    selectedCount = vm.selectedIds.size,
                    onDelete = {
                        val count = vm.selectedIds.size
                        vm.deleteSelected()
                        message("已删除 $count 条记录")
                    },
                    onMerge = { mergeSheetOpen = true },
                )
            }
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
        ) {
            if (!vm.selecting) {
                val currentNotice = notice
                if (currentNotice != null) {
                    NoticeBanner(
                        text = currentNotice,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
                    )
                }
                StatusCard(
                    state = vm.captureState,
                    count = clips.size,
                    onEnable = { AccessibilityUtil.openAccessibilitySettings(context) },
                    onHelp = { showHelpDialog = true },
                    onSync = { syncNow() },
                )
                if (clips.isNotEmpty() || vm.query.isNotBlank()) {
                    SearchField(query = vm.query, onQueryChange = { vm.query = it })
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    clips.isEmpty() && vm.query.isBlank() -> {
                        EmptyHistory(
                            state = vm.captureState,
                            onEnable = { AccessibilityUtil.openAccessibilitySettings(context) },
                        )
                    }
                    filtered.isEmpty() -> {
                        EmptySearch(query = vm.query, onClear = { vm.query = "" })
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ListHeader(query = vm.query, count = filtered.size, total = clips.size)
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                dayGroups.forEach { group ->
                                    stickyHeader(key = "day-${group.date}") {
                                        DayHeader(
                                            label = group.label,
                                            count = group.clips.size,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(MaterialTheme.colorScheme.background)
                                                .padding(top = 6.dp, bottom = 4.dp),
                                        )
                                    }
                                    items(group.clips, key = { it.id }) { entry ->
                                        ClipCard(
                                            entry = entry,
                                            now = now,
                                            selectionMode = vm.selecting,
                                            selectedOrder = vm.selectedIds.indexOf(entry.id)
                                                .takeIf { it >= 0 }?.plus(1),
                                            sourceLabel = labels.label(entry.sourcePackage),
                                            onClick = {
                                                if (vm.selecting) {
                                                    vm.toggleSelection(entry.id)
                                                } else {
                                                    copyOne(entry)
                                                }
                                            },
                                            onLongClick = {
                                                if (vm.selecting) vm.toggleSelection(entry.id) else vm.startSelection(entry.id)
                                            },
                                            onCopy = { copyOne(entry) },
                                        )
                                    }
                                }
                                item(key = "footer-note") { FooterNote() }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清空全部历史？", fontWeight = FontWeight.SemiBold) },
            text = { Text("将删除本机保存的全部 ${clips.size} 条复制记录，此操作无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        vm.clearAll()
                        message("已清空全部记录")
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
        )
    }

    if (showHelpDialog) {
        HelpDialog(onDismiss = { showHelpDialog = false })
    }

    if (showDiagDialog) {
        DiagDialog(
            entries = diagEntries,
            state = vm.captureState,
            onDismiss = { showDiagDialog = false },
            onClear = { CaptureDiag.clear() },
            onCopy = {
                val header = "剪迹 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) 诊断\n" +
                    "系统授权=${if (vm.captureState == CaptureState.OFF) "未开启" else "已开启"}，" +
                    "服务运行=${if (vm.captureState == CaptureState.ON) "是" else "否"}\n"
                if (vm.copyText(header + CaptureDiag.snapshotText(), merged = true)) {
                    Toast.makeText(context, "诊断信息已复制到剪贴板，可粘贴发送", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    if (mergeSheetOpen) {
        MergeSheet(
            entries = vm.selectedIds.mapNotNull { id -> clips.firstOrNull { it.id == id } },
            onDismiss = { mergeSheetOpen = false },
            onConfirm = { mergedText, count ->
                if (!TextMerge.clipboardSizeOk(mergedText)) {
                    message("合并后内容过大，请减少选择的条目")
                } else if (vm.copyText(mergedText, merged = true)) {
                    mergeSheetOpen = false
                    vm.exitSelection()
                    notice = "已合并复制 $count 条，未写入历史列表"
                } else {
                    message("复制失败：内容过大或系统拒绝写入")
                }
            },
        )
    }

    if (updateState.visible) {
        UpdateDialog(
            state = updateState,
            onDismiss = { vm.dismissUpdate() },
            onDownload = { vm.downloadUpdate() },
            onCancelDownload = { vm.cancelDownload() },
            onInstall = { vm.installUpdate(context) },
        )
    }
}

@Composable
private fun NoticeBanner(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    menuOpen: Boolean,
    hasClips: Boolean,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onStartSelection: () -> Unit,
    onClearAll: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDiagnostics: () -> Unit,
    onHelp: () -> Unit,
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    text = "剪贴板历史",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "仅保存在本机 · 保留 3 天",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        },
        actions = {
            if (hasClips) {
                IconButton(onClick = onStartSelection) {
                    Icon(painterResource(R.drawable.ic_select_all), contentDescription = "批量选择")
                }
            }
            Box {
                IconButton(onClick = onMenuOpen) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = onMenuDismiss) {
                    DropdownMenuItem(
                        text = { Text("检查更新") },
                        onClick = onCheckUpdate,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_refresh), contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text("复制检测诊断") },
                        onClick = onDiagnostics,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_shield), contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text("使用说明") },
                        onClick = onHelp,
                        leadingIcon = { Icon(painterResource(R.drawable.ic_info), contentDescription = null) },
                    )
                    if (hasClips) {
                        DropdownMenuItem(
                            text = { Text("清空全部记录") },
                            onClick = onClearAll,
                            leadingIcon = { Icon(painterResource(R.drawable.ic_delete_sweep), contentDescription = null) },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    hasItems: Boolean,
    allSelected: Boolean,
    onClose: () -> Unit,
    onToggleAll: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = if (count == 0) "选择条目" else "已选 $count 条",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "退出选择")
            }
        },
        actions = {
            if (hasItems) {
                TextButton(onClick = onToggleAll) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
private fun SelectionBottomBar(
    selectedCount: Int,
    onDelete: () -> Unit,
    onMerge: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 3.dp,
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (selectedCount == 0) {
                Text(
                    text = "点击条目，选择要合并复制的内容",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDelete,
                    enabled = selectedCount > 0,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.height(50.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("删除")
                }
                Button(
                    onClick = onMerge,
                    enabled = selectedCount > 0,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_merge), contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (selectedCount == 0) "合并复制" else "合并复制（$selectedCount）",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    state: CaptureState,
    count: Int,
    onEnable: () -> Unit,
    onHelp: () -> Unit,
    onSync: () -> Unit,
) {
    val enabled = state == CaptureState.ON
    val stale = state == CaptureState.STALE
    val container = if (enabled) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = container,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                enabled -> MaterialTheme.colorScheme.primary
                                stale -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(
                            when {
                                enabled -> R.drawable.ic_check_circle
                                stale -> R.drawable.ic_info
                                else -> R.drawable.ic_shield
                            }
                        ),
                        contentDescription = null,
                        tint = when {
                            enabled -> MaterialTheme.colorScheme.onPrimary
                            stale -> MaterialTheme.colorScheme.onErrorContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            enabled -> "复制检测已开启"
                            stale -> "复制检测未运行"
                            else -> "开启复制检测"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            enabled -> "在任意应用复制文字，会自动记录到这里"
                            stale -> "系统里已授权，但检测服务没有连上"
                            else -> "只差一步：允许无障碍服务识别复制动作"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                enabled -> {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "记录仅存本机 · 保留 3 天 · 已记录 $count 条",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onSync,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("同步", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                stale -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Android 可能在强行停止应用、从最近任务划掉、覆盖安装更新或系统清理后台后停用无障碍服务。" +
                            "请点“重新开启”，在系统设置里把「剪迹 · 复制检测」关闭再打开，并允许剪迹后台运行 / 自启动。",
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onEnable,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        ) { Text("重新开启") }
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = onHelp) { Text("如何保持开启？") }
                    }
                }

                else -> {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Android 10 起，普通应用不能在后台读取剪贴板。剪迹在检测到复制动作时，用一个 1 像素的透明窗口短暂取得焦点来读取内容；不读取屏幕上的其他信息，剪贴板内容不会上传。",
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onEnable,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        ) { Text("去开启") }
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = onHelp) { Text("如何开启？") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text("搜索复制内容") },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "清除搜索")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
private fun ListHeader(query: String, count: Int, total: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (query.isBlank()) "全部记录" else "搜索结果",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = if (query.isBlank()) "$count 条 · 按天分组" else "$count 条 / 共 $total 条",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DayHeader(label: String, count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$count 条",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipCard(
    entry: ClipEntry,
    now: Long,
    selectionMode: Boolean,
    selectedOrder: Int?,
    sourceLabel: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCopy: () -> Unit,
) {
    val selected = selectedOrder != null
    val shape = RoundedCornerShape(20.dp)
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val border = BorderStroke(
        width = if (selected) 1.5.dp else 1.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    )
    val preview = remember(entry.text) {
        if (entry.text.length > 4000) entry.text.take(4000) else entry.text
    }
    val meta = remember(entry.createdAt, sourceLabel, entry.text.length) {
        buildString {
            append(TimeText.clock(entry.createdAt))
            if (sourceLabel != null) {
                append(" · 来自 ")
                append(sourceLabel)
            }
            append(" · ")
            append(TimeText.charCountLabel(entry.text.length))
        }
    }

    Surface(
        shape = shape,
        color = container,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (selectionMode) {
                SelectionBadge(order = selectedOrder, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    RemainingBadge(text = TimeText.remaining(entry.createdAt, now))
                }
            }
            if (!selectionMode) {
                Spacer(Modifier.width(4.dp))
                FilledTonalIconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = "复制这条记录",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionBadge(order: Int?, modifier: Modifier = Modifier) {
    val selected = order != null
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                width = 1.5.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (order != null) {
            Text(
                text = order.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun RemainingBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun FooterNote() {
    Text(
        text = "复制 3 天后的记录会自动清除 · 数据仅保存在本机",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyHistory(state: CaptureState, onEnable: () -> Unit) {
    val enabled = state == CaptureState.ON
    val stale = state == CaptureState.STALE
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_clipboard),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "还没有复制记录",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    enabled -> "复制检测已经开启。去任意应用里复制一段文字，它会自动出现在这里。"
                    stale -> "系统里已授权，但检测服务没有连上。请重新开启无障碍服务，否则只能靠打开剪迹补记当前剪贴板。"
                    else -> "开启复制检测后，在任意应用里复制文字，会自动出现在这里。记录只在本机保留 3 天。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 22.sp,
            )
            if (!enabled) {
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onEnable,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                ) { Text(if (stale) "重新开启复制检测" else "去开启复制检测") }
            }
        }
    }
}

@Composable
private fun EmptySearch(query: String, onClear: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "没有找到匹配「$query」的记录",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "换个关键词试试，或清除搜索查看全部记录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onClear) { Text("清除搜索") }
        }
    }
}

@Composable
private fun DiagDialog(
    entries: List<DiagEntry>,
    state: CaptureState,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onCopy: () -> Unit,
) {
    val authText = if (state == CaptureState.OFF) "未开启" else "已开启"
    val serviceText = if (state == CaptureState.ON) "运行中" else "未运行"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("复制检测诊断", fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(
                    text = "系统授权：$authText · 服务状态：$serviceText",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "只记录事件类型、包名、触发信号和读取结果，不包含剪贴板正文；点击/提示类事件会附带至多 30 字的按钮或提示文案。请在目标应用里复现复制后立即回来查看，并把“复制诊断”的内容发给开发者定位。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp,
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp),
                    ) {
                        if (entries.isEmpty()) {
                            Text(
                                text = "暂无记录",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            entries.asReversed().take(120).forEach { entry ->
                                Text(
                                    text = "${entry.time} [${entry.tag}] ${entry.message}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp,
                                    ),
                                    color = when (entry.tag) {
                                        "信号" -> MaterialTheme.colorScheme.primary
                                        "服务" -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) { Text("清空") }
                TextButton(onClick = onCopy) { Text("复制诊断") }
            }
        },
    )
}

@Composable
private fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("使用说明", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                HelpSection(
                    title = "1. 开启复制检测",
                    body = "点「去开启」后，在系统的无障碍列表里找到「剪迹 · 复制检测」并打开开关。\n" +
                        "常见路径：设置 → 辅助功能 / 无障碍 → 已下载的应用 / 已安装的服务 → 剪迹。\n" +
                        "如果开关是灰色的：打开系统里「剪迹」的应用信息，点右上角 ⋮，选择「允许受限设置」后再试。",
                )
                HelpSection(
                    title = "2. 它怎样记录复制内容",
                    body = "从 Android 10 开始，后台应用不能直接读取剪贴板。剪迹用无障碍服务识别复制动作" +
                        "（点了复制按钮、出现系统剪贴板预览、「已复制」提示、选区消失等），然后弹出一个 1×1 像素的透明窗口，" +
                        "在它获得焦点的一瞬间读取剪贴板，随后立即移除。读取成功时会在屏幕右侧短暂显示 “+1” 悬浮动效" +
                        "（由无障碍服务绘制，不申请悬浮窗权限，不抢焦点、不拦截触摸）。\n" +
                        "服务不会保存屏幕上的其他文字，不记录按键，也不会上传任何数据。",
                )
                HelpSection(
                    title = "3. 批量选择与合并复制",
                    body = "点右上角的批量选择图标，或长按任意一条记录，即可进入多选。\n" +
                        "选好后点「合并复制」，可以调整合并顺序（默认按复制时间从早到晚）和分隔方式。\n" +
                        "合并结果只写入系统剪贴板，不会出现在历史列表里；单条点击复制同样不会新增记录。",
                )
                HelpSection(
                    title = "4. 保留时间与隐私",
                    body = "记录只保存在本机应用私有数据库里，复制满 3 天后自动删除，不参与系统备份与换机迁移。\n" +
                        "剪贴板历史不会上传。应用只申请联网权限用于检查更新和下载更新包（GitHub / 国内加速镜像），" +
                        "以及“安装未知应用”权限用于安装校验通过的更新包；不申请存储、悬浮窗或通知权限，清单里唯一的特殊能力是无障碍服务。",
                )
                HelpSection(
                    title = "5. 检查更新",
                    body = "右上角菜单 → 检查更新；另外每次安装/打开后最多每 24 小时自动检查一次，没有更新或断网时不会打扰。\n" +
                        "更新索引 index.json 与安装包托管在 GitHub；应用会查询 gh-proxy、ghfast、jsDelivr 三个国内加速镜像并取版本号最高的索引。" +
                        "下载完成后校验 SHA-256、包名与版本号，再调起系统安装器；首次安装更新需允许“安装未知应用”。\n" +
                        "更新检查只发送普通 HTTP 请求，不携带剪贴板历史或设备标识。",
                )
                HelpSection(
                    title = "6. 常见问题",
                    body = "· 复制后系统提示“剪迹已粘贴您剪贴板中的内容”：这是 Android 的剪贴板隐私提示，" +
                        "可在系统隐私设置里关闭「显示剪贴板访问权限」。\n" +
                        "· 部分银行类应用会因开启无障碍而拒绝运行：这是系统/银行应用的限制，可临时关闭剪迹的复制检测。\n" +
                        "· 如果后台记录偶尔中断：请允许剪迹自启动、关闭电池优化，并确认无障碍服务仍处于开启状态。\n" +
                        "· 没有开启复制检测时，打开剪迹也会读取一次当前剪贴板，补记刚刚复制的内容。\n" +
                        "· 连续快速点击复制时，每次点击都会单独读取；但如果两次点击间隔短于约 0.1 秒，仍可能因系统剪贴板已被覆盖而只保留较新的内容。",
                )
                HelpSection(
                    title = "7. 为什么退出后又要重新授权？",
                    body = "Android 不允许应用自己开启或重新开启无障碍服务，必须由用户在系统设置里手动确认。以下情况系统会停用剪迹的复制检测：" +
                        "在系统设置里“强行停止”剪迹、部分手机从最近任务划掉剪迹、覆盖安装或应用内更新、系统清理后台。\n" +
                        "保持开启的建议：系统设置 → 应用 → 剪迹 → 电池 → 选择“无限制”；在最近任务里锁定剪迹；" +
                        "小米 / OPPO / vivo / 荣耀等手机请在系统管家中允许剪迹自启动和后台运行；更新安装后重新打开一次「剪迹 · 复制检测」开关。\n" +
                        "只是按返回键或切到桌面通常不会关闭服务；剪迹顶部会显示服务是否真正在运行，若显示“复制检测未运行”请按上面步骤重新开启。",
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    text = "剪迹 ${BuildConfig.VERSION_NAME} · 剪贴板仅存本机 · 仅更新检查联网",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
    )
}

@Composable
private fun HelpSection(title: String, body: String) {
    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
