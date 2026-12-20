package app.skybounce.game

import androidx.compose.ui.graphics.Color
import app.skybounce.core.BedType
import app.skybounce.core.GameEvent
import app.skybounce.core.PickupKind
import app.skybounce.core.Run
import app.skybounce.core.RunStatus
import app.skybounce.core.SetPiece
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ParticleKind { Dust, Spark, Star, Confetti, Ring }

class Particle(
    val kind: ParticleKind, var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val decay: Float, var r: Float, val color: Color,
    var rot: Float = 0f, val spin: Float = 0f,
    val angle: Float = 0f, val flat: Float = 1f, val maxR: Float = 0f, val width: Float = 3f,
)

class Popup(val x: Float, var y: Float, val text: String, val color: Color, var life: Float)
class Ghost(val x: Float, val y: Float, val pose: Pose, val face: Int, var life: Float)
class TrailPoint(val x: Float, val y: Float)
class BedWobble(val amp: Float, var t: Float, val along: Float)

/**
 * The drawn frames of the character, each with the position of the back of her neck (world units
 * from the body centre, facing right) where the simulated scarf attaches.
 *
 * The first 27 are the jump cycle in the order they play from one landing to the next. [Rise] is
 * only used for the idle hop, and the last four are the turn-around (three-quarter and front views).
 */
enum class Pose(val neckX: Float, val neckY: Float) {
    // squash and take-off (timed after a landing)
    Sink(7.5f, -11.3f), Land(3.8f, -8.3f), Coil(7f, -14.7f), PushOff(2.3f, -14.3f), Drive(2.6f, -16.6f), Extend(0f, -15.6f),
    // rising (by vertical speed): arms sweep from overhead down to the sides
    Launch(0.8f, -17.3f), WideV(-2.3f, -17f), Sweep(-0.4f, -16.5f), Lower(-2.6f, -17f), Settle(-0.4f, -15.6f), Ease(0.4f, -15.6f),
    // over the top and into the fall: she tips forward into a dive
    Float(1f, -17.3f), Weightless(-0.7f, -14.9f), Lean(4.5f, -15.8f), Tip(7.5f, -11.3f), Tilt(10.5f, -11.3f), Drop(7.5f, -8.3f),
    Dive(10.5f, -11.3f), Fall(9f, -8.3f),
    // landing approach (by distance to the mat): she swings upright and reaches down
    Recover(5.6f, -12.8f), Straighten(6f, -14.3f), Pullout(6.8f, -12f), Upright(2.3f, -16.8f), Reach(0.8f, -10.5f),
    Brace(0.8f, -14.3f), Touchdown(3.8f, -14.3f),
    Rise(0f, -16.5f),
    TurnQuarterRise(-0.4f, -16.5f), TurnFrontRise(0f, -16.5f), TurnQuarterFall(5.3f, -12f), TurnFrontFall(0f, -13.5f),
}

/** The painting for a body in the air moving at [vy] (up is negative): arms overhead on the way up, tipping into a dive on the way down. */
fun airPose(vy: Float): Pose = when {
    vy < -380 -> Pose.Launch
    vy < -320 -> Pose.WideV
    vy < -265 -> Pose.Sweep
    vy < -210 -> Pose.Lower
    vy < -155 -> Pose.Settle
    vy < -95 -> Pose.Ease
    vy < 20 -> Pose.Float
    vy < 80 -> Pose.Weightless
    vy < 135 -> Pose.Lean
    vy < 190 -> Pose.Tip
    vy < 245 -> Pose.Tilt
    vy < 300 -> Pose.Drop
    vy < 360 -> Pose.Dive
    else -> Pose.Fall
}

/** The squash and take-off paintings, in the order they play in the first [TAKE_OFF] seconds after a landing. */
private val TAKE_OFF_POSES = listOf(Pose.Sink, Pose.Land, Pose.Coil, Pose.PushOff, Pose.Drive, Pose.Extend)
const val TAKE_OFF = 0.15f
fun takeOffPose(sinceLanding: Float): Pose = TAKE_OFF_POSES[(sinceLanding / TAKE_OFF * TAKE_OFF_POSES.size).toInt().coerceIn(0, TAKE_OFF_POSES.size - 1)]

/**
 * Her face. Calm is her everyday head; the others are painted reaction faces that fade in for a
 * moment when something happens and fade back out.
 */
enum class Expression { Calm, Joy, Worried, Determined }

/**
 * What the fiend of the chase is doing, as drawn. Away: nowhere to be seen. Chase: bounding after her
 * (where he is comes from the rules: Run.chaseX and chaseY). Caught: his net is over her and the run is
 * over. Beaten: she reached the cloud; he shakes his fist and sinks away.
 */
enum class FiendMode { Away, Chase, Caught, Beaten }

/**
 * Presentation state: camera, effects and character animation. Consumes simulation events and never
 * mutates the run. Uses its own RNG so visuals cannot disturb the seeded layout.
 */
class Scene {
    private var seed = 97L
    fun rand(): Float {
        seed = (seed * 1103515245L + 12345L) and 0xFFFFFFFFL
        return (seed.toDouble() / 4294967296.0).toFloat()
    }

    var time = 0f
    var cam = 0f

    /** World x shown at the horizontal centre of the view. */
    var camX = 380f
    var shake = 0f
    var flash = 0f
    var flashColor = Color.White
    val particles = ArrayList<Particle>()
    val popups = ArrayList<Popup>()
    val ghosts = ArrayList<Ghost>()
    val trail = ArrayDeque<TrailPoint>()
    val beds = HashMap<Int, BedWobble>()

    /** Seconds since each balloon was last bounced on, keyed by [balloonKey]. */
    val balloonHits = HashMap<Int, Float>()
    /** Which side of it she hit (-1 left .. 1 right), same key. */
    val balloonSide = HashMap<Int, Float>()
    fun balloonKey(x: Double, level: Int): Int = level * 1000 + x.toInt()
    /** Seconds since each meteor's trampoline was last bounced on, keyed by [rockKey]. */
    val rockHits = HashMap<Int, Float>()
    fun rockKey(m: app.skybounce.core.Meteor): Int = m.x0.toInt() * 100000 + m.offset.toInt()
    /** Seconds since she last bounced on each rising trampoline of a launcher puzzle, and on each launcher, by [liftKey]. */
    val liftHits = HashMap<Int, Float>()
    val padHits = HashMap<Int, Float>()
    fun liftKey(level: Int, k: Int): Int = level * 4 + k
    /**
     * Extra body rotation while she swings round a slingshot body (her head toward it), in radians.
     * It follows the swing smoothly and, once she lets go, carries on round to upright.
     */
    var swingRot = 0f
        private set
    /** 0..1: how far she is into the swinging pose; eases in when caught and out when she lets go. */
    private var swingBlend = 0f
    private var animVy = 0f
    /** Seconds since she last let go of a slingshot body (large = long ago). */
    var slungT = 99f
        private set
    var bannerText = ""
    var bannerKicker = "NOW ENTERING"
    var bannerT = 99f

    /** Seconds since the best-height ribbon was passed this run (large = not passed). */
    var bestT = 99f

    /** The pieces of background life in the sky right now: up to [Sights.AT_ONCE] (see [Sights]). */
    val sights = ArrayList<ActiveSight>(Sights.AT_ONCE)
    private var sightWait = 2.5f
    private var sightCam = 0f
    private var sightTurn = 0
    /** The journal entry of a sight that has just been in plain view for a moment, or -1. The controller reads and clears it. */
    var sightSpotted = -1

    // The fiend of the chase. Where he is and what he is doing come from the rules (Run.chase...); this
    // is how it is shown: his joints ([keeper]), how he leans and squashes, his jetpack's flame.
    /** His body: a jointed rig like hers, moved every frame. */
    val keeper = KeeperRig()
    /** The bag of his net, hanging from the hoop and swinging with it; and the same bag full, once she is in it. */
    val netBag = NetBag()
    val sack = Sack()
    /** The middle of his net's hoop, in world units. */
    var hoopX = 0f
        private set
    var hoopY = 0f
        private set
    /** 0..1: how far she is inside his net. Caught, she is drawn in the middle of the sack and swings with it. */
    var capture = 0f
        private set
    private var netX = 0f
    private var netY = 0f
    /** Her turn while she is in the net, in radians: the sack's swing and her own writhing. */
    private var netTurn = 0f
    /** Which way her body is turned as drawn, in radians: her lean, a somersault, a swing round a slingshot; or the net's. */
    val bodyTurn: Float get() = (lean + flip + swingRot) * (1f - capture) + netTurn
    var fiendMode = FiendMode.Away
        private set
    /** Seconds he has been in [fiendMode]. */
    var fiendT = 0f
        private set
    /** The middle of his body as drawn, in world units (between simulation steps, like her). */
    var fiendX = 380f
        private set
    var fiendY = 0f
        private set
    /** Body tilt in radians, and the side he faces (1 = right, as painted). */
    var fiendTilt = 0f
        private set
    var fiendFace = 1
        private set
    /** Squash from his last landing (positive = squashed), like hers. */
    var fiendSquash = 0f
        private set
    /** 0..1: his jetpack's flame. */
    var fiendFlame = 0f
        private set
    /** 0..1: how close he is to her (1 = touching). Her face shows it. */
    var fiendNear = 0f
        private set
    /** 0..1: fades him in when he arrives and out when he is beaten. */
    var fiendLive = 0f
        private set
    /**
     * 0..1: eases to 1 while he is after her. The view then frames her a little higher ([CHASE_FOCUS]), so
     * that more of the sky under her is in it: he is behind her, and has to be seen.
     */
    var chaseFrame = 0f
        private set
    /**
     * 0..1: eases to 1 while she is at a launcher puzzle (on its cloud or its trampolines). The view then
     * pulls back to show the whole width of the sky and the trampoline seven levels up, so that all three
     * rising trampolines and where they lead can be seen at once.
     */
    var puzzleFrame = 0f
        private set
    /** The run ended under the seesaw's rock. */
    var crushed = false
        private set
    /** How long she has been riding an end of the seesaw down, for her crouch (0 when she is not). */
    private var rideT = 0f
    /** Set by the controller before [update]: the height of the view in world units. */
    var viewH = 0f
    private var lastFocusY = 0f
    private var lastViewW = 760f
    /** 0..1: how far he has carried her, in his net, up to the top of the view. */
    var haul = 0f
        private set
    /** Set by the controller before [update]: how far the frame is between two simulation steps. */
    var stepAlpha = 1f
    private var fiendLandT = 99f
    private var fiendVx = 0f
    private var fiendVy = 0f
    private var fiendSmoke = 0f
    private var fiendClock = 0f

    // Character animation
    var squash = 0f
    private var squashAmp = 0f
    private var squashT = 99f
    var flip = 0f
    /** A somersault in progress: which way (0 = none) and how far through it is, 0..1, after a short wait. */
    private var flipDir = 0f
    private var flipT = 0f
    /** The jointed character: every joint angle, updated every frame (see [Rig]). */
    val rig = Rig()

    /**
     * The face she is wearing, the one before it, and how far the change has gone (0..1): the renderer
     * cross-fades the two, so a face never swaps in a single frame.
     */
    var expression = Expression.Calm
        private set
    var lastExpression = Expression.Calm
        private set
    var faceBlend = 1f
        private set
    private var joyT = 99f
    private var gritT = 99f
    private var scareT = 99f

    /** True while the painted turn-around frames are showing instead of the rig. */
    val turning: Boolean get() = pose.ordinal >= Pose.TurnQuarterRise.ordinal

    /** The scarf's loose tails, simulated every frame (see [Scarf]). */
    val scarf = Scarf()
    private var scarfNeedsReset = true

    /** Where she is drawn, in world units (the idle hop on the start screen is presentation only). */
    var displayX = 380f
    var displayY = -40f

    /** Body tilt in radians, eased so it changes continuously instead of following speed sample by sample. */
    var lean = 0f

    // Back of the neck relative to the body centre, eased between the values for each drawn frame.
    private var neckX = 0f
    private var neckY = -16f

    /** The side she is turning toward (or facing): -1 left, 1 right. */
    var face = 1

    /** The side to draw the sprite facing right now; switches halfway through a turn, on the front view. */
    var drawFace = 1
    private var turnFrom = 1
    private var turnT = 1f      // 0..1 through a turn; 1 = not turning
    private var faceHold = 0f   // how long she has been moving the other way
    var pose = Pose.Float
    var prevPose = Pose.Float
    var poseBlend = 1f
    private var landT = 99f
    private var dashT = 99f
    private var ghostTimer = 0f
    var reducedMotion = false

    fun reset() {
        particles.clear(); popups.clear(); ghosts.clear(); trail.clear(); beds.clear(); balloonHits.clear(); balloonSide.clear()
        rockHits.clear(); liftHits.clear(); padHits.clear(); swingRot = 0f; swingBlend = 0f; slungT = 99f
        flash = 0f; shake = 0f; squash = 0f; squashAmp = 0f; squashT = 99f
        flip = 0f; flipDir = 0f; flipT = 0f; landT = 99f; dashT = 99f; bestT = 99f
        scarfNeedsReset = true; lean = 0f; rig.reset()
        sights.clear(); sightWait = 2.5f; sightSpotted = -1
        joyT = 99f; gritT = 99f; scareT = 99f; expression = Expression.Calm; lastExpression = Expression.Calm; faceBlend = 1f
        chaseFrame = 0f; puzzleFrame = 0f; crushed = false; rideT = 0f
        fiendMode = FiendMode.Away; fiendT = 0f; fiendNear = 0f; fiendLive = 0f; fiendTilt = 0f; fiendSquash = 0f; fiendFlame = 0f; fiendLandT = 99f; keeper.reset(); netBag.reset(); sack.reset(); capture = 0f; netTurn = 0f
    }

    // ---- Effects ---------------------------------------------------------------

    private fun puff(x: Float, y: Float, color: Color, n: Int, spread: Float = 1f) {
        repeat(n) {
            particles += Particle(ParticleKind.Dust, x, y, (rand() - 0.5f) * 140 * spread, -rand() * 40 - 10, 1f, 1.4f + rand(), 4 + rand() * 5, color)
        }
    }

    private fun sparks(x: Float, y: Float, color: Color, n: Int, speed: Float = 260f, kind: ParticleKind = ParticleKind.Spark) {
        repeat(n) {
            val a = rand() * 2 * PI.toFloat()
            val s = speed * (0.35f + rand() * 0.75f)
            particles += Particle(kind, x, y, cos(a) * s, sin(a) * s - 60, 1f, 1.2f + rand() * 0.8f, 2 + rand() * 2.5f, color, rand() * 6.28f, (rand() - 0.5f) * 12)
        }
    }

    private fun ring(x: Float, y: Float, color: Color, angle: Float = 0f, flat: Float = 0.32f, maxR: Float = 90f, width: Float = 3f) {
        particles += Particle(ParticleKind.Ring, x, y, 0f, 0f, 1f, 1.8f, 8f, color, angle = angle, flat = flat, maxR = maxR, width = width)
    }

    private fun popup(x: Float, y: Float, text: String, color: Color) { popups += Popup(x, y, text, color, 1f) }

    fun apply(run: Run, events: List<GameEvent>) {
        for (e in events) when (e) {
            GameEvent.Started -> {
                reset()
                bannerText = run.zoneName(); bannerKicker = "NOW ENTERING"; bannerT = 0f
                cam = -run.topLevel * run.cfg.gap.toFloat() // a head start begins high: no long camera sweep
            }
            is GameEvent.Star -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                sparks(x, y, Palette.gold, if (e.value > 1) 12 else 4, if (e.value > 1) 220f else 130f, ParticleKind.Star)
                if (e.value > 1) { ring(x, y, Palette.gold, 0f, 1f, 60f, 3f); popup(x, y - 30, "+${e.value}", Palette.amber) }
            }
            is GameEvent.Bumped -> {
                balloonHits[balloonKey(e.x, e.level)] = 0f
                balloonSide[balloonKey(e.x, e.level)] = ((run.player.x - e.x) / (run.cfg.balloonRadius + run.cfg.playerRadius)).toFloat().coerceIn(-1f, 1f)
                squashAmp = 0.2f; squashT = 0f; landT = 0f
                val x = run.player.x.toFloat(); val y = run.player.y.toFloat() + 12
                puff(x, y, Color.White, 5)
                ring(x, y, Color.White, 0f, 0.4f, 70f)
                // it pops: a burst of bright scraps from the envelope
                val bx = e.x.toFloat(); val by = e.y.toFloat() - 10
                sparks(bx, by, POP_COLORS[(e.level + (e.x / 220).toInt()) % POP_COLORS.size], 12, 240f, ParticleKind.Confetti)
                sparks(bx, by, Color.White, 6, 200f, ParticleKind.Confetti)
                ring(bx, by, Color.White, 0f, 1f, 64f, 3f)
            }
            is GameEvent.Hooped -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                squashAmp = 0.12f; squashT = 0f
                rig.cues.hoopT = 0f; gritT = 0f
                ring(x, y, Palette.gold, 0f, 0.3f, 110f, 3f)
                sparks(x, y, Palette.gold, 8, 200f, ParticleKind.Star)
            }
            is GameEvent.SetPieceEntered -> {
                bannerKicker = when (e.kind) {
                    SetPiece.Thermal -> "RIDE THE"; SetPiece.Balloons -> "BOUNCE THROUGH THE"; SetPiece.Hoops -> "FLY THROUGH THE"
                    SetPiece.Slings -> "SWING THROUGH THE"; SetPiece.Meteors -> "CLIMB THE"
                }
                bannerText = when (e.kind) {
                    SetPiece.Thermal -> "THERMAL"; SetPiece.Balloons -> "BALLOON FIELD"; SetPiece.Hoops -> "SKY HOOPS"
                    SetPiece.Slings -> "SLINGSHOTS"; SetPiece.Meteors -> "METEOR SHOWER"
                }
                bannerT = 0f
            }
            is GameEvent.Caught -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                ring(x, y, Palette.teal, 0f, 1f, run.cfg.slingCatch.toFloat(), 3f)
                sparks(run.player.x.toFloat(), run.player.y.toFloat(), Color.White, 5, 120f, ParticleKind.Star)
            }
            is GameEvent.Slung -> {
                slungT = 0f
                val x = e.x.toFloat(); val y = e.y.toFloat()
                if (!e.slipped) {
                    val strong = e.wind.toFloat()
                    sparks(x, y, Palette.gold, 6 + (strong * 12).toInt(), 160f + 160f * strong, ParticleKind.Star)
                    ring(x, y, Palette.gold, 0f, 1f, 50f + 50f * strong, 3f)
                    if (strong > 0.95f) { shake = max(shake, 3f); gritT = 0f }
                }
            }
            is GameEvent.RockBounce -> {
                val rock = run.meteors.minByOrNull { abs(it.x(run.time) - e.x) + abs(it.y(run.time) - e.y) }
                if (rock != null) rockHits[rockKey(rock)] = 0f
                squashAmp = 0.2f; squashT = 0f; landT = 0f
                val x = e.x.toFloat(); val footY = e.y.toFloat()
                puff(x, footY, Color.White, 5)
                ring(x, footY, Color(0xFFFFA86B), 0f, 0.3f, 80f)
            }
            is GameEvent.SeesawBounce -> {
                squashAmp = if (e.rode) 0.26f else 0.16f; squashT = 0f; landT = 0f
                val x = e.x.toFloat(); val footY = e.y.toFloat()
                puff(x, footY, Color.White, if (e.rode) 7 else 4)
                if (e.rode) { ring(x, footY, Color.White, 0f, 0.3f, 90f); shake = max(shake, 1.5f) }
                if (e.tossed) run.seesaws.firstOrNull { it.level == e.level }?.let { s ->
                    // the rock leaves its end
                    val rx = (s.x + s.rockSide * run.cfg.seesawRockAt * run.cfg.seesawHalf).toFloat()
                    val ry = (-s.level * run.cfg.gap - s.rockH).toFloat()
                    puff(rx, ry, Color.White, 8, 1.2f)
                    ring(rx, ry, Palette.gold, 0f, 0.3f, 90f)
                }
            }
            is GameEvent.SeesawRock -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                puff(x, y, Color.White, if (e.swung) 12 else 7, 1.4f)
                ring(x, y, Color.White, 0f, 0.3f, if (e.swung) 120f else 80f, 3f)
                shake = max(shake, if (e.swung) 3.5f else 2f)
            }
            is GameEvent.SeesawThrown -> {
                squashAmp = 0.3f; squashT = 0f; landT = 0f
                val x = e.x.toFloat(); val footY = e.y.toFloat()
                val clean = e.quality >= 1.0
                puff(x, footY, Color.White, 10, 1.3f)
                ring(x, footY, if (clean) Palette.gold else Color.White, 0f, 0.3f, if (clean) 150f else 100f, if (clean) 5f else 3f)
                sparks(x, footY, Palette.gold, if (clean) 22 else 6, 300f, ParticleKind.Star)
                popup(x, footY - 58, if (clean) "DOUBLE BOUNCE!" else "A WEAK THROW", if (clean) Palette.amber else Color.White)
                if (clean) { flash = max(flash, 0.14f); flashColor = Color(0xFFFFF1C4); rig.cues.cheerT = 0f; joyT = 0f }
                shake = max(shake, if (clean) 4f else 2f)
            }
            is GameEvent.SeesawCrushed -> {
                crushed = true
                squashAmp = 0.6f; squashT = 0f
                puff(e.x.toFloat(), e.y.toFloat(), Color.White, 14, 1.6f)
                shake = max(shake, 7f)
            }
            is GameEvent.LiftPad -> {
                padHits[liftKey(e.level, e.k)] = 0f
                squashAmp = 0.2f; squashT = 0f; landT = 0f
                val x = e.x.toFloat(); val footY = e.y.toFloat()
                puff(x, footY, Color.White, 5)
                ring(x, footY, if (e.launched) Palette.gold else Color.White, 0f, 0.3f, 80f)
                if (e.launched) {
                    // its trampoline is thrown up out of the cloud: a burst of cloud under it, and sparks
                    val lift = run.lifts.firstOrNull { it.level == e.level && it.k == e.k }
                    if (lift != null) {
                        val lx = lift.x.toFloat(); val ly = (-lift.level * run.cfg.gap).toFloat() - 10f
                        puff(lx, ly, Color.White, 16, 1.5f)
                        sparks(lx, ly - 20f, Palette.gold, 10, 260f, ParticleKind.Star)
                        ring(lx, ly, Color.White, 0f, 0.3f, 110f, 3f)
                    }
                    shake = max(shake, 2.5f)
                }
            }
            is GameEvent.LiftBounce -> {
                liftHits[liftKey(run.lifts.firstOrNull { it.k == e.k && abs(it.x - (e.x - e.along)) < 1.0 }?.level ?: 0, e.k)] = 0f
                squashAmp = 0.22f; squashT = 0f; landT = 0f
                val x = e.x.toFloat()
                val footY = e.y.toFloat()
                puff(x, footY, Color.White, if (e.perfect) 7 else 5)
                ring(x, footY, if (e.perfect) Palette.gold else Color.White, 0f, 0.3f, if (e.perfect) 120f else 80f)
                if (e.perfect) {
                    if (e.combo <= 2) rig.cues.perfectT = 0f
                    if (e.combo >= 2) joyT = 0f
                    sparks(x, footY, Palette.gold, 10 + e.combo * 3, 240f, ParticleKind.Star)
                    popup(x, e.y.toFloat() - 58, if (e.combo > 1) "PERFECT ×${e.combo}" else "PERFECT", Palette.amber)
                    if (e.stars > 0) popup(x + 34, e.y.toFloat() - 38, "+${e.stars}", Palette.gold)
                    if (e.combo >= 3 && !reducedMotion) { flipDir = if (run.player.vx < 0) -1f else 1f; flipT = -FLIP_WAIT / FLIP_SECONDS }
                }
                if (e.charged) {
                    sparks(x, footY, Palette.gold, 22, 380f)
                    shake = max(shake, 7f); flash = max(flash, 0.2f); flashColor = Color(0xFFFFF1C4)
                    popup(x, e.y.toFloat() - 80, "CHARGED!", Palette.amber)
                    gritT = 0f
                }
            }
            is GameEvent.Keepsake -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                sparks(x, y, Color.White, 22, 280f, ParticleKind.Star)
                sparks(x, y, Palette.gold, 18, 220f, ParticleKind.Confetti)
                ring(x, y, Palette.gold, 0f, 1f, 110f, 5f)
                flash = max(flash, 0.2f); flashColor = Color(0xFFFFF1C4)
                popup(x, y - 44, "KEEPSAKE FOUND", Palette.amber)
                rig.cues.cheerT = 0f; joyT = 0f
            }
            is GameEvent.BestPassed -> {
                bestT = 0f
                val x = run.player.x.toFloat(); val y = run.player.y.toFloat()
                sparks(x, y, Palette.gold, 30, 340f, ParticleKind.Confetti)
                sparks(x, y, Color.White, 16, 260f, ParticleKind.Star)
                ring(x, y, Palette.gold, 0f, 1f, 150f, 5f)
                flash = max(flash, 0.18f); flashColor = Color(0xFFFFF1C4)
                popup(x, y - 52, "NEW BEST!", Palette.amber)
                rig.cues.cheerT = 0f; joyT = 0f
            }
            is GameEvent.Landed -> {
                val angle = run.platforms.firstOrNull { it.i == e.bed }?.a?.toFloat() ?: 0f
                beds[e.bed] = BedWobble(if (e.charged) 1.45f else if (e.perfect) 1.1f else 0.85f, 0f, e.along.toFloat())
                squashAmp = min(0.3f, 0.14f + e.impact.toFloat() / 3200f); squashT = 0f; landT = 0f
                val x = e.x.toFloat()
                val footY = e.y.toFloat() + 12
                puff(x, footY, Color.White, if (e.bedType == BedType.Cushion) 14 else if (e.perfect) 7 else 5)
                ring(x, footY, if (e.perfect) Palette.gold else Color.White, angle, 0.3f, if (e.perfect) 120f else 80f)
                if (e.perfect) {
                    // the first two of a chain get a small star jump; from the third on she somersaults instead
                    if (e.combo <= 2) rig.cues.perfectT = 0f
                    if (e.combo >= 2) joyT = 0f
                    sparks(x, footY, Palette.gold, 10 + e.combo * 3, 240f, ParticleKind.Star)
                    popup(x, e.y.toFloat() - 46, if (e.combo > 1) "PERFECT ×${e.combo}" else "PERFECT", Palette.amber)
                    if (e.stars > 0) popup(x + 34, e.y.toFloat() - 26, "+${e.stars}", Palette.gold)
                    // three in a row: a somersault on the way up, starting as she leaves the mat
                    if (e.combo >= 3 && !reducedMotion) { flipDir = if (run.player.vx < 0) -1f else 1f; flipT = -FLIP_WAIT / FLIP_SECONDS }
                }
                if (e.bedType == BedType.Crumble) {
                    // it gives way under her: dust, and a few crumbs dropping with the pieces
                    puff(x, footY + 6, Color(0xFFE8D2B0), 10, 1.6f)
                    repeat(7) {
                        particles += Particle(ParticleKind.Confetti, x + (rand() - 0.5f) * 90, footY + 8, (rand() - 0.5f) * 120, 40 + rand() * 120, 1f, 1.3f + rand() * 0.6f, 2.5f + rand() * 2.5f, Color(0xFFB98A5E), rand() * 6.28f, (rand() - 0.5f) * 10)
                    }
                } else if (e.bedType == BedType.Bumper && e.perfect && !e.charged) {
                    sparks(x, footY, Color(0xFFFFA86B), 18, 340f)
                    ring(x, footY, Color(0xFFFFA86B), angle, 0.3f, 130f, 4f)
                    shake = max(shake, 4f)
                    popup(x, e.y.toFloat() - 68, "BUMPER!", Color(0xFFE2703A))
                    gritT = 0f
                }
                if (e.charged) {
                    sparks(x, footY, Palette.gold, 22, 380f)
                    shake = max(shake, 7f); flash = max(flash, 0.2f); flashColor = Color(0xFFFFF1C4)
                    popup(x, e.y.toFloat() - 68, "CHARGED!", Palette.amber)
                    gritT = 0f
                } else if (e.bedType == BedType.Power) {
                    sparks(x, footY, Palette.gold, 10, 220f)
                    shake = max(shake, 3f)
                }
            }
            is GameEvent.Pickup -> {
                val c = Palette.pickup(e.kind)
                val x = e.x.toFloat(); val y = e.y.toFloat()
                sparks(x, y, Color.White, 12, 260f, ParticleKind.Star)
                sparks(x, y, c, 14, 200f)
                ring(x, y, c, 0f, 1f, 70f, 4f)
                flash = max(flash, 0.12f); flashColor = c
                popup(x, y - 48, if (e.kind == PickupKind.Balloon && e.converted) "+1 CHARGE · BOOST" else Palette.pickupName(e.kind), c)
            }
            is GameEvent.Rescue -> {
                repeat(12) {
                    particles += Particle(ParticleKind.Dust, e.x.toFloat() + (rand() - 0.5f) * 12, e.y.toFloat() + 14, (rand() - 0.5f) * 80, 120 + rand() * 120, 1f, 1.6f, 5 + rand() * 5, Color(0xFFFFE7B8))
                }
                ring(e.x.toFloat(), e.y.toFloat() + 12, Palette.gold, 0f, 0.35f, 60f, 3f)
                popup(e.x.toFloat(), e.y.toFloat() - 44, "SECOND WIND", Palette.amber)
                rig.cues.boostT = 0f; gritT = 0f
            }
            is GameEvent.Dash -> {
                if (e.dir != face) turnTo(e.dir) // a dash the other way turns her with it
                dashT = 0f; rig.cues.dashT = 0f; gritT = 0f
                sparks(e.x.toFloat(), e.y.toFloat(), Palette.teal, 14, 200f); shake = max(shake, 3f)
            }
            is GameEvent.BalloonSaved -> {
                sparks(e.x.toFloat(), e.y.toFloat(), Palette.coral, 26, 320f, ParticleKind.Confetti)
                ring(e.x.toFloat(), e.y.toFloat(), Palette.coral, 0f, 1f, 120f, 5f)
                flash = max(flash, 0.22f); flashColor = Color(0xFFFFE3E0); shake = max(shake, 6f)
                popup(e.x.toFloat(), e.y.toFloat() - 54, "BALLOON SAVE!", Palette.coral)
                rig.cues.hangT = 0f; scareT = 0f
            }
            is GameEvent.Wall -> if (e.speed > 120) puff(e.x.toFloat(), e.y.toFloat(), Color.White, 3, 0.4f)
            is GameEvent.Zone -> {
                bannerText = if (e.newWorld) run.cfg.worlds[e.world].name else e.name
                bannerKicker = if (e.newWorld) "ARRIVING AT" else "NOW ENTERING"
                bannerT = 0f
                val x = run.player.x.toFloat(); val y = run.player.y.toFloat()
                sparks(x, y, Color.White, if (e.newWorld) 34 else 18, 260f, ParticleKind.Confetti)
                if (e.newWorld) { sparks(x, y, Palette.gold, 24, 320f, ParticleKind.Star); flash = max(flash, 0.25f); flashColor = Color.White }
                popup(x, y - 60, "GATE +${e.stars}", Palette.amber)
                rig.cues.cheerT = 0f; joyT = 0f
            }
            is GameEvent.RunEnded -> shake = max(shake, 5f)
            is GameEvent.ChaseStarted -> {
                bannerKicker = "THE KEEPER IS AFTER YOU"; bannerText = "REACH THE CLOUD"; bannerT = 0f
                fiendMode = FiendMode.Chase; fiendT = 0f; fiendLive = 0f; fiendTilt = 0f; fiendSquash = 0f
                keeper.reset(); netBag.reset(); sack.reset(); capture = 0f; netTurn = 0f
                fiendX = run.chaseX.toFloat(); fiendY = run.chaseY.toFloat()
                shake = max(shake, 4f); scareT = 0f
            }
            is GameEvent.ChaseBound -> {
                // he has just bounced: the mat or the cloud gives under him as it does under her
                val x = e.x.toFloat(); val y = e.y.toFloat()
                if (e.kind != 2) fiendLandT = 0f
                if (e.kind == 0) {
                    val mat = run.platforms.firstOrNull { it.i == e.from }
                    if (mat != null && mat.type != BedType.Cushion) beds[e.from] = BedWobble(0.7f, 0f, (e.x - mat.x).toFloat())
                    puff(x, y, Color.White, if (mat?.type == BedType.Cushion) 8 else 4)
                    ring(x, y, Color.White, mat?.a?.toFloat() ?: 0f, 0.3f, 64f)
                } else if (e.kind == 1) puff(x, y, Color.White, 3, 0.6f)
                // nothing under him (a missing level, a mat that has gone, a balloon she burst first): his jetpack kicks in
                if (e.kind == 2) { sparks(x, y - 14f, Color(0xFFFFB45C), 9, 170f); puff(x, y, Color(0xFFFFE2B8), 4, 0.7f) }
            }
            is GameEvent.ChasePopped -> {
                // the balloon he came down on bursts under him, as hers do under her
                balloonHits[balloonKey(e.x, e.level)] = 0f
                balloonSide[balloonKey(e.x, e.level)] = 0f
                val bx = e.x.toFloat(); val by = e.y.toFloat() - 10
                sparks(bx, by, POP_COLORS[(e.level + (e.x / 220).toInt()) % POP_COLORS.size], 12, 240f, ParticleKind.Confetti)
                sparks(bx, by, Color.White, 6, 200f, ParticleKind.Confetti)
                ring(bx, by, Color.White, 0f, 1f, 64f, 3f)
            }
            is GameEvent.ChaseCaught -> {
                val x = e.x.toFloat(); val y = e.y.toFloat()
                if (e.saved) {
                    // a safety balloon bursts in his face
                    sparks(x, y, Palette.coral, 26, 320f, ParticleKind.Confetti)
                    sparks(fiendX, fiendY - 30f, Palette.gold, 10, 200f, ParticleKind.Star)
                    ring(x, y, Palette.coral, 0f, 1f, 120f, 5f)
                    flash = max(flash, 0.22f); flashColor = Color(0xFFFFE3E0); shake = max(shake, 7f)
                    popup(x, y - 54, "POP! HE MISSED", Palette.coral)
                    rig.cues.hangT = 0f; scareT = 0f
                } else {
                    fiendMode = FiendMode.Caught; fiendT = 0f; sack.reset()
                    ring(x, y, Color.White, 0f, 1f, 90f, 4f)
                    puff(x, y, Color.White, 10, 1.3f)
                    shake = max(shake, 8f); scareT = 0f
                    popup(x, y - 60, "CAUGHT!", Palette.coral)
                }
            }
            is GameEvent.ChaseEnded -> {
                bannerKicker = "YOU GOT AWAY FROM"; bannerText = "THE KEEPER"; bannerT = 0f
                // he pulls up short under the cloud she has just come up through
                fiendMode = FiendMode.Beaten; fiendT = 0f
                fiendVy = min(fiendVy, -60f)
                val x = run.player.x.toFloat(); val y = run.player.y.toFloat()
                sparks(x, y, Palette.gold, 20, 280f, ParticleKind.Confetti)
                popup(x, y - 60, "ESCAPED +${e.stars}", Palette.amber)
                rig.cues.cheerT = 0f; joyT = 0f
            }
            else -> {}
        }
    }

    /** A burst of confetti around her: a mission was finished. */
    fun celebrate(run: Run) {
        val x = run.player.x.toFloat(); val y = run.player.y.toFloat()
        sparks(x, y, Palette.gold, 16, 280f, ParticleKind.Confetti)
        sparks(x, y, Palette.teal, 12, 240f, ParticleKind.Confetti)
        ring(x, y, Palette.teal, 0f, 1f, 100f, 4f)
        rig.cues.cheerT = 0f; joyT = 0f
    }

    /** The practice sky carried her back up after a fall: a puff where she was and where she is now. */
    fun whisk(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        puff(fromX, fromY, Color.White, 8)
        puff(toX, toY, Color.White, 12, 1.4f)
        ring(toX, toY, Color.White, 0f, 1f, 80f, 3f)
        trail.clear()
        scarfNeedsReset = true
    }

    // ---- The fiend ------------------------------------------------------------------

    /**
     * Animates the fiend. In a chase he is where the rules have him, and his joints follow the bound he
     * is making, as hers follow her jump ([KeeperRig]): folded on the mat, pushing off, stretched tall on
     * the way up, tucked at the top, reaching down to land; the net back over his shoulder and then
     * swung at her when she is within reach; flung back and limp when a balloon has burst in his face.
     * He leans the way he is travelling, a landing squashes him, and his jetpack burns whenever there is
     * nothing under him to bounce on.
     */
    private fun updateFiend(run: Run, dt: Float, px: Float, py: Float) {
        if (fiendMode == FiendMode.Away) { fiendNear = 0f; capture = 0f; netTurn = 0f; return }
        fiendT += dt
        fiendLandT += dt
        fiendSquash = 0.16f * exp(-10f * fiendLandT) * cos(15f * fiendLandT)
        val k = keeper.cues
        val ease = min(1f, dt * 10f)
        when (fiendMode) {
            FiendMode.Chase -> {
                if (!run.chasing) { if (run.status == RunStatus.Ready) fiendMode = FiendMode.Away; return }
                fiendLive = min(1f, fiendLive + dt * 3f)
                if (run.status != RunStatus.Playing) return // paused, or she has fallen: he stays as he is
                val x = (run.chasePrevX + (run.chaseX - run.chasePrevX) * stepAlpha).toFloat()
                val y = (run.chasePrevY + (run.chaseY - run.chasePrevY) * stepAlpha).toFloat()
                if (dt > 0f) fiendVx += ((x - fiendX) / dt - fiendVx) * ease
                fiendVy = run.chaseVy.toFloat()
                val dist = kotlin.math.hypot(px - x, py - y)
                val t = run.chaseT.toFloat()
                val left = (run.chaseDur - run.chaseT).toFloat()
                val vy = fiendVy
                val dazed = run.chaseDazed
                // what his body is told: the bound, what is under his feet, and whether she is within reach
                k.vy = vy; k.vx = fiendVx; k.t = t; k.left = left
                k.sprung = run.chaseFromKind != 2 && !dazed
                k.landing = run.chaseKind != 2 && !run.chaseLunge
                // as his boots meet a mat his body sinks a little below where the rules have it: the squat and the push
                val dip = if (t < left) (if (k.sprung) KeeperRig.dip(t) else 0f) else (if (k.landing) KeeperRig.dip(left) else 0f)
                fiendX = x; fiendY = y + dip
                val feet = y + dip + run.cfg.chaseStand.toFloat()
                k.clear = if (t < left) (if (k.sprung) run.chaseFeet0.toFloat() - feet else 999f) else (if (k.landing) run.chaseFeet1.toFloat() - feet else 999f)
                k.dazed = dazed; k.dazedT = if (dazed) t else 99f
                k.missT = 99f; k.caught = 0f; k.hold = 0f; k.tug = 0f
                k.fist += (0f - k.fist) * ease
                val airborne = t > 0.2f
                k.reach += ((if (!dazed && airborne && (dist < 175f || run.chaseLunge)) 1f else 0f) - k.reach) * ease
                k.swipe += ((if (!dazed && airborne && dist < 105f) 1f else 0f) - k.swipe) * min(1f, dt * 16f)
                k.lunge += ((if (!dazed && run.chaseLunge && t > 0.34f && left > 0.12f) 1f else 0f) - k.lunge) * ease
                // he faces her, and leans the way he is going; dazed, he tumbles
                if (px > x + 20f) fiendFace = 1 else if (px < x - 20f) fiendFace = -1
                if (dazed) fiendTilt += dt * 5.5f * (if (fiendFace > 0) -1f else 1f)
                else {
                    val full = 2 * PI.toFloat()
                    val want = (fiendVx * 0.0011f).coerceIn(-0.3f, 0.3f)
                    val nearest = want + kotlin.math.round((fiendTilt - want) / full) * full
                    fiendTilt += (nearest - fiendTilt) * min(1f, dt * 9f)
                }
                // his jetpack burns when there is nothing under him: climbing away from thin air, and catching
                // himself where there is nothing to come down on
                val burning = !dazed && ((run.chaseFromKind == 2 && vy < 60f) || (run.chaseKind == 2 && left < 0.32f))
                fiendFlame += ((if (burning) 1f else 0f) - fiendFlame) * min(1f, dt * 12f)
                k.jet = fiendFlame
                if (fiendFlame > 0.3f) {
                    fiendSmoke -= dt
                    if (fiendSmoke <= 0f) {
                        fiendSmoke = 0.045f
                        particles += Particle(ParticleKind.Dust, x - fiendFace * 17f + (rand() - 0.5f) * 8f, y + 30f, (rand() - 0.5f) * 40f, 130f + rand() * 80f, 1f, 2.4f, 4f + rand() * 4f, Color(0xFFFFD9A0))
                    }
                }
                val near = if (dazed) 0f else 1f - ((dist - 50f) / 260f).coerceIn(0f, 1f)
                fiendNear += (near - fiendNear) * min(1f, dt * 6f)
                if (fiendNear > 0.5f) scareT = 0f
            }
            FiendMode.Caught -> {
                // the net comes down over her, and she is in its bag; then he holds it out in front of him,
                // hanging on his jetpack, with her bundled up and kicking inside it
                k.caught = min(1f, k.caught + dt * 9f)
                k.hold = ease01((fiendT - 0.24f) / 0.3f)
                k.tug = sack.turn
                k.reach = 0f; k.swipe = 0f; k.lunge = 0f; k.jet = 0f; k.dazed = false; k.sprung = false; k.landing = false; k.clear = 999f
                k.vy += (0f - k.vy) * ease; k.vx = 0f; k.t = 99f; k.left = 99f
                capture = ease01((fiendT - 0.1f) / 0.24f)
                // he ends up where the bag hanging from his hoop has her in the middle of it, and lifts her a little
                val lift = CATCH_LIFT * ease01((fiendT - 0.4f) / 0.6f)
                // Then he carries her off on his jetpack to the top of the view, in the middle, above where
                // the results card comes up.
                haul = ease01((fiendT - CARRY_AFTER) / CARRY_SECONDS)
                val worldW = run.cfg.worldWidth.toFloat()
                val atY = viewH * CARRY_TOP
                // (camX is the middle of the view)
                val atX = if (lastViewW >= worldW) worldW / 2f else camX
                val hx = px + (atX - px) * haul
                val hy = py + (atY - lastFocusY + cam - py) * haul
                val to = 1f - exp(-dt * 14f)
                val wasY = fiendY
                fiendX += (hx - fiendFace * keeper.hoopX - fiendX) * to
                fiendY += (hy - lift - Sack.DROP - keeper.hoopY - fiendY) * to
                fiendTilt += (0f - fiendTilt) * to
                // (the jetpack burns harder while he climbs with her)
                fiendFlame += ((if (wasY - fiendY > 0.6f) 1f else 0.75f) - fiendFlame) * min(1f, dt * 6f)
                fiendNear = 1f
                if (run.status == RunStatus.Ready || run.status == RunStatus.Playing) fiendMode = FiendMode.Away
            }
            FiendMode.Beaten -> {
                // he misses, hangs there on his jetpack shaking his fist, then sinks out of sight
                k.missT = fiendT
                k.fist += ((if (fiendT > 0.4f) 1f else 0f) - k.fist) * min(1f, dt * 7f)
                k.reach = 0f; k.swipe = 0f; k.lunge = 0f; k.dazed = false; k.caught = 0f; k.hold = 0f; k.tug = 0f; k.sprung = false; k.landing = false; k.clear = 999f
                k.t = 99f; k.left = 99f
                fiendVy += ((if (fiendT < 1.6f) 0f else 260f) - fiendVy) * min(1f, dt * 2.5f)
                k.vy = fiendVy; k.vx = 0f
                fiendY += fiendVy * dt
                fiendX += sin(fiendT * 2.2f) * 10f * dt
                fiendTilt += ((if (fiendT < 0.45f) 0.25f * fiendFace else sin(fiendT * 9f) * 0.05f) - fiendTilt) * min(1f, dt * 8f)
                fiendFlame += ((if (fiendT < 2.4f) 1f else 0f) - fiendFlame) * min(1f, dt * 8f)
                k.jet = fiendFlame * 0.5f
                fiendNear += (0f - fiendNear) * min(1f, dt * 6f)
                if (fiendT > 2.6f) fiendLive = max(0f, fiendLive - dt * 1.6f)
                if (fiendLive <= 0f) fiendMode = FiendMode.Away
            }
            FiendMode.Away -> {}
        }
        fiendClock += dt
        keeper.update(dt, fiendClock)
        // Where his hoop is in the world (his body is drawn squashed, turned to face her and tilted), and the
        // bag that hangs from it.
        val bx = keeper.hoopX * (1f + fiendSquash * 0.7f) * fiendFace
        val by = KeeperRig.STAND + (keeper.hoopY - KeeperRig.STAND) * (1f - fiendSquash)
        val ct = cos(fiendTilt)
        val st = sin(fiendTilt)
        hoopX = fiendX + bx * ct - by * st
        hoopY = fiendY + bx * st + by * ct
        netBag.update(dt, hoopX, hoopY, fiendClock)
        if (fiendMode == FiendMode.Caught) {
            // she is in the middle of the sack, which swings from the hoop; and she writhes in it
            sack.update(dt, hoopX, capture > 0.95f && !reducedMotion)
            val swing = sack.turn * (PI.toFloat() / 180f)
            netX = hoopX - Sack.DROP * sin(swing)
            netY = hoopY + Sack.DROP * cos(swing)
            netTurn = (swing * 0.8f + sack.side * 0.3f * exp(-sack.sinceKick * 5f)) * capture
        } else { capture = 0f; netTurn = 0f }
    }

    // ---- Background life ------------------------------------------------------------

    /**
     * Up to four sights at a time pass behind the trampolines, a couple of seconds apart. Which ones can
     * appear depends on the zone the camera is in; they take turns, and a rare one is usually passed
     * over. A sight belongs to the sky, not to the screen: it sits in the same layer as the
     * mid-distance clouds ([SIGHT_DEPTH]), so when the view moves it slides past with them instead of
     * travelling along with her. Positions are in view units.
     */
    private fun updateSight(run: Run, dt: Float, viewH: Float, viewW: Float) {
        // how far the view has moved since the last frame (a jump, such as a new run, is not movement)
        val moved = (cam - sightCam).let { if (abs(it) > 400f) 0f else it }
        sightCam = cam
        var k = sights.size - 1
        while (k >= 0) {
            val s = sights[k]
            val spec = Sights.all[s.id]
            s.age += dt
            s.x += s.vx * dt
            s.y += s.vy * dt - moved * SIGHT_DEPTH
            val half = spec.size / 2
            if (s.x > half && s.x < viewW - half && s.y > half && s.y < viewH - half * 0.5f && s.fade > 0.8f) s.inView += dt
            if (!s.counted && s.inView > 1.2f && sightSpotted < 0) { s.counted = true; sightSpotted = Sights.entry(s.id) }
            val gone = s.x < -half - 60f || s.x > viewW + half + 60f || s.y > viewH + half + 200f || s.y < -half - 200f || (s.life > 0f && s.age >= s.life)
            if (gone) sights.removeAt(k)
            k--
        }
        sightWait -= dt
        if (sightWait > 0f || sights.size >= Sights.AT_ONCE || viewW <= 0f || viewH <= 0f) return
        // nothing new appears while she is in a set piece: there is enough to look at
        if (run.pieceAt(run.levelAt(run.player.y)) >= 0) return
        val meters = max(0f, -cam / run.cfg.unitsPerMeter.toFloat())
        val zone = run.zoneIdOfSlot((meters / run.cfg.zoneLengthMeters.toFloat()).toInt())
        val list = Sights.zones[zone]
        val id = list[sightTurn++ % list.size]
        val spec = Sights.all[id]
        // not the one already up there, and a rare one only now and then
        if (sights.any { Sights.entry(it.id) == Sights.entry(id) } || (spec.rare && rand() > 0.35f)) { sightWait = 1.5f; return }
        val half = spec.size / 2
        val right = rand() < 0.5f
        val dir = if (right) 1f else -1f
        // A height of its own: of a few tries, the one furthest from the others. Mostly high in the
        // view, because the climb carries it down and out.
        var band = 0f
        var clear = -1f
        repeat(5) {
            val tryAt = viewH * (0.05f + rand() * 0.5f)
            val gap = sights.minOfOrNull { abs(it.y - tryAt) } ?: Float.MAX_VALUE
            if (gap > clear) { clear = gap; band = tryAt }
        }
        sights += when (spec.motion) {
            SightMotion.Cross -> ActiveSight(id, if (right) -half - 40f else viewW + half + 40f, band, dir * spec.speed, 0f, 0f, rand() * 6f)
            SightMotion.Hang -> ActiveSight(id, viewW * (0.18f + rand() * 0.64f), band, dir * spec.speed, 0f, 22f + rand() * 8f, rand() * 6f)
            SightMotion.Descend -> ActiveSight(id, viewW * (0.2f + rand() * 0.6f), -half - 30f, dir * spec.speed * 0.3f, spec.speed, 0f, rand() * 6f)
            SightMotion.Rise -> ActiveSight(id, viewW * (0.2f + rand() * 0.6f), viewH + half + 30f, dir * spec.speed * 0.4f, -spec.speed * 2.4f, 0f, rand() * 6f)
        }
        sightWait = 2f + rand() * 2.5f
    }

    /** Starts her turning round to face [side] (-1 left, 1 right). Reversing mid-turn carries on from where it was. */
    private fun turnTo(side: Int) {
        turnFrom = drawFace
        face = side
        turnT = if (turnT < 1f) 1f - turnT else 0f
        faceHold = 0f
    }

    // ---- Per-frame update ----------------------------------------------------------

    /**
     * Advances visual state by [dt] real seconds. [px]/[py] are the interpolated player position.
     * [still] holds the camera on the ground floor (the idle scene behind the menus).
     */
    fun update(run: Run, dt: Float, focusY: Float, safeH: Float, viewW: Float, px: Float, py: Float, still: Boolean = false, intent: Int = 0) {
        val playing = run.status == RunStatus.Playing
        val sdt = dt * (if (playing) run.timeScale.toFloat() else 1f)
        time += sdt
        lastFocusY = focusY; lastViewW = viewW

        // Camera: `cam` is the world y shown at the landing line (focusY from the top of the view).
        // It frames the highest landing and rises with her. On a fall it follows early enough that
        // she stays inside the safe area, above the touch controls, with recovery beds in view.
        var target = min(-run.topLevel * run.cfg.gap.toFloat(), py + 40)
        val fallTarget = py - (safeH * FOLLOW_LINE - focusY)
        val following = fallTarget > target
        if (following) target = fallTarget
        if (run.status == RunStatus.Ready || still) target = 0f
        cam += (target - cam) * min(1f, sdt * (if (following) 8f else 3f))

        // Horizontal camera: only pans when the view is narrower than the world (zoomed-in portrait).
        // It leads slightly in the direction of travel and never shows beyond the side walls.
        val worldW = run.cfg.worldWidth.toFloat()
        val targetX = if (viewW >= worldW || run.status == RunStatus.Ready || still) worldW / 2
        else (px + run.player.vx.toFloat() * 0.18f).coerceIn(viewW / 2, worldW - viewW / 2)
        camX += (targetX - camX) * min(1f, dt * 4.5f)
        if (viewW >= worldW) camX = worldW / 2

        val motion = if (reducedMotion) 0f else 1f
        shake = max(0f, shake - dt * 18) * motion
        flash = max(0f, flash - dt * 1.6f) * motion
        bannerT += dt
        bestT += dt
        if (run.status != RunStatus.Paused) updateSight(run, sdt, safeH, viewW)
        updateFiend(run, sdt, px, py)
        chaseFrame += ((if (fiendMode == FiendMode.Chase || fiendMode == FiendMode.Caught) 1f else 0f) - chaseFrame) * min(1f, dt * 1.6f)
        val atPuzzle = run.status != RunStatus.Ready && (run.lifts.any { run.topLevel >= it.level && run.topLevel < it.level + it.gap } || run.seesaws.any { run.topLevel >= it.level && run.topLevel < it.level + it.gap })
        puzzleFrame += ((if (atPuzzle) 1f else 0f) - puzzleFrame) * min(1f, dt * 1.6f)

        val it = beds.entries.iterator()
        while (it.hasNext()) { val v = it.next().value; v.t += sdt; if (v.t > 2.5f) it.remove() }
        if (balloonHits.isNotEmpty()) {
            val hit = balloonHits.entries.iterator()
            while (hit.hasNext()) { val en = hit.next(); en.setValue(en.value + sdt); if (en.value > 2.5f) { balloonSide.remove(en.key); hit.remove() } }
        }

        if (rockHits.isNotEmpty()) {
            val hit = rockHits.entries.iterator()
            while (hit.hasNext()) { val en = hit.next(); en.setValue(en.value + sdt); if (en.value > 1.5f) hit.remove() }
        }
        if (liftHits.isNotEmpty()) {
            val hit = liftHits.entries.iterator()
            while (hit.hasNext()) { val en = hit.next(); en.setValue(en.value + sdt); if (en.value > 2.5f) hit.remove() }
        }
        if (padHits.isNotEmpty()) {
            val hit = padHits.entries.iterator()
            while (hit.hasNext()) { val en = hit.next(); en.setValue(en.value + sdt); if (en.value > 1.5f) hit.remove() }
        }
        // Swinging round a slingshot body she turns with it, head toward the body. The turn follows the
        // swing a little behind, like something being whirled, and when she lets go it carries on round
        // to upright the short way, so her body never snaps from one angle to another.
        val orbit = run.orbitSling
        val swinging = orbit != null && playing
        slungT += dt
        swingBlend += ((if (swinging) 1f else 0f) - swingBlend) * min(1f, dt * 9f)
        if (reducedMotion) swingRot = 0f
        else {
            val full = 2 * PI.toFloat()
            val want = if (swinging) run.orbitAngle.toFloat() - PI.toFloat() / 2 else 0f
            val nearest = want + kotlin.math.round((swingRot - want) / full) * full
            swingRot += (nearest - swingRot) * min(1f, dt * (if (swinging) 12f else 7f))
            if (!swinging && abs(swingRot - nearest) < 0.002f) swingRot = 0f
        }

        // Character: closed-form squash wobble (stable at any frame time), flips, pose selection.
        squashT += dt
        squash = squashAmp * exp(-9 * squashT) * cos(16 * squashT)
        // riding an end of the seesaw down: her knees give as it gives way under her
        rideT = if (run.seesaws.any { it.ride != 0 }) rideT + dt else 0f
        if (rideT > 0f) squash = max(squash, min(0.2f, rideT * 1.6f))
        if (flipDir != 0f) {
            flipT += dt / FLIP_SECONDS
            if (flipT >= 1f) { flipDir = 0f; flipT = 0f; flip = 0f }
            else { val t = flipT.coerceAtLeast(0f); flip = flipDir * 2 * PI.toFloat() * (t * t * (3 - 2 * t)) }
        }
        // Facing follows the player's hand, at once: the moment they steer the other way she starts to
        // turn, even while she is still carried the old way, so she never seems to travel backwards.
        // With no steering she faces the way she is carried (a gust, a fling), once that has lasted a
        // moment. She turns by rotating through drawn three-quarter and front views, not by mirroring.
        // (not while she swings: there her sideways speed changes sign twice a turn)
        val carried = if (run.player.vx > 140) 1 else if (run.player.vx < -140) -1 else 0
        val heading = if (swinging) 0 else if (intent != 0) intent else carried
        faceHold = if (heading != 0 && heading != face) faceHold + dt else 0f
        if (heading != 0 && heading != face && (intent != 0 || faceHold > 0.12f)) turnTo(heading)
        if (turnT < 1f) turnT = min(1f, turnT + dt / TURN_SECONDS)
        drawFace = if (turnT < 0.5f) turnFrom else face
        landT += sdt
        dashT += dt
        // Her pose follows her vertical speed. Swinging, that speed swings from up to down and back every
        // turn, so she holds one stretched pose instead, and eases into it and out of it.
        animVy += (-420f - animVy) * min(1f, dt * 8f) // the pose of a strong rise: arms up, reaching for the body
        val vy = run.player.vy.toFloat() * (1f - swingBlend) + animVy * swingBlend
        // Tuck into the landing pose just before touching a bed, so feet meet the mat.
        // How far the feet are above the nearest bed directly below (while falling).
        var gapToMat = Float.MAX_VALUE
        if (vy > 0 && !swinging) for (b in run.platforms) {
            if (b.ghost || b.broken || !run.solidAt(b, run.time)) continue
            if (abs(px - b.x.toFloat()) < b.w.toFloat() / 2 + 6f) {
                val g = (b.y - run.cfg.playerRadius).toFloat() - py
                if (g > -4f && g < gapToMat) gapToMat = g
            }
        }
        // Twenty-seven jump frames in strict order, so limbs only ever move one way through each phase:
        // timed for the squash and push-off just after a landing, then chosen by vertical speed
        // through the air, with the landing approach driven by distance to the mat.
        val idle = sin(time * 3.2f)
        val diving = vy > 300
        var wanted = when {
            run.status == RunStatus.Ready -> when { idle > 0.5f -> Pose.Rise; idle > -0.5f -> Pose.Ease; else -> Pose.Float }
            landT < 0.025f -> Pose.Sink
            landT < 0.05f -> Pose.Land
            landT < 0.075f -> Pose.Coil
            landT < 0.1f -> Pose.PushOff
            landT < 0.125f -> Pose.Drive
            landT < 0.15f -> Pose.Extend
            gapToMat < 16f -> Pose.Touchdown
            gapToMat < 40f -> Pose.Brace
            gapToMat < 64f -> Pose.Reach
            gapToMat < 88f -> Pose.Upright
            gapToMat < 116f && diving -> Pose.Pullout
            gapToMat < 150f && diving -> Pose.Straighten
            gapToMat < 190f && diving -> Pose.Recover
            else -> airPose(vy)
        }
        // Mid-turn she shows a three-quarter view, then the front view, then three-quarter the other way.
        // Feet-on-the-mat frames are left alone so landings always read clearly.
        val grounded = wanted.ordinal <= Pose.Drive.ordinal || wanted == Pose.Touchdown || wanted == Pose.Brace
        if (turnT < 1f && !grounded) {
            val rising = vy < 60
            if (turnT in 0.18f..0.82f) {
                wanted = if (turnT in 0.38f..0.62f) (if (rising) Pose.TurnFrontRise else Pose.TurnFrontFall)
                else (if (rising) Pose.TurnQuarterRise else Pose.TurnQuarterFall)
            }
        }
        if (wanted != pose) { prevPose = pose; pose = wanted; poseBlend = 0f }
        poseBlend = min(1f, poseBlend + dt * 22)

        // Display position, continuous lean, and the scarf anchored at the back of her neck.
        val ready = run.status == RunStatus.Ready
        displayX = if (ready) run.cfg.spawnX.toFloat() else px + (netX - px) * capture
        displayY = if (ready) -13f - abs(sin(time * 3.2f)) * 26f else py + (netY - py) * capture
        // she leans with her sideways speed, and a touch into the way she is being steered, straight away
        lean += ((if (ready || swinging) 0f else run.player.vx.toFloat() * 0.0003f + intent * 0.045f) - lean) * min(1f, dt * 12f)
        cues(run, dt, vy, gapToMat, px, py, still)
        rig.update(dt, vy, landT, gapToMat, time, if (ready) (sin(time * 3.2f) + 1f) / 2f else -1f, calm = still)
        // The scarf hangs from the back of the neck: the rig's while it is showing, else the painted frame's.
        val torsoRad = rig.angle[Rig.TORSO] * (PI.toFloat() / 180f)
        val nx0 = RigShape.NECK_X - 1.6f - RigShape.PIVOT_X
        val ny0 = RigShape.NECK_Y - RigShape.PIVOT_Y
        val rigNeckX = RigShape.PIVOT_X + nx0 * cos(torsoRad) - ny0 * sin(torsoRad) + 1.8f
        val rigNeckY = RigShape.PIVOT_Y + nx0 * sin(torsoRad) + ny0 * cos(torsoRad)
        val k = min(1f, dt * 24f)
        neckX += ((if (turning) pose.neckX else rigNeckX) - neckX) * k
        neckY += ((if (turning) pose.neckY else rigNeckY) - neckY) * k
        val lx = (neckX - 1.8f) * drawFace
        val rot = bodyTurn
        val ax = displayX + lx * cos(rot) - neckY * sin(rot)
        val ay = displayY + lx * sin(rot) + neckY * cos(rot)
        if (scarfNeedsReset) { scarf.reset(ax, ay); scarfNeedsReset = false }
        scarf.update(dt, ax, ay, run.wind.toFloat(), time, motion)

        if (dashT < 0.35f) {
            ghostTimer -= dt
            if (ghostTimer <= 0) { ghostTimer = 0.035f; ghosts += Ghost(px, py, pose, drawFace, 1f) }
        }
        ghosts.forEach { it.life -= dt * 3.2f }
        ghosts.removeAll { it.life <= 0 }

        if (playing) {
            trail.addLast(TrailPoint(px, py))
            if (trail.size > 26) trail.removeFirst()
        }

        for (q in particles) {
            q.life -= q.decay * dt
            if (q.kind == ParticleKind.Ring) { q.r += (q.maxR - q.r) * min(1f, dt * 7); continue }
            q.x += q.vx * sdt
            q.y += q.vy * sdt
            q.vy += (when (q.kind) { ParticleKind.Dust -> -20f; ParticleKind.Confetti -> 160f; else -> 420f }) * sdt
            q.vx *= exp(-(if (q.kind == ParticleKind.Dust) 3f else 1.2f) * sdt)
            q.rot += q.spin * sdt
        }
        particles.removeAll { it.life <= 0 }
        if (particles.size > 500) particles.subList(0, particles.size - 500).clear()
        popups.forEach { it.life -= dt * 0.9f; it.y -= 34 * dt }
        popups.removeAll { it.life <= 0 }
    }

    /**
     * Works out what she is doing beyond rising and falling (see [RigCues]) and which face she wears.
     * The idle scene behind the menus ([still]) stays calm: no actions, just the odd blink.
     */
    private fun cues(run: Run, dt: Float, vy: Float, gapToMat: Float, px: Float, py: Float, still: Boolean) {
        val c = rig.cues
        c.dashT += dt; c.boostT += dt; c.perfectT += dt; c.cheerT += dt; c.hoopT += dt; c.hangT += dt
        c.netted = capture; c.netKicks = sack.kicks; c.netKickT = sack.sinceKick
        joyT += dt; gritT += dt; scareT += dt
        val k = min(1f, dt * 7f)
        val playing = run.status == RunStatus.Playing && !still

        // a somersault: tucked through the middle of the turn, open at both ends
        c.tuck = if (flipDir != 0f && flipT > 0f) (sin(flipT * PI.toFloat()) * 1.5f).coerceIn(0f, 1f) else 0f

        val level = run.levelAt(py.toDouble())
        val piece = if (playing) run.pieceAt(level) else -1
        val thermal = piece >= 0 && run.pieceKind(piece) == SetPiece.Thermal && !run.isCushion(level)
        c.glide += ((if (thermal) 1f else 0f) - c.glide) * k

        // two levels below her highest landing, still dropping, with no mat under her: she treads the air
        val lost = playing && !thermal && vy > 200f && gapToMat == Float.MAX_VALUE && run.fallDepth >= 2 && c.hangT > 1.4f
        c.panic += ((if (lost) 1f else 0f) - c.panic) * min(1f, dt * 4f)
        if (c.panic < 0.01f) c.panic = 0f

        // her face: the most urgent feeling wins, and it is back to calm a moment later
        val wanted = when {
            c.panic > 0.5f || scareT < 1.2f || capture > 0f -> Expression.Worried
            gritT < 0.7f -> Expression.Determined
            joyT < 1.1f || c.tuck > 0f -> Expression.Joy
            else -> Expression.Calm
        }
        // a new face fades in over the old one; it is only replaced again once that fade has finished
        if (wanted != expression && faceBlend >= 1f) { lastExpression = expression; expression = wanted; faceBlend = 0f }
        faceBlend = min(1f, faceBlend + dt / FACE_FADE)
    }

    /** Where along the bed (from its centre) the last landing was. */
    fun wobbleAlong(index: Int): Float = beds[index]?.along ?: 0f

    /** Visual mat depression for a bed: damped spring after each landing. */
    fun wobble(index: Int): Float {
        val v = beds[index] ?: return 0f
        return v.amp * exp(-4.5f * v.t) * cos(15 * v.t)
    }
}

/**
 * The rig's proportions in world units, measured from the body centre (the collision circle's centre),
 * facing right. Shared by the scarf anchor here and the part drawing in the renderer.
 */
object RigShape {
    /** The torso and everything on it rotate about this point (the hips) when she leans. */
    const val PIVOT_X = -0.9f
    const val PIVOT_Y = 1.5f
    const val NECK_X = -0.7f
    const val NECK_Y = -17.2f
    /** Near (camera-side) shoulder and hip, then the far ones. */
    const val SHOULDER_NEAR_X = -5.1f; const val SHOULDER_NEAR_Y = -12.4f
    const val SHOULDER_FAR_X = 4.2f; const val SHOULDER_FAR_Y = -13.4f
    const val HIP_NEAR_X = -2.4f; const val HIP_FAR_X = 0.6f; const val HIP_Y = 1.5f
    /** Her everyday head (part_head): height in world units and the neck pivot as a fraction of the image. */
    const val HEAD_HEIGHT = 14f
    const val HEAD_PIVOT_X = 0.7f
    const val HEAD_PIVOT_Y = 0.955f
    /**
     * The reaction faces (art/build.mjs, HEADS) share a larger canvas: its height in world units, and
     * where the neck meets the collar as a fraction of it. The build prints the neck position; the
     * pivot sits a little above the bottom of the neck so the collar covers the join.
     */
    const val FACE_HEIGHT = 17.4f
    const val FACE_PIVOT_X = 0.6f
    const val FACE_PIVOT_Y = 0.845f
    const val UPPER_ARM = 12.5f
    const val THIGH = 17.5f
}

/** Scraps of a popped balloon. */
private val POP_COLORS = listOf(Color(0xFFE9A23B), Color(0xFFD9604C), Color(0xFF3FA79A), Color(0xFFF2D9A0))

/** How long one face takes to fade into the next. */
const val FACE_FADE = 0.14f

/** A somersault: how long it takes, and how long after the landing it starts. */
const val FLIP_SECONDS = 0.62f
const val FLIP_WAIT = 0.1f

/** How long a full turn-around takes. */
const val TURN_SECONDS = 0.18f

/** While falling she is kept above this fraction of the safe area (the view minus the controls band). */
const val FOLLOW_LINE = 0.8f

/** The landing line sits at this fraction of the safe area, measured from the top. */
const val FOCUS_LINE = 0.6f
/** How much higher (as a share of the view above the controls) the landing line sits during a chase: in a tall view, and in a short one. */
const val CHASE_FOCUS = 0.14f
const val CHASE_FOCUS_SHORT = 0.26f

/** Caught: how far he lifts her in his net once he has her. */
const val CATCH_LIFT = 8f
/** How long after the catch he sets off with her for somewhere the results card will not cover, and how long the flight takes. */
const val CARRY_AFTER = 0.8f
const val CARRY_SECONDS = 1.3f
/** How far down the view (a share of its height) she hangs in his net once he has carried her up: the top, in the middle. */
const val CARRY_TOP = 0.2f

private fun ease01(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }

object Palette {
    val ink = Color(0xFF23392F)
    val gold = Color(0xFFFFD56B)
    val amber = Color(0xFFE59A2C)
    val teal = Color(0xFF2F9FB0)
    val violet = Color(0xFF8179D4)
    val coral = Color(0xFFE2705A)
    val green = Color(0xFF2F7A62)
    val cream = Color(0xFFF6F4EA)

    fun pickup(kind: PickupKind): Color = when (kind) {
        PickupKind.Spring -> amber
        PickupKind.Dash -> teal
        PickupKind.Bubble -> violet
        PickupKind.Balloon -> coral
    }

    fun pickupName(kind: PickupKind): String = when (kind) {
        PickupKind.Spring -> "CHARGED SPRINGS"
        PickupKind.Dash -> "AIR DASH"
        PickupKind.Bubble -> "SLOW SKY"
        PickupKind.Balloon -> "SAFETY BALLOON"
    }
}

/**
 * How far background life moves on screen for each unit the view moves: the same as the mid-distance
 * clouds (the 0.45 layer of CLOUDS in Renderer.kt), so the two read as one layer of the sky.
 */
const val SIGHT_DEPTH = 0.45f
