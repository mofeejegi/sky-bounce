// the first [y] rows of one sheet over the rest of another. top rest out y
import { readPng, writePng } from '../png.mjs';
const [,, top, rest, dst, y] = process.argv; const a = readPng(top), b = readPng(rest); b.data.set(a.data.subarray(0, a.width * 4 * y), 0); writePng(dst, b);
