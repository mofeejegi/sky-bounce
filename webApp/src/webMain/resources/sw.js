// Keeps the whole game on the device after one visit, so that it opens, plays and shows its leaderboard where there
// is no network: a stand without Wi-Fi. index.html starts it once the game has loaded, and only in a finished build.
//
// A kept game must not turn into an old one, or into a mix of two. Three rules see to that:
//  - The page is asked of the network first, every time. The kept one is for when no answer comes, so a new version
//    of the game shows on the next load, as it did before anything was kept.
//  - Every other file has an address that changes with its contents. A page can only name the files of its own build,
//    so whatever is found under an address is the right file, whichever build kept it.
//  - A file is checked against this build's list before it is kept, and the kept copy is used only when every file on
//    the list is there. A visit that lands in the middle of a deploy keeps nothing and tries again later.
//
// webApp/build.gradle.kts fills in the list: address, the start of the file's SHA-256, and, for a file that only one
// of the two builds of the game needs, which one.
"use strict";

const FILES = [/* the build's files */];
const BUILD = "";

const PREFIX = "sky-bounce-";
const HERE = PREFIX + BUILD;
/** How long the network may take to answer with the page before the kept one is shown (ms). */
const PATIENCE = 4000;
/** Files asked for side by side. Few, because somebody is already playing. */
const WORKERS = 6;

// the same check as webApp.js makes, to keep the build of the game that this browser runs and not the other
const CHECK = [0, 97, 115, 109, 1, 0, 0, 0, 1, 8, 2, 95, 1, 120, 0, 96, 0, 0, 3, 3, 2, 1, 1, 10, 14, 2, 6, 0, 6, 64, 25, 11, 11, 5, 0, 208, 112, 26, 11, 0, 45, 4, 110, 97, 109, 101, 1, 15, 2, 0, 5, 102, 117, 110, 99, 48, 1, 5, 102, 117, 110, 99, 49, 4, 8, 1, 0, 5, 116, 121, 112, 101, 48, 10, 11, 1, 0, 1, 0, 6, 102, 105, 101, 108, 100, 48];
const RUNS = (() => { try { return WebAssembly.validate(new Uint8Array(CHECK)) ? "wasm" : "js"; } catch (e) { return "js"; } })();

const address = (file) => new URL(file, self.registration.scope).href;
const listed = (url) => FILES.find((f) => address(f[0]) === url);
/** The page [name] as this build has it. */
const pageOf = (name) => address(FILES.find((f) => f[0].startsWith(name + "?"))[0]);

/** The caches of the game's builds, this one's first. Compose keeps one of its own, which is left alone. */
async function builds() {
    const names = (await caches.keys()).filter((n) => n.startsWith(PREFIX) && n !== HERE);
    return [HERE, ...names.reverse()];
}

async function find(url) {
    for (const name of await builds()) {
        const found = await (await caches.open(name)).match(url, { ignoreVary: true });
        if (found) return found;
    }
}

/** [answer] as a file to keep, or nothing if it is not the file that this build lists. */
async function checked(answer, sum) {
    if (!answer || !answer.ok) return;
    const body = await answer.arrayBuffer();
    const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", body));
    const hex = Array.from(digest, (b) => b.toString(16).padStart(2, "0")).join("");
    if (hex.startsWith(sum)) return new Response(body, { headers: { "Content-Type": answer.headers.get("Content-Type") || "application/octet-stream" } });
}

async function keep(cache, [file, sum]) {
    const url = address(file);
    if (await cache.match(url, { ignoreVary: true })) return;
    // The page itself is asked for by the address that visitors use.
    const from = file.startsWith("index.html?") ? address("./") : url;
    const good = await checked(await find(url), sum)
        || await checked(await fetch(from), sum) // (mostly from the browser's own cache: the game has just loaded it)
        || await checked(await fetch(from, { cache: "reload" }), sum);
    if (!good) throw new Error("not this build's file: " + file);
    await cache.put(url, good);
}

self.addEventListener("install", (event) => event.waitUntil((async () => {
    const cache = await caches.open(HERE);
    const queue = FILES.filter((f) => !f[2] || f[2] === RUNS);
    await Promise.all(Array.from({ length: WORKERS }, async () => {
        for (let file; (file = queue.shift());) await keep(cache, file);
    }));
    await self.skipWaiting();
})()));

self.addEventListener("activate", (event) => event.waitUntil((async () => {
    // The build before this one stays, for a window that is still showing it.
    for (const old of (await builds()).slice(2)) await caches.delete(old);
    await self.clients.claim();
})()));

self.addEventListener("fetch", (event) => {
    const ask = event.request;
    if (ask.method !== "GET" || !ask.url.startsWith(self.registration.scope)) return;
    event.respondWith(ask.mode === "navigate" ? page(ask) : file(event, ask));
});

async function file(event, ask) {
    const found = await find(ask.url);
    if (found) return found;
    const answer = await fetch(ask);
    // One of this build's that was not kept: the other build of the game, asked for with ?js.
    const own = listed(ask.url);
    if (own) {
        const copy = answer.clone();
        event.waitUntil(checked(copy, own[1]).then(async (good) => { if (good) await (await caches.open(HERE)).put(ask.url, good); }).catch(() => {}));
    }
    return answer;
}

async function page(ask) {
    const url = new URL(ask.url), board = url.pathname.endsWith("/board.html");
    // A game opens the leaderboard of its own build.
    const same = board && url.search && await find(ask.url);
    if (same) return same;
    const kept = await find(pageOf(board ? "board.html" : "index.html"));
    if (!kept) return fetch(ask);
    const answer = fetch(ask).then((r) => (r.ok || r.type === "opaqueredirect" ? r : kept), () => kept);
    return Promise.race([answer, new Promise((done) => setTimeout(() => done(kept), PATIENCE))]);
}
