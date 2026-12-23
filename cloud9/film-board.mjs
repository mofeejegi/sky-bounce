// Photographs the crowd's leaderboard for the film of the Dash (desktopApp's DashFilm.kt runs this).
//   node --experimental-websocket cloud9/film-board.mjs <messages.json> <folder>
// It opens the built web page board.html in a Chrome of its own, tells it over the page's own channel what the game
// said, at the second it said it, and saves what the page shows as <folder>/<milliseconds>.jpg.
import http from "node:http";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";

const [messages, folder] = process.argv.slice(2);
const site = path.join(path.dirname(fileURLToPath(import.meta.url)), "../webApp/build/dist/composeWebCompatibility/productionExecutable");
if (!fs.existsSync(path.join(site, "board.html"))) throw new Error("build the web version first: ./gradlew :webApp:composeCompatibilityBrowserDistribution");
const said = JSON.parse(fs.readFileSync(messages, "utf8"));
const CHROME = process.env.CHROME || "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome";
const TYPES = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".webp": "image/webp", ".ttf": "font/ttf" };
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

const server = http.createServer((ask, answer) => {
  const file = path.join(site, decodeURIComponent(new URL(ask.url, "http://x").pathname));
  if (!file.startsWith(site) || !fs.existsSync(file) || !fs.statSync(file).isFile()) return answer.writeHead(404).end();
  answer.writeHead(200, { "Content-Type": TYPES[path.extname(file)] || "application/octet-stream" }).end(fs.readFileSync(file));
});
await new Promise((ready) => server.listen(0, "127.0.0.1", ready));
const address = `http://127.0.0.1:${server.address().port}/board.html`;

const profile = fs.mkdtempSync(path.join(os.tmpdir(), "sky-bounce-film-"));
const chrome = spawn(CHROME, ["--headless=new", "--remote-debugging-port=0", `--user-data-dir=${profile}`, "--no-first-run", "--mute-audio", "--hide-scrollbars", "--window-size=1920,1080", "about:blank"], { stdio: "ignore" });
let code = 1;
try {
  const note = path.join(profile, "DevToolsActivePort");
  for (let i = 0; i < 100 && !fs.existsSync(note); i++) await sleep(100);
  const port = fs.readFileSync(note, "utf8").split("\n")[0];
  const tab = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: "PUT" })).json();
  const line = new WebSocket(tab.webSocketDebuggerUrl);
  await new Promise((open) => (line.onopen = open));
  const waiting = new Map();
  let id = 0;
  line.onmessage = (m) => { const d = JSON.parse(m.data); waiting.get(d.id)?.(d); waiting.delete(d.id); };
  const send = (method, params = {}) => new Promise((done, fail) => {
    const n = ++id;
    waiting.set(n, (d) => (d.error ? fail(new Error(`${method}: ${d.error.message}`)) : done(d.result)));
    setTimeout(() => waiting.delete(n) && fail(new Error(`${method} was not answered`)), 10000);
    line.send(JSON.stringify({ id: n, method, params }));
  });
  const run = (expression) => send("Runtime.evaluate", { expression, awaitPromise: true });
  await send("Emulation.setDeviceMetricsOverride", { width: 1280, height: 720, deviceScaleFactor: 1.5, mobile: false });
  await send("Page.navigate", { url: address });
  await sleep(1500);
  // (as it is once nobody has touched it for a while, without the row that says how to set it up)
  await run(`document.body.classList.add("still"); window.game = new BroadcastChannel("sky-bounce-board"); game.postMessage(${JSON.stringify(JSON.stringify(said[0].say))}); document.fonts.ready`);
  await sleep(2000);

  fs.mkdirSync(folder, { recursive: true });
  for (const old of fs.readdirSync(folder)) if (/^\d+\.jpg$/.test(old)) fs.rmSync(path.join(folder, old));
  const began = Date.now(), seconds = said.at(-1).at + 1;
  let next = 0, taken = 0;
  while ((Date.now() - began) / 1000 < seconds) {
    const at = Date.now() - began;
    while (next < said.length && said[next].at * 1000 <= at) await run(`game.postMessage(${JSON.stringify(JSON.stringify(said[next++].say))})`);
    const shot = await send("Page.captureScreenshot", { format: "jpeg", quality: 92 });
    fs.writeFileSync(path.join(folder, `${String(at).padStart(6, "0")}.jpg`), Buffer.from(shot.data, "base64"));
    taken++;
  }
  console.log(`leaderboard: ${taken} pictures over ${seconds.toFixed(1)} s, ${next} of ${said.length} messages told`);
  code = taken > 30 && next === said.length ? 0 : 1;
} finally {
  chrome.kill();
  server.close();
  await sleep(500);
  fs.rmSync(profile, { recursive: true, force: true, maxRetries: 5 });
}
process.exit(code);
