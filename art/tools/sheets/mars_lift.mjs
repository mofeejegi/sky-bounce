// lifts one piece off a sheet by its outline (its box holds parts of others). in seedx seedy out
import { readPng, writePng, crop } from '../png.mjs';
const [,, file, sx, sy, out] = process.argv; const img = readPng(file), d = img.data, w = img.width, h = img.height;
const on = (i) => (d[i * 4 + 1] - Math.max(d[i * 4], d[i * 4 + 2])) / 255 < 0.42;
const keep = new Uint8Array(w * h), st = [+sy * w + +sx]; keep[st[0]] = 1; let x0 = w, x1 = 0, y0 = h, y1 = 0;
while (st.length) { const i = st.pop(), x = i % w, y = (i - x) / w; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
  for (const j of [x && i - 1, x < w - 1 && i + 1, y && i - w, y < h - 1 && i + w]) if (j && !keep[j] && on(j)) { keep[j] = 1; st.push(j); } }
for (let r = 0; r < 4; r++) { const was = keep.slice(); for (let i = 0; i < w * h; i++) if (!was[i]) { const x = i % w; if ((x && was[i - 1]) || (x < w - 1 && was[i + 1]) || was[i - w] || was[i + w]) keep[i] = 1; } } // (its soft edge too)
for (let i = 0; i < w * h; i++) if (!keep[i]) { d[i * 4] = 0; d[i * 4 + 1] = 255; d[i * 4 + 2] = 0; }
x0 = Math.max(0, x0 - 4); y0 = Math.max(0, y0 - 4); x1 = Math.min(w - 1, x1 + 4); y1 = Math.min(h - 1, y1 + 4);
writePng(out, crop(img, x0, y0, x1 - x0 + 1, y1 - y0 + 1)); console.log(out, x1 - x0 + 1, y1 - y0 + 1);
