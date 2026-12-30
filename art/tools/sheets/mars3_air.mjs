// mars3_air: the grade again, but the light round the sun keeps its colour, and the sun gets a small white heart
import { readPng, writePng } from '../png.mjs';
const R = new URL('../../raw/', import.meta.url).pathname, P = readPng(R + 'mars3_sky.png'), G = readPng(R + 'mars3_air.png'), w = P.width;
let bx = 0, by = 0, n = 0; for (let y = 900; y < 1250; y++) for (let x = 500; x < 850; x++) { const o = (y * w + x) * 4; if (P.data[o] > 160 && P.data[o + 1] > 225) { bx += x; by += y; n++; } }
bx /= n; by /= n; console.log('sun at', bx | 0, by | 0, n);
for (let y = 0; y < P.height; y++) for (let x = 0; x < w; x++) { const o = (y * w + x) * 4, r = Math.hypot(x - bx, (y - by) * 1.05);
  const keep = Math.exp(-((r / 230) ** 2)), heart = 0.95 * Math.exp(-((r / 19) ** 2.6)) + 0.35 * Math.exp(-((r / 55) ** 2));
  for (let c = 0; c < 3; c++) { let v = G.data[o + c] * (1 - keep) + P.data[o + c] * keep; v += ([246, 252, 255][c] - v) * Math.min(1, heart); G.data[o + c] = v; } }
writePng(R + 'mars3_air.png', G);
