package app.skybounce.core

import kotlin.math.sin

/**
 * Cushion: the cloud floor inside a set piece. As wide as the sky, level, and never moves.
 * The last three appear higher up (see the tiers in [Config]). Crumble: gives one bounce, then falls
 * away. Blink: there and gone on a steady rhythm. Bumper: about half as wide, and a landing on its
 * middle launches much higher.
 */
enum class BedType { Normal, Power, Drift, Rotate, Cushion, Crumble, Blink, Bumper }

enum class PickupKind { Spring, Dash, Bubble, Balloon }

enum class RunStatus { Ready, Playing, Paused, Over }

/**
 * A stretch without trampolines. Thermal: rising air carries her. Balloons: bounce off their tops.
 * Hoops: fly through each hoop to be flung on to the next. Slings: swing round each small body, wind
 * up by holding and let go to fly to the next. Meteors: rocks with a trampoline on top fall past; climb
 * them before they carry her down. Gale: bounce off sails adrift on the wind (see [GaleRules]).
 */
enum class SetPiece { Thermal, Balloons, Hoops, Slings, Meteors, Gale }

/**
 * A set piece of [levels] levels starting [offset] levels into every zone. It is of [kind] in the
 * run's first zone and every second one after it, and of [odd] in the zones between, where it starts
 * [oddOffset] levels in and is [oddLevels] long (the same, unless given).
 */
class PieceSpec(val offset: Int, val levels: Int, val kind: SetPiece, val odd: SetPiece = kind, val oddOffset: Int = offset, val oddLevels: Int = levels) {
    fun offsetIn(slot: Int): Int = if (slot % 2 == 1) oddOffset else offset
    fun levelsIn(slot: Int): Int = if (slot % 2 == 1) oddLevels else levels
}

/** A balloon in a balloon field: bounces her up and away when she comes down on it, once: it pops. */
class Balloon(val x: Double, val y: Double, val level: Int) {
    var popped = false
}

/** A hoop in a hoop run. [cool] counts down after she flies through it; it works again at zero. */
class Hoop(val x: Double, val y: Double, val level: Int) {
    var cool = 0.0
}

/**
 * A small body in a slingshot run. Flying within reach of it she is caught and swings round it; see
 * [Run.orbitSling]. [cool] counts down after she lets go; it catches again at zero.
 */
class Sling(val x: Double, val y: Double, val level: Int) {
    var cool = 0.0
}

/**
 * The seesaw of the seesaw puzzle on the cloud at [level]: its pivot is at [x] and the rock's end is on
 * the side [rockSide] (-1 left, 1 right). [gap] is how many levels above the cloud the next trampoline
 * is, and [flight] how many seconds the rock stays in the air when it is thrown. Heights are measured
 * up from the cloud.
 */
class Seesaw(val level: Int, val x: Double, val rockSide: Int, val gap: Int, val flight: Double, rockRest: Double) {
    /** The plank's tilt: 1 with the rock's end down, -1 with her end down. [prevA] is a step ago. */
    var a = 1.0
    var prevA = 1.0
    /** The end she is riding down (1: the rock's, -1: hers), or 0. */
    var ride = 0
    /** The rock: in the air or not, the height of its underside, its speed upward, and whether it is riding its end down. */
    var rockFly = false
    var rockH = rockRest
    var rockV = 0.0
    var rockRide = false
    /** World times, for the presentation (negative: never): the rock last thrown up, the rock last down, and her last throw with how good it was (0 to 1). */
    var tossedAt = -99.0
    var landedAt = -99.0
    var thrownAt = -99.0
    var quality = 0.0
}

/**
 * A rising trampoline of the launcher puzzle on the cloud at [level], and the spring launcher beside
 * it. [x] is its middle and [padX] the launcher's; it is [w] wide. [k] is its place in the row
 * (0 at the end the row starts from, 2 at the end nearer the trampoline above), [gap] how many levels
 * above the cloud that trampoline is, [top] how far above the cloud its mat is when fully up and
 * [sink] how fast it comes down again. [t] is the seconds since it was launched (negative while it
 * rests on the cloud); [h] is how far above the cloud its mat is now, and [prevH] a step ago.
 */
class Lift(val level: Int, val k: Int, val gap: Int, val x: Double, val padX: Double, val w: Double, val top: Double, val sink: Double, rest: Double) {
    var t = -1.0
    var h = rest
    var prevH = rest
    /** World time of the last bounce on its launcher, for the presentation (negative: never). */
    var pressedAt = -99.0
}

/**
 * A falling rock with a trampoline on its flat top, [w] wide. It falls at [speed] from [top] through
 * [span] world units and then starts again at the top, so where it is depends only on the time:
 * a meteor shower is an endless stream. It falls on a slant, [slope] units sideways for each unit
 * down, and rebounds off the side walls: it travels to and fro across a band [range] wide that starts
 * at [lo]. [floor] is the cushion at the shower's foot, whose cloud it sinks into at the end of its
 * fall, and [level] the cushion at its top.
 */
class Meteor(
    val x0: Double, val top: Double, val span: Double, val offset: Double, val speed: Double, val w: Double, val level: Int,
    val slope: Double, val lo: Double, val range: Double, val floor: Double,
    /** How far the wind pushes it to and fro: with the breeze, with the gusts, and the breeze's rate (the same wind she feels). */
    val windA: Double = 0.0, val windB: Double = 0.0, val windRate: Double = 0.0,
) {
    /** The height of its mat at world time [t]. */
    fun y(t: Double): Double = top + (offset + speed * t) % span
    /** Where its middle is across the sky at world time [t]. */
    fun x(t: Double): Double = fold(t).let { lo + (if (it <= range) it else 2 * range - it) }
    /** The way it is travelling at world time [t]: 1 to the right, -1 to the left. */
    fun heading(t: Double): Int = (if (fold(t) <= range) 1 else -1) * (if (slope < 0) -1 else 1)

    private fun fold(t: Double): Double {
        // the wind pushes every rock of a shower the same way at once
        val sway = windA * sin(t * windRate) + windB * sin(t * windRate * 2.9 + 1.7)
        val v = (x0 + slope * ((offset + speed * t) % span) + sway) % (2 * range)
        return if (v < 0) v + 2 * range else v
    }
}

class Player(var x: Double, var y: Double, var vx: Double, var vy: Double)

/** One floating trampoline. `x`/`a` are the current pose; `prevX`/`prevA` the pose one step earlier. */
class Bed(
    val i: Int,
    var x: Double,
    var base: Double,
    val y: Double,
    val w: Double,
    var a: Double,
    val baseA: Double,
    var phase: Double,
    val type: BedType,
    var pickup: PickupKind?,
) {
    var prevX: Double = x
    var prevA: Double = a
    /** Index into Config.worlds of the world this bed belongs to. */
    var world: Int = 0
    /** Ice worlds: sideways speed of a mat that was pushed by a landing. */
    var slideV: Double = 0.0
    /**
     * Inside a set piece there is no trampoline at this level. The bed is still generated, so the
     * layout above it is unchanged, but it is not drawn and cannot be landed on.
     */
    var ghost: Boolean = false
    /** How much further this mat drifts or tilts than the base amounts: grows with the tier it is in. */
    var move: Double = 1.0
    /** A crumbling mat: the world time at which it broke (negative while it is whole). Broken, it cannot be landed on. */
    var brokenAt: Double = -1.0
    val broken: Boolean get() = brokenAt >= 0.0

    fun copy(): Bed = Bed(i, x, base, y, w, a, baseA, phase, type, pickup).also {
        it.prevX = prevX; it.prevA = prevA; it.world = world; it.slideV = slideV; it.ghost = ghost
        it.move = move; it.brokenAt = brokenAt
    }
}

/**
 * Something to collect in the sky. A star adds [value] to the run's star count; a keepsake
 * ([keepsake] = its zone id, otherwise -1) goes into the journal.
 */
class SkyStar(val x: Double, val y: Double, val value: Int, val level: Int, val keepsake: Int = -1) {
    var taken = false
}

/**
 * A world's rules, as multipliers on the base (Earth, v0.2) physics.
 * [gravity] scales gravity; [launch] scales every upward launch (bounces, boost, dash lift, balloon);
 * [wind] and [gust] add an always-on crosswind; [grip] replaces the tangent retention of a bounce
 * (negative = unchanged); [slide] is the share of landing speed that pushes the mat sideways;
 * [driftEvery] replaces how often a bed drifts (0 = unchanged) and [driftAmp] scales how far.
 */
class WorldSpec(
    val key: String, val name: String, val zones: List<String>,
    val gravity: Double = 1.0, val launch: Double = 1.0,
    val wind: Double = 0.0, val gust: Double = 0.0,
    val grip: Double = -1.0, val slide: Double = 0.0,
    val driftEvery: Int = 0, val driftAmp: Double = 1.0,
)

/**
 * The journey outward from Earth: a run that climbs past a world's last zone flies on to the next one
 * in this list, and after the last comes round to Earth again.
 *
 * Gravity is not to scale (the real Moon's is a sixth of Earth's, Jupiter's two and a half times):
 * the order is true and the range is kept playable. Each [WorldSpec.launch] is set so that a plain
 * bounce still reaches about as high as on Earth (height goes with launch squared over gravity), so
 * the next trampoline is always in reach and gravity changes the tempo instead: light worlds are slow
 * and floaty, a heavy one is quick. Space alone keeps Earth's launch: there she bounces higher, by the
 * owner's choice. Measured with the test pilot before choosing (README, "Worlds").
 */
object Worlds {
    val earth = WorldSpec(
        "earth", "EARTH",
        listOf("THE LOWLANDS", "THE UPPER CANOPY", "DRIFT GARDENS", "THE WILD BLUE"),
    )
    /** The way from Earth to the Moon. Weaker gravity under the same springs, so every bounce carries about 18% higher, the one world where it is not evened out. */
    val space = WorldSpec("space", "SPACE", listOf("AURORA VEIL", "LOW ORBIT", "MOONWARD", "THE STARLIT DEEP"), gravity = 0.85)
    /** Low gravity and no air: long, floaty bounces that carry a little higher. */
    val moon = WorldSpec("moon", "THE MOON", listOf("SEA OF QUIET", "CRATER RIM", "THE FAR SIDE"), gravity = 0.73, launch = 0.92)
    /** Lighter than Earth, with thin air that is mostly still and then gusts: a quick, changeable crosswind. */
    val mars = WorldSpec("mars", "MARS", listOf("THE RED PLAINS", "OLYMPUS RISE", "BLUE SUNSET"), gravity = 0.85, launch = 0.96, wind = 12.0, gust = 46.0)
    /** Heavy: quick, snappy bounces. A strong gusting crosswind from the first bounce, and every second mat drifts further. */
    val jupiter = WorldSpec(
        "jupiter", "JUPITER", listOf("AMBER CLOUDTOPS", "THE GREAT RED SPOT", "LIGHTNING REACH"),
        gravity = 1.4, launch = 1.19, wind = 70.0, gust = 34.0, driftEvery = 2, driftAmp = 1.35,
    )
    /** Jupiter's ice moon. Low gravity on ice: bounces keep nearly all their sideways speed, and mats slide when you land on them. */
    val europa = WorldSpec("europa", "EUROPA", listOf("GLACIER SHELF", "CRYSTAL SPIRES", "POLAR CROWN"), gravity = 0.7, launch = 0.9, grip = 0.95, slide = 0.8)
    val all = listOf(earth, space, moon, mars, jupiter, europa)
}

/** Normalized input for one simulation step. Steer is -1..1; pointerX is a world-x drag target. */
data class StepInput(
    val steer: Double = 0.0,
    val pointerX: Double? = null,
    val rescue: Boolean = false,
    val dash: Boolean = false,
    /** -1 or 1 forces the dash direction; 0 uses steer, then current velocity. */
    val dashDir: Int = 0,
    /** A finger (or the key) is down: in a slingshot this winds her up, and letting go flings her. */
    val hold: Boolean = false,
)

/** Gameplay events. Presentation (effects, audio, HUD, persistence) consumes these. */
sealed interface GameEvent {
    data object Started : GameEvent
    data object Paused : GameEvent
    data object Resumed : GameEvent
    data object SlowEnded : GameEvent
    data class Landed(
        val bed: Int, val bedType: BedType, val x: Double, val y: Double, val along: Double,
        val perfect: Boolean, val combo: Int, val charged: Boolean, val speed: Double, val impact: Double, val newHigh: Boolean,
        /** Bonus stars paid for a perfect landing (the combo count, capped). */
        val stars: Int = 0,
    ) : GameEvent
    data class Pickup(val kind: PickupKind, val converted: Boolean, val x: Double, val y: Double, val bed: Int?) : GameEvent
    data class Rescue(val x: Double, val y: Double) : GameEvent
    data class Dash(val dir: Int, val x: Double, val y: Double) : GameEvent
    data class BalloonSaved(val x: Double, val y: Double, val target: Int?) : GameEvent
    data class Wall(val side: Int, val speed: Double, val x: Double, val y: Double) : GameEvent
    /** Landed past a zone gate. [zone] is the global zone id, [newWorld] true when it is another world's first zone. */
    data class Zone(val name: String, val level: Int, val zone: Int = 0, val world: Int = 0, val newWorld: Boolean = false, val stars: Int = 0) : GameEvent
    data class Star(val x: Double, val y: Double, val value: Int, val total: Int) : GameEvent
    data class Keepsake(val zone: Int, val x: Double, val y: Double) : GameEvent
    data class BestPassed(val meters: Int, val stars: Int) : GameEvent
    /** She has just flown into a set piece for the first time. */
    data class SetPieceEntered(val kind: SetPiece, val level: Int) : GameEvent
    /** Bounced off a balloon. */
    data class Bumped(val x: Double, val y: Double, val level: Int) : GameEvent
    /** Flew through a hoop at ([x], [y]). */
    data class Hooped(val x: Double, val y: Double, val level: Int) : GameEvent
    /** Caught by a slingshot body at ([x], [y]). */
    data class Caught(val x: Double, val y: Double, val level: Int) : GameEvent
    /** Let go of a slingshot from ([x], [y]), wound up by [wind] (0..1). [slipped]: her grip gave out. */
    data class Slung(val x: Double, val y: Double, val level: Int, val wind: Double, val slipped: Boolean) : GameEvent
    /**
     * Bounced off a gale's sail at ([x], [y]), which tore. [full]: the gust had filled it, and it threw her three rows
     * up; [ride] is how many full ones that makes in a row.
     */
    data class SailBounce(val x: Double, val y: Double, val level: Int, val full: Boolean, val ride: Int, val speed: Double) : GameEvent
    /** Bounced on a meteor's trampoline at ([x], [y]). */
    data class RockBounce(val x: Double, val y: Double, val level: Int, val speed: Double) : GameEvent
    /** The fiend has come after her: she is on [level], and the chase ends at the cloud on [last]. */
    data class ChaseStarted(val level: Int, val last: Int) : GameEvent
    /** He reached her at ([x], [y]). [saved]: he burst a safety balloon and she got away; otherwise the run ends. */
    data class ChaseCaught(val x: Double, val y: Double, val saved: Boolean) : GameEvent
    /**
     * He has left ([x], [y], where his feet were) on level [from] for level [to]. [kind] is what he
     * bounced off: 0 a trampoline or a cloud, 1 the top of a balloon, 2 thin air. [jet]: on his jetpack.
     */
    data class ChaseBound(val x: Double, val y: Double, val from: Int, val to: Int, val kind: Int, val jet: Boolean) : GameEvent
    /** He came down on the balloon at ([x], [y]) on [level], and it burst under him. */
    data class ChasePopped(val x: Double, val y: Double, val level: Int) : GameEvent
    /** She reached the cloud on [level] and he gave up, at ([x], [y]). Pays [stars]. */
    data class ChaseEnded(val level: Int, val x: Double, val y: Double, val stars: Int) : GameEvent
    /**
     * She came down on the spring launcher at ([x], [y]) on the cloud at [level]. [launched]: it threw its
     * trampoline (place [k]) up; false when that trampoline was already in the air.
     */
    data class LiftPad(val x: Double, val y: Double, val level: Int, val k: Int, val launched: Boolean) : GameEvent
    /** Bounced on a rising trampoline (place [k]) at ([x], [y]), which counts as [level]. [stars]: the bonus for a perfect landing. */
    data class LiftBounce(
        val x: Double, val y: Double, val level: Int, val k: Int, val along: Double,
        val perfect: Boolean, val combo: Int, val charged: Boolean, val speed: Double, val stars: Int = 0,
    ) : GameEvent
    /**
     * She sprang off the seesaw's plank at ([x], [y]) on the cloud at [level], [along] from its pivot.
     * [rode]: she rode a raised end down first; [tossed]: and that threw the rock up.
     */
    data class SeesawBounce(val x: Double, val y: Double, val level: Int, val along: Double, val rode: Boolean, val tossed: Boolean, val speed: Double) : GameEvent
    /** The rock came down on its end at ([x], [y]). [swung]: the end was up and it rode it down, swinging hers up. */
    data class SeesawRock(val x: Double, val y: Double, val level: Int, val swung: Boolean) : GameEvent
    /** The rising plank met her feet at ([x], [y]) and threw her. [quality] 1 is a clean double bounce; less is a later, weaker throw. */
    data class SeesawThrown(val x: Double, val y: Double, val level: Int, val quality: Double, val speed: Double) : GameEvent
    /** The rock came down on her at ([x], [y]). The run ends. */
    data class SeesawCrushed(val x: Double, val y: Double, val level: Int) : GameEvent
    /** A hailstorm is coming: she is on [level], and it falls from the cloud at [top]. */
    data class HailWarned(val level: Int, val top: Int) : GameEvent
    /** A hailstone broke at ([x], [y]), on [on], [away] from her. */
    data class HailBroken(val x: Double, val y: Double, val on: HailBreak, val away: Double) : GameEvent
    /** A hailstone at ([x], [y]) hit her and stunned her (see [HailRules]). */
    data class HailHit(val x: Double, val y: Double) : GameEvent
    /** She is no longer stunned by a hailstone, at ([x], [y]): the boost and the dash have thawed. */
    data class HailThawed(val x: Double, val y: Double) : GameEvent
    /** She has come up through the storm's cloud, at level [top]. */
    data class HailPassed(val top: Int) : GameEvent
    data class RunEnded(val score: Int, val bounces: Int, val pickups: Int, val topLevel: Int, val stars: Int = 0) : GameEvent
}
