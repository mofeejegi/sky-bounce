package app.skybounce.game

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The bag of the Keeper's net: a chain of points hanging from the middle of the hoop, in world units,
 * root first. It is cord, so it is heavy and limp: it hangs, drags behind the hoop when he swings it,
 * and swings on after he stops. The mesh holds its shape a little, so it goes over in a curve and does not
 * crumple when he drops with it. The renderer bends the bag's picture along the chain.
 *
 * Stepped at a fixed 120 Hz with the hoop's position interpolated across the sub-steps (like her
 * scarf), so it behaves the same at 60 and 120 fps.
 */
class NetBag {
    val x = FloatArray(POINTS)
    val y = FloatArray(POINTS)
    private val px = FloatArray(POINTS)
    private val py = FloatArray(POINTS)
    private var acc = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var started = false

    fun reset() { started = false }

    private fun hang(ax: Float, ay: Float) {
        for (i in 0 until POINTS) { x[i] = ax; y[i] = ay + i * SEGMENT; px[i] = x[i]; py[i] = y[i] }
        lastX = ax; lastY = ay; acc = 0f; started = true
    }

    /** Moves the bag on by [dt] seconds with the middle of the hoop at ([ax], [ay]). */
    fun update(dt: Float, ax: Float, ay: Float, time: Float) {
        // (a hoop that has jumped a long way has been put somewhere else, not swung there)
        if (!started || abs(ax - lastX) + abs(ay - lastY) > 160f) hang(ax, ay)
        acc += min(dt, 0.1f)
        val steps = min((acc / STEP).toInt(), 12)
        for (s in 1..steps) {
            val t = s.toFloat() / steps
            step(lastX + (ax - lastX) * t, lastY + (ay - lastY) * t, time)
        }
        if (steps > 0) { acc -= steps * STEP; lastX = ax; lastY = ay }
        if (acc > STEP * 2) acc = 0f
    }

    private fun step(ax: Float, ay: Float, time: Float) {
        val h2 = STEP * STEP
        // Pushed along ahead of the hoop, it would stand on end: it goes over to the side it already leans to, and trails.
        val hx = (ax - x[0]) / STEP
        val hy = (ay - y[0]) / STEP
        val speed = sqrt(hx * hx + hy * hy)
        var foldX = 0f
        var foldY = 0f
        if (speed > 40f) {
            val tx = x[POINTS - 1] - x[0]
            val ty = y[POINTS - 1] - y[0]
            val ahead = ((tx * hx + ty * hy) / (speed * REACH) + 0.3f).coerceIn(0f, 1f) * min(1f, speed / 250f)
            val side = if (hx * ty - hy * tx >= 0f) 1f else -1f
            foldX = -hy / speed * side * ahead * FOLD
            foldY = hx / speed * side * ahead * FOLD
        }
        for (i in 1 until POINTS) {
            val along = i.toFloat() / (POINTS - 1)
            val vx = (x[i] - px[i]) * DRAG
            val vy = (y[i] - py[i]) * DRAG
            px[i] = x[i]; py[i] = y[i]
            // its own weight, and a slow ripple down its length so that it is never quite still
            val wave = time * 5.2f - i * 0.7f
            x[i] += vx + (sin(wave) * 110f + foldX) * along * h2
            y[i] += vy + (GRAVITY + (cos(wave * 0.7f) * 40f + foldY) * along) * h2
        }
        repeat(8) {
            x[0] = ax; y[0] = ay
            for (i in 1 until POINTS) {
                val dx = x[i] - x[i - 1]
                val dy = y[i] - y[i - 1]
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(0.0001f)
                val diff = (d - SEGMENT) / d
                if (i == 1) { x[i] -= dx * diff; y[i] -= dy * diff }
                else {
                    x[i - 1] += dx * diff * 0.5f; y[i - 1] += dy * diff * 0.5f
                    x[i] -= dx * diff * 0.5f; y[i] -= dy * diff * 0.5f
                }
                if (i > 1) straighten(i)
            }
        }
        x[0] = ax; y[0] = ay
    }

    /** Where the bag bends more sharply than its mesh does, the link to point [i] is turned back to as far as it will go. */
    private fun straighten(i: Int) {
        val ux = x[i - 1] - x[i - 2]; val uy = y[i - 1] - y[i - 2]
        val vx = x[i] - x[i - 1]; val vy = y[i] - y[i - 1]
        val cross = ux * vy - uy * vx
        val dot = ux * vx + uy * vy
        val bend = atan2(cross, dot)
        if (abs(bend) <= BEND) return
        val turn = (if (bend > 0f) BEND else -BEND) - bend
        val c = cos(turn); val s = sin(turn)
        val dx = vx * c - vy * s - vx
        val dy = vx * s + vy * c - vy
        // (it is put there, not thrown there: where it was a moment ago goes with it)
        x[i] += dx; y[i] += dy
        px[i] += dx; py[i] += dy
    }

    companion object {
        const val POINTS = 9
        /** The sharpest bend from one link to the next, in radians. */
        private const val BEND = 0.65f
        /** The bag's picture as drawn, in world units, and how far down it the middle of its round top is (a share of its height). */
        const val WIDTH = 20.5f
        const val HEIGHT = 46f
        const val ROOT = 0.2035f
        /** The length of bag between one point and the next: the part below the middle of its round top, shared out. */
        const val SEGMENT = HEIGHT * (1f - ROOT) / (POINTS - 1)
        private const val STEP = 1f / 120f
        private const val GRAVITY = 560f
        /** How hard it is pushed over sideways when it is ahead of the hoop, and how far its tip is from the hoop. */
        private const val FOLD = 9000f
        private const val REACH = SEGMENT * (POINTS - 1)
        private const val DRAG = 0.95f
    }
}

/**
 * The same bag with her in it: a full sack hanging from the hoop. It swings from the hoop like a weight
 * on a string, and every fraction of a second she kicks: the sack is knocked to one side and bulges.
 * [turn] is its swing in degrees (clockwise, as the renderer turns it); [bulge] is how far it is
 * squashed wide (negative: stretched long); [kicks] counts her kicks, which is what her own body follows.
 */
class Sack {
    var turn = 0f
        private set
    private var spin = 0f
    var bulge = 0f
        private set
    private var bulgeV = 0f
    var kicks = 0
        private set
    /** Seconds since her last kick, and which way it went (1 or -1). */
    var sinceKick = 99f
        private set
    var side = 1
        private set
    private var wait = 0f
    private var lastX = 0f
    private var lastV = 0f
    private var started = false
    private var seed = 7

    fun reset() { turn = 0f; spin = 0f; bulge = 0f; bulgeV = 0f; kicks = 0; sinceKick = 99f; side = 1; wait = 0f; started = false; seed = 7 }

    private fun rand(): Float { seed = (seed * 1103515245 + 12345) and 0x7fffffff; return (seed shr 8 and 0xffff) / 65536f }

    /** Moves it on by [dt] seconds with the hoop at world x [ax]; [struggling] once she is properly inside. */
    fun update(dt: Float, ax: Float, struggling: Boolean) {
        val h = min(dt, 0.05f)
        if (h <= 0f) return
        if (!started) { lastX = ax; lastV = 0f; started = true }
        // the hoop speeding up or slowing down sideways swings the sack the other way
        val v = (ax - lastX) / h
        spin -= (v - lastV) / DROP * (180f / kotlin.math.PI.toFloat()) * 0.6f
        lastX = ax; lastV = v
        sinceKick += h
        if (struggling) {
            wait -= h
            if (wait <= 0f) {
                wait = 0.2f + rand() * 0.26f
                side = if (rand() < 0.72f) -side else side
                spin += side * (55f + rand() * 45f)
                bulgeV += 7f + rand() * 4f
                kicks++
                sinceKick = 0f
            }
        }
        spin = (spin + h * SWING * SWING * (0f - turn)) / (1f + 2f * 0.2f * h * SWING + h * h * SWING * SWING)
        turn += h * spin
        bulgeV = (bulgeV + h * QUIVER * QUIVER * (0f - bulge)) / (1f + 2f * 0.28f * h * QUIVER + h * h * QUIVER * QUIVER)
        bulge += h * bulgeV
    }

    companion object {
        /** The sack's picture as drawn, in world units; where on it the gathered neck is; and how far below the hoop its middle (and so she) hangs. */
        const val WIDTH = 68f
        const val HEIGHT = 84f
        const val NECK_X = 0.5f
        const val NECK_Y = 0.04f
        const val DROP = 47f
        private const val SWING = 5.2f
        private const val QUIVER = 23f
    }
}
