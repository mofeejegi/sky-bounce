package app.skybounce.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal fun clamp(v: Double, lo: Double, hi: Double): Double = max(lo, min(hi, v))

/** JavaScript-compatible rounding (half rounds toward +∞), used so scores match the web build. */
internal fun jsRound(v: Double): Int = floor(v + 0.5).toInt()

/** What [Run.seesawContact] returns while she rides an end of the seesaw down: no bounce, and nothing else is touched. */
private const val RIDING = -2
/** How far above a trampoline, a balloon and a hoop she is held after a fall (see [Run.perch]). */
private const val PERCH_BED = 170.0
private const val PERCH_BALLOON = 120.0
private const val PERCH_HOOP = 86.0
/** A rock she is held over still has this many seconds of falling in it when she is let go. */
private const val ROCK_AHEAD = 2.0
/** A blinking mat she is held over is back this long before she is let go. */
private const val BLINK_EARLY = 0.3
/** How near a trampoline's mat the foot of a hailstone counts as on it (a stone falls about 3 units a step). */
private const val HAIL_BITE = 5.0
/** How far below its level the cloud a storm falls out of reaches, as it is drawn: it hides the stones down to there. */
private const val HAIL_VEIL = 130.0
/** Let go after a fall in the Dash, she cannot be hit for this many seconds. */
private const val HAIL_LET_GO = 1.2

/**
 * One run of Sky Bounce: the complete gameplay state plus the rules that advance it.
 * Mirrors web-prototype/src/sim.js and world.js operation-for-operation so both builds stay in lockstep.
 */
class Run(cfg: Config = Config()) {
    /** The rules for this run. Replace with [configure] between runs (upgrades, world, daily seed). */
    var cfg: Config = cfg
        private set
    var status: RunStatus = RunStatus.Ready
    var seed: Long = cfg.seed
        private set
    var time: Double = 0.0
    var platforms: MutableList<Bed> = mutableListOf()
        private set
    val player = Player(cfg.spawnX, cfg.spawnY, 0.0, cfg.spawnVy)
    val prevPlayer = Player(cfg.spawnX, cfg.spawnY, 0.0, 0.0)
    var topLevel = 0
    var peak = 0.0
    var combo = 0
    var bounces = 0
    var pickups = 0
    var rescue = true
    var charged = 0
    var dash = 0
    var slow = 0.0
    /** Safety balloons carried (0..cfg.balloonCap). Each saves one fall past the recovery line. */
    var balloon = 0
    var balloonGrace = 0.0
    var steps = 0L

    /** Stars and keepsakes still in the sky, for the levels currently generated. */
    var stars: MutableList<SkyStar> = mutableListOf()
        private set
    /** Total value of the stars collected or awarded this run (before any rank multiplier). */
    var starCount = 0
    var bestPassed = false
    /** Bit per zone id of the keepsakes picked up this run. */
    var keepsakesFound = 0
    /** Balloons of the balloon fields currently generated. */
    var balloons: MutableList<Balloon> = mutableListOf()
    /** Hoops of the hoop runs currently generated, lowest first. */
    var hoops: MutableList<Hoop> = mutableListOf()
        private set
    /** Bodies of the slingshot runs currently generated, lowest first. */
    var slings: MutableList<Sling> = mutableListOf()
        private set
    /** Rocks of the meteor showers currently generated. */
    var meteors: MutableList<Meteor> = mutableListOf()
        private set
    /** The gales currently generated, lowest first, and how many full sails in a row she has bounced on. */
    var gales: MutableList<Gale> = mutableListOf()
        private set
    var galeRide = 0
        private set
    /** Rising trampolines of the launcher puzzles currently generated. */
    var lifts: MutableList<Lift> = mutableListOf()
    var seesaws: MutableList<Seesaw> = mutableListOf()
        private set
    /**
     * The slingshot body she is swinging round, or null in free flight. While it is set she does not
     * fall or steer: [orbitAngle] (radians, clockwise on screen from the body's right) advances by
     * [orbitDir] and she sits [orbitRadius] from its centre. [orbitWind] (0..1) is how far she is wound up.
     */
    var orbitSling: Sling? = null
        private set
    var orbitAngle = 0.0
        private set
    var orbitDir = 1
        private set
    var orbitRadius = 0.0
        private set
    var orbitWind = 0.0
        private set
    /** Seconds she has been swinging round [orbitSling]. */
    var orbitTime = 0.0
        private set
    // Winding only starts with a press made after she was caught, so a finger already down for steering
    // does not wind her up and fling her the moment it lifts.
    private var orbitArmed = false
    private var orbitWinding = false
    /** Running number of the last set piece she entered (-1 = none yet). */
    var pieceSeen = -1
    /** The level of the last thing she bounced on: a trampoline, a balloon, a hoop, a rock or a slingshot body. */
    var support = 0
    /** True while she is held up after a fall in the Dash (see [DashCatch]): she neither falls nor steers, and the sky goes on round her. */
    var held = false

    // The hail (see [HailRules]). Where every stone is depends only on when the storm began, so a storm is the same for everybody.
    /** The hailstorm that is falling, or null. */
    var hail: HailSpan? = null
        private set
    /** World time at which it began. */
    var hailSince = 0.0
        private set
    /** True once she has come up through its cloud. */
    var hailPassed = false
        private set
    /** Numbers of the stones that have broken. */
    private val hailBroken = HashSet<Int>()
    /** Numbers of the stones that have gone by her while she was stunned: they cannot hit her afterwards either. */
    private val hailMissed = HashSet<Int>()
    /** The cloud of the last storm there was: each happens once. */
    private var hailSeen = -1
    /** The level she was last on when the next storm was looked for: it depends on nothing else. */
    private var hailLooked = -1
    private var hailSafe = -1.0
    /** World time at which she comes round after a hailstone hit her. */
    private var stunUntil = -1.0
    /** The top of the last storm that a stone stunned her in, or -1 if none has in this run. */
    var hailStruck = -1
    /** How much of the time a hailstone stuns her for is left: 1 as it hits, 0 when she is free (see [HailRules]). */
    val stunned: Double get() = if (time >= stunUntil) 0.0 else min(1.0, (stunUntil - time) / (cfg.hail.hailStun * cfg.tempo))
    /** World time until which her dash breaks what hail it meets. */
    var dashUntil = -1.0
        private set

    // The chase. The fiend is a second bouncer: at every moment he is part-way through one bound, from
    // the perch he left (a trampoline, a cloud, the top of a balloon, or thin air on his jetpack) to the next.
    /** The zone slot whose chase is on, or -1 while nobody is after her. */
    var chaseSlot = -1
        private set
    /** The last zone slot whose chase began: each happens once. */
    var chaseSeen = -1
        private set
    /** The middle of his body now and one step ago (world units), and his vertical speed. */
    var chaseX = 0.0
        private set
    var chaseY = 0.0
        private set
    var chasePrevX = 0.0
        private set
    var chasePrevY = 0.0
        private set
    var chaseVy = 0.0
        private set
    /** The level he bounded from and the level he will come down on. */
    var chaseFrom = 0
        private set
    var chaseTo = 0
        private set
    /** Seconds into this bound, and how long it lasts. */
    var chaseT = 0.0
        private set
    var chaseDur = 0.0
        private set
    /** This bound: on his jetpack (more than a level at once, or to or from thin air); aimed at her; thrown back, dazed. */
    var chaseJet = false
        private set
    var chaseLunge = false
        private set
    var chaseDazed = false
        private set
    /** What he will come down on: 0 a trampoline or a cloud, 1 the top of a balloon, 2 thin air. */
    var chaseKind = 0
        private set
    /** The cloud where he gives up. */
    private var chaseLast = 0
    private var chaseX0 = 0.0
    /** Where his feet were when he left for this bound, and where they will be when he comes down (world y). */
    var chaseFeet0 = 0.0
        private set
    private var chaseX1 = 0.0
    var chaseFeet1 = 0.0
        private set
    /** What he left: 0 a trampoline or a cloud, 1 the top of a balloon, 2 thin air. */
    var chaseFromKind = 2
        private set
    private var chaseV = 0.0
    private var chaseG = 0.0
    private var chaseBed = -1
    /** The balloon he is coming down on, if any. */
    private var chaseBalloon: Balloon? = null
    private var perchBalloon: Balloon? = null
    private var perchX = 0.0
    private var perchY = 0.0
    private var perchKind = 0

    // The journey: every world's zones flattened in order. A run starts at its world's first zone and
    // goes round the list, so zone ids are global and the same zone always has the same id.
    private var zoneWorld = IntArray(0)
    private var zoneNames: List<String> = emptyList()
    private var worldFirstZone = IntArray(0)
    /** The balloon fields a gale takes the place of, lowest first, looked out one world after another, and the first zone slot not looked at yet. */
    private val galePieces = ArrayList<Int>()
    private var galesTo = 0

    init {
        buildJourney()
        reset()
    }

    /** Swaps the rules and starts over in the Ready state. */
    fun configure(cfg: Config) {
        this.cfg = cfg
        buildJourney()
        reset()
        status = RunStatus.Ready
    }

    private fun buildJourney() {
        val names = ArrayList<String>()
        val worlds = ArrayList<Int>()
        worldFirstZone = IntArray(cfg.worlds.size)
        cfg.worlds.forEachIndexed { w, spec ->
            worldFirstZone[w] = names.size
            for (z in spec.zones) { names += z; worlds += w }
        }
        zoneNames = names
        zoneWorld = worlds.toIntArray()
        galePieces.clear(); galesTo = 0
    }

    fun reset() {
        seed = cfg.seed
        time = 0.0
        platforms = mutableListOf()
        player.x = cfg.spawnX; player.y = cfg.spawnY; player.vx = 0.0; player.vy = cfg.spawnVy
        prevPlayer.x = cfg.spawnX; prevPlayer.y = cfg.spawnY
        topLevel = 0
        peak = -cfg.spawnY / cfg.unitsPerMeter
        combo = 0; bounces = 0; pickups = 0
        rescue = true; charged = 0; dash = 0; slow = 0.0
        balloon = 0; balloonGrace = 0.0; steps = 0
        stars = mutableListOf(); starCount = 0; bestPassed = false; keepsakesFound = 0
        balloons = mutableListOf(); hoops = mutableListOf(); pieceSeen = -1
        slings = mutableListOf(); meteors = mutableListOf(); lifts = mutableListOf(); seesaws = mutableListOf()
        gales = mutableListOf(); galeRide = 0
        orbitSling = null; orbitAngle = 0.0; orbitDir = 1; orbitRadius = 0.0; orbitWind = 0.0; orbitTime = 0.0
        orbitArmed = false; orbitWinding = false
        chaseSlot = -1; chaseSeen = -1; chaseX = 0.0; chaseY = 0.0; chasePrevX = 0.0; chasePrevY = 0.0; chaseVy = 0.0
        chaseFrom = 0; chaseTo = 0; chaseT = 0.0; chaseDur = 0.0; chaseJet = false; chaseLunge = false; chaseDazed = false; chaseKind = 0; chaseBalloon = null; perchBalloon = null
        support = 0; held = false
        hail = null; hailSince = 0.0; hailPassed = false; hailBroken.clear(); hailMissed.clear(); hailSeen = -1; hailLooked = -1; hailSafe = -1.0; stunUntil = -1.0; hailStruck = -1; dashUntil = -1.0
        // A head start still generates every bed from the ground up, so the layout is the same one.
        for (i in 0 until max(cfg.initialBeds, cfg.startLevel + cfg.bedsAhead + 1)) generateBed(i)
        player.vy = cfg.spawnVy * cfg.worlds[worldAt(0)].launch
        if (cfg.startLevel > 0) {
            topLevel = cfg.startLevel
            support = topLevel
            maintainWindow()
            val bed = platforms.first { it.i == topLevel }
            player.x = bed.x; player.y = bed.y + cfg.spawnY
            player.vy = cfg.spawnVy * cfg.worlds[bed.world].launch
            prevPlayer.x = player.x; prevPlayer.y = player.y
            peak = -player.y / cfg.unitsPerMeter
        }
    }

    fun start(events: MutableList<GameEvent> = mutableListOf()): MutableList<GameEvent> {
        reset()
        status = RunStatus.Playing
        events += GameEvent.Started
        return events
    }

    fun togglePause(events: MutableList<GameEvent> = mutableListOf()): MutableList<GameEvent> {
        when (status) {
            RunStatus.Playing -> { status = RunStatus.Paused; events += GameEvent.Paused }
            RunStatus.Paused -> { status = RunStatus.Playing; events += GameEvent.Resumed }
            else -> {}
        }
        return events
    }

    // ---- Derived values ---------------------------------------------------

    val altitudeMeters: Int get() = max(0, jsRound(-player.y / cfg.unitsPerMeter))
    val score: Int get() = jsRound(peak)
    val dangerLineY: Double get() = below(cfg.fallLevels)
    val deathCenterY: Double get() = dangerLineY + cfg.playerRadius
    val fallDepth: Int get() {
        if (galeOfFall() == null) return clamp(floor(player.y / cfg.gap + topLevel), 0.0, cfg.fallLevels.toDouble()).toInt()
        var n = 0
        while (n < cfg.fallLevels && player.y >= below(n + 1)) n++
        return n
    }
    /** The gale a fall from her best landing would go through, if there is one: its rows count as levels there (see [Gale.stepOf]). */
    private fun galeOfFall(): Gale? {
        for (g in gales) if (topLevel >= g.first && topLevel < g.last + cfg.fallLevels) return g
        return null
    }
    /** The height [n] levels below her best landing. */
    private fun below(n: Int): Double = galeOfFall()?.let { it.heightOf(it.stepOf(topLevel) - n) } ?: ((n - topLevel) * cfg.gap)
    val timeScale: Double get() = cfg.tempo * (if (slow > 0) cfg.slowFactor else 1.0)
    /** Seconds since the start by the watch: [time] is the sky's own, which runs [Config.tempo] times as fast. */
    val clock: Double get() = time / cfg.tempo
    val wind: Double get() = windAt(player.x, player.y, time)

    /** The wind on someone at ([x], [y]) going sideways at [vx], at world time [t]: in a gale its gusts, and elsewhere the breeze of the level. */
    internal fun windAt(x: Double, y: Double, t: Double, vx: Double = 0.0): Double =
        galeAt(y)?.windAt(x, y, t, vx) ?: levelAt(y).let { windFor(cfg.worlds[worldAt(it)], t, tier(it)) }

    /**
     * Crosswind at world time [t] for someone in a level of [tier]: the v0.2 breeze above
     * windFromLevel, stronger with every tier and gusting in the higher ones, plus the world's own
     * wind and gusts.
     */
    internal fun windFor(spec: WorldSpec, t: Double, tier: Int = 0): Double {
        var w = if (topLevel >= cfg.windFromLevel) sin(t * cfg.windRate) * (cfg.windAmp + cfg.tierWind * min(tier, cfg.tierWindCap)) else 0.0
        if (tier >= cfg.tierGustFrom) w += sin(t * cfg.windRate * 2.9 + 1.7) * cfg.tierGust * (min(tier, cfg.tierWindCap) - cfg.tierGustFrom + 1)
        if (spec.wind != 0.0) w += sin(t * cfg.windRate) * spec.wind + sin(t * cfg.windRate * 2.9 + 1.7) * spec.gust
        return w
    }

    /** How many zone gates lie below landing level [i] in this run: the sky is harder with each (0 with tiers off). */
    fun tier(i: Int): Int = if (cfg.tiers) zoneSlot(i) else 0

    /** The trampoline level whose band contains world height [y]. */
    fun levelAt(y: Double): Int = max(0, floor(-y / cfg.gap).toInt())
    /** How many zone gates lie below a landing level: one zone per cfg.zoneLengthMeters of altitude. */
    fun zoneSlot(level: Int = topLevel): Int = floor(max(0, level) * cfg.gap / cfg.unitsPerMeter / cfg.zoneLengthMeters).toInt()
    /** Global zone id (index into every world's zones, flattened) for a landing level. */
    fun zoneId(level: Int = topLevel): Int = (worldFirstZone[cfg.startWorld] + zoneSlot(level)) % zoneWorld.size
    fun worldAt(level: Int = topLevel): Int = zoneWorld[zoneId(level)]
    fun zoneName(level: Int = topLevel): String = zoneNames[zoneId(level)]
    /** Global zone id and world for the n-th zone of this run (0 = where it starts). */
    fun zoneIdOfSlot(slot: Int): Int = (worldFirstZone[cfg.startWorld] + max(0, slot)) % zoneWorld.size
    fun worldOfZone(zone: Int): Int = zoneWorld[zone]
    val zoneCount: Int get() = zoneWorld.size
    /** The first trampoline level inside zone slot [slot]. */
    fun slotStartLevel(slot: Int): Int {
        var i = ceil(slot * cfg.zoneLengthMeters * cfg.unitsPerMeter / cfg.gap).toInt()
        while (zoneSlot(i) < slot) i++
        while (i > 0 && zoneSlot(i - 1) >= slot) i--
        return i
    }

    /**
     * The set piece that owns landing level [i], as its running number (0 is the first of the run),
     * or -1 for ordinary trampoline levels.
     */
    fun pieceAt(i: Int): Int {
        if (!cfg.setPieces || i < 0) return -1
        val slot = zoneSlot(i)
        val off = i - slotStartLevel(slot)
        for (k in cfg.pieces.indices) {
            val spec = cfg.pieces[k]
            val from = spec.offsetIn(slot)
            if (off >= from && off < from + spec.levelsIn(slot)) return slot * cfg.pieces.size + k
        }
        return -1
    }
    fun pieceSpec(piece: Int): PieceSpec = cfg.pieces[piece % cfg.pieces.size]
    fun pieceKind(piece: Int): SetPiece {
        val kind = plannedKind(piece)
        if (kind == SetPiece.Balloons && galeNumber(piece) >= 0) return SetPiece.Gale
        // slingshot runs are switched off for now (cfg.slingRuns): a hoop run stands in for one
        return if (kind == SetPiece.Slings && !cfg.slingRuns) SetPiece.Hoops else kind
    }
    private fun plannedKind(piece: Int): SetPiece = pieceSpec(piece).let { if ((piece / cfg.pieces.size) % 2 == 1) it.odd else it.kind }
    fun pieceFirstLevel(piece: Int): Int = (piece / cfg.pieces.size).let { slotStartLevel(it) + pieceSpec(piece).offsetIn(it) }
    fun pieceLevels(piece: Int): Int = pieceSpec(piece).levelsIn(piece / cfg.pieces.size)
    /** True for the last level of a set piece, which carries its cloud cushion. */
    fun isCushion(i: Int): Boolean {
        val piece = pieceAt(i)
        return piece >= 0 && i == pieceFirstLevel(piece) + pieceLevels(piece) - 1
    }
    /** True where rising air replaces gravity: the levels of a thermal below its cushion. */
    fun inThermal(y: Double): Boolean {
        val level = levelAt(y)
        val n = pieceAt(level)
        return n >= 0 && pieceKind(n) == SetPiece.Thermal && !isCushion(level)
    }

    // ---- Gales ---------------------------------------------------------------------

    /** Which gale of the run (0 is its first) is in the place of balloon field [piece], or -1: see [GaleRules]. */
    fun galeNumber(piece: Int): Int {
        if (!cfg.gale.gales || !cfg.setPieces) return -1
        val count = cfg.pieces.size
        while (piece / count >= galesTo) {
            val from = galesTo
            val zones = cfg.worlds[worldOfZone(zoneIdOfSlot(from))].zones.size
            galesTo += zones
            // (never the field the Keeper chases her through)
            val fields = (from until galesTo).flatMap { slot -> cfg.pieces.indices.filter { !(chaseIn(slot) && it == cfg.chasePiece) }.map { slot * count + it } }
                .filter { plannedKind(it) == SetPiece.Balloons }.sortedBy { pieceFirstLevel(it) }
            val early = if (zones < cfg.gale.galeLong) emptyList() else cfg.gale.galeEarly.mapNotNull { z -> fields.filter { it / count == from + z }.getOrNull(1) }
            galePieces += (early + listOfNotNull(fields.lastOrNull())).distinct().sorted()
        }
        return galePieces.indexOf(piece)
    }

    /** The gale at height [y], or null. */
    fun galeAt(y: Double): Gale? {
        for (g in gales) if (g.holds(y)) return g
        return null
    }

    /** One step of the gales: her arrival, which their gusts are counted from, and the sails. */
    private fun moveGales(dt: Double) {
        for (g in gales) {
            if (g.began < 0 && player.y < g.foot) g.began = time
            g.step(time, dt)
        }
    }

    // ---- The launcher puzzle -------------------------------------------------------

    /** True for a cloud that carries the launcher puzzle (see [LiftRules]). */
    fun liftCloud(i: Int): Boolean {
        if (!cfg.lifts) return false
        val piece = pieceAt(i)
        return piece >= 0 && isCushion(i) && (piece % cfg.pieces.size) in cfg.liftPieces
    }
    /** How many levels above the puzzle cloud at [cloud] the first trampoline is: it depends on how high the cloud is. */
    fun liftGapOf(cloud: Int): Int = cfg.liftGapFor(cloud * cfg.gap / cfg.unitsPerMeter)
    /** True for the empty levels above such a cloud. */
    fun liftGapAt(i: Int): Boolean {
        for (j in 1 until cfg.liftGapMax) if (liftCloud(i - j)) return j < liftGapOf(i - j)
        return false
    }
    /** The puzzle cloud that level [i] is the first trampoline above, or -1. */
    fun liftTopOf(i: Int): Int {
        for (j in 1..cfg.liftGapMax) if (liftCloud(i - j)) return if (j == liftGapOf(i - j)) i - j else -1
        return -1
    }
    /** True for the first trampoline above such a cloud: always a plain one, and always there. */
    fun liftTop(i: Int): Boolean = liftTopOf(i) >= 0

    /** How far above its cloud the mat of [l] is, [t] seconds after its launch (negative: resting). */
    fun liftHeight(l: Lift, t: Double): Double {
        val rest = cfg.liftRest
        if (t < 0) return rest
        if (t < cfg.liftRise) {
            val u = 1.0 - t / cfg.liftRise
            return rest + (l.top - rest) * (1.0 - u * u)
        }
        return max(rest, l.top - l.sink * (t - cfg.liftRise))
    }

    /**
     * Stands the three trampolines and their launchers on the cloud at [level]: launcher, trampoline,
     * launcher, trampoline, launcher, trampoline in a row, [Config.liftPitch] apart, each launcher close
     * beside its own trampoline. The row runs toward the side the first trampoline above (at [topX]) is
     * on, so the last trampoline of the row (place 2) is within a hop of it, and the first trampoline
     * (place 0) is one long bounce back from the last launcher.
     */
    private fun generateLifts(level: Int, topX: Double) {
        val c = cfg
        // the trampolines sink as slowly, against her bounces, in a light world as in a heavy one
        val here = c.worlds[worldAt(level)]
        val sink = c.liftSink * min(1.0, here.gravity / here.launch)
        val span = 2 * c.liftPitch + c.liftPadAside + c.liftPadWidth / 2 + c.liftWidth / 2
        val first = (c.worldWidth - span) / 2 + c.liftPadWidth / 2
        val mirrored = topX < c.worldWidth / 2
        val gap = liftGapOf(level)
        val top = c.liftHeightFor(level * c.gap / c.unitsPerMeter) * c.gap
        for (k in 0..2) {
            val pad = first + k * c.liftPitch
            val x = pad + c.liftPadAside
            lifts += Lift(level, k, gap, if (mirrored) c.worldWidth - x else x, if (mirrored) c.worldWidth - pad else pad, c.liftWidth, top, sink, c.liftRest)
        }
    }

    // ---- The seesaw puzzle ---------------------------------------------------------

    /** True for a puzzle cloud that carries the seesaw (see [SeesawRules]); the others carry the launcher puzzle. */
    fun seesawCloud(i: Int): Boolean = cfg.seesaws && liftCloud(i) &&
        (if (cfg.seesawPieces.isEmpty()) zoneSlot(i) % cfg.seesawEvery == cfg.seesawTurn else pieceAt(i) % cfg.pieces.size in cfg.seesawPieces)

    /** Which end of [s] the point [x] is over: 1 the rock's, -1 hers. */
    fun seesawSide(s: Seesaw, x: Double): Int = if ((x - s.x) * s.rockSide >= 0) 1 else -1
    /** How far along the plank from the pivot [x] counts as: never nearer than [SeesawRules.seesawInner]. */
    fun seesawReach(s: Seesaw, x: Double): Double = clamp(abs(x - s.x), cfg.seesawInner, cfg.seesawHalf)
    /** How far above the cloud the top of the plank is at [x], with the plank tilted [a]. */
    fun seesawHeight(s: Seesaw, x: Double, a: Double = s.a): Double =
        cfg.seesawPivot - cfg.seesawSwing * (seesawReach(s, x) / cfg.seesawHalf) * a * seesawSide(s, x)
    /** How far above the cloud the rock's end of the plank is, where the rock sits, with the plank tilted [a]. */
    fun seesawRockRest(a: Double): Double = cfg.seesawPivot - cfg.seesawSwing * cfg.seesawRockAt * a
    /** The speed a hop off the plank at [x] leaves with, in a world whose plain bounce leaves with [plain]: least near the pivot, a plain bounce at the tip. */
    fun seesawHop(s: Seesaw, x: Double, plain: Double): Double =
        plain * (cfg.seesawSoft + (1 - cfg.seesawSoft) * (seesawReach(s, x) - cfg.seesawInner) / (cfg.seesawHalf - cfg.seesawInner))

    /**
     * Stands the seesaw on the cloud at [level], with her half of the plank under the first trampoline
     * above (at [topX]) and the rock's end toward the middle of the sky.
     */
    private fun generateSeesaw(level: Int, topX: Double) {
        val c = cfg
        val here = c.worlds[worldAt(level)]
        val rockSide = if (topX < c.worldWidth / 2) 1 else -1
        val x = clamp(topX + rockSide * c.seesawHalf / 2, c.seesawHalf + 24, c.worldWidth - c.seesawHalf - 24)
        // the rock's time in the air: a different one for every seesaw, as a share of a plain bounce's in that world
        val air = 2 * c.launchNormal * here.launch / (c.gravity * here.gravity)
        val flight = air * (c.seesawFlightMin + (c.seesawFlightMax - c.seesawFlightMin) * hash01(level, 41))
        seesaws += Seesaw(level, x, rockSide, liftGapOf(level), flight, seesawRockRest(1.0))
    }

    /** Moves the rock and the plank of every seesaw on by [dt]. */
    private fun moveSeesaws(dt: Double, events: MutableList<GameEvent>) {
        val c = cfg
        for (s in seesaws) {
            s.prevA = s.a
            if (!s.rockFly) {
                // with nobody riding it, the rock's weight settles its end back down
                if (s.ride == 0 && s.a < 1.0) s.a = min(1.0, s.a + c.seesawSettle * dt)
                s.rockH = seesawRockRest(s.a)
                continue
            }
            val g = c.gravity * c.worlds[worldAt(s.level)].gravity
            s.rockV -= g * dt
            s.rockH += s.rockV * dt
            val rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf
            if (s.rockRide) {
                // riding its end down: the plank follows the rock, and her end swings up
                val k = (c.seesawPivot - s.rockH) / (c.seesawSwing * c.seesawRockAt)
                if (k < 1.0) { s.a = max(s.a, k); continue }
                s.a = 1.0; s.rockRide = false; s.rockFly = false; s.rockV = 0.0; s.rockH = seesawRockRest(1.0); s.landedAt = time
                events += GameEvent.SeesawRock(rockX, -s.level * c.gap - s.rockH, s.level, true)
            } else if (s.rockV < 0.0 && s.rockH <= seesawRockRest(s.a)) {
                if (s.a < 1.0 && s.ride != 1) { s.rockRide = true; s.ride = 0 }
                else {
                    // its end is already down (or she is pushing it down): it just lands
                    s.rockFly = false; s.rockV = 0.0; s.rockH = seesawRockRest(s.a); s.landedAt = time
                    events += GameEvent.SeesawRock(rockX, -s.level * c.gap - s.rockH, s.level, false)
                }
            }
        }
    }

    /**
     * Her on a seesaw this step. Returns the level a bounce or a throw counts as, [RIDING] while she
     * rides an end down (she touches nothing else), or -1.
     */
    private fun seesawContact(oy: Double, events: MutableList<GameEvent>): Int {
        val c = cfg
        val p = player
        val r = c.playerRadius
        for (s in seesaws) {
            if (abs(p.x - s.x) > c.seesawHalf + c.edgeTolerance) { s.ride = 0; continue }
            val plane = -s.level * c.gap
            val sd = seesawSide(s, p.x)
            val feet = plane - (p.y + r)
            val was = plane - (oy + r)
            val spec = c.worlds[worldAt(s.level)]
            val keep = if (spec.grip >= 0) spec.grip else c.tangentRetention
            val low = c.seesawPivot - c.seesawSwing * seesawReach(s, p.x) / c.seesawHalf
            if (s.ride != 0) {
                if (sd != s.ride) { s.ride = 0; continue }
                // how far down she has pushed this end: -1 at the top, 1 at the bottom
                val k = (c.seesawPivot - feet) / (c.seesawSwing * seesawReach(s, p.x) / c.seesawHalf)
                if (k < 1.0) { s.a = sd * max(-1.0, k); return RIDING }
                // the bottom: she springs off, and the rock on the other end is thrown up
                s.a = sd.toDouble(); s.ride = 0
                val tossed = sd == -1 && !s.rockFly
                if (tossed) {
                    s.rockFly = true; s.rockRide = false; s.rockH = seesawRockRest(-1.0); s.tossedAt = time
                    s.rockV = c.gravity * spec.gravity * s.flight / 2
                }
                val speed = seesawHop(s, p.x, c.launchNormal * spec.launch)
                seesawSpring(s, plane - low, speed, keep)
                events += GameEvent.SeesawBounce(p.x, plane - low, s.level, abs(p.x - s.x), true, tossed, speed)
                return s.level
            }
            val h = seesawHeight(s, p.x)
            val before = seesawHeight(s, p.x, s.prevA)
            // she was above the plank a step ago and is at or under it now: it met her feet
            if (was < before - c.contactSlop || feet > h) continue
            if (s.rockRide && sd == -1) {
                // (already thrown by this swing: the plank only keeps her on top of it as it comes up behind her)
                if (s.thrownAt >= s.tossedAt) { p.y = min(p.y, plane - h - r - c.contactSlop); continue }
                // the rock is swinging her end up: thrown, harder the earlier in the swing it meets her
                val u = (s.a + 1) / 2
                val q = if (u <= c.seesawClean) 1.0 else 1 - (1 - c.seesawWeak) * (u - c.seesawClean) / (1 - c.seesawClean)
                val speed = sqrt(q * 2 * c.gravity * spec.gravity * (s.gap + c.seesawOver) * c.gap)
                s.thrownAt = time; s.quality = q
                seesawSpring(s, plane - h, speed, keep)
                events += GameEvent.SeesawThrown(p.x, plane - h, s.level, q, speed)
                return s.level
            }
            if (p.vy <= 0.0) continue
            if (s.a * sd >= 1.0) {
                // this end is down and at rest: a hop, small near the pivot and a plain bounce at the tip
                val speed = seesawHop(s, p.x, c.launchNormal * spec.launch)
                seesawSpring(s, plane - h, speed, keep)
                events += GameEvent.SeesawBounce(p.x, plane - h, s.level, abs(p.x - s.x), false, false, speed)
                return s.level
            }
            // a raised end gives way under her: she rides it down
            if (s.rockRide) continue
            s.ride = sd
            s.a = sd * max(-1.0, min(1.0, (c.seesawPivot - feet) / (c.seesawSwing * seesawReach(s, p.x) / c.seesawHalf)))
            return RIDING
        }
        return -1
    }

    /** Leaves the plank of [s] from the surface at [y] at [speed]: like the cloud's bounce, it keeps her chain and her charge. */
    private fun seesawSpring(s: Seesaw, y: Double, speed: Double, keep: Double) {
        val c = cfg
        val p = player
        p.y = y - c.playerRadius - c.contactSlop
        p.vy = -speed
        p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx)
        rescue = true
        bounces++
        support = s.level
    }

    /** The seesaw whose rock is coming down on her now, if there is one. */
    private fun seesawUnder(): Seesaw? {
        val c = cfg
        val p = player
        for (s in seesaws) {
            if (!s.rockFly || s.rockV >= 0.0) continue
            val rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf
            if (abs(p.x - rockX) > c.seesawRock + c.playerRadius * 0.6) continue
            val feet = -s.level * c.gap - (p.y + c.playerRadius)
            if (s.rockH > feet && s.rockH < feet + c.seesawTall) return s
        }
        return null
    }

    private fun moveLifts(dt: Double) {
        for (l in lifts) {
            l.prevH = l.h
            if (l.t < 0) continue
            l.t += dt
            l.h = liftHeight(l, l.t)
            if (l.t >= cfg.liftRise && l.h <= cfg.liftRest) { l.t = -1.0; l.h = cfg.liftRest }
        }
    }

    /**
     * Her landing on a launcher or on a rising trampoline this step, if there is one. Returns the level
     * the bounce counts as, or -1.
     */
    private fun liftContact(oy: Double, dt: Double, events: MutableList<GameEvent>): Int {
        val c = cfg
        val p = player
        if (p.vy <= 0.0) return -1
        val r = c.playerRadius
        for (l in lifts) {
            val plane = -l.level * c.gap
            val spec = c.worlds[worldAt(l.level)]
            val keep = if (spec.grip >= 0) spec.grip else c.tangentRetention
            // the launcher: a plain bounce, like the cloud's, and its trampoline is thrown up if it is resting
            val padY = plane - c.liftPadHeight
            if (abs(p.x - l.padX) < c.liftPadWidth / 2 + c.edgeTolerance && oy + r <= padY + c.contactSlop && p.y + r >= padY) {
                p.y = padY - r - c.contactSlop
                p.vy = -c.launchNormal * spec.launch
                p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx)
                rescue = true
                bounces++
                support = l.level
                val launched = l.t < 0
                if (launched) l.t = 0.0
                l.pressedAt = time
                events += GameEvent.LiftPad(l.padX, padY, l.level, l.k, launched)
                return l.level
            }
            // its trampoline, wherever it is: the crossing is measured against where the mat was a step ago
            val my = plane - l.h
            val before = plane - l.prevH
            if (abs(p.x - l.x) >= l.w / 2 + c.edgeTolerance) continue
            if (oy + r > before + c.contactSlop || p.y + r < my || p.vy <= (my - before) / dt) continue
            val along = p.x - l.x
            val perfect = abs(along) < l.w * c.perfectFraction
            combo = if (perfect) combo + 1 else 0
            val isCharged = charged > 0
            if (isCharged) charged--
            val base = if (isCharged) c.launchCharged else c.launchNormal
            val speed = (base + min(combo, c.comboCap) * c.comboLift) * spec.launch
            p.y = my - r - c.contactSlop
            p.vy = -speed
            p.vx = clamp(p.vx * keep, -c.launchMaxVx, c.launchMaxVx)
            rescue = true
            bounces++
            // The recovery line follows her up them only as far as the level under the cloud, so the
            // cloud always catches a fall from one (and a safety balloon is not spent on the way down).
            // (Where a fall never ends the run, no further than keeps the cloud from being cleared away under her.)
            val on = min(levelAt(my), l.level + min(c.fallLevels, c.bedsBehind - 1) - 1)
            support = on
            val bonus = if (perfect) min(combo, c.comboCap) else 0
            starCount += bonus
            events += GameEvent.LiftBounce(p.x, my, on, l.k, along, perfect, combo, isCharged, speed, bonus)
            return on
        }
        return -1
    }

    // ---- The chase ----------------------------------------------------------------

    /** True for a zone slot in which the fiend comes after her. */
    fun chaseIn(slot: Int): Boolean = cfg.chases && cfg.setPieces && slot >= cfg.chaseFirst && (slot - cfg.chaseFirst) % cfg.chaseEvery == 0
    /** The level whose landing sets him off in zone slot [slot], and the cloud where he gives up. */
    fun chaseFirstLevel(slot: Int): Int = pieceFirstLevel(slot * cfg.pieces.size + cfg.chasePiece) - cfg.chaseRunUp
    fun chaseLastLevel(slot: Int): Int = (slot * cfg.pieces.size + cfg.chasePiece).let { pieceFirstLevel(it) + pieceLevels(it) - 1 }
    /**
     * His pace in the chase of zone slot [slot]: quicker with each chase of a run, up to a limit. In the
     * no-boost mode, where she has nothing to pull away from him with, it stays what it is in the first.
     */
    fun chasePaceIn(slot: Int): Double = if (!cfg.boost) cfg.chasePace else min(cfg.chasePaceMax, cfg.chasePace + cfg.chasePaceStep * ((slot - cfg.chaseFirst) / cfg.chaseEvery))
    val chasing: Boolean get() = chaseSlot >= 0
    /** The set piece (its running number) whose chase she is in on landing level [level], or -1: from its run-up to under the cloud at its top. */
    fun chaseAt(level: Int): Int {
        if (!cfg.chases || !cfg.setPieces) return -1
        val slot = zoneSlot(level)
        val fields = cfg.chaseFields.ifEmpty { if (chaseIn(slot)) listOf(cfg.chasePiece) else return -1 }
        for (k in fields) {
            val piece = slot * cfg.pieces.size + k
            val first = pieceFirstLevel(piece)
            if (level >= first - cfg.chaseRunUp && level < first + pieceLevels(piece) - 1) return piece
        }
        return -1
    }
    /** How far his body is from hers, in world units (only meaningful while [chasing]). */
    val chaseGap: Double get() = hypot(player.x - chaseX, player.y - chaseY)

    /**
     * Finds where he comes down at [level], into perchX, perchY (where his feet will be) and perchKind:
     * on its trampoline or cloud; failing that on top of the balloon there that is nearest to [near];
     * failing that on thin air, as near to [near] as he can get from [from].
     */
    private fun findPerch(level: Int, near: Double, from: Double) {
        val c = cfg
        val reach = clamp(clamp(near, from - c.chaseAir, from + c.chaseAir), c.xMin, c.xMax)
        perchBalloon = null
        val bed = platforms.firstOrNull { it.i == level }
        if (bed != null && !bed.ghost && !bed.broken) {
            perchKind = 0
            perchX = if (bed.type == BedType.Cushion) reach else bed.x
            perchY = bed.y
            return
        }
        var best: Balloon? = null
        for (b in balloons) if (!b.popped && b.level == level && (best == null || abs(b.x - near) < abs(best.x - near))) best = b
        if (best != null) {
            perchKind = 1
            perchBalloon = best
            perchX = best.x
            perchY = best.y - c.balloonRadius
            return
        }
        perchKind = 2
        perchX = reach
        perchY = -level * c.gap
    }

    /**
     * Sets him off on a bound from ([x0], [feet0]) on level [from] to level [to]. He leaves at the speed of
     * a plain bounce when that will carry him there, a charged one when it will not, and a leap on his
     * jetpack beyond that; [dazed], he is merely thrown. The bound then takes as long as that arc takes
     * under the gravity of the world he is in, as a bounce of hers would, divided by his pace in this chase ([chasePaceIn]).
     */
    private fun bound(x0: Double, feet0: Double, from: Int, to: Int, lunge: Boolean, dazed: Boolean, fromKind: Int, events: MutableList<GameEvent>) {
        val c = cfg
        findPerch(to, player.x, x0)
        val spec = c.worlds[worldAt(max(0, to))]
        // his pace: the same arcs, as high as hers, run that many times as fast (a throw is not hurried)
        val pace = if (dazed) 1.0 else chasePaceIn(chaseSlot)
        val g = c.gravity * spec.gravity * pace * pace
        val rise = feet0 - perchY
        var v = (if (dazed) c.chaseThrowVy else c.launchNormal) * spec.launch * pace
        if (!dazed && v * v / (2 * g) < rise + c.chaseClear) v = c.launchCharged * spec.launch * pace
        if (!dazed && v * v / (2 * g) < rise + c.chaseClear) v = c.chaseLeap * spec.launch * pace
        // (further than any leap, which only the Dash asks of him: as hard a burn as it takes)
        if (!dazed && v * v / (2 * g) < rise + c.chaseClear) v = sqrt(2 * g * (rise + c.chaseClear))
        chaseDur = v / g + sqrt(2 * max(0.0, v * v / (2 * g) - rise) / g)
        chaseX0 = x0; chaseFeet0 = feet0; chaseX1 = perchX; chaseFeet1 = perchY; chaseV = v; chaseG = g
        chaseFrom = from; chaseTo = to; chaseT = 0.0
        chaseBed = if (perchKind == 0 && !lunge) to else -1
        chaseBalloon = if (lunge) null else perchBalloon
        chaseLunge = lunge
        chaseDazed = dazed
        chaseJet = !dazed && (perchKind == 2 || fromKind == 2 || abs(to - from) > 1)
        chaseKind = perchKind
        chaseFromKind = fromKind
        events += GameEvent.ChaseBound(x0, feet0, from, to, fromKind, chaseJet)
    }

    /** Where his body is, [chaseT] seconds into the bound. */
    private fun placeChaser() {
        val c = cfg
        // a trampoline he is coming down on may be moving: he follows it; aimed at her, he follows her
        if (chaseBed >= 0) platforms.firstOrNull { it.i == chaseBed }?.let { if (it.type != BedType.Cushion) chaseX1 = it.x }
        if (chaseLunge) chaseX1 = clamp(player.x, c.wallMargin, c.worldWidth - c.wallMargin)
        val t = min(chaseT, chaseDur)
        chaseX = chaseX0 + (chaseX1 - chaseX0) * (t / chaseDur)
        chaseVy = -chaseV + chaseG * t
        chaseY = chaseFeet0 - chaseV * t + chaseG * t * t / 2 - c.chaseStand
    }

    /**
     * One step of the chase. It starts when she lands on its first level: he comes up on his jetpack
     * to [Config.chaseLead] levels below her, and that head start is all she gets. From then on he never
     * wastes a bounce: every time he comes down he goes up a level, whatever she is doing, until he is on
     * her level, and then he goes for her (if she has fallen past him he comes down after her). A balloon
     * he comes down on bursts under him. Where there is nothing to come down on (a missing level, a mat
     * that has gone, a balloon she burst first) he has missed, and his jetpack carries him. Touching her
     * ends the run, safety balloon or not: a balloon is for falls only (with [Config.chaseBalloonSaves] on
     * he bursts one instead and is thrown back). It ends at the cloud.
     *
     * In the Dash he has places of his own on the course ([ChaseRules.chaseFields]). He keeps closer there, so
     * close that he is in view all the time, and is never put nearer to her in one step: he flies
     * ([ChaseRules.chaseFlies]). While she is held up after a fall he keeps [Config.chaseLead] levels
     * under her and cannot catch her.
     */
    private fun chase(dt: Double, events: MutableList<GameEvent>) {
        val c = cfg
        val p = player
        if (chaseSlot < 0) {
            val slot = zoneSlot(topLevel)
            if (held || (slot == chaseSeen && c.chaseFields.isEmpty())) return
            val piece = chaseAt(topLevel)
            if (piece < 0) return
            val last = pieceFirstLevel(piece) + pieceLevels(piece) - 1
            chaseSlot = slot
            chaseSeen = slot
            chaseLast = last
            events += GameEvent.ChaseStarted(topLevel, last)
            val to = topLevel - c.chaseLead
            bound(clamp(p.x, c.xMin, c.xMax), -(to - c.chaseRise) * c.gap, to - c.chaseRise, to, false, false, 2, events)
            placeChaser()
            chasePrevX = chaseX; chasePrevY = chaseY
            return
        }
        val last = chaseLast
        if (topLevel >= last) {
            chaseSlot = -1
            starCount += c.chaseStars
            events += GameEvent.ChaseEnded(last, chaseX, chaseY, c.chaseStars)
            return
        }
        chaseT += dt
        if (c.chaseFlies && !held && !chaseDazed && chaseT < chaseDur) {
            // she has got further ahead than he lets her while he is in the air: his jetpack fires at once
            val her = min(support, levelAt(p.y))
            val feet = chaseY + c.chaseStand
            if (her - chaseTo > c.chaseFar) bound(chaseX, feet, levelAt(feet), her - c.chaseFar, false, false, 2, events)
        }
        if (chaseT >= chaseDur) {
            // he has come down: on what?
            var level = chaseTo
            var x = chaseX1
            var feet = chaseFeet1
            var kind = chaseKind
            if (kind == 0 && !chaseLunge) {
                // a mat that has blinked out or crumbled since he left for it: a miss
                val bed = platforms.firstOrNull { it.i == level }
                if (bed == null || bed.ghost || bed.broken || !solidAt(bed, time)) kind = 2
            } else if (kind == 1) {
                // a balloon bursts under him; one she burst first is a miss
                val b = chaseBalloon
                if (b == null || b.popped) kind = 2
                else {
                    b.popped = true
                    events += GameEvent.ChasePopped(b.x, b.y, b.level)
                }
            }
            // and where to next?
            val her = min(support, levelAt(p.y))
            val far = her - level > c.chaseFar
            if (far && !c.chaseFlies) { level = her - c.chaseFar; feet = -level * c.gap; kind = 2 } // too far behind, at the foot of the view or below it: he is brought up
            val gap = her - level
            if (held) {
                // she hangs over the highest thing she reached: he waits for her under it, bouncing where he is
                val wait = levelAt(p.y) - 1 - c.chaseLead
                bound(x, feet, level, if (wait > level + c.chaseFar) wait else level + (wait - level).coerceIn(-c.chaseDrop, 1), false, false, kind, events)
            } else if (far) bound(x, feet, level, her - c.chaseFar + 1, false, false, kind, events)
            else if (gap == 0) bound(x, feet, level, level, true, false, kind, events)
            else if (gap < 0) bound(x, feet, level, level + max(gap, -c.chaseDrop), false, false, kind, events)
            else bound(x, feet, level, level + 1, false, false, kind, events)
        }
        chasePrevX = chaseX; chasePrevY = chaseY
        placeChaser()
        if (held || chaseDazed || hypot(p.x - chaseX, p.y - chaseY) >= c.chaseTouch) return
        if (min(support, levelAt(p.y)) - chaseFrom > c.chaseArm) return // too far below her to be more than a near miss
        if (balloon > 0 && c.chaseBalloonSaves) {
            // a safety balloon bursts in his face: she is carried up as by any balloon save, and he is thrown back down, dazed
            balloon--
            balloonGrace = c.balloonGrace
            p.vy = c.balloonVy * c.worlds[worldAt(levelAt(p.y))].launch
            val targetIndex = max(0, topLevel - c.balloonTargetDrop)
            val target = platforms.firstOrNull { it.i == targetIndex }
            if (target != null) p.vx = clamp((target.x - p.x) * c.balloonNudgeGain, -c.balloonNudgeMax, c.balloonNudgeMax)
            val feet = chaseY + c.chaseStand
            val at = levelAt(feet)
            events += GameEvent.ChaseCaught(p.x, p.y, true)
            bound(chaseX, feet, at, at - c.chaseThrow, false, true, 2, events)
        } else {
            status = RunStatus.Over
            events += GameEvent.ChaseCaught(p.x, p.y, false)
            events += GameEvent.RunEnded(score, bounces, pickups, topLevel, starCount)
        }
    }

    /** A repeatable 0..1 value for (level, stream), independent of the layout RNG. Same in the JS build. */
    internal fun hash01(i: Int, k: Int): Double {
        var h = (cfg.seed + i.toLong() * 7919L + k.toLong() * 104729L).toInt()
        h = h xor (h ushr 16); h *= 0x45d9f3b
        h = h xor (h ushr 16); h *= 0x45d9f3b
        h = h xor (h ushr 16)
        return (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
    }

    /** The level that carries zone slot [slot]'s keepsake: an ordinary trampoline in the first two thirds of the zone. */
    fun keepsakeLevel(slot: Int): Int {
        var level = slotStartLevel(slot) + 6 + floor(hash01(slot, 9) * 104).toInt()
        while (pieceAt(level) >= 0 || liftGapAt(level)) level++
        return level
    }

    // ---- Generation ---------------------------------------------------------

    /** Advances the 32-bit LCG; same sequence as v0.2 and the web build. */
    internal fun nextRandom(): Double {
        seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
        return seed.toDouble() / 4294967296.0
    }

    /** Where a drifting trampoline is at world time [t]. */
    private fun driftAt(bed: Bed, t: Double): Double =
        bed.base + sin(t * cfg.driftRate + bed.phase) * cfg.driftAmp * cfg.worlds[bed.world].driftAmp * bed.move

    internal fun applyPose(bed: Bed, t: Double) {
        when (bed.type) {
            BedType.Drift -> bed.x = driftAt(bed, t)
            BedType.Rotate -> bed.a = sin(t * cfg.rotateRate + bed.phase) * cfg.rotateAmp * bed.move
            else -> {}
        }
    }

    fun bedTypeFor(i: Int): BedType {
        if (liftTop(i)) return BedType.Normal
        if (cfg.bedsAt.isNotEmpty()) cfg.bedsAt[i - slotStartLevel(zoneSlot(i))]?.let { return it }
        val t = tier(i)
        val driftEvery = cfg.worlds[worldAt(i)].driftEvery.takeIf { it > 0 } ?: if (t >= cfg.tierDriftFrom) cfg.tierDriftEvery else cfg.driftEvery
        return when {
            i >= cfg.powerFrom && i % cfg.powerEvery == 0 -> BedType.Power
            i >= cfg.rotateFrom && i % cfg.rotateEvery == 0 -> BedType.Rotate
            i >= cfg.driftFrom && i % driftEvery == 0 -> BedType.Drift
            else -> plainOrNew(i, t)
        }
    }

    /** What a plain trampoline at level [i] of tier [t] becomes: one of the new kinds, or stays plain. */
    private fun plainOrNew(i: Int, t: Int): BedType {
        if (t < 1) return BedType.Normal
        val r = hash01(i, 30)
        // each kind keeps its own band of the hash whatever the tier, so a mat never changes kind from one tier's rules to the next
        var edge = cfg.bumperShare
        if (r < edge) return if (t >= cfg.bumperFrom) BedType.Bumper else BedType.Normal
        edge += cfg.blinkShare
        if (r < edge) return if (t >= cfg.blinkFrom) BedType.Blink else BedType.Normal
        edge += cfg.crumbleShare
        if (r < edge) return if (t >= cfg.crumbleFrom && i % 2 == 1) BedType.Crumble else BedType.Normal
        return BedType.Normal
    }

    /** True where a whole level is missing (see [Config.gapFrom]). */
    fun isGap(i: Int): Boolean {
        if (tier(i) < cfg.gapFrom || i % 2 != 0 || hash01(i, 33) >= cfg.gapShare) return false
        if (pieceAt(i) >= 0 || pieceAt(i - 1) >= 0 || pieceAt(i + 1) >= 0) return false
        if (liftGapAt(i) || liftTop(i) || liftTop(i - 1)) return false
        val slot = zoneSlot(i)
        if (i == slotStartLevel(slot) || i == keepsakeLevel(slot) || hasBalloon(i)) return false
        return bedTypeFor(i - 1) != BedType.Crumble && bedTypeFor(i + 1) != BedType.Crumble
    }

    /** True while a blinking mat is there to land on at world time [t]; always true for every other kind. */
    fun solidAt(bed: Bed, t: Double): Boolean = bed.type != BedType.Blink || (t + bed.phase) % cfg.blinkPeriod < cfg.blinkOn

    /** How near its middle (as a share of its width) a landing on [bed] must be to count as perfect. */
    fun perfectShare(bed: Bed): Double = if (bed.type == BedType.Bumper) cfg.bumperPerfect else cfg.perfectFraction

    /** The trampoline level that carries the [n]-th safety balloon of the run (see [Config.balloonFirst]). */
    fun balloonLevel(n: Int): Int {
        val level = cfg.balloonFirst + n * cfg.balloonGap + n * (n - 1) / 2 * cfg.balloonGapGrowth
        if (!noPickupAt(level)) return level
        // inside a set piece (or under a meteor shower's cloud): it moves to the nearest trampoline that can carry one, below for choice
        var up = level
        while (noPickupAt(up)) up++
        var down = level
        while (down > 0 && noPickupAt(down)) down--
        return if (down > 0 && level - down <= up - level) down else up
    }

    /**
     * True for the trampoline directly under the cloud a meteor shower starts on. That cloud hangs
     * low enough to hide anything floating above the trampoline, so nothing is hung there: what it
     * would have carried goes to the trampoline below it.
     */
    fun underCloud(i: Int): Boolean {
        val piece = pieceAt(i + 1)
        return piece >= 0 && pieceKind(piece) == SetPiece.Meteors && i + 1 == pieceFirstLevel(piece)
    }

    private fun noPickupAt(i: Int): Boolean = pieceAt(i) >= 0 || underCloud(i) || liftGapAt(i)

    fun hasBalloon(i: Int): Boolean {
        if (cfg.balloonFirst < 0) return false
        var n = 0
        while (true) {
            val level = balloonLevel(n)
            if (level >= i) return level == i
            n++
        }
    }

    fun pickupFor(i: Int): PickupKind? {
        if (underCloud(i)) return null
        if (hasBalloon(i)) return PickupKind.Balloon
        // the trampoline under a meteor shower's cloud hands its pickup down to this one, if this one has none
        return cyclePickup(i) ?: if (underCloud(i + 1)) cyclePickup(i + 1) else null
    }

    /** The pickup the cycle gives level [i], whatever stands there. */
    private fun cyclePickup(i: Int): PickupKind? {
        // higher tiers space the pickup slots further apart
        val t = tier(i)
        val every = cfg.pickupEvery + cfg.tierPickupWider.count { t >= it }
        if (i < cfg.pickupFrom || i % every != cfg.pickupFrom % every) return null
        return cfg.pickupCycle[((i - cfg.pickupFrom) / every) % cfg.pickupCycle.size]
    }

    internal fun generateBed(i: Int): Bed {
        val prev = platforms.lastOrNull()
        val d = min(i / cfg.difficultyLevels, 1.0)
        val t = tier(i)
        val x = if (i == 0) cfg.worldWidth / 2 else clamp(
            (prev?.base ?: (cfg.worldWidth / 2)) + (nextRandom() - 0.5) * (cfg.xSpread + d * cfg.xSpreadGrowth + min(t, cfg.tierSpreadCap) * cfg.tierSpread),
            cfg.xMin, cfg.xMax,
        )
        val type = bedTypeFor(i)
        var w = if (i == 0) cfg.firstBedWidth else max(cfg.bedWidthMin, cfg.bedWidth - d * cfg.bedWidthShrink - t * cfg.tierWidthShrink)
        if (type == BedType.Bumper) w *= cfg.bumperWidth
        val a = if (i < 2) 0.0 else (nextRandom() - 0.5) * (cfg.angleRange + d * cfg.angleRangeGrowth)
        val phase = nextRandom() * cfg.phaseRange
        val piece = pieceAt(i)
        // A set piece ends in a cloud cushion. A meteor shower also starts on one: the cloud its rocks sink
        // into. (It is a floor only while she is near it: the recovery line follows her up the rocks.)
        val cushion = piece >= 0 && (isCushion(i) || (pieceKind(piece) == SetPiece.Meteors && i == pieceFirstLevel(piece)))
        // Inside a set piece the bed is still rolled, so the layout above is unchanged, but it is either
        // a ghost (nothing there) or replaced by a cloud cushion across the whole sky. `base` and `baseA`
        // keep what was rolled: the next bed is placed relative to `base`.
        // A missing level is a ghost too: rolled, so the beds above stay where they were, but not there.
        // The levels above a launcher puzzle's cloud are ghosts as well: that gap is the puzzle.
        val gap = piece < 0 && (isGap(i) || liftGapAt(i))
        val bed = if (cushion) Bed(i, cfg.worldWidth / 2, x, -i * cfg.gap, cfg.worldWidth, 0.0, a, phase, BedType.Cushion, null)
        else Bed(i, x, x, -i * cfg.gap, w, a, a, phase, type, if (piece >= 0 || gap) null else pickupFor(i))
        bed.world = worldAt(i)
        bed.ghost = (piece >= 0 && !cushion) || gap
        bed.move = 1.0 + cfg.tierMove * min(t, cfg.tierMoveCap)
        applyPose(bed, time)
        bed.prevX = bed.x
        bed.prevA = bed.a
        platforms += bed
        if (piece >= 0 && i == pieceFirstLevel(piece)) generatePiece(piece, i)
        // (a launcher puzzle is laid out once the trampoline above it is known, long before she is near)
        liftTopOf(i).let { if (it >= 0) { if (seesawCloud(it)) generateSeesaw(it, bed.base) else generateLifts(it, bed.base) } }
        if (piece < 0 && i == keepsakeLevel(zoneSlot(i))) generateKeepsake(bed)
        return bed
    }

    /** Fills a set piece that starts at level [first]: a thermal's river of stars, or a field of balloons. */
    private fun generatePiece(piece: Int, first: Int) {
        val c = cfg
        val levels = pieceLevels(piece)
        if (pieceKind(piece) == SetPiece.Thermal) {
            // a winding line of stars to steer along while the air carries her up to the cushion
            val bottom = -first * c.gap - 30.0
            val top = -(first + levels - 1) * c.gap + 40.0
            val phase = hash01(first, 5) * 6.28
            var j = 0
            while (bottom - j * c.thermalStarGap >= top) {
                val y = bottom - j * c.thermalStarGap
                val big = j % c.thermalBigEvery == c.thermalBigEvery - 1
                stars += SkyStar(c.worldWidth / 2 + sin(phase + j * 0.42) * 230.0, y, if (big) c.bigStar else 1, levelAt(y))
                j++
            }
        } else if (pieceKind(piece) == SetPiece.Hoops) {
            // A winding line of hoops, each with a star in its middle, evenly spaced from just above the
            // last trampoline to just under the cushion. The first hoop hangs over that trampoline and
            // the line eases out from there into its curve.
            val bottom = -first * c.gap - 60.0
            val top = -(first + levels - 1) * c.gap + 110.0
            val count = floor((bottom - top) / c.hoopGap).toInt() + 1
            val spacing = (bottom - top) / (count - 1)
            val phase = hash01(first, 6) * 6.28
            val entry = clamp(platforms.firstOrNull { it.i == first - 1 }?.base ?: (c.worldWidth / 2), 170.0, c.worldWidth - 170.0)
            for (j in 0 until count) {
                val y = bottom - j * spacing
                val curve = c.worldWidth / 2 + sin(phase + j * 0.7) * 190.0 + (hash01(first + j, 7) - 0.5) * 40.0
                val ease = min(1.0, j / 2.0)
                val x = entry + (curve - entry) * ease
                hoops += Hoop(x, y, levelAt(y))
                stars += SkyStar(x, y, if (j % c.hoopBigEvery == c.hoopBigEvery - 1) c.bigStar else 1, levelAt(y))
            }
        } else if (pieceKind(piece) == SetPiece.Slings) {
            // A winding line of bodies to swing round, evenly spaced from just above the last trampoline
            // to a little under the cushion, further apart with each tier. The first hangs over that
            // trampoline. A star hangs halfway along each flight.
            val bottom = -first * c.gap - 70.0
            val top = -(first + levels - 1) * c.gap + 150.0
            val apart = min(c.slingGapMax, c.slingGap + c.slingGapTier * tier(first)) * c.gap
            val count = floor((bottom - top) / apart).toInt() + 1
            val spacing = (bottom - top) / (count - 1)
            val phase = hash01(first, 6) * 6.28
            val entry = clamp(platforms.firstOrNull { it.i == first - 1 }?.base ?: (c.worldWidth / 2), 170.0, c.worldWidth - 170.0)
            var lastX = entry
            var lastY = bottom
            for (j in 0 until count) {
                val y = bottom - j * spacing
                val curve = c.worldWidth / 2 + sin(phase + j * 0.9) * 170.0 + (hash01(first + j, 7) - 0.5) * 40.0
                val x = if (j == 0) entry else clamp(curve, lastX - 190.0, lastX + 190.0)
                slings += Sling(x, y, levelAt(y))
                if (j > 0) stars += SkyStar((x + lastX) / 2, (y + lastY) / 2, if (j % c.slingBigEvery == 0) c.bigStar else 1, levelAt((y + lastY) / 2))
                lastX = x; lastY = y
            }
        } else if (pieceKind(piece) == SetPiece.Gale) {
            val steps = c.gale.galeSteps
            val gale = Gale(c.gale, steps[min(galeNumber(piece), steps.lastIndex)], first, levels, platforms.lastOrNull { it.i == first - 1 }?.base ?: (c.worldWidth / 2), c, c.worlds[worldAt(first)], ::hash01)
            gales += gale
            // Two lines of stars, side by side, that zigzag up with the gust: on the way a full sail throws her,
            // which crosses three rows of them. The last on each stretch is a big one.
            for (row in 1 until gale.rows) { // (over the last row is the cloud)
                val at = (row - 1) % c.gale.galeBand
                val y = gale.foot - (row + 0.5) * gale.rowGap
                val dir = gale.dir(gale.band(row))
                val x = c.worldWidth / 2 + dir * (at - 1) * c.gale.galeStars
                stars += SkyStar(x - dir * c.gale.galeLines / 2, y, 1, levelAt(y))
                stars += SkyStar(x + dir * c.gale.galeLines / 2, y, if (at == c.gale.galeBand - 1) c.bigStar else 1, levelAt(y))
            }
        } else if (pieceKind(piece) == SetPiece.Meteors) {
            // Rocks scattered through the shower, all falling at one speed on the same slant and
            // rebounding off the side walls, from just under the top cushion down into the cloud at the
            // foot, where they start again at the top. Each has a height of its own, far enough from the
            // next that two never touch as they cross, and its own place across the sky (a golden-ratio
            // step from the last). Stars hang still among them.
            val last = first + levels - 1
            val floor = -first * c.gap // the cushion at the foot
            val top = -last * c.gap + 46.0
            val span = floor + c.meteorSink - top
            val t = tier(first)
            val w = max(c.meteorWidthMin, c.meteorWidth - t * c.meteorWidthShrink)
            // the rocks keep the tempo of a light world, where bounces are long and floaty: they fall slower there
            val here = c.worlds[worldAt(first)]
            val speed = (c.meteorSpeed + hash01(first, 50) * c.meteorSpeedSpread) * (1.0 + c.meteorTierSpeed * min(t, c.meteorTierCap)) * min(1.0, here.gravity / here.launch)
            val slope = (if (hash01(first, 51) < 0.5) -1 else 1) * c.meteorSlope
            val range = c.worldWidth - 2 * c.meteorEdge
            // The wind she feels here (see windFor) pushes the rocks about as well: its breeze and its
            // gusts, each worth meteorWind units of sideways travel for a unit of wind.
            val blow = min(t, c.tierWindCap)
            val windA = ((if (first >= c.windFromLevel) c.windAmp + c.tierWind * blow else 0.0) + here.wind) * c.meteorWind
            val windB = ((if (t >= c.tierGustFrom) c.tierGust * (blow - c.tierGustFrom + 1) else 0.0) + here.gust) * c.meteorWind
            // one rock to every meteorEvery of the height, so that two never touch as they cross
            val n = max(2, jsRound(span / (if (t >= c.meteorThinFrom) c.meteorEveryThin else c.meteorEvery)))
            val shift = hash01(first, 60)
            for (k in 0 until n) {
                val offset = (k + 0.45 + 0.1 * hash01(first + k, 61)) / n * span
                val x0 = (shift + k * 0.6180339887) % 1.0 * 2 * range
                meteors += Meteor(x0, top, span, offset, speed, w, last, slope, c.meteorEdge, range, floor, windA, windB, c.windRate)
            }
            var j = 0
            var l = first + 1
            while (l < last) {
                stars += SkyStar(c.worldWidth / 2 + sin(hash01(first, 5) * 6.28 + j * 1.1) * 250.0, -l * c.gap - 40.0, if (j % 5 == 4) c.bigStar else 1, l)
                j++; l += 2
            }
        } else {
            // A row of balloons at every level below the cushion, each with a star above it. Rows
            // alternate so that a balloon never hangs directly over one in the row below and the way
            // up zigzags. How many a row holds depends on the tier: three and two at first, two and
            // two from balloonThinFrom, two and one from balloonSparseFrom.
            val t = tier(first)
            val band = if (t >= c.balloonSparseFrom) 2 else if (t >= c.balloonThinFrom) 1 else 0
            for (l in first until first + levels) {
                if (isCushion(l)) continue
                val y = -l * c.gap + (hash01(l, 8) - 0.5) * 24.0
                val pair = (l - first) % 2 == 1
                val n = when (band) { 0 -> if (pair) 2 else 3; 1 -> 2; else -> if (pair) 1 else 2 }
                for (k in 0 until n) {
                    val hk = hash01(l, 10 + k)
                    val x = when (band) {
                        0 -> (if (pair) 230.0 else 120.0) + k * 220.0 + hk * 60.0
                        1 -> (if (pair) 285.0 + k * 275.0 else 120.0 + k * 330.0) + hk * 60.0
                        else -> if (pair) 345.0 + hk * 50.0 else 230.0 + k * 220.0 + hk * 60.0
                    }
                    balloons += Balloon(x, y, l)
                    val big = hash01(l, 20 + k) < c.balloonBigShare
                    stars += SkyStar(x, y - c.balloonRadius - c.balloonStarLift, if (big) c.bigStar else 1, l)
                }
            }
        }
    }

    /** Hangs the zone's keepsake beside [bed], unless it is already in the journal. */
    private fun generateKeepsake(bed: Bed) {
        val c = cfg
        val zone = zoneId(bed.i)
        if ((c.keepsakesOwned or keepsakesFound) and (1 shl zone) != 0) return
        val kx = clamp(if (bed.base < c.worldWidth / 2) bed.base + 215.0 else bed.base - 215.0, 50.0, c.worldWidth - 50.0)
        stars += SkyStar(kx, bed.y - 100.0, 0, bed.i, zone)
    }

    /** Keeps beds from topLevel - behind to topLevel + ahead. */
    fun maintainWindow() {
        while (platforms.last().i < topLevel + cfg.bedsAhead) generateBed(platforms.last().i + 1)
        val lowest = topLevel - cfg.bedsBehind
        if (platforms.first().i < lowest) {
            platforms = platforms.filter { it.i >= lowest }.toMutableList()
            stars = stars.filter { it.level >= lowest && !it.taken }.toMutableList()
            balloons = balloons.filter { it.level >= lowest }.toMutableList()
            hoops = hoops.filter { it.level >= lowest }.toMutableList()
            slings = slings.filter { it.level >= lowest }.toMutableList()
            meteors = meteors.filter { it.level >= lowest }.toMutableList()
            gales = gales.filter { it.last >= lowest }.toMutableList()
            lifts = lifts.filter { it.level >= lowest }.toMutableList()
            seesaws = seesaws.filter { it.level >= lowest }.toMutableList()
        }
    }

    // ---- Set back after a fall ----------------------------------------------------

    /**
     * What she is set back over after a fall in the Dash, to be let go at world time [until]: the highest
     * thing she has reached, whatever it is. Where there are no trampolines that is a balloon, a hoop, a
     * slingshot body or a falling rock. It is made ready for her: a balloon she burst is there again, a
     * crumbled mat is whole, and a blinking one will be there when she comes down on it. So whatever she
     * fell from, there is always something under her when she is let go, and the way on is open.
     */
    fun perch(until: Double): Perch {
        val c = cfg
        val bed = platforms.lastOrNull { it.i <= topLevel && !it.ghost }
        val balloon = balloons.filter { it.level <= topLevel }.let { all ->
            val row = all.maxOfOrNull { it.level }
            all.filter { it.level == row }.minByOrNull { abs(it.x - player.x) }
        }
        val hoop = hoops.lastOrNull { it.level <= topLevel }
        val sling = slings.lastOrNull { it.level <= topLevel }
        // a rock no higher than she has been, that will still be on its way down when she lands on it
        val rock = meteors.filter { m ->
            val then = m.y(until + ROCK_AHEAD)
            levelAt(m.y(time)) <= topLevel && then > m.y(time) && then < m.floor - c.meteorFade
        }.minByOrNull { it.y(until) }
        val best = maxOf(bed?.i ?: -1, balloon?.level ?: -1, hoop?.level ?: -1, sling?.level ?: -1, rock?.let { levelAt(it.y(until)) } ?: -1)
        return when {
            best < 0 -> perchOn(platforms.first { !it.ghost }, until) // cannot happen, but never strand her
            best == bed?.i -> perchOn(bed, until)
            best == balloon?.level -> { balloon.popped = false; Perch(PERCH_BALLOON, { balloon.x }, { balloon.y }, { balloon.level }) }
            best == hoop?.level -> { hoop.cool = 0.0; Perch(PERCH_HOOP, { hoop.x }, { hoop.y }, { hoop.level }) }
            best == sling?.level -> { sling.cool = 0.0; Perch(PERCH_BED, { sling.x }, { sling.y }, { sling.level }) }
            else -> rock!!.let { m ->
                // it travels sideways as it falls
                val drop = perchDrop(levelAt(m.y(until)), m.speed)
                Perch(PERCH_BED, { m.x(it + drop) }, { m.y(it) }, { levelAt(m.y(it)) })
            }
        }
    }

    private fun perchOn(bed: Bed, until: Double): Perch {
        bed.brokenAt = -1.0
        // (it comes back just before she is let go)
        if (bed.type == BedType.Blink) bed.phase = cfg.blinkPeriod - (until - BLINK_EARLY) % cfg.blinkPeriod
        if (bed.type != BedType.Drift) return Perch(PERCH_BED, { bed.x }, { bed.y }, { bed.i })
        val drop = perchDrop(bed.i, 0.0)
        return Perch(PERCH_BED, { driftAt(bed, it + drop) }, { bed.y }, { bed.i })
    }

    /**
     * How long she takes to come down from her perch on something at [level] that falls at [speed] itself.
     * What moves sideways can go further than half its mat in that time, so she hangs over the place it will
     * have got to by then, and not over where it is.
     */
    private fun perchDrop(level: Int, speed: Double): Double {
        val g = cfg.gravity * cfg.worlds[worldAt(level)].gravity
        return (speed + sqrt(speed * speed + 2 * g * (PERCH_BED - cfg.playerRadius))) / g
    }

    // ---- Actions --------------------------------------------------------------

    fun useRescue(events: MutableList<GameEvent> = mutableListOf()): Boolean {
        if (status != RunStatus.Playing || held || stunned > 0 || !rescue || !cfg.boost || orbitSling != null) return false
        rescue = false
        player.vy = min(player.vy, cfg.rescueVy * cfg.worlds[worldAt(levelAt(player.y))].launch)
        events += GameEvent.Rescue(player.x, player.y)
        return true
    }

    fun useDash(steer: Double, events: MutableList<GameEvent> = mutableListOf()): Boolean {
        if (status != RunStatus.Playing || held || stunned > 0 || dash == 0 || orbitSling != null) return false
        dash -= 1
        var dir = if (steer > 0) 1 else if (steer < 0) -1 else 0
        if (dir == 0) dir = if (player.vx < 0) -1 else 1
        player.vx = dir * cfg.dashSpeed
        player.vy = min(player.vy, cfg.dashVy * cfg.worlds[worldAt(levelAt(player.y))].launch)
        dashUntil = time + cfg.hail.hailDash
        events += GameEvent.Dash(dir, player.x, player.y)
        return true
    }

    fun collect(kind: PickupKind, events: MutableList<GameEvent> = mutableListOf(), bed: Int? = null) {
        pickups++
        var converted = false
        when (kind) {
            PickupKind.Spring -> charged = min(cfg.springChargeCap, charged + cfg.springChargesPerPickup)
            PickupKind.Dash -> dash = min(cfg.dashCap, dash + 1)
            PickupKind.Bubble -> slow = cfg.slowDuration
            PickupKind.Balloon -> if (balloon >= cfg.balloonCap) {
                rescue = true
                charged = min(cfg.springChargeCap, charged + 1)
                converted = true
            } else {
                balloon++
            }
        }
        events += GameEvent.Pickup(kind, converted, player.x, player.y, bed)
    }

    // ---- Fixed step -------------------------------------------------------------

    /**
     * Advances the run by one fixed step of [h] unscaled seconds.
     * Power timers use unscaled time; the world (motion, beds, wind) uses h * timeScale.
     */
    fun step(input: StepInput = StepInput(), h: Double = cfg.fixedStep, events: MutableList<GameEvent> = mutableListOf()): MutableList<GameEvent> {
        if (status != RunStatus.Playing) return events
        val c = cfg
        val p = player
        val steer = clamp(input.steer, -1.0, 1.0)

        if (input.rescue) useRescue(events)
        if (input.dash) useDash(if (input.dashDir != 0) input.dashDir.toDouble() else steer, events)

        val wasSlow = slow > 0
        slow = max(0.0, slow - h)
        balloonGrace = max(0.0, balloonGrace - h)
        if (wasSlow && slow == 0.0) events += GameEvent.SlowEnded
        val dt = h * timeScale
        time += dt
        steps++
        prevPlayer.x = p.x
        prevPlayer.y = p.y

        // Air control, under the rules of the world she is in right now
        val level = levelAt(p.y)
        val spec = c.worlds[worldAt(level)]
        val piece = pieceAt(level)
        if (piece >= 0 && piece != pieceSeen) {
            pieceSeen = piece
            events += GameEvent.SetPieceEntered(pieceKind(piece), level)
        }
        for (s in slings) if (s.cool > 0.0) s.cool = max(0.0, s.cool - dt)
        moveLifts(dt)
        moveSeesaws(dt, events)
        val swinging = orbitSling
        if (held) moveBeds(dt)
        else if (swinging != null) {
            moveBeds(dt)
            swing(swinging, input.hold, dt, events)
        } else fly(input, steer, level, spec, piece, dt, events)
        finishStep(dt, events)
        return events
    }

    /** One step of free flight: air control, gravity, and everything she can land on, bounce off or be caught by. */
    private fun fly(input: StepInput, steer: Double, level: Int, spec: WorldSpec, piece: Int, dt: Double, events: MutableList<GameEvent>) {
        val c = cfg
        val p = player
        // (stunned by a hailstone she is slowed, and nothing else is: her own time runs behind the sky's)
        val own = if (stunned > 0) dt * c.hail.hailSlow else dt
        if (input.pointerX != null) p.vx = clamp((input.pointerX - p.x) * c.pointerGain, -c.pointerMaxSpeed, c.pointerMaxSpeed)
        p.vx += (steer * c.steerAccel + windAt(p.x, p.y, time, p.vx)) * own
        p.vx *= exp(-c.airDrag * own)
        if (abs(p.vx) > c.fastDragThreshold) p.vx *= exp(-c.fastDrag * own)
        p.vx = clamp(p.vx, -c.maxAirSpeed, c.maxAirSpeed)
        // In a thermal the rising air settles her at a steady climb; everywhere else gravity pulls.
        if (piece >= 0 && pieceKind(piece) == SetPiece.Thermal && !isCushion(level)) p.vy += (c.thermalVy * spec.launch - p.vy) * c.thermalGain * own
        else p.vy += c.gravity * spec.gravity * own
        val ox = p.x
        val oy = p.y
        p.x += p.vx * own
        p.y += p.vy * own

        val lo = c.wallMargin
        val hi = c.worldWidth - c.wallMargin
        if (p.x < lo || p.x > hi) {
            val speed = abs(p.vx)
            if (p.x < lo) { p.x = lo; p.vx = speed * c.wallRestitution } else { p.x = hi; p.vx = -speed * c.wallRestitution }
            events += GameEvent.Wall(if (p.x == lo) -1 else 1, speed, p.x, p.y)
        }

        // Move every bed first, then test contacts against previous and current poses.
        moveBeds(dt)
        moveGales(dt)
        // the level of a launcher, a rising trampoline, a balloon, a hoop, a rock or a body she used this step
        // (riding an end of the seesaw down, she touches nothing else)
        var reached = seesawContact(oy, events)
        val riding = reached == RIDING
        if (reached < 0 && !riding) reached = liftContact(oy, dt, events)
        if (reached < 0 && !riding) findContact(ox, oy)?.let { land(it, events) }

        // Balloons: coming down on one (or into its side) bounces her up and away from its centre.
        val reach = c.balloonRadius + c.playerRadius
        for (b in balloons) {
            if (b.popped) continue
            val dx = p.x - b.x
            val dy = p.y - b.y
            if (abs(dx) >= reach || abs(dy) >= reach || dy > 0.0) continue // only its upper half bounces
            val d = hypot(dx, dy)
            if (d >= reach || d < 1e-6 || p.vx * dx + p.vy * dy >= 0) continue
            // She must be arriving from outside. Rising through a balloon from underneath she is already
            // inside it when she crosses its middle, and carries on up and out of the top.
            if (hypot(ox - b.x, oy - b.y) < reach) continue
            var nx = dx / d
            var ny = dy / d - 0.9
            val n = hypot(nx, ny)
            nx /= n; ny /= n
            val speed = c.balloonBounce * c.worlds[worldAt(b.level)].launch
            p.vx = clamp(nx * speed, -c.launchMaxVx, c.launchMaxVx)
            p.vy = ny * speed
            // A balloon recharges the boost and counts as progress: the recovery line follows her up the
            // field, five levels below the highest balloon she has bounced on, so a long fall ends the run.
            // And it pops: each balloon gives one bounce.
            b.popped = true
            rescue = true
            bounces++
            reached = b.level
            support = b.level
            events += GameEvent.Bumped(b.x, b.y, b.level)
            break
        }

        // Hoops: passing through one (crossing its level inside its rim, upward or downward) flings her
        // up and toward the next. It then rests a moment, so one pass is one fling, and works again in
        // time to catch her if she falls back down to it.
        for (k in hoops.indices) {
            val hp = hoops[k]
            if (hp.cool > 0.0) { hp.cool = max(0.0, hp.cool - dt); continue }
            if ((oy - hp.y) * (p.y - hp.y) > 0.0 || abs(p.x - hp.x) >= c.hoopRadius) continue
            hp.cool = c.hoopRearm
            p.vy = min(p.vy, -c.hoopLaunch * c.worlds[worldAt(hp.level)].launch)
            val next = hoops.getOrNull(k + 1)
            if (next != null && next.level - hp.level <= 3) p.vx = clamp((next.x - p.x) / c.hoopLead, -c.hoopMaxVx, c.hoopMaxVx)
            rescue = true
            bounces++
            reached = max(reached, hp.level)
            support = hp.level
            events += GameEvent.Hooped(hp.x, hp.y, hp.level)
        }

        // Sails: a slack one gives her a plain bounce, and one the gust has filled throws her three rows up. It tears.
        galeAt(p.y)?.let { g ->
            if (p.vy <= 0) return@let
            val s = g.under(p.x, oy + c.playerRadius, p.y + c.playerRadius, c.edgeTolerance, c.contactSlop) ?: return@let
            val full = s.fill > g.rules.galeFill
            val speed = (if (full) g.rules.galeFull else c.launchNormal) * g.spec.launch
            p.y = s.y - c.playerRadius - c.contactSlop
            p.vy = -speed
            p.vx = clamp(p.vx * (if (g.spec.grip >= 0) g.spec.grip else c.tangentRetention), -c.launchMaxVx, c.launchMaxVx)
            s.tornAt = time; s.tornFull = full
            galeRide = if (full) galeRide + 1 else 0
            // A sail recharges the boost and counts as progress: the recovery line follows her up the gale, five
            // levels below the highest sail she has bounced on, so a long fall ends the run.
            rescue = true
            bounces++
            reached = max(reached, s.level)
            support = s.level
            events += GameEvent.SailBounce(p.x, s.y, s.level, full, galeRide, speed)
        }

        // Meteors: coming down onto a rock's trampoline bounces her like a plain one. The rock is falling,
        // so the crossing is measured against where its mat was a step ago and where it is now.
        for (m in meteors) {
            val my = m.y(time)
            val before = m.y(time - dt)
            if (my < before || my > m.floor - c.meteorFade) continue // back at the top this step, or sinking into the cloud at the foot
            val mx = m.x(time)
            if (abs(p.x - mx) >= m.w / 2 + c.edgeTolerance) continue
            if (oy + c.playerRadius > before + c.contactSlop || p.y + c.playerRadius < my || p.vy <= m.speed) continue
            val on = min(levelAt(my), m.level - 1)
            val rock = c.worlds[worldAt(on)]
            val speed = c.meteorBounce * rock.launch
            p.y = my - c.playerRadius - c.contactSlop
            p.vy = -speed
            p.vx = clamp(p.vx * (if (rock.grip >= 0) rock.grip else c.tangentRetention), -c.launchMaxVx, c.launchMaxVx)
            // A rock recharges the boost and counts as progress: the recovery line follows her up the
            // shower, five levels below the highest rock she has bounced on, so a long fall ends the run.
            rescue = true
            bounces++
            reached = max(reached, on)
            support = on
            events += GameEvent.RockBounce(p.x, my, on, speed)
            break
        }

        // Slingshots: within reach of a body that is ready, she is caught and starts to swing round it,
        // the way she was already going.
        for (s in slings) {
            if (s.cool > 0.0) continue
            val dx = p.x - s.x
            val dy = p.y - s.y
            if (abs(dx) >= c.slingCatch || abs(dy) >= c.slingCatch) continue
            val d = hypot(dx, dy)
            if (d >= c.slingCatch) continue
            val turn = dx * p.vy - dy * p.vx
            orbitSling = s
            orbitAngle = if (d < 1e-6) -PI / 2 else atan2(dy, dx)
            orbitDir = if (abs(turn) < 1.0) (if (s.x < c.worldWidth / 2) 1 else -1) else if (turn > 0) 1 else -1
            orbitRadius = max(20.0, d)
            orbitWind = 0.0; orbitTime = 0.0; orbitArmed = false; orbitWinding = false
            rescue = true
            bounces++
            reached = max(reached, s.level)
            support = s.level
            events += GameEvent.Caught(s.x, s.y, s.level)
            break
        }
        if (reached >= 0 && reached > topLevel) { topLevel = reached; maintainWindow() }
    }

    private fun moveBeds(dt: Double) {
        val c = cfg
        for (bed in platforms) {
            bed.prevX = bed.x
            bed.prevA = bed.a
            if (bed.slideV != 0.0) {
                bed.base = clamp(bed.base + bed.slideV * dt, c.xMin, c.xMax)
                bed.slideV *= exp(-c.slideFriction * dt)
                if (abs(bed.slideV) < 2.0 || bed.base == c.xMin || bed.base == c.xMax) bed.slideV = 0.0
                if (bed.type != BedType.Drift) bed.x = bed.base
            }
            applyPose(bed, time)
        }
    }

    /** How fast she swings round a body at [level], in radians a second, when wound up by [wind] (0..1). */
    fun slingSpin(level: Int, wind: Double): Double =
        (cfg.slingSpin + (cfg.slingSpinWound - cfg.slingSpin) * wind) * (1.0 + cfg.slingTierSpin * min(tier(level), cfg.slingTierCap))

    /** The speed a body at [level] flings her at when wound up by [wind] (0..1). */
    fun slingFling(level: Int, wind: Double): Double =
        (cfg.slingFling + (cfg.slingFlingWound - cfg.slingFling) * wind) * cfg.worlds[worldAt(level)].launch

    /**
     * One step of swinging round [s]. Holding winds her up, and letting go after that flings her along
     * the swing; after cfg.slingGrip seconds she flies off anyway.
     */
    private fun swing(s: Sling, hold: Boolean, dt: Double, events: MutableList<GameEvent>) {
        val c = cfg
        val p = player
        orbitTime += dt
        var release = false
        if (!hold) { if (orbitWinding) release = true else orbitArmed = true }
        else if (orbitArmed) { orbitWinding = true; orbitWind = min(1.0, orbitWind + dt / c.slingWindTime) }
        val slipped = !release && orbitTime >= c.slingGrip
        val tx = -sin(orbitAngle) * orbitDir
        val ty = cos(orbitAngle) * orbitDir
        if (release || slipped) {
            val speed = slingFling(s.level, orbitWind)
            p.vx = tx * speed
            p.vy = ty * speed
            s.cool = c.slingRearm
            orbitSling = null
            events += GameEvent.Slung(p.x, p.y, s.level, orbitWind, slipped)
            return
        }
        val spin = slingSpin(s.level, orbitWind)
        orbitRadius += (c.slingOrbit - orbitRadius) * min(1.0, dt * 10.0)
        orbitAngle += orbitDir * spin * dt
        p.x = s.x + cos(orbitAngle) * orbitRadius
        p.y = s.y + sin(orbitAngle) * orbitRadius
        p.vx = -sin(orbitAngle) * orbitDir * spin * orbitRadius
        p.vy = cos(orbitAngle) * orbitDir * spin * orbitRadius
    }

    /** The end of every step, flying or swinging: what she collects, her best height, and the fall that ends the run. */
    private fun finishStep(dt: Double, events: MutableList<GameEvent>) {
        val c = cfg
        val p = player

        // Stars and keepsakes
        for (st in stars) {
            if (st.taken) continue
            val near = if (st.keepsake >= 0) c.keepsakeRadius else c.starRadius
            if (abs(p.y - st.y) >= near || hypot(p.x - st.x, p.y - st.y) >= near) continue
            st.taken = true
            if (st.keepsake >= 0) {
                keepsakesFound = keepsakesFound or (1 shl st.keepsake)
                events += GameEvent.Keepsake(st.keepsake, st.x, st.y)
            } else {
                starCount += st.value
                events += GameEvent.Star(st.x, st.y, st.value, starCount)
            }
        }

        // Pickups
        for (bed in platforms) {
            val kind = bed.pickup ?: continue
            if (hypot(p.x - bed.x, p.y - (bed.y - c.pickupLift)) < c.pickupRadius) {
                bed.pickup = null
                collect(kind, events, bed.i)
            }
        }

        peak = max(peak, -p.y / c.unitsPerMeter)
        if (!bestPassed && c.bestToBeat > 0 && peak >= c.bestToBeat + 0.5) {
            bestPassed = true
            starCount += c.bestStars
            events += GameEvent.BestPassed(score, c.bestStars)
        }

        // Balloon rescue, then loss
        val deathY = deathCenterY
        if (balloon > 0 && p.vy > 0 && p.y > deathY - c.balloonMargin) {
            balloon--
            balloonGrace = c.balloonGrace
            p.y = min(p.y, deathY - c.balloonMargin)
            p.vy = c.balloonVy * c.worlds[worldAt(levelAt(p.y))].launch
            val targetIndex = max(0, topLevel - c.balloonTargetDrop)
            val target = platforms.firstOrNull { it.i == targetIndex }
            if (target != null) p.vx = clamp((target.x - p.x) * c.balloonNudgeGain, -c.balloonNudgeMax, c.balloonNudgeMax)
            events += GameEvent.BalloonSaved(p.x, p.y, target?.i)
        }
        if (p.y > deathY && balloonGrace <= 0) {
            status = RunStatus.Over
            events += GameEvent.RunEnded(score, bounces, pickups, topLevel, starCount)
        }
        // the seesaw's rock coming down on her ends the run, safety balloon or not
        if (status == RunStatus.Playing && !held) seesawUnder()?.let {
            status = RunStatus.Over
            events += GameEvent.SeesawCrushed(p.x, p.y, it.level)
            events += GameEvent.RunEnded(score, bounces, pickups, topLevel, starCount)
        }
        if (status == RunStatus.Playing) hail(events)
        if (status == RunStatus.Playing) chase(dt, events)
    }

    // ---- Hail -----------------------------------------------------------------------

    /** The hailstorm at the entrance of zone slot [slot], or null: see [HailRules]. */
    fun hailIn(slot: Int): HailSpan? {
        val r = cfg.hail
        if (!r.hails || !cfg.setPieces || r.hailAt.isNotEmpty() || slot < r.hailFirst || slot <= zoneSlot(cfg.startLevel)) return null
        val place = cfg.pieces.indexOfFirst { it.kind == SetPiece.Thermal }
        if (place < 0 || hailShower(slot - 1) >= 0) return null
        val gate = slotStartLevel(slot)
        // the stones sink into the last cloud under the gate
        var floor = gate - 1
        while (floor > 0 && !isCushion(floor)) floor--
        val piece = slot * cfg.pieces.size + place
        return HailSpan(max(floor, gate - r.hailWarn), pieceFirstLevel(piece) + pieceLevels(piece) - 1, floor, hailStep(hailsBefore(slot)))
    }

    /** The hailstorm over the meteor shower of zone slot [slot], or null: see [HailRules]. */
    fun hailOver(slot: Int): HailSpan? {
        val r = cfg.hail
        val piece = hailShower(slot)
        if (piece < 0) return null
        val floor = pieceFirstLevel(piece); val top = floor + pieceLevels(piece) - 1
        val from = if (r.hailShowerLevels >= pieceLevels(piece)) floor - r.hailWarn else top - r.hailShowerLevels
        // (the one at this zone's own entrance came first, if there was one)
        return HailSpan(from, top, floor, hailStep(hailsBefore(slot) + if (hailShower(slot - 1) < 0) 1 else 0))
    }

    /** The meteor shower of zone slot [slot] if hail falls over it, or -1. */
    private fun hailShower(slot: Int): Int {
        val r = cfg.hail
        if (!r.hails || !cfg.setPieces || r.hailAt.isNotEmpty() || r.hailShowerEvery <= 0 || slot < r.hailFirst) return -1
        fun shower(slot: Int): Int = cfg.pieces.indices.map { slot * cfg.pieces.size + it }.firstOrNull { pieceKind(it) == SetPiece.Meteors } ?: -1
        return if ((r.hailFirst until slot).count { shower(it) >= 0 } % r.hailShowerEvery == 0) shower(slot) else -1
    }

    /** How many hailstorms there are below zone slot [slot], in a run from the ground. */
    private fun hailsBefore(slot: Int): Int =
        (cfg.hail.hailFirst until slot).sumOf { (if (hailShower(it - 1) < 0) 1 else 0) + (if (hailShower(it) >= 0) 1 else 0) }

    /** The level of the storm that comes after [before] others. */
    private fun hailStep(before: Int): Int = cfg.hail.hailSteps.let { it[min(before, it.lastIndex)] }

    private fun hailLevel(span: HailSpan): HailLevel = HAIL_LEVELS[span.hard - 1]
    /** How fast the stones of [span] fall. */
    fun hailSpeed(span: HailSpan): Double = hailLevel(span).speed * min(1.0, cfg.worlds[worldAt(span.top)].gravity)
    /** How far apart in height they are. */
    fun hailGap(span: HailSpan): Double = hailLevel(span).gap

    /** The numbers of the stones of [span] that are in the sky at world time [t]: the lowest first. */
    fun hailstones(span: HailSpan, t: Double): IntRange {
        val fallen = hailSpeed(span) * (t - hailSince)
        val gap = hailGap(span)
        val drop = (span.top - span.floor) * cfg.gap + cfg.meteorSink
        return max(0, ceil((fallen - drop) / gap).toInt())..floor(fallen / gap).toInt()
    }
    fun hailBroken(n: Int): Boolean = n in hailBroken
    /** Where stone [n] is across the sky: always, for it falls straight down. */
    fun hailX(span: HailSpan, n: Int): Double {
        // (steps of the golden ratio: each stone is far from the few before it, so there is always a way between them)
        val u = hash01(span.top, 60) + n * 0.6180339887 + (hash01(span.top * 1000 + n, 61) - 0.5) * 0.16
        return cfg.hail.hailEdge + (u - floor(u)) * (cfg.worldWidth - 2 * cfg.hail.hailEdge)
    }
    /** The height of stone [n]'s middle at world time [t]. */
    fun hailY(span: HailSpan, n: Int, t: Double): Double = -span.top * cfg.gap + hailSpeed(span) * (t - hailSince) - n * hailGap(span)
    /**
     * How far a stone at height [y] has formed: 0 down to the lower edge of the storm's cloud, and 1 once it is
     * [HailRules.hailForm] clear of it. Until then it is a ghost of a stone, and does her no harm.
     */
    fun hailFormed(span: HailSpan, y: Double): Double = clamp((y + span.top * cfg.gap - HAIL_VEIL) / cfg.hail.hailForm, 0.0, 1.0)
    /** True for a height at which the stones of the storm there is have formed. */
    fun hailSolid(y: Double): Boolean = hail.let { it == null || hailFormed(it, y) >= 1 }
    fun hailRadius(span: HailSpan, n: Int): Double = cfg.hail.hailSmall + (cfg.hail.hailBig - cfg.hail.hailSmall) * hash01(span.top * 1000 + n, 62)

    /** One step of a hailstorm: its beginning, every stone near her, and her way out of it through the cloud. */
    private fun hail(events: MutableList<GameEvent>) {
        val r = cfg.hail
        if (!r.hails) return
        val p = player
        // (a fall in the Dash, which has a wait of its own, frees her too)
        if (stunUntil >= 0 && (time >= stunUntil || held)) { stunUntil = -1.0; events += GameEvent.HailThawed(p.x, p.y) }
        val span = hail
        if (span == null) {
            if (topLevel == hailLooked) return
            hailLooked = topLevel
            val next = if (r.hailAt.isNotEmpty()) r.hailAt.firstOrNull { topLevel in it.from until it.top }
                else zoneSlot(topLevel).let { slot -> listOfNotNull(hailIn(slot), hailOver(slot), hailIn(slot + 1)).firstOrNull { topLevel in it.from until it.top } }
            if (next == null || next.top <= hailSeen) return
            // (it has been falling for a while: the first stones are a little above her, out of sight)
            hail = next; hailPassed = false; hailSeen = next.top
            hailSince = time - max(0, next.top - topLevel - r.hailAhead) * cfg.gap / hailSpeed(next)
            hailBroken.clear(); hailMissed.clear()
            events += GameEvent.HailWarned(topLevel, next.top)
            return
        }
        val sky = -span.top * cfg.gap
        if (!hailPassed && p.y < sky) { hailPassed = true; events += GameEvent.HailPassed(span.top) }
        // (left well below, it is over)
        if (hailPassed && topLevel >= span.top + cfg.bedsBehind) { hail = null; return }
        if (held) hailSafe = max(hailSafe, time + HAIL_LET_GO)
        val gone = -span.floor * cfg.gap - cfg.meteorFade
        val misty = inMist(p.y)
        for (n in hailstones(span, time)) {
            if (n in hailBroken) continue
            val y = hailY(span, n, time)
            if (y > gone) continue // sinking into the cloud at the foot
            val x = hailX(span, n)
            val size = hailRadius(span, n)
            val d = hypot(p.x - x, p.y - y)
            val on = if (r.hailBreaks && y > p.y - r.hailShelter) hailMeets(x, y, size) else null
            if (on != null) {
                hailBroken += n
                events += GameEvent.HailBroken(x, y, on, d)
                continue
            }
            if (held || y < sky + HAIL_VEIL) continue // in the cloud
            if (misty) {
                if (d < r.hailMist + size) { hailBroken += n; events += GameEvent.HailBroken(x, y, HailBreak.Mist, d) }
            } else if (stunned > 0 || hailFormed(span, y) < 1) {
                // (one that goes through her as a ghost does not turn hard inside her either)
                if (d < r.hailTouch + size) hailMissed += n
            } else if (time < dashUntil && d < r.hailTouch + size + r.hailReach) {
                hailBroken += n
                events += GameEvent.HailBroken(x, y, HailBreak.Dash, d)
            } else if (d < r.hailTouch + size && n !in hailMissed && time >= hailSafe && balloonGrace <= 0) {
                hailBroken += n
                hailStruck = span.top
                strike(x, y, events)
            }
        }
    }

    /** A hailstone at ([x], [y]) hits her and stuns her. (A safety balloon she carries is not touched: it is there if she falls.) */
    fun strike(x: Double, y: Double, events: MutableList<GameEvent>) {
        stunUntil = time + cfg.hail.hailStun * cfg.tempo
        if (orbitSling == null) { player.vx = 0.0; player.vy = max(0.0, player.vy) }
        events += GameEvent.HailHit(x, y)
    }

    /** True where the rising air of a thermal wraps her in mist while it hails: all of the thermal, up into the cloud on top of it. */
    fun inMist(y: Double): Boolean = hail != null && pieceAt(levelAt(y)).let { it >= 0 && pieceKind(it) == SetPiece.Thermal }

    /** What a stone at ([x], [y]), [size] in radius, has come down on: a trampoline, a meteor, or nothing. */
    private fun hailMeets(x: Double, y: Double, size: Double): HailBreak? {
        for (b in platforms) {
            // (its middle has just reached the mat; a cloud lets it through, and so does a mat that is not there)
            if (b.ghost || b.broken || b.type == BedType.Cushion || abs(y + size - b.y) > HAIL_BITE || !solidAt(b, time)) continue
            if (abs(x - b.x) < b.w / 2) return HailBreak.Mat
        }
        for (m in meteors) {
            val my = m.y(time)
            if (my > m.floor - cfg.meteorFade || y + size < my || y - size > my + m.w * 0.7) continue
            if (abs(x - m.x(time)) < m.w * 0.55) return HailBreak.Rock
        }
        return null
    }

    private class Contact(
        val bed: Bed, val dist: Double, val along: Double, val frac: Double,
        val nx: Double, val ny: Double, val tx: Double, val ty: Double,
    )

    /** Earliest one-sided crossing of any bed's upper collision plane during this step. */
    private fun findContact(ox: Double, oy: Double): Contact? {
        val r = cfg.playerRadius
        val p = player
        var best: Contact? = null
        for (bed in platforms) {
            if (bed.ghost || bed.broken || !solidAt(bed, time)) continue
            val pnx = sin(bed.prevA)
            val pny = -cos(bed.prevA)
            val prevDist = (ox - bed.prevX) * pnx + (oy - bed.y) * pny - r
            if (prevDist < -cfg.contactSlop) continue
            val nx = sin(bed.a)
            val ny = -cos(bed.a)
            val dist = (p.x - bed.x) * nx + (p.y - bed.y) * ny - r
            if (dist > 0) continue
            if (p.vx * nx + p.vy * ny >= 0) continue
            val tx = cos(bed.a)
            val ty = sin(bed.a)
            val along = (p.x - bed.x) * tx + (p.y - bed.y) * ty
            if (abs(along) >= bed.w / 2 + cfg.edgeTolerance) continue
            val frac = if (prevDist <= 0) 0.0 else prevDist / (prevDist - dist)
            if (best == null || frac < best.frac) best = Contact(bed, dist, along, frac, nx, ny, tx, ty)
        }
        return best
    }

    private fun land(ct: Contact, events: MutableList<GameEvent>) {
        val c = cfg
        val p = player
        val spec = c.worlds[ct.bed.world]
        val incomingVx = p.vx
        val impact = -(p.vx * ct.nx + p.vy * ct.ny)
        p.x += ct.nx * (-ct.dist + c.contactSlop)
        p.y += ct.ny * (-ct.dist + c.contactSlop)
        val tangential = p.vx * ct.tx + p.vy * ct.ty
        // A cloud cushion is a plain, safe bounce: it neither counts as a perfect landing nor breaks a
        // chain of them, spends no spring charge and does not slide.
        val cushion = ct.bed.type == BedType.Cushion
        val perfect = !cushion && abs(ct.along) < ct.bed.w * perfectShare(ct.bed)
        if (!cushion) combo = if (perfect) combo + 1 else 0
        galeRide = 0
        val isCharged = charged > 0 && !cushion
        if (isCharged) charged--
        val base = when {
            isCharged -> c.launchCharged
            ct.bed.type == BedType.Power -> c.launchPower
            ct.bed.type == BedType.Bumper && perfect -> c.launchBumper
            else -> c.launchNormal
        }
        // a crumbling mat gives this one bounce and is gone
        if (ct.bed.type == BedType.Crumble) ct.bed.brokenAt = time
        val speed = (base + (if (cushion) 0 else min(combo, c.comboCap)) * c.comboLift) * spec.launch
        val keep = if (spec.grip >= 0) spec.grip else c.tangentRetention
        val rx = ct.nx * speed + ct.tx * tangential * keep
        val ry = ct.ny * speed + ct.ty * tangential * keep
        p.vx = clamp(rx, -c.launchMaxVx, c.launchMaxVx)
        p.vy = min(-c.launchMinUpSpeed * spec.launch, ry)
        if (spec.slide > 0 && !cushion) ct.bed.slideV = clamp(incomingVx * spec.slide, -c.slideMax, c.slideMax)
        rescue = true
        bounces++
        val prevTop = topLevel
        topLevel = max(topLevel, ct.bed.i)
        support = ct.bed.i
        // A perfect landing pays its combo count in stars.
        val bonus = if (perfect) min(combo, c.comboCap) else 0
        starCount += bonus
        events += GameEvent.Landed(
            ct.bed.i, ct.bed.type, p.x, p.y, ct.along, perfect, combo, isCharged, speed, impact, topLevel > prevTop, bonus,
        )
        // Landing past a zone gate pays a reward; arriving in a new world pays more.
        if (zoneSlot(prevTop) != zoneSlot(topLevel)) {
            val world = worldAt(topLevel)
            val newWorld = world != worldAt(prevTop)
            // every gate pays a little more than the one before it
            val reward = (if (newWorld) c.worldStars else c.gateStars) + c.gateStarsGrowth * clamp(zoneSlot(topLevel) - 1.0, 0.0, c.gateStarsGrowthCap.toDouble()).toInt()
            starCount += reward
            events += GameEvent.Zone(zoneName(topLevel), topLevel, zoneId(topLevel), world, newWorld, reward)
        }
        maintainWindow()
    }
}
