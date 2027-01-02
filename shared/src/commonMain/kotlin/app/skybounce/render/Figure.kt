package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.game.Catalog
import app.skybounce.game.Expression
import app.skybounce.game.Rig
import app.skybounce.game.RigShape
import app.skybounce.game.Scene
import app.skybounce.platform.settled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Her, as a solid figure. Her pieces are painted in an even light, and a second picture says which way every point of
 * them faces (art/her.mjs). So the light on her is worked out while the game runs: the sun of the sky she is in falls on
 * the side of her that is towards it, whichever way she leans, bends or turns, and what faces away from it is in the
 * colour of the shade there.
 */
class HerArt(val colours: ImageBitmap, val form: ImageBitmap, val dye: ImageBitmap) {
    /**
     * [form] again, for her shade: solid everywhere, its red and green as they are on her and black round her, its blue how
     * much of her there is. Shade is multiplied over her. Done the usual way ([BlendMode.Multiply]) the graphics card has to
     * stop and copy the whole screen for each of her pieces, some thirty times a frame, and that was half of all the time it
     * took. Where there is a solid picture to multiply by it need not ([BlendMode.Modulate]).
     */
    val fall: ImageBitmap by lazy {
        if (form.width <= 2) form // (on the web, a picture that is still being fetched)
        else ImageBitmap(form.width, form.height).also { out ->
            val canvas = Canvas(out)
            canvas.drawRect(0f, 0f, form.width.toFloat(), form.height.toFloat(), Paint().apply { color = Color.Black })
            canvas.drawImage(form, Offset.Zero, Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))) })
        }.settled()
    }
    val all: List<ImageBitmap> get() = listOf(colours, form, dye, fall)
}

private const val DEG = (180.0 / PI).toFloat()

/** Where the sun stands for everything that is lit live: up and to the right. */
private const val SUN_X = 0.80f
private const val SUN_Y = -0.60f

/** How many ways round a piece can be turned to the light, each with colour filters of its own. */
private const val WAYS = 96

/** In how many steps her shade comes and goes as one part of her fades into another ([FACE_SHADE] has to be one of them). */
private const val DEPTHS = 25

// How thick the shade and the sun are on her: for facing the sun or away from it, for being near her outline, and everywhere.
private const val SHADE_ACROSS = 0.88f
private const val SUN_ACROSS = 1.12f
private const val SUN_EDGE = 0.62f
private const val SUN_ALL = -0.54f

/** The light on her. Its colour filters are kept from frame to frame, and made again only when the sky's light has changed enough to see. */
private object HerLight {
    private var light: Light? = null
    private val shades = arrayOfNulls<ColorFilter>(WAYS * 2 * (DEPTHS + 1))
    private val suns = arrayOfNulls<ColorFilter>(WAYS * 2)
    private var shade = Color.Black
    private var sun = Color.White
    /** How bright the day is: 1 in full daylight. */
    private var day = 1f

    fun under(l: Light) {
        val was = light
        if (was != null && near(was.sun, l.sun) && near(was.sky, l.sky) && near(was.dim, l.dim)) return
        light = l
        shades.fill(null); suns.fill(null)
        fun top(c: Color) = max(c.red, max(c.green, c.blue)).coerceAtLeast(0.01f)
        fun sum(c: Color) = c.red * 0.3f + c.green * 0.55f + c.blue * 0.15f
        val d = top(l.dim); val s = top(l.sun)
        shade = Color(l.dim.red / d * 0.42f, l.dim.green / d * 0.42f, l.dim.blue / d * 0.46f)
        sun = lerp(Color.White, Color(l.sun.red / s, l.sun.green / s, l.sun.blue / s), 0.72f)
        day = ((sum(l.sun) + sum(l.sky) + sum(l.dim)) / 1.02f).coerceIn(0f, 1f)
    }
    private fun near(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.012f

    /** Which of the [WAYS] a piece is turned: ([x], [y]) is the way to the sun as the piece sees it. */
    fun way(x: Float, y: Float): Int = ((atan2(y, x) / (2 * PI.toFloat()) + 1f) * WAYS).roundToInt() % WAYS

    /**
     * The shade on a piece of the [far] side of her or the near one: deepest where it faces away from the sun, and [deep] of
     * it in all (0 to 1). For [HerArt.fall], to be multiplied over the piece: white, which changes nothing, where there is none.
     */
    fun shade(way: Int, far: Boolean, deep: Float): ColorFilter {
        val depth = (deep * DEPTHS).roundToInt()
        val at = (depth * 2 + if (far) 1 else 0) * WAYS + way
        return shades[at] ?: run {
            val all = 0.18f + 0.26f * (1f - day) + if (far) 0.22f else 0f
            falls(way, -SHADE_ACROSS, 0f, all) { thick, row ->
                val c = (channel(shade, row) - 1f) * depth / DEPTHS
                floatArrayOf(c * thick[0], c * thick[1], c * thick[3], 0f, 255f)
            }.also { shades[at] = it }
        }
    }

    /** The sun on it: on what faces it, and most of all along her outline there. To be laid over the piece as light is ([BlendMode.Screen]). */
    fun sun(way: Int, far: Boolean): ColorFilter = suns[way + if (far) WAYS else 0] ?: run {
        val strong = if (far) 0.75f else 1f
        falls(way, SUN_ACROSS * strong, SUN_EDGE * strong, SUN_ALL * strong) { lit, row -> val c = channel(sun, row); floatArrayOf(c * lit[0], c * lit[1], c * lit[2], 0f, c * lit[3] * 255f) }
            .also { suns[way + if (far) WAYS else 0] = it }
    }

    /** A [color] of thin cloth as this light has it, on a fold that faces the sun by [facing] (-1 to 1). The sun shines through it, so its shade is a deeper colour of its own rather than grey. */
    fun on(color: Color, facing: Float): Color {
        val s = (0.02f + 0.24f * (1f - day) - 0.62f * facing).coerceIn(0f, 1f)
        val t = (0.55f * facing - 0.20f).coerceIn(0f, 1f)
        fun mix(c: Float, dark: Float, lit: Float): Float { val d = c * (1f + (0.45f * dark + 0.62f * c - 1f) * s); return d + lit * t * (1f - d) }
        return Color(mix(color.red, shade.red, sun.red).coerceIn(0f, 1f), mix(color.green, shade.green, sun.green).coerceIn(0f, 1f), mix(color.blue, shade.blue, sun.blue).coerceIn(0f, 1f))
    }

    private fun channel(c: Color, row: Int) = when (row) { 0 -> c.red; 1 -> c.green; else -> c.blue }

    /** What a point gets: [across] times how much it faces the sun, [edge] times how near her outline it is, and [all]. [row] makes a colour of that: it is given the red, green, blue and constant parts of the sum. */
    private inline fun falls(way: Int, across: Float, edge: Float, all: Float, row: (FloatArray, Int) -> FloatArray): ColorFilter {
        val a = way * 2f * PI.toFloat() / WAYS
        val x = cos(a) * across; val y = sin(a) * across
        val sum = floatArrayOf(2f * x, 2f * y, edge, all - x - y)
        return ColorFilter.colorMatrix(ColorMatrix(row(sum, 0) + row(sum, 1) + row(sum, 2) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }
}

/** All of a piece in plain white: her, in the white half of a blink. */
private val PLAIN_WHITE = ColorFilter.tint(Color.White, BlendMode.SrcIn)

private val SCARF_TINT = Catalog.scarves.map { ColorFilter.tint(lerp(it.front, Color.White, 0.06f), BlendMode.Modulate) }

/** What her pieces are drawn with for one frame. */
private class Brushwork(val art: HerArt, val white: Boolean, jacket: Int, scarf: Int, val sunX: Float, val sunY: Float) {
    val jacket = if (jacket > 0 && !white) JACKET_TINT.getOrNull(jacket) else null
    val scarf = if (scarf > 0 && !white) SCARF_TINT.getOrNull(scarf) else null

    /** One of her sheets, or part of a smaller copy of it, with [p]'s joint at the origin. */
    private fun DrawScope.lay(sheet: ImageBitmap, p: HerPiece, alpha: Float, filter: ColorFilter?, how: BlendMode = BlendMode.SrcOver) {
        if (sheet.width <= 2 || alpha <= 0f) return
        val pic = Shrink.of(sheet, HerSheet.WIDTH / HerSheet.PX)
        val k = pic.width.toFloat() / HerSheet.WIDTH
        val size = IntSize((p.w * k).roundToInt(), (p.h * k).roundToInt())
        withTransform({ scale(1f / (HerSheet.PX * k), 1f / (HerSheet.PX * k), Offset.Zero); translate(-p.jointX * k, -p.jointY * k) }) {
            drawImage(pic, IntOffset((p.x * k).roundToInt(), (p.y * k).roundToInt()), size, IntOffset.Zero, size, alpha, Fill, filter, how, FilterQuality.Medium)
        }
    }

    /** A piece in its own colours, and its [cloth] and [cowl] in the shop's. */
    fun DrawScope.paint(p: HerPiece, alpha: Float = 1f, cloth: HerPiece? = null, cowl: HerPiece? = null) {
        lay(art.colours, p, alpha, if (white) PLAIN_WHITE else null)
        if (cloth != null && jacket != null) lay(art.dye, cloth, alpha, jacket)
        if (cowl != null && scarf != null) lay(art.dye, cowl, alpha, scarf)
    }

    /** The light on a piece that is turned [turn] degrees (clockwise) from her body. [deep] is how much of the shade falls on it. */
    fun DrawScope.light(p: HerPiece, turn: Float, far: Boolean, alpha: Float = 1f, deep: Float = 1f) {
        if (white) return
        val c = cos(turn / DEG); val s = sin(turn / DEG)
        val way = HerLight.way(sunX * c + sunY * s, sunY * c - sunX * s)
        if (alpha * deep > 0.5f / DEPTHS) lay(art.fall, p, 1f, HerLight.shade(way, far, alpha * deep), BlendMode.Modulate)
        lay(art.form, p, alpha, HerLight.sun(way, far), BlendMode.Screen)
    }

    fun DrawScope.piece(p: HerPiece, turn: Float, far: Boolean, alpha: Float = 1f, cloth: HerPiece? = null, cowl: HerPiece? = null) { paint(p, alpha, cloth, cowl); light(p, turn, far, alpha) }
}

private val HEADS = listOf(HerSheet.HEAD_CALM, HerSheet.HEAD_JOY, HerSheet.HEAD_WORRIED, HerSheet.HEAD_GRIT)
private fun headOf(e: Expression) = HEADS.getOrElse(e.ordinal) { HEADS[0] }

/** Her face has to be read at a glance, so less of the shade falls on it. */
private const val FACE_SHADE = 0.72f

/** What is farther from us is a little slimmer. */
private const val FAR_SLIM = 0.92f

/**
 * An arm: the hand, which comes out from under the cuff, the forearm from the elbow, and the upper arm over it. Angles as
 * in [Rig], from joint [first]; [turn] is how far her body is turned. [spread] opens the hand (0 to 1).
 */
private fun DrawScope.arm(b: Brushwork, x: Float, y: Float, a: FloatArray, first: Int, turn: Float, far: Boolean, spread: Float) = with(b) {
    val upper = turn - a[first]; val fore = upper - a[first + 1]; val hand = fore - a[first + 2]
    withTransform({ translate(x, y); rotate(-a[first], Offset.Zero); if (far) scale(FAR_SLIM, 1f, Offset.Zero) }) {
        withTransform({ translate(0f, RigShape.UPPER_ARM); rotate(-a[first + 1], Offset.Zero) }) {
            withTransform({ translate(0f, RigShape.FOREARM); rotate(-a[first + 2], Offset.Zero) }) {
                val loose = if (far) HerSheet.PALM else HerSheet.HAND; val open = if (far) HerSheet.PALM_OPEN else HerSheet.HAND_OPEN
                when {
                    spread < 0f -> piece(HerSheet.HAND_FIST, hand, far)
                    spread <= 0f -> piece(loose, hand, far)
                    spread >= 1f -> piece(open, hand, far)
                    else -> { piece(loose, hand, far); piece(open, hand, far, spread) }
                }
            }
            piece(HerSheet.FOREARM, fore, far, cloth = HerSheet.FOREARM_JACKET)
        }
        piece(HerSheet.UPPERARM, upper, far, cloth = HerSheet.UPPERARM_JACKET)
    }
}

/**
 * A bone of her leg from ([x], [y]), [deg] degrees forward of straight down, seen with [sideOn] of her side
 * showing: as she turns to the front, what points forward points at the viewer, and looks shorter. [painted] is
 * the way the bone runs in its picture, if that is not straight down. [draw] is given how far it is turned in all.
 */
private inline fun DrawScope.bone(x: Float, y: Float, deg: Float, sideOn: Float, painted: Float = 0f, draw: DrawScope.(Float) -> Unit) {
    val across = sideOn * sin(deg / DEG)
    val down = cos(deg / DEG)
    val turn = -atan2(across, down) * DEG
    withTransform({
        translate(x, y)
        rotate(turn, Offset.Zero)
        if (sideOn < 1f) scale(1f, max(0.35f, hypot(across, down)), Offset.Zero)
        if (painted != 0f) rotate(painted, Offset.Zero)
    }) { draw(turn + painted) }
}

/** A leg: the boot from the ankle, the lower leg from the knee (which bends backwards), and the thigh from the hip. In the frame of her body, upright: [lean] is her torso's. */
private fun DrawScope.leg(b: Brushwork, near: Boolean, a: FloatArray, lean: Float, sideOn: Float) = with(b) {
    val first = if (near) Rig.HIP_F else Rig.HIP_B
    val thigh = a[first] - lean
    val shin = thigh - a[first + 1]
    val foot = shin + a[first + 2]
    val front = RigShape.FRONT_HIP_X * (if (near) -1f else 1f)
    val x = front + (Rig.hipX(near, lean) - front) * sideOn
    val y = Rig.hipY(near, lean)
    val kneeX = x + RigShape.THIGH * sin(thigh / DEG) * sideOn
    val kneeY = y + RigShape.THIGH * cos(thigh / DEG)
    val ankleX = kneeX + RigShape.SHIN * sin(shin / DEG) * sideOn
    val ankleY = kneeY + RigShape.SHIN * cos(shin / DEG)
    bone(kneeX, kneeY, shin, sideOn) { piece(HerSheet.SHIN, it, !near) }
    bone(ankleX, ankleY, foot + Rig.TOE, sideOn, Rig.TOE) { piece(HerSheet.FOOT, it, !near) }
    bone(x, y, thigh, sideOn) { piece(HerSheet.THIGH, it, !near) }
}

/**
 * Her, from her painted parts. Turning round, she turns toward the viewer: her head and torso change to the ones
 * painted from the front, her shoulders and hips square up, and her legs are seen end on. At that moment
 * the picture is the same whichever side it is drawn from, and there she changes sides ([Rig.swapSides]).
 * Blinking ([Scene.white]) she is the same shape in plain white.
 */
internal fun DrawScope.drawFigure(f: Frame, scene: Scene, x: Float, y: Float) {
    HerLight.under(f.light)
    // the sun, as her body sees it: turned back by as much as she is turned, and the other way round when she faces left
    val turned = scene.bodyTurn
    val sunX = (SUN_X * cos(turned) + SUN_Y * sin(turned)) * (if (scene.drawFace < 0f) -1f else 1f)
    val b = Brushwork(f.art.her, scene.white, f.c.profile.jacket, f.c.profile.scarf, sunX, SUN_Y * cos(turned) - SUN_X * sin(turned))
    figure(b, x, y, scene.rig.angle, scene.sideOn, turned, scene.scaleX * scene.drawFace, scene.scaleY, scene.handsOpen, scene.expression, scene.lastExpression, scene.faceBlend)
}

/** What a dash leaves behind it: her shape as she was at each moment, in pale blue, fading. */
internal fun DrawScope.drawGhosts(f: Frame) {
    val ghosts = f.c.scene.ghosts
    if (ghosts.isEmpty()) return
    val b = Brushwork(f.art.her, true, 0, 0, 0f, 0f)
    val canvas = drawContext.canvas
    for (g in ghosts) {
        val y = f.sy(g.y)
        // (drawn whole first and faded as one picture, or her limbs would show through each other)
        GHOST.alpha = g.life.coerceIn(0f, 1f) * 0.36f
        canvas.saveLayer(Rect(g.x - GHOST_ROOM, y - GHOST_ROOM, g.x + GHOST_ROOM, y + GHOST_ROOM), GHOST)
        figure(b, g.x, y, g.angle, g.sideOn, g.turn, g.face, 1f, g.hands, Expression.entries[0], Expression.entries[0], 1f)
        canvas.restore()
    }
}
private val GHOST = Paint().apply { colorFilter = ColorFilter.tint(Color(0xFF8FE8F2), BlendMode.SrcIn) }
/** As far as any part of her can reach from her middle. */
private const val GHOST_ROOM = 80f

/**
 * The ghost of the best turn on the board: her own shape, moving as she does, but as if cast in pale gold and half
 * transparent, so that it is never taken for her.
 */
internal fun DrawScope.drawRival(f: Frame, x: Float, y: Float) {
    val c = f.c
    HerLight.under(f.light)
    val face = if (c.ghostSide < 0f) -1f else 1f
    val turned = c.ghostLean
    val b = Brushwork(f.art.her, false, 0, 0, (SUN_X * cos(turned) + SUN_Y * sin(turned)) * face, SUN_Y * cos(turned) - SUN_X * sin(turned))
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(x - GHOST_ROOM, y - GHOST_ROOM, x + GHOST_ROOM, y + GHOST_ROOM), GOLD_CAST)
    figure(b, x, y, c.ghostRig.angle, abs(c.ghostSide), turned, face, 1f, 0f, Expression.Calm, Expression.Calm, 1f)
    canvas.restore()
}
/** Light and dark kept, colour gone: from a deep gold to a pale one. */
private val GOLD_CAST = Paint().apply {
    alpha = 0.7f
    fun row(dark: Float, light: Float) = floatArrayOf(0.34f, 0.5f, 0.16f).map { it * (light - dark) * 1.25f }.toFloatArray() + floatArrayOf(0f, dark * 255f)
    colorFilter = ColorFilter.colorMatrix(ColorMatrix(row(0.6f, 1f) + row(0.38f, 0.95f) + row(0.12f, 0.7f) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
}

private fun DrawScope.figure(
    b: Brushwork, x: Float, y: Float, a: FloatArray, sideOn: Float, turned: Float, scaleX: Float, scaleY: Float, spread: Float,
    expression: Expression, lastExpression: Expression, faceBlend: Float,
) {
    val lean = a[Rig.TORSO] * sideOn
    // how much of the front view shows
    val front = smooth(0.72f, 0.42f, sideOn)
    fun mix(side: Float, facing: Float) = facing + (side - facing) * sideOn

    withTransform({
        translate(x, y)
        rotate(turned * DEG, Offset.Zero)
        scale(scaleX, scaleY, Offset.Zero)
    }) {
        // she leans about the hips
        fun DrawScope.torso(draw: DrawScope.() -> Unit) = withTransform({ rotate(lean, Offset(RigShape.PIVOT_X * sideOn, RigShape.PIVOT_Y)) }) { draw() }
        fun DrawScope.nearArm() = arm(b, mix(RigShape.SHOULDER_NEAR_X, -RigShape.FRONT_SHOULDER_X), mix(RigShape.SHOULDER_NEAR_Y, RigShape.FRONT_SHOULDER_Y), a, Rig.SHOULDER_B, lean, false, spread)
        // her body and her jacket's lining cross-fade from the side view to the front one
        val sideAlpha = 1f - smooth(0.5f, 1f, front)
        val frontAlpha = smooth(0f, 0.5f, front)
        // back to front: far arm, the inside of her jacket, far leg, near leg, torso, head, near arm (seen from the
        // front, both arms are behind). Her legs go up into the jacket: its inside is behind them and its cloth before them.
        torso {
            arm(b, mix(RigShape.SHOULDER_FAR_X, RigShape.FRONT_SHOULDER_X), mix(RigShape.SHOULDER_FAR_Y, RigShape.FRONT_SHOULDER_Y), a, Rig.SHOULDER_F, lean, sideOn > 0.5f, spread)
            if (front >= 0.5f) nearArm()
            with(b) {
                if (front < 1f) paint(HerSheet.TORSO_INSIDE, sideAlpha)
                if (front > 0f) paint(HerSheet.TORSO_FRONT_INSIDE, frontAlpha)
            }
        }
        leg(b, near = false, a, a[Rig.TORSO], sideOn)
        leg(b, near = true, a, a[Rig.TORSO], sideOn)
        torso {
            with(b) {
                if (front < 1f) piece(HerSheet.TORSO, lean, false, sideAlpha, HerSheet.TORSO_JACKET, HerSheet.TORSO_SCARF)
                if (front > 0f) piece(HerSheet.TORSO_FRONT, lean, false, frontAlpha, HerSheet.TORSO_FRONT_JACKET, HerSheet.TORSO_FRONT_SCARF)
                val nod = a[Rig.HEAD] * sideOn
                withTransform({ translate(RigShape.NECK_X * sideOn, RigShape.NECK_Y); rotate(nod, Offset.Zero) }) {
                    if (front < 1f) {
                        // a change of face is a cross-fade: the old head underneath, the new one fading in over it
                        if (faceBlend < 1f) paint(headOf(lastExpression), sideAlpha)
                        paint(headOf(expression), faceBlend * sideAlpha)
                        light(headOf(expression), lean + nod, false, sideAlpha, FACE_SHADE)
                    }
                    if (front > 0f) { paint(HerSheet.HEAD_FRONT, frontAlpha); light(HerSheet.HEAD_FRONT, lean + nod, false, frontAlpha, FACE_SHADE) }
                }
            }
            if (front < 0.5f) nearArm()
        }
    }
}

// ---- her scarf's loose ends ----

/** How many steps a scarf's end is drawn in: it is simulated in fewer, and smoothed between them. */
private const val WEAVE = 24
private val ribX = FloatArray(WEAVE)
private val ribY = FloatArray(WEAVE)
/** Which way is across the cloth at each step, toward its left edge, and how far that edge is. */
private val offX = FloatArray(WEAVE)
private val offY = FloatArray(WEAVE)
private val half = FloatArray(WEAVE)
/** How much the left side of the cloth faces the sun at each step, -1 to 1. */
private val lit = FloatArray(WEAVE)

/** A stripe of the cloth, from [from] to [to] of the way from its middle to its left edge (negative: to its right one) at each step. */
private inline fun stripe(color: Color, alpha: Float, from: (Int) -> Float, to: (Int) -> Float) {
    Ribbons.open(color)
    for (i in 0 until WEAVE) Ribbons.row(ribX[i], ribY[i], offX[i], offY[i], half[i] * from(i), half[i] * to(i), alpha)
    Ribbons.close()
}

/**
 * One loose end of her scarf through the [count] points of [xs] and [ys]: cloth that swells and narrows as it turns in
 * the wind, light along the side that faces the sun, in shade along the other, with folds running down it. Noted in [Ribbons].
 */
private fun cloth(xs: FloatArray, ys: FloatArray, count: Int, rootWidth: Float, tipWidth: Float, color: Color, time: Float, phase: Float) {
    for (i in 0 until WEAVE) {
        // (a smooth curve through the points)
        val at = i * (count - 1f) / (WEAVE - 1); val k = min(count - 2, at.toInt()); val t = at - k
        val a = max(0, k - 1); val d = min(count - 1, k + 2)
        fun along(v: FloatArray) = 0.5f * (2f * v[k] + (v[k + 1] - v[a]) * t + (2f * v[a] - 5f * v[k] + 4f * v[k + 1] - v[d]) * t * t + (3f * v[k] - v[a] - 3f * v[k + 1] + v[d]) * t * t * t)
        ribX[i] = along(xs); ribY[i] = along(ys)
    }
    for (i in 0 until WEAVE) {
        val a = max(0, i - 1); val b = min(WEAVE - 1, i + 1)
        val dx = ribX[b] - ribX[a]; val dy = ribY[b] - ribY[a]; val len = hypot(dx, dy).coerceAtLeast(0.001f)
        val s = i / (WEAVE - 1f)
        val turn = 1f - 0.20f * (1f + sin(time * 3.1f - s * 6.5f + phase)) * smooth(0f, 0.35f, s)
        val w = (rootWidth + (tipWidth - rootWidth) * s) / 2f * (0.86f + 0.42f * sin(s * PI.toFloat())) * turn
        offX[i] = -dy / len; offY[i] = dx / len; half[i] = w
        lit[i] = -dy / len * SUN_X + dx / len * SUN_Y
    }
    stripe(HerLight.on(color, 0f), 1f, { -1f }, { 1f })
    // the shaded side, darkest at its edge, and the lit one
    val dark = HerLight.on(color, -0.75f); val bright = HerLight.on(color, 0.95f)
    fun side(i: Int) = if (lit[i] >= 0f) 1f else -1f
    fun much(i: Int) = smooth(0f, 0.7f, abs(lit[i]))
    stripe(dark, 0.42f, { -side(it) }, { -side(it) * (1f - 1.10f * much(it)) })
    stripe(dark, 0.45f, { -side(it) }, { -side(it) * (1f - 0.55f * much(it)) })
    stripe(bright, 0.42f, { side(it) }, { side(it) * (1f - 0.62f * much(it)) })
    stripe(bright, 0.60f, { side(it) }, { side(it) * (1f - 0.24f * much(it)) })
    // two folds that wander across it
    for (fold in 0..1) {
        fun mid(i: Int) = (if (fold == 0) -0.22f else 0.34f) + 0.26f * sin(i * 6.7f / (WEAVE - 1) - time * 1.9f + phase + fold * 2.2f)
        fun thick(i: Int): Float { val s = i / (WEAVE - 1f); return 0.13f * smooth(0f, 0.12f, s) * smooth(1f, 0.55f, s) }
        stripe(dark, 0.55f, { mid(it) - thick(it) }, { mid(it) + thick(it) * 0.4f })
        stripe(bright, 0.35f, { mid(it) + thick(it) * 0.6f }, { mid(it) + thick(it) * 1.8f })
    }
}

/** Her scarf's loose ends, behind her body. */
internal fun DrawScope.drawScarf(f: Frame, scene: Scene) {
    HerLight.under(f.light)
    val tails = scene.scarf.tails
    val colors = Catalog.scarves[f.c.profile.scarf]
    for (t in tails.indices.reversed()) { // back tail first
        val tail = tails[t]
        for (i in 0 until tail.count) { tailX[i] = tail.x[i]; tailY[i] = f.sy(tail.y[i]) }
        if (scene.white) Ribbons.tape(tailX, tailY, tail.count, tail.rootWidth, tail.tipWidth, 0.5f, Color.White, 1f)
        else cloth(tailX, tailY, tail.count, tail.rootWidth, tail.tipWidth, if (t == 0) colors.front else colors.back, f.t, t * 2.4f)
    }
    Ribbons.draw(this)
}
private val tailX = FloatArray(16)
private val tailY = FloatArray(16)
