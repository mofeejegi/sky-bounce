// Springbound simulation core. Pure and engine-independent: no DOM, canvas, audio, storage or timers.
// State is a plain object mutated in place; every observable change is also reported as an event.
//
// Input (normalized, per step):
//   steer:    -1..1  (keyboard/gamepad/buttons; held arrows -> ±1)
//   pointerX: number|null  world-x target while a pointer drag is held
//   rescue, dash: booleans, consumed once by the fixed-step driver
//
// Events: started, landed, pickup, rescue, dash, balloonSaved, wall, zone, slowEnded, runEnded, paused, resumed,
//   chaseStarted, chaseBound, chasePopped, chaseCaught, chaseEnded, liftPad, liftBounce,
//   seesawBounce, seesawRock, seesawThrown, seesawCrushed

import { CONFIG } from './config.js';
import { applyPose, clamp, generateBed, inThermal, isCushion, levelAt, liftHeight, maintainWindow, meteorX, meteorY, perfectShare, pieceAt, pieceFirstLevel, pieceKind, pieceLevels, seesawHeight, seesawHop, seesawReach, seesawRockRest, seesawSide, solidAt, tierAt, worldAt, zoneId, zoneNameAt, zoneSlot } from './world.js';

export { clamp };

export function createRun(cfg = CONFIG) {
  const run = { cfg };
  resetRun(run);
  run.status = 'ready';
  return run;
}

export function resetRun(run) {
  const c = run.cfg;
  Object.assign(run, {
    status: run.status ?? 'ready',
    seed: c.seed,
    time: 0,
    platforms: [],
    player: { x: c.spawnX, y: c.spawnY, vx: 0, vy: c.spawnVy },
    prevPlayer: { x: c.spawnX, y: c.spawnY },
    topLevel: 0,
    peak: -c.spawnY / c.unitsPerMeter,
    combo: 0,
    bounces: 0,
    pickups: 0,
    rescue: true,
    charged: 0,
    dash: 0,
    slow: 0,
    balloon: 0,
    balloonGrace: 0,
    steps: 0,
    stars: [],
    starCount: 0,
    bestPassed: false,
    keepsakesFound: 0,
    balloons: [],
    hoops: [],
    slings: [],
    meteors: [],
    lifts: [],
    seesaws: [],
    // The slingshot body she is swinging round (null in free flight), and the state of the swing.
    orbitSling: null,
    orbitAngle: 0,
    orbitDir: 1,
    orbitRadius: 0,
    orbitWind: 0,
    orbitTime: 0,
    orbitArmed: false,
    orbitWinding: false,
    pieceSeen: -1,
    // The chase: the zone slot whose chase is on (-1 = nobody is after her) and the last slot whose chase
    // began; then the fiend himself, who is always part-way through one bound from a perch to the next.
    chaseSlot: -1,
    chaseSeen: -1,
    chaseX: 0, chaseY: 0, chasePrevX: 0, chasePrevY: 0, chaseVy: 0,
    chaseFrom: 0, chaseTo: 0, chaseT: 0, chaseDur: 0,
    chaseJet: false, chaseLunge: false, chaseDazed: false, chaseKind: 0,
    chaseX0: 0, chaseFeet0: 0, chaseX1: 0, chaseFeet1: 0, chaseV: 0, chaseG: 0, chaseBed: -1, chaseBalloon: null,
    // the level of the last thing she bounced on
    support: 0,
  });
  // A head start still generates every bed from the ground up, so the layout is the same one.
  for (let i = 0; i < Math.max(c.initialBeds, c.startLevel + c.bedsAhead + 1); i++) generateBed(run, i);
  run.player.vy = c.spawnVy * c.worlds[worldAt(0, c)].launch;
  if (c.startLevel > 0) {
    run.topLevel = c.startLevel;
    run.support = run.topLevel;
    maintainWindow(run);
    const bed = run.platforms.find((b) => b.i === run.topLevel);
    const p = run.player;
    p.x = bed.x; p.y = bed.y + c.spawnY;
    p.vy = c.spawnVy * c.worlds[bed.world].launch;
    run.prevPlayer.x = p.x; run.prevPlayer.y = p.y;
    run.peak = -p.y / c.unitsPerMeter;
  }
  return run;
}

export function startRun(run, events = []) {
  resetRun(run);
  run.status = 'playing';
  events.push({ type: 'started' });
  return events;
}

export function togglePause(run, events = []) {
  if (run.status === 'playing') { run.status = 'paused'; events.push({ type: 'paused' }); }
  else if (run.status === 'paused') { run.status = 'playing'; events.push({ type: 'resumed' }); }
  return events;
}

// ---- Derived values -------------------------------------------------------

export const altitudeMeters = (run) => Math.max(0, Math.round(-run.player.y / run.cfg.unitsPerMeter));
export const score = (run) => Math.round(run.peak);
export const dangerLineY = (run) => (run.cfg.fallLevels - run.topLevel) * run.cfg.gap;
export const deathCenterY = (run) => dangerLineY(run) + run.cfg.playerRadius;
export const fallDepth = (run) => clamp(Math.floor(run.player.y / run.cfg.gap + run.topLevel), 0, run.cfg.fallLevels);
export const timeScale = (run) => (run.slow > 0 ? run.cfg.slowFactor : 1);
/** Crosswind at world time t: the v0.2 breeze above windFromLevel, plus the world's own wind and gusts. */
export function windFor(run, spec, t, tier = 0) {
  const c = run.cfg;
  let w = run.topLevel >= c.windFromLevel ? Math.sin(t * c.windRate) * (c.windAmp + c.tierWind * Math.min(tier, c.tierWindCap)) : 0;
  if (tier >= c.tierGustFrom) w += Math.sin(t * c.windRate * 2.9 + 1.7) * c.tierGust * (Math.min(tier, c.tierWindCap) - c.tierGustFrom + 1);
  if (spec.wind !== 0) w += Math.sin(t * c.windRate) * spec.wind + Math.sin(t * c.windRate * 2.9 + 1.7) * spec.gust;
  return w;
}
const specAt = (run, y) => run.cfg.worlds[worldAt(levelAt(y, run.cfg), run.cfg)];
export const windAt = (run) => windFor(run, specAt(run, run.player.y), run.time, tierAt(levelAt(run.player.y, run.cfg), run.cfg));
export const zoneName = (level, c = CONFIG) => zoneNameAt(level, c);
export { zoneId, zoneSlot, worldAt };

// ---- Actions --------------------------------------------------------------

export function useRescue(run, events = []) {
  if (run.status !== 'playing' || !run.rescue || !run.cfg.boost || run.orbitSling) return false;
  run.rescue = false;
  run.player.vy = Math.min(run.player.vy, run.cfg.rescueVy * specAt(run, run.player.y).launch);
  events.push({ type: 'rescue', x: run.player.x, y: run.player.y });
  return true;
}

export function useDash(run, steer, events = []) {
  if (run.status !== 'playing' || !run.dash || run.orbitSling) return false;
  run.dash -= 1;
  let dir = steer > 0 ? 1 : steer < 0 ? -1 : 0;
  if (!dir) dir = run.player.vx < 0 ? -1 : 1;
  run.player.vx = dir * run.cfg.dashSpeed;
  run.player.vy = Math.min(run.player.vy, run.cfg.dashVy * specAt(run, run.player.y).launch);
  events.push({ type: 'dash', dir, x: run.player.x, y: run.player.y });
  return true;
}

export function collect(run, kind, events = []) {
  const c = run.cfg;
  run.pickups++;
  let converted = false;
  if (kind === 'spring') run.charged = Math.min(c.springChargeCap, run.charged + c.springChargesPerPickup);
  else if (kind === 'dash') run.dash = Math.min(c.dashCap, run.dash + 1);
  else if (kind === 'bubble') run.slow = c.slowDuration;
  else if (kind === 'balloon') {
    if (run.balloon >= c.balloonCap) {
      run.rescue = true;
      run.charged = Math.min(c.springChargeCap, run.charged + 1);
      converted = true;
    } else run.balloon++;
  }
  events.push({ type: 'pickup', kind, converted, x: run.player.x, y: run.player.y });
}

// ---- Fixed step -----------------------------------------------------------

const NO_INPUT = Object.freeze({ steer: 0, pointerX: null, rescue: false, dash: false });

/**
 * Advances the run by one fixed step of `h` unscaled seconds.
 * Power timers use unscaled time; the world (motion, beds, wind) uses h * timeScale.
 */
export function step(run, input = NO_INPUT, h = run.cfg.fixedStep, events = []) {
  if (run.status !== 'playing') return events;
  const c = run.cfg;
  const p = run.player;
  const steer = clamp(input.steer || 0, -1, 1);

  if (input.rescue) useRescue(run, events);
  if (input.dash) useDash(run, input.dashDir || steer, events);

  const wasSlow = run.slow > 0;
  run.slow = Math.max(0, run.slow - h);
  run.balloonGrace = Math.max(0, run.balloonGrace - h);
  if (wasSlow && run.slow === 0) events.push({ type: 'slowEnded' });
  const dt = h * timeScale(run);
  run.time += dt;
  run.steps++;
  run.prevPlayer.x = p.x;
  run.prevPlayer.y = p.y;

  // Air control, under the rules of the world she is in right now
  const level = levelAt(p.y, c);
  const spec = c.worlds[worldAt(level, c)];
  const piece = pieceAt(level, c);
  if (piece >= 0 && piece !== run.pieceSeen) {
    run.pieceSeen = piece;
    events.push({ type: 'setPiece', kind: pieceKind(piece, c), level });
  }
  moveLifts(run, dt);
  moveSeesaws(run, dt, events);
  for (const s of run.slings) if (s.cool > 0) s.cool = Math.max(0, s.cool - dt);
  if (run.orbitSling) {
    moveBeds(run, dt);
    swing(run, run.orbitSling, !!input.hold, dt, events);
  } else fly(run, input, steer, level, spec, piece, dt, events);
  finishStep(run, dt, events);
  return events;
}

/** How fast she swings round a body at `level`, in radians a second, when wound up by `wind` (0..1). */
export const slingSpin = (run, level, wind) =>
  (run.cfg.slingSpin + (run.cfg.slingSpinWound - run.cfg.slingSpin) * wind) * (1 + run.cfg.slingTierSpin * Math.min(tierAt(level, run.cfg), run.cfg.slingTierCap));

/** The speed a body at `level` flings her at when wound up by `wind` (0..1). */
export const slingFling = (run, level, wind) =>
  (run.cfg.slingFling + (run.cfg.slingFlingWound - run.cfg.slingFling) * wind) * run.cfg.worlds[worldAt(level, run.cfg)].launch;

/** What seesawContact returns while she rides an end of the seesaw down: no bounce, and nothing else is touched. */
const RIDING = -2;

/** Moves the rock and the plank of every seesaw on by dt. */
function moveSeesaws(run, dt, events) {
  const c = run.cfg;
  for (const s of run.seesaws) {
    s.prevA = s.a;
    if (!s.rockFly) {
      // with nobody riding it, the rock's weight settles its end back down
      if (s.ride === 0 && s.a < 1) s.a = Math.min(1, s.a + c.seesawSettle * dt);
      s.rockH = seesawRockRest(s.a, c);
      continue;
    }
    const g = c.gravity * c.worlds[worldAt(s.level, c)].gravity;
    s.rockV -= g * dt;
    s.rockH += s.rockV * dt;
    const rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf;
    if (s.rockRide) {
      // riding its end down: the plank follows the rock, and her end swings up
      const k = (c.seesawPivot - s.rockH) / (c.seesawSwing * c.seesawRockAt);
      if (k < 1) { s.a = Math.max(s.a, k); continue; }
      s.a = 1; s.rockRide = false; s.rockFly = false; s.rockV = 0; s.rockH = seesawRockRest(1, c); s.landedAt = run.time;
      events.push({ type: 'seesawRock', x: rockX, y: -s.level * c.gap - s.rockH, level: s.level, swung: true });
    } else if (s.rockV < 0 && s.rockH <= seesawRockRest(s.a, c)) {
      if (s.a < 1 && s.ride !== 1) { s.rockRide = true; s.ride = 0; }
      else {
        // its end is already down (or she is pushing it down): it just lands
        s.rockFly = false; s.rockV = 0; s.rockH = seesawRockRest(s.a, c); s.landedAt = run.time;
        events.push({ type: 'seesawRock', x: rockX, y: -s.level * c.gap - s.rockH, level: s.level, swung: false });
      }
    }
  }
}

/** Leaves the plank of seesaw s from the surface at y at `speed`: like the cloud's bounce, it keeps her chain and her charge. */
function seesawSpring(run, s, y, speed, keep) {
  const c = run.cfg, p = run.player;
  p.y = y - c.playerRadius - c.contactSlop;
  p.vy = -speed;
  p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx);
  run.rescue = true;
  run.bounces++;
  run.support = s.level;
}

/** Her on a seesaw this step. Returns the level a bounce or a throw counts as, RIDING while she rides an end down, or -1. */
function seesawContact(run, oy, events) {
  const c = run.cfg, p = run.player, r = c.playerRadius;
  for (const s of run.seesaws) {
    if (Math.abs(p.x - s.x) > c.seesawHalf + c.edgeTolerance) { s.ride = 0; continue; }
    const plane = -s.level * c.gap;
    const sd = seesawSide(s, p.x);
    const feet = plane - (p.y + r);
    const was = plane - (oy + r);
    const spec = c.worlds[worldAt(s.level, c)];
    const keep = spec.grip >= 0 ? spec.grip : c.tangentRetention;
    const low = c.seesawPivot - c.seesawSwing * seesawReach(s, p.x, c) / c.seesawHalf;
    if (s.ride !== 0) {
      if (sd !== s.ride) { s.ride = 0; continue; }
      // how far down she has pushed this end: -1 at the top, 1 at the bottom
      const k = (c.seesawPivot - feet) / (c.seesawSwing * seesawReach(s, p.x, c) / c.seesawHalf);
      if (k < 1) { s.a = sd * Math.max(-1, k); return RIDING; }
      // the bottom: she springs off, and the rock on the other end is thrown up
      s.a = sd; s.ride = 0;
      const tossed = sd === -1 && !s.rockFly;
      if (tossed) {
        s.rockFly = true; s.rockRide = false; s.rockH = seesawRockRest(-1, c); s.tossedAt = run.time;
        s.rockV = c.gravity * spec.gravity * s.flight / 2;
      }
      const speed = seesawHop(s, p.x, c.launchNormal * spec.launch, c);
      seesawSpring(run, s, plane - low, speed, keep);
      events.push({ type: 'seesawBounce', x: p.x, y: plane - low, level: s.level, along: Math.abs(p.x - s.x), rode: true, tossed, speed });
      return s.level;
    }
    const h = seesawHeight(s, p.x, c);
    const before = seesawHeight(s, p.x, c, s.prevA);
    // she was above the plank a step ago and is at or under it now: it met her feet
    if (was < before - c.contactSlop || feet > h) continue;
    if (s.rockRide && sd === -1) {
      // (already thrown by this swing: the plank only keeps her on top of it as it comes up behind her)
      if (s.thrownAt >= s.tossedAt) { p.y = Math.min(p.y, plane - h - r - c.contactSlop); continue; }
      // the rock is swinging her end up: thrown, harder the earlier in the swing it meets her
      const u = (s.a + 1) / 2;
      const q = u <= c.seesawClean ? 1 : 1 - (1 - c.seesawWeak) * (u - c.seesawClean) / (1 - c.seesawClean);
      const speed = Math.sqrt(q * 2 * c.gravity * spec.gravity * (s.gap + c.seesawOver) * c.gap);
      s.thrownAt = run.time; s.quality = q;
      seesawSpring(run, s, plane - h, speed, keep);
      events.push({ type: 'seesawThrown', x: p.x, y: plane - h, level: s.level, quality: q, speed });
      return s.level;
    }
    if (p.vy <= 0) continue;
    if (s.a * sd >= 1) {
      // this end is down and at rest: a hop, small near the pivot and a plain bounce at the tip
      const speed = seesawHop(s, p.x, c.launchNormal * spec.launch, c);
      seesawSpring(run, s, plane - h, speed, keep);
      events.push({ type: 'seesawBounce', x: p.x, y: plane - h, level: s.level, along: Math.abs(p.x - s.x), rode: false, tossed: false, speed });
      return s.level;
    }
    // a raised end gives way under her: she rides it down
    if (s.rockRide) continue;
    s.ride = sd;
    s.a = sd * Math.max(-1, Math.min(1, (c.seesawPivot - feet) / (c.seesawSwing * seesawReach(s, p.x, c) / c.seesawHalf)));
    return RIDING;
  }
  return -1;
}

/** The seesaw whose rock is coming down on her now, if there is one. */
function seesawUnder(run) {
  const c = run.cfg, p = run.player;
  for (const s of run.seesaws) {
    if (!s.rockFly || s.rockV >= 0) continue;
    const rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf;
    if (Math.abs(p.x - rockX) > c.seesawRock + c.playerRadius * 0.6) continue;
    const feet = -s.level * c.gap - (p.y + c.playerRadius);
    if (s.rockH > feet && s.rockH < feet + c.seesawTall) return s;
  }
  return null;
}

function moveLifts(run, dt) {
  const c = run.cfg;
  for (const l of run.lifts) {
    l.prevH = l.h;
    if (l.t < 0) continue;
    l.t += dt;
    l.h = liftHeight(l, l.t, c);
    if (l.t >= c.liftRise && l.h <= c.liftRest) { l.t = -1; l.h = c.liftRest; }
  }
}

/**
 * Her landing on a launcher or on a rising trampoline this step, if there is one. Returns the level the
 * bounce counts as, or -1.
 */
function liftContact(run, oy, dt, events) {
  const c = run.cfg, p = run.player;
  if (p.vy <= 0) return -1;
  const r = c.playerRadius;
  for (const l of run.lifts) {
    const plane = -l.level * c.gap;
    const spec = c.worlds[worldAt(l.level, c)];
    const keep = spec.grip >= 0 ? spec.grip : c.tangentRetention;
    // the launcher: a plain bounce, like the cloud's, and its trampoline is thrown up if it is resting
    const padY = plane - c.liftPadHeight;
    if (Math.abs(p.x - l.padX) < c.liftPadWidth / 2 + c.edgeTolerance && oy + r <= padY + c.contactSlop && p.y + r >= padY) {
      p.y = padY - r - c.contactSlop;
      p.vy = -c.launchNormal * spec.launch;
      p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx);
      run.rescue = true;
      run.bounces++;
      run.support = l.level;
      const launched = l.t < 0;
      if (launched) l.t = 0;
      l.pressedAt = run.time;
      events.push({ type: 'liftPad', x: l.padX, y: padY, level: l.level, k: l.k, launched });
      return l.level;
    }
    // its trampoline, wherever it is: the crossing is measured against where the mat was a step ago
    const my = plane - l.h;
    const before = plane - l.prevH;
    if (Math.abs(p.x - l.x) >= l.w / 2 + c.edgeTolerance) continue;
    if (oy + r > before + c.contactSlop || p.y + r < my || p.vy <= (my - before) / dt) continue;
    const along = p.x - l.x;
    const perfect = Math.abs(along) < l.w * c.perfectFraction;
    run.combo = perfect ? run.combo + 1 : 0;
    const charged = run.charged > 0;
    if (charged) run.charged--;
    const base = charged ? c.launchCharged : c.launchNormal;
    const speed = (base + Math.min(run.combo, c.comboCap) * c.comboLift) * spec.launch;
    p.y = my - r - c.contactSlop;
    p.vy = -speed;
    p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx);
    run.rescue = true;
    run.bounces++;
    // The recovery line follows her up them only as far as the level under the cloud, so the cloud
    // always catches a fall from one (and a safety balloon is not spent on the way down).
    const on = Math.min(levelAt(my, c), l.level + c.fallLevels - 1);
    run.support = on;
    const stars = perfect ? Math.min(run.combo, c.comboCap) : 0;
    run.starCount += stars;
    events.push({ type: 'liftBounce', x: p.x, y: my, level: on, k: l.k, along, perfect, combo: run.combo, charged, speed, stars });
    return on;
  }
  return -1;
}

function moveBeds(run, dt) {
  const c = run.cfg;
  for (const bed of run.platforms) {
    bed.prevX = bed.x;
    bed.prevA = bed.a;
    if (bed.slideV !== 0) {
      bed.base = clamp(bed.base + bed.slideV * dt, c.xMin, c.xMax);
      bed.slideV *= Math.exp(-c.slideFriction * dt);
      if (Math.abs(bed.slideV) < 2 || bed.base === c.xMin || bed.base === c.xMax) bed.slideV = 0;
      if (bed.type !== 'drift') bed.x = bed.base;
    }
    applyPose(bed, run.time, c);
  }
}

/** One step of swinging round `s`: holding winds her up, letting go after that flings her along the swing. */
function swing(run, s, hold, dt, events) {
  const c = run.cfg;
  const p = run.player;
  run.orbitTime += dt;
  let release = false;
  if (!hold) { if (run.orbitWinding) release = true; else run.orbitArmed = true; }
  else if (run.orbitArmed) { run.orbitWinding = true; run.orbitWind = Math.min(1, run.orbitWind + dt / c.slingWindTime); }
  const slipped = !release && run.orbitTime >= c.slingGrip;
  const tx = -Math.sin(run.orbitAngle) * run.orbitDir;
  const ty = Math.cos(run.orbitAngle) * run.orbitDir;
  if (release || slipped) {
    const speed = slingFling(run, s.level, run.orbitWind);
    p.vx = tx * speed;
    p.vy = ty * speed;
    s.cool = c.slingRearm;
    run.orbitSling = null;
    events.push({ type: 'slung', x: p.x, y: p.y, level: s.level, wind: run.orbitWind, slipped });
    return;
  }
  const spin = slingSpin(run, s.level, run.orbitWind);
  run.orbitRadius += (c.slingOrbit - run.orbitRadius) * Math.min(1, dt * 10);
  run.orbitAngle += run.orbitDir * spin * dt;
  p.x = s.x + Math.cos(run.orbitAngle) * run.orbitRadius;
  p.y = s.y + Math.sin(run.orbitAngle) * run.orbitRadius;
  p.vx = -Math.sin(run.orbitAngle) * run.orbitDir * spin * run.orbitRadius;
  p.vy = Math.cos(run.orbitAngle) * run.orbitDir * spin * run.orbitRadius;
}

/** One step of free flight: air control, gravity, and everything she can land on, bounce off or be caught by. */
function fly(run, input, steer, level, spec, piece, dt, events) {
  const c = run.cfg;
  const p = run.player;
  if (input.pointerX != null) p.vx = clamp((input.pointerX - p.x) * c.pointerGain, -c.pointerMaxSpeed, c.pointerMaxSpeed);
  p.vx += (steer * c.steerAccel + windFor(run, spec, run.time, tierAt(level, c))) * dt;
  p.vx *= Math.exp(-c.airDrag * dt);
  if (Math.abs(p.vx) > c.fastDragThreshold) p.vx *= Math.exp(-c.fastDrag * dt);
  p.vx = clamp(p.vx, -c.maxAirSpeed, c.maxAirSpeed);
  // In a thermal the rising air settles her at a steady climb; everywhere else gravity pulls.
  if (piece >= 0 && pieceKind(piece, c) === 'thermal' && !isCushion(level, c)) p.vy += (c.thermalVy * spec.launch - p.vy) * c.thermalGain * dt;
  else p.vy += c.gravity * spec.gravity * dt;
  const ox = p.x, oy = p.y;
  p.x += p.vx * dt;
  p.y += p.vy * dt;

  const lo = c.wallMargin, hi = c.worldWidth - c.wallMargin;
  if (p.x < lo || p.x > hi) {
    const speed = Math.abs(p.vx);
    if (p.x < lo) { p.x = lo; p.vx = speed * c.wallRestitution; }
    else { p.x = hi; p.vx = -speed * c.wallRestitution; }
    events.push({ type: 'wall', side: p.x === lo ? -1 : 1, speed, x: p.x, y: p.y });
  }

  // Move every bed first, then test contacts against previous and current poses.
  moveBeds(run, dt);
  // the level of a launcher, a rising trampoline, a balloon, a hoop, a rock or a body she used this step
  // (riding an end of the seesaw down, she touches nothing else)
  let reached = seesawContact(run, oy, events);
  const riding = reached === RIDING;
  if (reached < 0 && !riding) reached = liftContact(run, oy, dt, events);
  if (reached < 0 && !riding) {
    const contact = findContact(run, ox, oy);
    if (contact) land(run, contact, events);
  }

  // Balloons: coming down on one (or into its side) bounces her up and away from its centre.
  const reach = c.balloonRadius + c.playerRadius;
  for (const b of run.balloons) {
    if (b.popped) continue;
    const dx = p.x - b.x, dy = p.y - b.y;
    if (Math.abs(dx) >= reach || Math.abs(dy) >= reach || dy > 0) continue; // only its upper half bounces
    const d = Math.hypot(dx, dy);
    if (d >= reach || d < 1e-6 || p.vx * dx + p.vy * dy >= 0) continue;
    // She must be arriving from outside: rising through a balloon from underneath she is already inside
    // it when she crosses its middle, and carries on up and out of the top.
    if (Math.hypot(ox - b.x, oy - b.y) < reach) continue;
    let nx = dx / d, ny = dy / d - 0.9;
    const n = Math.hypot(nx, ny);
    nx /= n; ny /= n;
    const speed = c.balloonBounce * c.worlds[worldAt(b.level, c)].launch;
    p.vx = clamp(nx * speed, -c.launchMaxVx, c.launchMaxVx);
    p.vy = ny * speed;
    // A balloon recharges the boost and counts as progress: the recovery line follows her up the field.
    // And it pops: each balloon gives one bounce.
    b.popped = true;
    run.rescue = true;
    run.bounces++;
    reached = b.level;
    run.support = b.level;
    events.push({ type: 'bumped', x: b.x, y: b.y, level: b.level });
    break;
  }

  // Hoops: passing through one (crossing its level inside its rim, upward or downward) flings her up
  // and toward the next. It then rests a moment, so one pass is one fling, and works again in time
  // to catch her if she falls back down to it.
  for (let k = 0; k < run.hoops.length; k++) {
    const hp = run.hoops[k];
    if (hp.cool > 0) { hp.cool = Math.max(0, hp.cool - dt); continue; }
    if ((oy - hp.y) * (p.y - hp.y) > 0 || Math.abs(p.x - hp.x) >= c.hoopRadius) continue;
    hp.cool = c.hoopRearm;
    p.vy = Math.min(p.vy, -c.hoopLaunch * c.worlds[worldAt(hp.level, c)].launch);
    const next = run.hoops[k + 1];
    if (next && next.level - hp.level <= 3) p.vx = clamp((next.x - p.x) / c.hoopLead, -c.hoopMaxVx, c.hoopMaxVx);
    run.rescue = true;
    run.bounces++;
    reached = Math.max(reached, hp.level);
    run.support = hp.level;
    events.push({ type: 'hooped', x: hp.x, y: hp.y, level: hp.level });
  }

  // Meteors: coming down onto a rock's trampoline bounces her like a plain one. The rock is falling, so
  // the crossing is measured against where its mat was a step ago and where it is now.
  for (const m of run.meteors) {
    const my = meteorY(m, run.time);
    const before = meteorY(m, run.time - dt);
    if (my < before || my > m.floor - c.meteorFade) continue; // back at the top this step, or sinking into the cloud at the foot
    const mx = meteorX(m, run.time);
    if (Math.abs(p.x - mx) >= m.w / 2 + c.edgeTolerance) continue;
    if (oy + c.playerRadius > before + c.contactSlop || p.y + c.playerRadius < my || p.vy <= m.speed) continue;
    const on = Math.min(levelAt(my, c), m.level - 1);
    const rock = c.worlds[worldAt(on, c)];
    const speed = c.meteorBounce * rock.launch;
    p.y = my - c.playerRadius - c.contactSlop;
    p.vy = -speed;
    p.vx = clamp(p.vx * (rock.grip >= 0 ? rock.grip : c.tangentRetention), -c.launchMaxVx, c.launchMaxVx);
    // A rock recharges the boost and counts as progress: the recovery line follows her up the shower,
    // five levels below the highest rock she has bounced on, so a long fall ends the run.
    run.rescue = true;
    run.bounces++;
    reached = Math.max(reached, on);
    run.support = on;
    events.push({ type: 'rockBounce', x: p.x, y: my, level: on, speed });
    break;
  }

  // Slingshots: within reach of a body that is ready, she is caught and starts to swing round it, the
  // way she was already going.
  for (const s of run.slings) {
    if (s.cool > 0) continue;
    const dx = p.x - s.x, dy = p.y - s.y;
    if (Math.abs(dx) >= c.slingCatch || Math.abs(dy) >= c.slingCatch) continue;
    const d = Math.hypot(dx, dy);
    if (d >= c.slingCatch) continue;
    const turn = dx * p.vy - dy * p.vx;
    run.orbitSling = s;
    run.orbitAngle = d < 1e-6 ? -Math.PI / 2 : Math.atan2(dy, dx);
    run.orbitDir = Math.abs(turn) < 1 ? (s.x < c.worldWidth / 2 ? 1 : -1) : turn > 0 ? 1 : -1;
    run.orbitRadius = Math.max(20, d);
    run.orbitWind = 0; run.orbitTime = 0; run.orbitArmed = false; run.orbitWinding = false;
    run.rescue = true;
    run.bounces++;
    reached = Math.max(reached, s.level);
    run.support = s.level;
    events.push({ type: 'caught', x: s.x, y: s.y, level: s.level });
    break;
  }
  if (reached >= 0 && reached > run.topLevel) { run.topLevel = reached; maintainWindow(run); }
}

/** The end of every step, flying or swinging: what she collects, her best height, and the fall that ends the run. */
function finishStep(run, dt, events) {
  const c = run.cfg;
  const p = run.player;

  // Stars and keepsakes
  for (const st of run.stars) {
    if (st.taken) continue;
    const near = st.keepsake >= 0 ? c.keepsakeRadius : c.starRadius;
    if (Math.abs(p.y - st.y) >= near || Math.hypot(p.x - st.x, p.y - st.y) >= near) continue;
    st.taken = true;
    if (st.keepsake >= 0) {
      run.keepsakesFound |= 1 << st.keepsake;
      events.push({ type: 'keepsake', zone: st.keepsake, x: st.x, y: st.y });
    } else {
      run.starCount += st.value;
      events.push({ type: 'star', x: st.x, y: st.y, value: st.value, total: run.starCount });
    }
  }

  // Pickups
  for (const bed of run.platforms) {
    if (bed.pickup && Math.hypot(p.x - bed.x, p.y - (bed.y - c.pickupLift)) < c.pickupRadius) {
      const kind = bed.pickup;
      bed.pickup = null;
      collect(run, kind, events);
      events[events.length - 1].bed = bed.i;
    }
  }

  run.peak = Math.max(run.peak, -p.y / c.unitsPerMeter);
  if (!run.bestPassed && c.bestToBeat > 0 && run.peak >= c.bestToBeat + 0.5) {
    run.bestPassed = true;
    run.starCount += c.bestStars;
    events.push({ type: 'bestPassed', meters: score(run), stars: c.bestStars });
  }

  // Balloon rescue, then loss
  const deathY = deathCenterY(run);
  if (run.balloon > 0 && p.vy > 0 && p.y > deathY - c.balloonMargin) {
    run.balloon--;
    run.balloonGrace = c.balloonGrace;
    p.y = Math.min(p.y, deathY - c.balloonMargin);
    p.vy = c.balloonVy * specAt(run, p.y).launch;
    const targetIndex = Math.max(0, run.topLevel - c.balloonTargetDrop);
    const target = run.platforms.find((b) => b.i === targetIndex);
    if (target) p.vx = clamp((target.x - p.x) * c.balloonNudgeGain, -c.balloonNudgeMax, c.balloonNudgeMax);
    events.push({ type: 'balloonSaved', x: p.x, y: p.y, target: target ? target.i : null });
  }
  if (p.y > deathY && run.balloonGrace <= 0) {
    run.status = 'over';
    events.push({ type: 'runEnded', score: score(run), bounces: run.bounces, pickups: run.pickups, topLevel: run.topLevel, stars: run.starCount });
  }
  // the seesaw's rock coming down on her ends the run, safety balloon or not
  if (run.status === 'playing') {
    const under = seesawUnder(run);
    if (under) {
      run.status = 'over';
      events.push({ type: 'seesawCrushed', x: p.x, y: p.y, level: under.level });
      events.push({ type: 'runEnded', score: score(run), bounces: run.bounces, pickups: run.pickups, topLevel: run.topLevel, stars: run.starCount });
    }
  }
  if (run.status === 'playing') chase(run, dt, events);
}

// ---- The chase --------------------------------------------------------------

/** True for a zone slot in which the fiend comes after her. */
export const chaseIn = (slot, c) => c.chases && c.setPieces && slot >= c.chaseFirst && (slot - c.chaseFirst) % c.chaseEvery === 0;
/** The level whose landing sets him off in a zone slot, and the cloud where he gives up. */
export const chaseFirstLevel = (slot, c) => pieceFirstLevel(slot * c.pieces.length + c.chasePiece, c) - c.chaseRunUp;
export const chaseLastLevel = (slot, c) => pieceFirstLevel(slot * c.pieces.length + c.chasePiece, c) + pieceLevels(slot * c.pieces.length + c.chasePiece, c) - 1;
/** How far his body is from hers. */
/** His pace in the chase of zone slot `slot`: quicker with each chase of a run, up to a limit; in the no-boost mode, the first chase's pace in every one. */
export const chasePaceIn = (slot, c) => !c.boost ? c.chasePace : Math.min(c.chasePaceMax, c.chasePace + c.chasePaceStep * Math.floor((slot - c.chaseFirst) / c.chaseEvery));
export const chaseGap = (run) => Math.hypot(run.player.x - run.chaseX, run.player.y - run.chaseY);

/**
 * Where he comes down at `level`: on its trampoline or cloud; failing that on top of the balloon there
 * that is nearest to `near`; failing that on thin air, as near to `near` as he can get from `from`.
 */
function findPerch(run, level, near, from) {
  const c = run.cfg;
  const reach = clamp(clamp(near, from - c.chaseAir, from + c.chaseAir), c.xMin, c.xMax);
  const bed = run.platforms.find((b) => b.i === level);
  if (bed && !bed.ghost && !(bed.brokenAt >= 0)) return { kind: 0, x: bed.type === 'cushion' ? reach : bed.x, y: bed.y };
  let best = null;
  for (const b of run.balloons) if (!b.popped && b.level === level && (!best || Math.abs(b.x - near) < Math.abs(best.x - near))) best = b;
  if (best) return { kind: 1, x: best.x, y: best.y - c.balloonRadius, balloon: best };
  return { kind: 2, x: reach, y: -level * c.gap };
}

/** Sets him off on a bound from (x0, feet0) on level `from` to level `to`: the arc of a bounce under the gravity of the world he is in. */
function bound(run, x0, feet0, from, to, lunge, dazed, fromKind, events) {
  const c = run.cfg;
  const perch = findPerch(run, to, run.player.x, x0);
  const spec = c.worlds[worldAt(Math.max(0, to), c)];
  // his pace: the same arcs, as high as hers, run that many times as fast (a throw is not hurried)
  const pace = dazed ? 1 : chasePaceIn(run.chaseSlot, c);
  const g = c.gravity * spec.gravity * pace * pace;
  const rise = feet0 - perch.y;
  let v = (dazed ? c.chaseThrowVy : c.launchNormal) * spec.launch * pace;
  if (!dazed && v * v / (2 * g) < rise + c.chaseClear) v = c.launchCharged * spec.launch * pace;
  if (!dazed && v * v / (2 * g) < rise + c.chaseClear) v = c.chaseLeap * spec.launch * pace;
  run.chaseDur = v / g + Math.sqrt(2 * Math.max(0, v * v / (2 * g) - rise) / g);
  run.chaseX0 = x0; run.chaseFeet0 = feet0; run.chaseX1 = perch.x; run.chaseFeet1 = perch.y; run.chaseV = v; run.chaseG = g;
  run.chaseFrom = from; run.chaseTo = to; run.chaseT = 0;
  run.chaseBed = perch.kind === 0 && !lunge ? to : -1;
  run.chaseBalloon = !lunge && perch.balloon ? perch.balloon : null;
  run.chaseLunge = lunge;
  run.chaseDazed = dazed;
  run.chaseJet = !dazed && (perch.kind === 2 || fromKind === 2 || Math.abs(to - from) > 1);
  run.chaseKind = perch.kind;
  events.push({ type: 'chaseBound', x: x0, y: feet0, from, to, kind: fromKind, jet: run.chaseJet });
}

/** Where his body is, chaseT seconds into the bound. */
function placeChaser(run) {
  const c = run.cfg;
  // a trampoline he is coming down on may be moving: he follows it; aimed at her, he follows her
  if (run.chaseBed >= 0) { const bed = run.platforms.find((b) => b.i === run.chaseBed); if (bed && bed.type !== 'cushion') run.chaseX1 = bed.x; }
  if (run.chaseLunge) run.chaseX1 = clamp(run.player.x, c.wallMargin, c.worldWidth - c.wallMargin);
  const t = Math.min(run.chaseT, run.chaseDur);
  run.chaseX = run.chaseX0 + (run.chaseX1 - run.chaseX0) * (t / run.chaseDur);
  run.chaseVy = -run.chaseV + run.chaseG * t;
  run.chaseY = run.chaseFeet0 - run.chaseV * t + run.chaseG * t * t / 2 - c.chaseStand;
}

/** One step of the chase: it starts, he bounds after her, he touches her or she reaches the cloud. */
function chase(run, dt, events) {
  const c = run.cfg;
  const p = run.player;
  if (run.chaseSlot < 0) {
    const slot = zoneSlot(run.topLevel, c);
    if (slot === run.chaseSeen || !chaseIn(slot, c)) return;
    const last = chaseLastLevel(slot, c);
    if (run.topLevel < chaseFirstLevel(slot, c) || run.topLevel >= last) return;
    run.chaseSlot = slot;
    run.chaseSeen = slot;
    events.push({ type: 'chaseStarted', level: run.topLevel, last });
    const to = run.topLevel - c.chaseLead;
    bound(run, clamp(p.x, c.xMin, c.xMax), -(to - c.chaseRise) * c.gap, to - c.chaseRise, to, false, false, 2, events);
    placeChaser(run);
    run.chasePrevX = run.chaseX; run.chasePrevY = run.chaseY;
    return;
  }
  const last = chaseLastLevel(run.chaseSlot, c);
  if (run.topLevel >= last) {
    run.chaseSlot = -1;
    run.starCount += c.chaseStars;
    events.push({ type: 'chaseEnded', level: last, x: run.chaseX, y: run.chaseY, stars: c.chaseStars });
    return;
  }
  run.chaseT += dt;
  if (run.chaseT >= run.chaseDur) {
    // he has come down: on what?
    let level = run.chaseTo, feet = run.chaseFeet1, kind = run.chaseKind;
    const x = run.chaseX1;
    if (kind === 0 && !run.chaseLunge) {
      // a mat that has blinked out or crumbled since he left for it: a miss
      const bed = run.platforms.find((b) => b.i === level);
      if (!bed || bed.ghost || bed.brokenAt >= 0 || !solidAt(bed, run.time, c)) kind = 2;
    } else if (kind === 1) {
      // a balloon bursts under him; one she burst first is a miss
      const b = run.chaseBalloon;
      if (!b || b.popped) kind = 2;
      else {
        b.popped = true;
        events.push({ type: 'chasePopped', x: b.x, y: b.y, level: b.level });
      }
    }
    // and where to next?
    const her = Math.min(run.support, levelAt(p.y, c));
    if (her - level > c.chaseFar) { level = her - c.chaseFar; feet = -level * c.gap; kind = 2; } // too far behind, at the foot of the view or below it: he is brought up
    const gap = her - level;
    if (gap === 0) bound(run, x, feet, level, level, true, false, kind, events);
    else if (gap < 0) bound(run, x, feet, level, level + Math.max(gap, -c.chaseDrop), false, false, kind, events);
    else bound(run, x, feet, level, level + 1, false, false, kind, events);
  }
  run.chasePrevX = run.chaseX; run.chasePrevY = run.chaseY;
  placeChaser(run);
  if (run.chaseDazed || Math.hypot(p.x - run.chaseX, p.y - run.chaseY) >= c.chaseTouch) return;
  if (Math.min(run.support, levelAt(p.y, c)) - run.chaseFrom > c.chaseArm) return; // too far below her to be more than a near miss
  if (run.balloon > 0 && c.chaseBalloonSaves) {
    // a safety balloon bursts in his face: she is carried up as by any balloon save, and he is thrown back down, dazed
    run.balloon--;
    run.balloonGrace = c.balloonGrace;
    p.vy = c.balloonVy * specAt(run, p.y).launch;
    const targetIndex = Math.max(0, run.topLevel - c.balloonTargetDrop);
    const target = run.platforms.find((b) => b.i === targetIndex);
    if (target) p.vx = clamp((target.x - p.x) * c.balloonNudgeGain, -c.balloonNudgeMax, c.balloonNudgeMax);
    const feet = run.chaseY + c.chaseStand;
    const at = levelAt(feet, c);
    events.push({ type: 'chaseCaught', x: p.x, y: p.y, saved: true });
    bound(run, run.chaseX, feet, at, at - c.chaseThrow, false, true, 2, events);
  } else {
    run.status = 'over';
    events.push({ type: 'chaseCaught', x: p.x, y: p.y, saved: false });
    events.push({ type: 'runEnded', score: score(run), bounces: run.bounces, pickups: run.pickups, topLevel: run.topLevel, stars: run.starCount });
  }
}

/** Earliest one-sided crossing of any bed's upper collision plane during this step. */
function findContact(run, ox, oy) {
  const c = run.cfg, p = run.player, r = c.playerRadius;
  let best = null;
  for (const bed of run.platforms) {
    if (bed.ghost || bed.brokenAt >= 0 || !solidAt(bed, run.time, c)) continue;
    const pnx = Math.sin(bed.prevA), pny = -Math.cos(bed.prevA);
    const prevDist = (ox - bed.prevX) * pnx + (oy - bed.y) * pny - r;
    if (prevDist < -c.contactSlop) continue;
    const nx = Math.sin(bed.a), ny = -Math.cos(bed.a);
    const dist = (p.x - bed.x) * nx + (p.y - bed.y) * ny - r;
    if (dist > 0) continue;
    if (p.vx * nx + p.vy * ny >= 0) continue;
    const tx = Math.cos(bed.a), ty = Math.sin(bed.a);
    const along = (p.x - bed.x) * tx + (p.y - bed.y) * ty;
    if (Math.abs(along) >= bed.w / 2 + c.edgeTolerance) continue;
    const frac = prevDist <= 0 ? 0 : prevDist / (prevDist - dist);
    if (!best || frac < best.frac) best = { bed, dist, along, frac, nx, ny, tx, ty };
  }
  return best;
}

function land(run, { bed, dist, along, nx, ny, tx, ty }, events) {
  const c = run.cfg, p = run.player;
  const spec = c.worlds[bed.world];
  const incomingVx = p.vx;
  const impact = -(p.vx * nx + p.vy * ny);
  p.x += nx * (-dist + c.contactSlop);
  p.y += ny * (-dist + c.contactSlop);
  const tangential = p.vx * tx + p.vy * ty;
  // A cloud cushion is a plain, safe bounce: not a perfect landing, does not break a chain of them,
  // spends no spring charge and does not slide.
  const cushion = bed.type === 'cushion';
  const perfect = !cushion && Math.abs(along) < bed.w * perfectShare(bed, c);
  if (!cushion) run.combo = perfect ? run.combo + 1 : 0;
  const charged = run.charged > 0 && !cushion;
  if (charged) run.charged--;
  const base = charged ? c.launchCharged : bed.type === 'power' ? c.launchPower : bed.type === 'bumper' && perfect ? c.launchBumper : c.launchNormal;
  // a crumbling mat gives this one bounce and is gone
  if (bed.type === 'crumble') bed.brokenAt = run.time;
  const speed = (base + (cushion ? 0 : Math.min(run.combo, c.comboCap)) * c.comboLift) * spec.launch;
  const keep = spec.grip >= 0 ? spec.grip : c.tangentRetention;
  const rx = nx * speed + tx * tangential * keep;
  const ry = ny * speed + ty * tangential * keep;
  p.vx = clamp(rx, -c.launchMaxVx, c.launchMaxVx);
  p.vy = Math.min(-c.launchMinUpSpeed * spec.launch, ry);
  if (spec.slide > 0 && !cushion) bed.slideV = clamp(incomingVx * spec.slide, -c.slideMax, c.slideMax);
  run.rescue = true;
  run.bounces++;
  const prevTop = run.topLevel;
  run.topLevel = Math.max(run.topLevel, bed.i);
  run.support = bed.i;
  // A perfect landing pays its combo count in stars.
  const bonus = perfect ? Math.min(run.combo, c.comboCap) : 0;
  run.starCount += bonus;
  events.push({
    type: 'landed', bed: bed.i, bedType: bed.type, x: p.x, y: p.y, along, perfect,
    combo: run.combo, charged, speed, impact, newHigh: run.topLevel > prevTop, stars: bonus,
  });
  // Landing past a zone gate pays a reward; arriving in a new world pays more.
  if (zoneSlot(prevTop, c) !== zoneSlot(run.topLevel, c)) {
    const w = worldAt(run.topLevel, c);
    const newWorld = w !== worldAt(prevTop, c);
    // every gate pays a little more than the one before it
    const reward = (newWorld ? c.worldStars : c.gateStars) + c.gateStarsGrowth * clamp(zoneSlot(run.topLevel, c) - 1, 0, c.gateStarsGrowthCap);
    run.starCount += reward;
    events.push({ type: 'zone', name: zoneName(run.topLevel, c), level: run.topLevel, zone: zoneId(run.topLevel, c), world: w, newWorld, stars: reward });
  }
  maintainWindow(run);
}

// ---- Fixed-timestep driver ------------------------------------------------

export function createStepper() {
  return { acc: 0, alpha: 1, pendingRescue: false, pendingDash: false, pendingDashDir: 0 };
}

/** Queues a one-shot action; it is applied by the next simulation step. */
export function queueAction(stepper, run, action, dir = 0) {
  if (run.status !== 'playing') return;
  if (action === 'rescue') stepper.pendingRescue = true;
  if (action === 'dash') { stepper.pendingDash = true; stepper.pendingDashDir = dir; }
}

/**
 * Feeds `frameDt` wall-clock seconds into the fixed-step loop.
 * Long frames are clamped to cfg.maxFrameTime (bounded catch-up, no spiral of death).
 * Returns the number of steps taken. `stepper.alpha` is the render interpolation factor.
 */
export function advance(run, stepper, input, frameDt, events = []) {
  const c = run.cfg, h = c.fixedStep;
  if (run.status !== 'playing') { stepper.acc = 0; stepper.alpha = 1; return 0; }
  stepper.acc += clamp(frameDt, 0, c.maxFrameTime);
  let n = 0;
  while (stepper.acc >= h - 1e-9 && run.status === 'playing') {
    const stepInput = {
      steer: input.steer, pointerX: input.pointerX,
      rescue: stepper.pendingRescue, dash: stepper.pendingDash, dashDir: stepper.pendingDashDir,
    };
    stepper.pendingRescue = stepper.pendingDash = false;
    stepper.pendingDashDir = 0;
    step(run, stepInput, h, events);
    stepper.acc -= h;
    n++;
  }
  if (run.status !== 'playing') stepper.acc = 0;
  stepper.alpha = clamp(stepper.acc / h, 0, 1);
  return n;
}

// ---- Prediction (presentation helper, pure) -------------------------------

/**
 * Predicts the flight path assuming the current steering is held and nothing is collected.
 * Uses the same air model, wind and moving-bed poses as the simulation; ignores powers and walls' later bounces.
 */
export function predictPath(run, steer = 0, horizon = 1.4, dtStep = 1 / 30) {
  const c = run.cfg, r = c.playerRadius;
  let { x, y, vx, vy } = run.player;
  let time = run.time;
  const scale = timeScale(run);
  const points = [];
  const beds = run.platforms.map((b) => ({ ...b }));
  for (let t = 0; t < horizon; t += dtStep) {
    const dt = dtStep * scale;
    time += dt;
    const spec = specAt(run, y);
    vx += (clamp(steer, -1, 1) * c.steerAccel + windFor(run, spec, time, tierAt(levelAt(y, c), c))) * dt;
    vx *= Math.exp(-c.airDrag * dt);
    if (Math.abs(vx) > c.fastDragThreshold) vx *= Math.exp(-c.fastDrag * dt);
    vx = clamp(vx, -c.maxAirSpeed, c.maxAirSpeed);
    if (inThermal(y, c)) vy += (c.thermalVy * spec.launch - vy) * c.thermalGain * dt; else vy += c.gravity * spec.gravity * dt;
    const ox = x, oy = y;
    x = clamp(x + vx * dt, c.wallMargin, c.worldWidth - c.wallMargin);
    y += vy * dt;
    for (const b of beds) {
      if (b.ghost || b.brokenAt >= 0 || !solidAt(b, time, c)) continue;
      const pa = b.a, px = b.x;
      applyPose(b, time, c);
      const prevDist = (ox - px) * Math.sin(pa) - (oy - b.y) * Math.cos(pa) - r;
      const nx = Math.sin(b.a), ny = -Math.cos(b.a);
      const dist = (x - b.x) * nx + (y - b.y) * ny - r;
      const along = (x - b.x) * Math.cos(b.a) + (y - b.y) * Math.sin(b.a);
      if (prevDist >= -c.contactSlop && dist <= 0 && vx * nx + vy * ny < 0 && Math.abs(along) < b.w / 2 + c.edgeTolerance) {
        points.push({ x, y });
        return { points, landing: { x, y, bed: b.i, perfect: b.type !== 'cushion' && Math.abs(along) < b.w * perfectShare(b, c) } };
      }
    }
    points.push({ x, y });
  }
  return { points, landing: null };
}
