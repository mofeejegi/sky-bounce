// The debug view (sky-bounce.../?debug): the game plays as usual with a panel along the bottom that
// reports what this browser is doing, for a tester to send a picture of. Loaded only with ?debug.
(function () {
    var start = Date.now(), logs = [], frames = 0, fps = 0, canvas = null, glErrors = [], pixels = [], lost = false;
    window.__skySkip = 0;

    var panel = document.createElement("div");
    panel.className = "boot-problem";
    var text = document.createElement("div");
    var buttons = document.createElement("div");
    buttons.className = "boot-switches";
    panel.appendChild(text);
    panel.appendChild(buttons);

    // Each switch stops the game drawing one part of the picture (RenderDebug in Renderer.kt).
    [["backdrop", 1], ["clouds", 2], ["trampolines", 12], ["her", 2048], ["text", 16], ["tint", 256],
        ["extras", 32 + 64 + 128 + 512], ["menus", 1024], ["working (test error)", 4096]].forEach(function (s) {
        var b = document.createElement("button");
        b.textContent = "no " + s[0];
        b.onclick = function () {
            window.__skySkip ^= s[1];
            b.className = (window.__skySkip & s[1]) ? "on" : "";
        };
        buttons.appendChild(b);
    });

    function log(line) {
        line = String(line).slice(0, 1400);
        if (/ResizeObserver|wasmExports/.test(line)) return;
        if (logs.length < 10 && logs.indexOf(line) < 0) logs.push(line);
    }
    window.__skyProblem = log;
    window.addEventListener("error", function (e) {
        log("error: " + (e.message || e.type) + (e.filename ? " @ " + e.filename.split("/").pop() + ":" + e.lineno : ""));
    });
    window.addEventListener("unhandledrejection", function (e) {
        var r = e.reason; log("promise: " + (r && (r.message || r.name) || r));
    });
    // Kotlin reports a failed coroutine (a crash while building the screen, say) with console.error.
    ["error", "warn"].forEach(function (kind) {
        var was = console[kind];
        console[kind] = function () {
            try { log(kind + ": " + Array.prototype.slice.call(arguments).join(" ")); } catch (e) {}
            return was.apply(console, arguments);
        };
    });

    function findCanvas(node) {
        if (node.tagName === "CANVAS") return node;
        var kids = Array.prototype.slice.call(node.children || []);
        if (node.shadowRoot) kids = kids.concat(Array.prototype.slice.call(node.shadowRoot.children));
        for (var i = 0; i < kids.length; i++) { var c = findCanvas(kids[i]); if (c) return c; }
        return null;
    }
    function context() {
        try { return canvas.getContext("webgl2") || canvas.getContext("webgl"); } catch (e) { return null; }
    }
    function hex(px) {
        var s = "";
        for (var i = 0; i < 4; i++) s += (px[i] < 16 ? "0" : "") + px[i].toString(16);
        return s;
    }
    // What the game has actually drawn, read back from three points of its canvas, with the game's
    // own WebGL state put back exactly as it was. It is asked for from the timer below, so that it
    // runs after the game's drawing in the next frame; 00000000 would be an untouched buffer.
    function readBack(g) {
        try {
            var two = typeof WebGL2RenderingContext !== "undefined" && g instanceof WebGL2RenderingContext;
            var target = two ? g.READ_FRAMEBUFFER : g.FRAMEBUFFER;
            var fb = g.getParameter(two ? g.READ_FRAMEBUFFER_BINDING : g.FRAMEBUFFER_BINDING);
            var pack = two ? g.getParameter(g.PIXEL_PACK_BUFFER_BINDING) : null;
            g.bindFramebuffer(target, null);
            if (pack) g.bindBuffer(g.PIXEL_PACK_BUFFER, null);
            var w = g.drawingBufferWidth, h = g.drawingBufferHeight, px = new Uint8Array(4), out = [];
            [[0.5, 0.5], [0.5, 0.9], [0.15, 0.2]].forEach(function (p) {
                g.readPixels(Math.floor(w * p[0]), Math.floor(h * p[1]), 1, 1, g.RGBA, g.UNSIGNED_BYTE, px);
                out.push(hex(px));
            });
            if (pack) g.bindBuffer(g.PIXEL_PACK_BUFFER, pack);
            g.bindFramebuffer(target, fb);
            return out.join(",");
        } catch (e) { return "unreadable (" + e.message + ")"; }
    }

    var counted = 0;
    function onFrame() {
        frames++; counted++;
        requestAnimationFrame(onFrame);
    }
    requestAnimationFrame(onFrame);

    setInterval(function () {
        fps = counted; counted = 0;
        if (canvas) requestAnimationFrame(function () {
            var g = context();
            if (!g) return;
            var seen = readBack(g);
            if (pixels.indexOf(seen) < 0) { pixels.push(seen); if (pixels.length > 3) pixels.shift(); }
        });
        if (!canvas) {
            canvas = findCanvas(document.body);
            if (canvas) canvas.addEventListener("webglcontextlost", function () { lost = true; log("webglcontextlost"); });
        }
        var lines = ["Debug view. Please send a picture of this screen.", window.__skyDetails,
            "up " + Math.round((Date.now() - start) / 1000) + " s, " + fps + " frames/s, language " + navigator.language];
        if (!canvas) lines.push("game canvas: not on the page");
        else {
            var g = context();
            if (!g) lines.push("game canvas " + canvas.width + "x" + canvas.height + ": no WebGL context");
            else {
                var err = g.getError();
                if (err) { var name = "0x" + err.toString(16); if (glErrors.indexOf(name) < 0 && glErrors.length < 6) glErrors.push(name); }
                lines.push("game canvas " + canvas.width + "x" + canvas.height + ", buffer " + g.drawingBufferWidth + "x" + g.drawingBufferHeight +
                    ", lost " + (lost || g.isContextLost() ? "YES" : "no") + ", WebGL errors " + (glErrors.join(" ") || "none"));
                lines.push("drawn (middle, bottom, top left): " + (pixels.join(" | ") || "not read yet"));
            }
        }
        lines.push(window.__skyBuild + ", " + window.__skyMemory());
        lines.push("offline play: " + window.__skyOffline);
        lines.push("game: " + (window.__skyStat || "has not reported"));
        if (logs.length) lines.push(logs.join("\n"));
        text.textContent = lines.join("\n");
        // the game replaces the page's content when it starts, so the panel is put back
        if (!panel.isConnected && document.body) document.body.appendChild(panel);
    }, 1000);
})();
