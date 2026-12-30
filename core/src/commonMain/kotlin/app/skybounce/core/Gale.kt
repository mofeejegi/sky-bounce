package app.skybounce.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The Gale: a stretch of storm that takes the place of a balloon field. There are no trampolines in it, only rows
 * of sails adrift on the wind, and a gust that climbs the sky in a zigzag: across three rows one way, then across
 * the next three the other way, and so on up to the cloud. It crosses three rows in just the time a full sail
 * takes to throw her over them, so a player who catches it can ride it from sail to sail.
 *
 * A slack sail gives a plain bounce. One the gust has filled throws her three rows up. Either way it then tears,
 * so every sail gives one bounce.
 *
 * There are one or two sails to a row. A gust carries her along too, but her steering is stronger at every level, so
 * she can make her way against it: more slowly the harder the gale.
 *
 * Where they are: in the last balloon field before each new world (never the Keeper's, see [ChaseRules]), and in
 * a long world, which is Earth or Space, in the second balloon field of an earlier zone as well ([galeEarly]), where that
 * zone has one the Keeper does not chase her through.
 */
data class GaleRules(
    val gales: Boolean = true,
    /** The levels (of [GALE_LEVELS]) of a run's gales, in order; those after the last have the last. */
    val galeSteps: List<Int> = listOf(2, 4, 6, 8),
    /** A world with at least [galeLong] zones has a gale in these too (0 is its first), in the second balloon field. */
    val galeEarly: List<Int> = listOf(1),
    val galeLong: Int = 4,
    /** How fast the sails drift between gusts. */
    val galeDrift: Double = 22.0,
    /**
     * A gust carries her as it carries the sails: it speeds her up until she goes as fast as it does, by this share of
     * the difference a second. Standing against it takes about three fifths of her steering at level 2 and four at level 8.
     */
    val galePush: Double = 1.5,
    /** The launch off a full sail, and how much wind there has to be in it for it to be one (0..1). */
    val galeFull: Double = 790.0,
    val galeFill: Double = 0.35,
    /**
     * How far to one side of a sail the nearest one in the next row is. Rows that blow the same way move together, so
     * this never changes there: it has to be a step she can take, or a gale could not be climbed at all.
     */
    val galeStep: Double = 70.0,
    val galeStepMost: Double = 140.0,
    /** How many rows the gust crosses at a time. */
    val galeBand: Int = 3,
    /** Seconds on Earth from her arrival to the first gust, from one gust to the next, and that one blows at any place. */
    val galeFirst: Double = 2.6,
    val galeEvery: Double = 5.2,
    val galeBlows: Double = 2.3,
    /** How far to the side of the one under it each star of a line hangs, and how far apart the two lines are. */
    val galeStars: Double = 150.0,
    val galeLines: Double = 260.0,
)

/** How hard a gale is: the [wind] in a gust, how far [apart] the sails of a row are, and [half] the width of one. */
class GaleLevel(val wind: Double, val apart: Double, val half: Double)

/**
 * The gales from the easiest (level 1) to the hardest. Even the first is hard: a gale is meant to be one of the
 * hardest things in the sky. The sails of a row are never further apart than the sky is wide, so there is always one
 * of them in it.
 */
val GALE_LEVELS: List<GaleLevel> = List(9) { GaleLevel(212.0 + 12.0 * it, 492.0 + 22.0 * it, 52.8 - 1.2 * it) }

/** A sail in row [row] of a gale (1 is the lowest). ([x], [y]) is the middle of its canvas, which counts as level [level]. */
class Sail(val row: Int, val level: Int, var x: Double, val y: Double, val number: Int) {
    var prevX = x
    /** How full of wind it is (0..1), and how fast it is being carried. */
    var fill = 0.0
    var v = 0.0
    /** The world time she tore it, or -1 while it is whole, and whether it was full. */
    var tornAt = -1.0
    var tornFull = false
}

/**
 * One gale: its rows of sails and its gusts. [first] is its lowest level, and its cloud is the last of its [levels].
 * The trampoline under it is at [from].
 */
class Gale(val rules: GaleRules, val hard: Int, val first: Int, val levels: Int, from: Double, cfg: Config, val spec: WorldSpec, hash: (Int, Int) -> Double) {
    val level: GaleLevel = GALE_LEVELS[hard - 1]
    val last: Int = first + levels - 1
    private val gap = cfg.gap
    /** The heights of the last trampoline under it and of the cloud on top. */
    val foot: Double = -(first - 1) * cfg.gap
    val top: Double = -last * cfg.gap
    /**
     * The rows are as far apart as a plain bounce goes here next to one on Earth, so that in a light world, where it
     * goes higher, she cannot outrun the gust by skipping rows.
     */
    val rows: Int = jsRound((foot - top) / (cfg.gap * spec.launch * spec.launch / spec.gravity)) - 1
    val rowGap: Double = (foot - top) / (rows + 1)
    /** How long the gust takes to cross the sky: as long as a full throw takes to come down [GaleRules.galeBand] rows up. */
    val cross: Double = run {
        val g = cfg.gravity * spec.gravity
        val v = rules.galeFull * spec.launch
        (v + sqrt(max(0.0, v * v - 2 * g * rules.galeBand * rowGap))) / g
    }
    private val pace = cross / EARTH_CROSS
    val every: Double = rules.galeEvery * pace
    val blows: Double = rules.galeBlows * pace
    private val width = cfg.worldWidth
    /** Where one sail of each row is to begin with: a step to one side of the one under it (the first, of the trampoline), and in the sky. */
    private val line = DoubleArray(rows).also { line ->
        var x = from
        for (r in 0 until rows) {
            val step = (rules.galeStep + hash(first + r, 71) * (rules.galeStepMost - rules.galeStep)) * (if (hash(first + r, 72) < 0.5) 1 else -1)
            x += if (x + step in EDGE..width - EDGE) step else -step
            line[r] = x
        }
    }
    // (the first gust blows away from the nearer side, or it would carry the first sails off before she could go on)
    private val turn = if (line[0] > width / 2) 1 else 0

    /** The world time she arrived, which the gusts are counted from, or -1 before that. */
    var began = -1.0

    // A row is a loop a little wider than the sky: a sail that is carried off one side comes back, mended, at the other.
    private val inRow = max(2, ceil((width + 2 * MARGIN) / level.apart).toInt())
    private val loop = inRow * level.apart
    val margin: Double = (loop - width) / 2
    val sails: List<List<Sail>> = List(rows) { r ->
        val y = foot - (r + 1) * rowGap
        val shift = (line[r] + margin).mod(level.apart)
        List(inRow) { Sail(r + 1, max(first, min(last - 1, jsRound(-y / cfg.gap))), -margin + shift + it * level.apart, y, it) }
    }

    fun band(row: Int): Int = (row - 1) / rules.galeBand
    val bands: Int get() = band(rows) + 1
    /** Which way the wind blows in [band]: 1 is to the right. */
    fun dir(band: Int): Int = if ((band + turn) % 2 == 0) 1 else -1
    /**
     * One row of sails is one level of a fall, however far apart the rows are in this world. This counts them all the
     * way: 0 is the trampoline under the gale, then its rows, then the cloud, and trampolines below and above those.
     */
    fun stepOf(level: Int): Int {
        if (level < first) return level - first + 1
        if (level >= last) return rows + 1 + level - last
        var row = rows
        while (row > 1 && sails[row - 1][0].level > level) row--
        return row
    }
    /** The height of step [n] (see [stepOf]). */
    fun heightOf(n: Int): Double = when {
        n <= 0 -> foot - n * gap
        n > rows -> top - (n - rows - 1) * gap
        else -> foot - n * rowGap
    }
    /** The row nearest to height [y]. */
    fun rowAt(y: Double): Int = jsRound((foot - y) / rowGap).coerceIn(1, rows)
    fun holds(y: Double): Boolean = y < foot && y > top

    /** The world time the front of gust [n] enters [band]. */
    fun enters(n: Int, band: Int): Double = began + rules.galeFirst * pace + n * every + band * cross
    /** How long ago the front of the latest gust passed [x] in [band], at world time [t], or -1 if none has yet. */
    fun since(band: Int, x: Double, t: Double): Double {
        if (began < 0) return -1.0
        val s = t - enters(0, band) - (if (dir(band) > 0) x else width - x) / width * cross
        return if (s < 0) -1.0 else s % every
    }
    /** How hard it blows at [x] in [band] at world time [t]: 0 (still) to 1. */
    fun strength(band: Int, x: Double, t: Double): Double {
        val s = since(band, x, t)
        return when {
            s < 0 || s > blows -> 0.0
            s < RISES -> s / RISES
            s > blows - FALLS -> (blows - s) / FALLS
            else -> 1.0
        }
    }
    /** The push of the wind on her at ([x], [y]) when she is going sideways at [vx]. */
    fun windAt(x: Double, y: Double, t: Double, vx: Double = 0.0): Double =
        band(rowAt(y)).let { (dir(it) * level.wind - vx) * strength(it, x, t) * rules.galePush }

    /** Carries the sails along for [dt] seconds, up to world time [t]. */
    fun step(t: Double, dt: Double) {
        for (row in sails) {
            val band = band(row[0].row)
            val d = dir(band)
            // (a row moves as one, or the sails the gust reaches first would catch up with the others and leave a hole)
            var blow = 0.0
            for (i in 0 until PROBES) blow += strength(band, width * (i + 0.5) / PROBES, t) / PROBES
            val v = d * (rules.galeDrift + level.wind * blow)
            for (s in row) {
                s.prevX = s.x
                s.v = v
                s.fill = strength(band, s.x, t)
                s.x += v * dt
                if (if (d > 0) s.x > width + margin else s.x < -margin) { s.x -= d * loop; s.prevX = s.x; s.tornAt = -1.0 }
            }
        }
    }

    /** The whole sail her feet have come down through on the way from height [before] to [now] at [x], or null. */
    fun under(x: Double, before: Double, now: Double, reach: Double, slop: Double): Sail? {
        val row = sails[rowAt(now) - 1]
        val y = row[0].y
        if (before > y + slop || now < y) return null
        return row.firstOrNull { it.tornAt < 0 && abs(it.x - x) < level.half + reach }
    }

    private companion object {
        /** How long the gust takes to cross the sky on Earth. */
        const val EARTH_CROSS = 1.46
        /** How long the wind takes to get up at a place as the front passes, and to die down again behind it. */
        const val RISES = 0.16
        const val FALLS = 0.6
        const val PROBES = 5
        const val MARGIN = 115.0
        /** How near the side of the sky a sail of the [line] can be. */
        const val EDGE = 80.0
    }
}
