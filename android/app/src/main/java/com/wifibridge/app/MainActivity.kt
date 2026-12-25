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
import com.wifibridge.app.ui.ConnectScreen
import com.wifibridge.app.ui.DualPaneScreen
import com.wifibridge.app.ui.SettingsDialog
import com.wifibridge.app.ui.WiFiBridgeTheme

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppStore.init(this)

        setContent {
            WiFiBridgeTheme {
                var showSettings by remember { mutableStateOf(false) }

                if (AppStore.browsing) {
                    DualPaneScreen(
                        onDisconnect = { AppStore.disconnect() },
                        onOpenSettings = { showSettings = true },
                        onConnect = { AppStore.backToConnect() },
                    )
                } else {
                    ConnectScreen(onSkipLocal = { AppStore.enterLocalOnly() })
                }

                if (showSettings) {
                    SettingsDialog(onDismiss = { showSettings = false })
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

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}