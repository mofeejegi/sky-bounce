@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

// The game runs on one thread in a browser, so unpacking a picture there holds up everything else: the big painting of the
// next sky stopped a run for a twentieth of a second on a fast computer, and a fifth of one on a slow phone, and the three
// hundred pictures of the opening were half the wait for it. So workers do it, each on a thread of its own: they fetch the
// file, have the browser unpack it, make the smaller copies (see Shrink) and hand the pixels over, and all that is left to
// do here is to copy them into the drawing engine's memory (`__skyEngine`, which index.html finds).
//
// Reading pixels back from a canvas is something a browser may not allow, or may blur on purpose so that a page cannot
// tell one visitor from another. Each worker first tries it on a pattern it knows; unless that comes back exactly, or if
// anything else is missing, every picture is unpacked the plain way, as before.
private fun asideInit() {
    js(
        """(function () {
  if (window.__skyAside) return;
  var A = { got: {}, over: false }, waiting = {}, open = 0, last = 0, crew = [], rest = 0;
  window.__skyAside = A;
  var work = function () {
    var sheet = null, brush = null, spare = null, able = false;
    function onto(w, h) {
      if (!sheet) { sheet = new OffscreenCanvas(w, h); brush = sheet.getContext('2d', { willReadFrequently: true }); }
      if (sheet.width < w || sheet.height < h) { sheet.width = Math.max(w, sheet.width); sheet.height = Math.max(h, sheet.height); }
      brush.clearRect(0, 0, w, h);
    }
    // half as wide and half as high, each pixel the average of the four it takes the place of (an odd size is a little less than halved)
    function halve(d, at, w, h, to) {
      var W = (w + 1) >> 1, H = (h + 1) >> 1, x, y, c;
      if (!(w & 1) && !(h & 1)) {
        for (y = 0; y < H; y++) {
          var p = at + y * 2 * w * 4, q = p + w * 4;
          for (x = 0; x < W; x++, p += 8, q += 8, to += 4) for (c = 0; c < 4; c++) d[to + c] = (d[p + c] + d[p + 4 + c] + d[q + c] + d[q + 4 + c] + 2) >> 2;
        }
        return;
      }
      for (y = 0; y < H; y++) {
        var sy = Math.max(0, (y + 0.5) * h / H - 0.5), y0 = Math.floor(sy), y1 = Math.min(h - 1, y0 + 1), fy = sy - y0;
        for (x = 0; x < W; x++, to += 4) {
          var sx = Math.max(0, (x + 0.5) * w / W - 0.5), x0 = Math.floor(sx), x1 = Math.min(w - 1, x0 + 1), fx = sx - x0;
          var a = at + (y0 * w + x0) * 4, b = at + (y0 * w + x1) * 4, e = at + (y1 * w + x0) * 4, f = at + (y1 * w + x1) * 4;
          for (c = 0; c < 4; c++) d[to + c] = (d[a + c] * (1 - fx) + d[b + c] * fx) * (1 - fy) + (d[e + c] * (1 - fx) + d[f + c] * fx) * fy + 0.5;
        }
      }
    }
    function unpack(picture, id, least, most) {
      var w = picture.width, h = picture.height, sizes = [w, h], all = w * h;
      for (var a = w, b = h; w <= most && a >= least * 2 && b >= 4;) { a = (a + 1) >> 1; b = (b + 1) >> 1; sizes.push(a, b); all += a * b; }
      onto(w, h);
      brush.drawImage(picture, 0, 0);
      picture.close();
      var from = new Uint32Array(brush.getImageData(0, 0, w, h).data.buffer);
      var out = spare && spare.byteLength >= all * 4 ? spare : new ArrayBuffer(all * 4); spare = null;
      var to = new Uint32Array(out), solid = true;
      // a canvas gives its colours as they are, the drawing engine wants them times how solid they are
      for (var i = 0, n = w * h; i < n; i++) {
        var p = from[i], s = p >>> 24;
        if (s !== 255) {
          solid = false;
          if (s === 0) p = 0;
          else {
            var r = (p & 255) * s + 128, g = (p >> 8 & 255) * s + 128, l = (p >> 16 & 255) * s + 128;
            p = (s << 24 | (l + (l >> 8) >> 8) << 16 | (g + (g >> 8) >> 8) << 8 | (r + (r >> 8) >> 8)) >>> 0;
          }
        }
        to[i] = p;
      }
      var bytes = new Uint8Array(out), at = 0;
      for (var k = 0; k + 2 < sizes.length; k += 2) { var next = at + sizes[k] * sizes[k + 1] * 4; halve(bytes, at, sizes[k], sizes[k + 1], next); at = next; }
      postMessage({ id: id, sizes: sizes, solid: solid, out: out }, [out]);
    }
    try {
      onto(64, 64);
      var known = new ImageData(64, 64), v = 7;
      for (var i = 0; i < known.data.length; i++) { v = (v * 73 + 41) % 251; known.data[i] = i % 4 === 3 ? 255 : v; }
      brush.putImageData(known, 0, 0);
      var back = brush.getImageData(0, 0, 64, 64).data;
      able = typeof createImageBitmap === 'function' && new Uint8Array(new Uint32Array([1]).buffer)[0] === 1;
      for (var j = 0; able && j < back.length; j++) if (back[j] !== known.data[j]) able = false;
    } catch (e) { able = false; }
    postMessage({ able: able });
    onmessage = function (e) {
      var m = e.data;
      if (m.spare) { if (!spare || spare.byteLength < m.spare.byteLength) spare = m.spare; return; }
      if (!able) return postMessage({ id: m.id });
      fetch(m.address).then(function (r) { if (!r.ok) throw new Error('' + r.status); return r.blob(); })
        .then(function (file) { return createImageBitmap(file, { premultiplyAlpha: 'premultiply', colorSpaceConversion: 'none' }); })
        .then(function (picture) { unpack(picture, m.id, m.least, m.most); })
        .catch(function () { postMessage({ id: m.id }); });
    };
  };
  function giveUp() {
    if (A.over) return;
    A.over = true;
    crew.forEach(function (w) { w.terminate(); }); crew = [];
    for (var id in waiting) { var done = waiting[id]; delete waiting[id]; done(-1); }
  }
  function hire() {
    var w = new Worker(A.url), patience = setTimeout(giveUp, 8000);
    w.busy = 0;
    w.onerror = giveUp;
    w.onmessage = function (e) {
      var m = e.data;
      if (m.able !== undefined) { clearTimeout(patience); if (!m.able) giveUp(); return; }
      w.busy--;
      var done = waiting[m.id]; delete waiting[m.id];
      if (m.sizes) { m.from = w; A.got[m.id] = m; }
      // (when all is quiet they go, and give their memory back: the next sky is a minute or more away)
      clearTimeout(rest);
      rest = setTimeout(function () { while (crew.length && !crew[crew.length - 1].busy) crew.pop().terminate(); }, 6000);
      if (done) done(m.sizes ? m.id : -1); else A.drop(m.id);
    };
    crew.push(w);
  }
  A.get = function (address, least, most, done) {
    if (A.over || !window.__skyEngine) return done(-1);
    // (the address Compose gives is wrong where the page's own ends in a file name: see Audio.web.kt)
    var at = address.indexOf('composeResources/'), id = ++last;
    try { address = new URL(at >= 0 ? address.slice(at) : address, document.baseURI).href; } catch (e) { return done(-1); }
    if (!crew.length) { try { hire(); } catch (e) { giveUp(); return done(-1); } }
    waiting[id] = done;
    var w = crew[0];
    for (var i = 1; i < crew.length; i++) if (crew[i].busy < w.busy) w = crew[i];
    w.busy++;
    w.postMessage({ id: id, address: address, least: least, most: most });
  };
  A.put = function (id, level, place) {
    var m = A.got[id], at = 0;
    for (var k = 0; k < level; k++) at += m.sizes[k * 2] * m.sizes[k * 2 + 1] * 4;
    var n = m.sizes[level * 2] * m.sizes[level * 2 + 1] * 4;
    new Uint8Array(window.__skyEngine.buffer, place >>> 0, n).set(new Uint8Array(m.out, at, n));
  };
  A.drop = function (id) {
    var m = A.got[id];
    if (!m) return;
    delete A.got[id];
    if (crew.indexOf(m.from) >= 0) m.from.postMessage({ spare: m.out }, [m.out]);
  };
  try {
    A.url = URL.createObjectURL(new Blob(['(' + work + ')()'], { type: 'text/javascript' }));
    for (var n = Math.max(1, Math.min(3, (navigator.hardwareConcurrency || 2) - 1)); n > 0; n--) hire();
  } catch (e) { giveUp(); }
})()""",
    )
}

private fun asideGet(address: String, least: Int, most: Int, done: (Int) -> Unit) { js("window.__skyAside.get(address, least, most, done)") }
private fun asideSizes(id: Int): Int = js("window.__skyAside.got[id].sizes.length")
private fun asideSize(id: Int, at: Int): Int = js("window.__skyAside.got[id].sizes[at]")
private fun asideSolid(id: Int): Boolean = js("window.__skyAside.got[id].solid")
private fun asidePut(id: Int, level: Int, place: Int) { js("window.__skyAside.put(id, level, place)") }
private fun asideDrop(id: Int) { js("window.__skyAside.drop(id)") }

private var begun = false

actual suspend fun fetchedAside(address: String, least: Int, most: Int): List<ImageBitmap>? {
    if (!begun) { begun = true; asideInit() }
    val id = suspendCancellableCoroutine { wait ->
        asideGet(address, least, most) { id -> if (wait.isActive) wait.resume(id) else if (id >= 0) asideDrop(id) }
    }
    if (id < 0) return null
    try {
        val alpha = if (asideSolid(id)) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL
        return List(asideSizes(id) / 2) { level ->
            val bitmap = Bitmap()
            check(bitmap.allocPixels(ImageInfo(asideSize(id, level * 2), asideSize(id, level * 2 + 1), ColorType.RGBA_8888, alpha, ColorSpace.sRGB)))
            val pixels = checkNotNull(bitmap.peekPixels())
            asidePut(id, level, pixels.addr)
            pixels.close()
            bitmap.asComposeImageBitmap().settled()
        }
    } finally { asideDrop(id) }
}
