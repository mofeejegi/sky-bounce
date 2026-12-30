// The far strip of luna2 is sage-coloured haze, so the cutter cannot tell it from green that the background has bled in: near the background its extra green is taken out.
import { readPng, writePng } from '../png.mjs';
const raw = new URL('../../raw/', import.meta.url).pathname, img = readPng(raw + 'luna2_land.png'), { width: w, height: h, data: d } = img, R = 26;
const pink = (i) => d[i * 4 + 1] - Math.max(d[i * 4], d[i * 4 + 2]);
const dist = new Uint8Array(w * h).fill(R + 1); let q = [];
for (let i = 0; i < w * h; i++) if (pink(i) > 107) { dist[i] = 0; q.push(i); }
for (let r = 1; r <= R; r++) { const nx = []; for (const i of q) { const x = i % w; for (const [n, ok] of [[i - 1, x > 0], [i + 1, x < w - 1], [i - w, i >= w], [i + w, i < w * (h - 1)]]) if (ok && dist[n] > r) { dist[n] = r; nx.push(n); } } q = nx; }
const row = []; let k = 0;
for (let r = 1; r <= 12; r++) { let s = 0, n = 0; for (let i = 0; i < w * 480; i++) if (dist[i] === r) { s += pink(i); n++; } row.push((s / n).toFixed(1)); }
console.log('extra green by distance', row.join(' '));
for (let i = 0; i < w * h; i++) { const r = dist[i]; if (r < 1 || r > R) continue; const p = pink(i); if (p <= 2 || (r <= 2 && p > 40)) continue; const keep = r <= 8 ? 0 : (r - 8) / (R - 8); d[i * 4 + 1] = Math.max(d[i * 4], d[i * 4 + 2]) + 2 + (p - 2) * keep; k++; }
writePng(raw + 'luna2_field.png', img); console.log(k, 'pixels');
