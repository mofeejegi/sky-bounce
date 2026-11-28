// DOM heads-up display. Writes only when a displayed value changes; messages come from events.

import { altitudeMeters, fallDepth, score, zoneName } from './sim.js';

const $ = (id) => document.getElementById(id);

const MESSAGES = {
  started: 'Find a trampoline. Make it yours.',
  rescue: 'Second wind. Make it count.',
  dash: 'Air dash! A new line through the sky.',
  balloonSaved: 'Balloon save! Back into the sky.',
  slowEnded: 'The sky is back to full speed.',
  paused: 'Taking a breath. Press P to continue.',
};
const PICKUP_MESSAGES = {
  spring: 'Charged springs · next three bounces launch higher!',
  dash: 'Air dash stored · press Shift with a direction.',
  bubble: 'Slow sky · eight seconds to plan your landing.',
  balloon: 'Safety balloon! They are rare: each one saves a big fall, and you can carry three.',
  balloonExtra: 'Spare balloon → rescue refilled and +1 charged bounce.',
};

export function createHud() {
  const coarse = window.matchMedia?.('(pointer: coarse)').matches ?? false;
  const cache = new Map();
  const set = (key, fn, value) => { if (cache.get(key) !== value) { cache.set(key, value); fn(value); } };
  let noticeTimer = 0;

  function notice(text, seconds = 3.2) {
    const n = $('notice');
    n.textContent = text;
    n.classList.add('show');
    noticeTimer = seconds;
  }

  return {
    notice,
    onEvents(run, events) {
      for (const e of events) {
        if (MESSAGES[e.type]) notice(MESSAGES[e.type]);
        else if (e.type === 'pickup') notice(e.kind === 'balloon' && e.converted ? PICKUP_MESSAGES.balloonExtra : PICKUP_MESSAGES[e.kind]);
        else if (e.type === 'landed' && e.charged) notice('Charged spring! Follow that extra lift.', 2);
        else if (e.type === 'landed' && e.bedType === 'power' && !e.perfect) notice('Spring loaded. A little extra sky.', 2);
        else if (e.type === 'zone') notice(`Now entering ${e.name.toLowerCase().replace(/\b\w/g, (c) => c.toUpperCase())}.`);
      }
    },
    update(run, dt, best) {
      if (noticeTimer > 0) {
        noticeTimer -= dt;
        if (noticeTimer <= 0) $('notice').classList.remove('show');
      }
      set('alt', (v) => { $('height').innerHTML = `${v}<small>m</small>`; }, altitudeMeters(run));
      set('peak', (v) => { $('peak').textContent = `PEAK ${v} m`; }, score(run));
      set('best', (v) => { $('best').innerHTML = `${v}<small>m</small>`; }, best);
      set('combo', (v) => {
        const el = $('combo');
        el.hidden = v < 1;
        el.textContent = v > 1 ? `PERFECT ×${v}` : 'PERFECT';
        el.style.animation = 'none'; void el.offsetWidth; el.style.animation = '';
      }, run.status === 'ready' ? 0 : run.combo);
      set('rescue', (v) => {
        $('rescue').classList.toggle('ready', v);
        $('rescuelabel').textContent = v ? 'BOOST READY' : 'LAND TO RECHARGE';
      }, run.rescue);
      const slow = run.slow > 0 ? Math.ceil(run.slow) : 0;
      set('powers', (v) => { $('powers').innerHTML = v; },
        (run.charged ? `<span class="spring">↑↑ ${run.charged} charged</span>` : '') +
        (run.dash ? `<span class="dash">➜ Dash${coarse ? ' ready' : ' · Shift'}</span>` : '') +
        (slow ? `<span class="bubble">◷ Slow ${slow}s</span>` : '') +
        (run.balloon ? `<span class="balloon">♧ Balloon${run.balloon > 1 ? ' ×' + run.balloon : ''}</span>` : ''));
      set('dash', (v) => { $('touchdash').disabled = !v; }, run.dash > 0 && run.status === 'playing');
      const fall = run.status === 'ready' ? 0 : fallDepth(run);
      set('fall', (v) => {
        const pips = $('fallpips');
        [...pips.children].forEach((p, i) => p.classList.toggle('on', i < v));
        pips.classList.toggle('warn', v >= 3);
      }, fall);
      set('zone', (v) => { $('zone').textContent = v; }, zoneName(run.topLevel, run.cfg));
      set('pause', (v) => { $('pause').textContent = v ? '▶' : 'Ⅱ'; $('pause').setAttribute('aria-label', v ? 'Resume' : 'Pause'); }, run.status === 'paused');
    },
  };
}
