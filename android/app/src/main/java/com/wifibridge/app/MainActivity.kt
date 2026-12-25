package com.wifibridge.app

import android.Manifest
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
                val remote = AppStore.remote

                if (remote == null) {
                    ConnectScreen()
                } else {
                    DualPaneScreen(
                        onDisconnect = { AppStore.disconnect() },
                        onOpenSettings = { showSettings = true },
                    )
                }

                if (showSettings) {
                    SettingsDialog(onDismiss = { showSettings = false })
                }
            }
        }

        askNotificationPermission()
        AppStore.checkUpdate(this, silent = true)
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}