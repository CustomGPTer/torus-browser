// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
/*
 * Torus Shields+ background page.
 * Blocks ads, trackers, malware and cookie banners, cleans links, routes Tor
 * tabs through Tor, and talks to the app over the "browser" native port.
 */
'use strict';

const F = self.TorusFilters;
const C = self.TorusClean;

const state = {
  ready: false,
  engine: null,
  psl: null,
  catalogue: null,
  config: {
    level: 'standard',        // standard | aggressive | off
    siteOff: [],              // hosts with Shields switched off
    cosmetic: true,
    cleanLinks: true,
    skipAmp: true,
    cookieReject: true,
    dataSaver: false,         // true only while on mobile data with Data saver on
    vpnBlock: false,          // "Only browse with a VPN" and no VPN is up
    torPort: 0,
    torReady: false,
    torNonce: 'a',
    torTabs: [],
    bypass: [],               // hosts the user chose to open despite a warning (this session)
    listUpdates: true,
  },
  siteOff: new Set(),
  bypass: new Set(),
  torTabs: new Set(),
  tabs: new Map(),            // tabId -> { top, count, kinds: {}, hosts: {} }
  port: null,
  pending: [],
  readyWaiters: [],
};

const ALLOWED_SCHEMES = /^(moz-extension|data|blob|about|resource|chrome|view-source|file|javascript):/i;

// ---- Port to the app ---------------------------------------------------------
function connect() {
  try {
    state.port = browser.runtime.connectNative('browser');
    state.port.onMessage.addListener(onAppMessage);
    state.port.onDisconnect.addListener(() => { state.port = null; setTimeout(connect, 1000); });
    post({ type: 'hello' });
  } catch (e) {
    state.port = null;
    setTimeout(connect, 2000);
  }
}

function post(msg) {
  if (state.port) { try { state.port.postMessage(msg); } catch (e) { /* app gone */ } }
}

async function onAppMessage(msg) {
  if (!msg || !msg.type) return;
  switch (msg.type) {
    case 'config': {
      const before = state.config.level;
      Object.assign(state.config, msg.config || {});
      state.siteOff = new Set(state.config.siteOff || []);
      state.bypass = new Set(state.config.bypass || []);
      state.torTabs = new Set((state.config.torTabs || []).map(Number));
      await browser.storage.local.set({ torTabs: [...state.torTabs], level: state.config.level });
      if (state.config.level !== before && state.ready) await buildEngine();
      post({ type: 'configured', level: state.config.level });
      break;
    }
    case 'torTab': {
      if (msg.on) state.torTabs.add(Number(msg.tabId)); else state.torTabs.delete(Number(msg.tabId));
      await browser.storage.local.set({ torTabs: [...state.torTabs] });
      break;
    }
    case 'updateLists':
      updateLists(true).then(r => post({ type: 'listsUpdated', result: r }));
      break;
    case 'listInfo':
      post({ type: 'listInfo', id: msg.id, info: await listInfo() });
      break;
    case 'reader': {
      const a = await extractArticle(msg.tabId);
      if (a) articles.set(msg.id, a);
      post({ type: 'reader', id: msg.id, tabId: msg.tabId, ok: !!a, title: a ? a.title : '', text: a ? a.text : '', lang: a ? a.lang : '', url: a ? a.url : '' });
      break;
    }
    case 'text':
      post({ type: 'text', id: msg.id, tabId: msg.tabId, text: await pageText(msg.tabId, msg.max || 12000) });
      break;
    case 'media':
      post({ type: 'media', id: msg.id, tabId: msg.tabId, items: await pageMedia(msg.tabId) });
      break;
    case 'stats':
      post({ type: 'stats', id: msg.id, tabId: msg.tabId, stats: tabStats(msg.tabId) });
      break;
    case 'popupCheck': {
      await waitReady();
      post({ type: 'popupCheck', id: msg.id, block: popupBlock(msg.url, msg.opener, Number(msg.tabId)) });
      break;
    }
    case 'storeArticle':
      articles.set(msg.key, msg.article);
      break;
  }
}

// ---- Lists ---------------------------------------------------------------------
async function loadCatalogue() {
  if (!state.catalogue) state.catalogue = await (await fetch(browser.runtime.getURL('lists.json'))).json();
  return state.catalogue;
}

function listsForLevel(cat, level) {
  if (level === 'off') return [];
  return cat.lists.filter(l => level === 'aggressive' || l.level === 'standard');
}

async function bundled(id) {
  try { return await (await fetch(browser.runtime.getURL('lists/' + id + '.json'))).json(); } catch (e) { return null; }
}

async function getList(l) {
  const key = 'list:' + l.id;
  const got = await browser.storage.local.get(key);
  // A list saved in an older format is replaced by the bundled copy until the next update.
  if (got[key] && (got[key].cv === F.CV || !l.bundled)) return got[key];
  return l.bundled ? bundled(l.id) : null;
}

async function buildEngine() {
  const cat = await loadCatalogue();
  if (!state.psl) state.psl = new F.Psl(await (await fetch(browser.runtime.getURL('lists/psl.json'))).json());
  const parts = [];
  for (const l of listsForLevel(cat, state.config.level)) {
    const c = await getList(l);
    if (c) parts.push(c);
  }
  const t0 = Date.now();
  state.engine = parts.length ? new F.Engine(F.merge(parts), state.psl) : null;
  post({ type: 'engine', rules: state.engine ? state.engine.netCount : 0, ms: Date.now() - t0, level: state.config.level });
}

async function updateLists(force) {
  const cat = await loadCatalogue();
  const meta = (await browser.storage.local.get('listsChecked')).listsChecked || 0;
  const stale = await anyStale(cat);
  if (!force && !stale && (!state.config.listUpdates || Date.now() - meta < 24 * 3600 * 1000)) return { skipped: true };
  let updated = 0, failed = 0;
  for (const l of listsForLevel(cat, 'aggressive')) {
    try {
      const res = await fetch(l.url, { cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer' });
      if (!res.ok) { failed++; continue; }
      const text = await res.text();
      if (text.length < 1000) { failed++; continue; }
      const c = F.compileList(text, l.kind);
      if (c.rules < 50) { failed++; continue; }
      c.updated = new Date().toISOString();
      await browser.storage.local.set({ ['list:' + l.id]: c });
      updated++;
    } catch (e) { failed++; }
  }
  await browser.storage.local.set({ listsChecked: Date.now() });
  if (updated) await buildEngine();
  return { updated, failed, at: Date.now() };
}

async function anyStale(cat) {
  for (const l of listsForLevel(cat, 'aggressive')) {
    const key = 'list:' + l.id;
    const got = await browser.storage.local.get(key);
    if (got[key] && got[key].cv !== F.CV) return true;
  }
  return false;
}

async function listInfo() {
  const cat = await loadCatalogue();
  const out = [];
  for (const l of cat.lists) {
    const c = await getList(l);
    out.push({ id: l.id, name: l.name, kind: l.kind, level: l.level, rules: c ? c.rules : 0, updated: c ? c.updated : null });
  }
  const checked = (await browser.storage.local.get('listsChecked')).listsChecked || 0;
  return { lists: out, checked, active: state.engine ? state.engine.netCount : 0 };
}

// ---- Helpers --------------------------------------------------------------------
function hostOf(url) { return F.hostOf(url || ''); }

function topHostFor(d) {
  if (d.type === 'main_frame') return hostOf(d.url);
  if (d.frameAncestors && d.frameAncestors.length) return hostOf(d.frameAncestors[d.frameAncestors.length - 1].url);
  const t = state.tabs.get(d.tabId);
  if (t && t.top) return t.top;
  return hostOf(d.documentUrl || d.originUrl || '');
}

function siteIsOff(host) {
  if (!host) return false;
  let h = host;
  while (h) {
    if (state.siteOff.has(h)) return true;
    const dot = h.indexOf('.');
    if (dot < 0) break;
    h = h.slice(dot + 1);
  }
  return false;
}

function tabInfo(tabId) {
  let t = state.tabs.get(tabId);
  if (!t) { t = { top: '', count: 0, kinds: {}, hosts: {} }; state.tabs.set(tabId, t); }
  return t;
}

function tabStats(tabId) {
  const t = state.tabs.get(Number(tabId));
  if (!t) return { count: 0, kinds: {}, hosts: [] };
  const hosts = Object.entries(t.hosts).sort((a, b) => b[1] - a[1]).slice(0, 40);
  return { count: t.count, kinds: t.kinds, hosts };
}

let flushTimer = 0;
const dirtyTabs = new Set();
const dayCounts = {};
function recordBlock(d, kind, host, top) {
  if (d.tabId < 0) return;
  const t = tabInfo(d.tabId);
  t.count++;
  t.kinds[kind] = (t.kinds[kind] || 0) + 1;
  t.hosts[host] = (t.hosts[host] || 0) + 1;
  const k = kind + '|' + (top || '');
  dayCounts[k] = (dayCounts[k] || 0) + 1;
  dirtyTabs.add(d.tabId);
  if (!flushTimer) flushTimer = setTimeout(flush, 400);
}

function flush() {
  flushTimer = 0;
  for (const id of dirtyTabs) {
    const t = state.tabs.get(id);
    if (t) post({ type: 'blocked', tabId: id, count: t.count, kinds: t.kinds });
  }
  dirtyTabs.clear();
  const counts = Object.assign({}, dayCounts);
  for (const k in dayCounts) delete dayCounts[k];
  if (Object.keys(counts).length) post({ type: 'tally', counts });
}

function waitReady() {
  if (state.ready) return Promise.resolve();
  return new Promise(res => {
    state.readyWaiters.push(res);
    setTimeout(res, 15000); // never hold a page for ever
  });
}

// ---- Pop-ups ------------------------------------------------------------------------
// The app asks before a page's new window appears (and while that window first loads).
// Returns the list kind that blocks it, or '' to let it open.
function popupBlock(url, opener, tabId) {
  if (!/^https?:/i.test(url || '')) return '';
  const cfg = state.config;
  if (cfg.level === 'off' || !state.engine) return '';
  const top = hostOf(opener || '');
  if (siteIsOff(top)) return '';
  const host = hostOf(url);
  if (!host || host === top) return '';
  const f = state.engine.match({ url, type: 'popup', host, ctxHost: top || host, topHost: top });
  if (!f) return '';
  if (tabId >= 0) recordBlock({ tabId }, f.k, host, top);
  return f.k || 'ads';
}

// ---- Request blocking --------------------------------------------------------------
function onBeforeRequest(d) {
  if (ALLOWED_SCHEMES.test(d.url)) return {};
  if (!state.ready) return waitReady().then(() => decide(d));
  return decide(d);
}

const BLOCK_PAGE = browser.runtime.getURL('blocked.html');

function decide(d) {
  const cfg = state.config;
  if (cfg.vpnBlock) {
    if (d.type === 'main_frame') return { redirectUrl: BLOCK_PAGE + '?why=vpn&u=' + encodeURIComponent(d.url) };
    return { cancel: true };
  }
  const isMain = d.type === 'main_frame';
  const host = hostOf(d.url);
  const top = topHostFor(d);
  // A brand-new window that another page sends somewhere (pop-up ads often open blank first,
  // then point the new window at the advert): check the address against the pop-up rules.
  if (isMain && d.tabId >= 0 && !state.tabs.has(d.tabId) && /^https?:/i.test(d.originUrl || '')) {
    const why = popupBlock(d.url, d.originUrl, -1);
    if (why) {
      post({ type: 'popupBlocked', url: d.url, opener: d.originUrl, kind: why });
      return { cancel: true };
    }
  }
  if (isMain && d.tabId >= 0) {
    const t = tabInfo(d.tabId);
    t.top = host; t.count = 0; t.kinds = {}; t.hosts = {};
    post({ type: 'blocked', tabId: d.tabId, count: 0, kinds: {} });
  }
  const off = siteIsOff(top);
  if (isMain && !off) {
    if (cfg.cleanLinks || cfg.skipAmp) {
      const cleaned = C.clean(d.url, { bounce: cfg.cleanLinks || cfg.skipAmp });
      if (cleaned && cleaned !== d.url) {
        post({ type: 'cleaned', tabId: d.tabId, from: d.url, to: cleaned });
        recordBlock(d, 'links', host, host);
        return { redirectUrl: cleaned };
      }
    }
  }
  if (off) return {};
  if (cfg.dataSaver && (d.type === 'image' || d.type === 'imageset' || d.type === 'media' && !isMain)) return { cancel: true };
  const eng = state.engine;
  if (!eng) {
    if (state.ready) return {}; // Shields+ is set to block nothing
    // Lists not loaded yet (very slow phone): fail safe by refusing other sites' files until they are.
    const two = h => h.split('.').slice(-2).join('.');
    return !isMain && top && two(host) !== two(top) ? { cancel: true } : {};
  }
  const f = eng.match({ url: d.url, type: d.type, host, ctxHost: hostOf(d.documentUrl || d.originUrl || '') || top, topHost: top });
  if (!f) return {};
  if (isMain) {
    if (state.bypass.has(host)) return {};
    // Pages on a list open a warning instead of a dead end.
    return { redirectUrl: BLOCK_PAGE + '?why=' + (f.k === 'malware' ? 'malware' : 'list') + '&k=' + f.k + '&u=' + encodeURIComponent(d.url) };
  }
  if (d.type === 'sub_frame' && f.k === 'malware') { recordBlock(d, 'malware', host, top); return { cancel: true }; }
  recordBlock(d, f.k, host, top);
  return { cancel: true };
}

browser.webRequest.onBeforeRequest.addListener(onBeforeRequest, { urls: ['<all_urls>'] }, ['blocking']);

// ---- Tor routing -------------------------------------------------------------------
// Tor tabs register themselves (tor.html) before they load any web page, so a
// Tor tab never sends a request outside Tor. Private requests that belong to no
// tab (workers, favicons) also go through Tor while any Tor tab is open.
let torStoreLoaded = false;
async function loadTorTabs() {
  if (torStoreLoaded) return;
  const s = await browser.storage.local.get('torTabs');
  for (const id of (s.torTabs || [])) state.torTabs.add(Number(id));
  torStoreLoaded = true;
}

function torProxy(d) {
  const cfg = state.config;
  if (!cfg.torReady || !cfg.torPort) {
    // Fail closed: a dead local port, so nothing leaves the phone outside Tor.
    return { type: 'socks', host: '127.0.0.1', port: 9, proxyDNS: true, failoverTimeout: 1 };
  }
  let site = '';
  try {
    const top = topHostFor(d);
    site = state.psl ? state.psl.domain(top) : top;
  } catch (e) { site = 'x'; }
  // One Tor circuit per site, refreshed by New Tor identity.
  return { type: 'socks', host: '127.0.0.1', port: cfg.torPort, proxyDNS: true, username: (site || 'x') + ':' + cfg.torNonce, password: 'torus', failoverTimeout: 5 };
}

async function onProxy(d) {
  if (!torStoreLoaded) await loadTorTabs();
  if (ALLOWED_SCHEMES.test(d.url)) return { type: 'direct' };
  if (state.torTabs.has(d.tabId)) return torProxy(d);
  if (d.tabId === -1 && d.incognito && state.torTabs.size) return torProxy(d);
  return { type: 'direct' };
}
browser.proxy.onRequest.addListener(onProxy, { urls: ['<all_urls>'] });

// ---- Content scripts ------------------------------------------------------------
const articles = new Map();

// A page script says hello: tell it its tab and settings, and add the cosmetic rules for its site
// (after the lists have loaded, so the first page after start-up gets them too).
function hello(msg, sender, tabId) {
  const host = hostOf(msg.url);
  const top = msg.top ? host : (state.tabs.get(tabId) || {}).top || host;
  const off = siteIsOff(top) || state.config.level === 'off';
  const tor = state.torTabs.has(tabId);
  const reply = {
    tabId, tor, off,
    cookieReject: state.config.cookieReject && !off,
    skipAmp: state.config.skipAmp && !off,
  };
  if (!off && state.config.cosmetic && state.engine && /^https?:/.test(msg.url)) {
    const css = state.engine.cosmeticFor(host, sender.frameId === 0);
    if (css) {
      browser.tabs.insertCSS(tabId, { code: css, frameId: sender.frameId, cssOrigin: 'user', runAt: 'document_start' }).catch(() => {});
    }
  }
  // The app learns which tab this is only after this reply, so send the count again once it can match it.
  if (msg.top && tabId >= 0) setTimeout(() => { dirtyTabs.add(tabId); if (!flushTimer) flushTimer = setTimeout(flush, 0); }, 600);
  return reply;
}

browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg) return;
  const tabId = sender.tab ? sender.tab.id : -1;
  if (msg.type === 'hi') return (state.ready ? Promise.resolve() : waitReady()).then(() => hello(msg, sender, tabId));
  if (msg.type === 'claim') {
    // From tor.html: this tab is a Tor tab.
    if (msg.mode === 'tor') state.torTabs.add(tabId);
    return browser.storage.local.set({ torTabs: [...state.torTabs] }).then(() => {
      post({ type: 'claimed', tabId, mode: msg.mode, key: msg.key });
      return { ok: true, torReady: state.config.torReady };
    });
  }
  if (msg.type === 'torStatus') return Promise.resolve({ ready: state.config.torReady });
  if (msg.type === 'article') return Promise.resolve(articles.get(msg.key) || null);
  if (msg.type === 'proceed') {
    state.bypass.add(hostOf(msg.url));
    post({ type: 'bypass', host: hostOf(msg.url) });
    return Promise.resolve({ ok: true });
  }
  if (msg.type === 'bannerRejected') {
    recordBlock({ tabId }, 'cookies', hostOf(msg.url), hostOf(msg.url));
    return;
  }
});

// ---- Page tools (reader, text for the assistant, media) ----------------------------
async function extractArticle(tabId) {
  try {
    await browser.tabs.executeScript(tabId, { file: '/Readability.js', runAt: 'document_idle' });
    const res = await browser.tabs.executeScript(tabId, {
      runAt: 'document_idle',
      code: `(() => {
        try {
          const doc = document.cloneNode(true);
          const a = new Readability(doc, { charThreshold: 400 }).parse();
          if (!a) return null;
          return { title: a.title, byline: a.byline, site: a.siteName || location.hostname, content: a.content,
                   text: a.textContent, length: a.length, url: location.href, lang: document.documentElement.lang || '' };
        } catch (e) { return null; }
      })()`,
    });
    return res && res[0];
  } catch (e) { return null; }
}

async function pageText(tabId, max) {
  try {
    const res = await browser.tabs.executeScript(tabId, {
      code: `(() => ({ title: document.title, url: location.href, text: (document.body ? document.body.innerText : '').slice(0, ${Number(max) || 12000}) }))()`,
    });
    return res && res[0];
  } catch (e) { return null; }
}

async function pageMedia(tabId) {
  try {
    const res = await browser.tabs.executeScript(tabId, {
      allFrames: true,
      code: `(() => {
        const out = [];
        const seen = new Set();
        const add = (src, kind, title, poster) => {
          if (!src || seen.has(src) || !/^https?:/i.test(src)) return;
          if (/\\.m3u8|\\.mpd/i.test(src)) return;
          seen.add(src); out.push({ src, kind, title: title || document.title, poster: poster || '', page: location.href });
        };
        for (const m of document.querySelectorAll('video, audio')) {
          const kind = m.tagName.toLowerCase();
          add(m.currentSrc || m.src, kind, m.title, m.poster);
          for (const s of m.querySelectorAll('source')) add(s.src, kind, m.title, m.poster);
        }
        return out;
      })()`,
    });
    return [].concat(...(res || []).filter(Boolean));
  } catch (e) { return []; }
}

browser.tabs.onRemoved.addListener(id => { state.tabs.delete(id); });

// ---- Start ----------------------------------------------------------------------------
(async function start() {
  connect();
  await loadTorTabs();
  const s = await browser.storage.local.get('level');
  if (s.level) state.config.level = s.level;
  try { await buildEngine(); } catch (e) { post({ type: 'error', where: 'engine', message: String(e) }); }
  state.ready = true;
  for (const w of state.readyWaiters.splice(0)) w();
  post({ type: 'ready', rules: state.engine ? state.engine.netCount : 0 });
  setTimeout(() => updateLists(false).then(r => post({ type: 'listsUpdated', result: r })).catch(() => {}), 30000);
  browser.alarms.create('lists', { periodInMinutes: 360 });
  browser.alarms.onAlarm.addListener(a => { if (a.name === 'lists') updateLists(false).then(r => post({ type: 'listsUpdated', result: r })).catch(() => {}); });
})();
