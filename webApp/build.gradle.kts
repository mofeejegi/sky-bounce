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

// The finished site's pages are told two things that only the finished build knows:
//  - the names of the game's code files, so that the browser asks for them at once, side by side. Left to
//    itself it finds each one only after the one before it has arrived and run;
//  - a version made from the contents of the pictures and sounds, which goes on their addresses so that
//    a browser can keep them until they change (see firebase.json and ArtVersion.web.kt).
tasks.matching { it.name == "composeCompatibilityBrowserDistribution" }.configureEach {
    val site = layout.buildDirectory.dir("dist/composeWebCompatibility/productionExecutable")
    doLast {
        val dir = site.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        File(dir, "composeResources").walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(dir).invariantSeparatorsPath }.forEach {
            digest.update(it.relativeTo(dir).invariantSeparatorsPath.toByteArray())
            digest.update(it.readBytes())
        }
        val version = digest.digest().joinToString("") { "%02x".format(it) }.take(10)
        val code = dir.listFiles().orEmpty().map { it.name }.filter { Regex("[0-9a-f]{20}\\.wasm").matches(it) }.sorted()
        check(code.size == 2) { "expected two .wasm files to preload, found $code" }
        val index = File(dir, "index.html")
        check("[/* the .wasm files */]" in index.readText()) { "index.html: no place for the code files" }
        index.writeText(index.readText().replace("[/* the .wasm files */]", code.joinToString(", ", "[", "]") { "\"$it\"" }))
        for (name in listOf("index.html", "board.html")) {
            val page = File(dir, name)
            val text = page.readText()
            check("window.__skyArt = \"\"" in text) { "$name: no place for the art's version" }
            page.writeText(text.replace("window.__skyArt = \"\"", "window.__skyArt = \"$version\""))
        }
    }
}
