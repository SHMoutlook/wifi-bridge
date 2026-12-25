package com.wifibridge.app.net

import com.wifibridge.app.data.DirListing
import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.data.RemoteInfo
import com.wifibridge.app.data.Shortcut
import com.wifibridge.app.data.UploadInit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 电脑端 REST 客户端。
 * 所有耗时调用都切到 IO 线程，UI 层直接 await 即可。
 */
class ApiClient(private val info: RemoteInfo) {

    private val token: String = info.token
    private val base: String = info.baseUrl.trimEnd('/')

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .dispatcher(Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 32
        })
        .build()

    private fun url(path: String, vararg params: Pair<String, String>): HttpUrl {
        val builder = (base + path).toHttpUrl().newBuilder()
        params.forEach { builder.addQueryParameter(it.first, it.second) }
        return builder.build()
    }

    private fun newRequest(path: String, vararg params: Pair<String, String>): Request.Builder =
        Request.Builder().url(url(path, *params)).header("X-Token", token)

    private fun parseOk(res: Response): JSONObject {
        val text = res.body?.string().orEmpty()
        if (!res.isSuccessful) throw IOException("HTTP ${res.code} ${text.take(200)}")
        val obj = if (text.isBlank()) JSONObject() else JSONObject(text)
        if (!obj.optBoolean("ok", true)) throw IOException(obj.optString("error", "未知错误"))
        return obj
    }

    private fun postJson(path: String, body: JSONObject): JSONObject {
        val req = newRequest(path)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        client.newCall(req).execute().use { return parseOk(it) }
    }

    // ------------------------------------------------------------------ 基础

    suspend fun fetchInfo(): RemoteInfo = withContext(Dispatchers.IO) {
        val req = newRequest("/api/info").get().build()
        client.newCall(req).execute().use { res ->
            val obj = parseOk(res)
            val shortcuts = ArrayList<Shortcut>()
            obj.optJSONArray("knownFolders")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val path = o.optString("path")
                    if (path.isBlank()) continue
                    shortcuts.add(Shortcut(o.optString("name", "位置"), path))
                }
            }
            info.copy(
                deviceName = obj.optString("deviceName", info.deviceName),
                version = obj.optString("version", ""),
                platform = obj.optString("platform", ""),
                chunkSize = obj.optLong("chunkSize", 4L * 1024 * 1024),
                readOnly = obj.optBoolean("readOnly", false),
                shortcuts = shortcuts,
            )
        }
    }

    suspend fun list(path: String): DirListing = withContext(Dispatchers.IO) {
        val req = if (path.isEmpty()) {
            newRequest("/api/list").get().build()
        } else {
            newRequest("/api/list", "path" to path).get().build()
        }
        client.newCall(req).execute().use { res ->
            val obj = parseOk(res)
            val arr = obj.optJSONArray("entries") ?: JSONArray()
            val entries = ArrayList<FileEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                entries.add(
                    FileEntry(
                        name = e.optString("name"),
                        path = e.optString("path"),
                        isDir = e.optString("type") == "dir",
                        size = e.optLong("size", 0),
                        mtime = e.optLong("mtime", 0),
                    )
                )
            }
            DirListing(
                path = obj.optString("path", ""),
                parent = if (obj.isNull("parent")) null else obj.optString("parent"),
                isDrives = obj.optBoolean("isDrives", false),
                entries = entries,
            )
        }
    }

    // -------------------------------------------------------------- 文件操作

    suspend fun mkdir(path: String) = withContext(Dispatchers.IO) {
        postJson("/api/mkdir", JSONObject().put("path", path)); Unit
    }

    suspend fun rename(path: String, newName: String) = withContext(Dispatchers.IO) {
        postJson("/api/rename", JSONObject().put("path", path).put("name", newName)); Unit
    }

    suspend fun move(targets: List<String>, dest: String) = withContext(Dispatchers.IO) {
        postJson("/api/move", JSONObject().put("targets", JSONArray(targets)).put("dest", dest)); Unit
    }

    suspend fun copy(targets: List<String>, dest: String) = withContext(Dispatchers.IO) {
        postJson("/api/copy", JSONObject().put("targets", JSONArray(targets)).put("dest", dest)); Unit
    }

    suspend fun delete(targets: List<String>) = withContext(Dispatchers.IO) {
        postJson("/api/delete", JSONObject().put("targets", JSONArray(targets))); Unit
    }

    // ------------------------------------------------------------------ 下载

    /** 同步拉取一段字节范围，调用方负责并发与写盘 */
    fun openRange(path: String, start: Long, endInclusive: Long): Response {
        val req = newRequest("/api/download", "path" to path)
            .header("Range", "bytes=$start-$endInclusive")
            .get()
            .build()
        val res = client.newCall(req).execute()
        if (res.code != 206 && res.code != 200) {
            res.close()
            throw IOException("下载失败 HTTP ${res.code}")
        }
        return res
    }

    // ------------------------------------------------------------------ 上传

    suspend fun uploadInit(path: String, size: Long, mtime: Long): UploadInit =
        withContext(Dispatchers.IO) {
            val obj = postJson(
                "/api/upload/init",
                JSONObject().put("path", path).put("size", size).put("mtime", mtime)
            )
            val received = HashSet<Int>()
            obj.optJSONArray("received")?.let { arr ->
                for (i in 0 until arr.length()) received.add(arr.getInt(i))
            }
            UploadInit(
                uploadId = obj.getString("uploadId"),
                chunkSize = obj.optLong("chunkSize", 4L * 1024 * 1024),
                totalChunks = obj.optInt("totalChunks", 1),
                received = received,
            )
        }

    /** 同步上传一片，供并发 worker 直接调用 */
    fun uploadChunkSync(uploadId: String, index: Int, bytes: ByteArray) {
        val req = newRequest("/api/upload/chunk", "uploadId" to uploadId, "index" to index.toString())
            .put(bytes.toRequestBody(BINARY))
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("分片 $index 上传失败 HTTP ${res.code}")
        }
    }

    suspend fun uploadComplete(uploadId: String, path: String, size: Long) =
        withContext(Dispatchers.IO) {
            postJson(
                "/api/upload/complete",
                JSONObject().put("uploadId", uploadId).put("path", path).put("size", size)
            )
            Unit
        }

    fun shutdown() {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private val BINARY = "application/octet-stream".toMediaType()
    }
}