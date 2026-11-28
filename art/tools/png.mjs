// Minimal dependency-free PNG codec + image helpers for the sprite pipeline (Node 18+).
// Supports 8-bit RGB / RGBA / greyscale / palette, non-interlaced input; always writes RGBA.
import zlib from 'node:zlib';
import fs from 'node:fs';

const SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0; }
  return t;
})();
function crc32(buf) { let c = 0xffffffff; for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; }

/** Reads a PNG file into { width, height, data: Uint8ClampedArray RGBA }. */
export function readPng(file) {
  const buf = fs.readFileSync(file);
  if (!buf.subarray(0, 8).equals(SIG)) throw new Error(`${file}: not a PNG`);
  let pos = 8, width = 0, height = 0, depth = 0, type = 0, interlace = 0, palette = null, trns = null;
  const idat = [];
  while (pos < buf.length) {
    const len = buf.readUInt32BE(pos), kind = buf.toString('latin1', pos + 4, pos + 8), body = buf.subarray(pos + 8, pos + 8 + len);
    if (kind === 'IHDR') { width = body.readUInt32BE(0); height = body.readUInt32BE(4); depth = body[8]; type = body[9]; interlace = body[12]; }
    else if (kind === 'PLTE') palette = body;
    else if (kind === 'tRNS') trns = body;
    else if (kind === 'IDAT') idat.push(body);
    else if (kind === 'IEND') break;
    pos += 12 + len;
  }
  if (depth !== 8 || interlace !== 0) throw new Error(`${file}: unsupported PNG (depth ${depth}, interlace ${interlace})`);
  const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[type];
  const raw = zlib.inflateSync(Buffer.concat(idat));
  const stride = width * channels;
  const px = new Uint8Array(stride * height);
  for (let y = 0; y < height; y++) {
    const f = raw[y * (stride + 1)], row = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1)), out = px.subarray(y * stride, (y + 1) * stride);
    const up = y ? px.subarray((y - 1) * stride, y * stride) : null;
    for (let i = 0; i < stride; i++) {
      const a = i >= channels ? out[i - channels] : 0, b = up ? up[i] : 0, c = up && i >= channels ? up[i - channels] : 0;
      let v = row[i];
      if (f === 1) v += a; else if (f === 2) v += b; else if (f === 3) v += (a + b) >> 1;
      else if (f === 4) { const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); v += pa <= pb && pa <= pc ? a : pb <= pc ? b : c; }
      out[i] = v & 255;
    }
  }
  const data = new Uint8ClampedArray(width * height * 4);
  for (let i = 0, n = width * height; i < n; i++) {
    const o = i * 4, s = i * channels;
    if (type === 6) { data[o] = px[s]; data[o + 1] = px[s + 1]; data[o + 2] = px[s + 2]; data[o + 3] = px[s + 3]; }
    else if (type === 2) { data[o] = px[s]; data[o + 1] = px[s + 1]; data[o + 2] = px[s + 2]; data[o + 3] = 255; }
    else if (type === 0) { data[o] = data[o + 1] = data[o + 2] = px[s]; data[o + 3] = 255; }
    else if (type === 4) { data[o] = data[o + 1] = data[o + 2] = px[s]; data[o + 3] = px[s + 1]; }
    else { const p = px[s] * 3; data[o] = palette[p]; data[o + 1] = palette[p + 1]; data[o + 2] = palette[p + 2]; data[o + 3] = trns && px[s] < trns.length ? trns[px[s]] : 255; }
  }
  return { width, height, data };
}

export function writePng(file, img) {
  const { width, height, data } = img;
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (stride + 1)] = 1; // Sub filter
    for (let i = 0; i < stride; i++) raw[y * (stride + 1) + 1 + i] = (data[y * stride + i] - (i >= 4 ? data[y * stride + i - 4] : 0)) & 255;
  }
  const chunk = (kind, body) => {
    const head = Buffer.alloc(8); head.writeUInt32BE(body.length, 0); head.write(kind, 4, 'latin1');
    const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(Buffer.concat([head.subarray(4), body])), 0);
    return Buffer.concat([head, body, crc]);
  };
  const ihdr = Buffer.alloc(13); ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4); ihdr[8] = 8; ihdr[9] = 6;
  fs.writeFileSync(file, Buffer.concat([SIG, chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]));
}

const smooth = (a, b, x) => { const t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); };

/**
 * Removes a flat magenta (#FF00FF) key background in place and un-mixes edge pixels.
 * `soft` keeps translucent gradients (clouds, glows); otherwise edges are tightened for solid sprites.
 */
export function keyMagenta(img, { soft = false } = {}) {
  const d = img.data;
  const [t0, t1] = soft ? [0.03, 0.97] : [0.22, 0.7];
  for (let o = 0; o < d.length; o += 4) {
    let r = d[o] / 255, g = d[o + 1] / 255, b = d[o + 2] / 255;
    const m = Math.min(r, b) - g; // 1 for pure magenta, <= 0 for anything without a magenta cast
    const a = soft ? 1 - Math.max(0, Math.min(1, (m - t0) / (t1 - t0))) : 1 - smooth(t0, t1, m);
    if (a <= 0.004) { d[o] = d[o + 1] = d[o + 2] = d[o + 3] = 0; continue; }
    if (a < 1) { r = (r - (1 - a)) / a; g = g / a; b = (b - (1 - a)) / a; }
    const spill = Math.min(r, b) - g; // residual magenta cast on edges
    if (spill > 0) { r -= spill; b -= spill; }
    d[o] = r * 255; d[o + 1] = g * 255; d[o + 2] = b * 255; d[o + 3] = a * 255;
  }
  return img;
}

export function crop(img, x0, y0, w, h) {
  const out = { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) };
  for (let y = 0; y < h; y++) {
    const sy = y0 + y;
    if (sy < 0 || sy >= img.height) continue;
    for (let x = 0; x < w; x++) {
      const sx = x0 + x;
      if (sx < 0 || sx >= img.width) continue;
      const s = (sy * img.width + sx) * 4, o = (y * w + x) * 4;
      out.data[o] = img.data[s]; out.data[o + 1] = img.data[s + 1]; out.data[o + 2] = img.data[s + 2]; out.data[o + 3] = img.data[s + 3];
    }
  }
  return out;
}

/** Bounding box of pixels with alpha above `threshold` inside an optional region. */
export function bounds(img, threshold = 24, region = { x: 0, y: 0, w: img.width, h: img.height }) {
  let x0 = Infinity, y0 = Infinity, x1 = -1, y1 = -1;
  for (let y = region.y; y < region.y + region.h; y++) for (let x = region.x; x < region.x + region.w; x++) {
    if (img.data[(y * img.width + x) * 4 + 3] > threshold) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
  }
  return x1 < 0 ? null : { x: x0, y: y0, w: x1 - x0 + 1, h: y1 - y0 + 1 };
}

/** Splits a row/column of sprites by finding empty gaps in the alpha projection. Returns pixel ranges. */
export function findRuns(img, axis, count, region = { x: 0, y: 0, w: img.width, h: img.height }, threshold = 40) {
  const len = axis === 'x' ? region.w : region.h;
  const filled = new Array(len).fill(0);
  for (let y = region.y; y < region.y + region.h; y++) for (let x = region.x; x < region.x + region.w; x++) {
    if (img.data[(y * img.width + x) * 4 + 3] > threshold) filled[axis === 'x' ? x - region.x : y - region.y]++;
  }
  const minFill = 2;
  let runs = [];
  for (let i = 0, start = -1; i <= len; i++) {
    const on = i < len && filled[i] >= minFill;
    if (on && start < 0) start = i;
    if (!on && start >= 0) { runs.push([start, i]); start = -1; }
  }
  // merge runs separated by tiny gaps until only `count` remain; drop specks
  runs = runs.filter(([a, b]) => b - a > len * 0.01);
  while (runs.length > count) {
    let best = 0, gap = Infinity;
    for (let i = 0; i < runs.length - 1; i++) { const g = runs[i + 1][0] - runs[i][1]; if (g < gap) { gap = g; best = i; } }
    runs.splice(best, 2, [runs[best][0], runs[best + 1][1]]);
  }
  if (runs.length < count) runs = Array.from({ length: count }, (_, i) => [Math.floor((i * len) / count), Math.floor(((i + 1) * len) / count)]);
  const base = axis === 'x' ? region.x : region.y;
  return runs.map(([a, b]) => [a + base, b + base]);
}

/** Area-averaging resize with premultiplied alpha. */
export function resize(img, w, h) {
  const out = { width: w, height: h, data: new Uint8ClampedArray(w * h * 4) };
  const sx = img.width / w, sy = img.height / h;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const x0 = x * sx, x1 = (x + 1) * sx, y0 = y * sy, y1 = (y + 1) * sy;
    let r = 0, g = 0, b = 0, a = 0, wsum = 0;
    for (let yy = Math.floor(y0); yy < Math.min(img.height, Math.ceil(y1)); yy++) {
      const wy = Math.min(yy + 1, y1) - Math.max(yy, y0);
      for (let xx = Math.floor(x0); xx < Math.min(img.width, Math.ceil(x1)); xx++) {
        const wgt = wy * (Math.min(xx + 1, x1) - Math.max(xx, x0));
        const s = (yy * img.width + xx) * 4, al = img.data[s + 3] / 255;
        r += img.data[s] * al * wgt; g += img.data[s + 1] * al * wgt; b += img.data[s + 2] * al * wgt; a += al * wgt; wsum += wgt;
      }
    }
    const o = (y * w + x) * 4;
    if (a > 0) { out.data[o] = r / a; out.data[o + 1] = g / a; out.data[o + 2] = b / a; }
    out.data[o + 3] = (a / wsum) * 255;
  }
  return out;
}

/** Pads an image with transparent pixels. */
export function pad(img, left, top, right, bottom) {
  return crop(img, -left, -top, img.width + left + right, img.height + top + bottom);
}

/** Composites `src` over a solid background colour (for review sheets). */
export function flatten(img, [br, bg, bb]) {
  const out = { width: img.width, height: img.height, data: new Uint8ClampedArray(img.data.length) };
  for (let o = 0; o < img.data.length; o += 4) {
    const a = img.data[o + 3] / 255;
    out.data[o] = img.data[o] * a + br * (1 - a); out.data[o + 1] = img.data[o + 1] * a + bg * (1 - a); out.data[o + 2] = img.data[o + 2] * a + bb * (1 - a); out.data[o + 3] = 255;
  }
  return out;
}

/**
 * Finds the `count` largest connected shapes (by opaque pixels) and returns them left to right as
 * { x, y, w, h, mask } where mask[i] is 1 for pixels of that shape. Small detached bits (a scarf tip,
 * a stray speck) are attached to the shape whose bounding box contains or is nearest to them.
 */
export function largestShapes(img, count, threshold = 40) {
  const { width: W, height: H, data } = img;
  const label = new Int32Array(W * H).fill(-1);
  const shapes = [];
  const stack = [];
  for (let start = 0; start < W * H; start++) {
    if (label[start] !== -1 || data[start * 4 + 3] <= threshold) continue;
    const id = shapes.length;
    const s = { id, n: 0, x0: W, y0: H, x1: 0, y1: 0 };
    label[start] = id; stack.push(start);
    while (stack.length) {
      const p = stack.pop(), x = p % W, y = (p - x) / W;
      s.n++; if (x < s.x0) s.x0 = x; if (x > s.x1) s.x1 = x; if (y < s.y0) s.y0 = y; if (y > s.y1) s.y1 = y;
      for (const q of [p - 1, p + 1, p - W, p + W]) {
        if (q < 0 || q >= W * H || label[q] !== -1) continue;
        if ((q === p - 1 && x === 0) || (q === p + 1 && x === W - 1)) continue;
        if (data[q * 4 + 3] > threshold) { label[q] = id; stack.push(q); }
      }
    }
    shapes.push(s);
  }
  const big = [...shapes].sort((a, b) => b.n - a.n).slice(0, count).sort((a, b) => (a.x0 + a.x1) - (b.x0 + b.x1));
  const owner = new Int32Array(shapes.length).fill(-1);
  big.forEach((b, i) => { owner[b.id] = i; });
  for (const s of shapes) {
    if (owner[s.id] !== -1 || s.n < 12) continue;
    const cx = (s.x0 + s.x1) / 2, cy = (s.y0 + s.y1) / 2;
    let best = -1, bestD = Infinity;
    big.forEach((b, i) => {
      const dx = Math.max(b.x0 - cx, 0, cx - b.x1), dy = Math.max(b.y0 - cy, 0, cy - b.y1), d = Math.hypot(dx, dy);
      if (d < bestD) { bestD = d; best = i; }
    });
    if (bestD < 40) owner[s.id] = best;
  }
  return big.map((b, i) => {
    const mask = new Uint8Array(W * H);
    for (let p = 0; p < W * H; p++) if (label[p] !== -1 && owner[label[p]] === i) mask[p] = 1;
    return { x: b.x0, y: b.y0, w: b.x1 - b.x0 + 1, h: b.y1 - b.y0 + 1, mask };
  });
}
