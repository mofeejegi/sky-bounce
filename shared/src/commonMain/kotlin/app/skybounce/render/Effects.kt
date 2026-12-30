package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import app.skybounce.core.RunStatus
import app.skybounce.game.Palette
import app.skybounce.game.TRAIL_SECONDS
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

// What moves too fast or is too thin to be a picture: streaks of light and air, drawn from soft light rather than
// from lines, so that nothing in the sky has a hard edge that is not a thing.

/** A streak of light from its middle, [long] either way along ([dx], [dy]) and [wide] either side: it thins to nothing at both ends and has no edge. */
internal fun DrawScope.streak(x: Float, y: Float, dx: Float, dy: Float, long: Float, wide: Float, color: Color, alpha: Float) {
    if (alpha <= 0.005f) return
    withTransform({ translate(x, y); rotate(atan2(dy, dx) * RAD, Offset.Zero); scale(long, wide, Offset.Zero) }) { glow(0f, 0f, 1f, color, alpha) }
}

/** A sparkle: a point of light with four thin rays, one pair longer than the other, inside its own glow. */
internal fun DrawScope.sparkle(x: Float, y: Float, r: Float, rot: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f) return
    glow(x, y, r * 1.5f, color, 0.38f * alpha)
    withTransform({ translate(x, y); rotate(rot * RAD, Offset.Zero) }) {
        withTransform({ scale(r * 2.1f, r * 0.3f, Offset.Zero) }) { glow(0f, 0f, 1f, color, alpha) }
        withTransform({ scale(r * 0.26f, r * 1.5f, Offset.Zero) }) { glow(0f, 0f, 1f, color, alpha) }
    }
    glow(x, y, r * 0.75f, lerp(color, Color.White, 0.75f), alpha)
}

// ---------------------------------------------------------------- stars far off

private val STAR_COLORS = listOf(Color.White, Color(0xFFCFE0FF), Color(0xFFFFF0CF), Color.White, Color(0xFFE2D8FF))

/** Stars that twinkle over the painted ones at night: most are points, and a few are bright enough to throw rays. */
internal fun DrawScope.drawTwinkle(f: Frame, strength: Float) {
    val night = f.night * strength
    if (night <= 0.05f) return
    for (n in 0 until 40) {
        val x = wrap(n * 173.3f + 31f, f.fullW)
        val y = wrap(n * 97.7f + f.cam * 0.02f, f.h)
        // each has a slow beat of its own, and a quick shiver on top of it
        val tw = 0.62f + 0.38f * sin(f.t * (0.9f + (n % 7) * 0.16f) + n * 1.7f) * (0.75f + 0.25f * sin(f.t * 7.3f + n * 2.9f))
        val alpha = night * tw * (1f - y / f.h * 0.7f)
        val color = STAR_COLORS[n % STAR_COLORS.size]
        if (n % 8 == 0) {
            val r = 2.5f + (n % 3) * 0.7f
            glow(x, y, r * 3f, color, 0.24f * alpha)
            withTransform({ translate(x, y); scale(r * (2.2f + tw), r * 0.17f, Offset.Zero) }) { glow(0f, 0f, 1f, color, 0.75f * alpha) }
            withTransform({ translate(x, y); scale(r * 0.17f, r * (2.2f + tw), Offset.Zero) }) { glow(0f, 0f, 1f, color, 0.75f * alpha) }
            glow(x, y, r * 0.62f, Color.White, alpha)
        } else glow(x, y, 1.25f + (n % 3) * 0.55f, color, 0.95f * alpha)
    }
}

/** A shooting star, every seven seconds: a bright head, and a long tail that is left hanging and fades after it. */
internal fun DrawScope.drawShootingStar(f: Frame) {
    val spell = (f.t / 7f).toInt()
    val q = (f.t - spell * 7f) / 0.95f
    if (q >= 1f) return
    val x0 = wrap(spell * 311.7f, f.fullW * 0.8f) + f.fullW * 0.1f
    val y0 = wrap(spell * 173.3f, f.h * 0.35f) + f.h * 0.05f
    val dir = if (spell % 2 == 0) 1f else -1f
    val slope = 0.42f
    val go = 1f - (1f - min(1f, q / 0.7f)).let { it * it } // it slows as it burns up
    val hx = x0 + dir * 300f * go
    val hy = y0 + 300f * slope * go
    val long = min(150f, 300f * go) * (1f - 0.35f * q)
    val seen = smooth(0f, 0.12f, q) * smooth(1f, 0.55f, q)
    // (the tail is drawn from its middle, and is brightest a little behind the head)
    streak(hx - dir * long * 0.5f, hy - long * 0.5f * slope, 1f, dir * slope, long * 0.62f, 1.9f, Color(0xFFBFD8FF), 0.55f * seen)
    streak(hx - dir * long * 0.2f, hy - long * 0.2f * slope, 1f, dir * slope, long * 0.26f, 1.5f, Color.White, 0.9f * seen)
    val head = seen * smooth(0.8f, 0.6f, q)
    glow(hx, hy, 9f, Color(0xFFCFE0FF), 0.55f * head)
    glow(hx, hy, 2.6f, Color.White, head)
}

// ---------------------------------------------------------------- rising air

/** A column of air: nothing at its foot and its top, thin in between. One unit high. */
private val COLUMN = Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.White, 0.8f to Color.White, 1f to Color.Transparent, startY = 0f, endY = 1f)
private const val CURRENTS = 7
private const val BENDS = 13
private val riseX = FloatArray(BENDS)
private val riseY = FloatArray(BENDS)

/**
 * The rising air of a thermal, from [bottom] up to [top]. Threads of air climb it, each along a winding way of its own that
 * stays where it is in the sky, brightest at the top and drawn out to nothing below; and small bright motes are carried up
 * between them. [first] is the thermal's first level, so that no two are alike.
 */
internal fun DrawScope.drawRisingAir(f: Frame, bottom: Float, top: Float, first: Int) {
    val height = bottom - top
    val y0 = max(top, -20f)
    val y1 = min(bottom, f.h + 20f)
    if (y1 <= y0) return
    val time = if (f.c.scene.reducedMotion) 0f else f.t
    val pale = lerp(f.light.pale, Color.White, 0.25f)
    withTransform({ translate(0f, top); scale(1f, height, Offset.Zero) }) { drawRect(COLUMN, Offset.Zero, Size(f.w, 1f), alpha = 0.07f) }
    fun some(n: Int, salt: Int): Float { val v = sin(n * 12.9898f + salt * 78.233f + first * 3.7f) * 43758.547f; return v - floor(v) }
    // so many to a stretch of sky, whatever the height of the column: each goes round a stretch of its own
    val stretch = 760f
    for (tier in 0..(height / stretch).toInt()) for (i in 0 until CURRENTS) {
        val n = tier * CURRENTS + i
        val near = i % 3 == 0
        val long = (if (near) 330f else 230f) * (0.8f + 0.5f * some(n, 1))
        val along = wrap(some(n, 2) * stretch + time * (if (near) 270f else 190f) * (0.85f + 0.3f * some(n, 3)), stretch)
        // (how far up its stretch it is decides how clear it is, so it never appears or goes in one frame)
        val up = tier * stretch + along
        val head = bottom - up
        if (head + long < y0 || head > y1 || up > height + long * 0.3f) continue
        val seen = smooth(0f, 0.25f, along / stretch) * smooth(1f, 0.72f, along / stretch) * smooth(height + long * 0.3f, height - 120f, up)
        if (seen <= 0.02f) continue
        val lane = (i + 0.5f + (some(n, 4) - 0.5f) * 0.7f) / CURRENTS * f.w
        val swing = (if (near) 26f else 17f) * (0.7f + 0.6f * some(n, 5))
        val turn = 0.0125f + 0.006f * some(n, 6)
        fun way(k: Int, thread: Int) {
            for (j in 0 until BENDS) {
                val down = j / (BENDS - 1f)
                val at = up - down * long
                riseY[j] = head + down * long
                riseX[j] = lane + sin(at * turn + n * 1.9f) * swing + thread * sin(at * turn * 1.7f + n + k * 2.4f) * (3f + 5f * down)
            }
        }
        way(0, 0)
        for (layer in 0..1) drawPath(tape(riseX, riseY, BENDS, (if (near) 15f else 10f) - 6f * layer, 1f, 0.3f, 0.3f), pale, alpha = 0.085f * seen)
        for (k in 0 until if (near) 3 else 2) { way(k, 1); drawPath(tape(riseX, riseY, BENDS, if (near) 2.3f else 1.7f, 0f, 0.5f, 0.35f), pale, alpha = (if (near) 0.72f else 0.5f) * seen) }
    }
    for (i in 0 until (height / 85f).toInt()) {
        val along = wrap(i * 211f + time * (150f + (i % 5) * 32f), height)
        val y = bottom - along
        if (y < -30f || y > f.h + 30f) continue
        val x = wrap(i * 127.3f + 40f, f.w) + sin(along * 0.013f + i) * 12f
        val a = sin(along / height * PI.toFloat())
        val r = 1.5f + (i % 3) * 0.6f
        streak(x, y + 9f, 0f, 1f, 13f, r * 0.7f, pale, 0.5f * a)
        glow(x, y, r * 2.2f, pale, 0.6f * a)
        glow(x, y, r, Color.White, a)
    }
}

// ---------------------------------------------------------------- her speed

/** How many threads run through her trail. */
private const val THREADS = 3
private var alongX = FloatArray(128)
private var alongY = FloatArray(128)
private var threadX = FloatArray(128)
private var threadY = FloatArray(128)

/**
 * The trail behind her: air she has drawn along, drawn out to a point. Four layers one inside the other, so that it has
 * no edge, and a few bright threads that wind through it and come apart as it ages. Gold while she has a charged bounce.
 */
internal fun DrawScope.drawTrail(f: Frame) {
    val tr = f.c.scene.trail
    val n = tr.size
    if (n < 3) return
    if (alongX.size < n) { alongX = FloatArray(n * 2); alongY = FloatArray(n * 2); threadX = FloatArray(n * 2); threadY = FloatArray(n * 2) }
    val charged = f.c.run.charged > 0
    val color = if (charged) Color(0xFFFFCD6E) else lerp(f.light.pale, Color.White, 0.35f)
    fun upTo(life: Float): Int {
        var count = 0
        while (count < n && tr[n - 1 - count].age <= life) { val t = tr[n - 1 - count]; alongX[count] = t.x; alongY[count] = f.sy(t.y); count++ }
        return count
    }
    for (layer in 0..3) {
        val count = upTo(TRAIL_SECONDS * (1f - 0.2f * layer))
        if (count < 3) return
        drawPath(tape(alongX, alongY, count, 17f - 4.2f * layer, 0f, 0.25f), color, alpha = 0.105f + 0.02f * layer)
    }
    val count = upTo(TRAIL_SECONDS * 0.94f)
    for (k in 0 until THREADS) {
        var way = 0f
        for (i in 0 until count) {
            val a = max(0, i - 1); val b = min(count - 1, i + 1)
            var dx = alongX[b] - alongX[a]; var dy = alongY[b] - alongY[a]
            val len = hypot(dx, dy).coerceAtLeast(0.001f)
            dx /= len; dy /= len
            if (i > 0) way += hypot(alongX[i] - alongX[i - 1], alongY[i] - alongY[i - 1])
            // (it winds by how far along it is, so it stays where it was left while she flies on)
            val old = i.toFloat() / (count - 1)
            val off = sin(way * 0.028f + k * 2.1f - f.t * 5f) * (1.6f + 6.5f * old)
            threadX[i] = alongX[i] - dy * off; threadY[i] = alongY[i] + dx * off
        }
        drawPath(tape(threadX, threadY, count, 1.9f, 0f, 0.6f), if (charged) Color(0xFFFFF0C4) else Color.White, alpha = if (k == 0) 0.5f else 0.34f)
    }
}

/** What the ghost of the best turn leaves behind it, through the places in [tail] (x and y in the world, the latest first): gold light, drawn out to nothing. */
internal fun DrawScope.drawWake(f: Frame, x: Float, y: Float, tail: FloatArray) {
    alongX[0] = x; alongY[0] = y
    var count = 1
    for (k in 0 until tail.size / 2) if (!tail[k * 2].isNaN()) { alongX[count] = tail[k * 2]; alongY[count] = f.sy(tail[k * 2 + 1]); count++ }
    if (count < 3) return
    for (layer in 0..2) drawPath(tape(alongX, alongY, count, 15f - 5f * layer, 0f, 0.3f), Color(0xFFFFE9A8), alpha = 0.13f + 0.03f * layer)
}

/** The air rushing by when she is very fast: soft streaks, longer and fainter the nearer they are. */
internal fun DrawScope.drawSpeedLines(f: Frame) {
    val run = f.c.run
    val speed = hypot(run.player.vx, run.player.vy).toFloat()
    if (speed < 680f || run.status != RunStatus.Playing || f.c.scene.reducedMotion) return
    val a = min(1f, (speed - 680f) / 300f)
    val color = lerp(f.light.pale, Color.White, 0.4f)
    for (i in 0 until 16) {
        val near = i % 4 == 0
        val x = (i * 97f + f.t * 13f) % f.fullW
        val len = if (near) 120f + (i * 37) % 60 else 34f + (i * 37) % 46
        val y = wrap(i * 131f - f.t * (if (near) 1500f else 900f) * sign(run.player.vy.toFloat()), f.h + len * 2) - len
        val edge = if (abs(x - (f.c.playerX + f.fullW / 2 - f.cam0X)) > 120f) 1f else 0.25f
        streak(x, y, 0f, 1f, len, if (near) 3.4f else 1.5f, color, a * edge * (if (near) 0.26f else 0.62f))
    }
}

/** Where she is about to go: a string of small beads that grow smaller and fainter, and a ring of light where she will land. */
internal fun DrawScope.drawPrediction(f: Frame) {
    val p = f.c.prediction ?: return
    val n = p.points.size
    var i = 1
    while (i < n) {
        val pt = p.points[i]
        val far = i.toFloat() / n
        val x = pt.x.toFloat(); val y = f.sy(pt.y); val r = 3f - 1.2f * far; val a = 1f - far
        glow(x, y, r * 2.4f, if (f.pale > 0.5f) Color(0xFF16323A) else Color.White, 0.3f * a)
        drawCircle(f.ink, r, Offset(x, y), alpha = 0.62f * a)
        drawCircle(Color.White, r * 0.36f, Offset(x + r * 0.32f, y - r * 0.36f), alpha = 0.75f * a)
        i += 2
    }
    p.landing?.let {
        val x = it.x.toFloat(); val y = f.sy(it.y) + 12f
        val color = if (it.perfect) Palette.amber else f.ink
        withTransform({ translate(x, y); scale(1f, 0.33f, Offset.Zero) }) {
            glow(0f, 0f, 21f, color, if (it.perfect) 0.6f else 0.32f)
            drawCircle(color, 12.5f, Offset.Zero, alpha = if (it.perfect) 1f else 0.6f, style = Stroke(2.6f))
            drawCircle(Color.White, 12.5f, Offset(0.7f, -1.6f), alpha = if (it.perfect) 0.55f else 0.25f, style = Stroke(1.1f))
        }
    }
}
