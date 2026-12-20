// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
(async function () {
  const q = new URLSearchParams(location.search);
  const key = q.get('k');
  const $ = id => document.getElementById(id);
  const prefs = Object.assign({ theme: q.get('theme') || 'dark', font: 'sans', size: 19 }, (await browser.storage.local.get('reader')).reader || {});
  function apply() {
    document.body.className = prefs.theme + ' ' + prefs.font;
    document.documentElement.style.setProperty('--size', prefs.size + 'px');
    $('font').textContent = prefs.font === 'serif' ? 'Sans' : 'Serif';
    for (const d of document.querySelectorAll('.dot')) d.classList.toggle('on', d.dataset.t === prefs.theme);
    browser.storage.local.set({ reader: prefs });
  }
  apply();
  $('smaller').onclick = () => { prefs.size = Math.max(14, prefs.size - 1); apply(); };
  $('bigger').onclick = () => { prefs.size = Math.min(30, prefs.size + 1); apply(); };
  $('font').onclick = () => { prefs.font = prefs.font === 'serif' ? 'sans' : 'serif'; apply(); };
  for (const d of document.querySelectorAll('.dot')) d.onclick = () => { prefs.theme = d.dataset.t; apply(); };
  $('listen').onclick = () => { browser.runtime.sendNativeMessage('browser', { type: 'readAloud', key }).catch(() => {}); };

  const a = await browser.runtime.sendMessage({ type: 'article', key });
  if (!a) { $('body').innerHTML = '<p class="muted">This page has no article to show in Reader.</p>'; return; }
  document.title = a.title || 'Reader';
  $('site').textContent = a.site || '';
  $('title').textContent = a.title || '';
  $('by').textContent = [a.byline, a.length ? Math.max(1, Math.round(a.length / 1100)) + ' min read' : ''].filter(Boolean).join(' · ');
  // Clean the article before showing it: no scripts, frames, forms or event handlers.
  const doc = new DOMParser().parseFromString(a.content || '', 'text/html');
  for (const el of doc.querySelectorAll('script, style, iframe, object, embed, form, input, button, link, meta, noscript')) el.remove();
  for (const el of doc.querySelectorAll('*')) {
    for (const at of [...el.attributes]) {
      const n = at.name.toLowerCase();
      if (n.startsWith('on') || n === 'style' || n === 'srcdoc' || (/^(href|src|xlink:href)$/.test(n) && /^\s*javascript:/i.test(at.value))) el.removeAttribute(at.name);
    }
    if (el.tagName === 'A') { el.setAttribute('rel', 'noopener noreferrer'); el.setAttribute('target', '_top'); }
    if (el.tagName === 'IMG') { el.setAttribute('loading', 'lazy'); el.setAttribute('referrerpolicy', 'no-referrer'); }
  }
  // Use the article's own headline as the title (page titles often carry the site name or get cut short),
  // and don't show it twice.
  const norm = t => (t || '').replace(/\s+/g, ' ').trim();
  const first = doc.body.querySelector('h1, h2');
  if (first) {
    const h = norm(first.textContent);
    const t = norm(a.title);
    const before = [...doc.body.querySelectorAll('*')].indexOf(first);
    if (h.length > 8 && (t.toLowerCase().includes(h.toLowerCase()) || h.toLowerCase().includes(t.toLowerCase().replace(/^.*?[–|-]\s*/, '')) || before < 6)) {
      $('title').textContent = h;
      first.remove();
    }
  }
  $('body').replaceChildren(...doc.body.childNodes);
  $('orig').href = a.url;
})();
