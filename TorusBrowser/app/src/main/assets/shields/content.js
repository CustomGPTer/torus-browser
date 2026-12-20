// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
/*
 * Torus Shields+ page script. Runs in every frame at document start.
 * - tells the app which tab this is (for the live Shields count)
 * - switches off WebRTC in Tor tabs, so a page can't learn the real address
 * - clicks "Reject all" on cookie banners
 * - leaves AMP pages for the publisher's own page
 */
(function () {
  'use strict';
  if (window.__torusShields) return;
  window.__torusShields = true;
  const isTop = window === window.top;
  const href = location.href;

  // Tor tabs: no WebRTC at all. Done before the reply so no page script gets in first.
  function killWebRtc() {
    try {
      const w = window.wrappedJSObject;
      for (const k of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'mozRTCPeerConnection', 'RTCDataChannel', 'RTCSessionDescription', 'RTCIceCandidate']) {
        try { delete w[k]; } catch (e) { /* ignore */ }
        try { Object.defineProperty(w, k, { value: undefined, configurable: false, writable: false }); } catch (e) { /* ignore */ }
      }
      if (w.navigator && w.navigator.mediaDevices) {
        try { Object.defineProperty(w.navigator, 'mediaDevices', { value: undefined, configurable: false }); } catch (e) { /* ignore */ }
      }
    } catch (e) { /* ignore */ }
  }

  browser.runtime.sendMessage({ type: 'hi', url: href, top: isTop }).then(cfg => {
    if (!cfg) return;
    if (cfg.tor) killWebRtc();
    if (isTop && cfg.tabId >= 0) {
      try { browser.runtime.sendNativeMessage('browser', { type: 'tab', tabId: cfg.tabId, url: href }).catch(() => {}); } catch (e) { /* ignore */ }
    }
    if (cfg.skipAmp && isTop) skipAmp();
    if (cfg.cookieReject) rejectBanners();
  }).catch(() => {});

  // ---- AMP -------------------------------------------------------------------
  function skipAmp() {
    const go = () => {
      const html = document.documentElement;
      if (!html || !(html.hasAttribute('amp') || html.hasAttribute('⚡'))) return;
      const link = document.querySelector('link[rel="canonical"]');
      if (!link || !link.href) return;
      try {
        const to = new URL(link.href, location.href);
        if (to.href !== location.href && /^https?:$/.test(to.protocol)) location.replace(to.href);
      } catch (e) { /* ignore */ }
    };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', go, { once: true }); else go();
  }

  // ---- Cookie banners ---------------------------------------------------------
  // Known consent tools first: their "reject" buttons have fixed names.
  const REJECT_SELECTORS = [
    '#onetrust-reject-all-handler', '.ot-pc-refuse-all-handler', 'button.onetrust-close-btn-handler[aria-label*="Reject" i]',
    '#CybotCookiebotDialogBodyButtonDecline', '#CybotCookiebotDialogBodyLevelButtonLevelOptinDeclineAll',
    '#didomi-notice-disagree-button', '.didomi-continue-without-agreeing',
    '.qc-cmp2-summary-buttons button[mode="secondary"]', '.qc-cmp2-footer button[mode="secondary"]',
    '.osano-cm-denyAll', '.cmplz-btn.cmplz-deny', '.cky-btn-reject', '.iubenda-cs-reject-btn',
    '[data-tid="banner-decline"]', '[data-testid="uc-deny-all-button"]', 'button[data-cookiefirst-action="reject"]',
    '.sp_choice_type_13', 'button.sp_choice_type_REJECT_ALL', '#truste-consent-required', '.truste-button2',
    '.fc-cta-do-not-consent', 'button.fc-cta-do-not-consent', '#tarteaucitronAllDenied2', '.cc-deny', '.cc-dismiss[aria-label*="decline" i]',
    '#cookiescript_reject', '.cookie-notice-reject', '#cn-refuse-cookie', '.moove-gdpr-infobar-reject-btn',
    '.gdpr-cookie-notice-modal button[data-action="reject"]', 'button#rejectAll', 'button#reject-all',
    '[data-action="reject-all"]', '[data-qa="reject-all"]', 'button[aria-label="Reject all" i]', 'button[aria-label="Reject All Cookies" i]',
    '#gdpr-banner-decline', '.js-cookie-decline', '#axeptio_btn_dismiss', '.klaro .cm-btn-decline', '#ccc-reject-settings',
    '#bnp_btn_reject', '.cmpboxbtnno', '#cmpbntnotxt', '.cmptxt_btn_no', 'button.consent-reject', '.cookie-consent__reject',
  ];
  const REJECT_TEXT = /^\s*(reject all|reject all cookies|reject|decline|decline all|deny|deny all|refuse|refuse all|only necessary|necessary only|only essential|essential only|use necessary cookies only|necessary cookies only|reject optional cookies|reject non-essential|reject additional cookies|continue without accepting|do not consent|i do not accept|ablehnen|alle ablehnen|tout refuser|refuser|rechazar todo|rifiuta tutto|weigeren|alles weigeren)\s*$/i;
  const BANNER_HINT = /cookie|consent|gdpr|cmp|privacy|onetrust|didomi|usercentrics|sp_message|truste|quantcast/i;

  function visible(el) {
    if (!el || !el.getClientRects().length) return false;
    const st = getComputedStyle(el);
    return st.visibility !== 'hidden' && st.display !== 'none' && st.opacity !== '0';
  }

  function findByText(rootEl) {
    const btns = rootEl.querySelectorAll('button, [role="button"], a[href="#"], a[role="button"], input[type="button"], input[type="submit"]');
    for (const b of btns) {
      const t = (b.innerText || b.value || b.getAttribute('aria-label') || '').trim();
      if (t.length > 60 || !REJECT_TEXT.test(t)) continue;
      // Only inside something that looks like a consent box
      let p = b, ok = false;
      for (let i = 0; i < 8 && p; i++, p = p.parentElement) {
        if (BANNER_HINT.test((p.id || '') + ' ' + (typeof p.className === 'string' ? p.className : '') + ' ' + (p.getAttribute('aria-label') || ''))) { ok = true; break; }
      }
      if (ok && visible(b)) return b;
    }
    return null;
  }

  function findIn(rootEl) {
    for (const sel of REJECT_SELECTORS) {
      let el = null;
      try { el = rootEl.querySelector(sel); } catch (e) { continue; }
      if (el && visible(el)) return el;
    }
    // Usercentrics and some others live in a shadow root
    for (const host of rootEl.querySelectorAll('#usercentrics-root, #usercentrics-cmp-ui, aside#usercentrics-cmp-ui, [id^="cmp"]')) {
      if (host.shadowRoot) { const el = findIn(host.shadowRoot); if (el) return el; }
    }
    return findByText(rootEl);
  }

  function rejectBanners() {
    let tries = 0, done = false;
    const attempt = () => {
      if (done || !document.body) return;
      const el = findIn(document);
      if (el) {
        done = true;
        try { el.click(); } catch (e) { /* ignore */ }
        browser.runtime.sendMessage({ type: 'bannerRejected', url: location.href }).catch(() => {});
        if (obs) obs.disconnect();
      }
    };
    let obs = null;
    const begin = () => {
      attempt();
      if (done) return;
      // Look again when the page changes, at most every 250 ms, so busy pages don't slow down.
      let queued = false;
      obs = new MutationObserver(() => {
        if (queued || done) return;
        if (++tries >= 60) { obs.disconnect(); return; }
        queued = true;
        setTimeout(() => { queued = false; attempt(); }, 250);
      });
      obs.observe(document.documentElement, { childList: true, subtree: true });
      setTimeout(() => obs && obs.disconnect(), 12000);
    };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', begin, { once: true }); else begin();
  }
})();
