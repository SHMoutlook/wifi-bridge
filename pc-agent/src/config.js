'use strict';

const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');

const CONFIG_PATH = path.join(__dirname, '..', 'config.json');

/** 默认配置：roots 为空表示可以浏览整个机器的所有盘符（自用模式） */
function defaultConfig() {
  return {
    deviceName: os.hostname(),
    port: 8787,
    discoveryPort: 8788,
    token: crypto.randomBytes(12).toString('hex'),
    roots: [],
    readOnly: false,
    chunkSize: 4 * 1024 * 1024,
  };
}

function ensureConfig() {
  let cfg = defaultConfig();

  if (fs.existsSync(CONFIG_PATH)) {
    try {
      const raw = JSON.parse(fs.readFileSync(CONFIG_PATH, 'utf8'));
      cfg = Object.assign(cfg, raw);
    } catch (err) {
      console.warn('[config] 配置文件损坏，已回退默认值:', err.message);
    }
  }

  if (!cfg.token) cfg.token = crypto.randomBytes(12).toString('hex');

  fs.writeFileSync(CONFIG_PATH, JSON.stringify(cfg, null, 2), 'utf8');
  return cfg;
}

module.exports = { ensureConfig, CONFIG_PATH };