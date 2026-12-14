'use strict';

/**
 * 主线程只做三件事：虚拟滚动、轻量 DOM 复用、IndexedDB 缓存。
 * 数据展开与检索全部在 Worker 内完成，避免百万级对象进入页面堆。
 */

const ROW_H = 52;
const MAX_HEIGHT = 18000000;
const REMOTE_URL = window.MIND_DATA_URL || './data/remote.json';
const REMOTE_TIMEOUT = 2500;

const viewport = document.getElementById('viewport');
const spacer = document.getElementById('spacer');
const rowsEl = document.getElementById('rows');
const emptyEl = document.getElementById('empty');
const qEl = document.getElementById('q');
const catEl = document.getElementById('cat');
const jumpEl = document.getElementById('jump');
const goEl = document.getElementById('go');
const clearEl = document.getElementById('clear');
const statusEl = document.getElementById('status');
const sourceTag = document.getElementById('sourceTag');
const statCount = document.getElementById('statCount');
const statQuery = document.getElementById('statQuery');
const statRender = document.getElementById('statRender');
const statMem = document.getElementById('statMem');
const statCache = document.getElementById('statCache');

const detailEl = document.getElementById('detail');
const dCat = document.getElementById('dCat');
const dTitle = document.getElementById('dTitle');
const dText = document.getElementById('dText');
const dDesc = document.getElementById('dDesc');
const dTags = document.getElementById('dTags');
const dMeta = document.getElementById('dMeta');
const dClose = document.getElementById('dClose');

const state = {
  total: 0,
  source: 'builtin',
  cat: '',
  query: '',
  rendered: 0,
  queryMs: 0,
  cachedPages: 0,
  ready: false
};

const pool = new Map();
const rowData = new Map();
let reqSeq = 0;
let pendingReq = 0;
let pendingRange = null;
let rafId = 0;
let searchTimer = 0;
let cacheTimer = 0;
let db = null;
let bootRemote = null;

/* ---------------- IndexedDB ---------------- */

function idbOpen() {
  return new Promise((resolve) => {
    if (!('indexedDB' in window)) return resolve(null);
    let req;
    try {
      req = indexedDB.open('dawn-mindex', 1);
    } catch (e) {
      return resolve(null);
    }
    req.onupgradeneeded = () => {
      const database = req.result;
      if (!database.objectStoreNames.contains('base')) database.createObjectStore('base');
      if (!database.objectStoreNames.contains('pages')) database.createObjectStore('pages');
      if (!database.objectStoreNames.contains('meta')) database.createObjectStore('meta');
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => resolve(null);
  });
}

function idbGet(store, key) {
  return new Promise((resolve) => {
    if (!db) return resolve(null);
    try {
      const tx = db.transaction(store, 'readonly');
      const req = tx.objectStore(store).get(key);
      req.onsuccess = () => resolve(req.result ?? null);
      req.onerror = () => resolve(null);
    } catch (e) {
      resolve(null);
    }
  });
}

function idbPut(store, key, value) {
  return new Promise((resolve) => {
    if (!db) return resolve();
    try {
      const tx = db.transaction(store, 'readwrite');
      tx.objectStore(store).put(value, key);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch (e) {
      resolve();
    }
  });
}

function idbDelete(store, key) {
  return new Promise((resolve) => {
    if (!db) return resolve();
    try {
      const tx = db.transaction(store, 'readwrite');
      tx.objectStore(store).delete(key);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch (e) {
      resolve();
    }
  });
}

function idbClear() {
  return new Promise((resolve) => {
    if (!db) return resolve();
    const names = ['base', 'pages', 'meta'];
    let left = names.length;
    for (const name of names) {
      try {
        const tx = db.transaction(name, 'readwrite');
        tx.objectStore(name).clear();
        tx.oncomplete = tx.onerror = () => {
          if (--left === 0) resolve();
        };
      } catch (e) {
        if (--left === 0) resolve();
      }
    }
  });
}

/* ---------------- Worker ---------------- */

let worker = null;
let workerFailed = '';
try {
  if (location.protocol === 'file:') throw new Error('file:// 无法创建 Web Worker');
  worker = new Worker('./worker.js');
} catch (err) {
  workerFailed = err && err.message ? err.message : 'Worker 创建失败';
  worker = {
    onmessage: null,
    onerror: null,
    postMessage() { /* 占位，避免后续调用报错 */ }
  };
}

worker.onmessage = (event) => {
  const msg = event.data || {};
  if (msg.type === 'ready') {
    state.total = msg.total || 0;
    state.source = msg.source || 'builtin';
    state.ready = true;
    buildCats(msg.cats || []);
    applySearch(true);
    updateStatus();
    return;
  }
  if (msg.type === 'searchResult') {
    if (msg.reqId !== reqSeq) return;
    state.total = msg.total || 0;
    state.queryMs = Math.round((msg.elapsed || 0) * 100) / 100;
    state.source = msg.source || state.source;
    pendingRange = null;
    rowData.clear();
    clearPool();
    viewport.scrollTop = 0;
    render();
    updateStatus();
    return;
  }
  if (msg.type === 'rows') {
    // rows 按“视口位置”回填：搜索结果里全局行号与视口序号不一致
    const start = msg.start | 0;
    const rows = msg.rows || [];
    for (let k = 0; k < rows.length; k++) rowData.set(start + k, rows[k]);
    if (pendingRange && msg.start === pendingRange.start) pendingRange = null;
    fillVisible();
    scheduleCache(start, rows);
    return;
  }
  if (msg.type === 'detail') {
    if (msg.row) fillDetail(msg.row);
    return;
  }
  if (msg.type === 'error') {
    statusEl.title = msg.message;
    statQuery.textContent = '引擎错误：' + msg.message;
  }
};

/* ---------------- 启动 ---------------- */

async function boot() {
  setSourceTag('同步中', 'builtin');
  db = await idbOpen();
  const cached = await idbGet('base', 'remote');

  let remote = null;
  if (navigator.onLine) remote = await fetchRemote();
  bootRemote = remote;

  const payload = remote || cached || null;
  if (payload) bootRemote = payload;
  worker.postMessage({ type: 'init', remote: payload });
  await refreshCacheCount();
}

async function fetchRemote() {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REMOTE_TIMEOUT);
  try {
    const res = await fetch(REMOTE_URL, { cache: 'no-store', signal: controller.signal });
    if (!res.ok) return null;
    const data = await res.json();
    if (!data || !Array.isArray(data.entities)) return null;
    await idbPut('base', 'remote', data);
    return data;
  } catch (e) {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

function buildCats(cats) {
  catEl.innerHTML = '<option value="">全部分类</option>';
  for (const c of cats) {
    if (!c.count) continue;
    const opt = document.createElement('option');
    opt.value = c.key;
    opt.textContent = c.name + '（' + formatNum(c.count) + '）';
    catEl.appendChild(opt);
  }
}

/* ---------------- 检索 ---------------- */

function applySearch(immediate) {
  clearTimeout(searchTimer);
  const run = () => {
    state.cat = catEl.value;
    state.query = qEl.value.trim();
    reqSeq++;
    worker.postMessage({ type: 'search', q: state.query, cat: state.cat, reqId: reqSeq });
    pendingRange = null;
    statQuery.textContent = '查询中…';
  };
  if (immediate) run();
  else searchTimer = setTimeout(run, 220);
}

/* ---------------- 虚拟滚动 ---------------- */

function layout() {
  const vh = viewport.clientHeight || 1;
  const full = state.total * ROW_H;
  const contentH = Math.max(vh, Math.min(full, MAX_HEIGHT));
  spacer.style.height = contentH + 'px';

  let logicalTop;
  if (full <= MAX_HEIGHT) {
    logicalTop = viewport.scrollTop;
  } else {
    const maxScroll = Math.max(1, contentH - vh);
    const ratio = viewport.scrollTop / maxScroll;
    logicalTop = ratio * Math.max(0, full - vh);
  }

  const first = Math.max(0, Math.floor(logicalTop / ROW_H) - 2);
  const last = Math.min(state.total - 1, Math.ceil((logicalTop + vh) / ROW_H) + 2);
  return { first, last, topOffset: viewport.scrollTop - logicalTop };
}

function render() {
  rafId = 0;
  if (!state.ready) return;
  if (state.total <= 0) {
    clearPool();
    rowData.clear();
    emptyEl.hidden = false;
    spacer.style.height = '0px';
    state.rendered = 0;
    updateStatus();
    return;
  }
  emptyEl.hidden = true;

  const { first, last, topOffset } = layout();
  for (const [i, el] of pool) {
    if (i < first || i > last) {
      el.remove();
      pool.delete(i);
    }
  }
  for (let i = first; i <= last; i++) {
    let el = pool.get(i);
    if (!el) {
      el = document.createElement('div');
      el.className = 'row';
      el.dataset.i = String(i);
      el.innerHTML = '<span class="idx"></span><span class="chip"></span>'
        + '<span class="text">…</span><span class="tags"></span>';
      pool.set(i, el);
      rowsEl.appendChild(el);
    }
    el.style.top = (topOffset + i * ROW_H) + 'px';
    fillRow(el, rowData.get(i));
  }
  state.rendered = pool.size;

  // 只保留视口附近的缓存，避免主线程持有大量对象
  for (const i of rowData.keys()) {
    if (i < first - 60 || i > last + 60) rowData.delete(i);
  }

  requestSlice(first, last);
  updateStatus();
}

function fillVisible() {
  for (const [i, el] of pool) fillRow(el, rowData.get(i));
}

function fillRow(el, row) {
  if (!row) return;
  el.children[0].textContent = String(row.i + 1);
  const chip = el.children[1];
  chip.className = 'chip ' + row.cat;
  chip.textContent = row.catName;
  el.children[2].textContent = row.text;
  el.children[3].textContent = row.tags.join(' · ');
}

function requestSlice(first, last) {
  if (pendingRange && pendingRange.start <= first && pendingRange.end >= last) return;
  pendingRange = { start: first, end: last };
  pendingReq++;
  worker.postMessage({ type: 'slice', start: first, count: last - first + 1, reqId: pendingReq });
}

function clearPool() {
  for (const el of pool.values()) el.remove();
  pool.clear();
  state.rendered = 0;
}

function scheduleRender() {
  if (rafId) return;
  rafId = requestAnimationFrame(render);
}

/* ---------------- 详情 ---------------- */

function showDetail(index) {
  const cached = rowData.get(index);
  if (cached) return fillDetail(cached);
  worker.postMessage({ type: 'detail', view: index });
}

function fillDetail(row) {
  dCat.className = 'chip ' + row.cat;
  dCat.textContent = row.catName;
  dTitle.textContent = row.zh;
  dText.textContent = row.text;
  dDesc.textContent = row.desc || '（暂无详细说明）';
  dTags.innerHTML = '';
  for (const tag of row.tags) {
    const span = document.createElement('span');
    span.textContent = tag;
    dTags.appendChild(span);
  }
  dMeta.textContent = '第 ' + formatNum(row.i + 1) + ' 条 · 来源 ' + (row.src === 'remote' ? '远程数据' : '内置数据');
  detailEl.hidden = false;
}

/* ---------------- 缓存 ---------------- */

function scheduleCache(start, rows) {
  if (!db || !rows.length) return;
  clearTimeout(cacheTimer);
  cacheTimer = setTimeout(async () => {
    const key = state.cat + '|' + state.query + '|' + start;
    const slim = rows.slice(0, 200).map((r) => ({
      i: r.i, cat: r.cat, catName: r.catName, zh: r.zh, text: r.text,
      desc: r.desc, tags: r.tags, src: r.src
    }));
    await idbPut('pages', key, slim);
    let index = (await idbGet('meta', 'pageIndex')) || [];
    index = index.filter((k) => k !== key);
    index.push(key);
    while (index.length > 30) {
      const old = index.shift();
      await idbDelete('pages', old);
    }
    await idbPut('meta', 'pageIndex', index);
    state.cachedPages = index.length;
    updateStatus();
  }, 400);
}

async function refreshCacheCount() {
  const index = (await idbGet('meta', 'pageIndex')) || [];
  state.cachedPages = index.length;
  updateStatus();
}

/* ---------------- 状态栏 ---------------- */

function setSourceTag(text, cls) {
  sourceTag.textContent = text;
  sourceTag.className = 'tag ' + cls;
}

function updateStatus() {
  statCount.innerHTML = '<b>' + formatNum(state.total) + '</b> 条';
  statQuery.innerHTML = '查询 <b>' + state.queryMs + '</b> ms';
  statRender.innerHTML = '渲染 <b>' + state.rendered + '</b> 行';
  const mem = performance.memory ? performance.memory.usedJSHeapSize : 0;
  statMem.innerHTML = '内存 <b>' + (mem ? (mem / 1048576).toFixed(1) : '—') + '</b> MB';
  statCache.innerHTML = '缓存 <b>' + state.cachedPages + '</b> 页';

  if (state.source === 'remote') setSourceTag('远程数据', 'remote');
  else if (bootRemote) setSourceTag('本地缓存', 'cache');
  else setSourceTag('内置数据', 'builtin');
}

function formatNum(n) {
  return Number(n || 0).toLocaleString('zh-CN');
}

/* ---------------- 事件 ---------------- */

viewport.addEventListener('scroll', scheduleRender, { passive: true });
window.addEventListener('resize', scheduleRender);
if (window.visualViewport) {
  // iOS Safari 键盘弹出/地址栏收起时，视口高度会变化
  window.visualViewport.addEventListener('resize', scheduleRender);
}

qEl.addEventListener('input', () => applySearch(false));
qEl.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') applySearch(true);
});
catEl.addEventListener('change', () => applySearch(true));

goEl.addEventListener('click', () => {
  const n = Math.max(1, Math.min(state.total, parseInt(jumpEl.value, 10) || 1));
  jumpEl.value = String(n);
  const vh = viewport.clientHeight || 1;
  const full = state.total * ROW_H;
  const contentH = Math.max(vh, Math.min(full, MAX_HEIGHT));
  if (full <= MAX_HEIGHT) {
    viewport.scrollTop = (n - 1) * ROW_H;
  } else {
    const maxScroll = Math.max(1, contentH - vh);
    viewport.scrollTop = ((n - 1) * ROW_H / Math.max(1, full - vh)) * maxScroll;
  }
  scheduleRender();
});
jumpEl.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') goEl.click();
});

rowsEl.addEventListener('click', (e) => {
  const row = e.target.closest('.row');
  if (!row) return;
  showDetail(Number(row.dataset.i));
});

dClose.addEventListener('click', () => {
  detailEl.hidden = true;
});

clearEl.addEventListener('click', async () => {
  if (!confirm('清空本地缓存（IndexedDB）并重新加载？')) return;
  await idbClear();
  location.reload();
});

document.addEventListener('keydown', (e) => {
  if (e.key === '/' && document.activeElement !== qEl) {
    e.preventDefault();
    qEl.focus();
  }
  if (e.key === 'Escape') detailEl.hidden = true;
});

window.addEventListener('online', async () => {
  const remote = await fetchRemote();
  if (remote) {
    bootRemote = remote;
    worker.postMessage({ type: 'init', remote });
  } else {
    updateStatus();
  }
});

window.addEventListener('offline', () => {
  setSourceTag('离线模式', 'cache');
});

/* ---------------- GitHub 仓库面板 ---------------- */

const ghOpen = document.getElementById('ghOpen');
const ghPanel = document.getElementById('ghPanel');
const ghClose = document.getElementById('ghClose');
const ghSearch = document.getElementById('ghSearch');
const ghList = document.getElementById('ghList');
const ghMetaEl = document.getElementById('ghMeta');
const ghOnline = document.getElementById('ghOnline');
const ghLocal = document.getElementById('ghLocal');
const ghMore = document.getElementById('ghMore');

const ghState = { repos: [], mode: 'local', shown: 50, loaded: false, meta: null };

let releasesTextPromise = null;
const releaseCache = new Map();

async function fetchGzText(url) {
  const res = await fetch(url, { cache: 'no-store' });
  if (!res.ok) throw new Error('HTTP ' + res.status);
  if (!('DecompressionStream' in window)) throw new Error('浏览器不支持 gzip 解压');
  const stream = res.body.pipeThrough(new DecompressionStream('gzip'));
  return await new Response(stream).text();
}

async function fetchGzJson(gzUrl, plainUrl) {
  try {
    return JSON.parse(await fetchGzText(gzUrl));
  } catch (e) {
    const res = await fetch(plainUrl, { cache: 'no-store' });
    if (!res.ok) throw e;
    return await res.json();
  }
}

async function releasesFor(repoName) {
  if (releaseCache.has(repoName)) return releaseCache.get(repoName);
  if (!releasesTextPromise) {
    releasesTextPromise = fetchGzText('../data/github/releases.jsonl.gz')
      .then((text) => {
        idbPut('base', 'ghReleases', text);
        return text;
      })
      .catch(async () => (await idbGet('base', 'ghReleases')) || '');
  }
  const text = await releasesTextPromise;
  const items = [];
  if (text) {
    for (const line of text.split('\n')) {
      if (!line) continue;
      try {
        const record = JSON.parse(line);
        if (record.repo === repoName) items.push(record);
      } catch (e) { /* 跳过坏行 */ }
    }
  }
  releaseCache.set(repoName, items);
  return items;
}

async function loadGhSnapshot() {
  ghMetaEl.textContent = '读取本地快照…';
  try {
    const repos = await fetchGzJson('../data/github/repos.json.gz', '../data/github/repos.json');
    let meta = null;
    try {
      const m = await fetch('../data/github/meta.json', { cache: 'no-store' });
      if (m.ok) meta = await m.json();
    } catch (e) { /* 快照缺 meta 时仍可展示 */ }
    ghState.repos = Array.isArray(repos) ? repos : [];
    ghState.meta = meta;
    ghState.mode = 'local';
    ghState.shown = 50;
    ghState.loaded = true;
    idbPut('base', 'ghRepos', ghState.repos);
    const when = meta && meta.fetchedAtText ? meta.fetchedAtText.slice(0, 10) : '未知日期';
    ghMetaEl.textContent = '本地快照 · 采集于 ' + when + ' · '
      + formatNum(ghState.repos.length) + ' 个仓库'
      + (meta ? '（GitHub 共 ' + formatNum(meta.totalAvailable) + '）' : '');
    renderGh();
  } catch (e) {
    const cached = await idbGet('base', 'ghRepos');
    if (Array.isArray(cached) && cached.length) {
      ghState.repos = cached;
      ghState.mode = 'cache';
      ghState.shown = 50;
      ghState.loaded = true;
      ghMetaEl.textContent = '离线缓存 · ' + formatNum(cached.length) + ' 个仓库（上次同步）';
      renderGh();
      return;
    }
    ghState.repos = [];
    ghMetaEl.textContent = '未找到本地快照';
    ghList.innerHTML = '<p class="ghEmpty">请先运行 <code>node ai/tools/github-sync.js</code> 生成快照，再回到本页。</p>';
    ghMore.hidden = true;
  }
}

async function ghSearchOnline() {
  ghMetaEl.textContent = '在线搜索中…';
  try {
    const url = 'https://api.github.com/search/repositories?q=topic%3Amindustry-mod'
      + '&sort=stars&order=desc&per_page=100';
    const res = await fetch(url, { headers: { Accept: 'application/vnd.github+json' } });
    if (!res.ok) {
      throw new Error('HTTP ' + res.status + (res.status === 403 ? '（未认证限流）' : ''));
    }
    const data = await res.json();
    ghState.repos = (data.items || []).map(mapOnlineRepo);
    ghState.mode = 'online';
    ghState.shown = 50;
    ghState.loaded = true;
    ghMetaEl.textContent = '在线实时 · 返回 ' + ghState.repos.length
      + ' 个（GitHub 共 ' + formatNum(data.total_count) + '，搜索最多取前 1000）';
    renderGh();
  } catch (e) {
    ghMetaEl.textContent = '在线搜索失败：' + e.message + '，可继续使用本地快照';
  }
}

function mapOnlineRepo(repo) {
  const text = ((repo.name || '') + ' ' + (repo.description || '') + ' '
    + (repo.topics || []).join(' ')).toLowerCase();
  let catName = '游戏内容模组';
  if (/plugin|library|api|sdk|framework/.test(text)) catName = '开发库 / 插件';
  else if (/server|dedicated|host/.test(text)) catName = '服务器相关';
  else if (/tool|editor|calculator|map|schematic|generator/.test(text)) catName = '工具 / 编辑器';
  else if (/asset|sprite|texture|sound|music/.test(text)) catName = '美术与音频资源';
  const days = repo.pushed_at ? (Date.now() - Date.parse(repo.pushed_at)) / 86400000 : 9999;
  const activity = days < 30 ? '活跃' : days < 180 ? '维护中' : days < 540 ? '低频' : '停更';
  return {
    full_name: repo.full_name,
    html_url: repo.html_url,
    description: repo.description || '',
    topics: repo.topics || [],
    language: repo.language || '',
    stars: repo.stargazers_count || 0,
    pushed_at: repo.pushed_at || '',
    analysis: { summary: catName + '，' + activity + '。' + (repo.description || '') },
    releases: { status: 'online_not_fetched', count: 0, items: [] }
  };
}

function renderGh() {
  const q = ghSearch.value.trim().toLowerCase();
  const filtered = ghState.repos.filter((repo) => !q || ghHay(repo).indexOf(q) >= 0);
  const slice = filtered.slice(0, ghState.shown);
  ghList.innerHTML = '';
  if (!slice.length) {
    ghList.innerHTML = '<p class="ghEmpty">没有匹配的仓库</p>';
  } else {
    const fragment = document.createDocumentFragment();
    for (const repo of slice) fragment.appendChild(buildRepoCard(repo));
    ghList.appendChild(fragment);
  }
  const rest = filtered.length - ghState.shown;
  ghMore.hidden = rest <= 0;
  if (rest > 0) ghMore.textContent = '加载更多（剩余 ' + formatNum(rest) + '）';
}

function ghHay(repo) {
  return ((repo.full_name || '') + ' ' + (repo.description || '') + ' '
    + (repo.topics || []).join(' ') + ' '
    + (repo.analysis && repo.analysis.summary ? repo.analysis.summary : '')).toLowerCase();
}

function buildRepoCard(repo) {
  const card = document.createElement('article');
  card.className = 'ghRepo';

  const header = document.createElement('header');
  const link = document.createElement('a');
  link.href = repo.html_url;
  link.target = '_blank';
  link.rel = 'noreferrer';
  link.textContent = repo.full_name;
  header.appendChild(link);

  const star = document.createElement('span');
  star.className = 'ghStars';
  star.textContent = '★ ' + formatNum(repo.stars);
  header.appendChild(star);

  if (repo.language) {
    const lang = document.createElement('span');
    lang.className = 'ghLang';
    lang.textContent = repo.language;
    header.appendChild(lang);
  }

  const date = document.createElement('span');
  date.className = 'ghDate';
  date.textContent = '更新 ' + (repo.pushed_at || '').slice(0, 10);
  header.appendChild(date);
  card.appendChild(header);

  const summary = document.createElement('p');
  summary.className = 'ghSummary';
  summary.textContent = (repo.analysis && repo.analysis.summary) || repo.description || '暂无简介';
  card.appendChild(summary);

  const topics = document.createElement('div');
  topics.className = 'ghTopics';
  for (const tag of (repo.topics || []).slice(0, 8)) {
    const span = document.createElement('span');
    span.textContent = tag;
    topics.appendChild(span);
  }
  card.appendChild(topics);

  const rel = repo.releases || { status: 'none', count: 0, items: [] };
  const toggle = document.createElement('button');
  toggle.type = 'button';
  toggle.className = 'ghToggle';
  toggle.textContent = rel.status === 'ok'
    ? '版本记录（' + rel.count + '）'
    : rel.status === 'none' ? '无 Release'
      : rel.status === 'online_not_fetched' ? '在线结果未含版本日志'
        : '版本记录未采集';
  card.appendChild(toggle);

  const box = document.createElement('div');
  box.className = 'ghReleases';
  box.hidden = true;
  toggle.addEventListener('click', async () => {
    box.hidden = !box.hidden;
    if (box.hidden || box.dataset.filled) return;
    box.dataset.filled = '1';
    if (!rel.items || !rel.items.length) {
      fillGhReleases(box, rel);
      return;
    }
    const pending = document.createElement('p');
    pending.className = 'ghEmpty';
    pending.textContent = '加载版本日志…';
    box.appendChild(pending);
    const full = await releasesFor(repo.full_name);
    box.innerHTML = '';
    fillGhReleases(box, { status: rel.status, items: full.length ? full : rel.items });
  });
  card.appendChild(box);
  return card;
}

function fillGhReleases(box, rel) {
  if (!rel.items || !rel.items.length) {
    const p = document.createElement('p');
    p.className = 'ghEmpty';
    p.textContent = rel.status === 'rate_limited'
      ? '未采集：GitHub 未认证限流。提供 GITHUB_TOKEN 后运行 github-releases 可补齐。'
      : rel.status === 'not_collected'
        ? '未采集版本日志：可运行 github-releases 工具补齐（配置 Token 可全量）。'
        : rel.status === 'online_not_fetched'
          ? '在线搜索结果不含版本日志，请切换到「本地快照」查看已采集记录。'
          : '该仓库没有发布 Release。';
    box.appendChild(p);
    return;
  }
  for (const item of rel.items.slice(0, 100)) {
    const details = document.createElement('details');
    const summary = document.createElement('summary');
    summary.textContent = (item.tag || '') + ' · ' + (item.name || '')
      + (item.published_at ? ' · ' + item.published_at.slice(0, 10) : '')
      + (item.prerelease ? ' · 预发布' : '');
    details.appendChild(summary);
    const pre = document.createElement('pre');
    pre.textContent = item.body || '（该版本没有填写更新说明）';
    details.appendChild(pre);
    box.appendChild(details);
  }
}

ghOpen.addEventListener('click', () => {
  ghPanel.hidden = false;
  if (!ghState.loaded) loadGhSnapshot();
});
ghClose.addEventListener('click', () => { ghPanel.hidden = true; });
ghLocal.addEventListener('click', loadGhSnapshot);
ghOnline.addEventListener('click', ghSearchOnline);
ghSearch.addEventListener('input', () => {
  ghState.shown = 50;
  renderGh();
});
ghMore.addEventListener('click', () => {
  ghState.shown += 50;
  renderGh();
});

function showFatal(detail) {
  const box = document.createElement('div');
  box.className = 'fatal';

  const h = document.createElement('h2');
  h.textContent = '需要通过本地服务器打开';
  box.appendChild(h);

  const p = document.createElement('p');
  p.textContent = '当前页面没有运行在 http 环境，浏览器禁止 Web Worker 与本地数据请求。'
    + (detail ? '（' + detail + '）' : '');
  box.appendChild(p);

  const pre = document.createElement('pre');
  pre.textContent = '双击 ai\\web\\启动.bat\n'
    + '或执行：\n  cd ai\\web\n  node serve.js 8099\n'
    + '然后访问 http://127.0.0.1:8099/';
  box.appendChild(pre);

  document.body.appendChild(box);
  statQuery.textContent = '未启动：请用本地服务器打开';
}

if (workerFailed) {
  showFatal(workerFailed);
} else {
  worker.onerror = (event) => {
    workerFailed = event && event.message ? event.message : 'Worker 运行出错';
    showFatal(workerFailed);
  };
  boot();
}

if ('serviceWorker' in navigator && location.protocol.indexOf('http') === 0) {
  navigator.serviceWorker.register('./sw.js').catch(() => {
    // 本地文件或旧浏览器不支持时静默跳过
  });
}
