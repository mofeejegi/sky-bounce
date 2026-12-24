package app.skybounce.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
 * A wrist bends on from the forearm the way an elbow does. An ankle is 0 with the toes pointed, as the
 * boot is painted, and positive with the toes drawn up.
 *
 * Her arms beat once a bounce, like a slow pair of wings: low and out to the sides as she sinks into the
 * mat, sweeping up as she leaves it, opening on the way up, and coming down again to land. Elbows trail
 * her shoulders and hands trail her elbows, and all of them swing a little past where they are going.
 * While something is under her feet her legs are worked out the other way round: the feet are put on it,
 * and the hips and knees bend to fit ([plant]).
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
    /** Her sideways speed the way she faces, and how far behind a change of it her limbs are left (degrees). */
    var pace = 0f
    var drag = 0f

    fun reset() {
        dashT = 99f; boostT = 99f; perfectT = 99f; cheerT = 99f; hoopT = 99f; hangT = 99f
        tuck = 0f; panic = 0f; glide = 0f; netted = 0f; netKicks = 0; netKickT = 99f; pace = 0f; drag = 0f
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
    /** The angles as they were a frame ago. */
    private val before = FloatArray(JOINTS)
    private var started = false

    /** Which leg leads in the air, 1 = the near one: it changes with every landing. */
    private var lead = 1f
    private var leadTo = 1f
    /** For each leg: whether its foot is still on what she last landed on, and how far ahead of her it is. */
    private val stuck = BooleanArray(2)
    private val footX = FloatArray(2)

    /**
     * @param vy vertical speed (negative = rising)
     * @param landT seconds since the last landing
     * @param toMat seconds until she comes down on something (large when there is nothing under her)
     * @param calm true for the idle scene behind the menus: the plain jump only, none of the [cues], and smaller
     */
    fun update(dt: Float, vy: Float, landT: Float, toMat: Float, time: Float, calm: Boolean = false) {
        // 1. Flight pose from vertical speed: arms high as she leaves the mat, opening out to the sides at
        //    the top, and floating up again only in a long fall; one knee raised over the top.
        sample(AIR_SPEEDS, AIR_POSES, vy, air)
        target.copyFromArray(air)
        val stroke = if (calm) CALM_STROKE else 1f

        // 2. Coming down on something: the arms come down first and slowest, then the legs reach for it, and
        //    last her body bows over them as they give.
        if (toMat < LOWER_FROM) {
            blend(target, LAND, stroke * smooth(LOWER_FROM, 0.02f, toMat), ARMS)
            blend(target, LAND, smooth(REACH_FROM, REACH_FULL, toMat), LEGS)
            blend(target, LAND, smooth(BOW_FROM, 0f, toMat), TRUNK)
            val ahead = (cues.pace * 0.03f).coerceIn(-9f, 9f) * smooth(REACH_FROM, REACH_FULL, toMat)
            target[HIP_F] += ahead; target[HIP_B] += ahead
        }
        // 3. Just after a landing: legs straighten, her body comes up over them, and the arms sweep up last.
        if (landT < SWEEP_END) {
            blend(target, SPRING, 1f - smooth(PUSH_END, LEGS_END, landT), LEGS)
            blend(target, LAND, 1f - smooth(0f, RISE_END, landT), TRUNK)
            blend(target, LAND, stroke * (1f - smooth(0f, SWEEP_END, landT)), ARMS)
        }
        // the leg that leads changes while both are straight, so the change is never seen
        lead += (leadTo - lead) * min(1f, dt * 10f)
        for (k in 0 until 3) {
            val f = target[HIP_F + k]; val b = target[HIP_B + k]
            target[HIP_F + k] = b + (f - b) * lead
            target[HIP_B + k] = f + (b - f) * lead
        }

        if (!calm && !plain) actions(landT, time)

        // A little life: hands and feet never sit perfectly still, and they are left behind when she speeds up.
        target[ELBOW_F] += sin(time * 2.9f) * 3f
        target[ELBOW_B] += sin(time * 2.6f + 1.3f) * 3f
        target[WRIST_F] += sin(time * 3.4f + 0.7f) * 4f
        target[WRIST_B] += sin(time * 3.1f + 2.1f) * 4f
        target[KNEE_B] += sin(time * 2.7f + 0.6f) * 2f
        target[HEAD] += sin(time * 2.1f) * 1.5f
        val drag = cues.drag
        target[SHOULDER_F] += drag; target[SHOULDER_B] += drag
        target[HIP_F] += drag * 0.6f; target[HIP_B] += drag * 0.6f

        if (!started) { for (i in 0 until JOINTS) { angle[i] = target[i]; velocity[i] = 0f; before[i] = angle[i] }; started = true; return }
        before.copyFromArray(angle)

        // 4. Spring every joint toward its target. Implicit integration: stable at any frame time. The joints are
        //    taken from the body outward, and each is asked to trail the one before it.
        val h = min(dt, 0.05f)
        for (i in 0 until JOINTS) {
            val w = STIFFNESS[i]
            val goal = when (i) {
                SHOULDER_F, SHOULDER_B -> nearest(target[i], angle[i])
                ELBOW_F, ELBOW_B -> target[i] - (velocity[i - 1] * 0.05f).coerceIn(-34f, 34f)
                WRIST_F, WRIST_B -> target[i] - ((velocity[i - 2] + velocity[i - 1]) * 0.04f).coerceIn(-36f, 36f)
                else -> target[i]
            }
            velocity[i] = (velocity[i] + h * w * w * (goal - angle[i])) / (1f + 2f * DAMPING[i] * h * w + h * h * w * w)
            angle[i] += h * velocity[i]
        }
        // (a knee does not bend forward)
        for (i in KNEES) if (angle[i] < 0f) { angle[i] = 0f; if (velocity[i] < 0f) velocity[i] = 0f }
        // keep the free-spinning shoulders from drifting to huge values
        for (i in SHOULDERS) if (angle[i] > 720f || angle[i] < -720f) angle[i] -= 360f * floor(angle[i] / 360f)
    }

    fun reset() { started = false; cues.reset(); lead = 1f; leadTo = 1f; stuck.fill(false) }

    /** She has come down on something: both feet are on it until her legs are straight again. */
    fun landed() { leadTo = 1f - leadTo; stuck.fill(true) }

    /**
     * Half-way through a turn she is drawn from her other side, so the arm and the leg that were nearer are
     * now the farther ones. Each limb takes the other's place, and nothing on the screen moves.
     */
    fun swapSides() {
        for (j in floatArrays) for (k in 0 until 3) {
            val f = j[SHOULDER_F + k]; j[SHOULDER_F + k] = -j[SHOULDER_B + k]; j[SHOULDER_B + k] = -f
            val g = j[HIP_F + k]; j[HIP_F + k] = j[HIP_B + k]; j[HIP_B + k] = g
        }
        lead = 1f - lead; leadTo = 1f - leadTo
        val s = stuck[0]; stuck[0] = stuck[1]; stuck[1] = s
        val x = footX[0]; footX[0] = footX[1]; footX[1] = x
    }
    private val floatArrays = arrayOf(angle, velocity, before)

    /**
     * Puts her feet on what is under them. In the frame of her body (its middle at the origin, facing right)
     * the ground is the line y = [groundY] + [slope] * x. On the way down a foot that would be through it is
     * held on it, toes first and then flat, and the leg bends to fit; it begins to give a moment before the
     * foot is there, as a leg does, or it would fold in a single frame. After a landing ([pushing]) both feet
     * stay on it, sliding back by [slip], until the legs are nearly straight and she goes up on her toes and off.
     * [weight] (0..1) eases the hold in when something appears under her suddenly.
     */
    fun plant(dt: Float, groundY: Float, slope: Float, weight: Float, pushing: Boolean, slip: Float) {
        val lean = angle[TORSO]
        val tilt = atan(slope) * DEGREES
        for (leg in 0..1) {
            val hip = if (leg == 0) HIP_F else HIP_B
            val knee = hip + 1
            val ankle = hip + 2
            val hx = hipX(leg == 0, lean)
            val hy = hipY(leg == 0, lean)
            val thigh = angle[hip] - lean
            val shin = thigh - angle[knee]
            var ax = hx + RigShape.THIGH * sin(thigh * RADIANS) + RigShape.SHIN * sin(shin * RADIANS)
            var ay = hy + RigShape.THIGH * cos(thigh * RADIANS) + RigShape.SHIN * cos(shin * RADIANS)
            var foot = shin + angle[ankle] + tilt // from the ground up: 0 = toes pointing down at it, SOLE_FLAT = flat on it
            if (pushing) {
                if (!stuck[leg]) continue
                footX[leg] = (footX[leg] - slip).coerceIn(hx - 16f, hx + 16f)
                ax = footX[leg]
                val ground = groundY + slope * ax
                val dx = ax - hx
                val straight = sqrt(max(0f, LEG_STRAIGHT * LEG_STRAIGHT - dx * dx))
                val clear = soft(ground - (hy + straight), PUSH_SOFT)
                if (clear > TIPTOE) { stuck[leg] = false; continue }
                ay = ground - clear
                foot = roll(clear)
            } else {
                footX[leg] = ax
                val ground = groundY + slope * ax
                val clear = ground - ay
                if (clear > SOLE + 6f * TOUCH_SOFT) continue
                val to = clear + (soft(clear, TOUCH_SOFT) - clear) * weight
                ay = ground - to
                foot += (min(SOLE_FLAT, max(foot, roll(to))) - foot) * weight
            }
            // the hip and knee that put the ankle there, knee forward
            val dx = ax - hx
            val dy = ay - hy
            val d = hypot(dx, dy).coerceIn(4f, LEG - 0.05f)
            val bend = 180f - acos(((T2 + S2 - d * d) / (2f * RigShape.THIGH * RigShape.SHIN)).coerceIn(-1f, 1f)) * DEGREES
            val swing = (atan2(dx, dy) + acos(((T2 + d * d - S2) / (2f * RigShape.THIGH * d)).coerceIn(-1f, 1f))) * DEGREES
            val toHip = swing + lean - before[hip]
            val toKnee = bend - before[knee]
            val toAnkle = foot - tilt - (swing - bend) - before[ankle]
            // (whatever turns up under her, a leg folds no faster than this: the foot is a hair late instead)
            val part = min(1f, MAX_FOLD * max(dt, 0.001f) / max(1f, max(abs(toHip), max(abs(toKnee), abs(toAnkle)))))
            angle[hip] = before[hip] + toHip * part
            angle[knee] = before[knee] + toKnee * part
            angle[ankle] = before[ankle] + toAnkle * part
            // the springs carry on from here, at the speed the leg is really moving
            if (dt > 0f) for (i in hip..ankle) velocity[i] = ((angle[i] - before[i]) / dt).coerceIn(-MAX_KICK, MAX_KICK)
        }
    }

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

    private fun blend(into: FloatArray, pose: FloatArray, t: Float, joints: IntRange = ALL) {
        if (t <= 0f) return
        for (i in joints) into[i] += (shortest(into[i], pose[i], i) - into[i]) * t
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
        /** The far arm (F, in front of her) and the near arm (B, behind her). */
        const val SHOULDER_F = 2; const val ELBOW_F = 3; const val WRIST_F = 4
        const val SHOULDER_B = 5; const val ELBOW_B = 6; const val WRIST_B = 7
        /** The near leg (F) and the far leg (B). */
        const val HIP_F = 8; const val KNEE_F = 9; const val ANKLE_F = 10
        const val HIP_B = 11; const val KNEE_B = 12; const val ANKLE_B = 13
        const val JOINTS = 14

        private val ALL = 0 until JOINTS
        private val TRUNK = TORSO..HEAD
        private val ARMS = SHOULDER_F..WRIST_B
        private val LEGS = HIP_F..ANKLE_B
        private val KNEES = intArrayOf(KNEE_F, KNEE_B)
        private val SHOULDERS = intArrayOf(SHOULDER_F, SHOULDER_B)

        private const val RADIANS = (PI / 180.0).toFloat()
        private const val DEGREES = (180.0 / PI).toFloat()

        // Her boot, from the ankle, in world units: how far the toe is and the angle it is painted at (forward
        // of straight down), how far the foot turns up to stand flat, and how high the ankle is then and at the last touch of the toes.
        private const val FOOT = 7.64f
        const val TOE = 18.9f
        private const val SOLE_FLAT = 39.5f
        private const val SOLE = 4.05f
        private const val TIPTOE = 7.4f
        private const val LEG = RigShape.THIGH + RigShape.SHIN
        private const val LEG_STRAIGHT = LEG * 0.95f
        private const val T2 = RigShape.THIGH * RigShape.THIGH
        private const val S2 = RigShape.SHIN * RigShape.SHIN
        // How gradually a foot meets the ground and leaves it (world units), the fastest a leg may fold while its
        // foot is held, and the fastest it may still be going when that foot leaves (degrees a second).
        private const val TOUCH_SOFT = 3f
        private const val PUSH_SOFT = 2f
        private const val MAX_FOLD = 1500f
        private const val MAX_KICK = 1100f

        /** How high the ankle is kept when it would be [clear] above the ground: never below [SOLE], and eased into that over a few times [by]. */
        private fun soft(clear: Float, by: Float): Float = SOLE + by * ln(1f + exp(((clear - SOLE) / by).coerceIn(-30f, 30f)))

        /** How far the foot is turned up when its toes are on the ground and its ankle [clear] above it. */
        private fun roll(clear: Float): Float = (acos((clear / FOOT).coerceIn(-1f, 1f)) * DEGREES - TOE).coerceIn(0f, SOLE_FLAT)

        /** Where a hip is when she leans [lean] degrees (she leans about a point between the hips). */
        fun hipX(near: Boolean, lean: Float): Float = RigShape.PIVOT_X + ((if (near) RigShape.HIP_NEAR_X else RigShape.HIP_FAR_X) - RigShape.PIVOT_X) * cos(lean * RADIANS)
        fun hipY(near: Boolean, lean: Float): Float = RigShape.PIVOT_Y + ((if (near) RigShape.HIP_NEAR_X else RigShape.HIP_FAR_X) - RigShape.PIVOT_X) * sin(lean * RADIANS)

        private fun ease(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }
        private fun smooth(from: Float, to: Float, x: Float): Float = ease((x - from) / (to - from))

        //                                    torso  head    shF   elF   wrF    shB   elB   wrB   hipF   knF  anF   hipB   knB  anB
        private val LAUNCH = floatArrayOf(      -3f, -12f,  160f,  12f,   6f, -158f, -12f,  -6f,    3f,   3f,  0f,   -4f,   5f,  0f)
        private val RISE = floatArrayOf(        -2f, -11f,  146f,  14f,   4f, -144f, -14f,  -4f,    5f,   6f,  2f,   -4f,   7f,  1f)
        private val OPEN = floatArrayOf(         0f,  -7f,  124f,  15f,   0f, -122f, -15f,   0f,   14f,  20f,  6f,   -5f,  10f,  3f)
        private val FLOAT = floatArrayOf(        3f,  -2f,  107f,  14f,  -5f, -106f, -14f,   5f,   40f,  62f, 14f,   -7f,  16f,  5f)
        private val FALL_START = floatArrayOf(   4f,   5f,  112f,  12f,  -3f, -112f, -12f,   3f,   46f,  70f, 16f,   -6f,  18f,  7f)
        private val FALL = floatArrayOf(         5f,   9f,  142f,  16f,   6f, -140f, -16f,  -6f,   44f,  70f, 14f,   -2f,  16f,  8f)
        private val AIR_SPEEDS = floatArrayOf(-520f, -360f, -200f, 10f, 170f, 480f)
        private val AIR_POSES = arrayOf(LAUNCH, RISE, OPEN, FLOAT, FALL_START, FALL)

        // Landing: arms low and out, legs almost straight and a little apart (what is under them bends them), body
        // bowed over them. Leaving: legs straight, toes pointed.
        private val LAND = floatArrayOf(        17f,   0f,   40f,  26f,  10f,  -44f, -26f, -10f,   24f,  32f, 26f,   10f,  30f, 28f)
        private val SPRING = floatArrayOf(       2f, -10f,  100f,  12f,   0f, -100f, -12f,   0f,    3f,   2f,  0f,   -3f,   3f,  0f)

        // Actions                             torso  head    shF   elF   wrF    shB   elB   wrB   hipF   knF  anF   hipB   knB  anB
        private val DASH = floatArrayOf(        64f, -38f,  178f,   4f,   0f,  -28f, -10f, -14f,   -6f,   6f,  0f,  -24f,  26f,  0f)
        private val TUCK = floatArrayOf(        22f,  12f,   44f,  62f,  16f,  -36f, -70f, -16f,  104f, 128f, 16f,   92f, 122f, 12f)
        private val KICK = floatArrayOf(        -8f, -16f,  168f,   4f,   0f, -164f,  -4f,   0f,    8f,   2f,  0f,  -10f,   4f,  0f)
        private val STAR_JUMP = floatArrayOf(   -6f, -16f,  132f,   4f,   0f, -132f,  -4f,   0f,   40f,   8f,  2f,  -38f,  10f,  2f)
        private val CHEER = floatArrayOf(       -6f, -18f,  158f,  36f,   8f, -156f, -36f,  -8f,   34f,  64f, 12f,  -12f,  40f,  4f)
        private val SPEAR = floatArrayOf(       -2f, -20f,  178f,   2f,   0f, -176f,  -2f,   0f,    2f,   2f,  0f,   -4f,   4f,  0f)
        private val GLIDE = floatArrayOf(       10f, -12f,  102f,   6f,  -6f, -106f,  -6f,   6f,   12f,  20f,  4f,  -14f,  26f,  2f)
        private val TREAD = floatArrayOf(       10f,  14f,  118f,  16f,   4f, -122f, -16f,  -4f,   40f,  62f, 16f,    8f,  44f, 14f)
        private val HANG = floatArrayOf(         0f, -22f,  176f,   2f,   0f, -172f,  -2f,   0f,   10f,  16f,  4f,   -8f,  22f,  4f)
        // In the net: curled up, and the shapes she kicks herself into, one after another.
        private val NET_CURL = floatArrayOf(    16f,   8f,   70f,  70f,  20f,  -60f, -76f, -20f,   96f, 124f, 20f,   84f, 118f, 20f)
        private val NETTED = arrayOf(
            floatArrayOf(                        6f, -18f,  134f,  56f, -20f, -126f, -62f,  20f,   92f, 118f, 20f,   60f,  96f, 16f), // both hands shoving up at the neck of the bag
            floatArrayOf(                      -14f,  12f,   96f,   8f, -24f,  -70f, -60f, -10f,   72f,  14f, 34f,  104f, 126f, 16f), // a leg kicked out in front, an arm with it
            floatArrayOf(                       22f,  16f,   40f,  84f,  10f, -112f,  -8f,  24f,  104f, 124f, 16f,   18f,  20f, 34f), // the other leg driven down, an arm out behind
            floatArrayOf(                       -4f, -10f,  104f,  34f, -30f, -100f, -36f,  30f,   58f,  40f, 30f,   44f,  70f, 26f), // spread wide, pushing the sides out
        )

        private const val DASH_END = 0.55f
        private const val BOOST_TUCK = 0.12f
        private const val BOOST_END = 0.55f
        private const val STAR_END = 0.8f
        private const val CHEER_END = 1.1f
        private const val HOOP_END = 1.0f
        private const val HANG_END = 1.6f

        // Seconds before she lands at which her arms begin to come down, her legs to reach, and her body to bow.
        private const val LOWER_FROM = 0.34f
        private const val REACH_FROM = 0.26f
        private const val REACH_FULL = 0.12f
        private const val BOW_FROM = 0.1f
        // Seconds after it by which her legs have finished pushing and are free again, her body is up, and her arms have swept up.
        private const val PUSH_END = 0.12f
        private const val LEGS_END = 0.24f
        private const val RISE_END = 0.14f
        private const val SWEEP_END = 0.2f
        private const val TAKEOFF_END = 0.22f
        /** How much of the arms' stroke she makes behind the menus. */
        private const val CALM_STROKE = 0.6f

        // Spring rates (1/s) and damping (1 = no overshoot), from the body outward: her body and legs are firm, and
        // the ends of her arms swing on a little.
        //                                          torso  head   shF    elF   wrF   shB    elB   wrB   hipF knF  anF    hipB knB  anB
        private val STIFFNESS = floatArrayOf(        30f,  20f,   23f,   22f,  22f,  23f,   22f,  22f,  32f, 32f, 34f,   32f, 32f, 34f)
        private val DAMPING = floatArrayOf(           1f, 0.8f, 0.85f, 0.62f, 0.5f, 0.85f, 0.62f, 0.5f,  1f,  1f, 0.8f,   1f,  1f, 0.8f)
    }
}
