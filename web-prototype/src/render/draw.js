// Canvas 2D renderer. Everything is procedural vector art; there are no image assets.
// Only primitives that map 1:1 onto Compose DrawScope are used (paths, gradients, arcs, transforms, alpha),
// so the Kotlin renderer can mirror this file function-for-function.

import { BED_STYLE, CHARACTER as C, PICKUP_STYLE, paletteAt, rgba, mixRgb, smooth } from './palette.js';
import { bedWobble } from './scene.js';
import { dangerLineY, fallDepth, predictPath, windAt } from '../sim.js';
import { solidAt } from '../world.js';

const TAU = Math.PI * 2;
const FONT = '"DM Sans", system-ui, sans-serif';

/**
 * view: { W, H, alpha (interpolation), steer, showPath, best (m), playerX, playerY }
 */
export function drawFrame(ctx, run, scene, view) {
  const { W, H } = view;
  const camMeters = Math.max(0, -scene.cam / 10 + H * 0.03);
  const pal = paletteAt(camMeters);
  const shakeX = scene.shake ? (scene.rand() - 0.5) * scene.shake : 0;
  const shakeY = scene.shake ? (scene.rand() - 0.5) * scene.shake : 0;
  const sy = (y) => y - scene.cam + H * 0.67;
  const layerY = (y, f) => y - scene.cam * f + H * 0.67;
  const g = { ctx, run, scene, view, pal, sy, layerY, W, H, t: scene.time };

  drawSky(g);
  drawStars(g);
  drawAurora(g);
  drawCelestial(g);
  drawPlanet(g);
  drawClouds(g, false, 0.3);
  drawMountains(g);
  drawCanopy(g);
  drawIslands(g);
  drawClouds(g, false, 1);

  ctx.save();
  ctx.translate(shakeX, shakeY);
  drawWind(g);
  drawBestLine(g);
  drawDanger(g);
  // broken crumbling mats are gone; a blinking mat is only drawn while it is there
  for (const b of run.platforms) if (!b.ghost && b.type !== 'cushion' && !(b.brokenAt >= 0) && solidAt(b, run.time, run.cfg)) drawBed(g, b);
  drawPickups(g);
  drawStarsAndBalloons(g);
  if (view.showPath && run.status === 'playing') drawPrediction(g);
  drawTrail(g);
  drawGhosts(g);
  drawPlayer(g);
  drawParticles(g);
  drawPopups(g);
  ctx.restore();

  drawClouds(g, true);
  drawSpeedLines(g);
  drawScreenTint(g);
  drawAltimeter(g);
  drawBanner(g);
}

// ---------------------------------------------------------------- helpers

function ellipse(ctx, x, y, rx, ry, rot = 0) {
  ctx.beginPath();
  ctx.ellipse(x, y, Math.max(0.01, rx), Math.max(0.01, ry), rot, 0, TAU);
}
function line(ctx, x1, y1, x2, y2, color, width, cap = 'round') {
  ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2);
  ctx.strokeStyle = color; ctx.lineWidth = width; ctx.lineCap = cap; ctx.stroke();
}
function radialGlow(ctx, x, y, r, color, alpha) {
  const gr = ctx.createRadialGradient(x, y, 0, x, y, r);
  gr.addColorStop(0, rgba(color, alpha));
  gr.addColorStop(1, rgba(color, 0));
  ctx.fillStyle = gr;
  ctx.beginPath(); ctx.arc(x, y, r, 0, TAU); ctx.fill();
}
const wrap = (v, period) => ((v % period) + period) % period;

// ---------------------------------------------------------------- background

function drawSky({ ctx, pal, W, H }) {
  const gr = ctx.createLinearGradient(0, 0, 0, H);
  gr.addColorStop(0, rgba(pal.top));
  gr.addColorStop(0.55, rgba(pal.mid));
  gr.addColorStop(1, rgba(pal.low));
  ctx.fillStyle = gr;
  ctx.fillRect(0, 0, W, H);
}

function drawStars({ ctx, pal, scene, H, t }) {
  if (pal.star <= 0.01) return;
  const period = Math.max(H + 40, 900);
  ctx.fillStyle = '#ffffff';
  for (const s of scene.stars) {
    const y = wrap(s.y - scene.cam * 0.03, period) - 20;
    if (y > H) continue;
    const tw = 0.55 + 0.45 * Math.sin(t * 2.2 + s.tw);
    ctx.globalAlpha = pal.star * tw * (0.4 + 0.6 * (1 - y / H));
    ctx.beginPath(); ctx.arc(s.x, y, s.r, 0, TAU); ctx.fill();
    if (s.r > 1.35) { line(ctx, s.x - 3, y, s.x + 3, y, '#ffffff', 0.5); line(ctx, s.x, y - 3, s.x, y + 3, '#ffffff', 0.5); }
  }
  ctx.globalAlpha = 1;
}

function drawAurora({ ctx, pal, W, H, t }) {
  const a = smooth(380, 700, pal.meters);
  if (a <= 0.01) return;
  const bands = [[0.22, '#5ef2c2', 0], [0.3, '#8e7bff', 2], [0.16, '#ff8fd0', 4]];
  for (const [yf, color, ph] of bands) {
    ctx.beginPath();
    for (let x = -20; x <= W + 20; x += 20) {
      const y = H * yf + Math.sin(x * 0.012 + t * 0.4 + ph) * 26 + Math.sin(x * 0.031 + t * 0.7) * 10;
      if (x === -20) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.strokeStyle = color;
    ctx.globalAlpha = 0.16 * a;
    ctx.lineWidth = 34; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
    ctx.stroke();
    ctx.globalAlpha = 0.3 * a; ctx.lineWidth = 6; ctx.stroke();
  }
  ctx.globalAlpha = 1;
}

function drawCelestial({ ctx, pal, W, H }) {
  const x = W * 0.78;
  const y = H * 0.2 + smooth(0, 300, pal.meters) * H * 0.08;
  radialGlow(ctx, x, y, 150, pal.glow, 0.45);
  radialGlow(ctx, x, y, 60, pal.sun, 0.6);
  ctx.fillStyle = rgba(pal.sun);
  ctx.beginPath(); ctx.arc(x, y, 26, 0, TAU); ctx.fill();
  if (pal.night > 0.05) { // moon craters fade in with night
    ctx.fillStyle = rgba(pal.glow, 0.35 * pal.night);
    for (const [dx, dy, r] of [[-8, -6, 6], [9, 4, 4.5], [-2, 11, 3.5], [10, -10, 2.5]]) { ctx.beginPath(); ctx.arc(x + dx, y + dy, r, 0, TAU); ctx.fill(); }
  }
}

function drawPlanet({ ctx, pal, W, H, scene }) {
  const a = smooth(260, 480, pal.meters);
  if (a <= 0.01) return;
  const x = W * 0.2, y = H * 0.3 + wrap(-scene.cam * 0.01, 60);
  ctx.globalAlpha = a;
  const gr = ctx.createLinearGradient(x - 40, y - 40, x + 40, y + 40);
  gr.addColorStop(0, '#f6c9a7'); gr.addColorStop(1, '#8a5b8f');
  ctx.fillStyle = gr;
  ctx.beginPath(); ctx.arc(x, y, 34, 0, TAU); ctx.fill();
  ctx.strokeStyle = 'rgba(255,230,210,0.65)'; ctx.lineWidth = 3;
  ellipse(ctx, x, y, 60, 13, -0.35); ctx.stroke();
  ctx.globalAlpha = 1;
}

function drawClouds({ ctx, pal, scene, W, H, layerY }, front, maxFactor = 1) {
  const period = Math.max(1600, H + 500);
  for (const c of scene.clouds) {
    if (c.front !== front || (!front && c.factor > maxFactor) || (!front && maxFactor === 1 && c.factor < 0.3)) continue;
    const y = wrap(layerY(c.y, c.factor) - H * 0.67, period) - 220;
    if (y < -160 || y > H + 160) continue;
    const x = wrap(c.x + scene.time * c.speed, W + 400) - 200;
    const s = c.scale;
    const gr = ctx.createLinearGradient(0, y - 40 * s, 0, y + 22 * s);
    gr.addColorStop(0, rgba(pal.cloud, c.alpha));
    gr.addColorStop(1, rgba(pal.shade, c.alpha));
    ctx.fillStyle = gr;
    ctx.beginPath();
    for (const p of c.puffs) { ctx.moveTo(x + p.dx * s + p.r * s, y + p.dy * s); ctx.arc(x + p.dx * s, y + p.dy * s, p.r * s, 0, TAU); }
    ctx.moveTo(x + 80 * s, y + 6 * s);
    ctx.ellipse(x, y + 6 * s, 80 * s, 16 * s, 0, 0, TAU);
    ctx.fill();
  }
}

function ridge(x, a, b, c, base) {
  return base + a * Math.sin(x * 0.009 + 0.6) + b * Math.sin(x * 0.023 + 2.1) + c * Math.sin(x * 0.051 + 4);
}

function drawMountains({ ctx, pal, W, H, layerY }) {
  const farBase = layerY(330, 0.12);
  if (farBase - 230 < H) {
    ctx.beginPath(); ctx.moveTo(0, H);
    for (let x = 0; x <= W; x += 10) ctx.lineTo(x, farBase - ridge(x, 50, 30, 14, 150));
    ctx.lineTo(W, H); ctx.closePath();
    const gr = ctx.createLinearGradient(0, farBase - 220, 0, farBase + 60);
    gr.addColorStop(0, rgba(pal.far)); gr.addColorStop(1, rgba(pal.haze));
    ctx.fillStyle = gr; ctx.fill();
    // snow-lit ridge
    ctx.beginPath();
    for (let x = 0; x <= W; x += 10) { const y = farBase - ridge(x, 50, 30, 14, 150); if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y); }
    ctx.strokeStyle = rgba(pal.cloud, 0.45); ctx.lineWidth = 1.5; ctx.stroke();
  }
  const nearBase = layerY(260, 0.3);
  if (nearBase - 120 < H) {
    ctx.beginPath(); ctx.moveTo(0, H + 10);
    const top = (x) => nearBase - (70 + 26 * Math.sin(x * 0.013 + 1) + 14 * Math.sin(x * 0.034 + 3));
    for (let x = 0; x <= W; x += 8) ctx.lineTo(x, top(x));
    ctx.lineTo(W, H + 10); ctx.closePath();
    const gr = ctx.createLinearGradient(0, nearBase - 100, 0, nearBase + 120);
    gr.addColorStop(0, rgba(pal.near)); gr.addColorStop(1, rgba(mixRgb(pal.near, pal.haze, 0.5)));
    ctx.fillStyle = gr; ctx.fill();
    ctx.fillStyle = rgba(pal.tree);
    for (let x = 12; x < W; x += 31) {
      const jitter = Math.sin(x * 12.9898) * 9;
      const tx = x + jitter, ty = top(tx) + 4, h = 18 + (Math.sin(x * 3.1) + 1) * 8;
      ctx.beginPath(); ctx.moveTo(tx - 7, ty); ctx.lineTo(tx, ty - h); ctx.lineTo(tx + 7, ty); ctx.closePath(); ctx.fill();
      ellipse(ctx, tx + 13, ty - 5, 9, 8); ctx.fill();
    }
  }
}

function drawCanopy({ ctx, pal, W, H, layerY, t }) {
  // Leafy branches reaching in from the edges while climbing through the Upper Canopy (~70-190 m).
  for (let k = 0; k < 6; k++) {
    const y = layerY(-700 - k * 200, 0.85);
    if (y < -140 || y > H + 140) continue;
    const side = k % 2 ? 1 : -1;
    const x0 = side < 0 ? -10 : W + 10;
    const reach = 150 + (k * 37) % 70;
    const sway = Math.sin(t * 0.9 + k) * 4;
    const tipX = x0 - side * reach, tipY = y + 18 + sway;
    ctx.beginPath(); ctx.moveTo(x0, y - 10);
    ctx.quadraticCurveTo(x0 - side * reach * 0.5, y - 26, tipX, tipY);
    ctx.strokeStyle = rgba(mixRgb(pal.tree, [60, 40, 30], 0.35)); ctx.lineWidth = 7; ctx.lineCap = 'round'; ctx.stroke();
    for (let j = 0; j < 9; j++) {
      const f = j / 8;
      const bx = x0 - side * reach * f, by = y - 10 + (tipY - y + 10) * f - Math.sin(f * Math.PI) * 14;
      const r = 14 + Math.sin(j * 2.3 + k) * 5;
      ctx.fillStyle = rgba(j % 2 ? pal.tree : mixRgb(pal.near, pal.tree, 0.4), 0.95);
      ellipse(ctx, bx, by + (j % 2 ? 9 : -8), r * 1.3, r * 0.75, side * 0.5 + Math.sin(t + j) * 0.05); ctx.fill();
      ctx.fillStyle = rgba(mixRgb(pal.near, pal.cloud, 0.35), 0.55);
      ellipse(ctx, bx - 3, by + (j % 2 ? 6 : -11), r * 0.6, r * 0.3, side * 0.5); ctx.fill();
    }
  }
}

function drawIslands({ ctx, pal, scene, H, layerY, t }) {
  for (const isl of scene.islands) {
    const y = layerY(isl.y, 0.55);
    if (y < -120 || y > H + 120) continue;
    const x = isl.x + Math.sin(t * 0.3 + isl.y) * 6, w = isl.w;
    const bob = Math.sin(t * 0.8 + isl.x) * 3;
    ctx.save(); ctx.translate(x, y + bob);
    // rock underside
    ctx.beginPath();
    ctx.moveTo(-w / 2, 0);
    ctx.quadraticCurveTo(-w * 0.3, w * 0.35, -w * 0.05 * isl.flip, w * 0.75);
    ctx.quadraticCurveTo(w * 0.32, w * 0.3, w / 2, 0);
    ctx.closePath();
    const rock = ctx.createLinearGradient(0, 0, 0, w * 0.75);
    rock.addColorStop(0, rgba(mixRgb(pal.far, pal.tree, 0.4))); rock.addColorStop(1, rgba(pal.far, 0.2));
    ctx.fillStyle = rock; ctx.fill();
    // vines
    for (let k = -2; k <= 2; k++) line(ctx, k * w * 0.13, 4, k * w * 0.13 + Math.sin(t + k) * 3, 18 + Math.abs(k * 7) + (k % 2 ? 10 : 0), rgba(pal.tree, 0.6), 1.2);
    // grass cap
    ellipse(ctx, 0, 0, w / 2 + 4, 8); ctx.fillStyle = rgba(mixRgb(pal.near, pal.cloud, 0.15)); ctx.fill();
    ellipse(ctx, 0, -2, w / 2 - 2, 5); ctx.fillStyle = rgba(mixRgb(pal.near, pal.cloud, 0.4)); ctx.fill();
    if (isl.tree) {
      line(ctx, w * 0.15 * isl.flip, -2, w * 0.15 * isl.flip, -20, rgba(pal.tree), 3);
      ctx.fillStyle = rgba(pal.tree); ellipse(ctx, w * 0.15 * isl.flip, -26, 13, 11); ctx.fill();
      ctx.fillStyle = rgba(mixRgb(pal.tree, pal.cloud, 0.25)); ellipse(ctx, w * 0.15 * isl.flip - 4, -29, 6, 5); ctx.fill();
    }
    ctx.restore();
  }
}

function drawWind({ ctx, run, scene, W, H }) {
  const wind = windAt(run);
  if (Math.abs(wind) < 2) return;
  const a = Math.min(1, Math.abs(wind) / 38) * 0.35;
  for (const s of scene.streaks) {
    const x = wrap(s.x + scene.time * wind * 9 * s.speed, W + 200) - 100;
    const y = s.y * H;
    ctx.globalAlpha = a * (0.5 + 0.5 * Math.sin(scene.time * 3 + s.x));
    line(ctx, x, y, x - Math.sign(wind) * s.len, y + Math.sin(scene.time + s.y * 9) * 2, '#ffffff', 1.4);
  }
  ctx.globalAlpha = 1;
}

// ---------------------------------------------------------------- lines in world space

function drawBestLine({ ctx, view, sy, W, pal }) {
  if (!view.best || view.best < 10) return;
  const y = sy(-view.best * 10);
  if (y < -10 || y > view.H + 10) return;
  ctx.setLineDash([2, 7]);
  line(ctx, 0, y, W, y, rgba(pal.ink, 0.35), 1.5, 'butt');
  ctx.setLineDash([]);
  ctx.fillStyle = '#e0a03a';
  ctx.beginPath(); ctx.moveTo(16, y); ctx.lineTo(16, y - 16); ctx.lineTo(28, y - 12); ctx.lineTo(16, y - 8); ctx.fill();
  line(ctx, 16, y, 16, y - 16, '#9a6a26', 1.5);
  ctx.font = `700 10px ${FONT}`; ctx.fillStyle = rgba(pal.ink, 0.75); ctx.textAlign = 'left';
  ctx.fillText(`YOUR BEST · ${view.best} m`, 34, y - 6);
}

function drawDanger({ ctx, run, sy, W, H, t }) {
  const y = sy(dangerLineY(run));
  if (y > H + 30) return;
  const near = fallDepth(run) >= 3 ? 0.5 + 0.5 * Math.sin(t * 7) : 0;
  const wave = (x) => y + Math.sin(x * 0.028 + t * 2) * 4 + Math.sin(x * 0.07 - t * 3) * 2;
  ctx.beginPath(); ctx.moveTo(0, H + 40);
  for (let x = 0; x <= W; x += 12) ctx.lineTo(x, wave(x));
  ctx.lineTo(W, H + 40); ctx.closePath();
  const gr = ctx.createLinearGradient(0, y, 0, Math.min(H + 40, y + 260));
  gr.addColorStop(0, `rgba(226,120,92,${0.22 + near * 0.12})`);
  gr.addColorStop(1, 'rgba(140,48,72,0.55)');
  ctx.fillStyle = gr; ctx.fill();
  ctx.beginPath();
  for (let x = 0; x <= W; x += 12) { if (x === 0) ctx.moveTo(x, wave(x)); else ctx.lineTo(x, wave(x)); }
  ctx.strokeStyle = `rgba(255,200,170,${0.6 + near * 0.4})`; ctx.lineWidth = 2; ctx.stroke();
  ctx.font = `700 10px ${FONT}`; ctx.fillStyle = 'rgba(255,236,224,0.9)'; ctx.textAlign = 'left';
  ctx.fillText('RECOVERY LIMIT · FIVE LEVELS BELOW YOUR BEST LANDING', 18, y + 22);
}

// ---------------------------------------------------------------- trampolines

function drawBed({ ctx, run, scene, sy, view, pal, t, H }, b) {
  const alpha = view.alpha;
  const x = b.prevX + (b.x - b.prevX) * alpha;
  const a = b.prevA + (b.a - b.prevA) * alpha;
  const y = sy(b.y);
  if (y < -90 || y > H + 90) return;
  const st = BED_STYLE[b.type];
  const hw = b.w / 2;
  const wob = bedWobble(scene, b.i);
  const depth = 3 + Math.max(-0.35, wob.depth) * 15;
  const c = Math.max(-hw * 0.75, Math.min(hw * 0.75, wob.along));
  const pulse = 0.5 + 0.5 * Math.sin(t * 2.4 + b.phase);

  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(a);

  // hover glow beneath
  ctx.save(); ctx.translate(0, 34); ctx.scale(1, 0.22);
  radialGlow(ctx, 0, 0, hw * 0.85, st.glow, 0.28 + pulse * 0.12);
  ctx.restore();

  // legs and hover pod
  const dark = rgba(mixRgb(st.frame, [20, 30, 30], 0.35));
  line(ctx, -hw * 0.8, 4, -hw * 0.42, 22, dark, 3.2);
  line(ctx, hw * 0.8, 4, hw * 0.42, 22, dark, 3.2);
  line(ctx, -hw * 0.42, 22, hw * 0.42, 22, dark, 3.2);
  ctx.fillStyle = dark;
  ctx.beginPath(); ctx.roundRect(-17, 18, 34, 10, 5); ctx.fill();
  radialGlow(ctx, 0, 23, 14, st.glow, 0.5 + pulse * 0.4);
  ctx.fillStyle = rgba(mixRgb(st.glow, [255, 255, 255], 0.5));
  ctx.beginPath(); ctx.arc(0, 23, 3.2, 0, TAU); ctx.fill();

  // back rim
  ctx.beginPath(); ctx.ellipse(0, 0, hw, 7, 0, Math.PI, TAU);
  ctx.strokeStyle = rgba(mixRgb(st.frame, [0, 0, 0], 0.25)); ctx.lineWidth = 3; ctx.stroke();

  // mat: top follows the back rim, bottom dips at the contact point
  const matBottom = (px) => {
    const span = px < c ? c + hw : hw - c;
    const k = (px - c) / Math.max(1, span);
    return Math.max(0, 1 - k * k) * depth;
  };
  ctx.beginPath();
  ctx.ellipse(0, 0, hw - 3, 5, 0, Math.PI, TAU);
  for (let px = hw - 3; px >= -hw + 3; px -= (2 * hw - 6) / 18) ctx.lineTo(px, matBottom(px));
  ctx.closePath();
  const mg = ctx.createLinearGradient(0, -5, 0, depth + 2);
  mg.addColorStop(0, rgba(mixRgb(st.mat, [255, 255, 255], 0.18)));
  mg.addColorStop(1, rgba(st.mat));
  ctx.fillStyle = mg; ctx.fill();
  // sweet spot (exactly the perfect-landing zone)
  ctx.fillStyle = rgba(st.glow, b.type === 'power' ? 0.35 + pulse * 0.35 : 0.16 + pulse * 0.08);
  ellipse(ctx, 0, matBottom(0) * 0.45 - 1, b.w * 0.22, 2.6); ctx.fill();

  // springs
  ctx.strokeStyle = rgba(st.light, 0.75); ctx.lineWidth = 1.1;
  ctx.beginPath();
  for (let px = -hw + 9; px < hw - 9; px += 12) {
    const rimY = 7 * Math.sqrt(Math.max(0, 1 - (px / hw) ** 2));
    const top = Math.min(matBottom(px), rimY - 1);
    ctx.moveTo(px, top);
    ctx.lineTo(px + 3, (top + rimY) / 2 + 1.5);
    ctx.lineTo(px + 6, rimY);
  }
  ctx.stroke();

  // front rim with highlight
  ctx.beginPath(); ctx.ellipse(0, 0, hw, 7, 0, 0, Math.PI);
  ctx.strokeStyle = rgba(st.frame); ctx.lineWidth = 5.5; ctx.lineCap = 'round'; ctx.stroke();
  ctx.beginPath(); ctx.ellipse(0, -1, hw - 1, 6, 0, 0.2, Math.PI - 0.2);
  ctx.strokeStyle = rgba(st.light, 0.8); ctx.lineWidth = 1.4; ctx.stroke();
  ctx.fillStyle = rgba(st.frame);
  ctx.beginPath(); ctx.arc(-hw, 0, 4, 0, TAU); ctx.arc(hw, 0, 4, 0, TAU); ctx.fill();

  // type decorations
  if (b.type === 'power') {
    for (let k = 0; k < 3; k++) {
      const ph = (t * 0.7 + k / 3 + b.phase) % 1;
      ctx.globalAlpha = Math.sin(ph * Math.PI) * 0.9;
      const sx = (k - 1) * hw * 0.45, syy = -6 - ph * 30;
      ctx.fillStyle = rgba(st.light);
      ctx.beginPath(); ctx.moveTo(sx, syy - 4); ctx.lineTo(sx + 2, syy); ctx.lineTo(sx, syy + 4); ctx.lineTo(sx - 2, syy); ctx.fill();
    }
    ctx.globalAlpha = 1;
  } else if (b.type === 'drift') {
    const v = Math.cos(run.time * run.cfg.driftRate + b.phase);
    for (const side of [-1, 1]) {
      const ax = side * (hw + 13 + (v * side > 0 ? 3 : 0));
      ctx.globalAlpha = 0.45 + Math.max(0, v * side) * 0.5;
      line(ctx, ax - side * 3, -5, ax + side * 2, 0, rgba(st.light), 2);
      line(ctx, ax + side * 2, 0, ax - side * 3, 5, rgba(st.light), 2);
    }
    ctx.globalAlpha = 0.35 * Math.abs(v);
    for (let k = 0; k < 3; k++) line(ctx, -Math.sign(v) * (hw * 0.4 + k * 12), 10 + k * 4, -Math.sign(v) * (hw * 0.9 + k * 12), 10 + k * 4, rgba(st.light), 1.2);
    ctx.globalAlpha = 1;
  } else if (b.type === 'rotate') {
    ctx.fillStyle = rgba(st.light);
    ctx.beginPath(); ctx.arc(0, 11, 6, 0, TAU); ctx.fill();
    ctx.strokeStyle = rgba(st.frame); ctx.lineWidth = 1.5;
    for (let k = 0; k < 6; k++) { const an = k * TAU / 6 - a * 4; line(ctx, Math.cos(an) * 3, 11 + Math.sin(an) * 3, Math.cos(an) * 6, 11 + Math.sin(an) * 6, rgba(st.frame), 1.5); }
    for (const side of [-1, 1]) {
      ctx.beginPath(); ctx.arc(side * (hw + 12), 0, 7, side > 0 ? -1.9 : 1.2, side > 0 ? -0.2 : 2.9);
      ctx.strokeStyle = rgba(st.light, 0.8); ctx.lineWidth = 1.8; ctx.stroke();
    }
  }

  // best-landing pennant
  if (b.i === run.topLevel && run.status !== 'ready') {
    const fx = hw - 8;
    line(ctx, fx, 2, fx, -26, rgba(mixRgb(st.frame, [0, 0, 0], 0.3)), 1.6);
    const wv = Math.sin(t * 6) * 2;
    ctx.fillStyle = '#f2a541';
    ctx.beginPath(); ctx.moveTo(fx, -26); ctx.quadraticCurveTo(fx + 8, -24 + wv, fx + 15, -21 + wv); ctx.quadraticCurveTo(fx + 8, -18 + wv, fx, -16); ctx.fill();
  }

  // altitude label
  ctx.rotate(-a);
  ctx.font = `600 9px ${FONT}`; ctx.textAlign = 'center';
  ctx.fillStyle = rgba(pal.ink, 0.55);
  ctx.fillText(`${Math.round(b.i * run.cfg.gap / 10)} m`, 0, 44);
  ctx.restore();
}

// ---------------------------------------------------------------- pickups

export function drawPickupIcon(ctx, kind, color) {
  ctx.strokeStyle = color; ctx.fillStyle = color; ctx.lineWidth = 2.2; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
  ctx.beginPath();
  if (kind === 'spring') {
    ctx.moveTo(-5, 8); ctx.lineTo(5, 6); ctx.lineTo(-5, 3); ctx.lineTo(5, 0); ctx.lineTo(-5, -3);
    ctx.stroke();
    ctx.beginPath(); ctx.moveTo(-5, -5); ctx.lineTo(0, -10); ctx.lineTo(5, -5); ctx.stroke();
  } else if (kind === 'dash') {
    ctx.moveTo(-7, 0); ctx.lineTo(7, 0); ctx.moveTo(2, -5); ctx.lineTo(7, 0); ctx.lineTo(2, 5);
    ctx.moveTo(-9, -5); ctx.lineTo(-4, -5); ctx.moveTo(-9, 5); ctx.lineTo(-4, 5);
    ctx.stroke();
  } else if (kind === 'bubble') {
    ctx.arc(0, 0, 8, 0, TAU); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(0, 0); ctx.lineTo(0, -5); ctx.moveTo(0, 0); ctx.lineTo(4, 2); ctx.stroke();
  } else if (kind === 'balloon') {
    ctx.ellipse(0, -2, 6, 7.5, 0, 0, TAU); ctx.fill();
    ctx.beginPath(); ctx.moveTo(-1.5, 6); ctx.lineTo(1.5, 6); ctx.lineTo(0, 4); ctx.fill();
    ctx.lineWidth = 1.2; ctx.beginPath(); ctx.moveTo(0, 6); ctx.quadraticCurveTo(3, 8, 0, 11); ctx.stroke();
  }
}

// Stars, keepsakes, cushions and balloons as simple shapes: the painted versions are in the Compose app.
function drawStarsAndBalloons({ ctx, run, sy, H }) {
  // cloud cushions: a pale band across the whole sky
  for (const b of run.platforms) {
    if (b.type !== 'cushion') continue;
    const y = sy(b.y);
    if (y < -60 || y > H + 60) continue;
    ctx.fillStyle = 'rgba(255, 255, 255, 0.8)';
    ctx.fillRect(0, y, run.cfg.worldWidth, 26);
  }
  for (const b of run.balloons) {
    const y = sy(b.y);
    if (b.popped || y < -60 || y > H + 60) continue;
    ctx.fillStyle = 'rgba(226, 112, 90, 0.9)';
    ctx.beginPath(); ctx.ellipse(b.x, y, run.cfg.balloonRadius - 3, run.cfg.balloonRadius, 0, 0, TAU); ctx.fill();
  }
  for (const h of run.hoops) {
    const y = sy(h.y);
    if (y < -40 || y > H + 40) continue;
    ctx.strokeStyle = h.cool > 0 ? 'rgba(255, 213, 107, 0.4)' : 'rgba(215, 160, 60, 0.95)';
    ctx.lineWidth = 5;
    ctx.beginPath(); ctx.ellipse(h.x, y, run.cfg.hoopRadius + 10, 16, 0, 0, TAU); ctx.stroke();
  }
  for (const s of run.stars) {
    if (s.taken) continue;
    const y = sy(s.y);
    if (y < -30 || y > H + 30) continue;
    ctx.fillStyle = s.keepsake >= 0 ? '#ffffff' : '#ffd56b';
    ctx.beginPath(); ctx.arc(s.x, y, s.keepsake >= 0 ? 12 : s.value > 1 ? 9 : 5, 0, TAU); ctx.fill();
  }
}

function drawPickups({ ctx, run, sy, t, H, view }) {
  for (const b of run.platforms) {
    if (!b.pickup) continue;
    const bx = b.prevX + (b.x - b.prevX) * view.alpha;
    const y = sy(b.y - run.cfg.pickupLift) + Math.sin(t * 2 + b.phase) * 4;
    if (y < -60 || y > H + 60) continue;
    const st = PICKUP_STYLE[b.pickup];
    const pulse = 0.5 + 0.5 * Math.sin(t * 3 + b.phase);
    ctx.save(); ctx.translate(bx, y);
    radialGlow(ctx, 0, 0, 40, st.color, 0.3 + pulse * 0.15);
    for (let k = 0; k < 6; k++) {
      const an = t * 1.6 + k * TAU / 6;
      ctx.fillStyle = rgba(st.light, 0.8);
      ctx.beginPath(); ctx.arc(Math.cos(an) * 25, Math.sin(an) * 25 * 0.9, 1.6 + (k % 2), 0, TAU); ctx.fill();
    }
    const orb = ctx.createRadialGradient(-5, -6, 1, 0, 0, 18);
    orb.addColorStop(0, '#ffffff'); orb.addColorStop(0.45, rgba(st.light)); orb.addColorStop(1, rgba(st.color));
    ctx.fillStyle = orb; ctx.beginPath(); ctx.arc(0, 0, 17, 0, TAU); ctx.fill();
    ctx.strokeStyle = rgba(mixRgb(st.color, [0, 0, 0], 0.15)); ctx.lineWidth = 1.5; ctx.stroke();
    ctx.fillStyle = 'rgba(255,255,255,0.7)'; ellipse(ctx, -6, -8, 5, 3, -0.6); ctx.fill();
    drawPickupIcon(ctx, b.pickup, rgba(mixRgb(st.color, [20, 20, 40], 0.45)));
    ctx.font = `800 7.5px ${FONT}`; ctx.textAlign = 'center'; ctx.fillStyle = rgba(mixRgb(st.color, [30, 30, 30], 0.2));
    ctx.fillText(st.name, 0, -30);
    ctx.restore();
  }
}

function drawPrediction({ ctx, run, view, sy, pal }) {
  const { points, landing } = predictPath(run, view.steer);
  ctx.fillStyle = rgba(pal.ink, 0.5);
  for (let k = 1; k < points.length; k += 2) {
    ctx.globalAlpha = 0.6 * (1 - k / points.length);
    ctx.beginPath(); ctx.arc(points[k].x, sy(points[k].y), 2.2, 0, TAU); ctx.fill();
  }
  ctx.globalAlpha = 1;
  if (landing) {
    ctx.strokeStyle = landing.perfect ? '#f2b13d' : rgba(pal.ink, 0.6);
    ctx.lineWidth = 2;
    ellipse(ctx, landing.x, sy(landing.y) + 12, 11, 4); ctx.stroke();
  }
}

// ---------------------------------------------------------------- player

function drawTrail({ ctx, scene, sy, run }) {
  const tr = scene.trail;
  if (tr.length < 2) return;
  const color = run.charged ? [255, 205, 110] : [255, 255, 255];
  for (let k = 1; k < tr.length; k++) {
    const f = k / tr.length;
    line(ctx, tr[k - 1].x, sy(tr[k - 1].y), tr[k].x, sy(tr[k].y), rgba(color, f * 0.45), 1 + f * 7);
  }
}

function drawGhosts({ ctx, scene, sy }) {
  for (const gh of scene.ghosts) {
    ctx.globalAlpha = gh.life * 0.35;
    ctx.fillStyle = '#7fe0ec';
    ctx.beginPath(); ctx.arc(gh.x, sy(gh.y) - 15, 8, 0, TAU); ctx.fill();
    ctx.beginPath(); ctx.roundRect(gh.x - 6, sy(gh.y) - 5, 12, 16, 6); ctx.fill();
  }
  ctx.globalAlpha = 1;
}

function limb(ctx, x1, y1, x2, y2, bend, color, width) {
  const mx = (x1 + x2) / 2, my = (y1 + y2) / 2;
  const dx = x2 - x1, dy = y2 - y1, len = Math.hypot(dx, dy) || 1;
  ctx.beginPath(); ctx.moveTo(x1, y1);
  ctx.quadraticCurveTo(mx - (dy / len) * bend, my + (dx / len) * bend, x2, y2);
  ctx.strokeStyle = color; ctx.lineWidth = width; ctx.lineCap = 'round'; ctx.stroke();
}

function drawPlayer({ ctx, run, scene, view, sy, t }) {
  const pl = scene.player;
  const p = run.player;
  let x = view.playerX, y = sy(view.playerY);
  if (run.status === 'ready') y = sy(-13 - Math.abs(Math.sin(t * 3.2)) * 26);
  const vy = run.status === 'ready' ? Math.cos(t * 3.2) * -300 * Math.sign(Math.sin(t * 3.2)) : p.vy;
  const k = Math.max(-1, Math.min(1, vy / 450));
  const rise = Math.max(0, -k), fall = Math.max(0, k);

  // scarf (behind body)
  const sc = pl.scarf;
  for (let i = 1; i < sc.length; i++) {
    const f = i / sc.length;
    line(ctx, sc[i - 1].x, sy(sc[i - 1].y), sc[i].x, sy(sc[i].y), rgba(mixRgb(C.scarf, C.scarfTip, f)), 6.5 - f * 3);
    if (i % 2 === 0) line(ctx, sc[i - 1].x, sy(sc[i - 1].y), sc[i].x, sy(sc[i].y), rgba([255, 236, 200], 0.55), 2);
  }

  // safety balloon carried overhead
  for (let k = 0; k < run.balloon; k++) {
    const bx = x + 16 * -pl.face + (k - (run.balloon - 1) / 2) * 14, by = y - 52 + Math.sin(t * 2.2 + k * 1.3) * 3;
    ctx.beginPath(); ctx.moveTo(x - 6 * pl.face, y - 4); ctx.quadraticCurveTo(bx + 4, by + 30, bx, by + 14);
    ctx.strokeStyle = 'rgba(120,80,100,0.7)'; ctx.lineWidth = 1; ctx.stroke();
    const bg = ctx.createRadialGradient(bx - 4, by - 5, 1, bx, by, 15);
    bg.addColorStop(0, '#ffe3f0'); bg.addColorStop(1, '#d6669c');
    ctx.fillStyle = bg; ellipse(ctx, bx, by, 10.5, 13.5); ctx.fill();
    ctx.fillStyle = '#c45a8c'; ctx.beginPath(); ctx.moveTo(bx - 2, by + 14); ctx.lineTo(bx + 2, by + 14); ctx.lineTo(bx, by + 11); ctx.fill();
  }

  // slow-sky bubble
  if (run.slow > 0) {
    const fade = Math.min(1, run.slow);
    ctx.strokeStyle = `rgba(160,150,240,${0.55 * fade})`; ctx.lineWidth = 2;
    ctx.beginPath(); ctx.arc(x, y - 4, 34, 0, TAU); ctx.stroke();
    ctx.fillStyle = `rgba(200,195,255,${0.12 * fade})`; ctx.fill();
    ctx.strokeStyle = `rgba(255,255,255,${0.6 * fade})`;
    ctx.beginPath(); ctx.arc(x, y - 4, 30, -2.6, -1.9); ctx.stroke();
  }

  // charged orbiters
  for (let i = 0; i < run.charged; i++) {
    const an = t * 4 + i * TAU / Math.max(1, run.charged);
    radialGlow(ctx, x + Math.cos(an) * 18, y + 12 + Math.sin(an) * 5, 5, [255, 210, 110], 0.9);
  }

  ctx.save();
  ctx.translate(x, y);
  ctx.rotate(p.vx * 0.0008 + pl.flip);
  ctx.scale(1.2, 1.2); // drawn slightly larger than the 13-unit collision radius for readability
  const stretch = Math.min(0.12, Math.abs(vy) / 4000);
  ctx.scale(1 + pl.squash - stretch * 0.5, 1 - pl.squash + stretch);

  const face = pl.face;
  // legs
  const hipY = 6;
  const footL = [-5 - fall * 1, 13 + fall * 3 - rise * 3], footR = [5 + fall * 1, 13 + fall * 3 - rise * 3];
  limb(ctx, -3, hipY, footL[0], footL[1], -3 * (1 - fall) - pl.squash * 10, rgba(C.pants), 4.2);
  limb(ctx, 3, hipY, footR[0], footR[1], 3 * (1 - fall) + pl.squash * 10, rgba(C.pants), 4.2);
  for (const [fx, fy] of [footL, footR]) {
    ctx.fillStyle = rgba(C.shoe); ellipse(ctx, fx + face * 1.5, fy + 1, 4.2, 2.4); ctx.fill();
    ctx.fillStyle = rgba(C.sole); ctx.fillRect(fx + face * 1.5 - 4, fy + 2.4, 8, 1.2);
  }
  // torso
  const tg = ctx.createLinearGradient(-7, -6, 7, 8);
  tg.addColorStop(0, rgba(C.shirtLight)); tg.addColorStop(1, rgba(C.shirt));
  ctx.fillStyle = tg;
  ctx.beginPath(); ctx.roundRect(-6.5, -7, 13, 15, 6); ctx.fill();
  ctx.fillStyle = rgba(C.pom, 0.9); ctx.fillRect(-6.5, 2, 13, 2);
  // arms
  const wave = Math.sin(t * 14) * 3 * fall;
  const handL = [-10 - fall * 4 - rise * 4, 3 - rise * 19 - fall * 6 + wave];
  const handR = [10 + fall * 4 + rise * 4, 3 - rise * 19 - fall * 6 - wave];
  limb(ctx, -5, -4, handL[0], handL[1], 3, rgba(C.shirt), 3.6);
  limb(ctx, 5, -4, handR[0], handR[1], -3, rgba(C.shirt), 3.6);
  ctx.fillStyle = rgba(C.skin);
  for (const [hx, hy] of [handL, handR]) { ctx.beginPath(); ctx.arc(hx, hy, 2.3, 0, TAU); ctx.fill(); }
  // head
  const hg = ctx.createRadialGradient(-2, -18, 1, 0, -15, 10);
  hg.addColorStop(0, rgba(mixRgb(C.skin, [255, 255, 255], 0.25))); hg.addColorStop(1, rgba(C.skin));
  ctx.fillStyle = hg; ctx.beginPath(); ctx.arc(0, -15, 8.6, 0, TAU); ctx.fill();
  // beanie + pom
  ctx.fillStyle = rgba(C.hair);
  ctx.beginPath(); ctx.arc(0, -16, 9, Math.PI * 1.02, Math.PI * 1.98); ctx.closePath(); ctx.fill();
  ctx.fillRect(-9, -17.5, 18, 2.6);
  ctx.fillStyle = rgba(C.pom); ctx.beginPath(); ctx.arc(-face * 2, -25.5, 3, 0, TAU); ctx.fill();
  // face
  const lookX = face * 2 + Math.max(-1, Math.min(1, p.vx / 400)) * 0.8;
  const lookY = Math.max(-1.2, Math.min(1.5, vy / 400));
  const eyeH = pl.blink > 0 ? 0.25 : 1.6;
  ctx.fillStyle = rgba(C.eye);
  ellipse(ctx, -2.8 + lookX, -13.5 + lookY, 1.25, eyeH); ctx.fill();
  ellipse(ctx, 2.8 + lookX, -13.5 + lookY, 1.25, eyeH); ctx.fill();
  ctx.fillStyle = rgba(C.cheek, 0.45);
  ellipse(ctx, -5 + lookX, -10.5 + lookY, 1.8, 1.1); ctx.fill();
  ellipse(ctx, 5 + lookX, -10.5 + lookY, 1.8, 1.1); ctx.fill();
  ctx.strokeStyle = rgba(C.eye); ctx.lineWidth = 1.1;
  ctx.beginPath();
  if (vy > 520) ctx.arc(lookX, -9.5 + lookY, 1.6, 0, TAU);
  else ctx.arc(lookX, -11 + lookY, 2.6, 0.25 * Math.PI, 0.75 * Math.PI);
  ctx.stroke();
  ctx.restore();
}

// ---------------------------------------------------------------- effects

function star4(ctx, x, y, r, rot) {
  ctx.save(); ctx.translate(x, y); ctx.rotate(rot);
  ctx.beginPath();
  for (let k = 0; k < 8; k++) { const rr = k % 2 ? r * 0.38 : r; const an = k * Math.PI / 4; ctx.lineTo(Math.cos(an) * rr, Math.sin(an) * rr); }
  ctx.closePath(); ctx.fill(); ctx.restore();
}

function drawParticles({ ctx, scene, sy }) {
  for (const q of scene.particles) {
    const a = Math.max(0, Math.min(1, q.life));
    const y = sy(q.y);
    if (q.kind === 'ring') {
      ctx.save(); ctx.translate(q.x, y); ctx.rotate(q.angle);
      ctx.strokeStyle = rgba(q.color, a * 0.8); ctx.lineWidth = q.width * a;
      ellipse(ctx, 0, 0, q.r, q.r * q.flat); ctx.stroke();
      ctx.restore();
    } else if (q.kind === 'dust') {
      ctx.fillStyle = rgba(q.color, a * 0.55);
      ctx.beginPath(); ctx.arc(q.x, y, q.r * (1.6 - a * 0.6), 0, TAU); ctx.fill();
    } else if (q.kind === 'star') {
      ctx.fillStyle = rgba(q.color, a);
      star4(ctx, q.x, y, q.r * 1.8, q.rot);
    } else if (q.kind === 'confetti') {
      ctx.save(); ctx.translate(q.x, y); ctx.rotate(q.rot);
      ctx.fillStyle = rgba(q.color, a); ctx.fillRect(-q.r, -q.r * 0.4, q.r * 2, q.r * 0.8);
      ctx.restore();
    } else {
      line(ctx, q.x, y, q.x - q.vx * 0.03, y - q.vy * 0.03, rgba(q.color, a), q.r * 0.8);
    }
  }
}

function drawPopups({ ctx, scene, sy }) {
  ctx.textAlign = 'center';
  for (const p of scene.popups) {
    const a = Math.min(1, p.life * 2);
    const s = 1 + (1 - Math.min(1, (1 - p.life) * 6)) * 0.4;
    ctx.save(); ctx.translate(p.x, sy(p.y)); ctx.scale(s, s);
    ctx.font = `800 13px ${FONT}`;
    ctx.lineWidth = 4; ctx.strokeStyle = `rgba(255,255,255,${a * 0.85})`; ctx.lineJoin = 'round';
    ctx.strokeText(p.text, 0, 0);
    ctx.fillStyle = rgba(p.color, a); ctx.fillText(p.text, 0, 0);
    ctx.restore();
  }
}

function drawSpeedLines({ ctx, run, view, scene, W, H }) {
  const speed = Math.hypot(run.player.vx, run.player.vy);
  if (speed < 680 || run.status !== 'playing' || scene.reducedMotion) return;
  const a = Math.min(1, (speed - 680) / 300) * 0.4;
  for (let k = 0; k < 14; k++) {
    const x = (k * 97 + scene.time * 13) % W;
    const len = 40 + (k * 37) % 60;
    const y = wrap(k * 131 - scene.time * 900 * Math.sign(run.player.vy), H + len) - len;
    const edge = Math.abs(x - view.playerX) > 120 ? 1 : 0.3;
    line(ctx, x, y, x, y + len, `rgba(255,255,255,${a * edge})`, 1.4);
  }
}

function drawScreenTint({ ctx, run, scene, W, H, t, pal }) {
  const vg = ctx.createRadialGradient(W / 2, H * 0.45, Math.min(W, H) * 0.35, W / 2, H * 0.5, Math.max(W, H) * 0.8);
  vg.addColorStop(0, 'rgba(0,0,0,0)');
  vg.addColorStop(1, `rgba(10,20,40,${0.16 + pal.night * 0.2})`);
  ctx.fillStyle = vg; ctx.fillRect(0, 0, W, H);
  const depth = fallDepth(run);
  if (depth >= 3 && run.status === 'playing') {
    const a = (depth - 2) * 0.07 * (0.6 + 0.4 * Math.sin(t * 8));
    const rg = ctx.createRadialGradient(W / 2, H / 2, Math.min(W, H) * 0.3, W / 2, H / 2, Math.max(W, H) * 0.75);
    rg.addColorStop(0, 'rgba(220,80,70,0)'); rg.addColorStop(1, `rgba(220,80,70,${a * 3})`);
    ctx.fillStyle = rg; ctx.fillRect(0, 0, W, H);
  }
  if (run.slow > 0) {
    ctx.fillStyle = `rgba(150,140,235,${0.1 * Math.min(1, run.slow)})`;
    ctx.fillRect(0, 0, W, H);
  }
  if (scene.flash > 0) {
    ctx.fillStyle = rgba(scene.flashColor, scene.flash);
    ctx.fillRect(0, 0, W, H);
  }
}

function drawAltimeter({ ctx, run, view, sy, W, H, pal }) {
  const x = W - 22;
  ctx.fillStyle = rgba(pal.ink, 0.08);
  ctx.beginPath(); ctx.roundRect(x - 8, 14, 22, H - 28, 11); ctx.fill();
  const gap = run.cfg.gap;
  ctx.font = `600 8px ${FONT}`; ctx.textAlign = 'right';
  for (let i = Math.max(0, -Math.ceil(sy(0) / gap) - 1); i < 400; i++) {
    const y = sy(-i * gap);
    if (y < 20) break;
    if (y > H - 20) continue;
    line(ctx, x - 4, y, x + 6, y, rgba(pal.ink, 0.4), 1);
    ctx.fillStyle = rgba(pal.ink, 0.55);
    ctx.fillText(`${Math.round(i * gap / 10)}`, x - 8, y + 3);
  }
  const mark = (yy, color, label) => {
    if (yy < 20 || yy > H - 20) return;
    ctx.fillStyle = color;
    ctx.beginPath(); ctx.moveTo(x + 8, yy); ctx.lineTo(x + 14, yy - 4); ctx.lineTo(x + 14, yy + 4); ctx.fill();
    if (label) { ctx.textAlign = 'right'; ctx.font = `800 8px ${FONT}`; ctx.fillText(label, x - 10, yy - 6); }
  };
  mark(sy(-run.peak * 10), '#f2a541', 'PEAK');
  mark(sy(dangerLineY(run)), '#e0705a', '');
  mark(sy(view.playerY), rgba(pal.ink, 0.9), '');
}

function drawBanner({ ctx, scene, W, H, pal }) {
  const b = scene.banner;
  if (b.t > 3 || !b.text) return;
  const a = smooth(0, 0.4, b.t) * (1 - smooth(2.2, 3, b.t));
  ctx.save();
  ctx.globalAlpha = a;
  ctx.textAlign = 'center';
  ctx.font = `700 11px ${FONT}`;
  ctx.fillStyle = rgba(pal.ink, 0.7);
  ctx.fillText('NOW ENTERING', W / 2, H * 0.16);
  ctx.font = `800 30px ${FONT}`;
  ctx.fillStyle = rgba(pal.ink);
  ctx.fillText(b.text, W / 2, H * 0.16 + 34);
  const tw = ctx.measureText(b.text).width / 2 + 24;
  line(ctx, W / 2 - tw - 60 * a, H * 0.16 + 24, W / 2 - tw, H * 0.16 + 24, rgba(pal.ink, 0.5), 1.5);
  line(ctx, W / 2 + tw, H * 0.16 + 24, W / 2 + tw + 60 * a, H * 0.16 + 24, rgba(pal.ink, 0.5), 1.5);
  ctx.restore();
}
