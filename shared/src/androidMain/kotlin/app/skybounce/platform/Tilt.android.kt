package app.skybounce.platform

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.asin

/**
 * Tilt from the gravity sensor (or the accelerometer where there is none). The sensor reports the pull
 * along the device's own axes; which of them runs across the screen depends on how the display is
 * turned, so that is looked up with every reading. With the right edge lower the pull along the
 * screen's left-to-right axis is negative, which is a lean to the right.
 */
actual object Tilt : SensorEventListener {
    private val manager: SensorManager? get() = AndroidPlatform.appContext?.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private fun sensor(m: SensorManager): Sensor? = m.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    actual val available: Boolean get() = runCatching { manager?.let { sensor(it) } != null }.getOrDefault(false)

    @Volatile private var lean = 0f
    @Volatile private var on = false

    actual fun ask() {}

    actual fun listen(on: Boolean) {
        if (on == this.on) return
        this.on = on
        lean = 0f
        runCatching {
            val m = manager ?: return
            if (on) sensor(m)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } else m.unregisterListener(this)
        }
    }

    actual val degrees: Float get() = if (on) lean else 0f

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val turned = runCatching {
            @Suppress("DEPRECATION")
            (AndroidPlatform.appContext?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        }.getOrNull() ?: Surface.ROTATION_0
        val across = when (turned) { Surface.ROTATION_90 -> -y; Surface.ROTATION_180 -> -x; Surface.ROTATION_270 -> y; else -> x }
        val pull = kotlin.math.sqrt(x * x + y * y + z * z)
        if (pull < 1f) return
        val now = (asin((-across / pull).coerceIn(-1f, 1f)) * 180.0 / PI).toFloat()
        // a little smoothing: the sensor is noisy, and a hand is never quite still
        lean += (now - lean) * 0.35f
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
