package com.wifibridge.app.data

import android.content.Context

/** 轻量配置存储：记住上次连接的地址与令牌、共享服务端口 */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("wifibridge", Context.MODE_PRIVATE)

    var lastHost: String
        get() = sp.getString("host", "") ?: ""
        set(value) = sp.edit().putString("host", value).apply()

    var lastPort: Int
        get() = sp.getInt("port", 8787)
        set(value) = sp.edit().putInt("port", value).apply()

    var lastToken: String
        get() = sp.getString("token", "") ?: ""
        set(value) = sp.edit().putString("token", value).apply()

    var sharePort: Int
        get() = sp.getInt("sharePort", 8797)
        set(value) = sp.edit().putInt("sharePort", value).apply()

    var shareToken: String
        get() = sp.getString("shareToken", "") ?: ""
        set(value) = sp.edit().putString("shareToken", value).apply()

    var concurrency: Int
        get() = sp.getInt("concurrency", 4)
        set(value) = sp.edit().putInt("concurrency", value).apply()

    /** 悬浮球上次停的位置 */
    var ballX: Float
        get() = sp.getFloat("ballX", 0f)
        set(value) = sp.edit().putFloat("ballX", value).apply()

    var ballY: Float
        get() = sp.getFloat("ballY", 0f)
        set(value) = sp.edit().putFloat("ballY", value).apply()

    /** 上次停留的目录（本机） */
    var leftPath: String
        get() = sp.getString("leftPath", "") ?: ""
        set(value) = sp.edit().putString("leftPath", value).apply()

    var rightPath: String
        get() = sp.getString("rightPath", "") ?: ""
        set(value) = sp.edit().putString("rightPath", value).apply()

    /** 打开就自动连上次的电脑 */
    var autoConnect: Boolean
        get() = sp.getBoolean("autoConnect", true)
        set(value) = sp.edit().putBoolean("autoConnect", value).apply()

    /** 打开就检查更新并弹窗 */
    var autoCheckUpdate: Boolean
        get() = sp.getBoolean("autoCheckUpdate", true)
        set(value) = sp.edit().putBoolean("autoCheckUpdate", value).apply()

    /** 工具球默认向上展开（空间不够时自动反向） */
    var ballExpandUp: Boolean
        get() = sp.getBoolean("ballExpandUp", true)
        set(value) = sp.edit().putBoolean("ballExpandUp", value).apply()

    /** 上一次未完成的传输（JSON），用于下次启动时提示续传 */
    var pendingTransfer: String?
        get() = sp.getString("pendingTransfer", null)
        set(value) = sp.edit().putString("pendingTransfer", value).apply()

    /** 松手后悬浮球自动吸附到左右边缘 */
    var ballSnap: Boolean
        get() = sp.getBoolean("ballSnap", true)
        set(value) = sp.edit().putBoolean("ballSnap", value).apply()
}