package com.wifibridge.app

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wifibridge.app.data.FileEntry
import com.wifibridge.app.data.PaneKind
import com.wifibridge.app.data.Prefs
import com.wifibridge.app.data.RemoteInfo
import com.wifibridge.app.data.Side
import com.wifibridge.app.data.TransferItem
import com.wifibridge.app.data.TransferState
import com.wifibridge.app.local.FileKind
import com.wifibridge.app.local.FileKinds
import com.wifibridge.app.local.LocalFs
import com.wifibridge.app.local.ShareReceiver
import com.wifibridge.app.net.ApiClient
import com.wifibridge.app.transfer.TransferEngine
import com.wifibridge.app.transfer.TransferJob
import com.wifibridge.app.update.UpdateChecker
import com.wifibridge.app.update.UpdateInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** 单个栏位（左侧或右侧）的界面状态 */
data class PaneState(
    val kind: PaneKind,
    val path: String,
    val entries: List<FileEntry> = emptyList(),
    val parent: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val selected: Set<String> = emptySet(),
    val selectMode: Boolean = false,
    val isDrives: Boolean = false,
)

/**
 * 全局状态与动作中枢。
 * 不依赖 ViewModel 生命周期，Activity 重建后状态仍在。
 */
data class PendingResume(
    val jobs: List<TransferJob>,
    val srcKind: PaneKind,
    val index: Int,
    val count: Int,
)

object AppStore {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var prefsRef: Prefs? = null
    var prefs: Prefs
        get() = prefsRef ?: error("AppStore 尚未初始化")
        set(value) { prefsRef = value }

    var api: ApiClient? = null
        private set
    var engine: TransferEngine? = null
        private set

    var remote by mutableStateOf<RemoteInfo?>(null)
        private set
    var connecting by mutableStateOf(false)
        private set

    /** 是否已进入文件管理界面。为 false 时显示连接页 */
    var browsing by mutableStateOf(false)
        private set

    /** 连接电脑弹窗 */
    var connectDialog by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)

    var left by mutableStateOf(PaneState(PaneKind.LOCAL, ""))
        private set
    var right by mutableStateOf(PaneState(PaneKind.REMOTE, ""))
        private set

    var active by mutableStateOf(Side.LEFT)
    var transfers by mutableStateOf<List<TransferItem>>(emptyList())
        private set
    var transferBusy by mutableStateOf(false)
        private set

    var concurrency by mutableStateOf(4)

    private val idGen = AtomicLong(1)

    fun init(context: Context) {
        if (prefsRef != null) return
        val p = Prefs(context.applicationContext)
        prefs = p
        appCtx = context.applicationContext
        loadPending()
        concurrency = p.concurrency
        left = PaneState(PaneKind.LOCAL, startPath(p.leftPath))
        right = PaneState(PaneKind.LOCAL, startPath(p.rightPath))
        browsing = true
        autoCheckUpdate = p.autoCheckUpdate
        ballExpandUp = p.ballExpandUp
        ballSnap = p.ballSnap
        refresh(Side.LEFT)
        refresh(Side.RIGHT)
        // 能连就自动连上次那台电脑，不用再手动点
        if (p.autoConnect && p.lastToken.isNotEmpty() && p.lastHost.isNotEmpty()) {
            val cached = RemoteInfo(
                deviceName = "",
                version = "",
                platform = "",
                chunkSize = 4L * 1024 * 1024,
                readOnly = false,
                host = p.lastHost,
                port = p.lastPort,
                token = p.lastToken,
            )
            connect(cached) { ok ->
                if (ok) {
                    setKind(Side.RIGHT, PaneKind.REMOTE)
                    refresh(Side.RIGHT)
                }
            }
        }
    }

    private fun startPath(saved: String): String =
        if (saved.isNotEmpty() && java.io.File(saved).isDirectory) saved else LocalFs.primaryRoot()

    /** 记住每栏当前所在目录，下次打开直接回到这里 */
    fun persistPath(side: Side) {
        val s = pane(side)
        if (s.kind != PaneKind.LOCAL) return
        if (side == Side.LEFT) prefs.leftPath = s.path else prefs.rightPath = s.path
    }

    val ballX: Float get() = prefs.ballX
    val ballY: Float get() = prefs.ballY

    fun saveBall(x: Float, y: Float) {
        prefs.ballX = x
        prefs.ballY = y
    }

    // ------------------------------------------------------------ 连接管理

    fun connect(info: RemoteInfo, onDone: (Boolean) -> Unit) {
        connecting = true
        scope.launch {
            try {
                val client = ApiClient(info)
                val real = withContext(Dispatchers.IO) { client.fetchInfo() }
                api?.shutdown()
                api = client
                engine = TransferEngine(client)
                remote = real
                prefs.lastHost = info.host
                prefs.lastPort = info.port
                prefs.lastToken = info.token

                right = PaneState(PaneKind.REMOTE, "")
                refresh(Side.RIGHT)
                if (left.kind == PaneKind.LOCAL) {
                    left = PaneState(PaneKind.LOCAL, LocalFs.primaryRoot())
                    refresh(Side.LEFT)
                }
                consumePendingLocate()
                browsing = true
                onDone(true)
            } catch (e: Exception) {
                api?.shutdown()
                api = null
                engine = null
                remote = null
                toast = "连接失败：${e.message}"
                onDone(false)
            } finally {
                connecting = false
            }
        }
    }

    fun disconnect() {
        api?.shutdown()
        api = null
        engine = null
        remote = null
        // 断开后右侧栏退回本机，避免留下一个点不动的「电脑」栏
        right = PaneState(PaneKind.LOCAL, LocalFs.primaryRoot())
        refresh(Side.RIGHT)
    }

    /** 不连电脑，直接用本机文件管理：左右两栏都是本机 */
    fun enterLocalOnly() {
        browsing = true
        left = PaneState(PaneKind.LOCAL, LocalFs.primaryRoot())
        right = PaneState(PaneKind.LOCAL, LocalFs.primaryRoot())
        refresh(Side.LEFT)
        refresh(Side.RIGHT)
        consumePendingLocate()
    }

    // ------------------------------------------------------------ 栏位操作

    fun pane(side: Side): PaneState = if (side == Side.LEFT) left else right

    private fun update(side: Side, block: (PaneState) -> PaneState) {
        if (side == Side.LEFT) left = block(left) else right = block(right)
    }

    fun setKind(side: Side, kind: PaneKind) {
        if (kind == PaneKind.REMOTE && api == null) {
            // 还没连电脑：直接把连接弹窗推出来
            connectDialog = true
            return
        }
        val startPath = if (kind == PaneKind.LOCAL) LocalFs.primaryRoot() else ""
        update(side) {
            it.copy(
                kind = kind,
                path = startPath,
                entries = emptyList(),
                selected = emptySet(),
                selectMode = false,
                parent = null,
            )
        }
        refresh(side)
    }

    fun open(side: Side, entry: FileEntry) {
        if (!entry.isDir) {
            toast = "这是文件，长按可以操作它"
            return
        }
        update(side) { it.copy(path = entry.path, selected = emptySet(), selectMode = false) }
        refresh(side)
    }

    fun openPath(side: Side, path: String) {
        update(side) { it.copy(path = path, selected = emptySet(), selectMode = false) }
        refresh(side)
    }

    /** 该栏还能不能返回上级 */
    fun canGoUp(side: Side): Boolean {
        val state = pane(side)
        return if (state.kind == PaneKind.LOCAL) state.path.isNotEmpty() else state.parent != null
    }

    fun up(side: Side) {
        val current = pane(side)
        if (current.kind == PaneKind.LOCAL) {
            val parent = LocalFs.parentOf(current.path)
            if (parent == null) {
                update(side) { it.copy(path = "", entries = LocalFs.roots(), parent = null) }
            } else {
                openPath(side, parent)
            }
        } else {
            val parent = current.parent
            if (parent == null) {
                update(side) { it.copy(path = "", selected = emptySet()) }
                refresh(side)
            } else {
                openPath(side, parent)
            }
        }
    }

    fun refresh(side: Side) {
        val current = pane(side)
        update(side) { it.copy(loading = true, error = null) }
        scope.launch {
            try {
                when {
                    current.kind == PaneKind.LOCAL && current.path.isEmpty() -> {
                        update(side) {
                            it.copy(entries = LocalFs.roots(), loading = false, parent = null)
                        }
                    }
                    current.kind == PaneKind.LOCAL -> {
                        val entries = withContext(Dispatchers.IO) { LocalFs.list(current.path) }
                        update(side) {
                            it.copy(
                                entries = entries,
                                loading = false,
                                parent = LocalFs.parentOf(current.path),
                                isDrives = false,
                            )
                        }
                    }
                    else -> {
                        val client = api ?: throw IllegalStateException("尚未连接电脑")
                        val listing = client.list(current.path)
                        update(side) {
                            it.copy(
                                path = listing.path,
                                entries = listing.entries,
                                parent = listing.parent,
                                isDrives = listing.isDrives,
                                loading = false,
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                update(side) { it.copy(loading = false, error = e.message ?: "读取失败") }
            }
        }
    }

    // ------------------------------------------------------------ 选择与操作

    fun toggleSelect(side: Side, path: String) {
        update(side) {
            val selected = if (path in it.selected) it.selected - path else it.selected + path
            it.copy(selected = selected, selectMode = selected.isNotEmpty())
        }
    }

    /** 批量设置选择集（滑动框选用） */
    fun setSelection(side: Side, paths: Set<String>) {
        update(side) { it.copy(selected = paths, selectMode = paths.isNotEmpty()) }
    }

    fun setSelectMode(side: Side, on: Boolean) {
        update(side) { it.copy(selectMode = on, selected = if (on) it.selected else emptySet()) }
    }

    fun selectAll(side: Side) {
        update(side) { it.copy(selected = it.entries.map { e -> e.path }.toSet(), selectMode = true) }
    }

    private fun selectedEntries(side: Side): List<FileEntry> {
        val current = pane(side)
        return current.entries.filter { it.path in current.selected }
    }

    fun newFolder(side: Side, name: String) {
        val current = pane(side)
        if (current.path.isEmpty()) {
            toast = "请先进入一个目录"
            return
        }
        scope.launch {
            try {
                if (current.kind == PaneKind.LOCAL) {
                    withContext(Dispatchers.IO) {
                        LocalFs.mkdir(File(current.path, name).absolutePath)
                    }
                } else {
                    api?.mkdir(joinRemote(current.path, name))
                }
                toast = "已创建 $name"
                refresh(side)
            } catch (e: Exception) {
                toast = "创建失败：${e.message}"
            }
        }
    }

    fun rename(side: Side, entry: FileEntry, newName: String) {
        if (newName.isBlank() || newName == entry.name) return
        scope.launch {
            try {
                if (pane(side).kind == PaneKind.LOCAL) {
                    withContext(Dispatchers.IO) { LocalFs.rename(entry.path, newName) }
                } else {
                    api?.rename(entry.path, newName)
                }
                toast = "已重命名"
                refresh(side)
            } catch (e: Exception) {
                toast = "重命名失败：${e.message}"
            }
        }
    }

    fun deleteSelected(side: Side) {
        val entries = selectedEntries(side)
        if (entries.isEmpty()) {
            toast = "请先选择项目"
            return
        }
        scope.launch {
            try {
                if (pane(side).kind == PaneKind.LOCAL) {
                    withContext(Dispatchers.IO) { entries.forEach { LocalFs.delete(it.path) } }
                } else {
                    api?.delete(entries.map { it.path })
                }
                toast = "已删除 ${entries.size} 项"
                update(side) { it.copy(selected = emptySet(), selectMode = false) }
                refresh(side)
                refresh(other(side))
            } catch (e: Exception) {
                toast = "删除失败：${e.message}"
            }
        }
    }

    // ------------------------------------------------------------ 传输

    private fun other(side: Side): Side = if (side == Side.LEFT) Side.RIGHT else Side.LEFT

    fun copyToOther(side: Side) = transfer(side, move = false)

    fun moveToOther(side: Side) = transfer(side, move = true)

    private fun transfer(side: Side, move: Boolean) {
        val src = pane(side)
        val dst = pane(other(side))
        val entries = selectedEntries(side)
        if (entries.isEmpty()) {
            toast = "请先选择要" + (if (move) "移动" else "复制") + "的项目"
            return
        }
        if (dst.path.isEmpty()) {
            toast = "目标栏还没进入目录"
            return
        }
        if (transferBusy) {
            toast = "有传输任务正在执行"
            return
        }

        scope.launch {
            transferBusy = true
            try {
                when {
                    src.kind == PaneKind.LOCAL && dst.kind == PaneKind.LOCAL -> {
                        localToLocal(entries, dst.path, move)
                    }
                    src.kind == PaneKind.REMOTE && dst.kind == PaneKind.REMOTE -> {
                        val client = api ?: throw IllegalStateException("尚未连接")
                        val paths = entries.map { it.path }
                        if (move) client.move(paths, dst.path) else client.copy(paths, dst.path)
                    }
                    else -> {
                        val jobs = ArrayList<TransferJob>()
                        if (src.kind == PaneKind.REMOTE) {
                            entries.forEach { engine!!.planRemote(it, dst.path, jobs) }
                        } else {
                            entries.forEach { engine!!.planLocal(File(it.path), dst.path, jobs) }
                        }
                        executeJobs(jobs, src.kind)
                    }
                }
                toast = (if (move) "移动" else "复制") + "完成"
                if (move) update(side) { it.copy(selected = emptySet(), selectMode = false) }
                refresh(side)
                refresh(other(side))
            } catch (e: Exception) {
                toast = "传输失败：${e.message}"
            } finally {
                transferBusy = false
            }
        }
    }

    private suspend fun localToLocal(entries: List<FileEntry>, destDir: String, move: Boolean) {
        withContext(Dispatchers.IO) {
            entries.forEach { entry ->
                val src = File(entry.path)
                val target = File(LocalFs.suggestUnique(destDir, entry.name))
                if (move) {
                    if (!src.renameTo(target)) {
                        src.copyRecursively(target, overwrite = false)
                        src.deleteRecursively()
                    }
                } else {
                    src.copyRecursively(target, overwrite = false)
                }
            }
        }
    }

    private var lastFailed: Pair<List<TransferJob>, PaneKind>? = null

    private var appCtx: Context? = null

    /** 有值时界面弹「上次传输未完成」对话框 */
    var pendingResume by mutableStateOf<PendingResume?>(null)

    /** 正在传输中：此时不弹续传框，避免重复触发 */
    var transferRunning by mutableStateOf(false)

    /** 把未完成的任务写到磁盘：进程被杀也能在下次启动恢复 */
    private fun writePending(jobs: List<TransferJob>, srcKind: PaneKind, index: Int, count: Int) {
        if (jobs.isEmpty()) {
            clearPending()
            return
        }
        try {
            val arr = org.json.JSONArray()
            for (j in jobs) {
                val o = org.json.JSONObject()
                o.put("src", j.srcPath)
                o.put("dest", j.destPath)
                o.put("dir", j.isDir)
                o.put("size", j.size)
                o.put("name", j.name)
                arr.put(o)
            }
            val root = org.json.JSONObject()
            root.put("jobs", arr)
            root.put("remote", srcKind == PaneKind.REMOTE)
            root.put("index", index)
            root.put("count", count)
            prefs.pendingTransfer = root.toString()
            pendingResume = PendingResume(jobs, srcKind, index, count)
        } catch (e: Exception) {
            // 存不下就不存，不影响本次传输
        }
    }

    private fun loadPending() {
        val raw = prefs.pendingTransfer ?: return
        try {
            val root = org.json.JSONObject(raw)
            val arr = root.optJSONArray("jobs")
            if (arr == null || arr.length() == 0) {
                clearPending()
                return
            }
            val jobs = ArrayList<TransferJob>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                jobs.add(
                    TransferJob(
                        srcPath = o.getString("src"),
                        destPath = o.getString("dest"),
                        isDir = o.optBoolean("dir"),
                        size = o.optLong("size"),
                        name = o.optString("name"),
                    )
                )
            }
            pendingResume = PendingResume(
                jobs = jobs,
                srcKind = if (root.optBoolean("remote")) PaneKind.REMOTE else PaneKind.LOCAL,
                index = root.optInt("index", 1),
                count = root.optInt("count", jobs.size),
            )
        } catch (e: Exception) {
            clearPending()
        }
    }

    fun clearPending() {
        prefs.pendingTransfer = null
        pendingResume = null
    }

    /** 用户点「重传」：从断点继续 */
    fun resumePending() {
        if (transferRunning) return
        val p = pendingResume ?: return
        clearPending()
        appCtx?.let { com.wifibridge.app.service.TransferService.start(it) }
        scope.launch {
            try {
                runTransfer(p.jobs, p.srcKind)
            } catch (e: Exception) {
                // 不向外抛，避免崩溃
            }
        }
    }

    private suspend fun executeJobs(jobs: List<TransferJob>, srcKind: PaneKind) {
        // 传输期间挂前台服务，退到后台也不容易被系统回收
        appCtx?.let { com.wifibridge.app.service.TransferService.start(it) }
        try {
            runTransfer(jobs, srcKind)
        } finally {
            appCtx?.let { com.wifibridge.app.service.TransferService.stop(it) }
        }
    }

    private suspend fun runTransfer(jobs: List<TransferJob>, srcKind: PaneKind) {
        val fileJobs = jobs.filter { !it.isDir }
        // 先标记进行中，避免刚续传时又弹一次续传框
        transferRunning = true
        // 先把整批任务落盘：进程被系统清掉也能在下次启动恢复
        writePending(fileJobs, srcKind, 1, fileJobs.size)
        // 先建目录，避免文件写入时目标路径不存在
        for (job in jobs.filter { it.isDir }) {
            if (srcKind == PaneKind.REMOTE) {
                withContext(Dispatchers.IO) { File(job.destPath).mkdirs() }
            } else {
                api?.mkdir(job.destPath)
            }
        }

        // 逐个文件传：每个文件单独一条进度，完成后才开始下一个
        var index = 0
        var failed = false
        transferRunning = true
        for (job in fileJobs) {
            if (engine?.isCancelled == true) throw IllegalStateException("已取消")
            index++
            // 每开始一个文件就更新剩余清单，已完成的不再重复
            writePending(fileJobs.drop(index - 1), srcKind, index, fileJobs.size)
            val item = TransferItem(
                id = idGen.getAndIncrement(),
                name = job.name,
                total = job.size,
                state = TransferState.RUNNING,
                index = index,
                count = fileJobs.size,
            )
            transfers = transfers + item

            fun update(
                done: Long,
                speed: Long,
                state: TransferState = TransferState.RUNNING,
                message: String = "",
            ) {
                scope.launch {
                    transfers = transfers.map {
                        if (it.id == item.id) {
                            it.copy(
                                done = done,
                                speed = speed,
                                state = state,
                                message = message,
                            )
                        } else {
                            it
                        }
                    }
                }
            }

            try {
                if (srcKind == PaneKind.REMOTE) {
                    engine!!.downloadFile(
                        remotePath = job.srcPath,
                        size = job.size,
                        targetFile = File(job.destPath),
                        chunkSize = remote?.chunkSize ?: (4L * 1024 * 1024),
                        concurrency = concurrency,
                    ) { done, _, speed -> update(done, speed) }
                } else {
                    engine!!.uploadFile(
                        localFile = File(job.srcPath),
                        remoteTarget = job.destPath,
                        concurrency = concurrency,
                    ) { done, _, speed -> update(done, speed) }
                }
                update(job.size, 0, TransferState.DONE, "完成")
            } catch (e: Exception) {
                // 记下这个文件，重试时从断点继续
                lastFailed = listOf(job) to srcKind
                failed = true
                update(item.done, 0, TransferState.FAILED, e.message ?: "失败")
                // 不再向外抛：抛出去会变成未捕获异常，直接把应用崩掉
                break
            }
        }
        transferRunning = false
        // 全部成功才清记录；中断则保留，供下次启动续传
        if (!failed) clearPending()
    }

    /** 重试上一次失败的传输：分片已完成的会跳过，等于断点续传 */
    fun retryFailedTransfers() {
        val pending = lastFailed ?: return
        lastFailed = null
        transfers = transfers.filterNot { it.state == TransferState.FAILED }
        scope.launch {
            try {
                executeJobs(pending.first, pending.second)
            } catch (e: Exception) {
                // 兜底：任何异常都不能让应用崩溃
            }
        }
    }

    fun cancelTransfer() {
        engine?.cancel()
        scope.launch {
            kotlinx.coroutines.delay(300)
            engine?.reset()
        }
    }

    fun clearFinishedTransfers() {
        transfers = transfers.filter {
            it.state == TransferState.RUNNING || it.state == TransferState.QUEUED
        }
    }

    fun applyConcurrency(value: Int) {
        concurrency = value
        prefs.concurrency = value
    }

    // ------------------------------------------------------------ 打开文件

    /** 待展示的查看器目标，由界面消费 */
    var textViewer by mutableStateOf<File?>(null)
    var imageViewer by mutableStateOf<File?>(null)
    var audioPlayer by mutableStateOf<File?>(null)
    var apkInfoFile by mutableStateOf<File?>(null)
    var apkPicker by mutableStateOf(false)

    /** 未连接电脑时先记住要定位的文件，连接成功后自动跳过去 */
    private var pendingLocate: List<File>? = null

    /** 点击文件：按类型用内置查看器打开；APK 直接拉起安装器 */
    fun activateFile(context: Context, side: Side, entry: FileEntry) {
        if (pane(side).kind == PaneKind.REMOTE) {
            toast = "远程文件请先下载到手机再打开"
            return
        }
        val file = File(entry.path)
        if (!file.exists()) {
            toast = "文件不存在"
            return
        }
        when (FileKinds.of(entry.name)) {
            FileKind.TEXT -> textViewer = file
            FileKind.IMAGE -> imageViewer = file
            FileKind.AUDIO -> audioPlayer = file
            FileKind.APK -> apkInfoFile = file
            else -> openWith(context, file)
        }
    }

    fun install(context: Context, file: File) {
        try {
            FileKinds.install(context, file)
        } catch (e: Exception) {
            toast = "无法安装：${e.message}"
        }
    }

    fun openWith(context: Context, file: File) {
        try {
            FileKinds.openWith(context, file)
        } catch (e: Exception) {
            toast = "没有可以打开这类文件的应用"
        }
    }

    /** 处理其他应用「分享 / 打开方式」传进来的文件 */
    fun handleSharedIntent(context: Context, intent: Intent?) {
        if (intent == null) return
        scope.launch {
            val files = withContext(Dispatchers.IO) { ShareReceiver.resolve(context, intent) }
            if (files.isNotEmpty()) locateLocal(files)
        }
    }

    /** 定位到文件所在目录并选中它 */
    fun locateLocal(files: List<File>) {
        if (files.isEmpty()) return
        if (!browsing && remote == null) {
            pendingLocate = files
            toast = "已收到 ${files.size} 个文件，进入文件管理后自动定位"
            return
        }
        applyLocate(files)
    }

    private fun applyLocate(files: List<File>) {
        val first = files.first()
        active = Side.LEFT
        if (left.kind != PaneKind.LOCAL) setKind(Side.LEFT, PaneKind.LOCAL)
        val dir = first.parent ?: LocalFs.primaryRoot()
        update(Side.LEFT) {
            it.copy(
                path = dir,
                selected = files.map { f -> f.absolutePath }.toSet(),
                selectMode = false,
            )
        }
        refresh(Side.LEFT)
        toast = if (files.size > 1) "已定位（共 ${files.size} 个文件）" else "已定位：${first.name}"
    }

    fun consumePendingLocate() {
        val pending = pendingLocate ?: return
        pendingLocate = null
        applyLocate(pending)
    }

    // ------------------------------------------------------------ 自更新

    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateDownloading by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf(0f)
        private set
    var updateMessage by mutableStateOf<String?>(null)

    fun dismissUpdate() {
        updateInfo = null
    }

    /** silent=true 时不打扰用户（启动时后台检查），false 时把结果反馈到界面 */
    var autoCheckUpdate by mutableStateOf(true)
    var ballExpandUp by mutableStateOf(true)
    var ballSnap by mutableStateOf(true)
    var updateDialog by mutableStateOf(false)

    fun checkUpdate(context: Context, silent: Boolean = true) {
        if (silent && !autoCheckUpdate) return
        if (!UpdateChecker.isConfigured() || updateChecking) {
            if (!silent) updateMessage = "未配置更新仓库"
            return
        }
        updateChecking = true
        updateMessage = null
        scope.launch {
            try {
                val info = UpdateChecker.check(context)
                updateInfo = info
                if (info != null && silent) updateDialog = true
                if (info == null && !silent) {
                    updateMessage = "已是最新版本 ${UpdateChecker.currentVersion(context)}"
                }
            } catch (e: Exception) {
                if (!silent) updateMessage = "检查失败：${e.message}"
            } finally {
                updateChecking = false
            }
        }
    }

    fun downloadUpdate(context: Context) {
        val info = updateInfo ?: return
        if (updateDownloading) return
        scope.launch {
            updateDownloading = true
            updateProgress = 0f
            updateMessage = null
            try {
                val apk = UpdateChecker.download(context, info) { done, total ->
                    val p = if (total > 0) done.toFloat() / total else 0f
                    scope.launch { updateProgress = p }
                }
                if (!UpdateChecker.canInstall(context)) {
                    UpdateChecker.openInstallPermission(context)
                    updateMessage = "请先允许本应用安装未知应用，然后回来再点一次更新"
                } else {
                    UpdateChecker.install(context, apk)
                    updateMessage = null
                }
            } catch (e: Exception) {
                updateMessage = "更新失败：${e.message}"
            } finally {
                updateDownloading = false
            }
        }
    }

    private fun joinRemote(base: String, name: String): String =
        if (base.isEmpty()) name else base.trimEnd('/', '\\') + "/" + name
}