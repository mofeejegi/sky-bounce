package app.skybounce

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * `--event` starts the game for a stand at an event: it opens on the 60-Second Dash, in a wide window,
 * and always returns to it (see `eventStart`).
 */
fun main(args: Array<String>) {
    val event = "--event" in args
    if (event) System.setProperty("skybounce.event", "true")
    show(event)
}

private fun show(event: Boolean) = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Sky Bounce",
        state = rememberWindowState(size = if (event) DpSize(1280.dp, 800.dp) else DpSize(560.dp, 900.dp)),
    ) {
        App()
    }
}
