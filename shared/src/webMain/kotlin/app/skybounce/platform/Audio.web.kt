@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

// Web Audio, kept entirely on the JavaScript side: the page fetches and decodes each file itself, so
// no sample data crosses from Kotlin. Browsers only let sound out after the player has touched the
// page, but they allow everything short of that: so the audio context is made as soon as the first
// file is asked for and every file is decoded as it arrives, and the first touch, click or key press
// only has to start it. (It used to be made on the first touch, with all forty files decoded then:
// the first seconds of play were silent.) What counts as "the player touched the page" differs
// between browsers and between a mouse and a finger, so every kind of press and release is listened for.
//
// On an iPhone, in Chrome as in Safari, the silent switch mutes Web Audio but not a video or a song: the page
// has to say that its sound is meant to be heard (WebKit bug 237322; iOS 16.4 and later). Doing so also
// pauses whatever else the phone is playing, so it is only said when the game has something to play:
// with its music and effects both turned off, the player's own music is left alone.
private fun audioInit() {
    js(
        """(function () {
  if (window.__skyAudio) return;
  var AC = window.AudioContext || window.webkitAudioContext;
  var A = { ctx: null, raw: {}, bufs: {}, want: '', vol: 0, cur: '', src: null, gain: null, held: false };
  function aloud(on) {
    var s = navigator.audioSession, type = on ? 'playback' : 'auto';
    if (s && s.type !== type) { try { s.type = type; } catch (e) {} }
  }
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
  function make() {
    if (A.ctx || !AC) return;
    try { A.ctx = new AC(); } catch (e) { return; }
    for (var k in A.raw) decode(k);
  }
  function unlock() {
    if (!AC || A.held || document.hidden) return;
    make();
    var c = A.ctx;
    if (!c) return;
    if (A.want) aloud(true);
    if (c.state !== 'running') { try { c.resume().then(sync, function () {}); } catch (e) {} } else sync();
  }
  A.load = function (name, url) {
    if (!AC) return;
    // The address Compose gives is the page's own address with the resource's path stuck on the end,
    // which is wrong whenever the page's address ends in a file name (".../index.html./composeResources/...",
    // as on itch.io, where every sound then failed to load). Take the resource's path and let the
    // browser work it out against the page.
    var at = url.indexOf('composeResources/');
    if (at >= 0) { try { url = new URL(url.slice(at), document.baseURI).href; } catch (e) {} }
    make();
    fetch(url).then(function (r) { if (!r.ok) throw new Error(name + ' ' + r.status); return r.arrayBuffer(); })
      .then(function (d) { A.raw[name] = d; decode(name); })
      .catch(function (e) { if (window.console) console.warn('Sky Bounce: sound not loaded: ' + (e && e.message ? e.message : name)); });
  };
  A.play = function (name, vol) {
    var c = A.ctx, b = A.bufs[name];
    if (!c || !b || c.state !== 'running') return;
    aloud(true);
    var s = c.createBufferSource(); s.buffer = b;
    var g = c.createGain(); g.gain.value = vol;
    s.connect(g); g.connect(c.destination); s.start();
  };
  A.music = function (name, vol) { A.want = name; A.vol = vol; if (A.ctx && A.ctx.state === 'running') aloud(!!name); sync(); };
  A.hold = function (on) {
    A.held = on;
    var c = A.ctx;
    if (!c) return;
    if (on || document.hidden) c.suspend(); else c.resume().then(sync, function () {});
  };
  ['pointerdown', 'pointerup', 'mousedown', 'mouseup', 'click', 'touchstart', 'touchend', 'keydown', 'keyup'].forEach(function (e) { window.addEventListener(e, unlock, true); });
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
