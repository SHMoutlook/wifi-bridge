package com.wifibridge.app.net

import android.content.Context
import android.net.wifi.WifiManager
import com.wifibridge.app.data.DiscoveredHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

/**
 * 局域网自动发现：向本网段广播探测包，电脑端会回一条带设备名与令牌的 JSON。
 * 这样手机端不用手输 IP，也不用扫码。
 */
object Discovery {

    private const val PROBE = "WIFIBRIDGE_PROBE"

    suspend fun scan(
        context: Context,
        port: Int = 8788,
        durationMs: Long = 2200,
    ): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("wifibridge")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val results = LinkedHashMap<String, DiscoveredHost>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 300
            }
            val payload = PROBE.toByteArray()

            broadcastTargets().forEach { addr ->
                runCatching {
                    val ip = InetAddress.getByName(addr)
                    socket.send(DatagramPacket(payload, payload.size, ip, port))
                }
            }

            val deadline = System.currentTimeMillis() + durationMs
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val obj = runCatching { JSONObject(text) }.getOrNull() ?: continue
                    if (obj.optString("app") != "wifibridge") continue
                    val host = DiscoveredHost(
                        deviceName = obj.optString("name", "电脑"),
                        host = packet.address.hostAddress ?: continue,
                        port = obj.optInt("port", 8787),
                        token = obj.optString("token", ""),
                        version = obj.optString("version", ""),
                    )
                    results["${host.host}:${host.port}"] = host
                } catch (_: java.net.SocketTimeoutException) {
                    // 正常超时，继续等待
                }
            }
        } catch (_: Exception) {
            // 网络不可用，返回已发现的结果
        } finally {
            runCatching { socket?.close() }
            runCatching { lock?.release() }
        }
        results.values.toList()
    }

    /** 收集所有网卡的广播地址，只发 255.255.255.255 在部分路由上不通 */
    private fun broadcastTargets(): Set<String> {
        val targets = linkedSetOf("255.255.255.255")
        runCatching {
            Collections.list(NetworkInterface.getNetworkInterfaces()).forEach { nif ->
                if (!nif.isUp || nif.isLoopback) return@forEach
                nif.interfaceAddresses.forEach { addr ->
                    addr.broadcast?.hostAddress?.let { targets.add(it) }
                }
            }
        }
        return targets
    }
}