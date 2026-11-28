package app.skybounce.game

import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * A jointed character: the body is drawn from separate painted parts, and this class decides every
 * joint angle on every frame. Because the angles are continuous functions of her motion and are
 * spring-smoothed, the animation runs at the display's frame rate instead of stepping between
 * whole-body paintings.
 *
 * Angles are in degrees. The torso angle is her forward lean (0 = upright, positive = leaning the
 * way she faces). Limb angles are measured in torso space: 0 = hanging straight down, 90 = pointing
 * the way she faces, 180 = straight up, negative = behind her. An elbow or knee value is the bend at
 * that joint: the lower limb's angle is the upper limb's angle plus an elbow bend, or minus a knee bend.
 */
/**
 * What she is doing right now, beyond rising and falling: set by [Scene] every frame and read by
 * [Rig.update]. Timers are seconds since the thing happened (large = long ago); weights are 0..1.
 */
class RigCues {
    var dashT = 99f
    var boostT = 99f
    /** Since a perfect landing, and the combo it made (a star jump on the way up). */
    var perfectT = 99f
    /** Since something worth cheering: a gate, a new best, a keepsake, a finished mission. */
    var cheerT = 99f
    var hoopT = 99f
    /** Since a safety balloon caught her: she hangs from it for a moment. */
    var hangT = 99f
    /** How tightly she is tucked in a somersault. */
    var tuck = 0f
    /** Well below her highest landing with nothing underneath: arms out for balance, legs treading. */
    var panic = 0f
    /** Riding a thermal: arms out like wings. */
    var glide = 0f
    /** Caught in the Keeper's net: how far she is inside it (0..1), how many times she has kicked, and how long ago the last was. */
    var netted = 0f
    var netKicks = 0
    var netKickT = 99f

    fun reset() {
        dashT = 99f; boostT = 99f; perfectT = 99f; cheerT = 99f; hoopT = 99f; hangT = 99f
        tuck = 0f; panic = 0f; glide = 0f; netted = 0f; netKicks = 0; netKickT = 99f
    }
}

class Rig {
    /** What she is doing beyond flying and landing; [Scene] sets these before each [update]. */
    val cues = RigCues()
    /** Checks only: true leaves out every action, so the plain jump cycle can be measured on its own. */
    var plain = false
    private val pose = FloatArray(JOINTS)

    /** Current smoothed joint angles, indexed by the constants below. */
    val angle = FloatArray(JOINTS)
    private val velocity = FloatArray(JOINTS)
    private val target = FloatArray(JOINTS)
    private val air = FloatArray(JOINTS)
    private var started = false

    /**
     * @param vy vertical speed (negative = rising)
     * @param landT seconds since the last landing
     * @param gap distance from her feet to the mat directly below while falling (large when there is none)
     * @param idle 0..1 hop phase on the start screen, or a negative value during play
     * @param calm true for the idle scene behind the menus: the plain jump only, none of the [cues]
     */
    fun update(dt: Float, vy: Float, landT: Float, gap: Float, time: Float, idle: Float, calm: Boolean = false) {
        // 1. Flight pose from vertical speed: arms sweep from overhead to the sides on the way up, and float
        //    back up overhead as she falls, upright, with one knee raised.
        sample(AIR_SPEEDS, AIR_POSES, if (idle >= 0f) -220f + idle * 260f else vy, air)
        target.copyFromArray(air)

        if (idle < 0f) {
            // 2. Landing approach from distance to the mat: swing upright, reach down, then bend to meet it.
            if (gap < REACH_FROM) {
                blend(target, REACH, smooth(REACH_FROM, REACH_FULL, gap))
                if (gap < REACH_FULL) blend(target, TOUCHDOWN, smooth(REACH_FULL, 4f, gap))
            }
            // 3. Just after a landing: deep crouch, push off, then hand back to the flight pose.
            if (landT < TAKEOFF_END) {
                if (landT < CROUCH_END) {
                    target.copyFromArray(CROUCH)
                    blend(target, PUSH_OFF, ease(landT / CROUCH_END))
                } else {
                    val t = ease((landT - CROUCH_END) / (TAKEOFF_END - CROUCH_END))
                    for (i in 0 until JOINTS) target[i] = PUSH_OFF[i] + (shortest(PUSH_OFF[i], air[i], i) - PUSH_OFF[i]) * t
                }
            }
        }

        if (idle < 0f && !calm && !plain) actions(landT, time)

        // A little life: hands and feet never sit perfectly still.
        target[ELBOW_F] += sin(time * 5.3f) * 2.5f
        target[ELBOW_B] += sin(time * 4.7f + 1.3f) * 2.5f
        target[KNEE_B] += sin(time * 3.9f + 0.6f) * 2f
        target[HEAD] += sin(time * 2.1f) * 1.5f

        if (!started) { for (i in 0 until JOINTS) { angle[i] = target[i]; velocity[i] = 0f }; started = true; return }

        // 4. Spring every joint toward its target. Implicit integration: stable at any frame time.
        val h = min(dt, 0.05f)
        for (i in 0 until JOINTS) {
            val w = STIFFNESS[i]
            val goal = if (i == SHOULDER_F || i == SHOULDER_B) nearest(target[i], angle[i]) else target[i]
            val f = 1f + 2f * h * w
            val hww = h * w * w
            val det = 1f / (f + h * hww)
            val x = (f * angle[i] + h * velocity[i] + h * hww * goal) * det
            velocity[i] = (velocity[i] + hww * (goal - angle[i])) * det
            angle[i] = x
        }
        // keep the free-spinning shoulders from drifting to huge values
        for (i in intArrayOf(SHOULDER_F, SHOULDER_B)) if (angle[i] > 720f || angle[i] < -720f) angle[i] -= 360f * floor(angle[i] / 360f)
    }

    fun reset() { started = false; cues.reset() }

    /**
     * What she does on top of the basic jump. Each is one pose blended over the flight pose with a
     * weight that rises and falls slowly, and every joint is spring-smoothed afterwards, so nothing
     * cuts. They are tied to things that happen (a dash, a boost, a hoop), not to how she is moving
     * from moment to moment: the jump cycle itself is left exactly as it is. Later ones win.
     */
    private fun actions(landT: Float, time: Float) {
        val c = cues
        val airborne = landT > TAKEOFF_END

        // A thermal: she spreads her arms like wings and banks slowly from side to side.
        if (c.glide > 0f) {
            pose.copyFromArray(GLIDE)
            val bank = sin(time * 1.4f) * 9f
            pose[SHOULDER_F] += bank; pose[SHOULDER_B] += bank
            blend(target, pose, c.glide)
        }

        // The first perfect landings of a chain: a small star jump on the way up.
        if (c.perfectT < STAR_END && airborne) blend(target, STAR_JUMP, bell(c.perfectT, 0.2f, STAR_END, 0.2f, 0.3f) * 0.75f)

        // Something to cheer about: both arms thrown up for a moment.
        if (c.cheerT < CHEER_END && airborne) blend(target, CHEER, bell(c.cheerT, 0f, CHEER_END, 0.2f, 0.4f))

        // A hoop run: arms together overhead, body a straight spear, held from one hoop to the next.
        if (c.hoopT < HOOP_END) blend(target, SPEAR, bell(c.hoopT, -0.2f, HOOP_END, 0.2f, 0.45f))

        // A somersault: knees to her chest while she turns, opening out as it finishes.
        if (c.tuck > 0f && airborne) blend(target, TUCK, c.tuck)

        // Well below where she was, with nothing underneath: arms out for balance, legs treading the air.
        if (c.panic > 0f) {
            pose.copyFromArray(TREAD)
            val sway = sin(time * 4.2f)
            pose[SHOULDER_F] += sway * 9f; pose[SHOULDER_B] += sway * 9f
            pose[HIP_F] += sway * 12f; pose[HIP_B] -= sway * 12f
            blend(target, pose, c.panic)
        }

        // A second wind: she tucks, then kicks straight and throws her arms up.
        if (c.boostT < BOOST_END) {
            if (c.boostT < BOOST_TUCK) blend(target, TUCK, ease(c.boostT / BOOST_TUCK) * 0.8f)
            else {
                pose.copyFromArray(TUCK)
                blend(pose, KICK, ease((c.boostT - BOOST_TUCK) / 0.14f))
                blend(target, pose, 0.8f * (1f - ease((c.boostT - 0.3f) / (BOOST_END - 0.3f))))
            }
        }

        // Hanging from a safety balloon: arms straight up the strings, legs swinging underneath.
        if (c.hangT < HANG_END) {
            pose.copyFromArray(HANG)
            val swing = sin(c.hangT * 4.5f) * 12f * (1f - c.hangT / HANG_END)
            pose[HIP_F] += swing; pose[HIP_B] += swing
            blend(target, pose, bell(c.hangT, 0f, HANG_END, 0.15f, 0.6f))
        }

        // An air dash: a flat dive, one arm leading, legs straight out behind.
        if (c.dashT < DASH_END) blend(target, DASH, bell(c.dashT, 0f, DASH_END, 0.08f, 0.26f))

        // Bundled up in the Keeper's net: curled small, and with every kick she throws herself into a
        // different shape against the cords, a limb shoved out as far as it will go and then pulled back.
        if (c.netted > 0f) {
            pose.copyFromArray(NETTED[c.netKicks % NETTED.size])
            blend(pose, NET_CURL, ease((c.netKickT - 0.1f) / 0.22f) * 0.55f)
            val shiver = sin(time * 31f) * 4f
            pose[ELBOW_F] += shiver; pose[ELBOW_B] -= shiver; pose[KNEE_F] += sin(time * 27f) * 5f
            blend(target, pose, c.netted)
        }
    }

    /** 0 → 1 over [rise] seconds after [from], held, then back to 0 over the last [fall] seconds before [to]. */
    private fun bell(t: Float, from: Float, to: Float, rise: Float, fall: Float): Float =
        if (t <= from || t >= to) 0f else min(ease((t - from) / rise), ease((to - t) / fall))

    private fun FloatArray.copyFromArray(src: FloatArray) { for (i in indices) this[i] = src[i] }

    private fun blend(into: FloatArray, pose: FloatArray, t: Float) {
        if (t <= 0f) return
        for (i in 0 until JOINTS) into[i] += (shortest(into[i], pose[i], i) - into[i]) * t
    }

    /** For shoulders, the equivalent of [to] nearest to [from], so arms swing the short way round. */
    private fun shortest(from: Float, to: Float, joint: Int): Float =
        if (joint == SHOULDER_F || joint == SHOULDER_B) nearest(to, from) else to

    private fun nearest(value: Float, reference: Float): Float = value + 360f * floor((reference - value) / 360f + 0.5f)

    /** Piecewise-linear interpolation of key poses over [x]. */
    private fun sample(xs: FloatArray, poses: Array<FloatArray>, x: Float, out: FloatArray) {
        if (x <= xs[0]) { out.copyFromArray(poses[0]); return }
        val last = xs.size - 1
        if (x >= xs[last]) { out.copyFromArray(poses[last]); return }
        var k = 0
        while (x > xs[k + 1]) k++
        val t = ease((x - xs[k]) / (xs[k + 1] - xs[k]))
        for (i in 0 until JOINTS) out[i] = poses[k][i] + (shortest(poses[k][i], poses[k + 1][i], i) - poses[k][i]) * t
    }

    companion object {
        const val TORSO = 0; const val HEAD = 1
        const val SHOULDER_F = 2; const val ELBOW_F = 3; const val SHOULDER_B = 4; const val ELBOW_B = 5
        const val HIP_F = 6; const val KNEE_F = 7; const val HIP_B = 8; const val KNEE_B = 9
        const val JOINTS = 10

        private fun ease(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }
        private fun smooth(from: Float, to: Float, x: Float): Float = ease((x - from) / (to - from))

        //                                   torso  head   shF   elF    shB   elB   hipF  knF   hipB  knB
        private val LAUNCH = floatArrayOf(   -4f,  -14f, 172f,   6f, -168f,  -6f,   4f,   4f,  -3f,   6f)
        private val V_ARMS = floatArrayOf(   -2f,  -12f, 140f,   6f, -138f,  -6f,   3f,   4f,  -3f,   6f)
        private val ARMS_OUT = floatArrayOf(  0f,   -8f, 100f,   6f, -100f,  -6f,   4f,   6f,  -4f,   8f)
        private val FLOAT = floatArrayOf(     4f,   -2f,  92f,   8f,  -94f,  -8f,  44f,  72f,  -6f,  14f)
        // Falling: she stays upright, her arms float up overhead and one knee stays raised.
        private val FALL_START = floatArrayOf(4f,   6f, 136f,  10f, -138f, -10f,  50f,  78f,  -4f,  14f)
        private val FALL = floatArrayOf(      5f,   10f, 158f,  12f, -160f, -12f,  56f,  84f,  -2f,  12f)
        private val AIR_SPEEDS = floatArrayOf(-520f, -360f, -200f, 10f, 110f, 250f)
        private val AIR_POSES = arrayOf(LAUNCH, V_ARMS, ARMS_OUT, FLOAT, FALL_START, FALL)

        // Reaching for the mat: hands still high, the raised knee coming down, the other leg straight.
        private val REACH = floatArrayOf(      3f,   14f, 134f,   8f, -136f,  -8f,  26f,  34f,  -6f,   8f)
        private val TOUCHDOWN = floatArrayOf(  9f,    4f,  96f,  10f, -100f, -10f,  44f,  72f,  32f,  66f)
        private val CROUCH = floatArrayOf(    24f,   -8f,  74f,  10f,  -80f, -10f,  74f, 118f,  58f, 108f)
        private val PUSH_OFF = floatArrayOf(  14f,  -10f, 100f,  12f,   84f,  12f,  46f,  78f,  36f,  70f)

        // Actions                               torso  head   shF   elF    shB   elB   hipF  knF   hipB  knB
        private val DASH = floatArrayOf(       64f,  -38f, 178f,   4f,  -28f, -10f,  -6f,   6f, -24f,  26f)
        private val TUCK = floatArrayOf(       22f,   12f,  44f,  62f,  -36f, -70f, 104f, 128f,  92f, 122f)
        private val KICK = floatArrayOf(       -8f,  -16f, 168f,   4f, -164f,  -4f,   8f,   2f, -10f,   4f)
        private val STAR_JUMP = floatArrayOf(  -6f,  -16f, 132f,   4f, -132f,  -4f,  40f,   8f, -38f,  10f)
        private val CHEER = floatArrayOf(      -6f,  -18f, 158f,  36f, -156f, -36f,  34f,  64f, -12f,  40f)
        private val SPEAR = floatArrayOf(      -2f,  -20f, 178f,   2f, -176f,  -2f,   2f,   2f,  -4f,   4f)
        private val GLIDE = floatArrayOf(      10f,  -12f, 102f,   4f, -106f,  -4f,  12f,  20f, -14f,  26f)
        private val TREAD = floatArrayOf(      10f,   14f, 118f,  16f, -122f, -16f,  40f,  62f,   8f,  44f)
        private val HANG = floatArrayOf(        0f,  -22f, 176f,   2f, -172f,  -2f,  10f,  16f,  -8f,  22f)
        // In the net: curled up, and the shapes she kicks herself into, one after another.
        private val NET_CURL = floatArrayOf(   16f,    8f,  70f,  70f,  -60f, -76f,  96f, 124f,  84f, 118f)
        private val NETTED = arrayOf(
            floatArrayOf(                       6f,  -18f, 134f,  56f, -126f, -62f,  92f, 118f,  60f,  96f), // both hands shoving up at the neck of the bag
            floatArrayOf(                     -14f,   12f,  96f,   8f,  -70f, -60f,  72f,  14f, 104f, 126f), // a leg kicked out in front, an arm with it
            floatArrayOf(                      22f,   16f,  40f,  84f, -112f,  -8f, 104f, 124f,  18f,  20f), // the other leg driven down, an arm out behind
            floatArrayOf(                      -4f,  -10f, 104f,  34f, -100f, -36f,  58f,  40f,  44f,  70f), // spread wide, pushing the sides out
        )

        private const val DASH_END = 0.55f
        private const val BOOST_TUCK = 0.12f
        private const val BOOST_END = 0.55f
        private const val STAR_END = 0.8f
        private const val CHEER_END = 1.1f
        private const val HOOP_END = 1.0f
        private const val HANG_END = 1.6f

        private const val REACH_FROM = 84f
        private const val REACH_FULL = 30f
        private const val CROUCH_END = 0.07f
        private const val TAKEOFF_END = 0.22f

        // Spring rates (1/s): trunk and legs are firm, arms and head follow through a little.
        private val STIFFNESS = floatArrayOf(34f, 22f, 26f, 22f, 26f, 22f, 36f, 36f, 36f, 36f)
    }
}
