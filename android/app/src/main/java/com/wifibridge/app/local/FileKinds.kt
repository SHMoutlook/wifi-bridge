package com.wifibridge.app.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

enum class FileKind { TEXT, IMAGE, AUDIO, VIDEO, APK, OTHER }

/** 文件类型判定、文本解码、以及「交给别的应用打开」 */
object FileKinds {

    private val TEXT = setOf(
        "txt", "log", "md", "json", "xml", "ini", "cfg", "conf", "csv", "yml", "yaml",
        "properties", "html", "htm", "css", "js", "ts", "kt", "java", "py", "c", "h",
        "cpp", "sh", "bat", "ps1", "gradle", "pro", "srt", "ass", "vue", "sql",
    )
    private val IMAGE = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic")
    private val AUDIO = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr", "wma")
    private val VIDEO = setOf("mp4", "mkv", "avi", "mov", "3gp", "webm", "ts", "flv")

    fun extOf(name: String): String {
        val i = name.lastIndexOf('.')
        return if (i <= 0 || i == name.length - 1) "" else name.substring(i + 1).lowercase()
    }

    fun of(name: String): FileKind {
        return when (extOf(name)) {
            in TEXT -> FileKind.TEXT
            in IMAGE -> FileKind.IMAGE
            in AUDIO -> FileKind.AUDIO
            in VIDEO -> FileKind.VIDEO
            "apk", "apks", "xapk" -> FileKind.APK
            else -> FileKind.OTHER
        }
    }

    fun mimeOf(name: String): String = when (of(name)) {
        FileKind.TEXT -> "text/plain"
        FileKind.IMAGE -> "image/*"
        FileKind.AUDIO -> "audio/*"
        FileKind.VIDEO -> "video/*"
        FileKind.APK -> "application/vnd.android.package-archive"
        FileKind.OTHER -> "*/*"
    }

    /**
     * 读文本，自动识别 UTF-8 / GBK。
     * 中文 Windows 生成的 txt 多为 GBK，直接按 UTF-8 读会整片乱码，所以先严格试 UTF-8，
     * 解码失败再退回 GBK。
     */
    fun readText(file: File, maxBytes: Int = 800_000): String {
        val size = minOf(file.length(), maxBytes.toLong()).toInt()
        if (size <= 0) return ""
        val bytes = ByteArray(size)
        FileInputStream(file).use { input ->
            var read = 0
            while (read < size) {
                val n = input.read(bytes, read, size - read)
                if (n <= 0) break
                read += n
            }
        }
        if (size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, size - 3, Charsets.UTF_8)
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            String(bytes, gbk())
        }
    }

    private fun gbk(): Charset = try {
        Charset.forName("GBK")
    } catch (e: Exception) {
        Charsets.ISO_8859_1
    }

    fun shareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** 拉起系统安装器 */
    fun install(context: Context, file: File) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shareUri(context, file), "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    /** 交给别的应用打开 */
    fun openWith(context: Context, file: File) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shareUri(context, file), mimeOf(file.name))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }
}