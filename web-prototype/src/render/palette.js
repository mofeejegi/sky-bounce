// Altitude-driven colour palette. Keyframes are blended continuously so climbing feels like a journey
// from a dawn meadow, through golden drift gardens, into a starry upper sky.

const hex = (h) => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16)];

const KEYS = [
  { at: 0, top: '#9fcfc6', mid: '#d8ecdf', low: '#fbf0d4', sun: '#fff4cc', glow: '#ffdf9e', far: '#a3c2b6', near: '#6f9f80', tree: '#4f7d62', cloud: '#fffdf4', shade: '#cfdccd', haze: '#f1edd6', ink: '#355447', star: 0 },
  { at: 90, top: '#8fc2e0', mid: '#d2e8ec', low: '#f7efdc', sun: '#fff5d4', glow: '#ffe4ad', far: '#98b6c4', near: '#7aa596', tree: '#4c7a6c', cloud: '#ffffff', shade: '#cddbe4', haze: '#ecf1e9', ink: '#33505a', star: 0 },
  { at: 145, top: '#ad9fdc', mid: '#f1cdc2', low: '#fde0aa', sun: '#ffe3a0', glow: '#ffc47f', far: '#b09cc4', near: '#bf8b92', tree: '#8f6476', cloud: '#fff6e9', shade: '#e5c3c8', haze: '#f9d9bd', ink: '#5a3f58', star: 0 },
  { at: 235, top: '#36559a', mid: '#7896d0', low: '#d3d6ec', sun: '#f8f5ff', glow: '#c7d3ff', far: '#6c7cb2', near: '#5465a0', tree: '#3f4d86', cloud: '#e9eefc', shade: '#a6b1d8', haze: '#c3cbe8', ink: '#e8ecff', star: 0.3 },
  { at: 460, top: '#111a44', mid: '#2c3c7c', low: '#6872b0', sun: '#eef0ff', glow: '#98a6ff', far: '#3a447c', near: '#2b3568', tree: '#232b58', cloud: '#a0a8d8', shade: '#5c659c', haze: '#5862a0', ink: '#e6e9ff', star: 0.9 },
  { at: 900, top: '#06071b', mid: '#1a1446', low: '#3c2b70', sun: '#ffffff', glow: '#c5a6ff', far: '#2a2350', near: '#1f1a44', tree: '#18143a', cloud: '#6d66a8', shade: '#3d3774', haze: '#3a2e6e', ink: '#efe9ff', star: 1 },
];
const PARSED = KEYS.map((k) => {
  const o = { at: k.at, star: k.star };
  for (const [key, v] of Object.entries(k)) if (typeof v === 'string') o[key] = hex(v);
  return o;
});

export const smooth = (e0, e1, x) => {
  const t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
  return t * t * (3 - 2 * t);
};
export const mixRgb = (a, b, t) => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t];
export const rgba = (c, a = 1) => `rgba(${c[0] | 0},${c[1] | 0},${c[2] | 0},${a})`;
export const rgb = (h) => hex(h);

/** Palette for an altitude in metres (blended between keyframes). */
export function paletteAt(meters) {
  let i = 0;
  while (i < PARSED.length - 2 && meters > PARSED[i + 1].at) i++;
  const a = PARSED[i], b = PARSED[i + 1];
  const t = smooth(a.at, b.at, meters);
  const out = { star: a.star + (b.star - a.star) * t, night: smooth(200, 520, meters), meters };
  for (const key of Object.keys(a)) if (Array.isArray(a[key])) out[key] = mixRgb(a[key], b[key], t);
  return out;
}

export const BED_STYLE = {
  normal: { frame: rgb('#2c6b56'), light: rgb('#6fc19c'), mat: rgb('#203239'), glow: rgb('#8ff0c6') },
  power: { frame: rgb('#b0711f'), light: rgb('#ffd27a'), mat: rgb('#3a2818'), glow: rgb('#ffcf6b') },
  drift: { frame: rgb('#286a91'), light: rgb('#79c4ea'), mat: rgb('#1b3043'), glow: rgb('#8fd8ff') },
  rotate: { frame: rgb('#575c94'), light: rgb('#a9aef0'), mat: rgb('#252943'), glow: rgb('#c0b9ff') },
  // the higher tiers' kinds, as plain colours: the painted versions are in the Compose app
  crumble: { frame: rgb('#a8693f'), light: rgb('#e2b98c'), mat: rgb('#4a4032'), glow: rgb('#f0b878') },
  blink: { frame: rgb('#b9c9cf'), light: rgb('#f2fbff'), mat: rgb('#8fd6dc'), glow: rgb('#bff6ff') },
  bumper: { frame: rgb('#d2542c'), light: rgb('#ffe9c8'), mat: rgb('#203239'), glow: rgb('#ffa86b') },
};

export const PICKUP_STYLE = {
  spring: { color: rgb('#e09a2c'), light: rgb('#ffe1a1'), name: 'CHARGED SPRINGS' },
  dash: { color: rgb('#2f9fb0'), light: rgb('#a8eef5'), name: 'AIR DASH' },
  bubble: { color: rgb('#8179d4'), light: rgb('#dcd8ff'), name: 'SLOW SKY' },
  balloon: { color: rgb('#d26f9e'), light: rgb('#ffd3e6'), name: 'SAFETY BALLOON' },
};

export const CHARACTER = {
  skin: rgb('#f2c9a0'), skinShade: rgb('#d9a57c'), hair: rgb('#2d4a3c'), shirt: rgb('#2f7a62'), shirtLight: rgb('#4fa585'),
  pants: rgb('#2c3e4f'), shoe: rgb('#f6f1e1'), sole: rgb('#c0563b'), scarf: rgb('#ef9a3c'), scarfTip: rgb('#c95b2e'),
  eye: rgb('#1d2a26'), cheek: rgb('#f08f86'), pom: rgb('#f3d27a'),
};
