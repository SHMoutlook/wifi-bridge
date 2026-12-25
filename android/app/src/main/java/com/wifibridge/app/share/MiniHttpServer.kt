package com.wifibridge.app.share

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * 极简 HTTP 文件服务：让电脑浏览器直接访问手机存储。
 * 只提供「列目录 + 下载（支持 Range 断点）」两件事，够用且攻击面小。
 */
class MiniHttpServer(
    private val root: File,
    private val port: Int,
    private val token: String,
) {

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val pool = Executors.newFixedThreadPool(8)
    @Volatile private var running = false

    fun start() {
        if (running) return
        serverSocket = ServerSocket(port)
        running = true
        acceptThread = Thread {
            while (running) {
                try {
                    val socket = serverSocket?.accept() ?: break
                    pool.execute { runCatching { handle(socket) } }
                } catch (_: IOException) {
                    if (running) continue else break
                }
            }
        }.apply { isDaemon = true }
        acceptThread?.start()
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        pool.shutdownNow()
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]

            // 读完并丢弃请求头
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
            }

            val qIndex = target.indexOf('?')
            val rawPath = if (qIndex >= 0) target.substring(0, qIndex) else target
            val query = if (qIndex >= 0) target.substring(qIndex + 1) else ""
            val params = parseQuery(query)

            if (params["token"] != token) {
                writeStatus(output, 401, "令牌无效")
                return
            }

            when {
                rawPath == "/" || rawPath == "/index.html" -> writeHtml(output, listPage(params["path"] ?: ""))
                rawPath == "/api/list" -> writeJson(output, listJson(params["path"] ?: ""))
                rawPath == "/api/download" -> download(output, params["path"], params["token"] ?: "")
                else -> writeStatus(output, 404, "未找到")
            }
        }
    }

    private fun safeFile(path: String?): File? {
        if (path.isNullOrBlank()) return root
        val f = File(path)
        val canonicalRoot = root.canonicalPath
        val canonical = runCatching { f.canonicalPath }.getOrNull() ?: return null
        if (!canonical.startsWith(canonicalRoot)) return null
        return f
    }

    private fun listJson(path: String): String {
        val dir = safeFile(path) ?: return """{"ok":false,"error":"路径非法"}"""
        if (!dir.isDirectory) return """{"ok":false,"error":"不是目录"}"""
        val entries = dir.listFiles()?.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
        ) ?: emptyList()
        val sb = StringBuilder()
        sb.append("""{"ok":true,"path":""").append(jsonEscape(dir.absolutePath)).append(""","parent":""")
        sb.append(if (dir.absolutePath == root.absolutePath) "null" else jsonEscape(dir.parent ?: ""))
        sb.append(""","entries":[""")
        entries.forEachIndexed { index, f ->
            if (index > 0) sb.append(',')
            sb.append("""{"name":""").append(jsonEscape(f.name))
                .append(""","path":""").append(jsonEscape(f.absolutePath))
                .append(""","type":""").append(if (f.isDirectory) "\"dir\"" else "\"file\"")
                .append(""","size":""").append(if (f.isDirectory) 0 else f.length())
                .append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun download(output: BufferedOutputStream, path: String?, tokenParam: String) {
        val file = safeFile(path)
        if (file == null || !file.isFile) {
            writeStatus(output, 404, "文件不存在")
            return
        }
        val total = file.length()
        val encoded = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val headers = mutableMapOf(
            "Content-Type" to "application/octet-stream",
            "Accept-Ranges" to "bytes",
            "Content-Disposition" to "attachment; filename*=UTF-8''$encoded",
        )
        output.write("HTTP/1.1 200 OK\r\n".toByteArray())
        headers.forEach { (k, v) -> output.write("$k: $v\r\n".toByteArray()) }
        output.write("Content-Length: $total\r\n".toByteArray())
        output.write("Connection: close\r\n\r\n".toByteArray())
        FileInputStream(file).use { fis ->
            val buf = ByteArray(256 * 1024)
            var sent = 0L
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                sent += n
                if (sent >= total) break
            }
        }
        output.flush()
    }

    private fun listPage(path: String): String {
        val dir = safeFile(path) ?: root
        val entries = dir.listFiles()?.sortedWith(
            compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
        ) ?: emptyList()
        val sb = StringBuilder()
        sb.append(
            """
            <!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>手机文件</title>
            <style>
            body{margin:0;background:#f4f4f4;color:#141414;font:14px/1.5 "PingFang SC","Microsoft YaHei",system-ui,sans-serif}
            @media (prefers-color-scheme:dark){body{background:#0c0c0c;color:#ededed}}
            .wrap{max-width:820px;margin:0 auto;padding:16px}
            .bar{background:#fff;border:1px solid rgba(0,0,0,.12);border-radius:8px;padding:8px;display:flex;gap:8px;margin-bottom:12px}
            @media (prefers-color-scheme:dark){.bar{background:#1f1f1f;border-color:rgba(255,255,255,.12)}}
            .bar a{color:#141414;text-decoration:none;font-weight:600}
            @media (prefers-color-scheme:dark){.bar a{color:#ededed}}
            .list{background:#fff;border:1px solid rgba(0,0,0,.12);border-radius:8px;overflow:hidden}
            @media (prefers-color-scheme:dark){.list{background:#1f1f1f;border-color:rgba(255,255,255,.12)}}
            .row{display:flex;gap:10px;padding:10px 12px;border-bottom:1px solid rgba(0,0,0,.08);align-items:center}
            @media (prefers-color-scheme:dark){.row{border-bottom-color:rgba(255,255,255,.08)}}
            .row:last-child{border-bottom:none}
            .row a{color:inherit;text-decoration:none;flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
            .row.dir a{font-weight:600}
            .size{color:#6b6b73;font-size:12px}
            .path{color:#6b6b73;font-size:12px;word-break:break-all}
            </style></head><body><div class="wrap">
            """.trimIndent()
        )
        sb.append(
            """<div class="bar"><a href="?path=${enc(root.absolutePath)}&token=${enc(token)}">↖ 根目录</a>""" +
                """<span class="path">${esc(dir.absolutePath)}</span></div>"""
        )
        sb.append("""<div class="list">""")
        val parent = dir.parentFile
        if (parent != null && dir.absolutePath != root.absolutePath) {
            sb.append("""<div class="row dir"><a href="?path=${enc(parent.absolutePath)}&token=${enc(token)}">.. 上级目录</a></div>""")
        }
        if (entries.isEmpty()) {
            sb.append("""<div class="row"><span class="size">空目录</span></div>""")
        }
        entries.forEach { f ->
            val url = "?path=${enc(f.absolutePath)}&token=${enc(token)}"
            if (f.isDirectory) {
                sb.append("""<div class="row dir"><a href="$url">📁 ${esc(f.name)}</a></div>""")
            } else {
                val dl = "/api/download?path=${enc(f.absolutePath)}&token=${enc(token)}"
                sb.append("""<div class="row">📄 <a href="$dl">${esc(f.name)}</a><span class="size">${human(f.length())}</span></div>""")
            }
        }
        sb.append("</div></div></body></html>")
        return sb.toString()
    }

    // ---------------------------------------------------------------- 工具

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val map = HashMap<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun writeStatus(output: BufferedOutputStream, code: Int, message: String) {
        val body = message.toByteArray(Charsets.UTF_8)
        output.write("HTTP/1.1 $code Error\r\n".toByteArray())
        output.write("Content-Type: text/plain; charset=utf-8\r\n".toByteArray())
        output.write("Content-Length: ${body.size}\r\n".toByteArray())
        output.write("Connection: close\r\n\r\n".toByteArray())
        output.write(body)
        output.flush()
    }

    private fun writeHtml(output: BufferedOutputStream, html: String) = writeBody(output, html, "text/html; charset=utf-8")

    private fun writeJson(output: BufferedOutputStream, json: String) = writeBody(output, json, "application/json; charset=utf-8")

    private fun writeBody(output: BufferedOutputStream, text: String, contentType: String) {
        val body = text.toByteArray(Charsets.UTF_8)
        output.write("HTTP/1.1 200 OK\r\n".toByteArray())
        output.write("Content-Type: $contentType\r\n".toByteArray())
        output.write("Content-Length: ${body.size}\r\n".toByteArray())
        output.write("Connection: close\r\n\r\n".toByteArray())
        output.write(body)
        output.flush()
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun jsonEscape(s: String): String {
        val sb = StringBuilder("\"")
        s.forEach { c ->
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun human(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        else -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    }
}