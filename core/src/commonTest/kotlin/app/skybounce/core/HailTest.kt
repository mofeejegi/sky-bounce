package app.skybounce.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The hailstorm: where it is, how it falls, what it does to her and what keeps it off her. */
class HailTest {
    private val h = Config().fixedStep

    private fun Run.stepN(n: Int, input: StepInput = StepInput(), until: () -> Boolean = { false }): MutableList<GameEvent> {
        val ev = mutableListOf<GameEvent>()
        for (k in 0 until n) { step(input, h, ev); if (until()) break }
        return ev
    }
    /** A run that has just been warned of the first storm there is, with stones all the way down to its foot. */
    private fun storm(cfg: Config = Config(startLevel = 168)): Run {
        val run = Run(cfg).also { it.start() }
        run.stepN(600, until = { run.hail != null })
        val span = assertNotNull(run.hail, "a storm begins")
        run.time += (span.top - span.floor) * run.cfg.gap / run.hailSpeed(span)
        return run
    }
    /** A stone about half-way down, with nothing near it for it to break on. */
    private fun Run.stone(level: Int = hail!!.let { (it.top + it.floor) / 2 }): Int = hailstones(hail!!, time).filter { n ->
        val x = hailX(hail!!, n); val y = hailY(hail!!, n, time)
        !hailBroken(n) && platforms.none { abs(it.x - x) < 130 && abs(it.y - y) < 160 } && meteors.none { abs(it.x(time) - x) < 130 && abs(it.y(time) - y) < 160 }
    }.minBy { abs(hailY(hail!!, it, time) + level * cfg.gap) }
    /** Puts her right under stone [n], out of reach of it still, on her way up into it. */
    private fun Run.under(n: Int, below: Double = 70.0) {
        player.x = hailX(hail!!, n); player.y = hailY(hail!!, n, time) + below; player.vx = 0.0; player.vy = -200.0
        prevPlayer.x = player.x; prevPlayer.y = player.y
        topLevel = maxOf(topLevel, levelAt(player.y)); support = topLevel
        maintainWindow()
    }

    @Test fun oneAtTheEntranceOfAZoneUnderItsThermal() {
        val run = Run().also { it.start() }
        assertNull(run.hailIn(0))
        assertEquals(HailSpan(from = 168, top = 203, floor = 167, hard = 2), run.hailIn(1))
        for (slot in 1..9) {
            val span = run.hailIn(slot)
            if (run.hailOver(slot - 1) != null) { assertNull(span); continue }
            assertNotNull(span, "zone ${slot + 1}")
            val piece = run.pieceAt(span.top)
            assertEquals(SetPiece.Thermal, run.pieceKind(piece), "it falls out of the thermal's cloud")
            assertTrue(run.isCushion(span.top) && run.isCushion(span.floor), "from one cloud to another")
            assertTrue(span.from in span.floor..run.slotStartLevel(slot), "she is warned before the gate")
            // it is over before the Keeper comes: he starts above the same cloud
            for (level in span.from..span.top) assertTrue(run.chaseAt(level) < 0, "no Keeper on level $level")
        }
        // a head start begins in a zone of its own, which has none
        val late = Run(Config(startLevel = run.slotStartLevel(3) + 2)).also { it.start() }
        assertNull(late.hailIn(3)); assertNotNull(late.hailIn(4))
        assertNull(Run(Config(hail = HailRules(hails = false))).hailIn(2))
    }

    @Test fun oneOverEveryOtherMeteorShowerAndNoneAtTheEntranceAfterIt() {
        val run = Run().also { it.start() }
        assertEquals(listOf(2, 6, 10), (0..12).filter { run.hailOver(it) != null }, "the showers of zones 3, 7 and 11")
        assertEquals(listOf(1, 2, 4, 5, 6, 8, 9, 10, 12), (0..12).filter { run.hailIn(it) != null }, "every entrance but those of zones 1, 4, 8 and 12")
        assertEquals(HailSpan(from = 468, top = 515, floor = 474, hard = 6), run.hailOver(2))
        for (slot in listOf(2, 6, 10)) {
            val span = run.hailOver(slot)!!
            assertEquals(SetPiece.Meteors, run.pieceKind(run.pieceAt(span.top)))
            assertTrue(run.isCushion(span.top), "it falls out of the shower's own cloud")
            assertEquals(run.pieceFirstLevel(run.pieceAt(span.top)), span.floor, "and into the one at its foot")
            for (level in span.from..span.top) assertTrue(run.chaseAt(level) < 0, "no Keeper on level $level")
        }
        // however many showers have it, there is a long way with none after each storm
        for (every in 1..3) Run(Config(hail = HailRules(hailShowerEvery = every))).let { r ->
            val all = (0..12).flatMap { listOfNotNull(r.hailIn(it), r.hailOver(it)) }
            all.zipWithNext { a, b -> assertTrue(b.from - a.top > 80, "$a, then $b") }
        }
        assertEquals(501, Run(Config(hail = HailRules(hailShowerLevels = 14))).hailOver(2)!!.from, "over its last levels only")
        fun zones(every: Int) = Run(Config(hail = HailRules(hailShowerEvery = every))).let { r -> (0..10).filter { r.hailOver(it) != null } }
        assertEquals(listOf(2, 4, 6, 8, 10), zones(1)); assertEquals(listOf(2, 8), zones(3)); assertEquals(emptyList(), zones(0))
        assertNull(Run().also { it.configure(Dash.config(0)) }.hailOver(2), "the Dash has places of its own")
    }

    @Test fun afterHailInAShowerSheEntersTheNextZoneWithNone() {
        val run = Run(Config(startLevel = 468)).also { it.start() }
        assertEquals(1, run.stepN(2).count { it is GameEvent.HailWarned })
        assertEquals(run.hailOver(2), run.hail)
        fun hold(level: Int) { run.topLevel = level; run.support = level; run.player.y = -(level + 0.5) * run.cfg.gap; run.player.vy = 0.0; run.player.vx = 0.0; run.maintainWindow() }
        hold(515)
        assertEquals(1, run.stepN(2).count { it is GameEvent.HailPassed }, "it is over at the shower's cloud")
        for (level in 516 until run.hailIn(4)!!.from) { hold(level); assertTrue(run.stepN(2).none { it is GameEvent.HailWarned }, "level $level") }
        assertNull(run.hail)
        hold(run.hailIn(4)!!.from)
        assertTrue(run.stepN(2).any { it is GameEvent.HailWarned }, "the next is at the entrance of zone 5")
    }

    @Test fun itFallsStraightDownTheSameForEverybodyAndHarderEachTime() {
        val a = storm(); val b = storm()
        val span = a.hail!!
        assertEquals(span, b.hail); assertEquals(a.hailSince, b.hailSince)
        for (n in a.hailstones(span, a.time)) {
            assertEquals(a.hailX(span, n), b.hailX(span, n))
            assertEquals(a.hailSpeed(span), a.hailY(span, n, a.time + 1) - a.hailY(span, n, a.time), 1e-6)
            assertTrue(a.hailX(span, n) in 40.0..720.0)
            // (each is well to one side of the one before it, so there is a way between them)
            assertTrue(abs(a.hailX(span, n) - a.hailX(span, n + 1)) > 120, "stones $n and ${n + 1}")
            assertTrue(a.hailY(span, n, a.time) >= -span.top * a.cfg.gap - 1e-6, "none above its cloud")
        }
        val run = Run().also { it.start() }
        val storms = (1..9).mapNotNull { run.hailIn(it) }.filter { run.worldAt(it.top) <= 1 }
        assertTrue(storms.size > 4)
        storms.zipWithNext { x, y -> assertTrue(run.hailSpeed(y) > run.hailSpeed(x) && run.hailGap(y) <= run.hailGap(x) || y.hard == 10) }
        HAIL_LEVELS.zipWithNext { x, y -> assertTrue(y.speed > x.speed && y.gap <= x.gap) }
        assertEquals(10, run.cfg.hail.hailSteps.last(), "a run goes no further than level 10")
    }

    /** The storms of a run one after another, wherever they are: levels 2, 4, 6, 8 and 10, and 10 from there on. */
    @Test fun eachStormOfARunIsTwoLevelsHarderUpToTen() {
        fun levels(run: Run) = (0..12).flatMap { listOfNotNull(run.hailIn(it), run.hailOver(it)) }.map { it.from to it.hard }
        val all = levels(Run().also { it.start() })
        assertEquals(listOf(2, 4, 6, 8, 10, 10, 10, 10, 10, 10, 10, 10), all.map { it.second })
        assertEquals(listOf(1, 2, 2, 4, 5), all.take(5).map { (from, _) -> Run().zoneSlot(from + 6) }, "at the entrances of zones 2, 3, 5 and 6, and over the shower of zone 3")
        // it goes by the place: a head start meets each of them as hard as it is in a run from the ground
        val late = Run(Config(startLevel = Run().slotStartLevel(2) + 2)).also { it.start() }
        assertEquals(all.drop(2), levels(late))
        assertEquals(252.0 to 150.0, Run().let { it.hailSpeed(it.hailIn(1)!!) to it.hailGap(it.hailIn(1)!!) })
        assertEquals(424.0 * 0.85 to 90.0, Run().let { it.hailSpeed(it.hailIn(5)!!) to it.hailGap(it.hailIn(5)!!) })
        assertEquals(6, Dash.HAIL.hard)
    }

    @Test fun aHitCancelsHerJumpAndFreezesTheBoostAndTheDash() {
        val run = storm()
        run.balloon = 0; run.dash = 2; run.rescue = true
        run.under(run.stone()); run.player.vy = -600.0; run.player.vx = 150.0
        val hit = run.stepN(60, until = { run.stunned > 0 })
        assertEquals(1, hit.count { it is GameEvent.HailHit })
        assertEquals(RunStatus.Playing, run.status, "the run goes on")
        assertEquals(0.0, run.player.vx); assertEquals(0.0, run.player.vy, "she stops climbing and drifting")
        assertFalse(run.useRescue()); assertFalse(run.useDash(1.0))
        assertTrue(run.rescue && run.dash == 2 && run.player.vy == 0.0, "neither is spent")
        // three seconds later all of it is over at once
        val from = run.clock
        run.player.y = -(run.hail!!.top + 1.0) * run.cfg.gap; run.topLevel = run.hail!!.top; run.maintainWindow() // (over the storm's cloud, where nothing else happens)
        assertEquals(1, run.stepN(600, until = { run.stunned == 0.0 }).count { it is GameEvent.HailThawed })
        assertEquals(3.0, run.clock - from, 0.02)
        assertTrue(run.useDash(1.0)); assertTrue(run.useRescue())
    }

    @Test fun stunnedSheIsSlowedAlongTheSameArcAndTheSkyIsNot() {
        fun drop(stun: Boolean): Triple<Double, Double, Double> {
            val run = storm(); run.dash = 0
            if (stun) { run.under(run.stone()); run.stepN(60, until = { run.stunned > 0 }) }
            val p = run.player
            p.x = 380.0; p.y = -186.5 * run.cfg.gap; p.vx = 0.0; p.vy = -300.0
            val n = run.hailstones(run.hail!!, run.time).last; val stone = run.hailY(run.hail!!, n, run.time); val y = p.y
            run.stepN(24)
            return Triple(y - p.y, p.vy, run.hailY(run.hail!!, n, run.time) - stone)
        }
        val free = drop(false); val slow = drop(true)
        assertTrue(slow.first in free.first * 0.5..free.first * 0.75, "she rose ${slow.first}, and ${free.first} when free")
        assertTrue(slow.second < free.second, "gravity takes longer over it too")
        assertEquals(free.third, slow.third, 1e-6, "the hail falls as fast as ever")
    }

    @Test fun aSafetyBalloonIsForTheFallNotForTheStone() {
        val run = storm()
        run.balloon = 2; run.dash = 1; run.rescue = true
        run.under(run.stone()); run.player.vy = -600.0; run.player.vx = 150.0
        val hit = run.stepN(60, until = { run.stunned > 0 })
        assertEquals(1, hit.count { it is GameEvent.HailHit })
        assertTrue(run.stunned > 0 && run.balloon == 2, "she is stunned like anybody else, and the balloons are whole")
        assertFalse(run.useDash(1.0) || run.useRescue())
        // she comes down past the recovery line while she is still stunned: one of them saves her, and the run goes on
        run.player.y = run.deathCenterY - run.cfg.balloonMargin - 30; run.player.vy = 300.0
        val fall = run.stepN(240, until = { run.balloon < 2 })
        assertTrue(run.stunned > 0, "it saves her while she is stunned")
        assertEquals(1, fall.count { it is GameEvent.BalloonSaved })
        assertEquals(1, run.balloon, "one fall, one balloon")
        assertTrue(run.player.vy < 0); assertEquals(RunStatus.Playing, run.status)
        run.stepN(30); assertEquals(RunStatus.Playing, run.status)
        // with none left, the same fall ends the run
        val last = storm(); last.balloon = 0
        last.under(last.stone()); last.stepN(60, until = { last.stunned > 0 })
        last.player.y = last.deathCenterY - last.cfg.balloonMargin - 30; last.player.vy = 300.0
        last.stepN(600, until = { last.status == RunStatus.Over })
        assertEquals(RunStatus.Over, last.status)
    }

    @Test fun whileSheIsStunnedOtherStonesGoByWithoutHarm() {
        val run = storm()
        run.balloon = 0
        run.under(run.stone())
        run.stepN(60, until = { run.stunned > 0 })
        run.balloon = 2
        // held under one stone after another until it is over
        val events = mutableListOf<GameEvent>(); val met = HashSet<Int>()
        while (run.stunned > 0) {
            val n = run.hailstones(run.hail!!, run.time).firstOrNull { !run.hailBroken(it) && abs(run.hailY(run.hail!!, it, run.time) - run.player.y) < 60 }
            if (n != null) { run.player.x = run.hailX(run.hail!!, n); if (abs(run.hailY(run.hail!!, n, run.time) - run.player.y) < 10) met += n }
            run.player.vx = 0.0; run.player.vy = 0.0
            events += run.stepN(1)
        }
        assertTrue(met.size > 1, "she met ${met.size}")
        assertTrue(events.none { it is GameEvent.HailHit || it is GameEvent.HailBroken && (it.on == HailBreak.Dash || it.on == HailBreak.Mist) } && run.balloon == 2, "none of them hits her, or breaks on her")
        // one that is still going by as it ends does not hit her then
        val late = storm()
        late.under(late.stone()); late.stepN(60, until = { late.stunned > 0 })
        while (late.stunned > 0) {
            val n = late.hailstones(late.hail!!, late.time).last { late.hailY(late.hail!!, it, late.time) > -(late.hail!!.top - 4) * late.cfg.gap }
            late.player.x = late.hailX(late.hail!!, n); late.player.y = late.hailY(late.hail!!, n, late.time); late.player.vx = 0.0; late.player.vy = 0.0
            assertTrue(late.stepN(1).none { it is GameEvent.HailHit })
        }
        assertTrue(late.stepN(6).none { it is GameEvent.HailHit })
    }

    @Test fun aStoneIsHarmlessUntilItIsTenMetersClearOfItsCloud() {
        var ghosts = 0; var solid = 0
        for (cfg in listOf(Dash.config(0).copy(startLevel = Dash.HAIL.from), Config(startLevel = 468))) for (wait in 0 until 40) {
            val run = storm(cfg); run.stepN(wait * 7); run.balloon = 0
            val span = run.hail!!; val sky = -span.top * run.cfg.gap
            for (n in run.hailstones(span, run.time).reversed()) { // the ones that have just come out first
                val y = run.hailY(span, n, run.time); val drop = y - sky
                if (run.hailBroken(n) || drop > 330 || run.stunned > 0) continue
                run.player.x = run.hailX(span, n); run.player.y = y; run.player.vx = 0.0; run.player.vy = 0.0
                val hit = run.stepN(1).any { it is GameEvent.HailHit }
                // (the cloud is drawn down to 130 under its level, and 100 are 10 m)
                if (drop < 222) { assertFalse(hit, "$drop under the cloud"); assertFalse(run.hailSolid(y)); ghosts++ }
                if (drop > 235 && hit) { assertTrue(run.hailSolid(y)); solid++ }
            }
        }
        assertTrue(ghosts > 40 && solid > 10, "$ghosts ghosts, $solid solid")
        // one that formed around her goes on without a hit
        val run = storm(Dash.config(0).copy(startLevel = Dash.HAIL.from)); run.balloon = 0
        val span = run.hail!!; val sky = -span.top * run.cfg.gap
        run.stepN(200, until = { run.hailstones(span, run.time).any { !run.hailBroken(it) && run.hailY(span, it, run.time) - sky in 180.0..200.0 } })
        val n = run.hailstones(span, run.time).first { !run.hailBroken(it) && run.hailY(span, it, run.time) - sky in 180.0..200.0 }
        repeat(60) {
            run.player.x = run.hailX(span, n); run.player.y = run.hailY(span, n, run.time); run.player.vx = 0.0; run.player.vy = 0.0
            assertTrue(run.stepN(1).none { it is GameEvent.HailHit })
        }
        assertTrue(run.hailSolid(run.player.y))
    }

    @Test fun aTurnOfTheDashEndsInTheHailOnlyIfAStoneHitHer() {
        val run = storm(Dash.config(0).copy(startLevel = Dash.HAIL.from)); run.balloon = 0
        val level = (Dash.HAIL.floor + Dash.HAIL.top) / 2
        fun at(level: Int): DashPlace { run.player.y = -(level + 0.5) * run.cfg.gap; return Dash.placeOf(run) }
        assertEquals(DashPlace.Meteors, at(level), "in the storm, and nothing has hit her")
        run.under(run.stone())
        run.stepN(60, until = { run.stunned > 0 })
        assertTrue(run.stunned > 0)
        assertEquals(DashPlace.Hail, Dash.placeOf(run))
        run.stepN(600, until = { run.stunned == 0.0 })
        assertEquals(DashPlace.Hail, at(level), "it cost her the time, also once she has thawed")
        assertEquals(DashPlace.Trampolines, at(Dash.HAIL.floor - 3), "but not anywhere else")
        assertEquals(DashPlace.Meteors, at(Dash.COURSE[6].offset + 3))
        run.start()
        assertEquals(DashPlace.Meteors, at(level), "and the next turn starts clean")
    }

    @Test fun aDashBreaksTheStonesItMeets() {
        val run = storm()
        val n = run.stone()
        run.under(n, below = 45.0)
        run.dash = 1
        val events = run.stepN(1, StepInput(dash = true)) + run.stepN(20)
        assertEquals(RunStatus.Playing, run.status)
        assertTrue(run.hailBroken(n))
        assertTrue(events.any { it is GameEvent.HailBroken && it.on == HailBreak.Dash })
        assertEquals(0, run.dash, "a dash is spent, as ever")
    }

    @Test fun theMistOfTheThermalKeepsItOffHer() {
        val run = storm()
        val span = run.hail!!
        run.under(run.stone(level = span.top - 6), below = 90.0)
        assertTrue(run.inMist(run.player.y))
        val events = run.stepN(900, until = { run.topLevel >= span.top })
        assertEquals(RunStatus.Playing, run.status)
        assertTrue(events.any { it is GameEvent.HailBroken && it.on == HailBreak.Mist })
        assertTrue(events.none { it is GameEvent.HailHit })
        // a thermal with no storm over it has none
        assertFalse(Run().also { it.start() }.inMist(-20 * Config().gap))
    }

    @Test fun trampolinesAndMeteorsStopIt() {
        val run = storm()
        val mats = run.stepN(480).filterIsInstance<GameEvent.HailBroken>().filter { it.on == HailBreak.Mat }
        assertTrue(mats.isNotEmpty(), "some break on trampolines")
        val open = Run(run.cfg.copy(hail = HailRules(hailBreaks = false))).also { it.start() }
        assertTrue(open.stepN(1200).none { it is GameEvent.HailBroken })
        val dash = storm(Dash.config(0).copy(startLevel = Dash.HAIL.from))
        dash.topLevel = 108; dash.player.y = -110 * dash.cfg.gap; dash.maintainWindow(); dash.held = true
        assertTrue(dash.stepN(960).any { it is GameEvent.HailBroken && it.on == HailBreak.Rock }, "some break on meteors")
    }

    @Test fun theDashHasOneStormOverItsSecondMeteorShower() {
        val run = Run().also { it.configure(Dash.config(0)); it.start() }
        val span = run.cfg.hail.hailAt.single()
        val piece = run.pieceAt(span.top)
        assertEquals(SetPiece.Meteors, run.pieceKind(piece))
        assertEquals(1, (0 until piece).count { run.pieceKind(it) == SetPiece.Meteors }, "the second one")
        assertTrue(run.isCushion(span.top)); assertEquals(run.pieceFirstLevel(piece), span.floor)
        for (level in span.from..span.top) assertTrue(run.chaseAt(level) < 0, "no Keeper on level $level")
        for (world in 0 until Profile.WORLDS) assertEquals(span, Dash.config(world).hail.hailAt.single())
    }

    @Test fun inTheDashItIsTheSameButNeverWhileSheIsHeld() {
        fun turn() = storm(Dash.config(0).copy(startLevel = Dash.HAIL.from))
        val hit = turn().also { it.under(it.stone()) }
        assertEquals(1, hit.stepN(60).count { it is GameEvent.HailHit })
        assertTrue(hit.status == RunStatus.Playing && hit.stunned > 0)
        val held = turn().also { it.under(it.stone()); it.held = true }
        assertTrue(held.stepN(240).none { it is GameEvent.HailHit })
        // carried back after a fall, she is not made to wait twice: the stun is over
        hit.held = true
        assertTrue(hit.stepN(1).any { it is GameEvent.HailThawed } && hit.stunned == 0.0)
    }
}
