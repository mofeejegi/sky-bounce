package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import app.skybounce.core.Gale
import app.skybounce.core.Sail
import app.skybounce.game.GaleAir
import app.skybounce.game.GaleAir.Companion.part
import app.skybounce.game.Under
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The Gale: its dark sky, the gust as it climbs, and the sails it fills. Where the gust and the sails are comes from
 * the rules (core/Gale.kt); how dark it is and what flies about in the air from the scene (game/GaleAir.kt).
 * The wind of the rest of the sky is drawn with the same streamers (drawBreeze).
 */

/**
 * A gale's colours in one world. One set of paintings serves all five: the cloth and the wood of the sails go through
 * [cloth], and their stripe is laid over them again in [stripe] (null: as painted). The gust is [gust] by day and
 * [dusk] at night. [sky] is what the sky darkens to, and [loose] the colours of what the wind carries.
 */
private class GaleLook(val cloth: ColorFilter?, stripe: Color?, val gust: ColorFilter?, val dusk: ColorFilter, val sky: Color, val loose: List<Color>, val leaves: Boolean = false) {
    val stripe: ColorFilter? = stripe?.let { ColorFilter.tint(it, BlendMode.Modulate) }
}

/** Takes [grey] (0..1) of the colour out of a picture and gives what is left the colour [to]. */
private fun washed(to: Color, grey: Float): ColorFilter {
    fun row(c: Float, r: Float, g: Float, b: Float) = floatArrayOf(c * (0.3f * grey + r * (1f - grey)), c * (0.59f * grey + g * (1f - grey)), c * (0.11f * grey + b * (1f - grey)), 0f, 0f)
    return ColorFilter.colorMatrix(ColorMatrix(row(to.red, 1f, 0f, 0f) + row(to.green, 0f, 1f, 0f) + row(to.blue, 0f, 0f, 1f) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
}

/** By world: cloud and leaves on Earth, starlight on cream sails in Space, sunlight on silver sails on the Moon, red dust on Mars, amber cloud on Jupiter, ice on Europa. */
private val GALES = listOf(
    GaleLook(null, null, null, washed(Color(0xFFC0CCF0), 0.3f), Color(0xFF16263A), listOf(Color(0xFFC98B3A), Color(0xFF7D8F4A), Color(0xFFA5562E), Color(0xFFD9B45C)), leaves = true),
    GaleLook(washed(Color(0xFFFFF6E2), 0.6f), Color(0xFF3F6FB4), null, washed(Color(0xFFB9CBF6), 0.5f), Color(0xFF070D26), listOf(Color(0xFFFFF3CF), Color(0xFFBFDCFF))),
    GaleLook(washed(Color(0xFFF4F7FF), 0.85f), Color(0xFF7C8CC0), null, washed(Color(0xFFFFE9BE), 0.8f), Color(0xFF05070F), listOf(Color(0xFFFFF3CF), Color(0xFFFFE09A))),
    GaleLook(washed(Color(0xFFFFEBDC), 0.15f), Color(0xFFC4583A), washed(Color(0xFFF2A375), 0.75f), washed(Color(0xFFD0A6B0), 0.75f), Color(0xFF45180E), listOf(Color(0xFFE79A66), Color(0xFFC46A3C), Color(0xFFF5C79A))),
    GaleLook(washed(Color(0xFFFFEFC8), 0.1f), Color(0xFFC98A34), washed(Color(0xFFFFD293), 0.7f), washed(Color(0xFFDCC2B4), 0.6f), Color(0xFF0C2126), listOf(Color(0xFFFFD99A), Color(0xFFE8A850))),
    GaleLook(washed(Color(0xFFF2FAFF), 0.8f), Color(0xFF5FA9C4), washed(Color(0xFFE4F6FF), 0.75f), washed(Color(0xFFC6DCFF), 0.7f), Color(0xFF14283C), listOf(Color.White, Color(0xFFCDEBFA))),
)
// The four pictures of a sail, in the order of GameArt.sails.
private const val FULL = 0
private const val SLACK = 1
private const val STRUCK = 2
private const val TORN = 3

/**
 * World units to a pixel of the sail pictures, for a sail 60 units to each side of its middle (SAILS in art/build.mjs).
 * With it a sail is as wide beside her as on the page where the Gale was first tried, at the same level.
 */
private const val SAIL_UNIT = 166f / (768f * 0.62f)

private fun look(f: Frame, g: Gale) = GALES[f.c.run.worldAt(g.first) % GALES.size]
private fun tint(f: Frame, l: GaleLook): ColorFilter? = if (f.night > 0.5f) l.dusk else l.gust

/** The world time of the frame, which is between two steps of the rules. */
private fun now(f: Frame): Double = f.c.run.let { it.time - (1f - f.c.scene.stepAlpha) * it.cfg.fixedStep * it.timeScale }

/** The gale that is in view or that the sky is still dark from. */
private fun Frame.gale(): Gale? = c.run.gales.firstOrNull { sy(it.foot) > -40f && sy(it.top) < h + 40f }

private val skyBrushes = HashMap<Color, Brush>()

/** The sky darkens for as long as the gale lasts, and a little more in every gust. */
internal fun DrawScope.drawGaleSky(f: Frame) {
    val air = f.c.scene.air
    if (air.dark <= 0f) return
    val look = f.c.run.gales.firstOrNull()?.let { look(f, it) } ?: GALES[0]
    val a = air.dark * (0.36f + 0.2f * air.blow) * (1f - 0.35f * f.night)
    drawRect(look.sky, Offset.Zero, Size(f.fullW, f.h), alpha = a)
    // darkest overhead
    val brush = skyBrushes.getOrPut(look.sky) { Brush.verticalGradient(listOf(look.sky, look.sky.copy(alpha = 0f)), startY = 0f, endY = 1f) }
    withTransform({ scale(1f, f.h * 0.7f, Offset.Zero) }) { drawRect(brush, Offset.Zero, Size(f.fullW, 1f), alpha = air.dark * 0.45f) }
}

/** The gale behind her: the gust, the sails and what the wind carries. */
internal fun DrawScope.drawGale(f: Frame) {
    val g = f.gale() ?: return
    val run = f.c.run
    val look = look(f, g)
    val tint = tint(f, look)
    val t = now(f)
    drawStreams(f, g, tint, t, back = true)
    drawFronts(f, g, tint, t, 0.95f)
    // a shade that keeps her clear of the bright cloud, under the sails so that none is darkened by it
    glow(f.c.scene.displayX, f.sy(f.c.scene.displayY) - 4f, 95f, Color(0xFF0C1420), 0.55f * f.c.scene.air.front)
    val y = f.sy(g.foot) - g.rowGap.toFloat() * 0.42f
    if (y > -20f && y < f.h + 20f) label(f, "GALE · A FULL SAIL THROWS YOU THREE UP", f.w / 2, y, 9.5f, f.ink.copy(alpha = 0.85f), weight = FontWeight.ExtraBold, spacing = 1.6f, outline = f.halo)
    for (row in g.sails) {
        val at = f.sy(row[0].y)
        if (at < -90f || at > f.h + 90f) continue
        val dir = g.dir(g.band(row[0].row))
        for (s in row) drawSail(f, g, s, dir, look, t, run.cfg.worldWidth.toFloat())
    }
    drawLoose(f, g, look)
}

/** The gale in front of the sails, and still behind her: a thin veil of the gust and its nearest streamers. */
internal fun DrawScope.drawGaleNear(f: Frame) {
    val g = f.gale() ?: return
    val tint = tint(f, look(f, g))
    val t = now(f)
    drawFronts(f, g, tint, t, 0.16f)
    drawStreams(f, g, tint, t, back = false)
}

/** The front of each gust: a wall of cloud three rows high that crosses the sky, then the next three rows the other way. */
private fun DrawScope.drawFronts(f: Frame, g: Gale, tint: ColorFilter?, t: Double, alpha: Float) {
    if (g.began < 0) return
    val art = f.art.galeFront
    val grow = (g.rowGap / f.c.run.cfg.gap).toFloat() // (rows are further apart on a light world)
    val width = 900f * grow
    val left = f.cam0X - f.fullW / 2
    val right = f.cam0X + f.fullW / 2
    for (band in 0 until g.bands) {
        val y = f.sy(g.foot) - (band * g.rules.galeBand + 2) * g.rowGap.toFloat()
        if (y < -330f * grow || y > f.h + 330f * grow) continue
        val right0 = g.dir(band) > 0
        // the way it has come across the sky, 0 to [Frame.w], and further than that where the view is wider
        val from = (if (right0) left else f.w - right) - 140f * grow
        val to = (if (right0) right else f.w - left) + 760f * grow
        val e = (t - g.enters(0, band)) / g.cross * f.w // how far the first gust of all has come
        val apart = g.every / g.cross * f.w
        for (n in max(0, ceil((e - to) / apart).toInt())..floor((e - from) / apart).toInt()) {
            val p = (e - n * apart).toFloat()
            val x = if (right0) p else f.w - p
            val side = if (right0) 1f else -1f
            // (the picture's front edge is 760 of its 900 across, and its middle 290 of its 600 down)
            sprite(art, x + side * (450f - 760f) * grow, y + 10f * grow, width, flipX = !right0, scaleY = 1f + 0.03f * sin(f.t * 9f + band), alpha = alpha, colorFilter = tint)
        }
    }
}

/** The wind itself, in every row it is blowing in: long streamers, two deep [back] behind the sails and one in front. */
private fun DrawScope.drawStreams(f: Frame, g: Gale, tint: ColorFilter?, t: Double, back: Boolean) {
    if (g.began < 0) return
    val gap = g.rowGap.toFloat()
    val clock = f.t
    for (row in 1..g.rows) {
        val rowY = f.sy(g.foot) - row * gap
        if (rowY < -110f || rowY > f.h + 170f) continue
        val band = g.band(row)
        val right = g.dir(band) > 0
        for (k in 0 until if (back) 2 else 1) {
            val i = row * 7 + k * 3 + (if (back) 0 else 50)
            val len = (if (back) 620f else 860f) * (0.8f + part(i, 2) * 0.6f)
            // (measured along the wind, whichever way it blows)
            val p = wrap(part(i, 0) * STREAM_LOOP + clock * (if (back) 760f else 1250f) * (0.8f + part(i, 1) * 0.5f), STREAM_LOOP) - 560f
            fun blows(at: Float) = g.strength(band, (if (right) at else f.w - at).toDouble(), t).toFloat()
            // it fades in at one end of its loop and out at the other
            val a = max(blows(p + len * 0.2f), 0.7f * blows(p - len * 0.2f)) * smooth(-560f, -400f, p) * (1f - smooth(STREAM_LOOP - 720f, STREAM_LOOP - 560f, p))
            if (a < 0.02f) continue
            val x = if (right) p else f.w - p
            if (x + len / 2 < f.cam0X - f.fullW / 2 || x - len / 2 > f.cam0X + f.fullW / 2) continue
            val img = f.art.galeStreams[i % 4]
            val high = (if (back) 84f else 118f) * (0.7f + part(i, 4) * 0.7f)
            val squeeze = high / (len * img.height / img.width)
            sprite(img, x, rowY + part(i, 5) * 110f - 60f + sin(clock * 2f + i) * 8f, len, flipX = !right, scaleY = if (part(i, 6) > 0.5f) squeeze else -squeeze, alpha = a * (if (back) 0.8f else 0.55f), colorFilter = tint)
        }
    }
}
private const val STREAM_LOOP = 1900f

/**
 * The wind everywhere else: the gale's nearest streamers, in front of the trampolines and behind her, going the way the
 * air goes. They hang in the sky she climbs through, slow and faint in a breeze, quicker and clearer the harder it blows,
 * and gone in the lull before it turns round.
 */
internal fun DrawScope.drawBreeze(f: Frame) {
    val scene = f.c.scene
    val run = f.c.run
    // (a gale has a wind of its own; pale streamers show up well at night and need more body by day)
    val seen = (1f - scene.air.dark) * (0.9f - 0.4f * f.pale) * min(1f, (abs(scene.breeze) / BREEZE_FULL).pow(0.6f))
    if (seen < 0.015f) return
    val right = scene.breeze > 0f
    val world = run.worldAt() % GALES.size
    val tint = ColorFilter.tint(f.light.pale, BlendMode.Modulate)
    val shade = 0.42f * (1f - f.pale)
    val gap = run.cfg.gap.toFloat()
    val ground = f.sy(0f)
    for (row in max(1, ceil((ground - f.h - 110f) / gap).toInt())..floor((ground + 110f) / gap).toInt()) {
        if (run.gales.any { it.holds(-row * run.cfg.gap) }) continue
        // (a row goes along together, without end, whatever the view shows of it: the view zooms in and out)
        val gone = scene.breezeWay * (0.8f + part(row, 1) * 0.5f)
        val from = floor((f.cam0X - f.fullW / 2 - BREEZE_HALF - gone) / BREEZE_APART).toInt() - 1
        val to = floor((f.cam0X + f.fullW / 2 + BREEZE_HALF - gone) / BREEZE_APART).toInt()
        for (k in from..to) {
            val i = row * 11 + k * 5
            val x = gone + (k + part(i, 0)) * BREEZE_APART
            val len = 860f * (0.7f + part(i, 2) * 0.6f)
            val img = f.art.galeStreams[abs(i) % 4]
            val squeeze = 100f * (0.7f + part(i, 4) * 0.7f) / (len * img.height / img.width)
            val y = ground - row * gap + part(i, 5) * 110f - 55f + sin(f.t * 0.8f + i) * 6f
            val tall = if (part(i, 6) > 0.5f) squeeze else -squeeze
            val a = seen * (0.6f + 0.4f * part(i, 3))
            // (its own shade a little below it, or white air could not be seen on a white sky)
            if (shade > 0.05f) sprite(img, x, y + 7f, len, flipX = !right, scaleY = tall, alpha = a * shade, colorFilter = SHADES[world])
            sprite(img, x, y, len, flipX = !right, scaleY = tall, alpha = a, colorFilter = tint)
        }
    }
}
/** How strong a wind has to be for its streamers to be at their clearest. */
private const val BREEZE_FULL = 60f
/** How far apart the streamers of a row are, and half the length of the longest. */
private const val BREEZE_APART = 1050f
private const val BREEZE_HALF = 560f
/** The shade under a streamer by day, in each world. */
private val SHADES = listOf(Color(0xFF4E7C86), Color(0xFF35466E), Color(0xFF39435C), Color(0xFF8E3E22), Color(0xFF8A4A3C), Color(0xFF4C8DA6)).map { ColorFilter.tint(it, BlendMode.Modulate) }

/** One sail: sagging, or round with wind; pressed in under her feet; then torn, and blown away. */
private fun DrawScope.drawSail(f: Frame, g: Gale, s: Sail, dir: Int, look: GaleLook, t: Double, w: Float) {
    val scene = f.c.scene
    val still = scene.reducedMotion
    val d = dir.toFloat()
    val x = (s.prevX + (s.x - s.prevX) * scene.stepAlpha).toFloat()
    if (x < f.cam0X - f.fullW / 2 - 130f || x > f.cam0X + f.fullW / 2 + 130f) return
    val seed = s.row * 2.3f + s.number * 1.9f + g.first
    val rest = f.sy(s.y) + (if (still) 0f else GaleAir.bob(g, s, f.t))
    // it comes in at one end of its row and leaves at the other, out beyond the sides of the sky
    val m = g.margin.toFloat()
    val edge = smooth(0f, 45f, min(x + m, w + m - x))
    if (edge <= 0f) return
    val unit = SAIL_UNIT * (g.level.half / 60.0).toFloat()
    fun draw(state: Int, y: Float, alpha: Float, turn: Float = 0f, tall: Float = 1f, off: Float = 0f) {
        for (over in 0..if (look.stripe == null) 0 else 1) sprite(
            (if (over == 0) f.art.sails else f.art.sailStripes)[state], x + off, y, f.art.sails[state].width * unit, rotation = turn, flipX = dir < 0, scaleY = tall,
            alpha = alpha * edge, colorFilter = if (over == 0) look.cloth else look.stripe,
        )
    }

    val key = GaleAir.key(g, s)
    val dent = scene.give(Under.Sail, key)
    if (s.tornAt >= 0) {
        val gone = (t - s.tornAt).toFloat() - STRUCK_SECONDS
        if (gone < 0f) { draw(STRUCK, rest + dent, 1f); return }
        if (gone > 1.3f) return
        if (gone < 0.07f) draw(STRUCK, rest + dent, 1f - smooth(0.035f, 0.07f, gone))
        draw(TORN, rest - gone * gone * 70f + gone * 20f, min(1f, gone / 0.035f) * (1.5f - gone * 1.2f).coerceIn(0f, 1f), turn = d * gone * 1.2f, off = d * gone * (60f + gone * 300f))
        return
    }
    val blow = s.fill.toFloat()
    val full = ((blow - 0.1f) / 0.3f).coerceIn(0f, 1f)
    val flutter = if (still) 0f else sin(f.t * (7f + blow * 11f) + seed) * (0.012f + 0.03f * blow)
    val pressed = (dent / 9f).coerceIn(0f, 1f) // her feet are on it
    // One picture comes in over another before that one goes, so that a sail is never seen through.
    val stays = 1f - smooth(0.55f, 1f, pressed)
    // (the wind lifts the slack cloth nearly flat, and then blows it up round)
    if (full < 0.6f) draw(SLACK, rest + dent, stays * (1f - smooth(0.45f, 0.6f, full)), turn = flutter, tall = 1f - 0.5f * smooth(0f, 0.6f, full))
    if (full > 0.3f) draw(FULL, rest + 3f * full + dent, stays * smooth(0.3f, 0.45f, full), turn = flutter - d * 0.05f * full, tall = 0.5f + 0.5f * smooth(0.3f, 1f, full) + (if (still) 0f else 0.02f * sin(f.t * 23f + seed) * full))
    if (pressed > 0f) draw(STRUCK, rest + dent, smooth(0f, 0.55f, pressed))
}
/** How long a sail holds after her feet have left it before it tears. */
private const val STRUCK_SECONDS = 0.13f

/** A leaf, pointed at both ends, in a box two units wide. */
private val LEAF = Path().apply { moveTo(-1f, 0f); quadraticTo(0f, -1f, 1f, 0f); quadraticTo(0f, 1f, -1f, 0f); close() }

/** What the wind carries: leaves that tumble on Earth; elsewhere, and high above Earth where there are none, streaks of dust, ice or light. */
private fun DrawScope.drawLoose(f: Frame, g: Gale, look: GaleLook) {
    val air = f.c.scene.air
    if (air.dark <= 0f || f.c.scene.reducedMotion) return
    val leaves = look.leaves && f.space < 0.5f
    val colors = if (look.leaves && !leaves) GALES[2].loose else look.loose
    for (i in air.x.indices) {
        val y = f.sy(air.y[i])
        if (y < -20f || y > f.h + 20f || !g.holds(air.y[i].toDouble())) continue
        val rush = (abs(air.v[i]) / 900f).coerceAtMost(1f)
        val color = colors[i % colors.size]
        if (leaves) {
            val r = air.turn[i]
            withTransform({
                translate(air.x[i], y); rotate(sin(r) * 0.55f * 180f / PI.toFloat(), Offset.Zero)
                scale(5f + 9f * rush, abs(cos(r * 1.3f)) * 4.5f + 1.4f, Offset.Zero)
            }) { drawPath(LEAF, color, alpha = air.dark * (0.55f + 0.4f * rush)) }
        } else {
            // (a grain, drawn out into a fine streak by its speed)
            withTransform({ translate(air.x[i], y); rotate((part(i, 7) - 0.5f) * 9f, Offset.Zero); scale(1.6f + 26f * rush * (0.4f + part(i, 5)), 1.1f + part(i, 6) * 0.9f, Offset.Zero) }) {
                drawPath(LEAF, color, alpha = air.dark * (0.4f + 0.4f * rush))
            }
        }
    }
}

private var stormEdge: Brush? = null
private var stormW = 0f
private var stormH = 0f

/** The corners of the view close in during a gale. */
internal fun DrawScope.drawGaleEdges(f: Frame) {
    val air = f.c.scene.air
    if (air.dark <= 0f) return
    if (stormEdge == null || stormW != f.fullW || stormH != f.h) {
        stormEdge = Brush.radialGradient(0.4f to Color.Transparent, 1f to Color(0xFF080E1A), center = Offset(f.fullW / 2, f.h * 0.5f), radius = max(f.fullW, f.h) * 0.78f)
        stormW = f.fullW; stormH = f.h
    }
    drawRect(stormEdge!!, Offset.Zero, Size(f.fullW, f.h), alpha = air.dark * (0.34f + 0.28f * air.blow))
}
