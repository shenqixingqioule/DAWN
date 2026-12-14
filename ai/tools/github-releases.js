'use strict';

/**
 * 版本日志补齐：为缺少 Release 记录的仓库抓取更新日志。
 *
 * GitHub 未认证核心配额只有 60 次/小时，建议提供 Token：
 *   node ai/tools/github-releases.js --token ghp_xxx --limit 3000
 *
 * 不提供 Token 时会按剩余配额尽力抓取，触发限流自动停止，
 * 已抓到的内容会保留，下次运行继续补。
 */

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const args = process.argv.slice(2);
function arg(name, fallback) {
  const i = args.indexOf(name);
  return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
}

const TOKEN = arg('--token', process.env.GITHUB_TOKEN || '');
const DIR = path.resolve(arg('--dir', 'ai/data/github'));
const LIMIT = Number(arg('--limit', 20));

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function headers() {
  const h = { 'User-Agent': 'dawn-mindustry-tool', Accept: 'application/vnd.github+json' };
  if (TOKEN) h.Authorization = 'Bearer ' + TOKEN;
  return h;
}

function readGzJson(file, fallback) {
  try {
    return JSON.parse(zlib.gunzipSync(fs.readFileSync(file)).toString('utf8'));
  } catch (e) {
    return fallback;
  }
}

async function main() {
  const reposFile = path.join(DIR, 'repos.json.gz');
  const releasesFile = path.join(DIR, 'releases.jsonl.gz');

  const repos = readGzJson(reposFile, null);
  if (!Array.isArray(repos)) {
    console.error('未找到 repos.json.gz：' + reposFile);
    process.exit(1);
  }

  const records = new Map();
  if (fs.existsSync(releasesFile)) {
    const lines = zlib.gunzipSync(fs.readFileSync(releasesFile)).toString('utf8').split('\n');
    for (const line of lines) {
      if (!line) continue;
      try {
        const r = JSON.parse(line);
        records.set(r.repo + '\u0000' + r.tag, r);
      } catch (e) { /* 跳过坏行 */ }
    }
  }

  const pending = repos.filter((repo) => {
    const status = repo.releases ? repo.releases.status : '';
    return status !== 'ok' && status !== 'none';
  });
  console.log('待补仓库 ' + pending.length + ' 个，本次上限 ' + LIMIT + '，已有版本记录 ' + records.size + ' 条');
  console.log('认证: ' + (TOKEN ? '已提供 Token' : '未提供 Token（60 次/小时）'));

  let fetched = 0;
  let remaining = -1;
  let stopped = '';

  for (const repo of pending) {
    if (fetched >= LIMIT) { stopped = '达到本次上限'; break; }
    if (remaining >= 0 && remaining < 3) { stopped = '配额不足'; break; }

    let res;
    try {
      res = await fetch('https://api.github.com/repos/' + repo.full_name + '/releases?per_page=100',
        { headers: headers() });
    } catch (e) {
      stopped = '网络错误';
      break;
    }
    remaining = Number(res.headers.get('x-ratelimit-remaining') || -1);

    if (res.status === 403 || res.status === 429) {
      stopped = '触发限流';
      break;
    }
    if (!res.ok) {
      repo.releases = { status: res.status === 404 ? 'none' : 'http_' + res.status, count: 0, items: [] };
      continue;
    }

    const list = await res.json();
    for (const rel of list) {
      records.set(repo.full_name + '\u0000' + rel.tag_name, {
        repo: repo.full_name,
        tag: rel.tag_name,
        name: rel.name || rel.tag_name,
        draft: !!rel.draft,
        prerelease: !!rel.prerelease,
        published_at: rel.published_at,
        created_at: rel.created_at,
        html_url: rel.html_url,
        body: rel.body || ''
      });
    }
    repo.releases = {
      status: list.length ? 'ok' : 'none',
      count: list.length,
      latest: list.length ? (list[0].tag_name || '') : '',
      items: list.map((rel) => ({
        tag: rel.tag_name,
        name: rel.name || rel.tag_name,
        published_at: rel.published_at,
        prerelease: !!rel.prerelease
      }))
    };
    fetched++;
    console.log('  [' + fetched + '/' + LIMIT + '] ' + repo.full_name + ' → ' + list.length
      + ' 个版本（剩余配额 ' + (remaining < 0 ? '?' : remaining) + '）');
    await sleep(250);
  }

  const all = Array.from(records.values());
  fs.writeFileSync(releasesFile, zlib.gzipSync(
    Buffer.from(all.map((r) => JSON.stringify(r)).join('\n'), 'utf8'), { level: 9 }));
  fs.writeFileSync(reposFile, zlib.gzipSync(Buffer.from(JSON.stringify(repos), 'utf8'), { level: 9 }));

  let meta = {};
  try { meta = JSON.parse(fs.readFileSync(path.join(DIR, 'meta.json'), 'utf8')); } catch (e) { /* ignore */ }
  const withReleases = repos.filter((r) => r.releases && r.releases.status === 'ok').length;
  meta.releases = {
    fetchedRepos: withReleases,
    skippedRepos: repos.length - withReleases,
    releaseCount: all.length,
    note: '未认证核心配额 60 次/小时；提供 GITHUB_TOKEN 可全量补齐'
  };
  fs.writeFileSync(path.join(DIR, 'meta.json'), JSON.stringify(meta, null, 2));

  console.log('');
  console.log('本次补齐 ' + fetched + ' 个仓库' + (stopped ? '（' + stopped + '）' : ''));
  console.log('累计版本记录 ' + all.length + ' 条，含版本日志的仓库 ' + withReleases + '/' + repos.length);
}

main().catch((err) => {
  console.error('补齐失败:', err);
  process.exit(1);
});
