@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

// Web Audio, kept entirely on the JavaScript side: the page fetches and decodes each file itself, so
// no sample data crosses from Kotlin. Browsers only allow sound after the player has touched the
// page, so the audio context is created on the first tap or key press; files that have arrived by
// then are decoded at that moment, and the music starts if it was already wanted.
private fun audioInit() {
    js(
        """(function () {
  if (window.__skyAudio) return;
  var AC = window.AudioContext || window.webkitAudioContext;
  var A = { ctx: null, raw: {}, bufs: {}, want: '', vol: 0, cur: '', src: null, gain: null, held: false };
  function decode(name) {
    var c = A.ctx, d = A.raw[name];
    if (!c || !d) return;
    delete A.raw[name];
    try { c.decodeAudioData(d, function (b) { A.bufs[name] = b; sync(); }, function () {}); } catch (e) {}
  }
  function sync() {
    var c = A.ctx;
    if (!c || c.state !== 'running') return;
    if (A.cur !== A.want) {
      if (A.src) { try { A.src.stop(); } catch (e) {} A.src = null; }
      A.cur = '';
      var b = A.bufs[A.want];
      if (A.want && b) {
        A.gain = c.createGain(); A.gain.gain.value = A.vol;
        A.src = c.createBufferSource(); A.src.buffer = b; A.src.loop = true;
        A.src.connect(A.gain); A.gain.connect(c.destination); A.src.start();
        A.cur = A.want;
      }
    } else if (A.gain) { A.gain.gain.setTargetAtTime(A.vol, c.currentTime, 0.12); }
  }
  function unlock() {
    if (!AC || A.held || document.hidden) return;
    if (!A.ctx) { try { A.ctx = new AC(); } catch (e) { return; } for (var k in A.raw) decode(k); }
    if (A.ctx.state === 'suspended') A.ctx.resume().then(sync, function () {}); else sync();
  }
  A.load = function (name, url) {
    if (!AC) return;
    fetch(url).then(function (r) { return r.arrayBuffer(); }).then(function (d) { A.raw[name] = d; decode(name); }).catch(function () {});
  };
  A.play = function (name, vol) {
    var c = A.ctx, b = A.bufs[name];
    if (!c || !b || c.state !== 'running') return;
    var s = c.createBufferSource(); s.buffer = b;
    var g = c.createGain(); g.gain.value = vol;
    s.connect(g); g.connect(c.destination); s.start();
  };
  A.music = function (name, vol) { A.want = name; A.vol = vol; sync(); };
  A.hold = function (on) {
    A.held = on;
    var c = A.ctx;
    if (!c) return;
    if (on || document.hidden) c.suspend(); else c.resume().then(sync, function () {});
  };
  ['pointerdown', 'keydown', 'touchend'].forEach(function (e) { window.addEventListener(e, unlock, true); });
  document.addEventListener('visibilitychange', function () { A.hold(A.held); });
  window.__skyAudio = A;
})()""",
    )
}

private fun audioLoad(name: String, url: String) { js("window.__skyAudio.load(name, url)") }
private fun audioPlay(name: String, volume: Float) { js("window.__skyAudio.play(name, volume)") }
private fun audioMusic(name: String, volume: Float) { js("window.__skyAudio.music(name, volume)") }
private fun audioHold(on: Boolean) { js("window.__skyAudio.hold(on)") }

actual fun createAudioOut(): AudioOut = object : AudioOut {
    init { audioInit() }
    override val wantsBytes = false
    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) = audioLoad(name, uri)
    override fun play(name: String, volume: Float) = audioPlay(name, volume)
    override fun music(name: String?, volume: Float) = audioMusic(name ?: "", volume)
    override fun suspend() = audioHold(true)
    override fun resume() = audioHold(false)
}
