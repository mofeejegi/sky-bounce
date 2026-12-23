package app.skybounce

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.skybounce.platform.versionArt

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    versionArt()
    ComposeViewport {
        App()
    }
}