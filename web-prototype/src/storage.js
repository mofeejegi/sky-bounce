// Personal-best persistence. Storage failures never break the game.

const KEY = 'skybounce-best';
const LEGACY_KEY = 'springbound-best';

export function loadBest() {
  try {
    const v = Number(localStorage.getItem(KEY)) || Number(localStorage.getItem(LEGACY_KEY)) || 0;
    return Number.isFinite(v) ? Math.max(0, Math.floor(v)) : 0;
  } catch {
    return 0;
  }
}

export function saveBest(value) {
  try { localStorage.setItem(KEY, String(value)); } catch { /* private mode or blocked storage */ }
}
