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
console.log('shields tests passed:', n);
