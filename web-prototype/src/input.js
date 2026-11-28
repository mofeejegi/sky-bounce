// Browser input adapter: keyboard, on-screen buttons, pointer drag and gamepad -> normalized input.
// The simulation only ever sees { steer, pointerX } plus one-shot actions delivered via callbacks.

const STEER_KEYS = { ArrowLeft: -1, ArrowRight: 1, KeyA: 0, KeyD: 0 }; // A/D intentionally unbound (no lean)

export function createInput({ canvas, worldWidth, onAction, isDialogOpen }) {
  const held = new Set();
  const buttonSteer = new Map();
  let pointerWorldX = null;
  let padSteer = 0;
  const padPrev = [];

  const isControl = (el) => el && (el.tagName === 'BUTTON' || el.tagName === 'INPUT' || el.tagName === 'A' || el.isContentEditable);

  window.addEventListener('keydown', (e) => {
    if (isDialogOpen()) return;
    const onControl = isControl(document.activeElement);
    if (e.code === 'ArrowLeft' || e.code === 'ArrowRight' || e.code === 'ArrowUp' || e.code === 'ArrowDown') e.preventDefault();
    if (e.code === 'Space' && onControl) return; // let the focused button activate normally
    if (e.code === 'Space') e.preventDefault();
    if (e.code in STEER_KEYS && STEER_KEYS[e.code] !== 0) held.add(e.code);
    if (e.repeat) return;
    if (e.code === 'Space') onAction('primary');
    else if (e.code === 'ShiftLeft' || e.code === 'ShiftRight') onAction('dash');
    else if (e.code === 'KeyP' || e.code === 'Escape') onAction('pause');
    else if (e.code === 'KeyR') onAction('restart');
  });
  window.addEventListener('keyup', (e) => held.delete(e.code));
  window.addEventListener('blur', () => clear());

  for (const b of document.querySelectorAll('[data-steer]')) {
    const dir = Number(b.dataset.steer);
    const down = (e) => { e.preventDefault(); b.setPointerCapture?.(e.pointerId); buttonSteer.set(b, dir); b.classList.add('held'); };
    const up = () => { buttonSteer.delete(b); b.classList.remove('held'); };
    b.addEventListener('pointerdown', down);
    b.addEventListener('pointerup', up);
    b.addEventListener('pointercancel', up);
    b.addEventListener('lostpointercapture', up);
  }

  const toWorld = (e) => {
    const r = canvas.getBoundingClientRect();
    return ((e.clientX - r.left) / r.width) * worldWidth;
  };
  canvas.addEventListener('pointerdown', (e) => { canvas.setPointerCapture(e.pointerId); pointerWorldX = toWorld(e); });
  canvas.addEventListener('pointermove', (e) => { if (pointerWorldX != null) pointerWorldX = toWorld(e); });
  const release = () => { pointerWorldX = null; };
  canvas.addEventListener('pointerup', release);
  canvas.addEventListener('pointercancel', release);

  function pollGamepad() {
    const pads = navigator.getGamepads ? navigator.getGamepads() : [];
    padSteer = 0;
    for (const pad of pads) {
      if (!pad) continue;
      const axis = Math.abs(pad.axes[0] || 0) > 0.18 ? pad.axes[0] : 0;
      const dpad = (pad.buttons[15]?.pressed ? 1 : 0) - (pad.buttons[14]?.pressed ? 1 : 0);
      padSteer = dpad || axis;
      const map = [[0, 'primary'], [1, 'dash'], [2, 'dash'], [9, 'pause']];
      for (const [i, action] of map) {
        const pressed = !!pad.buttons[i]?.pressed;
        if (pressed && !padPrev[i]) onAction(action);
        padPrev[i] = pressed;
      }
      break;
    }
  }

  function clear() {
    held.clear();
    buttonSteer.clear();
    pointerWorldX = null;
    for (const b of document.querySelectorAll('[data-steer]')) b.classList.remove('held');
  }

  return {
    clear,
    /** Normalized input for this frame. */
    sample() {
      pollGamepad();
      let steer = 0;
      for (const code of held) steer += STEER_KEYS[code];
      for (const v of buttonSteer.values()) steer += v;
      steer = Math.max(-1, Math.min(1, steer)) || padSteer;
      return { steer, pointerX: pointerWorldX };
    },
  };
}
