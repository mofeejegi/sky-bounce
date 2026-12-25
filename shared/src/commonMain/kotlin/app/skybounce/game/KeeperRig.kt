package app.skybounce.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the Keeper is doing right now, as far as his body is concerned: set by [Scene] every frame and
 * read by [KeeperRig.update]. Timers are seconds; weights are 0..1.
 */
class KeeperCues {
    /** Vertical speed (negative = rising). */
    var vy = 0f
    /** Sideways speed. */
    var vx = 0f
    /** Seconds since he last left a perch, and until he comes down on the next. */
    var t = 99f
    var left = 99f
    /** He left something he could spring off (not thin air), and is coming down on something. */
    var sprung = false
    var landing = false
    /**
     * The top of the thing he has just left or is about to come down on, in the frame of his body as drawn (its
     * middle at the origin, facing right): the line y = [ground] + [slope] * x. [ground] is large when there is none.
     */
    var ground = NOTHING
    var slope = 0f
    /** How far he is into a landing: 0 as his boots meet it, 1 at the bottom of his squat, and back to 0 as they leave it. */
    var press = 0f
    /** Which knee comes up first in this bound: they take turns. */
    var otherLeg = false
    /** How far he tips his head back to look at her, in degrees (positive = up). */
    var look = 0f
    /** His limbs are left behind when his sideways speed changes: how far, in degrees (positive = the way he faces). */
    var drag = 0f
    /** 1 = seen from the side he is painted from; 0 = straight from the front, half-way through turning round. */
    var sideOn = 1f
    /** She is within reach: the net goes back over his shoulder ([reach]) and then comes over ([swipe]). */
    var reach = 0f
    var swipe = 0f
    /** He is throwing himself at her along her own level. */
    var lunge = 0f
    /** His jetpack is burning. */
    var jet = 0f
    /** A balloon has burst in his face: thrown back, limbs flung out, then limp. [dazedT] is seconds since. */
    var dazed = false
    var dazedT = 99f
    /** She got away: he overbalances ([missT] seconds ago), then hangs there shaking his fist ([fist]). */
    var missT = 99f
    var fist = 0f
    /** He has her: the net is brought down over her. */
    var caught = 0f
    /** ... and then held out in front of him with her in its bag ([hold]), which she tugs about ([tug], degrees). */
    var hold = 0f
    var tug = 0f

    fun reset() {
        vy = 0f; vx = 0f; t = 99f; left = 99f; sprung = false; landing = false
        ground = NOTHING; slope = 0f; press = 0f; otherLeg = false; look = 0f; drag = 0f; sideOn = 1f
        reach = 0f; swipe = 0f; lunge = 0f; jet = 0f; dazed = false; dazedT = 99f; missT = 99f; fist = 0f; caught = 0f; hold = 0f; tug = 0f
    }

    companion object { const val NOTHING = 999f }
}

/**
 * The Keeper as a jointed character, the same way she is one ([Rig]): his body is drawn from separate
 * painted parts, and this class decides every joint angle on every frame. The angles are continuous
 * functions of the bound he is making and are spring-smoothed, so he moves at the display's frame rate
 * instead of stepping between whole-body paintings. The spring under each boot is a spring of its own:
 * it reaches down for a landing, is flattened by it, and bounces back out and jiggles. While a boot is on
 * something it stays on it, flat to its slope, and the spring and then the knee make up the difference.
 *
 * Angles are in degrees, in the frame of his body as painted (facing right; the renderer mirrors him):
 * 0 = hanging straight down, 90 = pointing the way he faces, 180 = straight up, negative = behind him.
 * Unlike hers, a lower arm or lower leg has its own angle in that frame, not a bend relative to the
 * upper one. [NET] is the way the net's handle points from his fist: 0 = straight up, 90 = ahead of him.
 * [TORSO] is his lean (positive = toward the way he faces) and [HEAD] the tilt of his helmet on it.
 */
class KeeperRig {
    val cues = KeeperCues()

    /** The joint angles as drawn, indexed by the constants below. */
    val angle = FloatArray(JOINTS)
    /** The same before his boots are put on what is under them and before a turn: what the springs move. */
    private val sprung = FloatArray(JOINTS)
    private val velocity = FloatArray(JOINTS)
    private val target = FloatArray(JOINTS)
    private val air = FloatArray(JOINTS)
    private val pose = FloatArray(JOINTS)
    private var started = false

    /** How long the spring under each boot is, as a share of its full length (his left as painted, then his right). */
    val boot = floatArrayOf(1f, 1f)
    private val bootV = FloatArray(2)
    /** How each boot is turned, in degrees, in the frame of his body: flat to the mat while it is on one. */
    val sole = FloatArray(2)

    /** His face (0 scowling, 1 shouting, 2 gleeful, 3 dazed), the one before it, and how far the fade between them has gone. */
    var face = 0
        private set
    var lastFace = 0
        private set
    var faceBlend = 1f
        private set

    fun reset() {
        started = false; cues.reset(); face = 0; lastFace = 0; faceBlend = 1f
        for (i in 0..1) { boot[i] = 1f; bootV[i] = 0f; sole[i] = 0f }
    }

    fun update(dt: Float, time: Float) {
        val c = cues
        // 1. The bound itself, from his vertical speed: one knee driven up and the other leg trailing on the way
        //    up, both tucked and his body curled over them at the top, legs reaching and arms flung up on the way
        //    down. His knees take turns.
        sample(AIR_SPEEDS, AIR_POSES, c.vy, air)
        if (c.otherLeg) {
            val u = air[LEG_L_U]; val l = air[LEG_L_L]
            air[LEG_L_U] = -air[LEG_R_U]; air[LEG_L_L] = -air[LEG_R_L]; air[LEG_R_U] = -u; air[LEG_R_L] = -l
        }
        copy(air, target)
        // 2. Coming down on something: legs reach for it, arms out wide, and as his boots meet it he folds
        //    into a squat, his arms and his chin carried on down by his weight.
        if (c.landing && c.left < BRACE_FROM && c.left <= c.t) blend(target, BRACE, smooth(BRACE_FROM, BRACE_FULL, c.left))
        // 3. Just after a bounce: the push, arms swung up with it, then back to the flight pose.
        if (c.sprung && c.t < TAKEOFF_END) {
            val k = ease(c.t / TAKEOFF_END)
            for (i in 0 until JOINTS) target[i] = PUSH[i] + (shortest(PUSH[i], air[i], i) - PUSH[i]) * k
        }
        if (c.press > 0f) blend(target, LAND, c.press)
        // 4. What he is up to on top of that. Later ones win.
        if (c.jet > 0f) {
            // on his jetpack: leaning into it, legs trailing and fluttering in the blast
            copy(JET, pose)
            val flutter = sin(time * 17f)
            pose[LEG_L_L] += flutter * 7f; pose[LEG_R_L] -= flutter * 7f
            pose[LEG_L_U] += sin(time * 9f) * 4f; pose[LEG_R_U] += sin(time * 9f + 1.7f) * 4f
            blend(target, pose, c.jet * 0.85f)
        }
        if (c.reach > 0f) blend(target, WIND_UP, c.reach)
        if (c.lunge > 0f) blend(target, LUNGE, c.lunge)
        if (c.swipe > 0f) blend(target, SWIPE, c.swipe)
        if (c.missT < MISS_END) blend(target, MISS, bell(c.missT, 0f, MISS_END, 0.08f, 0.3f))
        if (c.fist > 0f) {
            copy(FIST, pose)
            val shake = sin(time * 15f)
            pose[ARM_R_L] += shake * 22f; pose[ARM_R_U] += shake * 7f
            pose[HEAD] += sin(time * 7.5f) * 4f
            blend(target, pose, c.fist)
        }
        if (c.dazed) {
            if (c.dazedT < KNOCK_END) copy(KNOCKED, target)
            else {
                // limp: arms, legs and the net swinging loose as he tumbles
                copy(KNOCKED, target)
                copy(DAZED, pose)
                val sway = sin(c.dazedT * 6.5f)
                pose[ARM_L_U] += sway * 26f; pose[ARM_L_L] += sway * 38f; pose[ARM_R_U] -= sway * 26f; pose[ARM_R_L] -= sway * 38f
                pose[LEG_L_U] += sway * 16f; pose[LEG_L_L] += sway * 26f; pose[LEG_R_U] += sway * 16f; pose[LEG_R_L] += sway * 26f
                pose[NET] += sin(c.dazedT * 4.1f) * 40f; pose[HEAD] += sin(c.dazedT * 5.2f) * 10f
                blend(target, pose, ease((c.dazedT - KNOCK_END) / 0.25f))
            }
        }
        if (c.caught > 0f) blend(target, CATCH, c.caught)
        if (c.hold > 0f) {
            // he has her: the net held out in front of him, sagging and jerking with her weight, his free fist up
            copy(HOLD, pose)
            pose[NET] += c.tug * 0.5f; pose[ARM_L_L] -= c.tug * 0.25f; pose[ARM_L_U] -= c.tug * 0.12f
            pose[TORSO] += c.tug * 0.08f
            pose[ARM_R_L] += sin(time * 11f) * 9f
            blend(target, pose, c.hold)
        }

        // A little life: nothing about him is ever quite still, and the net's bag drags behind his movement.
        if (!c.dazed && c.hold == 0f) target[HEAD] -= c.look
        target[HEAD] += sin(time * 2.3f) * 2f
        target[ARM_R_L] += sin(time * 4.9f + 0.8f) * 4f
        target[ARM_L_L] += sin(time * 4.3f) * 2f
        // (and his arms and legs are left behind for a moment when he is pulled sideways)
        target[LEG_L_U] += c.drag * 0.6f; target[LEG_L_L] += c.drag; target[LEG_R_U] += c.drag * 0.6f; target[LEG_R_L] += c.drag
        target[ARM_R_U] -= c.drag * 0.5f; target[ARM_R_L] -= c.drag
        target[NET] += sin(time * 3.1f + 0.4f) * 3f + (c.vy * 0.022f).coerceIn(-12f, 12f) - (c.vx * 0.03f).coerceIn(-10f, 10f)

        // His face follows what he is doing; a change is a cross-fade.
        val want = when {
            c.dazed -> 3
            c.swipe > 0.4f || c.lunge > 0.4f || c.missT < MISS_END || c.fist > 0.3f -> 1
            c.reach > 0.3f || c.caught > 0.3f -> 2
            else -> 0
        }
        if (want != face) { lastFace = face; face = want; faceBlend = 0f }
        faceBlend = min(1f, faceBlend + dt * 9f)

        // 5. Spring every joint toward its target (implicit, so stable at any frame time). The trunk and legs
        //    are firm; the arms and the head follow through; the net swings on behind.
        val h = min(dt, 0.05f)
        if (!started) { for (i in 0 until JOINTS) { sprung[i] = target[i]; velocity[i] = 0f }; started = true }
        else for (i in 0 until JOINTS) {
            val w = STIFFNESS[i]
            val z = DAMPING[i]
            val goal = if (i in ARM_L_U..ARM_R_L) nearest(target[i], sprung[i]) else target[i]
            velocity[i] = (velocity[i] + h * w * w * (goal - sprung[i])) / (1f + 2f * z * h * w + h * h * w * w)
            sprung[i] += h * velocity[i]
        }
        for (i in ARM_L_U..ARM_R_L) if (sprung[i] > 720f || sprung[i] < -720f) sprung[i] -= 360f * floor(sprung[i] / 360f)
        copy(sprung, angle)

        // 6. Turning round, he swings the net up in both hands in front of him and brings it down on his other
        //    side. Half-way he is the same seen from either side, which is where the renderer changes over.
        if (c.sideOn < 1f) {
            val k = ease(1f - c.sideOn)
            for (i in 0 until JOINTS) angle[i] += (shortest(angle[i], FRONT[i], i) - angle[i]) * k
        }

        // 7. His boots, on their springs, and what is under them.
        plant(LEG_L_U, mix(HIP_L_X, -HIP_FRONT), 0, h)
        plant(LEG_R_U, mix(HIP_R_X, HIP_FRONT), 1, h)
        placeNet()
    }

    /** Something measured from the side ([side]) and from the front ([front]), at this point of a turn. */
    fun mix(side: Float, front: Float): Float = front + (side - front) * cues.sideOn

    /**
     * One leg, from its hip at [x]: the spring under its boot is always trying to be full length, lightly damped,
     * so that after a landing has flattened it it bounces out and jiggles. Coming down it reaches. It cannot be
     * longer than there is room for, and when it is as flat as it goes the knee folds.
     */
    private fun plant(upper: Int, x: Float, i: Int, h: Float) {
        val c = cues
        val solid = c.ground < KeeperCues.NOTHING
        val reaching = if (c.landing && c.left < c.t) smooth(REACH_FROM, 0.05f, c.left) * (1f - c.press) else 0f
        val rest = 1f + REACH * reaching
        bootV[i] = (bootV[i] + h * BOOT_RATE * BOOT_RATE * (rest - boot[i])) / (1f + 2f * BOOT_DAMPING * h * BOOT_RATE + h * h * BOOT_RATE * BOOT_RATE)
        val was = boot[i]
        boot[i] = (boot[i] + h * bootV[i]).coerceIn(BOOT_FLAT, BOOT_LONG)
        var room = 99f
        if (solid) {
            val u = angle[upper]; val l = angle[upper + 1]
            val out = if (upper == LEG_L_U) -1f else 1f
            fun room(): Float {
                val ankleX = x + THIGH * sin(angle[upper] * RADIANS) + SHIN * sin(angle[upper + 1] * RADIANS)
                val ankleY = HIP_Y + THIGH * cos(angle[upper] * RADIANS) + SHIN * cos(angle[upper + 1] * RADIANS)
                return (c.ground + c.slope * ankleX - ankleY - SOLE) / SPRING
            }
            fun fold(f: Float) { angle[upper] = u + (out * FOLD_THIGH - u) * f; angle[upper + 1] = l - (out * FOLD_SHIN + l) * f }
            room = room()
            if (room < 1f) {
                // The spring gives first and the knee after it: a straight leg hardly gets shorter as it begins to
                // bend, so a knee that waited until the spring was flat would have to fold all at once.
                val deep = min(1f, (1f - room) / DEEPEST)
                val f = deep * sqrt(deep)
                fold(f)
                if (room() < BOOT_FLAT) {
                    var lo = f; var hi = 1f
                    repeat(7) {
                        val half = (lo + hi) / 2f
                        fold(half)
                        if (room() < BOOT_FLAT) lo = half else hi = half
                    }
                    fold(hi)
                }
                room = max(BOOT_FLAT, room())
            }
            // on it, he stays on it for as long as the spring can stretch
            if (boot[i] > room || (c.press > 0f && room <= BOOT_LONG)) {
                boot[i] = room
                if (h > 0f) bootV[i] = ((room - was) / h).coerceIn(-20f, 20f)
            }
        }
        // the boot itself: flat on a mat, toes down as he leaves it, toes up as he comes to the next
        val on = if (solid) smooth(0.5f, 0.05f, room - boot[i]) else 0f
        val hang = -angle[upper + 1] + 16f * smooth(80f, -260f, c.vy) - 12f * reaching
        val want = hang + (atan(c.slope) / RADIANS - hang) * on
        sole[i] += (want - sole[i]) * min(1f, h * 26f)
    }

    /** Where the middle of his net's hoop is, in the frame of his body as painted (facing right), from the middle of his body. */
    var hoopX = 0f
        private set
    var hoopY = 0f
        private set

    /** Follows the net arm out from the shoulder, joint by joint, the way the renderer draws it. */
    private fun placeNet() {
        val u = angle[ARM_L_U] * RADIANS
        val l = angle[ARM_L_L] * RADIANS
        val n = angle[NET] * RADIANS
        val grip = FIST_X * cues.sideOn
        val elbowX = mix(SHOULDER_L_X, -SHOULDER_FRONT_X) + UPPER_ARM * sin(u)
        val elbowY = mix(SHOULDER_L_Y, SHOULDER_FRONT_Y) + UPPER_ARM * cos(u)
        val fistX = elbowX + grip * cos(l) + FOREARM * sin(l)
        val fistY = elbowY - grip * sin(l) + FOREARM * cos(l)
        val x = fistX + NET_REACH * sin(n)
        val y = fistY - NET_REACH * cos(n) - HIP_Y
        // ... and his whole upper body leans about his hips
        val t = angle[TORSO] * cues.sideOn * RADIANS
        hoopX = x * cos(t) - y * sin(t)
        hoopY = HIP_Y + x * sin(t) + y * cos(t)
    }

    /** 0 → 1 over [rise] seconds after [from], held, then back to 0 over the last [fall] seconds before [to]. */
    private fun bell(t: Float, from: Float, to: Float, rise: Float, fall: Float): Float =
        if (t <= from || t >= to) 0f else min(ease((t - from) / rise), ease((to - t) / fall))

    private fun copy(src: FloatArray, into: FloatArray) { for (i in 0 until JOINTS) into[i] = src[i] }

    private fun blend(into: FloatArray, pose: FloatArray, t: Float) {
        if (t <= 0f) return
        for (i in 0 until JOINTS) into[i] += (shortest(into[i], pose[i], i) - into[i]) * t
    }

    /** For the arms and the net, the equivalent of [to] nearest to [from], so they swing the short way round. */
    private fun shortest(from: Float, to: Float, joint: Int): Float = if (joint in ARM_L_U..ARM_R_L) nearest(to, from) else to

    private fun nearest(value: Float, reference: Float): Float = value + 360f * floor((reference - value) / 360f + 0.5f)

    /** Piecewise-linear interpolation of key poses over [x]. */
    private fun sample(xs: FloatArray, poses: Array<FloatArray>, x: Float, out: FloatArray) {
        if (x <= xs[0]) { copy(poses[0], out); return }
        val last = xs.size - 1
        if (x >= xs[last]) { copy(poses[last], out); return }
        var k = 0
        while (x > xs[k + 1]) k++
        val t = ease((x - xs[k]) / (xs[k + 1] - xs[k]))
        for (i in 0 until JOINTS) out[i] = poses[k][i] + (shortest(poses[k][i], poses[k + 1][i], i) - poses[k][i]) * t
    }

    companion object {
        const val TORSO = 0; const val HEAD = 1
        /** The arm that holds the net (on the left as painted) and the net; then his free arm. Upper, then lower. */
        const val ARM_L_U = 2; const val ARM_L_L = 3; const val NET = 4; const val ARM_R_U = 5; const val ARM_R_L = 6
        const val LEG_L_U = 7; const val LEG_L_L = 8; const val LEG_R_U = 9; const val LEG_R_L = 10
        const val JOINTS = 11

        // His measurements, in world units from the middle of his body (the rules stand that STAND above
        // his feet): where the hips are, how long each leg bone is, and his boots: a spring SPRING long at
        // full stretch on a sole SOLE thick. The renderer draws the parts to these.
        const val STAND = 40f
        const val HIP_Y = 12f
        const val THIGH = 6.5f
        const val SHIN = 7f
        const val SPRING = 11f
        const val SOLE = 3.4f
        const val HIP_L_X = -6.1f; const val HIP_R_X = 6.4f
        /** ... and his hips and shoulders seen from the front, each side of the middle. */
        const val HIP_FRONT = 6.2f
        const val SHOULDER_FRONT_X = 11.8f; const val SHOULDER_FRONT_Y = -3.8f
        /** The nozzle of his jetpack. */
        const val NOZZLE_X = -17.4f; const val NOZZLE_Y = 6f
        // The arm that holds the net: its shoulder, the lengths of its two bones, and where in the fist the handle is.
        const val SHOULDER_L_X = -11f
        const val SHOULDER_L_Y = -3.4f
        const val UPPER_ARM = 9.6f
        const val FOREARM = 12.6f
        const val FIST_X = 0.8f
        // The net's frame (handle and hoop) as drawn: its height, where on it his fist grips (a share of
        // that height), and how wide the hoop is (the frame's picture is as wide as its hoop).
        const val NET_H = 57f
        const val NET_GRIP_Y = 0.84f
        const val HOOP = NET_H * 0.405f
        /** From his fist to the middle of the hoop. */
        const val NET_REACH = NET_H * NET_GRIP_Y - HOOP / 2f
        /** The springs at their flattest and at full stretch, as a share of [SPRING]. */
        const val BOOT_FLAT = 0.28f
        const val BOOT_LONG = 1.5f
        private const val BOOT_RATE = 26f
        private const val BOOT_DAMPING = 0.2f
        /** How much longer the springs reach for a landing, and how long before it they begin to. */
        private const val REACH = 0.3f
        private const val REACH_FROM = 0.2f
        /** His thigh and lower leg with the knee folded as far as it goes, from straight down. */
        private const val FOLD_THIGH = 84f
        private const val FOLD_SHIN = 30f
        /** How much shorter a leg is with both its spring flat and its knee folded, as a share of [SPRING]. */
        private const val DEEPEST = 1.33f
        private const val RADIANS = (PI / 180.0).toFloat()

        private fun ease(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }
        private fun smooth(from: Float, to: Float, x: Float): Float = ease((x - from) / (to - from))

        //                                      torso  head  armLU  armLL   net  armRU  armRL  legLU legLL legRU legRL
        private val RISE = floatArrayOf(        -4f,   -4f, -152f, -170f,  -6f, 160f, 176f,   -6f, -24f,  30f, -12f)
        private val RISE_LATE = floatArrayOf(    1f,    0f, -124f, -138f, -20f, 122f, 140f,  -20f, -38f,  64f,   2f)
        private val TOP = floatArrayOf(         10f,    4f,  -90f, -108f, -42f,  84f, 106f,  -60f,   8f,  72f, -12f)
        private val FALL_START = floatArrayOf(   3f,    4f, -116f, -134f, -26f, 118f, 138f,  -48f,  12f,  50f, -14f)
        private val FALL = floatArrayOf(        -6f,    8f, -146f, -162f,  -8f, 148f, 164f,  -20f,   0f,  26f,   4f)
        private val AIR_SPEEDS = floatArrayOf(-520f, -260f, 0f, 160f, 360f)
        private val AIR_POSES = arrayOf(RISE, RISE_LATE, TOP, FALL_START, FALL)

        private val BRACE = floatArrayOf(       -2f,    6f, -100f, -120f, -44f, 102f, 122f,  -20f,   6f,  20f,  -6f)
        private val LAND = floatArrayOf(        11f,   10f,  -50f,  -80f, -62f,  50f,  84f,  -72f,  20f,  72f, -20f)
        private val PUSH = floatArrayOf(        -7f,  -10f,  -84f, -112f, -26f,  80f, 110f,  -12f,   2f,  12f,  -2f)

        private val JET = floatArrayOf(         10f,   -6f, -112f, -126f,   0f,  62f,  96f,  -20f, -46f,  16f, -24f)
        private val WIND_UP = floatArrayOf(-8f, -10f, -150f, -125f, -75f, 72f, 100f, -30f, 8f, 24f, -6f)
        private val SWIPE = floatArrayOf(       12f,  -12f,  172f,  164f,  44f,  60f,  30f,  -24f, -30f,  16f,  -8f)
        private val LUNGE = floatArrayOf(26f, -18f, 96f, 92f, 84f, 104f, 96f, -34f, -46f, -14f, -30f)
        private val MISS = floatArrayOf(        22f,   14f,   62f,   34f, 122f, -62f, -100f, -30f, -50f,  26f,   0f)
        private val KNOCKED = floatArrayOf(    -18f,  -24f, -112f, -100f, -128f, 112f, 122f, -36f, -24f,  36f,  26f)
        private val DAZED = floatArrayOf(        0f,   18f,  -58f,  -28f, -150f,  58f,  30f, -20f,  -4f,  20f,   6f)
        private val FIST = floatArrayOf(        -4f,  -14f,  -32f,  -22f, -42f, 150f, 176f,   -8f,  -2f,   8f,   2f)
        private val CATCH = floatArrayOf(10f, -6f, 105f, 100f, 60f, 70f, 40f, -22f, -28f, 12f, -6f)
        private val HOLD = floatArrayOf(        -6f,  -12f,   98f,  112f,  58f, 152f, 174f,  -16f,  -6f,  14f,   4f)

        /** Half-way through a turn: both fists together over his face, the net straight up. The same from either side. */
        private val FRONT = floatArrayOf(        0f,    0f,  150f, 146.8f,  0f, -150f, -146.8f, -14f,  4f,  14f,  -4f)

        private const val BRACE_FROM = 0.24f
        private const val BRACE_FULL = 0.09f
        private const val TAKEOFF_END = 0.2f

        /**
         * How far below where the rules have it the middle of his body is drawn, [since] seconds before or after
         * his boots meet something at [speed], under gravity [g]. In the rules a bounce takes no time at all. He
         * is drawn slowing to a stop [depth] below where he stands and being thrown up again at the same speed,
         * which takes [contact] seconds each way, and he makes up the time in the air either side of it.
         */
        fun dip(since: Float, speed: Float, g: Float, depth: Float): Float {
            val c = contact(speed, depth)
            val s = abs(since)
            if (s < c) return speed * s - g * s * s / 2f + depth * press(s, c)
            return (speed * c - g * c * c / 2f) * (1f - ease((s - c) / CATCH_UP))
        }
        /** How long he takes to stop, from [speed], in [depth]; and how far into that he is [since] seconds from the bottom of it (1 = there). */
        fun contact(speed: Float, depth: Float): Float = (2f * depth / max(1f, speed)).coerceIn(0.03f, 0.08f)
        fun press(since: Float, contact: Float): Float { val q = abs(since) / contact; return if (q >= 1f) 0f else 1f - q * q }
        /** How deep he squats, his springs flat, on something that does not give. */
        const val SQUAT = 11f
        private const val CATCH_UP = 0.2f
        private const val KNOCK_END = 0.28f
        const val MISS_END = 0.6f

        // Spring rates (1/s) and damping (1 = no overshoot): the net and the arms follow through.
        private val STIFFNESS = floatArrayOf(28f, 20f, 24f, 20f, 15f, 24f, 20f, 30f, 28f, 30f, 28f)
        private val DAMPING = floatArrayOf(0.8f, 0.55f, 0.85f, 0.65f, 0.5f, 0.85f, 0.65f, 0.9f, 0.7f, 0.9f, 0.7f)
    }
}
