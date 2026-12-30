package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import app.skybounce.game.Particle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Small vapour and fire, from Blender (art/blender/air_*.py and fire.py): the dust her feet knock up, the ring that runs out
// over a mat, the cloud things of the puzzles, the tails of the meteors and the flame of the Keeper's jetpack.

/** [puffs], and all of the cloud things but [launcherGold] and [seesawWood], take their light live (see [Light]). */
class AirArt(
    /** Three puffs, a row each, in 8 steps from bursting out to gone. */
    val puffs: ImageBitmap,
    /** A ring of vapour seen from above, in 8 steps: only how solid it is. */
    val ring: ImageBitmap,
    val launcherBase: ImageBitmap, val launcherPlate: ImageBitmap, val launcherSpring: ImageBitmap, val launcherGold: ImageBitmap,
    val seesawWood: ImageBitmap, val seesawCushions: ImageBitmap, val seesawRock: ImageBitmap,
    /** Two tails and a flame, 12 steps of a loop each. Red is how hot it is there and green how much light falls on it; the game colours both. */
    val tails: List<ImageBitmap>, val jet: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = listOf(puffs, ring, launcherBase, launcherPlate, launcherSpring, launcherGold, seesawWood, seesawCushions, seesawRock, jet) + tails
}

/** This light on something of the colour [c]. */
internal fun Light.dyed(c: Color): Light {
    fun Color.by(o: Color) = Color(red * o.red, green * o.green, blue * o.blue)
    return Light(sun.by(c), sky.by(c), below.by(c), dim.by(c), air)
}

/**
 * A puff of dust or smoke: it bursts out, opens and thins away, in the light of the hour. No two together look alike: each has
 * a tilt and a flatness of its own, and is somewhere else in its life. Low along a mat it lies [flat].
 */
internal fun DrawScope.drawPuff(f: Frame, q: Particle, y: Float, width: Float, alpha: Float, white: ColorFilter, flat: Float = 1f) {
    val step = min(7, (((1f - q.life.coerceIn(0f, 1f)) * 0.88f + 0.04f * (q.look % 4)) * 8f).toInt())
    cell(
        f.art.air.puffs, 8, 3, q.look % 3 * 8 + step, q.x, y, width * (0.8f + 0.14f * (q.look % 4)), sin(q.look * 1.7f) * 0.9f,
        scaleY = flat * (0.86f + 0.09f * (q.look % 3)), alpha = alpha, filter = if (q.color == Color.White) white else f.light.dyed(q.color).on(0.05f),
    )
}

/** How far out the ring runs in its cell, as a share of the cell's width. */
private const val RING_OUT = 0.36f
/** A ring of vapour running out over a mat, or round something that has burst: each step fades into the next, so that it opens smoothly. */
internal fun DrawScope.drawAirRing(f: Frame, q: Particle, y: Float, alpha: Float) {
    val at = (1f - q.life.coerceIn(0f, 1f)) * 7f
    val step = min(6, at.toInt()); val part = at - step
    val color = if (q.color == Color.White) f.light.pale else q.color
    val filter = ColorFilter.tint(color, BlendMode.SrcIn)
    withTransform({ translate(q.x, y); rotate(q.angle * RAD, Offset.Zero); scale(1f, q.flat, Offset.Zero) }) {
        val wide = q.r / RING_OUT
        val turn = q.look * 0.4f
        cell(f.art.air.ring, 4, 2, step, 0f, 0f, wide, turn, alpha = alpha * (1f - part), filter = filter)
        cell(f.art.air.ring, 4, 2, step + 1, 0f, 0f, wide, turn, alpha = alpha * part, filter = filter)
    }
}

/**
 * The colours of something burning: [shade] where neither heat nor light reaches, [lit] in full light, and what a full [hot] heart
 * adds to either, each as red, green and blue. A channel that is full stays full, which is what whitens the hottest parts.
 */
internal class Fire(shade: FloatArray, lit: FloatArray, hot: FloatArray) {
    val filter: ColorFilter = ColorFilter.colorMatrix(
        ColorMatrix(FloatArray(20) { i ->
            val c = i / 5
            if (c == 3) (if (i == 18) 1f else 0f) else when (i % 5) { 0 -> hot[c]; 1 -> lit[c] - shade[c]; 4 -> shade[c] * 255f; else -> 0f }
        }),
    )
}
/** The tails of the four rocks (see [METEOR_ART]): the Moon's grey one leaves pale dust, two burn, and Europa's leaves ice. */
private val METEOR_FIRE = listOf(
    Fire(floatArrayOf(0.68f, 0.54f, 0.57f), floatArrayOf(1f, 0.9f, 0.74f), floatArrayOf(0.42f, 0.12f, -0.24f)),
    Fire(floatArrayOf(0.66f, -0.14f, -0.52f), floatArrayOf(0.96f, 0.0f, -0.44f), floatArrayOf(0.4f, 0.94f, 1.06f)),
    Fire(floatArrayOf(0.68f, 0.35f, 0.33f), floatArrayOf(1f, 0.79f, 0.57f), floatArrayOf(0.4f, 0.1f, -0.16f)),
    Fire(floatArrayOf(0.52f, 0.68f, 0.9f), floatArrayOf(0.95f, 1f, 1f), floatArrayOf(0.25f, 0.16f, 0.06f)),
)
private val JET_FIRE = Fire(floatArrayOf(0.82f, 0.06f, -0.64f), floatArrayOf(0.92f, 0.1f, -0.54f), floatArrayOf(0.4f, 0.9f, 1.34f))
private val FLAME_GLOW = Color(0xFFFF7A2E)
private val FLAME_WARM = Color(0xFFFFA63E)

/** A loop of 12 steps at [at] (0 to 1), each step coming up over the one before, so that it streams instead of stepping. */
private fun DrawScope.stream(sheet: ImageBitmap, cols: Int, rows: Int, at: Float, cx: Float, cy: Float, width: Float, tall: Float, alpha: Float, fire: Fire, flip: Boolean = false) {
    val k = wrap(at, 1f) * 12f
    val step = k.toInt() % 12
    val scaleY = tall / (width * (sheet.height / rows) / (sheet.width / cols))
    val scaleX = if (flip) -1f else 1f
    cell(sheet, cols, rows, step, cx, cy, width, scaleX = scaleX, scaleY = scaleY, alpha = alpha, filter = fire.filter)
    cell(sheet, cols, rows, (step + 1) % 12, cx, cy, width, scaleX = scaleX, scaleY = scaleY, alpha = alpha * (k - k.toInt()), filter = fire.filter)
}

/**
 * The blaze round a rock of the [kind] of [METEOR_ART], [width] wide, its middle at (0, 0), falling straight down (the caller turns
 * it to the slant): the stream meets the rock in front, parts round it and is torn away behind. [push] is how hard it falls (1 is
 * usual), [seed] sets it apart from the others.
 */
internal fun DrawScope.drawTail(f: Frame, kind: Int, width: Float, push: Float, seed: Float, alpha: Float) {
    val sheet = f.art.air.tails[if (kind == 1) 0 else 1] // (the first burns: it is the black rock's; the other is of dust and ice)
    val fire = METEOR_FIRE[kind]
    // it is never the same length twice running: a flame in such a wind cracks like a flag
    val lash = push * (1f + 0.07f * sin(f.t * 31f + seed) + 0.05f * sin(f.t * 47f + seed * 1.7f))
    glow(0f, -width * 0.1f, width * 0.95f, BOW[kind], 0.28f * BOW_LIGHT[kind] * alpha)
    // two streams, one long and thin behind the other, at paces that do not meet: so no loop is seen to come round
    val wide = width * TAIL_WIDE
    fun part(w: Float, long: Float, at: Float, a: Float, flip: Boolean) { val tall = w * 2f * long; stream(sheet, 6, 2, at, 0f, -tall * TAIL_FOOT, w, tall, a, fire, flip) }
    part(wide * 0.8f, 1.2f * lash, f.t * 3.7f + seed * 0.61f, 0.3f * alpha, true)
    part(wide, 0.86f + 0.1f * lash, f.t * 2.8f + seed * 0.37f, 0.58f * alpha, false)
    // sparks torn off its shoulders: too fast to be dots
    val color = TAIL_SPARK[kind]
    for (k in 0 until if (kind == 1) 9 else 6) {
        val q = wrap(f.t * (1.7f + 0.23f * (k % 5)) + k * 0.618f + seed * 0.013f, 1f)
        val side = sin(k * 2.4f + seed)
        val x = side * width * (0.54f - 0.1f * q + 0.14f * sin(k * 5.1f + seed))
        val y = width * (0.2f - q * (1.5f + 0.9f * q) * push)
        streak(x, y, -side * 0.07f, -1f, 7f + 14f * q, 2.6f - 1.2f * q, color, 0.75f * min(1f, 6f * q) * min(1f, (1f - q) * 2f) * alpha)
    }
}

/** The glow on the side of the rock that meets the air, over the rock itself: as [drawTail], for the same rock. */
internal fun DrawScope.drawBow(f: Frame, kind: Int, width: Float, seed: Float, alpha: Float) {
    val beat = 0.85f + 0.15f * sin(f.t * 39f + seed)
    withTransform({ translate(0f, width * 0.43f); scale(1f, 0.42f, Offset.Zero) }) { glow(0f, 0f, width * 0.52f, BOW[kind], BOW_LIGHT[kind] * beat * alpha) }
}
private const val TAIL_WIDE = 1.36f // (a cell is 192 by 384 for a rock 130 across, and a little of the shell in front is behind the rock...)
private const val TAIL_FOOT = 0.5f - 92f / 384f // (...whose middle is 92 from the bottom)
private val TAIL_SPARK = listOf(Color(0xFFFFF3DC), Color(0xFFFFE08A), Color(0xFFFFCB9A), Color(0xFFE2F6FF))
private val BOW = listOf(Color(0xFFFFD9A0), Color(0xFFFF8A2A), Color(0xFFFF9A55), Color(0xFFD5F3FF))
private val BOW_LIGHT = floatArrayOf(0.26f, 0.5f, 0.34f, 0.3f)

/** The flame of the Keeper's jetpack in play, from its nozzle at ([x], [y]), [power] 0 to 1. (The Dash's end scenes have the older [jetFlame].) */
internal fun DrawScope.drawJet(jet: ImageBitmap, x: Float, y: Float, power: Float, time: Float) {
    if (power <= 0.02f) return
    glow(x, y + 20f, 40f, FLAME_GLOW, 0.35f * power)
    glow(x, y + 7f, 16f, FLAME_WARM, 0.6f * power)
    val tall = 81f * (0.35f + 0.65f * power)
    stream(jet, 12, 1, time * 2.5f, x, y - 1f + tall * (0.5f - 14f / 224f), 26f * (0.6f + 0.4f * power), tall, min(1f, power * 2.2f), JET_FIRE)
}
