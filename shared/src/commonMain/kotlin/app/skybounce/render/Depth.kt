package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The light of one hour, on things that are drawn with it live. A cloud's picture is not in colour: it holds how much of
 * the sun reaches each point (red), how much of the open sky above (green) and of the glow from below (blue), worked out
 * by Blender one light at a time (art/blender/cloud.py). Here each light is given its colour, and they are added up:
 * [sun] on the lit side, [sky] on top, [below] underneath, over the [dim] light that is everywhere. [air] is the colour
 * things fade to with distance.
 */
internal class Light(val sun: Color, val sky: Color, val below: Color, val dim: Color, val air: Color) {
    fun towards(o: Light, k: Float): Light = when {
        k <= 0f -> this
        k >= 1f -> o
        else -> Light(mix(sun, o.sun, k), mix(sky, o.sky, k), mix(below, o.below, k), mix(dim, o.dim, k), mix(air, o.air, k))
    }

    private val on = Kept<ColorFilter>(8)
    private val far = Kept<ColorFilter>(8)
    private val dyed = Kept<Light>(8)

    /** The light as it falls on something [haze] of the way (0 to 1) to being lost in the distance, [dark] times as bright. */
    fun on(haze: Float, dark: Float = 1f): ColorFilter { val key = dark.toRawBits().toLong(); return on.find(key, haze) ?: on.keep(key, haze, lit(haze, dark)) }
    private fun lit(haze: Float, dark: Float): ColorFilter {
        val k = (1f - haze) * dark
        fun row(s: Float, u: Float, b: Float, d: Float, a: Float) = floatArrayOf(s * k, u * k, b * k, 0f, (d * k + a * haze * dark) * 255f)
        return ColorFilter.colorMatrix(
            ColorMatrix(
                row(sun.red, sky.red, below.red, dim.red, air.red) + row(sun.green, sky.green, below.green, dim.green, air.green) +
                    row(sun.blue, sky.blue, below.blue, dim.blue, air.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f),
            ),
        )
    }

    /** How things in the background fade into the air with distance: [haze] of the way to its colour, over whatever [tint] the hour gives them. */
    fun distance(haze: Float, tint: Color): ColorFilter = far.find(tint, haze) ?: far.keep(tint, haze, hazed(haze, tint))

    /** This light on something of the colour [c]. */
    fun dyed(c: Color): Light = dyed.find(c) ?: dyed.keep(c, thing = Light(sun.by(c), sky.by(c), below.by(c), dim.by(c), air))
    private fun Color.by(o: Color) = Color(red * o.red, green * o.green, blue * o.blue)

    /** The colour of thin white air in this light: the wind's streamers. */
    val pale: Color by lazy(LazyThreadSafetyMode.NONE) {
        val r = dim.red + 0.62f * sun.red + 0.6f * sky.red; val g = dim.green + 0.62f * sun.green + 0.6f * sky.green; val b = dim.blue + 0.62f * sun.blue + 0.6f * sky.blue
        val most = maxOf(r, g, b)
        mix(Color(r / most, g / most, b / most), Color.White, 0.45f)
    }
}

private val DAWN = Light(Color(0.56f, 0.42f, 0.14f), Color(0.12f, 0.12f, 0.16f), Color(0.22f, 0.11f, 0.05f), Color(0.42f, 0.43f, 0.56f), Color(0xFFEFD3A8))
private val DAY = Light(Color(0.46f, 0.40f, 0.24f), Color(0.14f, 0.17f, 0.20f), Color(0.10f, 0.10f, 0.10f), Color(0.44f, 0.50f, 0.62f), Color(0xFFC4E0EA))

/** By zone id ([SKY_KEYS]): Earth's four and Space's four, then three each for the Moon, Mars, Jupiter and Europa. */
private val ZONE_LIGHT = listOf(
    DAWN,
    Light(Color(0.54f, 0.42f, 0.2f), Color(0.12f, 0.17f, 0.21f), Color(0.14f, 0.11f, 0.09f), Color(0.42f, 0.48f, 0.65f), Color(0xFFDCECE8)), // canopy
    Light(Color(0.58f, 0.46f, 0.06f), Color(0.1f, 0.09f, 0.15f), Color(0.17f, 0.07f, 0.06f), Color(0.38f, 0.27f, 0.46f), Color(0xFFF0AE92)), // gardens
    Light(Color(0.66f, 0.48f, 0.22f), Color(0.05f, 0.09f, 0.2f), Color(0.1f, 0.05f, 0.09f), Color(0.1f, 0.16f, 0.4f), Color(0xFF525F97)), // wildblue
    Light(Color(0.47f, 0.36f, 0.36f), Color(0f, 0.35f, 0.2f), Color(0.16f, 0.04f, 0.18f), Color(0.06f, 0.07f, 0.29f), Color(0xFF35508E)), // aurora
    Light(Color(0.62f, 0.47f, 0.26f), Color(0.05f, 0.16f, 0.32f), Color(0.05f, 0.05f, 0.15f), Color(0.09f, 0.14f, 0.33f), Color(0xFF2B4C84)), // orbit
    Light(Color(0.6f, 0.43f, 0.17f), Color(0.07f, 0.1f, 0.17f), Color(0.06f, 0.05f, 0.12f), Color(0.14f, 0.15f, 0.29f), Color(0xFF24394F)), // moon
    Light(Color(0.54f, 0.36f, 0.17f), Color(0.06f, 0.09f, 0.2f), Color(0.05f, 0.03f, 0.12f), Color(0.13f, 0.11f, 0.31f), Color(0xFF38264F)), // cosmos
    Light(Color(0.6f, 0.52f, 0.38f), Color(0.08f, 0.105f, 0.165f), Color(0.055f, 0.05f, 0.1f), Color(0.15f, 0.172f, 0.27f), Color(0xFF3C566E)), // luna1
    Light(Color(0.63f, 0.49f, 0.32f), Color(0.08f, 0.12f, 0.15f), Color(0.06f, 0.05f, 0.1f), Color(0.16f, 0.168f, 0.265f), Color(0xFF5C766F)), // luna2
    Light(Color(0.43f, 0.38f, 0.33f), Color(0.06f, 0.105f, 0.17f), Color(0.05f, 0.04f, 0.09f), Color(0.1f, 0.115f, 0.225f), Color(0xFF33506A)), // luna3
    Light(Color(0.58f, 0.5f, 0.18f), Color(0.14f, 0.1f, 0.16f), Color(0.25f, 0.1f, 0.08f), Color(0.44f, 0.29f, 0.32f), Color(0xFFF5BD88)), // mars1
    Light(Color(0.78f, 0.45f, 0.16f), Color(0.05f, 0.12f, 0.16f), Color(0.13f, 0.05f, 0.05f), Color(0.21f, 0.32f, 0.38f), Color(0xFFB79896)), // mars2
    Light(Color(0.45f, 0.56f, 0.64f), Color(0.04f, 0.08f, 0.15f), Color(0.11f, 0.05f, 0.11f), Color(0.15f, 0.12f, 0.28f), Color(0xFF6C6DB4)), // mars3
    Light(Color(0.78f, 0.66f, 0.4f), Color(0.12f, 0.11f, 0.11f), Color(0.17f, 0.07f, 0.03f), Color(0.34f, 0.195f, 0.2f), Color(0xFFECBC90)), // storm1
    Light(Color(0.84f, 0.68f, 0.42f), Color(0.08f, 0.07f, 0.08f), Color(0.17f, 0.05f, 0.025f), Color(0.21f, 0.075f, 0.105f), Color(0xFFC68260)), // storm2
    Light(Color(0.42f, 0.4f, 0.5f), Color(0.08f, 0.09f, 0.16f), Color(0.1f, 0.05f, 0.07f), Color(0.1f, 0.075f, 0.16f), Color(0xFF535670)), // storm3
    Light(Color(0.55f, 0.42f, 0.16f), Color(0.07f, 0.12f, 0.15f), Color(0.12f, 0.09f, 0.18f), Color(0.42f, 0.49f, 0.65f), Color(0xFFD6EDE8)), // frost1
    Light(Color(0.65f, 0.45f, 0.15f), Color(0.05f, 0.12f, 0.16f), Color(0.16f, 0.08f, 0.1f), Color(0.32f, 0.375f, 0.505f), Color(0xFFD9C9AC)), // frost2
    Light(Color(0.37f, 0.46f, 0.5f), Color(0.05f, 0.1f, 0.19f), Color(0.15f, 0.07f, 0.08f), Color(0.08f, 0.135f, 0.27f), Color(0xFF48598C)), // frost3
)

/**
 * The light where the view is now. Zones blend into each other as their skies do; and within the first sky the morning
 * comes on as she climbs, from the light of dawn part of the way to full day.
 */
internal fun lightAt(zone: Int, next: Int, along: Float, blend: Float): Light {
    // (in steps too small to see: everything that is tinted or glows in this light is kept for as long as it stays the same)
    val day = if (zone == 0) (smooth(0.05f, 0.95f, along) * 100f).roundToInt() else 0
    val over = (blend * 250f).roundToInt()
    val key = ((zone * 64L + next) * 256 + day) * 256 + over
    return lights.find(key) ?: lights.keep(key, thing = (if (zone == 0) DAWN.towards(DAY, 0.004f * day) else ZONE_LIGHT[zone]).towards(ZONE_LIGHT[next], over / 250f))
}
private val lights = Kept<Light>(4)

/** A piece of scenery [width] units wide standing on [foot], its left edge at [left]; [sway] turns it a little about its foot, in degrees. */
private fun DrawScope.scenery(img: ImageBitmap, left: Float, foot: Float, width: Float, alpha: Float, filter: ColorFilter?, sway: Float = 0f) {
    if (img.width <= 2 || alpha <= 0.003f) return
    val s = width / img.width
    withTransform({ if (sway != 0f) rotate(sway, Offset(left + width / 2, foot)); translate(left, foot - img.height * s); scale(s, s, Offset.Zero) }) {
        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset.Zero, IntSize(img.width, img.height), alpha, Fill, filter, BlendMode.SrcOver, FilterQuality.Medium)
    }
}

/** How far a layer has sunk at height [cam] (world units): [rate] of the climb to begin with, and never more than [most]. */
private fun sunk(cam: Float, rate: Float, most: Float) = most * (1f - exp(-max(0f, cam) * rate / most))

/** A band of lit mist from [top] to [foot], thickest at its foot. */
private fun DrawScope.mistBand(f: Frame, top: Float, foot: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f || top > f.h) return
    val brush = mists.find(color) ?: mists.keep(color, thing = Brush.verticalGradient(0f to color.copy(alpha = 0f), 0.75f to color, 1f to color.copy(alpha = 0.9f), startY = 0f, endY = 1f))
    withTransform({ translate(0f, top); scale(1f, foot - top, Offset.Zero) }) { drawRect(brush, Offset.Zero, Size(f.fullW, 1f), alpha = alpha) }
}
private val mists = Kept<Brush>(6)

/** The open air of a layered sky: a little taller than the view, so that it goes down behind her as she climbs ([along], 0 to 1 through the zone). */
internal fun DrawScope.drawAir(air: ImageBitmap, f: Frame, along: Float, alpha: Float) {
    if (alpha <= 0.003f || air.width <= 2) return
    val s = max(f.fullW * 1.06f / air.width, f.h * 1.14f / air.height)
    val pan = f.cam0X - f.w / 2
    val top = -(air.height * s - f.h) * (1f - along)
    withTransform({ translate((f.fullW - air.width * s) / 2f - (pan * 0.03f).coerceIn(-f.fullW * 0.03f, f.fullW * 0.03f), top); scale(s, s, Offset.Zero) }) {
        drawImage(air, IntOffset.Zero, IntSize(air.width, air.height), IntOffset.Zero, IntSize(air.width, air.height), alpha, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
    }
}

/**
 * What stands and floats in one [part] of a layered sky, in the order of its file. [climb] is how high she is above the start of the zone, in world units. The kinds:
 *
 *  - `land`: scenery right across the view, standing on the bank of cloud. `wide` its width as a share of the view's and
 *    `min` the least it is; `foot` how far below the top of the bank its lower edge is; `sink` how fast it drops away as
 *    she climbs (a share of the climb) and `most` how far in the end (0: for good); `pan` how fast it passes sideways;
 *    `mist` how thick the air is in front of it, from `misttop` above its foot to `mistfoot` below; `mistmore` is added
 *    as she climbs. In a wide view all of these grow with it, unless `flat`.
 *  - `left`, `right`: scenery that comes in from one side: `w` to `wmax` wide (between them, `share` of the view), `out` of it
 *    outside the view. `sway` turns it a little, in degrees, as wind does a tree.
 *  - `drift`: a thing afloat, `w` wide, at `x` (a share of the view) and `y` (units from the top of the view as the zone
 *    begins), going by at `near` of her speed and coming round again `every` so many units. `speed` moves it sideways, `bob`
 *    up and down, `spin` turns it (degrees a second), `haze` pales it with distance.
 *  - `glow`: light in the sky itself, `wide` and `min` as for land, its top at `top` (a share of the view's height).
 *    `sway` moves it from side to side, in units.
 *
 * For all: `a` how solid, `pulse` how much of that comes and goes, every `beat` seconds.
 */
internal fun DrawScope.drawScenery(sky: LayeredSky, f: Frame, climb: Float, along: Float, alpha: Float, part: SkyPart) {
    if (alpha <= 0.003f) return
    val floor = f.h - f.bank
    val pan = f.cam0X - f.w / 2
    val t = f.t
    val upright = smooth(1f, 0.6f, f.fullW / f.h)
    val hidden = f.h - f.bank * 0.7f // (below this the bank of cloud hides everything)
    for ((i, l) in sky.layers.withIndex()) {
        if (part != (if (l.front) SkyPart.Front else if (i < sky.heavens) SkyPart.Heavens else SkyPart.Land) || l.img.width <= 2) continue
        val pulse = l.n("pulse", 0f)
        val a = alpha * l.n("a", 1f) * (1f - pulse * (0.5f + 0.5f * sin(t * 6.283f / l.n("beat", 6f) + i * 1.9f)))
        val haze = l.n("haze", 0f)
        val filter = if (haze > 0f) f.light.distance(haze, Color.White) else null
        val tall = l.img.height.toFloat() / l.img.width
        val lean = l.n("sway", 0f) * (sin(t * 0.9f + i) * 0.75f + sin(t * 2.1f + i) * 0.25f)
        when (l.kind) {
            "land" -> {
                val min = l.n("min", 860f)
                val wide = max(f.fullW * l.n("wide", 1.16f), min)
                val grow = if (l.n("flat", 0f) > 0f) 1f else wide / min
                val most = l.n("most", 0f)
                val drop = if (most > 0f) sunk(climb, l.n("sink", 0.1f), most * grow) else climb * l.n("sink", 0.1f)
                val foot = floor + l.n("foot", 0f) * grow - l.n("lift", 0f) * upright + drop
                if (foot - wide * tall > hidden) continue
                scenery(l.img, (f.fullW - wide) / 2 - pan * l.n("pan", 0.2f), foot, wide, a, filter)
                val mist = l.n("mist", 0f) + l.n("mistmore", 0f) * smooth(0f, 0.6f, along)
                if (mist > 0f) mistBand(f, foot - l.n("misttop", 130f) * grow, max(foot + l.n("mistfoot", 40f), if (l.n("mistdown", 0f) > 0f) f.h else 0f), f.light.air, a * mist)
            }
            "left", "right" -> {
                val wide = (f.fullW * l.n("share", 0.4f)).coerceIn(l.n("w", 330f), l.n("wmax", l.n("w", 330f) * 1.5f))
                val most = l.n("most", 0f)
                val drop = if (most > 0f) sunk(climb, l.n("sink", 0.42f), most) else climb * l.n("sink", 0.42f)
                val foot = floor + l.n("foot", 0f) - l.n("lift", 46f) * upright + drop
                if (foot - wide * tall > hidden) continue
                val side = l.n("out", 70f)
                val x = (if (l.kind == "left") -side else f.fullW - wide + side) - pan * l.n("pan", 0.44f)
                scenery(l.img, x, foot, wide, a, filter, if (l.kind == "left") lean else -lean)
            }
            "drift" -> {
                val every = max(l.n("every", 1700f), f.h + 600f)
                val near = l.n("near", 0.22f)
                val y = wrap(l.n("y", 200f) + 300f + climb * near, every) - 300f + sin(t * 0.7f + i * 2.1f) * l.n("bob", 0f)
                val w = l.n("w", 160f)
                if (y - w * tall / 2 > hidden) continue
                val speed = l.n("speed", 0f)
                val place = l.n("x", 0.5f) * f.fullW + t * speed - pan * near
                val x = if (speed != 0f) wrap(place + w, f.fullW + 2 * w) - w else place
                sprite(l.img, x, y, w, rotation = (t * l.n("spin", 0f) + lean) * 0.0174533f, alpha = a, colorFilter = filter)
            }
            "glow" -> {
                val wide = max(f.fullW * l.n("wide", 1.2f), l.n("min", 860f))
                val y = l.n("top", 0f) * f.h + (if (l.n("most", 0f) > 0f) sunk(climb, l.n("sink", 0.03f), l.n("most", 0f)) else 0f)
                val x = (f.fullW - wide) / 2 - pan * l.n("pan", 0.05f) + lean
                scenery(l.img, x, y + wide * tall, wide, a, filter)
            }
        }
    }
}

private fun Light.hazed(haze: Float, tint: Color): ColorFilter {
    val k = 1f - haze
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                k * tint.red, 0f, 0f, 0f, air.red * haze * 255f, 0f, k * tint.green, 0f, 0f, air.green * haze * 255f,
                0f, 0f, k * tint.blue, 0f, air.blue * haze * 255f, 0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

/**
 * Her shadow on what is under her, drawn with the origin at the middle of its surface, [half] a width from its ends:
 * she is [aside] of the middle and [up] above it. The sun is on the right, so it falls to her left; the nearer she is the
 * smaller and darker it is, which also shows where she is about to land.
 */
internal fun DrawScope.herShadow(aside: Float, up: Float, half: Float, strength: Float, color: Color = Color(0xFF071512)) {
    if (up < -4f || up > SHADOW_REACH) return
    val x = aside - up * 0.16f
    val room = smooth(half + 4f, half - 14f, kotlin.math.abs(x)) // (none of it past the edge)
    val near = 1f - max(0f, up) / SHADOW_REACH
    val alpha = strength * near * near * room
    if (alpha <= 0.01f) return
    withTransform({ translate(x, 0f); scale(1f, 0.24f, Offset.Zero) }) { glow(0f, 0f, 19f + up * 0.13f, color, alpha); glow(0f, 0f, 11f + up * 0.08f, color, alpha * 0.7f) }
}
private const val SHADOW_REACH = 210f

/**
 * How far a star has turned: it rocks from side to side, always showing its face, and now and then spins right round.
 * As a share of the picture that holds its turn, which is half of one: a star looks the same from behind.
 */
internal fun starTurn(t: Float, phase: Float): Float {
    val p = ((t / 3.8f + phase * 0.37f) % 1f + 1f) % 1f
    val spin = smooth(0f, 1f, (p / 0.2f).coerceIn(0f, 1f))
    return spin + 0.13f * sin(t * 1.7f + phase * 2.3f)
}

/** One step of a thing's turn, out of the picture that holds them all ([cols] to a row). [turn] is in whole turns of the picture. */
internal fun DrawScope.turning(sheet: ImageBitmap, cols: Int, rows: Int, turn: Float, cx: Float, cy: Float, width: Float, alpha: Float = 1f) =
    cell(sheet, cols, rows, (((turn % 1f) + 1f) % 1f * cols * rows).toInt(), cx, cy, width, alpha = alpha)

/**
 * Picture number [k] of a sheet that holds many, [cols] to a row, drawn [width] units wide with its middle at ([cx], [cy]),
 * turned by [rotation] (radians) about it.
 */
internal fun DrawScope.cell(
    sheet: ImageBitmap, cols: Int, rows: Int, k: Int, cx: Float, cy: Float, width: Float,
    rotation: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f, alpha: Float = 1f, filter: ColorFilter? = null, blend: BlendMode = BlendMode.SrcOver,
) {
    if (sheet.width <= 2 || alpha <= 0f) return
    val pic = Shrink.of(sheet, width * cols * max(kotlin.math.abs(scaleX), kotlin.math.abs(scaleY)))
    val n = ((k % (cols * rows)) + cols * rows) % (cols * rows)
    val w = pic.width / cols; val h = pic.height / rows
    val s = width / w
    withTransform({
        translate(cx, cy)
        if (rotation != 0f) rotate(rotation * RAD, Offset.Zero)
        scale(s * scaleX, s * scaleY, Offset.Zero)
        translate(-w / 2f, -h / 2f)
    }) {
        drawImage(pic, IntOffset(n % cols * w, n / cols * h), IntSize(w, h), IntOffset.Zero, IntSize(w, h), alpha.coerceAtMost(1f), Fill, filter, blend, FilterQuality.Medium)
    }
}
