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
  // What the running engine was built from, so the app can show partial protection.
  built: { level: '', missing: [], degraded: false, error: '' },
  privateTabs: new Set(),     // tabs known to be private or Tor (never counted in the saved report)
  normalTabs: new Set(),      // tabs known to be normal
};

const VERSION = (browser.runtime.getManifest && browser.runtime.getManifest().version) || '';

const ALLOWED_SCHEMES = /^(moz-extension|data|blob|about|resource|chrome|view-source|file|javascript):/i;

// ---- Port to the app ---------------------------------------------------------
function connect() {
  try {
    state.port = browser.runtime.connectNative('browser');
    state.port.onMessage.addListener(onAppMessage);
    state.port.onDisconnect.addListener(() => { state.port = null; setTimeout(connect, 1000); });
    post({ type: 'hello', version: VERSION });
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
      post({ type: 'configured', level: state.config.level, version: VERSION });
      break;
    }
    case 'torTab': {
      if (msg.on) state.torTabs.add(Number(msg.tabId)); else state.torTabs.delete(Number(msg.tabId));
      await browser.storage.local.set({ torTabs: [...state.torTabs] });
      break;
    }
    case 'updateLists':
      // The reply carries the request's id, so the app reports the real outcome.
      updateLists(true).then(r => post({ type: 'listsUpdated', id: msg.id, result: r }))
        .catch(e => post({ type: 'listsUpdated', id: msg.id, result: { updated: 0, failed: -1, error: String(e) } }));
      break;
    case 'reset':
      // Burn: drop everything kept in memory for the session.
      for (const k in dayCounts) delete dayCounts[k];
      dirtyTabs.clear();
      articles.clear();
      state.bypass.clear();
      state.tabs.clear();
      state.privateTabs.clear();
      state.normalTabs.clear();
      post({ type: 'reset', id: msg.id });
      break;
    case 'forgetArticles':
      articles.clear();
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
      post({ type: 'popupCheck', id: msg.id, block: popupBlock(msg.url, msg.opener, Number(msg.tabId), !!msg.private) });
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

// Builds the engine for the level the app asked for. A list that can't be read is reported
// (partial protection) instead of silently leaving gaps, the last good engine is kept if the
// build fails, and a level change that arrives during the build is built straight after.
let building = null;
async function buildEngine() {
  if (building) { building.again = true; return building.done; }
  const job = { again: false, done: null };
  building = job;
  job.done = (async () => {
    try {
      do {
        job.again = false;
        await buildOnce(state.config.level);
      } while (job.again || state.built.level !== state.config.level);
    } finally { building = null; }
  })();
  return job.done;
}

async function buildOnce(level) {
  const t0 = Date.now();
  const missing = [];
  let error = '';
  try {
    const cat = await loadCatalogue();
    if (!state.psl) {
      try { state.psl = new F.Psl(await (await fetch(browser.runtime.getURL('lists/psl.json'))).json()); }
      catch (e) { missing.push('psl'); error = 'public suffix list: ' + e; }
    }
    const parts = [];
    for (const l of listsForLevel(cat, level)) {
      let c = null;
      try { c = await getList(l); } catch (e) { c = null; }
      if (c && c.net) parts.push(c);
      else if (l.bundled) missing.push(l.id);   // a list that should be there and isn't
    }
    if (level === 'off') { state.engine = null; }
    else if (parts.length && state.psl) state.engine = new F.Engine(F.merge(parts), state.psl);
    else if (!state.engine) state.engine = null; // nothing usable: keep fail-safe blocking below
    // else: keep the last good engine
  } catch (e) {
    error = String(e);
  }
  state.built = { level, missing, degraded: level !== 'off' && (missing.length > 0 || !state.engine || !!error), error };
  post({ type: 'engine', rules: state.engine ? state.engine.netCount : 0, ms: Date.now() - t0, level,
        missing, degraded: state.built.degraded, error, version: VERSION });
}

// A downloaded list must look like the kind of list it claims to be before it can replace one.
function plausibleList(text, kind, prevRules) {
  const head = text.slice(0, 2000).toLowerCase();
  if (/<\s*(!doctype|html|head|body|script)\b/.test(head)) return 'looks like a web page';
  if (text.indexOf('\u0000') >= 0) return 'binary data';
  const lines = text.split('\n').slice(0, 400).map(l => l.trim()).filter(l => l && !l.startsWith('!') && !l.startsWith('#'));
  if (!lines.length) return 'no rules';
  // Filter lines have no spaces or angle brackets (except cosmetic selectors and hosts lines).
  const filterLike = lines.filter(l => /#[@?$]?#/.test(l) || /^(0\.0\.0\.0|127\.0\.0\.1|::1?)\s+\S+$/.test(l) || /^[^\s<>"']+$/.test(l)).length;
  if (filterLike / lines.length < 0.6) return 'not in a filter list format';
  return '';
}

async function updateLists(force) {
  const cat = await loadCatalogue();
  const meta = (await browser.storage.local.get('listsChecked')).listsChecked || 0;
  // With daily updates off nothing is fetched unless the user taps Update now. Lists saved in an
  // old format are covered by the bundled copies until then (getList).
  if (!force && (!state.config.listUpdates || Date.now() - meta < 24 * 3600 * 1000)) return { skipped: true };
  if (state.config.vpnBlock) return { updated: 0, failed: 0, skipped: true, vpn: true };
  let updated = 0, failed = 0;
  const errors = {};
  for (const l of listsForLevel(cat, 'aggressive')) {
    try {
      const res = await fetch(l.url, { cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer' });
      if (!res.ok) { failed++; errors[l.id] = 'HTTP ' + res.status; continue; }
      const type = (res.headers.get('content-type') || '').toLowerCase();
      if (type.indexOf('text/html') >= 0) { failed++; errors[l.id] = 'web page, not a list'; continue; }
      const text = await res.text();
      if (text.length < 1000) { failed++; errors[l.id] = 'too short'; continue; }
      const prev = (await browser.storage.local.get('list:' + l.id))['list:' + l.id] || (l.bundled ? await bundled(l.id) : null);
      const why = plausibleList(text, l.kind, prev ? prev.rules : 0);
      if (why) { failed++; errors[l.id] = why; continue; }
      const c = F.compileList(text, l.kind);
      if (c.rules < 50) { failed++; errors[l.id] = 'too few rules'; continue; }
      // A list that suddenly lost most of its rules is more likely broken than improved.
      if (prev && prev.rules > 1000 && c.rules < prev.rules * 0.5) { failed++; errors[l.id] = 'lost ' + Math.round(100 - 100 * c.rules / prev.rules) + '% of its rules'; continue; }
      // Spot checks: a working ads or trackers list still blocks what it blocked before.
      if (!checkCandidate(c, l, prev)) { failed++; errors[l.id] = 'failed the spot checks'; continue; }
      c.updated = new Date().toISOString();
      await browser.storage.local.set({ ['list:' + l.id]: c });
      updated++;
    } catch (e) { failed++; errors[l.id] = String(e).slice(0, 80); }
  }
  const now = Date.now();
  await browser.storage.local.set({ listsChecked: now, ...(updated ? { listsUpdated: now } : {}) });
  if (updated) await buildEngine();
  return { updated, failed, errors, at: now };
}

// The new copy must still block a few addresses the current copy blocks.
function checkCandidate(c, l, prev) {
  if (!prev || !prev.net || !state.psl) return true;
  const SAMPLES = {
    ads: ['https://securepubads.g.doubleclick.net/tag/js/gpt.js', 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js'],
    trackers: ['https://www.google-analytics.com/analytics.js', 'https://connect.facebook.net/en_US/fbevents.js'],
  };
  const urls = SAMPLES[l.kind];
  if (!urls) return true;
  try {
    const before = new F.Engine(F.merge([prev]), state.psl);
    const after = new F.Engine(F.merge([c]), state.psl);
    for (const url of urls) {
      const req = { url, type: 'script', host: F.hostOf(url), ctxHost: 'example.org', topHost: 'example.org' };
      if (before.match(req) && !after.match(req)) return false;
    }
  } catch (e) { return false; }
  return true;
}

// eslint-disable-next-line no-unused-vars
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
    out.push({ id: l.id, name: l.name, kind: l.kind, level: l.level, bundled: !!l.bundled, have: !!c,
               rules: c ? c.rules : 0, updated: c ? c.updated : null });
  }
  const got = await browser.storage.local.get(['listsChecked', 'listsUpdated']);
  return { lists: out, checked: got.listsChecked || 0, succeeded: got.listsUpdated || 0,
           active: state.engine ? state.engine.netCount : 0, level: state.built.level,
           missing: state.built.missing, degraded: state.built.degraded };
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
// Learns whether a tab is private from the request itself. Tor tabs are private too.
function noteMode(tabId, incognito) {
  if (tabId < 0 || typeof incognito !== 'boolean') return;
  if (incognito) { state.privateTabs.add(tabId); state.normalTabs.delete(tabId); }
  else if (!state.torTabs.has(tabId)) { state.normalTabs.add(tabId); }
}
// Only blocks in tabs known to be normal go into the saved Privacy Report. Private, Tor and
// tabs we can't place are counted live for the tab only, never saved.
function savedForReport(tabId, incognito) {
  if (incognito === true || state.privateTabs.has(tabId) || state.torTabs.has(tabId)) return false;
  if (incognito === false) return true;
  return state.normalTabs.has(tabId);
}
function recordBlock(d, kind, host, top) {
  if (d.tabId < 0) return;
  noteMode(d.tabId, d.incognito);
  const t = tabInfo(d.tabId);
  t.count++;
  t.kinds[kind] = (t.kinds[kind] || 0) + 1;
  t.hosts[host] = (t.hosts[host] || 0) + 1;
  if (savedForReport(d.tabId, d.incognito)) {
    const k = kind + '|' + (top || '');
    dayCounts[k] = (dayCounts[k] || 0) + 1;
  }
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
function popupBlock(url, opener, tabId, isPrivate) {
  if (!/^https?:/i.test(url || '')) return '';
  const cfg = state.config;
  if (cfg.level === 'off' || !state.engine) return '';
  const top = hostOf(opener || '');
  if (siteIsOff(top)) return '';
  const host = hostOf(url);
  if (!host || host === top) return '';
  const f = state.engine.match({ url, type: 'popup', host, ctxHost: top || host, topHost: top });
  if (!f) return '';
  if (tabId >= 0) recordBlock({ tabId, incognito: typeof isPrivate === 'boolean' ? isPrivate : undefined }, f.k, host, top);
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
  noteMode(d.tabId, d.incognito);
  // A brand-new window that another page sends somewhere (pop-up ads often open blank first,
  // then point the new window at the advert): check the address against the pop-up rules.
  if (isMain && d.tabId >= 0 && !state.tabs.has(d.tabId) && /^https?:/i.test(d.originUrl || '')) {
    const why = popupBlock(d.url, d.originUrl, -1);
    if (why) {
      // The app is told exactly which window was stopped (and which tab opened it), so it never
      // has to guess and can't close the wrong tab.
      const tabId = d.tabId;
      const tell = openerTabId => post({ type: 'popupBlocked', url: d.url, opener: d.originUrl, kind: why, tabId, openerTabId });
      try { browser.tabs.get(tabId).then(t => tell(t && t.openerTabId >= 0 ? t.openerTabId : -1), () => tell(-1)); } catch (e) { tell(-1); }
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
      // Each switch does only its own job.
      const cleaned = C.clean(d.url, { bounce: !!cfg.cleanLinks, strip: !!cfg.cleanLinks, amp: !!cfg.skipAmp });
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
    if (state.bypass.has(d.tabId + '|' + host)) return {};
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
  if (sender.tab) noteMode(tabId, !!sender.tab.incognito);
  const reply = {
    tabId, tor, off,
    cookieReject: state.config.cookieReject && !off,
    skipAmp: state.config.skipAmp && !off,
    // Embedded frames ask for their own generic hiding rules once their content is there.
    frameCosmetic: !off && sender.frameId !== 0 && state.config.cosmetic && !!state.engine && /^https?:/.test(msg.url),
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
    // "Open anyway" on a warning holds for this tab only, until the tab closes.
    state.bypass.add(tabId + '|' + hostOf(msg.url));
    post({ type: 'bypass', host: hostOf(msg.url), tabId });
    return Promise.resolve({ ok: true });
  }
  if (msg.type === 'bannerRejected') {
    // A banner Shields had already hidden is answered too, but only a rejection the page
    // visibly acted on counts as one.
    if (msg.hidden) return;
    recordBlock({ tabId, incognito: sender.tab ? !!sender.tab.incognito : undefined }, 'cookies', hostOf(msg.url), hostOf(msg.url));
    return;
  }
  if (msg.type === 'frameIds') {
    // An embedded frame lists its ids and classes; it gets only the generic hiding rules that apply.
    if (tabId < 0 || !state.engine || !state.config.cosmetic || state.config.level === 'off') return;
    const host = hostOf(msg.url);
    const top = (state.tabs.get(tabId) || {}).top || host;
    if (siteIsOff(top)) return;
    const css = state.engine.genericForFrame(host, msg.ids, msg.classes);
    if (css) browser.tabs.insertCSS(tabId, { code: css, frameId: sender.frameId, cssOrigin: 'user' }).catch(() => {});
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

browser.tabs.onRemoved.addListener(id => {
  state.tabs.delete(id);
  state.privateTabs.delete(id);
  state.normalTabs.delete(id);
  for (const k of [...state.bypass]) if (k.startsWith(id + '|')) state.bypass.delete(k);
});

// ---- Start ----------------------------------------------------------------------------
(async function start() {
  connect();
  await loadTorTabs();
  const s = await browser.storage.local.get('level');
  if (s.level) state.config.level = s.level;
  try { await buildEngine(); } catch (e) { post({ type: 'error', where: 'engine', message: String(e) }); }
  state.ready = true;
  for (const w of state.readyWaiters.splice(0)) w();
  post({ type: 'ready', rules: state.engine ? state.engine.netCount : 0, level: state.built.level,
         missing: state.built.missing, degraded: state.built.degraded, version: VERSION });
  setTimeout(() => updateLists(false).then(r => post({ type: 'listsUpdated', result: r })).catch(() => {}), 30000);
  browser.alarms.create('lists', { periodInMinutes: 360 });
  browser.alarms.onAlarm.addListener(a => { if (a.name === 'lists') updateLists(false).then(r => post({ type: 'listsUpdated', result: r })).catch(() => {}); });
})();
