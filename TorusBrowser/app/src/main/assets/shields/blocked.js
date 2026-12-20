// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
(function () {
  const q = new URLSearchParams(location.search);
  const why = q.get('why'), url = q.get('u') || '', kind = q.get('k') || '';
  const $ = id => document.getElementById(id);
  $('a').textContent = url;
  if (why === 'malware') {
    $('ring').className = 'ring warn';
    $('t').textContent = 'Dangerous site blocked';
    $('s').textContent = 'This address is listed for malware or phishing. Sites like this try to steal passwords and card details or install harmful apps.';
  } else if (why === 'vpn') {
    $('ring').className = 'ring warn';
    $('t').textContent = 'Connect your VPN first';
    $('s').textContent = 'You chose to browse only while a VPN is connected. Turn your VPN on and this page will load.';
    $('go').textContent = 'Try again';
  } else {
    const names = { ads: 'an advert server', trackers: 'a tracking service', cookies: 'a cookie banner service', annoyances: 'an annoyance list' };
    $('s').textContent = 'This address is listed as ' + (names[kind] || 'a blocked site') + '. Opening it may let it track you.';
  }
  $('back').onclick = () => { if (history.length > 1) history.back(); else location.replace('about:blank'); };
  $('go').onclick = async () => {
    if (why !== 'vpn') await browser.runtime.sendMessage({ type: 'proceed', url });
    location.replace(url);
  };
})();
