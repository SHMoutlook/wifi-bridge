'use strict';

const fs = require('fs');
const fsp = fs.promises;
const os = require('os');
const path = require('path');
const crypto = require('crypto');

/** 分片临时目录：每个上传任务一个子目录，重启后仍可续传 */
const UPLOAD_ROOT = path.join(os.tmpdir(), 'wifibridge-uploads');

/**
 * 上传任务 ID 由「目标路径 + 文件大小 + 修改时间」决定，
 * 因此同一文件重复发起 init 会拿到同一个 ID，从而复用已收到的分片。
 */
function uploadIdFor(absPath, size, mtime) {
  return crypto
    .createHash('sha1')
    .update(`${absPath}|${size}|${mtime}`)
    .digest('hex')
    .slice(0, 16);
}

function chunkDir(uploadId) {
  return path.join(UPLOAD_ROOT, uploadId);
}

async function listReceivedChunks(dir) {
  let files = [];
  try {
    files = await fsp.readdir(dir);
  } catch (_) {
    return [];
  }
  return files
    .filter((name) => name.endsWith('.part'))
    .map((name) => parseInt(name, 10))
    .filter((n) => Number.isInteger(n) && n >= 0)
    .sort((a, b) => a - b);
}

/** 初始化上传：返回 uploadId、分片大小、已存在的分片序号 */
async function uploadInit({ absPath, size, mtime, chunkSize }) {
  const uploadId = uploadIdFor(absPath, size, mtime);
  const dir = chunkDir(uploadId);
  await fsp.mkdir(dir, { recursive: true });
  const received = await listReceivedChunks(dir);
  return { uploadId, chunkSize, received, totalChunks: Math.max(1, Math.ceil(size / chunkSize)) };
}

/** 接收单个分片：先写 .tmp 再原子改名，避免半截分片被当成已完成 */
async function uploadChunk(uploadId, index, readable) {
  const dir = chunkDir(uploadId);
  await fsp.mkdir(dir, { recursive: true });
  const tmpFile = path.join(dir, `${index}.part.tmp`);
  const finalFile = path.join(dir, `${index}.part`);

  await new Promise((resolve, reject) => {
    const out = fs.createWriteStream(tmpFile);
    readable.on('error', reject);
    out.on('error', reject);
    out.on('finish', resolve);
    readable.pipe(out);
  });

  await fsp.rename(tmpFile, finalFile);
  const st = await fsp.stat(finalFile);
  return { index, size: st.size };
}

/** 校验分片连续性，缺任何一片都返回缺失列表 */
function findMissing(indices, totalChunks) {
  const present = new Set(indices);
  const missing = [];
  for (let i = 0; i < totalChunks; i += 1) {
    if (!present.has(i)) missing.push(i);
  }
  return missing;
}

/** 合并分片到目标文件，成功后清理临时目录 */
async function uploadComplete({ uploadId, absPath, size, chunkSize }) {
  const dir = chunkDir(uploadId);
  const indices = await listReceivedChunks(dir);
  const totalChunks = Math.max(1, Math.ceil(size / chunkSize));
  const missing = findMissing(indices, totalChunks);
  if (missing.length > 0) {
    return { ok: false, error: '分片不完整', missing };
  }

  await fsp.mkdir(path.dirname(absPath), { recursive: true });
  const tmpTarget = `${absPath}.wbtmp`;

  const out = fs.createWriteStream(tmpTarget);
  await new Promise((resolve, reject) => {
    out.on('error', reject);
    out.on('open', resolve);
  });

  try {
    for (let i = 0; i < totalChunks; i += 1) {
      const chunkPath = path.join(dir, `${i}.part`);
      await new Promise((resolve, reject) => {
        const rs = fs.createReadStream(chunkPath);
        rs.on('error', reject);
        rs.on('end', resolve);
        rs.pipe(out, { end: false });
      });
    }
  } finally {
    await new Promise((resolve) => out.end(resolve));
  }

  const st = await fsp.stat(tmpTarget);
  if (size > 0 && st.size !== size) {
    await fsp.rm(tmpTarget, { force: true });
    return { ok: false, error: `合并后大小不符: 期望 ${size} 实际 ${st.size}` };
  }

  await fsp.rename(tmpTarget, absPath);
  await fsp.rm(dir, { recursive: true, force: true });
  return { ok: true, path: absPath, size: st.size };
}

/** 下载：支持 Range 单段请求，供多线程分块拉取与断点续传使用 */
function sendDownload(req, res, absPath, stat, chunkSize) {
  const total = stat.size;
  const rangeHeader = req.headers.range;

  res.setHeader('Accept-Ranges', 'bytes');
  res.setHeader('Content-Type', 'application/octet-stream');
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader(
    'Content-Disposition',
    `attachment; filename*=UTF-8''${encodeURIComponent(path.basename(absPath))}`
  );

  if (!rangeHeader) {
    res.setHeader('Content-Length', String(total));
    res.setHeader('X-Total-Size', String(total));
    res.setHeader('X-Chunk-Size', String(chunkSize));
    if (req.method === 'HEAD') return res.end();
    const stream = fs.createReadStream(absPath);
    stream.on('error', () => res.destroy());
    req.on('close', () => stream.destroy());
    return stream.pipe(res);
  }

  const match = /^bytes=(\d*)-(\d*)$/.exec(String(rangeHeader).trim());
  if (!match) {
    res.writeHead(416, { 'Content-Range': `bytes */${total}` });
    return res.end();
  }

  let start = match[1] === '' ? null : parseInt(match[1], 10);
  let end = match[2] === '' ? null : parseInt(match[2], 10);

  if (start === null) {
    // bytes=-N 表示最后 N 字节
    const suffix = end === null ? 0 : end;
    start = Math.max(0, total - suffix);
    end = total - 1;
  } else if (end === null) {
    end = total - 1;
  }

  if (start > end || start >= total) {
    res.writeHead(416, { 'Content-Range': `bytes */${total}` });
    return res.end();
  }
  end = Math.min(end, total - 1);

  res.writeHead(206, {
    'Content-Range': `bytes ${start}-${end}/${total}`,
    'Content-Length': String(end - start + 1),
    'X-Total-Size': String(total),
  });

  if (req.method === 'HEAD') return res.end();

  const stream = fs.createReadStream(absPath, { start, end });
  stream.on('error', () => res.destroy());
  req.on('close', () => stream.destroy());
  return stream.pipe(res);
}

module.exports = {
  UPLOAD_ROOT,
  uploadInit,
  uploadChunk,
  uploadComplete,
  listReceivedChunks,
  chunkDir,
  sendDownload,
};