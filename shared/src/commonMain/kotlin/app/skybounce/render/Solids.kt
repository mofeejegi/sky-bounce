package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import app.skybounce.game.Particle
import app.skybounce.game.ParticleKind
import app.skybounce.game.SIGHT_DEPTH
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Small things with a body of their own: what flies off when something lands, bursts or breaks, what drifts in the air, and
// the balloons over her head. They were made in Blender (art/blender/bits.py and air_puffs.py), each as a sheet of the steps of
// its turn, so that they catch the light as they tumble.

/** The sheets of small things. [scrap], [paper] and the ring are grey: they are drawn in a colour. [puffs] and [dust] take their light live (see [Light]). */
class BitsArt(
    /** A safety balloon, rocking: 8 steps, 4 to a row. */
    val balloon: ImageBitmap,
    /** Torn balloon cloth: 8 pieces, 4 to a row. Confetti: 12 steps of one turn, 6 to a row. */
    val scrap: ImageBitmap,
    val paper: ImageBitmap,
    /** A dandelion's seed, rocking: 8 steps, 4 to a row. An ice flake, turning over: 12 steps, 6 to a row. Three wisps of dust, in a row. */
    val seed: ImageBitmap,
    val ice: ImageBitmap,
    val dust: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = listOf(balloon, scrap, paper, seed, ice, dust)
}

// ---------------------------------------------------------------- what flies off

/** The colours things are tinted with this frame, so that a burst of twenty pieces in one colour makes one filter and not twenty. */
private val dyes = HashMap<Color, ColorFilter>()
private fun dye(color: Color): ColorFilter { if (dyes.size > 40) dyes.clear(); return dyes.getOrPut(color) { ColorFilter.tint(color, BlendMode.Modulate) } }

internal fun DrawScope.drawParticles(f: Frame) {
    val lit = f.light.on(0.05f)
    for (q in f.c.scene.particles) {
        val a = q.life.coerceIn(0f, 1f)
        val y = f.sy(q.y)
        if (y < -120f || y > f.h + 120f) continue
        when (q.kind) {
            ParticleKind.Ring -> drawAirRing(f, q, y, min(1f, a * 1.6f))
            ParticleKind.Dust -> drawPuff(f, q, y, q.r * 4.9f, 0.66f, lit, flat = 0.82f)
            ParticleKind.Smoke -> drawPuff(f, q, y, q.r * 4.1f, 0.38f, lit)
            ParticleKind.Star -> sparkle(q.x, y, q.r * (1.1f + 0.7f * a), q.rot, q.color, min(1f, a * 1.5f))
            // (what tumbles shows its next step as it goes round, so its light changes with it; both kinds shrink a little as they go)
            ParticleKind.Confetti -> cell(f.art.bits.paper, 6, 2, tumble(q, 12), q.x, y, q.r * 4.4f * (0.7f + 0.3f * a), q.look * 0.9f + q.rot * 0.35f, alpha = min(1f, a * 2f), filter = dye(q.color))
            ParticleKind.Scrap -> cell(f.art.bits.scrap, 4, 2, q.look, q.x, y, q.r * 5.6f * (0.75f + 0.25f * a), q.rot, alpha = min(1f, a * 2f), filter = dye(q.color))
            ParticleKind.Chip -> {
                val stones = f.art.hail
                sprite(stones[(q.sort * 2 + q.look % 2) % stones.size], q.x, y, q.r * (1.5f + 0.35f * (q.look % 3)), rotation = q.rot * 1.4f, scaleY = 0.72f + 0.1f * (q.look % 4), alpha = min(1f, a * 2f))
            }
            ParticleKind.Spark -> {
                val fast = hypot(q.vx, q.vy)
                val long = (fast * 0.028f).coerceIn(2.5f, 13f)
                val dx = q.vx / max(1f, fast); val dy = q.vy / max(1f, fast)
                streak(q.x - dx * long * 0.5f, y - dy * long * 0.5f, dx, dy, long, q.r * 0.72f, q.color, a)
                glow(q.x, y, q.r * 1.7f, q.color, 0.3f * a)
                glow(q.x, y, q.r * 0.62f, lerp(q.color, Color.White, 0.7f), a)
            }
        }
    }
}

/** Which of [steps] steps of its turn a tumbling thing shows. */
private fun tumble(q: Particle, steps: Int): Int = (wrap(q.rot / (2f * PI.toFloat()) * 1.3f + q.look * 0.37f, 1f) * steps).toInt()

// ---------------------------------------------------------------- what drifts

private enum class Mote { Seed, Dust, Ice }

/**
 * What is adrift in a zone's air: how many, how wide each is, and its drift (view units a second). Earth's first three
 * zones have floating seeds; Mars has blowing dust; Jupiter has amber dust on its wind; Europa has flakes of ice sinking
 * slowly, turning over and over. High on Earth, in open space and at the Moon there is no air to carry anything.
 */
private class Motes(val kind: Mote, val count: Int, val size: Float, val vx: Float, val vy: Float, val alpha: Float)
private val SEEDS = Motes(Mote.Seed, 12, 23f, 9f, -7f, 1f)
private val MARS_DUST = Motes(Mote.Dust, 18, 30f, 46f, 3f, 1f)
private val JOVE_MOTES = Motes(Mote.Dust, 18, 30f, 70f, -2f, 1f)
private val ICE = Motes(Mote.Ice, 16, 16f, -5f, 12f, 1f)
private val ZONE_MOTES: List<Motes?> = listOf(
    SEEDS, SEEDS, SEEDS, null, /**/ null, null, null, null, /**/ null, null, null, /**/ MARS_DUST, MARS_DUST, MARS_DUST, /**/ JOVE_MOTES, JOVE_MOTES, JOVE_MOTES, /**/ ICE, ICE, ICE,
)

/** Ice is clear, not grey: against a bright sky it is seen as light. */
private val ICE_PALE = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0.62f, 0f, 0f, 0f, 108f, 0f, 0.6f, 0f, 0f, 116f, 0f, 0f, 0.55f, 0f, 128f, 0f, 0f, 0f, 1f, 0f)))

/** The small things adrift in this zone. Each one's place follows from its number and the time, so nothing is stored. */
internal fun DrawScope.drawMotes(f: Frame, zone: Int) {
    val m = ZONE_MOTES[zone] ?: return
    val spanX = f.fullW + 80f
    val spanY = f.h + 80f
    val tint = lerp(Color.White, Color(0xFFAEB8E0), f.night * (1f - f.space))
    val near = f.light.distance(0.06f, tint)
    val far = f.light.distance(0.3f, tint)
    val lit = f.light.on(0.12f)
    for (n in 0 until m.count) {
        val seed = n * 37.7f
        // each drifts at its own pace and wanders a little, in the same layer of the sky as the sights
        // and the mid-distance clouds: when the view moves they slide past with those
        val pace = 0.6f + (n % 5) * 0.2f
        val x = wrap(n * 211.3f + f.t * m.vx * pace + sin(f.t * 0.5f + seed) * 14f, spanX) - 40f
        val y = wrap(n * 137.9f + f.t * m.vy * pace - f.cam * SIGHT_DEPTH + sin(f.t * 0.4f + seed + 1.57f) * 9f, spanY) - 40f
        val close = n % 3 == 0
        val size = m.size * (if (close) 1.35f else 0.72f + (n % 4) * 0.12f)
        when (m.kind) {
            Mote.Seed -> cell(f.art.bits.seed, 4, 2, (wrap(f.t * 0.32f * pace + n * 0.29f, 1f) * 8).toInt(), x, y, size, sin(f.t * 0.7f + seed) * 0.16f, alpha = m.alpha, filter = if (close) near else far)
            Mote.Dust -> cell(f.art.bits.dust, 3, 1, n, x, y, size * (1f + 0.5f * (n % 2)), sin(f.t * 0.3f + seed) * 0.2f, alpha = m.alpha, filter = lit)
            Mote.Ice -> cell(f.art.bits.ice, 6, 2, (wrap(f.t * 0.36f * pace + n * 0.23f, 1f) * 12).toInt(), x, y, size, n * 0.8f + f.t * 0.2f, alpha = m.alpha * (if (close) 1f else 0.7f), filter = ICE_PALE)
        }
    }
}

// ---------------------------------------------------------------- over her head

private val stringPath = Path()

/** The safety balloons she carries: up to three, fanned out, each on its own string, behind her whichever way she turns ([facing], -1 to 1). */
internal fun DrawScope.drawSafetyBalloons(f: Frame, x: Float, y: Float, facing: Float, count: Int) {
    for (pass in 0..1) for (k in 0 until count) {
        val fan = k - (count - 1) / 2f
        val bx = x - 18f * facing + fan * 17f
        val by = y - 62f + sin(f.t * 2.2f + k * 1.3f) * 3f - (if (k == 1 && count == 3) 9f else 0f)
        val lean = fan * 0.16f + sin(f.t * 1.4f + k * 2.1f) * 0.05f
        val rock = wrap(f.t * 0.42f + k * 0.31f, 1f)
        if (pass == 0) {
            // the string: from the knot, hanging a little slack, to her hand
            val p = stringPath
            val kx = bx - sin(lean) * 14f - sin(rock * 2f * PI.toFloat()) * 1.2f; val ky = by + 14.4f
            p.rewind(); p.moveTo(x - 4f * facing, y - 14f)
            p.cubicTo(x - 9f * facing + fan * 3f, y - 22f, kx + 4f * sin(f.t * 1.9f + k), ky + 13f, kx, ky)
            drawPath(p, Color(0xFF5A3A40), alpha = 0.75f, style = Stroke(1.2f, cap = StrokeCap.Round))
            drawPath(p, Color(0xFFFFEBD2), alpha = 0.6f, style = Stroke(0.5f, cap = StrokeCap.Round))
        } else {
            // (each of the eight steps goes over into the next: at under four a second they would be seen to jump)
            val step = rock * 8; val lit = f.light.distance(0.03f, lerp(Color.White, Color(0xFFC9CCF0), f.night * 0.6f))
            cell(f.art.bits.balloon, 4, 2, step.toInt(), bx, by, 31f, lean, filter = lit)
            cell(f.art.bits.balloon, 4, 2, step.toInt() + 1, bx, by, 31f, lean, alpha = step - step.toInt(), filter = lit)
        }
    }
}
