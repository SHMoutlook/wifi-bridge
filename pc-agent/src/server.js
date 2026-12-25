'use strict';

const http = require('http');
const fs = require('fs');
const fsp = fs.promises;
const path = require('path');
const os = require('os');
const { URL } = require('url');

const { ensureConfig } = require('./config');
const fsx = require('./fsx');
const transfer = require('./transfer');
const { startDiscovery, lanAddresses } = require('./discovery');

const VERSION = '0.1.0';
const PUBLIC_DIR = path.join(__dirname, '..', 'public');

let cfg;
try {
  cfg = ensureConfig();
} catch (err) {
  console.error('');
  console.error('  [启动失败] 无法读取或写入 config.json');
  console.error('  原因:', err.message);
  console.error('  请检查目录是否可写:', __dirname);
  console.error('');
  process.exit(1);
}

function log(...args) {
  const t = new Date().toTimeString().slice(0, 8);
  console.log(`[${t}]`, ...args);
}

function sendJson(res, code, obj) {
  const body = Buffer.from(JSON.stringify(obj), 'utf8');
  res.writeHead(code, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': String(body.length),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function fail(res, code, message) {
  sendJson(res, code, { ok: false, error: message });
}

function readJsonBody(req, limitBytes = 1024 * 1024) {
  return new Promise((resolve, reject) => {
    const parts = [];
    let size = 0;
    req.on('data', (buf) => {
      size += buf.length;
      if (size > limitBytes) {
        reject(new Error('请求体过大'));
        req.destroy();
        return;
      }
      parts.push(buf);
    });
    req.on('end', () => {
      if (parts.length === 0) return resolve({});
      try {
        resolve(JSON.parse(Buffer.concat(parts).toString('utf8')));
      } catch (err) {
        reject(new Error('JSON 解析失败: ' + err.message));
      }
    });
    req.on('error', reject);
  });
}

function ensureWritable(res) {
  if (cfg.readOnly) {
    fail(res, 403, '服务处于只读模式');
    return false;
  }
  return true;
}

/** 目标已存在时自动加序号，避免覆盖 */
async function uniqueTarget(dir, name) {
  const ext = path.extname(name);
  const base = path.basename(name, ext);
  let candidate = path.join(dir, name);
  let i = 1;
  while (fs.existsSync(candidate)) {
    candidate = path.join(dir, `${base} (${i})${ext}`);
    i += 1;
  }
  return candidate;
}

function checkToken(reqUrl, req) {
  const header = req.headers['x-token'];
  if (typeof header === 'string' && header === cfg.token) return true;
  const fromQuery = reqUrl.searchParams.get('token');
  return fromQuery === cfg.token;
}

// ---------------------------------------------------------------- 路由处理

async function handleInfo(req, res) {
  sendJson(res, 200, {
    ok: true,
    app: 'wifibridge',
    version: VERSION,
    deviceName: cfg.deviceName,
    platform: `${process.platform} ${os.release()}`,
    readOnly: cfg.readOnly,
    roots: cfg.roots.length > 0 ? cfg.roots : null,
    chunkSize: cfg.chunkSize,
    drives: fsx.listDrives(),
  });
}

async function handleList(req, res, url) {
  const rawPath = url.searchParams.get('path') || '';

  if (rawPath === '') {
    const drives = fsx.listDrives();
    return sendJson(res, 200, {
      ok: true,
      path: '',
      parent: null,
      isDrives: true,
      entries: drives.map((d) => ({
        name: d.name,
        path: d.path,
        type: 'dir',
        size: 0,
        mtime: 0,
        hidden: false,
      })),
    });
  }

  const safe = fsx.resolveSafe(rawPath, cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);

  const st = await fsp.stat(safe.path).catch(() => null);
  if (!st) return fail(res, 404, '目录不存在: ' + safe.path);
  if (!st.isDirectory()) return fail(res, 400, '不是目录: ' + safe.path);

  const entries = await fsx.listDir(safe.path);
  sendJson(res, 200, {
    ok: true,
    path: safe.path,
    parent: fsx.parentOf(safe.path),
    isDrives: false,
    entries,
  });
}

async function handleMkdir(req, res) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const safe = fsx.resolveSafe(body.path, cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);
  await fsp.mkdir(safe.path, { recursive: true });
  sendJson(res, 200, { ok: true, path: safe.path });
}

async function handleRename(req, res) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const safe = fsx.resolveSafe(body.path, cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);
  if (!body.name || /[\\/:*?"<>|]/.test(body.name)) return fail(res, 400, '目标名称非法');

  const target = path.join(path.dirname(safe.path), body.name);
  if (fs.existsSync(target)) return fail(res, 409, '同名文件已存在');
  await fsp.rename(safe.path, target);
  sendJson(res, 200, { ok: true, path: target });
}

async function handleMoveOrCopy(req, res, isCopy) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const targets = Array.isArray(body.targets) ? body.targets : [];
  if (targets.length === 0) return fail(res, 400, '缺少 targets');

  const destSafe = fsx.resolveSafe(body.dest, cfg.roots);
  if (!destSafe.ok) return fail(res, 400, destSafe.error);
  const destStat = await fsp.stat(destSafe.path).catch(() => null);
  if (!destStat || !destStat.isDirectory()) return fail(res, 400, '目标目录不存在');

  const done = [];
  const errors = [];
  for (const item of targets) {
    const srcSafe = fsx.resolveSafe(item, cfg.roots);
    if (!srcSafe.ok) {
      errors.push({ path: item, error: srcSafe.error });
      continue;
    }
    try {
      let target = path.join(destSafe.path, path.basename(srcSafe.path));
      if (target === srcSafe.path) {
        errors.push({ path: item, error: '源与目标相同' });
        continue;
      }
      if (fs.existsSync(target)) target = await uniqueTarget(destSafe.path, path.basename(srcSafe.path));
      if (isCopy) {
        await fsx.copyRecursive(srcSafe.path, target);
      } else {
        await fsp.rename(srcSafe.path, target);
      }
      done.push(target);
    } catch (err) {
      errors.push({ path: item, error: err.message });
    }
  }
  sendJson(res, 200, { ok: errors.length === 0, done, errors });
}

async function handleDelete(req, res) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const targets = Array.isArray(body.targets) ? body.targets : [];
  if (targets.length === 0) return fail(res, 400, '缺少 targets');

  const done = [];
  const errors = [];
  for (const item of targets) {
    const safe = fsx.resolveSafe(item, cfg.roots);
    if (!safe.ok) {
      errors.push({ path: item, error: safe.error });
      continue;
    }
    try {
      await fsp.rm(safe.path, { recursive: true, force: true });
      done.push(safe.path);
    } catch (err) {
      errors.push({ path: item, error: err.message });
    }
  }
  sendJson(res, 200, { ok: errors.length === 0, done, errors });
}

async function handleDownload(req, res, url) {
  const safe = fsx.resolveSafe(url.searchParams.get('path'), cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);

  const st = await fsp.stat(safe.path).catch(() => null);
  if (!st) return fail(res, 404, '文件不存在');
  if (st.isDirectory()) return fail(res, 400, '目录不支持下载');

  transfer.sendDownload(req, res, safe.path, st, cfg.chunkSize);
}

async function handleUploadInit(req, res) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const safe = fsx.resolveSafe(body.path, cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);
  if (typeof body.size !== 'number' || body.size < 0) return fail(res, 400, 'size 非法');

  const result = await transfer.uploadInit({
    absPath: safe.path,
    size: body.size,
    mtime: body.mtime || 0,
    chunkSize: cfg.chunkSize,
  });
  sendJson(res, 200, { ok: true, ...result, totalSize: body.size });
}

async function handleUploadChunk(req, res, url) {
  if (!ensureWritable(res)) return;
  const uploadId = url.searchParams.get('uploadId');
  const index = parseInt(url.searchParams.get('index'), 10);
  if (!uploadId || !Number.isInteger(index) || index < 0) return fail(res, 400, '参数非法');

  const result = await transfer.uploadChunk(uploadId, index, req);
  sendJson(res, 200, { ok: true, ...result });
}

async function handleUploadStatus(req, res, url) {
  const uploadId = url.searchParams.get('uploadId');
  if (!uploadId) return fail(res, 400, '缺少 uploadId');
  const received = await transfer.listReceivedChunks(transfer.chunkDir(uploadId));
  sendJson(res, 200, { ok: true, uploadId, received });
}

async function handleUploadComplete(req, res) {
  if (!ensureWritable(res)) return;
  const body = await readJsonBody(req);
  const safe = fsx.resolveSafe(body.path, cfg.roots);
  if (!safe.ok) return fail(res, 400, safe.error);
  if (!body.uploadId) return fail(res, 400, '缺少 uploadId');

  const result = await transfer.uploadComplete({
    uploadId: body.uploadId,
    absPath: safe.path,
    size: body.size || 0,
    chunkSize: cfg.chunkSize,
  });
  if (!result.ok) return sendJson(res, 409, result);
  sendJson(res, 200, result);
}

async function serveStatic(req, res, url) {
  const rel = url.pathname === '/' ? 'index.html' : url.pathname.replace(/^\/+/, '');
  const abs = path.join(PUBLIC_DIR, rel);
  if (!fsx.isInside(abs, PUBLIC_DIR)) return fail(res, 403, '禁止访问');

  const st = await fsp.stat(abs).catch(() => null);
  if (!st || !st.isFile()) return fail(res, 404, '页面不存在');

  const ext = path.extname(abs).toLowerCase();
  const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8' };
  res.writeHead(200, {
    'Content-Type': types[ext] || 'application/octet-stream',
    'Content-Length': String(st.size),
  });
  fs.createReadStream(abs).pipe(res);
}

// ---------------------------------------------------------------- HTTP 服务

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const pathname = url.pathname;

  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, X-Token, Range');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, PUT, OPTIONS, HEAD');

  if (req.method === 'OPTIONS') {
    res.writeHead(204);
    return res.end();
  }

  try {
    if (!pathname.startsWith('/api/')) {
      if (req.method !== 'GET') return fail(res, 405, '方法不支持');
      return await serveStatic(req, res, url);
    }

    if (!checkToken(url, req)) {
      return fail(res, 401, '令牌无效，请检查连接设置');
    }

    if (pathname === '/api/info' && req.method === 'GET') return await handleInfo(req, res);
    if (pathname === '/api/list' && req.method === 'GET') return await handleList(req, res, url);
    if (pathname === '/api/download' && (req.method === 'GET' || req.method === 'HEAD')) {
      return await handleDownload(req, res, url);
    }
    if (pathname === '/api/mkdir' && req.method === 'POST') return await handleMkdir(req, res);
    if (pathname === '/api/rename' && req.method === 'POST') return await handleRename(req, res);
    if (pathname === '/api/move' && req.method === 'POST') return await handleMoveOrCopy(req, res, false);
    if (pathname === '/api/copy' && req.method === 'POST') return await handleMoveOrCopy(req, res, true);
    if (pathname === '/api/delete' && req.method === 'POST') return await handleDelete(req, res);
    if (pathname === '/api/upload/init' && req.method === 'POST') return await handleUploadInit(req, res);
    if (pathname === '/api/upload/chunk' && req.method === 'PUT') return await handleUploadChunk(req, res, url);
    if (pathname === '/api/upload/status' && req.method === 'GET') return await handleUploadStatus(req, res, url);
    if (pathname === '/api/upload/complete' && req.method === 'POST') return await handleUploadComplete(req, res);

    fail(res, 404, '未知接口: ' + pathname);
  } catch (err) {
    log('[error]', pathname, err.message);
    if (!res.headersSent) fail(res, 500, err.message);
    else res.destroy();
  }
});

server.headersTimeout = 0;
server.requestTimeout = 0;
server.timeout = 0;

// 任何未捕获异常都要打印出来，绝不能静默退出
process.on('uncaughtException', (err) => {
  log('[致命错误]', err && err.stack ? err.stack : String(err));
  log('服务即将退出，请把上面的信息反馈给开发者。');
  setTimeout(() => process.exit(1), 300);
});
process.on('unhandledRejection', (err) => {
  log('[未处理的异步错误]', err && err.stack ? err.stack : String(err));
});

server.on('error', (err) => {
  if (err.code === 'EADDRINUSE') {
    log(`[端口被占用] ${cfg.port} 已被其他程序使用`);
    log(`解决办法：编辑 ${path.join(__dirname, '..', 'config.json')}，把 "port" 改成别的数字（如 8580）`);
  } else if (err.code === 'EACCES') {
    log(`[权限不足] 无法监听端口 ${cfg.port}，请换一个 1024 以上的端口`);
  } else {
    log('[监听失败]', err.message);
  }
  setTimeout(() => process.exit(1), 300);
});

console.log('正在启动局域网文件桥…');

server.listen(cfg.port, '0.0.0.0', () => {
  const addrs = lanAddresses();
  const info = {
    app: 'wifibridge',
    name: cfg.deviceName,
    port: cfg.port,
    token: cfg.token,
    version: VERSION,
    platform: process.platform,
  };

  startDiscovery({ port: cfg.discoveryPort, info, onLog: log });

  console.log('');
  console.log('  ╔══════════════════════════════════════════════╗');
  console.log('  ║        局 域 网 文 件 桥  ·  电脑端            ║');
  console.log('  ╚══════════════════════════════════════════════╝');
  console.log('');
  console.log('  设备名    :', cfg.deviceName);
  console.log('  版本      :', VERSION);
  console.log('  令牌      :', cfg.token);
  console.log('  只读模式  :', cfg.readOnly ? '是' : '否');
  console.log('  共享根目录:', cfg.roots.length > 0 ? cfg.roots.join(', ') : '全部盘符');
  console.log('');
  if (addrs.length === 0) {
    console.log('  ⚠ 未检测到局域网地址，请确认已连接 WiFi');
  } else {
    addrs.forEach((a) => {
      console.log(`  访问地址  : http://${a.address}:${cfg.port}    (${a.iface})`);
    });
  }
  console.log('');
  console.log('  手机端可直接「自动发现」，无需手动输入 IP。');
  console.log('  按 Ctrl+C 停止服务。');
  console.log('');
});

process.on('SIGINT', () => {
  log('正在关闭服务…');
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 1500);
});