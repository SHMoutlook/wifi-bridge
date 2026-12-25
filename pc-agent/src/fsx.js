'use strict';

const fs = require('fs');
const fsp = fs.promises;
const path = require('path');

const DRIVE_LETTERS = 'CDEFGHIJKLMNOPQRSTUVWXYZ'.split('');

/** 枚举当前机器上真实存在的盘符 */
function listDrives() {
  const out = [];
  for (const letter of DRIVE_LETTERS) {
    const root = letter + ':\\';
    try {
      if (fs.statSync(root)) out.push({ name: letter + ':', path: root });
    } catch (_) {
      /* 盘符不存在，跳过 */
    }
  }
  return out;
}

function isInside(child, parent) {
  const rel = path.relative(parent, child);
  return rel === '' || (!rel.startsWith('..') && !path.isAbsolute(rel));
}

/**
 * 把用户传入的路径解析为绝对路径，并校验是否在允许范围内。
 * roots 非空时只允许访问 roots 之下；roots 为空时允许访问任意盘符。
 */
function resolveSafe(input, roots) {
  if (typeof input !== 'string' || input.trim() === '') {
    return { ok: false, error: '缺少 path 参数' };
  }
  const abs = path.resolve(input);

  if (Array.isArray(roots) && roots.length > 0) {
    const allowed = roots.some((root) => isInside(abs, path.resolve(root)));
    if (!allowed) return { ok: false, error: '路径不在允许的根目录内: ' + abs };
  } else if (!path.parse(abs).root) {
    return { ok: false, error: '无效路径: ' + abs };
  }
  return { ok: true, path: abs };
}

function parentOf(abs) {
  const parent = path.dirname(abs);
  return parent === abs ? null : parent;
}

/** 列目录：目录在前、名称按本地化排序 */
async function listDir(abs) {
  const dirents = await fsp.readdir(abs, { withFileTypes: true });
  const entries = [];

  await Promise.all(
    dirents.map(async (dirent) => {
      const full = path.join(abs, dirent.name);
      let st = null;
      try {
        st = await fsp.stat(full);
      } catch (_) {
        return; // 权限不足或已被删除的孤立项，直接忽略
      }
      const isDir = st.isDirectory();
      entries.push({
        name: dirent.name,
        path: full,
        type: isDir ? 'dir' : 'file',
        size: isDir ? 0 : st.size,
        mtime: Math.floor(st.mtimeMs),
        hidden: dirent.name.startsWith('.'),
      });
    })
  );

  entries.sort((a, b) => {
    if (a.type !== b.type) return a.type === 'dir' ? -1 : 1;
    return a.name.localeCompare(b.name, 'zh-Hans-CN');
  });
  return entries;
}

/** 递归统计大小，用于删除前展示 */
async function sizeOf(abs) {
  const st = await fsp.stat(abs);
  if (!st.isDirectory()) return st.size;
  let total = 0;
  const dirents = await fsp.readdir(abs, { withFileTypes: true });
  for (const dirent of dirents) {
    try {
      total += await sizeOf(path.join(abs, dirent.name));
    } catch (_) {
      /* 单个条目失败不影响整体 */
    }
  }
  return total;
}

async function copyRecursive(src, dest) {
  const st = await fsp.stat(src);
  if (st.isDirectory()) {
    await fsp.mkdir(dest, { recursive: true });
    const dirents = await fsp.readdir(src, { withFileTypes: true });
    for (const dirent of dirents) {
      await copyRecursive(path.join(src, dirent.name), path.join(dest, dirent.name));
    }
    return;
  }
  await fsp.mkdir(path.dirname(dest), { recursive: true });
  await fsp.copyFile(src, dest);
}

module.exports = {
  listDrives,
  resolveSafe,
  parentOf,
  listDir,
  sizeOf,
  copyRecursive,
  isInside,
};