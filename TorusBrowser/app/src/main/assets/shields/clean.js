// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
/*
 * Torus link cleaning: removes tracking codes from addresses, skips redirect
 * trackers ("bounce" links) and AMP cache pages. Shared by the extension and
 * the app's "Copy clean link".
 */
(function (root) {
  'use strict';

  // Parameters removed from every address.
  const PARAMS = [
    'utm_source', 'utm_medium', 'utm_campaign', 'utm_term', 'utm_content', 'utm_id', 'utm_name', 'utm_brand',
    'utm_social', 'utm_social-type', 'utm_reader', 'utm_viz_id', 'utm_pubreferrer', 'utm_swu', 'utm_cid',
    'fbclid', 'gclid', 'gclsrc', 'dclid', 'gbraid', 'wbraid', 'msclkid', 'yclid', 'ttclid', 'twclid', 'li_fat_id',
    'mc_cid', 'mc_eid', '_hsenc', '_hsmi', '__hssc', '__hstc', '__hsfp', 'hsctatracking', 'mkt_tok', 'igshid',
    'oly_anon_id', 'oly_enc_id', 'rb_clickid', 's_cid', 'vero_conv', 'vero_id', 'wickedid', '_openstat',
    'epik', 'srsltid', 'ga_source', 'ga_medium', 'ga_campaign', 'ga_content', 'ga_term', 'icid', 'irclickid',
    'irgwc', 'cvid', 'ocid', 'sms_click', 'sms_source', 'sms_uph', 'trk', 'trkcampaign', 'zanpid', 'spm',
    '_branch_match_id', '_branch_referrer', 'mibextid', 'ncid', 'sr_share', 'wt_mc', 'wt.mc_id', 'pk_campaign',
    'pk_kwd', 'pk_source', 'pk_medium', 'piwik_campaign', 'piwik_kwd', 'matomo_campaign', 'mtm_campaign',
    'mtm_source', 'mtm_medium', 'mtm_content', 'mtm_keyword', 'hmb_campaign', 'hmb_medium', 'hmb_source',
    'at_campaign', 'at_medium', 'at_custom1', 'at_custom2', 'at_custom3', 'at_custom4', 'redirect_log_mongo_id',
    'redirect_mongo_id', 'sb_referer_host', 'ss_source', 'ss_campaign_id', 'ss_campaign_name',
    'ss_campaign_sent_date', 'ss_email_id', 'cmpid', 'scid', 'xtor', 'guccounter', 'guce_referrer',
    'guce_referrer_sig', '__s', 'ref_src', 'ref_url', 'rcm', 'tt_medium', 'tt_content', 'ef_id', 's_kwcid',
  ];
  // Parameters removed only on particular sites (where they are safe to drop).
  const SITE_PARAMS = {
    'amazon.': ['pd_rd_r', 'pd_rd_w', 'pd_rd_wg', 'pd_rd_i', 'pf_rd_p', 'pf_rd_r', 'pf_rd_s', 'pf_rd_t', 'pf_rd_i',
      'pf_rd_m', 'ref_', 'content-id', 'qid', 'sr', 'sprefix', 'crid', 'dib', 'dib_tag', 'linkcode', 'tag', 'ascsubtag'],
    'youtube.com': ['si', 'feature', 'pp'],
    'youtu.be': ['si', 'feature'],
    'spotify.com': ['si', 'context'],
    'twitter.com': ['s', 't', 'ref_src'],
    'x.com': ['s', 't'],
    'instagram.com': ['igsh', 'img_index'],
    'tiktok.com': ['_r', '_t', 'is_from_webapp', 'sender_device', 'is_copy_url', 'share_app_id'],
    'reddit.com': ['share_id', 'rdt', 'utm_name', 'ref', 'ref_source'],
    'linkedin.com': ['trackingid', 'refid', 'lipi', 'licu', 'trk', 'trkinfo', 'originalsubdomain'],
    'ebay.': ['_trkparms', '_trksid', 'amdata', 'hash', 'mkcid', 'mkevt', 'mkrid', 'campid', 'toolid', 'customid'],
    'aliexpress.': ['spm', 'scm', 'pvid', 'algo_expid', 'algo_pvid', 'btsid', 'ws_ab_test', 'aff_platform', 'sk', 'aff_trace_key', 'terminal_id'],
    'facebook.com': ['__cft__[0]', '__tn__', 'mibextid', 'ref', 'rdid', 'share_url'],
    'bing.com': ['form', 'qs', 'sp', 'sc', 'sk', 'cvid', 'ghsh', 'ghacc', 'ghpl'],
    'google.': ['ved', 'ei', 'sxsrf', 'gs_lcp', 'gs_lp', 'sclient', 'oq', 'uact', 'source', 'sourceid', 'aqs', 'gs_ssp', 'iflsig', 'sca_esv', 'sca_upv', 'rlz', 'biw', 'bih', 'dpr'],
  };

  // Redirect trackers: the real address is in a query parameter.
  const BOUNCES = [
    { host: /(^|\.)google\.[a-z.]+$/, path: /^\/url$/, keys: ['q', 'url'] },
    { host: /(^|\.)l\.facebook\.com$|(^|\.)lm\.facebook\.com$/, path: /^\/l\.php$/, keys: ['u'] },
    { host: /(^|\.)l\.instagram\.com$/, path: /^\/$/, keys: ['u'] },
    { host: /(^|\.)l\.messenger\.com$/, path: /^\/l\.php$/, keys: ['u'] },
    { host: /^out\.reddit\.com$/, path: /.*/, keys: ['url'] },
    { host: /(^|\.)youtube\.com$/, path: /^\/redirect$/, keys: ['q'] },
    { host: /^steamcommunity\.com$/, path: /^\/linkfilter\/?$/, keys: ['url', 'u'] },
    { host: /^slack-redir\.net$/, path: /^\/link$/, keys: ['url'] },
    { host: /^away\.vk\.com$/, path: /^\/away\.php$/, keys: ['to'] },
    { host: /^click\.linksynergy\.com$/, path: /.*/, keys: ['murl'] },
    { host: /^t\.umblr\.com$/, path: /^\/redirect$/, keys: ['z'] },
    { host: /^(www\.)?disq\.us$/, path: /^\/url$/, keys: ['url'] },
    { host: /^exit\.sc$/, path: /.*/, keys: ['url'] },
    { host: /(^|\.)safelinks\.protection\.outlook\.com$/, path: /.*/, keys: ['url'] },
    { host: /^(www\.)?deviantart\.com$/, path: /^\/users\/outgoing$/, keys: [''] },
    { host: /^href\.li$/, path: /.*/, keys: [''] },
    { host: /^(www\.)?awin1\.com$/, path: /^\/cread\.php$/, keys: ['ued', 'p'] },
    { host: /^(go\.)?skimresources\.com$|^go\.skimresources\.com$/, path: /.*/, keys: ['url'] },
    { host: /^(www\.)?anrdoezrs\.net$|^(www\.)?dpbolvw\.net$|^(www\.)?jdoqocy\.com$|^(www\.)?kqzyfj\.com$|^(www\.)?tkqlhce\.com$/, path: /.*/, keys: ['url'] },
    { host: /^(www\.)?pinterest\.[a-z.]+$/, path: /^\/offsite\/?$/, keys: ['url'] },
  ];

  function siteParamList(host) {
    let out = null;
    for (const k in SITE_PARAMS) {
      const match = k.endsWith('.') ? host.indexOf(k) >= 0 : (host === k || host.endsWith('.' + k));
      if (match) out = (out || []).concat(SITE_PARAMS[k]);
    }
    return out;
  }

  const GLOBAL = new Set(PARAMS);

  function stripParams(u) {
    if (!u.search) return false;
    const host = u.hostname.toLowerCase();
    const site = siteParamList(host);
    const siteSet = site ? new Set(site) : null;
    const keys = [];
    for (const k of u.searchParams.keys()) {
      const lk = k.toLowerCase();
      if (GLOBAL.has(lk) || lk.startsWith('utm_') || (siteSet && siteSet.has(lk))) keys.push(k);
    }
    if (!keys.length) return false;
    for (const k of keys) u.searchParams.delete(k);
    return true;
  }

  // Amazon keeps a tracking tag in the path: /dp/B0XXXX/ref=sr_1_1
  function stripPath(u) {
    if (/(^|\.)amazon\.[a-z.]+$/.test(u.hostname) && /\/ref=[^/]*$/.test(u.pathname)) {
      u.pathname = u.pathname.replace(/\/ref=[^/]*$/, '');
      return true;
    }
    return false;
  }

  // Google's and ampproject's AMP caches: the publisher's own page instead ("Skip AMP pages").
  function unAmp(u) {
    const host = u.hostname.toLowerCase();
    // Google AMP cache: https://www.google.com/amp/s/example.com/page
    if (/(^|\.)google\.[a-z.]+$/.test(host) && u.pathname.startsWith('/amp/s/')) return 'https://' + u.pathname.slice(7) + u.search;
    // ampproject cache: https://example-com.cdn.ampproject.org/c/s/example.com/page
    if (host.endsWith('.cdn.ampproject.org')) {
      const m = /^\/[a-z]\/s\/(.+)$/.exec(u.pathname);
      if (m) return 'https://' + m[1] + u.search;
    }
    return null;
  }

  // Redirect trackers ("Clean links").
  function unbounce(u) {
    const host = u.hostname.toLowerCase();
    for (const b of BOUNCES) {
      if (!b.host.test(host) || !b.path.test(u.pathname)) continue;
      for (const k of b.keys) {
        let v = k === '' ? decodeURIComponent(u.search.slice(1)) : u.searchParams.get(k);
        if (!v) continue;
        if (!/^https?:\/\//i.test(v)) { try { v = decodeURIComponent(v); } catch (e) { /* keep */ } }
        if (/^https?:\/\//i.test(v)) return v;
      }
    }
    return null;
  }

  /**
   * Returns the cleaned address, or null if nothing changed.
   * opts.bounce: skip redirect trackers; opts.strip: remove tracking codes; opts.amp: leave AMP caches.
   * Each is on unless set to false, so "Clean links" and "Skip AMP pages" work on their own.
   */
  function clean(url, opts) {
    opts = opts || {};
    let u;
    try { u = new URL(url); } catch (e) { return null; }
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return null;
    if (opts.amp !== false) {
      const target = unAmp(u);
      if (target) return clean(target, opts) || target;
    }
    if (opts.bounce !== false) {
      const target = unbounce(u);
      if (target) return clean(target, opts) || target;
    }
    if (opts.strip === false) return null;
    const a = stripParams(u);
    const b = stripPath(u);
    if (!a && !b) return null;
    let out = u.toString();
    if (out.endsWith('?')) out = out.slice(0, -1);
    return out;
  }

  const api = { clean, PARAMS, SITE_PARAMS };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.TorusClean = api;
})(typeof self !== 'undefined' ? self : this);
