package com.wifibridge.app.data

/** 单个文件或目录条目，远程与本地共用同一结构 */
data class FileEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
)

/** 一次目录列举的结果 */
data class DirListing(
    val path: String,
    val parent: String?,
    val isDrives: Boolean,
    val entries: List<FileEntry>,
)

/** 常用位置快捷入口 */
data class Shortcut(
    val label: String,
    val path: String,
)

/** 已连接的电脑信息 */
data class RemoteInfo(
    val deviceName: String,
    val version: String,
    val platform: String,
    val chunkSize: Long,
    val readOnly: Boolean,
    val host: String,
    val port: Int,
    val token: String,
    val shortcuts: List<Shortcut> = emptyList(),
) {
    val baseUrl: String get() = "http://$host:$port"
}

/** 局域网自动发现到的设备 */
data class DiscoveredHost(
    val deviceName: String,
    val host: String,
    val port: Int,
    val token: String,
    val version: String,
)

/** 上传初始化结果 */
data class UploadInit(
    val uploadId: String,
    val chunkSize: Long,
    val totalChunks: Int,
    val received: Set<Int>,
)

/** 栏位位置：左栏或右栏 */
enum class Side { LEFT, RIGHT }

/** 栏位数据来源：手机本地或电脑 */
enum class PaneKind { LOCAL, REMOTE }

enum class TransferState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class TransferItem(
    val id: Long,
    val name: String,
    val total: Long,
    val done: Long = 0,
    val speed: Long = 0,
    val state: TransferState = TransferState.QUEUED,
    /** 当前第几个文件 / 本批共几个 */
    val index: Int = 0,
    val count: Int = 0,
    val message: String = "",
) {
    val progress: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}