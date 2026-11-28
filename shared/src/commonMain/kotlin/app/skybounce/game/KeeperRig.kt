package app.skybounce.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
    /** How far his feet are above the thing he has just left or is about to come down on (large when there is none). */
    var clear = 999f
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
        vy = 0f; vx = 0f; t = 99f; left = 99f; sprung = false; landing = false; clear = 999f
        reach = 0f; swipe = 0f; lunge = 0f; jet = 0f; dazed = false; dazedT = 99f; missT = 99f; fist = 0f; caught = 0f; hold = 0f; tug = 0f
    }
}

/**
 * The Keeper as a jointed character, the same way she is one ([Rig]): his body is drawn from separate
 * painted parts, and this class decides every joint angle on every frame. The angles are continuous
 * functions of the bound he is making and are spring-smoothed, so he moves at the display's frame rate
 * instead of stepping between whole-body paintings. The springs under his boots are a spring of their
 * own: flattened by a landing, they bounce back out and jiggle.
 *
 * Angles are in degrees, in the frame of his body as painted (facing right; the renderer mirrors him):
 * 0 = hanging straight down, 90 = pointing the way he faces, 180 = straight up, negative = behind him.
 * Unlike hers, a lower arm or lower leg has its own angle in that frame, not a bend relative to the
 * upper one. [NET] is the way the net's handle points from his fist: 0 = straight up, 90 = ahead of him.
 * [TORSO] is his lean (positive = toward the way he faces) and [HEAD] the tilt of his helmet on it.
 */
class KeeperRig {
    val cues = KeeperCues()

    /** Current smoothed joint angles, indexed by the constants below. */
    val angle = FloatArray(JOINTS)
    private val velocity = FloatArray(JOINTS)
    private val target = FloatArray(JOINTS)
    private val air = FloatArray(JOINTS)
    private val pose = FloatArray(JOINTS)
    private var started = false

    /** How long the springs under his boots are, as a share of their full length. */
    var boot = 1f
        private set
    private var bootV = 0f

    /** His face (0 scowling, 1 shouting, 2 gleeful, 3 dazed), the one before it, and how far the fade between them has gone. */
    var face = 0
        private set
    var lastFace = 0
        private set
    var faceBlend = 1f
        private set

    fun reset() { started = false; cues.reset(); boot = 1f; bootV = 0f; face = 0; lastFace = 0; faceBlend = 1f }

    fun update(dt: Float, time: Float) {
        val c = cues
        // 1. The bound itself, from his vertical speed: stretched tall on the way up, knees tucked and arms
        //    spread at the top, arms up and the net trailing on the way down.
        sample(AIR_SPEEDS, AIR_POSES, c.vy, air)
        copy(air, target)
        // 2. Coming down on something: legs reach for it, arms out wide, and as his boots meet it he folds
        //    into a squat (the scene lets his body sink at that moment, so the squat is on the mat).
        if (c.landing && c.left < BRACE_FROM) {
            blend(target, BRACE, smooth(BRACE_FROM, BRACE_FULL, c.left))
            if (c.left < BRACE_FULL) blend(target, LAND, smooth(BRACE_FULL, 0.01f, c.left))
        }
        // 3. Just after a bounce: still deep in the squat, the push, then back to the flight pose.
        if (c.sprung && c.t < TAKEOFF_END) {
            if (c.t < CROUCH_END) {
                copy(LAND, target)
                blend(target, PUSH, ease(c.t / CROUCH_END))
            } else {
                val k = ease((c.t - CROUCH_END) / (TAKEOFF_END - CROUCH_END))
                for (i in 0 until JOINTS) target[i] = PUSH[i] + (shortest(PUSH[i], air[i], i) - PUSH[i]) * k
            }
        }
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
        target[HEAD] += sin(time * 2.3f) * 2f
        target[ARM_R_L] += sin(time * 4.9f + 0.8f) * 3f
        target[ARM_L_L] += sin(time * 4.3f) * 2f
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

        if (!started) { for (i in 0 until JOINTS) { angle[i] = target[i]; velocity[i] = 0f }; started = true; boot = 1f; bootV = 0f; placeNet(); return }

        // 5. Spring every joint toward its target (implicit, so stable at any frame time). The trunk and legs
        //    are firm; the arms follow through a little; the net swings on behind.
        val h = min(dt, 0.05f)
        for (i in 0 until JOINTS) {
            val w = STIFFNESS[i]
            val z = DAMPING[i]
            val goal = if (i in ARM_L_U..ARM_R_L) nearest(target[i], angle[i]) else target[i]
            velocity[i] = (velocity[i] + h * w * w * (goal - angle[i])) / (1f + 2f * z * h * w + h * h * w * w)
            angle[i] += h * velocity[i]
        }
        for (i in ARM_L_U..ARM_R_L) if (angle[i] > 720f || angle[i] < -720f) angle[i] -= 360f * floor(angle[i] / 360f)

        // 6. His boot springs: always trying to be full length, lightly damped, so that after a landing has
        //    flattened them they bounce out and jiggle. While his feet are on something they cannot be longer
        //    than there is room for.
        bootV = (bootV + h * BOOT_RATE * BOOT_RATE * (1f - boot)) / (1f + 2f * BOOT_DAMPING * h * BOOT_RATE + h * h * BOOT_RATE * BOOT_RATE)
        boot += h * bootV
        val room = (STAND + c.clear - max(ankleDepth(LEG_L_U), ankleDepth(LEG_R_U)) - SOLE) / SPRING
        if (boot > room) { boot = max(BOOT_FLAT, room); if (bootV > 0f) bootV = 0f }
        boot = boot.coerceIn(BOOT_FLAT, 1.25f)
        placeNet()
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
        val elbowX = SHOULDER_L_X + UPPER_ARM * sin(u)
        val elbowY = SHOULDER_L_Y + UPPER_ARM * cos(u)
        val fistX = elbowX + FIST_X * cos(l) + FOREARM * sin(l)
        val fistY = elbowY - FIST_X * sin(l) + FOREARM * cos(l)
        val x = fistX + NET_REACH * sin(n)
        val y = fistY - NET_REACH * cos(n) - HIP_Y
        // ... and his whole upper body leans about his hips
        val t = angle[TORSO] * RADIANS
        hoopX = x * cos(t) - y * sin(t)
        hoopY = HIP_Y + x * sin(t) + y * cos(t)
    }

    /** How far below the middle of his body the ankle of the leg whose thigh is joint [upper] is. */
    private fun ankleDepth(upper: Int): Float = HIP_Y + THIGH * cos(angle[upper] * RADIANS) + SHIN * cos(angle[upper + 1] * RADIANS)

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
        /** The springs at their flattest, as a share of [SPRING]. */
        const val BOOT_FLAT = 0.3f
        private const val BOOT_RATE = 26f
        private const val BOOT_DAMPING = 0.22f
        private const val RADIANS = (PI / 180.0).toFloat()

        private fun ease(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }
        private fun smooth(from: Float, to: Float, x: Float): Float = ease((x - from) / (to - from))

        //                                      torso  head  armLU  armLL   net  armRU  armRL  legLU legLL legRU legRL
        private val RISE = floatArrayOf(        -2f,   -8f, -152f, -166f,   8f, 160f, 172f,   -5f,   0f,   5f,   0f)
        private val RISE_LATE = floatArrayOf(    0f,   -6f, -125f, -140f, -10f, 125f, 140f,  -12f,   4f,  12f,  -4f)
        private val TOP = floatArrayOf(          0f,   -4f,  -96f, -112f, -32f,  96f, 112f,  -42f,  14f,  42f, -14f)
        private val FALL_START = floatArrayOf(   2f,    4f, -120f, -136f, -18f, 122f, 138f,  -26f,   2f,  26f,  -2f)
        private val FALL = floatArrayOf(         3f,    8f, -142f, -156f,  -6f, 142f, 156f,  -14f,  -5f,  14f,   5f)
        private val AIR_SPEEDS = floatArrayOf(-520f, -260f, 0f, 160f, 360f)
        private val AIR_POSES = arrayOf(RISE, RISE_LATE, TOP, FALL_START, FALL)

        private val BRACE = floatArrayOf(        2f,    6f,  -84f,  -98f, -58f,  84f,  98f,  -20f,   6f,  20f,  -6f)
        private val LAND = floatArrayOf(6f, -10f, -48f, -72f, -38f, 50f, 76f, -72f, 20f, 72f, -20f)
        private val PUSH = floatArrayOf(        -2f,   -8f,  -72f,  -96f, -20f,  68f,  92f,  -34f,   8f,  34f,  -8f)

        private val JET = floatArrayOf(          8f,  -10f, -112f, -124f,   2f,  58f,  88f,  -12f, -22f,   6f, -10f)
        private val WIND_UP = floatArrayOf(-8f, -10f, -150f, -125f, -75f, 72f, 100f, -30f, 8f, 24f, -6f)
        private val SWIPE = floatArrayOf(       12f,  -12f,  172f,  164f,  44f,  60f,  30f,  -24f, -30f,  16f,  -8f)
        private val LUNGE = floatArrayOf(26f, -18f, 96f, 92f, 84f, 104f, 96f, -34f, -46f, -14f, -30f)
        private val MISS = floatArrayOf(        22f,   14f,   62f,   34f, 122f, -62f, -100f, -30f, -50f,  26f,   0f)
        private val KNOCKED = floatArrayOf(    -18f,  -24f, -112f, -100f, -128f, 112f, 122f, -36f, -24f,  36f,  26f)
        private val DAZED = floatArrayOf(        0f,   18f,  -58f,  -28f, -150f,  58f,  30f, -20f,  -4f,  20f,   6f)
        private val FIST = floatArrayOf(        -4f,  -14f,  -32f,  -22f, -42f, 150f, 176f,   -8f,  -2f,   8f,   2f)
        private val CATCH = floatArrayOf(10f, -6f, 105f, 100f, 60f, 70f, 40f, -22f, -28f, 12f, -6f)
        private val HOLD = floatArrayOf(        -6f,  -12f,   98f,  112f,  58f, 152f, 174f,  -16f,  -6f,  14f,   4f)

        private const val BRACE_FROM = 0.22f
        private const val BRACE_FULL = 0.12f
        private const val CROUCH_END = 0.05f
        private const val TAKEOFF_END = 0.22f

        /**
         * How far the middle of his body sinks below where the rules have it, [since] seconds before or
         * after his boots meet something: in the rules a bounce takes no time at all, so this is what
         * makes room for a squat and a push while his boots are on the mat.
         */
        fun dip(since: Float): Float = DIP * kotlin.math.exp(-(since / DIP_TIME) * (since / DIP_TIME))
        private const val DIP = 11f
        private const val DIP_TIME = 0.06f
        private const val KNOCK_END = 0.28f
        const val MISS_END = 0.6f

        // Spring rates (1/s) and damping (1 = no overshoot): the net and the arms follow through.
        private val STIFFNESS = floatArrayOf(30f, 20f, 24f, 20f, 15f, 24f, 20f, 34f, 34f, 34f, 34f)
        private val DAMPING = floatArrayOf(1f, 0.8f, 0.85f, 0.7f, 0.5f, 0.85f, 0.7f, 1f, 0.9f, 1f, 0.9f)
    }
}
