// The lit edge of the Earth is soft, and the green behind it shows through. This takes the green out of the strip and gives its edge a real opacity.
import { crop, readPng, writePng } from '../png.mjs';
const RAW = new URL('../../raw/', import.meta.url).pathname;
function limb(from, to, x0, y0, w, h) {
  const img = crop(readPng(RAW + from), x0, y0, w, h), d = img.data, at = (x, y) => (y * w + x) * 4;
  const clean = (o) => d[o + 1] - Math.max(d[o], d[o + 2]) < -6;
  const edge = [], F = [];
  for (let x = 0; x < w; x++) {
    let y = 0; while (y < h - 8 && !(clean(at(x, y)) && clean(at(x, y + 1)) && clean(at(x, y + 2)))) y++;
    edge[x] = y; const c = [0, 0, 0]; for (let k = 0; k < 3; k++) for (let i = 0; i < 3; i++) c[i] += d[at(x, y + k) + i] / 3; F[x] = c;
  }
  for (let x = 0; x < w; x++) {
    const c = [0, 0, 0]; let n = 0; for (let q = Math.max(0, x - 12); q <= Math.min(w - 1, x + 12); q++) { n++; for (let i = 0; i < 3; i++) c[i] += F[q][i]; }
    for (let i = 0; i < 3; i++) c[i] /= n;
    for (let y = 0; y < edge[x]; y++) {
      const o = at(x, y), a = Math.max(0, Math.min(1, (d[o] + d[o + 2] - 14) / (c[0] + c[2] - 14)));
      d[o] = c[0]; d[o + 1] = c[1]; d[o + 2] = c[2]; d[o + 3] = Math.round(255 * a);
      if (a === 0) d[o] = d[o + 1] = d[o + 2] = 0;
    }
  }
  console.log(to, 'edge', edge[0], edge[w >> 2], edge[w >> 1], edge[w - 1], 'colour', F[0].map(Math.round), F[w >> 1].map(Math.round), F[w - 1].map(Math.round));
  writePng(RAW + to, img);
}
limb('aurora_land.png', 'aurora_earth.png', 11, 150, 1514, 291);
limb('wildblue_land.png', 'wildblue_earth.png', 0, 180, 1536, 228);
