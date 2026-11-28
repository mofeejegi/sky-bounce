// Applies webpack/skiko-no-tail-call-loader.cjs (see there for why) to skiko.mjs in both web builds,
// and fails the build if a wrapper of the old shape is still in the finished, minified bundle: a
// minifier is free to turn a rewritten wrapper back into a tail call.
// __dirname here is build/<wasm|js>/packages/SkyBounce-webApp.
;(function () {
    const path = require("path");
    config.module.rules.push({
        test: /[\\/]skiko\.mjs$/,
        loader: path.resolve(__dirname, "../../../../webApp/webpack/skiko-no-tail-call-loader.cjs"),
    });

    // (...a)=>(X=m._.name)(...a)  or  (...a) => (X = m._["name"])(...a), whatever the names became
    const TAIL_CALL = /\(\.\.\.(\w+)\)\s*=>\s*\(\s*[\w$]+\s*=\s*[\w$.]+\._(?:\.\w+|\["\w+"\])\s*\)\(\.\.\.\1\)/;
    config.plugins.push({
        apply(compiler) {
            compiler.hooks.thisCompilation.tap("SkikoNoTailCall", (compilation) => {
                // the last stage, after minifying, while the bundle's text can still be read
                const stage = compiler.webpack.Compilation.PROCESS_ASSETS_STAGE_REPORT;
                compilation.hooks.processAssets.tap({ name: "SkikoNoTailCall", stage: stage }, (assets) => {
                    for (const name of Object.keys(assets)) {
                        if (!/\.m?js$/.test(name)) continue;
                        if (TAIL_CALL.test(String(assets[name].source()))) {
                            compilation.errors.push(new Error(name + ": a skiko wrapper still makes a tail call, WebKit 329421 workaround not applied"));
                        }
                    }
                });
            });
        },
    });
})();
