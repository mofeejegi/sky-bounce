package app.skybounce.render

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.toArgb
import app.skybounce.platform.strip
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Everything long, bent and thin that is never the same shape twice: her trail, her scarf's loose ends, the threads of
 * rising air. As a [Path] each of them was painted by the processor and sent to the graphics card as a picture, every
 * frame, millions of pixels of them in a thermal. Here they are triangles, which the graphics card fills by itself:
 * [tape] and [row] only note them down, and [draw] sends all that were noted in one go, each over the ones before it.
 *
 * Triangles have hard edges, so each band has a seam along either side, one screen pixel wide, in which it fades to
 * nothing. A band thinner than that is as much fainter as it is thinner.
 */
internal object Ribbons {
    /** Android draws triangles on its graphics card from version 10 on, which is when it learned to multiply colours too. Before that they are paths after all. */
    private val TRIANGLES = BlendMode.Multiply.isSupported()

    /** Points across a band: its outer edge, where its colour is full, the same on the other side, and the other edge. */
    private const val ACROSS = 4
    /** Rows in a round end. */
    private const val CAP = 4

    private var places = FloatArray(4096)
    private var colors = IntArray(2048)
    private var order = ShortArray(4096)
    private var points = 0
    private var joins = 0
    private var first = 0
    /** Where each band begins, for drawing them as paths. */
    private val begins = ArrayList<Int>()

    /** Half a screen pixel, in world units. */
    private var soft = 0.5f
    private var rgb = 0

    // What is handed over is an array of just the right length. They are kept, in lengths a sixteenth apart, and the rest is filled up with its last point.
    private val placesOf = HashMap<Int, FloatArray>()
    private val colorsOf = HashMap<Int, IntArray>()
    private val orderOf = HashMap<Int, ShortArray>()
    private fun room(n: Int): Int { val step = max(32, n.takeHighestOneBit() / 16); return (n + step - 1) / step * step }

    /** Begins a band of [color]. Its [row]s follow, and [close]. [scale] is how many screen pixels go to a unit of what is being drawn. */
    fun open(color: Color, scale: Float = Shrink.scale) {
        soft = 0.5f / (if (scale > 0f) scale else 1f)
        first = points
        turn(color)
    }

    /** From the next row on the band is of [color]: it changes gradually from the row before. */
    fun turn(color: Color) { rgb = color.toArgb() and 0xFFFFFF }

    /**
     * The next row of the band, at ([x], [y]): it reaches from [from] to [to] along ([nx], [ny]), which is one unit long
     * and points across the band. [alpha] is how solid it is there.
     */
    fun row(x: Float, y: Float, nx: Float, ny: Float, from: Float, to: Float, alpha: Float) {
        if (places.size < (points + ACROSS) * 2) { places = places.copyOf(places.size * 2); colors = colors.copyOf(colors.size * 2) }
        val mid = (from + to) / 2; val half = abs(to - from) / 2
        val full = abs(half - soft)
        val body = ((if (half >= soft) alpha else alpha * half / soft) * 255f + 0.5f).toInt() shl 24 or rgb
        put(x + nx * (mid - half - soft), y + ny * (mid - half - soft), rgb)
        put(x + nx * (mid - full), y + ny * (mid - full), body)
        put(x + nx * (mid + full), y + ny * (mid + full), body)
        put(x + nx * (mid + half + soft), y + ny * (mid + half + soft), rgb)
    }
    private fun put(x: Float, y: Float, color: Int) { places[points * 2] = x; places[points * 2 + 1] = y; colors[points++] = color }

    /** Ends the band. */
    fun close() {
        val rows = (points - first) / ACROSS
        if (rows < 2) { points = first; return }
        begins += first
        val need = joins + (ACROSS - 1) * (rows * 2 + 2)
        if (order.size < need) order = order.copyOf(max(need, order.size * 2))
        // (one strip of triangles for all of them: the same point twice over is a triangle of no size, which takes it to where the next begins)
        for (c in 0 until ACROSS - 1) for (r in 0 until rows) {
            val a = (first + r * ACROSS + c).toShort(); val b = (first + r * ACROSS + c + 1).toShort()
            if (r == 0) { order[joins++] = a }
            order[joins++] = a; order[joins++] = b
            if (r == rows - 1) order[joins++] = b
        }
    }

    /**
     * A ribbon through the first [count] points of [xs] and [ys], [rootWidth] wide at the first and [tipWidth] at the last
     * and fuller by [belly] in between. [point] is the share of its length over which it opens from nothing at the first
     * (0: it starts blunt).
     */
    fun tape(xs: FloatArray, ys: FloatArray, count: Int, rootWidth: Float, tipWidth: Float, belly: Float, color: Color, alpha: Float, point: Float = 0f) {
        if (count < 2) return
        open(color)
        for (i in 0 until count) {
            val a = max(0, i - 1); val b = min(count - 1, i + 1)
            var dx = xs[b] - xs[a]; var dy = ys[b] - ys[a]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            dx /= len; dy /= len
            val w = wide(i.toFloat() / (count - 1), rootWidth, tipWidth, belly, point)
            row(xs[i], ys[i], -dy, dx, -w, w, alpha)
        }
        close()
    }

    /**
     * A round end of a band that reaches [half] to either side of ([x], [y]) and goes along ([dx], [dy]) there, which is one unit long:
     * the one it starts with, or the one it [ends] with.
     */
    fun cap(x: Float, y: Float, dx: Float, dy: Float, half: Float, alpha: Float, ends: Boolean) {
        for (i in 0 until CAP) {
            val turn = (if (ends) i + 1 else CAP - i) * (PI.toFloat() / 2 / CAP)
            val out = sin(turn) * half * (if (ends) 1f else -1f); val wide = cos(turn) * half
            row(x + dx * out, y + dy * out, -dy, dx, -wide, wide, alpha)
        }
    }

    /** An arrow's head, its point at ([x], [y]) and its two legs reaching [reach] to either side and [drop] down (or up, where that is less than nothing): a line with round ends and a round point. */
    fun chevron(x: Float, y: Float, reach: Float, drop: Float, width: Float, color: Color, alpha: Float) {
        val long = hypot(reach, drop); val half = width / 2
        val dx = reach / long; val dy = drop / long
        // where its two inner edges meet, and the outer one going round the point: each row there goes from the one to the other
        val inner = y + (if (drop > 0f) half else -half) * long / reach
        open(color)
        cap(x - reach, y + drop, dx, -dy, half, alpha, ends = false)
        row(x - reach, y + drop, dy, dx, -half, half, alpha)
        for (i in 0..CAP) {
            val turn = (i * 2f / CAP - 1f) * atan2(abs(drop), reach)
            val ox = x + sin(turn) * half; val oy = y - (if (drop > 0f) 1f else -1f) * cos(turn) * half
            val across = hypot(ox - x, oy - inner); val nx = (x - ox) / across; val ny = (inner - oy) / across
            if (drop > 0f) row(ox, oy, nx, ny, 0f, across, alpha) else row(x, inner, -nx, -ny, 0f, across, alpha)
        }
        row(x + reach, y + drop, -dy, dx, -half, half, alpha)
        cap(x + reach, y + drop, dx, dy, half, alpha, ends = true)
        close()
    }

    /** What lies between two lines of [count] points each, filled: from ([ax], [ay]) across to ([bx], [by]). */
    fun between(ax: FloatArray, ay: FloatArray, bx: FloatArray, by: FloatArray, count: Int, color: Color, alpha: Float) {
        open(color)
        var nx = 1f; var ny = 0f
        for (i in 0 until count) {
            val dx = bx[i] - ax[i]; val dy = by[i] - ay[i]
            val wide = hypot(dx, dy)
            if (wide > 0.01f) { nx = dx / wide; ny = dy / wide } // (where they meet, the way across is that of the row before)
            row(ax[i], ay[i], nx, ny, 0f, wide, alpha)
        }
        close()
    }

    /** Draws every band noted since the last time. */
    fun draw(scope: DrawScope) {
        if (joins > 0) { if (TRIANGLES) fill(scope) else outline(scope) }
        points = 0; joins = 0; begins.clear()
    }

    private fun fill(scope: DrawScope) {
        val some = room(points); val all = room(joins)
        val p = placesOf.getOrPut(some) { FloatArray(some * 2) }
        val c = colorsOf.getOrPut(some) { IntArray(some) }
        val o = orderOf.getOrPut(all) { ShortArray(all) }
        places.copyInto(p, 0, 0, points * 2); p.fill(places[points * 2 - 1], points * 2)
        colors.copyInto(c, 0, 0, points)
        order.copyInto(o, 0, 0, joins); o.fill(order[joins - 1], joins)
        scope.drawContext.canvas.strip(p, c, o)
    }

    private val path = Path()
    private fun outline(scope: DrawScope) {
        for ((n, from) in begins.withIndex()) {
            val to = if (n + 1 < begins.size) begins[n + 1] else points
            fun x(i: Int) = (places[i * 2] + places[i * 2 + 2]) / 2
            fun y(i: Int) = (places[i * 2 + 1] + places[i * 2 + 3]) / 2
            path.rewind(); path.moveTo(x(from), y(from))
            var i = from + ACROSS
            while (i < to) { path.lineTo(x(i), y(i)); i += ACROSS }
            i = to - ACROSS
            while (i >= from) { path.lineTo(x(i + 2), y(i + 2)); i -= ACROSS }
            path.close()
            val body = colors[from + (to - from) / ACROSS / 2 * ACROSS + 1]
            scope.drawPath(path, Color(body or (0xFF shl 24)), alpha = (body ushr 24) / 255f)
        }
    }
}

/** How far a ribbon reaches to either side, [along] (0 to 1) its length. See [Ribbons.tape]. */
internal fun wide(along: Float, rootWidth: Float, tipWidth: Float, belly: Float, point: Float): Float =
    (rootWidth + (tipWidth - rootWidth) * along) * (1f - belly / 2 + belly * sin(along * PI.toFloat() * 0.9f)) / 2f * (if (along < point) smooth(0f, point, along) else 1f)
