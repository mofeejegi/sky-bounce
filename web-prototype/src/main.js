// Browser composition root: lifecycle, frame loop and adapters around the pure simulation.

import { CONFIG } from './config.js';
import * as sim from './sim.js';
import { createScene, applyEvents, updateScene } from './render/scene.js';
import { drawFrame } from './render/draw.js';
import { createInput } from './input.js';
import { createHud } from './hud.js';
import { createAudio } from './audio.js';
import { loadBest, saveBest } from './storage.js';
import { maintainWindow } from './world.js';

const $ = (id) => document.getElementById(id);
const canvas = $('game');
const ctx = canvas.getContext('2d');
const W = CONFIG.worldWidth;

const run = sim.createRun(CONFIG);
const stepper = sim.createStepper();
const scene = createScene(run);
scene.reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false;
const hud = createHud();
const audio = createAudio();
let best = loadBest();
let showPath = true;
let H = 540;
let last = 0;
let debugTeleported = false; // teleport runs never count toward the personal best

function resize() {
  const r = canvas.getBoundingClientRect();
  if (!r.width || !r.height) return;
  const dpr = Math.min(window.devicePixelRatio || 1, 2.5);
  H = (r.height * W) / r.width;
  canvas.width = Math.round(r.width * dpr);
  canvas.height = Math.round(r.height * dpr);
}
new ResizeObserver(resize).observe(canvas);

function commitBest() {
  const s = sim.score(run);
  if (run.status !== 'ready' && !debugTeleported && s > best) { best = s; saveBest(best); return true; }
  return false;
}

function handle(events) {
  if (!events.length) return;
  applyEvents(scene, run, events);
  hud.onEvents(run, events);
  audio.onEvents(events);
  for (const e of events) if (e.type === 'runEnded') gameOver(e);
}

function start() {
  if (run.status === 'playing' || run.status === 'paused') commitBest(); // restarting keeps the peak you reached
  const events = sim.startRun(run);
  debugTeleported = false;
  stepper.acc = 0;
  stepper.pendingRescue = stepper.pendingDash = false;
  input.clear();
  $('overlay').hidden = true;
  canvas.focus({ preventScroll: true });
  handle(events);
}

function gameOver(e) {
  const newBest = commitBest();
  $('overlaykicker').textContent = newBest ? 'NEW PERSONAL BEST' : 'A LITTLE FALL. A FRESH START.';
  $('overlaytitle').innerHTML = newBest ? `${e.score} m.<br>Higher than ever.` : 'The sky’s still<br>waiting for you.';
  $('overlaytext').textContent = `Peak ${e.score} m · ${e.bounces} bounces · ${e.pickups} power-ups.`;
  $('start').innerHTML = 'One more bounce <span aria-hidden="true">↗</span>';
  $('overlay').hidden = false;
}

function togglePause() {
  const events = sim.togglePause(run);
  if (run.status === 'paused') input.clear();
  handle(events);
}

function onAction(action) {
  if (action === 'primary') {
    if (run.status === 'ready' || run.status === 'over') start();
    else if (run.status === 'paused') togglePause();
    else sim.queueAction(stepper, run, 'rescue');
  } else if (action === 'dash') sim.queueAction(stepper, run, 'dash');
  else if (action === 'pause') togglePause();
  else if (action === 'restart') start();
}

const input = createInput({ canvas, worldWidth: W, onAction, isDialogOpen: () => $('help').open });

$('start').onclick = start;
$('restart').onclick = start;
$('pause').onclick = togglePause;
$('touchboost').onclick = () => onAction('primary');
$('touchdash').onclick = () => onAction('dash');
$('trajectory').onclick = () => {
  showPath = !showPath;
  $('trajectory').classList.toggle('active', showPath);
  $('trajectory').setAttribute('aria-pressed', String(showPath));
};
function toggleSound() {
  audio.setEnabled(!audio.enabled);
  $('sound').textContent = audio.enabled ? 'Sound on' : 'Sound off';
  for (const id of ['sound', 'sound2']) $(id).setAttribute('aria-pressed', String(audio.enabled));
  $('sound2').classList.toggle('active', audio.enabled);
}
$('sound').onclick = toggleSound;
$('sound2').onclick = toggleSound;
const openHelp = () => { if (run.status === 'playing') togglePause(); $('help').showModal(); };
$('guide').onclick = openHelp;
$('guide2').onclick = openHelp;
$('closehelp').onclick = () => $('help').close();
$('helpplay').onclick = () => { $('help').close(); if (run.status === 'ready') start(); else if (run.status === 'paused') togglePause(); };
window.addEventListener('blur', () => { if (run.status === 'playing') togglePause(); });
document.addEventListener('visibilitychange', () => { if (document.hidden && run.status === 'playing') togglePause(); });

function frame(now) {
  const realDt = last ? Math.min((now - last) / 1000, 0.25) : 0;
  last = now;
  renderFrame(realDt, input.sample());
  requestAnimationFrame(frame);
}

function renderFrame(realDt, inp) {
  const events = [];
  sim.advance(run, stepper, inp, realDt, events);
  handle(events);

  const a = stepper.alpha;
  const playerX = run.prevPlayer.x + (run.player.x - run.prevPlayer.x) * a;
  const playerY = run.prevPlayer.y + (run.player.y - run.prevPlayer.y) * a;
  updateScene(scene, run, Math.min(realDt, 0.1), {
    H, playerX, playerY, playing: run.status === 'playing', timeScale: run.status === 'playing' ? sim.timeScale(run) : 1,
  });
  ctx.setTransform(canvas.width / W, 0, 0, canvas.height / H, 0, 0);
  drawFrame(ctx, run, scene, { W, H, alpha: a, steer: inp.steer, showPath, best, playerX: run.status === 'ready' ? CONFIG.spawnX : playerX, playerY });
  hud.update(run, realDt, best);
}

resize();
hud.update(run, 0, best);
requestAnimationFrame(frame);

// Debug hook (only with ?debug): lets automated checks drive frames while the tab is throttled.
if (new URLSearchParams(location.search).has('debug')) {
  window.skybounce = {
    run, scene, stepper, sim, start, CONFIG, onAction,
    tick(seconds = 1 / 60, frames = 1, steer = 0) {
      if (run.status === 'paused') run.status = 'playing';
      for (let k = 0; k < frames; k++) renderFrame(seconds, { steer, pointerX: null });
    },
    /** Jumps to a trampoline level (as if it had been landed on) for visual checks. */
    teleport(level) {
      if (run.status !== 'playing') start();
      debugTeleported = true;
      run.topLevel = level;
      maintainWindow(run);
      const bed = run.platforms.find((b) => b.i === level);
      Object.assign(run.player, { x: bed.x, y: bed.y - 60, vx: 0, vy: -420 });
      Object.assign(run.prevPlayer, { x: bed.x, y: bed.y - 60 });
      run.peak = Math.max(run.peak, level * CONFIG.gap / 10 + 6);
      scene.cam = -level * CONFIG.gap;
      for (const s of scene.player.scarf) { s.x = s.px = bed.x; s.y = s.py = bed.y - 60; }
    },
  };
}
