package app.skybounce.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DashTest {
    @Test fun theSkyIsTheSameForEverybody() {
        // nothing of a profile goes into it: two fresh runs are the same sky, level for level
        val a = Run().also { it.configure(Dash.config()); it.start() }
        val b = Run().also { it.configure(Dash.config(base = Config(dashCap = 5, starRadius = 99.0))); it.start() }
        assertEquals(a.platforms.size, b.platforms.size)
        for (i in a.platforms.indices) {
            assertEquals(a.platforms[i].x, b.platforms[i].x)
            assertEquals(a.platforms[i].type, b.platforms[i].type)
        }
        assertEquals(Dash.SEED, a.cfg.seed)
        assertEquals(0, a.cfg.startWorld)
        assertTrue(a.cfg.boost)
    }

    /** The Dash's sky, with or without the Keeper in it. */
    private fun dash(world: Int, keeper: Boolean): Config = Dash.config(world).let { if (keeper) it else it.copy(chase = it.chase.copy(chases = false), hail = it.hail.copy(hails = false)) }

    /** The pilot plays a turn in [world], beginning on level [from]; [each] sees every step. Returns the run as the turn left it, and all that happened. */
    private fun turn(world: Int, keeper: Boolean = true, from: Int = 0, each: (Run) -> Unit = {}): Pair<Run, List<GameEvent>> {
        val run = Run().also { it.configure(dash(world, keeper).copy(startLevel = from)); it.start() }
        val falls = DashCatch()
        val events = ArrayList<GameEvent>()
        var step = 0
        while (run.clock < Dash.SECONDS && run.status == RunStatus.Playing) {
            run.step(if (run.held) StepInput() else autopilot(run, step), run.cfg.fixedStep, events)
            step++
            if (run.status == RunStatus.Playing) falls.follow(run)
            each(run)
        }
        return run to events
    }

    @Test fun nothingButTheClockAndTheKeeperEndsATurn() {
        for (world in 0 until Profile.WORLDS) {
            val (left, _) = turn(world, keeper = false)
            assertEquals(RunStatus.Playing, left.status, "world $world, left alone: still going when the clock runs out")
            assertEquals(world, left.cfg.startWorld)
            assertTrue(left.score > 500, "the pilot climbs in a turn in world $world: ${left.score} m")
            val (run, events) = turn(world)
            if (run.status == RunStatus.Over) {
                assertTrue(events.any { it is GameEvent.ChaseCaught }, "world $world: ended by the Keeper")
                assertTrue(run.score > 600, "world $world: she keeps her height (${run.score} m) at ${run.clock} s")
            }
        }
    }

    @Test fun theSkyRunsFasterAndNoHigher() {
        // from the start to the first landing, straight up and down, and how high that carries her
        fun hop(cfg: Config): Pair<Double, Int> {
            val run = Run().also { it.configure(cfg); it.start() }
            var top = 0.0; var steps = 0
            while (run.bounces < 1) { run.step(); steps++; top = minOf(top, run.player.y) }
            return top to steps
        }
        val (high, slow) = hop(Config())
        val (same, quick) = hop(Dash.config())
        assertEquals(high, same, 1.5, "as high")
        assertEquals(Dash.TEMPO, slow.toDouble() / quick, 0.02, "in less time")
        // sixty steps are half a second on the watch, whatever the sky's own time says
        val run = Run().also { it.configure(Dash.config()); it.start() }
        repeat(60) { run.step() }
        assertEquals(0.5, run.clock, 1e-9)
        assertEquals(0.5 * Dash.TEMPO, run.time, 1e-9)
    }

    @Test fun theCourseIsAllThereAndInReach() {
        val run = Run().also { it.configure(Dash.config()); it.start() }
        val kinds = Dash.COURSE.indices.map { run.pieceKind(it) }
        assertTrue(SetPiece.Thermal !in kinds, "no rising air")
        assertEquals(listOf(SetPiece.Balloons, SetPiece.Meteors, SetPiece.Hoops), kinds.take(3))
        assertEquals(1, kinds.count { it == SetPiece.Hoops }, "one hoop run, and one launcher puzzle on its cloud")
        for (p in 1 until Dash.COURSE.size) assertTrue(run.pieceFirstLevel(p) > run.pieceFirstLevel(p - 1) + run.pieceLevels(p - 1) + 2, "trampolines before section $p")
        // seven trampolines before the balloons, the meteors and the hoops, both times round
        fun stretch(p: Int) = generateSequence(run.pieceFirstLevel(p) - 1) { it - 1 }.takeWhile { it >= 0 && run.pieceAt(it) < 0 && !run.liftGapAt(it) }.count()
        assertEquals(listOf(7, 7, 7, 16, 7, 16, 7), Dash.COURSE.indices.map { stretch(it) })
        // the launcher puzzle on the hoop run's cloud, at its easiest: seven levels
        val cloud = run.pieceFirstLevel(2) + run.pieceLevels(2) - 1
        assertTrue(run.liftCloud(cloud) && !run.seesawCloud(cloud))
        assertEquals(7, run.liftGapOf(cloud))
        // and the seesaw late on, on the cloud where the Keeper gives up, with the same seven levels above it
        val late = run.pieceFirstLevel(Dash.SEESAW) + run.pieceLevels(Dash.SEESAW) - 1
        assertTrue(Dash.SEESAW == Dash.KEEPER_FIELDS[0] && run.seesawCloud(late) && run.liftGapOf(late) == 7)
        assertEquals(listOf(cloud, late), (0..170).filter { run.liftCloud(it) }, "each puzzle once")
        val there = Run().also { it.configure(Dash.config().copy(startLevel = late)); it.start() }
        assertTrue(there.seesaws.single().level == late && there.lifts.none { it.level == late })
        // there is nothing for a safety balloon to do here, so none hangs anywhere
        assertTrue((0..170).none { run.pickupFor(it) == PickupKind.Balloon })
        for (world in 0 until Profile.WORLDS) {
            val (played, _) = turn(world, keeper = false)
            assertTrue(played.topLevel > cloud + 7, "world $world: past the first three sections and the puzzle (level ${played.topLevel})")
        }
    }

    @Test fun theTrickyTrampolinesAreOnTheCourse() {
        for (world in 0 until Profile.WORLDS) {
            val run = Run().also { it.configure(Dash.config(world)); it.start() }
            val plain = Run().also { it.configure(Dash.config(world).copy(bedsAt = emptyMap())); it.start() }
            val tricky = (0..170).filter { run.pieceAt(it) < 0 && !run.liftGapAt(it) && run.bedTypeFor(it).let { t -> t == BedType.Blink || t == BedType.Bumper } }
            assertEquals(Dash.TRICKY.keys.sorted(), tricky, "world $world: all of them are trampolines she meets, and there are no others")
            assertTrue(tricky.first() > run.pieceFirstLevel(1), "world $world: none in the first two stretches")
            for (i in tricky) {
                // (where every second trampoline drifts one of them may take a drifting one's place)
                assertTrue(plain.bedTypeFor(i).let { it == BedType.Normal || it == BedType.Drift }, "world $world: $i was ${plain.bedTypeFor(i)}")
                if (run.bedTypeFor(i) == BedType.Blink) assertTrue(run.pieceAt(i - 1) < 0 && run.bedTypeFor(i - 1) != BedType.Blink, "world $world: a steady one under $i")
            }
            for (k in Dash.KEEPER_FIELDS) {
                val first = run.pieceFirstLevel(k)
                val chase = first - Dash.KEEPER_RUN_UP until first
                assertEquals(3, chase.count { run.bedTypeFor(it) == BedType.Blink }, "world $world, field $k")
                assertEquals(2, chase.count { run.bedTypeFor(it) == BedType.Bumper }, "world $world, field $k")
                assertTrue(chase.first !in tricky, "world $world: a steady one where he appears")
            }
        }
        // and nothing of it reaches the rest of the game
        assertTrue(Config().bedsAt.isEmpty())
    }

    @Test fun aSmallTrampolineIsSmallAndThrowsHerHigher() {
        val level = Dash.TRICKY.entries.first { it.value == BedType.Bumper }.key
        val run = Run().also { it.configure(Dash.config().copy(startLevel = level - 1)); it.start() }
        val small = run.platforms.first { it.i == level }
        assertTrue(small.w < run.platforms.first { it.i == level - 1 }.w * 0.6, "${small.w} wide")
        // dropped on its middle
        run.player.x = small.x; run.player.y = small.y - 60; run.player.vx = 0.0; run.player.vy = 100.0
        while (run.bounces == 0) run.step()
        assertTrue(-run.player.vy > run.cfg.launchNormal * 1.15, "off its middle at ${-run.player.vy}")
    }

    @Test fun theKeeperHasHisPlacesOnTheCourse() {
        val run = Run().also { it.configure(Dash.config()); it.start() }
        val cloud = run.pieceFirstLevel(2) + run.pieceLevels(2) - 1
        assertEquals(cloud + run.liftGapOf(cloud) + 2, (0..170).first { run.chaseAt(it) >= 0 }, "he comes on the third trampoline over the launchers")
        for (k in Dash.KEEPER_FIELDS) {
            val first = run.pieceFirstLevel(k)
            val last = first + run.pieceLevels(k) - 1
            assertEquals(SetPiece.Balloons, run.pieceKind(k))
            assertTrue(run.isCushion(last))
            // trampolines all the way up to the balloons, more of them than anywhere else on the course
            val stretch = generateSequence(first - 1) { it - 1 }.takeWhile { run.pieceAt(it) < 0 && !run.liftGapAt(it) }.count()
            assertTrue(stretch >= 16, "field $k: $stretch trampolines under it")
            assertEquals((first - Dash.KEEPER_RUN_UP until last).toList(), (first - 20..last + 5).filter { run.chaseAt(it) == k }, "field $k: from its run-up to under its cloud")
        }
    }

    @Test fun theKeeperKeepsCloseAndGivesUpAtTheCloud() {
        var escapes = 0
        for (world in 0 until Profile.WORLDS) for (from in Dash.KEEPER_FIELDS.flatMap { k -> listOf(16, 15).map { Dash.COURSE[k].offset - it } }) {
            var wasOn = false
            var y = 0.0
            val (run, events) = turn(world, from = from) { r ->
                if (r.chasing) {
                    assertTrue(r.chaseAt(r.topLevel) >= 0, "world $world: only in his own places (level ${r.topLevel})")
                    // he is always making for a level no more than three below the last thing she bounced on
                    // (held after a fall, or fallen below it, she is lower than that)
                    if (!r.held && r.levelAt(r.player.y) >= r.support) assertTrue(r.support - r.chaseTo <= Dash.KEEPER_GAP + 1, "world $world: ${r.support - r.chaseTo} levels behind at ${r.clock} s")
                    // and he gets there by flying: never from one place to another in a step
                    if (wasOn) assertTrue(kotlin.math.abs(r.chaseY - y) < 25, "world $world: he jumped ${r.chaseY - y} at ${r.clock} s")
                    y = r.chaseY
                }
                wasOn = r.chasing
            }
            val began = events.filterIsInstance<GameEvent.ChaseStarted>()
            assertTrue(began.isNotEmpty(), "world $world from $from: he never came")
            for (e in events.filterIsInstance<GameEvent.ChaseEnded>()) { escapes++; assertTrue(run.isCushion(e.level)) }
            assertTrue(events.filterIsInstance<GameEvent.ChaseCaught>().none { it.saved })
        }
        assertTrue(escapes > 0, "the pilot got away from him at least once")
    }

    @Test fun aFallWhileHuntedCostsTheWaitAndNoMore() {
        // she drops past him, is held over her trampoline, and he waits under it until she is let go
        val from = Dash.COURSE[Dash.KEEPER_FIELDS[0]].offset - Dash.KEEPER_RUN_UP + 2
        val run = Run().also { it.configure(Dash.config().copy(startLevel = from)); it.start() }
        val falls = DashCatch()
        while (!run.chasing) { run.step(); run.player.x = run.platforms.first { it.i == from }.x }
        run.player.x = 40.0; run.player.y = -(run.support - Dash.FALL) * run.cfg.gap + 5.0; run.player.vy = 300.0
        assertTrue(falls.follow(run), "caught by the clouds")
        val began = run.clock
        while (run.held) {
            run.step()
            assertEquals(RunStatus.Playing, run.status, "he cannot catch her while she is held")
            falls.follow(run)
        }
        assertEquals(Dash.HOLD, run.clock - began, 0.03)
        assertTrue(run.chasing && run.chaseTo <= run.support - 1, "he is under her (${run.chaseTo}, she is over ${run.support})")
    }

    /** Falls from [level] with nobody touching anything. Returns the waits it took to bounce on something again, or -1 if she never did. */
    private fun fallFrom(world: Int, level: Int, at: Double, x: Double): Int {
        val run = Run().also { it.configure(Dash.config(world).copy(startLevel = level)); it.start() }
        // (the sky a while into the turn: rocks and blinking mats are somewhere else by then)
        run.held = true
        while (run.time < at) run.step()
        run.held = false
        for (bed in run.platforms) if (bed.type == BedType.Crumble && bed.i <= level) bed.brokenAt = 0.0
        for (b in run.balloons) if (b.level <= level) b.popped = true
        val gap = run.cfg.gap
        run.player.x = x; run.player.y = -(level - Dash.FALL) * gap + 5.0; run.player.vx = 0.0; run.player.vy = 300.0
        val falls = DashCatch()
        run.support = level
        var waits = 0
        val began = run.time
        while (run.time < began + 12.0) {
            if (falls.follow(run)) waits++
            val before = run.bounces
            run.step()
            if (waits > 0 && run.bounces > before) return waits
        }
        return -1
    }

    @Test fun aFallIsOneWaitWhateverSheFellFrom() {
        // every level of two zones and more in every world: trampolines, balloons, hoops, bodies, rocks and the puzzles
        val bad = ArrayList<String>()
        for (world in 0 until Profile.WORLDS) for (level in Dash.FALL + 1..380) for (at in listOf(3.0, 4.1, 5.3)) {
            val waits = fallFrom(world, level, at, if (level % 2 == 0) 60.0 else 700.0)
            if (waits != 1) bad += "$world:$level@$at=$waits"
        }
        assertTrue(bad.isEmpty(), "${bad.size} falls were not one wait: ${bad.take(40)}")
    }

    @Test fun aDriftingTrampolineIsUnderHerWhenSheIsLetGo() {
        // it can drift further than half its mat while she comes down, and furthest where bounces are long
        val bad = ArrayList<String>()
        var tried = 0
        for (world in 0 until Profile.WORLDS) for (level in Dash.FALL + 1..700) {
            val run = Run().also { it.configure(Dash.config(world).copy(startLevel = level)); it.start() }
            if (run.platforms.firstOrNull { it.i == level }?.type != BedType.Drift) continue
            for (k in 0 until 4) {
                tried++
                val at = 3.0 + k * 1.7
                val waits = fallFrom(world, level, at, if (level % 2 == 0) 60.0 else 700.0)
                if (waits != 1) bad += "$world:$level@$at=$waits"
            }
        }
        assertTrue(tried > 500, "$tried falls")
        assertTrue(bad.isEmpty(), "${bad.size} of $tried falls were not one wait: ${bad.take(40)}")
    }

    @Test fun aTurnFullOfFallsNeverStrandsHer() {
        // A pilot who lets go of everything for three seconds in every twelve, for ten turns in each world,
        // each begun higher up than the last. Let go after a fall, it waits for its first bounce (it would
        // aim for the next trampoline up at once, and miss the one under it).
        for (world in 0 until Profile.WORLDS) {
            var waits = 0
            for (turn in 0 until 10) {
                val run = Run().also { it.configure(dash(world, keeper = false).copy(startLevel = turn * 38)); it.start() }
                val falls = DashCatch()
                var step = 0
                var landing = false
                var bounces = 0
                var lastBounce = 0.0
                while (run.clock < Dash.SECONDS) {
                    val asleep = (run.time + turn) % 12.0 > 9.0
                    run.step(if (asleep || landing) StepInput() else autopilot(run, step))
                    step++
                    if (run.status == RunStatus.Over && run.seesaws.isNotEmpty()) break // (the seesaw's rock came down on her: that does end a turn)
                    assertEquals(RunStatus.Playing, run.status, "world $world, level ${run.topLevel}")
                    if (falls.follow(run)) { waits++; landing = true; bounces = run.bounces }
                    val rising = run.pieceAt(run.levelAt(run.player.y)).let { it >= 0 && run.pieceKind(it) == SetPiece.Thermal }
                    if (run.bounces != bounces) landing = false
                    if (run.bounces != bounces || rising || run.orbitSling != null) { bounces = run.bounces; lastBounce = run.time }
                    // (one fall and one wait, with time to come down in the lightest world)
                    assertTrue(run.time - lastBounce < Dash.HOLD * Dash.TEMPO + 8.0, "world $world, level ${run.topLevel}: nothing under her for ${run.time - lastBounce} s after $waits waits")
                }
            }
            assertTrue(waits > 5, "world $world: she fell $waits times")
        }
    }

    @Test fun eachWorldIsItsOwnSky() {
        // the same trampolines (one seed), under each world's own gravity
        val earth = Run().also { it.configure(Dash.config(0)); it.start() }
        val moon = Run().also { it.configure(Dash.config(1)); it.start() }
        assertEquals(earth.platforms[3].x, moon.platforms[3].x)
        assertTrue(moon.cfg.worlds[moon.worldAt(0)].gravity < earth.cfg.worlds[earth.worldAt(0)].gravity)
        assertEquals(Profile.WORLDS - 1, Dash.config(99).startWorld, "a world that does not exist is the last one")
    }

    @Test fun twoTurnsWithTheSameInputAreTheSameTurn() {
        fun turn(): Int {
            val run = Run().also { it.configure(Dash.config()); it.start() }
            val events = ArrayList<GameEvent>()
            var step = 0
            while (run.time < 20.0) run.step(autopilot(run, step++), run.cfg.fixedStep, events)
            return run.score
        }
        assertEquals(turn(), turn())
    }

    @Test fun theClockCountsDownInWholeSeconds() {
        assertEquals(90, Dash.secondsLeft(0.0))
        assertEquals(90, Dash.secondsLeft(0.01))
        assertEquals(89, Dash.secondsLeft(1.0))
        assertEquals(1, Dash.secondsLeft(89.5))
        assertEquals(0, Dash.secondsLeft(90.0))
        assertEquals(0, Dash.secondsLeft(105.0))
    }

    @Test fun theBoardKeepsTheTenBestInOrder() {
        val board = DashBoard()
        assertEquals(-1, board.placeOf(0), "a turn that never left the ground is not on the board")
        assertEquals(0, board.add("abc", 300))
        assertEquals(0, board.add("ZED", 400))
        assertEquals(2, board.add("mo", 100))
        assertEquals("ZED", board.entries[0].name)
        assertEquals("ABC", board.entries[1].name)
        assertEquals("MO", board.entries[2].name, "two letters stay two")
        assertEquals(400, board.best)
        // an equal height goes under the one that was there first
        assertEquals(2, board.add("NEW", 300))
        for (i in 0 until 10) board.add("FIL", 200)
        assertEquals(DashBoard.SIZE, board.entries.size)
        assertEquals(-1, board.placeOf(150), "below the last row of a full board")
        assertEquals(-1, board.add("LOW", 200), "level with the last row of a full board")
        assertTrue(board.entries.zipWithNext().all { (a, b) -> a.score >= b.score })
    }

    @Test fun whereATurnEndsIsTheThingInFrontOfHer() {
        val run = Run(Dash.config(0)); run.start()
        fun at(level: Int): DashPlace { run.player.y = -(level + 0.5) * run.cfg.gap; return Dash.placeOf(run) }
        val spec = Dash.COURSE
        assertEquals(DashPlace.Trampolines, at(0))
        assertEquals(DashPlace.Balloons, at(spec[0].offset))
        assertEquals(DashPlace.Trampolines, at(spec[0].offset + spec[0].levels))
        assertEquals(DashPlace.Meteors, at(spec[1].offset + 3))
        assertEquals(DashPlace.Hoops, at(spec[2].offset + 2))
        // a puzzle is its cloud and the empty levels above it, up to the trampoline it throws her to
        for ((piece, place) in listOf(Dash.LAUNCHERS to DashPlace.Launchers, Dash.SEESAW to DashPlace.Seesaw)) {
            val cloud = spec[piece].let { it.offset + it.levels - 1 }
            assertEquals(place, at(cloud)); assertEquals(place, at(cloud + 3))
            assertEquals(DashPlace.Trampolines, at(cloud + run.liftGapOf(cloud)))
        }
        // (the second shower is the one with hail, which is what she failed at only if it hit her: see HailTest)
        assertEquals(DashPlace.Meteors, at(spec[4].offset + 3))
        run.hailStruck = Dash.HAIL.top
        assertEquals(DashPlace.Hail, at(spec[4].offset + 3))
        assertEquals(DashPlace.Meteors, at(spec[6].offset + 3))
        // every part of the sky a turn can end in is somewhere on the course (the Keeper ends one by himself)
        assertEquals(DashPlace.entries.toSet() - DashPlace.Keeper, (0..175).map { at(it) }.toSet())
    }

    @Test fun theNextThingOnTheCourseIsTheNearestAboveHer() {
        assertEquals(DashPlace.Balloons to 81, Dash.next(0))
        assertEquals(DashPlace.Keeper to 759 - 700, Dash.next(700))
        assertEquals(DashPlace.Seesaw, Dash.next(1000)?.first)
        assertEquals(DashPlace.Hail, Dash.next(1100)?.first)
        assertNull(Dash.next(1978), "nothing new above the last shower")
        assertEquals(1978, Dash.TOP)
        assertTrue(Dash.SIGHTS.zipWithNext().all { (a, b) -> a.second < b.second })
    }

    @Test fun theBoardIsSavedAndReadBack() {
        val board = DashBoard()
        board.add("AAA", 120); board.add("BOB", 480); board.add("x1!y", 250)
        val back = DashBoard.decode(board.encode())
        assertEquals(listOf("BOB", "XY", "AAA"), back.entries.map { it.name })
        assertEquals(listOf(480, 250, 120), back.entries.map { it.score })
        // rubbish is left out, never thrown on
        assertEquals(0, DashBoard.decode(null).entries.size)
        assertEquals(0, DashBoard.decode("").entries.size)
        assertEquals(1, DashBoard.decode("AAA:x,BBB:50,:70,CCC,Q:90").entries.size)
    }

    @Test fun aTurnIsTracedAndShownAgain() {
        val trace = DashTrace()
        assertNull(trace.at(1.0))
        // climbing 100 units a second, drifting right
        var t = 0.0
        while (t <= 10.0) { trace.record(t, 380.0 + t * 10, -t * 100); t += 1.0 / 120 }
        val mid = assertNotNull(trace.at(5.0))
        assertEquals(430f, mid.first, 2f)
        assertEquals(-500f, mid.second, 10f)
        assertNull(trace.at(11.0), "the ghost is gone once its turn is over")
        // saved and read back, it is the same ghost
        val back = DashTrace.decode(trace.encode())
        assertEquals(trace.size, back.size)
        val again = assertNotNull(back.at(5.0))
        assertEquals(mid.first, again.first, 0.01f)
        assertEquals(mid.second, again.second, 0.01f)
        assertEquals(0, DashTrace.decode("not a trace").size)
        assertEquals(0, DashTrace.decode("!!!!!").size)
    }

    @Test fun theGhostKnowsHowItIsMoving() {
        // one bounce a second: up at 400 units a second, slowing, down again, and off the mat at each whole second
        val trace = DashTrace()
        var t = 0.0
        while (t <= 4.0) {
            val p = t % 1.0
            trace.record(t, 380.0 + 20 * t, -(400 * p - 400 * p * p))
            t += 1.0 / 120
        }
        val rising = assertNotNull(trace.velocityAt(2.15))
        assertTrue(rising.second < -100f, "rising early in a bounce: ${rising.second}")
        assertEquals(20f, rising.first, 13f)
        val falling = assertNotNull(trace.velocityAt(2.85))
        assertTrue(falling.second > 100f, "falling late in a bounce: ${falling.second}")
        assertNull(trace.velocityAt(9.0))
        // just after each whole second it has just bounced; at the top of the arc it has not
        assertTrue(trace.sinceBounce(3.1) < 0.2f, "just bounced: ${trace.sinceBounce(3.1)}")
        assertEquals(DashTrace.NO_BOUNCE, trace.sinceBounce(2.6))
        assertEquals(DashTrace.NO_BOUNCE, DashTrace().sinceBounce(1.0))
    }

    @Test fun aWholeTurnFitsWhereASaveGoes() {
        val trace = DashTrace()
        var t = 0.0
        while (t <= Dash.SECONDS + 5) { trace.record(t, 760.0, -t * 300); t += 1.0 / 120 }
        assertEquals(DashTrace.MAX, trace.size, "no more than one turn is kept")
        // (the desktop keeps a save in Java preferences, which hold 8,192 characters a value)
        assertTrue(trace.encode().length < 8192, "${trace.encode().length} characters")
    }
}
