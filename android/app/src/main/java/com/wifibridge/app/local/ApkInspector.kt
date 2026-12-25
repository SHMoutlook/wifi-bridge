package com.wifibridge.app.local

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

data class ApkDetails(
    val label: String,
    val pkg: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val size: Long,
    val installedVersionName: String?,
    val installedVersionCode: Long?,
) {
    val installed: Boolean get() = installedVersionCode != null
    /** 已装版本比这个包旧 → 属于升级 */
    val isUpgrade: Boolean get() = installedVersionCode != null && versionCode > installedVersionCode
}

/** 从 APK 文件里读出包信息（不需要安装） */
object ApkInspector {

    fun read(context: Context, file: File): ApkDetails? {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val app = info.applicationInfo ?: return null
        // 必须补上这两个路径，否则 loadLabel / loadIcon 拿不到资源
        app.sourceDir = file.absolutePath
        app.publicSourceDir = file.absolutePath

        val installed = try {
            pm.getPackageInfo(info.packageName, 0)
        } catch (e: Exception) {
            null
        }

        return ApkDetails(
            label = try {
                app.loadLabel(pm).toString()
            } catch (e: Exception) {
                info.packageName
            },
            pkg = info.packageName,
            versionName = info.versionName ?: "",
            versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong(),
            minSdk = if (Build.VERSION.SDK_INT >= 24) app.minSdkVersion else 0,
            targetSdk = if (Build.VERSION.SDK_INT >= 24) app.targetSdkVersion else 0,
            size = file.length(),
            installedVersionName = installed?.versionName,
            installedVersionCode = installed?.let {
                if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong()
            },
        )
    }

    /** Android 版本号对照，用于把 minSdk 显示成人能看懂的名字 */
    fun androidName(sdk: Int): String = when (sdk) {
        21 -> "5.0"
        22 -> "5.1"
        23 -> "6.0"
        24 -> "7.0"
        25 -> "7.1"
        26 -> "8.0"
        27 -> "8.1"
        28 -> "9"
        29 -> "10"
        30 -> "11"
        31 -> "12"
        32 -> "12L"
        33 -> "13"
        34 -> "14"
        35 -> "15"
        else -> "API $sdk"
    }
}