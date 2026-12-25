package com.wifibridge.app.local

import android.os.Environment
import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.data.Shortcut
import java.io.File

/**
 * 手机本地文件系统访问。
 * 需要「所有文件访问权限」(MANAGE_EXTERNAL_STORAGE) 才能浏览整机，
 * 未授权时只退化为本应用私有目录。
 */
object LocalFs {

    /** 内部存储根目录 */
    fun primaryRoot(): String = Environment.getExternalStorageDirectory().absolutePath

    /** 是否有全盘访问权限 */
    fun hasAllFilesAccess(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    /** 可浏览的根节点：内部存储 + 可能的 SD 卡 */
    fun roots(): List<FileEntry> {
        val list = mutableListOf<FileEntry>()
        val storage = File("/storage")
        if (storage.isDirectory) {
            storage.listFiles()?.forEach { dir ->
                if (!dir.isDirectory) return@forEach
                val name = dir.name
                if (name == "self" || name == "emulated") return@forEach
                list.add(FileEntry(displayName(name), dir.absolutePath, true, 0, dir.lastModified()))
            }
        }
        val primary = File(primaryRoot())
        if (primary.isDirectory) {
            list.add(0, FileEntry("内部存储", primary.absolutePath, true, 0, primary.lastModified()))
        }
        return list
    }

    private fun displayName(raw: String): String =
        if (raw.matches(Regex("^[0-9A-Fa-f\\-]{8,}$"))) "存储卡" else raw

    fun defaultPath(): String {
        val dcim = File(primaryRoot(), "DCIM")
        return if (hasAllFilesAccess() && dcim.isDirectory) primaryRoot() else primaryRoot()
    }

    fun list(path: String): List<FileEntry> {
        val dir = File(path)
        if (!dir.isDirectory) return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching {
                FileEntry(
                    name = f.name,
                    path = f.absolutePath,
                    isDir = f.isDirectory,
                    size = if (f.isDirectory) 0 else f.length(),
                    mtime = f.lastModified(),
                )
            }.getOrNull()
        }.sortedWith(compareByDescending<FileEntry> { it.isDir }.thenBy { it.name.lowercase() })
    }

    fun parentOf(path: String): String? {
        val f = File(path)
        val p = f.parentFile ?: return null
        // 不让用户退到 /storage 之上的系统目录
        val abs = p.absolutePath
        if (abs == "/" || abs == "/storage" || abs == "/storage/emulated") return null
        return abs
    }

    /** 手机侧常用目录快捷入口 */
    fun shortcuts(): List<Shortcut> {
        val root = primaryRoot()
        val candidates = listOf(
            Shortcut("下载", "$root/Download"),
            Shortcut("相册", "$root/DCIM"),
            Shortcut("图片", "$root/Pictures"),
            Shortcut("文档", "$root/Documents"),
            Shortcut("音乐", "$root/Music"),
            Shortcut("电影", "$root/Movies"),
            Shortcut("内部存储", root),
        )
        val result = candidates.filter { File(it.path).isDirectory }
        return if (result.isEmpty()) listOf(Shortcut("内部存储", root)) else result
    }

    fun mkdir(path: String): Boolean = File(path).mkdirs()

    fun rename(path: String, newName: String): Boolean {
        val src = File(path)
        val dest = File(src.parentFile, newName)
        return src.renameTo(dest)
    }

    fun delete(path: String): Boolean = File(path).deleteRecursively()

    fun exists(path: String): Boolean = File(path).exists()

    fun suggestUnique(dir: String, name: String): String {
        var target = File(dir, name)
        if (!target.exists()) return target.absolutePath
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            target = File(dir, "$base ($i)$ext")
            if (!target.exists()) return target.absolutePath
            i++
        }
    }
}