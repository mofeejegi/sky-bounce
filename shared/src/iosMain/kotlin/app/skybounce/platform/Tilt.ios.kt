package app.skybounce.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreMotion.CMMotionManager
import kotlin.math.PI
import kotlin.math.asin

/**
 * Tilt from Core Motion's gravity reading, which is in the device's own axes with the pull of the earth
 * as length 1: held upright it points down the screen, and with the right edge lower it points partly
 * to the right, which is a lean to the right. (The app is held upright; the simulator has no sensor.)
 */
@OptIn(ExperimentalForeignApi::class)
actual object Tilt {
    private val motion = CMMotionManager()
    private var on = false
    private var lean = 0f

    actual val available: Boolean get() = motion.deviceMotionAvailable

    actual fun ask() {}

    actual fun listen(on: Boolean) {
        if (on == this.on) return
        this.on = on
        lean = 0f
        if (on) { motion.deviceMotionUpdateInterval = 1.0 / 60.0; motion.startDeviceMotionUpdates() } else motion.stopDeviceMotionUpdates()
    }

    actual val degrees: Float
        get() {
            if (!on) return 0f
            val across = motion.deviceMotion?.gravity?.useContents { x } ?: return lean
            val now = (asin(across.coerceIn(-1.0, 1.0)) * 180.0 / PI).toFloat()
            lean += (now - lean) * 0.35f
            return lean
        }
}
