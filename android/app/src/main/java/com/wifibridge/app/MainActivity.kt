package com.wifibridge.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.wifibridge.app.local.LocalFs
import com.wifibridge.app.ui.ConnectScreen
import com.wifibridge.app.ui.DualPaneScreen
import com.wifibridge.app.ui.SettingsDialog
import com.wifibridge.app.ui.StorageRequiredScreen
import com.wifibridge.app.ui.WiFiBridgeTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // 没有所有文件访问权限就不让进主界面
    private val storageGranted = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStore.init(this)
        storageGranted.value = LocalFs.hasAllFilesAccess()

        setContent {
            WiFiBridgeTheme {
                var showSettings by remember { mutableStateOf(false) }

                if (!storageGranted.value) {
                    StorageRequiredScreen()
                } else {
                    DualPaneScreen(
                        onDisconnect = { AppStore.disconnect() },
                        onOpenSettings = { showSettings = true },
                    )

                    if (showSettings) {
                        SettingsDialog(onDismiss = { showSettings = false })
                    }
                }
            }
        }

        askNotificationPermission()
        AppStore.checkUpdate(this, silent = true)

        // 只在首次创建时处理外部分享，避免界面重建时重复定位
        if (savedInstanceState == null) AppStore.handleSharedIntent(this, intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppStore.handleSharedIntent(this, intent)
    }

    override fun onResume() {
        super.onResume()
        // 从系统授权页返回时重新检查，有权限就自动放行
        if (LocalFs.hasAllFilesAccess()) storageGranted.value = true
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}