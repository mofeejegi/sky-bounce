// moves each row of a painted sky some of the way to the colour the flat painting has there. in ref out k [rows used of ref]
import { readPng, writePng } from '../png.mjs';
const [,, a, b, out, k, till = 1] = process.argv; const A = readPng(a), B = readPng(b), w = A.width, h = A.height;
const mean = (I, y) => { const m = [0, 0, 0]; for (let x = 0; x < I.width; x++) for (let c = 0; c < 3; c++) m[c] += I.data[(y * I.width + x) * 4 + c]; return m.map((v) => v / I.width); };
const soft = (list) => list.map((_, y) => { const m = [0, 0, 0]; let n = 0; for (let j = Math.max(0, y - 60); j <= Math.min(list.length - 1, y + 60); j += 4) { n++; for (let c = 0; c < 3; c++) m[c] += list[j][c]; } return m.map((v) => v / n); });
const last = Math.round(B.height * till);
const ma = soft([...Array(h).keys()].map((y) => mean(A, y))), mb = soft([...Array(h).keys()].map((y) => mean(B, Math.min(last - 1, Math.round(y / h * last)))));
for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) for (let c = 0; c < 3; c++) { const o = (y * w + x) * 4 + c; A.data[o] = A.data[o] + (mb[y][c] - ma[y][c]) * +k; }
writePng(out, A);
