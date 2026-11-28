// Deterministic test pilot shared by the JS and Kotlin test suites (keep both copies identical).
// It steers toward the next trampoline above its highest landing and uses powers at simple moments.

import { clamp, levelAt, meteorX, meteorY, seesawReach, worldAt } from './world.js';
import { slingFling } from './sim.js';

export function autopilot(run, stepIndex) {
  const p = run.player;
  const c = run.cfg;
  // swinging round a slingshot body: wind up fully, then let go when the fling would carry her to the
  // next body (or, from the last one, when it points nearly straight up)
  const swinging = run.orbitSling;
  if (swinging) {
    const idle = { steer: 0, pointerX: null, rescue: false, dash: false };
    if (run.orbitTime < 0.05) return { ...idle, hold: false };
    if (run.orbitWind < 1) return { ...idle, hold: true };
    const next = run.slings.find((s) => s.y < swinging.y - 10);
    const speed = slingFling(run, swinging.level, 1);
    const vx = -Math.sin(run.orbitAngle) * run.orbitDir * speed;
    let vy = Math.cos(run.orbitAngle) * run.orbitDir * speed;
    if (!next) return { ...idle, hold: vy > -0.96 * speed };
    const g = c.gravity * c.worlds[worldAt(swinging.level, c)].gravity;
    let x = p.x, y = p.y, reaches = false;
    for (let k = 0; k < 48; k++) {
      vy += g / 40;
      x += vx / 40;
      y += vy / 40;
      if (Math.hypot(x - next.x, y - next.y) < c.slingCatch * 0.55) { reaches = true; break; }
    }
    return { ...idle, hold: !reaches };
  }
  // the next thing to land on above the highest landing: a balloon in a balloon field, else a trampoline
  const target = run.platforms.find((b) => b.i > run.topLevel && !b.ghost && !(b.brokenAt >= 0)) || run.platforms[run.platforms.length - 1];
  let balloon = null;
  for (const b of run.balloons) {
    if (b.popped || b.y >= p.y - 10 || b.y <= target.y) continue; // only balloons above her and below the next trampoline
    if (!balloon || b.level < balloon.level || (b.level === balloon.level && Math.abs(b.x - p.x) < Math.abs(balloon.x - p.x))) balloon = b;
  }
  // in a hoop run: the lowest hoop above her
  const hoop = run.hoops.find((h) => h.y < p.y - 10 && h.y > target.y);
  // in a slingshot run: the lowest body above her
  const sling = run.slings.find((s) => s.y < p.y - 10 && s.y > target.y);
  // In a meteor shower: of the rocks she can come down on (her arc meets the falling mat, and she can
  // steer that far in the time), the one where she would land highest. Failing that the nearest rock
  // under her, and failing that the trampoline under her, to wait for a rock to come down.
  let rockX = 0, rockY = 0, rockCost = 1e9;
  // (only once she is in the shower: from the trampoline at its foot up to its top)
  if (run.meteors.length && p.y > run.meteors[0].top && p.y < run.meteors[0].top + run.meteors[0].span + 40) {
    const g = c.gravity * c.worlds[worldAt(levelAt(p.y, c), c)].gravity;
    let nearX = 0, nearY = 0, nearCost = 1e9;
    for (const m of run.meteors) {
      const my = meteorY(m, run.time);
      const rel = p.vy - m.speed;
      // her feet must get clear above the mat, with a little to spare, before coming down on it
      const below = p.y + c.playerRadius - my;
      const clear = (rel < 0 ? rel * rel / (2 * g) : 0) - below;
      if (my <= target.y || clear < 12) continue;
      const disc = rel * rel - 2 * g * below;
      const t = (-rel + Math.sqrt(disc)) / g;
      const landY = my + m.speed * t;
      if (t < 0.05 || landY > m.floor - c.meteorFade - 20) continue;
      // where the rock will be when she comes down on it
      const landX = meteorX(m, run.time + t);
      const dx = Math.abs(landX - p.x);
      if (dx <= 40 + 210 * t * t) { const cost = landY + dx * 0.5; if (cost < rockCost) { rockCost = cost; rockX = landX; rockY = my; } }
      else if (my > p.y && dx < nearCost) { nearCost = dx; nearX = landX; nearY = my; }
    }
    if (rockCost === 1e9 && nearCost < 1e9) { rockCost = 0; rockX = nearX; rockY = nearY; }
    if (rockCost === 1e9) {
      let under = null;
      for (const b of run.platforms) if (!b.ghost && !(b.brokenAt >= 0) && b.y > p.y) under = b;
      if (under) { rockCost = 0; rockX = under.x; rockY = under.y; }
    }
  }
  const rock = rockCost < 1e9;
  // At a launcher puzzle: throw the trampolines up one after another along the row, each once the one
  // before has sunk a little, and the last only when the first will be low enough to reach from its
  // launcher by the time she gets there; then climb them, the first thrown first. Of the mats she can
  // still come down on (her arc clears the mat where it will have sunk to, and she can steer that far
  // in the time) she makes for the highest. While she waits she bounces on a launcher whose trampoline
  // is already up: the middle one, a hop from the first trampoline, once all three are.
  let liftX = 0, liftY = 0, lift = false, puzzle = false;
  let cloud = -1;
  for (const l of run.lifts) if (run.topLevel >= l.level && run.topLevel < l.level + l.gap) cloud = l.level;
  if (cloud >= 0) {
    puzzle = true;
    const here = c.worlds[worldAt(cloud, c)];
    const g = c.gravity * here.gravity;
    const feet = p.y + c.playerRadius;
    const plane = -cloud * c.gap;
    // what the boost would add to her reach, while she has it
    const extra = c.boost && run.rescue ? (c.rescueVy * here.launch) ** 2 / (2 * g) - 30 : 0;
    // can she come down on something that is at height y now and sinking at `sink`, x away (with the boost, if she has it)?
    const onto = (y, x, sink) => {
      let at = y + sink * 1.2, t = 1.2;
      for (let pass = 0; pass < 2; pass++) {
        const disc = p.vy * p.vy - 2 * g * (feet - at);
        if (disc >= 0) t = (-p.vy + Math.sqrt(disc)) / g;
        at = y + sink * t;
      }
      const below = feet - at;
      if ((p.vy < 0 ? p.vy * p.vy / (2 * g) : 0) + extra - below < 14) return false;
      return Math.abs(x - p.x - p.vx * t * 0.7) <= 40 + 210 * t * t;
    };
    const sinking = (l) => (l.t >= c.liftRise ? l.sink : 0);
    const row = run.lifts.filter((l) => l.level === cloud);
    let next = -1, best = null;
    for (let k = 0; k < 3; k++) {
      const l = row[k];
      if (l.t < 0) { if (next < 0) next = k; continue; }
      if (onto(plane - l.h, l.x, sinking(l)) && (!best || l.h > best.h)) best = l;
    }
    lift = true;
    liftY = plane;
    if (next >= 0 && run.support <= cloud) {
      const prev = next > 0 ? row[next - 1] : null;
      // a bounce off a launcher: how high it carries her feet above the cloud, and how long it lasts
      const up = c.launchNormal * here.launch;
      const reach = c.liftPadHeight + up * up / (2 * g) + extra - c.liftReady;
      const first = row[0];
      const firstLow = next < 2 || first.t < 0 || first.h - first.sink * (2 * up / g * c.liftLead) <= reach;
      // (and she only sets off for the next launcher while she can still get there)
      const ready = !prev || (prev.t >= c.liftRise && prev.top - prev.h >= c.liftStagger && firstLow && onto(plane - c.liftPadHeight, row[next].padX, 0));
      liftX = ready ? row[next].padX : prev.padX;
    } else if (!target.ghost && onto(target.y, target.x, 0)) lift = false;
    else if (best) { liftX = best.x; liftY = plane - best.h; }
    else liftX = row[1].padX;
  }
  // At a seesaw: land on the high end where a hop lasts half the rock's time in the air, so that two hops
  // bring her down as the rock comes down; while the rock is up, make for the place on the plank whose hop
  // fills exactly the time that will be left after her next landing. Once thrown, make for the trampoline above.
  for (const s of run.seesaws) {
    if (run.topLevel < s.level || run.topLevel >= s.level + s.gap) continue;
    puzzle = true;
    lift = true;
    const here = c.worlds[worldAt(s.level, c)];
    const g = c.gravity * here.gravity;
    const air = 2 * c.launchNormal * here.launch / g;
    const plane = -s.level * c.gap;
    const feetH = plane - (p.y + c.playerRadius);
    // how far from the pivot a hop lasts `hop` seconds
    const from = (hop) => c.seesawInner + (c.seesawHalf - c.seesawInner) * clamp((hop / air - c.seesawSoft) / (1 - c.seesawSoft), 0, 1);
    let d = from(s.flight / 2);
    if (s.rockFly && !s.rockRide) {
      const top = c.seesawPivot + c.seesawSwing * c.seesawRockAt;
      const eta = (s.rockV + Math.sqrt(Math.max(0, s.rockV * s.rockV + 2 * g * (s.rockH - top)))) / g;
      const low = c.seesawPivot - c.seesawSwing * seesawReach(s, p.x, c) / c.seesawHalf;
      const land = (-p.vy + Math.sqrt(p.vy * p.vy + 2 * g * Math.max(0, feetH - low))) / g;
      const need = eta - land;
      if (need > c.seesawSoft * air && need < air) d = from(need);
    }
    liftX = s.x - s.rockSide * d;
    liftY = plane;
    if (run.time - s.thrownAt < 4 * air && feetH > 2 * c.gap) lift = false;
  }
  const tx = balloon ? balloon.x : hoop ? hoop.x : sling ? sling.x : rock ? rockX : lift ? liftX : target.x;
  const ty = balloon ? balloon.y : hoop ? hoop.y : sling ? sling.y : rock ? rockY : lift ? liftY : target.y;
  const dx = tx - p.x;
  let steer = Math.max(-1, Math.min(1, dx / 60));
  if (Math.abs(dx) < 12) steer = 0;
  // a rock's mat is narrow and she arrives fast: ease off early, so she does not sail over it
  if ((rock || puzzle) && !balloon && !hoop && !sling) steer = Math.max(-1, Math.min(1, (dx - p.vx * 0.3) / 60));
  const falling = p.vy > 0;
  const rescue = falling && run.rescue && p.y > ty + 30 && stepIndex % 7 === 0;
  const dash = run.dash > 0 && Math.abs(dx) > 220 && stepIndex % 11 === 0;
  return { steer, pointerX: null, rescue, dash };
}
