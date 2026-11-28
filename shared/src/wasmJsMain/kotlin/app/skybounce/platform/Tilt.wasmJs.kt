package app.skybounce.platform

/**
 * Tilt from the browser's device orientation events, read by a small helper in index.html
 * (`window.__skyTilt`), which also asks the player's leave where the browser wants that.
 */
actual object Tilt {
    actual val available: Boolean get() = tiltAvailable() == 1
    actual fun ask() = tiltAsk()
    actual fun listen(on: Boolean) = tiltListen(if (on) 1 else 0)
    actual val degrees: Float get() = tiltDegrees().toFloat()
}

private fun tiltAvailable(): Int = js("(window.__skyTilt ? window.__skyTilt.available() : 0)")
private fun tiltAsk() { js("window.__skyTilt && window.__skyTilt.ask()") }
private fun tiltListen(on: Int) { js("window.__skyTilt && window.__skyTilt.listen(on === 1)") }
private fun tiltDegrees(): Double = js("(window.__skyTilt ? window.__skyTilt.degrees() : 0)")
