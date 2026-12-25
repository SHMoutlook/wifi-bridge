package com.wifibridge.app.local

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class InstalledApp(
    val label: String,
    val pkg: String,
    val version: String,
    val size: Long,
    val baseApk: String,
    val splits: List<String>,
) {
    /** 分包应用（App Bundle 安装的），单独拿 base.apk 装不上 */
    val isSplit: Boolean get() = splits.isNotEmpty()
}

/** 提取已安装应用的安装包 */
object ApkExporter {

    fun list(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val result = ArrayList<InstalledApp>(apps.size)
        for (info in apps) {
            val base = info.sourceDir ?: continue
            if (!File(base).exists()) continue

            val splits: List<String> = info.splitSourceDirs
                ?.toList()
                ?.filter { File(it).exists() }
                ?: emptyList()

            var size = File(base).length()
            for (s in splits) size += File(s).length()

            val version = try {
                pm.getPackageInfo(info.packageName, 0).versionName ?: ""
            } catch (e: Exception) {
                ""
            }

            result.add(
                InstalledApp(
                    label = pm.getApplicationLabel(info).toString(),
                    pkg = info.packageName,
                    version = version,
                    size = size,
                    baseApk = base,
                    splits = splits,
                )
            )
        }
        return result.sortedBy { it.label.lowercase() }
    }

    suspend fun export(
        context: Context,
        apps: List<InstalledApp>,
        destDir: String,
        onProgress: (done: Int, total: Int) -> Unit,
    ): List<File> = withContext(Dispatchers.IO) {
        val dir = File(destDir)
        if (!dir.exists()) dir.mkdirs()
        val produced = ArrayList<File>()
        var done = 0
        for (app in apps) {
            val safe = safeName(app.label) + "_" + app.version.ifBlank { "unknown" }
            if (!app.isSplit) {
                val target = uniqueFile(dir, "$safe.apk")
                File(app.baseApk).copyTo(target, overwrite = true)
                produced.add(target)
            } else {
                // 分包应用：整个文件夹一起导出，否则装不上
                val folder = uniqueDir(dir, safe)
                folder.mkdirs()
                val base = File(folder, File(app.baseApk).name)
                File(app.baseApk).copyTo(base, overwrite = true)
                produced.add(base)
                for (s in app.splits) {
                    val f = File(s)
                    f.copyTo(File(folder, f.name), overwrite = true)
                }
            }
            done++
            onProgress(done, apps.size)
        }
        produced
    }

    private fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_')
        return if (cleaned.isEmpty()) "app" else cleaned.take(48)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists()) {
            f = File(dir, "${base}_$i$ext")
            i++
        }
        return f
    }

    private fun uniqueDir(dir: File, name: String): File {
        var f = File(dir, name)
        var i = 1
        while (f.exists()) {
            f = File(dir, "${name}_$i")
            i++
        }
        return f
    }
}