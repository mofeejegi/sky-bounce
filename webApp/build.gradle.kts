import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    js {
        browser()
        binaries.executable()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared"))

            implementation(libs.compose.ui)
        }
    }
}

// The finished site's files are told things that only the finished build knows:
//  - the names of the game's code files, so that the browser asks for them at once, side by side. Left to
//    itself it finds each one only after the one before it has arrived and run;
//  - a version made from the contents of the pictures and sounds, which goes on their addresses so that
//    a browser can keep them until they change (see firebase.json and ArtVersion.web.kt);
//  - a version for each script, style sheet and page that another file names, from its contents, for the
//    same reason: files of two builds never share an address;
//  - the list of every file of the build, for keeping the game on the device (sw.js).
tasks.matching { it.name == "composeCompatibilityBrowserDistribution" }.configureEach {
    val site = layout.buildDirectory.dir("dist/composeWebCompatibility/productionExecutable")
    doLast {
        val dir = site.get().asFile
        fun hex(digest: MessageDigest) = digest.digest().joinToString("") { "%02x".format(it) }
        fun sum(name: String) = hex(MessageDigest.getInstance("SHA-256").apply { update(File(dir, name).readBytes()) }).take(20)
        fun put(name: String, from: String, to: String) {
            val text = File(dir, name).readText()
            check(from in text) { "$name: $from is not in it" }
            File(dir, name).writeText(text.replace(from, to))
        }
        /** Writes the version of [name] onto its address wherever [inside] names it, in quotes. [name] must be finished by then. */
        fun stamp(name: String, vararg inside: String): String {
            val address = "$name?v=${sum(name).take(10)}"
            for (other in inside) put(other, "\"$name\"", "\"$address\"")
            return address
        }

        val art = File(dir, "composeResources").walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).invariantSeparatorsPath }.sorted().toList()
        val digest = MessageDigest.getInstance("SHA-256")
        for (file in art) { digest.update(file.toByteArray()); digest.update(File(dir, file).readBytes()) }
        val version = hex(digest).take(10)
        val code = dir.listFiles().orEmpty().map { it.name }.filter { Regex("[0-9a-f]{20}\\.wasm").matches(it) }.sorted()
        check(code.size == 2) { "expected two .wasm files to preload, found $code" }
        put("index.html", "[/* the .wasm files */]", code.joinToString(", ", "[", "]") { "\"$it\"" })
        for (name in listOf("index.html", "board.html")) put(name, "window.__skyArt = \"\"", "window.__skyArt = \"$version\"")
        put("board.html", ".ttf\")", ".ttf?v=$version\")")

        // each file after the ones it names
        val wasmApp = stamp("originWasmWebApp.js", "webApp.js", "index.html")
        val jsApp = stamp("originJsWebApp.js", "webApp.js", "index.html")
        val shared = listOf("webApp.js", "styles.css", "debug.js", "board.html").map { stamp(it, "index.html") } + stamp("index.html")

        val jsText = File(dir, "originJsWebApp.js").readText()
        val files = shared.map { it to "" } + (wasmApp to "wasm") + (jsApp to "js") +
            code.map { it to (if (it in jsText) "" else "wasm") } + art.map { "$it?v=$version" to "" }
        val list = files.joinToString(",\n", "[\n", "\n]") { (address, only) ->
            "[\"$address\", \"${sum(address.substringBefore('?'))}\"" + (if (only.isEmpty()) "]" else ", \"$only\"]")
        }
        put("sw.js", "[/* the build's files */]", list)
        put("sw.js", "const BUILD = \"\"", "const BUILD = \"${sum("sw.js").take(10)}\"")
    }
}
