// Synthesizes every sound in the game: the sound effects and the music loop.
// Usage: node audio/build.mjs
// Output: shared/src/commonMain/composeResources/files/audio/*.wav (16-bit mono, 32 kHz).
//
// Nothing is sampled or downloaded: each sound is built here from sine partials and filtered noise,
// so the result is the same on every run. To replace a sound with a recording, drop a 16-bit PCM WAV
// of the same name into the output folder (and remove it from this script, or it is overwritten).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const OUT = path.join(HERE, '..', 'shared', 'src', 'commonMain', 'composeResources', 'files', 'audio');
fs.mkdirSync(OUT, { recursive: true });

const SR = 32000;
const TAU = Math.PI * 2;
const hz = (midi) => 440 * 2 ** ((midi - 69) / 12);

// ---------------------------------------------------------------- building blocks

/** Seeded noise, so every build writes identical files. */
function rng(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296 * 2 - 1;
  };
}

const buffer = (seconds) => new Float32Array(Math.ceil(seconds * SR));

/** Fast attack, exponential decay with time constant `tau` seconds. */
const pluck = (tau, attack = 0.003) => (t) => Math.min(1, t / attack) * Math.exp(-t / tau);
/** Rises over `a`, holds, and falls over the last `r` seconds of the note. */
const swell = (a, r) => (t, dur) => Math.min(1, t / a) * Math.min(1, Math.max(0, (dur - t) / r));
/** A smooth hump over the whole note. */
const hump = (t, dur) => Math.sin(Math.PI * Math.min(1, t / dur)) ** 1.5;

/**
 * Adds a note made of sine partials. `freq` is Hz or a function of time; `partials` is
 * [[multiple, level, decay-speed-up]]: higher partials can die away faster, like a struck bar.
 * With `wrap` the note runs round the end of the buffer back to its start (for a seamless loop).
 */
function tone(out, at, dur, freq, env, { partials = [[1, 1]], gain = 1, wrap = false } = {}) {
  const n0 = Math.round(at * SR);
  const n = Math.round(dur * SR);
  const phase = partials.map(() => 0);
  for (let i = 0; i < n; i++) {
    const t = i / SR;
    const f = typeof freq === 'function' ? freq(t) : freq;
    const e = env(t, dur) * gain;
    let s = 0;
    for (let h = 0; h < partials.length; h++) {
      const [mult, level, faster = 0] = partials[h];
      phase[h] += (TAU * f * mult) / SR;
      s += Math.sin(phase[h]) * level * (faster ? Math.exp(-t * faster) : 1);
    }
    let k = n0 + i;
    if (wrap) k %= out.length; else if (k >= out.length) break;
    out[k] += s * e;
  }
}

/**
 * Adds filtered noise through a state-variable filter. `cutoff` is Hz or a function of time,
 * `mode` is 'low', 'band' or 'high', `q` the resonance.
 */
function noise(out, at, dur, cutoff, env, { mode = 'band', q = 1, gain = 1, seed = 1, wrap = false } = {}) {
  const rnd = rng(seed);
  const n0 = Math.round(at * SR);
  const n = Math.round(dur * SR);
  let low = 0, band = 0;
  for (let i = 0; i < n; i++) {
    const t = i / SR;
    // the filter runs twice per sample, which keeps it stable for cutoffs up to about a third of the sample rate
    const fc = Math.min(SR * 0.3, typeof cutoff === 'function' ? cutoff(t) : cutoff);
    const f = 2 * Math.sin((Math.PI * fc) / (SR * 2));
    const input = rnd();
    let high = 0;
    for (let pass = 0; pass < 2; pass++) {
      high = input - low - band / q;
      band += f * high;
      low += f * band;
    }
    const s = mode === 'low' ? low : mode === 'high' ? high : band;
    let k = n0 + i;
    if (wrap) k %= out.length; else if (k >= out.length) break;
    out[k] += s * env(t, dur) * gain;
  }
}

/** Slides exponentially from `a` to `b` Hz with time constant `tau`. */
const glide = (a, b, tau) => (t) => b + (a - b) * Math.exp(-t / tau);
/** Slides from `a` to `b` Hz over `dur` seconds, evenly in pitch. */
const sweep = (a, b, dur) => (t) => a * (b / a) ** Math.min(1, t / dur);

/**
 * A small room: four damped comb filters and two all-pass filters. With `loop` the buffer is run
 * through twice and the second pass kept, so the tail of the end is already sounding at the start.
 */
function reverb(x, wet, { loop = false, decay = 0.8 } = {}) {
  const scale = SR / 44100;
  const combs = [1116, 1188, 1277, 1356].map((d) => ({ buf: new Float32Array(Math.round(d * scale)), i: 0, lp: 0 }));
  const alls = [556, 441].map((d) => ({ buf: new Float32Array(Math.round(d * scale)), i: 0 }));
  const out = new Float32Array(x.length);
  for (let pass = 0; pass < (loop ? 2 : 1); pass++) {
    for (let n = 0; n < x.length; n++) {
      let s = 0;
      for (const c of combs) {
        const y = c.buf[c.i];
        c.lp = y * 0.6 + c.lp * 0.4; // lose a little treble on every trip round
        c.buf[c.i] = x[n] + c.lp * decay;
        c.i = (c.i + 1) % c.buf.length;
        s += y;
      }
      s *= 0.25;
      for (const a of alls) {
        const y = a.buf[a.i];
        a.buf[a.i] = s + y * 0.5;
        a.i = (a.i + 1) % a.buf.length;
        s = y - s * 0.5;
      }
      out[n] = x[n] + s * wet;
    }
  }
  return out;
}

/** Scales to a peak level, rounds off anything that would clip, and fades the very ends. */
function finish(x, peak, { fade = 0.004, loop = false } = {}) {
  let max = 0;
  for (const v of x) max = Math.max(max, Math.abs(v));
  const k = max > 0 ? peak / max : 1;
  const out = new Float32Array(x.length);
  const f = Math.round(fade * SR);
  for (let i = 0; i < x.length; i++) {
    let v = x[i] * k;
    if (!loop) v *= Math.min(1, i / f, (x.length - 1 - i) / f);
    out[i] = v;
  }
  return out;
}

function writeWav(name, x) {
  const data = Buffer.alloc(44 + x.length * 2);
  data.write('RIFF', 0); data.writeUInt32LE(36 + x.length * 2, 4); data.write('WAVE', 8);
  data.write('fmt ', 12); data.writeUInt32LE(16, 16); data.writeUInt16LE(1, 20); data.writeUInt16LE(1, 22);
  data.writeUInt32LE(SR, 24); data.writeUInt32LE(SR * 2, 28); data.writeUInt16LE(2, 32); data.writeUInt16LE(16, 34);
  data.write('data', 36); data.writeUInt32LE(x.length * 2, 40);
  let sum = 0, peak = 0;
  for (let i = 0; i < x.length; i++) {
    const v = Math.max(-1, Math.min(1, x[i]));
    sum += v * v; peak = Math.max(peak, Math.abs(v));
    data.writeInt16LE(Math.round(v * 32767), 44 + i * 2);
  }
  fs.writeFileSync(path.join(OUT, `${name}.wav`), data);
  const db = (v) => (20 * Math.log10(Math.max(v, 1e-9))).toFixed(1);
  console.log(`  ${name}.wav ${(x.length / SR).toFixed(2)} s  peak ${db(peak)} dB  rms ${db(Math.sqrt(sum / x.length))} dB`);
  return x;
}

// Partials of a small struck bar or bell: the overtones are not whole multiples and fade first.
const BELL = [[1, 1], [2.76, 0.32, 9], [5.4, 0.14, 16]];
const SOFT = [[1, 1], [2, 0.28, 6], [3, 0.1, 10]];
const WARM = [[1, 1], [2, 0.4], [3, 0.16]];

/** A run of bell notes: [[seconds, midi, level?]]. */
function bells(out, notes, tau, gain, partials = BELL) {
  for (const [at, midi, level = 1] of notes) tone(out, at, tau * 5, hz(midi), pluck(tau), { partials, gain: gain * level });
}

// ---------------------------------------------------------------- sound effects

console.log('sound effects');
const sfx = {};

// Trampoline: a thump from the mat, then the springs ringing up in pitch with a little wobble.
function bounce({ low = 1, bright = 0 } = {}) {
  const x = buffer(0.45);
  tone(x, 0, 0.3, glide(118 * low, 62 * low, 0.05), pluck(0.07), { gain: 0.8 });
  tone(x, 0.004, 0.4, (t) => (196 + 150 * (1 - Math.exp(-t / 0.055)) + 13 * Math.sin(TAU * 21 * t) * Math.exp(-t / 0.12)) * low,
    pluck(0.115, 0.006), { partials: [[1, 1], [2, 0.34], [3, 0.11]], gain: 0.5 });
  noise(x, 0, 0.05, 1300, pluck(0.012, 0.001), { q: 0.9, gain: 0.22, seed: 3 });
  if (bright) tone(x, 0.01, 0.4, 1320, pluck(0.16), { partials: BELL, gain: 0.16 * bright });
  return x;
}
sfx.bounce = finish(bounce(), 0.8);
sfx.bounce_power = finish(bounce({ low: 0.84, bright: 1 }), 0.85);

// Perfect landing: a two-note chime that steps up the scale with the combo.
[0, 2, 4, 7, 9].forEach((step, k) => {
  const x = buffer(0.75);
  bells(x, [[0, 81 + step], [0.055, 88 + step, 0.8]], 0.2, 0.5);
  sfx[`perfect_${k + 1}`] = finish(reverb(x, 0.18), 0.6);
});

// Cloud cushion: a soft, dull "poomf".
{
  const x = buffer(0.4);
  noise(x, 0, 0.35, sweep(900, 240, 0.25), pluck(0.1, 0.012), { mode: 'low', q: 0.8, gain: 0.9, seed: 7 });
  tone(x, 0, 0.3, glide(150, 84, 0.07), pluck(0.085, 0.008), { gain: 0.5 });
  sfx.cushion = finish(x, 0.75);
}

// Hot air balloon: taut fabric, a rubbery note that dips and springs back.
{
  const x = buffer(0.42);
  tone(x, 0, 0.4, (t) => 232 * (1 + 0.55 * Math.exp(-t / 0.018)) + 26 * Math.sin(TAU * 9 * t) * Math.exp(-t / 0.2),
    pluck(0.11, 0.004), { partials: [[1, 1], [2, 0.5], [3, 0.22], [4, 0.08]], gain: 0.6 });
  tone(x, 0, 0.2, glide(96, 70, 0.04), pluck(0.05), { gain: 0.5 });
  noise(x, 0, 0.06, 2200, pluck(0.01, 0.001), { q: 0.7, gain: 0.2, seed: 11 });
  sfx.balloon = finish(x, 0.8);
}

// Stars: one bright pluck per star, up a pentatonic scale as a streak builds.
[84, 86, 88, 91, 93, 96, 98, 100].forEach((midi, k) => {
  const x = buffer(0.4);
  tone(x, 0, 0.38, hz(midi), pluck(0.085, 0.002), { partials: SOFT, gain: 0.5 });
  tone(x, 0, 0.1, hz(midi + 12), pluck(0.02, 0.001), { gain: 0.14 });
  sfx[`star_${k}`] = finish(x, 0.55);
});
{
  const x = buffer(0.9);
  bells(x, [[0, 88], [0.055, 91], [0.11, 96], [0.165, 100, 0.8]], 0.17, 0.4);
  noise(x, 0.02, 0.5, 7000, pluck(0.16, 0.02), { mode: 'high', gain: 0.03, seed: 13 });
  sfx.bigstar = finish(reverb(x, 0.2), 0.65);
}

// Air dash: wind tearing past, falling in pitch.
{
  const x = buffer(0.36);
  noise(x, 0, 0.34, sweep(3000, 480, 0.3), (t, d) => Math.min(1, t / 0.012) * (1 - t / d) ** 1.4, { q: 1.3, gain: 1, seed: 17 });
  tone(x, 0, 0.3, sweep(520, 240, 0.28), (t, d) => Math.min(1, t / 0.02) * (1 - t / d), { gain: 0.1 });
  sfx.dash = finish(x, 0.75);
}

// Boost (second wind): a short, soft puff of air. Deliberately quiet and unpitched: it is used often.
{
  const x = buffer(0.3);
  noise(x, 0, 0.28, sweep(520, 1300, 0.22), (t, d) => Math.min(1, t / 0.035) * (1 - t / d) ** 2.2, { q: 0.7, gain: 1, seed: 19 });
  noise(x, 0, 0.2, 380, (t, d) => Math.min(1, t / 0.03) * (1 - t / d) ** 2, { mode: 'low', gain: 0.35, seed: 21 });
  sfx.boost = finish(x, 0.4, { fade: 0.01 });
}

// Sky hoop: air rushing through a ring, with a single soft bell on top.
{
  const x = buffer(0.7);
  noise(x, 0, 0.3, sweep(700, 2600, 0.24), (t, d) => Math.min(1, t / 0.02) * (1 - t / d) ** 1.6, { q: 1.1, gain: 0.7, seed: 59 });
  bells(x, [[0.02, 86, 0.9], [0.07, 93, 0.6]], 0.16, 0.4, SOFT);
  sfx.hoop = finish(reverb(x, 0.15), 0.6);
}

// Power-up: four quick notes up a chord.
{
  const x = buffer(0.75);
  bells(x, [[0, 79], [0.05, 83], [0.1, 86], [0.15, 91]], 0.13, 0.45, SOFT);
  sfx.pickup = finish(reverb(x, 0.15), 0.65);
}

// Zone gate: a small fanfare that opens out.
{
  const x = buffer(2.0);
  bells(x, [[0, 72], [0.12, 79], [0.24, 84], [0.36, 88], [0.5, 91, 0.7]], 0.42, 0.4);
  tone(x, 0.36, 1.4, hz(60), swell(0.2, 1.0), { partials: WARM, gain: 0.12 });
  tone(x, 0.36, 1.4, hz(67), swell(0.2, 1.0), { partials: WARM, gain: 0.09 });
  sfx.gate = finish(reverb(x, 0.3), 0.7);
}

// Mission complete: a short, tidy jingle.
{
  const x = buffer(1.2);
  bells(x, [[0, 76], [0.09, 79], [0.18, 84], [0.34, 91, 0.9]], 0.24, 0.42, SOFT);
  sfx.mission = finish(reverb(x, 0.22), 0.65);
}

// New personal best: a rising run with a shimmer on top.
{
  const x = buffer(1.9);
  bells(x, [[0, 72], [0.07, 76], [0.14, 79], [0.21, 84], [0.28, 88], [0.35, 91], [0.5, 96, 0.9]], 0.36, 0.38);
  noise(x, 0.3, 1.0, 8000, pluck(0.3, 0.05), { mode: 'high', gain: 0.03, seed: 23 });
  sfx.best = finish(reverb(x, 0.3), 0.7);
}

// Keepsake: slow, glassy notes scattered over a second.
{
  const x = buffer(2.2);
  const rnd = rng(29);
  const scale = [84, 86, 88, 91, 93, 96, 98, 100, 103];
  for (let k = 0; k < 11; k++) {
    const at = k * 0.085 + (rnd() + 1) * 0.012;
    tone(x, at, 1.0, hz(scale[(k * 4 + 2) % scale.length]), pluck(0.3, 0.004), { partials: BELL, gain: 0.3 * (1 - k / 22) });
  }
  sfx.keepsake = finish(reverb(x, 0.35), 0.65);
}

// The fall that ends a run: a note sinking away.
{
  const x = buffer(1.1);
  tone(x, 0, 1.0, sweep(330, 92, 0.9), (t, d) => Math.min(1, t / 0.03) * (1 - t / d) ** 1.3 * (1 + 0.18 * Math.sin(TAU * 6 * t)), { partials: WARM, gain: 0.5 });
  noise(x, 0, 0.9, sweep(1400, 300, 0.8), (t, d) => Math.min(1, t / 0.05) * (1 - t / d) ** 2, { mode: 'low', gain: 0.4, seed: 31 });
  sfx.fall = finish(reverb(x, 0.25), 0.65);
}

// Balloon save: swept back up into the sky.
{
  const x = buffer(0.8);
  tone(x, 0, 0.6, sweep(240, 760, 0.5), (t, d) => Math.min(1, t / 0.03) * (1 - t / d) ** 1.2, { partials: WARM, gain: 0.45 });
  noise(x, 0, 0.6, sweep(400, 2200, 0.5), (t, d) => Math.min(1, t / 0.04) * (1 - t / d) ** 1.3, { q: 1, gain: 0.5, seed: 37 });
  sfx.save = finish(reverb(x, 0.2), 0.7);
}

// Thermal: a long breath of rising air.
{
  const x = buffer(1.7);
  noise(x, 0, 1.6, sweep(260, 1500, 1.4), hump, { q: 0.8, gain: 1, seed: 41 });
  noise(x, 0.1, 1.4, sweep(900, 3600, 1.3), hump, { q: 1.5, gain: 0.25, seed: 43 });
  sfx.thermal = finish(x, 0.6);
}

// Side wall: a small padded knock.
{
  const x = buffer(0.2);
  tone(x, 0, 0.18, glide(150, 84, 0.035), pluck(0.04), { gain: 0.7 });
  noise(x, 0, 0.05, 600, pluck(0.012, 0.001), { mode: 'low', gain: 0.5, seed: 47 });
  sfx.wall = finish(x, 0.6);
}

// Menus: a tap, and two dings for buying something.
{
  const x = buffer(0.09);
  tone(x, 0, 0.08, 1320, pluck(0.014, 0.001), { gain: 0.6 });
  tone(x, 0, 0.08, 660, pluck(0.02, 0.001), { gain: 0.4 });
  sfx.tap = finish(x, 0.5, { fade: 0.002 });
}
{
  const x = buffer(0.7);
  bells(x, [[0, 91], [0.085, 96]], 0.14, 0.5, SOFT);
  sfx.buy = finish(reverb(x, 0.15), 0.6);
}

// A hot air balloon popping: one soft, round pop (not a bang) and a breath of air after it.
{
  const x = buffer(0.3);
  noise(x, 0, 0.05, sweep(2400, 700, 0.04), pluck(0.012, 0.0008), { q: 0.8, gain: 0.7, seed: 31 });
  tone(x, 0, 0.09, glide(520, 150, 0.018), pluck(0.022, 0.001), { gain: 0.55 });
  noise(x, 0.03, 0.24, sweep(1800, 500, 0.2), pluck(0.07, 0.01), { mode: 'low', q: 0.7, gain: 0.16, seed: 32 });
  sfx.pop = finish(x, 0.6);
}

// Crumbling mat: a dry crack as it gives, then a short patter of rubble. Quiet and unpitched.
{
  const x = buffer(0.55);
  noise(x, 0, 0.06, 2100, pluck(0.014, 0.001), { q: 1.2, gain: 0.5, seed: 11 });
  tone(x, 0, 0.2, glide(140, 70, 0.05), pluck(0.06, 0.004), { gain: 0.45 });
  [[0.07, 1500, 0.2], [0.13, 1150, 0.16], [0.21, 900, 0.12], [0.3, 760, 0.08], [0.38, 640, 0.05]].forEach(([at, f, g], k) =>
    noise(x, at, 0.06, f, pluck(0.016, 0.002), { q: 1.4, gain: g, seed: 20 + k }));
  sfx.crumble = finish(x, 0.6);
}

// Bumper, hit in the middle: a round springy note that leaps up, with a small bell on top.
{
  const x = buffer(0.6);
  tone(x, 0, 0.5, (t) => 262 + 262 * (1 - Math.exp(-t / 0.07)) + 10 * Math.sin(TAU * 17 * t) * Math.exp(-t / 0.15),
    pluck(0.16, 0.005), { partials: [[1, 1], [2, 0.3], [3, 0.08]], gain: 0.6 });
  tone(x, 0, 0.2, glide(130, 78, 0.05), pluck(0.06), { gain: 0.5 });
  tone(x, 0.03, 0.5, 1047, pluck(0.2), { partials: BELL, gain: 0.14 });
  sfx.bumper = finish(reverb(x, 0.12), 0.75);
}

// Hail. The warning: a roll of far-off thunder with the first stones pattering down through it.
{
  const x = buffer(1.9);
  noise(x, 0, 1.7, sweep(150, 70, 1.4), hump, { mode: 'low', q: 0.7, gain: 1, seed: 61 });
  for (let k = 0; k < 15; k++) {
    const at = 0.25 + k * 0.088 + (k % 3) * 0.017;
    tone(x, at, 0.07, 2300 + ((k * 7) % 5) * 330, pluck(0.013, 0.0006), { gain: 0.1 + 0.012 * k });
    noise(x, at, 0.04, 4200, pluck(0.007, 0.0005), { q: 1.6, gain: 0.12 + 0.01 * k, seed: 62 + k });
  }
  sfx.hail_warn = finish(reverb(x, 0.2), 0.7);
}
// A stone breaking on a mat or a rock: a tick of ice.
{
  const x = buffer(0.14);
  tone(x, 0, 0.06, 2750, pluck(0.01, 0.0006), { gain: 0.5 });
  noise(x, 0, 0.09, 4600, pluck(0.014, 0.0006), { q: 1.3, gain: 0.5, seed: 81 });
  sfx.hail_tick = finish(x, 0.5);
}
// Smashed by a dash: a bright crack, and splinters of ice falling away.
{
  const x = buffer(0.6);
  noise(x, 0, 0.09, sweep(5200, 1700, 0.05), pluck(0.022, 0.0006), { q: 0.8, gain: 0.8, seed: 82 });
  tone(x, 0, 0.12, glide(330, 120, 0.03), pluck(0.03, 0.001), { gain: 0.45 });
  [[0.02, 3136], [0.06, 2637], [0.1, 3729], [0.16, 2960], [0.23, 3520], [0.31, 2794]].forEach(([at, f], k) =>
    tone(x, at, 0.2, f, pluck(0.045, 0.0008), { gain: 0.24 * 0.8 ** k }));
  sfx.hail_smash = finish(reverb(x, 0.15), 0.7);
}
// On the mist in a thermal: a soft splash.
{
  const x = buffer(0.35);
  noise(x, 0, 0.3, sweep(3400, 1100, 0.2), pluck(0.06, 0.004), { q: 0.7, gain: 0.6, seed: 83 });
  tone(x, 0.01, 0.12, glide(700, 1250, 0.05), pluck(0.03, 0.003), { gain: 0.2 });
  sfx.hail_mist = finish(x, 0.45);
}
// It hits her: a dull knock under the crack of the ice.
{
  const x = buffer(0.5);
  tone(x, 0, 0.3, glide(170, 62, 0.05), pluck(0.09, 0.002), { gain: 0.9 });
  noise(x, 0, 0.07, sweep(3600, 1200, 0.04), pluck(0.018, 0.0006), { q: 0.8, gain: 0.55, seed: 84 });
  tone(x, 0.03, 0.2, 2637, pluck(0.04, 0.001), { gain: 0.14 });
  sfx.hail_hit = finish(reverb(x, 0.1), 0.8);
}

// The front of a gust reaches her: the wind gets up in a moment, holds, and dies away over the time it blows.
{
  const x = buffer(3.4);
  const gust = (peak, at) => (t, d) => Math.min(1, t / at) ** 1.6 * Math.min(1, Math.max(0, (d - t) / (d - at))) ** 1.4 * peak * (1 + 0.16 * Math.sin(t * 7.3) + 0.1 * Math.sin(t * 17.1));
  noise(x, 0, 3.3, (t) => 190 + 420 * Math.exp(-(((t - 0.45) / 0.6) ** 2)) + 40 * Math.sin(t * 5), gust(1, 0.4), { q: 0.7, gain: 0.8, seed: 91 });
  noise(x, 0, 3.0, (t) => 620 + 900 * Math.exp(-(((t - 0.4) / 0.45) ** 2)) + 120 * Math.sin(t * 6.1), gust(1, 0.34), { q: 1.6, gain: 0.3, seed: 92 });
  noise(x, 0, 2.2, (t) => 2600 + 900 * Math.sin(t * 3.1), gust(1, 0.3), { q: 0.8, gain: 0.05, seed: 93 });
  sfx.gust = finish(x, 0.55, { fade: 0.05 });
}
// A sail takes her weight and tears. Full of wind: a deep boom of canvas that throws her. Slack: a soft flop.
for (const full of [true, false]) {
  const x = buffer(0.75);
  tone(x, 0, 0.34, glide(full ? 128 : 104, full ? 58 : 70, 0.06), pluck(full ? 0.11 : 0.06, 0.003), { gain: full ? 0.9 : 0.5 });
  noise(x, 0, 0.16, sweep(full ? 900 : 620, 260, 0.1), pluck(full ? 0.045 : 0.035, 0.002), { q: 0.7, gain: full ? 0.6 : 0.5, seed: 94 });
  if (full) tone(x, 0.01, 0.3, glide(262, 392, 0.05), pluck(0.09, 0.006), { partials: SOFT, gain: 0.2 });
  // the rip: threads going one after another, faster and higher as it runs up the cloth
  const rip = rng(95);
  for (let k = 0; k < 26; k++) { const u = k / 25; noise(x, 0.13 + 0.3 * u ** 0.85 + rip() * 0.006, 0.03, 1500 + 2300 * u, pluck(0.006, 0.0008), { q: 1.1, gain: (full ? 0.24 : 0.17) * (1 - 0.6 * u) * (0.6 + 0.4 * rip()), seed: 100 + k }); }
  sfx[full ? 'sail_full' : 'sail'] = finish(reverb(x, 0.1), full ? 0.8 : 0.6);
}

// The fiend comes after her: two low, sour horn notes a tritone apart over a thud. A warning, not a siren.
{
  const x = buffer(1.1);
  const horn = [[1, 1], [2, 0.5], [3, 0.3], [4, 0.14], [5, 0.07]];
  for (const [at, midi] of [[0, 45], [0.3, 51]]) {
    for (const detune of [-0.004, 0.004]) tone(x, at, 0.5, hz(midi) * (1 + detune), (t, d) => Math.min(1, t / 0.03) * Math.min(1, (d - t) / 0.25), { partials: horn, gain: 0.28 });
  }
  tone(x, 0, 0.3, glide(96, 44, 0.05), pluck(0.09, 0.003), { gain: 0.6 });
  tone(x, 0.3, 0.3, glide(96, 44, 0.05), pluck(0.09, 0.003), { gain: 0.5 });
  sfx.alarm = finish(reverb(x, 0.25), 0.7);
}

// His net sweeping through the air: a quick whoosh that rises and is cut short.
{
  const x = buffer(0.4);
  noise(x, 0, 0.3, sweep(500, 3200, 0.22), (t, d) => Math.sin(Math.PI * Math.min(1, t / d)) ** 2, { q: 1.6, gain: 1, seed: 71 });
  tone(x, 0.16, 0.2, glide(180, 90, 0.04), pluck(0.05, 0.004), { gain: 0.5 });
  sfx.swipe = finish(x, 0.65);
}

// Got away from him: a short bright run up to a held note, the opposite of the two horn notes.
{
  const x = buffer(1.3);
  bells(x, [[0, 76], [0.09, 79], [0.18, 84], [0.3, 88, 1.1]], 0.26, 0.42);
  tone(x, 0.3, 0.8, hz(64), swell(0.05, 0.6), { partials: WARM, gain: 0.12 });
  sfx.escape = finish(reverb(x, 0.3), 0.65);
}

for (const [name, x] of Object.entries(sfx)) writeWav(name, x);

// ---------------------------------------------------------------- music

// Sixteen bars at 96 beats a minute: exactly 40 seconds, written round a loop so that it has no seam.
// Soft pad chords, a kalimba-like pattern of eighth notes, a round bass, a few bell notes for a tune
// and very light percussion. Everything is in C major and built from near-sine tones, to sit quietly
// under the sound effects.
console.log('music');
const BPM = 96;
const BEAT = 60 / BPM;
const BAR = BEAT * 4;
const BARS = 16;
const music = buffer(BAR * BARS);
const W = { wrap: true };

const CHORD = {
  C: { bass: 48, pad: [52, 55, 59, 62], arp: [60, 64, 67, 71, 74] },
  Am: { bass: 45, pad: [52, 55, 57, 60], arp: [57, 60, 64, 67, 72] },
  F: { bass: 41, pad: [53, 57, 60, 64], arp: [60, 65, 69, 72, 76] },
  G: { bass: 43, pad: [50, 55, 59, 62], arp: [59, 62, 67, 71, 74] },
  Em: { bass: 40, pad: [52, 55, 59, 62], arp: [59, 64, 67, 71, 74] },
  Dm: { bass: 38, pad: [50, 53, 57, 60], arp: [57, 62, 65, 69, 72] },
  Gsus: { bass: 43, pad: [50, 55, 60, 62], arp: [60, 62, 67, 72, 74] },
};
const SONG = ['C', 'C', 'Am', 'Am', 'F', 'F', 'G', 'G', 'C', 'Em', 'Am', 'F', 'Dm', 'Gsus', 'C', 'G'];
const PATTERN = [0, 2, 3, 2, 4, 2, 3, 1];
const human = rng(53);

SONG.forEach((name, bar) => {
  const c = CHORD[name];
  const t0 = bar * BAR;
  // pad: three slightly detuned voices per note, swelling in and overlapping the next chord
  for (const midi of c.pad) {
    for (const detune of [-0.0016, 0, 0.0018]) {
      tone(music, t0 - 0.15, BAR + 1.1, hz(midi) * (1 + detune), swell(0.7, 1.2), { partials: [[1, 1], [2, 0.16]], gain: 0.04, ...W });
    }
  }
  // bass: the root on beats 1 and 3, a lighter push before beat 3; overtones so small speakers carry it
  for (const [beat, level, len] of [[0, 1, 1.6], [1.5, 0.5, 0.5], [2, 0.8, 1.6]]) {
    tone(music, t0 + beat * BEAT, len * BEAT + 0.3, hz(c.bass), (t, d) => Math.min(1, t / 0.012) * Math.exp(-t / 0.55) * Math.min(1, (d - t) / 0.1),
      { partials: [[1, 1], [2, 0.5], [3, 0.22], [4, 0.08]], gain: 0.13 * level, ...W });
  }
  // kalimba: eighth notes through the chord, quieter in the first four bars
  const quiet = bar < 4 ? 0.7 : 1;
  PATTERN.forEach((idx, k) => {
    const accent = k % 4 === 0 ? 1 : k % 2 === 0 ? 0.8 : 0.62;
    const at = t0 + k * BEAT / 2 + human() * 0.004;
    tone(music, at, 1.1, hz(c.arp[idx] + 12), pluck(0.2, 0.002), { partials: [[1, 1], [3.0, 0.22, 14], [5.9, 0.07, 30]], gain: 0.11 * accent * quiet, ...W });
  });
  // percussion: a soft kick on 1 and 3, a shaker on every eighth, a rim click on 2 and 4 in the second half
  if (bar >= 2) for (const beat of [0, 2]) tone(music, t0 + beat * BEAT, 0.25, glide(112, 46, 0.035), pluck(0.07, 0.003), { gain: 0.16, ...W });
  for (let k = 0; k < 8; k++) {
    noise(music, t0 + k * BEAT / 2 + human() * 0.003, 0.07, 7200, pluck(k % 2 ? 0.022 : 0.012, 0.002), { mode: 'high', gain: (k % 2 ? 0.03 : 0.016) * quiet, seed: 100 + bar * 8 + k, ...W });
  }
  if (bar >= 8) for (const beat of [1, 3]) noise(music, t0 + beat * BEAT, 0.08, 1900, pluck(0.018, 0.001), { q: 2.5, gain: 0.05, seed: 300 + bar * 2 + beat, ...W });
});

// The tune: [bar, beat, length in beats, midi]. Sparse in the first half, a full phrase in the second.
const TUNE = [
  [4, 2, 2, 81], [5, 0, 2, 79], [5, 2, 2, 76], [6, 2, 2, 74], [7, 0, 2, 79], [7, 2, 1, 74], [7, 3, 1, 71],
  [8, 0, 1.5, 76], [8, 1.5, 0.5, 79], [8, 2, 2, 81], [9, 0, 1.5, 79], [9, 1.5, 0.5, 76], [9, 2, 2, 74],
  [10, 0, 1.5, 72], [10, 1.5, 0.5, 74], [10, 2, 2, 76], [11, 0, 1, 81], [11, 1, 1, 79], [11, 2, 2, 76],
  [12, 0, 1.5, 77], [12, 1.5, 0.5, 76], [12, 2, 2, 74], [13, 0, 1.5, 72], [13, 1.5, 0.5, 74], [13, 2, 2, 79],
  [14, 0, 3, 76], [14, 3, 1, 79], [15, 0, 2, 74], [15, 2, 2, 71],
];
for (const [bar, beat, len, midi] of TUNE) {
  tone(music, bar * BAR + beat * BEAT, len * BEAT + 0.9, hz(midi), pluck(0.3 + len * 0.16, 0.006), { partials: [[1, 1], [2, 0.22, 4], [4.02, 0.07, 12]], gain: 0.13, ...W });
}

const mixed = finish(reverb(music, 0.3, { loop: true, decay: 0.82 }), 0.7, { loop: true });
writeWav('music', mixed);
const seam = Math.abs(mixed[0] - mixed[mixed.length - 1]);
let step = 0;
for (let i = 1; i < mixed.length; i++) step = Math.max(step, Math.abs(mixed[i] - mixed[i - 1]));
console.log(`  loop seam jump ${seam.toFixed(4)} (largest step anywhere ${step.toFixed(4)})`);

// ---------------------------------------------------------------- chase music

// What plays while the fiend is after her: eight bars at 144 beats a minute (13.3 seconds), in A minor,
// the relative minor of the main tune, so it comes in as the same sky turned dark. A bass that never
// stops running in eighth notes, a muted plucked figure in sixteenths that keeps circling the same
// few notes, a low held note with a sour semitone above it, a kick on every beat, and a short stabbing
// tune that climbs a little higher each time. Made of the same near-sine tones as the main loop.
console.log('chase music');
{
  const BPM = 144, BEAT = 60 / BPM, BAR = BEAT * 4;
  const SONG = ['Am', 'Am', 'F', 'E', 'Am', 'Am', 'Dm', 'E'];
  const CHORD = {
    Am: { bass: 33, fig: [69, 72, 76, 72], sour: 58 },
    F: { bass: 29, fig: [69, 72, 77, 72], sour: 54 },
    E: { bass: 28, fig: [68, 71, 76, 71], sour: 53 },
    Dm: { bass: 26, fig: [69, 74, 77, 74], sour: 51 },
  };
  const x = buffer(BAR * SONG.length);
  const W = { wrap: true };
  const human = rng(91);
  SONG.forEach((name, bar) => {
    const c = CHORD[name];
    const t0 = bar * BAR;
    // bass: eighth notes on the root, jumping an octave on the off beats of 2 and 4
    for (let k = 0; k < 8; k++) {
      const up = k === 3 || k === 7 ? 12 : k === 5 ? 7 : 0;
      tone(x, t0 + k * BEAT / 2, BEAT * 0.48, hz(c.bass + 12 + up), (t, d) => Math.min(1, t / 0.006) * Math.exp(-t / 0.16) * Math.min(1, (d - t) / 0.03),
        { partials: [[1, 1], [2, 0.6], [3, 0.3], [4, 0.12]], gain: 0.17 * (k % 2 ? 0.8 : 1), ...W });
    }
    // the low held note and the sour one a semitone above the fifth: slow beating, like something drawing near
    for (const [midi, g] of [[c.bass + 24, 0.05], [c.sour, 0.028], [c.sour + 1, 0.022]]) {
      tone(x, t0 - 0.1, BAR + 0.5, hz(midi), swell(0.3, 0.6), { partials: [[1, 1], [2, 0.2]], gain: g, ...W });
    }
    // the circling figure: muted sixteenths
    for (let k = 0; k < 16; k++) {
      const accent = k % 4 === 0 ? 1 : k % 2 === 0 ? 0.7 : 0.5;
      tone(x, t0 + k * BEAT / 4 + human() * 0.003, 0.3, hz(c.fig[k % 4]), pluck(0.055, 0.002), { partials: [[1, 1], [3.0, 0.2, 18], [5.9, 0.06, 34]], gain: 0.085 * accent, ...W });
    }
    // percussion: a kick on every beat, a tick on every sixteenth, a clap of noise on 2 and 4, and a tumble into each fourth bar's end
    for (let beat = 0; beat < 4; beat++) tone(x, t0 + beat * BEAT, 0.2, glide(120, 44, 0.03), pluck(0.06, 0.002), { gain: 0.2, ...W });
    for (let k = 0; k < 16; k++) noise(x, t0 + k * BEAT / 4 + human() * 0.002, 0.05, 7600, pluck(k % 4 === 2 ? 0.02 : 0.009, 0.001), { mode: 'high', gain: k % 4 === 2 ? 0.03 : 0.014, seed: 500 + bar * 16 + k, ...W });
    for (const beat of [1, 3]) noise(x, t0 + beat * BEAT, 0.09, 1700, pluck(0.022, 0.001), { q: 2.2, gain: 0.07, seed: 700 + bar * 2 + beat, ...W });
    if (bar % 4 === 3) for (let k = 0; k < 6; k++) tone(x, t0 + (3 + k / 6) * BEAT, 0.16, glide(170 - k * 14, 80 - k * 6, 0.04), pluck(0.05, 0.002), { gain: 0.11 + k * 0.012, ...W });
  });
  // the stabbing tune: [bar, beat, length in beats, midi]
  const TUNE = [
    [0, 0, 0.5, 76], [0, 0.75, 0.5, 76], [0, 1.5, 1, 77], [0, 3, 1, 76],
    [1, 0, 0.5, 76], [1, 0.75, 0.5, 76], [1, 1.5, 1, 79], [1, 3, 1, 77],
    [2, 0, 0.5, 77], [2, 0.75, 0.5, 77], [2, 1.5, 1, 81], [2, 3, 1, 77],
    [3, 0, 1.5, 76], [3, 1.5, 0.5, 80], [3, 2, 2, 83],
    [4, 0, 0.5, 81], [4, 0.75, 0.5, 81], [4, 1.5, 1, 84], [4, 3, 1, 81],
    [5, 0, 0.5, 81], [5, 0.75, 0.5, 81], [5, 1.5, 1, 84], [5, 3, 1, 83],
    [6, 0, 0.5, 86], [6, 0.75, 0.5, 86], [6, 1.5, 1, 84], [6, 3, 1, 81],
    [7, 0, 1.5, 80], [7, 1.5, 0.5, 83], [7, 2, 2, 88],
  ];
  for (const [bar, beat, len, midi] of TUNE) {
    tone(x, bar * BAR + beat * BEAT, len * BEAT + 0.35, hz(midi), pluck(0.1 + len * 0.1, 0.004), { partials: [[1, 1], [2, 0.3, 5], [3, 0.14, 9], [4.02, 0.06, 14]], gain: 0.1, ...W });
  }
  const mixed = finish(reverb(x, 0.2, { loop: true, decay: 0.7 }), 0.7, { loop: true });
  writeWav('chase', mixed);
  console.log(`  loop seam jump ${Math.abs(mixed[0] - mixed[mixed.length - 1]).toFixed(4)}`);
}
