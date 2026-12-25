package com.wifibridge.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.PowerManager
import com.wifibridge.app.MainActivity
import com.wifibridge.app.share.MiniHttpServer
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * 反向前台服务：把手机目录通过 HTTP 暴露给电脑浏览器。
 * 必须常驻通知，否则系统会杀掉监听线程。
 */
class ShareService : Service() {

    companion object {
        const val ACTION_START = "com.wifibridge.app.START_SHARE"
        const val ACTION_STOP = "com.wifibridge.app.STOP_SHARE"
        const val EXTRA_PORT = "port"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_ROOT = "root"
        private const val CHANNEL_ID = "wifibridge_share"
        private const val NOTIFICATION_ID = 1001

        @Volatile var running: Boolean = false
            private set
        @Volatile var url: String = ""
            private set
        @Volatile var rootPath: String = ""
            private set

        fun localIpv4(): String {
            runCatching {
                Collections.list(NetworkInterface.getNetworkInterfaces()).forEach { nif ->
                    if (!nif.isUp || nif.isLoopback) return@forEach
                    nif.inetAddresses.toList().forEach { addr ->
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: ""
                            if (ip.startsWith("192.") || ip.startsWith("10.") || ip.startsWith("172.")) return ip
                        }
                    }
                }
            }
            return ""
        }
    }

    private var server: MiniHttpServer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val port = intent?.getIntExtra(EXTRA_PORT, 8797) ?: 8797
        val token = intent?.getStringExtra(EXTRA_TOKEN).orEmpty()
        rootPath = intent?.getStringExtra(EXTRA_ROOT)
            ?: Environment.getExternalStorageDirectory().absolutePath

        startServer(port, token, File(rootPath))
        return START_STICKY
    }

    private fun startServer(port: Int, token: String, root: File) {
        stopServerQuietly()
        try {
            val s = MiniHttpServer(root, port, token)
            s.start()
            server = s
            running = true
            val ip = localIpv4()
            url = if (ip.isEmpty()) "http://<手机IP>:$port" else "http://$ip:$port"
        } catch (e: Exception) {
            running = false
            url = ""
        }

        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wifibridge:share").apply {
            setReferenceCounted(false)
            runCatching { acquire(6 * 60 * 60 * 1000L) }
        }
    }

    private fun stopServerQuietly() {
        runCatching { server?.stop() }
        server = null
        running = false
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID, "手机文件共享", NotificationManager.IMPORTANCE_LOW
                ).apply { description = "把手机目录共享给电脑浏览器访问" }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("手机文件共享中")
            .setContentText(if (url.isEmpty()) "启动失败，请检查端口" else url)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(null, "停止共享", stop).build()
            )
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        stopServerQuietly()
        runCatching { wakeLock?.release() }
        wakeLock = null
        url = ""
        super.onDestroy()
    }
}