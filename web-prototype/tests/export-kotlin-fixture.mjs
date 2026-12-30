// Writes a Kotlin test fixture from the JS simulation so the Kotlin port can prove parity.
// Usage: node web-prototype/tests/export-kotlin-fixture.mjs
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { CONFIG } from '../src/config.js';
import { createRun, startRun, step } from '../src/sim.js';
import { generateBed } from '../src/world.js';
import { autopilot } from '../src/autopilot.js';

const here = path.dirname(fileURLToPath(import.meta.url));
const out = path.join(here, '..', '..', 'core', 'src', 'commonTest', 'kotlin', 'app', 'skybounce', 'core', 'ParityFixture.kt');

const d = (v) => (Number.isInteger(v) ? `${v}.0` : String(v));

// Layout: first 150 beds
const layout = createRun();
startRun(layout);
for (let i = CONFIG.initialBeds; i < 150; i++) generateBed(layout, i);
const beds = layout.platforms.map((b) => `    doubleArrayOf(${[b.base, b.w, b.baseA, b.phase].map(d).join(', ')}),`);
const kinds = layout.platforms.map((b) => `"${b.type}:${b.pickup ?? '-'}${b.ghost ? ':ghost' : ''}"`);

// The stars and keepsakes of the first 150 levels: x, y, value, level, keepsake zone (-1 = a star)
const stars = layout.stars.map((t) => `    doubleArrayOf(${[t.x, t.y, t.value, t.level, t.keepsake].map(d).join(', ')}),`);

// Autopilot traces at 120 Hz, sampled once per second
function trace(cfg, seconds) {
  const run = createRun(cfg);
  startRun(run);
  const STEPS = 120 * seconds, EVERY = 120;
  const rows = [];
  let eventCount = 0;
  for (let n = 0; n < STEPS && run.status === 'playing'; n++) {
    const ev = step(run, autopilot(run, n), cfg.fixedStep);
    eventCount += ev.length;
    if ((n + 1) % EVERY === 0) {
      const p = run.player;
      rows.push(`        doubleArrayOf(${[n + 1, p.x, p.y, p.vx, p.vy, run.topLevel, run.bounces, run.combo, run.charged, run.dash, run.pickups, run.slow, run.peak, run.balloon, run.starCount].map(d).join(', ')}),`);
    }
  }
  return { rows, eventCount, steps: STEPS, status: run.status, topLevel: run.topLevel, stars: run.starCount };
}

// name, config overrides, seconds. The first is the home world (also the bridge to v0.2).
const TRACES = [
  ['earth', {}, 90],
  ['space', { startWorld: 1 }, 45],
  ['moon', { startWorld: 2 }, 45],
  ['mars', { startWorld: 3 }, 45],
  ['jupiter', { startWorld: 4 }, 45],
  ['europa', { startWorld: 5 }, 45],
  // a head start near the top of the home world, with upgrades and a best to pass: crosses into Space
  ['arrival', { startLevel: 680, dashCap: 5, starRadius: 60, bestToBeat: 7950, seed: 2, keepsakesOwned: 1 << 4 }, 45],
  // and in the last zone of Space
  ['headStart', { startLevel: 1210, dashCap: 5, starRadius: 60, bestToBeat: 13930, keepsakesOwned: 1 << 7 }, 45],
  // a head start just below the first balloon field: balloons, cushions and their stars
  ['balloons', { startLevel: 44 }, 75],
  // just below the slingshot run, and just below the meteor shower
  ['slings', { startLevel: 92, slingRuns: true }, 45],
  ['meteors', { startLevel: 122 }, 75],
  // slingshot runs are switched off for now, so the same start is just below the hoop run
  ['hoops', { startLevel: 92 }, 45],
  // a head start in a run's third zone, just below where the fiend comes after her: caught on the
  // trampolines in one sky, and in the home sky getting away to the cloud above the balloon field
  // (the pilot wastes too many bounces to get away from him as he is, so there he has the longer head
  // start and the plain pace of an earlier build)
  ['chase', { startLevel: 378, seed: 1 }, 30],
  ['chaseWon', { startLevel: 378, chaseLead: 4, chasePace: 1, chaseFar: 9 }, 60],
  // the second chase of a run, in which he is quicker
  ['chaseSecond', { startLevel: 900, seed: 2 }, 30],
  // head starts in the higher tiers: crumbling and blinking mats, then bumpers, gaps and thinner balloon fields
  ['tier2', { startLevel: 348 }, 45],
  ['tier5', { startLevel: 870 }, 45],
  // the launcher puzzle on the hoop run's cloud, with the boost (seven levels low down, eight above 6,000 m) and without
  ['lifts', { startLevel: 110 }, 40],
  ['liftsHigh', { startLevel: 806 }, 40],
  // the seesaw, which takes turns with it: from under its cloud, with the boost and without
  ['seesaw', { startLevel: 284 }, 40],
  ['seesawNoBoost', { startLevel: 632, boost: false }, 40],
  ['liftsNoBoost', { startLevel: 111, boost: false }, 40],
  // the hard mode: the same sky with the boost switched off
  ['noBoost', { boost: false }, 30],
  // v0.2's rules on the same layout: one dash, no set pieces
  ['classic', { dashCap: 1, setPieces: false, tiers: false }, 60],
];
const traces = TRACES.map(([name, over, seconds]) => ({ name, over, ...trace({ ...CONFIG, ...over }, seconds) }));
const DOUBLES = new Set(['starRadius', 'chasePace']);
// (the slingshot rules and the rules of the chase are classes of their own in Kotlin)
const overKt = (o) => {
  const one = ([k, v]) => `${k} = ${DOUBLES.has(k) ? d(v) : v}`;
  const all = Object.entries(o);
  const chase = all.filter(([k]) => k.startsWith('chase'));
  const rest = all.filter(([k]) => !k.startsWith('chase')).map((e) => (e[0] === 'slingRuns' ? `slings = SlingRules(slingRuns = ${e[1]})` : one(e)));
  if (chase.length) rest.push(`chase = ChaseRules(${chase.map(one).join(', ')})`);
  return rest.join(', ');
};
const balloons = layout.balloons.map((b) => `    doubleArrayOf(${[b.x, b.y, b.level].map(d).join(', ')}),`);
const hoops = layout.hoops.map((b) => `    doubleArrayOf(${[b.x, b.y, b.level].map(d).join(', ')}),`);
const lifts = layout.lifts.map((l) => `    doubleArrayOf(${[l.x, l.padX, l.level, l.k, l.top, l.sink, l.gap].map(d).join(', ')}),`);
const meteors = layout.meteors.map((m) => `    doubleArrayOf(${[m.x0, m.top, m.span, m.offset, m.speed, m.w, m.level, m.slope, m.lo, m.range, m.floor, m.windA, m.windB].map(d).join(', ')}),`);
// the slingshot bodies of the same levels, with slingshot runs switched on
const slingLayout = createRun({ ...CONFIG, slingRuns: true });
startRun(slingLayout);
for (let i = CONFIG.initialBeds; i < 150; i++) generateBed(slingLayout, i);
const slings = slingLayout.slings.map((b) => `    doubleArrayOf(${[b.x, b.y, b.level].map(d).join(', ')}),`);

const kt = `// GENERATED by web-prototype/tests/export-kotlin-fixture.mjs — do not edit by hand.
package app.skybounce.core

internal class TraceFixture(val name: String, val cfg: Config, val steps: Int, val eventCount: Int, val finalStatus: String, val rows: Array<DoubleArray>)

internal object ParityFixture {
    /** base, width, generated angle, phase for beds 0 until 150. */
    val beds: Array<DoubleArray> = arrayOf(
${beds.join('\n')}
    )

    /** "type:pickup" for the same beds. */
    val kinds: List<String> = listOf(
        ${kinds.join(', ')}
    )

    /** x, y, value, level, keepsake zone for every star and keepsake of the same beds. */
    val stars: Array<DoubleArray> = arrayOf(
${stars.join('\n')}
    )

    /** x, y, level of every balloon of the same beds. */
    val balloons: Array<DoubleArray> = arrayOf(
${balloons.join('\n')}
    )

    /** x, y, level of every hoop of the same beds. */
    val hoops: Array<DoubleArray> = arrayOf(
${hoops.join('\n')}
    )

    /** x, launcher x, level, size, height when up, sinking speed of every rising trampoline of the same levels. */
    val lifts: Array<DoubleArray> = arrayOf(
${lifts.join('\n')}
    )

    /** x, y, level of every slingshot body of the same beds, with slingshot runs switched on. */
    val slings: Array<DoubleArray> = arrayOf(
${slings.join('\n')}
    )

    /** x0, top, span, offset, speed, width, level, slope, lo, range, floor, windA, windB of every meteor of the same beds. */
    val meteors: Array<DoubleArray> = arrayOf(
${meteors.join('\n')}
    )

    /**
     * Rows: step, x, y, vx, vy, topLevel, bounces, combo, charged, dash, pickups, slow, peak, balloon, starCount.
     * Each trace is built in a function of its own: all of them in one initialiser is more code than
     * the JVM allows in a single method.
     */
    val traces: List<TraceFixture> by lazy { listOf(${traces.map((t) => `${t.name}Trace()`).join(', ')}) }

${traces.map((t) => `    private fun ${t.name}Trace() = TraceFixture("${t.name}", Config(${overKt(t.over)}), ${t.steps}, ${t.eventCount}, "${t.status}", arrayOf(
${t.rows.join('\n')}
    ))`).join('\n\n')}
}
`;
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, kt);
console.log(`wrote ${path.relative(process.cwd(), out)}: ${beds.length} beds, ${stars.length} stars`);
for (const t of traces) console.log(`  ${t.name}: ${t.rows.length} rows, ${t.eventCount} events, level ${t.topLevel}, ${t.stars} stars, ${t.status}`);
