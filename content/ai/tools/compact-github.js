'use strict';

/**
 * 把已采集的 GitHub 快照压缩成紧凑格式（零依赖）：
 *   node ai/tools/compact-github.js [--dir ai/data/github]
 *
 * 产物：
 *   repos.json.gz        仓库列表（不含 release 正文）
 *   releases.jsonl.gz    完整版本日志（含正文）
 *   meta.json            更新后的元信息
 * 旧的 repos.json / repos.jsonl / releases.jsonl 会被删除。
 */

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const args = process.argv.slice(2);
const i = args.indexOf('--dir');
const dir = path.resolve(i >= 0 && args[i + 1] ? args[i + 1] : 'ai/data/github');

function readJson(file, fallback) {
  try {
    return JSON.parse(fs.readFileSync(file, 'utf8'));
  } catch (e) {
    return fallback;
  }
}

const reposFile = path.join(dir, 'repos.json');
const releasesFile = path.join(dir, 'releases.jsonl');

const repos = readJson(reposFile, null);
if (!Array.isArray(repos)) {
  console.error('未找到 repos.json：' + reposFile);
  process.exit(1);
}

let releases = [];
if (fs.existsSync(releasesFile)) {
  releases = fs.readFileSync(releasesFile, 'utf8')
    .split('\n')
    .filter(Boolean)
    .map((line) => {
      try { return JSON.parse(line); } catch (e) { return null; }
    })
    .filter(Boolean);
}

for (const repo of repos) {
  if (!repo.releases) continue;
  repo.releases.items = (repo.releases.items || []).map((item) => ({
    tag: item.tag,
    name: item.name,
    published_at: item.published_at,
    prerelease: !!item.prerelease
  }));
}

const reposGz = zlib.gzipSync(Buffer.from(JSON.stringify(repos), 'utf8'), { level: 9 });
const releasesGz = zlib.gzipSync(Buffer.from(releases.map((r) => JSON.stringify(r)).join('\n'), 'utf8'), { level: 9 });

fs.writeFileSync(path.join(dir, 'repos.json.gz'), reposGz);
fs.writeFileSync(path.join(dir, 'releases.jsonl.gz'), releasesGz);

for (const name of ['repos.json', 'repos.jsonl', 'releases.jsonl']) {
  const file = path.join(dir, name);
  if (fs.existsSync(file)) fs.unlinkSync(file);
}

const meta = readJson(path.join(dir, 'meta.json'), {}) || {};
meta.compressed = true;
meta.files = {
  repos: 'repos.json.gz',
  releases: 'releases.jsonl.gz',
  note: 'repos.json.gz 不含版本正文；releases.jsonl.gz 保留完整更新日志'
};
fs.writeFileSync(path.join(dir, 'meta.json'), JSON.stringify(meta, null, 2), 'utf8');

const kb = (n) => (n / 1024).toFixed(1) + ' KB';
console.log('仓库 ' + repos.length + ' 个，版本 ' + releases.length + ' 条');
console.log('repos.json.gz      ' + kb(reposGz.length));
console.log('releases.jsonl.gz  ' + kb(releasesGz.length));
console.log('输出目录: ' + dir);
