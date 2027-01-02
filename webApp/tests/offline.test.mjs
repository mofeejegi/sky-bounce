// Playing with no network (webApp/src/webMain/resources/sw.js), tried on the finished site in a real Chrome, with a
// server that can be switched off, fall silent, or go over to another build. Build the site first:
//
//   ./gradlew :webApp:composeCompatibilityBrowserDistribution
//   node --test webApp/tests/
//
// SITE=<folder> tries another copy of the site, CHROME=<path> another Chrome, and SHOTS=<folder> keeps a picture of
// what the game showed with no network.
import test, { after, before } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';

const PROJECT = path.resolve(import.meta.dirname, '../..');
const SITE = path.resolve(process.env.SITE || path.join(PROJECT, 'webApp/build/dist/composeWebCompatibility/productionExecutable'));
const CHROME = process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const RESOURCES = 'shared/src/commonMain/composeResources';

if (!fs.existsSync(path.join(SITE, 'sw.js'))) throw new Error(`no finished site in ${SITE}: build it first (see the top of this file)`);

const read = (file) => fs.readFileSync(path.join(SITE, file));
const sum = (bytes) => createHash('sha256').update(bytes).digest('hex');
const wait = (ms) => new Promise((done) => setTimeout(done, ms));
const walk = (dir) => fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) => (e.isDirectory() ? walk(path.join(dir, e.name)) : [path.join(dir, e.name)]));
const nameOf = (address) => address.split('?')[0];

/** The list that the last step of the web build wrote into sw.js: address, the start of its SHA-256, and "wasm" or "js". */
const FILES = JSON.parse(/const FILES = (\[[\s\S]*?\n\]);/.exec(read('sw.js').toString())[1]);

// ---------------------------------------------------------------- the list

test('the list has every file once, each with its own contents', () => {
  assert.equal(new Set(FILES.map(([a]) => nameOf(a))).size, FILES.length);
  for (const [address, start] of FILES) {
    const file = nameOf(address);
    assert.ok(start.length >= 16, address);
    // (index.html is told the versions of the others, and nothing after that)
    assert.ok(sum(read(file)).startsWith(start), `${file} is not the file that was listed`);
  }
});

test('every picture, sound and typeface of the game is on the list', () => {
  const listed = new Set(FILES.map(([a]) => path.basename(nameOf(a))));
  const sources = walk(path.join(PROJECT, RESOURCES)).map((f) => path.basename(f)).filter((f) => /\.(webp|wav|ttf)$/.test(f));
  assert.ok(sources.length > 300);
  assert.deepEqual(sources.filter((f) => !listed.has(f)), [], 'missing: is the site older than the pictures?');
  // the newest part of the game, by name
  for (const f of ['gale_front.webp', 'sail_full.webp', 'sail_torn_stripe.webp', 'gust.wav', 'sail_full.wav']) assert.ok(listed.has(f), f);
});

test('both builds of the game are on the list, and the pages name files of this build only', () => {
  for (const [file, kind] of [['originWasmWebApp.js', 'wasm'], ['originJsWebApp.js', 'js']]) assert.ok(FILES.some(([a, , only]) => nameOf(a) === file && only === kind), file);
  const addresses = new Set(FILES.map(([a]) => a));
  for (const page of ['index.html', 'board.html', 'webApp.js']) {
    for (const [, named] of read(page).toString().matchAll(/"([\w./-]+\?v=[0-9a-f]+)"/g)) assert.ok(addresses.has(named), `${page} names ${named}`);
  }
});

// ---------------------------------------------------------------- the site, as Firebase Hosting serves it

const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css', '.wasm': 'application/wasm', '.webp': 'image/webp', '.wav': 'audio/wav', '.ttf': 'font/ttf' };
const site = {
  port: 0, server: null, asked: [],
  /** Files that differ from the ones on disk: another build. A null is one that is not there. */
  other: new Map(),
  /** Takes every question and answers none, as a stand's overloaded Wi-Fi does. */
  silent: false,
  async on() {
    this.server = http.createServer((ask, answer) => {
      const file = decodeURIComponent(new URL(ask.url, 'http://x').pathname).slice(1) || 'index.html';
      this.asked.push(file);
      if (this.silent) return;
      const there = this.other.has(file) ? this.other.get(file) !== null : fs.existsSync(path.join(SITE, file));
      const name = there ? file : 'index.html'; // (firebase.json: anything unknown is answered with the page)
      const keep = name.startsWith('composeResources/') || /^[0-9a-f]{20}\.wasm$/.test(name);
      answer.writeHead(200, { 'Content-Type': TYPES[path.extname(name)] || 'application/octet-stream', 'Cache-Control': keep ? 'public, max-age=31536000, immutable' : 'no-cache' });
      answer.end(this.other.get(name) ?? read(name));
    });
    await new Promise((done, fail) => { this.server.once('error', fail); this.server.listen(this.port, '127.0.0.1', done); });
    this.port = this.server.address().port;
  },
  async off() {
    const closed = new Promise((done) => this.server.close(done));
    this.server.closeAllConnections();
    await closed;
  },
};

// ---------------------------------------------------------------- Chrome, over its debugging pipe

const chrome = {
  process: null, profile: '', calls: new Map(), next: 1, listeners: new Set(),
  open() {
    this.profile = fs.mkdtempSync(path.join(os.tmpdir(), 'sky-offline-'));
    this.process = spawn(CHROME, ['--headless=new', '--remote-debugging-pipe', `--user-data-dir=${this.profile}`, '--no-first-run', '--no-default-browser-check',
      '--mute-audio', '--autoplay-policy=no-user-gesture-required', '--enable-unsafe-swiftshader', '--window-size=420,860', 'about:blank'], { stdio: ['ignore', 'ignore', 'ignore', 'pipe', 'pipe'] });
    let text = '';
    this.process.stdio[4].on('data', (d) => {
      text += d;
      for (let end; (end = text.indexOf('\0')) >= 0; text = text.slice(end + 1)) {
        const said = JSON.parse(text.slice(0, end));
        if (!said.id) { for (const hear of this.listeners) hear(said); continue; }
        const { done, fail } = this.calls.get(said.id); this.calls.delete(said.id);
        if (said.error) fail(new Error(said.error.message)); else done(said.result);
      }
    });
  },
  send(method, params = {}, sessionId) {
    return new Promise((done, fail) => {
      const id = this.next++;
      this.calls.set(id, { done, fail });
      this.process.stdio[3].write(JSON.stringify({ id, method, params, sessionId }) + '\0');
    });
  },
  async close() {
    const gone = new Promise((done) => this.process.once('exit', done));
    this.process.kill();
    await gone;
    fs.rmSync(this.profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
  },
};

/** A window of the game. It notes what it loads, whether that came from the kept copy, and which sounds are played. */
class Page {
  static async open() {
    const page = new Page();
    const { targetId } = await chrome.send('Target.createTarget', { url: 'about:blank', newWindow: true }); // (a tab behind another one stands still)
    page.target = targetId;
    page.session = (await chrome.send('Target.attachToTarget', { targetId, flatten: true })).sessionId;
    page.files = new Map(); page.failed = []; const names = new Map();
    // (the workers that fetch and unpack the pictures, Aside.web.kt, each have a session of their own)
    const sessions = new Set([page.session]);
    page.hear = ({ method, params, sessionId }) => {
      if (!sessions.has(sessionId)) return;
      if (method === 'Target.attachedToTarget') {
        const ours = params.targetInfo.type === 'worker'; // (and not the one that keeps the game, whose own requests may fail)
        if (ours) sessions.add(params.sessionId);
        for (const call of ours ? ['Network.enable', 'Runtime.runIfWaitingForDebugger'] : ['Runtime.runIfWaitingForDebugger']) chrome.send(call, {}, params.sessionId).catch(() => {});
      }
      if (method === 'Network.requestWillBeSent') { names.set(params.requestId, params.request.url); page.last = Date.now(); }
      if (method === 'Network.responseReceived' && params.response.url.startsWith('http')) page.files.set(params.response.url, { kept: params.response.fromServiceWorker, status: params.response.status });
      if (method === 'Network.loadingFailed' && !params.canceled && !names.get(params.requestId)?.endsWith('/favicon.ico')) page.failed.push(names.get(params.requestId));
    };
    chrome.listeners.add(page.hear);
    for (const part of ['Page', 'Network', 'Runtime']) await page.send(`${part}.enable`);
    await page.send('Target.setAutoAttach', { autoAttach: true, waitForDebuggerOnStart: true, flatten: true });
    await page.send('Page.addScriptToEvaluateOnNewDocument', { source: `
      window.__sounds = []; window.__dash = null;
      const start = AudioBufferSourceNode.prototype.start;
      AudioBufferSourceNode.prototype.start = function () { if (this.buffer) __sounds.push(this.buffer.duration); return start.apply(this, arguments); };
      new BroadcastChannel('sky-bounce-board').onmessage = (e) => { if (e.data !== 'hello') __dash = JSON.parse(e.data); };` });
    return page;
  }
  send(method, params) { return chrome.send(method, params, this.session); }
  async run(expression) {
    const { result, exceptionDetails } = await this.send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
    if (exceptionDetails) throw new Error(exceptionDetails.exception?.description || exceptionDetails.text);
    return result.value;
  }
  async until(what, expression, seconds) {
    for (const end = Date.now() + seconds * 1000; Date.now() < end; await wait(100)) if (await this.run(expression).catch(() => false)) return;
    assert.fail(`${what}: not within ${seconds} s (offline play: ${await this.run('window.__skyOffline').catch(() => '?')}, failed: ${this.failed.slice(0, 5)})`);
  }
  /** Goes to [address] and waits for the page itself, not yet for the game. */
  async go(address) {
    this.files.clear(); this.failed.length = 0;
    const { errorText } = await this.send('Page.navigate', { url: `http://127.0.0.1:${site.port}/${address}` });
    assert.equal(errorText, undefined, address);
  }
  /** Waits until the game has drawn its first screen: the page's loading screen is gone, and the pictures have been asked for. */
  async gameIsUp() {
    await this.until('the page gives way to the game', "!!window.__skyArt && !document.querySelector('.boot')", 60);
    for (const end = Date.now() + 60_000; this.files.size < 250 || Date.now() - this.last < 1000; await wait(100)) assert.ok(Date.now() < end, `the game asked for ${this.files.size} files only`);
    assert.equal(await this.run('!!window.__skyEngine && !!window.__skyAside && !window.__skyAside.over'), true, 'the pictures were not unpacked beside the game');
  }
  isKept() { return this.until('the game is kept', "window.__skyOffline === 'ready'", 90); }
  /**
   * Presses Enter until [reached]: it is PLAY on a menu, the boost in a run, and another go once that is over.
   * (One click on the open sky gives the game the keyboard. In a run a click steers, so there is only the one.)
   */
  async play(what, reached, seconds) {
    for (const type of ['mousePressed', 'mouseReleased']) await this.send('Input.dispatchMouseEvent', { type, x: 6, y: 200, button: 'left', clickCount: 1 });
    await wait(500);
    for (const end = Date.now() + seconds * 1000; !(await this.run(reached)); await wait(1000)) {
      assert.ok(Date.now() < end, `${what}: not within ${seconds} s of play (sounds: ${await this.run('__sounds.slice(-20).join()')})`);
      for (const type of ['keyDown', 'keyUp']) await this.send('Input.dispatchKeyEvent', { type, key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, ...(type === 'keyDown' ? { text: '\r' } : {}) });
    }
  }
  async picture(name) {
    if (!process.env.SHOTS) return;
    fs.mkdirSync(process.env.SHOTS, { recursive: true });
    fs.writeFileSync(path.join(process.env.SHOTS, `${name}.png`), Buffer.from((await this.send('Page.captureScreenshot')).data, 'base64'));
  }
  /** Every file the page loaded came from the kept copy, and none is missing. */
  allKept() {
    assert.deepEqual(this.failed, []);
    const files = [...this.files].filter(([url]) => url.startsWith('http://127.0.0.1') && !url.endsWith('/favicon.ico')); // (the browser asks for that one by itself)
    assert.ok(files.length > 5, `${files.length} files`);
    assert.deepEqual(files.filter(([, f]) => !f.kept || f.status !== 200).map(([url]) => url), []);
    return files.map(([url]) => path.basename(new URL(url).pathname));
  }
  async close() { chrome.listeners.delete(this.hear); await chrome.send('Target.closeTarget', { targetId: this.target }); }
}

/** What the browser has kept: the builds, newest first, and how many files of each. */
const KEPT = "(async () => { const all = {}; for (const n of await caches.keys()) if (n.startsWith('sky-bounce-')) all[n] = (await (await caches.open(n)).keys()).length; return all; })()";
/** How many files a browser that runs the WebAssembly build keeps of each. */
const MANY = FILES.filter(([, , only]) => only !== 'js').length;
/** Whether the build that [nextBuild] called [name] is kept, whole, and in charge. */
const keeps = (name) => `(async () => { const kept = await ${KEPT}, reg = await navigator.serviceWorker.getRegistration();
  return kept['sky-bounce-${sum(name).slice(0, 10)}'] === ${MANY} && !reg.installing && !reg.waiting && reg.active.state === 'activated'; })()`;
/** The marks that [nextBuild] leaves on a page. */
const BUILD_OF_PAGE = "(document.querySelector('meta[name=next-build]') || { content: 'first' }).content";

/** Turns the site into a later build called [name]: another page and another style sheet, with a list of its own. */
function nextBuild(name) {
  const old = (file) => (site.other.get(file) ?? read(file)).toString();
  const address = (file, text) => `${file}?v=${sum(text).slice(0, 10)}`;
  const listed = JSON.parse(/const FILES = (\[[\s\S]*?\n\]);/.exec(old('sw.js'))[1]);
  const was = (file) => listed.find(([a]) => nameOf(a) === file);
  const css = `${old('styles.css')}\n/* ${name} */`;
  const page = old('index.html').replaceAll(`"${was('styles.css')[0]}"`, `"${address('styles.css', css)}"`)
    .replace(/<meta name="next-build"[^>]*>/, '').replace('<head>', `<head><meta name="next-build" content="${name}">`);
  assert.ok(page.includes(address('styles.css', css)) && page.includes(`content="${name}"`), 'the page could not be changed');
  let sw = old('sw.js');
  for (const [file, text] of [['styles.css', css], ['index.html', page]]) {
    sw = sw.replace(JSON.stringify(was(file)[0]) + ', ' + JSON.stringify(was(file)[1]), JSON.stringify(address(file, text)) + ', ' + JSON.stringify(sum(text).slice(0, 20)));
    site.other.set(file, text);
  }
  site.other.set('sw.js', sw.replace(/const BUILD = "[^"]*"/, `const BUILD = "${sum(name).slice(0, 10)}"`));
}

// ---------------------------------------------------------------- one browser's story, from its first visit on

before(async () => { await site.on(); chrome.open(); });
after(async () => { await chrome.close(); site.server.closeAllConnections(); site.server.close(); });

test('in a browser', { timeout: 300_000 }, async (t) => {
  let page = await Page.open();
  /** Shuts the window and opens another, with nothing left in the browser's ordinary cache: what loads now is what was kept. */
  const again = async () => { await page.close(); page = await Page.open(); await page.send('Network.clearBrowserCache'); };

  await t.test('one visit keeps the whole game', async () => {
    await page.go('');
    await page.gameIsUp();
    await page.isKept();
    assert.deepEqual(Object.values(await page.run(KEPT)), [MANY]);
  });

  // (nothing to do with the network, but it needs the same finished site in a real browser)
  await t.test('a finger held on the game is no long press of the browser, and the game gets all of it', async () => {
    await page.send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 2 });
    await page.run(`window.__touch = []; for (const k of ['pointerdown', 'touchstart', 'pointermove', 'pointerup', 'pointercancel', 'contextmenu', 'click'])
      addEventListener(k, (e) => setTimeout(() => __touch.push(k + (k === 'touchstart' && e.defaultPrevented ? ' refused' : ''))), { capture: true, passive: true }); document.activeElement.blur();`);
    const touch = (type, ...touchPoints) => page.send('Input.dispatchTouchEvent', { type, touchPoints });
    await touch('touchStart', { x: 6, y: 200 }); await wait(1500);
    await touch('touchMove', { x: 30, y: 200 }); await touch('touchEnd'); await wait(300);
    assert.deepEqual(await page.run('__touch'), ['pointerdown', 'touchstart refused', 'pointermove', 'pointerup']);
    assert.equal(await page.run('document.activeElement.shadowRoot?.activeElement?.tagName'), 'CANVAS', 'the keyboard does not reach the game after a touch');
    await page.send('Emulation.setTouchEmulationEnabled', { enabled: false });
  });

  await t.test('with no network the game opens, and the Gale blows', async () => {
    await site.off(); await again();
    await page.go('?try=gale');
    await page.gameIsUp();
    const gust = read(FILES.map(([a]) => nameOf(a)).find((f) => f.endsWith('/gust.wav')));
    const seconds = (gust.length - 44) / gust.readUInt32LE(28);
    // PLAY starts just under a gale. A gust is heard as it reaches her, a few seconds after she gets there.
    await page.play('a gust', `__sounds.some((s) => Math.abs(s - ${seconds}) < 0.01)`, 60);
    await page.picture('gale');
    const files = page.allKept();
    for (const f of ['gale_front.webp', 'sail_full.webp', 'sail_slack.webp', 'gust.wav']) assert.ok(files.includes(f), `${f} was not loaded`);
  });

  await t.test('with no network a turn of the Dash is played, and the leaderboard follows it', async () => {
    await again();
    await page.go('?cloud9');
    await page.gameIsUp();
    const board = await Page.open();
    await board.go('board.html');
    await page.play('a turn', "!!__dash && __dash.phase !== 'idle'", 30);
    for (const [who, window] of [['the game', page], ['the leaderboard', board]]) await window.until(`${who} tells of a turn`, "__dash && __dash.phase === 'play' && __dash.heights[0] > 0", 20);
    await page.picture('dash'); await board.picture('board');
    page.allKept(); assert.deepEqual(board.failed, []);
    await board.close();
  });

  await t.test('a network that never answers holds the game up for four seconds and no longer', async () => {
    site.silent = true; await site.on(); await again();
    const from = Date.now();
    await page.go('');
    const took = Date.now() - from;
    assert.ok(took > 3500 && took < 7000, `${took} ms`);
    await page.gameIsUp();
    site.silent = false;
  });

  await t.test('a new build shows on the next load, and is kept in its turn', async () => {
    await site.off(); await site.on(); await again();
    nextBuild('second');
    await page.go('');
    assert.equal(await page.run(BUILD_OF_PAGE), 'second');
    await page.gameIsUp();
    await page.until('the second build is kept', keeps('second'), 60);
    await site.off(); await again();
    await page.go('');
    assert.equal(await page.run(BUILD_OF_PAGE), 'second');
    await page.gameIsUp(); page.allKept();
  });

  await t.test('a build that is only half there is not kept, and the one before it still plays', async () => {
    nextBuild('third');
    const css = site.other.get('styles.css');
    site.other.set('styles.css', null); // (the new page is there before one of its files)
    await site.on(); await again();
    await page.go('');
    await page.until('the third build is turned down', "/some files did not arrive|not this build/.test(__skyOffline)", 60);
    await site.off(); await again();
    await page.go('');
    assert.equal(await page.run(BUILD_OF_PAGE), 'second');
    await page.gameIsUp(); page.allKept();
    // once it is all there, it is kept
    site.other.set('styles.css', css); await site.on(); await again();
    await page.go('');
    await page.gameIsUp();
    await page.until('the third build is kept', keeps('third'), 60);
    await site.off(); await again();
    await page.go('');
    assert.equal(await page.run(BUILD_OF_PAGE), 'third');
  });

  await t.test('the JavaScript build plays with no network too, once it has been used', async () => {
    await site.on(); await again();
    await page.go('?js'); await page.gameIsUp(); await wait(1500);
    await site.off(); await again();
    await page.go('?js'); await page.gameIsUp();
    assert.ok(page.allKept().includes('originJsWebApp.js'));
  });
  await page.close();
});
