package app.skybounce

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import app.skybounce.ui.GameScreen

/** Sky Bounce: an endless trampoline climb. Shared by Android, iOS, desktop and web. */
@Composable
fun App() {
    MaterialTheme {
        GameScreen()
    }
}
