package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.game.Catalog
import app.skybounce.game.Rig
import app.skybounce.game.RigShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** Her faces in the scenes of the Dash's result card: the four she has in the game, then the ones painted for these. */
internal enum class Face { Calm, Joy, Worried, Grit, Yell, Strain, Dazed, UhOh, Wince, FedUp }

/** What a hand of hers is doing. */
internal enum class Hand { Loose, Fist, Splayed,
    /** Pressing on something level, the thumb toward us: it is the hand of her far arm. */
    Flat }

/** A piece of her that is held somewhere: the picture, how tall it is in her units, and where its joint is in it. */
internal class Piece(val img: ImageBitmap, val height: Float, val px: Float, val py: Float)

private const val DEG = (180.0 / PI).toFloat()
private const val J = Rig.JOINTS

/** Her joints in the order of [Rig]: 0 for an arm or a leg is straight down, 90 the way she faces, 180 straight up. */
internal fun stance(
    torso: Float = 0f, head: Float = 0f,
    armF: Float = 20f, elbowF: Float = 14f, wristF: Float = 0f, armB: Float = -14f, elbowB: Float = 12f, wristB: Float = 0f,
    hipF: Float = 4f, kneeF: Float = 6f, ankleF: Float = 0f, hipB: Float = -4f, kneeB: Float = 8f, ankleB: Float = 0f,
) = floatArrayOf(torso, head, armF, elbowF, wristF, armB, elbowB, wristB, hipF, kneeF, ankleF, hipB, kneeB, ankleB)

/** A value that goes from one to the next: a moment, what it is then, the next moment, and so on. */
internal class Track(private vararg val key: Float) {
    fun at(t: Float): Float {
        var i = 0
        while (i + 2 < key.size && key[i + 2] <= t) i += 2
        if (i + 2 >= key.size || t <= key[i]) return key[i + 1]
        return key[i + 1] + (key[i + 3] - key[i + 1]) * smooth(key[i], key[i + 2], t)
    }
}

/** The faces she makes in a scene, and when she starts to make each. The first is made at 0. */
internal class Looks(private vararg val at: Pair<Float, Face>) {
    fun on(d: Doll, t: Float) {
        val i = max(0, at.indexOfLast { it.first <= t })
        d.face = at[i].second
        d.was = at[if (i == 0) at.lastIndex else i - 1].second
        d.change = (t - at[i].first) / 0.08f
    }
}

/**
 * What her joints do in a scene that goes round every [loop] seconds. [aim] says where they are heading at a moment
 * and how briskly (1 is as brisk as in the game), and every joint follows on a spring of its own: her body first, the
 * elbows after the shoulders and the hands last, each swinging a little past. It is worked out once, all of it, so that
 * a scene can be drawn at any moment.
 */
internal class Act(private val loop: Float, aim: (Float, FloatArray) -> Float) {
    private val n = (loop * RATE).toInt()
    private val frames = FloatArray(n * J)

    init {
        val to = FloatArray(J); val at = FloatArray(J); val v = FloatArray(J)
        aim(0f, at)
        val h = 1f / (RATE * STEPS)
        // (twice round: the second time it starts as the first one ended)
        for (round in 0..1) for (i in 0 until n) {
            for (k in 0 until STEPS) {
                val quick = aim((i + k / STEPS.toFloat()) / RATE, to)
                for (j in 0 until J) {
                    val w = PULL[j] * quick
                    v[j] += (w * w * (to[j] - at[j]) - 2f * DAMP[j] * w * v[j]) * h
                    at[j] += v[j] * h
                }
            }
            if (round == 1) at.copyInto(frames, ((i + 1) % n) * J)
        }
    }

    fun at(t: Float, out: FloatArray) {
        val f = ((t % loop + loop) % loop) * RATE
        val i = f.toInt().coerceIn(0, n - 1); val next = (i + 1) % n; val u = f - i
        for (j in 0 until J) out[j] = frames[i * J + j] + (frames[next * J + j] - frames[i * J + j]) * u
    }

    private companion object {
        const val RATE = 60f
        const val STEPS = 4
        //                          torso head  shF   elF  wrF  shB   elB  wrB  hipF knF  anF  hipB knB  anB
        val PULL = floatArrayOf(    17f,  15f,  17f,  16f, 16f, 17f,  16f, 16f, 18f, 18f, 18f, 18f, 18f, 18f)
        val DAMP = floatArrayOf(    0.8f, 0.6f, 0.6f, 0.5f, 0.42f, 0.6f, 0.5f, 0.42f, 0.7f, 0.6f, 0.5f, 0.7f, 0.6f, 0.5f)
    }
}

/**
 * Her, jointed as she is in the game, for the scenes of the result card: from the same painted pieces, larger, with
 * comic faces and with hands that take hold of things ([reach]). ([x], [y]) is the middle of her body in the scene,
 * [turn] how far she has gone over in radians, and [size] how many units of the scene one of hers is.
 */
internal class Doll(private val art: GameArt, private val jacket: Int, private val scarf: Int) {
    val a = FloatArray(J)
    var x = 0f
    var y = 0f
    var turn = 0f
    var size = 1.6f
    var sx = 1f
    var sy = 1f
    var face = Face.Calm
    /** The face before this one and how far the change has come, 0 to 1. */
    var was = Face.Calm
    var change = 1f
    var handF = Hand.Loose
    var handB = Hand.Loose
    /** Her head is a little larger than in the game, so that her face reads on a small card. */
    var headSize = 1.12f

    // Turning round (see [face]): how much of her side is to us, 1 to 0, for her body and for her head, and which way her head looks.
    private var side = 1f
    private var headSide = 1f
    private var headWay = 1f
    /** How far her eyes are shut, 0 to 1. It shows while she looks our way. */
    var blink = 0f
    private val lean: Float get() = a[Rig.TORSO] * side
    /** How far her head is tipped on her neck. While she looks our way it is upright, however her body leans. */
    private val nod: Float get() = if (side == 1f && headSide == 1f && headWay * sx > 0f) a[Rig.HEAD] else (a[Rig.TORSO] + a[Rig.HEAD]) * headSide - lean * headWay * sign(sx)

    /**
     * Turns her round: 1 is facing right, -1 left, and between them she faces us. Her [head] can be ahead of her [body].
     * At the moment she faces us her two sides are the same, so that nothing jumps when they change places: her arms come
     * down evenly, and her legs are end on. Call it when her joints are where they should be ([a]), and before [stand].
     */
    fun face(body: Float, head: Float) {
        sx = if (body < 0f) -abs(sx) else abs(sx)
        side = abs(body); headSide = abs(head); headWay = if (head < 0f) -1f else 1f
        val even = 1f - side
        for (k in 0 until 3) {
            val f = Rig.SHOULDER_F + k; val b = Rig.SHOULDER_B + k
            val out = (a[f] - a[b]) / 2f + (if (k == 0) 12f else 0f)
            a[f] += (out - a[f]) * even; a[b] += (-out - a[b]) * even
            val near = Rig.HIP_F + k; val far = Rig.HIP_B + k
            val both = (a[near] + a[far]) / 2f
            a[near] += (both - a[near]) * even; a[far] += (both - a[far]) * even
        }
    }
    /** From where something is on her side view to where it is seen from the front. */
    private fun round(sideOn: Float, front: Float) = if (side == 1f) sideOn else front + (sideOn - front) * side
    private fun shoulderX(near: Boolean) = if (near) round(RigShape.SHOULDER_NEAR_X, -RigShape.FRONT_SHOULDER_X) else round(RigShape.SHOULDER_FAR_X, RigShape.FRONT_SHOULDER_X)
    private fun shoulderY(near: Boolean) = round(if (near) RigShape.SHOULDER_NEAR_Y else RigShape.SHOULDER_FAR_Y, RigShape.FRONT_SHOULDER_Y)

    private val cowl = if (scarf > 0) COWL_TINT[scarf] else null
    private val cloth = if (jacket > 0) JACKET_TINT[jacket] else null
    private val clothFar = if (jacket > 0) JACKET_FAR[jacket] else null

    // ---- where things on her are, in the scene

    /** A point of her body as it is painted, upright, in the scene. */
    fun place(bx: Float, by: Float): Offset {
        val px = bx * size * sx; val py = by * size * sy
        return Offset(x + px * cos(turn) - py * sin(turn), y + px * sin(turn) + py * cos(turn))
    }
    /** The same for a point of her torso, which leans about her hips. */
    fun onTorso(tx: Float, ty: Float): Offset {
        val l = lean / DEG; val px = RigShape.PIVOT_X * side; val dx = tx - px; val dy = ty - RigShape.PIVOT_Y
        return place(px + dx * cos(l) - dy * sin(l), RigShape.PIVOT_Y + dx * sin(l) + dy * cos(l))
    }
    val neck: Offset get() = onTorso(RigShape.NECK_X * side, RigShape.NECK_Y)
    /** A point of her head, seen from her neck with her head upright: (0, -14) is about the crown of her hat. */
    fun onHead(hx: Float, hy: Float): Offset {
        val h = nod / DEG
        return onTorso(RigShape.NECK_X * side + (hx * cos(h) - hy * sin(h)) * headSize * headWay * sign(sx), RigShape.NECK_Y + (hx * sin(h) + hy * cos(h)) * headSize)
    }

    private fun toTorso(px: Float, py: Float): Offset {
        val dx = px - x; val dy = py - y
        val bx = (dx * cos(turn) + dy * sin(turn)) / (size * sx) - RigShape.PIVOT_X * side
        val by = (-dx * sin(turn) + dy * cos(turn)) / (size * sy) - RigShape.PIVOT_Y
        val l = lean / DEG
        return Offset(RigShape.PIVOT_X * side + bx * cos(l) + by * sin(l), RigShape.PIVOT_Y - bx * sin(l) + by * cos(l))
    }

    /**
     * Puts a hand of hers on ([px], [py]) in the scene, whatever the rest of her is doing: her shoulder and elbow bend to
     * fit. [much] (0 to 1) is how far it has got from where it would have been. [bend] 1 bends the elbow forward and -1
     * back, and [along] is the way her fingers point, in radians from straight down in the scene towards the right, if that matters.
     */
    fun reach(near: Boolean, px: Float, py: Float, much: Float = 1f, bend: Float = 1f, along: Float = Float.NaN) {
        if (much <= 0f) return
        val first = if (near) Rig.SHOULDER_B else Rig.SHOULDER_F
        val at = toTorso(px, py)
        val vx = at.x - shoulderX(near)
        val vy = at.y - shoulderY(near)
        val u = RigShape.UPPER_ARM; val f = RigShape.FOREARM
        val d = hypot(vx, vy).coerceIn(4f, u + f - 0.05f)
        val e = acos(((d * d - u * u - f * f) / (2f * u * f)).coerceIn(-1f, 1f))
        val inner = atan2(f * sin(e), u + f * cos(e))
        val upper = (atan2(vx, vy) - bend * inner) * DEG
        val elbow = bend * e * DEG
        a[first] = turnTo(a[first], upper, much)
        a[first + 1] += (elbow - a[first + 1]) * much
        if (!along.isNaN()) {
            // the way her fingers point, seen from her torso
            val hand = sign(sx) * (along + turn) * DEG + lean
            a[first + 2] = turnTo(a[first + 2], shortWay(hand - (a[first] + a[first + 1])), much)
        }
    }
    private fun shortWay(d: Float): Float { var r = d % 360f; if (r > 180f) r -= 360f; if (r < -180f) r += 360f; return r }
    private fun turnTo(from: Float, to: Float, much: Float) = from + shortWay(to - from) * much

    fun shoulder(near: Boolean): Offset = onTorso(shoulderX(near), shoulderY(near))
    /** The middle of a palm of hers, in the scene: where what she holds goes through her hand. */
    fun palm(near: Boolean): Offset {
        val first = if (near) Rig.SHOULDER_B else Rig.SHOULDER_F
        val s = a[first] / DEG; val e = s + a[first + 1] / DEG; val h = e + a[first + 2] / DEG
        return onTorso(
            shoulderX(near) + RigShape.UPPER_ARM * sin(s) + RigShape.FOREARM * sin(e) + PALM * sin(h),
            shoulderY(near) + RigShape.UPPER_ARM * cos(s) + RigShape.FOREARM * cos(e) + PALM * cos(h),
        )
    }

    /**
     * Stands a foot of hers flat on ([px], [py]) in the scene, on ground that slopes by [ground] radians, wherever the rest
     * of her is: her knee bends to fit. [much] (0 to 1) is how far it has got from where it would have been.
     */
    fun stand(near: Boolean, px: Float, py: Float, ground: Float = 0f, much: Float = 1f) {
        if (much <= 0f) return
        val first = if (near) Rig.HIP_F else Rig.HIP_B
        val lean = lean
        val ax = px + SOLE * size * sin(ground) - x; val ay = py - SOLE * size * cos(ground) - y
        // (as she turns to face us both knees come to point our way: [leg] draws them end on)
        val vx = ((ax * cos(turn) + ay * sin(turn)) / (size * sx) - Rig.hipX(near, lean)).let { if (side == 1f) it else 1f + (it - 1f) * side }
        val vy = (-ax * sin(turn) + ay * cos(turn)) / (size * sy) - Rig.hipY(near, lean)
        val u = RigShape.THIGH; val l = RigShape.SHIN
        val d = hypot(vx, vy).coerceIn(4f, u + l - 0.05f)
        val knee = acos(((d * d - u * u - l * l) / (2f * u * l)).coerceIn(-1f, 1f))
        val thigh = atan2(vx, vy) + atan2(l * sin(knee), u + l * cos(knee))
        a[first] = turnTo(a[first], thigh * DEG + lean, much)
        a[first + 1] += (knee * DEG - a[first + 1]) * much
        a[first + 2] = turnTo(a[first + 2], shortWay(FLAT + sign(sx) * (turn - ground) * DEG - (thigh - knee) * DEG), much)
    }

    // ---- drawing her, from back to front, so that a scene can put things in between

    private inline fun DrawScope.body(draw: DrawScope.() -> Unit) = withTransform({ translate(x, y); rotate(turn * DEG, Offset.Zero); scale(this@Doll.size * sx, this@Doll.size * sy, Offset.Zero) }) { draw() }
    private inline fun DrawScope.torso(draw: DrawScope.() -> Unit) = body { withTransform({ rotate(lean, Offset(RigShape.PIVOT_X * side, RigShape.PIVOT_Y)) }) { draw() } }

    /** All of her, with nothing in between. Seen from the front, both her arms are behind her. */
    fun draw(scope: DrawScope) {
        val turned = seen(side) >= 0.5f
        farArm(scope); if (turned) nearArm(scope); legs(scope); trunk(scope); if (!turned) nearArm(scope)
    }
    /** How far she has gone over from her side view to her front one, with [sideOn] of her side to us: first the front comes in over the side, then the side goes. */
    private fun seen(sideOn: Float) = if (sideOn >= 0.74f) 0f else smooth(0.74f, 0.58f, sideOn)
    private fun fadeIn(seen: Float) = smooth(0f, 0.5f, seen)
    private fun fadeOut(seen: Float) = 1f - smooth(0.5f, 1f, seen)

    fun farArm(scope: DrawScope) = scope.torso {
        if (side == 1f) limb(shoulderX(false), shoulderY(false), Rig.SHOULDER_F, FAR_LIMB, clothFar, handF)
        else limb(shoulderX(false), shoulderY(false), Rig.SHOULDER_F, shade(Color.White, FAR_SHADE), if (jacket > 0) shade(Catalog.jackets[jacket], lerp(Catalog.jackets[jacket], Color.Black, 0.2f)) else null, handF)
    }
    /** What is farther from us is darker, and less so the more she faces us. */
    private fun shade(near: Color, far: Color) = ColorFilter.tint(lerp(near, far, side), BlendMode.Modulate)
    fun nearArm(scope: DrawScope) = scope.torso {
        // (the top of her sleeve stays on her shoulder however high the arm goes: there is a dark armhole under it)
        if (seen(side) < 0.5f) withTransform({ translate(shoulderX(true), shoulderY(true)); scale(1.3f, 1.12f, Offset.Zero); clipRect(-6f, -4f, 6f, 0.4f) }) {
            part(art.parts.upperArm, 16f, 0.5f, 0.12f)
            if (cloth != null) part(art.parts.upperArmJacket, 16f, 0.5f, 0.12f, cloth)
        }
        limb(shoulderX(true), shoulderY(true), Rig.SHOULDER_B, null, cloth, handB)
    }

    /** Her legs, with the inside of her jacket behind them. */
    fun legs(scope: DrawScope) {
        val p = art.parts
        val front = seen(side)
        scope.torso {
            if (front < 1f) layer(fadeOut(front)) { sideOn(p.torsoInside) }
            if (front > 0f) layer(fadeIn(front)) { frontOn(p.torsoFrontInside) }
        }
        scope.body { leg(p, false, a, lean, side, if (side == 1f) FAR_LIMB else shade(Color.White, FAR_SHADE)); leg(p, true, a, lean, side, null) }
    }

    /** Her body and her head. */
    fun trunk(scope: DrawScope) = scope.torso {
        val p = art.parts
        val front = seen(side)
        if (front < 1f) layer(fadeOut(front)) {
            sideOn(p.torso)
            if (cloth != null) sideOn(p.torsoJacket, cloth)
            if (cowl != null) sideOn(p.torsoScarf, cowl)
        }
        // (the front view comes in over the side view, already turned most of the way to it: see [turned])
        if (front > 0f) layer(fadeIn(front)) {
            frontOn(p.torsoFront)
            if (cloth != null) frontOn(p.torsoFrontJacket, cloth)
            if (cowl != null) frontOn(p.torsoFrontScarf, cowl)
        }
        val facing = headWay * sign(sx); val plain = seen(headSide)
        withTransform({ translate(RigShape.NECK_X * side, RigShape.NECK_Y); rotate(nod * facing, Offset.Zero); scale(headSize * facing, headSize, Offset.Zero) }) {
            if (plain < 1f) layer(fadeOut(plain)) {
                if (change < 1f) head(was, 1f)
                head(face, change.coerceIn(0f, 1f))
            }
            if (plain > 0f) layer(fadeIn(plain)) {
                headOn(p.headFront)
                if (blink > 0f) layer(blink) { headOn(art.oops.blink) }
            }
        }
    }

    /** What [draw] draws, as one picture, with [alpha]. */
    private inline fun DrawScope.layer(alpha: Float, draw: DrawScope.() -> Unit) {
        if (alpha <= 0f) return
        if (alpha >= 1f) { draw(); return }
        drawContext.canvas.saveLayer(Rect(-40f, -40f, 40f, 40f), Paint().apply { this.alpha = alpha })
        draw()
        drawContext.canvas.restore()
    }

    /**
     * A piece of her as it looks when she has turned [by] farther towards the side she faces than it was painted (under
     * 0.5, and less than 0 is the other way): what is in the middle of it goes round that way, more than what is near the
     * edges, as on something round. [back] and [fore] are how much farther out its outline is behind her and in front of
     * her, so that her side view and her front one have the same outline where one takes over from the other. It is drawn
     * in upright strips.
     */
    private fun DrawScope.turned(img: ImageBitmap, height: Float, pivotX: Float, pivotY: Float, by: Float, back: Float, fore: Float, filter: ColorFilter?) {
        if (img.width <= 2) return
        val w = img.width; val h = img.height
        val s = height / h / FINE
        val strip = (w + STRIPS - 1) / STRIPS
        fun across(x: Int): Float { val u = 2f * x / w - 1f; val out = ((u + by * (1f - u * u) + 1f) / 2f - pivotX) * w * FINE; return out * (if (out < 0f) back else fore) }
        withTransform({ scale(s, s, Offset.Zero) }) {
            var x = 0
            while (x < w) {
                // (each goes on under the next one, so that no line shows between them)
                val wide = min(2 * strip, w - x); val from = across(x)
                val to = from + (across(min(x + strip, w)) - from) * wide / min(strip, w - x)
                drawImage(img, IntOffset(x, 0), IntSize(wide, h), IntOffset(from.roundToInt(), (-pivotY * h * FINE).roundToInt()), IntSize((to - from).roundToInt(), h * FINE), 1f, Fill, filter, BlendMode.SrcOver, FilterQuality.Medium)
                x += strip
            }
        }
    }
    /** A piece of her body in her side view, going round to her front one. */
    private fun DrawScope.sideOn(img: ImageBitmap, filter: ColorFilter? = null) {
        if (side == 1f) withTransform({ translate(-8.2f, -19f) }) { part(img, 27f, 0f, 0f, filter) }
        else withTransform({ translate(0f, -19f) }) { turned(img, 27f, 0.5586f, 0f, -0.3f * (1f - side), 1f, 1f + 0.3f * (1f - side), filter) }
    }
    /** The same in her front view, going round to her side one. */
    private fun DrawScope.frontOn(img: ImageBitmap, filter: ColorFilter? = null) =
        withTransform({ translate(0f, -19f) }) { turned(img, 27f, 0.5f, 0f, 0.32f * side, 1f, 1f - 0.26f * side, filter) }
    private fun DrawScope.headOn(img: ImageBitmap) =
        turned(img, RigShape.FRONT_HEAD_HEIGHT, 0.5f, RigShape.FRONT_HEAD_PIVOT_Y, 0.38f * headSide, 1f + 0.41f * headSide, 1f - 0.16f * headSide, null)

    private fun DrawScope.head(f: Face, alpha: Float) {
        val img = if (f.ordinal < 4) art.parts.heads[f.ordinal] else art.oops.heads[f.ordinal - 4]
        val calm = f == Face.Calm
        val height = if (calm) RigShape.HEAD_HEIGHT else RigShape.FACE_HEIGHT
        val px = if (calm) RigShape.HEAD_PIVOT_X else RigShape.FACE_PIVOT_X; val py = if (calm) RigShape.HEAD_PIVOT_Y else RigShape.FACE_PIVOT_Y
        val gone = 1f - headSide
        if (gone == 0f) part(img, height, px, py, null, alpha) else layer(alpha) { turned(img, height, px, py, -0.4f * gone, 1f - 0.95f * gone, 1f + 0.32f * gone, null) }
    }

    private fun DrawScope.limb(sx: Float, sy: Float, first: Int, shade: ColorFilter?, jacket: ColorFilter?, hand: Hand) {
        val p = art.parts
        withTransform({ translate(sx, sy); rotate(-a[first], Offset.Zero) }) {
            part(p.upperArm, 16f, 0.5f, 0.12f, shade)
            if (jacket != null) part(p.upperArmJacket, 16f, 0.5f, 0.12f, jacket)
            withTransform({ translate(0f, RigShape.UPPER_ARM); rotate(-a[first + 1], Offset.Zero) }) {
                withTransform({ translate(-0.1f, RigShape.FOREARM); rotate(-a[first + 2], Offset.Zero) }) {
                    if (hand == Hand.Loose) part(p.hand, 7.09f, 0.398f, 0.145f, shade)
                    else art.oops.hands[hand.ordinal - 1].let { part(it.img, it.height, it.px, it.py, shade) }
                }
                part(p.forearm, 18.3f, 0.42f, 0.07f, shade)
                if (jacket != null) part(p.forearmJacket, 18.3f, 0.42f, 0.07f, jacket)
            }
        }
    }

    /**
     * The loose ends of her scarf, streaming away towards ([wx], [wy]) from her neck and rippling. Behind everything else of hers.
     */
    fun tails(scope: DrawScope, t: Float, wx: Float, wy: Float, ripple: Float = 1f, long: Float = 1f) {
        val colors = Catalog.scarves[scarf]
        val from = onTorso(-3.6f * side, -15f)
        val way = atan2(wy, wx)
        for (tail in 1 downTo 0) {
            val count = 10
            val step = (if (tail == 0) 4.5f else 3.9f) * size * long
            var px = from.x; var py = from.y
            for (i in 0 until count) {
                TAIL_X[i] = px; TAIL_Y[i] = py
                val along = i / (count - 1f)
                val ang = way + ripple * (0.16f + 0.5f * along) * sin(t * 9f - i * 0.8f + tail * 2.1f) + (if (tail == 0) 0.1f else -0.14f)
                px += cos(ang) * step; py += sin(ang) * step
            }
            scope.drawPath(tape(TAIL_X, TAIL_Y, count, (if (tail == 0) 7.6f else 6.4f) * size, 2.6f * size, 0.5f), if (tail == 0) colors.front else colors.back)
            for (i in 1 until count - 1) scope.drawLine(colors.light, Offset(TAIL_X[i - 1], TAIL_Y[i - 1] - 0.9f * size), Offset(TAIL_X[i], TAIL_Y[i] - 0.9f * size), 0.9f * size, StrokeCap.Round, alpha = (if (tail == 0) 0.4f else 0.2f) * (1f - i / (count - 1f)))
        }
    }

    private companion object {
        /** How far down a hand its palm is, where what it holds goes through it. */
        const val PALM = 2.6f
        /** How high her ankle is over the ground when her foot is flat on it, and how far her foot is turned up from her shin then (see Rig). */
        const val SOLE = 4.05f
        const val FLAT = 39.5f
        /** A picture that turns round: how many strips it is drawn in, and how many steps a pixel of it has. */
        const val STRIPS = 14
        const val FINE = 16
        val TAIL_X = FloatArray(16)
        val TAIL_Y = FloatArray(16)
    }
}

/**
 * A bone of her leg from ([x], [y]), [deg] degrees forward of straight down, seen with [sideOn] of her side
 * showing: as she turns to the front, what points forward points at the viewer, and looks shorter. [painted] is
 * the way the bone runs in its picture, if that is not straight down.
 */
private inline fun DrawScope.bone(x: Float, y: Float, deg: Float, sideOn: Float, painted: Float = 0f, draw: DrawScope.() -> Unit) {
    val across = sideOn * sin(deg / DEG)
    val down = cos(deg / DEG)
    withTransform({
        translate(x, y)
        rotate(-atan2(across, down) * DEG, Offset.Zero)
        if (sideOn < 1f) scale(1f, max(0.35f, hypot(across, down)), Offset.Zero)
        if (painted != 0f) rotate(painted, Offset.Zero)
    }) { draw() }
}

/** A leg: thigh from the hip, lower leg from the knee (which bends backwards), and the boot from the ankle. In the frame of her body, upright: [lean] is her torso's. */
private fun DrawScope.leg(p: RigParts, near: Boolean, a: FloatArray, lean: Float, sideOn: Float, filter: ColorFilter?) {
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
    bone(x, y, thigh, sideOn) { part(p.thigh, 21.9f, 0.5f, 0.1f, filter) }
    bone(kneeX, kneeY, shin, sideOn) { part(p.shin, 28.9f, 0.46f, 0.09f, filter) }
    bone(ankleX, ankleY, foot + Rig.TOE, sideOn, Rig.TOE) { part(p.foot, 9.19f, 0.474f, 0.191f, filter) }
}


private val JACKET_FAR = Catalog.jackets.map { ColorFilter.tint(lerp(it, Color.Black, 0.2f), BlendMode.Modulate) }
