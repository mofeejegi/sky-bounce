import test from 'node:test';
import assert from 'node:assert/strict';
import { CONFIG } from '../src/config.js';
import {
  dangerLineY, createRun, startRun, step, advance, createStepper, queueAction, togglePause, collect, useRescue, useDash,
  altitudeMeters, score, fallDepth, deathCenterY, windAt, predictPath, zoneName, chaseIn, chaseFirstLevel, chaseLastLevel, chaseGap, chasePaceIn,
} from '../src/sim.js';
import { generateBed, liftCloud, liftGapAt, liftGapOf, liftTop, seesawCloud, seesawHeight, seesawRockRest, meteorHeading, meteorX, meteorY, pieceAt, pieceKind, slotStartLevel } from '../src/world.js';
import { autopilot } from '../src/autopilot.js';
import { loadV02 } from './v02-harness.mjs';

const H = CONFIG.fixedStep;
// v0.2 still had slow sky in the pickup rotation; parity checks against v0.2 use its cycle.
// v0.2 also held a single dash and had no set pieces.
const V02 = { ...CONFIG, pickupCycle: ['spring', 'dash', 'bubble', 'balloon'], balloonFirst: -1, balloonCap: 1, dashCap: 1, setPieces: false, tiers: false };
const bed = (o = {}) => {
  const b = { i: 0, x: 380, base: 380, y: 0, w: 200, a: 0, phase: 0, type: 'normal', pickup: null, world: 0, slideV: 0, ghost: false, ...o };
  b.baseA = b.a; b.prevX = b.x; b.prevA = b.a;
  return b;
};
const playing = (cfg = CONFIG) => { const run = createRun(cfg); startRun(run); return run; };
// The pieces the other way round: hoops and a second balloon field in a run's first zone, slingshots and meteors in its second.
const HOOPS_FIRST = { ...CONFIG, pieces: CONFIG.pieces.map((s) => ({ ...s, kind: s.odd || s.kind, odd: s.kind, offset: s.oddOffset ?? s.offset, levels: s.oddLevels ?? s.levels, oddOffset: s.offset, oddLevels: s.levels })) };
const stepN = (run, n, input = {}) => { const ev = []; for (let k = 0; k < n; k++) step(run, input, H, ev); return ev; };

// ---------------------------------------------------------------- v0.2 parity

test('layout generation matches v0.2 bed-for-bed (500 beds)', () => {
  const v02 = loadV02();
  const old = JSON.parse(v02("start();for(let i=28;i<500;i++)gen(i);JSON.stringify(platforms.map(t=>[t.i,t.base,t.y,t.w,t.a,t.phase,t.type,t.pickup]))"));
  const run = createRun(V02); startRun(run);
  for (let i = 28; i < 500; i++) generateBed(run, i);
  const now = JSON.parse(JSON.stringify(run.platforms.map((t) => [t.i, t.base, t.y, t.w, t.baseA, t.phase, t.type, t.pickup])));
  // Positions, widths, angles, pickups and bed types all match: these 500 levels are inside the home
  // world, which now runs to level 695 (other worlds have their own rules; Jupiter's mats drift more).
  assert.deepEqual(now, old);
});

test('single-step bounce response is bit-identical to v0.2 for every bed/power combination', () => {
  const v02 = loadV02();
  const cases = [
    { a: 0, type: 'normal', vx: 100, setup: '' },
    { a: 0.3, type: 'normal', vx: 100, setup: '' },
    { a: -0.42, type: 'normal', vx: -260, setup: '' },
    { a: 0.2, type: 'power', vx: 40, setup: '' },
    { a: -0.1, type: 'normal', vx: 300, setup: "collect('spring');" },
    { a: 0.05, type: 'normal', vx: 0, setup: 'combo=4;' },
  ];
  for (const k of cases) {
    const old = JSON.parse(v02(`reset();state='playing';${k.setup}platforms=[{i:0,x:380,base:380,y:0,w:200,a:${k.a},type:'${k.type}',squash:0}];p={x:385,y:-15,vx:${k.vx},vy:300};physics(.008);JSON.stringify([p.x,p.y,p.vx,p.vy,combo,charged,bounces])`));
    const run = playing();
    if (k.setup.includes('spring')) collect(run, 'spring');
    if (k.setup.includes('combo')) run.combo = 4;
    run.platforms = [bed({ a: k.a, type: k.type })];
    run.player = { x: 385, y: -15, vx: k.vx, vy: 300 };
    step(run, {}, 0.008);
    const p = run.player;
    assert.deepEqual([p.x, p.y, p.vx, p.vy, run.combo, run.charged, run.bounces], old, JSON.stringify(k));
  }
});

test('full seeded run with scripted steering matches v0.2 step-for-step on static beds', () => {
  const v02 = loadV02();
  v02('start()');
  const run = createRun(V02); startRun(run);
  let compared = 0;
  for (let n = 0; n < 6000 && run.status === 'playing'; n++) {
    const s = autopilot(run, n).steer;
    const steer = s > 0.5 ? 1 : s < -0.5 ? -1 : 0; // v0.2 only has digital keys
    const keys = steer > 0 ? "keys.clear();keys.add('ArrowRight')" : steer < 0 ? "keys.clear();keys.add('ArrowLeft')" : 'keys.clear()';
    const old = JSON.parse(v02(`${keys};physics(${H});JSON.stringify([p.x,p.y,p.vx,p.vy,topLevel,bounces,state])`));
    step(run, { steer }, H);
    if (run.topLevel >= CONFIG.driftFrom - 1) break; // moving beds intentionally diverge (pose ordering fix)
    const p = run.player;
    assert.deepEqual([p.x, p.y, p.vx, p.vy, run.topLevel, run.bounces, run.status], old, `step ${n}`);
    compared++;
  }
  assert.ok(compared > 600, `compared ${compared} steps`);
});

// ---------------------------------------------------------------- collisions and bounce

test('flat trampoline collision launches upward and recharges rescue', () => {
  const run = playing();
  run.rescue = false;
  run.platforms = [bed()];
  run.player = { x: 380, y: -15, vx: 100, vy: 300 };
  const ev = stepN(run, 1);
  assert.ok(run.player.vy < 0);
  assert.equal(run.bounces, 1);
  assert.equal(run.rescue, true);
  assert.equal(ev.find((e) => e.type === 'landed').bed, 0);
});

test('tilt redirects the bounce toward the low end; incoming momentum shapes it', () => {
  const launch = (a, vx) => {
    const run = playing();
    run.platforms = [bed({ a })];
    run.player = { x: 380, y: -15, vx, vy: 300 };
    stepN(run, 1);
    return run.player.vx;
  };
  assert.ok(launch(0.3, 0) > 100, 'positive tilt launches right');
  assert.ok(launch(-0.3, 0) < -100, 'negative tilt launches left');
  assert.ok(launch(0, 200) > launch(0, -200) + 150, 'tangential velocity is retained');
});

test('beds are one-sided: rising from below passes through', () => {
  const run = playing();
  run.platforms = [bed()];
  run.player = { x: 380, y: 30, vx: 0, vy: -500 };
  stepN(run, 30);
  assert.equal(run.bounces, 0);
  assert.ok(run.player.y < -13);
});

test('edge tolerance: 5 units beyond half-width lands, further misses', () => {
  const hit = (dx) => {
    const run = playing();
    run.platforms = [bed()];
    run.player = { x: 380 + dx, y: -15, vx: 0, vy: 300 };
    stepN(run, 1);
    return run.bounces;
  };
  assert.equal(hit(104), 1);
  assert.equal(hit(106), 0);
});

test('perfect landings build combo lift capped at five; an off-centre hit resets it', () => {
  const run = playing();
  const speeds = [];
  for (let k = 0; k < 7; k++) {
    run.platforms = [bed()];
    run.player = { x: 380, y: -15, vx: 0, vy: 300 };
    speeds.push(stepN(run, 1).find((e) => e.type === 'landed').speed);
  }
  assert.deepEqual(speeds, [578, 591, 604, 617, 630, 630, 630]);
  run.platforms = [bed()];
  run.player = { x: 380 + 80, y: -15, vx: 0, vy: 300 };
  stepN(run, 1);
  assert.equal(run.combo, 0);
});

test('all bed poses update before contact tests, even when a landing happens', () => {
  const run = playing();
  run.time = 1;
  run.platforms = [bed(), bed({ i: 1, y: -115, type: 'drift', phase: 0.5 })];
  run.player = { x: 380, y: -15, vx: 0, vy: 300 };
  stepN(run, 1);
  assert.equal(run.bounces, 1);
  const d = run.platforms.find((b) => b.i === 1);
  assert.equal(d.x, 380 + Math.sin(run.time * CONFIG.driftRate + 0.5) * CONFIG.driftAmp);
});

test('side walls clamp and reflect with restitution', () => {
  const run = playing();
  run.platforms = [];
  run.player = { x: 20, y: -500, vx: -600, vy: 0 };
  const ev = stepN(run, 2);
  assert.equal(run.player.x >= CONFIG.wallMargin, true);
  assert.ok(run.player.vx > 0 && run.player.vx < 600 * 0.46);
  assert.ok(ev.some((e) => e.type === 'wall'));
});

// ---------------------------------------------------------------- recovery and scoring

test('a four-level fall survives; crossing five levels below the best landing ends the run', () => {
  const run = playing();
  run.topLevel = 10;
  run.platforms = [];
  run.player = { x: 380, y: -6 * 115, vx: 0, vy: 10 };
  stepN(run, 1);
  assert.equal(run.status, 'playing');
  assert.equal(fallDepth(run), 4);
  run.player.y = deathCenterY(run) + 1;
  const ev = stepN(run, 1);
  assert.equal(run.status, 'over');
  assert.equal(ev.find((e) => e.type === 'runEnded').score, score(run));
});

test('peak flight raises score but not the fall boundary', () => {
  const run = playing();
  run.platforms = [];
  run.player = { x: 380, y: -1000, vx: 0, vy: 0 };
  const before = deathCenterY(run);
  stepN(run, 1);
  assert.equal(score(run), 100);
  assert.equal(deathCenterY(run), before);
  assert.equal(altitudeMeters(run), 100);
});

test('rescue boost: once per landing, refilled by any landing including lower beds', () => {
  const run = playing();
  assert.equal(useRescue(run), true);
  const vy = run.player.vy;
  assert.equal(useRescue(run), false);
  assert.equal(run.player.vy, vy);
  run.topLevel = 6;
  run.platforms = [bed({ i: 3, y: -345 })];
  run.player = { x: 380, y: -360, vx: 0, vy: 300 };
  stepN(run, 1);
  assert.equal(run.rescue, true);
  assert.equal(run.topLevel, 6, 'lower landing does not lower topLevel');
});

// ---------------------------------------------------------------- powers

test('pickups collect exactly once and count even when capped', () => {
  const run = playing();
  const b = run.platforms[2];
  run.player = { x: b.x, y: b.y - 55, vx: 0, vy: 0 };
  step(run, {}, 0.001);
  assert.equal(run.charged, 3);
  assert.equal(run.pickups, 1);
  step(run, {}, 0.001);
  assert.equal(run.pickups, 1);
  collect(run, 'spring'); collect(run, 'spring');
  assert.equal(run.charged, 6);
  assert.equal(run.pickups, 3);
});

test('charged springs replace launch speed, spend one charge per landing (lower beds too)', () => {
  const run = playing();
  collect(run, 'spring');
  run.platforms = [bed()];
  run.player = { x: 380, y: -15, vx: 0, vy: 300 };
  const e = stepN(run, 1).find((x) => x.type === 'landed');
  assert.equal(run.charged, 2);
  assert.equal(e.speed, 790 + 13);
  assert.ok(run.player.vy < -780);
});

test('air dash: banked up to three, held direction wins, fallback to velocity then right', () => {
  const run = playing();
  for (let k = 0; k < 5; k++) collect(run, 'dash');
  assert.equal(run.dash, 3);
  assert.equal(useDash(run, -1), true);
  assert.equal(run.player.vx, -650);
  assert.equal(run.dash, 2);
  assert.equal(useDash(run, 1), true);
  assert.equal(useDash(run, 1), true);
  assert.equal(useDash(run, 1), false);
  collect(run, 'dash');
  run.player.vx = -5;
  useDash(run, 0);
  assert.equal(run.player.vx, -650);
  collect(run, 'dash');
  run.player.vx = 0;
  useDash(run, 0);
  assert.equal(run.player.vx, 650);
  assert.ok(run.player.vy <= -250);
});

test('slow sky: unscaled 8 s timer, world runs at 0.55, duplicate resets to 8', () => {
  const run = playing();
  run.platforms = [];
  run.topLevel = -1000; // move the loss line far away for a free-fall timing test
  run.player = { x: 380, y: -100, vx: 0, vy: 0 };
  collect(run, 'bubble');
  stepN(run, 120);
  assert.ok(Math.abs(run.slow - 7) < 1e-9);
  assert.ok(Math.abs(run.time - 0.55) < 1e-9);
  collect(run, 'bubble');
  assert.equal(run.slow, 8);
  const ev = stepN(run, 8 * 120 + 2);
  assert.ok(ev.some((e) => e.type === 'slowEnded'));
});

test('safety balloons stack to three; each saves one fall; a fourth converts', () => {
  const run = playing();
  run.platforms = [];
  run.topLevel = 10;
  collect(run, 'balloon'); collect(run, 'balloon'); collect(run, 'balloon');
  assert.equal(run.balloon, 3);
  assert.equal(run.charged, 0);
  run.rescue = false;
  const extra = [];
  collect(run, 'balloon', extra);
  assert.equal(run.balloon, 3);
  assert.equal(run.rescue, true);
  assert.equal(run.charged, 1);
  assert.equal(extra[0].converted, true);
  for (let left = 2; left >= 0; left--) {
    run.balloonGrace = 0;
    run.player = { x: 380, y: -650, vx: 0, vy: 300 };
    const ev = stepN(run, 1);
    assert.equal(run.balloon, left);
    assert.equal(run.player.vy, -950); // set after integration
    assert.ok(ev.some((e) => e.type === 'balloonSaved'));
    assert.equal(run.status, 'playing');
  }
  run.balloonGrace = 0;
  run.player = { x: 380, y: deathCenterY(run) + 2, vx: 0, vy: 300 };
  stepN(run, 1);
  assert.equal(run.status, 'over');
});

test('safety balloons are rare, and rarer higher up', () => {
  const run = playing();
  for (let i = 28; i < 1300; i++) generateBed(run, i);
  const levels = run.platforms.filter((b) => b.pickup === 'balloon').map((b) => b.i);
  assert.deepEqual(levels, [40, 124, 260, 430, 643, 884, 1168]); // 130, 890 and 1180 fall inside set pieces, so they move below them (and not under a meteor shower's cloud); 640 is in the gap over a launcher puzzle, so it moves up to the trampoline above
  assert.equal(run.platforms.find((b) => b.i === 125).pickup, null); // the cloud a meteor shower starts on would hide it
  // the slot the balloon used to take in the cycle stays empty, so springs and dashes are no more common
  assert.deepEqual([2, 5, 8, 11, 14].map((i) => run.platforms.find((b) => b.i === i).pickup), ['spring', 'dash', null, 'spring', 'dash']);
  const old = createRun(V02);
  assert.deepEqual(old.platforms.filter((b) => b.pickup).slice(0, 4).map((b) => b.pickup), ['spring', 'dash', 'bubble', 'balloon']);
});

test('restart clears run inventory and repeats the seeded layout', () => {
  const run = playing();
  const first = run.platforms.map((b) => b.x);
  collect(run, 'spring'); collect(run, 'dash'); collect(run, 'bubble'); collect(run, 'balloon');
  startRun(run);
  assert.deepEqual([run.charged, run.dash, run.slow, run.balloon, run.pickups, run.rescue], [0, 0, 0, 0, 0, true]);
  assert.deepEqual(run.platforms.map((b) => b.x), first);
});

test('slow sky is out of the pickup rotation; dash can be forced left or right', () => {
  const run = playing();
  for (let i = 28; i < 200; i++) generateBed(run, i);
  assert.ok(run.platforms.every((b) => b.pickup !== 'bubble'));
  assert.deepEqual(run.platforms.filter((b) => b.pickup).slice(0, 4).map((b) => b.pickup), ['spring', 'dash', 'spring', 'dash']);
  collect(run, 'dash');
  run.player.vx = 200;
  step(run, { steer: 1, dash: true, dashDir: -1 }, H);
  assert.ok(run.player.vx < -600, 'explicit direction beats steer and velocity');
});

test('crosswind turns on at level 20', () => {
  const run = playing();
  run.time = 1;
  assert.equal(windAt(run), 0);
  run.topLevel = 20;
  assert.ok(Math.abs(windAt(run)) > 10);
  // one zone per 2,000 m of best-landing altitude (levels are 11.5 m apart)
  assert.equal(zoneName(173), 'THE LOWLANDS');
  assert.equal(zoneName(174), 'THE UPPER CANOPY');
  assert.equal(zoneName(348), 'DRIFT GARDENS');
  assert.equal(zoneName(695), 'THE WILD BLUE');     // 7,992.5 m
  assert.equal(zoneName(696), 'AURORA VEIL');       // past Earth's last gate: Space
  assert.equal(zoneName(870), 'LOW ORBIT');
  assert.equal(zoneName(1391), 'THE STARLIT DEEP'); // 15,996.5 m
  assert.equal(zoneName(1392), 'SEA OF QUIET');     // past the last gate of Space: the Moon
});

// ---------------------------------------------------------------- timing

test('fixed timestep: identical trajectories at 20, 30, 60, 144 and 240 fps', () => {
  const traces = [20, 30, 60, 144, 240].map((fps) => {
    const run = playing();
    run.topLevel = -1000; // free flight, no loss line
    run.platforms = [];
    const stepper = createStepper();
    const trace = [];
    let steps = 0;
    for (let f = 0; f < fps * 6; f++) {
      steps += advance(run, stepper, { steer: 0.4, pointerX: null }, 1 / fps);
      trace[steps] = [run.player.x, run.player.y];
    }
    return { trace, steps };
  });
  for (const t of traces) assert.ok(Math.abs(t.steps - 720) <= 1, `steps ${t.steps}`);
  const ref = traces[2].trace;
  for (const t of traces) for (let s = 0; s < ref.length; s++) if (t.trace[s] && ref[s]) assert.deepEqual(t.trace[s], ref[s]);
});

test('low frame rate catches up (no dropped time) but a stall is bounded', () => {
  const run = playing();
  const stepper = createStepper();
  let steps = 0;
  run.topLevel = -1000;
  for (let f = 0; f < 100; f++) steps += advance(run, stepper, { steer: 0 }, 1 / 20);
  assert.ok(Math.abs(steps - 600) <= 1);
  const n = advance(run, stepper, { steer: 0 }, 3);
  assert.ok(n <= Math.ceil(CONFIG.maxFrameTime / H) + 1);
});

test('pause freezes world, timers and queued actions', () => {
  const run = playing();
  collect(run, 'bubble');
  const stepper = createStepper();
  advance(run, stepper, { steer: 0 }, 0.1);
  togglePause(run);
  const snap = JSON.stringify([run.player, run.slow, run.time]);
  queueAction(stepper, run, 'rescue');
  advance(run, stepper, { steer: 1 }, 0.25);
  assert.equal(JSON.stringify([run.player, run.slow, run.time]), snap);
  assert.equal(stepper.pendingRescue, false, 'actions are not queued while paused');
  togglePause(run);
  queueAction(stepper, run, 'rescue');
  advance(run, stepper, { steer: 0 }, H);
  assert.equal(run.rescue, false);
});

// ---------------------------------------------------------------- generation and long runs

test('long autopilot run climbs, prunes memory and stays finite', () => {
  const run = playing();
  let maxBeds = 0;
  const ev = [];
  for (let n = 0; n < 120 * 240 && run.status === 'playing'; n++) {
    step(run, autopilot(run, n), H, ev);
    maxBeds = Math.max(maxBeds, run.platforms.length);
    assert.ok(Number.isFinite(run.player.x) && Number.isFinite(run.player.y));
  }
  assert.ok(run.topLevel >= 20, `autopilot reached level ${run.topLevel}`);
  assert.ok(maxBeds <= CONFIG.bedsAhead + CONFIG.bedsBehind + 2, `beds kept ${maxBeds}`);
  assert.ok(ev.some((e) => e.type === 'pickup'));
});

test('prediction lands on the bed below a falling player', () => {
  const run = playing();
  run.platforms = [bed()];
  run.player = { x: 380, y: -200, vx: 0, vy: 0 };
  const { landing, points } = predictPath(run, 0);
  assert.ok(points.length > 3);
  assert.equal(landing.bed, 0);
  assert.equal(landing.perfect, true);
});

// ---------------------------------------------------------------- set pieces

test('set pieces: a thermal at 15-29, balloons at 48-75, hoops at 96-113, each topped by a cushion', () => {
  const run = playing(HOOPS_FIRST);
  for (let i = CONFIG.initialBeds; i < 100; i++) generateBed(run, i);
  const range = (a, b) => Array.from({ length: b - a + 1 }, (_, k) => a + k);
  const cushions = [29, 75];
  assert.deepEqual(run.platforms.filter((b) => b.type === 'cushion').map((b) => b.i), cushions);
  assert.deepEqual(run.platforms.filter((b) => b.ghost).map((b) => b.i), [...range(15, 29), ...range(48, 75), ...range(96, 99)].filter((i) => !cushions.includes(i)));
  assert.equal(run.balloons.length, 68);
  assert.equal(run.hoops.length, 11);
  // every star is inside a set piece: the rest of the sky is clear
  const inPiece = (l) => (l >= 15 && l <= 29) || (l >= 48 && l <= 75) || (l >= 96 && l <= 113);
  assert.ok(run.stars.length > 100 && run.stars.filter((t) => t.keepsake < 0).every((t) => inPiece(t.level)));
  // thermal: falling inside it turns into a steady climb, up through the cushion, which she then lands on
  run.topLevel = 14;
  run.player = { x: 380, y: -20 * CONFIG.gap, vx: 0, vy: 200 };
  const ev = stepN(run, 960);
  assert.ok(ev.some((e) => e.type === 'setPiece' && e.kind === 'thermal'));
  const landed = ev.filter((e) => e.type === 'landed');
  assert.ok(landed.length > 0 && landed.every((e) => e.bed === 29 && e.bedType === 'cushion' && !e.perfect));
  assert.equal(run.topLevel, 29);
});

test('from a thermal she reaches the next trampoline without boost or dash, in every world', () => {
  for (let world = 0; world < CONFIG.worlds.length; world++) {
    const run = createRun({ ...CONFIG, startWorld: world }); startRun(run);
    for (let i = CONFIG.initialBeds; i < 40; i++) generateBed(run, i);
    run.topLevel = 14;
    run.player = { x: 120, y: -16 * CONFIG.gap, vx: 0, vy: 0 };
    for (let n = 0; n < 120 * 25 && run.topLevel < 30; n++) {
      const next = run.platforms.find((b) => b.i === 30);
      step(run, { steer: Math.max(-1, Math.min(1, (next.x - run.player.x) / 60)) }, H);
    }
    assert.ok(run.topLevel >= 30, `world ${world}: stuck at level ${run.topLevel}`);
    assert.equal(run.rescue, true);
  }
});

test('balloons bounce her up and move the recovery line with her; the cushion on top is a checkpoint', () => {
  const run = playing();
  for (let i = CONFIG.initialBeds; i < 85; i++) generateBed(run, i);
  run.topLevel = 47;
  run.rescue = false;
  const b = run.balloons.find((q) => q.level === 48);
  run.player = { x: b.x, y: b.y - 80, vx: 0, vy: 300 };
  const hit = stepN(run, 30);
  assert.ok(hit.some((e) => e.type === 'bumped' && e.level === 48));
  assert.ok(run.player.vy < -300);
  assert.equal(run.topLevel, 48);
  assert.equal(run.rescue, true);
  run.combo = 3;
  run.balloons = [];
  run.lifts = [];
  run.player = { x: 30, y: -75 * CONFIG.gap - 200, vx: 0, vy: 0 };
  const landed = stepN(run, 240).filter((e) => e.type === 'landed')[0];
  assert.equal(landed.bed, 75);
  assert.equal(landed.speed, CONFIG.launchNormal);
  assert.equal(run.topLevel, 75);
  assert.equal(run.combo, 3);
});

test('the launcher puzzle: three rising trampolines on the cloud of the hoop run, once a zone', () => {
  const c = CONFIG;
  const run = playing();
  for (let i = c.initialBeds; i < 830; i++) generateBed(run, i);
  const at = (i) => run.platforms.find((b) => b.i === i);
  const plane = -113 * c.gap;
  // where: on the cloud of the hoop run and no other, so once in every zone
  assert.deepEqual([29, 75, 113, 126, 167, 174 + 75, 174 + 113].map((i) => liftCloud(i, c)), [false, false, true, false, false, false, true]);
  assert.deepEqual(run.lifts.slice(0, 3).map((l) => [l.level, l.k]), [[113, 0], [113, 1], [113, 2]]);
  assert.ok(!playing({ ...c, lifts: false }).lifts.length && !liftCloud(113, { ...c, lifts: false }) && !liftCloud(113, { ...c, setPieces: false }));
  // how high: by the height of the cloud, not by how many puzzles came before. Below 6,000 m the next
  // trampoline is on the seventh level; from there up, on the eighth. (The clouds are at 1,300, 3,301, 5,302 and 7,303 m.)
  assert.deepEqual([113, 287, 461, 635, 809].map((i) => liftGapOf(i, c)), [7, 7, 7, 8, 8]);
  assert.deepEqual([liftGapOf(113, { ...c, liftEarlyMeters: 1000 }), liftGapOf(635, { ...c, liftEarlyMeters: 8000 })], [8, 7]);
  // the levels between are empty and carry nothing; that one is a plain trampoline, and the last of the row is within a hop of it
  // (the clouds between, at 287 and 635, carry the seesaw instead: it takes turns with this puzzle)
  assert.deepEqual([...new Set(run.lifts.map((l) => l.level))], [113, 461, 809]);
  for (const cloud of [113, 809]) {
    const gap = liftGapOf(cloud, c);
    for (let i = cloud + 1; i < cloud + gap; i++) assert.ok(at(i).ghost && at(i).pickup === null && liftGapAt(i, c) && !liftTop(i, c), `level ${i}`);
    const top = at(cloud + gap), mine = run.lifts.filter((l) => l.level === cloud);
    assert.ok(liftTop(cloud + gap, c) && !liftGapAt(cloud + gap, c) && !liftTop(cloud + gap + 1, c) && !top.ghost && top.type === 'normal' && Math.abs(top.x - mine[2].x) <= 260);
    // a row: launcher, trampoline, launcher, trampoline, launcher, trampoline, running toward the trampoline above;
    // every launcher is on the same side of its own trampoline, and all of it is inside the walls
    const way = Math.sign(mine[0].x - mine[0].padX);
    assert.ok(way === (top.base < c.worldWidth / 2 ? -1 : 1));
    mine.forEach((l, k) => {
      assert.ok(Math.abs((l.x - l.padX) * way - c.liftPadAside) < 1e-9);
      if (k > 0) assert.ok(Math.abs((l.padX - mine[k - 1].padX) * way - c.liftPitch) < 1e-9 && (l.padX - mine[k - 1].x) * way > mine[k - 1].w / 2 + c.liftPadWidth / 2);
      assert.ok(l.x - l.w / 2 > 14 && l.x + l.w / 2 < c.worldWidth - 14 && l.padX - c.liftPadWidth / 2 > 14 && l.padX + c.liftPadWidth / 2 < c.worldWidth - 14);
      // every one rises to the same height, and they all start at rest
      assert.ok(l.gap === gap && l.t < 0 && l.h === c.liftRest && l.top === (gap === 8 ? c.liftHeight : c.liftHeightEarly) * c.gap && l.sink === c.liftSink * (cloud === 809 ? 0.85 : 1)); // (the upper one is in Space, where things fall slower)
    });
    // the gap is further than a boosted bounce off a launcher carries her, and a risen trampoline stays under the trampoline above
    assert.ok(c.liftPadHeight + (c.launchNormal ** 2 + c.rescueVy ** 2) / (2 * c.gravity * (cloud === 809 ? 0.85 : 1)) < (gap - 1) * c.gap);
    assert.ok(mine[2].top < gap * c.gap - 40);
  }
  // a light world's long bounces: they sink slower there
  const moon = playing({ ...c, startWorld: 2 });
  for (let i = c.initialBeds; i < 123; i++) generateBed(moon, i);
  assert.ok(moon.lifts[0].sink < c.liftSink * 0.8);

  // a launcher gives a plain bounce, like the cloud's (no chain, no charge spent), and throws its trampoline up
  const until = (type, n = 240) => { for (let k = 0; k < n; k++) { const e = step(run, {}, H, []).find((q) => q.type === type); if (e) return e; } return null; };
  const drop = (x, above, vy = 200) => { run.player = { x, y: plane - above, vx: 0, vy }; };
  const tall = run.lifts[2];
  run.topLevel = 113; run.combo = 2; run.charged = 1; run.rescue = false;
  drop(tall.padX, 120);
  const pad = until('liftPad');
  assert.ok(pad && pad.launched && pad.k === 2 && pad.level === 113 && pad.y === plane - c.liftPadHeight);
  assert.deepEqual([run.player.vy, run.combo, run.charged, run.rescue, run.topLevel, run.support], [-c.launchNormal, 2, 1, true, 113, 113]);
  // it is up in liftRise seconds, and from there sinks at its own speed
  stepN(run, Math.round(c.liftRise * 120));
  assert.ok(Math.abs(tall.h - tall.top) < 1, `up at ${tall.h}`);
  stepN(run, 120);
  assert.ok(Math.abs(tall.h - (tall.top - c.liftSink)) < 1, `a second later at ${tall.h}`);
  // bouncing on its launcher while it is up bounces her and leaves it alone
  drop(tall.padX, 120);
  const again = until('liftPad');
  assert.ok(again && !again.launched && tall.t > c.liftRise);
  // any order: the others are still resting, and each goes to the same height whenever it is thrown
  drop(run.lifts[0].padX, 120);
  assert.ok(until('liftPad').launched && run.lifts[1].t < 0);
  stepN(run, Math.round(c.liftRise * 120));
  assert.ok(Math.abs(run.lifts[0].h - tall.top) < 1 && run.lifts[0].h > tall.h + 40, 'thrown later, it hangs higher');

  // all three are plain trampolines: a landing on the middle of one adds to a chain, one off it breaks the chain
  const land = (l, x) => { l.t = c.liftRise + 1; l.h = l.prevH = l.top - l.sink; drop(x, l.h + 60); return until('liftBounce'); };
  run.charged = 0; run.combo = 0;
  const middle = land(tall, tall.x + 10);
  assert.ok(middle.perfect && middle.combo === 1 && middle.stars === 1 && !middle.charged && middle.k === 2);
  assert.equal(middle.speed, c.launchNormal + c.comboLift);
  assert.equal(run.player.vy, -middle.speed);
  const edge = land(tall, tall.x + tall.w / 2 - 4);
  assert.ok(!edge.perfect && edge.combo === 0 && edge.speed === c.launchNormal);
  const other = land(run.lifts[1], run.lifts[1].x + run.lifts[1].w / 2 - 4);
  assert.ok(other.k === 1 && !other.perfect && other.speed === c.launchNormal);
  assert.equal(land(run.lifts[1], run.lifts[1].x).speed, c.launchNormal + c.comboLift);
  assert.equal(land(run.lifts[0], run.lifts[0].x + run.lifts[0].w / 2 - 4).speed, c.launchNormal);
  run.charged = 1;
  const charged = land(tall, tall.x + tall.w / 2 - 4);
  assert.ok(charged.charged && charged.speed === c.launchCharged && run.charged === 0);
  // she rises through one from underneath
  tall.t = c.liftRise + 1; tall.h = tall.prevH = tall.top - tall.sink;
  run.player = { x: tall.x, y: plane - tall.h + 60, vx: 0, vy: -500 };
  assert.ok(!stepN(run, 30).some((e) => e.type === 'liftBounce') && run.player.y < plane - tall.h);

  // The recovery line follows her up them only as far as the level under the cloud, so the cloud catches a fall
  // from the highest one, and a safety balloon is not spent on it.
  assert.ok(middle.level === 117 && run.topLevel === 117);
  run.balloon = 1;
  for (const l of run.lifts) { l.t = -1; l.h = l.prevH = c.liftRest; }
  drop(380, 560, 0);
  run.lifts = run.lifts.filter((l) => l.level !== 113);
  const fell = stepN(run, 360);
  assert.ok(fell.some((e) => e.type === 'landed' && e.bed === 113) && !fell.some((e) => e.type === 'balloonSaved'));
  assert.deepEqual([run.status, run.balloon], ['playing', 1]);
  // once she has landed on the trampoline above, the same fall ends the run
  run.balloon = 0; run.topLevel = 121;
  drop(380, 560, 0);
  assert.ok(stepN(run, 360).some((e) => e.type === 'runEnded'));
});

test('the launcher puzzle: a trampoline that has sunk back rests and can be thrown again; the pilot times its throws and climbs', () => {
  const c = CONFIG;
  const run = playing({ ...c, startLevel: 113 });
  const plane = -113 * c.gap;
  const low = run.lifts[0];
  low.t = c.liftRise + (low.top - c.liftRest) / low.sink - 0.05; // about to settle
  stepN(run, 12);
  assert.ok(low.t < 0 && low.h === c.liftRest);
  run.player = { x: low.padX, y: plane - 120, vx: 0, vy: 200 };
  assert.ok(stepN(run, 120).some((e) => e.type === 'liftPad' && e.launched && e.k === 0));
  // resting on the cloud it is still a trampoline
  const rest = playing({ ...c, startLevel: 113 });
  rest.player = { x: rest.lifts[1].x, y: plane - 150, vx: 0, vy: 200 };
  const on = stepN(rest, 120).find((e) => e.type === 'liftBounce');
  assert.ok(on && on.perfect && on.level === 113 && rest.lifts[1].t < 0);
  // The test pilot throws all three up a few seconds apart and climbs to the trampoline above, using the boost:
  // the seven levels of the low puzzles, and the eight of the high ones (here brought down to the same clouds).
  // (Not on Jupiter: the pilot cannot hold a line onto a launcher in that wind.)
  for (const early of [c.liftEarlyMeters, 0]) for (const world of [0, 1, 2, 3, 5]) for (const start of [113, 461]) {
    const climb = playing({ ...c, startLevel: start, startWorld: world, liftEarlyMeters: early });
    const gap = liftGapOf(start, climb.cfg);
    assert.equal(gap, early > 0 ? 7 : 8);
    let n = 0;
    while (climb.status === 'playing' && climb.topLevel < start + gap && n < 120 * 60) step(climb, autopilot(climb, n++), H, []);
    assert.ok(climb.topLevel >= start + gap, `${gap} levels, world ${world} from ${start}: at ${climb.topLevel} after ${n} steps`);
  }
  // In the no-boost mode the trampoline above is nearer (the sixth level, at every height) and the three
  // rise less and sink slower; the trampolines themselves are where they are in the other mode.
  const bare = playing({ ...c, startLevel: 113, boost: false });
  const with7 = playing({ ...c, startLevel: 113 });
  const ghosts = (r) => r.platforms.filter((b) => b.i > 113 && b.i < 122 && b.ghost).map((b) => b.i);
  assert.deepEqual([ghosts(bare), ghosts(with7)], [[114, 115, 116, 117, 118], [114, 115, 116, 117, 118, 119]]);
  assert.deepEqual([bare.lifts[0].sink, with7.lifts[0].sink], [c.liftSinkNoBoost, c.liftSink]);
  assert.ok(c.liftSinkNoBoost < c.liftSink);
  assert.deepEqual(bare.platforms.map((b) => b.base), with7.platforms.map((b) => b.base));
  assert.ok(bare.platforms.find((b) => b.i === 119).type === 'normal' && liftTop(119, bare.cfg) && !liftTop(120, bare.cfg));
  assert.deepEqual([bare.lifts[0].top, with7.lifts[0].top], [c.liftHeightNoBoost * c.gap, c.liftHeightEarly * c.gap]);
  assert.deepEqual([113, 287, 461, 635].map((i) => liftGapOf(i, bare.cfg)), [6, 6, 6, 6]);
  assert.ok(c.liftGapNoBoost === 6 && c.liftPadHeight + c.launchNormal ** 2 / (2 * c.gravity) < (c.liftGapNoBoost - 1) * c.gap);
  // and there the pilot climbs it without the boost (again not on Jupiter; in a run's first zone: in the second,
  // where the breeze is stronger, it does not get up Earth's inside the time)
  for (const world of [0, 1, 2, 3, 5]) for (const start of [113]) {
    const climb = playing({ ...c, startLevel: start, startWorld: world, boost: false });
    let n = 0;
    while (climb.status === 'playing' && climb.topLevel < start + c.liftGapNoBoost && n < 120 * 75) step(climb, autopilot(climb, n++), H, []);
    assert.ok(climb.topLevel >= start + c.liftGapNoBoost, `no boost, world ${world} from ${start}: at ${climb.topLevel} after ${n} steps`);
  }
});

const WITH_SLINGS = { ...CONFIG, slingRuns: true };

test('the fourth piece takes turns: a meteor shower, then a second balloon field; slingshots are switched off', () => {
  const kinds = (c, zone) => [15, 60, 100, 150].map((off) => pieceKind(pieceAt(slotStartLevel(zone, c) + off, c), c));
  assert.deepEqual(kinds(CONFIG, 0), ['thermal', 'balloons', 'hoops', 'meteors']);
  assert.deepEqual(kinds(CONFIG, 1), ['thermal', 'balloons', 'hoops', 'balloons']);
  assert.deepEqual(kinds(CONFIG, 2), kinds(CONFIG, 0));
  assert.deepEqual(kinds(WITH_SLINGS, 0), ['thermal', 'balloons', 'slings', 'meteors']);
  assert.deepEqual(kinds(WITH_SLINGS, 1), kinds(CONFIG, 1));
});

test('a slingshot catches her, winds up while held and flings her on letting go', () => {
  const run = playing(WITH_SLINGS);
  for (let i = CONFIG.initialBeds; i < 120; i++) generateBed(run, i);
  assert.equal(run.slings.length, 8);
  const first = run.slings[0];
  run.topLevel = 95;
  run.player = { x: first.x + 40, y: first.y + 110, vx: 0, vy: -400 };
  assert.equal(stepN(run, 30, { hold: true }).filter((e) => e.type === 'caught').length, 1);
  assert.equal(run.orbitSling, first);
  // a finger that was already down when she was caught does not wind her up
  stepN(run, 120, { steer: 1, hold: true });
  assert.equal(run.orbitWind, 0);
  assert.ok(Math.abs(Math.hypot(run.player.x - first.x, run.player.y - first.y) - CONFIG.slingOrbit) < 0.5);
  stepN(run, 1);
  stepN(run, 180, { hold: true });
  assert.equal(run.orbitWind, 1);
  const slung = stepN(run, 1).find((e) => e.type === 'slung');
  assert.ok(slung && slung.wind === 1 && !slung.slipped && run.orbitSling === null && first.cool > 0);
  assert.ok(Math.abs(Math.hypot(run.player.vx, run.player.vy) - CONFIG.slingFlingWound) < 1e-6);
});

test('meteors fall on a slant and rebound off the walls, and a long fall still ends the run', () => {
  const run = playing();
  for (let i = CONFIG.initialBeds; i < 180; i++) generateBed(run, i);
  assert.equal(run.meteors.length, 34);
  assert.equal(new Set(run.meteors.map((m) => m.x0)).size, 34);
  assert.equal(new Set(run.meteors.map((m) => `${m.speed}|${m.slope}`)).size, 1);
  assert.ok([126, 167].every((l) => run.platforms.find((b) => b.i === l).type === 'cushion'));
  assert.ok(run.platforms.filter((b) => b.i > 126 && b.i < 167).every((b) => b.ghost));
  const times = Array.from({ length: 400 }, (_, k) => k * 0.5);
  assert.ok(run.meteors.every((m) => times.every((t) => meteorY(m, t) >= m.top && meteorY(m, t) < m.top + m.span && meteorX(m, t) >= CONFIG.meteorEdge && meteorX(m, t) <= CONFIG.worldWidth - CONFIG.meteorEdge)));
  assert.ok(run.meteors.every((m) => new Set(times.map((t) => meteorHeading(m, t))).size === 2));
  run.topLevel = 126;
  const rock = run.meteors.find((m) => meteorY(m, run.time) > m.top + 300 && meteorY(m, run.time) < m.floor - 300 && meteorX(m, run.time) > 200 && meteorX(m, run.time) < 560);
  run.player = { x: meteorX(rock, run.time) + 20, y: meteorY(rock, run.time) - 40, vx: 0, vy: 300 };
  const hits = stepN(run, 40).filter((e) => e.type === 'rockBounce');
  assert.equal(hits.length, 1);
  assert.equal(hits[0].speed, CONFIG.meteorBounce);
  assert.ok(run.player.vy < 0 && run.topLevel === hits[0].level && hits[0].level > 126);
  // a rock is progress like any landing: the recovery line follows her up, and a long fall ends the run
  const top = hits[0].level;
  assert.equal(dangerLineY(run), (5 - top) * CONFIG.gap);
  run.meteors = []; // with no rock left to land on
  run.player = { x: 380, y: -(top + 1) * CONFIG.gap, vx: 0, vy: 0 };
  stepN(run, 120 * 8);
  assert.equal(run.status, 'over');
  assert.ok(run.player.y < -126 * CONFIG.gap, 'ended well above the cushion at the foot');
});

test('the seesaw throws the rock, and the rock coming down throws her', () => {
  const c = CONFIG, cloud = 287, plane = -cloud * c.gap, r = c.playerRadius;
  const fresh = (over = {}) => playing({ ...c, startLevel: cloud, ...over });
  const run = fresh();
  // where: the puzzle cloud of every second zone; the launcher puzzle keeps the others
  assert.deepEqual([113, 287, 461, 635, 809].map((i) => seesawCloud(i, c)), [false, true, false, true, false]);
  assert.ok(run.seesaws.length === 1 && !run.lifts.some((l) => l.level === cloud));
  const off = fresh({ seesaws: false });
  assert.ok(off.seesaws.length === 0 && off.lifts.filter((l) => l.level === cloud).length === 3);
  const s = run.seesaws[0];
  // the same gap as the launcher puzzle's, by the height of the cloud; her half of the plank is under the trampoline above
  assert.deepEqual([s.gap, fresh({ startLevel: 635 }).seesaws[0].gap, fresh({ boost: false }).seesaws[0].gap], [7, 8, 6]);
  const top = run.platforms.find((b) => b.i === cloud + s.gap);
  assert.ok(!top.ghost && top.type === 'normal' && (top.base - s.x) * s.rockSide <= 0 && s.x - c.seesawHalf > 14 && s.x + c.seesawHalf < c.worldWidth - 14);
  for (let i = cloud + 1; i < cloud + s.gap; i++) assert.ok(run.platforms.find((b) => b.i === i).ghost);
  // the rock's time in the air differs from seesaw to seesaw, within its bounds
  const air = 2 * c.launchNormal / c.gravity;
  const flights = [287, 635, 983].map((i) => fresh({ startLevel: i }).seesaws[0].flight);
  assert.ok(flights.every((f) => f >= air * c.seesawFlightMin && f <= air * c.seesawFlightMax) && new Set(flights).size === 3);
  const rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf;
  const mine = (d) => s.x - s.rockSide * d;
  const low = (d) => c.seesawPivot - c.seesawSwing * d / c.seesawHalf, high = (d) => c.seesawPivot + c.seesawSwing * d / c.seesawHalf;
  assert.ok(s.a === 1 && !s.rockFly && s.rockH === seesawRockRest(1, c) && seesawHeight(s, mine(100), c) > c.seesawPivot && seesawHeight(s, rockX, c) < c.seesawPivot);
  const over = (q, x, height, vy = 200) => { q.player = { x, y: plane - height - r, vx: 0, vy }; };
  const until = (q, type, n = 240) => { for (let k = 0; k < n; k++) { const e = step(q, {}, H, []).find((v) => v.type === type); if (e) return e; } return null; };

  // Coming down on her raised end: it gives way. She rides it down, springs off at the bottom, and that throws the rock up.
  run.combo = 2; run.charged = 1; run.rescue = false;
  over(run, mine(100), high(100) + 40);
  let rode = 0, b = null;
  for (let k = 0; k < 240 && !b; k++) {
    const ev = step(run, {}, H, []);
    if (s.ride === -1) { rode++; assert.ok(s.a < 1 && s.a > -1 && Math.abs(seesawHeight(s, run.player.x, c) - (plane - run.player.y - r)) < 1e-6, 'the plank stays under her feet'); }
    b = ev.find((e) => e.type === 'seesawBounce') || null;
  }
  const hopOf = (along) => c.launchNormal * (c.seesawSoft + (1 - c.seesawSoft) * (Math.max(c.seesawInner, along) - c.seesawInner) / (c.seesawHalf - c.seesawInner));
  assert.ok(rode >= 5 && b.rode && b.tossed && Math.abs(b.along - 100) < 3 && Math.abs(b.y - (plane - low(b.along))) < 1e-9 && s.a === -1 && s.ride === 0);
  assert.ok(Math.abs(b.speed - hopOf(b.along)) < 1e-9 && b.speed < c.launchNormal * 0.9 && run.player.vy === -b.speed);
  assert.deepEqual([run.combo, run.charged, run.rescue, run.topLevel, run.support], [2, 1, true, cloud, cloud]);
  assert.ok(s.rockFly && s.rockH === seesawRockRest(-1, c) && s.rockV === c.gravity * s.flight / 2);
  // the plank is a springboard: a plain bounce at the tip, the smallest hop near the pivot
  const hopAt = (d) => { over(run, mine(d), low(d) + 30); const e = until(run, 'seesawBounce'); assert.ok(!e.rode && Math.abs(e.speed - hopOf(e.along)) < 1e-9); return e.speed; };
  assert.ok(hopAt(144) > c.launchNormal * 0.97 && Math.abs(hopAt(8) - c.launchNormal * c.seesawSoft) < 1e-9 && Math.abs(hopOf(c.seesawHalf) - c.launchNormal) < 1e-9);
  // the rock comes down on its end, now the high one, `flight` seconds after it left
  for (let n = 0; !s.rockRide && n < 600; n++) { over(run, mine(100), 600, 0); step(run, {}, H, []); }
  assert.ok(s.rockRide && Math.abs(run.time - s.tossedAt - s.flight) < 0.02);
  // the double bounce: her feet are on the plank as the rock starts its end down
  over(run, mine(100), low(100) + 2, 150);
  const thrown = until(run, 'seesawThrown', 30);
  const full = Math.sqrt(2 * c.gravity * (s.gap + c.seesawOver) * c.gap);
  assert.ok(thrown.quality === 1 && Math.abs(thrown.speed - full) < 1e-9 && run.player.vy === -full && s.thrownAt === run.time);
  assert.ok(!stepN(run, 20).some((e) => e.type === 'seesawThrown') && run.player.vy < -full * 0.85);
  let apex = 0;
  for (let k = 0; k < 600; k++) { step(run, {}, H, []); apex = Math.max(apex, plane - run.player.y - r); if (run.player.vy > 0) break; }
  assert.ok(apex > (s.gap + 1) * c.gap && s.a === 1 && !s.rockFly, `apex ${apex}`);

  // late (a weak throw), missed (her end comes up empty and her next landing throws the rock again)
  const rockDown = (q, hold) => {
    over(q, mine(100), high(100) + 40);
    assert.ok(until(q, 'seesawBounce').tossed);
    for (let n = 0; !q.seesaws[0].rockRide && n < 600; n++) { over(q, mine(100), hold, 0); step(q, {}, H, []); }
    return q.seesaws[0];
  };
  const late = fresh();
  rockDown(late, 600);
  over(late, mine(100), low(100) + 0.86 * (high(100) - low(100)), 0);
  const weak = until(late, 'seesawThrown', 30);
  assert.ok(weak.quality > c.seesawWeak && weak.quality < 0.5 && weak.speed < full * 0.75, `late throw ${weak.quality}`);
  const miss = fresh();
  const ms = rockDown(miss, 600);
  const after = stepN(miss, 40);
  assert.ok(!after.some((e) => e.type === 'seesawThrown') && after.filter((e) => e.type === 'seesawRock').length === 1 && after.find((e) => e.type === 'seesawRock').swung && ms.a === 1 && !ms.rockFly);
  over(miss, mine(100), high(100) + 40);
  const again = until(miss, 'seesawBounce');
  assert.ok(again.rode && again.tossed);

  // on the rock's end while the rock is in the air: riding it down sets the seesaw back
  const back = fresh(), bs = back.seesaws[0];
  over(back, mine(100), high(100) + 40);
  assert.ok(until(back, 'seesawBounce').tossed);
  over(back, s.x + s.rockSide * 60, high(60) + 40);
  const set = until(back, 'seesawBounce');
  assert.ok(set.rode && !set.tossed && bs.a === 1 && bs.rockFly);
  let landed = null;
  for (let k = 0; k < 600 && !landed; k++) { over(back, mine(100), 600, 0); landed = step(back, {}, H, []).find((e) => e.type === 'seesawRock') || null; }
  assert.ok(landed && !landed.swung && !bs.rockFly && bs.a === 1 && back.status === 'playing');

  // under the rock as it comes down: the run ends, and a safety balloon does not save her
  const under = fresh();
  over(under, mine(100), high(100) + 40);
  assert.ok(until(under, 'seesawBounce').tossed);
  under.balloon = 2;
  let end = [];
  for (let k = 0; k < 600 && under.status === 'playing'; k++) { over(under, rockX, high(c.seesawRockAt * c.seesawHalf) + 3, 0); end = step(under, {}, H, []); }
  assert.ok(under.status === 'over' && under.balloon === 2 && end.some((e) => e.type === 'seesawCrushed') && end[end.length - 1].type === 'runEnded');

  // the test pilot clears it on every world, with the boost and without, at seven and at eight levels
  for (const boost of [true, false]) for (const world of [0, 1, 2, 3, 4, 5]) for (const start of [287, 635]) {
    const climb = playing({ ...c, startLevel: start, startWorld: world, boost });
    const gap = climb.seesaws[0].gap;
    let n = 0;
    while (climb.status === 'playing' && climb.topLevel < start + gap && n < 120 * 40) step(climb, autopilot(climb, n++), H, []);
    assert.ok(climb.topLevel >= start + gap, `boost ${boost}, world ${world} from ${start}: at ${climb.topLevel} after ${n} steps`);
  }
});

test('a fiend bounds after her like a second player and catches her by touch', () => {
  const c = CONFIG;
  // the third zone of a run (never below 4,000 m) and every third after it; sixteen levels of trampolines, then the balloon field
  assert.deepEqual([...Array(13).keys()].filter((s) => chaseIn(s, c)), [2, 5, 8, 11]);
  const base = slotStartLevel(2, c), first = chaseFirstLevel(2, c), last = chaseLastLevel(2, c);
  assert.deepEqual([first, last], [base + 32, base + 75]);
  assert.ok(first * c.gap / c.unitsPerMeter > 4000);
  // holds her still in an empty sky, so that only he moves (on thin air)
  const hold = (run, x, y, steps, keep = false) => {
    const ev = [];
    for (let k = 0; k < steps && run.status === 'playing'; k++) { if (!keep) { run.platforms = []; run.stars = []; } run.player = { x, y, vx: 0, vy: 0 }; step(run, {}, H, ev); }
    return ev;
  };
  const bounds = (ev) => ev.filter((e) => e.type === 'chaseBound');
  const perch = -first * c.gap - 40;
  const untouchable = { ...c, chaseTouch: 0 };
  const run = playing({ ...untouchable, startLevel: first - 1 });
  assert.ok(!hold(run, 380, perch, 5).some((e) => e.type === 'chaseStarted') && run.chaseSlot < 0);
  run.topLevel = first; run.support = first;
  const begun = hold(run, 380, perch, 1);
  assert.deepEqual(begun.filter((e) => e.type === 'chaseStarted'), [{ type: 'chaseStarted', level: first, last }]);
  assert.deepEqual(bounds(begun).map((e) => [Math.round(e.x), e.y, e.from, e.to, e.kind, e.jet]), [[380, -(first - 4) * c.gap, first - 4, first - 2, 2, true]]);
  // two levels behind her, and from there a level with every bound, then at her
  const hops = bounds(hold(run, 380, perch, 120 * 12)).map((e) => [e.from, e.to]);
  assert.deepEqual(hops.slice(0, 3), [[first - 2, first - 1], [first - 1, first], [first, first]]);
  assert.ok(Math.abs(run.chaseDur - 2 * c.launchNormal / c.gravity / c.chasePace) < 1e-9 && c.chasePace === 1.15, 'the arc of her bounce, run faster by his pace');
  assert.ok(run.chaseLunge && run.status === 'playing');
  // quicker in each chase of a run than in the one before, up to a limit
  [1.15, 1.2, 1.25, 1.3, 1.3].forEach((want, k) => assert.ok(Math.abs(chasePaceIn(2 + 3 * k, c) - want) < 1e-12));
  const second = chaseFirstLevel(5, c);
  const again = playing({ ...untouchable, startLevel: second });
  const quick = [];
  for (let k = 0; k < 120 * 4; k++) for (const e of bounds(hold(again, 380, -second * c.gap - 40, 1))) if (e.to === e.from + 1) quick.push(again.chaseDur);
  const g = c.gravity * 0.85; // (his second chase of a run from Earth is in Space)
  const bounce = c.launchNormal / g + Math.sqrt(2 * (c.launchNormal * c.launchNormal / (2 * g) - c.gap) / g);
  assert.ok(again.chaseSlot === 5 && quick.length >= 2 && quick.slice(0, 2).every((t) => Math.abs(t - bounce / 1.2) < 1e-9));
  // in the no-boost mode his pace does not grow: 15% in every chase
  [2, 5, 8, 11, 14].forEach((slot) => assert.equal(chasePaceIn(slot, { ...c, boost: false }), 1.15));
  const bare = playing({ ...untouchable, boost: false, startLevel: second });
  const plain = [];
  for (let k = 0; k < 120 * 4; k++) for (const e of bounds(hold(bare, 380, -second * c.gap - 40, 1))) if (e.to === e.from + 1) plain.push(bare.chaseDur);
  assert.ok(bare.chaseSlot === 5 && plain.length >= 2 && plain.slice(0, 2).every((t) => Math.abs(t - bounce / 1.15) < 1e-9));
  // her pace changes nothing: ahead of him he neither hurries nor leaps; more than four levels behind he is brought up; fallen past him, he comes down
  const far = playing({ ...untouchable, startLevel: first });
  hold(far, 380, perch, 1);
  far.topLevel = first + 2; far.support = first + 2;
  const steady = bounds(hold(far, 380, -(first + 2) * c.gap - 40, 120 * 6));
  assert.deepEqual(steady.slice(0, 3).map((e) => [e.from, e.to]), [[first - 2, first - 1], [first - 1, first], [first, first + 1]]);
  assert.equal(c.chaseFar, 4);
  far.topLevel = first + 30; far.support = first + 30;
  assert.deepEqual(bounds(hold(far, 380, -(first + 30) * c.gap - 40, 120 * 2)).slice(0, 1).map((e) => [e.from, e.to]), [[first + 26, first + 27]]);
  hold(far, 380, -(first + 30) * c.gap - 40, 120 * 6);
  assert.ok(bounds(hold(far, 380, -(first + 26) * c.gap - 40, 120 * 5)).some((e) => e.to < e.from && e.from - e.to <= 2));
  // by touch only, and only from the level under hers or her own
  const still = playing({ ...c, startLevel: first });
  hold(still, 380, perch, 120 * 12);
  assert.ok(still.status === 'over' && still.chaseFrom === first - 1);
  const caught = playing({ ...c, startLevel: first });
  hold(caught, 380, perch, 20);
  assert.ok(!hold(caught, caught.chaseX + 90, caught.chaseY, 4).some((e) => e.type === 'chaseCaught'));
  const end = hold(caught, caught.chaseX + 20, caught.chaseY, 3);
  assert.equal(caught.status, 'over');
  assert.deepEqual(end.filter((e) => e.type === 'chaseCaught').map((e) => e.saved), [false]);
  assert.ok(caught.player.y < dangerLineY(caught) && chaseGap(caught) < c.chaseTouch);
  // a safety balloon is for falls only: carrying two, she is caught all the same, and neither is spent
  const carrying = playing({ ...c, startLevel: first });
  carrying.balloon = 2;
  hold(carrying, 380, perch, 20);
  const taken = hold(carrying, carrying.chaseX + 20, carrying.chaseY, 3);
  assert.equal(carrying.status, 'over');
  assert.deepEqual(taken.filter((e) => e.type === 'chaseCaught').map((e) => e.saved), [false]);
  assert.ok(carrying.balloon === 2 && !taken.some((e) => e.type === 'balloonSaved'));
  // with the old rule switched back on he bursts one instead, and he is thrown back three levels, dazed
  const saved = playing({ ...c, startLevel: first, chaseBalloonSaves: true });
  saved.balloon = 2;
  hold(saved, 380, perch, 20);
  const pop = hold(saved, saved.chaseX + 20, saved.chaseY, 1).find((e) => e.type === 'chaseCaught');
  assert.ok(pop && pop.saved && saved.status === 'playing' && saved.balloon === 1 && saved.player.vy === c.balloonVy);
  assert.ok(saved.chaseDazed && saved.chaseTo === saved.chaseFrom - 3);
  assert.ok(!hold(saved, saved.chaseX, saved.chaseY, 40).some((e) => e.type === 'chaseCaught'));
  // the cloud on top of the balloon field ends it and pays, once
  const stars = saved.starCount;
  saved.topLevel = last;
  assert.deepEqual(hold(saved, 380, -last * c.gap - 40, 1).filter((e) => e.type === 'chaseEnded').map((e) => [e.level, e.stars]), [[last, 60]]);
  assert.ok(saved.chaseSlot < 0 && saved.starCount === stars + 60);
  saved.topLevel = first + 3;
  assert.ok(!hold(saved, 380, perch, 5).some((e) => e.type === 'chaseStarted'));
  // in the balloon field every balloon he comes down on bursts under him; a row with none left is a miss, on his jetpack
  // (with a longer head start, so that he passes through more of the field)
  const field = playing({ ...untouchable, chaseLead: 4, startLevel: base + 47 });
  field.topLevel = base + 53; field.support = base + 53;
  for (const b of field.balloons) if (b.level === base + 50) b.popped = true;
  const climbed = hold(field, 380, -(base + 53) * c.gap - 40, 120 * 8, true);
  const tops = bounds(climbed).filter((e) => e.from >= base + 48 && e.from <= base + 52 && e.kind === 1);
  assert.deepEqual(tops.map((e) => e.from), [base + 49, base + 51, base + 52]);
  const burst = climbed.filter((e) => e.type === 'chasePopped');
  assert.deepEqual(burst.slice(0, 3).map((e) => [e.x, e.y, e.level]), tops.map((e) => [e.x, e.y + c.balloonRadius, e.from]));
  assert.deepEqual(burst.map((e) => e.level), [base + 49, base + 51, base + 52, base + 53]);
  assert.equal(field.balloons.filter((b) => b.popped && b.level !== base + 50).length, 4, 'only the ones he came down on');
  assert.deepEqual(bounds(climbed).filter((e) => e.from === base + 50).map((e) => [e.to, e.kind, e.jet]), [[base + 51, 2, true]]);
  // a balloon she bursts while he is on his way to it is a miss too
  const beaten = playing({ ...untouchable, chaseLead: 4, startLevel: base + 47 });
  beaten.topLevel = base + 53; beaten.support = base + 53;
  hold(beaten, 380, -(base + 53) * c.gap - 40, 10, true);
  assert.ok(beaten.chaseKind === 1 && beaten.chaseTo === base + 49);
  for (const b of beaten.balloons) if (b.level === base + 49) b.popped = true;
  const after = hold(beaten, 380, -(base + 53) * c.gap - 40, 120 * 2, true);
  assert.ok(!after.some((e) => e.type === 'chasePopped' && e.level === base + 49));
  assert.deepEqual(bounds(after).slice(0, 1).map((e) => [e.from, e.kind, e.jet]), [[base + 49, 2, true]]);
  assert.ok(stepN(playing({ ...c, startLevel: first + 8 }), 1).some((e) => e.type === 'chaseStarted'));
  assert.ok(!stepN(playing({ ...c, startLevel: 40 }), 600).some((e) => e.type === 'chaseStarted'));
  assert.ok(!stepN(playing({ ...c, startLevel: first + 8, chases: false }), 600).some((e) => e.type === 'chaseStarted'));
});

test('a hoop flings her up and toward the next one, once per pass', () => {
  const run = playing(HOOPS_FIRST);
  for (let i = CONFIG.initialBeds; i < 120; i++) generateBed(run, i);
  const [first, next] = run.hoops;
  run.topLevel = 95;
  run.player = { x: first.x, y: first.y + 90, vx: 0, vy: -500 };
  const ev = stepN(run, 40).filter((e) => e.type === 'hooped');
  assert.equal(ev.length, 1);
  assert.ok(run.player.vy < -300);
  assert.ok(run.player.vx * (next.x - first.x) >= 0);
  assert.equal(run.topLevel, first.level);
});

test('tiers: the first zone is untouched; new mats arrive one tier at a time; balloons pop', () => {
  const on = playing();
  const off = createRun({ ...CONFIG, tiers: false }); startRun(off);
  for (let i = CONFIG.initialBeds; i < 174 * 5; i++) { generateBed(on, i); generateBed(off, i); }
  const key = (b) => [b.base, b.w, b.baseA, b.type, b.pickup, b.ghost, b.move].join('|');
  assert.deepEqual(on.platforms.slice(0, 174).map(key), off.platforms.slice(0, 174).map(key));
  const kinds = (t) => new Set(on.platforms.filter((b) => Math.floor(b.i / 174) === t && !b.ghost).map((b) => b.type));
  assert.ok(!kinds(0).has('crumble') && kinds(1).has('crumble') && !kinds(1).has('blink'));
  assert.ok(kinds(2).has('blink') && !kinds(2).has('bumper') && kinds(3).has('bumper'));
  assert.ok(on.platforms.filter((b) => b.type === 'crumble').every((b) => b.i % 2 === 1));
  assert.ok(off.platforms.every((b) => !['crumble', 'blink', 'bumper'].includes(b.type) && b.move === 1));
  // a crumbling mat gives one bounce
  const run = playing();
  const bed = { i: 400, x: 380, base: 380, y: -400 * CONFIG.gap, w: 100, a: 0, baseA: 0, phase: 0, type: 'crumble', pickup: null, prevX: 380, prevA: 0, world: 0, slideV: 0, ghost: false, move: 1, brokenAt: -1 };
  run.platforms = [bed]; run.topLevel = 399;
  run.player = { x: 380, y: bed.y - 15, vx: 0, vy: 300 };
  assert.ok(stepN(run, 1).some((e) => e.type === 'landed' && e.bedType === 'crumble'));
  assert.ok(bed.brokenAt >= 0);
  run.platforms = [bed];
  assert.ok(!stepN(run, 360).some((e) => e.type === 'landed'));
  // a balloon gives one bounce too
  const field = playing();
  for (let i = CONFIG.initialBeds; i < 70; i++) generateBed(field, i);
  const b = field.balloons.find((q) => q.level === 48);
  field.topLevel = 47;
  field.player = { x: b.x, y: b.y - 80, vx: 0, vy: 300 };
  assert.ok(stepN(field, 30).some((e) => e.type === 'bumped'));
  assert.equal(b.popped, true);
  field.player = { x: b.x, y: b.y - 80, vx: 0, vy: 300 };
  assert.ok(!stepN(field, 30).some((e) => e.type === 'bumped'));
});

test('no boost mode: the rescue does nothing for the whole run', () => {
  const run = createRun({ ...CONFIG, boost: false }); startRun(run);
  run.player.vy = 200;
  const ev = [];
  assert.equal(useRescue(run, ev), false);
  step(run, { steer: 0, rescue: true }, H, ev);
  assert.ok(!ev.some((e) => e.type === 'rescue'));
  assert.ok(run.player.vy > 200, 'still falling');
  const normal = playing();
  normal.player.vy = 200;
  assert.equal(useRescue(normal), true);
});
