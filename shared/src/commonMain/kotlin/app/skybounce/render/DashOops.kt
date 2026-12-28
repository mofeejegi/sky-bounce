package app.skybounce.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.core.BedType
import app.skybounce.core.DashPlace
import app.skybounce.game.Catalog
import app.skybounce.game.Palette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One comic pose of her for the Dash's result card, with the grey masks that change the colour of her scarf and
 * jacket. Frozen in the ice her jacket is blue and has no mask.
 */
class OopsPose(val img: ImageBitmap, val scarf: ImageBitmap, val jacket: ImageBitmap?) {
    val all: List<ImageBitmap> get() = listOfNotNull(img, scarf, jacket)
}

/** The pictures of the Dash's result card: a pose for each part of the course, and what goes with them. */
class OopsArt(
    val poses: Map<DashPlace, OopsPose>,
    /** Her hat, blown off as the balloon drags her along. */
    val hat: ImageBitmap,
    /** The Keeper laughing, one arm held out for his net. */
    val keeper: ImageBitmap,
    /** A hot air balloon with the air going out of it. */
    val popped: ImageBitmap,
    /** Her arm, waving a white flag, and its mask. */
    val flag: ImageBitmap, val flagJacket: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = poses.values.flatMap { it.all } + listOf(hat, keeper, popped, flag, flagJacket)
}

/** Whose turn it was and where: what a scene is dressed in. [zone] is the sky behind it. */
class OopsLook(val place: DashPlace, val world: Int, val zone: Int, val jacket: Int, val scarf: Int)

/** The moment of each scene that is shown when motion is reduced: the one that tells it best. */
internal fun stillOf(place: DashPlace): Float = when (place) {
    DashPlace.Seesaw -> 1.2f
    DashPlace.Launchers -> 2f
    DashPlace.Meteors -> 2.6f
    DashPlace.Hail -> 1.72f
    else -> 0.55f
}

private const val TURN = 2f * PI.toFloat()

/** The stage is 200 units high and at least 300 wide, with (0, 0) in its middle, however large it is drawn. */
private const val STAGE_W = 300f
private const val STAGE_H = 200f

/** A knock dying away: 1 at the moment it happens, swinging through 0 and settling there. */
private fun ring(since: Float, rate: Float = 24f, fade: Float = 5f): Float = if (since < 0f) 0f else cos(since * rate) * exp(-since * fade)
private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t
/** How high something thrown is, [t] of the way through its flight: 0 at both ends, 1 at the top. */
private fun arc(t: Float): Float = 4f * t * (1f - t)

private val OOPS_COWL = Catalog.scarves.map { ColorFilter.tint(it.tint, BlendMode.Modulate) }
private val OOPS_JACKET = Catalog.jackets.map { ColorFilter.tint(it, BlendMode.Modulate) }
private val NET_FAR = ColorFilter.tint(Color(0xFFB9A58F), BlendMode.Modulate)

/**
 * How a turn of the Dash ended, as a short comic scene that goes round and round: she is flat under the seesaw's
 * rock, head first in a cloud, stuck in a hoop. [t] is the seconds since the card came up, and [ha] the Keeper's laugh.
 */
internal fun DrawScope.drawOops(look: OopsLook, art: GameArt, t: Float, ha: TextLayoutResult?) {
    val s = min(size.width / STAGE_W, size.height / STAGE_H)
    val wide = size.width / s
    val tall = size.height / s
    withTransform({ translate(size.width / 2f, size.height / 2f); scale(s, s, Offset.Zero) }) {
        backdrop(art.backgrounds[look.zone.coerceIn(art.backgrounds.indices)], wide, tall)
        val stage = Stage(look, art, t, wide, tall)
        when (look.place) {
            DashPlace.Seesaw -> seesaw(stage)
            DashPlace.Launchers -> launchers(stage)
            DashPlace.Hoops -> hoops(stage)
            DashPlace.Hail -> hail(stage)
            DashPlace.Meteors -> meteor(stage)
            DashPlace.Balloons -> balloon(stage)
            DashPlace.Keeper -> keeper(stage, ha)
            DashPlace.Trampolines -> trampoline(stage)
        }
    }
}

private class Stage(val look: OopsLook, val art: GameArt, val t: Float, val wide: Float, val tall: Float) {
    val pose: OopsPose get() = art.oops.poses.getValue(look.place)
}

/** The sky the turn ended in, filling the stage, a little lighter so that she stands out from it. */
private fun DrawScope.backdrop(img: ImageBitmap, wide: Float, tall: Float) {
    if (img.width > 2) {
        val w = min(img.width.toFloat(), img.height * wide / tall)
        val h = w * tall / wide
        drawImage(
            img, IntOffset(((img.width - w) / 2f).toInt(), ((img.height - h) * 0.45f).toInt()), IntSize(w.toInt(), h.toInt()),
            IntOffset((-wide / 2f).toInt() - 1, (-tall / 2f).toInt() - 1), IntSize(wide.toInt() + 3, tall.toInt() + 3), filterQuality = FilterQuality.Medium,
        )
    }
    drawRect(LIGHT, Offset(-wide / 2f, -tall / 2f), Size(wide, tall))
}
private val LIGHT = Brush.radialGradient(0f to Color(0x59FFFFFF), 1f to Color(0x00FFFFFF), center = Offset.Zero, radius = 150f)

/** Her, [height] units tall in one of the poses, with her middle at ([x], [y]), in the colours she was wearing. */
private fun DrawScope.her(s: Stage, x: Float, y: Float, height: Float, turn: Float = 0f, sx: Float = 1f, sy: Float = 1f, pose: OopsPose = s.pose) {
    val w = height * pose.img.width / max(1, pose.img.height)
    sprite(pose.img, x, y, w, rotation = turn, scaleX = sx, scaleY = sy)
    if (s.look.scarf > 0) sprite(pose.scarf, x, y, w, rotation = turn, scaleX = sx, scaleY = sy, colorFilter = OOPS_COWL[s.look.scarf])
    if (s.look.jacket > 0) pose.jacket?.let { sprite(it, x, y, w, rotation = turn, scaleX = sx, scaleY = sy, colorFilter = OOPS_JACKET[s.look.jacket]) }
}

/** Clouds going by behind her: how fast she is going, and which way, in units a second. */
private fun DrawScope.passing(s: Stage, vx: Float, vy: Float, alpha: Float = 0.8f) {
    val w = s.wide + 160f
    val h = s.tall + 110f
    for (k in 0 until 5) {
        val near = 0.7f + 0.15f * k
        val x = wrapped(k * 137f + vx * near * s.t, w) - w / 2f
        val y = wrapped(k * 71f + vy * near * s.t, h) - h / 2f
        sprite(s.art.clouds[(k * 2) % s.art.clouds.size], x, y, 58f * near, alpha = alpha * near)
    }
}
private fun wrapped(v: Float, period: Float): Float = ((v % period) + period) % period

/** The cloud everything stands on, with its top about [y]. */
private fun DrawScope.floor(s: Stage, y: Float) {
    val c = s.art.clouds
    sprite(c[0], -s.wide * 0.3f, y + 24f, s.wide * 0.8f)
    sprite(c[5], s.wide * 0.3f, y + 22f, s.wide * 0.85f)
    sprite(c[0], 0f, y + 36f, s.wide * 1.25f)
}

/** Stars going round her head. */
private fun DrawScope.dizzy(s: Stage, x: Float, y: Float, wide: Float, alpha: Float = 1f) {
    for (k in 0 until 4) {
        val a = s.t * 4.2f + k * TURN / 4f
        val near = 0.5f + 0.5f * sin(a)
        sprite(s.art.star, x + cos(a) * wide, y + sin(a) * wide * 0.3f, 10f + 5f * near, rotation = sin(a * 2f) * 0.3f, alpha = alpha * (0.6f + 0.4f * near))
    }
}

/** A burst of cloud where something has landed, [since] seconds ago. */
private fun DrawScope.puff(s: Stage, x: Float, y: Float, since: Float, reach: Float = 46f) {
    if (since < 0f || since > 0.7f) return
    val u = since / 0.7f
    val out = 1f - (1f - u) * (1f - u)
    for (k in 0 until 7) {
        val a = PI.toFloat() * (1f + (k + 0.5f) / 7f)
        sprite(s.art.clouds[2 + (k % 2) * 2], x + cos(a) * reach * out, y + sin(a) * reach * 0.62f * out, 26f + 16f * out, alpha = 1f - u)
    }
}

// ---------------------------------------------------------------- the scenes, each a loop

/**
 * The rock comes down on her, rolls off along the plank, and its weight tosses her up like a pancake; she flops back
 * down on the plank, and that throws the rock up. (She is painted flat, so she stays as level as the plank in the air.)
 */
private fun DrawScope.seesaw(s: Stage) {
    val loop = 5.05f; val hit = 0.5f; val rolls = 2.3f; val rolled = 3.1f; val lands = 3.95f
    val t = s.t % loop
    val board = 236f
    val plank = s.art.seesaw[0]; val rock = s.art.seesaw[1]
    val boardH = board * plank.height / max(1, plank.width)
    val pivotY = 32f
    // 1 with her end down, -1 with the other
    val tip = when {
        t < 2.6f -> 1f
        t < rolled -> 1f - 2f * smooth(2.6f, rolled, t)
        t < lands -> -1f
        else -> -1f + 2f * smooth(lands, lands + 0.09f, t)
    } + 0.16f * (ring(t - hit) + ring(t - lands - 0.09f)) - 0.12f * ring(t - rolled)
    val angle = -tip * 0.21f
    // a point on the top of the board, [along] it from the pivot, and [up] off it
    fun x(along: Float, up: Float) = along * cos(angle) + up * sin(angle)
    fun y(along: Float, up: Float) = pivotY + along * sin(angle) - up * cos(angle)

    floor(s, 62f)
    sprite(s.art.launcher[2], 0f, pivotY + 27f, 104f, scaleY = 1.45f)
    sprite(plank, x(0f, -boardH * 0.08f), y(0f, -boardH * 0.08f), board, rotation = angle)

    // her: flat on her end of the board, or up in the air over it
    val at = -56f; val tallOfHer = 44f
    val under = t in hit..2.6f
    val squash = when {
        under -> 0.7f - 0.24f * ring(t - hit, 30f, 7f)
        t in 2.6f..rolled -> 1f + 0.3f * ring(t - 2.6f - 0.06f, 26f, 6f)
        t > lands -> 1f - 0.4f * ring(t - lands, 26f, 6f)
        else -> 1f
    }
    val flight = (t - rolled) / (lands - rolled)
    if (flight in 0f..1f) her(s, x(at, tallOfHer / 2f - 3f), y(at, tallOfHer / 2f - 3f) - 38f * arc(flight), tallOfHer, turn = angle - 0.17f * arc(flight), sy = 1f + 0.12f * arc(flight))
    else her(s, x(at, tallOfHer / 2f * squash - 3f), y(at, tallOfHer / 2f * squash - 3f), tallOfHer, turn = angle, sx = 1f + (1f - squash) * 0.25f, sy = squash)

    // the rock
    val rockW = 60f; val rockH = rockW * rock.height / max(1, rock.width)
    val back = -88f; val far = 82f
    val rest = tallOfHer * 0.7f - 15f
    val air = if (t < hit) t + loop - lands - 0.05f else t - lands - 0.05f
    val airs = loop + hit - lands - 0.05f
    when {
        t < hit || t >= lands + 0.05f -> {
            val u = air / airs
            sprite(rock, mix(x(far, 0f), x(back, 0f), u), mix(y(far, rockH / 2f), y(back, rockH / 2f + rest), u) - 210f * arc(u), rockW, rotation = -TURN * u)
        }
        t < rolls -> sprite(rock, x(back, 0f), y(back, rockH / 2f + rest - 3f * ring(t - hit, 30f, 7f)), rockW, rotation = angle)
        t < rolled -> {
            val u = ((t - rolls) / (rolled - rolls)).let { it * it }
            sprite(rock, x(mix(back, far, u), 0f), y(mix(back, far, u), rockH / 2f + rest * max(0f, 1f - u * 3f) - 2f), rockW, rotation = angle + TURN * u)
        }
        else -> sprite(rock, x(far, 0f), y(far, rockH / 2f - 2f), rockW, rotation = angle)
    }
    puff(s, x(back, 0f), y(back, 4f), t - hit, 58f)
    if (t in hit + 0.15f..rolled) dizzy(s, x(at + 26f, 46f), y(at + 26f, 46f), 27f, smooth(hit + 0.15f, hit + 0.4f, t))
}

/** The launcher throws her head over heels into a cloud. Her legs wave, then sink, and up comes a white flag. */
private fun DrawScope.launchers(s: Stage) {
    val loop = 6.3f; val fires = 0.12f; val lands = 1.05f; val sinks = 3.1f; val sunk = 3.6f; val flagUp = 3.75f; val flagDown = 5.3f; val drops = 5.75f
    val t = s.t % loop
    val left = -86f; val right = 62f
    floor(s, 74f)
    // the launcher, pressed down under her and springing up as it throws her
    val squeeze = if (t < fires) 1f - t / fires * 0.4f else if (t > loop - 0.05f) 1f else -0.9f * ring(t - fires, 21f, 3.2f)
    val plateY = 30f + 12f * squeeze
    val (plate, coil, base) = s.art.launcher
    sprite(base, left, 78f, 88f)
    val coilH = 72f - plateY
    val coilW = 27f
    sprite(coil, left, plateY + 4f + coilH / 2f, coilW, scaleY = coilH / (coilW * coil.height / max(1, coil.width)))
    val inCloud = 26f
    val tallOfHer = 122f
    val waiting = t < fires || t >= drops
    if (waiting) {
        // dropping onto it, the right way up for once
        val u = if (t < fires) 1f else (t - drops) / (loop - drops)
        her(s, left, mix(-190f, plateY - 58f, u * u), tallOfHer, turn = -TURN / 2f)
    }
    sprite(plate, left, plateY, 78f)
    if (!waiting && t < lands) {
        val u = (t - fires) / (lands - fires)
        her(s, mix(left, right, u), mix(-30f, inCloud, u) - 46f * arc(u), tallOfHer * 0.94f, turn = -TURN * 1.5f * (1f - u))
    } else if (t >= lands && t < sunk) {
        val sink = smooth(sinks, sunk, t)
        val wave = sin(t * 13f) * (0.1f + 0.05f * sin(t * 3f))
        // (she turns about her head, which stays where it is)
        val deep = inCloud + 7f * ring(t - lands, 18f, 5f) + 128f * sink
        val up = tallOfHer * 0.36f
        her(s, right + sin(wave) * up, deep + up - cos(wave) * up, tallOfHer, turn = wave, sx = 1f + 0.07f * sin(t * 26f))
    }
    val flag = smooth(flagUp, flagUp + 0.25f, t) * (1f - smooth(flagDown, flagDown + 0.25f, t))
    if (flag > 0f) {
        val h = 96f; val w = h * s.art.oops.flag.width / max(1, s.art.oops.flag.height)
        val swing = sin((t - flagUp) * 7.5f) * 0.2f
        val y = 104f - 84f * flag
        sprite(s.art.oops.flag, right + 18f, y + 40f, w, rotation = swing, dy = -40f)
        if (s.look.jacket > 0) sprite(s.art.oops.flagJacket, right + 18f, y + 40f, w, rotation = swing, dy = -40f, colorFilter = OOPS_JACKET[s.look.jacket])
    }
    val shake = ring(t - lands, 22f, 5f)
    sprite(s.art.clouds[1], right, 82f + 4f * shake, 138f, scaleX = 1f + 0.06f * shake, scaleY = 1f - 0.08f * shake)
    puff(s, right, 46f, t - lands, 62f)
    if (t in lands + 0.2f..sinks) dizzy(s, right, 46f, 40f)
}

/** Half way through a hoop and no further: she kicks, she heaves, and round it goes with her. */
private fun DrawScope.hoops(s: Stage) {
    val loop = 5f; val heaves = 1.7f; val slips = 3f; val turned = 4.1f
    val t = s.t % loop
    passing(s, -14f, 5f)
    val heave = smooth(heaves, heaves + 0.5f, t) * (1f - smooth(slips, slips + 0.06f, t))
    val over = smooth(slips + 0.05f, turned, t) * TURN
    val tallOfHer = 158f; val waist = 0.545f
    val hoopW = 118f
    withTransform({
        translate(heave * 1.6f * sin(s.t * 60f), 6f + 3f * sin(s.t * 1.7f) - 7f * heave)
        rotate((over + 0.05f * sin(s.t * 1.3f) + 0.1f * ring(t - turned, 12f, 3f)) * RAD, Offset.Zero)
    }) {
        val hoop = s.art.hoop
        clipRect(-300f, -300f, 300f, 0f) { sprite(hoop, 0f, 0f, hoopW) }
        val w = tallOfHer * s.pose.img.width / max(1, s.pose.img.height)
        val hipX = (0.5f - 0.35f) * w; val hipY = (0.5f - waist) * tallOfHer
        val kick = sin(s.t * 17f) * mix(0.17f, 0.05f, heave)
        withTransform({ rotate(kick * RAD, Offset.Zero); clipRect(-300f, -1.5f, 300f, 300f) }) { her(s, hipX, hipY, tallOfHer) }
        val stretch = 1f + 0.13f * heave + 0.1f * ring(t - slips, 20f, 5f)
        withTransform({ scale(1f - (stretch - 1f) * 0.5f, stretch, Offset.Zero); clipRect(-300f, -300f, 300f, 0f) }) { her(s, hipX, hipY, tallOfHer) }
        clipRect(-300f, 0f, 300f, 300f) { sprite(hoop, 0f, 0f, hoopW) }
    }
    // the effort of it
    if (heave > 0.3f) for (k in 0 until 3) {
        val u = wrapped(s.t * 1.8f + k / 3f, 1f)
        val side = if (k % 2 == 0) 1f else -1f
        drawCircle(Color(0xFF9FDCF2), 2.6f, Offset(side * (24f + 24f * u), -62f - 22f * arc(u) + 16f * u), alpha = 1f - u)
    }
}

/** In a block of ice to her chin, with the hail still coming. */
private fun DrawScope.hail(s: Stage) {
    val loop = 3.4f; val knock = 1.6f
    val t = s.t % loop
    val stones = s.look.world.coerceIn(0, 4) * 2
    fun stone(k: Int) = s.art.hail[(stones + k % 2) % s.art.hail.size]
    // the storm behind her
    for (k in 0 until 12) {
        val fall = wrapped(k * 53f + s.t * (190f + 13f * (k % 5)), s.tall + 40f) - s.tall / 2f - 20f
        val x = wrapped(k * 97f, s.wide) - s.wide / 2f
        drawLine(Color.White, Offset(x + 5f, fall - 18f), Offset(x + 1f, fall - 4f), 1.6f, alpha = 0.4f)
        sprite(stone(k), x, fall, 9f + 3f * (k % 3), rotation = s.t * 3f + k, alpha = 0.85f)
    }
    floor(s, 66f)
    val height = 150f; val foot = 84f
    val shiver = sin(s.t * 58f) * (0.7f + 0.9f * max(0f, sin(s.t * 2.6f)))
    val dent = 0.07f * ring(t - knock, 26f, 6f)
    val top = foot - height * (1f - dent)
    her(s, shiver, foot - height * (1f - dent) / 2f, height, turn = 0.03f * ring(t - knock, 17f, 4f), sx = 1f + dent * 0.7f, sy = 1f - dent)
    // what has come to rest round the ice
    for (k in 0 until 7) sprite(stone(k), -62f + k * 20f + (k % 2) * 5f, foot - 1f + (k % 3) * 3f, 12f + 2f * (k % 3), rotation = k.toFloat())
    // the stones that find her hat: two small ones and a large one, each off to a side of its own
    for ((k, hit) in listOf(0.4f, 1f, knock, 2.4f).withIndex()) {
        val big = hit == knock
        val w = if (big) 30f else 14f
        val before = hit - t
        val crown = top + 8f - w * 0.35f
        val hatX = -4f + (k - 1.5f) * 3f
        if (before in 0f..0.45f) sprite(stone(k), hatX, crown - before * 420f, w, rotation = before * 5f)
        val u = (t - hit) / 0.8f
        val side = if (k % 2 == 0) 1f else -1f
        if (u in 0f..1f) sprite(stone(k), hatX + side * 92f * u, crown - 34f * arc(u) + 150f * u * u, w, rotation = side * u * 9f)
        if (u in 0f..0.35f) sprite(s.art.star, hatX + side * 16f, crown - 4f, 26f * (1f - u), alpha = 1f - u / 0.35f)
    }
    // her breath
    val breath = wrapped(s.t, 1.7f) / 1.7f
    if (breath < 0.7f) sprite(s.art.clouds[2], 32f + 40f * breath, top + 34f - 12f * breath, 14f + 30f * breath, alpha = 0.85f * (1f - breath / 0.7f))
    if (t in knock + 0.1f..knock + 1.5f) dizzy(s, 0f, top - 4f, 32f, 1f - smooth(knock + 1.1f, knock + 1.5f, t))
}

/** All the way down on a falling rock, with nothing to do but wait. */
private fun DrawScope.meteor(s: Stage) {
    val loop = 5.2f
    val t = s.t % loop
    passing(s, 0f, -170f, 0.7f)
    for (k in 0 until 9) {
        val y = s.tall / 2f + 30f - wrapped(k * 47f + s.t * (420f + 30f * (k % 4)), s.tall + 90f)
        val x = wrapped(k * 83f, s.wide) - s.wide / 2f
        drawLine(Color.White, Offset(x, y), Offset(x, y + 26f), 1.6f, alpha = 0.45f)
    }
    val kind = METEOR_ART[s.look.world.coerceIn(METEOR_ART.indices)]
    val rock = s.art.meteors[kind]
    val x = 2f * sin(s.t * 31f) - 14f
    val y = 8f + 1.4f * sin(s.t * 43f) + 5f * sin(s.t * 1.9f)
    // the fire it trails, up past her
    for ((k, tail) in listOf(178f to 210f, 118f to 170f).withIndex()) {
        withTransform({ translate(x, y + 44f); scale(tail.first * (1f + 0.04f * sin(s.t * 27f + k)), tail.second * (1f + 0.07f * sin(s.t * 19f + k * 2f)), Offset.Zero) }) {
            drawPath(TAIL, TAIL_FADE, alpha = 0.42f, colorFilter = TAIL_TINT[kind])
        }
    }
    for (k in 0 until 8) {
        val u = wrapped(k / 8f + s.t * 1.4f, 1f)
        val side = if (k % 2 == 0) 1f else -1f
        drawCircle(if (k % 3 == 0) Color(0xFFFFE9A8) else Color(0xFFFFA24F), 3.4f * (1f - u) + 0.8f, Offset(x + side * (80f - 46f * u + 5f * sin(k * 2.1f)) + 3f * sin(s.t * 20f + k), y + 30f - 160f * u), alpha = 1f - u)
    }
    sprite(rock, x, y, 158f, rotation = 0.02f * sin(s.t * 23f))
    // she sighs, now and then
    val sigh = smooth(3.1f, 3.5f, t) * (1f - smooth(3.7f, 4.2f, t))
    val height = 116f
    her(s, x + 10f, y - 8f + height * 0.03f * sigh, height, turn = 0.015f * sin(s.t * 23f), sy = 1f - 0.06f * sigh, sx = 1f + 0.03f * sigh)
    // and thinks of nothing much
    val thought = smooth(0.6f, 0.85f, t) * (1f - smooth(4.2f, 4.4f, t))
    if (thought > 0f) {
        val bx = x + 78f; val by = y - 66f
        drawCircle(Color.White, 3.4f * thought, Offset(bx - 31f, by + 17f), alpha = 0.95f)
        drawCircle(Color.White, 5f * thought, Offset(bx - 25f, by + 9f), alpha = 0.95f)
        withTransform({ translate(bx, by - 8f); scale(thought, thought, Offset.Zero) }) {
            drawRoundRect(Color.White, Offset(-27f, -14f), Size(54f, 28f), CornerRadius(14f), alpha = 0.95f)
            for (k in 0 until 3) {
                val pop = smooth(1.1f + k * 0.45f, 1.25f + k * 0.45f, t)
                if (pop > 0f) drawCircle(Palette.ink, 3.6f * pop, Offset((k - 1) * 14f, 0f))
            }
        }
    }
    // another one goes by, in more of a hurry
    val pass = (t - 3f) / 0.8f
    if (pass in 0f..1f) sprite(rock, -s.wide * 0.38f, mix(-s.tall * 0.9f, s.tall * 0.9f, pass), 46f, rotation = 0.1f)
}

/** Holding on to a balloon that is letting go of its air. */
private fun DrawScope.balloon(s: Stage) {
    val loop = 5f
    val t = s.t % loop
    passing(s, -210f, 90f, 0.85f)
    val over = smooth(3.1f, 4.1f, t) * TURN
    val o = s.art.oops
    val mx = 12f + 20f * sin(s.t * 2.1f) + 1.5f * sin(s.t * 37f)
    val my = -10f + 13f * sin(s.t * 3.3f + 1f) + 1.5f * sin(s.t * 41f)
    withTransform({ rotate(-over * RAD, Offset.Zero) }) {
        // the air it is losing
        for (k in 0 until 8) {
            val u = wrapped(k / 8f + s.t * 1.7f, 1f)
            sprite(s.art.clouds[2 + (k % 2) * 2], mx - 96f * u, my + 8f + (52f + 20f * sin(k * 2.4f)) * u, 13f + 28f * u, alpha = 0.9f * (1f - u))
        }
        // her hat, trying to keep up
        sprite(o.hat, mx - 96f + 5f * sin(s.t * 5f), my - 24f + 8f * sin(s.t * 4.1f), 30f, rotation = 0.5f * sin(s.t * 6f))
        val w = 134f; val h = w * s.pose.img.height / max(1, s.pose.img.width)
        val flap = 0.07f * sin(s.t * 19f)
        // (she swings about her hands, which have hold of the mouth of it)
        withTransform({ translate(mx, my); rotate((flap + 0.12f * sin(s.t * 3.3f)) * RAD, Offset.Zero) }) { her(s, -0.465f * w, 0.4f * h, h, sy = 1f + 0.05f * sin(s.t * 23f)) }
        val bw = 112f; val bh = bw * o.popped.height / max(1, o.popped.width)
        withTransform({ translate(mx, my); rotate(0.09f * sin(s.t * 25f) * RAD, Offset.Zero); scale(1f + 0.05f * sin(s.t * 29f), 1f + 0.07f * sin(s.t * 33f + 1f), Offset.Zero) }) {
            sprite(o.popped, 0.3f * bw, -0.33f * bh, bw)
        }
    }
}

/** The Keeper dances with his net held out, and she sits in it with her arms crossed. */
private fun DrawScope.keeper(s: Stage, ha: TextLayoutResult?) {
    val beat = 0.56f
    val hop = (s.t % beat) / beat
    val odd = if ((s.t / beat).toInt() % 2 == 0) 1f else -1f
    floor(s, 74f)
    val o = s.art.oops
    val tall = 140f; val w = tall * o.keeper.width / max(1, o.keeper.height)
    val up = 13f * arc(hop)
    val press = 0.09f * ring(hop * beat, 22f, 8f)
    val lean = 0.07f * odd * sin(hop * PI.toFloat())
    val foot = 84f - up; val x = -48f
    drawOval(Color(0xFF6E6A9A), Offset(x - 52f, 79f), Size(76f, 11f), alpha = 0.26f - 0.012f * up)
    withTransform({ translate(x, foot); rotate(lean * RAD, Offset.Zero); scale(1f + press, 1f - press, Offset.Zero) }) { sprite(o.keeper, 0f, -tall / 2f, w) }
    // the net hangs from his fist, and swings after it
    val fx = x + 0.45f * w; val fy = foot - tall * (1f - press) * 0.605f + lean * 0.45f * w
    val swing = 0.2f * sin(s.t * PI.toFloat() / beat - 0.9f)
    val sack = s.art.keeper.sack
    val sackH = 98f; val sackW = sackH * sack.width / max(1, sack.height)
    val sulk = 1f + 0.05f * ring(hop * beat, 20f, 7f)
    withTransform({ translate(fx, fy); rotate(swing * RAD, Offset.Zero) }) {
        sprite(sack, 0f, sackH * 0.46f, sackW, flipX = true, alpha = 0.85f, colorFilter = NET_FAR)
        her(s, 1f, sackH * 0.6f, 60f, sx = sulk, sy = 2f - sulk)
        sprite(sack, 0f, sackH * 0.46f, sackW)
    }
    // his laugh
    if (ha != null && ha.size.width > 0) for (k in 0 until 3) {
        val u = wrapped(s.t / 1.7f + k / 3f, 1f)
        val hx = x + 62f + 46f * u + (k - 1) * 24f; val hy = -34f - 44f * u + (k % 2) * 8f
        val size = (25f + 6f * k) * smooth(0f, 0.12f, u) / ha.size.height
        val fade = 1f - smooth(0.7f, 1f, u)
        withTransform({ translate(hx, hy); rotate((k - 1) * 11f, Offset.Zero); scale(size, size, Offset.Zero) }) {
            val corner = Offset(-ha.size.width / 2f, -ha.size.height / 2f)
            drawText(ha, Palette.ink, corner + Offset(0f, ha.size.height * 0.07f), alpha = 0.55f * fade)
            drawText(ha, Color.White, corner, alpha = fade)
        }
    }
}

/** Worn out: flat on her back on a trampoline, going up and down with it, with her arms hanging over the edge. */
private fun DrawScope.trampoline(s: Stage) {
    val beat = 1.5f
    val t = s.t % beat
    passing(s, -12f, 0f)
    val bed = s.art.beds[s.look.world.coerceIn(s.art.beds.indices)].getValue(BedType.Normal)
    val x = -22f; val y = -6f - 11f * abs(sin(s.t * PI.toFloat() / beat)) + 3f * ring(t, 20f, 5f)
    sprite(bed, x, y, 236f)
    // her back is on the mat, and her head at the edge of it
    val back = y + 6f; val middle = x + 38f
    drawOval(Color.Black, Offset(middle - WORN * 0.46f, back - 5f), Size(WORN * 0.74f, 11f), alpha = 0.32f)
    val tall = WORN * s.pose.img.height / max(1, s.pose.img.width)
    val cy = (0.5f - 0.443f) * tall
    val breath = 1f + 0.025f * sin(s.t * TURN / 3f)
    withTransform({ translate(middle, back); scale(1f, breath, Offset.Zero) }) {
        // the arm in front swings a little, a moment after the trampoline moves. (its top is under her shoulder)
        withTransform({ rotate(0.07f * sin(s.t * TURN / beat - 0.9f) * RAD, WORN_SHOULDER); clipPath(WORN_ARM) }) { her(s, 0f, cy, tall) }
        withTransform({ clipPath(WORN_REST) }) { her(s, 0f, cy, tall) }
    }
}
/** How long she is, lying down, in units, and where the arm in front hangs from her, seen from the middle of her back. */
private const val WORN = 198f
private val WORN_SHOULDER = Offset(0.147f * WORN, -0.010f * WORN)
private val WORN_ARM = Path().apply { addRect(Rect(0.069f * WORN, -0.025f * WORN, 0.199f * WORN, 0.4f * WORN)) }
private val WORN_REST = Path().apply {
    val l = 0.069f * WORN; val r = 0.199f * WORN
    moveTo(-WORN, -WORN); lineTo(WORN, -WORN); lineTo(WORN, WORN); lineTo(r, WORN); lineTo(r, 0f); lineTo(l, 0f); lineTo(l, WORN); lineTo(-WORN, WORN); close()
}
