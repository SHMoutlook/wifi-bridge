package com.wifibridge.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifibridge.app.AppStore
import com.wifibridge.app.data.DiscoveredHost
import com.wifibridge.app.data.RemoteInfo
import com.wifibridge.app.local.LocalFs
import com.wifibridge.app.net.Discovery
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ConnectScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hosts by remember { mutableStateOf<List<DiscoveredHost>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf(AppStore.prefs.lastHost) }
    var port by remember { mutableStateOf(AppStore.prefs.lastPort.toString()) }
    var token by remember { mutableStateOf(AppStore.prefs.lastToken) }
    var showManual by remember { mutableStateOf(true) }

    // 连上之后自动关掉弹窗
    androidx.compose.runtime.LaunchedEffect(AppStore.remote) {
        if (AppStore.remote != null) onClose()
    }

    fun connectTo(h: String, p: Int, t: String) {
        AppStore.connect(
            RemoteInfo(
                deviceName = h,
                version = "",
                platform = "",
                chunkSize = 4L * 1024 * 1024,
                readOnly = false,
                host = h,
                port = p,
                token = t,
            )
        ) { }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "局域网文件桥",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose) { Text("关闭", fontSize = 12.sp) }
            }
            Text(
                "手机与电脑在同一 WiFi 下直连互传",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    scanning = true
                    scope.launch {
                        hosts = Discovery.scan(context)
                        scanning = false
                        if (hosts.isNotEmpty()) showManual = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (scanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("正在搜索局域网…")
                } else {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("自动发现电脑")
                }
            }

            if (hosts.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("发现的电脑", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                hosts.forEach { h ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clickable { connectTo(h.host, h.port, h.token) },
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Computer,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.deviceName, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "${h.host}:${h.port}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("连接", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { showManual = !showManual }) {
                Text(if (showManual) "收起手动输入" else "手动输入地址", fontSize = 12.sp)
            }

            if (showManual) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("电脑 IP") },
                    placeholder = { Text("例如 192.168.1.8") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { c -> c.isDigit() } },
                        label = { Text("端口") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("令牌") },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val p = port.toIntOrNull() ?: 8787
                        if (host.isNotBlank() && token.isNotBlank()) connectTo(host.trim(), p, token.trim())
                    },
                    enabled = !AppStore.connecting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (AppStore.connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("连接")
                }
            }

            Spacer(Modifier.height(28.dp))
            StoragePermissionCard()
            Spacer(Modifier.height(12.dp))
            ReverseShareCard()
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 全盘访问权限提示卡 */
@Composable
private fun StoragePermissionCard() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(LocalFs.hasAllFilesAccess()) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("全盘文件访问", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                if (granted) "已授权，可以浏览手机全部存储"
                else "未授权时只能看到空目录，MT 式全盘浏览需要「所有文件访问权限」",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (!granted) {
                TextButton(onClick = {
                    requestAllFilesAccess(context)
                    granted = LocalFs.hasAllFilesAccess()
                }) { Text("去授权", fontSize = 12.sp) }
            }
        }
    }
}

fun requestAllFilesAccess(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}

/** 反向共享：手机开 HTTP 服务给电脑浏览器 */
@Composable
private fun ReverseShareCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(com.wifibridge.app.service.ShareService.running) }
    var url by remember { mutableStateOf(com.wifibridge.app.service.ShareService.url) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("让电脑读取手机文件", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                "开启后，手机变成一个网页服务：电脑浏览器打开下面的地址即可浏览、下载手机文件。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (running && url.isNotEmpty()) {
                Text(
                    url,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    "令牌：${AppStore.prefs.shareToken}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!running) {
                    Button(onClick = {
                        val t = AppStore.prefs.shareToken.ifEmpty {
                            UUID.randomUUID().toString().replace("-", "").take(16).also {
                                AppStore.prefs.shareToken = it
                            }
                        }
                        val intent = Intent(context, com.wifibridge.app.service.ShareService::class.java).apply {
                            action = com.wifibridge.app.service.ShareService.ACTION_START
                            putExtra(com.wifibridge.app.service.ShareService.EXTRA_PORT, AppStore.prefs.sharePort)
                            putExtra(com.wifibridge.app.service.ShareService.EXTRA_TOKEN, t)
                            putExtra(
                                com.wifibridge.app.service.ShareService.EXTRA_ROOT,
                                Environment.getExternalStorageDirectory().absolutePath
                            )
                        }
                        runCatching { context.startForegroundService(intent) }
                        running = true
                        scope.launch {
                            kotlinx.coroutines.delay(700)
                            url = com.wifibridge.app.service.ShareService.url
                            running = com.wifibridge.app.service.ShareService.running
                        }
                    }) { Text("开启共享", fontSize = 12.sp) }
                } else {
                    Button(onClick = {
                        val intent = Intent(context, com.wifibridge.app.service.ShareService::class.java).apply {
                            action = com.wifibridge.app.service.ShareService.ACTION_STOP
                        }
                        context.startService(intent)
                        running = false
                        url = ""
                    }) { Text("停止共享", fontSize = 12.sp) }
                }
            }
        }
    }
}

/** 连接电脑弹窗：在双栏里点「电脑」图标时弹出 */
@Composable
fun ConnectDialog(onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background,
        ) {
            ConnectScreen(onClose = onDismiss)
        }
    }
}

@Composable
fun SettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var concurrency by remember { mutableStateOf(AppStore.concurrency) }
    var sharePort by remember { mutableStateOf(AppStore.prefs.sharePort.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("并发连接数", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "数值越大越能跑满 WiFi 带宽，但更耗电。百兆文件建议 4–6。",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(1, 2, 4, 6, 8).forEach { n ->
                        Surface(
                            color = if (concurrency == n) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable {
                                concurrency = n
                                AppStore.applyConcurrency(n)
                            },
                        ) {
                            Text(
                                "$n",
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = if (concurrency == n) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = sharePort,
                    onValueChange = { sharePort = it.filter { c -> c.isDigit() } },
                    label = { Text("手机共享端口") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "传输记录：${AppStore.transfers.size} 项，已完成 ${
                        AppStore.transfers.count { it.state == com.wifibridge.app.data.TransferState.DONE }
                    } 项",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(14.dp))
                ReverseShareCard()

                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("工具球向上展开", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "关闭则向下展开；靠边时自动反向",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = AppStore.ballExpandUp,
                        onCheckedChange = {
                            AppStore.ballExpandUp = it
                            AppStore.prefs.ballExpandUp = it
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动检查更新", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "打开应用时检查，有新版就弹窗提示",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = AppStore.autoCheckUpdate,
                        onCheckedChange = {
                            AppStore.autoCheckUpdate = it
                            AppStore.prefs.autoCheckUpdate = it
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("版本", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = AppStore.updateMessage
                                ?: com.wifibridge.app.update.UpdateChecker.currentVersion(context),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { AppStore.checkUpdate(context, silent = false) },
                        enabled = !AppStore.updateChecking,
                    ) {
                        Text(if (AppStore.updateChecking) "检查中…" else "检查更新", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                AppStore.prefs.sharePort = sharePort.toIntOrNull() ?: 8797
                AppStore.clearFinishedTransfers()
                onDismiss()
            }) { Text("完成") }
        },
    )
}