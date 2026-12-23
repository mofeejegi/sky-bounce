@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.skybounce.platform

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

// Compose for the web has no safe area: its WindowInsets are always nothing. The browser does know it (the
// page asks for the whole screen with viewport-fit=cover, and CSS then has env(safe-area-inset-...)), so it
// is measured off a box that is padded by it. Side 0 is the left, then top, right and bottom, in pixels.
private fun insetInit() {
    js(
        """(function () {
  if (window.__skyInset) return;
  var box = document.createElement('div');
  box.style.cssText = 'position:fixed;left:0;top:0;width:0;height:0;visibility:hidden;pointer-events:none;' +
    'padding:env(safe-area-inset-top,0px) env(safe-area-inset-right,0px) env(safe-area-inset-bottom,0px) env(safe-area-inset-left,0px)';
  document.documentElement.appendChild(box);
  var sides = ['paddingLeft', 'paddingTop', 'paddingRight', 'paddingBottom'];
  window.__skyInset = function (side) {
    return Math.round((parseFloat(getComputedStyle(box)[sides[side]]) || 0) * (window.devicePixelRatio || 1));
  };
})()""",
    )
}

private fun inset(side: Int): Int = js("window.__skyInset(side)")
private fun barColour(css: String) { js("(function(){try{window.__skyBars(css)}catch(e){}})()") }

private fun measure(): List<Int> = List(4) { inset(it) }

@Composable
actual fun safeArea(): WindowInsets {
    var sides by remember { insetInit(); mutableStateOf(measure()) }
    // It changes when the phone is turned, and on entering or leaving full screen, a moment after the window does.
    LaunchedEffect(Unit) { while (true) { delay(LOOK_EVERY_MS); sides = measure() } }
    return remember(sides) { WindowInsets(sides[0], sides[1], sides[2], sides[3]) }
}

actual fun colourBars(rgb: Int) = barColour("#" + (rgb and 0xFFFFFF).toString(16).padStart(6, '0'))

private const val LOOK_EVERY_MS = 250L
