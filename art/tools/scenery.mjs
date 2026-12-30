// Cuts painted things out of a flat background, with their edges cleaned of it.
/**
 * Cuts painted scenery out of flat magenta. Violet flowers have magenta in them too, so what is far from the background
 * is left alone. Near it, a pixel that is half clear or has any pink in it (the painting is a little soft there: the
 * background has bled some pixels in) takes its colour from the nearest clean, solid part of the picture.
 */
export function cutScenery(img, leaves = false, green = false) {
  const d = img.data, w = img.width, h = img.height, n = w * h, REACH = 7;
  const pink = new Float32Array(n), far = new Uint8Array(n).fill(255);
  for (let i = 0, o = 0; i < n; i++, o += 4) { pink[i] = (green ? d[o + 1] - Math.max(d[o], d[o + 2]) : Math.min(d[o], d[o + 2]) - d[o + 1]) / 255; if (pink[i] > 0.42) far[i] = 0;
    // (a yellow leaf that some of the background has bled into is salmon, not pink)
    if (leaves && pink[i] < 0.02 && d[o] > 165 && d[o] > d[o + 1] * 1.32) pink[i] = 0.02; }
  // how many pixels from the background each one is, up to REACH
  for (let r = 1; r <= REACH; r++) for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = y * w + x; if (far[i] !== 255) continue;
    if ((x > 0 && far[i - 1] === r - 1) || (x < w - 1 && far[i + 1] === r - 1) || (y > 0 && far[i - w] === r - 1) || (y < h - 1 && far[i + w] === r - 1)) far[i] = r;
  }
  const src = new Uint8ClampedArray(d);
  const clean = (i) => far[i] > 1 && pink[i] < 0.015;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const i = y * w + x, o = i * 4;
    if (pink[i] > 0.85) { d[o] = d[o + 1] = d[o + 2] = d[o + 3] = 0; continue; }
    if (far[i] > REACH) continue;
    if (far[i] <= 2) d[o + 3] = Math.round(255 * (1 - Math.max(0, Math.min(1, (pink[i] - 0.1) / 0.75))));
    if (far[i] > 1 && pink[i] < 0.015) continue;
    for (let r = 2; r <= 10; r += 2) {
      let k = 0, a = 0, b = 0, c = 0;
      for (let j = Math.max(0, y - r); j <= Math.min(h - 1, y + r); j++) for (let q = Math.max(0, x - r); q <= Math.min(w - 1, x + r); q++) {
        const t = j * w + q; if (!clean(t)) continue;
        const near = 1 / (1 + (q - x) ** 2 + (j - y) ** 2); k += near; a += src[t * 4] * near; b += src[t * 4 + 1] * near; c += src[t * 4 + 2] * near;
      }
      if (k > 0.05) { d[o] = a / k; d[o + 1] = b / k; d[o + 2] = c / k; break; }
    }
  }
  return img;
}
