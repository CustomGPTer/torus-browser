// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
// A Tor tab's first page. It registers the tab as a Tor tab with Shields
// before any web page loads, then opens the address once Tor is ready.
(async function () {
  const q = new URLSearchParams(location.search);
  const target = q.get('u') || '';
  const key = q.get('k') || '';
  const r = await browser.runtime.sendMessage({ type: 'claim', mode: 'tor', key });
  let ready = r && r.torReady;
  for (let i = 0; !ready && i < 600; i++) {
    await new Promise(res => setTimeout(res, 500));
    const s = await browser.runtime.sendMessage({ type: 'torStatus' });
    ready = s && s.ready;
  }
  if (!ready) {
    document.getElementById('t').textContent = "Tor couldn't connect";
    document.getElementById('s').textContent = 'Check your connection, then open a new Tor tab.';
    document.getElementById('ring').className = 'ring warn';
    return;
  }
  if (target && /^https?:\/\//i.test(target)) location.replace(target);
  else {
    document.getElementById('ring').className = 'ring';
    document.getElementById('t').textContent = 'Tor tab ready';
    document.getElementById('s').textContent = 'Sites see a Tor address, not yours. Type an address or search below.';
  }
})();
