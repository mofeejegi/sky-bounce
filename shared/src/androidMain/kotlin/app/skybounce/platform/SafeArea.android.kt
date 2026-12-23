package app.skybounce.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable

@Composable
actual fun safeArea(): WindowInsets = WindowInsets.safeDrawing

actual fun colourBars(rgb: Int) {}
