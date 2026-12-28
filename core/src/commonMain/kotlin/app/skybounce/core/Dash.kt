package app.skybounce.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The 90-Second Dash: one fixed sky for each world, the same for everybody, climbed against the clock. A turn
 * lasts [SECONDS] by the watch ([Run.clock]), or until the Keeper catches her: he comes after her in the
 * [KEEPER_FIELDS] of the [COURSE]. The score is the highest she got, caught or not. A fall never ends it: [DashCatch] carries her back
 * to the highest thing she reached and holds her over it for [HOLD] seconds, which costs time. Nothing of a profile goes into it:
 * no upgrades, no head start, no record ribbon, so two people on one machine, or a queue of people at
 * a stand, all play exactly the same turn.
 */
object Dash {
    const val SECONDS = 90.0
    /** The count before a turn starts, in seconds: time to find the keys. */
    const val COUNTDOWN = 3.0
    /** How many levels she may fall before she is carried back up. */
    const val FALL = 3
    /** How long she is then held over her trampoline before she is let go, in seconds. The clock keeps running. */
    const val HOLD = 2.0
    const val SEED = 90_210L
    /** Everything in a turn runs this many times as fast as in the rest of the game: the bounces are as high, and quicker. */
    const val TEMPO = 1.2
    /** The Keeper is never more levels than this behind her. */
    const val KEEPER_GAP = 3
    /** How many levels below a balloon field he comes after her: the third trampoline of the long stretch under it. */
    const val KEEPER_RUN_UP = 14

    /**
     * The sections of a turn, one after another with a few trampolines between them: no rising air, and
     * the balloon fields and meteor showers are much shorter than a run's, so that all of it is within
     * reach of ninety seconds. The launcher puzzle is on the hoop run's cloud, as it is in a run. After it
     * comes the longest stretch of trampolines, up into balloons: that is where the Keeper is, and the
     * cloud at the top is where he gives up. On that cloud is the seesaw, near the end of a quick turn.
     * Whoever is quicker still gets meteors and the Keeper once more.
     */
    val COURSE: List<PieceSpec> = listOf(
        PieceSpec(7, 12, SetPiece.Balloons),
        PieceSpec(26, 16, SetPiece.Meteors),
        PieceSpec(49, 9, SetPiece.Hoops),
        PieceSpec(80, 12, SetPiece.Balloons),
        PieceSpec(105, 16, SetPiece.Meteors),
        PieceSpec(137, 12, SetPiece.Balloons),
        PieceSpec(156, 16, SetPiece.Meteors),
    )
    /** The section of the [COURSE] with the launcher puzzle on its cloud, and the one with the seesaw. */
    const val LAUNCHERS = 2
    const val SEESAW = 3
    /**
     * The hailstorm: over the second meteor shower, out of the same cloud as the meteors and into the same cloud
     * under them. She is warned of it on the trampolines below. It is as hard as the first one over meteors in a run.
     */
    val HAIL = HailSpan(from = 98, top = 120, floor = 105, hard = 6)
    /** The balloon fields of the [COURSE] that the Keeper chases her into. */
    val KEEPER_FIELDS = listOf(3, 5)

    /**
     * The trampolines of the course that come and go ([BedType.Blink]) and the small ones ([BedType.Bumper]), by
     * level, the same in every world. A run has them from its third and fourth zones on, much higher than a turn
     * gets. One of each is met before the hoops, where missing it costs a bounce. The rest are nearly all on the
     * Keeper's two stretches, where it costs the lead on him. None is where he appears, and there is always a
     * steady one under one that comes and goes. The first two stretches have none.
     */
    val TRICKY: Map<Int, BedType> = mapOf(
        43 to BedType.Blink, 47 to BedType.Bumper,
        67 to BedType.Bumper, 71 to BedType.Blink, 73 to BedType.Bumper, 74 to BedType.Blink, 79 to BedType.Blink,
        101 to BedType.Blink, 103 to BedType.Bumper,
        125 to BedType.Bumper, 127 to BedType.Blink, 130 to BedType.Bumper, 131 to BedType.Blink, 134 to BedType.Blink,
        151 to BedType.Bumper, 155 to BedType.Blink,
    )

    /**
     * The Dash's sky in [world]: that world from its first trampoline, with its own gravity, air and
     * ground, a fixed seed and nothing bought. Every world is open here, whatever a profile has unlocked.
     */
    fun config(world: Int = 0, base: Config = Config()): Config = base.copy(
        seed = SEED,
        startWorld = world.coerceIn(0, base.worlds.size - 1), startLevel = 0,
        boost = true,
        pieces = COURSE,
        bedsAt = TRICKY,
        lift = base.lift.copy(liftPieces = listOf(LAUNCHERS, SEESAW)),
        seesaw = base.seesaw.copy(seesawPieces = listOf(SEESAW)),
        tempo = TEMPO,
        // he is as quick as he ever gets in a run, and closer behind her than he is there
        chase = base.chase.copy(
            chaseFields = KEEPER_FIELDS, chaseRunUp = KEEPER_RUN_UP, chaseFlies = true,
            chasePace = base.chase.chasePaceMax, chasePaceStep = 0.0, chaseFar = KEEPER_GAP,
        ),
        hail = base.hail.copy(hailAt = listOf(HAIL)),
        fallLevels = 400,
        // a fall costs time and nothing else, so there is nothing for a safety balloon to save her from
        balloonFirst = -1,
        bestToBeat = 0,
        keepsakesOwned = -1,
    )

    /**
     * The part of the sky she is in: what the result card shows her failing at when the clock runs out. A puzzle
     * has its cloud and the empty levels above it. The shower it hails over is the hail's only if a stone hit her there:
     * otherwise it is a meteor shower like the others. Being caught, or crushed, says where a turn ended by itself.
     */
    fun placeOf(run: Run): DashPlace {
        val level = run.levelAt(run.player.y)
        val cloud = (level downTo max(0, level - run.cfg.liftGapMax + 1)).firstOrNull { run.liftCloud(it) }
        if (cloud != null && (cloud == level || run.liftGapAt(level))) return if (run.seesawCloud(cloud)) DashPlace.Seesaw else DashPlace.Launchers
        val piece = run.pieceAt(level)
        val place = if (piece < 0) DashPlace.Trampolines else placeOf(run.pieceKind(piece), level)
        return if (place == DashPlace.Hail && run.hailStruck != HAIL.top) DashPlace.Meteors else place
    }

    private fun placeOf(kind: SetPiece, level: Int): DashPlace = when (kind) {
        SetPiece.Balloons -> DashPlace.Balloons
        SetPiece.Meteors -> if (level in HAIL.floor..HAIL.top) DashPlace.Hail else DashPlace.Meteors
        SetPiece.Hoops, SetPiece.Slings -> DashPlace.Hoops
        SetPiece.Thermal -> DashPlace.Trampolines
    }

    /** What there is to reach on the [COURSE] and the height it begins at, in metres, from the ground up. */
    val SIGHTS: List<Pair<DashPlace, Int>> by lazy {
        val c = Config()
        val at = COURSE.map { placeOf(it.kind, it.offset) to it.offset } +
            KEEPER_FIELDS.map { DashPlace.Keeper to COURSE[it].offset - KEEPER_RUN_UP } +
            listOf(LAUNCHERS to DashPlace.Launchers, SEESAW to DashPlace.Seesaw).map { (k, place) -> place to COURSE[k].let { it.offset + it.levels - 1 } }
        at.sortedBy { it.second }.map { (place, level) -> place to jsRound(level * c.gap / c.unitsPerMeter) }
    }
    /** Where the last section of the [COURSE] ends, in metres. */
    val TOP: Int by lazy { Config().let { c -> jsRound(COURSE.last().let { it.offset + it.levels } * c.gap / c.unitsPerMeter) } }

    /** The next thing on the course above [score] metres and how much further up it is, or null above the last. */
    fun next(score: Int): Pair<DashPlace, Int>? = SIGHTS.firstOrNull { it.second > score }?.let { it.first to it.second - score }

    /** Whole seconds left on the clock, as it is shown: 90 at the start, 0 when the turn is over. */
    fun secondsLeft(time: Double): Int = kotlin.math.ceil(max(0.0, SECONDS - time) - 1e-9).toInt()
}

/** The parts of the Dash's course a turn can end in: the plain [Trampolines] are everything between the others. */
enum class DashPlace { Trampolines, Balloons, Meteors, Hail, Hoops, Launchers, Keeper, Seesaw }

/**
 * What she hangs over after a fall in the Dash: a trampoline, or a balloon, hoop, body or rock where
 * there are none. [x], [y] and [level] say where it is at a world time (some of them move), and [above]
 * how far over it she hangs. See [Run.perch].
 */
class Perch(val above: Double, val x: (Double) -> Double, val y: (Double) -> Double, val level: (Double) -> Int)

/**
 * A fall in the Dash. Once she has dropped [Dash.FALL] levels below the last thing that counts, she is
 * carried back over the highest thing she reached, held there for [Dash.HOLD] seconds of the turn's
 * clock and let go. Falls are then counted from where she was let go, not from the highest level of the
 * turn: that can be some way above it, and counted from there she would be falling again the moment she
 * was let go, and be held again, and never get away.
 */
class DashCatch {
    /** Seconds until she is let go, 0 when she is free. */
    var left = 0.0
        private set
    private var perch: Perch? = null
    private var until = 0.0
    /** The level a fall is counted from: the highest she has bounced on since the turn began, or since she was last let go. */
    private var from = 0

    fun reset() { left = 0.0; perch = null; until = 0.0; from = 0 }

    /** Call after every frame of a turn. True in the frame in which she is caught. */
    fun follow(run: Run): Boolean {
        val over = perch
        if (over != null) {
            if (run.time < until) hang(run, over)
            else {
                perch = null; left = 0.0
                run.held = false
                from = over.level(run.time)
                run.support = from
            }
            return false
        }
        from = max(from, run.support)
        // (a slingshot body has hold of her while she swings round it, whichever way she is going)
        if (run.orbitSling != null || run.player.vy <= 0 || run.player.y / run.cfg.gap + from < Dash.FALL) return false
        until = run.time + Dash.HOLD * run.cfg.tempo
        run.held = true
        perch = run.perch(until).also { hang(run, it) }
        return true
    }

    /** Keeps her still over what she is held over (it may be moving, so she goes with it). */
    private fun hang(run: Run, over: Perch) {
        val p = run.player
        p.x = over.x(run.time); p.y = over.y(run.time) - over.above; p.vx = 0.0; p.vy = 0.0
        run.prevPlayer.x = p.x; run.prevPlayer.y = p.y
        left = (until - run.time) / run.cfg.tempo
    }
}

/** One line of the Dash's leaderboard: two or three initials and a height in metres. */
class DashEntry(val name: String, val score: Int)

/**
 * The Dash's leaderboard, kept on the machine: the ten best turns, best first. Equal heights keep the
 * order they were made in, so the first to reach a height stays above those who matched it.
 */
class DashBoard {
    val entries = ArrayList<DashEntry>()

    val best: Int get() = entries.firstOrNull()?.score ?: 0

    /** The place (0 is the top) a turn of [score] would take, or -1 if it does not make the board. */
    fun placeOf(score: Int): Int {
        if (score <= 0) return -1
        val at = entries.indexOfFirst { score > it.score }.let { if (it < 0) entries.size else it }
        return if (at < SIZE) at else -1
    }

    /** Adds a turn. Returns its place, or -1 if it did not make the board. */
    fun add(name: String, score: Int): Int {
        val at = placeOf(score)
        if (at < 0) return -1
        entries.add(at, DashEntry(cleanName(name), score))
        while (entries.size > SIZE) entries.removeAt(entries.size - 1)
        return at
    }

    fun clear() = entries.clear()

    fun encode(): String = entries.joinToString(",") { "${it.name}:${it.score}" }

    companion object {
        const val SIZE = 10
        /** Initials are this many letters: two or three. */
        const val NAME_SHORTEST = 2
        const val NAME_LENGTH = 3

        /** Initials as they are kept: the first three of A to Z in [name], and nothing added to a shorter one. */
        fun cleanName(name: String): String = name.uppercase().filter { it in 'A'..'Z' }.take(NAME_LENGTH)

        /** Never throws: anything unreadable is left out. */
        fun decode(text: String?): DashBoard {
            val board = DashBoard()
            if (text.isNullOrBlank()) return board
            for (part in text.split(',')) {
                val f = part.split(':')
                val score = f.getOrNull(1)?.toIntOrNull() ?: continue
                val name = cleanName(f[0])
                if (name.length < NAME_SHORTEST || score <= 0) continue
                board.entries += DashEntry(name, score)
            }
            board.entries.sortByDescending { it.score } // (stable: equal heights keep their order)
            while (board.entries.size > SIZE) board.entries.removeAt(board.entries.size - 1)
            return board
        }
    }
}

/**
 * Where she was through one turn of the Dash, [RATE] times a second: enough to show that turn again as
 * a ghost beside a later one. Everybody plays the same sky on the same clock, so a place and a time are
 * all a ghost needs. Positions are whole world units; a turn is about 5,400 characters when saved.
 */
class DashTrace {
    private val xs = ArrayList<Int>()
    private val ys = ArrayList<Int>()
    val size: Int get() = xs.size

    /** Call every step of a turn with the run's clock: a sample is taken whenever one is due. */
    fun record(time: Double, x: Double, y: Double) {
        while (xs.size <= (time * RATE).toInt() && xs.size < MAX) {
            xs += x.roundToInt().coerceIn(0, X_MAX)
            ys += (-y).roundToInt().coerceIn(Y_MIN, Y_MAX)
        }
    }

    fun clear() { xs.clear(); ys.clear() }

    /** Where the ghost is at [time], or null once the trace has run out (or has nothing in it). */
    fun at(time: Double): Pair<Float, Float>? {
        if (xs.isEmpty() || time < 0) return null
        val t = time * RATE
        val i = t.toInt()
        if (i >= xs.size) return null
        val j = min(i + 1, xs.size - 1)
        val k = (t - i).toFloat()
        return (xs[i] + (xs[j] - xs[i]) * k) to -(ys[i] + (ys[j] - ys[i]) * k)
    }

    /** Position of sample [i], clamped to the trace, in world units (y grows downward, as everywhere). */
    private fun px(i: Int): Float = xs[i.coerceIn(0, xs.size - 1)].toFloat()
    private fun py(i: Int): Float = -ys[i.coerceIn(0, ys.size - 1)].toFloat()

    /**
     * How fast the ghost is moving at [time], in world units a second (down is positive), from the two
     * samples either side of it; null where [at] is null. Enough to pose it: rising, over the top, falling.
     */
    fun velocityAt(time: Double): Pair<Float, Float>? {
        if (xs.size < 2 || time < 0) return null
        val i = (time * RATE).toInt()
        if (i >= xs.size) return null
        val a = min(i, xs.size - 2)
        return (px(a + 1) - px(a)) * RATE to (py(a + 1) - py(a)) * RATE
    }

    /**
     * Seconds since the ghost last came down on something and went up again, looking back no further
     * than [within]; a large number if it has not. A bounce is a sample it was falling into and rose out of.
     */
    fun sinceBounce(time: Double, within: Double = 0.4): Float {
        if (xs.size < 3 || time < 0) return NO_BOUNCE
        val now = (time * RATE).toInt().coerceAtMost(xs.size - 2)
        val back = (within * RATE).toInt() + 1
        for (k in now downTo max(1, now - back)) {
            val into = (py(k) - py(k - 1)) * RATE
            val out = (py(k + 1) - py(k)) * RATE
            if (into > BOUNCE_SPEED && out < -BOUNCE_SPEED) return (time - k.toDouble() / RATE).toFloat().coerceAtLeast(0f)
        }
        return NO_BOUNCE
    }

    /** Five characters a sample: two for x and three for the height, in base 36. */
    fun encode(): String = buildString(xs.size * 5) {
        for (i in xs.indices) {
            append(xs[i].toString(36).padStart(2, '0'))
            append((ys[i] - Y_MIN).toString(36).padStart(3, '0'))
        }
    }

    companion object {
        const val RATE = 12
        const val NO_BOUNCE = 99f
        /** Falling and then rising at least this fast, from one sample to the next, is a bounce. */
        private const val BOUNCE_SPEED = 90f
        /** A full turn and no more. */
        const val MAX = (Dash.SECONDS * RATE).toInt() + 1
        private const val X_MAX = 36 * 36 - 1
        /** She can be a little below the ground line at the start; the top is far above any turn. */
        private const val Y_MIN = -600
        private const val Y_MAX = 36 * 36 * 36 - 1 + Y_MIN

        /** Never throws: a trace that cannot be read is an empty one. */
        fun decode(text: String?): DashTrace {
            val trace = DashTrace()
            if (text.isNullOrBlank() || text.length % 5 != 0) return trace
            var i = 0
            while (i < text.length && trace.xs.size < MAX) {
                val x = text.substring(i, i + 2).toIntOrNull(36)
                val y = text.substring(i + 2, i + 5).toIntOrNull(36)
                if (x == null || y == null) { trace.clear(); return trace }
                trace.xs += x; trace.ys += y + Y_MIN
                i += 5
            }
            return trace
        }
    }
}
