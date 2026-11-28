// Deterministic layout generation. Pure: depends only on the run's RNG seed and config.
// The RNG call order (x, then angle, then phase) must stay identical to v0.2 for layout parity.

export const clamp = (v, lo, hi) => Math.max(lo, Math.min(hi, v));

/** Advances the run's 32-bit LCG and returns a float in [0, 1). Same sequence as v0.2. */
export function nextRandom(run) {
  run.seed = (run.seed * 1664525 + 1013904223) >>> 0;
  return run.seed / 4294967296;
}

// ---- The journey: every world's zones flattened in order. A run starts at its world's first zone
// and goes round the list, so zone ids are global.

const journeys = new WeakMap();
function journey(c) {
  let j = journeys.get(c.worlds);
  if (!j) {
    j = { names: [], worlds: [], first: [] };
    c.worlds.forEach((w, wi) => {
      j.first.push(j.names.length);
      for (const z of w.zones) { j.names.push(z); j.worlds.push(wi); }
    });
    journeys.set(c.worlds, j);
  }
  return j;
}

export const levelAt = (y, c) => Math.max(0, Math.floor(-y / c.gap));
export const zoneSlot = (level, c) => Math.floor((Math.max(0, level) * c.gap) / c.unitsPerMeter / c.zoneLengthMeters);
export function zoneId(level, c) {
  const j = journey(c);
  return (j.first[c.startWorld] + zoneSlot(level, c)) % j.names.length;
}
export const worldAt = (level, c) => journey(c).worlds[zoneId(level, c)];
export const zoneNameAt = (level, c) => journey(c).names[zoneId(level, c)];
export function slotStartLevel(slot, c) {
  let i = Math.ceil((slot * c.zoneLengthMeters * c.unitsPerMeter) / c.gap);
  while (zoneSlot(i, c) < slot) i++;
  while (i > 0 && zoneSlot(i - 1, c) >= slot) i--;
  return i;
}

/** A repeatable 0..1 value for (level, stream), independent of the layout RNG. Same in the Kotlin build. */
export function hash01(c, i, k) {
  let h = (c.seed + i * 7919 + k * 104729) | 0;
  h ^= h >>> 16; h = Math.imul(h, 0x45d9f3b);
  h ^= h >>> 16; h = Math.imul(h, 0x45d9f3b);
  h ^= h >>> 16;
  return (h >>> 0) / 4294967296;
}

/** The set piece that owns landing level i, as its running number, or -1 for ordinary levels. */
export function pieceAt(i, c) {
  if (!c.setPieces || i < 0) return -1;
  const slot = zoneSlot(i, c);
  const off = i - slotStartLevel(slot, c);
  for (let k = 0; k < c.pieces.length; k++) {
    const spec = c.pieces[k];
    const from = pieceOffset(spec, slot);
    if (off >= from && off < from + pieceLength(spec, slot)) return slot * c.pieces.length + k;
  }
  return -1;
}
export const pieceSpec = (piece, c) => c.pieces[piece % c.pieces.length];
// In the odd zones of a run a piece may start elsewhere and be a different length (`oddOffset`, `oddLevels`).
const pieceOffset = (spec, slot) => (slot % 2 === 1 && spec.oddOffset != null ? spec.oddOffset : spec.offset);
const pieceLength = (spec, slot) => (slot % 2 === 1 && spec.oddLevels != null ? spec.oddLevels : spec.levels);
export const pieceLevels = (piece, c) => pieceLength(pieceSpec(piece, c), Math.floor(piece / c.pieces.length));
/** A piece is of its `kind` in the run's first zone and every second one after it, and of `odd` (when it has one) between. */
export const pieceKind = (piece, c) => {
  const spec = pieceSpec(piece, c);
  const kind = Math.floor(piece / c.pieces.length) % 2 === 1 && spec.odd ? spec.odd : spec.kind;
  // slingshot runs are switched off for now (c.slingRuns): a hoop run stands in for one
  return kind === 'slings' && !c.slingRuns ? 'hoops' : kind;
};
/** The height of a meteor's mat at world time t: it falls through its span and starts again at the top. */
export const meteorY = (m, t) => m.top + (m.offset + m.speed * t) % m.span;
/**
 * Where its middle is at world time t. It falls on a slant, `slope` units sideways for each unit down,
 * and rebounds off the side walls: it travels to and fro across a band `range` wide that starts at `lo`.
 * The wind pushes it too: `windA` to and fro with the breeze, `windB` with the gusts (the same wind she feels).
 */
export const meteorX = (m, t) => {
  const v = meteorFold(m, t);
  return m.lo + (v <= m.range ? v : 2 * m.range - v);
};
/** The way it is travelling at world time t: 1 to the right, -1 to the left. */
export const meteorHeading = (m, t) => (meteorFold(m, t) <= m.range ? 1 : -1) * (m.slope < 0 ? -1 : 1);
const meteorFold = (m, t) => {
  // the wind pushes every rock of a shower the same way at once: with the breeze, and with the gusts
  const sway = m.windA * Math.sin(t * m.windRate) + m.windB * Math.sin(t * m.windRate * 2.9 + 1.7);
  const v = (m.x0 + m.slope * ((m.offset + m.speed * t) % m.span) + sway) % (2 * m.range);
  return v < 0 ? v + 2 * m.range : v;
};
export const pieceFirstLevel = (piece, c) => slotStartLevel(Math.floor(piece / c.pieces.length), c) + pieceOffset(pieceSpec(piece, c), Math.floor(piece / c.pieces.length));
/** True for the last level of a set piece, which carries its cloud cushion. */
export function isCushion(i, c) {
  const piece = pieceAt(i, c);
  return piece >= 0 && i === pieceFirstLevel(piece, c) + pieceLevels(piece, c) - 1;
}
/** True where rising air replaces gravity: the levels of a thermal below its cushion. */
export function inThermal(y, c) {
  const level = levelAt(y, c);
  const n = pieceAt(level, c);
  return n >= 0 && pieceKind(n, c) === 'thermal' && !isCushion(level, c);
}

/** True for a cloud that carries the launcher puzzle (see config lifts). */
export function liftCloud(i, c) {
  if (!c.lifts) return false;
  const piece = pieceAt(i, c);
  return piece >= 0 && isCushion(i, c) && c.liftPieces.includes(piece % c.pieces.length);
}
/**
 * How many levels up the first trampoline above the puzzle is, and how many levels its trampolines rise,
 * for a puzzle whose cloud is `meters` up: a level less below liftEarlyMeters, and six at every height in
 * the no-boost mode. It goes by the height of the cloud, not by how many puzzles came before.
 */
export const liftGapFor = (meters, c) => (!c.boost ? c.liftGapNoBoost : meters < c.liftEarlyMeters ? c.liftGapEarly : c.liftGap);
export const liftHeightFor = (meters, c) => (!c.boost ? c.liftHeightNoBoost : meters < c.liftEarlyMeters ? c.liftHeightEarly : c.liftHeight);
const liftGapMax = (c) => Math.max(c.liftGap, c.liftGapEarly, c.liftGapNoBoost);
export const liftSinkOf = (c) => (c.boost ? c.liftSink : c.liftSinkNoBoost);
/** How many levels above the puzzle cloud at `cloud` the first trampoline is: it depends on how high the cloud is. */
export const liftGapOf = (cloud, c) => liftGapFor((cloud * c.gap) / c.unitsPerMeter, c);
/** True for the empty levels above such a cloud. */
export function liftGapAt(i, c) {
  for (let j = 1, n = liftGapMax(c); j < n; j++) if (liftCloud(i - j, c)) return j < liftGapOf(i - j, c);
  return false;
}
/** The puzzle cloud that level i is the first trampoline above, or -1. */
export function liftTopOf(i, c) {
  for (let j = 1, n = liftGapMax(c); j <= n; j++) if (liftCloud(i - j, c)) return j === liftGapOf(i - j, c) ? i - j : -1;
  return -1;
}
/** True for the first trampoline above such a cloud: always a plain one, and always there. */
export const liftTop = (i, c) => liftTopOf(i, c) >= 0;

/** True for a puzzle cloud that carries the seesaw; the others carry the launcher puzzle. */
export const seesawCloud = (i, c) => c.seesaws && liftCloud(i, c) && zoneSlot(i, c) % c.seesawEvery === c.seesawTurn;
/** Which end of seesaw s the point x is over: 1 the rock's, -1 hers. */
export const seesawSide = (s, x) => ((x - s.x) * s.rockSide >= 0 ? 1 : -1);
/** How far along the plank from the pivot x counts as: never nearer than seesawInner. */
export const seesawReach = (s, x, c) => clamp(Math.abs(x - s.x), c.seesawInner, c.seesawHalf);
/** How far above the cloud the top of the plank is at x, with the plank tilted a. */
export const seesawHeight = (s, x, c, a = s.a) => c.seesawPivot - c.seesawSwing * (seesawReach(s, x, c) / c.seesawHalf) * a * seesawSide(s, x);
/** How far above the cloud the rock's end of the plank is, where the rock sits, with the plank tilted a. */
export const seesawRockRest = (a, c) => c.seesawPivot - c.seesawSwing * c.seesawRockAt * a;
/** The speed a hop off the plank at x leaves with, where a plain bounce leaves with `plain`. */
export const seesawHop = (s, x, plain, c) => plain * (c.seesawSoft + (1 - c.seesawSoft) * (seesawReach(s, x, c) - c.seesawInner) / (c.seesawHalf - c.seesawInner));

/**
 * Stands the seesaw on the cloud at `level`, with her half of the plank under the first trampoline above
 * (at topX) and the rock's end toward the middle of the sky.
 */
function generateSeesaw(run, level, topX) {
  const c = run.cfg;
  const here = c.worlds[worldAt(level, c)];
  const rockSide = topX < c.worldWidth / 2 ? 1 : -1;
  const x = clamp(topX + rockSide * c.seesawHalf / 2, c.seesawHalf + 24, c.worldWidth - c.seesawHalf - 24);
  // the rock's time in the air: a different one for every seesaw, as a share of a plain bounce's in that world
  const air = 2 * c.launchNormal * here.launch / (c.gravity * here.gravity);
  const flight = air * (c.seesawFlightMin + (c.seesawFlightMax - c.seesawFlightMin) * hash01(c, level, 41));
  run.seesaws.push({
    level, x, rockSide, gap: liftGapOf(level, c), flight, a: 1, prevA: 1, ride: 0,
    rockFly: false, rockH: seesawRockRest(1, c), rockV: 0, rockRide: false,
    tossedAt: -99, landedAt: -99, thrownAt: -99, quality: 0,
  });
}

/** How far above its cloud the mat of lift l is, t seconds after its launch (negative: resting). */
export function liftHeight(l, t, c) {
  const rest = c.liftRest;
  if (t < 0) return rest;
  if (t < c.liftRise) {
    const u = 1 - t / c.liftRise;
    return rest + (l.top - rest) * (1 - u * u);
  }
  return Math.max(rest, l.top - l.sink * (t - c.liftRise));
}

/**
 * Stands the three trampolines and their launchers on the cloud at `level`: launcher, trampoline,
 * launcher, trampoline, launcher, trampoline in a row, liftPitch apart, each launcher close beside its own
 * trampoline. The row runs toward the side the first trampoline above (at topX) is on, so the last
 * trampoline of the row (place 2) is within a hop of it, and the first trampoline (place 0) is one long
 * bounce back from the last launcher.
 */
function generateLifts(run, level, topX) {
  const c = run.cfg;
  // the trampolines sink as slowly, against her bounces, in a light world as in a heavy one
  const here = c.worlds[worldAt(level, c)];
  const sink = liftSinkOf(c) * Math.min(1, here.gravity / here.launch);
  const span = 2 * c.liftPitch + c.liftPadAside + c.liftPadWidth / 2 + c.liftWidth / 2;
  const first = (c.worldWidth - span) / 2 + c.liftPadWidth / 2;
  const mirrored = topX < c.worldWidth / 2;
  const gap = liftGapOf(level, c);
  const top = liftHeightFor((level * c.gap) / c.unitsPerMeter, c) * c.gap;
  for (let k = 0; k < 3; k++) {
    const pad = first + k * c.liftPitch;
    const x = pad + c.liftPadAside;
    run.lifts.push({
      level, k, gap, x: mirrored ? c.worldWidth - x : x, padX: mirrored ? c.worldWidth - pad : pad, w: c.liftWidth,
      top, sink, t: -1, h: c.liftRest, prevH: c.liftRest, pressedAt: -99,
    });
  }
}

/** The level that carries a zone's keepsake: an ordinary trampoline in the first two thirds of the zone. */
export function keepsakeLevel(slot, c) {
  let level = slotStartLevel(slot, c) + 6 + Math.floor(hash01(c, slot, 9) * 104);
  while (pieceAt(level, c) >= 0 || liftGapAt(level, c)) level++;
  return level;
}

/** How many zone gates lie below landing level i in this run: the sky is harder with each (0 with tiers off). */
export const tierAt = (i, c) => (c.tiers ? zoneSlot(i, c) : 0);

export function bedTypeFor(i, c) {
  if (liftTop(i, c)) return 'normal';
  const t = tierAt(i, c);
  const driftEvery = c.worlds[worldAt(i, c)].driftEvery || (t >= c.tierDriftFrom ? c.tierDriftEvery : c.driftEvery);
  if (i >= c.powerFrom && i % c.powerEvery === 0) return 'power';
  if (i >= c.rotateFrom && i % c.rotateEvery === 0) return 'rotate';
  if (i >= c.driftFrom && i % driftEvery === 0) return 'drift';
  return plainOrNew(i, t, c);
}

/** What a plain trampoline at level i of tier t becomes: one of the new kinds, or stays plain. */
function plainOrNew(i, t, c) {
  if (t < 1) return 'normal';
  const r = hash01(c, i, 30);
  // each kind keeps its own band of the hash whatever the tier
  let edge = c.bumperShare;
  if (r < edge) return t >= c.bumperFrom ? 'bumper' : 'normal';
  edge += c.blinkShare;
  if (r < edge) return t >= c.blinkFrom ? 'blink' : 'normal';
  edge += c.crumbleShare;
  if (r < edge) return t >= c.crumbleFrom && i % 2 === 1 ? 'crumble' : 'normal';
  return 'normal';
}

/** True where a whole level is missing (see config gapFrom). */
export function isGap(i, c) {
  if (tierAt(i, c) < c.gapFrom || i % 2 !== 0 || hash01(c, i, 33) >= c.gapShare) return false;
  if (pieceAt(i, c) >= 0 || pieceAt(i - 1, c) >= 0 || pieceAt(i + 1, c) >= 0) return false;
  if (liftGapAt(i, c) || liftTop(i, c) || liftTop(i - 1, c)) return false;
  const slot = zoneSlot(i, c);
  if (i === slotStartLevel(slot, c) || i === keepsakeLevel(slot, c) || hasBalloon(i, c)) return false;
  return bedTypeFor(i - 1, c) !== 'crumble' && bedTypeFor(i + 1, c) !== 'crumble';
}

/** True while a blinking mat is there to land on at world time t; always true for every other kind. */
export const solidAt = (bed, t, c) => bed.type !== 'blink' || (t + bed.phase) % c.blinkPeriod < c.blinkOn;

/** How near its middle (as a share of its width) a landing on a bed must be to count as perfect. */
export const perfectShare = (bed, c) => (bed.type === 'bumper' ? c.bumperPerfect : c.perfectFraction);

/** The trampoline level that carries the n-th safety balloon of the run (see config balloonFirst). */
export function balloonLevel(n, c) {
  const level = c.balloonFirst + n * c.balloonGap + ((n * (n - 1)) / 2) * c.balloonGapGrowth;
  if (!noPickupAt(level, c)) return level;
  // inside a set piece (or under a meteor shower's cloud): it moves to the nearest trampoline that can carry one, below for choice
  let up = level;
  while (noPickupAt(up, c)) up++;
  let down = level;
  while (down > 0 && noPickupAt(down, c)) down--;
  return down > 0 && level - down <= up - level ? down : up;
}

/**
 * True for the trampoline directly under the cloud a meteor shower starts on. That cloud hangs low
 * enough to hide anything floating above the trampoline, so nothing is hung there: what it would have
 * carried goes to the trampoline below it.
 */
export function underCloud(i, c) {
  const piece = pieceAt(i + 1, c);
  return piece >= 0 && pieceKind(piece, c) === 'meteors' && i + 1 === pieceFirstLevel(piece, c);
}
const noPickupAt = (i, c) => pieceAt(i, c) >= 0 || underCloud(i, c) || liftGapAt(i, c);

export function hasBalloon(i, c) {
  if (c.balloonFirst < 0) return false;
  for (let n = 0; ; n++) {
    const level = balloonLevel(n, c);
    if (level >= i) return level === i;
  }
}

export function pickupFor(i, c) {
  if (underCloud(i, c)) return null;
  if (hasBalloon(i, c)) return 'balloon';
  // the trampoline under a meteor shower's cloud hands its pickup down to this one, if this one has none
  return cyclePickup(i, c) || (underCloud(i + 1, c) ? cyclePickup(i + 1, c) : null);
}

/** The pickup the cycle gives level `i`, whatever stands there. */
function cyclePickup(i, c) {
  // higher tiers space the pickup slots further apart
  const t = tierAt(i, c);
  const every = c.pickupEvery + c.tierPickupWider.filter((from) => t >= from).length;
  if (i < c.pickupFrom || i % every !== c.pickupFrom % every) return null;
  return c.pickupCycle[Math.floor((i - c.pickupFrom) / every) % c.pickupCycle.length];
}

/** Sets a bed's current x and angle for world time `time`. */
export function applyPose(bed, time, c) {
  if (bed.type === 'drift') bed.x = bed.base + Math.sin(time * c.driftRate + bed.phase) * c.driftAmp * c.worlds[bed.world].driftAmp * (bed.move ?? 1);
  else if (bed.type === 'rotate') bed.a = Math.sin(time * c.rotateRate + bed.phase) * c.rotateAmp * (bed.move ?? 1);
}

/** Appends trampoline index `i` to the run. */
export function generateBed(run, i) {
  const c = run.cfg;
  const prev = run.platforms[run.platforms.length - 1];
  const d = Math.min(i / c.difficultyLevels, 1);
  const t = tierAt(i, c);
  const x = i === 0
    ? c.worldWidth / 2
    : clamp((prev ? prev.base : c.worldWidth / 2) + (nextRandom(run) - 0.5) * (c.xSpread + d * c.xSpreadGrowth + Math.min(t, c.tierSpreadCap) * c.tierSpread), c.xMin, c.xMax);
  const type = bedTypeFor(i, c);
  let w = i === 0 ? c.firstBedWidth : Math.max(c.bedWidthMin, c.bedWidth - d * c.bedWidthShrink - t * c.tierWidthShrink);
  if (type === 'bumper') w *= c.bumperWidth;
  const a = i < 2 ? 0 : (nextRandom(run) - 0.5) * (c.angleRange + d * c.angleRangeGrowth);
  const phase = nextRandom(run) * c.phaseRange;
  const piece = pieceAt(i, c);
  // A set piece ends in a cloud cushion. A meteor shower also starts on one: the cloud its rocks sink into.
  // (It is a floor only while she is near it: the recovery line follows her up the rocks as it does everywhere.)
  const cushion = piece >= 0 && (isCushion(i, c) || (pieceKind(piece, c) === 'meteors' && i === pieceFirstLevel(piece, c)));
  // Inside a set piece the bed is still rolled, so the layout above is unchanged, but it is either a
  // ghost (nothing there) or replaced by a cloud cushion across the whole sky. `base` keeps the rolled
  // position, because the next bed is placed relative to it.
  // A missing level is a ghost too: rolled, so the beds above stay where they were, but not there.
  // The levels above a launcher puzzle's cloud are ghosts as well: that gap is the puzzle.
  const gap = piece < 0 && (isGap(i, c) || liftGapAt(i, c));
  const bed = {
    i, x: cushion ? c.worldWidth / 2 : x, base: x, y: -i * c.gap, w: cushion ? c.worldWidth : w,
    a: cushion ? 0 : a, baseA: a, phase,
    type: cushion ? 'cushion' : type,
    pickup: piece >= 0 || gap ? null : pickupFor(i, c),
    prevX: x, prevA: 0,
    world: worldAt(i, c), slideV: 0,
    ghost: (piece >= 0 && !cushion) || gap,
    move: 1 + c.tierMove * Math.min(t, c.tierMoveCap),
    brokenAt: -1,
  };
  applyPose(bed, run.time, c);
  bed.prevX = bed.x;
  bed.prevA = bed.a;
  run.platforms.push(bed);
  if (piece >= 0 && i === pieceFirstLevel(piece, c)) generatePiece(run, piece, i);
  // (a launcher puzzle is laid out once the trampoline above it is known, long before she is near)
  const under = liftTopOf(i, c);
  if (under >= 0) { if (seesawCloud(under, c)) generateSeesaw(run, under, bed.base); else generateLifts(run, under, bed.base); }
  if (piece < 0 && i === keepsakeLevel(zoneSlot(i, c), c)) generateKeepsake(run, bed);
  return bed;
}

/** Fills a set piece that starts at level `first`: a thermal's river of stars, or a field of balloons. */
function generatePiece(run, piece, first) {
  const c = run.cfg;
  const levels = pieceLevels(piece, c);
  const star = (x, y, value, level) => run.stars.push({ x, y, value, level, keepsake: -1, taken: false });
  if (pieceKind(piece, c) === 'thermal') {
    const bottom = -first * c.gap - 30;
    const top = -(first + levels - 1) * c.gap + 40;
    const phase = hash01(c, first, 5) * 6.28;
    for (let j = 0; bottom - j * c.thermalStarGap >= top; j++) {
      const y = bottom - j * c.thermalStarGap;
      const big = j % c.thermalBigEvery === c.thermalBigEvery - 1;
      star(c.worldWidth / 2 + Math.sin(phase + j * 0.42) * 230, y, big ? c.bigStar : 1, levelAt(y, c));
    }
  } else if (pieceKind(piece, c) === 'hoops') {
    // a winding line of hoops, evenly spaced from just above the last trampoline to just under the
    // cushion; the first hangs over that trampoline and the line eases out into its curve
    const bottom = -first * c.gap - 60;
    const top = -(first + levels - 1) * c.gap + 110;
    const count = Math.floor((bottom - top) / c.hoopGap) + 1;
    const spacing = (bottom - top) / (count - 1);
    const phase = hash01(c, first, 6) * 6.28;
    const below = run.platforms.find((b) => b.i === first - 1);
    const entry = clamp(below ? below.base : c.worldWidth / 2, 170, c.worldWidth - 170);
    for (let j = 0; j < count; j++) {
      const y = bottom - j * spacing;
      const curve = c.worldWidth / 2 + Math.sin(phase + j * 0.7) * 190 + (hash01(c, first + j, 7) - 0.5) * 40;
      const x = entry + (curve - entry) * Math.min(1, j / 2);
      run.hoops.push({ x, y, level: levelAt(y, c), cool: 0 });
      star(x, y, j % c.hoopBigEvery === c.hoopBigEvery - 1 ? c.bigStar : 1, levelAt(y, c));
    }
  } else if (pieceKind(piece, c) === 'slings') {
    // A winding line of bodies to swing round, evenly spaced from just above the last trampoline to a
    // little under the cushion, further apart with each tier. A star hangs halfway along each flight.
    const bottom = -first * c.gap - 70;
    const top = -(first + levels - 1) * c.gap + 150;
    const apart = Math.min(c.slingGapMax, c.slingGap + c.slingGapTier * tierAt(first, c)) * c.gap;
    const count = Math.floor((bottom - top) / apart) + 1;
    const spacing = (bottom - top) / (count - 1);
    const phase = hash01(c, first, 6) * 6.28;
    const below = run.platforms.find((b) => b.i === first - 1);
    const entry = clamp(below ? below.base : c.worldWidth / 2, 170, c.worldWidth - 170);
    let lastX = entry, lastY = bottom;
    for (let j = 0; j < count; j++) {
      const y = bottom - j * spacing;
      const curve = c.worldWidth / 2 + Math.sin(phase + j * 0.9) * 170 + (hash01(c, first + j, 7) - 0.5) * 40;
      const x = j === 0 ? entry : clamp(curve, lastX - 190, lastX + 190);
      run.slings.push({ x, y, level: levelAt(y, c), cool: 0 });
      if (j > 0) star((x + lastX) / 2, (y + lastY) / 2, j % c.slingBigEvery === 0 ? c.bigStar : 1, levelAt((y + lastY) / 2, c));
      lastX = x; lastY = y;
    }
  } else if (pieceKind(piece, c) === 'meteors') {
    // Rocks scattered through the shower, all falling at one speed on the same slant and rebounding
    // off the side walls, from just under the top cushion down into the cloud at the foot, where they
    // start again at the top. Each has a height of its own, far enough from the next that two never
    // touch as they cross, and its own place across the sky (a golden-ratio step from the last).
    // Stars hang still among them.
    const last = first + levels - 1;
    const floor = -first * c.gap; // the cushion at the foot
    const top = -last * c.gap + 46;
    const span = floor + c.meteorSink - top;
    const t = tierAt(first, c);
    const w = Math.max(c.meteorWidthMin, c.meteorWidth - t * c.meteorWidthShrink);
    // the rocks keep the tempo of a light world, where bounces are long and floaty: they fall slower there
    const here = c.worlds[worldAt(first, c)];
    const speed = (c.meteorSpeed + hash01(c, first, 50) * c.meteorSpeedSpread) * (1 + c.meteorTierSpeed * Math.min(t, c.meteorTierCap)) * Math.min(1, here.gravity / here.launch);
    const slope = (hash01(c, first, 51) < 0.5 ? -1 : 1) * c.meteorSlope;
    const range = c.worldWidth - 2 * c.meteorEdge;
    // The wind she feels here (see windFor in sim.js) pushes the rocks about as well: its breeze and its
    // gusts, each worth meteorWind units of sideways travel for a unit of wind.
    const blow = Math.min(t, c.tierWindCap);
    const windA = ((first >= c.windFromLevel ? c.windAmp + c.tierWind * blow : 0) + here.wind) * c.meteorWind;
    const windB = ((t >= c.tierGustFrom ? c.tierGust * (blow - c.tierGustFrom + 1) : 0) + here.gust) * c.meteorWind;
    // one rock to every meteorEvery of the height, so that two never touch as they cross
    const n = Math.max(2, Math.floor(span / (t >= c.meteorThinFrom ? c.meteorEveryThin : c.meteorEvery) + 0.5));
    const shift = hash01(c, first, 60);
    for (let j = 0; j < n; j++) {
      const offset = (j + 0.45 + 0.1 * hash01(c, first + j, 61)) / n * span;
      const x0 = (shift + j * 0.6180339887) % 1 * 2 * range;
      run.meteors.push({ x0, top, span, offset, speed, w, level: last, slope, lo: c.meteorEdge, range, floor, windA, windB, windRate: c.windRate });
    }
    for (let j = 0, l = first + 1; l < last; j++, l += 2) {
      star(c.worldWidth / 2 + Math.sin(hash01(c, first, 5) * 6.28 + j * 1.1) * 250, -l * c.gap - 40, j % 5 === 4 ? c.bigStar : 1, l);
    }
  } else {
    // A row of balloons at every level below the cushion, each with a star above it. Rows alternate
    // so that a balloon never hangs directly over one in the row below. How many a row holds
    // depends on the tier: three and two at first, two and two from balloonThinFrom, two and one
    // from balloonSparseFrom.
    const t = tierAt(first, c);
    const band = t >= c.balloonSparseFrom ? 2 : t >= c.balloonThinFrom ? 1 : 0;
    for (let l = first; l < first + levels; l++) {
      if (isCushion(l, c)) continue;
      const y = -l * c.gap + (hash01(c, l, 8) - 0.5) * 24;
      const pair = (l - first) % 2 === 1;
      const n = band === 0 ? (pair ? 2 : 3) : band === 1 ? 2 : pair ? 1 : 2;
      for (let k = 0; k < n; k++) {
        const h = hash01(c, l, 10 + k);
        const x = band === 0 ? (pair ? 230 : 120) + k * 220 + h * 60
          : band === 1 ? (pair ? 285 + k * 275 : 120 + k * 330) + h * 60
            : pair ? 345 + h * 50 : 230 + k * 220 + h * 60;
        run.balloons.push({ x, y, level: l, popped: false });
        const big = hash01(c, l, 20 + k) < c.balloonBigShare;
        star(x, y - c.balloonRadius - c.balloonStarLift, big ? c.bigStar : 1, l);
      }
    }
  }
}

/** Hangs the zone's keepsake beside `bed`, unless it has already been found. */
function generateKeepsake(run, bed) {
  const c = run.cfg;
  const zone = zoneId(bed.i, c);
  if (((c.keepsakesOwned | run.keepsakesFound) & (1 << zone)) !== 0) return;
  const kx = clamp(bed.base < c.worldWidth / 2 ? bed.base + 215 : bed.base - 215, 50, c.worldWidth - 50);
  run.stars.push({ x: kx, y: bed.y - 100, value: 0, level: bed.i, keepsake: zone, taken: false });
}

/** Keeps beds from topLevel - behind to topLevel + ahead. */
export function maintainWindow(run) {
  const c = run.cfg;
  while (run.platforms[run.platforms.length - 1].i < run.topLevel + c.bedsAhead) {
    generateBed(run, run.platforms[run.platforms.length - 1].i + 1);
  }
  const lowest = run.topLevel - c.bedsBehind;
  if (run.platforms[0].i < lowest) {
    run.platforms = run.platforms.filter((b) => b.i >= lowest);
    run.stars = run.stars.filter((s) => s.level >= lowest && !s.taken);
    run.balloons = run.balloons.filter((b) => b.level >= lowest);
    run.hoops = run.hoops.filter((h) => h.level >= lowest);
    run.slings = run.slings.filter((h) => h.level >= lowest);
    run.meteors = run.meteors.filter((m) => m.level >= lowest);
    run.lifts = run.lifts.filter((l) => l.level >= lowest);
    run.seesaws = run.seesaws.filter((s) => s.level >= lowest);
  }
}
