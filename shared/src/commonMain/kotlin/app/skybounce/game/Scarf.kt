package app.skybounce.game

import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One ribbon of the scarf: a chain of points in world units, root first. */
class ScarfTail(
    val count: Int,
    private val segment: Float,
    val rootWidth: Float,
    val tipWidth: Float,
    private val phase: Float,
    private val rootDx: Float,
    private val rootDy: Float,
) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    private val px = FloatArray(count)
    private val py = FloatArray(count)

    fun reset(ax: Float, ay: Float) {
        for (i in 0 until count) { x[i] = ax + rootDx; y[i] = ay + rootDy + i * segment; px[i] = x[i]; py[i] = y[i] }
    }

    /** One fixed step of [h] seconds with the root pinned at ([ax], [ay]). */
    fun step(h: Float, ax: Float, ay: Float, wind: Float, time: Float, flutter: Float) {
        val h2 = h * h
        for (i in 1 until count) {
            val along = i.toFloat() / (count - 1)
            val vx = (x[i] - px[i]) * DAMPING
            val vy = (y[i] - py[i]) * DAMPING
            px[i] = x[i]; py[i] = y[i]
            // light fabric: a little gravity, the crosswind, and a wave that travels down the ribbon
            val wave = time * 8.5f - i * 0.85f + phase
            x[i] += vx + (wind * 3.2f + sin(wave) * 300f * along * flutter) * h2
            y[i] += vy + (GRAVITY + cos(wave * 0.8f) * 140f * along * flutter) * h2
        }
        repeat(3) {
            x[0] = ax + rootDx; y[0] = ay + rootDy
            for (i in 1 until count) {
                val dx = x[i] - x[i - 1]
                val dy = y[i] - y[i - 1]
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
                val diff = (d - segment) / d
                if (i == 1) { x[i] -= dx * diff; y[i] -= dy * diff }
                else {
                    x[i - 1] += dx * diff * 0.5f; y[i - 1] += dy * diff * 0.5f
                    x[i] -= dx * diff * 0.5f; y[i] -= dy * diff * 0.5f
                }
            }
        }
        x[0] = ax + rootDx; y[0] = ay + rootDy
    }

    private companion object {
        const val DAMPING = 0.955f
        const val GRAVITY = 190f
    }
}

/**
 * The scarf's two loose tails, simulated as ribbons so they flow continuously at the display's frame
 * rate. The painted character frames only include the scarf wrapped around her neck; drawing the
 * tails this way removes the biggest visual jump between frames.
 *
 * Stepped at a fixed 120 Hz with the anchor interpolated across sub-steps, so it behaves the same
 * at 60 and 120 fps and stays stable through long frames.
 */
class Scarf {
    val tails = listOf(
        ScarfTail(count = 10, segment = 4.5f, rootWidth = 8.6f, tipWidth = 3.2f, phase = 0f, rootDx = 0f, rootDy = 0f),
        ScarfTail(count = 9, segment = 4.0f, rootWidth = 7.2f, tipWidth = 2.6f, phase = 2.1f, rootDx = -0.9f, rootDy = 1.6f),
    )
    private var acc = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var started = false

    fun reset(ax: Float, ay: Float) {
        tails.forEach { it.reset(ax, ay) }
        lastX = ax; lastY = ay; acc = 0f; started = true
    }

    fun update(dt: Float, ax: Float, ay: Float, wind: Float, time: Float, flutter: Float) {
        if (!started) reset(ax, ay)
        acc += min(dt, 0.1f)
        val steps = min((acc / STEP).toInt(), 12)
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val sx = lastX + (ax - lastX) * t
            val sy = lastY + (ay - lastY) * t
            for (tail in tails) tail.step(STEP, sx, sy, wind, time, flutter)
        }
        if (steps > 0) { acc -= steps * STEP; lastX = ax; lastY = ay }
        if (acc > STEP * 2) acc = 0f
    }

    private companion object { const val STEP = 1f / 120f }
}
