package app.skybounce.render

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// A frame is drawn from much the same colours, tints and gradients as the one before it. What takes time to work out, or has
// to be made in the drawing engine, is kept here from frame to frame.

private const val ROOM = 256
private val from = LongArray(ROOM)
private val to = LongArray(ROOM)
private val share = FloatArray(ROOM) { Float.NaN }
private val mixed = LongArray(ROOM)

/**
 * [a] on its way to [b], [k] of the way: what Compose's [lerp] gives, for use while a frame is drawn. That one goes by way of
 * another colour space, with roots and powers, and takes longer than drawing a picture does; here the last mixes are remembered.
 */
internal fun mix(a: Color, b: Color, k: Float): Color {
    val p = a.value.toLong(); val q = b.value.toLong()
    val at = (((p xor (q * 31) xor (k.toRawBits() * 0x1E3779B97F4A7C15L)) * 0x2545F4914F6CDD1DL) ushr 56).toInt()
    if (share[at] != k || from[at] != p || to[at] != q) { mixed[at] = lerp(a, b, k).value.toLong(); from[at] = p; to[at] = q; share[at] = k }
    return Color(mixed[at].toULong())
}

/** The last [room] things that were made, each for an [a] and a [b] of its own. The one longest out of use gives way to a new one. */
internal class Kept<T : Any>(private val room: Int) {
    private val a = LongArray(room)
    private val b = FloatArray(room) { Float.NaN }
    private val used = IntArray(room)
    private val things = arrayOfNulls<Any>(room)
    private var clock = 0

    @Suppress("UNCHECKED_CAST")
    fun find(a: Long, b: Float = 0f): T? {
        for (i in 0 until room) if (this.b[i] == b && this.a[i] == a) { used[i] = ++clock; return things[i] as T }
        return null
    }
    fun find(color: Color, b: Float = 0f): T? = find(color.value.toLong(), b)

    fun keep(a: Long, b: Float = 0f, thing: T): T {
        var at = 0
        for (i in 1 until room) if (used[i] < used[at]) at = i
        this.a[at] = a; this.b[at] = b; used[at] = ++clock; things[at] = thing
        return thing
    }
    fun keep(color: Color, b: Float = 0f, thing: T): T = keep(color.value.toLong(), b, thing)
}
