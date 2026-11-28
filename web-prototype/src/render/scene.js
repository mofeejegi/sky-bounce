// Presentation state: camera, effects, character animation and decorative scenery.
// Consumes simulation events; never mutates the run. Uses its own RNG so visuals never touch layout RNG.

import { PICKUP_STYLE, rgb } from './palette.js';

const SCARF_LINKS = 7;
const SCARF_LEN = 5.2;

function visualRng(seed) {
  let s = seed >>> 0;
  return () => { s = (s * 1103515245 + 12345) >>> 0; return s / 4294967296; };
}

export function createScene(run) {
  const rand = visualRng(97);
  const cloudLayer = (count, factor, scale, alpha, front = false) => Array.from({ length: count }, () => ({
    x: rand() * 960 - 100, y: rand() * 1600, speed: (rand() * 6 + 3) * (rand() < 0.5 ? -1 : 1),
    factor, scale: scale * (0.7 + rand() * 0.6), alpha, front,
    puffs: Array.from({ length: 5 + Math.floor(rand() * 3) }, (_, k, arr) => ({
      dx: (k - 3) * 22 + rand() * 10, dy: -Math.sin((k / 6) * Math.PI) * 14 - rand() * 8, r: 16 + rand() * 16,
    })),
  }));
  const scene = {
    rand,
    time: 0,
    cam: 0,
    shake: 0,
    flash: 0,
    flashColor: rgb('#ffffff'),
    particles: [],
    popups: [],
    ghosts: [],
    trail: [],
    beds: new Map(),
    banner: { text: '', t: 99 },
    lastStatus: run.status,
    player: {
      squash: 0, squashAmp: 0, squashT: 99, flip: 0, flipTarget: 0, blink: 0, nextBlink: 2.5, face: 1,
      scarf: Array.from({ length: SCARF_LINKS }, () => ({ x: run.player.x, y: run.player.y, px: run.player.x, py: run.player.y })),
      ghostTimer: 0, dashTime: 99,
    },
    clouds: [...cloudLayer(9, 0.18, 0.6, 0.55), ...cloudLayer(7, 0.42, 1, 0.85), ...cloudLayer(4, 1.3, 1.7, 0.32, true)],
    stars: Array.from({ length: 140 }, () => ({ x: rand() * 760, y: rand() * 1400, r: rand() * 1.3 + 0.3, tw: rand() * 6.28 })),
    islands: Array.from({ length: 7 }, (_, k) => ({ x: 80 + rand() * 600, y: -900 - k * 240 - rand() * 80, w: 70 + rand() * 80, flip: rand() < 0.5 ? -1 : 1, tree: rand() < 0.7 })),
    streaks: Array.from({ length: 22 }, () => ({ x: rand() * 760, y: rand(), len: 30 + rand() * 70, speed: 0.6 + rand() * 0.8 })),
    reducedMotion: false,
  };
  return scene;
}

export function resetScene(scene, run) {
  scene.particles.length = 0;
  scene.popups.length = 0;
  scene.ghosts.length = 0;
  scene.trail.length = 0;
  scene.beds.clear();
  scene.flash = 0;
  scene.shake = 0;
  const pl = scene.player;
  pl.flip = pl.flipTarget = 0;
  pl.squash = pl.squashAmp = 0;
  pl.squashT = 99;
  for (const s of pl.scarf) { s.x = s.px = run.player.x; s.y = s.py = run.player.y; }
}

// ---- Effects ------------------------------------------------------------------

function puff(scene, x, y, color, n, spread = 1) {
  for (let k = 0; k < n; k++) {
    scene.particles.push({ kind: 'dust', x, y, vx: (scene.rand() - 0.5) * 140 * spread, vy: -scene.rand() * 40 - 10, life: 1, decay: 1.4 + scene.rand(), r: 4 + scene.rand() * 5, color });
  }
}
function sparks(scene, x, y, color, n, speed = 260, kind = 'spark') {
  for (let k = 0; k < n; k++) {
    const a = scene.rand() * Math.PI * 2, s = speed * (0.35 + scene.rand() * 0.75);
    scene.particles.push({ kind, x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s - 60, life: 1, decay: 1.2 + scene.rand() * 0.8, r: 2 + scene.rand() * 2.5, color, rot: scene.rand() * 6.28, spin: (scene.rand() - 0.5) * 12 });
  }
}
function ring(scene, x, y, color, angle = 0, flat = 0.32, max = 90, width = 3) {
  scene.particles.push({ kind: 'ring', x, y, angle, flat, color, life: 1, decay: 1.8, r: 8, max, width });
}
function popup(scene, x, y, text, color) {
  scene.popups.push({ x, y, text, color, life: 1 });
}

/** Turns simulation events into visual effects. */
export function applyEvents(scene, run, events) {
  const pl = scene.player;
  for (const e of events) {
    switch (e.type) {
      case 'started':
        resetScene(scene, run);
        scene.banner = { text: 'THE LOWLANDS', t: 0 };
        break;
      case 'landed': {
        const bed = run.platforms.find((b) => b.i === e.bed);
        const angle = bed ? bed.a : 0;
        scene.beds.set(e.bed, { amp: e.charged ? 1.45 : e.perfect ? 1.1 : 0.85, t: 0, along: e.along });
        pl.squashAmp = Math.min(0.42, 0.18 + e.impact / 2600);
        pl.squashT = 0;
        const footY = e.y + 12;
        puff(scene, e.x, footY, rgb('#ffffff'), e.perfect ? 7 : 5);
        ring(scene, e.x, footY, e.perfect ? rgb('#ffe08a') : rgb('#ffffff'), angle, 0.3, e.perfect ? 120 : 80);
        if (e.perfect) {
          sparks(scene, e.x, footY, rgb('#ffd56b'), 10 + e.combo * 3, 240, 'star');
          popup(scene, e.x, e.y - 40, e.combo > 1 ? `PERFECT ×${e.combo}` : 'PERFECT', rgb('#f2b13d'));
          if (e.combo >= 3) pl.flipTarget += Math.PI * 2 * (run.player.vx < 0 ? -1 : 1);
        }
        if (e.charged) {
          sparks(scene, e.x, footY, rgb('#ffcf5a'), 22, 380);
          scene.shake = Math.max(scene.shake, 7);
          scene.flash = Math.max(scene.flash, 0.22); scene.flashColor = rgb('#fff1c4');
          popup(scene, e.x, e.y - 62, 'CHARGED!', rgb('#e09a2c'));
        } else if (e.bedType === 'power') {
          sparks(scene, e.x, footY, rgb('#ffcf6b'), 10, 220);
          scene.shake = Math.max(scene.shake, 3);
        }
        break;
      }
      case 'pickup': {
        const style = PICKUP_STYLE[e.kind];
        sparks(scene, e.x, e.y, style.light, 16, 260, 'star');
        sparks(scene, e.x, e.y, style.color, 14, 200);
        ring(scene, e.x, e.y, style.color, 0, 1, 70, 4);
        scene.flash = Math.max(scene.flash, 0.14); scene.flashColor = style.light;
        const label = e.kind === 'balloon' && e.converted ? '+1 CHARGE · BOOST' : style.name;
        popup(scene, e.x, e.y - 46, label, style.color);
        break;
      }
      case 'rescue':
        for (let k = 0; k < 12; k++) {
          scene.particles.push({ kind: 'dust', x: e.x + (scene.rand() - 0.5) * 12, y: e.y + 14, vx: (scene.rand() - 0.5) * 80, vy: 120 + scene.rand() * 120, life: 1, decay: 1.6, r: 5 + scene.rand() * 5, color: rgb('#ffe7b8') });
        }
        ring(scene, e.x, e.y + 12, rgb('#ffd38a'), 0, 0.35, 60, 3);
        popup(scene, e.x, e.y - 40, 'SECOND WIND', rgb('#e6a24c'));
        break;
      case 'dash':
        pl.dashTime = 0;
        sparks(scene, e.x, e.y, rgb('#7fe0ec'), 14, 200);
        scene.shake = Math.max(scene.shake, 3);
        break;
      case 'balloonSaved':
        sparks(scene, e.x, e.y, rgb('#ffb3d4'), 26, 320, 'confetti');
        ring(scene, e.x, e.y, rgb('#e38ab5'), 0, 1, 120, 5);
        scene.flash = Math.max(scene.flash, 0.25); scene.flashColor = rgb('#ffe3f0');
        scene.shake = Math.max(scene.shake, 6);
        popup(scene, e.x, e.y - 50, 'BALLOON SAVE!', rgb('#d26f9e'));
        break;
      case 'wall':
        if (e.speed > 120) puff(scene, e.x, e.y, rgb('#ffffff'), 3, 0.4);
        break;
      case 'zone':
        scene.banner = { text: e.name, t: 0 };
        sparks(scene, run.player.x, run.player.y, rgb('#ffffff'), 18, 260, 'confetti');
        break;
      case 'runEnded':
        scene.shake = Math.max(scene.shake, 5);
        break;
      default:
    }
  }
}

// ---- Per-frame update -----------------------------------------------------------

/**
 * Advances visual state by `dt` real seconds.
 * view: { H, playerX, playerY, playing, timeScale }
 */
export function updateScene(scene, run, dt, view) {
  const motion = scene.reducedMotion ? 0 : 1;
  const sdt = dt * view.timeScale;
  scene.time += sdt;
  const { playerX: px, playerY: py } = view;

  // Camera: frames the highest landing, follows falls to reveal recovery beds.
  let target = Math.min(-run.topLevel * run.cfg.gap, py + 40);
  if (py > scene.cam + view.H * 0.4) target = py - view.H * 0.35;
  if (run.status === 'ready') target = 0;
  scene.cam += (target - scene.cam) * Math.min(1, sdt * 3);

  scene.shake = Math.max(0, scene.shake - dt * 18) * motion;
  scene.flash = Math.max(0, scene.flash - dt * 1.6) * motion;
  scene.banner.t += dt;

  // Bed wobble
  for (const [i, v] of scene.beds) { v.t += sdt; if (v.t > 2.5) scene.beds.delete(i); }

  // Character
  const pl = scene.player;
  // Closed-form damped wobble: stable at any frame time (an explicit spring blew up on long frames).
  pl.squashT += dt;
  pl.squash = pl.squashAmp * Math.exp(-9 * pl.squashT) * Math.cos(16 * pl.squashT);
  const flipDelta = pl.flipTarget - pl.flip;
  pl.flip += flipDelta * Math.min(1, dt * 5.5);
  if (Math.abs(flipDelta) < 0.01) { pl.flip = pl.flipTarget = 0; }
  if (Math.abs(run.player.vx) > 30) pl.face = run.player.vx > 0 ? 1 : -1;
  pl.nextBlink -= dt;
  if (pl.nextBlink < 0) { pl.blink = 0.14; pl.nextBlink = 2 + scene.rand() * 3; }
  pl.blink = Math.max(0, pl.blink - dt);
  pl.dashTime += dt;
  if (pl.dashTime < 0.35) {
    pl.ghostTimer -= dt;
    if (pl.ghostTimer <= 0) { pl.ghostTimer = 0.03; scene.ghosts.push({ x: px, y: py, life: 1 }); }
  }
  for (const g of scene.ghosts) g.life -= dt * 3.2;
  scene.ghosts = scene.ghosts.filter((g) => g.life > 0);

  // Scarf: verlet rope anchored at the neck, dragged by air and wind.
  const anchorX = px - pl.face * 2, anchorY = py - 7;
  const scarf = pl.scarf;
  scarf[0].x = anchorX; scarf[0].y = anchorY;
  const wind = run.topLevel >= run.cfg.windFromLevel ? Math.sin(run.time * run.cfg.windRate) * run.cfg.windAmp : 0;
  for (let k = 1; k < scarf.length; k++) {
    const s = scarf[k];
    const vx = (s.x - s.px) * 0.9, vy = (s.y - s.py) * 0.9;
    s.px = s.x; s.py = s.y;
    const flutter = Math.sin(scene.time * 11 - k * 1.1) * (4 + k * 1.6) * motion;
    s.x += vx + (wind * 0.6 - pl.face * 6) * dt + flutter * dt;
    s.y += vy + 700 * dt * dt;
  }
  for (let iter = 0; iter < 3; iter++) {
    for (let k = 1; k < scarf.length; k++) {
      const a = scarf[k - 1], b = scarf[k];
      const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || 1;
      const diff = (d - SCARF_LEN) / d;
      if (k === 1) { b.x -= dx * diff; b.y -= dy * diff; }
      else { a.x += dx * diff * 0.5; a.y += dy * diff * 0.5; b.x -= dx * diff * 0.5; b.y -= dy * diff * 0.5; }
    }
    scarf[0].x = anchorX; scarf[0].y = anchorY;
  }

  // Trail
  if (view.playing) {
    scene.trail.push({ x: px, y: py });
    if (scene.trail.length > 26) scene.trail.shift();
  }

  // Particles
  for (const q of scene.particles) {
    q.life -= q.decay * dt;
    if (q.kind === 'ring') { q.r += (q.max - q.r) * Math.min(1, dt * 7); continue; }
    q.x += q.vx * sdt;
    q.y += q.vy * sdt;
    q.vy += (q.kind === 'dust' ? -20 : q.kind === 'confetti' ? 160 : 420) * sdt;
    q.vx *= Math.exp(-(q.kind === 'dust' ? 3 : 1.2) * sdt);
    if (q.rot != null) q.rot += q.spin * sdt;
  }
  scene.particles = scene.particles.filter((q) => q.life > 0);
  if (scene.particles.length > 600) scene.particles.splice(0, scene.particles.length - 600);
  for (const t of scene.popups) { t.life -= dt * 0.9; t.y -= 34 * dt; }
  scene.popups = scene.popups.filter((t) => t.life > 0);
}

/** Visual mat depression for a bed: damped spring after each landing. */
export function bedWobble(scene, index) {
  const v = scene.beds.get(index);
  if (!v) return { depth: 0, along: 0 };
  return { depth: v.amp * Math.exp(-4.5 * v.t) * Math.cos(15 * v.t), along: v.along };
}
