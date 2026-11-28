// Applies webpack/skiko-no-local-path-loader.cjs (see there for why) to skiko.mjs in both web builds,
// and fails the build if a finished bundle still names a file on the build machine.
// __dirname here is build/<wasm|js>/packages/SkyBounce-webApp.
;(function () {
    const path = require("path");
    config.module.rules.push({
        test: /[\\/]skiko\.mjs$/,
        loader: path.resolve(__dirname, "../../../../webApp/webpack/skiko-no-local-path-loader.cjs"),
    });

    const projectFolder = path.resolve(__dirname, "../../../..");
    config.plugins.push({
        apply(compiler) {
            compiler.hooks.thisCompilation.tap("SkikoNoLocalPath", (compilation) => {
                const stage = compiler.webpack.Compilation.PROCESS_ASSETS_STAGE_REPORT;
                compilation.hooks.processAssets.tap({ name: "SkikoNoLocalPath", stage: stage }, (assets) => {
                    for (const name of Object.keys(assets)) {
                        if (!/\.m?js$/.test(name)) continue;
                        const text = String(assets[name].source());
                        if (text.includes("file:///") || text.includes(projectFolder)) {
                            compilation.errors.push(new Error(name + ": contains the address of a file on the build machine"));
                        }
                    }
                });
            });
        },
    });
})();
