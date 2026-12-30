package app.skybounce.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Gale: where it is, how the gust climbs, what a sail does, and that it can be climbed in every world. */
class GaleTest {
    private val h = Config().fixedStep

    /** Where the gales of a run from [world] are, as (zone counted from 1, height in metres, level of difficulty). */
    private fun gales(world: Int, zones: Int, cfg: Config = Config()): List<Triple<Int, Int, Int>> {
        val run = Run(cfg.copy(startWorld = world))
        return (0 until zones * cfg.pieces.size).filter { run.pieceKind(it) == SetPiece.Gale }.map {
            Triple(it / cfg.pieces.size + 1, jsRound(run.pieceFirstLevel(it) * cfg.gap / cfg.unitsPerMeter), cfg.gale.galeSteps[min(run.galeNumber(it), 3)])
        }
    }

    /** A run at the foot of the first gale, which has just been laid out. */
    private fun atFoot(world: Int = 0, hard: Int = 3, seed: Long = Config().seed): Run =
        Run(Config(startWorld = world, startLevel = START, seed = seed, gale = GaleRules(galeSteps = listOf(hard)))).also { it.start() }

    private fun Run.until(seconds: Double = 60.0, input: StepInput = StepInput(), done: () -> Boolean): MutableList<GameEvent> {
        val ev = mutableListOf<GameEvent>()
        var n = (seconds / h).toInt()
        while (n-- > 0 && !done()) step(input, h, ev)
        return ev
    }
    /** Holds her still over the foot of the gale until world time has moved on by [seconds]. */
    private fun Run.hover(seconds: Double, x: Double = 380.0) {
        val g = gales.first(); val end = time + seconds
        while (time < end) { player.x = x; player.y = g.foot - 60.0; player.vx = 0.0; player.vy = 0.0; step(StepInput(), h) }
    }
    /** Drops her onto [s] from just above it. */
    private fun Run.dropOn(s: Sail, off: Double = 0.0): GameEvent.SailBounce? {
        player.x = s.x + off; player.y = s.y - 30.0; player.vx = 0.0; player.vy = 300.0
        prevPlayer.x = player.x; prevPlayer.y = player.y
        topLevel = max(topLevel, s.level)
        val before = bounces
        return until(0.2) { bounces > before }.filterIsInstance<GameEvent.SailBounce>().firstOrNull()
    }

    // ---- where they are

    @Test fun inTheLastBalloonFieldBeforeEachNewWorldAndOnceMoreOnEarth() {
        // from Earth: in its second and fourth zones, then in Space's fourth (its second has no second field, the Keeper being
        // in it); the harder the later
        assertEquals(
            listOf(Triple(2, 3554, 2), Triple(4, 7556, 4), Triple(8, 15560, 6), Triple(11, 20562, 8), Triple(14, 27554, 8), Triple(17, 32557, 8)),
            gales(0, 19),
        )
        // from any other world its third zone is the Keeper's, who has the only field there, so it is in the second
        for (world in 2..4) assertEquals(listOf(2 to 2, 6 to 4), gales(world, 6).map { it.first to it.third }, "world $world")
        assertEquals(listOf(2 to 2, 4 to 4), gales(1, 6).map { it.first to it.third }, "and from Space in its second and its last")
        // (from Europa, Earth comes next, and its second zone has no second balloon field on that run)
        assertEquals(listOf(2 to 2, 7 to 4), gales(5, 10).map { it.first to it.third })
    }

    @Test fun neverInPlaceOfAMeteorShowerOrTheKeepersField() {
        for (world in 0..5) {
            val run = Run(Config(startWorld = world)); val calm = Run(Config(startWorld = world, gale = GaleRules(gales = false)))
            for (piece in 0 until 60 * 4) {
                if (run.pieceKind(piece) != SetPiece.Gale) { assertEquals(calm.pieceKind(piece), run.pieceKind(piece)); continue }
                assertEquals(SetPiece.Balloons, calm.pieceKind(piece))
                assertTrue(run.chaseAt(run.pieceFirstLevel(piece)) < 0, "the Keeper is not there")
            }
        }
        // the Dash has none
        val dash = Run(Dash.config())
        assertTrue((0 until 40).none { dash.pieceKind(it) == SetPiece.Gale })
    }

    @Test fun itLeavesEveryTrampolineWhereItWas() {
        val run = Run(Config(startLevel = START)); val calm = Run(Config(startLevel = START, gale = GaleRules(gales = false)))
        assertEquals(calm.platforms.map { listOf(it.i, it.base, it.w, it.type, it.ghost) }, run.platforms.map { listOf(it.i, it.base, it.w, it.type, it.ghost) })
        assertEquals(1, run.gales.size); assertTrue(run.balloons.isEmpty()); assertTrue(calm.balloons.isNotEmpty())
    }

    // ---- the gust

    @Test fun theGustZigzagsUpThreeRowsAtATimeAsFastAsAFullSailThrows() {
        for (world in 0..5) {
            val run = atFoot(world); val g = run.gales.single()
            assertTrue(g.began < 0); run.hover(0.1); assertTrue(g.began > 0)
            assertEquals(3, g.rules.galeBand); assertTrue(g.rows in 23..27, "${g.rows} rows")
            for (band in 1 until g.bands) assertEquals(-g.dir(band - 1), g.dir(band), "the next three rows blow the other way")
            // it leaves one side at the moment it starts back from there, three rows higher
            val out = if (g.dir(0) > 0) 760.0 else 0.0
            val turns = g.enters(0, 1)
            assertEquals(0.0, g.strength(0, out, turns - 0.01)); assertTrue(g.strength(0, out, turns + 0.1) > 0.5)
            assertEquals(0.0, g.strength(1, out, turns - 0.01)); assertTrue(g.strength(1, out, turns + 0.1) > 0.5)
            // and a full sail thrown as it passes comes down three rows up just as it gets there
            val gravity = run.cfg.gravity * g.spec.gravity; val v = g.rules.galeFull * g.spec.launch
            assertEquals(3 * g.rowGap, v * g.cross - gravity * g.cross * g.cross / 2, 1e-6)
            // a plain bounce does not clear two rows, or she would outrun it
            val plain = run.cfg.launchNormal * g.spec.launch
            assertTrue(plain * plain / (2 * gravity) in 1.2 * g.rowGap..1.95 * g.rowGap, "world $world")
        }
    }

    @Test fun thereIsNoWindButTheGustAndNoneAboveTheCloud() {
        val run = atFoot(3); val g = run.gales.single()
        assertTrue(abs(run.windAt(380.0, g.foot + 200.0, 40.0)) > 0, "Jupiter's own wind under it")
        run.hover(0.1)
        assertEquals(0.0, run.windAt(380.0, g.foot - 100.0, run.time), 1e-9)
        val blows = g.enters(0, 0) + g.cross
        assertEquals(g.dir(0) * g.level.wind * g.rules.galePush, run.windAt(380.0, g.foot - 100.0, blows), 1e-9)
        assertNull(run.galeAt(g.top - 1.0)); assertNull(run.galeAt(g.foot + 1.0))
    }

    // ---- the sails

    @Test fun aSlackSailGivesAPlainBounceAndTears() {
        val run = atFoot(); val g = run.gales.single(); run.hover(0.5); run.rescue = false
        val s = g.sails[0].minBy { abs(it.x - 380.0) }
        val e = assertNotNull(run.dropOn(s))
        assertTrue(!e.full && e.ride == 0); assertEquals(565.0, e.speed); assertTrue(run.rescue, "the boost is back")
        assertTrue(s.tornAt > 0, "it tore")
        assertNull(run.dropOn(s), "she falls through a torn sail")
    }

    @Test fun aFullSailThrowsHerThreeRowsUpAndTears() {
        for (world in 0..5) {
            val run = atFoot(world); val g = run.gales.single()
            run.hover(0.1)
            var s: Sail? = null
            while (s == null) { run.hover(0.05); s = g.sails[0].firstOrNull { it.x in 100.0..660.0 && it.fill > 0.9 } }
            val e = assertNotNull(run.dropOn(s), "world $world")
            assertTrue(e.full && s.tornFull && s.tornAt > 0); assertEquals(1, e.ride)
            assertEquals(790.0 * g.spec.launch, e.speed)
            var top = run.player.y
            run.until(5.0) { top = min(top, run.player.y); run.player.vy > 0 }
            assertTrue(s.y - top in 3 * g.rowGap..4 * g.rowGap, "three rows and not four in world $world")
        }
    }

    @Test fun sailsComeBackMendedAndRowsStayWhole() {
        val run = atFoot(hard = 9); val g = run.gales.single(); run.hover(0.5)
        g.sails[4].forEach { it.tornAt = run.time }
        var whole = 0
        repeat(120) {
            run.hover(0.5)
            for (row in g.sails) for (k in 1 until row.size) {
                val gap = row.map { it.x }.sorted().zipWithNext { a, b -> b - a }
                assertTrue(gap.all { abs(it - g.level.apart) < 1e-6 }, "the sails of a row keep their places")
            }
            whole = g.sails[4].count { it.tornAt < 0 }
        }
        assertEquals(g.sails[4].size, whole, "each came round and was mended")
        // none is ever put back where she can see it
        assertTrue(g.margin >= 115.0)
    }

    @Test fun twoLinesOfStarsLeadUpIt() {
        val run = atFoot(); val g = run.gales.single()
        val ev = run.until(3.0) { run.player.y < -g.first * run.cfg.gap - 10.0 }
        assertEquals(SetPiece.Gale, ev.filterIsInstance<GameEvent.SetPieceEntered>().single().kind)
        val stars = run.stars.filter { it.y < g.foot && it.y > g.top }
        assertEquals(2 * (g.rows - 1), stars.size, "none on the cloud"); assertEquals((g.rows - 1) / 3, stars.count { it.value == run.cfg.bigStar })
        assertTrue(stars.all { it.x in 60.0..700.0 })
    }

    @Test fun theSameMovesGiveTheSameRun() {
        fun play(): List<Double> { val run = atFoot(hard = 5); val p = GalePilot(run, 20.0, 4); repeat(4000) { p.step() }; return listOf(run.player.x, run.player.y, run.time, run.starCount.toDouble()) }
        assertEquals(play(), play())
    }

    // ---- a fall

    @Test fun oneRowOfSailsIsOneLevelOfAFall() {
        for (world in 0..5) for (row in listOf(7, 16)) {
            val run = atFoot(world); val g = run.gales.single(); run.hover(0.2)
            assertNotNull(run.dropOn(g.sails[row - 1].minBy { abs(it.x - 380.0) }), "world $world")
            assertEquals(g.foot - (row - 5) * g.rowGap, run.dangerLineY, 1e-6, "five rows under the best one in world $world")
            // she falls past them all, and the meter counts one for each
            run.rescue = false
            val lit = ArrayList<Int>()
            while (run.status == RunStatus.Playing) {
                g.sails.forEach { r -> r.forEach { it.tornAt = run.time } }
                run.step(StepInput(), h)
                val passed = (1..5).count { run.player.y >= g.foot - (row - it) * g.rowGap }
                assertEquals(passed, run.fallDepth, "world $world"); if (run.fallDepth !in lit) lit += run.fallDepth
            }
            assertEquals(listOf(0, 1, 2, 3, 4, 5), lit)
            assertTrue(run.player.y - (g.foot - (row - 5) * g.rowGap) in run.cfg.playerRadius..run.cfg.playerRadius + 15, "and the fifth ends the run")
        }
    }

    @Test fun trampolinesUnderItAndOverItCountToo() {
        for (world in 0..5) {
            val run = atFoot(world); val g = run.gales.single(); val gap = run.cfg.gap
            assertEquals(g.foot + 5 * gap, run.dangerLineY, 1e-6)
            run.hover(0.2); run.dropOn(g.sails[1].minBy { abs(it.x - 380.0) })
            assertEquals(g.foot + 3 * gap, run.dangerLineY, 1e-6, "two rows and three trampolines")
            assertEquals(g.rows + 1, g.stepOf(g.last)); assertEquals(g.top, g.heightOf(g.rows + 1), 1e-6)
            assertEquals(g.top - 2 * gap, g.heightOf(g.stepOf(g.last + 2)), 1e-6)
            for (row in 1..g.rows) assertEquals(row, g.stepOf(g.sails[row - 1][0].level))
        }
    }

    // ---- the gust on her

    @Test fun sheCanMakeHeadwayAgainstAGustAndLessInEachGale() {
        val made = steps.map { hard ->
            val run = atFoot(hard = hard); val g = run.gales.single(); run.hover(0.1)
            // from standing still in the middle of the sky, steering straight into the first gust while it is at its strongest
            val d = g.dir(0)
            fun hold(until: Double, steer: Double) { while (run.time < until) { run.player.y = g.foot - 60.0; run.player.vy = 0.0; run.step(StepInput(steer = steer), h) } }
            val met = g.enters(0, 0) + g.cross / 2 + 0.2
            hold(met, 0.0); run.player.x = 380.0; run.player.vx = 0.0
            hold(met + 1.0, -d.toDouble())
            -d * (run.player.x - 380.0)
        }
        assertTrue(made.last() > 20 && made.zipWithNext().all { (a, b) -> b < a - 5 }, "$made")
    }

    @Test fun withoutSteeringSheIsCarriedAlongWithTheSails() {
        val run = atFoot(hard = steps.first()); val g = run.gales.single(); run.hover(0.1)
        val d = g.dir(0); run.player.x = if (d > 0) 60.0 else 700.0
        val from = run.player.x
        while (run.time < g.enters(0, 0) + g.blows - 0.6) { run.player.y = g.foot - 60.0; run.player.vy = 0.0; run.step(StepInput(), h) }
        assertTrue(d * (run.player.x - from) > 140, "from $from to ${run.player.x}")
    }

    @Test fun nobodyGetsUpByLeaningOnOneEdge() {
        for (side in listOf(-1, 1)) for (seed in 1..8) for (late in listOf(1, 2, 3)) {
            val run = atFoot(hard = steps.first(), seed = seed * 7919L); val g = run.gales.single()
            val ev = mutableListOf<GameEvent>()
            while (run.status == RunStatus.Playing && run.topLevel < g.last && run.time < 200) {
                val boost = run.player.vy > 0 && run.fallDepth >= late
                run.step(StepInput(steer = side.toDouble(), rescue = boost), h, ev)
            }
            assertEquals(RunStatus.Over, run.status, "seed $seed")
        }
    }

    // ---- climbing it

    private val steps = GaleRules().galeSteps

    /** How many of [tries] a scripted player who aims [err] units wide reaches the cloud in. */
    private fun climbs(world: Int, hard: Int, err: Double, tries: Int, finger: Boolean = false): Int =
        (1..tries).count { GalePilot(atFoot(world, hard, it * 7919L), err, it, finger).climb() != null }

    @Test fun theFirstOneCanBeClimbedInEveryWorld() {
        for (world in 0..5) for (finger in listOf(false, true)) assertTrue(climbs(world, steps.first(), 5.0, 20, finger) >= 13, "a steady hand gets up in world $world")
        for (finger in listOf(false, true)) assertTrue(climbs(0, steps.first(), 35.0, 40, finger) in 22..38, "and a less steady one mostly, but not always")
    }
    /** The sky is the same for everybody, so a gale that happened to be laid out badly would stop every player at the same place. */
    @Test fun everyGaleOfARunFromAnyWorldCanBeClimbed() {
        for (world in 0..5) {
            val plan = Run(Config(startWorld = world))
            for (piece in (0 until 80).filter { plan.pieceKind(it) == SetPiece.Gale }) {
                val foot = plan.pieceFirstLevel(piece) - 1
                assertTrue((1..60).any { i -> GalePilot(Run(Config(startWorld = world, startLevel = foot)).also { it.start() }, 20.0, i, waits = i % 3).climb() != null }, "from world $world at level $foot")
            }
        }
    }
    @Test fun eachSailIsAStepFromTheOneUnderItAndThereIsOneInTheSky() {
        for (world in 0..5) for (hard in listOf(1, 5, 9)) {
            val g = atFoot(world, hard).gales.single(); val r = g.rules
            assertTrue(g.level.apart < 760)
            for ((under, row) in g.sails.zipWithNext()) {
                assertTrue(row.any { it.x in 0.0..760.0 })
                val near = under.filter { it.x in 79.0..681.0 }.minOf { a -> row.filter { it.x in 79.0..681.0 }.minOf { abs(it.x - a.x) } }
                assertTrue(near in r.galeStep - 1..r.galeStepMost + 1, "$near")
            }
        }
    }
    @Test fun theHardestOfARunCanStillBeClimbedAndIsHard() {
        for (world in 0..5) assertTrue(climbs(world, steps.last(), 5.0, 20) >= 5, "a steady hand gets up in world $world")
        assertTrue(climbs(0, steps.last(), 50.0, 40) < climbs(0, steps.first(), 50.0, 40) - 8, "and a poor one far less often than in the first")
    }
    @Test fun evenTheLastLevelCanBeClimbedInEveryWorld() {
        for (world in 0..5) assertTrue(climbs(world, GALE_LEVELS.size, 5.0, 30) >= 1, "world $world")
    }

    companion object {
        /** The trampoline under the first gale of a run, in any world. */
        const val START = 308
    }
}

/**
 * A scripted player for the gale. It looks six times a second at where each sail is and how fast it is going at that
 * moment, picks the highest it can get to, and steers for it, aiming about [err] units wide, with the keys or a [finger].
 * First she bounces [waits] times on the trampoline under it: nobody has to rush in.
 */
class GalePilot(val run: Run, private val err: Double, seed: Int, private val finger: Boolean = false, private var waits: Int = 0) {
    private val r = Random(seed * 31 + 5)
    private val h = run.cfg.fixedStep
    private var wait = 0.0
    private var aimX = 0.0
    private var aimT = 0.0
    /** The row she is making for (0 is the trampoline under it all, and below that are more), or [NONE] when she can get to nothing. */
    private var aimRow = NONE
    private var wide = 0.0
    var best = 0
    var full = 0
    var slack = 0

    fun step(events: MutableList<GameEvent> = mutableListOf()) {
        val c = run.cfg; val p = run.player
        val g = run.gales.firstOrNull() ?: return
        val gravity = c.gravity * g.spec.gravity
        val feet = p.y + c.playerRadius
        if (wait <= 0) {
            wait = 0.16
            wide = 0.7 * wide + ((1..6).sumOf { r.nextDouble() } - 3) / 0.707 * err * 0.7
            aimRow = NONE
            val apex = feet - (if (p.vy < 0) p.vy * p.vy / (2 * gravity) else 0.0)
            var row = if (waits > 0) 0 else min(g.rows + 1, ((g.foot - apex) / g.rowGap).toInt())
            while (row >= -4) {
                val y = g.heightOf(row)
                val q = p.vy * p.vy + 2 * gravity * (y - feet)
                val t = if (q < 0) -1.0 else (-p.vy + sqrt(q)) / gravity
                if (t >= 0.03) {
                    if (row > g.rows) { set(row, p.x, t); break }
                    if (row <= 0) { // the trampolines under it: she can always climb back from there
                        val bed = run.platforms.firstOrNull { it.i == g.first - 1 + row && !it.broken && !it.ghost }
                        if (bed != null && abs(bed.x - p.x - p.vx * t * 0.8) < 0.5 * c.steerAccel * t * t * 0.72 + bed.w / 2) { set(row, bed.x, t); break }
                        row--; continue
                    }
                    var need = Double.MAX_VALUE
                    for (s in g.sails[row - 1]) {
                        if (s.tornAt >= 0) continue
                        val x = s.x + s.v * t
                        val far = abs(x - p.x - p.vx * t * 0.8)
                        if (x in 25.0..c.worldWidth - 25.0 && far < min(need, 0.5 * c.steerAccel * t * t * 0.72 + g.level.half * 0.3)) { need = far; set(row, x, t) }
                    }
                    if (aimRow != NONE) break
                }
                row--
            }
        }
        wait -= h; aimT -= h
        val want = if (aimRow == NONE) 0.0 else (aimX + wide - p.x) / max(0.08, aimT)
        val boost = run.rescue && p.vy > 60 && (aimRow == NONE || g.heightOf(aimRow) > -run.topLevel * c.gap + g.rowGap)
        if (boost) wait = 0.0
        val from = events.size
        // (a finger is held over the place she is to come down on, and the game turns that into steering: GameController.steer)
        val steer = if (aimRow == NONE) 0.0 else if (finger) (aimX + wide - p.x) / 70.0 - p.vx / 300.0 else (want - p.vx) / 50.0
        run.step(StepInput(steer = steer.coerceIn(-1.0, 1.0), rescue = boost), h, events)
        for (e in events.subList(from, events.size)) if (e is GameEvent.Landed) waits-- else if (e is GameEvent.SailBounce) { if (e.full) full++ else slack++; best = max(best, e.ride) }
    }
    private companion object { const val NONE = -99 }
    private fun set(row: Int, x: Double, t: Double) { aimRow = row; aimX = x; aimT = t }

    /** Plays until she is on the cloud, and says how long that took, or null if she fell. */
    fun climb(seconds: Double = 150.0): Double? {
        val g = run.gales.first(); val start = run.time
        while (run.status == RunStatus.Playing && run.time - start < seconds) { step(); if (run.topLevel >= g.last) return run.time - start }
        return null
    }
}
