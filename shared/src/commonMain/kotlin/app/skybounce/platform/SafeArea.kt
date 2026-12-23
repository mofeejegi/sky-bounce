package app.skybounce.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable

/**
 * What the phone's own furniture covers at each edge of the window: the status bar, the notch, the
 * navigation bar. Everything that is read or pressed is padded by it; the sky runs on underneath.
 * Compose knows it on every platform but the web, where the page has to be asked (SafeArea.web.kt).
 */
@Composable
expect fun safeArea(): WindowInsets

/**
 * Tells a browser what colour the sky is along the top of the window ([rgb], 0xRRGGBB), for the bars it
 * draws above and below the page. Does nothing anywhere else.
 */
expect fun colourBars(rgb: Int)
