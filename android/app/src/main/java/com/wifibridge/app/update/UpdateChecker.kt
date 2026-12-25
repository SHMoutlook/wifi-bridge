package com.wifibridge.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val version: String,
    val notes: String,
    val downloadUrl: String,
    val size: Long,
)

/**
 * 通过 GitHub Releases 做自更新。
 * 只依赖公开仓库的 releases/latest 接口，不需要任何令牌。
 */
object UpdateChecker {

    /** 发布仓库，格式 owner/repo。留空表示尚未配置，检查会被直接跳过 */
    const val REPO = "SHMoutlook/wifi-bridge"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun isConfigured(): Boolean = REPO.isNotBlank() && REPO.contains("/")

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (e: Exception) {
        "0"
    }

    /** 拉取最新 Release；没有新版本或未配置时返回 null */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null

        val request = Request.Builder()
            .url("https://api.github.com/repos/$REPO/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "WiFiBridge-Android")
            .build()

        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@withContext null
            val text = res.body?.string() ?: return@withContext null
            val obj = JSONObject(text)

            val tag = obj.optString("tag_name", "")
            val version = tag.trim().removePrefix("v").removePrefix("V")
            if (version.isBlank()) return@withContext null
            if (!isNewer(version, currentVersion(context))) return@withContext null

            var url = ""
            var size = 0L
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    if (asset.optString("name").lowercase().endsWith(".apk")) {
                        url = asset.optString("browser_download_url")
                        size = asset.optLong("size", 0)
                        break
                    }
                }
            }
            if (url.isBlank()) return@withContext null

            UpdateInfo(
                version = version,
                notes = obj.optString("body", ""),
                downloadUrl = url,
                size = size,
            )
        }
    }

    /** 下载 APK 到应用私有外部目录 */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.getExternalFilesDir(null), "update")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建更新目录")
        dir.listFiles()?.forEach { if (it.name.endsWith(".apk")) it.delete() }

        val target = File(dir, "wifibridge-${info.version}.apk")
        val request = Request.Builder()
            .url(info.downloadUrl)
            .header("User-Agent", "WiFiBridge-Android")
            .build()

        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("下载失败 HTTP ${res.code}")
            val declared = res.body?.contentLength() ?: -1L
            val total = if (declared > 0) declared else info.size
            val input = res.body?.byteStream() ?: throw IOException("响应体为空")
            target.outputStream().use { out ->
                val buf = ByteArray(256 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    done += n
                    onProgress(done, total)
                }
            }
        }
        // 校验完整性：断网或代理截断时会得到半个包，直接装会失败
        if (info.size > 0 && target.length() != info.size) {
            val got = target.length()
            target.delete()
            throw IOException("下载不完整（$got/${info.size} 字节），请重试")
        }
        target
    }

    /** 是否已允许本应用安装未知来源应用 */
    fun canInstall(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** 拉起系统安装器（Android 不允许静默安装，必须由用户确认一次） */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    /** 语义化版本比较：candidate 是否比 current 新 */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.')
        val b = current.split('.')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i)?.toIntOrNull() ?: 0
            val y = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return x > y
        }
        return false
    }
}