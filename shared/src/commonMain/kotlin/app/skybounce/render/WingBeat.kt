package app.skybounce.render

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A bird of the background life: how its pictures fit together (the body from the side, and one wing lying flat,
 * see art/build.mjs) and how it flies. Lengths are shares of the length of its body.
 */
internal class Bird(
    /** Where the wings join the body, as a share of its picture: the near one, and how far ahead the far one is. */
    val shoulderX: Float, val shoulderY: Float,
    /** The length of a wing, and how broad it is beside the way it was painted. */
    val wing: Float, val breadth: Float,
    /** How many strips a wing is bent into: few for a bird that is only ever small. */
    val strips: Int,
    /** How far the wings swing to either side of level (radians). */
    val swing: Float,
    /** How high the wings are held in a glide (radians). */
    val held: Float,
    /** How far the tip of a wing trails behind its shoulder in a beat (radians of the beat). */
    val trail: Float,
)

internal val SWALLOW = Bird(0.69f, 0.36f, wing = 0.80f, breadth = 0.80f, strips = 7, swing = 0.92f, held = 0.22f, trail = 0.7f)
internal val GOOSE = Bird(0.54f, 0.32f, wing = 0.84f, breadth = 0.95f, strips = 8, swing = 0.74f, held = 0.25f, trail = 1f)
internal val HAWK = Bird(0.655f, 0.34f, wing = 1.02f, breadth = 1f, strips = 12, swing = 0.84f, held = 0.46f, trail = 1.15f)
internal val BIRDS = listOf(SWALLOW, GOOSE, HAWK)

// The view of it: the bird flies a little toward us (so that its far wing shows ahead of it), from a little below.
private val YAW_COS = cos(0.5f)
private val YAW_SIN = sin(0.5f)
private val TILT_COS = cos(0.09f)
private val TILT_SIN = sin(0.09f)
/** The joint in the picture of a wing, as shares of its width: from its right-hand edge, and down from its leading edge. */
private const val JOINT_X = 0.05f
private const val JOINT_Y = 0.057f
/** The least that is seen of a strip of wing that is edge-on: the thickness of its feathers, as a share of its breadth. */
private const val EDGE_ON = 0.05f

private val wingPaint = Paint().apply { filterQuality = FilterQuality.Medium }
private val wingMatrix = Matrix()

/**
 * One bird with its wings beating. Each wing is the flat picture bent along its length, in three dimensions: it turns
 * about the shoulder with the tip trailing behind the stroke, twists into it, and is folded back on the way up. Seen
 * from the side it shows its pale underside when raised and its back when lowered. The far wing is drawn first, then
 * the body, then the near wing.
 *
 * The strips of a wing overlap by a hair to leave no gaps, so a bird is drawn solid: [filter] may colour it.
 *
 * @param parts its pictures: the body, the upper side of the wing and the underside
 * @param beat the phase of the beat: 0 with the wings at the top, half a turn later at the bottom
 * @param effort 0 = gliding on set wings, 1 = beating fully; in between, shallower beats
 * @param roll how far it leans over, showing more of one wing and less of the other (radians)
 */
internal fun DrawScope.drawBird(
    parts: List<ImageBitmap>, bird: Bird, cx: Float, cy: Float, length: Float, beat: Float, effort: Float,
    rotation: Float = 0f, roll: Float = 0f, flip: Boolean = false, filter: ColorFilter? = null,
) {
    val body = parts[0]
    if (body.width <= 2) return
    val k = length / body.width
    val phase = beat - 0.2f * cos(beat) // down faster than up
    // it is carried up by the stroke down and sinks a little on the way back
    val lift = cos(phase) * length * 0.045f * effort
    drawIntoCanvas { canvas ->
        wingPaint.colorFilter = filter
        canvas.save()
        canvas.translate(cx, cy + lift)
        if (rotation != 0f) canvas.rotate(rotation * RAD)
        if (flip) canvas.scale(-1f, 1f)
        val x = (bird.shoulderX - 0.5f) * length
        val y = (bird.shoulderY - 0.5f) * body.height * k
        drawWing(canvas, parts, bird, -1f, x + length * 0.03f, y - length * 0.014f, length, phase, effort, roll)
        canvas.save()
        canvas.scale(k, k)
        canvas.translate(-body.width / 2f, -body.height / 2f)
        val whole = IntSize(body.width, body.height)
        canvas.drawImageRect(body, IntOffset.Zero, whole, IntOffset.Zero, whole, wingPaint)
        canvas.restore()
        drawWing(canvas, parts, bird, 1f, x, y, length, phase, effort, roll)
        canvas.restore()
        wingPaint.colorFilter = null
    }
}

/** One wing, from the shoulder at ([x0], [y0]): [side] is 1 for the one nearer to us and -1 for the far one. */
private fun drawWing(canvas: Canvas, parts: List<ImageBitmap>, bird: Bird, side: Float, x0: Float, y0: Float, length: Float, phase: Float, effort: Float, roll: Float) {
    val over = parts[1]
    if (over.width <= 2) return
    val jointX = over.width * (1f - JOINT_X)
    val jointY = over.width * JOINT_Y
    val step = 1f / bird.strips
    val span = bird.wing * length
    val scale = span / jointX // from the picture to the view
    var x = 0f; var y = 0f; var z = 0f
    val rise = sin(phase - 0.35f).let { if (it < 0f) -it else 0f } // on its way up
    val drive = sin(phase - 0.2f)
    for (i in 0 until bird.strips) {
        val s = (i + 0.5f) * step
        // how high this part of the wing points: held up with its tips curled in a glide; in a beat the tip trails the shoulder
        val glide = bird.held * (1f - 1.09f * s + 1.35f * s * s)
        val stroke = cos(phase - bird.trail * s * s - 0.15f * s) * (0.95f + 0.36f * s) * bird.swing
        val up = glide * (1f - 0.75f * effort) + stroke * effort + side * roll
        // how far it is swept back: from the wrist outward, more so when it is folded on the way up
        val sweep = 0.1f + 0.28f * max(0f, s - 0.45f) + 0.75f * max(0f, s - 0.35f) * rise * effort
        val twist = -0.05f - 0.42f * s * drive * effort
        val upCos = cos(up); val upSin = sin(up)
        val sweepCos = cos(sweep); val sweepSin = sin(sweep)
        // the direction along the wing, and the one across it (from its leading edge to its trailing one)
        val dx = -YAW_SIN * side * upCos * sweepCos - YAW_COS * sweepSin
        val dy = upSin * sweepCos
        val dz = YAW_COS * side * upCos * sweepCos - YAW_SIN * sweepSin
        val back = cos(twist) * sweepCos; val turn = sin(twist)
        val ax = -YAW_COS * back + YAW_SIN * side * upSin * turn
        val ay = upCos * turn
        val az = -YAW_SIN * back - YAW_COS * side * upSin * turn
        // the same, as they are seen
        val alongX = dx; val alongY = -(dy * TILT_COS + dz * TILT_SIN)
        var acrossX = ax; var acrossY = -(ay * TILT_COS + az * TILT_SIN)
        var facing = alongY * acrossX - alongX * acrossY
        val seen = sqrt(alongX * alongX + alongY * alongY)
        if (seen > 0.01f) {
            if (abs(facing) < EDGE_ON * seen) {
                // turned edge-on it would be a needle as long as the wing is broad, or nothing: it is a thin edge instead
                val sign = if (facing < 0f) -1f else 1f
                val lean = (acrossX * alongX + acrossY * alongY) / (seen * seen) * 0.25f
                acrossX = sign * EDGE_ON * alongY / seen + lean * alongX
                acrossY = -sign * EDGE_ON * alongX / seen + lean * alongY
                facing = sign * EDGE_ON * seen
            }
            val img = if (facing * side < 0f) over else parts[2]
            val right = (jointX * (1f - i * step)).toInt()
            val left = (jointX * (1f - (i + 1) * step)).toInt()
            // it reaches a hair under the strip before it, further where it is seen foreshortened
            val lap = min((right - left).toFloat(), ceil(1.2f / max(0.02f, seen * scale))).toInt().coerceAtLeast(1)
            val to = if (i == 0) img.width else min(img.width, right + lap)
            val from = max(0, left)
            val m = wingMatrix.values
            m[0] = -alongX * scale; m[1] = -alongY * scale
            m[4] = acrossX * scale * bird.breadth; m[5] = acrossY * scale * bird.breadth
            m[12] = x0 + x * span; m[13] = y0 - (y * TILT_COS + z * TILT_SIN) * span
            canvas.save()
            canvas.concat(wingMatrix)
            canvas.translate(right - jointX * (1f - i * step), -jointY)
            canvas.drawImageRect(img, IntOffset(from, 0), IntSize(to - from, img.height), IntOffset(from - right, 0), IntSize(to - from, img.height), wingPaint)
            canvas.restore()
        }
        x += dx * step; y += dy * step; z += dz * step
    }
}

/** How long the hawk glides and beats before it does so again (seconds), and how many times it beats in a second. */
private const val HAWK_SPELL = 5.4f
private const val HAWK_BEATS = 1.9f

/**
 * The hawk soaring: gliding on set wings along a slow curve ([curve], an angle) and leaning into it. Every five seconds
 * or so it takes a few slow beats: from the glide up into the first, a whole number of them, and out into the glide again.
 */
internal fun DrawScope.drawHawk(parts: List<ImageBitmap>, x: Float, y: Float, length: Float, t: Float, curve: Float, flip: Boolean, filter: ColorFilter?) {
    val spell = floor(t / HAWK_SPELL)
    val into = t - spell * HAWK_SPELL
    val beating = (2 + (spell.toInt() * 7 + 1).mod(3)) / HAWK_BEATS
    val effort = smooth(0f, 0.2f, into) * (1f - smooth(beating - 0.24f, beating, into))
    drawBird(
        parts, HAWK, x, y + sin(curve) * length * 0.32f, length, (into * HAWK_BEATS - 0.25f) * TAU, effort,
        rotation = cos(curve) * (if (flip) -0.13f else 0.13f), roll = sin(curve + 0.7f) * 0.16f, flip = flip, filter = filter,
    )
}

/** Every bird through a glide and one whole beat, large and as small as it is in play. For checking them by eye (Snapshots.kt). */
fun DrawScope.drawBirdSheet(art: GameArt) {
    BIRDS.forEachIndexed { n, bird ->
        val parts = art.birds[n]
        val top = 110f + n * 330f
        for (i in 0 until 3) drawBird(parts, bird, 110f + i * 190f, top, 120f, 0f, 0f, roll = (i - 1) * 0.16f, rotation = (i - 1) * 0.13f)
        for (i in 0 until 8) drawBird(parts, bird, 680f + i * 60f, top, if (n == 2) 62f else if (n == 1) 34f else 26f, i / 8f * TAU, 1f, flip = i % 2 == 1, filter = haze(i / 8f))
        for (i in 0 until 12) drawBird(parts, bird, 80f + i * 92f, top + 170f, 74f, i / 12f * TAU, 1f)
    }
    // the hawk from its glide through its beats and back
    for (i in 0 until 26) drawHawk(art.birds[2], 70f + (i % 13) * 86f, 1090f + (i / 13) * 130f, 62f, i * 0.066f, 0f, false, null)
}

private val hazes = arrayOfNulls<ColorFilter>(17)

/** The air between us and the birds: a little of the sky's own light over them, cooler and deeper the darker it is ([dusk], 0..1). */
internal fun haze(dusk: Float): ColorFilter {
    val n = (dusk.coerceIn(0f, 1f) * 16f + 0.5f).toInt()
    return hazes[n] ?: ColorFilter.tint(lerp(Color(0xFFF6E6CC).copy(alpha = 0.13f), Color(0xFF5A6598).copy(alpha = 0.42f), n / 16f), BlendMode.SrcAtop).also { hazes[n] = it }
}
