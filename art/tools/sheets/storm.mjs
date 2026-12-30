// Jupiter's skies: graded air, and sheets with only some of their pieces left (cut takes rectangles only).
import { readPng, writePng } from '../png.mjs';
const R = new URL('../../raw/', import.meta.url).pathname;
const ease = (a, b, x) => { const k = Math.max(0, Math.min(1, (x - a) / (b - a))); return k * k * (3 - 2 * k); };
function curve(pts, y) { let i = 0; while (i < pts.length - 2 && y > pts[i + 1][0]) i++; const [a, ca] = pts[i], [b, cb] = pts[i + 1], k = Math.max(0, Math.min(1, (y - a) / (b - a))); return ca.map((v, j) => v + (cb[j] - v) * k); }
/** Moves the middle of the picture to the colours of [pts] by height, keeping every band and streak in it. */
function air(src, dst, pts, from = 0, full = 1, warm = false) {
  const m = readPng(R + src + '.png'), w = m.width, h = m.height, d = m.data, mean = [];
  for (let y = 0; y < h; y++) { const s = [0, 0, 0]; let n = 0; for (let x = Math.floor(w * .22); x < w * .78; x += 2) { const o = (y * w + x) * 4; for (let j = 0; j < 3; j++) s[j] += d[o + j]; n++; } mean.push(s.map((v) => v / n)); }
  const N = 90, soft = mean.map((_, y) => { const s = [0, 0, 0]; let n = 0; for (let q = Math.max(0, y - N); q <= Math.min(h - 1, y + N); q++) { for (let j = 0; j < 3; j++) s[j] += mean[q][j]; n++; } return s.map((v) => v / n); });
  for (let y = 0; y < h; y++) { const t = curve(pts, y), k = full * ease(from, from + 200, y + (from ? 0 : 400)); for (let x = 0; x < w; x++) { const o = (y * w + x) * 4; const dither = ((x * 7 + y * 13) % 8) / 8 - 0.5; const c = [0, 1, 2].map((j) => d[o + j] + (t[j] - soft[y][j]) * k);
    // (what is brighter than white would turn yellow-green: it is held to the hue of the row's middle)
    const over = c[0] - 252; if (over > 0) { c[1] -= over * 0.9; c[2] -= over * 0.55; c[0] = 252; } if (warm) { const lim = t[1] / t[0] * c[0]; if (c[1] > lim) c[1] = lim + (c[1] - lim) * 0.3; }
    for (let j = 0; j < 3; j++) d[o + j] = c[j] + dither; } }
  writePng(R + dst + '.png', m);
}
/** Keeps only the pieces that hold one of the points [keep]; [grade] changes the colours of what is left. */
function only(src, dst, keep, grade) {
  const m = readPng(R + src + '.png'), w = m.width, h = m.height, d = m.data, id = new Int32Array(w * h), green = (i) => d[i * 4 + 1] - Math.max(d[i * 4], d[i * 4 + 2]);
  let c = 0;
  for (let i = 0; i < w * h; i++) { if (id[i] || green(i) >= 100) continue; c++; const st = [i]; id[i] = c; while (st.length) { const k = st.pop(), x = k % w; for (const q of [x > 0 ? k - 1 : -1, x < w - 1 ? k + 1 : -1, k - w, k + w]) if (q >= 0 && q < w * h && !id[q] && green(q) < 100) { id[q] = c; st.push(q); } } }
  // (the soft edge round each piece belongs to it)
  for (let r = 0; r < 6; r++) { const was = id.slice(); for (let i = 0; i < w * h; i++) if (!was[i]) { const x = i % w; id[i] = (x > 0 && was[i - 1]) || (x < w - 1 && was[i + 1]) || (i >= w && was[i - w]) || (i < w * (h - 1) && was[i + w]) || 0; } }
  const want = new Set(keep.map(([x, y]) => id[y * w + x]));
  for (let i = 0; i < w * h; i++) { const o = i * 4; if (!want.has(id[i])) { d[o] = 0; d[o + 1] = 255; d[o + 2] = 0; continue; } if (grade && green(i) < 25) { const c = grade(d[o] / 255, d[o + 1] / 255, d[o + 2] / 255); d[o] = c[0] * 255; d[o + 1] = c[1] * 255; d[o + 2] = c[2] * 255; } }
  writePng(R + dst + '.png', m);
}
/** Deepens the shade: what is dark is multiplied by [tint], what is lit stays. */
const deepen = (tint, lo, hi, sat = 1, all = 1) => (r, g, b) => { const l = .3 * r + .59 * g + .11 * b, k = ease(lo, hi, l); return [r, g, b].map((v, j) => (l + (v - l) * sat) * (tint[j] + (1 - tint[j]) * k) * all); };

air('storm1_sky', 'storm1_air', [[0, [24, 62, 74]], [200, [42, 86, 90]], [400, [102, 114, 106]], [560, [170, 134, 114]], [700, [222, 156, 117]], [850, [240, 174, 122]], [1000, [244, 187, 132]], [1150, [248, 199, 146]], [1300, [250, 208, 158]], [1536, [252, 214, 164]]], 0, 1, true);
air('storm2_sky', 'storm2_air', [[0, [150, 74, 56]], [1150, [150, 74, 56]], [1300, [188, 104, 74]], [1536, [208, 126, 88]]], 1080);
air('storm3_sky', 'storm3_air', [[0, [92, 104, 106]], [600, [92, 104, 106]], [720, [78, 94, 104]], [900, [72, 86, 100]], [1080, [82, 86, 102]], [1220, [112, 98, 106]], [1360, [164, 128, 112]], [1536, [218, 164, 112]]], 560);
const s1 = deepen([.66, .54, .66], .25, .72), s2 = deepen([.8, .72, .8], .2, .6), s3 = deepen([.72, .72, .8], .12, .5, .8, .96);
only('storm1_near', 'storm1_sides', [[100, 700], [1450, 800]], s1); only('storm1_near', 'storm1_free', [[780, 280], [980, 480], [750, 820]], deepen([.8, .7, .78], .25, .7));
only('storm2_near', 'storm2_sides', [[100, 700], [1450, 800]], s2); only('storm2_near', 'storm2_free', [[720, 260], [1200, 150], [950, 520], [750, 850]]);
only('storm3_near', 'storm3_sides', [[100, 700], [1450, 800]], s3); only('storm3_near', 'storm3_free', [[780, 280], [900, 560], [750, 850]], s3);
// the gold light: its dim outskirts are rose (gold at half strength over violet turns to mud), and fall away sooner
{ const m = readPng(R + 'storm3_light.png'), d = m.data;
  for (let y = 0; y < 540; y++) for (let x = 0; x < 760; x++) { const o = (y * m.width + x) * 4, b = Math.max(d[o], d[o + 1], d[o + 2]) / 255; if (b < 0.01) continue;
    const v = Math.pow(b, 1.35), k = 0.8 * ease(.35, .85, b), c = [d[o] / b / 255, d[o + 1] / b / 255, d[o + 2] / b / 255], rose = [1, .50, .56];
    for (let j = 0; j < 3; j++) d[o + j] = 255 * v * (rose[j] * .75 + c[j] * .25 + (c[j] - (rose[j] * .75 + c[j] * .25)) * k); }
  writePng(R + 'storm3_flash.png', m); }
