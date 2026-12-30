// node art/tools/sheets/frost.mjs boxes <raw> [green]        bounding boxes of separate pieces on magenta/green
// node art/tools/sheets/frost.mjs keep <raw> <out> <key> x y w h minArea?   keep only the largest piece touching the box; others filled with key colour
// node art/tools/sheets/frost.mjs plan <sky>                 where drifts are at the previewed heights
import { readPng, writePng } from '../png.mjs';
import fs from 'node:fs';
const [,, cmd, ...a] = process.argv;
const label = (img, green) => { const { width: w, height: h, data: d } = img, L = new Int32Array(w * h), out = [];
  const solid = (i) => { const o = i * 4; const p = green ? d[o + 1] - Math.max(d[o], d[o + 2]) : Math.min(d[o], d[o + 2]) - d[o + 1]; return p < 110; };
  for (let s = 0; s < w * h; s++) { if (L[s] || !solid(s)) continue; const id = out.length + 1, st = [s]; L[s] = id; let n = 0, x0 = w, x1 = 0, y0 = h, y1 = 0;
    while (st.length) { const i = st.pop(), x = i % w, y = (i / w) | 0; n++; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
      for (const [q, r] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) { const X = x + q, Y = y + r; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const j = Y * w + X; if (!L[j] && solid(j)) { L[j] = id; st.push(j); } } }
    out.push({ id, n, x0, y0, x1, y1 }); }
  return { L, out }; };
if (cmd === 'boxes') { const { out } = label(readPng(a[0]), a[1] === 'green'); for (const o of out.filter((o) => o.n > 200).sort((p, q) => q.n - p.n)) console.log(`area ${o.n}  x ${o.x0}-${o.x1} y ${o.y0}-${o.y1}  size ${o.x1 - o.x0 + 1}x${o.y1 - o.y0 + 1}`); }
if (cmd === 'keep') { // keep the pieces whose boxes start at the given x0,y0 pairs
  const [raw, dst, key, ...xy] = a; const img = readPng(raw), { L, out } = label(img, key === 'green'); const want = new Set(); for (let i = 0; i < xy.length; i += 2) { const o = out.filter((o) => Math.abs(o.x0 - xy[i]) < 6 && Math.abs(o.y0 - xy[i + 1]) < 6).sort((p, q) => q.n - p.n)[0]; want.add(o.id); }
  const w = img.width, h = img.height, near = new Uint8Array(w * h); // a margin of 4 px round the kept ones is kept too
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (want.has(L[y * w + x])) for (let j = -4; j <= 4; j++) for (let q = -4; q <= 4; q++) { const X = x + q, Y = y + j; if (X >= 0 && Y >= 0 && X < w && Y < h) near[Y * w + X] = 1; }
  for (let i = 0; i < w * h; i++) if (!near[i]) { const o = i * 4; img.data[o] = key === 'green' ? 0 : 255; img.data[o + 1] = key === 'green' ? 255 : 0; img.data[o + 2] = key === 'green' ? 0 : 255; }
  writePng(dst, img); }
if (cmd === 'plan') { const R = new URL('../../../', import.meta.url).pathname; const wrap = (v, m) => ((v % m) + m) % m;
  const lines = fs.readFileSync(R + `art/skies/${a[0]}.sky`, 'utf8').split('\n').filter((l) => l.startsWith('drift'));
  for (const [name, hh, cs] of [['phone', 1266, [80, 600, 1500, 2500, 4000, 6000, 8000, 10000, 12000, 14000, 16000, 18000, 19700]], ['wide', 730, [80, 7000]]]) { console.log(name, cs.map((c) => String(c / 10).padStart(6)).join(''));
    for (const l of lines) { const p = Object.fromEntries(l.split(/\s+/).slice(2).map((s) => s.split('='))); const ev = Math.max(+(p.every ?? 1700), hh + 600);
      console.log('     ', cs.map((c) => { const y = wrap(+(p.y ?? 200) + 300 + c * (p.near ?? .22), ev) - 300; return String(y > -300 && y < hh * .85 ? Math.round(y) : '.').padStart(6); }).join(''), ' ', l.slice(0, 60)); } } }
if (cmd === 'unpink') { // <raw> <out> [reach]: takes the magenta that has bled into thin, pale ice back out of it, near the background only
  const [raw, dst, reach = '9', off = '22', from = '1'] = a; const img = readPng(raw), { width: w, height: h, data: d } = img, n = w * h, R = +reach; const p = new Float32Array(n), far = new Uint8Array(n).fill(255); let q = [];
  for (let i = 0; i < n; i++) { const o = i * 4; p[i] = Math.min(d[o], d[o + 2]) - d[o + 1]; if (p[i] > 110) { far[i] = 0; q.push(i); } }
  for (let r = 1; r <= R; r++) { const next = []; for (const i of q) { const x = i % w, y = (i / w) | 0; for (const [X, Y] of [[x - 1, y], [x + 1, y], [x, y - 1], [x, y + 1]]) { if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const j = Y * w + X; if (far[j] === 255) { far[j] = r; next.push(j); } } } q = next; }
  let k = 0; for (let i = 0; i < n; i++) { if (far[i] === 0 || far[i] > R || p[i] < +from) continue; const o = i * 4, m = Math.min(0.55, (p[i] + +off) / (255 + +off)); if (p[i] > 85) continue; k++;
    d[o] = Math.max(0, Math.min(255, (d[o] - 255 * m) / (1 - m))); d[o + 1] = Math.min(255, d[o + 1] / (1 - m)); d[o + 2] = Math.max(0, Math.min(255, (d[o + 2] - 255 * m) / (1 - m))); }
  writePng(dst, img); console.log(k, 'pixels mended'); }
if (cmd === 'pale') { // <raw> <out> x y w h share r g b: light on black, its colour drawn [share] of the way to the tint
  const { crop } = await import('../png.mjs');
  const [raw, dst, x, y, w, h, share, r, g, b] = a; const img = crop(readPng(raw), +x, +y, +w, +h), d = img.data, s = +share, t = [+r, +g, +b];
  for (let o = 0; o < d.length; o += 4) { const m = Math.max(d[o], d[o + 1], d[o + 2]); if (m) for (let c = 0; c < 3; c++) d[o + c] = Math.round(m * (d[o + c] / m * (1 - s) + t[c] * s)); }
  writePng(dst, img); }
if (cmd === 'crop') { const m = await import('../png.mjs'); const [src, dst, x, y, w, h, k = '1'] = a; let c = m.crop(readPng(src), +x, +y, +w, +h); if (+k !== 1) c = m.resize(c, Math.round(w * k), Math.round(h * k)); writePng(dst, c); }
if (cmd === 'tone') { // <new> <old> <out> share until: draws the colours of a new sky [share] of the way back to the old one's, row by row, down to [until]
  const [nw, old, dst, share, until] = a; const A = readPng(nw), B = readPng(old), w = A.width, h = A.height;
  const mean = (I, y) => { const c = [[], [], []]; for (let x = Math.round(w * .2); x < w * .8; x += 4) { const o = (y * w + x) * 4; for (let k = 0; k < 3; k++) c[k].push(I.data[o + k]); } return c.map((v) => v.sort((p, q) => p - q)[v.length >> 1]); };
  const diff = []; for (let y = 0; y < h; y++) { const m = mean(A, y), n = mean(B, Math.min(y, +until)); diff.push(m.map((v, k) => n[k] - v)); }
  const smooth = diff.map((_, y) => [0, 1, 2].map((k) => { let s = 0, c = 0; for (let j = Math.max(0, y - 60); j <= Math.min(h - 1, y + 60); j++) { s += diff[j][k]; c++; } return s / c; }));
  for (let y = 0; y < h; y++) { const t = Math.max(0, Math.min(1, (+until - y) / 350)), k = share * t; for (let x = 0; x < w; x++) { const o = (y * w + x) * 4; for (let c = 0; c < 3; c++) A.data[o + c] = Math.max(0, Math.min(255, Math.round(A.data[o + c] + smooth[y][c] * k + (Math.random() - .5)))); } }
  writePng(dst, A); for (const y of [50, 300, 600, 900, 1100]) console.log(y, diff[y].map(Math.round)); }
if (cmd === 'compose') { // <raw> <out> <key> W H  then x0 y0 (of a piece) X Y [scale] as x0,y0,X,Y,s ...   lays pieces out anew
  const m = await import('../png.mjs'); const [raw, dst, key, W, H, ...ps] = a; const img = readPng(raw), { L, out } = label(img, key === 'green'); const bg = key === 'green' ? [0, 255, 0] : [255, 0, 255];
  const O = { width: +W, height: +H, data: new Uint8ClampedArray(W * H * 4) }; for (let i = 0; i < W * H; i++) { O.data.set(bg, i * 4); O.data[i * 4 + 3] = 255; }
  for (const p of ps) { const [x0, y0, X, Y, s = 1] = p.split(',').map(Number); const o = out.filter((o) => Math.abs(o.x0 - x0) < 6 && Math.abs(o.y0 - y0) < 6).sort((p, q) => q.n - p.n)[0]; const M = 4, w = o.x1 - o.x0 + 1 + 2 * M, h = o.y1 - o.y0 + 1 + 2 * M;
    let c = { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) };
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const SX = o.x0 - M + x, SY = o.y0 - M + y, t = (y * w + x) * 4; let ok = false; for (let j = -4; j <= 4 && !ok; j++) for (let q = -4; q <= 4; q++) { const A = SX + q, B = SY + j; if (A >= 0 && B >= 0 && A < img.width && B < img.height && L[B * img.width + A] === o.id) { ok = true; break; } }
      if (ok && SX >= 0 && SY >= 0 && SX < img.width && SY < img.height) { const k = (SY * img.width + SX) * 4; for (let z = 0; z < 4; z++) c.data[t + z] = img.data[k + z]; } else { c.data.set(bg, t); c.data[t + 3] = 255; } }
    if (s !== 1) c = m.resize(c, Math.round(w * s), Math.round(h * s));
    for (let y = 0; y < c.height; y++) for (let x = 0; x < c.width; x++) { const DX = X + x, DY = Y + y; if (DX < 0 || DY < 0 || DX >= W || DY >= H) continue; const t = (y * c.width + x) * 4, k = (DY * W + DX) * 4; const pk = key === 'green' ? c.data[t + 1] - Math.max(c.data[t], c.data[t + 2]) : Math.min(c.data[t], c.data[t + 2]) - c.data[t + 1]; if (pk > 215) continue; for (let z = 0; z < 4; z++) O.data[k + z] = c.data[t + z]; } }
  writePng(dst, O); }
if (cmd === 'unrose') { // <raw> <out> full gone strength: magenta that has bled into pale peach mist, by how far its green falls short; wholly within [full] of the background, none past [gone]
  const [raw, dst, full, gone, st] = a.map((v, i) => (i > 1 ? +v : v)); const img = readPng(raw), { width: w, height: h, data: d } = img, n = w * h, far = new Uint8Array(n).fill(255); let q = [];
  for (let i = 0; i < n; i++) { const o = i * 4; if (Math.min(d[o], d[o + 2]) - d[o + 1] > 110) { far[i] = 0; q.push(i); } }
  for (let r = 1; r <= gone; r++) { const next = []; for (const i of q) { const x = i % w, y = (i / w) | 0; for (const [X, Y] of [[x - 1, y], [x + 1, y], [x, y - 1], [x, y + 1]]) { if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const j = Y * w + X; if (far[j] === 255) { far[j] = r; next.push(j); } } } q = next; }
  for (let i = 0; i < n; i++) { if (far[i] === 0 || far[i] > gone) continue; const o = i * 4, e = (d[o] + d[o + 2]) / 2 - d[o + 1]; if (e < 2) continue; const m = Math.min(0.6, e / 255) * st * Math.min(1, (gone - far[i]) / (gone - full));
    for (const [k, b] of [[0, 255], [1, 0], [2, 255]]) d[o + k] = Math.max(0, Math.min(255, (d[o + k] - b * m) / (1 - m))); }
  writePng(dst, img); }
