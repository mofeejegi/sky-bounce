// Cuts her body out of its paintings and packs it for the game: node art/her.mjs
// The paintings are art/raw/her_body.png, her_heads.png and her_front.png (see art/README.md). Three pictures come out of
// them, and a table of where each piece is on them for the game's code:
//   her.webp        her colours, painted in an even light from the front
//   her_form.webp   her form, for the game's own light, in the same places: which way each point faces across (red) and
//                   down (green), 0.5 being straight at us, and how near it is to her outline (blue)
//   her_dye.webp    her jacket and her scarf alone, in grey, to be drawn over her in the shop's colours
//   shared/.../render/HerSheet.kt
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { crop, flatten, readPng, writePng } from './tools/png.mjs';
import { cutScenery } from './tools/scenery.mjs';

const ART = path.dirname(fileURLToPath(import.meta.url));
const SHARED = path.join(ART, '..', 'shared', 'src', 'commonMain');
const GAME = path.join(SHARED, 'composeResources', 'drawable');
const REVIEW = path.join(ART, 'review');
/** Pixels of the packed pictures to a world unit, and how wide they are. */
const PX = 10, WIDE = 960, CELL = 16;

// Every piece: the painting and the box it is in there, how many units one pixel of that is, and its joint. A limb has a
// second joint: it is turned so that its bone runs straight down, and its form is that of a tube that goes on past both.
const PIECES = [];
const HEADS = [['calm', 0], ['joy', 383.3], ['worried', 766.5], ['grit', 1150]];
for (const [name, dx] of HEADS) PIECES.push({ name: `head_${name}`, sheet: 'her_heads', box: [18 + dx, 330, 336, 340], unit: 0.05, joint: [209 + dx, 643], flat: 0.8, detail: 0.5 });
PIECES.push(
  { name: 'head_front', sheet: 'her_front', box: [312, 82, 340, 372], unit: 0.0434, joint: [484, 432], flat: 0.8, detail: 0.5 },
  { name: 'torso', sheet: 'her_body', box: [326, 286, 300, 514], unit: 0.053, joint: [486, 654], flat: 0.9, detail: 1, lining: { from: 600, level: 741, soft: 10 }, cowl: 425 },
  { name: 'torso_front', sheet: 'her_front', box: [845, 22, 324, 494], unit: 0.0553, joint: [1009, 372], flat: 0.9, detail: 1, lining: { from: 318, level: 455, soft: 10 }, cowl: 150 },
  { name: 'upperarm', sheet: 'her_body', box: [645, 336, 150, 380], unit: 0.0438, joint: [719, 388], end: [726, 673], detail: 1, cloth: 2000 },
  { name: 'forearm', sheet: 'her_body', box: [866, 316, 140, 476], unit: 0.0398, joint: [928, 357], end: [928, 631], detail: 1, cloth: 545, split: { name: 'hand', r: 33, cuff: 604 } },
  { name: 'thigh', sheet: 'her_body', box: [1060, 304, 206, 476], unit: 0.048, joint: [1164, 360], end: [1163, 725], detail: 1, shade: [5.5, 10.5, 0.6] },
  { name: 'shin', sheet: 'her_body', box: [1318, 262, 184, 568], unit: 0.0525, joint: [1414, 321], end: [1398, 680], detail: 1, split: { name: 'foot', r: 39, heel: 0 } },
  { name: 'hand_open', sheet: 'her_front', box: [58, 596, 306, 362], unit: 0.0245, joint: [204, 658], hand: 51, detail: 0.6 },
  { name: 'hand_fist', sheet: 'her_front', box: [456, 598, 218, 284], unit: 0.0245, joint: [554, 660], hand: 53, detail: 0.6 },
  { name: 'palm', sheet: 'her_front', box: [800, 594, 268, 366], unit: 0.0245, joint: [919, 658], hand: 51, detail: 0.6 },
  { name: 'palm_open', sheet: 'her_front', box: [1144, 594, 336, 384], unit: 0.0245, joint: [1296, 658], hand: 53, detail: 0.6 },
);

// Colours that came out a little different on another sheet: skin, and the cream of her trim.
const PALE_HAND = { of: () => true, by: [0.985, 0.95, 0.80] }, WARM_HAND = { of: (h, s, v) => v > 0.5 && h > 15 && h < 36 && s > 0.35, by: [1.02, 1.03, 1.12] };
const PINK_CREAM = { of: (h, s, v) => v > 0.55 && h < 45 && s < 0.42, by: [0.95, 1.0, 0.95] };
for (const p of PIECES) if (p.hand) p.tone = PALE_HAND; else if (p.name === 'torso_front') p.tone = PINK_CREAM; else if (p.name === 'forearm') p.tone = WARM_HAND;

const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x));
const ease = (a, b, x) => { const k = clamp((x - a) / (b - a)); return k * k * (3 - 2 * k); };

/** Thin curls have no clean paint near them to take their colour from: what is wine-red near the outline of a head is brown hair with some of the background in it. */
function browned(img) {
  const { width: w, height: h, data: d } = img, R = 15;
  const open = new Uint8Array(w * h); for (let i = 0; i < w * h; i++) open[i] = d[i * 4 + 3] < 90 ? 1 : 0;
  const run = (src, dx, dy) => { const out = new Uint8Array(w * h); for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) for (let i = -R; i <= R; i++) { const X = x + i * dx, Y = y + i * dy; if (X < 0 || Y < 0 || X >= w || Y >= h || src[Y * w + X]) { out[y * w + x] = 1; break; } } return out; };
  const near = run(run(open, 1, 0), 0, 1);
  for (let i = 0, o = 0; i < w * h; i++, o += 4) {
    if (!near[i] || !d[o + 3]) continue;
    const [hue, , v] = hsv(d[o], d[o + 1], d[o + 2]); if (v > 0.74 || (hue > 19 && hue < 300)) continue;
    const k = hue >= 300 || hue < 12 ? 1 : (19 - hue) / 7, l = d[o] * 0.45 + d[o + 1] * 0.55;
    for (const [c, m] of [[0, 1.33], [1, 0.78], [2, 0.44]]) d[o + c] = d[o + c] * (1 - k) + l * m * k;
  }
  return img;
}

/** The piece at the game's scale, its bone straight down: colours, with their opacity multiplied in while they are averaged. */
function lay(img, p) {
  const [bx, by] = p.box.map(Math.round), k = p.unit * PX, turn = p.end ? Math.atan2(-(p.end[0] - p.joint[0]), p.end[1] - p.joint[1]) : 0;
  const c = Math.cos(turn), s = Math.sin(turn);
  // (a cell starts on a whole [CELL] of pixels, and so does its joint, so that the smaller copies of the picture line up)
  const left = Math.ceil((p.joint[0] - bx) * k / CELL + 0.5) * CELL, top = Math.ceil((p.joint[1] - by) * k / CELL + 0.5) * CELL;
  const w = Math.ceil((left + (bx + p.box[2] - p.joint[0]) * k + 6) / CELL) * CELL, h = Math.ceil((top + (by + p.box[3] - p.joint[1]) * k + 6) / CELL) * CELL;
  const out = { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) }, N = 4;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    let r = 0, g = 0, b = 0, a = 0;
    for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) {
      const ux = (x + (i + 0.5) / N - left) / k, uy = (y + (j + 0.5) / N - top) / k;
      const sx = p.joint[0] - bx + ux * c - uy * s - 0.5, sy = p.joint[1] - by + ux * s + uy * c - 0.5;
      const x0 = Math.floor(sx), y0 = Math.floor(sy), fx = sx - x0, fy = sy - y0;
      for (const [qx, qy, kk] of [[x0, y0, (1 - fx) * (1 - fy)], [x0 + 1, y0, fx * (1 - fy)], [x0, y0 + 1, (1 - fx) * fy], [x0 + 1, y0 + 1, fx * fy]]) {
        if (qx < 0 || qy < 0 || qx >= img.width || qy >= img.height) continue;
        const o = (qy * img.width + qx) * 4, m = kk * img.data[o + 3];
        r += img.data[o] * m; g += img.data[o + 1] * m; b += img.data[o + 2] * m; a += m;
      }
    }
    const o = (y * w + x) * 4;
    if (a > 0) { out.data[o] = r / a; out.data[o + 1] = g / a; out.data[o + 2] = b / a; out.data[o + 3] = a / (N * N); }
  }
  return { img: out, jx: left, jy: top, end: p.end ? top + Math.hypot(p.end[0] - p.joint[0], p.end[1] - p.joint[1]) * k : 0 };
}

const blurred = (v, w, h, s) => {
  const r = Math.ceil(s * 2.5), g = Array.from({ length: 2 * r + 1 }, (_, i) => Math.exp(-((i - r) ** 2) / (2 * s * s)));
  const pass = (src, dx, dy) => { const out = new Float32Array(w * h);
    for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { let t = 0, n = 0; for (let i = -r; i <= r; i++) { const X = clamp(x + i * dx, 0, w - 1), Y = clamp(y + i * dy, 0, h - 1); t += src[Y * w + X] * g[i + r]; n += g[i + r]; } out[y * w + x] = t / n; }
    return out; };
  return pass(pass(v, 1, 0), 0, 1);
};

/**
 * The form of a piece, worked out from its outline: a skin blown up inside it (the height whose curve is the same everywhere,
 * which makes a tube of a strip and a ball of a disc), with the folds the painter gave it, the light ones standing out.
 * Returns which way each point faces and how near the outline it is (1 on it).
 */
function form(img, p, jy, end) {
  const { width: w } = img, AWAY = p.end ? 60 : 1, H = img.height + 2 * AWAY;
  const solid = new Uint8Array(w * H);
  for (let y = 0; y < H; y++) {
    let from = y - AWAY;
    if (p.end) from = clamp(from, jy, Math.min(end, img.height - 1)); // (past its joints a limb goes on as the next one)
    if (p.split) from = clamp(y - AWAY, jy, img.height - 1);
    if (p.hand) from = Math.max(from, jy);
    if (from < 0 || from >= img.height) continue;
    for (let x = 0; x < w; x++) solid[y * w + x] = img.data[(Math.round(from) * w + x) * 4 + 3] > 110 ? 1 : 0;
  }
  const v = new Float32Array(w * H);
  for (let round = 0; round < 900; round++) for (let odd = 0; odd < 2; odd++) for (let y = 0; y < H; y++) for (let x = 1 + ((y + odd) & 1); x < w - 1; x += 2) {
    const i = y * w + x; if (!solid[i]) continue;
    const up = y > 0 ? v[i - w] : v[i], down = y < H - 1 ? v[i + w] : v[i];
    v[i] += 1.9 * ((v[i - 1] + v[i + 1] + up + down + 1) / 4 - v[i]);
  }
  // how far each point is from the outline
  const far = new Float32Array(w * H).fill(1e6);
  for (let i = 0; i < w * H; i++) if (!solid[i]) far[i] = 0;
  const near = (i, j, d) => { if (far[j] + d < far[i]) far[i] = far[j] + d; };
  for (let y = 0; y < H; y++) for (let x = 1; x < w - 1; x++) { const i = y * w + x; near(i, i - 1, 1); if (y) { near(i, i - w, 1); near(i, i - w - 1, 1.414); near(i, i - w + 1, 1.414); } }
  for (let y = H - 1; y >= 0; y--) for (let x = w - 2; x > 0; x--) { const i = y * w + x; near(i, i + 1, 1); if (y < H - 1) { near(i, i + w, 1); near(i, i + w + 1, 1.414); near(i, i + w - 1, 1.414); } }
  const h = img.height, light = new Float32Array(w * h);
  let mean = 0, n = 0;
  for (let i = 0; i < w * h; i++) if (img.data[i * 4 + 3] > 200) { mean += img.data[i * 4] * 0.3 + img.data[i * 4 + 1] * 0.6 + img.data[i * 4 + 2] * 0.1; n++; }
  mean /= n;
  for (let i = 0; i < w * h; i++) { const a = img.data[i * 4 + 3] / 255; light[i] = ((img.data[i * 4] * 0.3 + img.data[i * 4 + 1] * 0.6 + img.data[i * 4 + 2] * 0.1) * a + mean * (1 - a)) / 255; }
  const fine = blurred(light, w, h, 1.6), broad = blurred(light, w, h, 7);
  const fold = new Float32Array(w * h); for (let i = 0; i < w * h; i++) fold[i] = clamp(fine[i] - broad[i], -0.12, 0.12);
  const nx = new Float32Array(w * h), ny = new Float32Array(w * h), edge = new Float32Array(w * h), flat = p.flat ?? 1;
  for (let y = 0; y < h; y++) for (let x = 1; x < w - 1; x++) {
    const o = y * w + x, i = (y + AWAY) * w + x; if (!solid[i] && img.data[o * 4 + 3] === 0) continue;
    const gx = (v[i + 1] - v[i - 1]) / 2, gy = ((v[i + w] ?? v[i]) - (v[i - w] ?? v[i])) / 2, z = Math.sqrt(2 * Math.max(v[i], 0.05));
    let a = -gx * flat, b = -gy * flat, c = z; let l = Math.hypot(a, b, c) || 1; a /= l; b /= l; c /= l;
    const up = Math.max(0, y - 1), dn = Math.min(h - 1, y + 1);
    a -= (fold[o + 1] - fold[o - 1]) * 9 * p.detail; b -= (fold[dn * w + x] - fold[up * w + x]) * 9 * p.detail;
    l = Math.hypot(a, b, c); nx[o] = a / l; ny[o] = b / l;
    edge[o] = clamp(1 - (far[i] - 0.5) / (p.hand ? 6 : 11));
  }
  return { nx: blurred(nx, w, h, 0.7), ny: blurred(ny, w, h, 0.7), edge };
}

function hsv(r, g, b) {
  const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn; let h = 0;
  if (d) { h = mx === r ? ((g - b) / d) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h *= 60; if (h < 0) h += 360; }
  return [h, mx ? d / mx : 0, mx / 255];
}
const ramp = (a, b, x) => clamp((x - a) / (b - a));
/** How much of a pixel is the green of her jacket, and how much the orange of her scarf (the belt is orange too, and lower down). */
const isJacket = (h, s, v) => ramp(66, 80, h) * ramp(215, 200, h) * ramp(0.07, 0.13, s);
const isScarf = (h, s, v) => ramp(12, 18, h) * ramp(66, 58, h) * ramp(0.4, 0.5, s) * ramp(0.12, 0.2, v);

// ---- cutting ----
const sheets = {}, cells = [];
for (const p of PIECES) {
  sheets[p.sheet] ??= readPng(path.join(ART, 'raw', `${p.sheet}.png`));
  const img = cutScenery(crop(sheets[p.sheet], ...p.box.map(Math.round)));
  if (p.name.startsWith('head')) browned(img);
  const { img: piece, jx, jy, end } = lay(img, p), k = p.unit * PX, { width: w, height: h } = piece;
  const f = form(piece, p, jy, end), dye = { v: new Float32Array(w * h), jacket: new Float32Array(w * h), scarf: new Float32Array(w * h) };
  if (/torso|arm/.test(p.name)) {
    const tops = { jacket: [], scarf: [] };
    for (let i = 0; i < w * h; i++) {
      const o = i * 4; if (piece.data[o + 3] < 8) continue;
      const [hue, s, v] = hsv(piece.data[o], piece.data[o + 1], piece.data[o + 2]); dye.v[i] = v;
      dye.jacket[i] = p.cloth && Math.floor(i / w) < jy + (p.cloth - p.joint[1]) * k ? 1 : isJacket(hue, s, v); if (p.cowl && Math.floor(i / w) < jy + (p.cowl - p.joint[1]) * k) dye.scarf[i] = isScarf(hue, s, v);
      for (const c of ['jacket', 'scarf']) if (dye[c][i] > 0.9) tops[c].push(v);
    }
    const mid = Object.fromEntries(Object.entries(tops).map(([c, t]) => [c, t.sort((a, b) => a - b)[Math.floor(t.length * 0.6)] ?? 1]));
    for (let i = 0; i < w * h; i++) dye.v[i] = clamp(dye.v[i] / (dye.scarf[i] > dye.jacket[i] ? mid.scarf : mid.jacket) * 0.93);
  }
  if (p.tone) for (let i = 0; i < w * h; i++) { const [hue, sat, v] = hsv(...piece.data.subarray(i * 4, i * 4 + 3)); if (p.tone.of(hue, sat, v)) for (let c = 0; c < 3; c++) piece.data[i * 4 + c] *= p.tone.by[c]; }
  if (p.shade) for (let y = 0; y < h; y++) { // (under the hem of her jacket)
    const [a, b, dark] = p.shade, m = dark + (1 - dark) * ease(a, b, (y - jy) / PX);
    for (let x = 0; x < w; x++) for (let c = 0; c < 3; c++) piece.data[(y * w + x) * 4 + c] *= m;
  }
  const cell = (name, alpha, extra = {}) => cells.push({ name, w, h, jx, jy, piece, f, dye, alpha, ...extra });
  const whole = (i) => piece.data[i * 4 + 3];
  if (p.split) {
    // two pieces, both with a full disc round the joint, so that however far they bend there is no gap
    const r = p.split.r * k, cy = end, cx = jx;
    const disc = (x, y) => clamp(r + 0.5 - Math.hypot(x + 0.5 - cx, y + 0.5 - cy));
    // (a forearm ends with its cuff: the wrist under it is the hand's)
    const skin = (i) => { const [hue, sat, v] = hsv(...piece.data.subarray(i * 4, i * 4 + 3)); return ramp(0.36, 0.46, sat) * ramp(40, 34, hue); };
    cell(p.name, (x, y, i) => whole(i) * (y + 0.5 > cy ? disc(x, y) : 1) * (p.split.cuff && y > jy + (p.split.cuff - p.joint[1]) * k ? 1 - skin(i) : 1));
    cell(p.split.name, (x, y, i) => whole(i) * (y + 0.5 < cy ? disc(x, y) : 1), { jy: Math.round(cy), end: 0 });
  } else if (p.hand) {
    const r = p.hand * k, disc = (x, y) => clamp(r + 0.5 - Math.hypot(x + 0.5 - jx, y + 0.5 - jy));
    cell(p.name, (x, y, i) => whole(i) * (y + 0.5 < jy ? clamp(disc(x, y) + clamp((y - jy + 1.35 * PX) / 2)) : 1));
  } else if (p.lining) {
    // her legs go up into the jacket: its cloth is drawn over them, and what shows of its inside where it falls open behind them
    const row = (y) => jy + (y - p.joint[1]) * k, from = Math.round(row(p.lining.from)), hem = new Float32Array(w).fill(-1);
    const cream = (x, y) => { const o = (y * w + x) * 4; return piece.data[o + 3] > 180 && piece.data[o] > 190 && piece.data[o + 1] > 150; };
    for (let x = 0; x < w; x++) for (let y = h - 3; y > from; y--) if (cream(x, y) && cream(x, y - 1) && cream(x, y - 3)) { hem[x] = y; break; }
    for (let x = 1; x < w; x++) if (hem[x] < 0) hem[x] = hem[x - 1];
    for (let x = w - 2; x >= 0; x--) if (hem[x] < 0) hem[x] = hem[x + 1];
    // (one smooth line, but for where the jacket falls open)
    const line = hem.map((_, x) => { const t = []; for (let i = -4; i <= 4; i++) { const v = hem[clamp(x + i, 0, w - 1)]; if (Math.abs(v - hem[x]) < 7) t.push(v); } return t.reduce((a, b) => a + b, 0) / t.length; });
    hem.set(line);
    const below = (x, y) => clamp((y + 0.5 - hem[x]) / 1.6);
    cell(p.name, (x, y, i) => whole(i) * (1 - below(x, y)));
    cell(`${p.name}_inside`, (x, y, i) => (y < from ? 0 : whole(i) * clamp((y - hem[x] + 6) / 2) * clamp((row(p.lining.level) - y) / p.lining.soft)));
  } else cell(p.name, (x, y, i) => whole(i));
}

// ---- packing ----
/** Puts [list] on a sheet: each trimmed to what is in it, to whole [CELL]s, with one more all round (so that no smaller copy mixes two pieces). Returns how high the sheet is. */
function pack(list) {
  for (const c of list) {
    let x0 = c.w, y0 = c.h, x1 = 0, y1 = 0;
    for (let y = 0; y < c.h; y++) for (let x = 0; x < c.w; x++) if (c.alpha(x, y, y * c.w + x) > 3) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y); }
    c.x0 = Math.floor(x0 / CELL) * CELL; c.y0 = Math.floor(y0 / CELL) * CELL;
    c.cw = Math.ceil((x1 + 1 - c.x0) / CELL) * CELL; c.ch = Math.ceil((y1 + 1 - c.y0) / CELL) * CELL;
  }
  let x = CELL, y = CELL, tall = 0;
  for (const c of [...list].sort((a, b) => b.ch - a.ch)) {
    if (x + c.cw + CELL > WIDE) { x = CELL; y += tall + CELL; tall = 0; }
    c.x = x; c.y = y; x += c.cw + CELL; tall = Math.max(tall, c.ch);
  }
  return y + tall + CELL;
}
/** The sheet itself: [colour] gives a point's three values (0 to 255), [i] being its place in the piece. */
function sheetOf(list, high, colour) {
  const out = { width: WIDE, height: high, data: new Uint8ClampedArray(WIDE * high * 4) };
  for (const c of list) for (let j = 0; j < c.ch; j++) for (let i = 0; i < c.cw; i++) {
    const sx = c.x0 + i, sy = c.y0 + j; if (sx >= c.w || sy >= c.h) continue;
    const s = sy * c.w + sx, o = ((c.y + j) * WIDE + c.x + i) * 4, a = c.alpha(sx, sy, s); if (a <= 0) continue;
    const v = colour(c, s); for (let k = 0; k < 3; k++) out.data[o + k] = v[k];
    out.data[o + 3] = Math.round(a);
  }
  return out;
}
const HIGH = pack(cells);
const colours = sheetOf(cells, HIGH, (c, s) => c.piece.data.subarray(s * 4, s * 4 + 3));
const forms = sheetOf(cells, HIGH, (c, s) => [127.5 + 127.5 * c.f.nx[s], 127.5 + 127.5 * c.f.ny[s], 255 * c.f.edge[s]]);
const dyed = cells.filter((c) => /^(torso|torso_front|upperarm|forearm)$/.test(c.name)).flatMap((c) => ['jacket', 'scarf'].filter((k) => c.dye[k].some((m) => m > 0.5))
  .map((k) => ({ ...c, name: `${c.name}_${k}`, alpha: (x, y, i) => c.alpha(x, y, i) * c.dye[k][i] })));
const dyes = sheetOf(dyed, pack(dyed), (c, s) => { const v = 255 * c.dye.v[s]; return [v, v, v]; });
fs.mkdirSync(REVIEW, { recursive: true });
const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'her-'));
for (const [name, img, how] of [['her', colours, ['-q', '94', '-alpha_q', '100', '-sharp_yuv']], ['her_form', forms, ['-q', '96', '-alpha_q', '100', '-sharp_yuv']], ['her_dye', dyes, ['-q', '92', '-alpha_q', '100']]]) {
  const src = path.join(temp, `${name}.png`), dst = path.join(GAME, `${name}.webp`);
  writePng(src, img); execFileSync('cwebp', ['-quiet', '-m', '6', ...how, src, '-o', dst]);
  writePng(path.join(REVIEW, `${name}.png`), flatten(img, [104, 124, 122]));
  console.log(`${name}.webp ${img.width}x${img.height} ${Math.round(fs.statSync(dst).size / 1000)} KB`);
}
fs.rmSync(temp, { recursive: true, force: true });
const label = (n) => n.toUpperCase();
fs.writeFileSync(path.join(SHARED, 'kotlin', 'app', 'skybounce', 'render', 'HerSheet.kt'), `package app.skybounce.render

// Made by art/her.mjs: do not change by hand.

/** Where a piece of her is on her sheets: its left and top, how wide and high, and its joint in it, in pixels of a sheet as painted. */
internal class HerPiece(val x: Int, val y: Int, val w: Int, val h: Int, val jointX: Float, val jointY: Float)

internal object HerSheet {
    /** Pixels to a world unit, and how wide the sheets are. */
    const val PX = ${PX}f
    const val WIDTH = ${WIDE}
${[...cells, ...dyed].map((c) => `    val ${label(c.name)} = HerPiece(${c.x}, ${c.y}, ${c.cw}, ${c.ch}, ${c.jx - c.x0}f, ${c.jy - c.y0}f)`).join('\n')}
}
`);
console.log(cells.map((c) => `  ${c.name} ${c.cw}x${c.ch}`).join('\n'));
