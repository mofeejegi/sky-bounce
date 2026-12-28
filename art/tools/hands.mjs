// Her hands on the sheet oops_c. They were painted on the wrong arms: a right hand on the near (left) arm, and a left
// one on the far (right) arm. The hand of the near arm is the clearest, so it is used for both: turned over for the
// near arm, and as it is for the far one. Each is bent at the wrist, from the way its cuff points to the way it hangs.
// All of it is in pixels of the sheet, which must be keyed already.
const near = (l) => l.map(([x, y]) => [870 + x / 4, 670 + y / 4]);
const far = (l) => l.map(([x, y]) => [1370 + x / 4, 460 + y / 4]);
/** Where the hand to copy leaves its cuff, and the way it points from there. */
const FROM = { at: near([[270, 290]])[0], angle: 104 };
const HANDS = [
  { // the near arm: her left
    hand: near([[200, 242], [230, 238], [270, 241], [310, 254], [352, 283], [336, 356], [520, 356], [520, 1040], [0, 1040], [0, 330], [180, 313], [189, 305]]),
    cuff: near([[168, 256], [196, 230], [230, 224], [274, 227], [318, 242], [362, 272], [384, 308], [382, 340], [344, 347], [300, 340], [240, 324], [188, 306]]),
    front: near([[120, 100], [470, 100], [470, 380], [420, 380], [382, 315], [352, 283], [310, 254], [270, 241], [230, 238], [200, 242], [172, 264], [120, 290]]),
    at: near([[270, 290]])[0], from: 104, to: 86, over: 60, size: 1, mirror: true,
  },
  { // the far arm: her right
    hand: far([[262, 151], [300, 153], [345, 180], [640, 180], [640, 880], [200, 880], [200, 335], [257, 326], [257, 298], [215, 286], [192, 276], [192, 235], [205, 195], [230, 168]]),
    cuff: far([[256, 138], [300, 138], [340, 160], [336, 200], [310, 260], [262, 318], [206, 312], [180, 292], [178, 230], [194, 186], [222, 156]]),
    front: far([[0, 0], [400, 60], [352, 150], [338, 163], [300, 146], [262, 151], [230, 168], [205, 195], [192, 235], [196, 290], [215, 312], [258, 330], [200, 400], [0, 400]]),
    at: far([[246, 212]])[0], from: 34, to: 97, over: 74, size: 0.92, mirror: false,
  },
];
const inside = (p, x, y) => {
  let c = false;
  for (let i = 0, j = p.length - 1; i < p.length; j = i++) if ((p[i][1] > y) !== (p[j][1] > y) && x < (p[j][0] - p[i][0]) * (y - p[i][1]) / (p[j][1] - p[i][1]) + p[i][0]) c = !c;
  return c;
};
/** How much of the pixel at (x, y) is inside the shape, from 0 to 1. */
const share = (p, x, y) => { let n = 0; for (let j = 0; j < 4; j++) for (let i = 0; i < 4; i++) if (inside(p, x + (i + 0.5) / 4, y + (j + 0.5) / 4)) n++; return n / 16; };
const RAD = Math.PI / 180, INK = [104, 68, 46]; // the shade inside a cuff

export function putHandsRight(img) {
  const W = img.width, src = new Uint8ClampedArray(img.data);
  // the hand to copy, alone
  const own = new Float32Array(src.length);
  const box = (p, pad) => [Math.floor(Math.min(...p.map((q) => q[0]))) - pad, Math.floor(Math.min(...p.map((q) => q[1]))) - pad, Math.ceil(Math.max(...p.map((q) => q[0]))) + pad, Math.ceil(Math.max(...p.map((q) => q[1]))) + pad].map((v, i) => Math.max(0, Math.min(v, (i % 2 ? img.height : W) - 1)));
  { const [x0, y0, x1, y1] = box(HANDS[0].hand, 1);
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) { const i = (y * W + x) * 4, a = src[i + 3] / 255 * share(HANDS[0].hand, x, y); own[i] = src[i] * a; own[i + 1] = src[i + 1] * a; own[i + 2] = src[i + 2] * a; own[i + 3] = a; } }
  const look = (x, y, c) => { x -= 0.5; y -= 0.5; const X = Math.floor(x), Y = Math.floor(y), u = x - X, v = y - Y; if (X < 0 || Y < 0 || X >= W - 1 || Y >= img.height - 1) return 0; const i = (Y * W + X) * 4 + c; return (own[i] * (1 - u) + own[i + 4] * u) * (1 - v) + (own[i + W * 4] * (1 - u) + own[i + W * 4 + 4] * u) * v; };
  const dx = Math.cos(FROM.angle * RAD), dy = Math.sin(FROM.angle * RAD);
  for (const h of HANDS) {
    // the line the new hand is laid along
    const line = []; { let [x, y] = h.at; const step = 0.25;
      for (let s = 0; s > -16; s -= step) { line.unshift([x, y, h.from * RAD, s]); x -= Math.cos(h.from * RAD) * step; y -= Math.sin(h.from * RAD) * step; }
      [x, y] = h.at;
      for (let s = step; s < 215; s += step) { const k = Math.min(1, s / h.over), a = (h.from + (h.to - h.from) * k * k * (3 - 2 * k)) * RAD; x += Math.cos(a) * step; y += Math.sin(a) * step; line.push([x, y, a, s]); } }
    const [x0, y0, x1, y1] = box([...h.hand, ...line], 60);
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) {
      const i = (y * W + x) * 4; let b = null, best = 1e9;
      const away = share(h.hand, x, y), keep = share(h.front, x, y);
      const cx = x + 0.5, cy = y + 0.5;
      for (const p of line) { const d = (cx - p[0]) ** 2 + (cy - p[1]) ** 2; if (d < best) { best = d; b = p; } }
      let hand = [0, 0, 0, 0];
      if (best < 62 * 62) {
        const t = ((cx - b[0]) * -Math.sin(b[2]) + (cy - b[1]) * Math.cos(b[2])) / h.size * (h.mirror ? -1 : 1), s = (b[3] + (cx - b[0]) * Math.cos(b[2]) + (cy - b[1]) * Math.sin(b[2])) / h.size;
        const X = FROM.at[0] + dx * s - dy * t, Y = FROM.at[1] + dy * s + dx * t;
        hand = [0, 1, 2, 3].map((c) => look(X, Y, c) * (1 - keep));
      }
      if (!away && !hand[3]) continue;
      // what is left of the arm with its old hand gone, and the shade in the cuff where the hand was
      const a0 = src[i + 3] / 255 * (1 - away), ink = away * share(h.cuff, x, y);
      const base = [0, 1, 2].map((c) => src[i + c] * a0 + INK[c] * ink), a = a0 + ink;
      const A = hand[3] + a * (1 - hand[3]);
      for (let c = 0; c < 3; c++) img.data[i + c] = A > 0 ? Math.round((hand[c] + base[c] * (1 - hand[3])) / A) : 0;
      img.data[i + 3] = Math.round(255 * A);
    }
  }
  return img;
}
