// Works around a fault in Apple's browser engine 27.2 (iOS 27.2.x, Safari 27.2), where the game
// showed a blank page: https://bugs.webkit.org/show_bug.cgi?id=329421, and the workaround's source,
// https://youtrack.jetbrains.com/issue/CMP-10986 (comment of 3 November 2026).
//
// The game's WebAssembly code reaches the graphics library through one-line JavaScript wrappers in
// skiko.mjs:
//     export let X = (...a) => (X = loadedWasm._["X"])(...a)
// The call is the last thing each wrapper does (a "tail call"). In that engine version, once the
// calling code has been optimised, a number 0 or 1 passed through such a call arrives as
// not-a-number, so for instance a gradient centred at 0 cannot be made and nothing is drawn.
// A call inside a try block is never a tail call, so each wrapper is rewritten to make its call
// there. Nothing else changes: same arguments, same result, the same error rethrown.
//
// Fixed by Apple in iOS 27.3 (beta 2). Remove this, and webpack.config.d/skiko-no-tail-call.js, once
// 27.2 is no longer in use.
const WRAPPER = /\(\.\.\.a\) => \((\w+) = loadedWasm\._\["\1"\]\)\(\.\.\.a\)/g;

module.exports = function (source) {
    let patched = 0;
    const result = source.replace(WRAPPER, (_, name) => {
        patched++;
        return `(...a) => { try { return (${name} = loadedWasm._["${name}"])(...a) } catch (e) { throw e } }`;
    });
    if (patched === 0) throw new Error("skiko.mjs wrapper format changed, WebKit 329421 workaround not applied");
    return result;
};
