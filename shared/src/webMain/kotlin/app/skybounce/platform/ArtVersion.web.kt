@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

import org.jetbrains.compose.resources.configureWebResources

private fun artVersion(): String = js("(typeof window.__skyArt === 'string' ? window.__skyArt : '')")

/**
 * Asks for every picture, sound and typeface with the art's version on its address. The site lets a browser
 * keep those files for good (firebase.json), so a second visit fetches none of them; when any of them
 * changes, the version does, and they are fetched again. Without a version (a development build) nothing
 * is added. Call it before the game starts.
 */
fun versionArt() {
    val version = artVersion()
    if (version.isNotEmpty()) configureWebResources { resourcePathMapping { path -> "./$path?v=$version" } }
}
