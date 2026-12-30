package app.skybounce.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The sky gets harder with every zone gate: the ramp, the new kinds of trampoline and missing levels. */
class TiersTest {
    private val h = Config().fixedStep
    private val gap = Config().gap

    private fun sky(cfg: Config = Config(), upTo: Int = 174 * 8): Run = Run(cfg).also { run ->
        run.start()
        for (i in run.cfg.initialBeds until upTo) run.generateBed(i)
    }
    private fun Run.stepN(n: Int, input: StepInput = StepInput()): MutableList<GameEvent> {
        val ev = mutableListOf<GameEvent>()
        repeat(n) { step(input, h, ev) }
        return ev
    }
    /** A run with one hand-made bed of [type] at level 400 (tier 2), her falling onto it [off] units from its middle. */
    private fun landingOn(type: BedType, off: Double = 0.0, w: Double = 100.0, phase: Double = 0.0, time: Double = 0.0): Pair<Run, Bed> {
        // (level 400 is inside the stretch where the Keeper comes after her: these are about the mats, so he is switched off)
        val run = Run(Config(chase = ChaseRules(chases = false))).also { it.start() }
        val bed = Bed(400, 380.0, 380.0, -400 * gap, w, 0.0, 0.0, phase, type, null)
        run.platforms.clear(); run.platforms += bed
        run.topLevel = 399
        run.time = time
        run.player.x = 380.0 + off; run.player.y = bed.y - 15.0; run.player.vx = 0.0; run.player.vy = 300.0
        return run to bed
    }
    private fun ordinary(run: Run, tier: Int) = run.platforms.filter { run.tier(it.i) == tier && run.pieceAt(it.i) < 0 }

    @Test fun theFirstZoneIsExactlyAsBeforeAndTiersCanBeSwitchedOff() {
        val on = sky(upTo = 400)
        val off = sky(Config(tiers = false), upTo = 400)
        for (i in 0 until 174) {
            val a = on.platforms[i]; val b = off.platforms[i]
            assertEquals(listOf<Any?>(b.base, b.w, b.baseA, b.type, b.pickup, b.ghost, b.move), listOf<Any?>(a.base, a.w, a.baseA, a.type, a.pickup, a.ghost, a.move), "bed $i")
        }
        assertEquals(0, on.tier(173)); assertEquals(1, on.tier(174)); assertEquals(0, off.tier(1000))
        assertTrue(off.platforms.none { it.type == BedType.Crumble || it.type == BedType.Blink || it.type == BedType.Bumper })
        assertTrue(off.platforms.all { it.move == 1.0 })
        assertTrue(on.platforms.any { it.type == BedType.Crumble })
    }

    @Test fun matsNarrowAndMoveMoreWithEveryTier() {
        val run = sky()
        fun plainWidth(tier: Int) = ordinary(run, tier).filter { !it.ghost && it.type != BedType.Bumper }.map { it.w }.distinct()
        assertEquals(listOf(110.0), ordinary(run, 0).filter { it.i >= 70 }.map { it.w }.distinct())
        assertEquals(listOf(107.0), plainWidth(1))
        assertEquals(listOf(98.0), plainWidth(4))
        assertEquals(listOf(92.0), plainWidth(6)) // the floor
        assertEquals(listOf(92.0), plainWidth(7))
        assertEquals(listOf(1.0, 1.1, 1.2, 1.3, 1.4, 1.4), (0..5).map { t -> ordinary(run, t).first().move })
        // a drifting mat swings further, a tilting one tips further
        val drift = ordinary(run, 4).first { it.type == BedType.Drift }
        run.applyPose(drift, (kotlin.math.PI / 2 - drift.phase) / run.cfg.driftRate)
        assertEquals(run.cfg.driftAmp * 1.4, drift.x - drift.base, 1e-6)
        // from tier 6 every second mat drifts, not every third
        assertEquals(BedType.Normal, run.bedTypeFor(174 * 2 + 10).let { if (it == BedType.Drift) it else BedType.Normal })
        val drifting = { tier: Int -> ordinary(run, tier).count { it.type == BedType.Drift } }
        assertTrue(drifting(6) >= drifting(2), "tier 6 has ${drifting(6)} drifting mats, tier 2 ${drifting(2)}")
    }

    @Test fun theBreezeStrengthensAndStartsToGust() {
        val run = sky(upTo = 60)
        run.topLevel = 30
        val spec = run.cfg.worlds[0]
        val t = kotlin.math.PI / 2 / run.cfg.windRate // the breeze at its strongest
        assertEquals(38.0, run.windFor(spec, t, 0), 1e-9)
        assertEquals(46.0, run.windFor(spec, t, 1), 1e-9)
        assertEquals(54.0, run.windFor(spec, t, 2), 1e-9)
        val gust = kotlin.math.sin(t * run.cfg.windRate * 2.9 + 1.7)
        assertEquals(62.0 + gust * 8.0, run.windFor(spec, t, 3), 1e-9)
        assertEquals(86.0 + gust * 32.0, run.windFor(spec, t, 6), 1e-9)
        assertEquals(run.windFor(spec, t, 6), run.windFor(spec, t, 20), 1e-9) // and no stronger after that
    }

    @Test fun pickupsThinOutAndGatesPayMore() {
        val run = sky()
        fun slots(tier: Int) = ordinary(run, tier).filter { it.pickup != null && it.pickup != PickupKind.Balloon }.map { it.i }
        assertTrue(slots(1).all { it % 3 == 2 } && slots(2).all { it % 4 == 2 } && slots(3).all { it % 4 == 2 } && slots(4).all { it % 5 == 2 })
        // (compared between zones with the same set pieces: every second zone has the long meteor shower)
        assertTrue(slots(0).size > slots(2).size && slots(2).size > slots(4).size && slots(1).size > slots(5).size, "${slots(0).size}, ${slots(2).size}, ${slots(4).size}; ${slots(1).size}, ${slots(5).size}")

        fun gate(slot: Int): Int {
            val r = Run().also { it.start() }
            val first = r.slotStartLevel(slot)
            r.topLevel = first - 1
            val bed = Bed(first, 380.0, 380.0, -first * gap, 200.0, 0.0, 0.0, 0.0, BedType.Normal, null).also { it.world = r.worldAt(first) }
            r.platforms.clear(); r.platforms += bed
            r.player.x = 460.0; r.player.y = bed.y - 15.0; r.player.vx = 0.0; r.player.vy = 300.0
            return r.stepN(1).filterIsInstance<GameEvent.Zone>().single().stars
        }
        assertEquals(listOf(100, 125, 150, 300 + 75, 200), (1..5).map { gate(it) }) // (the fourth is the way into Space)
        assertEquals(300 + 175, gate(8)) // arriving at the Moon
        assertEquals(100 + 200, gate(9)) // the growth stops after eight gates
        assertEquals(100 + 200, gate(12))
    }

    @Test fun newKindsOfTrampolineArriveOneTierAtATime() {
        val run = sky()
        fun kinds(tier: Int) = ordinary(run, tier).filter { !it.ghost }.groupingBy { it.type }.eachCount()
        val new = setOf(BedType.Crumble, BedType.Blink, BedType.Bumper)
        assertTrue(kinds(0).keys.none { it in new })
        assertEquals(setOf(BedType.Crumble), kinds(1).keys.filter { it in new }.toSet())
        assertEquals(setOf(BedType.Crumble, BedType.Blink), kinds(2).keys.filter { it in new }.toSet())
        for (t in 3..7) assertEquals(new, kinds(t).keys.filter { it in new }.toSet(), "tier $t")
        // plenty of the old kinds remain: the new ones only ever replace a plain trampoline
        // (ten levels of every zone are the gaps over its two launcher puzzles)
        for (t in 1..7) {
            val k = kinds(t)
            assertTrue(k.getValue(BedType.Power) >= 6 && k.getValue(BedType.Rotate) >= 10 && k.getValue(BedType.Drift) >= 10, "tier $t: $k")
            assertTrue(new.sumOf { k[it] ?: 0 } in 8..45, "tier $t has ${new.sumOf { k[it] ?: 0 }} new mats of ${k.values.sum()}")
        }
        // crumbling mats sit on odd levels only, so one is never directly above another
        val crumbling = run.platforms.filter { it.type == BedType.Crumble }.map { it.i }
        assertTrue(crumbling.all { it % 2 == 1 })
        // a bumper is a little over half as wide as a plain mat of its tier
        val bumper = ordinary(run, 4).first { it.type == BedType.Bumper }
        assertEquals(98.0 * 0.55, bumper.w, 1e-9)
    }

    @Test fun missingLevelsStartAtTierFourAndNeverTrapHer() {
        val run = sky()
        val gaps = run.platforms.filter { it.ghost && run.pieceAt(it.i) < 0 && !run.liftGapAt(it.i) }.map { it.i } // (not the gap over a launcher puzzle)
        assertTrue(gaps.isNotEmpty() && gaps.all { run.tier(it) >= 4 }, "gaps at $gaps")
        for (t in 4..7) assertTrue(gaps.count { run.tier(it) == t } in 1..9, "tier $t has ${gaps.count { run.tier(it) == t }} gaps")
        for (i in gaps) {
            assertTrue(i % 2 == 0, "gap at $i")
            val below = run.platforms.first { it.i == i - 1 }
            val above = run.platforms.first { it.i == i + 1 }
            assertFalse(below.ghost || above.ghost, "the levels either side of the gap at $i are there")
            assertTrue(below.type != BedType.Crumble && above.type != BedType.Crumble, "no crumbling mat next to the gap at $i")
            assertTrue(run.pieceAt(i - 1) < 0 && run.pieceAt(i + 1) < 0, "the gap at $i is not next to a set piece")
            assertTrue(run.platforms.first { it.i == i }.pickup == null)
            assertTrue(i != run.slotStartLevel(run.zoneSlot(i)) && i != run.keepsakeLevel(run.zoneSlot(i)) && !run.hasBalloon(i))
        }
        // the layout above a gap is where it would be anyway
        val solid = sky(Config(gapFrom = 99))
        assertEquals(solid.platforms.map { it.base }, run.platforms.map { it.base })
        // every keepsake still hangs beside a trampoline that is there
        assertTrue(run.stars.filter { it.keepsake >= 0 }.all { k -> run.platforms.first { it.i == k.level }.let { !it.ghost } })
    }

    @Test fun aGapNeedsMoreThanAPlainBounce() {
        fun apex(type: BedType, boost: Boolean, combo: Int = 0): Double {
            val (run, bed) = landingOn(type, off = 40.0, w = 200.0)
            run.combo = combo
            run.stepN(1)
            run.platforms.clear(); run.platforms += bed
            var top = 0.0
            var boosted = false
            repeat(400) {
                val fire = boost && !boosted && run.player.vy > 0
                if (fire) boosted = true
                run.step(StepInput(rescue = fire), h)
                top = maxOf(top, bed.y - run.player.y)
            }
            return top
        }
        val twoLevels = 2 * gap + 13.0 // her feet must clear the mat two levels up
        assertTrue(apex(BedType.Normal, boost = false) < twoLevels, "a plain bounce reaches ${apex(BedType.Normal, false)}")
        assertTrue(apex(BedType.Normal, boost = true) > twoLevels + 60)
        assertTrue(apex(BedType.Power, boost = false) > twoLevels + 30)
    }

    @Test fun aCrumblingMatGivesOneBounceThenIsGone() {
        val (run, bed) = landingOn(BedType.Crumble)
        val landed = run.stepN(1).filterIsInstance<GameEvent.Landed>().single()
        assertEquals(BedType.Crumble, landed.bedType)
        assertTrue(run.player.vy < -400, "it still gives a full bounce: ${run.player.vy}")
        assertTrue(bed.broken)
        assertEquals(400, run.topLevel)
        // she comes back down onto where it was, and falls straight through
        run.platforms.clear(); run.platforms += bed
        val later = run.stepN(120 * 3)
        assertTrue(later.none { it is GameEvent.Landed })
        assertTrue(run.player.y > bed.y + 200)
        // the prediction and the test pilot both know it is gone
        assertTrue(run.predictPath().landing == null)
    }

    @Test fun aBlinkingMatIsOnlyThereOnItsBeat() {
        val c = Config()
        val (on, bedOn) = landingOn(BedType.Blink, time = 0.5)
        assertTrue(on.solidAt(bedOn, 0.5) && on.solidAt(bedOn, c.blinkOn - 0.01))
        assertFalse(on.solidAt(bedOn, c.blinkOn + 0.01))
        assertFalse(on.solidAt(bedOn, c.blinkPeriod - 0.01))
        assertTrue(on.solidAt(bedOn, c.blinkPeriod + 0.01))
        assertTrue(on.stepN(1).any { it is GameEvent.Landed }, "there: she lands")
        val (off, _) = landingOn(BedType.Blink, time = c.blinkOn + 0.2)
        assertTrue(off.stepN(20).none { it is GameEvent.Landed }, "gone: she falls through")
        // its own phase shifts the beat, so neighbouring mats are not in step
        val (shifted, bedShifted) = landingOn(BedType.Blink, phase = 1.0, time = c.blinkOn - 0.5)
        assertFalse(shifted.solidAt(bedShifted, c.blinkOn - 0.5))
        // every other kind is always there
        val (plain, bedPlain) = landingOn(BedType.Normal)
        assertTrue((0..40).all { plain.solidAt(bedPlain, it * 0.1) })
    }

    @Test fun aBumperLaunchesMuchHigherFromItsMiddleOnly() {
        val c = Config()
        val (mid, _) = landingOn(BedType.Bumper, off = 10.0, w = 54.0)
        val hit = mid.stepN(1).filterIsInstance<GameEvent.Landed>().single()
        assertTrue(hit.perfect)
        assertEquals(c.launchBumper + c.comboLift, hit.speed, 1e-9)
        val (edge, _) = landingOn(BedType.Bumper, off = 22.0, w = 54.0)
        val graze = edge.stepN(1).filterIsInstance<GameEvent.Landed>().single()
        assertFalse(graze.perfect)
        assertEquals(c.launchNormal, graze.speed, 1e-9)
        // on a plain mat of the same width that first landing would not have been perfect
        val (plain, _) = landingOn(BedType.Normal, off = 13.0, w = 54.0)
        assertFalse(plain.stepN(1).filterIsInstance<GameEvent.Landed>().single().perfect)
        // a charged spring still wins
        val (charged, _) = landingOn(BedType.Bumper, off = 0.0, w = 54.0)
        charged.charged = 1
        assertEquals(c.launchCharged + c.comboLift, charged.stepN(1).filterIsInstance<GameEvent.Landed>().single().speed, 1e-9)
    }

    @Test fun balloonFieldsThinOutHigherUp() {
        // (with no gale in the place of any of them)
        val run = sky(Config(gale = GaleRules(gales = false)), upTo = 174 * 8)
        /** The rows (lowest first) of the first balloon field of zone [slot]. */
        fun rows(slot: Int): List<List<Balloon>> {
            val first = run.slotStartLevel(slot) + 48
            return run.balloons.filter { it.level in first..first + 27 }.groupBy { it.level }.entries.sortedBy { it.key }.map { it.value }
        }
        val perField = (0..7).map { slot -> rows(slot).sumOf { it.size } }
        // three and two to a row in the first three tiers, two and two in the next three, then two and one
        assertEquals(listOf(68, 68, 68, 54, 54, 54, 41, 41), perField)
        assertEquals(listOf(3, 2, 3, 2), rows(2).take(4).map { it.size })
        assertEquals(listOf(2, 2, 2, 2), rows(3).take(4).map { it.size })
        assertEquals(listOf(2, 1, 2, 1), rows(6).take(4).map { it.size })
        for (slot in 0..7) {
            val r = rows(slot)
            assertEquals(27, r.size, "a row at every level below the cushion, tier $slot")
            r.forEach { row -> assertTrue(row.map { it.x }.sorted().zipWithNext().all { (a, b) -> b - a >= 2 * run.cfg.balloonRadius }) }
            r.zipWithNext().forEach { (lower, upper) -> assertTrue(upper.all { u -> lower.none { abs(it.x - u.x) < 50 } }, "tier $slot: staggered against the row below") }
            assertTrue(r.flatten().all { it.x in 120.0..620.0 })
            // one star above every balloon
            assertEquals(r.sumOf { it.size }, run.stars.count { s -> s.keepsake < 0 && r.flatten().any { it.x == s.x && abs(it.y - s.y - 70.0) < 1e-6 } })
        }
    }

    @Test fun theTestPilotClearsMostBalloonFieldsEvenThoughTheyPop() {
        // each balloon gives one bounce, so a missed row cannot simply be tried again from the same balloon
        var cleared = 0
        for (k in 0 until 8) {
            val run = Run(Config(seed = 900L + k * 7919L, startLevel = 46)).also { it.start() }
            var n = 0
            while (run.topLevel < 75 && run.status == RunStatus.Playing && n < 120 * 120) { run.step(autopilot(run, n), h); n++ }
            if (run.topLevel >= 75) cleared++
            assertTrue(run.balloons.count { it.popped } >= 1)
        }
        assertTrue(cleared >= 4, "the pilot cleared $cleared of 8 fields")
    }
}
