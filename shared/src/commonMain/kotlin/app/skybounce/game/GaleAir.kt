package app.skybounce.game

import app.skybounce.core.Gale
import app.skybounce.core.Run
import app.skybounce.core.RunStatus
import app.skybounce.core.Sail
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * How a gale is shown: how dark the sky has gone, how hard it blows where she is, and the loose things in the air
 * that every gust picks up and carries off (leaves; dust, ice or sparks of light on other worlds: see render/Gale.kt).
 * The gusts and the sails themselves come from the rules ([Gale]).
 */
class GaleAir {
    /** 0..1: how dark the sky is. It comes over as she reaches the last trampoline under the gale, and clears as she gets to the cloud on top. */
    var dark = 0f
        private set
    /** 0..1: how hard it blows where she is. */
    var blow = 0f
        private set
    /** The wind on her scarf, in units a second: 0 outside a gale. (Not all of it: a scarf in a gust streams out straight long before the wind is at its strongest.) */
    var wind = 0f
        private set
    /** 0..1: how much of the front of a gust is passing her, right after it reaches her. */
    var front = 0f
        private set
    /** Seconds since the front of a gust last reached her. */
    var hitT = 99f
        private set
    /** Set as the front of a gust reaches her. The controller plays its sound and clears it. */
    var struck = false

    /** The loose things in the air: where each is, how fast it is carried and how far it has turned. */
    val x = FloatArray(COUNT)
    val y = FloatArray(COUNT)
    val v = FloatArray(COUNT)
    val turn = FloatArray(COUNT)
    private var strewn = false

    fun reset() { dark = 0f; blow = 0f; wind = 0f; front = 0f; hitT = 99f; struck = false; strewn = false }

    /** [t] is the world time of the frame, and ([px], [py]) where she is. The view is [viewW] wide round [camX] and from [top] to [bottom]. */
    fun update(run: Run, dt: Float, t: Double, px: Float, py: Float, camX: Float, viewW: Float, top: Float, bottom: Float) {
        val near = if (run.status == RunStatus.Ready) null else run.gales.firstOrNull { py < it.foot + 40 && py > it.top + 30 }
        dark += ((if (near != null) 1f else 0f) - dark) * min(1f, dt * 1.7f)
        if (dark < 0.004f) { dark = 0f; blow = 0f; wind = 0f; front = 0f; strewn = false; return }
        val here = near?.let { g -> val b = g.band(g.rowAt(py.toDouble())); g.strength(b, px.toDouble(), t).toFloat() } ?: 0f
        val since = near?.let { g -> g.since(g.band(g.rowAt(py.toDouble())), px.toDouble(), t).toFloat() } ?: -1f
        hitT += dt
        // (riding it from row to row she meets the front again and again: that is all one gust)
        if (since in 0f..0.12f && blow < 0.25f && hitT > 1f) { struck = true; hitT = 0f }
        blow += (here - blow) * min(1f, dt * 7f)
        wind = near?.windAt(px.toDouble(), py.toDouble(), t)?.toFloat()?.coerceIn(-140f, 140f) ?: 0f
        front = if (since < 0f) 0f else ease(since / 0.12f) * (1f - ease((since - 0.35f) / 0.5f))
        val gale = near ?: run.gales.minByOrNull { min(abs(it.foot - py), abs(it.top - py)) } ?: return
        val left = camX - viewW / 2 - 50f
        val width = viewW + 100f
        val height = bottom - top + 60f
        if (!strewn) {
            strewn = true
            for (i in 0 until COUNT) { x[i] = left + part(i, 1) * width; y[i] = top - 30f + part(i, 2) * height; v[i] = 0f; turn[i] = part(i, 3) * 6.28f }
        }
        for (i in 0 until COUNT) {
            val band = gale.band(gale.rowAt(y[i].toDouble()))
            val s = if (gale.holds(y[i].toDouble())) gale.strength(band, x[i].toDouble(), t).toFloat() else 0f
            val want = gale.dir(band) * (26f + s * (620f + gale.level.wind.toFloat() * 1.2f))
            v[i] += (want - v[i]) * (1f - exp(-(if (s > 0f) 7f else 1.6f) * dt))
            x[i] += v[i] * (0.7f + 0.6f * part(i, 4)) * dt
            y[i] += (16f - s * 20f * sin(time(t) * 3f + turn[i])) * dt
            turn[i] += (2f + abs(v[i]) * 0.012f) * dt
            // what leaves the view on one side comes in at the other
            if (x[i] > left + width) x[i] -= width else if (x[i] < left) x[i] += width
            if (y[i] > top - 30f + height) y[i] -= height else if (y[i] < top - 30f) y[i] += height
        }
    }

    private fun time(t: Double) = (t % 1000.0).toFloat()
    private fun ease(u: Float): Float { val c = u.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    companion object {
        const val COUNT = 60
        /** A fixed number from 0 to 1 for thing [i], a different one for each [k]. */
        fun part(i: Int, k: Int): Float { val s = sin(i * 12.9898f + k * 78.233f) * 43758.547f; return s - kotlin.math.floor(s) }
        /** The number a sail is known by among everything that can give under her. */
        fun key(gale: Gale, s: Sail): Int = gale.first * 1000 + s.row * 10 + s.number
        /** How far below where the rules have it a sail is drawn at scene time [time]: they ride up and down on the air. */
        fun bob(gale: Gale, s: Sail, time: Float): Float = 3.5f * sin(time * 1.7f + s.row * 2.3f + s.number * 1.9f + gale.first)
    }
}
