package app.skybounce.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Stars, gates, head starts and the rules of each world. */
class RulesTest {
    private val h = Config().fixedStep

    private fun playing(cfg: Config = Config()): Run = Run(cfg).also { it.start() }
    /** The pieces the other way round: hoops and a second balloon field in a run's first zone, slingshots and meteors in its second. */
    /** Slingshot runs are switched off for now; the tests of their rules switch them on. */
    private val withSlings = Config(slings = SlingRules(slingRuns = true))
    private fun here(run: Run) = run.cfg.worlds[run.worldAt(run.topLevel)]
    private val hoopsFirst = Config().let { c -> c.copy(pieces = c.pieces.map { PieceSpec(it.oddOffset, it.oddLevels, it.odd, it.kind, it.offset, it.levels) }) }
    private fun bed(i: Int = 0, x: Double = 380.0, y: Double = 0.0, w: Double = 200.0, world: Int = 0, type: BedType = BedType.Normal) =
        Bed(i, x, x, y, w, 0.0, 0.0, 0.0, type, null).also { it.world = world }
    private fun Run.only(vararg beds: Bed) { platforms.clear(); platforms.addAll(beds); stars.clear() }
    private fun Run.place(x: Double, y: Double, vx: Double, vy: Double) { player.x = x; player.y = y; player.vx = vx; player.vy = vy }
    private fun Run.stepN(n: Int, input: StepInput = StepInput()): MutableList<GameEvent> {
        val ev = mutableListOf<GameEvent>()
        repeat(n) { step(input, h, ev) }
        return ev
    }

    /** Bounces once on a flat bed and returns (apex height above the mat, steps in the air). */
    private fun hop(world: Int): Pair<Double, Int> {
        val run = playing(Config(startWorld = world))
        run.topLevel = -1000
        val b = bed(world = world)
        run.only(b)
        run.place(380.0, -15.0, 0.0, 300.0)
        run.stepN(1)
        run.only(b) // a landing generates the beds above; keep just this one
        var top = 0.0
        var steps = 0
        while (run.bounces < 2 && steps < 2000) { run.stepN(1); steps++; top = maxOf(top, -run.player.y) }
        return top to steps
    }

    @Test fun moonBouncesAreHigherAndLonger() {
        val (earthTop, earthSteps) = hop(0)
        val (moonTop, moonSteps) = hop(2)
        assertTrue(moonTop > earthTop * 1.08 && moonTop < earthTop * 1.3, "apex $earthTop -> $moonTop")
        assertTrue(moonSteps > earthSteps * 1.2 && moonSteps < earthSteps * 1.35, "air time $earthSteps -> $moonSteps steps")
    }

    /** Space is the one world where the weaker gravity is not evened out: the whole way through it is quicker for that. */
    @Test fun everyBounceInSpaceCarriesHigher() {
        val (earthTop, earthSteps) = hop(0)
        val (spaceTop, spaceSteps) = hop(1)
        assertEquals(listOf(0.85, 1.0), Worlds.space.let { listOf(it.gravity, it.launch) })
        assertTrue(spaceTop > earthTop * 1.15 && spaceTop < earthTop * 1.21, "apex $earthTop -> $spaceTop")
        assertTrue(spaceSteps > earthSteps * 1.12 && spaceSteps < earthSteps * 1.25, "air time $earthSteps -> $spaceSteps steps")
    }

    @Test fun gravityChangesTheTempoNotTheReach() {
        // launch is set against gravity so a plain bounce reaches about as high in every world but Space (never
        // lower than on Earth by more than a hair), and what changes is the time in the air
        val (earthTop, earthSteps) = hop(0)
        val (_, moonSteps) = hop(2)
        val (marsTop, marsSteps) = hop(3)
        val (jupiterTop, jupiterSteps) = hop(4)
        val (europaTop, europaSteps) = hop(5)
        assertEquals(listOf(0.73, 0.85, 1.4, 0.7), listOf(Worlds.moon.gravity, Worlds.mars.gravity, Worlds.jupiter.gravity, Worlds.europa.gravity))
        assertTrue(marsTop > earthTop * 1.02 && marsTop < earthTop * 1.15, "Mars apex $earthTop -> $marsTop")
        assertTrue(marsSteps > earthSteps * 1.08 && marsSteps < earthSteps * 1.2, "Mars air time $earthSteps -> $marsSteps steps")
        assertTrue(jupiterTop > earthTop * 0.98 && jupiterTop < earthTop * 1.08, "Jupiter apex $earthTop -> $jupiterTop")
        assertTrue(jupiterSteps < earthSteps * 0.9 && jupiterSteps > earthSteps * 0.78, "Jupiter air time $earthSteps -> $jupiterSteps steps")
        assertTrue(europaTop > earthTop * 1.08 && europaTop < earthTop * 1.3, "Europa apex $earthTop -> $europaTop")
        assertTrue(europaSteps > moonSteps && europaSteps < earthSteps * 1.35, "Europa air time $earthSteps -> $europaSteps steps")
    }

    @Test fun marsIsStillThenGusty() {
        val mars = playing(Config(startWorld = 3))
        val jupiter = playing(Config(startWorld = 4))
        var marsPeak = 0.0; var jupiterPeak = 0.0; var marsTurns = 0; var jupiterTurns = 0
        var lastMars = 0.0; var lastJupiter = 0.0
        for (n in 0..4000) {
            mars.time = n * 0.05; jupiter.time = n * 0.05
            val m = mars.wind; val j = jupiter.wind
            marsPeak = maxOf(marsPeak, abs(m)); jupiterPeak = maxOf(jupiterPeak, abs(j))
            if (m * lastMars < 0) marsTurns++
            if (j * lastJupiter < 0) jupiterTurns++
            lastMars = m; lastJupiter = j
        }
        assertTrue(marsPeak > 40 && marsPeak < jupiterPeak * 0.65, "Mars gusts $marsPeak, Jupiter's $jupiterPeak")
        assertTrue(marsTurns > jupiterTurns * 1.5, "the wind turns $marsTurns times on Mars, $jupiterTurns on Jupiter")
    }

    @Test fun jupiterHasWindFromTheFirstBounce() {
        val earth = playing(); earth.time = 1.0
        val storm = playing(Config(startWorld = 4)); storm.time = 1.0
        assertEquals(0.0, earth.wind)
        assertTrue(abs(storm.wind) > 20, "wind ${storm.wind}")
        storm.time = 2.0
        assertTrue(abs(storm.wind) > 40, "wind ${storm.wind}")
        // and every second mat drifts there
        for (i in storm.cfg.initialBeds until 60) storm.generateBed(i)
        assertEquals(BedType.Drift, storm.bedTypeFor(16))
        assertEquals(BedType.Normal, earth.bedTypeFor(16))
    }

    @Test fun iceMatsSlideAndBouncesKeepSidewaysSpeed() {
        fun land(world: Int): Pair<Run, Bed> {
            val run = playing(Config(startWorld = world))
            run.topLevel = -1000
            val b = bed(world = world)
            run.only(b)
            run.place(380.0, -15.0, 200.0, 300.0)
            run.stepN(1)
            return run to b
        }
        val (earth, earthBed) = land(0)
        val (ice, iceBed) = land(5)
        assertEquals(0.0, earthBed.slideV)
        assertTrue(iceBed.slideV > 100, "the mat is pushed the way she was moving")
        assertTrue(ice.player.vx > earth.player.vx + 50, "ice keeps more sideways speed")
        ice.only(iceBed)
        ice.place(700.0, -5000.0, 0.0, 0.0) // out of the way, so nothing lands on it again
        ice.stepN(480)
        assertTrue(iceBed.base > 440 && iceBed.x == iceBed.base, "mat slid to ${iceBed.base}")
        assertEquals(0.0, iceBed.slideV, "and came to rest")
        assertEquals(380.0, earthBed.base)
    }

    @Test fun starsAreCollectedOnceAndTheMagnetReachesFurther() {
        fun collect(radius: Double): Int {
            val run = playing(Config(starRadius = radius))
            run.topLevel = -1000
            run.only()
            run.stars += SkyStar(380.0, -200.0, 1, 0)
            run.stars += SkyStar(380.0 + 45.0, -200.0, 5, 0)
            run.place(380.0, -200.0, 0.0, 0.0)
            val ev = run.stepN(3)
            assertEquals(run.starCount, ev.filterIsInstance<GameEvent.Star>().sumOf { it.value })
            return run.starCount
        }
        assertEquals(1, collect(32.0))
        assertEquals(6, collect(60.0))
    }

    @Test fun perfectLandingsPayTheirComboInStars() {
        val run = playing()
        run.only(bed())
        run.combo = 2
        run.place(380.0, -15.0, 0.0, 300.0)
        val landed = run.stepN(1).filterIsInstance<GameEvent.Landed>().single()
        assertTrue(landed.perfect)
        assertEquals(3, landed.stars)
        assertEquals(3, run.starCount)
        // an off-centre landing pays nothing
        val miss = playing()
        miss.only(bed())
        miss.place(380.0 + 80.0, -15.0, 0.0, 300.0)
        assertEquals(0, miss.stepN(1).filterIsInstance<GameEvent.Landed>().single().stars)
    }

    @Test fun zoneGatesPayAndArrivingAtTheMoonPaysMore() {
        val run = playing()
        run.topLevel = 173
        run.only(bed(i = 174, y = -174 * 115.0))
        run.place(380.0 + 80.0, -174 * 115.0 - 15.0, 0.0, 300.0)
        val gate = run.stepN(1).filterIsInstance<GameEvent.Zone>().single()
        assertEquals("THE UPPER CANOPY", gate.name)
        assertEquals(listOf(1, 0, 100), listOf(gate.zone, gate.world, gate.stars))
        assertFalse(gate.newWorld)
        assertEquals(100, run.starCount)

        val far = playing()
        far.topLevel = 1391
        far.only(bed(i = 1392, y = -1392 * 115.0, world = 2))
        far.place(380.0 + 80.0, -1392 * 115.0 - 15.0, 0.0, 300.0)
        val arrival = far.stepN(1).filterIsInstance<GameEvent.Zone>().single()
        assertTrue(arrival.newWorld)
        assertEquals(listOf(8, 2, 300 + 175), listOf(arrival.zone, arrival.world, arrival.stars)) // seven gates before it, 25 more for each
    }

    @Test fun theJourneyGoesRoundEveryWorld() {
        val run = Run(Config(startWorld = 5))
        assertEquals("GLACIER SHELF", run.zoneName(0))
        assertEquals(5, run.worldAt(0))
        assertEquals("THE LOWLANDS", run.zoneName(522)) // three ice zones of 2,000 m, then home again
        assertEquals(0, run.worldAt(522))
        assertEquals(20, run.zoneCount)
        // outward from Earth: Space, the Moon, Mars, Jupiter, Europa
        assertEquals(listOf("EARTH", "SPACE", "THE MOON", "MARS", "JUPITER", "EUROPA"), run.cfg.worlds.map { it.name })
        val moon = Run(Config(startWorld = 2))
        assertEquals(listOf("SEA OF QUIET", "THE RED PLAINS", "AMBER CLOUDTOPS", "GLACIER SHELF"), listOf(0, 3, 6, 9).map { moon.zoneName(moon.slotStartLevel(it)) })
        assertEquals(174, run.slotStartLevel(1))
        assertEquals(1392, Run().slotStartLevel(8))
    }

    @Test fun passingYourBestPaysOnce() {
        val run = playing(Config(bestToBeat = 10))
        run.topLevel = -1000
        run.only()
        run.place(380.0, -90.0, 0.0, -300.0)
        val ev = run.stepN(200)
        assertEquals(1, ev.filterIsInstance<GameEvent.BestPassed>().size)
        assertEquals(15, run.starCount)
        assertTrue(ev.filterIsInstance<GameEvent.BestPassed>().single().meters >= 11)
    }

    @Test fun headStartBeginsHighOnTheSameLayout() {
        val plain = playing()
        for (i in plain.cfg.initialBeds until 210) plain.generateBed(i)
        val ahead = playing(Config(startLevel = 180))
        assertEquals(180, ahead.topLevel)
        assertEquals(plain.platforms.first { it.i == 180 }.base, ahead.platforms.first { it.i == 180 }.base)
        assertEquals(plain.platforms.first { it.i == 190 }.base, ahead.platforms.first { it.i == 190 }.base)
        assertEquals(2074, ahead.score) // 180 levels of 11.5 m, plus the 4 m she starts above the mat
        assertEquals("THE UPPER CANOPY", ahead.zoneName())
        assertTrue(ahead.stars.all { it.level >= 180 - ahead.cfg.bedsBehind })
    }

    @Test fun everyZoneHidesOneKeepsakeAndFoundOnesDoNotComeBack() {
        val run = playing()
        for (i in run.cfg.initialBeds until 300) run.generateBed(i)
        val keepsakes = run.stars.filter { it.keepsake >= 0 }
        assertEquals(listOf(0, 1), keepsakes.map { it.keepsake })
        assertTrue(keepsakes[0].level in 6..120 && keepsakes[1].level in 180..294)
        assertTrue(keepsakes.all { run.pieceAt(it.level) < 0 }, "beside an ordinary trampoline, never inside a set piece")

        val owned = playing(Config(keepsakesOwned = 1))
        for (i in owned.cfg.initialBeds until 300) owned.generateBed(i)
        assertEquals(listOf(1), owned.stars.filter { it.keepsake >= 0 }.map { it.keepsake })
        assertTrue(owned.stars.none { it.level == keepsakes[0].level }, "nothing hangs where a found keepsake was")

        // picking one up reports it and does not count as stars
        val k = keepsakes[0]
        run.topLevel = -1000
        run.platforms.clear()
        run.place(k.x, k.y, 0.0, 0.0)
        val ev = run.stepN(1)
        assertEquals(0, ev.filterIsInstance<GameEvent.Keepsake>().single().zone)
        assertEquals(1, run.keepsakesFound)
        assertEquals(0, run.starCount)
    }

    @Test fun starsHangOnlyInsideSetPiecesAndNeverMoveTheTrampolines() {
        val a = playing()
        val b = playing(Config(setPieces = false))
        for (i in a.cfg.initialBeds until 400) { a.generateBed(i); b.generateBed(i) }
        assertTrue(b.stars.none { it.keepsake < 0 }, "no set pieces, no stars")
        assertEquals(a.platforms.map { it.base to it.baseA }, b.platforms.map { it.base to it.baseA })
        val loose = a.stars.filter { it.keepsake < 0 && a.pieceAt(it.level) < 0 }
        assertTrue(loose.isEmpty(), "${loose.size} stars outside a set piece")
        assertTrue(a.stars.all { it.x in 40.0..720.0 })
        // a thermal's river, a balloon field and a hoop run all pay well
        val river = a.stars.filter { it.level in 15..29 }
        assertTrue(river.size >= 35 && river.count { it.value == a.cfg.bigStar } >= 6, "river of ${river.size}")
        val field = a.stars.filter { it.level in 48..75 }
        assertEquals(68, field.size) // one above every balloon
        assertTrue(field.sumOf { it.value } in 90..200, "a field holds ${field.sumOf { it.value }} stars")
        val run = a.stars.filter { it.level in 96..113 }
        assertEquals(11, run.size) // one in every hoop
        assertEquals(2, run.count { it.value == a.cfg.bigStar })
        assertEquals(20, a.stars.count { it.level in 126..167 }) // a line of them up the middle of the meteor shower
        // a slingshot run (switched off for now) has one halfway along every flight between two bodies
        val swings = playing(withSlings)
        for (i in swings.cfg.initialBeds until 120) swings.generateBed(i)
        assertEquals(7, swings.stars.count { it.level in 96..113 })
    }

    @Test fun dashesAreBankedAndThePouchHoldsMore() {
        val base = playing()
        repeat(5) { base.collect(PickupKind.Dash) }
        assertEquals(3, base.dash)
        assertTrue(base.useDash(1.0)); assertTrue(base.useDash(-1.0)); assertTrue(base.useDash(1.0)); assertFalse(base.useDash(1.0))
        val pouch = playing(Config(dashCap = 5))
        repeat(9) { pouch.collect(PickupKind.Dash) }
        assertEquals(5, pouch.dash)
    }

    // ---- set pieces

    @Test fun thePiecesTakeTurnsFromZoneToZone() {
        fun kinds(run: Run, zone: Int) = listOf(15, 60, 100, 150).map { run.pieceKind(run.pieceAt(run.slotStartLevel(zone) + it)) }
        // every zone has its thermal, balloon field and hoop run; the fourth piece is a meteor shower in
        // a run's first zone and every second one after it, and a second balloon field between, or a gale in its place
        val run = playing()
        assertEquals(listOf(SetPiece.Thermal, SetPiece.Balloons, SetPiece.Hoops, SetPiece.Meteors), kinds(run, 0))
        assertEquals(listOf(SetPiece.Thermal, SetPiece.Balloons, SetPiece.Hoops, SetPiece.Gale), kinds(run, 1))
        assertEquals(kinds(run, 0), kinds(run, 2))
        assertEquals(kinds(run, 1), kinds(run, 3))
        assertEquals(listOf(SetPiece.Thermal, SetPiece.Balloons, SetPiece.Hoops, SetPiece.Balloons), kinds(run, 5))
        // a world started on its own begins with the meteor shower too
        assertEquals(kinds(run, 0), kinds(playing(Config(startWorld = 4)), 0))
        // slingshot runs are switched off for now; switched on, one takes the hoop run's place in those same zones
        val swings = playing(withSlings)
        assertEquals(listOf(SetPiece.Thermal, SetPiece.Balloons, SetPiece.Slings, SetPiece.Meteors), kinds(swings, 0))
        assertEquals(kinds(run, 1), kinds(swings, 1))
    }

    @Test fun aSlingshotCatchesHerAndFlingsHerWhenSheLetsGo() {
        val run = playing(withSlings)
        for (i in run.cfg.initialBeds until 120) run.generateBed(i)
        val c = run.cfg
        // eight bodies, two levels apart, from just over the last trampoline to a little under the cushion
        assertEquals(8, run.slings.size)
        assertEquals(-96 * 115.0 - 70.0, run.slings.first().y, 1e-9)
        assertEquals(-113 * 115.0 + 150.0, run.slings.last().y, 1e-9)
        assertEquals(run.platforms.first { it.i == 95 }.base.coerceIn(170.0, 590.0), run.slings.first().x, 1e-9)
        assertTrue(run.slings.zipWithNext().all { (a, b) -> abs(b.x - a.x) <= 190.0 && a.y - b.y > 2 * 115.0 }, "each is within a fling of the last")
        assertTrue(run.platforms.filter { it.i in 96..112 }.all { it.ghost } && run.platforms.first { it.i == 113 }.type == BedType.Cushion)
        // rising past the first one a little to its right, she is caught and swings round it
        val first = run.slings[0]
        run.topLevel = 95
        run.rescue = false
        run.place(first.x + 40, first.y + 110, 0.0, -400.0)
        var ev = run.stepN(30, StepInput(hold = true))
        assertEquals(first.level, ev.filterIsInstance<GameEvent.Caught>().single().level)
        assertTrue(run.orbitSling === first && run.rescue && run.topLevel == first.level)
        // a finger that was already down when she was caught does not wind her up, and she neither falls nor steers
        ev = run.stepN(120, StepInput(steer = 1.0, hold = true))
        assertEquals(0.0, run.orbitWind)
        assertEquals(c.slingOrbit, hypot(run.player.x - first.x, run.player.y - first.y), 0.5)
        assertTrue(ev.isEmpty() && !run.useRescue() && !run.useDash(1.0))
        // lifting it and pressing again winds her up: the swing quickens
        val slow = run.slingSpin(first.level, 0.0)
        run.stepN(1)
        run.stepN(60, StepInput(hold = true))
        assertEquals(60 * h / c.slingWindTime, run.orbitWind, 1e-9)
        run.stepN(120, StepInput(hold = true))
        assertEquals(1.0, run.orbitWind)
        assertTrue(run.slingSpin(first.level, 1.0) > slow * 1.5)
        // letting go flings her along the swing at the full speed, and the body rests a moment
        ev = run.stepN(1)
        val slung = ev.filterIsInstance<GameEvent.Slung>().single()
        assertTrue(slung.wind == 1.0 && !slung.slipped && run.orbitSling == null && first.cool > 0)
        assertEquals(c.slingFlingWound, hypot(run.player.vx, run.player.vy), 1e-6)
        // left alone, her grip gives out after a while and she flies off unwound
        val idle = playing(withSlings)
        for (i in idle.cfg.initialBeds until 120) idle.generateBed(i)
        idle.topLevel = 95
        idle.place(idle.slings[0].x + 40, idle.slings[0].y + 110, 0.0, -400.0)
        val out = idle.stepN((c.slingGrip * 120).toInt() + 60).filterIsInstance<GameEvent.Slung>().first()
        assertTrue(out.slipped && out.wind == 0.0)
    }

    @Test fun meteorsFallOnASlantReboundOffTheWallsAndAFallStillEndsTheRun() {
        val run = playing()
        for (i in run.cfg.initialBeds until 180) run.generateBed(i)
        val c = run.cfg
        // The shower is forty-two levels, from the cloud cushion at its foot to the one at its top, with
        // thirty-four rocks scattered through it, all falling at one speed on one slant.
        assertEquals(126, run.pieceFirstLevel(run.pieceAt(150)))
        assertEquals(42, run.pieceLevels(run.pieceAt(150)))
        assertEquals(34, run.meteors.size)
        assertEquals(34, run.meteors.map { it.x0 }.distinct().size)
        assertEquals(1, run.meteors.map { Triple(it.speed, it.slope, it.floor) }.distinct().size)
        assertEquals(c.meteorSlope, abs(run.meteors[0].slope))
        assertEquals(-126 * 115.0, run.meteors[0].floor)
        assertTrue(run.platforms.filter { it.i in 127..166 }.all { it.ghost })
        assertTrue(listOf(126, 167).all { l -> run.platforms.first { it.i == l }.let { it.type == BedType.Cushion && it.w == 760.0 && !it.ghost } })
        // in the zones between, the balloon field that takes its place is where and as long as it always was
        assertEquals(174 + 135, run.pieceFirstLevel(run.pieceAt(174 + 150)))
        assertEquals(28, run.pieceLevels(run.pieceAt(174 + 150)))
        // every rock has a height of its own, far enough from the next that two never touch as they cross
        val heights = run.meteors.map { it.y(0.0) }.sorted()
        assertTrue(heights.zipWithNext().all { (a, b) -> b - a > 122.0 }, "closest two are ${heights.zipWithNext().minOf { (a, b) -> b - a }} apart")
        // a rock falls steadily and moves sideways as it falls; it turns back at a side wall and never leaves
        val m = run.meteors.first { it.y(0.0) < it.floor - 300 && it.x(0.0) in 250.0..510.0 }
        assertEquals(m.speed, m.y(1.0) - m.y(0.0), 1e-9)
        // (sideways it goes with the slant, and with the wind she feels: the breeze pushes every rock alike)
        val breeze = (c.windAmp + here(run).wind) * c.meteorWind
        assertEquals(breeze, m.windA, 1e-9)
        assertEquals(c.meteorSlope * m.speed + m.windA * (sin(c.windRate) - sin(0.0)) * m.slope.sign, abs(m.x(1.0) - m.x(0.0)), 1e-9)
        assertTrue(run.meteors.all { r -> (0..400).all { t -> r.y(t * 0.5) >= r.top && r.y(t * 0.5) < r.top + r.span && r.x(t * 0.5) in c.meteorEdge..(c.worldWidth - c.meteorEdge) } })
        assertTrue(run.meteors.all { r -> (0..400).map { r.heading(it * 0.5) }.distinct().size == 2 }, "every rock rebounds")
        assertEquals(m.y(0.0), m.y(m.span / m.speed), 1e-6)
        // higher up the same shower is quicker: 16% for every zone gate below it, and the wind there pushes harder
        val high = playing(Config(startLevel = run.slotStartLevel(2) + 100))
        val foot = high.slotStartLevel(2) + 126
        for (i in high.platforms.last().i + 1..foot) high.generateBed(i)
        val up = high.meteors[0]
        assertEquals((c.meteorSpeed + high.hash01(foot, 50) * c.meteorSpeedSpread) * (1 + 2 * c.meteorTierSpeed), up.speed, 1e-9)
        assertTrue(up.speed > c.meteorSpeed * 1.3 && up.windA > m.windA)
        // coming down on one bounces her, much higher than a plain trampoline does
        run.topLevel = 126
        run.rescue = false
        fun inside(r: Meteor, t: Double) = r.y(t) > r.top + 300 && r.y(t) < r.floor - 300 && r.x(t) in 200.0..560.0
        val rock = run.meteors.first { inside(it, run.time) }
        run.place(rock.x(run.time) + 20, rock.y(run.time) - 40, 0.0, 300.0)
        val ev = run.stepN(40)
        val hit = ev.filterIsInstance<GameEvent.RockBounce>().single()
        assertEquals(c.meteorBounce, hit.speed)
        assertTrue(c.meteorBounce > c.launchPower)
        assertTrue(run.player.vy < 0 && run.rescue && run.topLevel == hit.level && hit.level > 126)
        // A rock is progress like any landing: the recovery line follows her up the shower, five levels
        // below the highest rock she has bounced on, so a long fall ends the run here as it does anywhere.
        assertEquals((5 - hit.level) * 115.0, run.dangerLineY)
        run.meteors.clear() // with no rock left to land on
        run.place(380.0, -(hit.level + 1) * 115.0, 0.0, 0.0)
        val fall = run.stepN(120 * 8)
        assertEquals(RunStatus.Over, run.status)
        assertEquals(hit.level, fall.filterIsInstance<GameEvent.RunEnded>().single().topLevel)
        assertTrue(run.player.y > -(hit.level - 5) * 115.0 && run.player.y < -126 * 115.0, "ended five levels below the rock, well above the cushion at the foot")
        // rising through a rock from underneath does nothing, and neither does passing wide of it
        val under = playing()
        for (i in under.cfg.initialBeds until 180) under.generateBed(i)
        val r2 = under.meteors.first { inside(it, 0.0) }
        under.place(r2.x(under.time), r2.y(under.time) + 60, 0.0, -500.0)
        assertTrue(under.stepN(40).none { it is GameEvent.RockBounce })
        under.place(r2.x(under.time) - r2.w / 2 - 14, r2.y(under.time) - 40, 0.0, 300.0)
        assertTrue(under.stepN(20).none { it is GameEvent.RockBounce })
    }

    @Test fun aFiendBoundsAfterHerLikeASecondPlayerAndCatchesHerByTouch() {
        val c = Config()
        val probe = playing()
        // He comes in the third zone of a run and every third zone after it (once every 6,000 m): never below 4,000 m.
        assertEquals(listOf(2, 5, 8, 11), (0..12).filter { probe.chaseIn(it) })
        val base = probe.slotStartLevel(2)
        // The chase is sixteen levels of trampolines and then the balloon field, to the cloud on its top.
        val first = probe.chaseFirstLevel(2)
        val last = probe.chaseLastLevel(2)
        assertEquals(base + 32, first)
        assertEquals(base + 75, last)
        assertTrue(first * c.gap / c.unitsPerMeter > 4000.0 && first * c.gap / c.unitsPerMeter < 4500.0)
        assertTrue((first until base + 48).all { probe.pieceAt(it) < 0 })
        assertTrue((base + 48..last).all { probe.pieceKind(probe.pieceAt(it)) == SetPiece.Balloons } && probe.isCushion(last))

        // Holds her still for a while, so that only he moves. Without [keep] the sky is emptied, and he has only thin air to bound on.
        fun Run.hold(x: Double, y: Double, steps: Int, keep: Boolean = false): MutableList<GameEvent> {
            val ev = mutableListOf<GameEvent>()
            for (k in 0 until steps) { if (status != RunStatus.Playing) break; if (!keep) only(); place(x, y, 0.0, 0.0); step(StepInput(), h, ev) }
            return ev
        }
        fun MutableList<GameEvent>.bounds() = filterIsInstance<GameEvent.ChaseBound>()
        val untouchable = ChaseRules(chaseTouch = 0.0)
        val perch = -first * c.gap - 40.0

        // Nothing happens until she lands on the level that sets him off. Then he comes up on his jetpack,
        // from two levels further down, to two levels below her: her head start.
        val run = playing(Config(startLevel = first - 1, chase = untouchable))
        assertTrue(run.hold(380.0, perch, 5).none { it is GameEvent.ChaseStarted } && !run.chasing)
        run.topLevel = first
        run.support = first
        val begun = run.hold(380.0, perch, 1)
        assertEquals(GameEvent.ChaseStarted(first, last), begun.first { it is GameEvent.ChaseStarted })
        assertEquals(GameEvent.ChaseBound(380.0, -(first - 4) * c.gap, first - 4, first - 2, 2, true), begun.bounds().single().let { it.copy(x = kotlin.math.round(it.x)) })
        assertTrue(run.chasing && run.chaseJet && run.chaseY == -(first - 4) * c.gap - c.chaseStand)
        // From there he never wastes a bounce: up a level with every bound until he is on her level, and
        // then he goes for her. A bound is the arc of a plain bounce of hers, run faster by his pace.
        val hops = ArrayList<Pair<Int, Int>>()
        val took = ArrayList<Double>()
        repeat(120 * 12) { for (e in run.hold(380.0, perch, 1).bounds()) { hops += e.from to e.to; took += run.chaseDur; assertEquals(-e.from * c.gap, e.y, 1e-6) } }
        assertEquals(listOf(first - 2 to first - 1, first - 1 to first, first to first), hops.take(3))
        val bounce = c.launchNormal / c.gravity + sqrt(2 * (c.launchNormal * c.launchNormal / (2 * c.gravity) - c.gap) / c.gravity)
        assertEquals(1.15, c.chasePace)
        for (k in 0..1) assertEquals(bounce / c.chasePace, took[k], 1e-9)
        assertEquals(2 * c.launchNormal / c.gravity / c.chasePace, took[2], 1e-9)
        assertTrue(run.chaseLunge && run.chaseFrom == first && run.status == RunStatus.Playing)
        // He is quicker in each chase of a run than in the one before, up to a limit: 15% in the first, then 20%, 25%, and 30% from then on.
        val paces = listOf(2, 5, 8, 11, 14).map { probe.chasePaceIn(it) }
        listOf(1.15, 1.2, 1.25, 1.3, 1.3).forEachIndexed { k, want -> assertEquals(want, paces[k], 1e-12) }
        val second = probe.chaseFirstLevel(5)
        val again = playing(Config(startLevel = second, chase = untouchable))
        val quick = ArrayList<Double>()
        repeat(120 * 4) { for (e in again.hold(380.0, -second * c.gap - 40.0, 1).bounds()) if (e.to == e.from + 1) quick += again.chaseDur }
        assertTrue(again.chaseSlot == 5 && quick.size >= 2)
        val g = c.gravity * Worlds.space.gravity // (his second chase of a run from Earth is in Space, where every bounce is longer, his too)
        val bounceUp = c.launchNormal / g + sqrt(2 * (c.launchNormal * c.launchNormal / (2 * g) - c.gap) / g)
        for (t in quick.take(2)) assertEquals(bounceUp / 1.2, t, 1e-9)
        // In the no-boost mode his pace does not grow: 15% in every chase.
        val bare = playing(Config(startLevel = second, boost = false, chase = untouchable))
        for (slot in listOf(2, 5, 8, 11, 14)) assertEquals(1.15, bare.chasePaceIn(slot), 1e-12)
        val plain = ArrayList<Double>()
        repeat(120 * 4) { for (e in bare.hold(380.0, -second * c.gap - 40.0, 1).bounds()) if (e.to == e.from + 1) plain += bare.chaseDur }
        assertTrue(bare.chaseSlot == 5 && plain.size >= 2)
        for (t in plain.take(2)) assertEquals(bounceUp / 1.15, t, 1e-9)

        // Her pace changes nothing: when she pulls ahead he neither hurries nor leaps, a level a bound as before.
        val far = playing(Config(startLevel = first, chase = untouchable))
        far.hold(380.0, perch, 1)
        far.topLevel = first + 2
        far.support = first + 2
        val steady = far.hold(380.0, -(first + 2) * c.gap - 40.0, 120 * 6).bounds()
        assertEquals(listOf(first - 2 to first - 1, first - 1 to first, first to first + 1), steady.take(3).map { it.from to it.to })
        // Only when he is more than four levels behind, at the foot of the view or below it, is he brought up: to four below her.
        assertEquals(4, c.chaseFar)
        far.topLevel = first + 30
        far.support = first + 30
        assertEquals(first + 26 to first + 27, far.hold(380.0, -(first + 30) * c.gap - 40.0, 120 * 2).bounds().first().let { it.from to it.to })
        // And when she falls past him he comes down after her, two levels at a time at most.
        far.hold(380.0, -(first + 30) * c.gap - 40.0, 120 * 6)
        val down = far.hold(380.0, -(first + 26) * c.gap - 40.0, 120 * 5).bounds().first { it.to < it.from }
        assertTrue(down.from - down.to in 1..2)

        // He catches by touch, and only from the level under hers or her own. Left where she is, he comes up under
        // her: from two levels down the top of his jump passes right through her and does nothing; from one, it catches.
        val still = playing(Config(startLevel = first))
        still.hold(380.0, perch, 120 * 12)
        assertTrue(still.status == RunStatus.Over && still.chaseFrom == first - 1)
        // Being level with him, off to one side, is not being caught; his body on hers is.
        val caught = playing(Config(startLevel = first))
        caught.hold(380.0, perch, 20)
        assertTrue(caught.hold(caught.chaseX + 90, caught.chaseY, 4).none { it is GameEvent.ChaseCaught })
        assertEquals(RunStatus.Playing, caught.status)
        val end = caught.hold(caught.chaseX + 20, caught.chaseY, 3)
        assertEquals(RunStatus.Over, caught.status)
        assertFalse(end.filterIsInstance<GameEvent.ChaseCaught>().single().saved)
        assertEquals(first, end.filterIsInstance<GameEvent.RunEnded>().single().topLevel)
        assertTrue(caught.player.y < caught.dangerLineY && caught.chaseGap < c.chaseTouch)

        // A safety balloon is for falls only: carrying two, she is caught all the same, and neither is spent.
        val carrying = playing(Config(startLevel = first))
        carrying.balloon = 2
        carrying.hold(380.0, perch, 20)
        val taken = carrying.hold(carrying.chaseX + 20, carrying.chaseY, 3)
        assertEquals(RunStatus.Over, carrying.status)
        assertFalse(taken.filterIsInstance<GameEvent.ChaseCaught>().single().saved)
        assertEquals(2, carrying.balloon)
        assertTrue(taken.none { it is GameEvent.BalloonSaved })

        // With the old rule switched back on, he bursts one instead: she is carried up, and he is thrown back three levels, dazed.
        val saved = playing(Config(startLevel = first, chase = ChaseRules(chaseBalloonSaves = true)))
        saved.balloon = 2
        saved.hold(380.0, perch, 20)
        val at = saved.levelAt(saved.chaseY + c.chaseStand)
        val pop = saved.hold(saved.chaseX + 20, saved.chaseY, 1)
        assertTrue(pop.filterIsInstance<GameEvent.ChaseCaught>().single().saved)
        assertEquals(RunStatus.Playing, saved.status)
        assertEquals(1, saved.balloon)
        assertEquals(c.balloonVy, saved.player.vy)
        assertTrue(saved.chaseDazed && !saved.chaseJet && saved.chaseTo == saved.chaseFrom - 3 && saved.chaseFrom in at - 1..at)
        // dazed, he cannot catch her; once he has come down he is after her again
        assertTrue(saved.hold(saved.chaseX, saved.chaseY, 40).none { it is GameEvent.ChaseCaught })
        saved.hold(380.0, perch, 120 * 3)
        assertFalse(saved.chaseDazed)
        // Reaching the cloud on top of the balloon field ends it, pays sixty stars, and he does not come back.
        val stars = saved.starCount
        saved.topLevel = last
        val over = saved.hold(380.0, -last * c.gap - 40.0, 1).filterIsInstance<GameEvent.ChaseEnded>().single()
        assertEquals(last, over.level)
        assertEquals(60, over.stars)
        assertTrue(!saved.chasing && saved.starCount == stars + 60)
        saved.topLevel = first + 3
        assertTrue(saved.hold(380.0, perch, 5).none { it is GameEvent.ChaseStarted } && !saved.chasing)

        // In a real sky he bounds on what she bounds on: up through the thermal on his jetpack, onto its cloud, then the trampolines.
        // (with a longer head start here and below, so that he passes through more of the sky)
        val longer = untouchable.copy(chaseLead = 4)
        val real = playing(Config(startLevel = first, chase = longer))
        val climb = real.hold(380.0, perch, 120 * 9, keep = true).bounds()
        assertEquals(listOf(first - 6, first - 4, first - 3, first - 2), climb.take(4).map { it.from })
        assertTrue(climb[0].kind == 2 && climb[0].jet && climb[1].kind == 2 && climb[1].jet, "from thin air inside the thermal")
        assertTrue(climb[2].kind == 0 && climb[2].y == -(first - 3) * c.gap && real.isCushion(first - 3) && !climb[2].jet, "from the thermal's cloud, under his own springs")
        val mat = real.platforms.first { it.i == first - 2 }
        assertTrue(climb[3].kind == 0 && !mat.ghost && abs(climb[3].x - mat.x) < 3.0 && !climb[3].jet, "from a trampoline")
        // ... and in the balloon field on the tops of the balloons, each of which bursts under him; where a row
        // has none left he has missed, and his jetpack carries him.
        val field = playing(Config(startLevel = base + 47, chase = longer))
        field.topLevel = base + 53
        field.support = base + 53
        field.balloons.filter { it.level == base + 50 }.forEach { it.popped = true }
        val climbed = field.hold(380.0, -(base + 53) * c.gap - 40.0, 120 * 8, keep = true)
        val rows = climbed.bounds()
        val tops = rows.filter { it.from in base + 48..base + 52 && it.kind == 1 }
        assertEquals(listOf(base + 49, base + 51, base + 52), tops.map { it.from })
        assertTrue(tops.all { e -> field.balloons.any { it.level == e.from && it.x == e.x && it.y - c.balloonRadius == e.y && it.popped } })
        val burst = climbed.filterIsInstance<GameEvent.ChasePopped>()
        assertEquals(tops.map { Triple(it.x, it.y + c.balloonRadius, it.from) }, burst.take(3).map { Triple(it.x, it.y, it.level) })
        assertEquals(listOf(base + 49, base + 51, base + 52, base + 53), burst.map { it.level })
        assertEquals(4, field.balloons.count { it.popped && it.level != base + 50 }, "only the ones he came down on")
        assertTrue(rows.single { it.from == base + 50 && it.to == base + 51 }.let { it.kind == 2 && it.jet })
        // A balloon she bursts while he is on his way to it is a miss too.
        val beaten = playing(Config(startLevel = base + 47, chase = longer))
        beaten.topLevel = base + 53
        beaten.support = base + 53
        val before = beaten.hold(380.0, -(base + 53) * c.gap - 40.0, 10, keep = true)
        assertTrue(beaten.chaseKind == 1 && beaten.chaseTo == base + 49)
        beaten.balloons.filter { it.level == base + 49 }.forEach { it.popped = true }
        val after = beaten.hold(380.0, -(base + 53) * c.gap - 40.0, 120 * 2, keep = true)
        assertTrue((before + after).none { it is GameEvent.ChasePopped && it.level == base + 49 })
        assertTrue(after.bounds().first().let { it.from == base + 49 && it.kind == 2 && it.jet })

        // A head start inside the stretch sets him off at once; the first two zones have no chase; and the switch turns him off.
        assertTrue(playing(Config(startLevel = first + 8)).stepN(1).any { it is GameEvent.ChaseStarted })
        assertTrue(playing(Config(startLevel = 40)).stepN(600).none { it is GameEvent.ChaseStarted })
        assertTrue(playing(Config(startLevel = probe.slotStartLevel(1) + 40)).stepN(600).none { it is GameEvent.ChaseStarted })
        assertTrue(playing(Config(startLevel = first + 8, chase = ChaseRules(chases = false))).stepN(600).none { it is GameEvent.ChaseStarted })
    }

    @Test fun everyZoneHasAThermalTwoBalloonFieldsAndAHoopRun() {
        val run = playing(hoopsFirst)
        for (i in run.cfg.initialBeds until 200) run.generateBed(i)
        // one cushion per set piece, on its last level; no others
        val cushions = listOf(29, 75, 113, 162)
        val ghosts = run.platforms.filter { it.ghost }.map { it.i }
        // the second zone starts at level 174 (2,000 m), so its thermal starts at 189
        // (114-119 is the gap over the launcher puzzle)
        assertEquals(((15..29) + (48..75) + (96..113) + (114..119) + (135..162) + (189..199)).filter { it !in cushions }, ghosts)
        assertEquals(cushions, run.platforms.filter { it.type == BedType.Cushion }.map { it.i })
        assertTrue(run.platforms.filter { it.type == BedType.Cushion }.all { it.x == 380.0 && it.w == 760.0 && it.a == 0.0 && !it.ghost })
        assertEquals(SetPiece.Thermal, run.pieceKind(run.pieceAt(15)))
        assertEquals(SetPiece.Balloons, run.pieceKind(run.pieceAt(60)))
        assertEquals(SetPiece.Hoops, run.pieceKind(run.pieceAt(100)))
        assertEquals(SetPiece.Balloons, run.pieceKind(run.pieceAt(150)))
        assertEquals(-1, run.pieceAt(30))
        assertEquals(48, run.pieceFirstLevel(1))
        assertEquals(189, run.pieceFirstLevel(4))
        assertEquals(15, run.pieceLevels(0)) // a thermal is fifteen levels: fourteen of rising air and its cushion
        assertTrue(run.platforms.filter { run.pieceAt(it.i) >= 0 }.all { it.pickup == null })
        assertEquals(136, run.balloons.size) // two fields of 27 rows, alternately three and two
        assertTrue(run.balloons.all { it.x in 120.0..620.0 })
        assertTrue(run.balloons.none { run.isCushion(it.level) })
        assertEquals(listOf(3, 2, 3, 2, 3, 2), (48..53).map { l -> run.balloons.count { it.level == l } })
        for (l in 48..74) {
            val row = run.balloons.filter { it.level == l }.map { it.x }.sorted()
            assertTrue(row.zipWithNext().all { (a, b) -> b - a >= 2 * run.cfg.balloonRadius }, "balloons in a row never overlap")
            val below = run.balloons.filter { it.level == l - 1 }.map { it.x }
            assertTrue(row.all { x -> below.none { kotlin.math.abs(it - x) < 50 } }, "level $l is staggered against the row below")
        }
        // the hoop run: evenly spaced, starting over the last trampoline and ending just under the cushion
        assertEquals(11, run.hoops.size)
        assertTrue(run.hoops.zipWithNext().all { (a, b) -> a.y - b.y >= run.cfg.hoopGap }, "hoops are at least a hoop gap apart")
        assertEquals(-113 * 115.0 + 110.0, run.hoops.last().y, 1e-9)
        assertEquals(run.platforms.first { it.i == 95 }.base.coerceIn(170.0, 590.0), run.hoops.first().x, 1e-9)
        assertTrue(run.hoops.all { it.x in 100.0..660.0 })
        // the layout is the same one with set pieces off: only what stands at those levels differs
        val plain = playing(Config(setPieces = false))
        for (i in plain.cfg.initialBeds until 200) plain.generateBed(i)
        assertEquals(plain.platforms.map { it.base to it.baseA }, run.platforms.map { it.base to it.baseA })
        assertTrue(plain.platforms.none { it.ghost || it.type == BedType.Cushion } && plain.balloons.isEmpty() && plain.hoops.isEmpty())
    }

    @Test fun aThermalCarriesHerUpToItsCushion() {
        val run = playing()
        for (i in run.cfg.initialBeds until 40) run.generateBed(i)
        run.topLevel = 14
        run.place(380.0, -20 * 115.0, 0.0, 250.0) // falling, inside the thermal
        val ev = run.stepN(60)
        assertEquals(SetPiece.Thermal, ev.filterIsInstance<GameEvent.SetPieceEntered>().single().kind)
        assertTrue(run.player.vy < -200, "now rising at ${run.player.vy}")
        assertTrue(run.inThermal(-20 * 115.0) && run.inThermal(-28.5 * 115.0) && !run.inThermal(-14.5 * 115.0) && !run.inThermal(-29.5 * 115.0))
        // with no input at all she comes up through the cushion and lands on it
        val landed = run.stepN(900).filterIsInstance<GameEvent.Landed>()
        assertTrue(landed.isNotEmpty() && landed.all { it.bed == 29 && it.bedType == BedType.Cushion }, "landed on ${landed.map { it.bed }}")
        assertEquals(29, run.topLevel)
    }

    /** The thermal used to settle her to a hover at its top edge, level with the next trampoline and unable to get onto it. */
    @Test fun fromAThermalSheReachesTheNextTrampolineWithoutBoostOrDash() {
        for (world in 0..3) {
            val run = playing(Config(startWorld = world))
            for (i in run.cfg.initialBeds until 40) run.generateBed(i)
            run.topLevel = 14
            run.place(120.0, -16 * 115.0, 0.0, 0.0)
            var steps = 0
            while (run.topLevel < 30 && steps < 120 * 25) {
                val next = run.platforms.first { it.i == 30 }
                run.stepN(1, StepInput(steer = ((next.x - run.player.x) / 60).coerceIn(-1.0, 1.0)))
                steps++
            }
            assertEquals(RunStatus.Playing, run.status)
            assertTrue(run.topLevel >= 30, "world $world: stuck at level ${run.topLevel}")
            assertTrue(run.rescue, "the boost was never needed")
        }
    }

    @Test fun aCushionIsASafeFloorSheCannotFallPast() {
        for (x in listOf(20.0, 200.0, 380.0, 610.0, 740.0)) {
            val run = playing()
            for (i in run.cfg.initialBeds until 85) run.generateBed(i)
            run.topLevel = 47
            run.combo = 3
            run.charged = 2
            run.balloons.clear()
            run.lifts.clear()
            run.place(x, -75 * 115.0 - 200.0, 0.0, 0.0) // above the cushion that tops the balloon field
            val ev = run.stepN(240)
            val first = ev.filterIsInstance<GameEvent.Landed>().first()
            assertEquals(listOf(75, 0), listOf(first.bed, first.stars))
            assertFalse(first.perfect || first.charged)
            assertEquals(run.cfg.launchNormal, first.speed)
            assertEquals(75, run.topLevel, "a cushion is a checkpoint")
            assertEquals(3, run.combo, "it neither adds to a chain of perfect landings nor breaks it")
            assertEquals(2, run.charged, "and spends no spring charge")
            run.stepN(120 * 30)
            assertEquals(RunStatus.Playing, run.status)
            assertTrue(run.player.y < -75 * 115.0, "never below the cushion, at ${run.player.y}")
        }
        // from underneath she passes straight through it
        val under = playing()
        for (i in under.cfg.initialBeds until 85) under.generateBed(i)
        under.topLevel = 47
        under.balloons.clear()
        under.lifts.clear()
        under.place(380.0, -75 * 115.0 + 40.0, 0.0, -400.0)
        assertTrue(under.stepN(24).none { it is GameEvent.Landed }, "passes up through the cushion")
        assertTrue(under.player.y < -75 * 115.0)
    }

    @Test fun theLauncherPuzzleStandsThreeRisingTrampolinesOnTheHoopRunsCloud() {
        val c = Config()
        val run = playing()
        for (i in c.initialBeds until 830) run.generateBed(i)
        fun at(i: Int) = run.platforms.first { it.i == i }
        val plane = -113 * c.gap
        // where: on the cloud of the hoop run and no other, so once in every zone
        assertEquals(listOf(false, false, true, false, false, false, true), listOf(29, 75, 113, 126, 167, 174 + 75, 174 + 113).map { run.liftCloud(it) })
        assertEquals(listOf(113 to 0, 113 to 1, 113 to 2), run.lifts.take(3).map { it.level to it.k })
        assertTrue(playing(Config(lift = LiftRules(lifts = false))).let { it.lifts.isEmpty() && !it.liftCloud(113) } && !playing(Config(setPieces = false)).liftCloud(113))
        // how high: by the height of the cloud, not by how many puzzles came before. Below 6,000 m the next
        // trampoline is on the seventh level; from there up, on the eighth. (The clouds are at 1,300, 3,301, 5,302 and 7,303 m.)
        assertEquals(listOf(7, 7, 7, 8, 8), listOf(113, 287, 461, 635, 809).map { run.liftGapOf(it) })
        assertEquals(listOf(8, 7), listOf(playing(Config(lift = LiftRules(liftEarlyMeters = 1000.0))).liftGapOf(113), playing(Config(lift = LiftRules(liftEarlyMeters = 8000.0))).liftGapOf(635)))
        // the levels between are empty and carry nothing; that one is a plain trampoline, and the last of the row is within a hop of it
        // (the clouds between, at 287 and 635, carry the seesaw instead: it takes turns with this puzzle)
        assertEquals(listOf(113, 461, 809), run.lifts.map { it.level }.distinct())
        for (cloud in listOf(113, 809)) {
            val gap = run.liftGapOf(cloud)
            for (i in cloud + 1 until cloud + gap) assertTrue(at(i).ghost && at(i).pickup == null && run.liftGapAt(i) && !run.liftTop(i), "level $i")
            val top = at(cloud + gap)
            val mine = run.lifts.filter { it.level == cloud }
            val light = c.worlds[run.worldAt(cloud)].gravity // (the upper one is in Space, where things fall slower)
            assertTrue(run.liftTop(cloud + gap) && !run.liftGapAt(cloud + gap) && !run.liftTop(cloud + gap + 1) && !top.ghost && top.type == BedType.Normal && abs(top.x - mine[2].x) <= 260)
            // a row: launcher, trampoline, launcher, trampoline, launcher, trampoline, running toward the trampoline above;
            // every launcher is on the same side of its own trampoline, and all of it is inside the walls
            val way = sign(mine[0].x - mine[0].padX)
            assertEquals(if (top.base < c.worldWidth / 2) -1.0 else 1.0, way)
            mine.forEachIndexed { k, l ->
                assertTrue(abs((l.x - l.padX) * way - c.liftPadAside) < 1e-9)
                if (k > 0) assertTrue(abs((l.padX - mine[k - 1].padX) * way - c.liftPitch) < 1e-9 && (l.padX - mine[k - 1].x) * way > mine[k - 1].w / 2 + c.liftPadWidth / 2)
                assertTrue(l.x - l.w / 2 > 14 && l.x + l.w / 2 < c.worldWidth - 14 && l.padX - c.liftPadWidth / 2 > 14 && l.padX + c.liftPadWidth / 2 < c.worldWidth - 14)
                // every one rises to the same height, and they all start at rest
                assertTrue(l.gap == gap && l.t < 0 && l.h == c.liftRest && l.top == (if (gap == 8) c.lift.liftHeight else c.lift.liftHeightEarly) * c.gap && l.sink == c.liftSink * light)
            }
            // the gap is further than a boosted bounce off a launcher carries her, and a risen trampoline stays under the trampoline above
            assertTrue(c.liftPadHeight + (c.launchNormal * c.launchNormal + c.rescueVy * c.rescueVy) / (2 * c.gravity * light) < (gap - 1) * c.gap)
            assertTrue(mine[2].top < gap * c.gap - 40)
        }
        // a light world's long bounces: they sink slower there
        val moon = playing(Config(startWorld = 2))
        for (i in c.initialBeds until 123) moon.generateBed(i)
        assertTrue(moon.lifts[0].sink < c.liftSink * 0.8)

        // a launcher gives a plain bounce, like the cloud's (no chain, no charge spent), and throws its trampoline up
        fun drop(x: Double, above: Double, vy: Double = 200.0) = run.place(x, plane - above, 0.0, vy)
        val tall = run.lifts[2]
        run.topLevel = 113; run.combo = 2; run.charged = 1; run.rescue = false
        drop(tall.padX, 120.0)
        val pad = until<GameEvent.LiftPad>(run)!!
        assertTrue(pad.launched && pad.k == 2 && pad.level == 113 && pad.y == plane - c.liftPadHeight)
        assertEquals(listOf<Any>(-c.launchNormal, 2, 1, true, 113, 113), listOf<Any>(run.player.vy, run.combo, run.charged, run.rescue, run.topLevel, run.support))
        // it is up in liftRise seconds, and from there sinks at its own speed
        run.stepN((c.liftRise * 120).toInt())
        assertTrue(abs(tall.h - tall.top) < 1, "up at ${tall.h}")
        run.stepN(120)
        assertTrue(abs(tall.h - (tall.top - c.liftSink)) < 1, "a second later at ${tall.h}")
        // bouncing on its launcher while it is up bounces her and leaves it alone
        drop(tall.padX, 120.0)
        assertTrue(!until<GameEvent.LiftPad>(run)!!.launched && tall.t > c.liftRise)
        // any order: the others are still resting, and each goes to the same height whenever it is thrown
        drop(run.lifts[0].padX, 120.0)
        assertTrue(until<GameEvent.LiftPad>(run)!!.launched && run.lifts[1].t < 0)
        run.stepN((c.liftRise * 120).toInt())
        assertTrue(abs(run.lifts[0].h - tall.top) < 1 && run.lifts[0].h > tall.h + 40, "thrown later, it hangs higher")

        // all three are plain trampolines: a landing on the middle of one adds to a chain, one off it breaks the chain
        fun land(l: Lift, x: Double): GameEvent.LiftBounce {
            l.t = c.liftRise + 1; l.h = l.top - l.sink; l.prevH = l.h
            drop(x, l.h + 60)
            return until<GameEvent.LiftBounce>(run)!!
        }
        run.charged = 0; run.combo = 0
        val middle = land(tall, tall.x + 10)
        assertTrue(middle.perfect && middle.combo == 1 && middle.stars == 1 && !middle.charged && middle.k == 2)
        assertEquals(c.launchNormal + c.comboLift, middle.speed)
        assertEquals(-middle.speed, run.player.vy)
        val edge = land(tall, tall.x + tall.w / 2 - 4)
        assertTrue(!edge.perfect && edge.combo == 0 && edge.speed == c.launchNormal)
        val other = land(run.lifts[1], run.lifts[1].x + run.lifts[1].w / 2 - 4)
        assertTrue(other.k == 1 && !other.perfect && other.speed == c.launchNormal)
        assertEquals(c.launchNormal + c.comboLift, land(run.lifts[1], run.lifts[1].x).speed)
        assertEquals(c.launchNormal, land(run.lifts[0], run.lifts[0].x + run.lifts[0].w / 2 - 4).speed)
        run.charged = 1
        val charged = land(tall, tall.x + tall.w / 2 - 4)
        assertTrue(charged.charged && charged.speed == c.launchCharged && run.charged == 0)
        // she rises through one from underneath
        tall.t = c.liftRise + 1; tall.h = tall.top - tall.sink; tall.prevH = tall.h
        run.place(tall.x, plane - tall.h + 60, 0.0, -500.0)
        assertTrue(run.stepN(30).none { it is GameEvent.LiftBounce } && run.player.y < plane - tall.h)

        // The recovery line follows her up them only as far as the level under the cloud, so the cloud catches a fall
        // from the highest one, and a safety balloon is not spent on it.
        assertTrue(middle.level == 117 && run.topLevel == 117)
        run.balloon = 1
        run.lifts.removeAll { it.level == 113 }
        drop(380.0, 560.0, 0.0)
        val fell = run.stepN(360)
        assertTrue(fell.any { it is GameEvent.Landed && it.bed == 113 } && fell.none { it is GameEvent.BalloonSaved })
        assertEquals(RunStatus.Playing to 1, run.status to run.balloon)
        // once she has landed on the trampoline above, the same fall ends the run
        run.balloon = 0; run.topLevel = 121
        drop(380.0, 560.0, 0.0)
        assertTrue(run.stepN(360).any { it is GameEvent.RunEnded })
    }

    private inline fun <reified E : GameEvent> until(run: Run, n: Int = 240): E? {
        repeat(n) { run.stepN(1).filterIsInstance<E>().firstOrNull()?.let { return it } }
        return null
    }

    @Test fun theSeesawThrowsTheRockAndTheRockComingDownThrowsHer() {
        val c = Config()
        val cloud = 287
        val plane = -cloud * c.gap
        val r = c.playerRadius
        fun fresh(cfg: Config = Config(startLevel = cloud)) = playing(cfg)
        val run = fresh()
        // where: the puzzle cloud of every second zone; the launcher puzzle keeps the others
        assertEquals(listOf(false, true, false, true, false), listOf(113, 287, 461, 635, 809).map { run.seesawCloud(it) })
        assertTrue(run.seesaws.size == 1 && run.lifts.none { it.level == cloud })
        assertTrue(fresh(Config(startLevel = cloud, seesaw = SeesawRules(seesaws = false))).let { it.seesaws.isEmpty() && it.lifts.count { l -> l.level == cloud } == 3 })
        val s = run.seesaws[0]
        // the same gap as the launcher puzzle's, by the height of the cloud; her half of the plank is under the trampoline above
        assertEquals(listOf(7, 8, 6), listOf(s.gap, fresh(Config(startLevel = 635)).seesaws[0].gap, fresh(Config(startLevel = cloud, boost = false)).seesaws[0].gap))
        val top = run.platforms.first { it.i == cloud + s.gap }
        assertTrue(!top.ghost && top.type == BedType.Normal && (top.base - s.x) * s.rockSide <= 0 && s.x - c.seesawHalf > 14 && s.x + c.seesawHalf < c.worldWidth - 14)
        for (i in cloud + 1 until cloud + s.gap) assertTrue(run.platforms.first { it.i == i }.ghost)
        // the rock's time in the air differs from seesaw to seesaw, within its bounds
        val air = 2 * c.launchNormal / c.gravity
        val flights = listOf(287, 635, 983).map { fresh(Config(startLevel = it)).seesaws[0].flight }
        assertTrue(flights.all { it >= air * c.seesawFlightMin && it <= air * c.seesawFlightMax } && flights.distinct().size == 3)
        // at rest: the rock's end is down with the rock on it, hers is up
        val rockX = s.x + s.rockSide * c.seesawRockAt * c.seesawHalf
        fun mine(d: Double) = s.x - s.rockSide * d
        assertTrue(s.a == 1.0 && !s.rockFly && s.rockH == run.seesawRockRest(1.0) && run.seesawHeight(s, mine(100.0)) > c.seesawPivot && run.seesawHeight(s, rockX) < c.seesawPivot)
        fun low(d: Double) = c.seesawPivot - c.seesawSwing * d / c.seesawHalf
        fun high(d: Double) = c.seesawPivot + c.seesawSwing * d / c.seesawHalf
        fun Run.over(x: Double, height: Double, vy: Double = 200.0) = place(x, plane - height - r, 0.0, vy)

        // Coming down on her raised end: it gives way. She rides it down, springs off at the bottom
        // (a smaller hop than a plain bounce, this far from the tip), and that throws the rock up.
        run.combo = 2; run.charged = 1; run.rescue = false
        run.over(mine(100.0), high(100.0) + 40)
        var rode = 0
        var bounce: GameEvent.SeesawBounce? = null
        for (k in 0 until 240) {
            val ev = run.step(StepInput(), h)
            if (s.ride == -1) { rode++; assertTrue(s.a < 1.0 && s.a > -1.0 && abs(run.seesawHeight(s, run.player.x) - (plane - run.player.y - r)) < 1e-6, "the plank stays under her feet") }
            bounce = ev.filterIsInstance<GameEvent.SeesawBounce>().firstOrNull()
            if (bounce != null) break
        }
        val b = bounce!!
        // (the breeze moves her a little on the way down, so the place is read from the event)
        assertTrue(rode >= 5 && b.rode && b.tossed && abs(b.along - 100) < 3 && abs(b.y - (plane - low(b.along))) < 1e-9 && s.a == -1.0 && s.ride == 0)
        fun hopOf(along: Double) = c.launchNormal * (c.seesawSoft + (1 - c.seesawSoft) * (max(c.seesawInner, along) - c.seesawInner) / (c.seesawHalf - c.seesawInner))
        val hop = hopOf(b.along)
        assertTrue(abs(b.speed - hop) < 1e-9 && hop < c.launchNormal * 0.9 && run.player.vy == -hop)
        // like the cloud's bounce it keeps her chain and her charge, gives the boost back, and counts as the cloud's level
        assertEquals(listOf<Any>(2, 1, true, cloud, cloud), listOf<Any>(run.combo, run.charged, run.rescue, run.topLevel, run.support))
        assertTrue(s.rockFly && s.rockH == run.seesawRockRest(-1.0) && s.rockV == c.gravity * s.flight / 2)
        // the plank is a springboard: a plain bounce at the tip, the smallest hop near the pivot
        fun hopAt(d: Double): Double { run.over(mine(d), low(d) + 30); return until<GameEvent.SeesawBounce>(run)!!.also { assertTrue(!it.rode && abs(it.speed - hopOf(it.along)) < 1e-9) }.speed }
        assertTrue(hopAt(144.0) > c.launchNormal * 0.97 && hopAt(60.0).let { it > c.launchNormal * 0.65 && it < c.launchNormal * 0.75 } && abs(hopAt(8.0) - c.launchNormal * c.seesawSoft) < 1e-9)
        assertEquals(c.launchNormal, hopOf(c.seesawHalf), 1e-9)
        // the rock comes down on its end, now the high one, [flight] seconds after it left
        run.over(mine(100.0), 600.0, 0.0)
        var steps = 0
        while (!s.rockRide && steps < 600) { run.over(mine(100.0), 600.0, 0.0); run.step(StepInput(), h); steps++ }
        assertTrue(s.rockRide && abs(run.time - s.tossedAt - s.flight) < 0.02, "down after ${run.time - s.tossedAt} of ${s.flight}")

        // The double bounce: her feet are on the plank as the rock starts its end down. The rising plank
        // meets them at once and throws her with everything: past the trampoline above.
        run.over(mine(100.0), low(100.0) + 2, 150.0)
        val thrown = until<GameEvent.SeesawThrown>(run, 30)!!
        val full = sqrt(2 * c.gravity * (s.gap + c.seesawOver) * c.gap)
        assertTrue(thrown.quality == 1.0 && abs(thrown.speed - full) < 1e-9 && run.player.vy == -full && s.quality == 1.0 && s.thrownAt == run.time)
        // (the plank coming up behind her does not throw her a second time)
        assertTrue(run.stepN(20).none { it is GameEvent.SeesawThrown } && run.player.vy < -full * 0.85)
        var apex = 0.0
        for (k in 0 until 600) { run.step(StepInput(), h); apex = max(apex, plane - run.player.y - r); if (run.player.vy > 0) break }
        assertTrue(apex > (s.gap + 1) * c.gap && s.a == 1.0 && !s.rockFly, "apex $apex")

        // Late: she is still well above her end when the rock comes down. The plank has swung most of
        // the way before it reaches her feet, and the throw is a weak one.
        fun rockDown(run: Run, hold: Double): Seesaw {
            val q = run.seesaws[0]
            run.over(mine(100.0), high(100.0) + 40)
            assertTrue(until<GameEvent.SeesawBounce>(run)!!.tossed)
            var n = 0
            while (!q.rockRide && n++ < 600) { run.over(mine(100.0), hold, 0.0); run.step(StepInput(), h) }
            return q
        }
        val late = fresh()
        val ls = rockDown(late, 600.0)
        late.over(mine(100.0), low(100.0) + 0.86 * (high(100.0) - low(100.0)), 0.0)
        val weak = until<GameEvent.SeesawThrown>(late, 30)!!
        assertTrue(weak.quality > c.seesawWeak && weak.quality < 0.5 && weak.speed < full * 0.75 && ls.quality == weak.quality, "late throw ${weak.quality}")

        // Missed: she is high in the air when it comes down. Her end comes up empty, and her next landing
        // rides it down and throws the rock again.
        val miss = fresh()
        val ms = rockDown(miss, 600.0)
        val after = miss.stepN(40, StepInput())
        assertTrue(after.none { it is GameEvent.SeesawThrown } && after.filterIsInstance<GameEvent.SeesawRock>().single().swung && ms.a == 1.0 && !ms.rockFly && ms.rockH == miss.seesawRockRest(1.0))
        miss.over(mine(100.0), high(100.0) + 40)
        assertTrue(until<GameEvent.SeesawBounce>(miss)!!.let { it.rode && it.tossed })

        // On the rock's end while the rock is in the air: riding it down sets the seesaw back. Nothing
        // is thrown, and the rock just lands on its end.
        val back = fresh()
        val bs = back.seesaws[0]
        back.over(mine(100.0), high(100.0) + 40)
        assertTrue(until<GameEvent.SeesawBounce>(back)!!.tossed)
        back.over(s.x + s.rockSide * 60.0, high(60.0) + 40)
        assertTrue(until<GameEvent.SeesawBounce>(back)!!.let { it.rode && !it.tossed } && bs.a == 1.0 && bs.rockFly)
        var landed: GameEvent.SeesawRock? = null
        for (k in 0 until 600) { back.over(mine(100.0), 600.0, 0.0); landed = back.step(StepInput(), h).filterIsInstance<GameEvent.SeesawRock>().firstOrNull(); if (landed != null) break }
        assertTrue(!landed!!.swung && !bs.rockFly && bs.a == 1.0 && back.status == RunStatus.Playing)

        // Under the rock as it comes down: the run ends, and a safety balloon does not save her.
        val under = fresh()
        under.over(mine(100.0), high(100.0) + 40)
        assertTrue(until<GameEvent.SeesawBounce>(under)!!.tossed)
        under.balloon = 2
        var end: List<GameEvent> = emptyList()
        for (k in 0 until 600) { under.over(rockX, high(c.seesawRockAt * c.seesawHalf) + 3, 0.0); end = under.step(StepInput(), h); if (under.status != RunStatus.Playing) break }
        assertTrue(under.status == RunStatus.Over && under.balloon == 2 && end.any { it is GameEvent.SeesawCrushed } && end.last() is GameEvent.RunEnded)

        // The test pilot clears it on every world, with the boost and without, at seven and at eight levels.
        for (boost in listOf(true, false)) for (world in 0..5) for (start in listOf(287, 635)) {
            val climb = playing(Config(startLevel = start, startWorld = world, boost = boost))
            val gap = climb.seesaws[0].gap
            var n = 0
            while (climb.status == RunStatus.Playing && climb.topLevel < start + gap && n < 120 * 40) climb.step(autopilot(climb, n++), h)
            assertTrue(climb.topLevel >= start + gap, "boost $boost, world $world from $start: at ${climb.topLevel} after $n steps")
        }
    }

    @Test fun aSunkenRiserRestsAndCanBeThrownAgainAndThePilotClimbsWithoutTheBoost() {
        val c = Config()
        val run = playing(Config(startLevel = 113))
        val plane = -113 * c.gap
        val low = run.lifts[0]
        low.t = c.liftRise + (low.top - c.liftRest) / low.sink - 0.05 // about to settle
        run.stepN(12)
        assertTrue(low.t < 0 && low.h == c.liftRest)
        run.place(low.padX, plane - 120, 0.0, 200.0)
        assertTrue(run.stepN(120).any { it is GameEvent.LiftPad && it.launched && it.k == 0 })
        // resting on the cloud it is still a trampoline
        val rest = playing(Config(startLevel = 113))
        rest.place(rest.lifts[1].x, plane - 150, 0.0, 200.0)
        val on = rest.stepN(120).filterIsInstance<GameEvent.LiftBounce>().first()
        assertTrue(on.perfect && on.level == 113 && rest.lifts[1].t < 0)
        // The test pilot throws all three up a few seconds apart and climbs to the trampoline above, using the boost:
        // the seven levels of the low puzzles, and the eight of the high ones (here brought down to the same clouds).
        // (Not on Jupiter: the pilot cannot hold a line onto a launcher in that wind.)
        for (early in listOf(c.lift.liftEarlyMeters, 0.0)) for (world in listOf(0, 1, 2, 4)) for (start in listOf(113, 461)) {
            val climb = playing(Config(startLevel = start, startWorld = world, lift = LiftRules(liftEarlyMeters = early)))
            val gap = climb.liftGapOf(start)
            assertEquals(if (early > 0) 7 else 8, gap)
            var n = 0
            while (climb.status == RunStatus.Playing && climb.topLevel < start + gap && n < 120 * 60) climb.step(autopilot(climb, n++), h)
            assertTrue(climb.topLevel >= start + gap, "$gap levels, world $world from $start: at ${climb.topLevel} after $n steps")
        }
        // In the no-boost mode the trampoline above is nearer (the sixth level, at every height) and the three
        // rise less and sink slower; the trampolines themselves are where they are in the other mode.
        val bare = playing(Config(startLevel = 113, boost = false))
        val with7 = playing(Config(startLevel = 113))
        fun ghosts(r: Run) = r.platforms.filter { it.i in 114..121 && it.ghost }.map { it.i }
        assertEquals(listOf((114..118).toList(), (114..119).toList()), listOf(ghosts(bare), ghosts(with7)))
        assertEquals(listOf(c.lift.liftSinkNoBoost, c.lift.liftSink), listOf(bare.lifts[0].sink, with7.lifts[0].sink))
        assertTrue(c.lift.liftSinkNoBoost < c.lift.liftSink)
        assertEquals(with7.platforms.map { it.base }, bare.platforms.map { it.base })
        assertTrue(bare.platforms.first { it.i == 119 }.type == BedType.Normal && bare.liftTop(119) && !bare.liftTop(120))
        assertEquals(listOf(c.lift.liftHeightNoBoost * c.gap, c.lift.liftHeightEarly * c.gap), listOf(bare.lifts[0].top, with7.lifts[0].top))
        assertEquals(listOf(6, 6, 6, 6), listOf(113, 287, 461, 635).map { bare.liftGapOf(it) })
        assertTrue(c.liftPadHeight + c.launchNormal * c.launchNormal / (2 * c.gravity) < (bare.liftGapOf(113) - 1) * c.gap)
        // and there the pilot climbs it without the boost (again not on Jupiter; in a run's first zone: in the second,
        // where the breeze is stronger, it does not get up Earth's inside the time)
        for (world in listOf(0, 1, 2, 4)) for (start in listOf(113)) {
            val climb = playing(Config(startLevel = start, startWorld = world, boost = false))
            var n = 0
            while (climb.status == RunStatus.Playing && climb.topLevel < start + 6 && n < 120 * 75) climb.step(autopilot(climb, n++), h)
            assertTrue(climb.topLevel >= start + 6, "no boost, world $world from $start: at ${climb.topLevel} after $n steps")
        }
    }

    @Test fun balloonsBounceHerUpAndAwayAndCountAsProgress() {
        val run = playing()
        for (i in run.cfg.initialBeds until 70) run.generateBed(i)
        val b = run.balloons.first { it.level == 48 }
        run.topLevel = 47
        run.rescue = false
        run.place(b.x, b.y - 80, 0.0, 300.0)
        val ev = run.stepN(30)
        assertEquals(48, ev.filterIsInstance<GameEvent.Bumped>().single().level)
        assertTrue(run.player.vy < -300, "bounced up at ${run.player.vy}")
        assertEquals(48, run.topLevel, "a balloon counts as progress: the recovery line follows her up the field")
        assertTrue(run.rescue, "a balloon recharges the boost")
        assertTrue(ev.any { it is GameEvent.Star }, "and the star above it is hers")
        // it pops: she comes back down through where it was
        assertTrue(b.popped)
        run.place(b.x, b.y - 80, 0.0, 300.0)
        assertTrue(run.stepN(30).none { it is GameEvent.Bumped }, "a popped balloon gives no second bounce")
        // coming in from the side sends her away from the balloon, still upward
        val side = playing()
        for (i in side.cfg.initialBeds until 70) side.generateBed(i)
        val s = side.balloons.filter { it.level == 50 }.maxBy { it.x }
        side.place(s.x + 70, s.y - 4, -300.0, 20.0)
        side.stepN(20)
        assertTrue(side.player.vx > 100 && side.player.vy < -200, "left at ${side.player.vx}, ${side.player.vy}")
        // and from underneath she passes through
        val under = playing()
        for (i in under.cfg.initialBeds until 70) under.generateBed(i)
        val u = under.balloons.first { it.level == 50 }
        under.place(u.x, u.y + 70, 0.0, -400.0)
        assertTrue(under.stepN(20).none { it is GameEvent.Bumped }, "passes through from underneath")
    }

    @Test fun aLongFallInABalloonFieldEndsTheRun() {
        val run = playing()
        for (i in run.cfg.initialBeds until 85) run.generateBed(i)
        run.topLevel = 47
        val b = run.balloons.first { it.level == 60 }
        run.place(b.x, b.y - 80, 0.0, 300.0)
        run.stepN(30)
        assertEquals(60, run.topLevel)
        // nothing left to catch her: five levels below that balloon the run is over
        run.balloons.clear()
        val ev = run.stepN(120 * 8)
        assertEquals(RunStatus.Over, run.status)
        assertEquals(60, ev.filterIsInstance<GameEvent.RunEnded>().single().topLevel)
        assertTrue(run.player.y > -55 * 115.0, "ended five levels below the balloon, at ${run.player.y}")
    }

    @Test fun aHoopFlingsHerUpAndTowardTheNextOne() {
        val run = playing(hoopsFirst)
        for (i in run.cfg.initialBeds until 120) run.generateBed(i)
        val first = run.hoops[0]
        val next = run.hoops[1]
        run.topLevel = 95
        run.rescue = false
        run.place(first.x, first.y + 90, 0.0, -500.0) // rising into the first hoop from below
        val ev = run.stepN(40)
        assertEquals(first.level, ev.filterIsInstance<GameEvent.Hooped>().single().level, "one pass is one fling")
        assertTrue(run.player.vy < -300, "flung up at ${run.player.vy}")
        assertTrue(run.player.vx * (next.x - first.x) >= 0, "and toward the next hoop: vx ${run.player.vx}, next is ${next.x - first.x} away")
        assertEquals(first.level, run.topLevel, "a hoop counts as progress")
        assertTrue(run.rescue, "a hoop recharges the boost")
        assertTrue(ev.any { it is GameEvent.Star }, "and the star in its middle is hers")
        // falling back down into it later, it catches her
        val fall = playing(hoopsFirst)
        for (i in fall.cfg.initialBeds until 120) fall.generateBed(i)
        fall.topLevel = 95
        val hp = fall.hoops[0]
        fall.place(hp.x + 30, hp.y - 120, 0.0, 250.0)
        assertTrue(fall.stepN(60).any { it is GameEvent.Hooped })
        assertTrue(fall.player.vy < 0, "falling turned into rising: ${fall.player.vy}")
        // and passing wide of it does nothing
        val wide = playing(hoopsFirst)
        for (i in wide.cfg.initialBeds until 120) wide.generateBed(i)
        wide.topLevel = 95
        val w = wide.hoops[0]
        wide.place(if (w.x < 380) w.x + 120 else w.x - 120, w.y + 60, 0.0, -500.0)
        assertTrue(wide.stepN(30).none { it is GameEvent.Hooped })
    }

    @Test fun theTestPilotFliesAHoopRun() {
        for (world in 0..3) {
            val run = playing(Config(startWorld = world, startLevel = 92))
            var n = 0
            while (run.topLevel < 114 && run.status == RunStatus.Playing && n < 120 * 120) { run.step(autopilot(run, n), h); n++ }
            assertEquals(RunStatus.Playing, run.status, "world $world")
            assertTrue(run.topLevel >= 114, "world $world reached level ${run.topLevel} in ${n / 120} s")
        }
    }
}
