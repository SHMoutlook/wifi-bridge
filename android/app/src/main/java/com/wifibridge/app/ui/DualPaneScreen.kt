package com.wifibridge.app.ui

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifibridge.app.AppStore
import com.wifibridge.app.PaneState
import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.data.PaneKind
import com.wifibridge.app.data.Side
import com.wifibridge.app.data.TransferState
import com.wifibridge.app.local.LocalFs

fun sizeText(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    else -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
}

fun speedText(bps: Long): String = when {
    bps <= 0 -> ""
    bps < 1024 * 1024 -> "%.0f KB/s".format(bps / 1024.0)
    else -> "%.1f MB/s".format(bps / 1024.0 / 1024.0)
}

@Composable
fun DualPaneScreen(
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    var menuTarget by remember { mutableStateOf<Pair<Side, FileEntry>?>(null) }
    var renameTarget by remember { mutableStateOf<Pair<Side, FileEntry>?>(null) }
    var renameText by remember { mutableStateOf("") }
    var newFolderSide by remember { mutableStateOf<Side?>(null) }
    var folderText by remember { mutableStateOf("") }
    var deleteSide by remember { mutableStateOf<Side?>(null) }

    LaunchedEffect(AppStore.toast) {
        AppStore.toast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            AppStore.toast = null
        }
    }

    // 返回键 / 侧滑返回：回退「当前操作的那一栏」
    // 该栏已到顶层时才转去另一栏，两栏都到顶层则交还系统（退出应用）
    val activeSide = AppStore.active
    val otherSide = if (activeSide == Side.LEFT) Side.RIGHT else Side.LEFT
    val canGoUpActive = AppStore.canGoUp(activeSide)
    val canGoUpOther = AppStore.canGoUp(otherSide)

    BackHandler(enabled = canGoUpActive || canGoUpOther) {
        if (canGoUpActive) {
            AppStore.up(activeSide)
        } else {
            AppStore.active = otherSide
            AppStore.up(otherSide)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            // 顶部状态栏
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = AppStore.remote?.deviceName ?: "本机文件",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = AppStore.remote?.let { "${it.host}:${it.port}" } ?: "未连接电脑",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (AppStore.remote != null) {
                    TextButton(onClick = onDisconnect) { Text("断开", fontSize = 12.sp) }
                }
                TextButton(onClick = { AppStore.apkPicker = true }) { Text("APK", fontSize = 12.sp) }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "设置", modifier = Modifier.size(20.dp))
                }
            }

            // 双栏主体
            Row(Modifier.weight(1f)) {
                FilePane(Side.LEFT, Modifier.weight(1f), onRequestMenu = { s, e -> menuTarget = s to e })
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline)
                )
                FilePane(Side.RIGHT, Modifier.weight(1f), onRequestMenu = { s, e -> menuTarget = s to e })
            }

            UpdateBar()
            TransferStrip()
            ActionBar(
                onCopy = { AppStore.copyToOther(AppStore.active) },
                onMove = { AppStore.moveToOther(AppStore.active) },
                onDelete = { deleteSide = AppStore.active },
                onNewFolder = { folderText = ""; newFolderSide = AppStore.active },
                onRefresh = { AppStore.refresh(Side.LEFT); AppStore.refresh(Side.RIGHT) },
                onSelectAll = { AppStore.selectAll(AppStore.active) },
            )
        }
    }

    // ---- 长按菜单 ----
    menuTarget?.let { (side, entry) ->
        AlertDialog(
            onDismissRequest = { menuTarget = null },
            title = { Text(entry.name, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    if (entry.isDir) {
                        MenuRow("进入") {
                            menuTarget = null
                            AppStore.open(side, entry)
                        }
                    } else {
                        MenuRow("打开") {
                            menuTarget = null
                            AppStore.activateFile(context, side, entry)
                        }
                        MenuRow("用其他应用打开") {
                            menuTarget = null
                            AppStore.openWith(context, java.io.File(entry.path))
                        }
                    }
                    MenuRow("重命名") {
                        menuTarget = null
                        renameText = entry.name
                        renameTarget = side to entry
                    }
                    MenuRow("复制到另一栏") {
                        menuTarget = null
                        if (entry.path !in AppStore.pane(side).selected) {
                            AppStore.toggleSelect(side, entry.path)
                        }
                        AppStore.copyToOther(side)
                    }
                    MenuRow("移动到另一栏") {
                        menuTarget = null
                        if (entry.path !in AppStore.pane(side).selected) {
                            AppStore.toggleSelect(side, entry.path)
                        }
                        AppStore.moveToOther(side)
                    }
                    MenuRow("多选") {
                        menuTarget = null
                        if (entry.path !in AppStore.pane(side).selected) {
                            AppStore.toggleSelect(side, entry.path)
                        }
                    }
                    MenuRow("删除") {
                        menuTarget = null
                        if (entry.path !in AppStore.pane(side).selected) {
                            AppStore.toggleSelect(side, entry.path)
                        }
                        deleteSide = side
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuTarget = null }) { Text("关闭") } },
        )
    }

    // ---- 重命名 ----
    renameTarget?.let { (side, entry) ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("新名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AppStore.rename(side, entry, renameText.trim())
                    renameTarget = null
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
        )
    }

    // ---- 新建文件夹 ----
    newFolderSide?.let { side ->
        AlertDialog(
            onDismissRequest = { newFolderSide = null },
            title = { Text("新建文件夹") },
            text = {
                OutlinedTextField(
                    value = folderText,
                    onValueChange = { folderText = it },
                    singleLine = true,
                    label = { Text("名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (folderText.isNotBlank()) AppStore.newFolder(side, folderText.trim())
                    newFolderSide = null
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { newFolderSide = null }) { Text("取消") } },
        )
    }

    // ---- 删除确认 ----
    deleteSide?.let { side ->
        val count = AppStore.pane(side).selected.size
        AlertDialog(
            onDismissRequest = { deleteSide = null },
            title = { Text("确认删除") },
            text = { Text("将永久删除 $count 项，此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    AppStore.deleteSelected(side)
                    deleteSide = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteSide = null }) { Text("取消") } },
        )
    }

    // ---- 内置查看器 / 播放器 ----
    AppStore.textViewer?.let { file -> TextViewerDialog(file) { AppStore.textViewer = null } }
    AppStore.imageViewer?.let { file -> ImageViewerDialog(file) { AppStore.imageViewer = null } }
    AppStore.audioPlayer?.let { file -> AudioPlayerDialog(file) { AppStore.audioPlayer = null } }
    AppStore.apkInfoFile?.let { file -> ApkInfoDialog(file) { AppStore.apkInfoFile = null } }

    // ---- 提取安装包 ----
    if (AppStore.apkPicker) {
        val dest = if (AppStore.left.kind == PaneKind.LOCAL && AppStore.left.path.isNotEmpty()) {
            AppStore.left.path
        } else {
            LocalFs.primaryRoot()
        }
        ApkExportDialog(dest) { AppStore.apkPicker = false }
    }

    // ---- 连接电脑弹窗 ----
    if (AppStore.connectDialog) {
        ConnectDialog { AppStore.connectDialog = false }
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, modifier = Modifier.fillMaxWidth(), fontSize = 14.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilePane(
    side: Side,
    modifier: Modifier = Modifier,
    onRequestMenu: (Side, FileEntry) -> Unit,
) {
    val state: PaneState = if (side == Side.LEFT) AppStore.left else AppStore.right
    val isActive = AppStore.active == side
    val context = LocalContext.current

    // ---- 横向滑动框选 ----
    // 行在窗口中的纵向范围，用于把手指位置换算成「划过哪一行」。
    // 用普通 HashMap 而不是 State：这份数据只在手势回调里读取，
    // 若用可观察集合会在布局阶段反复失效，导致重组死循环。
    val rowBounds = remember(state.kind, state.path) {
        HashMap<String, ClosedFloatingPointRange<Float>>()
    }
    var swipeAnchor by remember(state.kind, state.path) { mutableStateOf<String?>(null) }
    var swipeBase by remember(state.kind, state.path) { mutableStateOf<Set<String>>(emptySet()) }
    var swipeAdd by remember(state.kind, state.path) { mutableStateOf(true) }

    // 横滑时整栏跟随手指轻微位移，松手回弹——和拉伸回弹用同一套手感参数
    var swipeTarget by remember { mutableStateOf(0f) }
    val swipeAnim = animateFloatAsState(
        targetValue = swipeTarget,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "swipeOffset",
    )
    val maxSwipePx = 64f

    fun startSwipe(entry: FileEntry) {
        val base = state.selected
        swipeBase = base
        swipeAnchor = entry.path
        // 起点已选中 → 本次滑动为取消；未选中 → 为添加
        swipeAdd = entry.path !in base
        AppStore.active = side
        AppStore.setSelection(
            side,
            if (swipeAdd) base + entry.path else base - entry.path
        )
    }

    fun moveSwipe(absY: Float, dx: Float) {
        swipeTarget = (swipeTarget + dx * 0.45f).coerceIn(-maxSwipePx, maxSwipePx)
        val anchor = swipeAnchor ?: return
        val target = rowBounds.entries
            .firstOrNull { absY >= it.value.start && absY <= it.value.endInclusive }
            ?.key ?: return
        val entries = state.entries
        val ai = entries.indexOfFirst { it.path == anchor }
        val ci = entries.indexOfFirst { it.path == target }
        if (ai < 0 || ci < 0) return
        val lo = minOf(ai, ci)
        val hi = maxOf(ai, ci)
        val range = entries.subList(lo, hi + 1).map { it.path }.toSet()
        AppStore.setSelection(side, if (swipeAdd) swipeBase + range else swipeBase - range)
    }

    fun endSwipe() {
        swipeAnchor = null
        swipeTarget = 0f
    }

    Column(
        modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(side) {
                // 手指一碰这一栏就把它设为当前操作栏；不消费事件，不影响滚动与点击
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press && AppStore.active != side) {
                            AppStore.active = side
                        }
                    }
                }
            }
    ) {
        // 活动栏指示条
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent
                )
        )

        // 路径栏：整条都可点，点哪儿都是返回上级
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    AppStore.active = side
                    AppStore.up(side)
                }
                .padding(start = 7.dp, end = 2.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.ArrowUpward,
                contentDescription = "返回上级",
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = state.path.ifEmpty { "根目录" },
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            QuickJump(side, state)
            KindChip(
                kind = state.kind,
                onClick = {
                    AppStore.active = side
                    val target = if (state.kind == PaneKind.LOCAL) PaneKind.REMOTE else PaneKind.LOCAL
                    AppStore.setKind(side, target)
                },
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )

        // 列表
        if (state.loading && state.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("读取中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (state.error != null) {
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                Text(
                    state.error ?: "",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else if (state.entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("空目录", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = swipeAnim.value }
                    .elasticOverscroll()
            ) {
                items(state.entries, key = { it.path }) { entry ->
                    EntryRow(
                        entry = entry,
                        isLocal = state.kind == PaneKind.LOCAL,
                        selected = entry.path in state.selected,
                        selectMode = state.selectMode,
                        onBounds = { top, bottom ->
                            rowBounds[entry.path] = top..bottom
                        },
                        onSwipeStart = { startSwipe(entry) },
                        onSwipeMove = { y, dx -> moveSwipe(y, dx) },
                        onSwipeEnd = { endSwipe() },
                        onClick = {
                            AppStore.active = side
                            if (state.selectMode) AppStore.toggleSelect(side, entry.path)
                            else if (entry.isDir) AppStore.open(side, entry)
                            else AppStore.activateFile(context, side, entry)
                        },
                        onLongClick = {
                            AppStore.active = side
                            onRequestMenu(side, entry)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: FileEntry,
    isLocal: Boolean,
    selected: Boolean,
    selectMode: Boolean,
    onBounds: (top: Float, bottom: Float) -> Unit,
    onSwipeStart: () -> Unit,
    onSwipeMove: (absY: Float, dx: Float) -> Unit,
    onSwipeEnd: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // 用数组当可变容器，避免每次布局都触发重组
    val myTop = remember { floatArrayOf(0f) }
    Row(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                val b = it.boundsInWindow()
                myTop[0] = b.top
                onBounds(b.top, b.bottom)
            }
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .pointerInput(entry.path) {
                // 横向滑动 = 区间框选（垂直方向仍交给列表滚动，互不干扰）
                detectHorizontalDragGestures(
                    onDragStart = { onSwipeStart() },
                    onDragEnd = { onSwipeEnd() },
                    onDragCancel = { onSwipeEnd() },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        onSwipeMove(myTop[0] + change.position.y, dragAmount)
                    },
                )
            }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryIcon(entry = entry, isLocal = isLocal, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = entry.name,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!entry.isDir) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = sizeText(entry.size),
                fontSize = 9.sp,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 快捷定位：电脑侧的下载/文档/桌面，手机侧的下载/相册/文档等 */
@Composable
private fun QuickJump(side: Side, state: PaneState) {
    var open by remember { mutableStateOf(false) }
    val remoteShortcuts = AppStore.remote?.shortcuts
    val items = remember(state.kind, remoteShortcuts) {
        if (state.kind == PaneKind.LOCAL) LocalFs.shortcuts() else (remoteShortcuts ?: emptyList())
    }

    Box {
        IconButton(
            onClick = {
                AppStore.active = side
                open = true
            },
            modifier = Modifier.size(26.dp),
        ) {
            Icon(
                Icons.Filled.Place,
                contentDescription = "快速定位",
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (items.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("暂无快捷位置", fontSize = 12.sp) },
                    onClick = { open = false },
                )
            }
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label, fontSize = 12.sp) },
                    onClick = {
                        open = false
                        AppStore.active = side
                        AppStore.openPath(side, item.path)
                    },
                )
            }
        }
    }
}

/** 手机 / 电脑 切换：用简易线框图标表示当前栏的数据来源 */
@Composable
private fun KindChip(kind: PaneKind, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(28.dp)) {
        val tint = MaterialTheme.colorScheme.onSurfaceVariant
        if (kind == PaneKind.LOCAL) {
            PhoneGlyph(Modifier.size(15.dp), tint)
        } else {
            PcGlyph(Modifier.size(17.dp), tint)
        }
    }
}

@Composable
private fun PhoneGlyph(modifier: Modifier, tint: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.27f, h * 0.04f),
            size = androidx.compose.ui.geometry.Size(w * 0.46f, h * 0.92f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.13f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        drawCircle(tint, radius = w * 0.045f, center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.85f))
    }
}

@Composable
private fun PcGlyph(modifier: Modifier, tint: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = size.minDimension * 0.10f
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.14f),
            size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.50f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.07f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.64f), androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.80f), stroke)
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.26f, h * 0.83f), androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.83f), stroke)
    }
}

/**
 * 列表滚到端点继续拖拽时的弹性回弹。
 * 只依赖稳定的 NestedScroll + 状态动画 API，不依赖实验性的 overscroll 组件。
 */
@Composable
private fun Modifier.elasticOverscroll(maxStretch: Float = 110f): Modifier {
    var target by remember { mutableStateOf(0f) }
    val offset by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "elasticOffset",
    )
    return this
        .graphicsLayer { translationY = offset }
        .nestedScroll(
            remember {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        // 列表真的能滚了，立刻收回拉伸，避免残留偏移
                        if (target != 0f && available.y != 0f) target = 0f
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (available.y != 0f) {
                            target = (target + available.y * 0.45f).coerceIn(-maxStretch, maxStretch)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        target = 0f
                        return Velocity.Zero
                    }
                }
            }
        )
}

@Composable
private fun UpdateBar() {
    val context = LocalContext.current
    val info = AppStore.updateInfo ?: return
    val downloading = AppStore.updateDownloading

    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { if (!downloading) AppStore.downloadUpdate(context) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (downloading) {
                    "正在下载 v${info.version}  ${(AppStore.updateProgress * 100).toInt()}%"
                } else {
                    "发现新版本 v${info.version}，点击更新"
                },
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (downloading) {
                LinearProgressIndicator(
                    progress = { AppStore.updateProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .padding(top = 3.dp),
                )
            }
        }
        TextButton(
            onClick = { if (!downloading) AppStore.downloadUpdate(context) },
            enabled = !downloading,
        ) {
            Text("更新", fontSize = 11.sp)
        }
    }
}

@Composable
private fun TransferStrip() {
    val running = AppStore.transfers.lastOrNull {
        it.state == TransferState.RUNNING || it.state == TransferState.QUEUED
    } ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "${running.name}  ${sizeText(running.done)} / ${sizeText(running.total)}",
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { running.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .padding(top = 3.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(speedText(running.speed), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = { AppStore.cancelTransfer() }, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "取消", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ActionBar(
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onNewFolder: () -> Unit,
    onRefresh: () -> Unit,
    onSelectAll: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarAction(Icons.Filled.ContentCopy, "复制", onCopy)
        BarAction(Icons.Filled.DriveFileMove, "移动", onMove)
        BarAction(Icons.Filled.Delete, "删除", onDelete)
        BarAction(Icons.Filled.Add, "新建", onNewFolder)
        BarAction(Icons.Filled.Checklist, "全选", onSelectAll)
        BarAction(Icons.Filled.Refresh, "刷新", onRefresh)
        BarAction(Icons.Filled.SwapHoriz, "换栏", {
            AppStore.active = if (AppStore.active == Side.LEFT) Side.RIGHT else Side.LEFT
        })
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .width(56.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(19.dp))
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}