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
}