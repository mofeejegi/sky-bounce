package app.skybounce.core

import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SimTest {
    private val h = Config().fixedStep

    private fun playing(): Run = Run().also { it.start() }

    private fun bed(i: Int = 0, x: Double = 380.0, y: Double = 0.0, w: Double = 200.0, a: Double = 0.0, type: BedType = BedType.Normal, phase: Double = 0.0) =
        Bed(i, x, x, y, w, a, a, phase, type, null)

    private fun Run.only(vararg beds: Bed) { platforms.clear(); platforms.addAll(beds) }
    private fun Run.place(x: Double, y: Double, vx: Double, vy: Double) { player.x = x; player.y = y; player.vx = vx; player.vy = vy }
    private fun Run.stepN(n: Int, input: StepInput = StepInput()): MutableList<GameEvent> {
        val ev = mutableListOf<GameEvent>()
        repeat(n) { step(input, h, ev) }
        return ev
    }

    // ---- collisions and bounce

    @Test fun flatBedLaunchesUpAndRechargesRescue() {
        val run = playing()
        run.rescue = false
        run.only(bed())
        run.place(380.0, -15.0, 100.0, 300.0)
        val ev = run.stepN(1)
        assertTrue(run.player.vy < 0)
        assertEquals(1, run.bounces)
        assertTrue(run.rescue)
        assertEquals(0, ev.filterIsInstance<GameEvent.Landed>().single().bed)
    }

    @Test fun tiltAndMomentumShapeTheBounce() {
        fun launch(a: Double, vx: Double): Double {
            val run = playing()
            run.only(bed(a = a))
            run.place(380.0, -15.0, vx, 300.0)
            run.stepN(1)
            return run.player.vx
        }
        assertTrue(launch(0.3, 0.0) > 100)
        assertTrue(launch(-0.3, 0.0) < -100)
        assertTrue(launch(0.0, 200.0) > launch(0.0, -200.0) + 150)
    }

    @Test fun bedsAreOneSided() {
        val run = playing()
        run.only(bed())
        run.place(380.0, 30.0, 0.0, -500.0)
        run.stepN(30)
        assertEquals(0, run.bounces)
        assertTrue(run.player.y < -13)
    }

    @Test fun edgeTolerance() {
        fun hit(dx: Double): Int {
            val run = playing()
            run.only(bed())
            run.place(380.0 + dx, -15.0, 0.0, 300.0)
            run.stepN(1)
            return run.bounces
        }
        assertEquals(1, hit(104.0))
        assertEquals(0, hit(106.0))
    }

    @Test fun comboLiftCapsAtFiveAndResetsOffCentre() {
        val run = playing()
        val speeds = (0 until 7).map {
            run.only(bed())
            run.place(380.0, -15.0, 0.0, 300.0)
            run.stepN(1).filterIsInstance<GameEvent.Landed>().single().speed
        }
        assertEquals(listOf(578.0, 591.0, 604.0, 617.0, 630.0, 630.0, 630.0), speeds)
        run.only(bed())
        run.place(460.0, -15.0, 0.0, 300.0)
        run.stepN(1)
        assertEquals(0, run.combo)
    }

    @Test fun allBedPosesUpdateEvenWhenLanding() {
        val run = playing()
        run.time = 1.0
        run.only(bed(), bed(i = 1, y = -115.0, type = BedType.Drift, phase = 0.5))
        run.place(380.0, -15.0, 0.0, 300.0)
        run.stepN(1)
        assertEquals(1, run.bounces)
        val drift = run.platforms.first { it.i == 1 }
        assertEquals(380.0 + sin(run.time * run.cfg.driftRate + 0.5) * run.cfg.driftAmp, drift.x)
    }

    @Test fun wallsClampAndReflect() {
        val run = playing()
        run.only()
        run.place(20.0, -500.0, -600.0, 0.0)
        val ev = run.stepN(2)
        assertTrue(run.player.x >= run.cfg.wallMargin)
        assertTrue(run.player.vx > 0 && run.player.vx < 600 * 0.46)
        assertTrue(ev.any { it is GameEvent.Wall })
    }

    // ---- recovery and scoring

    @Test fun fourLevelsSurviveFiveLevelsLose() {
        val run = playing()
        run.topLevel = 10
        run.only()
        run.place(380.0, -6 * 115.0, 0.0, 10.0)
        run.stepN(1)
        assertEquals(RunStatus.Playing, run.status)
        assertEquals(4, run.fallDepth)
        run.player.y = run.deathCenterY + 1
        val ev = run.stepN(1)
        assertEquals(RunStatus.Over, run.status)
        assertEquals(run.score, ev.filterIsInstance<GameEvent.RunEnded>().single().score)
    }

    @Test fun apexRaisesScoreNotFallBoundary() {
        val run = playing()
        run.only()
        run.place(380.0, -1000.0, 0.0, 0.0)
        val before = run.deathCenterY
        run.stepN(1)
        assertEquals(100, run.score)
        assertEquals(before, run.deathCenterY)
        assertEquals(100, run.altitudeMeters)
    }

    @Test fun rescueOncePerLandingRefilledByLowerBeds() {
        val run = playing()
        assertTrue(run.useRescue())
        val vy = run.player.vy
        assertFalse(run.useRescue())
        assertEquals(vy, run.player.vy)
        run.topLevel = 6
        run.only(bed(i = 3, y = -345.0))
        run.place(380.0, -360.0, 0.0, 300.0)
        run.stepN(1)
        assertTrue(run.rescue)
        assertEquals(6, run.topLevel)
    }

    // ---- powers

    @Test fun pickupsCollectOnceAndCountWhenCapped() {
        val run = playing()
        val b = run.platforms[2]
        run.place(b.x, b.y - 55, 0.0, 0.0)
        run.step(StepInput(), 0.001)
        assertEquals(3, run.charged)
        assertEquals(1, run.pickups)
        run.step(StepInput(), 0.001)
        assertEquals(1, run.pickups)
        run.collect(PickupKind.Spring); run.collect(PickupKind.Spring)
        assertEquals(6, run.charged)
        assertEquals(3, run.pickups)
    }

    @Test fun chargedSpringsReplaceSpeedAndSpendOne() {
        val run = playing()
        run.collect(PickupKind.Spring)
        run.only(bed())
        run.place(380.0, -15.0, 0.0, 300.0)
        val e = run.stepN(1).filterIsInstance<GameEvent.Landed>().single()
        assertEquals(2, run.charged)
        assertEquals(803.0, e.speed)
        assertTrue(run.player.vy < -780)
    }

    @Test fun dashRules() {
        val run = playing()
        repeat(5) { run.collect(PickupKind.Dash) }
        assertEquals(3, run.dash) // dashes are banked, up to three
        assertTrue(run.useDash(-1.0))
        assertEquals(-650.0, run.player.vx)
        assertTrue(run.useDash(1.0)); assertTrue(run.useDash(1.0))
        assertFalse(run.useDash(1.0))
        run.collect(PickupKind.Dash)
        run.player.vx = -5.0
        run.useDash(0.0)
        assertEquals(-650.0, run.player.vx)
        run.collect(PickupKind.Dash)
        run.player.vx = 0.0
        run.useDash(0.0)
        assertEquals(650.0, run.player.vx)
        assertTrue(run.player.vy <= -250)
    }

    @Test fun slowSkyTimerIsUnscaledWorldIsScaled() {
        val run = playing()
        run.only()
        run.topLevel = -1000
        run.place(380.0, -100.0, 0.0, 0.0)
        run.collect(PickupKind.Bubble)
        run.stepN(120)
        assertTrue(abs(run.slow - 7) < 1e-9)
        assertTrue(abs(run.time - 0.55) < 1e-9)
        run.collect(PickupKind.Bubble)
        assertEquals(8.0, run.slow)
        assertTrue(run.stepN(8 * 120 + 2).any { it is GameEvent.SlowEnded })
    }

    @Test fun inNoBoostModeTheRescueDoesNothing() {
        val run = Run(Config(boost = false)).also { it.start() }
        run.only()
        run.place(380.0, -300.0, 0.0, 200.0)
        assertTrue(run.rescue, "the flag is as usual; the mode is what stops it")
        val ev = mutableListOf<GameEvent>()
        assertFalse(run.useRescue(ev))
        run.step(StepInput(rescue = true), h, ev)
        assertTrue(ev.none { it is GameEvent.Rescue })
        assertTrue(run.player.vy > 200, "still falling: ${run.player.vy}")
        // everything else is unchanged: the same sky, and a dash still works
        assertEquals(Run(Config()).platforms.map { it.base }, Run(Config(boost = false)).platforms.map { it.base })
        run.collect(PickupKind.Dash)
        assertTrue(run.useDash(1.0))
    }

    @Test fun balloonsStackToThreeAndEachSavesOneFall() {
        val run = playing()
        run.only()
        run.topLevel = 10
        repeat(3) { run.collect(PickupKind.Balloon) }
        assertEquals(3, run.balloon)
        assertEquals(0, run.charged)
        // a fourth has nowhere to go: it refills the boost and adds a charged bounce instead
        run.rescue = false
        val extra = mutableListOf<GameEvent>()
        run.collect(PickupKind.Balloon, extra)
        assertEquals(3, run.balloon)
        assertTrue(run.rescue)
        assertEquals(1, run.charged)
        assertTrue((extra.single() as GameEvent.Pickup).converted)
        // each fall past the line spends exactly one
        for (left in 2 downTo 0) {
            run.balloonGrace = 0.0
            run.place(380.0, -650.0, 0.0, 300.0)
            val ev = run.stepN(1)
            assertEquals(left, run.balloon)
            assertEquals(-950.0, run.player.vy)
            assertTrue(ev.any { it is GameEvent.BalloonSaved })
            assertEquals(RunStatus.Playing, run.status)
        }
        run.balloonGrace = 0.0
        run.place(380.0, run.deathCenterY + 2, 0.0, 300.0)
        run.stepN(1)
        assertEquals(RunStatus.Over, run.status)
    }

    @Test fun v02CarriesOneBalloonAndASecondConverts() {
        val run = Run(Config(balloonCap = 1)).also { it.start() }
        run.only()
        run.collect(PickupKind.Balloon)
        run.rescue = false
        run.collect(PickupKind.Balloon)
        assertEquals(1, run.balloon)
        assertTrue(run.rescue)
        assertEquals(1, run.charged)
    }

    @Test fun safetyBalloonsAreRareAndRarerHigherUp() {
        val run = playing()
        for (i in run.cfg.initialBeds until 1300) run.generateBed(i)
        val levels = run.platforms.filter { it.pickup == PickupKind.Balloon }.map { it.i }
        assertEquals(listOf(40, 124, 260, 430, 643, 884, 1168), levels) // (640 is in the gap over a launcher puzzle, so it moves up to the trampoline above) // 130, 890 and 1180 fall inside set pieces, so they move below them (and not under a meteor shower's cloud)
        // nothing is hung on the trampoline under the cloud a meteor shower starts on: it would be hidden in it
        assertTrue(run.underCloud(125) && run.platforms.first { it.i == 125 }.pickup == null)
        val gaps = levels.zipWithNext { a, b -> b - a }
        assertTrue(gaps.zipWithNext().all { (a, b) -> b > a }, "each wait is longer than the last: $gaps")
        assertTrue(levels.none { run.pieceAt(it) >= 0 })
        // the slot the balloon used to take in the cycle stays empty, so springs and dashes are no more common
        assertEquals(
            listOf(PickupKind.Spring, PickupKind.Dash, null, PickupKind.Spring, PickupKind.Dash),
            listOf(2, 5, 8, 11, 14).map { i -> run.platforms.first { it.i == i }.pickup },
        )
        // v0.2 rules: no schedule, the balloon is part of the cycle
        val old = Run(Config(balloonFirst = -1, pickupCycle = listOf(PickupKind.Spring, PickupKind.Dash, PickupKind.Bubble, PickupKind.Balloon), setPieces = false))
        assertEquals(listOf(PickupKind.Spring, PickupKind.Dash, PickupKind.Bubble, PickupKind.Balloon), old.platforms.mapNotNull { it.pickup }.take(4))
    }

    @Test fun restartClearsInventoryAndRepeatsLayout() {
        val run = playing()
        val first = run.platforms.map { it.x }
        PickupKind.entries.forEach { run.collect(it) }
        run.start()
        assertEquals(listOf(0, 0, 0, 0), listOf(run.charged, run.dash, run.pickups, run.slow.toInt()))
        assertEquals(0, run.balloon)
        assertTrue(run.rescue)
        assertEquals(first, run.platforms.map { it.x })
    }

    @Test fun slowSkyIsOutOfRotationAndDashCanBeForced() {
        val run = playing()
        for (i in run.cfg.initialBeds until 200) run.generateBed(i)
        assertTrue(run.platforms.none { it.pickup == PickupKind.Bubble })
        assertEquals(
            listOf(PickupKind.Spring, PickupKind.Dash, PickupKind.Spring, PickupKind.Dash),
            run.platforms.mapNotNull { it.pickup }.take(4),
        )
        run.collect(PickupKind.Dash)
        run.player.vx = 200.0
        run.step(StepInput(steer = 1.0, dash = true, dashDir = -1), h)
        assertTrue(run.player.vx < -600, "explicit direction beats steer and velocity")
    }

    @Test fun windAndZones() {
        val run = playing()
        run.time = 1.0
        assertEquals(0.0, run.wind)
        run.topLevel = 20
        assertTrue(abs(run.wind) > 10)
        // one zone per 2,000 m of best-landing altitude (levels are 11.5 m apart)
        assertEquals("THE LOWLANDS", run.zoneName(0))
        assertEquals("THE LOWLANDS", run.zoneName(173))         // 1,989.5 m
        assertEquals("THE UPPER CANOPY", run.zoneName(174))     // 2,001 m
        assertEquals("DRIFT GARDENS", run.zoneName(348))
        assertEquals("THE WILD BLUE", run.zoneName(522))
        assertEquals("AURORA VEIL", run.zoneName(696))
        assertEquals(listOf(0, 1), listOf(695, 696).map { run.worldAt(it) }, "the fifth zone is another world: Space")
        assertEquals("LOW ORBIT", run.zoneName(870))
        assertEquals("MOONWARD", run.zoneName(1044))
        assertEquals("THE STARLIT DEEP", run.zoneName(1218))
        assertEquals("THE STARLIT DEEP", run.zoneName(1391))    // 15,996.5 m
        assertEquals("SEA OF QUIET", run.zoneName(1392))        // past the last gate of Space: the Moon
    }

    // ---- timing

    @Test fun fixedStepIsFrameRateIndependent() {
        val traces = listOf(20, 30, 60, 144, 240).map { fps ->
            val run = playing()
            run.topLevel = -1000
            run.only()
            val stepper = Stepper()
            val trace = HashMap<Int, Pair<Double, Double>>()
            var steps = 0
            repeat(fps * 6) {
                steps += stepper.advance(run, 0.4, null, 1.0 / fps, mutableListOf())
                trace[steps] = run.player.x to run.player.y
            }
            assertTrue(abs(steps - 720) <= 1, "steps $steps at $fps fps")
            trace
        }
        val ref = traces[2]
        for (t in traces) for ((s, v) in t) ref[s]?.let { assertEquals(it, v) }
    }

    @Test fun lowFrameRateCatchesUpStallIsBounded() {
        val run = playing()
        run.topLevel = -1000
        val stepper = Stepper()
        var steps = 0
        repeat(100) { steps += stepper.advance(run, 0.0, null, 1.0 / 20, mutableListOf()) }
        assertTrue(abs(steps - 600) <= 1)
        assertTrue(stepper.advance(run, 0.0, null, 3.0, mutableListOf()) <= 31)
    }

    @Test fun pauseFreezesEverything() {
        val run = playing()
        run.collect(PickupKind.Bubble)
        val stepper = Stepper()
        stepper.advance(run, 0.0, null, 0.1, mutableListOf())
        run.togglePause()
        val snap = listOf(run.player.x, run.player.y, run.slow, run.time)
        stepper.queueRescue(run)
        stepper.advance(run, 1.0, null, 0.25, mutableListOf())
        assertEquals(snap, listOf(run.player.x, run.player.y, run.slow, run.time))
        assertFalse(stepper.pendingRescue)
        run.togglePause()
        stepper.queueRescue(run)
        stepper.advance(run, 0.0, null, h, mutableListOf())
        assertFalse(run.rescue)
    }

    @Test fun predictionFindsLanding() {
        val run = playing()
        run.only(bed())
        run.place(380.0, -200.0, 0.0, 0.0)
        val prediction = run.predictPath(0.0)
        assertTrue(prediction.points.size > 3)
        val landing = assertNotNull(prediction.landing)
        assertEquals(0, landing.bed)
        assertTrue(landing.perfect)
    }
}
