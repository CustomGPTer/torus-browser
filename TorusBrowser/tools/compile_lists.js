// SPDX-License-Identifier: GPL-3.0-only
// Torus Browser – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
// Build-time snapshot of the Shields+ lists, so the browser blocks from its
// very first page, before its first daily list update.
//   node tools/compile_lists.js <raw lists dir> <assets/shields/lists dir>
const fs = require('fs');
const path = require('path');
const F = require('../app/src/main/assets/shields/filters.js');
const [rawDir, outDir] = process.argv.slice(2);
const LISTS = require('../app/src/main/assets/shields/lists.json');
const t0 = Date.now();
let total = 0;
for (const f of fs.readdirSync(outDir)) fs.unlinkSync(path.join(outDir, f));
for (const l of LISTS.lists) {
  if (!l.bundled) continue;
  const file = path.join(rawDir, l.id + '.txt');
  if (!fs.existsSync(file)) { console.error('missing', file); process.exit(1); }
  const c = F.compileList(fs.readFileSync(file, 'utf8'), l.kind);
  c.updated = new Date().toISOString();
  const out = path.join(outDir, l.id + '.json');
  fs.writeFileSync(out, JSON.stringify(c));
  total += fs.statSync(out).size;
  console.log(l.id, 'rules', c.rules, 'net', c.net.length, 'css', c.css.g.length, 'bytes', fs.statSync(out).size);
}
fs.writeFileSync(path.join(outDir, 'psl.json'), JSON.stringify(F.compilePsl(fs.readFileSync(path.join(rawDir, 'psl.txt'), 'utf8'))));
console.log('total bytes', total, 'done in', Date.now() - t0, 'ms');
