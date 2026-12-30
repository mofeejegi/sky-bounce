// Cuts the raw generated sheets in art/raw into game-ready sprites.
// Usage: node art/build.mjs            (after art/generate.sh, or after replacing a raw sheet by hand)
// Output: shared/src/commonMain/composeResources/drawable/*.webp and review sheets in art/review/.
// The sprites are cut as PNGs into art/cut/ (not in git) and packed as WebP from there, which needs
// cwebp (brew install webp): the web version downloads every picture before it starts, and WebP is a
// quarter of the size.
//
// Every sprite is cut so its anchor is the centre of the image (see GameArt.kt):
//   poses    - a square around the character's body centre (set per pose in POSES below)
//   beds     - trimmed to the rim width, vertically symmetric about the mat surface line
//   pickups  - square around the orb; clouds - trimmed
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import { execFile, execFileSync } from 'node:child_process';
import { promisify } from 'node:util';
import { fileURLToPath } from 'node:url';
import { readPng, writePng, keyMagenta, crop, bounds, findRuns, largestShapes, resize, flatten } from './tools/png.mjs';
import { putHandsRight } from './tools/hands.mjs';
import { cutScenery } from './tools/scenery.mjs';

const ART = path.dirname(fileURLToPath(import.meta.url));
const RAW = path.join(ART, 'raw');
const OUT = path.join(ART, 'cut');
const GAME = path.join(ART, '..', 'shared', 'src', 'commonMain', 'composeResources', 'drawable');
const REVIEW = path.join(ART, 'review');
fs.mkdirSync(OUT, { recursive: true });
fs.mkdirSync(REVIEW, { recursive: true });

const only = process.argv.slice(2);
const want = (name) => !only.length || only.includes(name);
const have = (name) => fs.existsSync(path.join(RAW, `${name}.png`));

/** Clears everything outside [x0, x1) x [y0, y1) so neighbouring sprites cannot leak into a cut. */
function isolate(img, x0, x1, y0 = 0, y1 = img.height) {
  const out = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
    if (x < x0 || x >= x1 || y < y0 || y >= y1) out.data[(y * img.width + x) * 4 + 3] = 0;
  }
  return out;
}

function save(name, img, review = [70, 110, 120]) {
  writePng(path.join(OUT, `${name}.png`), img);
  writePng(path.join(REVIEW, `${name}.png`), flatten(img, review));
  console.log(`  ${name}.png ${img.width}x${img.height}`);
}

// ---- Character poses --------------------------------------------------------------
// Left to right in the sheet. `anchor` is the body centre in sheet pixels; `box` is the square cut size.
// STANDING_PX is the character's head-to-toe height in the sheet, used by the renderer's size constant.
// The body sheets are the original pose sheets (character*.png) with the loose scarf tails painted
// out: the tails are simulated and drawn by the game instead. Poses kept their positions, so the
// anchors below were measured on the originals.
// Both sheets share one scale (the character is ~520 px head-to-toe), so every pose uses the same box.
const POSES = {
  box: 760, out: 448,
  sheets: {
    body1: [
      { name: 'pose_launch', anchor: [200, 440] },
      { name: 'pose_float', anchor: [568, 440] },
      { name: 'pose_fall', anchor: [905, 520] },
      { name: 'pose_land', anchor: [1340, 640] },
    ],
    body2: [
      { name: 'pose_pushoff', anchor: [200, 510] },
      { name: 'pose_rise', anchor: [585, 440] },
      { name: 'pose_tip', anchor: [935, 470] },
      { name: 'pose_reach', anchor: [1325, 455] },
    ],
    body3: [ // drawn ~10% larger than the other sheets, so cut a larger box
      { name: 'pose_extend', anchor: [262, 440], scale: 0.905 },
      { name: 'pose_settle', anchor: [588, 440], scale: 0.905 },
      { name: 'pose_ease', anchor: [952, 440], scale: 0.905 },
      { name: 'pose_weightless', anchor: [1345, 445], scale: 0.905 },
    ],
    body4: [
      { name: 'pose_drop', anchor: [240, 520] },
      { name: 'pose_pullout', anchor: [620, 500] },
      { name: 'pose_brace', anchor: [985, 500] },
      { name: 'pose_touchdown', anchor: [1360, 560] },
    ],
    body5: [ // turn-around frames: three-quarter and front views, rising and falling
      { name: 'pose_turn_q_rise', anchor: [238, 440] },
      { name: 'pose_turn_f_rise', anchor: [583, 440] },
      { name: 'pose_turn_q_fall', anchor: [930, 490] },
      { name: 'pose_turn_f_fall', anchor: [1328, 500] },
    ],
    body6: [
      { name: 'pose_sweep', anchor: [238, 445] },
      { name: 'pose_tilt', anchor: [545, 500] },
      { name: 'pose_straighten', anchor: [935, 505] },
      { name: 'pose_sink', anchor: [1320, 620] },
    ],
    body7: [ // take-off in-betweens, painted ~15% larger than the other sheets
      { name: 'pose_coil', anchor: [160, 565], scale: 0.85 },
      { name: 'pose_drive', anchor: [515, 490], scale: 0.85 },
      { name: 'pose_widev', anchor: [933, 433], scale: 0.85 },
      { name: 'pose_lower', anchor: [1330, 433], scale: 0.85 },
    ],
    body8: [ // fall in-betweens
      { name: 'pose_lean', anchor: [205, 465] },
      { name: 'pose_dive', anchor: [555, 500] },
      { name: 'pose_recover', anchor: [938, 495] },
      { name: 'pose_upright', anchor: [1343, 470] },
    ],
  },
};

for (const [sheetName, items] of Object.entries(POSES.sheets)) {
  if (!((want('character') || want(sheetName)) && have(sheetName))) continue;
  console.log(sheetName);
  const sheet = keyMagenta(readPng(path.join(RAW, `${sheetName}.png`)));
  // Poses are separated by connected shape, not by column, so overlapping scarves cannot leak across.
  const shapes = largestShapes(sheet, items.length);
  items.forEach((p, i) => {
    const one = { width: sheet.width, height: sheet.height, data: new Uint8ClampedArray(sheet.data) };
    for (let px = 0; px < shapes[i].mask.length; px++) if (!shapes[i].mask[px]) one.data[px * 4 + 3] = 0;
    const x0 = shapes[i].x, x1 = shapes[i].x + shapes[i].w;
    const box = Math.round(POSES.box / (p.scale ?? 1));
    const half = box / 2;
    const cut = crop(one, Math.round(p.anchor[0] - half), Math.round(p.anchor[1] - half), box, box);
    const b = bounds(cut);
    if (!b || b.x === 0 || b.y === 0 || b.x + b.w === box || b.y + b.h === box) console.warn(`  ! ${p.name} touches the cut edge (run ${x0}-${x1})`);
    save(p.name, resize(cut, POSES.out, POSES.out));
  });
}

// ---- Character parts for the jointed rig ---------------------------------------------
// One row, left to right. Each piece is trimmed and scaled to `h` pixels tall; the rig positions and
// sizes them by bone length (see Rig.kt and drawRig in Renderer.kt), so only their shapes matter here.
const PARTS = [
  { name: 'part_head', h: 220 }, { name: 'part_torso', h: 320 }, { name: 'part_upperarm', h: 200 },
  { name: 'part_forearm', h: 240 }, { name: 'part_thigh', h: 220 }, { name: 'part_shin', h: 280 },
];
// The forearm and the lower leg are painted in one piece with the hand and the boot. Each is cut in two at
// the wrist or the ankle, so that hands and feet can move: (x, y) is the joint and r half the limb's
// thickness there, in pixels of the finished piece. Both halves keep a full disc round the joint, so
// however far they are bent there is no gap: the paint there is one plain colour. The back of the heel
// begins a little above the ankle: what sticks out beside the disc in the last (heel) rows goes with the boot.
const JOINTS = {
  part_forearm: { lower: 'part_hand', x: 23.5, y: 160, r: 12.5 },
  part_shin: { lower: 'part_foot', x: 36, y: 208, r: 16, heel: 7 },
};
function splitAtJoint(img, { x: cx, y: cy, r, heel = 0 }) {
  const upper = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  const lower = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
    const disc = Math.min(1, Math.max(0, r + 0.5 - Math.hypot(x + 0.5 - cx, y + 0.5 - cy)));
    const o = (y * img.width + x) * 4 + 3;
    const beside = y + 0.5 > cy - heel && cx - (x + 0.5) > r;
    if (y + 0.5 > cy || beside) upper.data[o] *= disc; else lower.data[o] *= disc;
  }
  const top = Math.round(cy - r - 1);
  return [upper, crop(lower, 0, top, img.width, img.height - top)];
}
// Her jacket is painted as an empty bell, seen from a little below: the cloth with its cream hem, and past the
// hem the dark inside of its back. Her legs go up into it, so the two are cut apart: the cloth is drawn over her
// legs and the inside behind them. Of the inside only what shows where the jacket falls open in front is kept;
// the rest would be a view up into the jacket, and everything else in the game is seen from above.
// `open` is how far up the jacket falls open, `level` where the inside is cut off, and `lowest` how far down the
// hem goes (at the sides it was painted curling round to the back), in pixels of the finished piece.
const LINING = { open: 200, level: 280, soft: 5, lowest: 287 };
function splitLining(img) {
  const { width: w, height: h } = img;
  const cloth = { width: w, height: h, data: new Uint8ClampedArray(img.data) };
  const inside = { width: w, height: h, data: new Uint8ClampedArray(img.data) };
  const cream = (x, y) => { const o = (y * w + x) * 4; return img.data[o + 3] > 200 && img.data[o] > 184 && img.data[o + 1] > 130; };
  for (let x = 0; x < w; x++) {
    // up from the bottom to the hem: the first cream that is more than a glint
    let hem = h - 1;
    while (hem > LINING.open && !(cream(x, hem) && cream(x, hem - 2) && cream(x, hem - 4))) hem--;
    hem = Math.min(hem, LINING.lowest);
    for (let y = LINING.open; y < h; y++) {
      const o = (y * w + x) * 4 + 3;
      if (y > hem) cloth.data[o] *= Math.max(0, 1 - (y - hem) / 3); // (with a trace of the dark line under the hem)
      inside.data[o] *= y < hem - 6 ? 0 : Math.min(1, Math.max(0, (LINING.level - y) / LINING.soft));
    }
  }
  inside.data.fill(0, 0, LINING.open * w * 4);
  return [cloth, inside];
}
function saveTorso(name, img) {
  const [cloth, inside] = splitLining(img);
  save(name, cloth);
  save(`${name}_inside`, inside);
}
if (want('parts') && have('parts_a')) {
  console.log('parts');
  const sheet = keyMagenta(readPng(path.join(RAW, 'parts_a.png')));
  const shapes = largestShapes(sheet, PARTS.length);
  PARTS.forEach((part, i) => {
    const sh = shapes[i];
    const one = { width: sheet.width, height: sheet.height, data: new Uint8ClampedArray(sheet.data) };
    for (let px = 0; px < sh.mask.length; px++) if (!sh.mask[px]) one.data[px * 4 + 3] = 0;
    const cut = crop(one, sh.x - 2, sh.y - 2, sh.w + 4, sh.h + 4);
    const scale = part.h / cut.height;
    const piece = resize(cut, Math.round(cut.width * scale), part.h);
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y})`);
    const joint = JOINTS[part.name];
    if (part.name === 'part_torso') { saveTorso(part.name, piece); return; }
    if (!joint) { save(part.name, piece); return; }
    const [upper, lower] = splitAtJoint(piece, joint);
    save(part.name, upper);
    save(joint.lower, lower);
    console.log(`    joint at (${(joint.x / piece.width).toFixed(3)}, ${(joint.y / piece.height).toFixed(3)}) of ${part.name}, (${(joint.x / lower.width).toFixed(3)}, ${((joint.r + 1) / lower.height).toFixed(3)}) of ${joint.lower}`);
  });
}

// Her head and torso seen from straight in front, for the middle of a turn: two pieces in a row.
const FRONT_EYES = { cx: [82, 142], half: 16.5, top: 117, bottom: 141, corner: 132, sag: 4.6 };
/**
 * The same head with its eyes closed, for the blink in a turn of the Dash's result card: the skin above and below each
 * eye is drawn together over it, and a lash line laid along its lower lid.
 */
function closeEyes(img) {
  const out = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  const { cx, half, top, bottom, corner, sag } = FRONT_EYES;
  const at = (x, y, c) => img.data[(y * img.width + x) * 4 + c];
  for (const mid of cx) for (let x = Math.ceil(mid - half); x <= mid + half; x++) {
    const across = (x - mid) / half;
    const edge = Math.min(1, (1 - Math.abs(across)) * 5); // (into the skin round it at the corners)
    const lash = corner + sag * (1 - across * across);
    const thick = 0.5 + 1.1 * (1 - across * across);
    for (let y = top; y <= bottom; y++) {
      const u = (y - top) / (bottom - top); const lid = y < lash ? 1 - 0.07 * (1 - Math.abs(across)) * Math.max(0, 1 - (lash - y) / 8) : 1;
      const line = Math.max(0, Math.min(1, thick + 0.5 - Math.abs(y - lash))) * 0.92;
      for (let c = 0; c < 3; c++) {
        const skin = (at(x, top - 2, c) * (1 - u) + at(x, bottom + 1, c) * u) * lid;
        const closed = skin * (1 - line) + [52, 31, 20][c] * line;
        const i = (y * img.width + x) * 4 + c;
        out.data[i] = img.data[i] * (1 - edge) + closed * edge;
      }
    }
  }
  return out;
}
const FRONT_PARTS = [{ name: 'part_head_front', h: 236 }, { name: 'part_torso_front', h: 320 }];
if (want('parts') && have('parts_front')) {
  const sheet = keyMagenta(readPng(path.join(RAW, 'parts_front.png')));
  largestShapes(sheet, FRONT_PARTS.length).forEach((sh, i) => {
    const one = { width: sheet.width, height: sheet.height, data: new Uint8ClampedArray(sheet.data) };
    for (let px = 0; px < sh.mask.length; px++) if (!sh.mask[px]) one.data[px * 4 + 3] = 0;
    const cut = crop(one, sh.x - 2, sh.y - 2, sh.w + 4, sh.h + 4);
    const piece = resize(cut, Math.round(cut.width * FRONT_PARTS[i].h / cut.height), FRONT_PARTS[i].h);
    if (FRONT_PARTS[i].name === 'part_torso_front') saveTorso(FRONT_PARTS[i].name, piece); else save(FRONT_PARTS[i].name, piece);
    if (FRONT_PARTS[i].name === 'part_head_front') save('oops_blink', closeEyes(piece));
  });
}

// ---- Facial expressions for the rig's head ------------------------------------------
// `head_calm` is one head; `heads` is a row of four more (joy, worried, determined, blink) of the same
// character. They were painted separately, so each of the four is scaled and shifted to sit exactly
// over the calm head (best overlap of their silhouettes): the game draws them on one pivot.
// All are cut on the same canvas: the calm head at HEADS.h pixels tall plus HEADS.pad all round.
// The game uses three of them, for brief reactions; her everyday head is still `part_head` from the
// parts sheet, because that is the head in the turn-around paintings. The calm and blink heads are
// written to art/review only (`use: false`).
const HEADS = { h: 240, pad: 14, search: 120, names: ['part_head_joy', 'part_head_worried', 'part_head_grit', 'part_head_blink'], unused: ['part_head_blink'],
  comic: ['oops_head_yell', 'oops_head_strain', 'oops_head_dazed', 'oops_head_uhoh', 'oops_head_wince', 'oops_head_fedup'] };
const headImgs = {};
const saveHead = (name, img) => {
  headImgs[name] = img;
  if (name === 'part_head_calm' || HEADS.unused.includes(name)) { writePng(path.join(REVIEW, `${name}.png`), flatten(img, [70, 110, 120])); console.log(`  ${name}.png (review only)`); }
  else save(name, img);
};
if (want('heads') && have('heads') && have('head_calm')) {
  console.log('heads');
  const cutShape = (sheet, sh) => {
    const one = { width: sheet.width, height: sheet.height, data: new Uint8ClampedArray(sheet.data) };
    for (let px = 0; px < sh.mask.length; px++) if (!sh.mask[px]) one.data[px * 4 + 3] = 0;
    return crop(one, sh.x, sh.y, sh.w, sh.h);
  };
  const maskOf = (img) => { const m = new Uint8Array(img.width * img.height); for (let i = 0; i < m.length; i++) m[i] = img.data[i * 4 + 3] > 127 ? 1 : 0; return { w: img.width, h: img.height, m }; };
  const place = (img, canvasW, canvasH, ox, oy) => {
    const out = { width: canvasW, height: canvasH, data: new Uint8ClampedArray(canvasW * canvasH * 4) };
    for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
      const tx = x + ox, ty = y + oy;
      if (tx < 0 || ty < 0 || tx >= canvasW || ty >= canvasH) continue;
      out.data.set(img.data.subarray((y * img.width + x) * 4, (y * img.width + x) * 4 + 4), (ty * canvasW + tx) * 4);
    }
    return out;
  };

  const calmSheet = keyMagenta(readPng(path.join(RAW, 'head_calm.png')));
  const calmCut = cutShape(calmSheet, largestShapes(calmSheet, 1)[0]);
  const calmW = Math.round(calmCut.width * HEADS.h / calmCut.height);
  const canvasW = calmW + HEADS.pad * 2, canvasH = HEADS.h + HEADS.pad * 2;
  const calm = place(resize(calmCut, calmW, HEADS.h), canvasW, canvasH, HEADS.pad, HEADS.pad);
  saveHead('part_head_calm', calm);
  // where the neck meets the body: the lowest skin of the calm head (the rig's pivot, see drawRig)
  let nx = 0, nn = 0, ny = 0;
  for (let y = canvasH - 1; y >= 0 && nn < 400; y--) for (let x = 0; x < canvasW; x++) {
    const o = (y * canvasW + x) * 4;
    const [r, g, b, a] = calm.data.subarray(o, o + 4);
    if (a > 200 && r > 190 && g > 120 && g < 215 && b < 170 && r - b > 60 && g - b > 20) { nx += x; nn++; ny = Math.max(ny, y); }
  }
  console.log(`    neck at (${(nx / nn / canvasW).toFixed(3)}, ${(ny / canvasH).toFixed(3)}) of the image; canvas ${canvasW}x${canvasH}`);

  // overlap search at low resolution
  const k = HEADS.search / HEADS.h;
  const refSmall = maskOf(resize(calmCut, Math.round(calmW * k), HEADS.search));
  let refCount = 0; for (const v of refSmall.m) refCount += v;
  /** Cuts one head out of [sheet] onto the calm head's canvas, where the two overlap best. */
  const matchHead = (name, sheet, shape) => {
    const cut = cutShape(sheet, shape);
    let best = { iou: -1 };
    for (let sc = 0.8; sc <= 1.2001; sc += 0.02) {
      const h = Math.round(HEADS.search * sc), w = Math.round(cut.width * h / cut.height);
      const m = maskOf(resize(cut, w, h));
      let count = 0; for (const v of m.m) count += v;
      const cx = Math.round((refSmall.w - w) / 2), cy = Math.round((refSmall.h - h) / 2);
      for (let dy = -16; dy <= 16; dy++) for (let dx = -16; dx <= 16; dx++) {
        const ox = cx + dx, oy = cy + dy;
        let inter = 0;
        for (let y = Math.max(0, -oy); y < h && y + oy < refSmall.h; y++) {
          const row = y * w, ref = (y + oy) * refSmall.w + ox;
          for (let x = Math.max(0, -ox); x < w && x + ox < refSmall.w; x++) if (m.m[row + x] && refSmall.m[ref + x]) inter++;
        }
        const iou = inter / (refCount + count - inter);
        if (iou > best.iou) best = { iou, w, h, ox, oy };
      }
    }
    const big = resize(cut, Math.round(best.w / k), Math.round(best.h / k));
    saveHead(name, place(big, canvasW, canvasH, Math.round(best.ox / k) + HEADS.pad, Math.round(best.oy / k) + HEADS.pad));
    console.log(`    overlap ${(best.iou * 100).toFixed(1)}% at ${(best.h / HEADS.search).toFixed(2)}x the calm head's height`);
  };
  const sheet = keyMagenta(readPng(path.join(RAW, 'heads.png')));
  const shapes = largestShapes(sheet, HEADS.names.length);
  HEADS.names.forEach((name, i) => matchHead(name, sheet, shapes[i]));
  // the comic faces of the Dash's result card (oops_heads): two rows of three, on the same canvas and pivot
  if (have('oops_heads')) {
    const more = keyMagenta(readPng(path.join(RAW, 'oops_heads.png')));
    const found = largestShapes(more, HEADS.comic.length).sort((a, b) => Math.round((a.y - b.y) / 200) || a.x - b.x);
    HEADS.comic.forEach((name, i) => matchHead(name, more, found[i]));
  }
  // review: the heads in a row, and all of them laid over one another (they should read as one head)
  const names = ['part_head_calm', ...HEADS.names, ...HEADS.comic].filter((n) => headImgs[n]);
  const row = { width: canvasW * (names.length + 1), height: canvasH, data: new Uint8ClampedArray(canvasW * (names.length + 1) * canvasH * 4) };
  names.forEach((n, i) => {
    const img = headImgs[n];
    for (let y = 0; y < canvasH; y++) for (let x = 0; x < canvasW; x++) {
      const o = (y * canvasW + x) * 4, a = img.data[o + 3] / 255;
      const t = (y * row.width + i * canvasW + x) * 4, u = (y * row.width + names.length * canvasW + x) * 4;
      for (let ch = 0; ch < 3; ch++) {
        row.data[t + ch] = img.data[o + ch]; 
        row.data[u + ch] = row.data[u + ch] * (1 - a * 0.4) + img.data[o + ch] * a * 0.4;
      }
      row.data[t + 3] = img.data[o + 3];
      row.data[u + 3] = Math.max(row.data[u + 3], img.data[o + 3]);
    }
  });
  writePng(path.join(REVIEW, 'heads_row.png'), flatten(row, [70, 110, 120]));
}

// ---- Tutorial gestures: a hand whose thumb presses, drags and flicks, and a held phone that tilts, each trimmed ----
// The thumb's hand is painted as its owner sees it while holding the right-hand edge of a phone: the thumb
// reaches to the upper left and the sleeve runs off to the lower right (the game mirrors it for the left hand).
// The game places the hand by its thumb's pad and turns the phone about the middle of its screen, so both
// crops print where those are, as fractions of the finished sprite (THUMB_PAD and TILT_MID in Coach.kt).
if (want('tutor') && have('tutor_thumb4')) {
  console.log('tutor');
  for (const [raw, name, tall, mark] of [['tutor_thumb4', 'icon_thumb', 576, [222, 250]], ['tutor_tilt', 'icon_tilt', 448, [615, 500]]]) {
    if (!have(raw)) continue;
    const sheet = keyMagenta(readPng(path.join(RAW, raw + '.png')));
    const sh = largestShapes(sheet, 1)[0];
    const cut = crop(sheet, sh.x - 2, sh.y - 2, sh.w + 4, sh.h + 4);
    console.log(`  ${name}: mark at ${((mark[0] - sh.x + 2) / cut.width).toFixed(3)}, ${((mark[1] - sh.y + 2) / cut.height).toFixed(3)} of ${cut.width}x${cut.height}`);
    save(name, resize(cut, Math.round(cut.width * tall / cut.height), tall));
  }
}

// ---- Trampolines ------------------------------------------------------------------
// 2x2 grid: normal, power / drift, rotate. `mat` is the mat surface line as a fraction of the trimmed height.
const BEDS = { out: 640, names: [['bed_normal', 'bed_power'], ['bed_drift', 'bed_rotate']], mat: { bed_normal: 0.19, bed_power: 0.19, bed_drift: 0.19, bed_rotate: 0.19 } };

function grid(sheet, rows, cols) {
  const cells = [];
  const rowRuns = findRuns(sheet, 'y', rows);
  rowRuns.forEach(([y0, y1], r) => {
    const colRuns = findRuns(sheet, 'x', cols, { x: 0, y: y0, w: sheet.width, h: y1 - y0 });
    colRuns.forEach(([x0, x1], c) => cells.push({ r, c, x0, x1, y0, y1 }));
  });
  return cells;
}

/**
 * The small cloud wisps under each bed are painted pink-white, so the magenta key half-erases them.
 * Rebuild them from the raw sheet: below the rim, bright pixels with a magenta cast become warm-white
 * cloud with opacity taken from the green channel (white over magenta has green == opacity).
 */
function restoreWisps(sheet, raw, region) {
  const yStart = Math.round(region.y + region.h * 0.45);
  for (let y = yStart; y < region.y + region.h; y++) for (let x = region.x; x < region.x + region.w; x++) {
    const o = (y * raw.width + x) * 4;
    const r = raw.data[o], g = raw.data[o + 1], b = raw.data[o + 2];
    if (b - r > 25) continue; // violet (the tilting bed's crystal), not a pink wisp
    if (Math.max(r, b) > 190 && Math.min(r, b) - g > 12 && g > 50) {
      const a = Math.max(0, Math.min(1, (g - 50) / 150));
      sheet.data[o] = 255; sheet.data[o + 1] = 250; sheet.data[o + 2] = 244; sheet.data[o + 3] = a * 255;
    } else if (r > 180 && r - g > 35 && b >= g - 25 && b > 100) {
      // coral shading inside a wisp: keep it as soft cloud shadow
      sheet.data[o] = 238; sheet.data[o + 1] = 232; sheet.data[o + 2] = 230; sheet.data[o + 3] = Math.min(sheet.data[o + 3], 230);
    }
  }
}

// The home world's sheet, then one re-skinned sheet per planet (same design, same layout).
const BED_SHEETS = [
  { sheet: 'trampolines', prefix: 'bed_', wisps: true },
  { sheet: 'beds_luna', prefix: 'bed_luna_' },
  { sheet: 'beds_mars', prefix: 'bed_mars_' },
  { sheet: 'beds_storm', prefix: 'bed_storm_' },
  { sheet: 'beds_frost', prefix: 'bed_frost_' },
];
// Mat line as a fraction of the rim width, measured on the home sheet. The planet sheets have things
// hanging below the frame (a lightning rod, icicles), so a fraction of their height would be wrong.
const matPerWidth = {};
for (const { sheet: sheetName, prefix, wisps } of BED_SHEETS) {
  if (!have(sheetName)) continue;
  const build = want('trampolines') || want(sheetName);
  if (!build && sheetName !== 'trampolines') continue;
  if (build) console.log(sheetName);
  const raw = readPng(path.join(RAW, `${sheetName}.png`));
  const sheet = keyMagenta({ width: raw.width, height: raw.height, data: new Uint8ClampedArray(raw.data) });
  for (const cell of grid(sheet, 2, 2)) {
    const base = BEDS.names[cell.r][cell.c];
    const name = prefix + base.slice(4);
    const region = { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 };
    if (wisps) restoreWisps(sheet, raw, region);
    const b = bounds(sheet, 40, region);
    if (wisps) matPerWidth[base] = (b.h * BEDS.mat[base]) / b.w;
    if (!build) continue;
    const trimmed = crop(sheet, b.x, b.y, b.w, b.h);
    const matY = Math.round(b.w * matPerWidth[base]);
    const half = Math.max(matY, b.h - matY);
    const centred = crop(trimmed, 0, matY - half, b.w, half * 2);
    const scale = BEDS.out / b.w;
    save(name, resize(centred, BEDS.out, Math.round(half * 2 * scale)));
    console.log(`    trimmed ${b.w}x${b.h}, mat line at ${matY}px`);
  }
}

// ---- The trampolines of the higher tiers: crumbling, blinking, bumper, and the crumbling one breaking ----
// Same design and 2x2 layout as the sheets above, one sheet per world. Each has loose bits around it
// (falling rubble, sparkles), so the rim is found as the largest connected shape in its cell and the
// mat line is measured from that, using the plain trampoline's mat line as a share of the rim width.
const BED2 = { names: [['bed_crumble', 'bed_blink'], ['bed_bumper', 'bed_crumble_broken']] };
const BED2_SHEETS = [
  { sheet: 'beds2', prefix: 'bed_' }, { sheet: 'beds2_luna', prefix: 'bed_luna_' }, { sheet: 'beds2_mars', prefix: 'bed_mars_' },
  { sheet: 'beds2_storm', prefix: 'bed_storm_' }, { sheet: 'beds2_frost', prefix: 'bed_frost_' },
];
for (const { sheet: sheetName, prefix } of BED2_SHEETS) {
  if (!have(sheetName) || !(want('trampolines') || want('beds2') || want(sheetName))) continue;
  console.log(sheetName);
  const sheet = keyMagenta(readPng(path.join(RAW, `${sheetName}.png`)));
  for (const cell of grid(sheet, 2, 2)) {
    const base = BED2.names[cell.r][cell.c];
    const name = prefix + base.slice(4);
    const one = isolate(sheet, cell.x0, cell.x1, cell.y0, cell.y1);
    // the broken one is in pieces: its rim is every shape in the top part of the cell, so use the cell's bounds
    const whole = bounds(one, 40);
    const body = base === 'bed_crumble_broken' ? { x: whole.x, y: whole.y, w: whole.w } : largestShapes(one, 1)[0];
    const matY = body.y + Math.round(body.w * matPerWidth.bed_normal);
    const half = Math.max(matY - whole.y, whole.y + whole.h - matY) + 2;
    const cut = crop(one, body.x, matY - half, body.w, half * 2);
    // Springs and sparkles painted reflecting the magenta background: nothing here is meant to be
    // pink, so pull those (red and blue both well above green) toward rust or, on the pale blinking
    // one, toward white.
    for (let i = 0; i < cut.data.length; i += 4) {
      const r = cut.data[i], g = cut.data[i + 1], bl = cut.data[i + 2];
      if (cut.data[i + 3] === 0 || !(r > g + 24 && bl > g + 24)) continue;
      if (base === 'bed_blink') { cut.data[i + 1] = Math.round((r + bl) / 2); }
      else { cut.data[i + 1] = Math.max(g, Math.round(r * 0.62)); cut.data[i + 2] = Math.round(Math.min(bl, r * 0.4)); }
    }
    const scale = BEDS.out / body.w;
    save(name, resize(cut, BEDS.out, Math.round(half * 2 * scale)));
    console.log(`    rim ${body.w}px wide, mat line ${matY - body.y}px below its top`);
  }
}

// ---- The trampolines of Space ------------------------------------------------------------------
// The Moon's, in the colours of the station: a frame of midnight blue steel, and cream enamel on the rim of the plain one.
/** Gives the grey of a picture the colour of [tones] (dark, middle, light), where [where] says how much. */
function enamel(img, tones, where) {
  const rgb = tones.map((h) => [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16)));
  for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
    const o = (y * img.width + x) * 4, d = img.data; if (!d[o + 3]) continue;
    const k = where(x, y, d, o); if (k <= 0) continue;
    const v = (0.3 * d[o] + 0.59 * d[o + 1] + 0.11 * d[o + 2]) / 255, [a, b, q] = v < 0.5 ? [rgb[0], rgb[1], v * 2] : [rgb[1], rgb[2], v * 2 - 1];
    for (let i = 0; i < 3; i++) d[o + i] += (a[i] + (b[i] - a[i]) * q - d[o + i]) * k;
  }
  return img;
}
const greyness = (d, o) => { const hi = Math.max(d[o], d[o + 1], d[o + 2]), lo = Math.min(d[o], d[o + 1], d[o + 2]); return Math.max(0, Math.min(1, (0.34 - (hi - lo) / (hi + 1)) / 0.14)); };
if (want('trampolines') || want('beds_space')) {
  console.log('beds_space');
  for (const kind of ['normal', 'power', 'drift', 'rotate', 'crumble', 'blink', 'bumper', 'crumble_broken']) {
    const img = readPng(path.join(OUT, `bed_luna_${kind}.png`)), W = img.width, mat = img.height / 2;
    // the rim's lower edge is part of an ellipse; the frame is what is under it
    const under = (x, y) => { const u = (x / W) * 2 - 1, edge = mat + W * (0.022 + 0.072 * Math.sqrt(Math.max(0, 1 - u * u))); return Math.max(0, Math.min(1, (y - edge) / 5 + 0.5)); };
    enamel(img, ['0A1028', '38558E', 'DEEAF8'], (x, y, d, o) => under(x, y) * greyness(d, o));
    if (kind === 'normal') enamel(img, ['4A3420', 'E2CFA2', 'FFFDF2'], (x, y, d, o) => (1 - under(x, y)) * greyness(d, o) * Math.min(1, Math.max(0, (Math.max(d[o], d[o + 1], d[o + 2]) - 70) / 50)));
    save(`bed_space_${kind}`, img);
  }
}

// ---- Pickups ------------------------------------------------------------------------
const PICKUPS = { out: 192, names: [['pickup_spring', 'pickup_dash'], ['pickup_bubble', 'pickup_balloon']] };
if (want('pickups') && have('pickups')) {
  console.log('pickups');
  const sheet = keyMagenta(readPng(path.join(RAW, 'pickups.png')));
  for (const cell of grid(sheet, 2, 2)) {
    const b = bounds(sheet, 40, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const side = Math.max(b.w, b.h) + 8;
    const cut = crop(sheet, Math.round(b.x + b.w / 2 - side / 2), Math.round(b.y + b.h / 2 - side / 2), side, side);
    save(PICKUPS.names[cell.r][cell.c], resize(cut, PICKUPS.out, PICKUPS.out));
  }
}

// ---- Clouds ---------------------------------------------------------------------------
if (want('clouds') && have('clouds')) {
  console.log('clouds');
  const sheet = keyMagenta(readPng(path.join(RAW, 'clouds.png')), { soft: true });
  grid(sheet, 2, 3).forEach((cell, i) => {
    const b = bounds(sheet, 10, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const cut = crop(sheet, b.x - 4, b.y - 4, b.w + 8, b.h + 8);
    const scale = Math.min(1, 512 / cut.width);
    save(`cloud_${i + 1}`, resize(cut, Math.round(cut.width * scale), Math.round(cut.height * scale)), [90, 140, 190]);
  });
}

// ---- Square icons cut from grids: stars and menu icons, planets, journal keepsakes --------------
// [sheet, rows, cols, output size, names row by row]
const ICON_SHEETS = [
  ['tokens', 2, 2, 160, ['icon_star', 'icon_bigstar', 'icon_rank', 'icon_journal']],
  // Earth, the Moon, Jupiter ("storm") and Europa ("frost") on one sheet; Mars was painted later, on its own
  ['planets', 2, 2, 256, ['planet_earth', 'planet_moon', 'planet_storm', 'planet_frost']],
  ['planet_mars', 1, 1, 256, ['planet_mars']],
  // One keepsake per zone, in the order they were made (Low Orbit's came later: keepsake_orbit): Earth and Space 0-6, the Moon 7-9,
  // Mars 10-12, Jupiter 13-15, Europa 16-18. The second sheet holds the Moon's last two, then Jupiter's
  // and Europa's; Mars's three were painted later, on a sheet of their own.
  ['keepsakes1', 2, 4, 176, [0, 1, 2, 3, 4, 5, 6, 7].map((n) => `keepsake_${n}`)],
  ['keepsakes2', 2, 4, 176, [8, 9, 13, 14, 15, 16, 17, 18].map((n) => `keepsake_${n}`)],
  ['keepsakes3', 1, 3, 176, [10, 11, 12].map((n) => `keepsake_${n}`)],
  // The round bodies she swings around in a slingshot run: Earth, the Moon, Mars, Jupiter, Europa, and a golden one
  ['slings', 2, 3, 224, [0, 1, 2, 3, 4, 5].map((n) => `sling_${n}`)],
];
for (const [sheetName, rows, cols, out, names] of ICON_SHEETS) {
  if (!(want(sheetName) && have(sheetName))) continue;
  console.log(sheetName);
  const sheet = keyMagenta(readPng(path.join(RAW, `${sheetName}.png`)));
  grid(sheet, rows, cols).forEach((cell) => {
    const b = bounds(sheet, 40, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const side = Math.max(b.w, b.h) + 8;
    const cut = crop(sheet, Math.round(b.x + b.w / 2 - side / 2), Math.round(b.y + b.h / 2 - side / 2), side, side);
    save(names[cell.r * cols + cell.c], resize(cut, out, out));
  });
}

// ---- Clean edges -------------------------------------------------------------------------------
/** Thin things (strings, struts) painted over the key colour keep a pink cast. None of them is meant to be pink: cream cord instead. */
function noPink(img) {
  const d = img.data;
  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], b = d[i + 2];
    if (d[i + 3] === 0 || !(r > g + 10 && b > g - 6 && r >= b)) continue;
    const k = Math.min(1, (r - g - 10) / 24), l = 0.45 * r + 0.55 * g;
    d[i] += (l * 1.05 - r) * k; d[i + 1] += (l * 0.96 - g) * k; d[i + 2] += (l * 0.8 - b) * k;
  }
  return img;
}
/** The outermost pixels of a stone took on a green edge when the key colour was taken out of them: no greener there than the stone is. */
function noGreenEdge(img, deep = 4) {
  const { width: w, height: h, data: d } = img, solid = (x, y) => x >= 0 && y >= 0 && x < w && y < h && d[(y * w + x) * 4 + 3] > 200;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = (y * w + x) * 4;
    if (d[i + 3] === 0 || (solid(x - deep, y) && solid(x + deep, y) && solid(x, y - deep) && solid(x, y + deep))) continue;
    const most = Math.max(d[i], d[i + 2]), least = Math.min(d[i], d[i + 2]);
    if (d[i + 1] > (most + least) / 2) d[i + 1] = Math.round((most + least) / 2);
  }
  return img;
}
/** Takes off crumbs of the neighbouring pictures: small pieces that touch the side of the cell, and hairlines. */
function noCrumbs(img, sides = 6) {
  const { width: w, height: h, data: d } = img, seen = new Uint8Array(w * h), pieces = [];
  for (let at = 0; at < w * h; at++) {
    if (seen[at] || d[at * 4 + 3] < 8) continue;
    const piece = [at]; seen[at] = 1; let x0 = w, x1 = 0, y0 = h, y1 = 0;
    for (let n = 0; n < piece.length; n++) {
      const p = piece[n], x = p % w, y = (p - x) / w;
      x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
      for (const [nx, ny] of [[x - 1, y], [x + 1, y], [x, y - 1], [x, y + 1]]) if (nx >= 0 && ny >= 0 && nx < w && ny < h) { const q = ny * w + nx; if (!seen[q] && d[q * 4 + 3] >= 8) { seen[q] = 1; piece.push(q); } }
    }
    pieces.push({ piece, x0, x1, y0, y1 });
  }
  const most = Math.max(...pieces.map((p) => p.piece.length));
  for (const p of pieces) {
    const atSide = p.x0 < sides || p.x1 >= w - sides, hair = p.x1 - p.x0 < 8 && p.y1 - p.y0 > 40;
    if (p.piece.length < most * 0.04 && (atSide || hair)) for (const q of p.piece) d[q * 4 + 3] = 0;
  }
  return img;
}

// ---- Background sights: four sheets of 2x4, numbered in the order of Sights.all (Sights.kt) -------
// Several are soft-edged or see-through (the comet, the dust devils, the ice plume, a mesh dish), so
// these sheets use the soft key, which keeps translucent pixels.
const SIGHT_SHEETS = ['sights_earth', 'sights_orbit', 'sights_mars', 'sights_jove'];
/** Those with strings or struts: the kite, the paraglider, the space station, the dishes, the capsules under their parachutes. */
const SIGHT_CORD = new Set([1, 3, 7, 8, 9, 11, 14, 18, 21, 22, 25, 28, 29]);
const SIGHT_TONE = { 5: 'white', 7: 'white', 10: 'white', 12: 'warm', 13: 'white', 15: 'gold', 16: 'ochre', 23: 'ochre', 26: 'white', 30: 'white' };
// They were painted with the light from the left, and the sun of every sky is at the upper right. What the game never turns
// round to fly the other way is mirrored here; the moons, which are balls, are given the shade of one as well.
const SIGHT_MIRROR = new Set([7, 8, 9, 11, 12, 15, 19, 20, 21, 22, 24, 25, 26, 27, 28, 29, 31]);
const SIGHT_BALL = new Set([19, 20, 26, 27, 31]);
/** Shades [img] as the ball (or egg) its outline makes: violet dusk away from the sun, warm light toward it, and a little sky along the dark edge. */
function shadeBall(img, lumpy = false) {
  const { width: w, height: h, data: d } = img;
  // the widest row runs through the middle of it (what stands out from a moon, like a volcano's plume, is not on that row)
  let best = [0, 0, 0];
  for (let y = 0; y < h; y++) { let a = 0; while (a < w && d[(y * w + a) * 4 + 3] < 128) a++; let b = w - 1; while (b > a && d[(y * w + b) * 4 + 3] < 128) b--; if (b - a > best[2] - best[1]) best = [y, a, b]; }
  let foot = h - 1; const mid = Math.round((best[1] + best[2]) / 2);
  while (foot > 0 && d[(foot * w + mid) * 4 + 3] < 128) foot--;
  let rx = (best[2] - best[1]) / 2, cx = (best[1] + best[2]) / 2, ry = Math.min(rx, foot - best[0]), cy = foot - ry;
  if (lumpy) { const b = bounds(img, 128); rx = b.w / 2; ry = b.h / 2; cx = b.x + rx; cy = b.y + ry; } // (no ball: the egg that just holds it)
  const sun = [0.6, -0.5, 0.62];
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = (y * w + x) * 4; if (!d[i + 3]) continue;
    const u = (x - cx) / rx, v = (y - cy) / ry, r = Math.hypot(u, v);
    if (r > 1.06 && !lumpy) continue; // (the plume)
    const q = Math.min(r, 0.999), nx = r ? (u / r) * q : 0, ny = r ? (v / r) * q : 0, nz = Math.sqrt(1 - q * q);
    const lit = nx * sun[0] + ny * sun[1] + nz * sun[2];
    const k = Math.max(0, Math.min(1, (lit + 0.18) / 0.95)), t = k * k * (3 - 2 * k), rim = (1 - t) * Math.pow(q, 9) * 0.32;
    const tone = [0.3 + 0.82 * t, 0.29 + 0.79 * t, 0.46 + 0.56 * t];
    for (let c = 0; c < 3; c++) d[i + c] = d[i + c] * tone[c] + [120, 140, 200][c] * rim;
  }
  return img;
}
// The floating ground under the ice plume and the dust devils (the rovers were painted on theirs): two pieces of the skies'
// own near scenery, small. What stands where on them is in the game: GROUNDS in Renderer.kt.
if (want('isles')) for (const [name, sheet, x, y, w, h, green] of [['ice', 'frost1_bergs', 538, 22, 456, 396, false], ['rock', 'mars2_near', 563, 598, 448, 322, true]]) {
  if (!have(sheet)) continue;
  const isle = resize(cutScenery(crop(readPng(path.join(RAW, `${sheet}.png`)), x, y, w, h), false, green), 256, Math.round((256 * h) / w));
  if (name === 'rock') isle.data.forEach((v, i, d) => { if (i % 4 < 3) d[i] = Math.min(255, 255 * Math.pow(v / 255, 0.78)); }); // (as light as the ground under the rover)
  save(`isle_${name}`, isle);
}
SIGHT_SHEETS.forEach((sheetName, n) => {
  if (!(want(sheetName) && have(sheetName))) return;
  console.log(sheetName);
  const sheet = keyMagenta(readPng(path.join(RAW, `${sheetName}.png`)), { soft: true });
  grid(sheet, 2, 4).forEach((cell) => {
    const b = bounds(sheet, 24, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const side = Math.max(b.w, b.h) + 8;
    const cut = crop(sheet, Math.round(b.x + b.w / 2 - side / 2), Math.round(b.y + b.h / 2 - side / 2), side, side);
    const id = n * 8 + cell.r * 4 + cell.c;
    // See-through paint picks up the magenta behind it and comes out pink. None of these is meant to
    // be pink, so pull it to what the thing is made of: white vapour, a warm flame, gold mesh, ochre dust.
    noCrumbs(cut);
    if (SIGHT_CORD.has(id)) noPink(cut);
    const tone = SIGHT_TONE[id];
    if (tone) for (let i = 0; i < cut.data.length; i += 4) {
      const r = cut.data[i], g = cut.data[i + 1], bl = cut.data[i + 2];
      if (cut.data[i + 3] === 0) continue;
      const pink = r > g + 8 && bl > g - 20; // red well above green, blue not far below it: pink through to salmon
      if (tone === 'ochre') { cut.data[i + 1] = Math.max(g, Math.round(r * 0.8)); cut.data[i + 2] = Math.round(Math.min(bl, r * 0.56)); }
      else if (!pink) continue;
      else if (tone === 'white') { cut.data[i + 1] = Math.max(g, Math.round(r * 0.96)); cut.data[i + 2] = Math.max(bl, Math.round(r * 0.98)); }
      else if (tone === 'warm') { cut.data[i + 1] = Math.max(g, Math.round(r * 0.86)); cut.data[i + 2] = Math.round(Math.min(bl, r * 0.62)); }
      else if (tone === 'gold') { cut.data[i + 1] = Math.max(g, Math.round(r * 0.8)); cut.data[i + 2] = Math.round(Math.min(bl, r * 0.45)); }
    }
    const right = SIGHT_MIRROR.has(id) ? mirrored(cut) : cut;
    save(`sight_${id}`, resize(SIGHT_BALL.has(id) ? shadeBall(right, id < 24) : right, 256, 256));
  });
});

// ---- Birds: a body and one wing lying flat, seen from above and from below ------------------------
// The game beats the wings itself, in three dimensions (WingBeat.kt): it bends the flat wing along its length,
// turns it about the shoulder and shows whichever side of it faces the view. So a wing is painted as a
// specimen is pinned, with no perspective: shoulder at the right, tip at the left, leading edge at the top.
// The two sides of a wing are the same outline, so they are cut to the same box and scaled alike. (Before
// that each bird was painted in four wing positions, `fly_*`, and the wings were squashed flat and grown
// again: in mid-beat they were stubs, and the hawk's hung under it like a skirt.)
// A hawk has no green feathers, but was painted with a band of them: `warm` pulls them round to the brown
// of their neighbours, as light as they were.
const WINGED = [
  { sheet: 'hawk_parts', name: 'fly_hawk', out: 256, warm: true },
  { sheet: 'swallow_parts', name: 'fly_swallow', out: 144 },
  { sheet: 'goose_parts', name: 'fly_goose', out: 160 },
];
const warmed = (img) => {
  const d = img.data;
  for (let i = 0; i < d.length; i += 4) {
    const [h, s] = hsv(d[i], d[i + 1], d[i + 2]);
    const f = ramp(40, 54, h) * ramp(175, 145, h) * Math.min(1, s * 5);
    if (f <= 0) continue;
    const light = 0.3 * d[i] + 0.59 * d[i + 1] + 0.11 * d[i + 2];
    [1.32, 0.97, 0.6].forEach((tone, k) => { d[i + k] = d[i + k] * (1 - f) + light * tone * f; });
  }
  return img;
};
for (const { sheet: sheetName, name, out, warm } of WINGED) {
  if (!(want(sheetName) && have(sheetName))) continue;
  console.log(sheetName);
  const sheet = keyMagenta(readPng(path.join(RAW, `${sheetName}.png`)));
  const half = sheet.width / 2, split = Math.round(sheet.height * 0.44);
  const body = bounds(sheet, 40, { x: 0, y: 0, w: sheet.width, h: split });
  save(`${name}_body`, resize(crop(sheet, body.x, body.y, body.w, body.h), out, Math.round(body.h * out / body.w)));
  const sides = [0, half].map((x) => bounds(sheet, 40, { x, y: split, w: half, h: sheet.height - split }));
  const w = Math.max(...sides.map((b) => b.w)), h = Math.max(...sides.map((b) => b.h));
  sides.forEach((b, k) => { // (lined up at the shoulder end and the leading edge)
    const wing = crop(sheet, b.x + b.w - w, b.y, w, h);
    save(`${name}_${k ? 'under' : 'over'}`, resize(warm ? warmed(wing) : wing, out, Math.round(h * out / w)));
  });
  console.log(`    body ${body.w}x${body.h}, wing ${w}x${h}`);
}

// ---- Meteors: 2x2 round rocks with a flat top and a small target trampoline on it (painted from `beds2`) ---
// The trampoline is 0.71 of the rock's width (METEOR_MAT_SHARE in Renderer.kt).
// Cut like the trampolines: trimmed to the rock, scaled to METEOR.out wide, and padded so that the
// middle of the image is the mat's surface line, METEOR.mat of the width below the top of the rim.
const METEOR = { out: 400, mat: 0.078 };
if (want('meteors') && have('meteors')) {
  console.log('meteors');
  const sheet = keyMagenta(readPng(path.join(RAW, 'meteors.png')));
  for (const cell of grid(sheet, 2, 2)) {
    const b = bounds(sheet, 40, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const trimmed = crop(sheet, b.x, b.y, b.w, b.h);
    const matY = Math.round(b.w * METEOR.mat);
    const half = Math.max(matY, b.h - matY);
    const centred = crop(trimmed, 0, matY - half, b.w, half * 2);
    save(`meteor_${cell.r * 2 + cell.c}`, resize(centred, METEOR.out, Math.round(half * 2 * METEOR.out / b.w)));
    console.log(`    trimmed ${b.w}x${b.h}, mat line at ${matY}px`);
  }
}

// ---- Hail: five columns (Earth, the Moon, Mars, Jupiter, Europa) of two stones each ----------------
// Each is centred on a square as wide as the stone's longer side, so that its size in the game is that side.
if (want('hail') && have('hail')) {
  console.log('hail');
  const sheet = keyMagenta(readPng(path.join(RAW, 'hail.png')));
  for (const cell of grid(sheet, 2, 5)) {
    const b = bounds(sheet, 40, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const side = Math.max(b.w, b.h) + 4;
    const stone = noGreenEdge(crop(sheet, Math.round(b.x + b.w / 2 - side / 2), Math.round(b.y + b.h / 2 - side / 2), side, side));
    // (Earth's hail was painted a little grey: lifted toward white, so that it reads as ice against a blue sky)
    if (cell.c === 0) for (let i = 0; i < stone.data.length; i += 4) for (let k = 0; k < 3; k++) stone.data[i + k] = 255 - (255 - stone.data[i + k]) * 0.6;
    save(`hail_${cell.c * 2 + cell.r}`, resize(stone, 112, 112));
  }
}

// The mist that hail breaks on in a thermal: three wisps, one above the other, painted as light on black.
// A pixel's opacity is its brightness, and its colour is white with a little of the paint's own tint.
const MIST = { rows: 3, w: 480 };
if (want('hail') && have('hail_mist')) {
  console.log('hail_mist');
  const sheet = readPng(path.join(RAW, 'hail_mist.png'));
  const ch = Math.floor(sheet.height / MIST.rows);
  for (let r = 0; r < MIST.rows; r++) {
    const cell = crop(sheet, 0, r * ch, sheet.width, ch);
    const d = cell.data;
    for (let y = 0; y < ch; y++) for (let x = 0; x < cell.width; x++) {
      const i = (y * cell.width + x) * 4;
      const v = Math.max(d[i], d[i + 1], d[i + 2]) / 255;
      const edge = Math.min(1, Math.min(x, y, cell.width - 1 - x, ch - 1 - y) / 40); // (nothing may be cut off square)
      for (let c = 0; c < 3; c++) d[i + c] = v > 0 ? Math.round(255 - (255 - Math.min(255, d[i + c] / v)) * 0.6) : 255;
      d[i + 3] = Math.round(255 * Math.max(0, Math.min(1, (v - 0.035) / 0.8)) * edge);
    }
    save(`hail_mist_${r}`, resize(cell, MIST.w, Math.round(ch * MIST.w / cell.width)), [92, 150, 190]);
  }
}

// The ice her boost and dash freeze under after a hailstone hits her: a full-bleed texture, only made smaller.
if (want('hail') && have('hail_ice')) {
  console.log('hail_ice');
  const sheet = readPng(path.join(RAW, 'hail_ice.png'));
  save('hail_ice', resize(sheet, 420, Math.round(420 * sheet.height / sheet.width)));
}

// ---- The Gale: a sail in four states (gale_sails) and its gust (gale_front, gale_streams) -----------
// The wind blows to the right in all of them. The full and the struck sail were painted with their ribbons
// streaming into it, so those two are mirrored, all but the pennant under the ring, which was right already. The
// torn one's loose cloth flies the right way and its ribbons do not, so they are taken off.
// `at` is where she lands (the middle of the hoop, on the cloth) as a share of its cell, before any mirroring, and
// `scale` makes the hoop as wide in all four. The middle of each picture is that point.
const SAILS = {
  out: 0.62,
  full: { cell: [0, 0], at: [0.59, 0.45], scale: 1, mirror: true, pennant: { x: 457, y: 374, w: 80 } },
  slack: { cell: [1, 0], at: [0.507, 0.44], scale: 0.94 },
  struck: { cell: [0, 1], at: [0.568, 0.455], scale: 0.97, mirror: true, pennant: { x: 429, y: 387, w: 100 } },
  torn: { cell: [1, 1], at: [0.5, 0.44], scale: 0.95, trim: [[-1, 214], [62, 214], [74, 231], [100, 243], [160, 256], [160, 330], [-1, 330]] },
};
/** The picture mirrored about the vertical line [x], within columns [x0, x1) and rows from [y0] down. */
function mirrored(img, x = img.width / 2, x0 = 0, x1 = img.width, y0 = 0) {
  const out = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  for (let y = y0; y < img.height; y++) for (let px = x0; px < x1; px++) {
    const from = Math.round(2 * x - 1 - px);
    for (let c = 0; c < 4; c++) out.data[(y * img.width + px) * 4 + c] = from < 0 || from >= img.width ? 0 : img.data[(y * img.width + from) * 4 + c];
  }
  return out;
}
const inside = (poly, x, y) => poly.reduce((on, [x1, y1], i) => { const [x2, y2] = poly[(i + 1) % poly.length]; return (y1 > y) !== (y2 > y) && x < (x2 - x1) * (y - y1) / (y2 - y1) + x1 ? !on : on; }, false);
if (want('gale') && have('gale_sails')) {
  console.log('gale_sails');
  const sheet = keyMagenta(readPng(path.join(RAW, 'gale_sails.png')));
  const cw = sheet.width / 2, ch = sheet.height / 2;
  for (const name of ['full', 'slack', 'struck', 'torn']) {
    const s = SAILS[name];
    // (clear of its neighbours, whose pennants and ribbons reach a few pixels into it)
    let cell = isolate(crop(sheet, s.cell[0] * cw, s.cell[1] * ch, cw, ch), 0, cw - 8, s.cell[1] ? 14 : 0);
    // (thin torn cloth lets some of the key colour through, as a mauve: nothing on a sail is that red without being
    // much less blue, as the wood is, so what is gets the hue of cloth in the shade)
    for (let i = 0; i < cell.data.length; i += 4) {
      const [r, g, b] = [cell.data[i], cell.data[i + 1], cell.data[i + 2]];
      const u = Math.max(0, Math.min(1, (b / Math.max(1, g) - 0.8) / 0.1)) * Math.max(0, Math.min(1, (r / Math.max(1, g) - 1.12) / 0.12));
      cell.data[i] = r + (g * 1.16 - r) * u; cell.data[i + 2] = Math.min(b, g) + (g * 0.8 - Math.min(b, g)) * u;
    }
    let ax = s.at[0] * cw;
    const ay = s.at[1] * ch;
    if (s.mirror) {
      cell = mirrored(cell);
      ax = cw - ax;
      const x = cw - s.pennant.x;
      cell = mirrored(cell, x, x - s.pennant.w, x + s.pennant.w, s.pennant.y);
    }
    if (s.trim) for (let y = 0; y < ch; y++) for (let x = 0; x < cw; x++) if (inside(s.trim, x, y)) cell.data[(y * cw + x) * 4 + 3] = 0;
    const b = bounds(cell, 24);
    const halfW = Math.ceil(Math.max(ax - b.x, b.x + b.w - ax)) + 2, halfH = Math.ceil(Math.max(ay - b.y, b.y + b.h - ay)) + 2;
    const cut = crop(cell, Math.round(ax) - halfW, Math.round(ay) - halfH, halfW * 2, halfH * 2);
    const w = Math.round(halfW * 2 * s.scale * SAILS.out), h = Math.round(halfH * 2 * s.scale * SAILS.out);
    save(`sail_${name}`, resize(cut, w, h));
    // The green stripe alone, in grey: the game lays it over the sail in the colour of the world she is in. (The
    // only green on a sail; how green a pixel is, is how much of it is stripe. The full one has the sun on part of
    // it, which turns the stripe there to gold: yellower than the cloth beside it, and never as bright.)
    for (let i = 0; i < cut.data.length; i += 4) {
      const [r, g, b, a] = [cut.data[i], cut.data[i + 1], cut.data[i + 2], cut.data[i + 3]];
      const top = Math.max(1, r, g), clamp = (v) => Math.max(0, Math.min(1, v));
      const gold = name === 'full' ? clamp((240 - top) / 22) * clamp(((g - r) / top + 0.165) / 0.035) * clamp(((Math.min(r, g) - b) / top - 0.24) / 0.05) : 0;
      const u = Math.max(gold, clamp(((g - r) / top + 0.05) / 0.07));
      cut.data[i] = cut.data[i + 1] = cut.data[i + 2] = Math.min(255, (0.3 * r + 0.59 * g + 0.11 * b) / 0.62);
      cut.data[i + 3] = a * u * u * (3 - 2 * u);
    }
    save(`sail_${name}_stripe`, resize(cut, w, h));
  }
}
// The gust is painted as light on black: a pixel's opacity is its brightness, and its colour what is left when that
// is divided out. The front keeps its cell; the streamers are cut into the four rows they were painted in.
const GUST = { front: 900, stream: 900, rows: [[8, 342], [362, 140], [530, 225], [762, 250]] };
function vapour(img, soft) {
  const d = img.data;
  for (let y = 0; y < img.height; y++) for (let x = 0; x < img.width; x++) {
    const i = (y * img.width + x) * 4, v = Math.max(d[i], d[i + 1], d[i + 2]) / 255;
    const edge = Math.min(1, Math.min(x / 40, y / soft, (img.width - 1 - x) / 40, (img.height - 1 - y) / soft)); // (nothing may be cut off square)
    for (let c = 0; c < 3; c++) d[i + c] = v > 0.02 ? Math.round(Math.min(255, d[i + c] / v)) : 255;
    d[i + 3] = Math.round(255 * Math.max(0, Math.min(1, (v - 0.03) / 0.92)) * edge);
  }
  return img;
}
if (want('gale') && have('gale_front')) {
  console.log('gale_front, gale_streams');
  const front = vapour(readPng(path.join(RAW, 'gale_front.png')), 40);
  save('gale_front', resize(front, GUST.front, Math.round(GUST.front * front.height / front.width)), [70, 92, 110]);
  const sheet = readPng(path.join(RAW, 'gale_streams.png'));
  GUST.rows.forEach(([y, h], i) => save(`gale_stream_${i}`, resize(vapour(crop(sheet, 0, y, sheet.width, h), 12), GUST.stream, Math.round(GUST.stream * h / sheet.width)), [70, 92, 110]));
}

// ---- The Keeper's jointed rig: eight painted parts and four faces ---------------------------------
// He was first thirteen whole-body paintings (the sheets `fiend`, `fiend_cycle` and `fiend_acts`, still
// in art/raw as the references these were painted from), which read as stop-motion beside her. So he
// is drawn as she is: from separate parts whose joints the game moves every frame (KeeperRig.kt, drawKeeper in
// Renderer.kt). `keeper_parts` is the sheet of parts: top row head, torso (with his jetpack and scarf),
// net; bottom row upper arm, forearm and fist, thigh, lower leg, spring boot. Each is trimmed and
// scaled to `h` pixels tall; the game sizes and places them by hand, so only their shapes matter here.
// `keeper_faces` is a row of four heads (scowling, shouting, gleeful, dazed) painted to be the same
// helmet with a different face; they are shifted to sit exactly over the first and cut on one canvas,
// so the game can fade from one face to another on one pivot. The head on the parts sheet is not used.
// His glass helmet and the net are see-through, so both sheets use the soft key; the glass picks up
// the magenta behind it and is pulled back to white.
const KEEPER = {
  top: ['keeper_head_unused', 'keeper_torso', 'keeper_net_unused'],
  bottom: ['keeper_upperarm', 'keeper_forearm', 'keeper_thigh', 'keeper_shin', 'keeper_boot'],
  // (about twice the size he is drawn at on a phone: he is some 80 world units tall, so 150 to 200 pixels on screen)
  h: { keeper_torso: 160, keeper_upperarm: 90, keeper_forearm: 100, keeper_thigh: 84, keeper_shin: 78, keeper_boot: 120 },
  faces: ['keeper_face_0', 'keeper_face_1', 'keeper_face_2', 'keeper_face_3'], faceH: 170, pad: 5,
};
/** Clears the faint film the soft key leaves of a not-quite-flat background, and pulls see-through pink (glass, net) back to white. */
const cleanGlass = (img) => {
  for (let i = 0; i < img.data.length; i += 4) {
    const r = img.data[i], g = img.data[i + 1], bl = img.data[i + 2], al = img.data[i + 3];
    if (al < 30) { img.data[i + 3] = 0; continue; }
    if (al > 225 || !(r > g + 8 && bl > g - 20)) continue;
    img.data[i + 1] = Math.max(g, Math.round(r * 0.96)); img.data[i + 2] = Math.max(bl, Math.round(r * 0.98));
  }
  return img;
};
const cutMasked = (sheet, sh, pad = 2) => {
  const one = { width: sheet.width, height: sheet.height, data: new Uint8ClampedArray(sheet.data) };
  for (let px = 0; px < sh.mask.length; px++) if (!sh.mask[px]) one.data[px * 4 + 3] = 0;
  return crop(one, sh.x - pad, sh.y - pad, sh.w + pad * 2, sh.h + pad * 2);
};
if (want('keeper') && have('keeper_parts')) {
  console.log('keeper_parts');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'keeper_parts.png')), { soft: true }));
  const shapes = largestShapes(sheet, KEEPER.top.length + KEEPER.bottom.length);
  const mid = sheet.height * 0.55;
  const rows = [shapes.filter((q) => q.y + q.h / 2 < mid), shapes.filter((q) => q.y + q.h / 2 >= mid)];
  if (rows[0].length !== KEEPER.top.length || rows[1].length !== KEEPER.bottom.length) console.log(`  WARNING expected 3 + 5 parts, found ${rows[0].length} + ${rows[1].length}`);
  [KEEPER.top, KEEPER.bottom].forEach((names, r) => names.forEach((name, i) => {
    const sh = rows[r][i];
    if (!sh || !KEEPER.h[name]) return;
    const cut = cutMasked(sheet, sh);
    const scale = KEEPER.h[name] / cut.height;
    save(name, resize(cut, Math.round(cut.width * scale), KEEPER.h[name]));
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y})`);
  }));
}
// His head and body seen from straight in front, for the middle of a turn: two pieces in a row, cut to the
// scale of the pieces above. The build prints each one's width against its height.
const KEEPER_FRONT = [{ name: 'keeper_head_front', h: 170 }, { name: 'keeper_torso_front', h: 160 }];
if (want('keeper') && have('keeper_front')) {
  console.log('keeper_front');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'keeper_front.png')), { soft: true }));
  const shapes = largestShapes(sheet, KEEPER_FRONT.length);
  if (shapes.length !== KEEPER_FRONT.length) console.log(`  WARNING expected ${KEEPER_FRONT.length} pieces, found ${shapes.length}`);
  shapes.forEach((sh, i) => {
    const cut = cutMasked(sheet, sh);
    const scale = KEEPER_FRONT[i].h / cut.height;
    save(KEEPER_FRONT[i].name, resize(cut, Math.round(cut.width * scale), KEEPER_FRONT[i].h));
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y}): width ${(sh.w / sh.h).toFixed(3)} of its height`);
  });
}
// His net, in three pieces of its own (keeper_net_parts), so that its bag can move: the frame (handle and
// hoop, nothing in the hoop), the bag hanging limp, and the bag full, as it is with her inside it. The
// game needs to know where things are on them (KeeperRig.kt): the build prints the hoop's width as a
// share of the frame's height, and each bag's width against its height.
const NET = { names: ['keeper_hoop', 'keeper_bag', 'keeper_sack'], h: [260, 240, 340] };
if (want('keeper') && have('keeper_net_parts')) {
  console.log('keeper_net_parts');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'keeper_net_parts.png')), { soft: true }));
  const shapes = largestShapes(sheet, NET.names.length);
  if (shapes.length !== NET.names.length) console.log(`  WARNING expected ${NET.names.length} pieces, found ${shapes.length}`);
  shapes.forEach((sh, i) => {
    const cut = cutMasked(sheet, sh);
    const scale = NET.h[i] / cut.height;
    save(NET.names[i], resize(cut, Math.round(cut.width * scale), NET.h[i]));
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y}): width ${(sh.w / sh.h).toFixed(3)} of its height`);
  });
}
// The spring launcher of the launcher puzzle, in three pieces (launcher_parts), so that its spring can be
// squeezed: the plate she lands on, the coil, and the block it stands on. The build prints each piece's
// width against its height (Renderer.kt draws them by width).
const LAUNCHER = { names: ['launcher_plate', 'launcher_spring', 'launcher_base'], h: [96, 170, 78] };
if (want('launcher') && have('launcher_parts')) {
  console.log('launcher_parts');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'launcher_parts.png')), { soft: true }));
  const shapes = largestShapes(sheet, LAUNCHER.names.length);
  if (shapes.length !== LAUNCHER.names.length) console.log(`  WARNING expected ${LAUNCHER.names.length} pieces, found ${shapes.length}`);
  shapes.forEach((sh, i) => {
    const cut = cutMasked(sheet, sh);
    const scale = LAUNCHER.h[i] / cut.height;
    save(LAUNCHER.names[i], resize(cut, Math.round(cut.width * scale), LAUNCHER.h[i]));
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y}): width ${(sh.w / sh.h).toFixed(3)} of its height`);
  });
}
// The Dash's result card (oops_a, oops_b, oops_c, oops_props): her in the four comic poses that are one painting each, and
// what goes with them. (In the other four scenes she is jointed: see oops_heads and oops_hands, and Doll.kt. Five more
// pieces on these sheets are no longer used.) Each piece is found as the largest shape round a point on its sheet, because
// they are painted closer together than a grid would allow. `h` is the height it is cut to; `scarf` is a point on her cowl and `cowl` the box it is in (left, top, right, bottom), for the colour masks below.
// `hat` is the box round a hat that was painted a little mauve, to be made the plain warm grey of her others.
const OOPS = [
  { sheet: 'oops_a', name: 'oops_bored', at: [390, 740], h: 440, scarf: [405, 640], cowl: [392, 622, 422, 668] },
  { sheet: 'oops_a', name: 'oops_frozen', at: [1120, 800], h: 480, scarf: [1130, 578], cowl: [1084, 566, 1186, 594] },
  { sheet: 'oops_b', name: 'oops_sulk', at: [380, 780], h: 340, scarf: [385, 705], cowl: [362, 684, 424, 732] },
  { sheet: 'oops_c', name: 'oops_worn', at: [760, 520], h: 260, scarf: [1060, 480], cowl: [982, 402, 1150, 574], hat: [1200, 300, 1362, 506] },
  { sheet: 'oops_props', name: 'oops_keeper', at: [300, 560], h: 480, glass: true },
  { sheet: 'oops_props', name: 'oops_popped', at: [830, 540], h: 280 },
];
/** Where each of her cowls is on its cut sprite, filled in by the cut and kept for the masks. */
const oopsScarf = {};
if ((want('oops') || want('masks')) && OOPS.every((o) => have(o.sheet))) {
  console.log('oops');
  const sheets = {};
  for (const o of OOPS) {
    const id = o.sheet + (o.glass ? '+glass' : '');
    if (!sheets[id]) {
      const raw = readPng(path.join(RAW, `${o.sheet}.png`));
      const img = o.glass ? cleanGlass(keyMagenta(raw, { soft: true })) : keyMagenta(raw);
      if (o.sheet === 'oops_c') putHandsRight(img);
      sheets[id] = { img, shapes: largestShapes(img, 8) };
    }
    const { img, shapes } = sheets[id];
    const sh = shapes.find((q) => q.mask[o.at[1] * img.width + o.at[0]]);
    if (!sh) { console.log(`  WARNING nothing at ${o.at} on ${o.sheet} for ${o.name}`); continue; }
    const cut = cutMasked(img, sh);
    if (o.hat) for (let y = o.hat[1]; y < o.hat[3]; y++) for (let x = o.hat[0]; x < o.hat[2]; x++) {
      const i = ((y - sh.y + 2) * cut.width + x - sh.x + 2) * 4, d = cut.data;
      // wool is nearly without colour; her hair, her skin and her sleeve are not
      const wool = Math.max(0, Math.min(1, (d[i + 2] / Math.max(1, d[i]) - 0.68) / 0.1)) * (d[i] >= d[i + 1] - 2 ? 1 : 0);
      const v = 0.3 * d[i] + 0.6 * d[i + 1] + 0.1 * d[i + 2];
      [1.04, 1, 0.95].forEach((k, n) => { d[i + n] = Math.round(d[i + n] * (1 - wool) + v * k * wool); });
    }
    const scale = o.h / cut.height;
    if (o.scarf) {
      const on = (x, y) => [(x - sh.x + 2) * scale, (y - sh.y + 2) * scale];
      oopsScarf[o.name] = { seed: on(...o.scarf), box: [...on(o.cowl[0], o.cowl[1]), ...on(o.cowl[2], o.cowl[3])] };
    }
    save(o.name, resize(cut, Math.round(cut.width * scale), o.h));
    console.log(`    from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y}): width ${(sh.w / sh.h).toFixed(3)} of its height`);
  }
}
// What her hands do on the result card (oops_hands), and two things she holds. The hands are painted with a short piece
// of wrist at the top, cut level: it is rounded off here to a disc about the joint, as her own hand is (see splitAtJoint),
// so that it can bend at any angle. (x, y) is the joint and r half the wrist, in pixels of the sheet. The build prints
// where the joint is in each picture (OopsArt in GameArt.kt).
const HANDS = [
  { name: 'oops_fist', at: [290, 220], joint: [296.5, 134], r: 45, scale: 0.5 },
  { name: 'oops_splayed', at: [735, 200], joint: [736.5, 122], r: 46, scale: 0.5 },
  { name: 'oops_flat', at: [1140, 240], joint: [1136, 124], r: 43.5, scale: 0.5 },
  { name: 'oops_parasol', at: [478, 700], scale: 0.62 },
  { name: 'oops_limp', at: [1020, 700], scale: 0.62 },
];
if (want('oops') && have('oops_hands')) {
  console.log('oops_hands');
  const sheet = keyMagenta(readPng(path.join(RAW, 'oops_hands.png')));
  const shapes = largestShapes(sheet, HANDS.length);
  for (const o of HANDS) {
    const sh = shapes.find((q) => q.mask[o.at[1] * sheet.width + o.at[0]]);
    if (!sh) { console.log(`  WARNING nothing at ${o.at} on oops_hands for ${o.name}`); continue; }
    const cut = cutMasked(sheet, sh);
    const jx = o.joint ? o.joint[0] - sh.x + 2 : 0, jy = o.joint ? o.joint[1] - sh.y + 2 : 0;
    if (o.joint) for (let y = 0; y < jy; y++) for (let x = 0; x < cut.width; x++) {
      cut.data[(y * cut.width + x) * 4 + 3] *= Math.min(1, Math.max(0, o.r + 0.5 - Math.hypot(x + 0.5 - jx, y + 0.5 - jy)));
    }
    const top = o.joint ? Math.max(0, Math.floor(jy - o.r - 2)) : 0;
    const piece = crop(cut, 0, top, cut.width, cut.height - top);
    save(o.name, resize(piece, Math.round(piece.width * o.scale), Math.round(piece.height * o.scale)));
    if (o.joint) console.log(`    joint at (${(jx / piece.width).toFixed(3)}, ${((jy - top) / piece.height).toFixed(3)}), ${(piece.height / (2 * o.r)).toFixed(3)} wrists tall`);
  }
}
// The lightning of a charged bounce (charge_arcs): eight electric arcs painted as light on black, in a
// grid of 2 rows of 4. Black is turned into transparency: a pixel's opacity is its brightness, and its
// colour is what is left when that is divided out, so the glow fades into nothing over any sky. The dim
// outer glow is deepened toward amber, so that an arc still has an edge against a pale daytime sky,
// where light on light would vanish. Each arc keeps its cell, so that it stays where it was painted
// round the cell's middle (the renderer turns the cell about its middle, which is where she is).
const ARCS = { rows: 2, cols: 4, w: 168, h: 224 };
if (want('charge') && have('charge_arcs')) {
  console.log('charge_arcs');
  const sheet = readPng(path.join(RAW, 'charge_arcs.png'));
  const cw = Math.floor(sheet.width / ARCS.cols), ch = Math.floor(sheet.height / ARCS.rows);
  for (let r = 0; r < ARCS.rows; r++) for (let c = 0; c < ARCS.cols; c++) {
    const cell = crop(sheet, c * cw, r * ch, cw, ch);
    let lit = 0;
    for (let i = 0; i < cell.data.length; i += 4) {
      const R = cell.data[i] / 255, G = cell.data[i + 1] / 255, B = cell.data[i + 2] / 255;
      const v = Math.max(R, G, B);
      // (anything this dim is the black of the sheet, not light)
      const a = Math.max(0, Math.min(1, (v - 0.06) / 0.62));
      if (a <= 0) { cell.data[i] = cell.data[i + 1] = cell.data[i + 2] = cell.data[i + 3] = 0; continue; }
      // the colour with its brightness divided out, then pulled toward deep amber where the light is faint
      const k = 1 / Math.max(v, 1e-3), edge = (1 - a) * (1 - a);
      cell.data[i] = Math.round(255 * Math.min(1, R * k) * (1 - 0.1 * edge));
      cell.data[i + 1] = Math.round(255 * Math.min(1, G * k) * (1 - 0.42 * edge));
      cell.data[i + 2] = Math.round(255 * Math.min(1, B * k) * (1 - 0.8 * edge));
      cell.data[i + 3] = Math.round(255 * a);
      if (a > 0.5) lit++;
    }
    // fade the cell's own edges out, in case a glow runs to them
    for (let y = 0; y < cell.height; y++) for (let x = 0; x < cell.width; x++) {
      const m = Math.min(x, y, cell.width - 1 - x, cell.height - 1 - y);
      if (m < 14) cell.data[(y * cell.width + x) * 4 + 3] = Math.round(cell.data[(y * cell.width + x) * 4 + 3] * (m / 14));
    }
    save(`charge_arc_${r * ARCS.cols + c}`, resize(cell, ARCS.w, ARCS.h), [150, 205, 215]);
    console.log(`    arc ${r * ARCS.cols + c}: ${lit} bright pixels`);
  }
}
// The seesaw puzzle (seesaw_parts): its plank, lying level with a cloud cushion at each end, and its rock.
// The plank is the wide piece. The build prints each piece's width against its height, and how far down
// the plank's picture the top of the bare board is (Renderer.kt lines the board's top up with where she lands).
const SEESAW = { plank: 'seesaw_plank', rock: 'seesaw_rock', plankH: 84, rockH: 104 };
if (want('seesaw') && have('seesaw_parts')) {
  console.log('seesaw_parts');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'seesaw_parts.png')), { soft: true }));
  const shapes = largestShapes(sheet, 2);
  if (shapes.length !== 2) console.log(`  WARNING expected 2 pieces, found ${shapes.length}`);
  shapes.sort((a, b) => b.w / b.h - a.w / a.h);
  shapes.forEach((sh, i) => {
    const cut = cutMasked(sheet, sh);
    const h = i === 0 ? SEESAW.plankH : SEESAW.rockH;
    const out = resize(cut, Math.round(cut.width * h / cut.height), h);
    save(i === 0 ? SEESAW.plank : SEESAW.rock, out);
    console.log(`    ${i === 0 ? 'plank' : 'rock'} from ${sh.w}x${sh.h} at (${sh.x}, ${sh.y}): width ${(sh.w / sh.h).toFixed(3)} of its height`);
    if (i === 0) {
      // the bare board, read a third of the way along (clear of the cushions and of the band in the middle)
      const x = Math.round(out.width * 0.33);
      let top = 0, bottom = out.height - 1;
      while (top < out.height && out.data[(top * out.width + x) * 4 + 3] < 128) top++;
      while (bottom > top && out.data[(bottom * out.width + x) * 4 + 3] < 128) bottom--;
      console.log(`    board top ${(top / out.height).toFixed(3)} and bottom ${((bottom + 1) / out.height).toFixed(3)} of its height`);
    }
  });
}
if (want('keeper') && have('keeper_faces')) {
  console.log('keeper_faces');
  const sheet = cleanGlass(keyMagenta(readPng(path.join(RAW, 'keeper_faces.png')), { soft: true }));
  const n = KEEPER.faces.length;
  // the heads may touch (a tuft against the next helmet): split the row at the emptiest column between each pair
  const colSum = new Float64Array(sheet.width);
  for (let y = 0; y < sheet.height; y++) for (let x = 0; x < sheet.width; x++) colSum[x] += sheet.data[(y * sheet.width + x) * 4 + 3];
  const cuts = [0];
  for (let k = 1; k < n; k++) {
    const guess = Math.round(sheet.width * k / n);
    let best = guess;
    for (let x = guess - 60; x <= guess + 60; x++) if (colSum[x] < colSum[best]) best = x;
    cuts.push(best);
  }
  cuts.push(sheet.width);
  // (the largest shape in each column: the soft key leaves specks of film near the edges of the sheet)
  const heads = KEEPER.faces.map((_, k) => {
    const iso = isolate(sheet, cuts[k], cuts[k + 1]);
    const sh = largestShapes(iso, 1)[0];
    for (let px = 0; px < sh.mask.length; px++) if (!sh.mask[px]) iso.data[px * 4 + 3] = 0;
    return { img: iso, b: { x: sh.x, y: sh.y, w: sh.w, h: sh.h } };
  });
  // every head on the first one's box, shifted to the best overlap of their silhouettes
  const ref = heads[0];
  const solid = (h, x, y) => x >= 0 && y >= 0 && x < sheet.width && y < sheet.height && h.img.data[(y * sheet.width + x) * 4 + 3] > 60;
  const scale = KEEPER.faceH / ref.b.h;
  heads.forEach((h, k) => {
    let best = { score: -1, dx: 0, dy: 0 };
    if (k > 0) for (let dy = -14; dy <= 14; dy++) for (let dx = -14; dx <= 14; dx++) {
      let inter = 0, uni = 0;
      for (let y = 0; y < ref.b.h; y += 3) for (let x = 0; x < ref.b.w; x += 3) {
        const a = solid(ref, ref.b.x + x, ref.b.y + y), b2 = solid(h, h.b.x + x + dx, h.b.y + y + dy);
        if (a && b2) inter++; if (a || b2) uni++;
      }
      if (inter / uni > best.score) best = { score: inter / uni, dx, dy };
    }
    const pad = Math.round(KEEPER.pad / scale);
    const cut = crop(h.img, h.b.x + best.dx - pad, h.b.y + best.dy - pad, ref.b.w + pad * 2, ref.b.h + pad * 2);
    save(KEEPER.faces[k], resize(cut, Math.round(cut.width * scale), Math.round(cut.height * scale)));
    console.log(`    columns ${cuts[k]}-${cuts[k + 1]}, box ${h.b.w}x${h.b.h}${k > 0 ? `, shifted (${best.dx}, ${best.dy}), overlap ${best.score.toFixed(3)}` : ''}`);
  });
}

// ---- Hot air balloons: 2x2, each cut so its round envelope is the same circle in every sprite -----
// The envelope is what she bounces off, so the game needs to know where it is: in the output its centre
// is at (HOTAIR.cx, HOTAIR.cy) and its radius is HOTAIR.r pixels (see GameArt.kt). The envelope is
// taken as a circle as wide as the sprite's widest row, touching the top of the sprite.
const HOTAIR = { w: 256, h: 336, cx: 128, cy: 124, r: 116 };
if (want('hotair') && have('hotair')) {
  console.log('hotair');
  const sheet = keyMagenta(readPng(path.join(RAW, 'hotair.png')));
  grid(sheet, 2, 2).forEach((cell) => {
    const b = bounds(sheet, 40, { x: cell.x0, y: cell.y0, w: cell.x1 - cell.x0, h: cell.y1 - cell.y0 });
    const only = isolate(sheet, cell.x0, cell.x1, cell.y0, cell.y1);
    const k = HOTAIR.r / (b.w / 2); // output pixels per sheet pixel
    const cut = crop(only, Math.round(b.x + b.w / 2 - HOTAIR.cx / k), Math.round(b.y + b.w / 2 - HOTAIR.cy / k), Math.round(HOTAIR.w / k), Math.round(HOTAIR.h / k));
    save(`hotair_${cell.r * 2 + cell.c + 1}`, resize(cut, HOTAIR.w, HOTAIR.h));
  });
}

// ---- Hoop (hoop runs): one wide ring, cut so the middle of the ring is the middle of the image -----
// The ring is an ellipse seen from a low angle, with pennants hanging below it. Its widest row is the
// ellipse's centre line; the cut is made symmetric about that row, so the game can place the sprite's
// centre on the hoop and scale its full width to the hoop's rim.
if (want('hoop') && have('hoop')) {
  console.log('hoop');
  const sheet = keyMagenta(readPng(path.join(RAW, 'hoop.png')));
  const b = bounds(sheet, 40);
  let widest = 0, centre = b.y;
  for (let y = b.y; y < b.y + b.h; y++) {
    let x0 = -1, x1 = -1;
    for (let x = b.x; x < b.x + b.w; x++) if (sheet.data[(y * sheet.width + x) * 4 + 3] > 40) { if (x0 < 0) x0 = x; x1 = x; }
    if (x1 - x0 > widest) { widest = x1 - x0; centre = y; }
  }
  const half = Math.max(centre - b.y, b.y + b.h - centre) + 6;
  const cut = crop(sheet, b.x - 4, centre - half, b.w + 8, half * 2);
  // The polished far rim and the lantern's glow were painted reflecting the magenta background.
  // Nothing on the hoop is meant to be pink or red, so pull those (red and blue both above green, or
  // red far above green) to brass.
  for (let i = 0; i < cut.data.length; i += 4) {
    const r = cut.data[i], g = cut.data[i + 1], bl = cut.data[i + 2];
    if (cut.data[i + 3] > 0 && ((r > g + 8 && bl > g + 8) || r > g * 1.7)) { cut.data[i + 1] = Math.max(g, Math.round(r * 0.72)); cut.data[i + 2] = Math.round(Math.min(bl, r * 0.34)); }
  }
  const scale = 640 / cut.width;
  save('hoop', resize(cut, 640, Math.round(cut.height * scale)));
}

// ---- Gates: a post for each world -------------------------------------------------------------
// The same post stands at both ends (it is symmetrical, and mirrored its light would come from the wrong side); the game
// hangs the rope and the flags itself (drawGates in Markers.kt), from the rings under the lantern. All are cut to one
// height, from the tip of the finial to the foot of the rock, with the pillar in the middle.
const POST = { h: 700, w: 214 };
if (want('gate') && have('gate_posts')) {
  console.log('gate_posts');
  const sheet = keyMagenta(readPng(path.join(RAW, 'gate_posts.png')));
  grid(sheet, 1, 5).forEach((cell, i) => {
    const b = bounds(sheet, 40, { x: cell.x0, y: 0, w: cell.x1 - cell.x0, h: sheet.height });
    // (the middle of the pillar, not of what hangs from it)
    let left = 0, right = 0;
    for (let y = Math.round(b.y + b.h * 0.5); y < b.y + b.h * 0.6; y++) { let x = b.x; while (sheet.data[(y * sheet.width + x) * 4 + 3] < 128) x++; left += x; x = b.x + b.w; while (sheet.data[(y * sheet.width + x) * 4 + 3] < 128) x--; right += x; }
    const rows = Math.ceil(b.y + b.h * 0.6) - Math.round(b.y + b.h * 0.5), middle = (left + right) / 2 / rows;
    const w = Math.round((b.h + 8) * POST.w / POST.h);
    save(`gate_post_${i}`, resize(crop(sheet, Math.round(middle - w / 2), b.y - 4, w, b.h + 8), POST.w, POST.h));
  });
}

// The gate post of Space: the Moon's in cream, with brass fittings and roof, blue banners, and blue steel under it.
if (want('gate') || want('post_space')) {
  console.log('gate_post_space');
  const post = readPng(path.join(OUT, 'gate_post_1.png')), H = post.height, src = Uint8ClampedArray.from(post.data);
  const ease = (a, b, v) => { const k = Math.max(0, Math.min(1, (v - a) / (b - a))); return k * k * (3 - 2 * k); };
  // (from the picture as it was: what is blue in it is a banner or a panel; the fittings are told by their height)
  const blue = (o) => ease(0.035, 0.10, (src[o + 2] - src[o]) / (Math.max(src[o], src[o + 1], src[o + 2]) + 1));
  const lit = (x, y) => ease(0.115, 0.135, y / H) * (1 - ease(0.205, 0.225, y / H)) * ease(0.32, 0.36, x / post.width) * (1 - ease(0.64, 0.68, x / post.width));
  const brass = (y) => 1 - ease(0.31, 0.325, y / H) + ease(0.645, 0.66, y / H) * (1 - ease(0.80, 0.83, y / H)), under = (y) => ease(0.80, 0.83, y / H);
  enamel(post, ['3A2F3C', 'CDB88F', 'FFFBEC'], (x, y, d, o) => 0.9 * (1 - blue(o)));
  enamel(post, ['4E2A0C', 'C98F36', 'FFF0BE'], (x, y, d, o) => 0.9 * brass(y) * (1 - blue(o)) * (1 - lit(x, y)));
  enamel(post, ['0E1734', '4A639A', 'E2ECFA'], (x, y, d, o) => 0.9 * under(y));
  enamel(post, ['0E1A40', '3E63AC', 'E8F2FF'], (x, y, d, o) => 0.9 * blue(o) * (1 - under(y)));
  save('gate_post_space', post);
}

// ---- What art/blender/orbit_sky.py and station.py made for the menus: the globe of Space, and Low Orbit's keepsake ----
if (want('orbit')) {
  console.log('orbit');
  const square = (name, out, room) => {
    const img = readPng(path.join(RAW, 'render', `${name}.png`)), b = bounds(img, 12, { x: 0, y: 0, w: img.width, h: img.height }), side = Math.round(Math.max(b.w, b.h) * room);
    save(name, resize(crop(img, Math.round(b.x + b.w / 2 - side / 2), Math.round(b.y + b.h / 2 - side / 2), side, side), out, out));
  };
  square('planet_space', 256, 1.02); square('keepsake_orbit', 192, 1.06);
}

// ---- The solid things rendered with Blender ('sky'; the skies themselves are cut by sky.mjs) -----------------------------
// The clouds and the turning stars come from Blender (art/blender/render.sh), already cut out.
/** The steps of a turn, [cols] to a row, each [cell] pixels square, in one picture. */
// (a cell is square unless its height is given; the renders are numbered, or named by [names])
function turnSheet(kind, steps, cols, cell, tall = cell, names = null) {
  const rows = Math.ceil(steps / cols), out = { width: cols * cell, height: rows * tall, data: new Uint8ClampedArray(cols * rows * cell * tall * 4) };
  for (let i = 0; i < steps; i++) {
    const s = resize(readPng(path.join(RAW, 'render', `${kind}_${names ? names[i] : String(i).padStart(2, '0')}.png`)), cell, tall);
    for (let y = 0; y < tall; y++) out.data.set(s.data.subarray(y * cell * 4, (y + 1) * cell * 4), ((Math.floor(i / cols) * tall + y) * out.width + (i % cols) * cell) * 4);
  }
  return out;
}
const VAPOUR = ['tower', 'broad', 'plump', 'low', 'wave', 'streak_a', 'streak_b', 'heap_a', 'heap_b', 'heap_c', 'heap_d'];
if (want('sky')) {
  console.log('sky');
  const drawn = (name) => fs.existsSync(path.join(RAW, 'render', `${name}.png`));
  for (const name of VAPOUR) if (drawn(name)) save(`vapour_${name}`, readPng(path.join(RAW, 'render', `${name}.png`)), [40, 40, 60]);
  if (drawn('star_23')) save('star_turn', turnSheet('star', 24, 6, 96));
  if (drawn('bigstar_23')) save('bigstar_turn', turnSheet('bigstar', 24, 6, 128));
  // a hoop for each world (art/blender/hoop.py; drawn in Hoops.kt): the far half over the near one, and rows of pennants and lamps
  const HOOPS = ['earth', 'space', 'moon', 'mars', 'storm', 'frost'];
  if (drawn('hoop_frost_lamp') && drawn('hoop_space_lamp')) {
    HOOPS.forEach((w, i) => save(`hoop_ring_${i}`, turnSheet(`hoop_${w}`, 2, 1, 560, 180, ['back', 'front'])));
    save('hoop_flags', turnSheet('hoop', 96, 16, 72, 72, HOOPS.flatMap((w) => Array.from({ length: 16 }, (_, k) => `${w}_flag_${String(k).padStart(2, '0')}`))));
    save('hoop_lamps', turnSheet('hoop', 6, 6, 64, 96, HOOPS.map((w) => `${w}_lamp`)));
  }
  // vapour and fire (art/blender/air_*.py and fire.py; drawn in Vapour.kt)
  const steps = (n) => Array.from({ length: n }, (_, k) => String(k).padStart(2, '0'));
  if (drawn('air_puff_c_07')) save('air_puffs', turnSheet('air_puff', 24, 8, 96, 96, ['a', 'b', 'c'].flatMap((p) => steps(8).map((k) => `${p}_${k}`))));
  if (drawn('air_ring_07')) save('air_ring', turnSheet('air_ring', 8, 4, 192));
  for (const name of ['launcher_base', 'launcher_plate', 'launcher_spring', 'launcher_gold', 'seesaw_wood', 'seesaw_cushions', 'seesaw_rock']) if (drawn(`air_${name}`)) save(`air_${name}`, readPng(path.join(RAW, 'render', `air_${name}.png`)));
  for (const name of ['tail_a', 'tail_b']) if (drawn(`fire_${name}_11`)) save(`fire_${name}`, turnSheet(`fire_${name}`, 12, 6, 192, 384));
  if (drawn('fire_jet_11')) save('fire_jet', turnSheet('fire_jet', 12, 12, 72, 224));
  // small solid things (art/blender/bits.py; drawn in Solids.kt)
  if (drawn('bits_ice_11')) {
    save('bits_balloon', turnSheet('bits_balloon', 8, 4, 112, 144));
    save('bits_scrap', turnSheet('bits_scrap', 8, 4, 48));
    save('bits_paper', turnSheet('bits_paper', 12, 6, 48));
    save('bits_seed', turnSheet('bits_seed', 8, 4, 64));
    save('bits_ice', turnSheet('bits_ice', 12, 6, 48));
    save('bits_dust', turnSheet('bits_dust', 3, 3, 48, 48, ['a', 'b', 'c']));
  }
}

// ---- Recolour masks for scarves and jackets -----------------------------------------------
// The shop sells scarf and jacket colours. Rather than repainting her, each sprite that shows the
// scarf or the jacket gets a mask: the same pixels in neutral grey (shading kept, colour removed).
// The game draws the mask over the sprite, multiplied by the chosen colour (see drawRig in Renderer.kt).
// Masks are cut from the finished sprites, so they line up pixel for pixel.
function hsv(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn;
  let h = 0;
  if (d) { h = mx === r ? ((g - b) / d) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; h *= 60; if (h < 0) h += 360; }
  return [h, mx ? d / mx : 0, mx];
}
function ramp(a, b, x) { return Math.max(0, Math.min(1, (x - a) / (b - a))); }
// 0..1 membership. The scarf is a strong orange; skin is a paler, redder orange and the belt a darker one.
// (There is no skin on the torso pieces, so the cowl can be matched loosely, its pale inner rim too.)
const isCowl = (h, s, v) => ramp(23, 28, h) * ramp(62, 54, h) * ramp(0.46, 0.56, s) * ramp(0.4, 0.52, v);
// On the result card's poses it is a redder, deeper orange. Only its saturation tells it from skin and hair there, and its place from the belt.
const isOopsCowl = (h, s, v) => ramp(11, 15, h) * ramp(44, 38, h) * ramp(0.62, 0.7, s) * ramp(0.24, 0.36, v);
// ... and her jacket there is a cooler green.
const isOopsJacket = (h, s, v) => ramp(42, 54, h) * ramp(190, 178, h) * ramp(0.05, 0.1, s);
// The jacket is a muted sage green; nothing else on her is green.
const isJacket = (h, s, v) => ramp(47, 53, h) * ramp(150, 140, h) * ramp(0.14, 0.2, s);

/**
 * Builds a grey mask of the pixels `test` accepts. With `seed` ([x, y] in pixels) only the connected
 * patch nearest the seed is kept (the scarf at her neck, not the belt). `maxY` (0..1) limits the region, and so does `box` (left, top, right, bottom in pixels).
 */
function recolourMask(img, test, { seed = null, maxY = 1, box = null } = {}) {
  const { width: W, height: H, data } = img;
  const m = new Float32Array(W * H), val = new Float32Array(W * H);
  for (let p = 0; p < W * H; p++) {
    if (data[p * 4 + 3] < 8 || Math.floor(p / W) > H * maxY) continue;
    if (box && (p % W < box[0] || p % W > box[2] || Math.floor(p / W) < box[1] || Math.floor(p / W) > box[3])) continue;
    const [h, s, v] = hsv(data[p * 4], data[p * 4 + 1], data[p * 4 + 2]);
    m[p] = test(h, s, v); val[p] = v;
  }
  let keep = null;
  if (seed) {
    let start = -1, best = Infinity;
    for (let p = 0; p < W * H; p++) if (m[p] >= 0.5) { const d = (p % W - seed[0]) ** 2 + (Math.floor(p / W) - seed[1]) ** 2; if (d < best) { best = d; start = p; } }
    keep = new Uint8Array(W * H);
    if (start >= 0) {
      const stack = [start]; keep[start] = 1;
      while (stack.length) {
        const p = stack.pop(), x = p % W, y = (p - x) / W;
        for (const [dx, dy] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
          const nx = x + dx, ny = y + dy;
          if (nx < 0 || ny < 0 || nx >= W || ny >= H) continue;
          const q = ny * W + nx;
          if (!keep[q] && m[q] >= 0.5) { keep[q] = 1; stack.push(q); }
        }
      }
      // take the soft edge pixels around the patch too
      const grown = new Uint8Array(keep);
      for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) {
        if (keep[y * W + x]) continue;
        search: for (let dy = -2; dy <= 2; dy++) for (let dx = -2; dx <= 2; dx++) {
          const nx = x + dx, ny = y + dy;
          if (nx >= 0 && ny >= 0 && nx < W && ny < H && keep[ny * W + nx]) { grown[y * W + x] = 1; break search; }
        }
      }
      keep = grown;
    }
  }
  const vals = [];
  for (let p = 0; p < W * H; p++) if (m[p] >= 0.9 && (!keep || keep[p])) vals.push(val[p]);
  vals.sort((a, b) => a - b);
  const mid = vals.length ? vals[Math.floor(vals.length * 0.6)] : 1;
  const out = { width: W, height: H, data: new Uint8ClampedArray(W * H * 4) };
  let n = 0;
  for (let p = 0; p < W * H; p++) {
    if (m[p] <= 0 || (keep && !keep[p])) continue;
    const g = Math.min(1, (val[p] / mid) * 0.84) * 255;
    out.data[p * 4] = out.data[p * 4 + 1] = out.data[p * 4 + 2] = g;
    out.data[p * 4 + 3] = data[p * 4 + 3] * m[p];
    n++;
  }
  return { mask: out, pixels: n };
}

/** For review: the sprite with its mask laid over it in a test colour. */
function recoloured(img, mask, [r, g, b]) {
  const out = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data) };
  for (let o = 0; o < out.data.length; o += 4) {
    const a = mask.data[o + 3] / 255;
    if (!a) continue;
    const k = mask.data[o] / 255;
    out.data[o] = out.data[o] * (1 - a) + r * k * a; out.data[o + 1] = out.data[o + 1] * (1 - a) + g * k * a; out.data[o + 2] = out.data[o + 2] * (1 - a) + b * k * a;
  }
  return out;
}

if (want('masks') || want('oops') || !only.length) {
  console.log('masks');
  const JOBS = [
    ['part_torso', 'scarf', isCowl, { seed: [80, 30], maxY: 0.4 }],
    ['part_torso', 'jacket', isJacket, {}],
    ['part_upperarm', 'jacket', isJacket, {}],
    ['part_forearm', 'jacket', isJacket, {}],
    ['part_torso_front', 'scarf', isCowl, { seed: [90, 40], maxY: 0.4 }],
    ['part_torso_front', 'jacket', isJacket, {}],
    // (inside the ice her jacket is blue, and stays as it was painted)
    ...Object.entries(oopsScarf).flatMap(([name, where]) => [[name, 'scarf', isOopsCowl, where], ...(name === 'oops_frozen' ? [] : [[name, 'jacket', isOopsJacket, {}]])]),
  ];
  const tests = { scarf: [196, 48, 62], jacket: [126, 74, 146] };
  const reviewed = {};
  for (const [name, kind, test, opts] of JOBS) {
    const file = path.join(OUT, `${name}.png`);
    if (!fs.existsSync(file)) continue;
    const img = readPng(file);
    const { mask, pixels } = recolourMask(img, test, opts);
    writePng(path.join(OUT, `${name}_${kind}.png`), mask);
    console.log(`  ${name}_${kind}.png ${pixels} px`);
    reviewed[name] = recoloured(reviewed[name] ?? img, mask, tests[kind]);
  }
  for (const [name, img] of Object.entries(reviewed)) writePng(path.join(REVIEW, `recolour_${name}.png`), flatten(img, [70, 110, 120]));
}

// ---- Packing ----------------------------------------------------------------------------------
// At a high quality with their edges untouched. (The skies are packed by art/sky.mjs, and their flat pictures by art/flat.sh.)
const jobs = [];
const fresh = (src, dst) => !fs.existsSync(dst) || fs.statSync(src).mtimeMs > fs.statSync(dst).mtimeMs;
// (her whole-body paintings and the one gate for every world are still cut, but the game does without them)
const RETIRED = /^(pose_|gate\.)/;
for (const file of fs.readdirSync(OUT).filter((f) => f.endsWith('.png') && !RETIRED.test(f))) {
  const src = path.join(OUT, file), dst = path.join(GAME, file.replace(/\.png$/, '.webp'));
  if (fresh(src, dst)) jobs.push(['-q', '94', '-alpha_q', '100', src, dst]);
}
if (jobs.length) {
  const run = promisify(execFile);
  const queue = [...jobs];
  await Promise.all(Array.from({ length: Math.max(1, os.cpus().length - 2) }, async () => {
    for (let job; (job = queue.shift());) {
      const dst = job.pop();
      await run('cwebp', ['-quiet', '-m', '6', '-sharp_yuv', ...job, '-o', dst]);
    }
  }));
}
const packed = fs.readdirSync(GAME).filter((f) => f.endsWith('.webp'));
console.log(`packed ${jobs.length} pictures; all ${packed.length} are ${(packed.reduce((n, f) => n + fs.statSync(path.join(GAME, f)).size, 0) / 1e6).toFixed(1)} MB`);
