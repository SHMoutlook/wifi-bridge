package com.wifibridge.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wifibridge.app.AppStore
import com.wifibridge.app.data.Side
import com.wifibridge.app.local.ApkExporter
import com.wifibridge.app.local.FileKinds
import com.wifibridge.app.local.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 通用外壳：统一样式的全屏对话框 */
@Composable
private fun ShellDialog(
    title: String,
    onDismiss: () -> Unit,
    heightFraction: Float = 0.85f,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(heightFraction)
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("关闭", fontSize = 12.sp) }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f)) { content() }
            }
        }
    }
}

// ------------------------------------------------------------ 文本查看

@Composable
fun TextViewerDialog(file: File, onDismiss: () -> Unit) {
    var text by remember(file) { mutableStateOf<String?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var truncated by remember(file) { mutableStateOf(false) }

    LaunchedEffect(file) {
        try {
            val raw = withContext(Dispatchers.IO) { FileKinds.readText(file) }
            truncated = raw.length > 120_000
            text = if (truncated) raw.take(120_000) else raw
        } catch (e: Exception) {
            error = e.message ?: "读取失败"
        }
    }

    ShellDialog(title = file.name, onDismiss = onDismiss) {
        when {
            error != null -> Text("读取失败：$error", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            text == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("读取中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Column(Modifier.fillMaxSize()) {
                SelectionContainer {
                    Text(
                        text = text ?: "",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    )
                }
                if (truncated) {
                    Text(
                        "文件较大，仅显示前 120000 字符",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ 图片预览

@Composable
fun ImageViewerDialog(file: File, onDismiss: () -> Unit) {
    var bitmap by remember(file) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        try {
            val bmp = withContext(Dispatchers.IO) { decodeSampled(file, 2048) }
            if (bmp == null) error = "无法解码这张图片" else bitmap = bmp
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        }
    }

    ShellDialog(title = file.name, onDismiss = onDismiss, heightFraction = 0.9f) {
        val bmp = bitmap
        when {
            error != null -> Text("$error", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            bmp == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("加载中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Image(
                bitmap = bmp,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

private fun decodeSampled(file: File, maxSide: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
}

// ------------------------------------------------------------ 音频播放

@Composable
fun AudioPlayerDialog(file: File, onDismiss: () -> Unit) {
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val player = remember(file) { MediaPlayer() }

    DisposableEffect(file) {
        try {
            player.setDataSource(file.absolutePath)
            player.prepare()
            duration = if (player.duration > 0) player.duration else 0
            player.start()
            playing = true
        } catch (e: Exception) {
            error = e.message ?: "无法播放"
        }
        onDispose {
            try {
                player.stop()
            } catch (e: Exception) {
            }
            try {
                player.release()
            } catch (e: Exception) {
            }
        }
    }

    LaunchedEffect(file) {
        while (true) {
            try {
                position = player.currentPosition
                if (duration <= 0 && player.duration > 0) duration = player.duration
                if (!player.isPlaying && playing && duration > 0 && position >= duration - 300) {
                    playing = false
                }
            } catch (e: Exception) {
            }
            delay(300)
        }
    }

    fun toggle() {
        try {
            if (player.isPlaying) {
                player.pause()
                playing = false
            } else {
                player.start()
                playing = true
            }
        } catch (e: Exception) {
        }
    }

    fun seekBy(delta: Int) {
        try {
            val target = (player.currentPosition + delta).coerceIn(0, maxOf(duration, 0))
            player.seekTo(target)
            position = target
        } catch (e: Exception) {
        }
    }

    ShellDialog(title = file.name, onDismiss = onDismiss, heightFraction = 0.62f) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (error != null) {
                Text(error ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                return@Column
            }

            Slider(
                value = position.toFloat(),
                onValueChange = {
                    position = it.toInt()
                    try {
                        player.seekTo(position)
                    } catch (e: Exception) {
                    }
                },
                valueRange = 0f..(if (duration > 0) duration.toFloat() else 1f),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    timeText(position),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    timeText(duration),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { seekBy(-15000) }) { Text("−15s", fontSize = 13.sp) }
                Spacer(Modifier.width(16.dp))
                PlayPauseButton(playing) { toggle() }
                Spacer(Modifier.width(16.dp))
                TextButton(onClick = { seekBy(15000) }) { Text("+15s", fontSize = 13.sp) }
            }
        }
    }
}

/** 圆形播放/暂停键。Material 核心图标集没有 Pause，暂停态用两根竖条画出来 */
@Composable
private fun PlayPauseButton(playing: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .size(64.dp)
            .clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (playing) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(6.dp, 22.dp)
                            .background(
                                MaterialTheme.colorScheme.onPrimary,
                                RoundedCornerShape(1.dp)
                            )
                    )
                    Box(
                        Modifier
                            .size(6.dp, 22.dp)
                            .background(
                                MaterialTheme.colorScheme.onPrimary,
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "播放",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
    }
}

private fun timeText(ms: Int): String {
    if (ms <= 0) return "00:00"
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    return (if (m < 10) "0$m" else "$m") + ":" + (if (s < 10) "0$s" else "$s")
}

/** APK 详情：先看信息，确认后再跳系统安装器 */
@Composable
fun ApkInfoDialog(file: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var details by remember(file) { mutableStateOf<com.wifibridge.app.local.ApkDetails?>(null) }
    var icon by remember(file) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        try {
            val pack = withContext(Dispatchers.IO) {
                val d = com.wifibridge.app.local.ApkInspector.read(context, file)
                var bmp: ImageBitmap? = null
                try {
                    val pm = context.packageManager
                    val ai = pm.getPackageArchiveInfo(file.absolutePath, 0)?.applicationInfo
                    if (ai != null) {
                        ai.sourceDir = file.absolutePath
                        ai.publicSourceDir = file.absolutePath
                        bmp = ai.loadIcon(pm)
                            .toBitmap(96, 96, Bitmap.Config.ARGB_8888)
                            .asImageBitmap()
                    }
                } catch (e: Exception) {
                }
                d to bmp
            }
            details = pack.first
            icon = pack.second
            if (pack.first == null) error = "无法解析这个安装包"
        } catch (e: Exception) {
            error = e.message ?: "解析失败"
        }
    }

    ShellDialog(title = file.name, onDismiss = onDismiss, heightFraction = 0.72f) {
        val d = details
        when {
            error != null -> Text(error ?: "", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            d == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("解析中…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val bmp = icon
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            d.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            d.pkg,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                InfoLine("版本", "${d.versionName} (${d.versionCode})")
                InfoLine("大小", sizeText(d.size))
                InfoLine("最低系统", "Android ${com.wifibridge.app.local.ApkInspector.androidName(d.minSdk)}")
                InfoLine("目标系统", "Android ${com.wifibridge.app.local.ApkInspector.androidName(d.targetSdk)}")
                if (d.installed) {
                    InfoLine(
                        "已安装",
                        (d.installedVersionName ?: "") +
                            (if (d.isUpgrade) "  → 可升级" else "  → 同版本或更高"),
                    )
                } else {
                    InfoLine("状态", "未安装")
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        AppStore.install(context, file)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (d.isUpgrade) "升级安装" else "安装", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun InfoLine(key: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(
            key,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            value,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

// ------------------------------------------------------------ 提取安装包

@Composable
fun ApkExportDialog(destDir: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var keyword by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { ApkExporter.list(context) }
    }

    val filtered = remember(apps, keyword) {
        val all = apps ?: emptyList()
        if (keyword.isBlank()) all
        else all.filter {
            it.label.contains(keyword, true) || it.pkg.contains(keyword, true)
        }
    }

    ShellDialog(title = "提取安装包", onDismiss = onDismiss, heightFraction = 0.9f) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                singleLine = true,
                label = { Text("搜索应用名或包名", fontSize = 11.sp) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))

            when {
                apps == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在读取已安装应用…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(filtered, key = { it.pkg }) { app ->
                        val checked = app.pkg in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (checked) MaterialTheme.colorScheme.surfaceVariant
                                    else androidx.compose.ui.graphics.Color.Transparent
                                )
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    selected = if (checked) selected - app.pkg else selected + app.pkg
                                },
                            )
                            AppIcon(app.pkg, 30.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    app.label,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${app.pkg}  ${app.version}  ${sizeText(app.size)}" +
                                        (if (app.isSplit) "  ·分包" else ""),
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (busy) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "导出中 ${(progress * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = {
                    val all = filtered.map { it.pkg }.toSet()
                    selected = if (selected.containsAll(all)) selected - all else selected + all
                }) { Text("全选", fontSize = 12.sp) }
                TextButton(
                    enabled = selected.isNotEmpty() && !busy,
                    onClick = {
                        val targets = (apps ?: emptyList()).filter { it.pkg in selected }
                        if (targets.isEmpty()) return@TextButton
                        busy = true
                        progress = 0f
                        scope.launch {
                            try {
                                val out = ApkExporter.export(context, targets, destDir) { done, total ->
                                    progress = if (total > 0) done.toFloat() / total else 0f
                                }
                                AppStore.toast = "已导出 ${out.size} 个安装包到 $destDir"
                                AppStore.refresh(Side.LEFT)
                                AppStore.refresh(Side.RIGHT)
                                onDismiss()
                            } catch (e: Exception) {
                                AppStore.toast = "导出失败：${e.message}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("导出 ${selected.size} 个", fontSize = 12.sp) }
            }
        }
    }
}