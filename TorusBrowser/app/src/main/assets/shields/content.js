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
    if (cfg.frameCosmetic && !isTop) frameCosmetic();
  }).catch(() => {});

  // ---- Ad spaces in embedded frames ---------------------------------------------
  // Frames get only the generic hiding rules that match their own ids and classes.
  function frameCosmetic() {
    const send = () => {
      try {
        const ids = new Set(), classes = new Set();
        const all = document.querySelectorAll('[id],[class]');
        for (let i = 0; i < all.length && i < 4000; i++) {
          const el = all[i];
          if (el.id) ids.add(el.id);
          if (el.classList) for (const c of el.classList) classes.add(c);
        }
        if (ids.size || classes.size) browser.runtime.sendMessage({ type: 'frameIds', url: href, ids: [...ids].slice(0, 2000), classes: [...classes].slice(0, 2000) }).catch(() => {});
      } catch (e) { /* ignore */ }
    };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', send, { once: true }); else send();
  }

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
  // Known consent tools first: their "reject" buttons have fixed, tool-specific names, so they
  // are unambiguous (and may be clicked even when Shields' own rules have hidden the banner).
  const VENDOR_SELECTORS = [
    '#onetrust-reject-all-handler', '.ot-pc-refuse-all-handler', 'button.onetrust-close-btn-handler[aria-label*="Reject" i]',
    '#CybotCookiebotDialogBodyButtonDecline', '#CybotCookiebotDialogBodyLevelButtonLevelOptinDeclineAll',
    '#didomi-notice-disagree-button', '.didomi-continue-without-agreeing',
    '.qc-cmp2-summary-buttons button[mode="secondary"]', '.qc-cmp2-footer button[mode="secondary"]',
    '.osano-cm-denyAll', '.cmplz-btn.cmplz-deny', '.cky-btn-reject', '.iubenda-cs-reject-btn',
    '[data-testid="uc-deny-all-button"]', 'button[data-cookiefirst-action="reject"]',
    'button.sp_choice_type_REJECT_ALL', '#truste-consent-required',
    '.fc-cta-do-not-consent', 'button.fc-cta-do-not-consent', '#tarteaucitronAllDenied2',
    '#cookiescript_reject', '#cn-refuse-cookie', '.moove-gdpr-infobar-reject-btn',
    '.gdpr-cookie-notice-modal button[data-action="reject"]', '#axeptio_btn_dismiss', '.klaro .cm-btn-decline', '#ccc-reject-settings',
    '#bnp_btn_reject', '.cmpboxbtnno', '#cmpbntnotxt', '.cmptxt_btn_no', '.cookie-consent__reject', '.cookie-notice-reject',
  ];
  // Generic names that other buttons could share ("Reject all invoices"): used only inside
  // something that is clearly a consent box, and only while visible.
  const GENERIC_SELECTORS = [
    '[data-tid="banner-decline"]', '.sp_choice_type_13', '.truste-button2', '.cc-deny', '.cc-dismiss[aria-label*="decline" i]',
    'button#rejectAll', 'button#reject-all', '[data-action="reject-all"]', '[data-qa="reject-all"]',
    'button[aria-label="Reject all" i]', 'button[aria-label="Reject All Cookies" i]', '#gdpr-banner-decline', '.js-cookie-decline',
    'button.consent-reject',
  ];
  const REJECT_TEXT = /^\s*(reject all|reject all cookies|reject|decline|decline all|deny|deny all|refuse|refuse all|only necessary|necessary only|only essential|essential only|use necessary cookies only|necessary cookies only|reject optional cookies|reject non-essential|reject additional cookies|continue without accepting|do not consent|i do not accept|ablehnen|alle ablehnen|tout refuser|refuser|rechazar todo|rifiuta tutto|weigeren|alles weigeren)\s*$/i;
  const BANNER_HINT = /cookie|consent|gdpr|cmp|privacy|onetrust|didomi|usercentrics|sp_message|truste|quantcast/i;

  function visible(el) {
    if (!el || !el.getClientRects().length) return false;
    const st = getComputedStyle(el);
    return st.visibility !== 'hidden' && st.display !== 'none' && st.opacity !== '0';
  }

  // A control that can actually be pressed.
  function enabled(el) {
    if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
    if (el.closest && el.closest('fieldset[disabled]')) return false;
    return true;
  }

  // Inside something that looks like a consent box (checked up the tree, across shadow roots).
  function inConsentBox(b) {
    let p = b;
    for (let i = 0; i < 10 && p; i++) {
      if (p.nodeType === 1 && BANNER_HINT.test((p.id || '') + ' ' + (typeof p.className === 'string' ? p.className : '') + ' ' + (p.getAttribute('aria-label') || '') + ' ' + (p.getAttribute('role') === 'dialog' ? (p.getAttribute('aria-labelledby') || '') : ''))) return true;
      p = p.parentElement || (p.getRootNode && p.getRootNode().host) || null;
    }
    return false;
  }

  function findByText(rootEl) {
    const btns = rootEl.querySelectorAll('button, [role="button"], a[href="#"], a[role="button"], input[type="button"], input[type="submit"]');
    for (const b of btns) {
      const t = (b.innerText || b.value || b.getAttribute('aria-label') || '').trim();
      if (t.length > 60 || !REJECT_TEXT.test(t)) continue;
      if (inConsentBox(b) && visible(b) && enabled(b)) return b;
    }
    return null;
  }

  function findIn(rootEl) {
    for (const sel of VENDOR_SELECTORS) {
      let el = null;
      try { el = rootEl.querySelector(sel); } catch (e) { continue; }
      if (el && enabled(el) && el.isConnected) return el;
    }
    for (const sel of GENERIC_SELECTORS) {
      let el = null;
      try { el = rootEl.querySelector(sel); } catch (e) { continue; }
      if (el && visible(el) && enabled(el) && inConsentBox(el)) return el;
    }
    // Usercentrics and some others live in a shadow root
    for (const host of rootEl.querySelectorAll('#usercentrics-root, #usercentrics-cmp-ui, aside#usercentrics-cmp-ui, [id^="cmp"]')) {
      if (host.shadowRoot) { const el = findIn(host.shadowRoot); if (el) return el; }
    }
    return findByText(rootEl);
  }

  // The banner (or the button) went away after the click: only then is it counted.
  function gone(el) {
    if (!el.isConnected) return true;
    if (!visible(el)) {
      // Still there but hidden: it counts only if the consent box around it went away too.
      let p = el.parentElement;
      for (let i = 0; i < 10 && p; i++, p = p.parentElement) {
        if (BANNER_HINT.test((p.id || '') + ' ' + (typeof p.className === 'string' ? p.className : ''))) return !p.isConnected || !visible(p);
      }
      return true;
    }
    return false;
  }

  function rejectBanners() {
    let tries = 0, done = false, clicks = 0;
    const attempt = () => {
      if (done || !document.body) return;
      const el = findIn(document);
      if (el) {
        if (++clicks > 3) { done = true; if (obs) obs.disconnect(); return; }
        const wasVisible = visible(el);
        try { el.click(); } catch (e) { return; }
        // Count it only once the click has had its effect.
        setTimeout(() => {
          if (done) return;
          if (gone(el) || !wasVisible) {
            done = true;
            browser.runtime.sendMessage({ type: 'bannerRejected', url: location.href, hidden: !wasVisible }).catch(() => {});
            if (obs) obs.disconnect();
          }
        }, 800);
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
