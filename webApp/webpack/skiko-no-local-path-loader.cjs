// Keeps the folder this project was built in out of the published game.
//
// skiko.mjs starts with `var _scriptName = import.meta.url;`. The bundler replaces import.meta.url
// with the file's address on the build machine, so the finished bundle carried a line like
// "file:///Users/<account>/.../build/wasm/packages/SkyBounce-webApp/kotlin/skiko.mjs" for anyone to read.
// The value is only used to guess the folder that skiko.wasm sits in, and that guess is not used:
// the bundler resolves skiko.wasm itself (`new URL("skiko.wasm", import.meta.url)`, left as it is).
// With it empty, skiko falls back to the address of the running script, which is the right answer.
const SCRIPT_NAME = /var _scriptName = import\.meta\.url;/g;

module.exports = function (source) {
    let patched = 0;
    const result = source.replace(SCRIPT_NAME, () => { patched++; return 'var _scriptName = "";'; });
    if (patched === 0) throw new Error("skiko.mjs changed: its _scriptName line was not found, so the build folder's path may be published");
    return result;
};
