'use strict';

const dgram = require('dgram');
const os = require('os');

const PROBE = 'WIFIBRIDGE_PROBE';

/** 取本机所有 IPv4 局域网地址，用于打印连接地址 */
function lanAddresses() {
  const result = [];
  const ifaces = os.networkInterfaces();
  for (const name of Object.keys(ifaces)) {
    for (const info of ifaces[name] || []) {
      if (info.family === 'IPv4' && !info.internal) {
        result.push({ iface: name, address: info.address, netmask: info.netmask });
      }
    }
  }
  return result;
}

/**
 * UDP 自动发现：手机端广播 PROBE，本机回一条 JSON。
 * 这样手机不用手输 IP，也不需要摄像头扫码。
 */
function startDiscovery({ port, info, onLog }) {
  const socket = dgram.createSocket({ type: 'udp4', reuseAddr: true });

  socket.on('error', (err) => {
    if (onLog) onLog(`[discovery] UDP 异常: ${err.message}`);
    try {
      socket.close();
    } catch (_) {
      /* 已关闭 */
    }
  });

  socket.on('message', (msg, rinfo) => {
    if (msg.toString().trim() !== PROBE) return;
    const payload = Buffer.from(JSON.stringify(info), 'utf8');
    socket.send(payload, rinfo.port, rinfo.address, () => {});
  });

  socket.bind(port, () => {
    try {
      socket.setBroadcast(true);
    } catch (_) {
      /* 部分网卡不支持广播，忽略 */
    }
    if (onLog) onLog(`[discovery] UDP ${port} 监听中，等待手机探测`);
  });

  return socket;
}

module.exports = { startDiscovery, lanAddresses, PROBE };