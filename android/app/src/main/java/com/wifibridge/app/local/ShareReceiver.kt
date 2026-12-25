package com.wifibridge.app.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/**
 * 处理外部应用「分享 / 用什么打开」传进来的文件。
 * 优先还原真实路径（能直接定位到文件所在目录）；拿不到就复制到应用私有目录，
 * 至少保证文件能被看到、能继续转存。
 */
object ShareReceiver {

    fun resolve(context: Context, intent: Intent?): List<File> {
        if (intent == null) return emptyList()
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.filterNotNull() ?: emptyList()
            Intent.ACTION_VIEW ->
                listOfNotNull(intent.data)
            else -> emptyList()
        }
        if (uris.isEmpty()) return emptyList()

        val result = ArrayList<File>(uris.size)
        for (uri in uris) {
            toFile(context, uri)?.let { result.add(it) }
        }
        return result
    }

    private fun toFile(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            val path = uri.path ?: return null
            val f = File(path)
            if (f.exists()) return f
        }
        if (uri.scheme != "content") return null

        // 1) 先尝试取真实路径，取到就能直接定位
        realPath(context, uri)?.let { p ->
            val f = File(p)
            if (f.exists() && f.canRead()) return f
        }

        // 2) 取不到就复制一份到私有目录
        val name = displayName(context, uri) ?: "shared_${System.currentTimeMillis()}"
        val dir = File(context.getExternalFilesDir(null), "incoming")
        if (!dir.exists()) dir.mkdirs()
        val target = unique(File(dir, name))
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            }
            if (target.exists() && target.length() > 0) target else null
        } catch (e: Exception) {
            null
        }
    }

    private fun realPath(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex("_data")
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun displayName(context: Context, uri: Uri): String? {
        try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val n = c.getString(idx)
                        if (!n.isNullOrBlank()) return n
                    }
                }
            }
        } catch (e: Exception) {
            // 忽略，退回用 lastPathSegment
        }
        return uri.lastPathSegment
    }

    private fun unique(f: File): File {
        if (!f.exists()) return f
        val dot = f.name.lastIndexOf('.')
        val base = if (dot > 0) f.name.substring(0, dot) else f.name
        val ext = if (dot > 0) f.name.substring(dot) else ""
        var i = 1
        var g = f
        while (g.exists()) {
            g = File(f.parentFile, "${base}_$i$ext")
            i++
        }
        return g
    }
}