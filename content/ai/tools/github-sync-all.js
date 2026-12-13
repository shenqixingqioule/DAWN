'use strict';

/**
 * 全量采集：绕开 GitHub 搜索「单个查询最多 1000 条」的限制。
 *
 * 思路：按创建年份拆分查询，必要时再按星标区间拆分，
 * 每个子查询都控制在 1000 条以内，最后按仓库全名去重合并。
 *
 * 用法：
 *   node ai/tools/github-sync-all.js [--out ai/data/github] [--token ghp_xxx]
 *
 * 默认不重新抓取 Release（保护 GitHub 未认证核心配额），
 * 会保留 ai/data/github 中已有的版本日志与统计。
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
const OUT = path.resolve(arg('--out', 'ai/data/github'));
const BASE_QUERY = 'topic:mindustry-mod fork:true';
const PER_PAGE = 100;
const SEARCH_DELAY = 6500;

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function headers() {
  const h = { 'User-Agent': 'dawn-mindustry-tool', Accept: 'application/vnd.github+json' };
  if (TOKEN) h.Authorization = 'Bearer ' + TOKEN;
  return h;
}

async function searchPage(query, page) {
  const url = 'https://api.github.com/search/repositories?q=' + encodeURIComponent(query)
    + '&sort=stars&order=desc&per_page=' + PER_PAGE + '&page=' + page;
  for (let attempt = 0; attempt < 3; attempt++) {
    let res;
    try {
      res = await fetch(url, { headers: headers() });
    } catch (e) {
      await sleep(2000);
      continue;
    }
    if (res.status === 403 || res.status === 429) {
      const reset = Number(res.headers.get('x-ratelimit-reset') || 0) * 1000;
      const wait = Math.min(70000, Math.max(5000, reset - Date.now() + 1500));
      console.log('    限流，等待 ' + Math.round(wait / 1000) + ' 秒');
      await sleep(wait);
      continue;
    }
    if (!res.ok) return { ok: false, status: res.status, total: 0, items: [] };
    const data = await res.json();
    return { ok: true, status: res.status, total: data.total_count || 0, items: data.items || [] };
  }
  return { ok: false, status: 0, total: 0, items: [] };
}

function classify(repo) {
  const text = [repo.name, repo.description || '', (repo.topics || []).join(' ')].join(' ').toLowerCase();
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

function compactRepo(repo, existingReleases) {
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
    analysis: classify(repo),
    releases: existingReleases || { status: 'not_collected', count: 0, items: [] }
  };
}

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  const started = Date.now();

  const existingRepos = new Map();
  try {
    const gz = fs.readFileSync(path.join(OUT, 'repos.json.gz'));
    const arr = JSON.parse(zlib.gunzipSync(gz).toString('utf8'));
    for (const repo of arr) existingRepos.set(repo.full_name, repo.releases);
  } catch (e) { /* 首次运行没有旧数据 */ }

  let oldMeta = {};
  try {
    oldMeta = JSON.parse(fs.readFileSync(path.join(OUT, 'meta.json'), 'utf8'));
  } catch (e) { /* ignore */ }

  const byName = new Map();
  let totalAvailable = 0;
  let queries = 0;

  function absorb(items) {
    for (const item of items) {
      if (byName.has(item.full_name)) continue;
      byName.set(item.full_name, compactRepo(item, existingRepos.get(item.full_name)));
    }
  }

  async function collect(query, depth) {
    queries++;
    const first = await searchPage(query, 1);
    if (!first.ok) {
      console.log('  查询失败 ' + query + '（' + first.status + '）');
      return;
    }
    totalAvailable = Math.max(totalAvailable, first.total);
    console.log('  ' + query + ' → ' + first.total + ' 条');

    if (first.total > 1000 && depth < 2) {
      if (depth === 0) {
        const current = new Date().getFullYear();
        for (let year = 2015; year <= current; year++) {
          await collect(query + ' created:' + year + '-01-01..' + year + '-12-31', 1);
          await sleep(SEARCH_DELAY);
        }
      } else {
        const buckets = ['stars:0..5', 'stars:6..20', 'stars:21..100', 'stars:>100'];
        for (const bucket of buckets) {
          await collect(query + ' ' + bucket, 2);
          await sleep(SEARCH_DELAY);
        }
      }
      return;
    }

    absorb(first.items);
    const pages = Math.min(10, Math.ceil(first.total / PER_PAGE));
    for (let page = 2; page <= pages; page++) {
      await sleep(SEARCH_DELAY);
      const next = await searchPage(query, page);
      if (!next.ok) break;
      absorb(next.items);
      console.log('    第 ' + page + ' 页 +' + next.items.length + '，累计 ' + byName.size);
    }
  }

  console.log('== GitHub 全量采集 ==');
  console.log('基础查询: ' + BASE_QUERY);
  await collect(BASE_QUERY, 0);

  // 年份拆分仍有缺口时，用星标区间补齐
  if (byName.size < totalAvailable) {
    await sleep(SEARCH_DELAY);
    await collect(BASE_QUERY + ' stars:0..3', 2);
    await sleep(SEARCH_DELAY);
    await collect(BASE_QUERY + ' stars:4..20', 2);
  }

  const repos = Array.from(byName.values());
  const stripped = repos.map((repo) => ({
    ...repo,
    releases: repo.releases ? {
      ...repo.releases,
      items: (repo.releases.items || []).map((item) => ({
        tag: item.tag,
        name: item.name,
        published_at: item.published_at,
        prerelease: item.prerelease
      }))
    } : repo.releases
  }));

  const reposGz = zlib.gzipSync(Buffer.from(JSON.stringify(stripped), 'utf8'), { level: 9 });
  fs.writeFileSync(path.join(OUT, 'repos.json.gz'), reposGz);

  const oldReleases = path.join(OUT, 'releases.jsonl.gz');
  const meta = {
    source: 'online',
    query: BASE_QUERY,
    fetchedAt: Date.now(),
    fetchedAtText: new Date().toISOString(),
    totalAvailable,
    collected: repos.length,
    queries,
    compressed: true,
    releases: oldMeta.releases || { fetchedRepos: 0, skippedRepos: 0, releaseCount: 0 },
    files: {
      repos: 'repos.json.gz',
      releases: fs.existsSync(oldReleases) ? 'releases.jsonl.gz' : '',
      note: 'repos 不含版本正文，releases 保留完整更新日志'
    }
  };
  fs.writeFileSync(path.join(OUT, 'meta.json'), JSON.stringify(meta, null, 2));

  console.log('');
  console.log('采集完成：GitHub 报告 ' + totalAvailable + ' 个，实际去重 ' + repos.length + ' 个');
  console.log('查询次数 ' + queries + '，耗时 ' + Math.round((Date.now() - started) / 1000) + ' 秒');
  console.log('repos.json.gz ' + (reposGz.length / 1024).toFixed(1) + ' KB');
}

main().catch((err) => {
  console.error('采集失败:', err);
  process.exit(1);
});
