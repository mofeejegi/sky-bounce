// node art/tools/sheets/luna_isolate.mjs <sheet> <x> <y> <out>: keeps only the piece that holds the point, on the sheet's green
import { readPng, writePng } from '../png.mjs';
const [, , sheet, px, py, out] = process.argv, raw = new URL('../../raw/', import.meta.url).pathname;
const img = readPng(raw + sheet + '.png'), { width: w, height: h, data: d } = img;
const on = (i) => d[i * 4 + 1] - Math.max(d[i * 4], d[i * 4 + 2]) < 235;
const keep = new Uint8Array(w * h), st = [+py * w + +px]; keep[st[0]] = 1;
while (st.length) { const i = st.pop(), x = i % w; for (const [q, ok] of [[i - 1, x > 0], [i + 1, x < w - 1], [i - w, i >= w], [i + w, i < w * (h - 1)]]) if (ok && !keep[q] && on(q) ) { keep[q] = 1; st.push(q); } }
let n = 0; for (let i = 0; i < w * h; i++) if (!keep[i]) { d[i * 4] = 0; d[i * 4 + 1] = 255; d[i * 4 + 2] = 0; } else n++;
writePng(raw + out + '.png', img); console.log(out, n);
