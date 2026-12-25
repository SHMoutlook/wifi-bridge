package com.wifibridge.app.transfer

import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.net.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/** 一个待执行的传输单元：目录只用于创建目标目录 */
data class TransferJob(
    val srcPath: String,
    val destPath: String,
    val isDir: Boolean,
    val size: Long,
    val name: String,
)

/**
 * 断点续传 + 多线程分块传输引擎。
 *
 * 下载：以固定分片并发 Range 请求，落盘到 .wbpart 并按分片序号记录进度，
 *       中断后重跑同一文件会自动跳过已完成分片。
 * 上传：进度由电脑端保存，重新 init 时服务端回报已收分片，只补缺的片。
 */
class TransferEngine(private val api: ApiClient) {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun reset() {
        cancelled = false
    }

    val isCancelled: Boolean get() = cancelled

    // ---------------------------------------------------------------- 目录展开

    suspend fun planRemote(entry: FileEntry, destDir: String, out: MutableList<TransferJob>) {
        if (entry.isDir) {
            val dest = localJoin(destDir, entry.name)
            out.add(TransferJob(entry.path, dest, true, 0, entry.name))
            val listing = api.list(entry.path)
            for (child in listing.entries) planRemote(child, dest, out)
        } else {
            out.add(TransferJob(entry.path, localJoin(destDir, entry.name), false, entry.size, entry.name))
        }
    }

    fun planLocal(file: File, remoteDir: String, out: MutableList<TransferJob>) {
        if (file.isDirectory) {
            val dest = remoteJoin(remoteDir, file.name)
            out.add(TransferJob(file.absolutePath, dest, true, 0, file.name))
            file.listFiles()?.forEach { planLocal(it, dest, out) }
        } else {
            out.add(
                TransferJob(
                    file.absolutePath,
                    remoteJoin(remoteDir, file.name),
                    false,
                    file.length(),
                    file.name,
                )
            )
        }
    }

    // ------------------------------------------------------------------ 下载

    suspend fun downloadFile(
        remotePath: String,
        size: Long,
        targetFile: File,
        chunkSize: Long,
        concurrency: Int,
        onProgress: (done: Long, total: Long, speed: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val parent = targetFile.parentFile ?: throw IOException("目标目录无效")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("无法创建目录: $parent")
        if (cancelled) throw IOException("已取消")

        if (size == 0L) {
            targetFile.writeBytes(ByteArray(0))
            onProgress(0, 0, 0)
            return@withContext
        }

        val part = File(parent, targetFile.name + ".wbpart")
        val meta = File(parent, targetFile.name + ".wbpart.json")
        val totalChunks = ((size + chunkSize - 1) / chunkSize).toInt()

        if (!part.exists() && meta.exists()) meta.delete()
        if (part.exists() && part.length() != size) {
            part.delete()
            meta.delete()
        }

        val completed = loadCompleted(meta, size, totalChunks)
        RandomAccessFile(part, "rw").use { it.setLength(size) }

        val pending = (0 until totalChunks).filter { it !in completed }
        val done = AtomicLong(completed.sumOf { chunkLength(it, chunkSize, size) })
        val cursor = AtomicInteger(0)
        val meter = RateMeter()
        val lock = Any()
        var lastPersist = System.currentTimeMillis()

        fun persist() {
            synchronized(lock) {
                writeCompleted(meta, size, completed)
                lastPersist = System.currentTimeMillis()
            }
        }

        fun downloadWorker() {
            RandomAccessFile(part, "rw").use { raf ->
                while (!cancelled) {
                    val slot = cursor.getAndIncrement()
                    if (slot >= pending.size) break
                    val index = pending[slot]
                    val start = index * chunkSize
                    val endInclusive = min(start + chunkSize, size) - 1
                    try {
                        api.openRange(remotePath, start, endInclusive).use { res ->
                            val input = res.body?.byteStream() ?: throw IOException("响应体为空")
                            val buf = ByteArray(256 * 1024)
                            raf.seek(start)
                            readLoop@ while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break@readLoop
                                if (cancelled) break@readLoop
                                raf.write(buf, 0, n)
                                val current = done.addAndGet(n.toLong())
                                val speed = meter.tick(current)
                                if (speed >= 0) onProgress(current, size, speed)
                            }
                        }
                        synchronized(lock) { completed.add(index) }
                        if (System.currentTimeMillis() - lastPersist > 600) persist()
                    } catch (err: IOException) {
                        if (cancelled) break
                        throw err
                    }
                }
            }
        }

        try {
            val workers = min(concurrency, pending.size).coerceAtLeast(1)
            val threads = (0 until workers).map {
                Thread { downloadWorker() }.apply { isDaemon = true }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join() }
        } finally {
            persist()
        }

        if (cancelled) throw IOException("已取消")
        if (completed.size != totalChunks) {
            throw IOException("分片不完整：${completed.size}/$totalChunks")
        }

        if (targetFile.exists()) targetFile.delete()
        if (!part.renameTo(targetFile)) throw IOException("无法重命名临时文件")
        meta.delete()
        onProgress(size, size, meter.lastSpeed)
    }

    // ------------------------------------------------------------------ 上传

    suspend fun uploadFile(
        localFile: File,
        remoteTarget: String,
        concurrency: Int,
        onProgress: (done: Long, total: Long, speed: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (cancelled) throw IOException("已取消")
        val size = localFile.length()
        val init = api.uploadInit(remoteTarget, size, localFile.lastModified())
        val chunkSize = init.chunkSize
        val totalChunks = init.totalChunks

        val pending = (0 until totalChunks).filter { it !in init.received }
        val done = AtomicLong(init.received.sumOf { chunkLength(it, chunkSize, size) })
        val cursor = AtomicInteger(0)
        val meter = RateMeter()

        fun uploadWorker() {
            RandomAccessFile(localFile, "r").use { raf ->
                while (!cancelled) {
                    val slot = cursor.getAndIncrement()
                    if (slot >= pending.size) break
                    val index = pending[slot]
                    val start = index * chunkSize
                    val len = chunkLength(index, chunkSize, size).toInt()
                    val buf = ByteArray(len)
                    raf.seek(start)
                    raf.readFully(buf)
                    api.uploadChunkSync(init.uploadId, index, buf)
                    val current = done.addAndGet(len.toLong())
                    val speed = meter.tick(current)
                    if (speed >= 0) onProgress(current, size, speed)
                }
            }
        }

        if (pending.isNotEmpty() && size > 0) {
            val workers = min(concurrency, pending.size).coerceAtLeast(1)
            val threads = (0 until workers).map {
                Thread { uploadWorker() }.apply { isDaemon = true }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join() }
        }

        if (cancelled) throw IOException("已取消")
        api.uploadComplete(init.uploadId, remoteTarget, size)
        onProgress(size, size, meter.lastSpeed)
    }

    // ------------------------------------------------------------------ 工具

    private fun chunkLength(index: Int, chunkSize: Long, total: Long): Long {
        val start = index * chunkSize
        return (min(start + chunkSize, total) - start).coerceAtLeast(0)
    }

    private fun loadCompleted(meta: File, size: Long, totalChunks: Int): MutableSet<Int> {
        if (!meta.isFile) return HashSet()
        return runCatching {
            val obj = JSONObject(meta.readText())
            if (obj.optLong("total") != size) return HashSet()
            val arr = obj.optJSONArray("chunks") ?: JSONArray()
            val set = HashSet<Int>()
            for (i in 0 until arr.length()) {
                val v = arr.getInt(i)
                if (v in 0 until totalChunks) set.add(v)
            }
            set
        }.getOrElse { HashSet() }
    }

    private fun writeCompleted(meta: File, size: Long, completed: Set<Int>) {
        runCatching {
            val arr = JSONArray()
            completed.sorted().forEach { arr.put(it) }
            meta.writeText(JSONObject().put("total", size).put("chunks", arr).toString())
        }
    }

    companion object {
        fun localJoin(base: String, name: String): String =
            if (base.endsWith(File.separator)) base + name else base + File.separator + name

        fun remoteJoin(base: String, name: String): String =
            if (base.isEmpty()) name else base.trimEnd('/', '\\') + "/" + name
    }
}

/** 速率计量：每 120ms 汇报一次，避免 UI 过度刷新 */
private class RateMeter {
    private var lastTime = System.currentTimeMillis()
    private var lastBytes = 0L

    var lastSpeed: Long = 0
        private set

    /** 返回 -1 表示本帧不汇报 */
    fun tick(currentBytes: Long): Long {
        val now = System.currentTimeMillis()
        val dt = now - lastTime
        if (dt < 120) return -1
        val speed = ((currentBytes - lastBytes) * 1000) / dt
        lastTime = now
        lastBytes = currentBytes
        lastSpeed = speed
        return speed
    }
}