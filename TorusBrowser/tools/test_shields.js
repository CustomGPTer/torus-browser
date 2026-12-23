// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
// Tests for the Shields+ engine and link cleaner:  node tools/test_shields.js
const assert = require('assert');
const fs = require('fs');
const path = require('path');
const F = require('../app/src/main/assets/shields/filters.js');
const C = require('../app/src/main/assets/shields/clean.js');
const D = path.join(__dirname, '../app/src/main/assets/shields/lists/');
const merged = F.merge(['easylist', 'easyprivacy', 'cookie', 'urlhaus', 'phishing'].map(i => JSON.parse(fs.readFileSync(D + i + '.json', 'utf8'))));
const e = new F.Engine(merged, JSON.parse(fs.readFileSync(D + 'psl.json', 'utf8')));
const m = (url, type, top) => { const host = F.hostOf(url); return e.match({ url, type, host, ctxHost: type === 'main_frame' ? host : top, topHost: top }); };
let n = 0;
function t(name, fn) { fn(); n++; }
t('blocks analytics', () => assert(m('https://www.google-analytics.com/analytics.js', 'script', 'www.bbc.co.uk')));
t('blocks gtm', () => assert(m('https://www.googletagmanager.com/gtag/js?id=G-1', 'script', 'www.bbc.co.uk')));
t('blocks doubleclick', () => assert(m('https://securepubads.g.doubleclick.net/tag/js/gpt.js', 'script', 'www.theguardian.com')));
t('blocks facebook pixel', () => assert(m('https://connect.facebook.net/en_US/fbevents.js', 'script', 'example.com')));
t('blocks hotjar', () => assert(m('https://static.hotjar.com/c/hotjar-1.js', 'script', 'example.com')));
t('allows first party', () => assert(!m('https://static.files.bbci.co.uk/core/bundle.js', 'script', 'www.bbc.co.uk')));
t('allows jquery', () => assert(!m('https://code.jquery.com/jquery-3.7.1.min.js', 'script', 'example.com')));
t('allows pages', () => assert(!m('https://www.bbc.co.uk/news', 'main_frame', 'www.bbc.co.uk')));
t('allows youtube images', () => assert(!m('https://i.ytimg.com/vi/abc/hqdefault.jpg', 'image', 'www.youtube.com')));
t('psl', () => { assert.strictEqual(e.psl.domain('www.news.bbc.co.uk'), 'bbc.co.uk'); assert.strictEqual(e.psl.domain('foo.github.io'), 'foo.github.io'); });
t('cosmetic', () => assert(e.cosmeticFor('www.theguardian.com', true).length > 1000));
t('regex token', () => assert.strictEqual(F.bestToken('||ads.example.com/banner*'), 'example'));
t('popup ad site blocked', () => assert(m('https://11x11.com/go?id=5', 'popup', 'www.example-news.com')));
t('popup third-party path rule', () => assert(m('https://redir.example-ads.net/x?a=1&fp_sid=pop', 'popup', 'www.example-news.com')));
t('popup to doubleclick blocked', () => assert(m('https://ad.doubleclick.net/ddm/clk/123', 'popup', 'www.theguardian.com')));
t('popup sign-in allowed', () => assert(!m('https://accounts.google.com/o/oauth2/auth?client_id=1', 'popup', 'www.example-shop.com')));
t('popup payment allowed', () => assert(!m('https://www.paypal.com/checkoutnow?token=EC-1', 'popup', 'www.example-shop.com')));
t('popup normal link allowed', () => assert(!m('https://en.wikipedia.org/wiki/Torus', 'popup', 'www.bbc.co.uk')));
t('popup tracker host not a popup block', () => assert(!m('https://www.google-analytics.com/', 'popup', 'www.bbc.co.uk')));
t('popup rules do not touch scripts', () => assert(!m('https://cdn.example.org/fp_sid=pop.js', 'script', 'www.example.org')));
t('compiled format', () => assert.strictEqual(merged.net.length > 0 && JSON.parse(fs.readFileSync(D + 'easylist.json', 'utf8')).cv, F.CV));
t('clean utm', () => assert.strictEqual(C.clean('https://a.com/x?utm_source=t&id=1'), 'https://a.com/x?id=1'));
t('clean google bounce', () => assert.strictEqual(C.clean('https://www.google.com/url?q=https://b.com/y&sa=D'), 'https://b.com/y'));
t('clean amp cache', () => assert.strictEqual(C.clean('https://www.google.com/amp/s/www.c.com/z.html'), 'https://www.c.com/z.html'));
t('clean none', () => assert.strictEqual(C.clean('https://www.youtube.com/watch?v=abc&t=10'), null));
// 1.0.8
t('long address still blocked', () => {
  const pad = '?' + Array.from({ length: 90 }, (_, i) => 'k' + i + '=v' + i).join('&');
  assert(m('https://redir.example-ads.net/x' + pad + '&fp_sid=pop', 'popup', 'www.example-news.com'));
});
t('long ordinary address allowed', () => {
  const pad = '?' + Array.from({ length: 90 }, (_, i) => 'q' + i + '=w' + i).join('&');
  assert(!m('https://en.wikipedia.org/wiki/Torus' + pad, 'main_frame', 'en.wikipedia.org'));
});
t('important rule beats an exception', () => {
  const c = F.compileList(['||tracker-host.example^', '@@||tracker-host.example^$script,domain=site.example', '/analytics-tag.js$important,script'].join('\n'), 'trackers');
  const e2 = new F.Engine(F.merge([c]), e.psl);
  const r = { url: 'https://tracker-host.example/analytics-tag.js', type: 'script', host: 'tracker-host.example', ctxHost: 'site.example', topHost: 'site.example' };
  assert(e2.match(r));
  r.url = 'https://tracker-host.example/other.js';
  assert(!e2.match(r), 'ordinary exception still works');
});
t('entity keys for subdomains', () => {
  assert.deepStrictEqual(e.psl.entityKeys('www.google.co.uk'), ['www.google.*', 'google.*']);
  const sel = JSON.parse(fs.readFileSync(D + 'easylist.json', 'utf8')).css.h['www.google.*'] || [];
  const css = e.cosmeticFor('www.google.com', true);
  assert(sel.length > 0 && sel.every(s => css.includes(s)));
});
t('negated type never matches the page', () => {
  const c = F.compileList('/cookie-consent/$~script', 'cookies');
  const e3 = new F.Engine(F.merge([c]), e.psl);
  const q = (url, type) => e3.match({ url, type, host: F.hostOf(url), ctxHost: 'news.example', topHost: 'news.example' });
  assert(!q('https://news.example/2026/cookie-consent/explained', 'main_frame'));
  assert(q('https://news.example/cookie-consent/banner.png', 'image'));
});
t('frame hiding only what the frame has', () => {
  const css = e.genericForFrame('ads.example.net', ['ad_unit', 'nothing-here'], ['adsbygoogle', 'plain']);
  assert(css.length > 0 && css.length < 20000);
  assert.strictEqual(e.genericForFrame('ads.example.net', [], []), '');
});
t('skip amp alone does not strip codes', () => assert.strictEqual(C.clean('https://www.google.com/amp/s/www.c.com/z.html?utm_source=x', { bounce: false, strip: false, amp: true }), 'https://www.c.com/z.html?utm_source=x'));
t('clean links alone leaves amp', () => assert.strictEqual(C.clean('https://www.google.com/amp/s/www.c.com/z.html', { bounce: true, strip: true, amp: false }), null));
t('psl separates hosting tenants', () => { assert.strictEqual(e.psl.domain('one.pages.dev'), 'one.pages.dev'); assert.strictEqual(e.psl.domain('a.b.com.sg'), 'b.com.sg'); });
console.log('shields tests passed:', n);
