// Cuts the layers of the skies out of their paintings and packs them for the game.
//   node art/sky.mjs canopy gardens ...      (every sky without a name)
// What to cut is written in the sky's own file, art/skies/<name>.sky, beside where the game puts each piece (see art/README.md):
//   air <painting>                                         the open air: the whole of art/raw/<painting>.png
//   cut <piece> <painting> <x> <y> <width> <height> ...    a piece of a painting on flat magenta, with any of
//        key=green   the background is green (#00FF00) instead     leaves     yellow leaves the background has bled into
//        glow        light painted on black: brightness becomes opacity
//        melt=70     its lowest 70 rows melt away                  melttop=40 ... its highest
//        sides=60    its left and right ends melt away             max=1200   made no wider than this
//        q=90        how well it is packed (90)
// Output: shared/.../composeResources/files/skies/<name>.sky and <name>_<piece>.webp, and drawable/still_<name>.webp, a very
// small copy of the air. When a sky has changed, run art/flat.sh too: it makes its flat picture.
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { crop, readPng, resize, writePng } from './tools/png.mjs';
import { cutScenery } from './tools/scenery.mjs';

const ART = path.dirname(fileURLToPath(import.meta.url));
const GAME = path.join(ART, '..', 'shared', 'src', 'commonMain', 'composeResources', 'files', 'skies');
fs.mkdirSync(GAME, { recursive: true });

/** The open air again, very small, among the pictures the game always holds: what is seen until the sky itself is in. */
function small(name, img, temp) {
  const src = path.join(temp, 'small.png'); writePng(src, resize(img, 192, 288));
  execFileSync('cwebp', ['-quiet', '-m', '6', '-sharp_yuv', '-q', '90', src, '-o', path.join(GAME, '..', '..', 'drawable', `still_${name}.webp`)]);
}

/** Lets the lowest [rows] rows melt away, for scenery that stands in mist. */
function meltBelow(img, rows) {
  for (let y = img.height - rows; y < img.height; y++) { const k = (img.height - 1 - y) / rows; for (let x = 0; x < img.width; x++) img.data[(y * img.width + x) * 4 + 3] *= k * k * (3 - 2 * k); }
  return img;
}
/** Light painted on black: its brightness becomes its opacity, and its colour is what it would be at full strength. */
function glowing(img) {
  const d = img.data;
  for (let o = 0; o < d.length; o += 4) {
    const m = Math.max(d[o], d[o + 1], d[o + 2]), a = Math.max(0, (m - 6) / 249);
    if (m > 0) { d[o] = d[o] * 255 / m; d[o + 1] = d[o + 1] * 255 / m; d[o + 2] = d[o + 2] * 255 / m; }
    d[o + 3] = Math.round(255 * a);
  }
  return img;
}
/** Lets the edges melt away: the lowest rows are [meltBelow]'s, these are the highest and the two ends. */
function meltEdges(img, top, sides) {
  const ease = (k) => (k >= 1 ? 1 : k <= 0 ? 0 : k * k * (3 - 2 * k)), w = img.width;
  for (let y = 0; y < img.height; y++) for (let x = 0; x < w; x++) {
    const k = (top ? ease(y / top) : 1) * (sides ? ease(x / sides) * ease((w - 1 - x) / sides) : 1);
    if (k < 1) img.data[(y * w + x) * 4 + 3] *= k;
  }
  return img;
}

const names = process.argv.slice(2);
for (const name of names.length ? names : fs.readdirSync(path.join(ART, 'skies')).filter((f) => f.endsWith('.sky')).map((f) => f.slice(0, -4))) {
  const lines = fs.readFileSync(path.join(ART, 'skies', `${name}.sky`), 'utf8').split('\n').map((l) => l.replace(/#.*/, '').trim());
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'sky-')), made = [];
  const pack = (src, piece, q) => { const dst = path.join(GAME, `${name}_${piece}.webp`); execFileSync('cwebp', ['-quiet', '-m', '6', '-sharp_yuv', '-q', String(q), '-alpha_q', '90', src, '-o', dst]); made.push(dst); return fs.statSync(dst).size; };
  const sheets = {}; let total = 0, memory = 0;
  const say = (piece, img, bytes) => { total += bytes; memory += img.width * img.height * 4; console.log(`  ${name}_${piece} ${img.width}x${img.height} ${Math.round(bytes / 1000)} KB`); };
  for (const line of lines) {
    const w = line.split(/\s+/); if (w[0] !== 'air' && w[0] !== 'cut') continue;
    const opt = Object.fromEntries(w.slice(2).filter((s) => !/^[\d.]+$/.test(s)).map((s) => (s.includes('=') ? [s.split('=')[0], s.split('=')[1]] : [s, true])));
    // (at 88 the smooth parts of a sky came out in faint squares, which show on a wide screen)
    if (w[0] === 'air') { const src = path.join(ART, 'raw', `${w[1]}.png`), img = readPng(src); say('air', img, pack(src, 'air', opt.q ?? 95)); small(name, img, temp); continue; }
    const [, piece, sheet, x, y, cw, ch] = w;
    sheets[sheet] ??= readPng(path.join(ART, 'raw', `${sheet}.png`));
    let img = crop(sheets[sheet], +x, +y, +cw, +ch);
    img = opt.glow ? glowing(img) : cutScenery(img, !!opt.leaves, opt.key === 'green');
    if (opt.melt) meltBelow(img, +opt.melt);
    if (opt.melttop || opt.sides) meltEdges(img, +(opt.melttop ?? 0), +(opt.sides ?? 0));
    if (opt.max && img.width > +opt.max) img = resize(img, +opt.max, Math.round(img.height * +opt.max / img.width));
    const file = path.join(temp, `${piece}.png`); writePng(file, img);
    say(piece, img, pack(file, piece, opt.q ?? 90));
  }
  // the game's copy of the file has only what the game reads
  fs.writeFileSync(path.join(GAME, `${name}.sky`), lines.filter((l) => l && !/^(cut|air)\b/.test(l)).join('\n') + '\n');
  for (const f of fs.readdirSync(GAME)) if (f.startsWith(`${name}_`) && f.endsWith('.webp') && !made.includes(path.join(GAME, f))) fs.rmSync(path.join(GAME, f)); // (pieces that are not used any more)
  fs.rmSync(temp, { recursive: true, force: true });
  console.log(`${name}: ${Math.round(total / 1000)} KB, ${(memory / 1e6).toFixed(1)} MB of memory`);
}
