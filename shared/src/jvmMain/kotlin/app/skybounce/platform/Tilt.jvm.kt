package app.skybounce.platform

/** A desktop has no motion sensor to steer by. */
actual object Tilt {
    /** Set only by the snapshot tool, to draw the screens that a device with a motion sensor shows. */
    var pretend = false
    actual val available: Boolean get() = pretend
    actual fun ask() {}
    actual fun listen(on: Boolean) {}
    actual val degrees: Float = 0f
}
