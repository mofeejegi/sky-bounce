package app.skybounce.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.core.BedType
import app.skybounce.core.DashPlace
import app.skybounce.game.Palette
import app.skybounce.game.Rig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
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

/** The pictures of the Dash's result card: her painted poses, her faces and hands for the scenes she is jointed in, and what goes with them. */
class OopsArt internal constructor(
    val poses: Map<DashPlace, OopsPose>,
    /** The Keeper laughing, one arm held out for his net. */
    val keeper: ImageBitmap,
    /** A hot air balloon with the air going out of it, and what it is without any. */
    val popped: ImageBitmap, val limp: ImageBitmap,
    /** Her comic faces, in the order of [Face] after the four she has in the game. */
    val heads: List<ImageBitmap>,
    /** Her hands, in the order of [Hand] after the one she has in the game. */
    internal val hands: List<Piece>,
    /** Her head from the front (see [RigParts.headFront]) with her eyes shut. */
    val blink: ImageBitmap,
    /** A very small one. */
    val parasol: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = poses.values.flatMap { it.all } + heads + hands.map { it.img } + listOf(keeper, popped, limp, blink, parasol)
}

/** Whose turn it was and where: what a scene is dressed in. [zone] is the sky behind it. */
class OopsLook(val place: DashPlace, val world: Int, val zone: Int, val jacket: Int, val scarf: Int)

/** The moment of each scene that tells it best, for where it is drawn without playing (the rehearsal). */
internal fun stillOf(place: DashPlace): Float = when (place) {
    DashPlace.Seesaw -> 2.2f
    DashPlace.Launchers -> 1.9f
    DashPlace.Hoops -> 7.3f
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

private val NET_FAR = ColorFilter.tint(Color(0xFFB9A58F), BlendMode.Modulate)

/**
 * How a turn of the Dash ended, as a short comic scene that goes round and round: she is flat under the seesaw's
 * rock, head first in a cloud, stuck in a hoop. [t] is the seconds since the card came up,
 * [ha] the Keeper's laugh, and [painting] the sky it ended in (see [painting][app.skybounce.render.painting]).
 */
internal fun DrawScope.drawOops(look: OopsLook, art: GameArt, t: Float, ha: TextLayoutResult?, painting: ImageBitmap? = null) {
    val s = min(size.width / STAGE_W, size.height / STAGE_H)
    val wide = size.width / s
    val tall = size.height / s
    withTransform({ translate(size.width / 2f, size.height / 2f); scale(s, s, Offset.Zero) }) {
        backdrop(painting ?: art.airs[look.zone.coerceIn(art.airs.indices)], wide, tall)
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
    if (s.look.scarf > 0) sprite(pose.scarf, x, y, w, rotation = turn, scaleX = sx, scaleY = sy, colorFilter = COWL_TINT[s.look.scarf])
    if (s.look.jacket > 0) pose.jacket?.let { sprite(it, x, y, w, rotation = turn, scaleX = sx, scaleY = sy, colorFilter = JACKET_TINT[s.look.jacket]) }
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
 * The seesaw goes on for ever. The rock lands on her, and she waits under it with her chin in her hand; she shoves it
 * off, and it comes down on the other end and throws her up; she lands on her feet, very pleased, and that throws the
 * rock up; she looks up, and a parasol is all she has.
 */
private object Seesaw {
    const val LOOP = 7f
    const val HIT = 0.5f
    const val RESTS = 1.35f
    const val BRACES = 2.75f
    const val HEAVES = 3.12f
    /** The rock comes down on the far end, and up she goes. */
    const val FAR = 3.9f
    /** She comes down on hers, and up the rock goes. */
    const val BACK = 4.95f
    const val LOOKS = 6f
    const val COWERS = 6.3f

    private val COWER = stance(torso = 26f, head = -16f, armF = 120f, elbowF = 80f, wristF = 10f, armB = 130f, elbowB = 20f)
    private val SPLAT = stance(torso = -14f, head = -44f, armF = 128f, elbowF = 10f, wristF = 20f, armB = 104f, elbowB = 10f, wristB = 10f, hipF = -14f, kneeF = 6f, ankleF = 30f, hipB = 4f, kneeB = 26f, ankleB = 30f)
    private val BORED = stance(torso = -27f, head = -52f, armF = 118f, elbowF = 40f, armB = 90f, elbowB = 120f, hipF = -24f, hipB = -26f)
    private val BRACE = stance(torso = -12f, head = -40f, armF = 96f, elbowF = 40f, armB = 70f, elbowB = 60f, hipF = -4f, kneeF = 20f, hipB = -8f, kneeB = 30f)
    private val HEAVE = stance(torso = -20f, head = -58f, armF = 88f, elbowF = 6f, armB = 84f, elbowB = 8f, hipF = 34f, kneeF = 44f, ankleF = 30f, hipB = 24f, kneeB = 50f, ankleB = 30f)
    private val WATCH = stance(torso = -30f, head = -50f, armF = 100f, elbowF = 30f, armB = 84f, elbowB = 40f, hipF = -22f, kneeF = 40f, hipB = -26f, kneeB = 64f)
    private val THROWN = stance(torso = -14f, head = -30f, armF = 168f, elbowF = 8f, wristF = 16f, armB = 186f, elbowB = 8f, wristB = 16f, hipF = -22f, kneeF = 20f, ankleF = 20f, hipB = -34f, kneeB = 26f, ankleB = 20f)
    private val TUCK = stance(torso = 18f, head = 10f, armF = 74f, elbowF = 60f, armB = 60f, elbowB = 70f, hipF = 112f, kneeF = 118f, ankleF = 20f, hipB = 100f, kneeB = 124f, ankleB = 20f)
    private val REACH = stance(torso = 6f, head = 12f, armF = 112f, elbowF = 10f, armB = -104f, elbowB = 8f, hipF = 22f, kneeF = 20f, ankleF = 10f, hipB = -4f, kneeB = 24f, ankleB = 10f)
    private val SQUAT = stance(torso = 26f, head = -20f, armF = 60f, elbowF = 20f, armB = -50f, elbowB = 20f)
    private val TADA = stance(torso = -7f, head = -10f, armF = 134f, elbowF = 12f, wristF = 16f, armB = -146f, elbowB = 8f, wristB = -14f)

    val act by lazy {
        Act(LOOP) { t, a ->
            when {
                t < HIT - 0.05f -> COWER
                t < RESTS -> SPLAT
                t < BRACES -> BORED
                t < HEAVES -> BRACE
                t < HEAVES + 0.32f -> HEAVE
                t < FAR -> WATCH
                t < FAR + 0.26f -> THROWN
                t < BACK - 0.38f -> TUCK
                t < BACK -> REACH
                t < BACK + 0.2f -> SQUAT
                t < LOOKS + 0.1f -> TADA
                else -> COWER
            }.copyInto(a)
            when {
                // everything that sticks out from under the rock is shaken by it, and then her feet pass the time
                t in HIT..RESTS -> {
                    val shake = exp(-(t - HIT) * 4f) * sin((t - HIT) * 44f)
                    a[Rig.HIP_F] += 20f * shake; a[Rig.HIP_B] -= 22f * shake; a[Rig.SHOULDER_F] += 26f * shake; a[Rig.SHOULDER_B] -= 24f * shake
                }
                t in RESTS..BRACES -> {
                    a[Rig.KNEE_F] = 36f + 34f * sin((t - RESTS) * 7.4f); a[Rig.KNEE_B] = 36f - 34f * sin((t - RESTS) * 7.4f)
                    a[Rig.ANKLE_F] = 24f; a[Rig.ANKLE_B] = 24f
                }
                t in BACK + 0.2f..LOOKS -> a[Rig.TORSO] += 3f * sin((t - BACK) * 9f)
            }
            when { t in HIT - 0.05f..HIT + 0.15f -> 2.6f; t in HEAVES..HEAVES + 0.3f -> 1.8f; t in FAR..FAR + 0.2f -> 2.2f; t in RESTS..BRACES -> 0.8f; else -> 1.15f }
        }
    }
    val looks = Looks(
        0f to Face.Wince, HIT to Face.Dazed, RESTS + 0.12f to Face.FedUp, BRACES + 0.05f to Face.Strain, HEAVES + 0.26f to Face.Joy,
        FAR to Face.Yell, BACK + 0.12f to Face.Joy, LOOKS to Face.UhOh, COWERS + 0.2f to Face.Wince,
    )
}

private fun DrawScope.seesaw(s: Stage) {
    val t = s.t % Seesaw.LOOP
    val board = 240f
    val plank = s.art.seesaw[0]; val rock = s.art.seesaw[1]
    val boardH = board * plank.height / max(1, plank.width)
    val pivotY = 45f
    // 1 with her end down, -1 with the other
    val tip = when {
        t < Seesaw.FAR -> 1f
        t < Seesaw.BACK -> 1f - 2f * smooth(Seesaw.FAR, Seesaw.FAR + 0.1f, t)
        else -> -1f + 2f * smooth(Seesaw.BACK, Seesaw.BACK + 0.1f, t)
    } + 0.2f * (ring(t - Seesaw.HIT) + ring(t - Seesaw.BACK - 0.1f)) - 0.14f * ring(t - Seesaw.FAR - 0.1f)
    val slope = -0.2f
    val angle = tip * slope
    // a point [along] the top of the board from the pivot and [up] off it, with the board at [a]
    fun on(along: Float, up: Float, a: Float = angle) = Offset(along * cos(a) + up * sin(a), pivotY + along * sin(a) - up * cos(a))

    val jolt = 5f * ring(t - Seesaw.HIT, 40f, 9f) + 2.5f * ring(t - Seesaw.FAR, 40f, 9f) + 2f * ring(t - Seesaw.BACK, 40f, 9f)
    withTransform({ translate(0f, jolt) }) {
        floor(s, 72f)
        sprite(s.art.launcher[2], 0f, pivotY + 26f, 104f, scaleY = 1.4f)
        on(0f, -boardH * 0.08f).let { sprite(plank, it.x, it.y, board, rotation = angle) }

        val d = Doll(s.art, s.look.jacket, s.look.scarf)
        d.size = 1.36f
        Seesaw.act.at(t, d.a); Seesaw.looks.on(d, t)
        val feet = -80f; val hips = -58f
        val low = 8.5f + 2f * ring(t - Seesaw.HIT, 34f, 8f)
        // how far she is from standing straight, in her units
        val sink = when {
            t < Seesaw.HIT -> 13f
            t < Seesaw.BACK -> 9f
            t < Seesaw.LOOKS -> (9f + 8f * smooth(Seesaw.BACK, Seesaw.BACK + 0.09f, t)) * (1f - smooth(Seesaw.BACK + 0.14f, Seesaw.BACK + 0.34f, t)) - 1.4f * ring(t - Seesaw.BACK - 0.34f, 17f, 5f)
            else -> 13f * smooth(Seesaw.LOOKS + 0.12f, Seesaw.COWERS + 0.1f, t) + 0.5f * sin(t * 40f) * smooth(Seesaw.COWERS, Seesaw.COWERS + 0.2f, t)
        }
        fun standing(a: Float) = on(feet, 0f, a) + Offset(3f, -(40.8f - max(0f, sink)) * d.size)
        val heave = arc(((t - Seesaw.HEAVES) / 0.42f).coerceIn(0f, 1f))
        when {
            t < Seesaw.HIT - 0.09f || t >= Seesaw.BACK -> standing(angle).let { d.x = it.x; d.y = it.y }
            t < Seesaw.HIT -> {
                val u = smooth(Seesaw.HIT - 0.09f, Seesaw.HIT, t); val a = standing(angle); val b = on(hips, low)
                d.x = mix(a.x, b.x, u); d.y = mix(a.y, b.y, u); d.turn = u * (TURN / 4f + angle)
            }
            t < Seesaw.FAR -> {
                on(hips, low + 15f * heave).let { d.x = it.x; d.y = it.y }
                d.turn = TURN / 4f + angle + 0.2f * heave
                val flat = ring(t - Seesaw.HIT, 26f, 7f)
                d.sx = 1f - 0.26f * flat; d.sy = 1f + 0.1f * flat
            }
            else -> {
                val u = (t - Seesaw.FAR) / (Seesaw.BACK - Seesaw.FAR)
                val a = on(hips, low, slope); val b = standing(-slope)
                // (the board throws her: she does not go through it. and she goes round the word on the card, which is up in the corner)
                d.x = mix(a.x, b.x, u) + (52f + 40f * u) * arc(u); d.y = min(mix(a.y, b.y, u) - 48f * arc(u), on(hips, low + 4f).y)
                // (the end of the board comes up under her feet, so they go over her head)
                d.turn = mix(TURN / 4f + slope, TURN, mix(u, smooth(0f, 1f, u), 0.4f))
            }
        }
        if (t >= Seesaw.BACK || t < Seesaw.HIT - 0.09f) {
            on(feet + 10f, 0f).let { d.stand(true, it.x, it.y, angle) }
            on(feet - 6f, 0f).let { d.stand(false, it.x, it.y, angle) }
        }

        val lands = smooth(Seesaw.BACK - 0.16f, Seesaw.BACK, t)
        if (t < Seesaw.BACK && lands > 0f) {
            on(feet + 10f, 0f, -slope).let { d.stand(true, it.x, it.y, -slope, lands) }
            on(feet - 6f, 0f, -slope).let { d.stand(false, it.x, it.y, -slope, lands) }
        }

        // her hands: her chin in one and the fingers of the other drumming; both flat on the board; and round the stick of a parasol
        val rests = smooth(Seesaw.RESTS + 0.05f, Seesaw.RESTS + 0.4f, t) * (1f - smooth(Seesaw.BRACES, Seesaw.BRACES + 0.14f, t))
        val braces = smooth(Seesaw.BRACES, Seesaw.BRACES + 0.14f, t) * (1f - smooth(Seesaw.HEAVES + 0.4f, Seesaw.HEAVES + 0.6f, t))
        val cowers = if (t < Seesaw.HIT) 1f else smooth(Seesaw.LOOKS + 0.14f, Seesaw.COWERS, t)
        d.handB = when { t < Seesaw.HIT -> Hand.Fist; t < Seesaw.RESTS + 0.1f -> Hand.Splayed; t < Seesaw.FAR -> Hand.Fist; t < Seesaw.LOOKS + 0.2f -> Hand.Splayed; else -> Hand.Fist }
        d.handF = when { t in Seesaw.BRACES + 0.06f..Seesaw.HEAVES + 0.5f -> Hand.Flat; t in Seesaw.HIT..Seesaw.RESTS + 0.1f || t in Seesaw.FAR..Seesaw.LOOKS + 0.2f || t < Seesaw.HIT || t > Seesaw.LOOKS -> Hand.Splayed; else -> Hand.Loose }
        if (rests > 0f) {
            val chin = d.onHead(3.6f, 0.4f)
            d.reach(true, chin.x + 0.5f, chin.y + 4.2f * d.size, rests, along = TURN / 2f)
            val drum = max(0f, sin((t - Seesaw.RESTS) * 19f)) * smooth(0.2f, 0.5f, sin((t - Seesaw.RESTS) * 3.6f))
            on(hips + 50f, 1.8f).let { d.reach(false, it.x, it.y, rests, along = TURN / 4f - angle + 0.22f * drum) }
        }
        if (braces > 0f) {
            on(hips + 44f, 5f).let { d.reach(false, it.x, it.y, braces, along = -angle) }
            on(hips + 36f, 6f).let { d.reach(true, it.x, it.y, braces, along = -angle) }
        }
        if (cowers > 0f) d.reach(true, d.x + 1f, d.y - 35f * d.size, cowers, along = TURN / 2f + 0.05f)

        // what is coming, on the board round her feet
        val shade = if (t < Seesaw.HIT) 1f else smooth(Seesaw.LOOKS - 0.15f, Seesaw.LOOP, t)
        if (shade > 0f) withTransform({ on(feet + 6f, 0f).let { translate(it.x, it.y) }; rotate(angle * RAD, Offset.Zero) }) { drawOval(Color(0xFF3A3560), Offset(-27f * shade, 0.5f), Size(54f * shade, 7f), alpha = 0.36f * shade) }

        // the ends of her scarf: streaming behind her in the air, and otherwise in the breeze
        when {
            t in Seesaw.FAR..Seesaw.BACK -> { val up = (t - Seesaw.FAR) / (Seesaw.BACK - Seesaw.FAR) * 2f - 1f; d.tails(this, s.t, -1f, mix(-0.3f, -up, smooth(-0.8f, -0.1f, up)), 1f) }
            t in Seesaw.HIT..Seesaw.FAR -> d.tails(this, s.t, -1f, -0.62f, 0.6f, 0.72f)
            else -> d.tails(this, s.t, -1f, if (t >= Seesaw.BACK) mix(-1f, 0.3f, smooth(Seesaw.BACK, Seesaw.BACK + 0.24f, t)) else 0.3f, 0.7f, 0.85f)
        }
        d.farArm(this); d.legs(this)
        // (the rock is on her legs and the small of her back, behind her head)
        val under = t in Seesaw.HIT..Seesaw.HEAVES + 0.14f
        if (!under) d.trunk(this)

        // the rock
        val rockW = 58f; val rockH = rockW * rock.height / max(1, rock.width)
        val far = 86f; val rest = low + 6.4f * d.size * d.sx + rockH / 2f - 6f
        val airs = Seesaw.LOOP + Seesaw.HIT - Seesaw.BACK - 0.06f
        val air = (if (t < Seesaw.HIT) t + Seesaw.LOOP - Seesaw.BACK - 0.06f else t - Seesaw.BACK - 0.06f) / airs
        when {
            t < Seesaw.HIT || air >= 0f -> {
                val a = on(far, rockH / 2f, -slope); val b = on(hips - 15f, rest, slope)
                sprite(rock, mix(a.x, b.x, air), mix(a.y, b.y, air) - 640f * arc(air), rockW, rotation = -TURN * air)
            }
            t < Seesaw.HEAVES + 0.14f -> {
                // it wobbles as she takes the weight of it
                val push = smooth(Seesaw.BRACES, Seesaw.HEAVES, t)
                val p = on(hips - 15f + 1.5f * sin(t * 47f) * push, rest + 15f * heave - 2f * push)
                sprite(rock, p.x, p.y, rockW, rotation = angle + 0.03f * sin(t * 39f) * push + 0.06f * ring(t - Seesaw.HIT, 30f, 6f))
            }
            t < Seesaw.FAR -> {
                val u = (t - Seesaw.HEAVES - 0.14f) / (Seesaw.FAR - Seesaw.HEAVES - 0.14f)
                val a = on(hips - 15f, rest + 15f * arc(0.14f / 0.42f)); val b = on(far, rockH / 2f - 2f)
                sprite(rock, mix(a.x, b.x, u), mix(a.y, b.y, u) - 52f * arc(u), rockW, rotation = angle + TURN * u)
            }
            else -> on(far, rockH / 2f - 2f).let { sprite(rock, it.x, it.y, rockW, rotation = angle) }
        }
        if (under) d.trunk(this)

        // the parasol: it pops open over her, and does what a parasol can
        val shadeH = 34f * d.size; val shadeW = shadeH * s.art.oops.parasol.width / max(1, s.art.oops.parasol.height)
        if (cowers > 0.3f) {
            val hand = d.palm(true); val open = smooth(Seesaw.LOOKS + 0.2f, Seesaw.COWERS, t)
            val pop = if (t < Seesaw.HIT) 1f else 0.16f + 0.84f * open + 0.22f * ring(t - Seesaw.COWERS, 22f, 6f)
            withTransform({ translate(hand.x, hand.y); rotate(-9f + 1.4f * sin(t * 43f), Offset.Zero); scale(pop, 1f, Offset.Zero) }) { sprite(s.art.oops.parasol, 0f, -shadeH * 0.2f, shadeW) }
        }
        val gone = t - Seesaw.HIT
        if (gone in 0f..1.1f) sprite(s.art.oops.parasol, -92f - 52f * gone, -14f - 150f * gone + 190f * gone * gone, shadeW, rotation = -0.5f - 7f * gone, scaleY = 0.72f)
        d.nearArm(this)

        on(hips, 4f).let { puff(s, it.x, it.y, gone, 74f) }
        on(far, 2f).let { puff(s, it.x, it.y, t - Seesaw.FAR, 40f) }
        on(feet, 2f).let { puff(s, it.x, it.y, t - Seesaw.BACK, 34f) }
        if (t in Seesaw.HIT + 0.12f..Seesaw.RESTS + 0.4f) d.onHead(0f, -4f).let { dizzy(s, it.x - 2f, it.y - 19f, 27f, smooth(Seesaw.HIT + 0.12f, Seesaw.HIT + 0.3f, t) * (1f - smooth(Seesaw.RESTS + 0.1f, Seesaw.RESTS + 0.4f, t))) }
        glints(s, d.x + 2f, d.y - 22f, t - Seesaw.BACK - 0.26f)
    }
}

/** She did it: a few stars burst out round her raised hands, [since] seconds ago. */
private fun DrawScope.glints(s: Stage, x: Float, y: Float, since: Float) {
    if (since !in 0f..0.8f) return
    val u = since / 0.8f
    for (k in 0 until 6) {
        val a = TURN * (0.52f + k * 0.092f)
        val out = 40f + 16f * (1f - (1f - u) * (1f - u))
        sprite(s.art.star, x + cos(a) * out, y + sin(a) * out * 0.8f, 14f * (1f - u * 0.6f), rotation = u * 2f + k, alpha = 1f - u * u)
    }
}

/**
 * The launcher throws her head over heels into a cloud. Her legs kick, and go under; up she comes with a beard of cloud,
 * shakes it off, and jumps straight back on the launcher.
 */
private object Launch {
    const val LOOP = 7.8f
    const val FIRES = 0.12f
    const val LANDS = 1.05f
    const val KICKS = 1.4f
    const val STOPS = 2.35f
    const val SINKS = 2.75f
    const val RISES = 3.3f
    const val SHAKES = 4.45f
    const val TURNS = 5.2f
    const val JUMPS = 5.95f
    const val HOME = 6.75f
    /** She looks round first, and the rest of her follows. */
    const val LOOKS = 0.42f
    const val AFTER = 0.11f
    const val FOLLOWS = 0.46f
    /** When she turns round again, on the launcher. */
    const val AGAIN = HOME + 0.2f

    /** Which way she faces [since] a turn that takes [long] began: 1 the way she was, 0 to us, -1 the other. */
    fun round(since: Float, long: Float) = cos(PI.toFloat() * (since / long).coerceIn(0f, 1f))

    private val CROUCH = stance(torso = 34f, head = -26f, armF = -30f, elbowF = 30f, armB = -56f, elbowB = 24f)
    private val FLUNG = stance(torso = -16f, head = -14f, armF = 168f, elbowF = 10f, wristF = 14f, armB = 190f, elbowB = 10f, wristB = -14f, hipF = -18f, kneeF = 24f, ankleF = 26f, hipB = -34f, kneeB = 34f, ankleB = 26f)
    private val BALL = stance(torso = 22f, head = 6f, armF = 96f, elbowF = 40f, armB = 40f, elbowB = 80f, hipF = 108f, kneeF = 112f, ankleF = 20f, hipB = 70f, kneeB = 118f, ankleB = 20f)
    private val DIVE = stance(torso = 4f, head = -8f, armF = 170f, elbowF = 6f, armB = 176f, elbowB = 6f, hipF = 14f, kneeF = 10f, ankleF = 30f, hipB = -18f, kneeB = 14f, ankleB = 30f)
    private val STIFF = stance(hipF = 10f, kneeF = 0f, ankleF = 34f, hipB = -14f, kneeB = 0f, ankleB = 34f, armF = 172f, elbowF = 4f, armB = 176f, elbowB = 4f)
    private val PEEP = stance(torso = 3f, head = -4f, armF = 16f, elbowF = 10f, armB = -18f, elbowB = 14f)
    private val LEAP = stance(torso = 16f, head = -12f, armF = 128f, elbowF = 12f, armB = -60f, elbowB = 30f, hipF = 74f, kneeF = 60f, ankleF = 20f, hipB = -34f, kneeB = 40f, ankleB = 10f)

    val act by lazy {
        Act(LOOP) { t, a ->
            when {
                t < FIRES -> CROUCH
                t < 0.36f -> FLUNG
                t < 0.8f -> BALL
                t < LANDS -> DIVE
                t < RISES -> STIFF
                t < JUMPS -> PEEP
                t < HOME - 0.1f -> LEAP
                else -> CROUCH
            }.copyInto(a)
            when {
                t in LANDS..KICKS -> { val w = 26f * exp(-(t - LANDS) * 5f) * cos((t - LANDS) * 30f); a[Rig.HIP_F] += w; a[Rig.HIP_B] += w; a[Rig.ANKLE_F] += w; a[Rig.ANKLE_B] += w }
                t in KICKS..STOPS -> {
                    val p = (t - KICKS) * 17f
                    a[Rig.HIP_F] = 26f + 40f * sin(p); a[Rig.KNEE_F] = 58f + 50f * cos(p); a[Rig.ANKLE_F] = 22f + 14f * sin(p)
                    a[Rig.HIP_B] = 26f - 40f * sin(p); a[Rig.KNEE_B] = 58f - 50f * cos(p); a[Rig.ANKLE_B] = 22f - 14f * sin(p)
                }
                // she has seen the launcher, which is lower than she is
                t in TURNS + 0.15f..JUMPS -> { a[Rig.TORSO] = 7f; a[Rig.HEAD] = 5f }
                // one last hopeful wiggle of a foot
                t in STOPS..RISES -> { a[Rig.HIP_F] = 30f; a[Rig.KNEE_F] = 70f; a[Rig.ANKLE_F] = 26f + 30f * sin(t * 24f) * (1f - smooth(STOPS + 0.3f, STOPS + 0.45f, t)) }
            }
            when { t in KICKS..STOPS -> 2.2f; t < 0.3f || t in LANDS..KICKS -> 1.8f; else -> 1.2f }
        }
    }
    val looks = Looks(
        0f to Face.Grit, FIRES to Face.Yell, SINKS to Face.FedUp, SHAKES to Face.Strain, SHAKES + 0.5f to Face.FedUp, TURNS + LOOKS / 2f to Face.Grit, JUMPS to Face.Joy, HOME - 0.05f to Face.Grit,
    )
}

/** Where the cloud sticks to her head: three bits to a beard and three to a hat (see [Doll.onHead]). */
private val CLOUD_BITS = listOf(Offset(3.4f, 1.2f), Offset(5.6f, -1.6f), Offset(0.6f, 0.6f), Offset(-3.5f, -14.2f), Offset(-7.6f, -11.6f), Offset(1.4f, -13.4f))

/** How high the launcher's plate is with nobody on it. */
private const val REST = 48f

private fun DrawScope.launchers(s: Stage) {
    val t = s.t % Launch.LOOP
    val left = -84f; val right = 62f
    floor(s, 78f)
    val d = Doll(s.art, s.look.jacket, s.look.scarf)
    d.size = 1.32f
    Launch.act.at(t, d.a); Launch.looks.on(d, t)
    // the launcher, pressed down under her and springing up as it throws her
    val held = if (t < Launch.FIRES) 1f else smooth(Launch.AGAIN + 0.4f, Launch.AGAIN + 0.72f, t)
    val squeeze = when {
        t < Launch.FIRES -> 1f
        t < Launch.HOME -> -1.1f * ring(t - Launch.FIRES, 21f, 3.2f)
        else -> held + 0.8f * ring(t - Launch.HOME, 20f, 6f) * (1f - held)
    }
    val plateY = REST + 12f * squeeze
    val mat = plateY - 7f
    val (plate, coil, base) = s.art.launcher
    sprite(base, left, 84f, 88f)
    val coilH = 78f - plateY; val coilW = 27f
    sprite(coil, left, plateY + 4f + coilH / 2f, coilW, scaleY = coilH / (coilW * coil.height / max(1, coil.width)))

    // where she is
    val crown = 26f // the top of the cloud she lands in
    val chest = crown + 14f
    val shake = ring(t - Launch.LANDS, 22f, 5f)
    val planted = crown + 3f
    val boarding = t < Launch.FIRES || t >= Launch.HOME
    val bend = if (t < Launch.FIRES) 14f else 9f * ring(t - Launch.HOME, 16f, 6f).coerceAtLeast(0f) + 14f * held
    fun onPlate() = Offset(left - 3f, mat - (40.8f - bend) * d.size)
    // which way her body and her head face
    var way = 1f; var looks = 1f
    when {
        boarding -> {
            onPlate().let { d.x = it.x; d.y = it.y }
            // she comes in facing it, and turns round on it
            if (t >= Launch.HOME) { looks = -Launch.round(t - Launch.AGAIN, Launch.LOOKS); way = -Launch.round(t - Launch.AGAIN - Launch.AFTER, Launch.FOLLOWS) }
        }
        t < Launch.LANDS -> {
            val u = (t - Launch.FIRES) / (Launch.LANDS - Launch.FIRES)
            val a = Offset(left - 3f, REST + 12f - 7f - 26.8f * d.size)
            d.x = mix(a.x, right, u); d.y = mix(a.y, planted, u) - 52f * arc(u)
            d.turn = TURN * 1.5f * mix(u, smooth(0f, 1f, u), 0.5f)
        }
        t < Launch.RISES - 0.2f -> {
            d.x = right; d.y = planted + 6f * shake + 90f * smooth(Launch.SINKS, Launch.SINKS + 0.3f, t).let { it * it }
            d.turn = TURN / 2f + 0.22f * ring(t - Launch.LANDS, 15f, 4f) + (if (t in Launch.KICKS..Launch.STOPS) 0.1f * sin((t - Launch.KICKS) * 8.5f) else 0f)
        }
        t < Launch.JUMPS -> {
            val up = smooth(Launch.RISES, Launch.RISES + 0.2f, t); val dip = arc(((t - Launch.JUMPS + 0.3f) / 0.4f).coerceIn(0f, 1f))
            d.x = right; d.y = chest + 80f * (1f - up) - 5f * ring(t - Launch.RISES - 0.2f, 14f, 5f) + 12f * dip + 1.2f * sin(t * 2.6f)
            looks = Launch.round(t - Launch.TURNS, Launch.LOOKS); way = Launch.round(t - Launch.TURNS - Launch.AFTER, Launch.FOLLOWS)
            d.y += 2.5f * (1f - abs(way))
        }
        else -> {
            val u = (t - Launch.JUMPS) / (Launch.HOME - Launch.JUMPS)
            val a = Offset(right, chest); val b = Offset(left - 3f, REST - 7f - 40.8f * d.size)
            d.x = mix(a.x, b.x, u); d.y = mix(a.y, b.y, u) - 30f * arc(u); looks = -1f; way = -1f
            d.turn = -0.25f * arc(u)
        }
    }
    d.handF = if (t in Launch.FIRES..Launch.RISES) Hand.Splayed else if (t in Launch.RISES..Launch.JUMPS) Hand.Loose else Hand.Fist
    d.handB = d.handF
    val peeping = t in Launch.RISES - 0.2f..Launch.JUMPS
    val dries = smooth(Launch.SHAKES, Launch.SHAKES + 0.1f, t) * (1f - smooth(Launch.SHAKES + 0.42f, Launch.SHAKES + 0.55f, t))
    if (peeping) {
        // she shakes her head like a wet dog
        d.a[Rig.HEAD] += 17f * sin(t * 46f) * dries
    }
    // what the cloud has left on her: a beard, and a hat over her hat (where they are, before she turns away from them)
    val bits = if (peeping) CLOUD_BITS.map { d.onHead(it.x, it.y) } else emptyList()
    d.face(way, looks)
    d.blink = 1f
    if (boarding) { d.stand(true, left + 7f, mat); d.stand(false, left - 9f, mat) }

    when {
        t < Launch.LANDS && t >= Launch.FIRES -> d.tails(this, s.t, -1f, 0.2f)
        t in Launch.JUMPS..Launch.HOME -> d.tails(this, s.t, 1f, 0.1f)
        peeping || t in Launch.LANDS..Launch.RISES -> {}
        else -> d.tails(this, s.t, -way, mix(1.2f, 0.35f, abs(way)), 0.7f, 0.85f)
    }
    d.draw(this)
    sprite(plate, left, plateY, 78f)

    if (peeping) {
        val c = s.art.clouds
        val wide = floatArrayOf(17f, 12f, 13f, 19f, 13f, 14f)
        for ((k, p) in bits.withIndex()) {
            val off = t - Launch.SHAKES - 0.08f - k * 0.05f
            if (off < 0f) sprite(c[if (k % 2 == 0) 1 else 3], p.x, p.y, wide[k], scaleY = 1.05f)
            else if (off < 0.7f) { val side = if (k % 2 == 0) 1f else -1f; sprite(c[2], p.x + side * (120f + 18f * k) * off, p.y - 80f * off + 240f * off * off, wide[k] * (1f + off), rotation = side * off * 5f, alpha = 1f - off / 0.7f) }
        }
    }
    sprite(s.art.clouds[1], right - 9f, 79f + 4f * shake, 146f, scaleX = 1f + 0.06f * shake, scaleY = 1f - 0.08f * shake)
    puff(s, right, 34f, t - Launch.LANDS, 66f)
    puff(s, right, 32f, t - Launch.RISES, 46f)
    puff(s, right, 34f, t - Launch.JUMPS - 0.04f, 46f)
    puff(s, left, 46f, t - Launch.HOME, 34f)
}

/**
 * Half way through a hoop and no further. She runs, and it goes nowhere; she heaves, and slips back; she swings herself
 * right over, hoop and all; and then she puts her chin in her hand.
 */
private object Stuck {
    const val LOOP = 8.4f
    const val PLANTS = 1.7f
    const val HEAVES = 2.05f
    const val SLIPS = 3.25f
    const val SWINGS = 3.75f
    const val WHIRLS = 4.95f
    const val STOPS = 5.75f
    const val SULKS = 6.55f
    const val PERKS = 8f

    private val RUN = stance(torso = 10f, head = -8f)
    private val PRESS = stance(torso = 7f, head = 10f, armF = 40f, elbowF = 30f, armB = 30f, elbowB = 30f, hipF = 4f, kneeF = 4f, ankleF = -10f, hipB = -2f, kneeB = 4f, ankleB = -10f)
    private val FLOP = stance(torso = -6f, head = -14f, armF = 122f, elbowF = 10f, wristF = 14f, armB = -110f, elbowB = -10f, wristB = -14f, hipF = 46f, kneeF = 30f, ankleF = 20f, hipB = -34f, kneeB = 24f, ankleB = 20f)
    private val DIZZY = stance(torso = -4f, head = 8f, armF = 40f, elbowF = 20f, armB = -34f, elbowB = 14f, hipF = 16f, kneeF = 26f, ankleF = 6f, hipB = -10f, kneeB = 24f, ankleB = 6f)
    private val SULK = stance(torso = 20f, head = -8f, armF = 70f, elbowF = 40f, armB = 40f, elbowB = 110f, hipF = 6f, kneeF = 20f, ankleF = 0f, hipB = 0f, kneeB = 16f, ankleB = 0f)

    val act by lazy {
        Act(LOOP) { t, a ->
            when { t < PLANTS -> RUN; t < SLIPS -> PRESS; t < SWINGS -> FLOP; t < STOPS -> FLOP; t < SULKS -> DIZZY; t < PERKS -> SULK; else -> RUN }.copyInto(a)
            when {
                t < PLANTS || t >= PERKS -> {
                    val p = (if (t >= PERKS) t - LOOP else t) * TURN * 2.35f
                    a[Rig.HIP_F] = 20f + 44f * sin(p); a[Rig.KNEE_F] = 60f + 46f * cos(p); a[Rig.ANKLE_F] = 12f - 14f * sin(p)
                    a[Rig.HIP_B] = 20f - 44f * sin(p); a[Rig.KNEE_B] = 60f - 46f * cos(p); a[Rig.ANKLE_B] = 12f + 14f * sin(p)
                    a[Rig.SHOULDER_B] = -6f - 46f * sin(p); a[Rig.ELBOW_B] = 84f; a[Rig.SHOULDER_F] = 6f + 46f * sin(p); a[Rig.ELBOW_F] = 84f
                    a[Rig.HEAD] += 5f * sin(p * 2f)
                }
                t in HEAVES..SLIPS -> { a[Rig.HIP_F] += 5f * sin(t * 51f); a[Rig.HIP_B] -= 5f * sin(t * 47f); a[Rig.HEAD] += 2f * sin(t * 55f) }
                t in SWINGS..WHIRLS -> {
                    val w = SWING.at(t)
                    a[Rig.HIP_F] = w; a[Rig.HIP_B] = w - 16f; a[Rig.KNEE_F] = 24f - w * 0.2f; a[Rig.KNEE_B] = 40f - w * 0.3f
                    a[Rig.TORSO] = -w * 0.16f; a[Rig.HEAD] = w * 0.1f; a[Rig.SHOULDER_F] = 84f - w * 0.7f; a[Rig.SHOULDER_B] = -70f - w * 0.7f
                }
                t in WHIRLS..STOPS -> { a[Rig.HIP_F] = -26f; a[Rig.HIP_B] = -44f; a[Rig.KNEE_F] = 40f; a[Rig.KNEE_B] = 54f; a[Rig.SHOULDER_F] = 150f; a[Rig.SHOULDER_B] = -150f }
                // a bored foot
                t in SULKS..PERKS -> { a[Rig.HIP_F] += 9f * sin((t - SULKS) * 5.2f); a[Rig.KNEE_F] += 14f * sin((t - SULKS) * 5.2f - 0.7f); a[Rig.ANKLE_F] += 16f * sin((t - SULKS) * 5.2f - 1.4f) }
            }
            when { t < PLANTS || t >= PERKS -> 2.1f; t in SLIPS..SLIPS + 0.3f -> 2f; t in STOPS..PERKS -> 0.8f; else -> 1.2f }
        }
    }
    /** Her legs, thrown forward and back to set the hoop swinging, and how far over the hoop is, in radians. */
    private val SWING = Track(SWINGS, 0f, SWINGS + 0.25f, -34f, SWINGS + 0.65f, 66f, SWINGS + 1.05f, -48f, WHIRLS, 70f)
    val over = Track(0f, 0f, SWINGS + 0.1f, 0f, SWINGS + 0.4f, 0.3f, SWINGS + 0.8f, -0.55f, SWINGS + 1.15f, 0.72f, STOPS, -TURN)
    val looks = Looks(
        0f to Face.Grit, PLANTS + 0.1f to Face.Strain, SLIPS to Face.Yell, SWINGS to Face.Grit, WHIRLS - 0.1f to Face.Yell, STOPS + 0.02f to Face.Dazed, SULKS + 0.1f to Face.FedUp, PERKS to Face.Grit,
    )
}

private fun DrawScope.hoops(s: Stage) {
    val t = s.t % Stuck.LOOP
    passing(s, -14f, 5f)
    val d = Doll(s.art, s.look.jacket, s.look.scarf)
    d.size = 1.75f
    Stuck.act.at(t, d.a); Stuck.looks.on(d, t)
    val heave = smooth(Stuck.HEAVES, Stuck.HEAVES + 0.5f, t) * (1f - smooth(Stuck.SLIPS, Stuck.SLIPS + 0.05f, t))
    val back = ring(t - Stuck.SLIPS - 0.03f, 21f, 5f)
    val runs = 1f - smooth(Stuck.PLANTS - 0.1f, Stuck.PLANTS + 0.1f, t) + smooth(Stuck.PERKS, Stuck.PERKS + 0.2f, t)
    val sulks = smooth(Stuck.SULKS, Stuck.SULKS + 0.4f, t) * (1f - smooth(Stuck.PERKS - 0.05f, Stuck.PERKS + 0.12f, t))
    val turn = (if (t >= Stuck.STOPS) 0.16f * ring(t - Stuck.STOPS, 9f, 2.6f) else Stuck.over.at(t)) + 0.04f * sin(s.t * TURN / Stuck.LOOP * 2f) + 0.07f * runs - 0.03f * heave * sin(t * 50f)
    val hoop = s.art.hoop; val w = 58f; val thick = 1.4f
    // the rim, seen from the middle of the hoop: how far out it is, and how far in front of us and behind
    val rx = w * 0.485f; val ry = w * 0.071f * thick
    withTransform({
        translate(4f + 5f * runs * sin(s.t * TURN * 2.35f) , -2f + 3f * sin(s.t * 1.7f) - 9f * heave + 7f * back)
        rotate(turn * RAD, Offset.Zero)
    }) {
        d.x = 0.9f; d.y = -3f * d.size - 5f * heave + 5f * back + 4f * sulks
        val pull = 0.1f * heave - 0.05f * back
        d.sy = 1f + pull; d.sx = 1.06f - pull * 0.6f

        // her hands: on the rim to push herself up, and later one elbow on it, and the fingers of the other hand drumming
        val plants = smooth(Stuck.PLANTS, Stuck.PLANTS + 0.2f, t) * (1f - smooth(Stuck.SLIPS, Stuck.SLIPS + 0.08f, t))
        d.handF = if (t in Stuck.PLANTS + 0.05f..Stuck.SLIPS) Hand.Flat else if (t in Stuck.SLIPS..Stuck.SULKS + 0.1f) Hand.Splayed else if (t in Stuck.SULKS..Stuck.PERKS) Hand.Loose else Hand.Fist
        d.handB = if (t in Stuck.SLIPS..Stuck.SULKS) Hand.Splayed else Hand.Fist
        if (plants > 0f) {
            d.reach(false, rx * 0.8f, -ry * 0.6f - 1.9f * d.size, plants, along = -turn)
            d.reach(true, -rx * 0.86f, ry * 0.5f - 3.4f * d.size, plants, along = -turn)
        }
        if (sulks > 0f) {
            val chin = d.onHead(3.6f, 0.4f)
            d.reach(true, chin.x + 0.5f, chin.y + 4.2f * d.size, sulks, along = TURN / 2f - turn)
            val drum = max(0f, sin((t - Stuck.SULKS) * 19f)) * smooth(0.1f, 0.4f, sin((t - Stuck.SULKS) * 3.8f))
            d.reach(false, rx * 0.98f, -ry * 0.1f - 3f, sulks, along = TURN / 4f - turn - 0.35f + 0.3f * drum)
        }

        // the scarf hangs the way down is, and trails as she goes over
        val whirl = smooth(Stuck.WHIRLS, Stuck.WHIRLS + 0.15f, t) * (1f - smooth(Stuck.STOPS - 0.1f, Stuck.STOPS + 0.2f, t))
        val wx = mix(-1f, 0f, whirl); val wy = mix(0.45f, 0f, whirl)
        val bx = wx * cos(turn) + wy * sin(turn) + whirl; val by = -wx * sin(turn) + wy * cos(turn) + 0.25f * whirl
        d.tails(this, s.t, bx, by, 0.7f + 0.3f * whirl, 0.8f)

        clipRect(-300f, -300f, 300f, 0f) { sprite(hoop, 0f, 0f, w, scaleY = thick) }
        d.farArm(this); d.legs(this); d.trunk(this)
        clipRect(-300f, 0f, 300f, 300f) { sprite(hoop, 0f, 0f, w, scaleY = thick) }
        d.nearArm(this)
        // the effort of it
        if (heave > 0.3f) for (k in 0 until 4) {
            val u = wrapped(s.t * 1.8f + k / 4f, 1f)
            val side = if (k % 2 == 0) 1f else -1f
            val from = d.onHead(-1f, -4f)
            drawCircle(Color(0xFF9FDCF2), 2.8f, from + Offset(side * (20f + 22f * u), -4f - 16f * arc(u) + 22f * u), alpha = 1f - u)
        }
        if (t in Stuck.STOPS..Stuck.SULKS + 0.3f) d.onHead(-2f, -17f).let { dizzy(s, it.x, it.y, 32f, smooth(Stuck.STOPS, Stuck.STOPS + 0.15f, t) * (1f - smooth(Stuck.SULKS, Stuck.SULKS + 0.3f, t))) }
    }
}

/** In a block of ice to her chin, with the hail still coming. */
private fun DrawScope.hail(s: Stage) {
    val loop = 3.4f; val knock = 1.6f
    val t = s.t % loop
    val stones = s.look.world * 2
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
    // (ice does not bend: the large stone makes the whole block jump, and rock on its foot)
    val jump = 5f * arc(((t - knock) / 0.24f).coerceIn(0f, 1f))
    val tilt = if (t < knock) 0f else 0.045f * sin((t - knock) * 13f) * exp(-(t - knock) * 3.2f)
    val top = foot - height - jump
    withTransform({ translate(shiver, foot - jump); rotate(tilt * RAD, Offset.Zero) }) { her(s, 0f, -height / 2f, height) }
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

/**
 * She has hold of a balloon that is letting go of its air, and it goes where it likes. When it is empty there is a
 * moment to look at it, and to wave.
 */
private object Escape {
    const val LOOP = 7.4f
    const val LOOPS = 2.2f
    const val LOOPED = 3.1f
    const val EMPTY = 3.85f
    const val LOOKS = 4.55f
    const val WAVES = 4.95f
    const val DROPS = 5.7f
    const val AGAIN = 6.3f

    /** Whether she is flying: 1, and 0 from when the air has run out until the next one. */
    fun flies(t: Float) = 1f - smooth(EMPTY - 0.45f, EMPTY, t) + (if (t >= AGAIN) 1f else 0f)
    /** The way she is going, in radians clockwise from straight up. */
    fun heading(t: Float): Float {
        val steady = if (t >= AGAIN) 1f else 1f - smooth(EMPTY - 0.35f, EMPTY + 0.1f, t)
        val wild = 0.42f * sin(TURN * 7f * t / LOOP) + 0.2f * sin(TURN * 17f * t / LOOP + 1f)
        val calm = 1f - smooth(LOOPS - 0.2f, LOOPS + 0.1f, t) * (1f - smooth(LOOPED - 0.1f, LOOPED + 0.1f, t))
        return steady * (1.12f + wild * calm) - (if (t < AGAIN) TURN * smooth(LOOPS, LOOPED, t) else 0f)
    }
    private fun speed(t: Float) = flies(t) * mix(300f, 120f, smooth(LOOPS - 0.2f, LOOPS + 0.1f, t) * (1f - smooth(LOOPED - 0.1f, LOOPED + 0.1f, t)))

    /** How far she has gone, a sixtieth of a second at a time. */
    private val way by lazy {
        val n = (LOOP * 60).toInt()
        FloatArray((n + 1) * 2).also { w -> for (i in 0 until n) { val t = i / 60f; w[i * 2 + 2] = w[i * 2] + sin(heading(t)) * speed(t) / 60f; w[i * 2 + 3] = w[i * 2 + 1] - cos(heading(t)) * speed(t) / 60f } }
    }
    fun gone(time: Float): Offset {
        val round = floor(time / LOOP); val f = (time - round * LOOP) * 60f; val last = way.size / 2 - 1
        val i = f.toInt().coerceIn(0, last - 1); val u = f - i
        return Offset(mix(way[i * 2], way[i * 2 + 2], u) + round * way[last * 2], mix(way[i * 2 + 1], way[i * 2 + 3], u) + round * way[last * 2 + 1])
    }
    /** Where the mouth of the balloon is on the stage. */
    fun mouth(t: Float): Offset {
        val h = heading(t)
        val round = smooth(LOOPS - 0.15f, LOOPS + 0.1f, t) * (1f - smooth(LOOPED - 0.05f, LOOPED + 0.25f, t))
        val air = flies(t)
        val on = Offset(26f + air * (12f * sin(TURN * 3f * t / LOOP) + 1.4f * sin(t * 61f)) + round * 44f * cos(h) * 0.8f, -2f + air * (13f * sin(TURN * 5f * t / LOOP + 1f) + 1.4f * sin(t * 53f)) + round * 40f * sin(h) * 0.8f)
        if (t < AGAIN) return on
        val u = 1f - smooth(AGAIN, LOOP - 0.1f, t)
        return on + Offset(-330f * u, 130f * u)
    }

    private val TRAIL = stance(torso = -4f, head = -30f, armF = 176f, elbowF = 6f, armB = 182f, elbowB = 6f, hipF = -4f, kneeF = 22f, ankleF = 0f, hipB = -14f, kneeB = 34f, ankleB = 0f)
    private val HANG = stance(torso = 0f, head = -4f, armF = 96f, elbowF = 22f, armB = -14f, elbowB = 22f)
    private val FALL = stance(torso = -6f, head = -12f, armF = 164f, elbowF = 8f, wristF = 16f, armB = -164f, elbowB = -8f, wristB = -16f, hipF = 60f, kneeF = 70f, ankleF = 20f, hipB = 24f, kneeB = 60f, ankleB = 20f)

    val act by lazy {
        Act(LOOP) { t, a ->
            when { t < EMPTY - 0.1f || t >= AGAIN - 0.3f -> TRAIL; t < DROPS -> HANG; else -> FALL }.copyInto(a)
            when {
                t < EMPTY - 0.1f || t >= AGAIN - 0.3f -> {
                    // her legs come after the rest of her, as a tail does
                    val now = if (t < 0.3f) t + LOOP else t
                    fun lag(by: Float): Float { var g = heading((now - by) % LOOP) - heading(t); while (g > TURN / 2f) g -= TURN; while (g < -TURN / 2f) g += TURN; return if (t in AGAIN - 0.3f..AGAIN + 0.3f) 0f else g * RAD }
                    val flap = 9f * sin(t * 31f)
                    a[Rig.HIP_F] -= (lag(0.12f) * 0.9f).coerceIn(-60f, 60f) - flap; a[Rig.HIP_B] -= (lag(0.14f) * 0.9f).coerceIn(-60f, 60f) + flap
                    a[Rig.KNEE_F] += (lag(0.24f) * 0.6f).coerceIn(-20f, 60f) + 12f * sin(t * 31f - 1f); a[Rig.KNEE_B] += (lag(0.24f) * 0.6f).coerceIn(-20f, 60f) - 12f * sin(t * 31f - 1f)
                }
                t < DROPS -> { // treading the air there is
                    val p = t * 7f; val less = 1f - 0.75f * smooth(LOOKS, WAVES, t)
                    a[Rig.HIP_F] = 14f + 20f * less * sin(p); a[Rig.KNEE_F] = 30f + 20f * less * cos(p); a[Rig.HIP_B] = 8f - 20f * less * sin(p); a[Rig.KNEE_B] = 34f - 20f * less * cos(p)
                    if (t in LOOKS..WAVES) { a[Rig.HEAD] = 26f; a[Rig.TORSO] = 6f }
                    if (t >= WAVES - 0.1f) { a[Rig.HEAD] = -2f; a[Rig.SHOULDER_B] = -142f; a[Rig.ELBOW_B] = 14f + 12f * sin((t - WAVES) * 17f); a[Rig.WRIST_B] = 26f * sin((t - WAVES) * 17f - 0.6f) }
                }
                else -> { a[Rig.HIP_F] += 26f * sin(t * 27f); a[Rig.HIP_B] -= 26f * sin(t * 27f) }
            }
            when { t < EMPTY - 0.1f || t >= AGAIN - 0.3f -> 1.7f; t in WAVES..DROPS -> 1.5f; t > DROPS -> 1.6f; else -> 1f }
        }
    }
    val looks = Looks(0f to Face.Yell, EMPTY to Face.Worried, WAVES to Face.FedUp, DROPS to Face.Yell)
}

private fun DrawScope.balloon(s: Stage) {
    val t = s.t % Escape.LOOP
    val way = Escape.gone(s.t)
    val high = s.tall + 110f; val across = s.wide + 160f
    for (k in 0 until 6) {
        val near = 0.55f + 0.13f * k
        sprite(s.art.clouds[(k * 2) % s.art.clouds.size], wrapped(k * 137f - way.x * near, across) - across / 2f, wrapped(k * 71f - way.y * near, high) - high / 2f, 64f * near, alpha = 0.8f * near)
    }
    val o = s.art.oops
    val air = Escape.flies(t)
    val head = Escape.heading(t)
    val m = Escape.mouth(t)
    val fall = max(0f, t - Escape.DROPS)

    // the air it is losing hangs where it was let go, so that it shows the way they came
    val bits = 22
    for (k in 0 until bits) {
        val age = (k + wrapped(s.t * 30f, 1f)) / 30f
        val then = s.t - age; val at = wrapped(then, Escape.LOOP)
        val blown = Escape.flies(at)
        if (blown < 0.25f || (t < Escape.LOOP && then < 0f && s.t < age - 0.4f)) continue
        val h = Escape.heading(at)
        val seed = floor(then * 30f + 0.5f)
        val side = sin(seed * 2.4f) * 13f * age / 0.3f
        val from = Escape.mouth(at) + Escape.gone(then) - way
        val out = 70f * (1f - exp(-age * 5f))
        sprite(s.art.clouds[1 + (seed.toInt() and 1) * 2], from.x - sin(h) * out + cos(h) * side, from.y + cos(h) * out + sin(h) * side, 20f + 78f * age, alpha = 0.95f * blown * (1f - age / (bits / 30f)))
    }

    val d = Doll(s.art, s.look.jacket, s.look.scarf)
    d.size = 1.3f
    Escape.act.at(t, d.a); Escape.looks.on(d, t)
    val hangs = 1f - air
    // the body follows the balloon a moment behind
    val behind = if (t < 0.1f || t >= Escape.AGAIN) head - 0.5f * (head - Escape.heading(if (t < 0.1f) t + Escape.LOOP - 0.1f else max(Escape.AGAIN, t - 0.1f))) else Escape.heading(t - 0.09f)
    d.turn = if (t in Escape.EMPTY..Escape.AGAIN) 0.05f * sin(t * 3f) else behind
    val reach = 41f * d.size
    val dip = 4f * ring(t - Escape.EMPTY, 7f, 2f) + 2.5f * sin(t * 4f) * hangs
    val held = Offset(m.x - sin(d.turn) * reach, m.y + cos(d.turn) * reach)
    val hung = Offset(-8f, 6f + dip - 9f * arc((fall / 0.16f).coerceIn(0f, 1f)) + 620f * max(0f, fall - 0.12f) * max(0f, fall - 0.12f))
    val let = if (t < Escape.AGAIN) smooth(Escape.EMPTY - 0.35f, Escape.EMPTY + 0.05f, t) else 0f
    d.x = mix(held.x, hung.x, let); d.y = mix(held.y, hung.y, let)
    d.handF = if (t in Escape.DROPS..Escape.AGAIN) Hand.Splayed else Hand.Fist
    d.handB = if (t in Escape.EMPTY..Escape.AGAIN) Hand.Splayed else Hand.Fist

    // the balloon: its mouth is at the lower left of the picture, and it is pulled out of shape by the air rushing through it
    val full = if (t >= Escape.AGAIN) 1f else 1f - 0.36f * smooth(0.6f, Escape.EMPTY - 0.3f, t) - 0.4f * smooth(Escape.EMPTY - 0.3f, Escape.EMPTY, t)
    val bw = 104f; val bh = bw * o.popped.height / max(1, o.popped.width)
    val tilt = head - 0.73f + 0.07f * sin(s.t * 37f) * air
    val flutter = 0.06f * sin(s.t * 43f) * air
    fun lip(u: Float, v: Float): Offset {
        val bx = (u - 0.2f) * bw * full * (1f - flutter); val by = (v - 0.9f) * bh * full * (1f + flutter)
        return Offset(m.x + bx * cos(tilt) - by * sin(tilt), m.y + bx * sin(tilt) + by * cos(tilt))
    }
    val up = Offset(sin(d.turn), -cos(d.turn))
    if (let < 1f) {
        // a fist on each side of the mouth of it
        val a = lip(0.06f, 0.87f) - up * (2.6f * d.size); val b = lip(0.29f, 0.98f) - up * (2.6f * d.size); val grip = 1f - let
        // (she is always near enough for both: her arms are as long as they are)
        repeat(3) { for ((near, to) in listOf(true to b, false to a)) { val gap = to - d.shoulder(near); val far = gap.getDistance(); val most = 22.6f * d.size; if (far > most) { d.x += gap.x * (1f - most / far) * grip; d.y += gap.y * (1f - most / far) * grip } } }
        d.reach(false, a.x, a.y, grip, along = TURN / 2f - d.turn)
        d.reach(true, b.x, b.y, grip, along = TURN / 2f - d.turn)
    }
    val drift = t - Escape.DROPS
    d.tails(this, s.t, mix(-sin(d.turn), -0.8f, let), mix(mix(cos(d.turn), 0.55f, let), -2.4f, if (t < Escape.AGAIN) smooth(0.04f, 0.26f, fall) else 0f), 0.6f + 0.5f * air)
    if (let < 0.9f) withTransform({ translate(m.x, m.y); rotate(tilt * RAD, Offset.Zero); scale(full * (1f - flutter), full * (1f + flutter), Offset.Zero) }) { sprite(o.popped, 0.3f * bw, -0.4f * bh, bw, alpha = 1f - smooth(0.86f, 0.9f, let)) }
    // what is left of it
    if (let > 0.86f && t < Escape.AGAIN + 0.3f) {
        val ch = 33f * d.size; val cw = ch * o.limp.width / max(1, o.limp.height)
        val hand = d.palm(false)
        val at = if (drift < 0f) hand else Offset(hung0.x + 14f * sin(drift * 5f), hung0.y + 26f * drift + 90f * drift * drift)
        val swing = if (drift < 0f) 0.3f * ring(t - Escape.EMPTY, 8f, 2f) + 0.04f * sin(t * 3f) else 0.4f * sin(drift * 5f)
        withTransform({ translate(at.x, at.y); rotate(swing * RAD, Offset.Zero) }) { sprite(o.limp, 0f, ch * 0.44f, cw, alpha = smooth(0.86f, 0.9f, let)) }
    }
    d.farArm(this); d.legs(this); d.trunk(this); d.nearArm(this)
    puff(s, m.x, m.y, t - Escape.EMPTY + 0.12f, 30f)
}
/** Where she lets go of the empty balloon. */
private val hung0 = Offset(30f, -14f)

/** The Keeper dances with his net held out, and she sits in it with her arms crossed. */
private fun DrawScope.keeper(s: Stage, ha: TextLayoutResult?) {
    val beat = 0.56f
    val hop = (s.t % beat) / beat
    val odd = if ((s.t / beat).toInt() % 2 == 0) 1f else -1f
    floor(s, 74f)
    val o = s.art.oops
    val tall = 128f; val w = tall * o.keeper.width / max(1, o.keeper.height)
    val up = 13f * arc(hop)
    val press = 0.09f * ring(hop * beat, 22f, 8f)
    val lean = 0.07f * odd * sin(hop * PI.toFloat())
    val foot = 84f - up; val x = -36f
    drawOval(Color(0xFF6E6A9A), Offset(x - 48f, 79f), Size(70f, 11f), alpha = 0.26f - 0.012f * up)
    withTransform({ translate(x, foot); rotate(lean * RAD, Offset.Zero); scale(1f + press, 1f - press, Offset.Zero) }) { sprite(o.keeper, 0f, -tall / 2f, w) }
    // the net hangs from his fist, and swings after it
    val fx = x + 0.45f * w; val fy = foot - tall * (1f - press) * 0.605f + lean * 0.45f * w
    val swing = 0.2f * sin(s.t * PI.toFloat() / beat - 0.9f)
    val sack = s.art.keeper.sack
    val sackH = 92f; val sackW = sackH * sack.width / max(1, sack.height)
    val sulk = 1f + 0.05f * ring(hop * beat, 20f, 7f)
    withTransform({ translate(fx, fy); rotate(swing * RAD, Offset.Zero) }) {
        sprite(sack, 0f, sackH * 0.46f, sackW, flipX = true, alpha = 0.85f, colorFilter = NET_FAR)
        her(s, 1f, sackH * 0.6f, 57f, sx = sulk, sy = 2f - sulk)
        sprite(sack, 0f, sackH * 0.46f, sackW)
    }
    // his laugh
    if (ha != null && ha.size.width > 0) for (k in 0 until 3) {
        // (one with each hop, and larger the further it goes)
        val u = wrapped(s.t / (beat * 3f) + k / 3f, 1f)
        val hx = x + 42f + 118f * u; val hy = -36f - 38f * u + 3f * sin(u * 9f)
        val size = mix(13f, 29f, u) * smooth(0f, 0.08f, u) / ha.size.height
        val fade = 1f - smooth(0.8f, 1f, u)
        withTransform({ translate(hx, hy); rotate((k - 1) * 9f, Offset.Zero); scale(size, size, Offset.Zero) }) {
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
        withTransform({ rotate(0.07f * sin(s.t * TURN / beat - 0.9f) * RAD, WORN_SHOULDER); clipRect(WORN_ARM_FROM, -0.025f * WORN, WORN_ARM_TO, 0.4f * WORN) }) { her(s, 0f, cy, tall) }
        // the rest of her, in three pieces that lie a little over each other: cut out along a path she would be painted afresh on every frame
        clipRect(-WORN, -WORN, WORN, 0f) { her(s, 0f, cy, tall) }
        clipRect(-WORN, -WORN_OVER, WORN_ARM_FROM, WORN) { her(s, 0f, cy, tall) }
        clipRect(WORN_ARM_TO, -WORN_OVER, WORN, WORN) { her(s, 0f, cy, tall) }
    }
}
/** How long she is, lying down, in units, and where the arm in front hangs from her, seen from the middle of her back. */
private const val WORN = 198f
private val WORN_SHOULDER = Offset(0.147f * WORN, -0.010f * WORN)
private const val WORN_ARM_FROM = 0.069f * WORN
private const val WORN_ARM_TO = 0.199f * WORN
private const val WORN_OVER = 1.5f
