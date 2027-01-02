package app.skybounce.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import app.skybounce.game.Palette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

// What marks a height in the sky: the gates between skies, the ribbon at her best, the scale at the side and the
// edges of the playfield.

// ---------------------------------------------------------------- gates

/** One world's bunting: its three cloths, and the light in its lanterns. */
private class Bunting(val cloths: List<Color>, val lamp: Color)
private val BUNTING = listOf(
    Bunting(listOf(Color(0xFFF6E7C3), Color(0xFFE79A35), Color(0xFF3F7F76)), Color(0xFFFFC766)),
    Bunting(listOf(Color(0xFFF6EBD2), Color(0xFFE0A548), Color(0xFF3C5C9E)), Color(0xFFBFDCFF)),
    Bunting(listOf(Color(0xFFEDEFF4), Color(0xFF8FA3BF), Color(0xFF56688A)), Color(0xFFE4F0FF)),
    Bunting(listOf(Color(0xFFF7E2BE), Color(0xFFDB6A34), Color(0xFF9C3A22)), Color(0xFFFFB457)),
    Bunting(listOf(Color(0xFFF5E3C0), Color(0xFFD98A3D), Color(0xFF7A4159)), Color(0xFFFFB95E)),
    Bunting(listOf(Color(0xFFF4FBFD), Color(0xFF86CFDC), Color(0xFF3F8A97)), Color(0xFFB4F2FF)),
)
private const val FLAGS = 13
/** Where the posts stand, from each side of the playfield; how tall they are; and where on them the rope is tied: down from the top, and in from the middle. */
private const val POST_IN = 47f
private const val POST_TALL = 282f
private const val POST_RING = 0.277f
private const val POST_REACH = 25f
private const val POST_LAMP = 0.17f

/**
 * A gate stands at every zone boundary (each 2,000 m), in the style of the world beyond it. Landing beyond it pays stars;
 * the gate into another world pays more, and its lanterns burn brighter. Gates already passed fade back. The posts are
 * painted; the rope and its flags hang between them and stir in whatever wind there is.
 */
internal fun DrawScope.drawGates(f: Frame) {
    val run = f.c.run
    val first = (f.meters / f.zoneMeters).toInt()
    for (n in first..first + 1) {
        if (n < 1) continue
        val y = f.sy(-n * f.zoneMeters * 10f)
        if (y < -290f || y > f.h + 60f) continue
        val zone = run.zoneIdOfSlot(n)
        val world = run.worldOfZone(zone)
        val post = f.art.gatePosts[world % f.art.gatePosts.size]
        if (post.width <= 2) return
        val newWorld = world != run.worldOfZone(run.zoneIdOfSlot(n - 1))
        val passed = run.zoneSlot() >= n
        val a = if (passed) 0.45f else 1f
        val bunting = BUNTING[world % BUNTING.size]
        val top = y - 36f
        val width = POST_TALL * post.width / post.height
        val air = f.light.distance(0.13f, Color.White) // (behind the trampolines, so with a little air before them)
        val lit = (if (newWorld && !passed) 1.5f else 1f) * a
        for (side in 0..1) {
            val x = if (side == 0) POST_IN else f.w - POST_IN
            val flicker = 0.92f + 0.08f * sin(f.t * 5.1f + side * 2f) * sin(f.t * 3.3f + side)
            val lamp = top + POST_TALL * POST_LAMP
            glow(x, lamp, 74f, bunting.lamp, 0.42f * lit * flicker)
            sprite(post, x, top + POST_TALL / 2, width, alpha = a, colorFilter = air)
            glow(x, lamp, 24f, bunting.lamp, 0.4f * lit * flicker)
        }
        drawBunting(f, bunting, POST_IN + POST_REACH, f.w - POST_IN - POST_REACH, top + POST_TALL * POST_RING, a)
        val name = if (newWorld) run.cfg.worlds[world].name else run.zoneName(run.slotStartLevel(n))
        label(f, name, f.w / 2, y - 14f, 12f, f.ink, weight = FontWeight.ExtraBold, spacing = 1.6f, outline = f.halo, alpha = a * 0.9f)
        val reward = if (newWorld) run.cfg.worldStars else run.cfg.gateStars
        if (!passed) {
            sprite(f.art.star, f.w / 2 - 22f, y - 34f, 13f)
            label(f, "+$reward", f.w / 2 - 12f, y - 34f, 11f, Palette.amber, align = -1, weight = FontWeight.ExtraBold, outline = Color.White)
        }
    }
}

/** A rope with flags from ([x0], [y]) to ([x1], [y]). Each flag swings from the rope and curls at its tip; the side away from the sun is in shade. */
private fun DrawScope.drawBunting(f: Frame, bunting: Bunting, x0: Float, x1: Float, y: Float, alpha: Float) {
    val scene = f.c.scene
    val t = f.t
    val wind = (scene.breeze / 60f).coerceIn(-1f, 1f)
    fun rope(u: Float): Float = y + 34f * 4f * u * (1f - u) + sin(t * 1.1f + u * 5f) * 1.6f * sin(u * PI.toFloat())
    val shade = mix(f.light.dim, Color(0xFF2B2440), 0.55f)
    // the rope: a dark strand with a light one along its top
    for (i in 0..ROPE) { val u = i / ROPE.toFloat(); ropeX[i] = x0 + (x1 - x0) * u; ropeY[i] = rope(u) }
    Ribbons.tape(ropeX, ropeY, ROPE + 1, 2.6f, 2.6f, 0f, Color(0xFF6B4A2C), alpha)
    Ribbons.tape(ropeX, ropeY, ROPE + 1, 1.1f, 1.1f, 0f, Color(0xFFEBCB93), 0.85f * alpha)
    for (i in 0 until FLAGS) {
        val u = (i + 1f) / (FLAGS + 1f)
        val half = 0.0165f
        val ax = x0 + (x1 - x0) * (u - half); val ay = rope(u - half)
        val bx = x0 + (x1 - x0) * (u + half); val by = rope(u + half)
        val beat = sin(t * 2.3f + i * 0.9f)
        val long = 26f
        // the tip: down, carried along by the wind, and up a little as it is
        val tx = (ax + bx) / 2 + wind * 14f + beat * (2.2f + 3f * abs(wind))
        val ty = (ay + by) / 2 + long - abs(wind) * 5f
        val bend = beat * 2.4f + wind * 5f
        val color = bunting.cloths[i % bunting.cloths.size]
        curve(leftX, leftY, ax, ay, (ax + tx) / 2 - bend, (ay + ty) / 2, tx, ty)
        curve(rightX, rightY, bx, by, (bx + tx) / 2 - bend, (by + ty) / 2, tx, ty)
        Ribbons.between(leftX, leftY, rightX, rightY, CURVE, color, alpha)
        // its left part turns away from the sun, more of it the more it swings that way
        val fold = 0.36f + 0.16f * sin(t * 2.3f + i * 0.9f + 1.2f)
        val fx = ax + (bx - ax) * fold; val fy = ay + (by - ay) * fold
        curve(foldX, foldY, fx, fy, (fx + tx) / 2 - bend * 0.4f, (fy + ty) / 2, tx, ty)
        Ribbons.between(leftX, leftY, foldX, foldY, CURVE, shade, 0.3f * alpha)
        // and light catches its other edge and its hem
        Ribbons.tape(rightX, rightY, CURVE, 1f, 1f, 0f, Color.White, 0.45f * alpha)
        hemX[0] = ax - 0.9f; hemY[0] = ay + 0.8f; hemX[1] = bx + 0.9f; hemY[1] = by + 0.8f
        Ribbons.tape(hemX, hemY, 2, 2.4f, 2.4f, 0f, mix(color, Color(0xFF3A2A20), 0.35f), alpha)
    }
    Ribbons.draw(this)
}

private const val ROPE = 20
private val ropeX = FloatArray(ROPE + 1)
private val ropeY = FloatArray(ROPE + 1)
/** Points along a side of a flag. */
private const val CURVE = 6
private val leftX = FloatArray(CURVE)
private val leftY = FloatArray(CURVE)
private val rightX = FloatArray(CURVE)
private val rightY = FloatArray(CURVE)
private val foldX = FloatArray(CURVE)
private val foldY = FloatArray(CURVE)
private val hemX = FloatArray(2)
private val hemY = FloatArray(2)

/** Fills [xs] and [ys] with points along the curve from ([ax], [ay]) to ([bx], [by]) that is drawn towards ([cx], [cy]). */
private fun curve(xs: FloatArray, ys: FloatArray, ax: Float, ay: Float, cx: Float, cy: Float, bx: Float, by: Float) {
    for (i in xs.indices) {
        val u = i / (xs.size - 1f); val p = (1 - u) * (1 - u); val q = 2 * u * (1 - u); val r = u * u
        xs[i] = ax * p + cx * q + bx * r; ys[i] = ay * p + cy * q + by * r
    }
}

// ---------------------------------------------------------------- the ribbon at her best

private const val RIBBON_STEPS = 26
private val RIBBON_DEEP = Color(0xFFB9722A)
private val RIBBON_LIT = Color(0xFFFFE9AE)

/**
 * Your best height, as a ribbon of gold silk strung across the sky: it turns in the wind, so each part of it takes more or
 * less of the sun. Passing it is the moment of a run: the ribbon lets go and drifts away (the scene adds the confetti).
 */
internal fun DrawScope.drawBestRibbon(f: Frame) {
    val best = f.c.bestToBeat
    if (best < 10) return
    val gone = f.c.scene.bestT
    val alpha = if (gone < 90f) 1f - smooth(0f, 1.4f, gone) else 1f
    if (alpha <= 0f) return
    val y0 = f.sy(-best * 10f) + (if (gone < 90f) gone * gone * 60f else 0f)
    if (y0 < -40f || y0 > f.h + 40f) return
    val t = f.t
    fun wave(x: Float) = y0 + sin(x * 0.021f + t * 1.5f) * 5f + sin(x * 0.006f - t * 0.7f) * 3f
    /** How far it is turned toward the viewer there: it narrows where it twists. */
    fun open(x: Float) = 0.62f + 0.38f * cos(x * 0.0165f - t * 1.1f)
    fun half(x: Float) = 1.8f + 3.6f * open(x)
    /** Lit where it slopes up to the right and lies open, a deep gold where it turns away. */
    fun silk(x: Float): Color {
        val slope = cos(x * 0.021f + t * 1.5f)
        val k = (0.52f - 0.34f * slope + 0.3f * (open(x) - 0.62f) / 0.38f).coerceIn(0f, 1f)
        return if (k < 0.5f) mix(RIBBON_DEEP, Palette.gold, k * 2) else mix(Palette.gold, RIBBON_LIT, k * 2 - 1)
    }
    /** A band along it between two lines, each so far below its middle. */
    fun band(color: Color?, a: Float, from: (Float) -> Float, to: (Float) -> Float) {
        Ribbons.open(color ?: silk(0f))
        for (i in 0..RIBBON_STEPS) { val x = f.w * i / RIBBON_STEPS; if (color == null) Ribbons.turn(silk(x)); Ribbons.row(x, wave(x), 0f, 1f, from(x), to(x), a * alpha) }
        Ribbons.close()
    }
    // its shade on the air behind it, the silk, a fold along it, and light along its upper edge
    band(Color(0xFF3B2A3E), 0.13f, { 3.5f - half(it) }, { 3.5f + half(it) })
    band(null, 0.97f, { -half(it) }, { half(it) })
    band(RIBBON_DEEP, 0.3f, { half(it) * 0.35f }, { half(it) })
    band(Color(0xFFFFF6D8), 0.8f, { -half(it) }, { 1.1f - half(it) })
    // a pennant at the left, cut to two tails, and the height
    val py = wave(22f)
    val sway = sin(t * 1.7f) * 2f
    /** A piece of it, hanging from [top] to [foot] of the way down its 29 units, from [left] to [right], and at its foot from [footLeft] to [footRight]. */
    fun cloth(top: Float, foot: Float, left: Float, right: Float, footLeft: Float, footRight: Float, color: Color, a: Float) {
        Ribbons.open(color)
        for (i in 0..4) {
            val k = i / 4f; val u = top + (foot - top) * k
            val off = sway * (2 * u * (1 - u) + 0.6f * u * u)
            Ribbons.row(off, py - 3f + 29f * u, 1f, 0f, left + (footLeft - left) * k, right + (footRight - right) * k, a * alpha)
        }
        Ribbons.close()
    }
    val notch = 22f / 29
    cloth(0f, notch, 14f, 31f, 14f, 31f, Palette.amber, 1f)
    cloth(notch, 1f, 14f, 22f, 14f, 14f, Palette.amber, 1f); cloth(notch, 1f, 22f, 31f, 31f, 31f, Palette.amber, 1f)
    // (its left edge is turned away)
    val fold = Color(0xFF7A3B1E)
    cloth(0f, 24.5f / 29, 14f, 19f, 14f, 19f, fold, 0.32f); cloth(24.5f / 29, 1f, 14f, 19f, 14f, 14f, fold, 0.32f)
    Ribbons.draw(this)
    drawLine(Color(0xFFFFF1CC), Offset(14f, py - 2.4f), Offset(31f, py - 2.4f), 1.6f, StrokeCap.Round, alpha = 0.8f * alpha)
    label(f, "${f.c.ribbonLabel} · $best m", 40f, py - 14f, 10f, f.ink.copy(alpha = 0.9f), align = -1, weight = FontWeight.ExtraBold, spacing = 0.6f, alpha = alpha)
}

// ---------------------------------------------------------------- the edges of the playfield, and the scale

private val curtains = Kept<Brush>(3)

/** The playfield's walls when the view is wider than the world: a soft curtain of light either side, with thin air climbing it. */
internal fun DrawScope.drawSideWalls(f: Frame) {
    val edge = mix(mix(f.light.pale, Color.White, 0.4f), Color(0xFFB8C4FF), f.night * 0.5f)
    val t = f.t
    val soft = curtains.find(edge) ?: curtains.keep(edge, thing = Brush.horizontalGradient(0f to edge.copy(alpha = 0.13f), 0.3f to edge.copy(alpha = 0.05f), 1f to edge.copy(alpha = 0f), startX = 0f, endX = 1f))
    for (side in 0..1) {
        val x = if (side == 0) 0f else f.w
        val out = if (side == 0) -1f else 1f
        withTransform({ translate(x, 0f); scale(out * 72f, 1f, Offset.Zero) }) { drawRect(soft, Offset.Zero, Size(1f, f.h)) }
        // the edge itself glows rather than being a line, and light runs slowly up it
        drawLine(edge, Offset(x + out * 1.5f, 0f), Offset(x + out * 1.5f, f.h), 3.4f, alpha = 0.08f)
        drawLine(edge, Offset(x, 0f), Offset(x, f.h), 1.1f, alpha = 0.22f)
        for (k in 0 until 3) {
            val y = f.h + 160f - wrap(t * (26f + k * 9f) - f.cam * 0.35f + k * (f.h + 320f) / 3f + side * 90f, f.h + 320f)
            streak(x + out * (5f + k * 11f), y, 0f, 1f, 120f + k * 26f, 6f + k * 3f, edge, 0.17f - 0.04f * k)
            streak(x, y - 40f, 0f, 1f, 70f, 1.6f, Color.White, 0.36f)
        }
    }
}

/** The height scale: a strip of glass with its marks cut into it, and a bead of its own colour for her, her peak and the clouds that end the run. */
internal fun DrawScope.drawAltimeter(f: Frame, x: Float) {
    val run = f.c.run
    val left = x - 8f; val wide = 22f; val tall = f.h - 28f; val round = CornerRadius(11f)
    val pale = f.pale > 0.5f
    // dark or light glass, whichever the sky needs; light along its right edge, where the sun is, and shade along its left
    drawRoundRect(f.ink.copy(alpha = 0.11f), Offset(left, 14f), Size(wide, tall), round)
    drawRoundRect(Color.White.copy(alpha = if (pale) 0.16f else 0.34f), Offset(left + 0.6f, 14.6f), Size(wide - 1.2f, tall - 1.2f), round, style = Stroke(1.1f))
    drawLine(Color.White, Offset(left + wide - 4.2f, 27f), Offset(left + wide - 4.2f, f.h - 27f), 1.7f, StrokeCap.Round, alpha = if (pale) 0.12f else 0.3f)
    drawLine(Color(0xFF14282E), Offset(left + 3f, 27f), Offset(left + 3f, f.h - 27f), 2f, StrokeCap.Round, alpha = 0.07f)
    val gap = run.cfg.gap.toFloat()
    val bottomWorld = f.h - f.focusY + f.cam
    val topWorld = -f.focusY + f.cam
    val first = max(0, floor(-bottomWorld / gap).toInt())
    val last = floor(-topWorld / gap).toInt()
    fun level(at: Float) {
        val y = f.sy(at)
        if (y < 22f || y > f.h - 22f) return
        // a mark cut into the glass: dark, with light on its lower lip
        drawLine(f.ink, Offset(x - 4f, y), Offset(x + 6f, y), 1.3f, StrokeCap.Round, alpha = 0.5f)
        drawLine(Color.White, Offset(x - 4f, y + 1.2f), Offset(x + 6f, y + 1.2f), 0.9f, StrokeCap.Round, alpha = if (pale) 0.1f else 0.4f)
        label(f, "${floor(-at / 10 + 0.5f).toInt()}", x - 8f, y, 8f, f.ink.copy(alpha = 0.6f), align = 1, weight = FontWeight.SemiBold)
    }
    // (in a gale the levels are its rows of sails, which are further apart in a light world)
    for (i in first..last) if (run.galeAt(-i * run.cfg.gap) == null) level(-i * gap)
    for (g in run.gales) for (row in 1..g.rows) level(g.heightOf(row).toFloat())
    fun mark(yy: Float, color: Color, r: Float, text: String?) {
        if (yy < 22f || yy > f.h - 22f) return
        val bx = x + 3f
        glow(bx, yy + 1.5f, r * 2f, Color(0xFF14282E), 0.22f)
        drawCircle(mix(color, Color(0xFF14282E), 0.32f), r, Offset(bx, yy))
        drawCircle(color, r * 0.84f, Offset(bx + r * 0.1f, yy - r * 0.12f))
        drawCircle(Color.White, r * 0.3f, Offset(bx + r * 0.34f, yy - r * 0.38f), alpha = 0.8f)
        if (text != null) label(f, text, x - 10f, yy - 9f, 8f, color, align = 1, weight = FontWeight.ExtraBold)
    }
    mark(f.sy(-run.peak * 10), Palette.amber, 4.2f, "PEAK")
    mark(f.sy(run.dangerLineY), Palette.coral, 4.2f, null)
    mark(f.sy(f.c.playerY), if (pale) Color(0xFFEAF6F4) else Color(0xFF2F6A5C), 5f, null)
}
