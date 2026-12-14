'use strict';

/**
 * GitHub 仓库采集器（Node 18+，零依赖）。
 *
 * 功能：
 * 1) 搜索带 mindustry-mod 标签的全部可访问仓库（GitHub 搜索最多返回 1000 条）；
 * 2) 基于元数据做内容解读（类型、活跃度、热度、维护状态）；
 * 3) 抓取仓库 release 与更新日志（受 GitHub 未认证限流约束，可用 GITHUB_TOKEN 提高额度）；
 * 4) 结果统一写入 ai/data/github/：repos.json、repos.jsonl、releases.jsonl、meta.json。
 *
 * 用法：
 *   node ai/tools/github-sync.js [--token ghp_xxx] [--max 1000] [--releases 40] [--out ai/data/github]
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
const MAX_REPOS = Math.min(1000, Number(arg('--max', 1000)));
const RELEASE_LIMIT = Number(arg('--releases', 40));
const OUT = path.resolve(arg('--out', 'ai/data/github'));
const QUERY = 'topic:mindustry-mod';
const PER_PAGE = 100;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function headers() {
  const h = {
    'User-Agent': 'dawn-mindustry-tool',
    Accept: 'application/vnd.github+json'
  };
  if (TOKEN) h.Authorization = 'Bearer ' + TOKEN;
  return h;
}

async function github(url, tries = 3) {
  for (let attempt = 0; attempt < tries; attempt++) {
    let res;
    try {
      res = await fetch(url, { headers: headers() });
    } catch (err) {
      await sleep(1500);
      continue;
    }
    const remaining = Number(res.headers.get('x-ratelimit-remaining') || -1);
    const reset = Number(res.headers.get('x-ratelimit-reset') || 0) * 1000;
    if (res.status === 403 || res.status === 429) {
      const wait = Math.min(70000, Math.max(3000, reset - Date.now() + 1500));
      console.log('    触发限流，等待 ' + Math.round(wait / 1000) + ' 秒后重试');
      await sleep(wait);
      continue;
    }
    if (!res.ok) {
      return { ok: false, status: res.status, remaining, data: null };
    }
    return { ok: true, status: res.status, remaining, data: await res.json() };
  }
  return { ok: false, status: 0, remaining: 0, data: null };
}

function classify(repo) {
  const text = [
    repo.name, repo.description || '', (repo.topics || []).join(' ')
  ].join(' ').toLowerCase();

  let category = 'mod';
  if (/plugin|library|api|sdk|framework/.test(text)) category = 'library';
  else if (/server|dedicated|host/.test(text)) category = 'server';
  else if (/tool|editor|calculator|map|schematic|generator/.test(text)) category = 'tool';
  else if (/asset|sprite|texture|sound|music/.test(text)) category = 'asset';

  const pushed = repo.pushed_at ? Date.parse(repo.pushed_at) : 0;
  const days = pushed ? (Date.now() - pushed) / 86400000 : 9999;
  const activity = days < 30 ? '活跃' : days < 180 ? '维护中' : days < 540 ? '低频' : '停更';
  const popularity = repo.stargazers_count >= 200 ? '热门' : repo.stargazers_count >= 50 ? '受关注' : '小众';
  const maintain = repo.archived ? '已归档' : repo.open_issues_count > 20 ? '问题较多' : '正常';

  const catName = {
    mod: '游戏内容模组', library: '开发库 / 插件', server: '服务器相关',
    tool: '工具 / 编辑器', asset: '美术与音频资源'
  }[category];

  const summary = `${catName}，${activity}，${popularity}，维护状态${maintain}。`
    + (repo.description ? '简介：' + repo.description : '仓库未填写简介。');

  return { category, catName, activity, popularity, maintain, summary, pushedDays: Math.round(days) };
}

function compactRepo(repo, analysis) {
  return {
    id: repo.id,
    full_name: repo.full_name,
    name: repo.name,
    owner: repo.owner ? repo.owner.login : '',
    html_url: repo.html_url,
    description: repo.description || '',
    topics: repo.topics || [],
    language: repo.language || '',
    license: repo.license ? repo.license.spdx_id : '',
    stars: repo.stargazers_count,
    forks: repo.forks_count,
    open_issues: repo.open_issues_count,
    size_kb: repo.size,
    default_branch: repo.default_branch,
    created_at: repo.created_at,
    updated_at: repo.updated_at,
    pushed_at: repo.pushed_at,
    archived: !!repo.archived,
    fork: !!repo.fork,
    has_pages: !!repo.has_pages,
    analysis,
    releases: { status: 'pending', count: 0, items: [] }
  };
}

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  const started = Date.now();
  console.log('== GitHub 仓库采集 ==');
  console.log('查询: ' + QUERY + '，上限 ' + MAX_REPOS + ' 条，release 采集上限 ' + RELEASE_LIMIT + ' 个仓库');
  console.log('认证: ' + (TOKEN ? '已提供 Token' : '未提供 Token（限流较严）'));

  const byName = new Map();
  let totalAvailable = 0;
  let pages = 0;
  let searchRemaining = -1;

  for (let page = 1; page <= 10; page++) {
    const url = 'https://api.github.com/search/repositories?q=' + encodeURIComponent(QUERY)
      + '&sort=stars&order=desc&per_page=' + PER_PAGE + '&page=' + page;
    const res = await github(url);
    if (!res.ok || !res.data) {
      console.log('  第 ' + page + ' 页失败（status=' + res.status + '），停止翻页');
      break;
    }
    pages = page;
    totalAvailable = res.data.total_count || totalAvailable;
    searchRemaining = res.remaining;
    const items = res.data.items || [];
    for (const item of items) {
      if (!byName.has(item.full_name)) {
        byName.set(item.full_name, compactRepo(item, classify(item)));
      }
    }
    console.log('  第 ' + page + ' 页：+' + items.length + '，累计 ' + byName.size);
    if (items.length < PER_PAGE || byName.size >= MAX_REPOS) break;
    await sleep(6500);
  }

  const repos = Array.from(byName.values()).slice(0, MAX_REPOS);
  console.log('搜索完成：GitHub 报告 ' + totalAvailable + ' 个仓库，本工具可访问并采集 ' + repos.length + ' 个');

  const releases = [];
  let fetched = 0;
  let skipped = 0;
  let coreRemaining = -1;

  for (let i = 0; i < repos.length && fetched < RELEASE_LIMIT; i++) {
    const repo = repos[i];
    if (coreRemaining >= 0 && coreRemaining < 3) {
      for (let j = i; j < repos.length; j++) {
        repos[j].releases = { status: 'rate_limited', count: 0, items: [] };
      }
      skipped += repos.length - i;
      break;
    }
    const res = await github('https://api.github.com/repos/' + repo.full_name + '/releases?per_page=100');
    coreRemaining = res.remaining;
    if (!res.ok) {
      repo.releases = { status: res.status === 404 ? 'none' : 'http_' + res.status, count: 0, items: [] };
      skipped++;
      continue;
    }
    const list = Array.isArray(res.data) ? res.data : [];
    for (const r of list) {
      releases.push({
        repo: repo.full_name,
        tag: r.tag_name,
        name: r.name || r.tag_name,
        draft: !!r.draft,
        prerelease: !!r.prerelease,
        published_at: r.published_at,
        created_at: r.created_at,
        html_url: r.html_url,
        body: r.body || '',
        assets: (r.assets || []).map((a) => ({ name: a.name, size: a.size, downloads: a.download_count }))
      });
    }
    repo.releases = {
      status: list.length ? 'ok' : 'none',
      count: list.length,
      latest: list.length ? (list[0].tag_name || '') : '',
      items: list.map((r) => ({
        tag: r.tag_name,
        name: r.name || r.tag_name,
        published_at: r.published_at,
        prerelease: !!r.prerelease,
        body: (r.body || '').slice(0, 4000)
      }))
    };
    fetched++;
    console.log('  [' + fetched + '/' + RELEASE_LIMIT + '] ' + repo.full_name
      + ' 版本 ' + list.length + ' 条（剩余核心配额 ' + (coreRemaining < 0 ? '?' : coreRemaining) + '）');
    await sleep(250);
  }

  for (let i = fetched; i < repos.length; i++) {
    if (repos[i].releases.status === 'pending') {
      repos[i].releases = { status: 'rate_limited', count: 0, items: [] };
      skipped++;
    }
  }

  const meta = {
    source: 'online',
    query: QUERY,
    fetchedAt: Date.now(),
    fetchedAtText: new Date().toISOString(),
    totalAvailable,
    collected: repos.length,
    pages,
    searchRemaining,
    coreRemaining,
    releases: {
      fetchedRepos: fetched,
      skippedRepos: skipped,
      releaseCount: releases.length,
      note: 'GitHub 搜索最多返回 1000 条；未认证核心配额 60 次/小时，版本日志仅采集前 '
        + RELEASE_LIMIT + ' 个仓库。完整采集请提供 GITHUB_TOKEN 并调大 --releases。'
    },
    files: {
      repos: 'repos.json.gz',
      releases: 'releases.jsonl.gz',
      note: 'repos 不含版本正文，releases 保留完整更新日志'
    },
    compressed: true
  };

  const stripped = repos.map((r) => ({
    ...r,
    releases: r.releases ? {
      ...r.releases,
      items: (r.releases.items || []).map((item) => ({
        tag: item.tag,
        name: item.name,
        published_at: item.published_at,
        prerelease: item.prerelease
      }))
    } : r.releases
  }));

  const reposGz = zlib.gzipSync(Buffer.from(JSON.stringify(stripped), 'utf8'), { level: 9 });
  const releasesGz = zlib.gzipSync(
    Buffer.from(releases.map((r) => JSON.stringify(r)).join('\n'), 'utf8'), { level: 9 });
  fs.writeFileSync(path.join(OUT, 'repos.json.gz'), reposGz);
  fs.writeFileSync(path.join(OUT, 'releases.jsonl.gz'), releasesGz);
  for (const name of ['repos.json', 'repos.jsonl', 'releases.jsonl']) {
    const file = path.join(OUT, name);
    if (fs.existsSync(file)) fs.unlinkSync(file);
  }
  fs.writeFileSync(path.join(OUT, 'meta.json'), JSON.stringify(meta, null, 2));

  console.log('输出目录: ' + OUT);
  console.log('仓库 ' + repos.length + ' 个，版本记录 ' + releases.length + ' 条，耗时 '
    + Math.round((Date.now() - started) / 1000) + ' 秒');
}

main().catch((err) => {
  console.error('采集失败:', err);
  process.exit(1);
});
