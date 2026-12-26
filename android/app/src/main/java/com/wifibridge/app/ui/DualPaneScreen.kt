package com.wifibridge.app.ui

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.rememberTextMeasurer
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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.List
import kotlinx.coroutines.launch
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

    // 记住两栏各自停留的目录，下次打开自动回到这里
    LaunchedEffect(AppStore.left.path, AppStore.left.kind) { AppStore.persistPath(Side.LEFT) }
    LaunchedEffect(AppStore.right.path, AppStore.right.kind) { AppStore.persistPath(Side.RIGHT) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    // 0 = 菜单，1 = 设置
    var drawerPage by remember { mutableStateOf(0) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(242.dp)) {
                if (drawerPage == 0) {
                Spacer(Modifier.height(16.dp))
                // 未连接时不显示设备信息，只给「连接电脑」
                if (AppStore.remote != null) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text(
                            AppStore.remote?.deviceName ?: "",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "${AppStore.remote?.host}:${AppStore.remote?.port}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                NavigationDrawerItem(
                    label = {
                        Text(
                            if (AppStore.remote != null) "断开电脑" else "连接电脑",
                            fontSize = 13.sp,
                        )
                    },
                    icon = {
                        Icon(
                            if (AppStore.remote != null) Icons.Filled.Close
                            else Icons.Filled.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        if (AppStore.remote != null) onDisconnect()
                        else AppStore.setKind(AppStore.active, PaneKind.REMOTE)
                    },
                )

                NavigationDrawerItem(
                    label = { Text("刷新", fontSize = 13.sp) },
                    icon = {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        AppStore.refresh(Side.LEFT)
                        AppStore.refresh(Side.RIGHT)
                    },
                )

                NavigationDrawerItem(
                    label = { Text("提取安装包", fontSize = 13.sp) },
                    icon = {
                        Icon(
                            Icons.Filled.List,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        AppStore.apkPicker = true
                    },
                )

                NavigationDrawerItem(
                    label = { Text("设置", fontSize = 13.sp) },
                    icon = {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    selected = false,
                    onClick = {
                        // 先收起菜单，再换成设置页重新弹出
                        scope.launch {
                            drawerState.close()
                            drawerPage = 1
                            drawerState.open()
                        }
                    },
                )

                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 2.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            // 和进设置时一样：先收回再弹出菜单页
                            scope.launch {
                                drawerState.close()
                                drawerPage = 0
                                drawerState.open()
                            }
                        }) {
                            Icon(
                                Icons.Filled.ArrowBack,
                                contentDescription = "返回菜单",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            "设置",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))

                    DrawerSwitchRow(
                        title = "工具球向上展开",
                        hint = "关闭则向下；靠边自动反向",
                        checked = AppStore.ballExpandUp,
                        onChange = {
                            AppStore.ballExpandUp = it
                            AppStore.prefs.ballExpandUp = it
                        },
                    )
                    DrawerSwitchRow(
                        title = "自动检查更新",
                        hint = "打开应用时检查并弹窗",
                        checked = AppStore.autoCheckUpdate,
                        onChange = {
                            AppStore.autoCheckUpdate = it
                            AppStore.prefs.autoCheckUpdate = it
                        },
                    )
                    DrawerSwitchRow(
                        title = "悬浮球贴边吸附",
                        hint = "松手后自动贴到左右边缘",
                        checked = AppStore.ballSnap,
                        onChange = {
                            AppStore.ballSnap = it
                            AppStore.prefs.ballSnap = it
                        },
                    )

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("并发线程", fontSize = 13.sp)
                            Text(
                                "传输分片并发数",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            AppStore.applyConcurrency((AppStore.concurrency - 1).coerceAtLeast(1))
                        }) { Text("−", fontSize = 15.sp) }
                        Text("${AppStore.concurrency}", fontSize = 13.sp)
                        TextButton(onClick = {
                            AppStore.applyConcurrency((AppStore.concurrency + 1).coerceAtMost(8))
                        }) { Text("+", fontSize = 15.sp) }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "v" + com.wifibridge.app.update.UpdateChecker.currentVersion(ctx),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                AppStore.updateMessage ?: "点右侧检查",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = { AppStore.checkUpdate(ctx, silent = false) },
                            enabled = !AppStore.updateChecking,
                        ) {
                            Text(
                                if (AppStore.updateChecking) "检查中…" else "检查更新",
                                fontSize = 12.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    }
                }
            }
        },
    ) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // 顶部大栏：菜单按钮 + 返回上级 + 可输入路径 + 设备类型切换
            var pathEditing by remember { mutableStateOf(false) }
            var pathDraft by remember { mutableStateOf("") }
            val topSide = AppStore.active
            val topPane = AppStore.pane(topSide)
            val topPath = topPane.path

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { scope.launch { drawerState.open() } },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = "菜单",
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = { AppStore.up(topSide) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = "返回上级",
                        modifier = Modifier.size(16.dp),
                    )
                }

                if (pathEditing) {
                    // 用 BasicTextField 而不是 OutlinedTextField：
                    // 后者最小高度 56dp，一点开整条栏会突然变高
                    Box(
                        Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = pathDraft,
                            onValueChange = { pathDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        )
                    }
                    TextButton(onClick = {
                        val t = pathDraft.trim()
                        if (t.isNotEmpty()) AppStore.openPath(topSide, t)
                        pathEditing = false
                    }) { Text("跳转", fontSize = 11.sp) }
                    TextButton(onClick = { pathEditing = false }) {
                        Text("取消", fontSize = 11.sp)
                    }
                } else {
                    TailEllipsisText(
                        text = topPath.ifEmpty { "根目录" },
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                pathDraft = topPath
                                pathEditing = true
                            }
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                    )
                    QuickJump(topSide, topPane)
                    KindChip(
                        kind = topPane.kind,
                        onClick = {
                            AppStore.setKind(
                                topSide,
                                if (topPane.kind == PaneKind.LOCAL) PaneKind.REMOTE
                                else PaneKind.LOCAL,
                            )
                        },
                    )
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

            TransferStrip()
        }

        // 上次没传完的任务：下次打开直接提示
        AppStore.pendingResume?.let { pending ->
            val connected = AppStore.remote != null
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { },
                title = { Text("上次传输未完成", fontSize = 15.sp) },
                text = {
                    Column {
                        Text(
                            "还剩 ${pending.jobs.size} 个文件（第 ${pending.index}/${pending.count} 个起）",
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (connected) {
                                "电脑已连接，可以继续传输"
                            } else {
                                "电脑已断开连接，请先连接电脑再续传"
                            },
                            fontSize = 11.sp,
                            color = if (connected) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error,
                        )
                    }
                },
                confirmButton = {
                    if (connected) {
                        TextButton(onClick = { AppStore.resumePending() }) {
                            Text("重传", fontSize = 13.sp)
                        }
                    } else {
                        TextButton(onClick = {
                            AppStore.clearPending()
                            AppStore.setKind(AppStore.active, PaneKind.REMOTE)
                        }) {
                            Text("连接电脑", fontSize = 13.sp)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { AppStore.clearPending() }) {
                        Text("取消本次传输", fontSize = 13.sp)
                    }
                },
            )
        }

        // 可拖动的工具球
        TransferBall(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 92.dp),
            onDelete = { deleteSide = AppStore.active },
            onRename = {
                val p = AppStore.pane(AppStore.active)
                val first = p.entries.firstOrNull { it.path in p.selected }
                if (first != null) {
                    renameText = first.name
                    renameTarget = AppStore.active to first
                }
            },
            onNewFolder = {
                folderText = ""
                newFolderSide = AppStore.active
            },
        )
        }
    }
    }

    // ---- 长按菜单 ----
    menuTarget?.let { (side, entry) ->
        val pane = AppStore.pane(side)
        val picked = pane.selected
        val multi = picked.size > 1
        val sizeSum = pane.entries.filter { it.path in picked }.sumOf { it.size }
        val ext = entry.name.substringAfterLast('.', "").uppercase()

        AlertDialog(
            onDismissRequest = { menuTarget = null },
            title = {
                Text(
                    if (multi) "已选择 ${picked.size} 项" else entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column {
                    InfoLine("大小", if (multi) sizeText(sizeSum) else sizeText(entry.size))
                    InfoLine("修改时间", timeText(entry.mtime))
                    if (!multi) {
                        InfoLine(
                            "类型",
                            if (entry.isDir) "文件夹" else if (ext.isEmpty()) "文件" else "$ext 文件"
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    if (!multi) {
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
                    } else {
                        MenuRow("全选本栏") {
                            menuTarget = null
                            AppStore.selectAll(side)
                        }
                        MenuRow("复制到另一栏") {
                            menuTarget = null
                            AppStore.copyToOther(side)
                        }
                        MenuRow("移动到另一栏") {
                            menuTarget = null
                            AppStore.moveToOther(side)
                        }
                    }
                    MenuRow(
                        if (multi) "删除这 ${picked.size} 项" else "删除"
                    ) {
                        menuTarget = null
                        deleteSide = side
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuTarget = null }) { Text("取消", fontSize = 12.sp) }
            },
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
    if (AppStore.updateDialog) UpdateDialog()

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
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 13.sp)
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
    // 上一次滑到的那一行，避免同一行反复切换
    val lastSwipeRow = remember(state.kind, state.path) { arrayOfNulls<String>(1) }

    fun startSwipe(entry: FileEntry) {
        val base = state.selected
        swipeBase = base
        swipeAnchor = entry.path
        lastSwipeRow[0] = entry.path
        // 起点已选中 → 本次滑动为取消；未选中 → 为添加
        swipeAdd = entry.path !in base
        AppStore.active = side
        AppStore.setSelection(
            side,
            if (swipeAdd) base + entry.path else base - entry.path
        )
    }

    // 划过哪一行就切换哪一行（不是整段区间一起变）
    fun moveSwipe(absY: Float) {
        if (swipeAnchor == null) return
        val target = rowBounds.entries
            .firstOrNull { absY >= it.value.start && absY <= it.value.endInclusive }
            ?.key ?: return
        if (target == lastSwipeRow[0]) return
        lastSwipeRow[0] = target
        val sel = AppStore.pane(side).selected.toMutableSet()
        if (swipeAdd) sel.add(target) else sel.remove(target)
        AppStore.setSelection(side, sel)
    }

    fun endSwipe() {
        swipeAnchor = null
        lastSwipeRow[0] = null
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

        // 路径栏已上移到顶部大栏，这里只保留分隔线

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
            LazyColumn(Modifier.fillMaxSize().elasticOverscroll()) {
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
                        onSwipeMove = { y -> moveSwipe(y) },
                        onSwipeEnd = { endSwipe() },
                        onClick = {
                            AppStore.active = side
                            if (state.selectMode) AppStore.toggleSelect(side, entry.path)
                            else if (entry.isDir) AppStore.open(side, entry)
                            else AppStore.activateFile(context, side, entry)
                        },
                        onLongClick = {
                            AppStore.active = side
                            // 长按保证这一项被选中；已经在多选里就保留原选择集，
                            // 后续删除等操作会作用于全部选中项
                            if (entry.path !in AppStore.pane(side).selected) {
                                AppStore.setSelection(side, setOf(entry.path))
                            }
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
    onSwipeMove: (absY: Float) -> Unit,
    onSwipeEnd: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // 用数组当可变容器，避免每次布局都触发重组
    val myTop = remember { floatArrayOf(0f) }

    // 只有被拖动的那一行跟随手指位移，松手用拉伸回弹的同一套弹簧参数归位
    var dragX by remember { mutableStateOf(0f) }
    val rowOffset = animateFloatAsState(
        targetValue = dragX,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "rowSwipe",
    )

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = rowOffset.value }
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
                    onDragEnd = {
                        dragX = 0f
                        onSwipeEnd()
                    },
                    onDragCancel = {
                        dragX = 0f
                        onSwipeEnd()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount * 0.45f).coerceIn(-64f, 64f)
                        onSwipeMove(myTop[0] + change.position.y)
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
/** 没有存储权限时的强制授权页：不给权限就没法用文件管理器 */
@Composable
fun StorageRequiredScreen() {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .padding(30.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("需要所有文件访问权限", fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Text(
            "本应用是文件管理器，没有这个权限无法读取任何文件。\n授权后返回应用即可使用。",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        Button(onClick = { requestAllFilesAccess(context) }) {
            Text("去授权", fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = {
            (context as? android.app.Activity)?.finishAffinity()
        }) { Text("退出应用", fontSize = 12.sp) }
    }
}

/** 抽屉里的开关行 */
@Composable
private fun DrawerSwitchRow(
    title: String,
    hint: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp)
            Text(
                hint,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 优先显示路径结尾：能放下就完整显示，放不下就把开头换成省略号 */
@Composable
private fun TailEllipsisText(text: String, modifier: Modifier = Modifier) {
    val style = TextStyle(fontSize = 11.sp)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxPx = constraints.maxWidth
        val shown = remember(text, maxPx) {
            if (maxPx <= 0) {
                text
            } else if (measurer.measure(text, style, maxLines = 1).size.width <= maxPx) {
                text
            } else {
                var out = "…"
                var k = text.length - 1
                while (k >= 1) {
                    val candidate = "…" + text.substring(text.length - k)
                    if (measurer.measure(candidate, style, maxLines = 1).size.width <= maxPx) {
                        out = candidate
                        break
                    }
                    k--
                }
                out
            }
        }
        Text(shown, style = style, maxLines = 1)
    }
}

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
    }
    val failed = if (running == null) {
        AppStore.transfers.lastOrNull { it.state == TransferState.FAILED }
    } else null
    val item = running ?: failed ?: return
    val isFailed = item.state == TransferState.FAILED

    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.count > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${item.index}/${item.count}",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (isFailed) {
                    "传输中断，点重试从断点继续"
                } else {
                    "${(item.progress * 100).toInt()}%   " +
                        "${sizeText(item.done)} / ${sizeText(item.total)}"
                },
                fontSize = 10.sp,
                color = if (isFailed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(6.dp))
        if (isFailed) {
            TextButton(onClick = { AppStore.retryFailedTransfers() }) {
                Text("重试", fontSize = 11.sp)
            }
        } else {
            Text(
                speedText(item.speed),
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { AppStore.cancelTransfer() }, modifier = Modifier.size(26.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "取消",
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun InfoLine(key: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(
            key,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(70.dp),
        )
        Text(value, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun timeText(ms: Long?): String {
    if (ms == null || ms <= 0L) return "-"
    return java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(ms))
}

/** 发现新版本时弹窗提示，不再常驻底部挡内容 */
@Composable
private fun UpdateDialog() {
    val context = LocalContext.current
    val info = AppStore.updateInfo ?: return
    val downloading = AppStore.updateDownloading

    AlertDialog(
        onDismissRequest = { if (!downloading) AppStore.updateDialog = false },
        title = {
            Text(
                "发现新版本 v${info.version}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        },
        text = {
            Column {
                if (downloading) {
                    Text(
                        "正在下载 ${(AppStore.updateProgress * 100).toInt()}%",
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = AppStore.updateProgress,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        "当前版本 ${com.wifibridge.app.update.UpdateChecker.currentVersion(context)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("点击更新会下载新版本，然后弹出系统安装确认。", fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { AppStore.downloadUpdate(context) },
                enabled = !downloading,
            ) {
                Text(if (downloading) "下载中…" else "更新", fontSize = 12.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = { AppStore.updateDialog = false },
                enabled = !downloading,
            ) {
                Text("以后再说", fontSize = 12.sp)
            }
        },
    )
}

/** 可拖到任意位置的悬浮球：复制 / 移动到另一栏 */
/** 悬浮球上方的小圆钮（图标） */
@Composable
private fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    RoundAction(label, onClick) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 悬浮球上方的小圆钮（自定义绘制内容） */
@Composable
private fun RoundAction(
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 自绘的全选图标：横线前面是方框；已全选时方框里打勾 */
@Composable
private fun ChecklistIcon(checked: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.1f
        val box = s * 0.36f

        drawRoundRect(
            color = color,
            topLeft = Offset(w / 2f, w / 2f),
            size = Size(box, box),
            cornerRadius = CornerRadius(box * 0.22f, box * 0.22f),
            style = Stroke(w),
        )

        if (checked) {
            val path = Path().apply {
                moveTo(box * 0.2f, box * 0.52f)
                lineTo(box * 0.42f, box * 0.76f)
                lineTo(box * 0.84f, box * 0.24f)
            }
            drawPath(path, color, style = Stroke(w, cap = StrokeCap.Round))
        }

        val x0 = box + s * 0.14f
        val x1 = s - w / 2f
        drawLine(color, Offset(x0, s * 0.3f), Offset(x1, s * 0.3f), w, StrokeCap.Round)
        drawLine(color, Offset(x0, s * 0.7f), Offset(x1, s * 0.7f), w, StrokeCap.Round)
    }
}

@Composable
private fun TransferBall(
    modifier: Modifier = Modifier,
    onDelete: () -> Unit = {},
    onRename: () -> Unit = {},
    onNewFolder: () -> Unit = {},
) {
    // 从上次停的位置继续
    val ballScope = rememberCoroutineScope()
    val offsetX = remember { Animatable(AppStore.ballX.coerceIn(-900f, 900f)) }
    val offsetY = remember { Animatable(AppStore.ballY.coerceIn(-1200f, 1200f)) }
    var expanded by remember { mutableStateOf(false) }
    // 展开进度：0 = 收在球里，1 = 完全升起
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "ballExpand",
    )
    val hasSel = AppStore.pane(AppStore.active).selected.isNotEmpty()

    val active = AppStore.active
    val sel = AppStore.pane(active).selected
    val paneNow = AppStore.pane(active)
    val allSel = paneNow.entries.isNotEmpty() && sel.size == paneNow.entries.size
    val selLabel = if (allSel) "取消全选" else "全选"

    val actions = ArrayList<Triple<ImageVector, String, () -> Unit>>()
    actions.add(Triple(Icons.Filled.DriveFileMove, "移动") { AppStore.moveToOther(active) })
    actions.add(Triple(Icons.Filled.ContentCopy, "复制") { AppStore.copyToOther(active) })
    actions.add(Triple(Icons.Filled.Delete, "删除") { onDelete() })
    if (sel.size == 1) {
        actions.add(Triple(Icons.Filled.Edit, "重命名") { onRename() })
    }
    actions.add(Triple(Icons.Filled.Add, "新建") { onNewFolder() })
    actions.add(
        Triple(Icons.Filled.Checklist, selLabel) {
            if (allSel) AppStore.setSelection(active, emptySet())
            else AppStore.selectAll(active)
        }
    )

    // 展开方向：按设置首选，若该方向空间不够就自动反向
    var ballTopPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val screenHpx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val screenWpx2 = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val edgePadPx = with(density) { 14.dp.toPx() }
    val ballPx = with(density) { 46.dp.toPx() }
    val needPx = with(density) { (actions.size * 50 + 60).dp.toPx() }
    val spaceUp = ballTopPx
    val spaceDown = screenHpx - (ballTopPx + ballPx)
    val up = if (AppStore.ballExpandUp) spaceUp >= needPx else spaceDown < needPx

    Box(modifier.offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }) {
        Box(
            Modifier
                .size(46.dp)
                .onGloballyPositioned { ballTopPx = it.boundsInWindow().top }
                .clip(CircleShape)
                .background(
                    if (hasSel) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant
                )
                .pointerInput(Unit) {
                    // 轻点=展开/收起，拖动=移动位置
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.pressed) {
                                val delta = change.positionChange()
                                moved += delta.getDistance()
                                if (moved > slop) {
                                    ballScope.launch { offsetX.snapTo(offsetX.value + delta.x) }
                                    ballScope.launch { offsetY.snapTo(offsetY.value + delta.y) }
                                    change.consume()
                                }
                            } else {
                                // 轻点：展开/收起工具组（不看选择状态，全选也能直接用）
                                if (moved <= slop) expanded = !expanded
                                if (AppStore.ballSnap && moved > slop) {
                                    // 松手后吸附到较近的一侧
                                    val baseLeft = screenWpx2 - edgePadPx - ballPx
                                    val centerX = baseLeft + offsetX.value + ballPx / 2f
                                    val target =
                                        if (centerX < screenWpx2 / 2f) edgePadPx - baseLeft else 0f
                                    ballScope.launch {
                                        offsetX.animateTo(
                                            target,
                                            spring(
                                                dampingRatio = 0.62f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                        AppStore.saveBall(offsetX.value, offsetY.value)
                                    }
                                } else {
                                    AppStore.saveBall(offsetX.value, offsetY.value)
                                }
                                change.consume()
                                break
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Build,
                contentDescription = "工具",
                tint = if (hasSel) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        // 按钮从球里依次长出；方向由 up 决定
        val dir = if (up) -1f else 1f
        if (progress > 0.01f) {
            val rise = progress
            val scale = 0.45f + 0.55f * progress
            actions.forEachIndexed { index, item ->
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = ((54f + 50f * index) * dir).dp * rise)
                        .graphicsLayer {
                            alpha = progress
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    if (item.second == selLabel) {
                        // 全选是开关：点完保持展开，图标在方框/对勾之间切换
                        RoundAction(item.second, onClick = { item.third() }) {
                            ChecklistIcon(checked = allSel)
                        }
                    } else {
                        RoundAction(item.first, item.second) {
                            expanded = false
                            item.third()
                        }
                    }
                }
            }
        }
    }
}