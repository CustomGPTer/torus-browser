// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
/*
 * Torus Shields+ filter engine.
 *
 * Reads Adblock Plus / uBlock-style filter lists (EasyList, EasyPrivacy and the
 * Fanboy lists), hosts files and plain domain lists, compiles them into a compact
 * form that can be cached, and matches web requests against them quickly.
 *
 * Runs in the browser's built-in extension, and in Node for the build-time
 * snapshot and the tests.
 */
(function (root) {
  'use strict';

  // ---- Request types -----------------------------------------------------
  const T = {
    script: 1, image: 2, stylesheet: 4, object: 8, xmlhttprequest: 16,
    sub_frame: 32, media: 64, font: 128, websocket: 256, ping: 512,
    other: 1024, main_frame: 2048,
    // A new window a page opens (checked by the app before the window appears)
    popup: 4096,
    // WebExtension type aliases
    imageset: 2, object_subrequest: 8, beacon: 512, csp_report: 1024,
    xslt: 1024, xml_dtd: 1024, speculative: 1024, web_manifest: 1024,
  };
  const ALL_BUT_DOC = 2047;
  const OPT_TYPES = {
    script: 1, image: 2, stylesheet: 4, css: 4, object: 8, 'object-subrequest': 8,
    xmlhttprequest: 16, xhr: 16, subdocument: 32, frame: 32, media: 64, font: 128,
    websocket: 256, ping: 512, beacon: 512, other: 1024, document: 2048, doc: 2048,
    popup: 4096, all: 8191,
  };

  // ---- Filter flags (compiled form) -----------------------------------------
  const F_EXCEPTION = 1, F_IMPORTANT = 2, F_THIRD = 4, F_FIRST = 8, F_CASE = 16,
    F_HOST = 32, F_REGEX = 64, F_DOC = 128, F_GENERICHIDE = 256, F_ELEMHIDE = 512;

  // Options we understand but that change nothing for a blocker without
  // header rewriting. A filter that carries any OTHER option is skipped, which
  // is safer than applying half of it.
  const IGNORED_OPTS = new Set(['redirect', 'rewrite', 'empty', 'mp4', 'specifichide', 'shide', 'genericblock',
    'collapse', '~collapse', 'stealth', 'cookie', 'network', 'content', 'jsinject', 'urlblock', 'extension',
    'popunder', 'webrtc', 'strict1p', 'strict3p']);
  const SKIP_OPTS = new Set(['csp', 'removeparam', 'redirect-rule', 'replace', 'header', 'permissions',
    'denyallow', 'to', 'method', 'urltransform', 'ipaddress', 'inline-script', 'inline-font', 'cname', 'app',
    'removeheader', 'hls', 'jsonprune', 'referrerpolicy', 'uritransform', 'urlskip', 'responseheader']);
  const PROCEDURAL = [':-abp-', ':has-text(', ':contains(', ':xpath(', ':upward(', ':matches-css', ':style(',
    ':remove(', ':matches-path(', ':min-text-length(', ':watch-attr(', ':others(', ':matches-attr(',
    ':matches-prop(', ':remove-attr(', ':remove-class(', ':matches-media(', ':nth-ancestor(', ':if(', ':if-not(',
    ':-abp-properties(', ':properties(', ':shadow-dom'];
  // Compiled-list format version. Lists saved by an older version are compiled again.
  // 2: $popup rules kept (type 4096).
  const CV = 2;

  const BAD_TOKENS = new Set(['http', 'https', 'www', 'com', 'js', 'html', 'net', 'org', 'php', 'co', 'uk', 'io', 'png', 'jpg', 'gif', 'css']);

  // ---- Public suffix list ---------------------------------------------------
  // Compact form: { r: [rules], w: [wildcard bases], e: [exceptions] }
  function compilePsl(text) {
    const r = [], w = [], e = [];
    for (let line of text.split('\n')) {
      line = line.trim();
      if (!line || line.startsWith('//')) continue;
      line = line.split(/\s/)[0].toLowerCase();
      if (line.startsWith('!')) e.push(line.slice(1));
      else if (line.startsWith('*.')) w.push(line.slice(2));
      else r.push(line);
    }
    return { r, w, e };
  }

  function Psl(c) {
    this.r = new Set(c ? c.r : []);
    this.w = new Set(c ? c.w : []);
    this.e = new Set(c ? c.e : []);
    this.cache = new Map();
  }
  const IPV4 = /^\d{1,3}(\.\d{1,3}){3}$/;
  Psl.prototype.suffix = function (host) {
    const labels = host.split('.');
    for (let i = 0; i < labels.length; i++) {
      const cand = labels.slice(i).join('.');
      if (this.e.has(cand)) return labels.slice(i + 1).join('.');
      if (this.r.has(cand)) return cand;
      const rest = labels.slice(i + 1).join('.');
      if (rest && this.w.has(rest)) return cand;
    }
    return labels[labels.length - 1];
  };
  // The registrable domain ("bbc.co.uk" for "www.news.bbc.co.uk").
  Psl.prototype.domain = function (host) {
    if (!host) return '';
    let d = this.cache.get(host);
    if (d !== undefined) return d;
    if (IPV4.test(host) || host.indexOf(':') >= 0 || host.indexOf('.') < 0) d = host;
    else {
      const suf = this.suffix(host);
      if (suf === host) d = host;
      else {
        const left = host.slice(0, host.length - suf.length - 1);
        d = left.slice(left.lastIndexOf('.') + 1) + '.' + suf;
      }
    }
    if (this.cache.size > 5000) this.cache.clear();
    this.cache.set(host, d);
    return d;
  };
  // "google" for "www.google.co.uk": used by entity filters like google.*##.ad
  Psl.prototype.entity = function (host) {
    const d = this.domain(host);
    const i = d.indexOf('.');
    return i > 0 ? d.slice(0, i) : d;
  };
  // Every entity key for a host: "www.google.co.uk" -> ["www.google.*", "google.*"].
  Psl.prototype.entityKeys = function (host) {
    const d = this.domain(host);
    const i = d.indexOf('.');
    if (i <= 0 || IPV4.test(host) || host.indexOf(':') >= 0) return [];
    const suffix = d.slice(i);                       // ".co.uk"
    const left = host.slice(0, host.length - suffix.length); // "www.google"
    const out = [];
    let h = left;
    while (h) { out.push(h + '.*'); const dot = h.indexOf('.'); if (dot < 0) break; h = h.slice(dot + 1); }
    return out;
  };

  // ---- Compiling lists ---------------------------------------------------------
  const HOST_RE = /^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$/;

  function parseOptions(text) {
    // Returns {flags, types, domains} or null when the filter should be skipped.
    let flags = 0, inc = 0, exc = 0, domains = '';
    for (let opt of text.split(',')) {
      opt = opt.trim();
      if (!opt) continue;
      let neg = false;
      let name = opt, value = '';
      const eq = opt.indexOf('=');
      if (eq > 0) { name = opt.slice(0, eq); value = opt.slice(eq + 1); }
      name = name.toLowerCase();
      if (name.startsWith('~')) { neg = true; name = name.slice(1); }
      if (name === 'third-party' || name === '3p') flags |= neg ? F_FIRST : F_THIRD;
      else if (name === 'first-party' || name === '1p') flags |= neg ? F_THIRD : F_FIRST;
      else if (name === 'domain' || name === 'from') domains = value.toLowerCase();
      else if (name === 'important') flags |= F_IMPORTANT;
      else if (name === 'match-case') flags |= F_CASE;
      else if (name === 'generichide' || name === 'ghide') flags |= F_GENERICHIDE;
      else if (name === 'elemhide' || name === 'ehide') flags |= F_ELEMHIDE;
      else if (name === 'badfilter') flags |= 1 << 30;
      else if (OPT_TYPES[name] !== undefined) {
        if ((OPT_TYPES[name] === 2048 || OPT_TYPES[name] === 8191) && !neg) flags |= F_DOC;
        if (neg) exc |= OPT_TYPES[name]; else inc |= OPT_TYPES[name];
      } else if (IGNORED_OPTS.has(name) || IGNORED_OPTS.has(opt)) { /* fine */ }
      else if (SKIP_OPTS.has(name)) return null;
      else return null;
    }
    // A negated type ("$~script") means every other sub-resource, never the page itself:
    // pages are only matched by an explicit $document.
    let types = inc ? inc : (exc ? (ALL_BUT_DOC & ~exc) : 0);
    if (exc && inc) types = inc & ~exc;
    return { flags, types, domains };
  }

  // Splits "pattern$options" without breaking regex filters that contain '$'.
  function splitOptions(rule) {
    if (rule.startsWith('/')) {
      const end = rule.lastIndexOf('/');
      if (end > 0) {
        const after = rule.slice(end + 1);
        if (after === '') return [rule, ''];
        if (after.startsWith('$')) return [rule.slice(0, end + 1), after.slice(1)];
      }
    }
    const i = rule.lastIndexOf('$');
    if (i <= 0) return [rule, ''];
    const opts = rule.slice(i + 1);
    if (/^[\w~,=|.*\-:/ %]+$/i.test(opts) && /[a-z]/i.test(opts)) return [rule.slice(0, i), opts];
    return [rule, ''];
  }

  function cosmeticAllowed(sel) {
    if (!sel || sel.startsWith('+js') || sel.startsWith('^') || sel.startsWith('[$')) return false;
    for (const p of PROCEDURAL) if (sel.indexOf(p) >= 0) return false;
    return sel.indexOf('{') < 0 && sel.indexOf('}') < 0;
  }

  /**
   * Compiles one list's text. kind is a short label ("ads", "trackers", ...).
   * Returns { net: [...], css: {g:[], h:{}, x:{}}, gx: [] , badfilters: [] , rules: n }
   */
  function compileList(text, kind) {
    const net = [], g = [], h = {}, x = {}, gx = [], bad = [];
    let rules = 0;
    const lines = text.split('\n');
    for (let raw of lines) {
      let line = raw.trim();
      if (!line || line.charCodeAt(0) === 33 /* ! */ || line.charCodeAt(0) === 91 /* [ */ || line.startsWith('#')
        && !line.startsWith('##') && !line.startsWith('#@#')) continue;

      // Hosts file lines: "0.0.0.0 example.com"
      if (/^(0\.0\.0\.0|127\.0\.0\.1|::1?)\s+/.test(line)) {
        const host = line.split(/\s+/)[1];
        if (host && HOST_RE.test(host.toLowerCase()) && host !== 'localhost' && host !== '0.0.0.0') {
          net.push([kind, F_HOST, host.toLowerCase(), 0, '']); rules++;
        }
        continue;
      }
      // Plain domain lists
      if (HOST_RE.test(line.toLowerCase()) || IPV4.test(line)) {
        net.push([kind, F_HOST, line.toLowerCase(), 0, '']); rules++;
        continue;
      }

      // Cosmetic filters
      const cm = /^([^#\s]*?)(#@?#)(.+)$/.exec(line);
      if (cm && !/#[?$%]/.test(line.slice(cm[1].length, cm[1].length + 3))) {
        const doms = cm[1].toLowerCase(), isExc = cm[2] === '#@#', sel = cm[3].trim();
        if (!cosmeticAllowed(sel)) continue;
        if (!doms) {
          if (isExc) gx.push(sel); else g.push(sel);
          rules++;
          continue;
        }
        const list = doms.split(',').map(s => s.trim()).filter(Boolean);
        const pos = list.filter(d => !d.startsWith('~'));
        const neg = list.filter(d => d.startsWith('~')).map(d => d.slice(1));
        if (isExc) {
          for (const d of pos) (x[d] || (x[d] = [])).push(sel);
        } else if (pos.length) {
          for (const d of pos) (h[d] || (h[d] = [])).push(sel);
          for (const d of neg) (x[d] || (x[d] = [])).push(sel);
        } else {
          g.push(sel);
          for (const d of neg) (x[d] || (x[d] = [])).push(sel);
        }
        rules++;
        continue;
      }
      if (line.indexOf('#') >= 0 && /#[@?$%]*[?$%]#/.test(line)) continue; // scriptlets / CSS injection

      // Network filters
      let flags = 0;
      if (line.startsWith('@@')) { flags |= F_EXCEPTION; line = line.slice(2); }
      const [pat0, optText] = splitOptions(line);
      let types = 0, domains = '';
      if (optText) {
        const o = parseOptions(optText);
        if (!o) continue;
        flags |= o.flags; types = o.types; domains = o.domains;
      }
      if (flags & (1 << 30)) { bad.push((flags & F_EXCEPTION ? '@@' : '') + pat0); continue; }
      let pat = pat0;
      if (!(flags & F_CASE) && !(pat.startsWith('/') && pat.endsWith('/'))) pat = pat.toLowerCase();
      if (pat === '' || pat === '*' || pat === '|' || pat === '||') {
        // "@@*$document,domain=x" style site allow-lists are fine; a bare block-all is not
        if (!(flags & F_EXCEPTION) && !domains) continue;
        pat = '*';
      }
      // Host-only patterns: ||example.com^
      const hm = /^\|\|([a-z0-9.-]+)\^?\|?$/.exec(pat);
      if (hm && HOST_RE.test(hm[1])) {
        flags |= F_HOST;
        pat = hm[1];
      } else if (pat.length > 2 && pat.startsWith('/') && pat.endsWith('/')) {
        try { new RegExp(pat.slice(1, -1)); } catch (e) { continue; }
        flags |= F_REGEX;
        pat = pat.slice(1, -1);
      }
      net.push([kind, flags, pat, types, domains]);
      rules++;
    }
    return { net, css: { g, h, x }, gx, bad, rules, cv: CV };
  }

  // Merges several compiled lists into one cacheable object.
  function merge(parts) {
    const out = { v: 3, net: [], css: { g: [], h: {}, x: {} }, gx: [], rules: 0 };
    const bad = new Set();
    for (const p of parts) for (const b of p.bad) bad.add(b);
    const seenG = new Set();
    for (const p of parts) {
      for (const f of p.net) {
        if (bad.size) {
          const text = (f[1] & F_EXCEPTION ? '@@' : '') + (f[1] & F_HOST ? '||' + f[2] + '^' : f[2]);
          if (bad.has(text)) continue;
        }
        out.net.push(f);
      }
      for (const s of p.css.g) if (!seenG.has(s)) { seenG.add(s); out.css.g.push(s); }
      for (const k in p.css.h) (out.css.h[k] || (out.css.h[k] = [])).push(...p.css.h[k]);
      for (const k in p.css.x) (out.css.x[k] || (out.css.x[k] = [])).push(...p.css.x[k]);
      out.gx.push(...p.gx);
      out.rules += p.rules;
    }
    return out;
  }

  // ---- Matching ---------------------------------------------------------------
  function escapeRe(s) { return s.replace(/[.+?${}()[\]\\]/g, '\\$&'); }

  function abpToRegex(p) {
    let re = '';
    let start = 0, end = p.length;
    let anchorHost = false, anchorStart = false, anchorEnd = false;
    if (p.startsWith('||')) { anchorHost = true; start = 2; }
    else if (p.startsWith('|')) { anchorStart = true; start = 1; }
    if (p.endsWith('|') && end - 1 > start) { anchorEnd = true; end--; }
    for (let i = start; i < end; i++) {
      const c = p[i];
      if (c === '*') re += '.*';
      else if (c === '^') re += '(?:[^\\w.%-]|$)';
      else re += escapeRe(c);
    }
    if (anchorHost) re = '^[a-z][a-z0-9.+-]*:\\/+(?:[^\\/?#]*\\.)?' + re;
    else if (anchorStart) re = '^' + re;
    if (anchorEnd) re += '$';
    return re;
  }

  // The best "token" of a pattern: a run of letters and digits that must appear
  // as a whole word in any URL the filter matches. Lets us test only a handful
  // of filters per request.
  function bestToken(p) {
    let s = p, leftAnchored = false;
    if (s.startsWith('||')) { s = s.slice(2); leftAnchored = true; }
    else if (s.startsWith('|')) { s = s.slice(1); leftAnchored = true; }
    let rightAnchored = false;
    if (s.endsWith('|')) { s = s.slice(0, -1); rightAnchored = true; }
    let best = '';
    const re = /[a-z0-9%]+/g;
    let m;
    while ((m = re.exec(s)) !== null) {
      const tok = m[0];
      const before = m.index === 0 ? (leftAnchored ? '' : '*') : s[m.index - 1];
      const afterIdx = m.index + tok.length;
      const after = afterIdx >= s.length ? (rightAnchored ? '' : '*') : s[afterIdx];
      if (before === '*' || after === '*') continue;
      if (tok.length < 2 || BAD_TOKENS.has(tok)) continue;
      if (tok.length > best.length) best = tok;
    }
    return best;
  }

  function Engine(compiled, psl) {
    this.psl = psl instanceof Psl ? psl : new Psl(psl);
    this.hostBlock = new Map();
    this.hostAllow = new Map();
    this.tokBlock = new Map();
    this.tokAllow = new Map();
    this.looseBlock = [];
    this.looseAllow = [];
    this.docAllow = new Map();   // site-wide exceptions ($document / $elemhide / $generichide)
    this.netCount = 0;
    this.css = compiled ? compiled.css : { g: [], h: {}, x: {} };
    this.genericExc = new Set(compiled ? compiled.gx : []);
    this.genericCss = null;
    if (!compiled) return;
    for (const f of compiled.net) this.add(f);
  }

  Engine.prototype.add = function (f) {
    const [kind, flags, pat, types0, domains] = f;
    let types = types0;
    // Lists compiled before 1.0.8 gave "$~type" rules the page type too: take it off again.
    if ((types & 2048) && !(flags & F_DOC) && types !== 8191) types &= ~2048;
    const exc = (flags & F_EXCEPTION) !== 0;
    const obj = { k: kind, f: flags, p: pat, t: types, d: domains ? parseDomains(domains) : null, re: null };
    this.netCount++;
    if (exc && (flags & (F_DOC | F_GENERICHIDE | F_ELEMHIDE)) && (flags & F_HOST)) {
      const prev = this.docAllow.get(pat) || 0;
      this.docAllow.set(pat, prev | (flags & (F_DOC | F_GENERICHIDE | F_ELEMHIDE)));
      if (!(flags & F_DOC) && !types) return; // pure cosmetic exception
    }
    if (flags & F_HOST) {
      const m = exc ? this.hostAllow : this.hostBlock;
      const list = m.get(pat);
      if (list) list.push(obj); else m.set(pat, [obj]);
      return;
    }
    const tok = (flags & F_REGEX) ? '' : bestToken(pat);
    if (!tok) { (exc ? this.looseAllow : this.looseBlock).push(obj); return; }
    const m = exc ? this.tokAllow : this.tokBlock;
    const list = m.get(tok);
    if (list) list.push(obj); else m.set(tok, [obj]);
  };

  function parseDomains(s) {
    const inc = [], exc = [];
    for (const d of s.split('|')) {
      if (!d) continue;
      if (d.startsWith('~')) exc.push(d.slice(1)); else inc.push(d);
    }
    return { inc, exc };
  }

  function hostMatchesList(host, list, psl) {
    for (const d of list) {
      if (d.endsWith('.*')) {
        if (psl.entityKeys(host).indexOf(d) >= 0) return true;
      } else if (host === d || (host.length > d.length && host.endsWith(d) && host[host.length - d.length - 1] === '.')) return true;
    }
    return false;
  }

  Engine.prototype.optionsMatch = function (obj, req) {
    if (obj.t) { if (!(obj.t & req.typeBit)) return false; }
    else if (req.typeBit === 4096) {
      // Pop-ups: $popup rules, plus whole-site ad and malware rules (and site exceptions).
      if (!(obj.f & F_HOST)) return false;
      if (!(obj.f & F_EXCEPTION) && obj.k !== 'ads' && obj.k !== 'malware') return false;
    }
    else if (req.typeBit === 2048 && !(obj.f & F_HOST) && !(obj.f & F_EXCEPTION)) return false; // documents only by $document
    if ((obj.f & F_THIRD) && !req.third) return false;
    if ((obj.f & F_FIRST) && req.third) return false;
    if (obj.d) {
      const ctx = req.ctxHost;
      if (obj.d.inc.length && !hostMatchesList(ctx, obj.d.inc, this.psl)) return false;
      if (obj.d.exc.length && hostMatchesList(ctx, obj.d.exc, this.psl)) return false;
    }
    return true;
  };

  Engine.prototype.patternMatch = function (obj, req) {
    if (!obj.re) {
      try {
        obj.re = (obj.f & F_REGEX) ? new RegExp(obj.p, obj.f & F_CASE ? '' : 'i') : new RegExp(abpToRegex(obj.p), obj.f & F_CASE ? '' : '');
      } catch (e) { obj.re = /(?!)/; }
    }
    return obj.re.test(obj.f & F_CASE ? req.urlRaw : req.url);
  };

  // Returns an $important match if there is one anywhere (host, token or generic rules),
  // otherwise the first ordinary match. Exceptions never beat an $important block.
  Engine.prototype.scan = function (req, hostMap, tokMap, loose) {
    // Host rules: walk "a.b.example.com" -> "b.example.com" -> "example.com"
    let h = req.host, found = null;
    while (h) {
      const list = hostMap.get(h);
      if (list) for (const o of list) if (this.optionsMatch(o, req)) { if (o.f & F_IMPORTANT) return o; if (!found) found = o; }
      const dot = h.indexOf('.');
      if (dot < 0) break;
      h = h.slice(dot + 1);
    }
    for (const tok of req.tokens) {
      const list = tokMap.get(tok);
      if (!list) continue;
      for (const o of list) {
        if (found && !(o.f & F_IMPORTANT)) continue;
        if (this.optionsMatch(o, req) && this.patternMatch(o, req)) { if (o.f & F_IMPORTANT) return o; if (!found) found = o; }
      }
    }
    for (const o of loose) {
      if (found && !(o.f & F_IMPORTANT)) continue;
      if (this.optionsMatch(o, req) && this.patternMatch(o, req)) { if (o.f & F_IMPORTANT) return o; if (!found) found = o; }
    }
    return found;
  };

  // Site-wide exception flags for a page host (document / generichide / elemhide).
  Engine.prototype.siteExceptions = function (host) {
    let h = host, flags = 0;
    while (h) {
      flags |= this.docAllow.get(h) || 0;
      const dot = h.indexOf('.');
      if (dot < 0) break;
      h = h.slice(dot + 1);
    }
    return flags;
  };

  /**
   * req = { url, type, host, ctxHost, topHost }
   * Returns the blocking filter object (with .k = kind), or null to allow.
   */
  Engine.prototype.match = function (r) {
    const urlRaw = r.url;
    const url = urlRaw.toLowerCase();
    const host = (r.host || hostOf(url)).toLowerCase();
    const ctxHost = (r.ctxHost || host).toLowerCase();
    const typeBit = T[r.type] || 1024;
    const req = {
      url, urlRaw, host, ctxHost, typeBit,
      third: this.psl.domain(host) !== this.psl.domain(ctxHost),
      tokens: tokenize(url),
    };
    if (typeBit !== 2048 && r.topHost && (this.siteExceptions(r.topHost.toLowerCase()) & F_DOC)) return null;
    const block = this.scan(req, this.hostBlock, this.tokBlock, this.looseBlock);
    if (!block) return null;
    if (block.f & F_IMPORTANT) return block;
    const allow = this.scan(req, this.hostAllow, this.tokAllow, this.looseAllow);
    if (allow) return null;
    return block;
  };

  // Every distinct token in the address, to the end of long paths and query strings.
  // Bounded only by the address length (8 KB looked at), so long addresses can't hide a match.
  const MAX_URL_SCAN = 8192;
  function tokenize(url) {
    const out = [];
    const re = /[a-z0-9%]{2,}/g;
    const s = url.length > MAX_URL_SCAN ? url.slice(0, MAX_URL_SCAN) + ' ' + url.slice(-1024) : url;
    let m;
    const seen = new Set();
    while ((m = re.exec(s)) !== null) {
      const t = m[0];
      if (!seen.has(t)) { seen.add(t); out.push(t); }
    }
    return out;
  }

  function hostOf(url) {
    const m = /^[a-z][a-z0-9.+-]*:\/+(?:[^@\/?#]*@)?(\[[^\]]+\]|[^:\/?#]+)/i.exec(url);
    return m ? m[1].toLowerCase() : '';
  }

  // ---- Cosmetic filtering ---------------------------------------------------
  Engine.prototype.cosmeticFor = function (host, withGeneric) {
    host = host.toLowerCase();
    const site = this.siteExceptions(host);
    if (site & (F_ELEMHIDE | F_DOC)) return '';
    const exc = new Set(this.genericExc);
    const sels = [];
    let hh = host;
    const keys = [];
    while (hh) { keys.push(hh); const dot = hh.indexOf('.'); if (dot < 0) break; hh = hh.slice(dot + 1); }
    for (const k of this.psl.entityKeys(host)) keys.push(k);
    for (const k of keys) { const xs = this.css.x[k]; if (xs) for (const s of xs) exc.add(s); }
    for (const k of keys) { const hs = this.css.h[k]; if (hs) for (const s of hs) if (!exc.has(s)) sels.push(s); }
    let css = sels.length ? sels.join(',\n') + '{display:none!important}\n' : '';
    // One rule per chunk of selectors: a bad selector only spoils its own chunk.
    if (sels.length > 50) css = chunkCss(sels);
    if (withGeneric && !(site & F_GENERICHIDE)) {
      if (exc.size === this.genericExc.size) css += this.genericSheet();
      else css += chunkCss(this.css.g.filter(s => !exc.has(s)));
    }
    return css;
  };

  function chunkCss(list) {
    let out = '';
    for (let i = 0; i < list.length; i += 40) out += list.slice(i, i + 40).join(',\n') + '{display:none!important}\n';
    return out;
  }

  // Generic hiding rules for embedded frames: only the rules whose leading #id or .class
  // appears in the frame, so a frame never gets the whole half-megabyte sheet.
  Engine.prototype.genericForFrame = function (host, ids, classes) {
    host = host.toLowerCase();
    const site = this.siteExceptions(host);
    if (site & (F_ELEMHIDE | F_DOC | F_GENERICHIDE)) return '';
    if (!this.genIndex) {
      const idx = new Map();
      for (const s of this.css.g) {
        if (this.genericExc.has(s)) continue;
        const m = /^([#.])([\w-]+)/.exec(s);
        if (!m) continue;
        const k = m[1] + m[2];
        const l = idx.get(k); if (l) l.push(s); else idx.set(k, [s]);
      }
      this.genIndex = idx;
    }
    const exc = new Set();
    let hh = host;
    const keys = [];
    while (hh) { keys.push(hh); const dot = hh.indexOf('.'); if (dot < 0) break; hh = hh.slice(dot + 1); }
    for (const k of this.psl.entityKeys(host)) keys.push(k);
    for (const k of keys) { const xs = this.css.x[k]; if (xs) for (const s of xs) exc.add(s); }
    const out = [];
    const take = k => { const l = this.genIndex.get(k); if (l) for (const s of l) if (!exc.has(s)) out.push(s); };
    for (const id of (ids || []).slice(0, 2000)) take('#' + id);
    for (const c of (classes || []).slice(0, 2000)) take('.' + c);
    return out.length ? chunkCss(out) : '';
  };

  Engine.prototype.genericSheet = function () {
    if (this.genericCss === null) this.genericCss = chunkCss(this.css.g.filter(s => !this.genericExc.has(s)));
    return this.genericCss;
  };

  const api = { CV, compileList, merge, compilePsl, Psl, Engine, abpToRegex, bestToken, hostOf, T };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.TorusFilters = api;
})(typeof self !== 'undefined' ? self : this);
