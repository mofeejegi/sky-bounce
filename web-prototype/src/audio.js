// Small Web Audio synth driven by gameplay events. Off until the player enables it.

export function createAudio() {
  let ac = null;
  let enabled = false;
  let noise = null;

  function ctx() {
    if (!ac) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      ac = new AC();
      noise = ac.createBuffer(1, ac.sampleRate * 0.4, ac.sampleRate);
      const data = noise.getChannelData(0);
      for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
    }
    if (ac.state === 'suspended') ac.resume();
    return ac;
  }

  function tone(freq, { at = 0, dur = 0.22, type = 'sine', gain = 0.06, slide = 0.6 } = {}) {
    const a = ctx(); if (!a) return;
    const t = a.currentTime + at;
    const o = a.createOscillator(), g = a.createGain();
    o.type = type;
    o.frequency.setValueAtTime(freq, t);
    o.frequency.exponentialRampToValueAtTime(Math.max(40, freq * slide), t + dur);
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(gain, t + 0.012);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g).connect(a.destination);
    o.start(t); o.stop(t + dur + 0.02);
  }

  function whoosh(dur = 0.3, from = 1800, to = 400, gain = 0.05) {
    const a = ctx(); if (!a) return;
    const t = a.currentTime;
    const src = a.createBufferSource(); src.buffer = noise;
    const f = a.createBiquadFilter(); f.type = 'bandpass'; f.Q.value = 1.4;
    f.frequency.setValueAtTime(from, t); f.frequency.exponentialRampToValueAtTime(to, t + dur);
    const g = a.createGain(); g.gain.setValueAtTime(gain, t); g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    src.connect(f).connect(g).connect(a.destination);
    src.start(t); src.stop(t + dur);
  }

  return {
    get enabled() { return enabled; },
    setEnabled(v) { enabled = v; if (v) tone(520, { dur: 0.15 }); },
    onEvents(events) {
      if (!enabled) return;
      for (const e of events) {
        switch (e.type) {
          case 'landed': {
            const base = e.charged ? 330 : e.bedType === 'power' ? 300 : 260;
            tone(base * (1 + Math.min(e.combo, 5) * 0.06), { type: 'triangle', dur: 0.2, gain: 0.07, slide: 1.9 });
            if (e.perfect) [0, 4, 7].forEach((st, k) => tone(660 * 2 ** ((st + Math.min(e.combo, 5)) / 12), { at: 0.04 + k * 0.05, dur: 0.18, gain: 0.035, slide: 1 }));
            break;
          }
          case 'pickup': [0, 4, 7, 12].forEach((st, k) => tone(720 * 2 ** (st / 12), { at: k * 0.045, dur: 0.16, gain: 0.04, slide: 1 })); break;
          case 'rescue': whoosh(0.35, 500, 2400, 0.06); tone(380, { dur: 0.25, slide: 1.6 }); break;
          case 'dash': whoosh(0.28, 2600, 500, 0.07); break;
          case 'balloonSaved': tone(500, { dur: 0.5, slide: 2.2, type: 'triangle', gain: 0.07 }); break;
          case 'zone': [0, 7, 12].forEach((st, k) => tone(440 * 2 ** (st / 12), { at: k * 0.12, dur: 0.4, gain: 0.04, slide: 1 })); break;
          case 'runEnded': tone(300, { dur: 0.7, slide: 0.35, type: 'triangle', gain: 0.06 }); break;
          default:
        }
      }
    },
  };
}
