package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.skybounce.platform.letGo
import app.skybounce.platform.settled
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.round

/** The typeface of everything written in the sky: set by the screen, so that it matches the menus. */
object SkyLettering {
    var family: FontFamily? = null
        set(value) { if (field != value) { field = value; Lettering.forget() } }

    /** Everything is painted in the frame that first wants it, however long that takes: for a picture of one moment (the snapshots). */
    var atOnce = false
}

/**
 * What is written in the sky: the heights under the trampolines, the ruler at the side, the banners, what pops up over her.
 *
 * Each is painted once, its edge and all, and is a picture from then on. Drawn as letters, every one would have new letters
 * made for it at each size it goes through, and all of them change size on every frame while the view pulls back for a puzzle
 * or the Keeper; and a label with an edge is five drawings of its words a frame, where its picture is one.
 *
 * While the view moves, the pictures are drawn a little smaller or larger than they are. What is painted meanwhile is painted
 * for the size the view is on its way to, a few at a time, so that by the time it is still they are all exactly as sharp as letters.
 */
internal object Lettering {
    class Words(
        val text: String, val size: Float, val weight: FontWeight, val spacing: Float, val ink: Int, val edge: Int,
        /** Pixels of the picture to a world unit. */
        val scale: Float,
        val picture: ImageBitmap,
        /** How wide the words themselves are, in world units. */
        val width: Float,
    ) {
        var used = 0
        /** The colours last asked for, when those were not its own, and for how many frames they have been the same. */
        var asked = 0
        var since = 0
    }

    /** A picture that is being painted, one drawing of its words after another: first those of the edge, then the words themselves. */
    private class Begun(
        val text: String, val size: Float, val weight: FontWeight, val spacing: Float, val color: Color, val outline: Color?,
        val scale: Float, val laid: TextLayoutResult, val picture: ImageBitmap,
    ) {
        var left = if (outline != null) 5 else 1
        var used = 0
    }

    private val kept = ArrayList<Words>()
    private val begun = ArrayList<Begun>()
    private var frame = 0
    private var goal = 1f
    /** How many more pixels may be painted over in this frame. */
    private var room = 0
    /** Screen pixels from the left edge to where the coordinates of what is being drawn begin. */
    var left = 0f

    /** A frame begins, of a view that is on its way to [to] pixels to a world unit, or there already. */
    fun begin(to: Float) {
        frame++; goal = to; room = if (SkyLettering.atOnce) Int.MAX_VALUE else A_FRAME; left = 0f
        for (i in begun.indices.reversed()) if (frame - begun[i].used > 30) begun.removeAt(i).picture.letGo() // (it went out of view first)
    }

    fun forget() {
        for (w in kept) w.picture.letGo()
        for (b in begun) b.picture.letGo()
        kept.clear(); begun.clear()
    }

    /** The picture of [text] to draw now, or null if it has to wait for the next frame. */
    fun DrawScope.words(measurer: TextMeasurer, text: String, size: Float, weight: FontWeight, spacing: Float, color: Color, outline: Color?): Words? {
        val view = Shrink.scale
        val ink = color.toArgb(); val edge = outline?.toArgb() ?: 0
        var best: Words? = null; var least = Float.MAX_VALUE
        for (w in kept) {
            if (w.size != size || w.spacing != spacing || w.weight != weight || w.text != text) continue
            val other = max(apart(w.ink, ink), apart(w.edge, edge))
            // (never in the colours of another sky: a run on Earth may begin right after one on the Moon)
            if (other > ANOTHER) continue
            val off = abs(ln(w.scale / view)) + (if (other == 0) 0f else 1f + other / 10f)
            if (off < least) { least = off; best = w }
        }
        val found = best
        if (found != null) {
            found.used = frame
            val sized = abs(found.scale / goal - 1f) < SAME || abs(ln(found.scale / view)) <= abs(ln(goal / view))
            // (at dusk the colours change a little with every frame: they are followed in steps, and to the end)
            val asked = ink * 31 + edge
            if (found.asked == asked) found.since++ else { found.asked = asked; found.since = 0 }
            val other = max(apart(found.ink, ink), apart(found.edge, edge))
            val coloured = other == 0 || other <= NEAR && found.since < SETTLED && !SkyLettering.atOnce
            // (a picture that will do a little longer waits for a frame with little else to paint)
            if (sized && coloured || room < A_FRAME * 3 / 4) return found
        }
        val new = paint(measurer, text, size, weight, spacing, color, outline) ?: return found
        new.used = frame; keep(new)
        return new
    }

    private fun keep(words: Words) {
        if (kept.size >= ROOM) {
            var at = 0
            for (i in 1 until kept.size) if (kept[i].used < kept[at].used) at = i
            // (not one that is on the screen)
            if (frame - kept[at].used > 4) { kept[at].picture.letGo(); kept[at] = words; return }
        }
        kept += words
    }

    /** Paints as much of the picture of [text] as this frame has room for, and gives it back once it is finished. */
    private fun DrawScope.paint(measurer: TextMeasurer, text: String, size: Float, weight: FontWeight, spacing: Float, color: Color, outline: Color?): Words? {
        var b = begun.firstOrNull { it.size == size && it.spacing == spacing && it.weight == weight && it.scale == goal && it.text == text }
        if (b == null) {
            if (room <= 0) return null
            val style = TextStyle(outline ?: color, fontFamily = SkyLettering.family, fontSize = size.toSp(), fontWeight = weight, letterSpacing = if (spacing == 0f) 0.sp else spacing.toSp())
            val laid = measurer.measure(text, style, softWrap = false, maxLines = 1)
            val w = ceil((laid.size.width + size * 0.2f) * goal).toInt().coerceAtLeast(1)
            val h = ceil((laid.size.height + size * 0.2f) * goal).toInt().coerceAtLeast(1)
            b = Begun(text, size, weight, spacing, color, outline, goal, laid, ImageBitmap(w, h)).also { begun += it }
        }
        b.used = frame
        val w = b.picture.width; val h = b.picture.height; val laid = b.laid
        if (room > 0) CanvasDrawScope().draw(this, layoutDirection, Canvas(b.picture), Size(w.toFloat(), h.toFloat())) {
            scale(goal, goal, Offset.Zero) {
                val x = w / goal / 2 - laid.size.width / 2f; val y = h / goal / 2 - laid.size.height / 2f
                while (b.left > 0 && room > 0) {
                    room -= w * h
                    val n = --b.left
                    if (n == 0) drawText(laid, b.color, Offset(x, y)) else {
                        // the edge is the words four times over, each a little to one side
                        // (by whole pixels for large words: letters that fall between them have to be made again, and large ones are slow to make)
                        val pixels = size * 0.075f * goal
                        val o = (if (pixels < 3f) pixels else round(pixels)) / goal
                        drawText(laid, b.outline!!, Offset(x + (if (n % 2 == 0) -o else o), y + (if (n > 2) -o else o)))
                    }
                }
            }
        }
        if (b.left > 0) return null
        begun.remove(b)
        return Words(text, size, weight, spacing, b.color.toArgb(), b.outline?.toArgb() ?: 0, goal, b.picture.settled(), laid.size.width.toFloat())
    }

    /** How far apart two colours are, in the channel in which they differ most (0 to 255). */
    private fun apart(a: Int, b: Int): Int {
        if (a == b) return 0
        var most = 0
        for (k in 0..24 step 8) most = max(most, abs((a ushr k and 0xFF) - (b ushr k and 0xFF)))
        return most
    }

    /** Sizes closer than this are the same: over the width of a banner it is less than half a pixel. */
    const val SAME = 0.0005f
    /** Colours this close are taken for the same while they change; and beyond this, for those of another sky. */
    private const val NEAR = 12
    private const val ANOTHER = 60
    /** Frames after which colours that have stopped changing are taken to have come to rest. */
    private const val SETTLED = 60
    private const val ROOM = 72
    /** What a frame may paint. (A banner on a phone is some 60,000 pixels, painted over five times: it takes three frames.) */
    private const val A_FRAME = 100_000
}

/**
 * Words in the sky, [size] world units high. [align]: -1 = they begin at [x], 0 = their middle is there, 1 = they end there; [y] is their
 * middle. They are shown [pop] times as large, for a word that swells. Gives back how wide they are, or 0 if they were not drawn.
 */
internal fun DrawScope.label(
    f: Frame, text: String, x: Float, y: Float, size: Float, color: Color, align: Int = 0,
    weight: FontWeight = FontWeight.Bold, spacing: Float = 0f, outline: Color? = null, alpha: Float = 1f, pop: Float = 1f,
): Float {
    val view = Shrink.scale
    if (alpha <= 0f || view <= 0f || RenderDebug.off(RenderDebug.TEXT)) return 0f
    val words = with(Lettering) { words(f.text, text, size, weight, spacing, color, outline) } ?: return 0f
    val middle = x - align * words.width / 2f
    // (at rest it lies exactly on the screen's pixels, as letters do, so that it is as sharp)
    val s = view / words.scale * (if (pop < 1.005f) 1f else pop)
    val still = abs(s - 1f) < Lettering.SAME
    val step = (if (still) 1f else s) / view
    fun on(at: Float, pixels: Int, from: Float) = (at - pixels * step / 2f).let { if (still) (round(it * view + from) - from) / view else it }
    val picture = words.picture
    withTransform({ translate(on(middle, picture.width, Lettering.left), on(y, picture.height, 0f)); scale(step, step, Offset.Zero) }) {
        drawImage(picture, alpha = alpha.coerceAtMost(1f), filterQuality = FilterQuality.Low)
    }
    return words.width
}
