package app.skybounce.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Missions, rank, the shop, the daily sky, high scores and saving. */
class ProgressTest {
    private fun landed(perfect: Boolean = false, combo: Int = 0, newHigh: Boolean = true, type: BedType = BedType.Normal, stars: Int = 0) =
        GameEvent.Landed(1, type, 0.0, 0.0, 0.0, perfect, combo, false, 0.0, 0.0, newHigh, stars)

    private fun started(profile: Profile, daily: Boolean = false, day: Long = 100, world: Int = 0): Pair<Progression, Run> {
        val prog = Progression(profile)
        val cfg = prog.configFor(Config(), world, daily, day, 0)
        val run = Run(cfg)
        assertTrue(prog.begin(cfg, daily, day, 0))
        run.start()
        return prog to run
    }

    @Test fun theWholeGameRunsAtOnePace() {
        val progression = Progression(Profile())
        for (world in Worlds.all.indices) for (daily in listOf(false, true)) for (noBoost in listOf(false, true))
            assertEquals(PACE, progression.configFor(Config(), world, daily, 20_000L, 0, noBoost).tempo, "world $world, daily $daily, no boost $noBoost")
        assertEquals(PACE, Tutorial.config().tempo, "the lesson")
        assertEquals(PACE, Dash.config().tempo, "the Dash")
    }

    @Test fun missionListCyclesThroughEveryKindAndAsksForMore() {
        val kinds = MissionKind.entries.size
        assertEquals(MissionKind.entries, (0 until kinds).map { Missions.at(it).kind })
        assertEquals("Reach 150 m in one run", Missions.at(0).title)
        assertEquals("Reach 300 m in one run", Missions.at(kinds).title)
        assertEquals("Climb 2,000 m in total", Missions.at(kinds - 1).title)
        assertEquals("Get saved by a balloon once", Missions.at(MissionKind.BalloonSaves.ordinal).title)
        for (i in 0 until kinds * 14) {
            val a = Missions.at(i); val b = Missions.at(i + kinds)
            assertTrue(b.target >= a.target && a.target > 0, "mission $i: ${a.target} -> ${b.target}")
            assertTrue(b.reward >= a.reward)
        }
        assertEquals(4, Missions.at(MissionKind.Recover.ordinal + kinds * 9).target) // never deeper than four levels
    }

    @Test fun finishingThreeMissionsRaisesTheRankAndDealsNewOnes() {
        val p = Profile()
        val (prog, run) = started(p)
        val done = ArrayList<Mission>()
        prog.onEvents(listOf(landed(perfect = true, combo = 1), landed(perfect = true, combo = 2)), run, done)
        assertEquals(listOf(MissionKind.PerfectChain), done.map { it.kind })
        assertEquals(40, p.stars) // a mission's reward is banked at once
        run.starCount = 30
        run.peak = 160.0
        prog.poll(run, done)
        assertEquals(3, done.size)
        assertEquals(1, p.rank - 1) // three missions = one rank
        val summary = assertNotNull(prog.end(run))
        assertEquals(listOf(1, 2), listOf(summary.rankBefore, summary.rankAfter))
        assertEquals(33, summary.starsBanked) // 30 stars at the new rank's rate (rank 2 = x1.1)
        assertEquals(listOf(3, 4, 5), p.slotIndex.toList())
        assertEquals(listOf(0, 0, 0), p.slotProgress.toList())
        assertEquals(6, p.nextMission)
        assertNull(prog.end(run), "a run is banked once")
    }

    @Test fun rankMultipliesTheStarsARunPays() {
        val p = Profile()
        p.missionsDone = 12 // rank 5
        assertEquals(5, p.rank)
        assertEquals(1.4, p.multiplier, 1e-9)
        val (prog, run) = started(p)
        run.starCount = 50
        assertEquals(70, prog.end(run)!!.starsBanked)
        p.missionsDone = 3000
        assertEquals(3.0, p.multiplier, 1e-9)
    }

    @Test fun perRunMissionsStartOverButTotalsCarryOn() {
        val p = Profile()
        p.slotIndex[0] = MissionKind.NoBoost.ordinal   // 8 landings in a row without boosting
        p.slotIndex[1] = MissionKind.Dashes.ordinal    // 2 dashes, in total
        p.slotIndex[2] = MissionKind.Recover.ordinal   // recover from a 2-level fall
        val (prog, run) = started(p)
        prog.onEvents(List(5) { landed() } + GameEvent.Rescue(0.0, 0.0) + List(3) { landed() } + GameEvent.Dash(1, 0.0, 0.0), run)
        assertEquals(5, p.slotProgress[0], "the streak restarted after the boost; the best streak is kept")
        assertEquals(1, p.slotProgress[1])
        prog.end(run)

        val (next, run2) = started(p)
        assertEquals(0, p.slotProgress[0])
        assertEquals(1, p.slotProgress[1])
        // fall two levels below the best landing, then land again
        run2.topLevel = 4
        run2.player.y = -4 * 115.0 + 2 * 115.0 + 20
        next.poll(run2)
        val done = ArrayList<Mission>()
        next.onEvents(listOf(landed(newHigh = false), GameEvent.Dash(-1, 0.0, 0.0)), run2, done)
        assertEquals(setOf(MissionKind.Recover, MissionKind.Dashes), done.map { it.kind }.toSet())
    }

    @Test fun balloonBouncesCountForTheBalloonMission() {
        val p = Profile()
        p.slotIndex[0] = MissionKind.BalloonBounces.ordinal
        val (prog, run) = started(p)
        prog.onEvents(listOf(GameEvent.Star(0.0, 0.0, 1, 1)), run)
        assertEquals(0, p.slotProgress[0])
        prog.onEvents(listOf(GameEvent.Bumped(0.0, 0.0, 56), GameEvent.Bumped(0.0, 0.0, 57)), run)
        assertEquals(2, p.slotProgress[0])
        assertEquals("Bounce off 10 hot air balloons", Missions.at(MissionKind.BalloonBounces.ordinal).title)
    }

    @Test fun shopSpendsStarsAndChangesTheRules() {
        val p = Profile()
        assertFalse(p.buyUpgrade(Upgrade.Dash))
        p.stars = 2000
        assertTrue(p.buyUpgrade(Upgrade.Dash)); assertTrue(p.buyUpgrade(Upgrade.Dash)); assertFalse(p.buyUpgrade(Upgrade.Dash)) // two levels only
        assertTrue(p.buyUpgrade(Upgrade.Magnet)); assertTrue(p.buyUpgrade(Upgrade.Springs)); assertTrue(p.buyUpgrade(Upgrade.Balloon))
        assertEquals(2000 - 300 - 700 - 200 - 300 - 250, p.stars)
        val cfg = Progression(p).configFor(Config(), 0, false, 0, 0)
        assertEquals(listOf(5, 4, 7), listOf(cfg.dashCap, cfg.springChargesPerPickup, cfg.springChargeCap))
        assertEquals(46.0, cfg.starRadius)
        assertEquals(-1060.0, cfg.balloonVy)

        assertTrue(p.chooseScarf(1)); assertEquals(1, p.scarf)
        val left = p.stars
        assertTrue(p.chooseScarf(0)); assertTrue(p.chooseScarf(1)) // already owned: free to switch
        assertEquals(left, p.stars)
    }

    @Test fun arrivingAtAWorldUnlocksItAndKeepsakesFillTheJournal() {
        val p = Profile()
        val (prog, run) = started(p)
        prog.onEvents(listOf(GameEvent.Zone("AURORA VEIL", 696, 4, 1, true, 100), GameEvent.Keepsake(4, 0.0, 0.0)), run)
        assertTrue(p.worldUnlocked(1)); assertFalse(p.worldUnlocked(2))
        assertEquals(1, p.keepsakeCount)
        assertEquals(1 shl 4, Progression(p).configFor(Config(), 0, false, 0, 0).keepsakesOwned)
    }

    @Test fun headStartCostsStarsAndOnlyReachesWhereYouHaveBeen() {
        val p = Profile()
        val prog = Progression(p)
        assertEquals(0, prog.configFor(Config(), 0, false, 0, 3).startLevel) // never been anywhere
        p.furthest[0] = 2
        val cfg = prog.configFor(Config(), 0, false, 0, 3)
        assertEquals(348, cfg.startLevel) // clamped to zone 2, which starts at level 348 (4,000 m)
        assertFalse(prog.begin(cfg, false, 0, 2), "200 stars needed")
        p.stars = 250
        assertTrue(prog.begin(cfg, false, 0, 2))
        assertEquals(50, p.stars)
        assertEquals(0, prog.configFor(Config(), 0, true, 5, 2).startLevel, "no head start in the daily sky")
    }

    @Test fun dailySkySharesASeedKeepsItsOwnBestAndBuildsAStreak() {
        assertEquals(Daily.seed(20772), Daily.seed(20772))
        assertTrue(Daily.seed(20772) != Daily.seed(20773))
        // Earth every other day, each other world once in ten days; and no day changed its world when Space came (day 20817, 30 December 2026)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), (20816L..20825L).filter { it % 2 == 1L }.map { Daily.world(it) }.plus(0).sorted())
        assertTrue((20816L..20826L step 2).all { Daily.world(it) == 0 })
        assertEquals(listOf(2, 3, 4, 5, 1), (20817L..20825L step 2).map { Daily.world(it) }, "the Moon, Mars, Jupiter and Europa as before, then Space")
        assertEquals("15 Nov 2026", Daily.label(20772))
        assertEquals("29 Feb 2024", Daily.label(19782))
        assertEquals("1 Jan 1970", Daily.label(0))
        assertEquals(20772, Daily.dayOf(20772L * 86400 + 86399))

        val p = Profile()
        fun play(day: Long, score: Int): RunSummary {
            val (prog, run) = started(p, daily = true, day = day)
            assertEquals(Daily.seed(day), run.cfg.seed)
            run.peak = score.toDouble()
            return prog.end(run)!!
        }
        val first = play(20772, 120)
        assertEquals(listOf(1, 10), listOf(first.streak, first.streakBonus))
        assertEquals(0, play(20772, 90).streakBonus) // once a day
        assertEquals(120, p.dailyBest)
        assertEquals(listOf(2, 20), play(20773, 50).let { listOf(it.streak, it.streakBonus) })
        assertEquals(50, p.dailyBest)             // a new day starts a new best
        assertEquals(0, p.best[0])                // and never touches the world's best
        assertEquals(1, play(20775, 10).streak)   // a missed day starts over
        assertEquals(2, p.bestStreak)
    }

    @Test fun bestsAreKeptPerWorldAndTheTopTenIsSorted() {
        val p = Profile()
        p.worlds = 0b1111
        for ((world, score) in listOf(0 to 300, 1 to 800, 0 to 200, 0 to 450)) {
            val (prog, run) = started(p, world = world)
            run.peak = score.toDouble()
            val s = prog.end(run)!!
            assertEquals(score == 300 || score == 800 || score == 450, s.newBest)
        }
        assertEquals(listOf(450, 800, 0, 0, 0, 0), p.best.toList())
        assertEquals(listOf(800, 450, 300, 200), p.scores.map { it.score })
        repeat(20) { p.addScore(ScoreEntry(1000 + it, 0, 0, false)) }
        assertEquals(10, p.scores.size)
        assertEquals(1019, p.scores.first().score)
        assertEquals(4, p.runs)
        assertEquals(1750, p.totalClimb)
    }

    @Test fun profileSurvivesSavingAndBadData() {
        val p = Profile()
        p.stars = 1234; p.best[2] = 77; p.furthest[1] = 3; p.missionsDone = 7; p.nextMission = 12
        p.slotIndex[1] = 9; p.slotProgress[1] = 4; p.slotDone[2] = true
        p.upgrades[Upgrade.Magnet.ordinal] = 2; p.scarves = 0b101; p.scarf = 2; p.jackets = 0b11; p.jacket = 1
        p.keepsakes = 0b1001; p.worlds = 0b11; p.world = 1; p.dailyDay = 20772; p.dailyBest = 55; p.streak = 3; p.bestStreak = 4; p.streakDay = 20772
        p.addScore(ScoreEntry(900, 1, 20772, true)); p.addScore(ScoreEntry(40, 0, 20770, false))
        // a mini-game's best time: the first one, then only a quicker one, kept apart for the no-boost mode
        assertEquals(listOf(true, false, true, true, false, false), listOf(p.miniTime(0, 2142, false), p.miniTime(0, 2500, false), p.miniTime(0, 1980, false), p.miniTime(0, 3100, true), p.miniTime(0, 0, false), p.miniTime(99, 500, false)))
        // and the highest level: only a higher one counts
        assertEquals(listOf(true, false, false, true, false), listOf(p.miniBeaten(4, 6), p.miniBeaten(4, 6), p.miniBeaten(4, 2), p.miniBeaten(4, 9), p.miniBeaten(99, 5)))
        val q = Profile.decode(p.encode())
        assertEquals(p.encode(), q.encode())
        assertEquals(listOf(0, 0, 0, 0, 9), q.miniLevel.take(5))
        // a save from before the levels: a mini-game that was beaten then counts as beaten at the level it was at
        assertEquals(listOf(7, 0, 1, 0, 1), Profile.decode("miniBest=1980,0,4100,900,3200,0,0,0").miniLevel.take(5))
        assertEquals(listOf(1980, 3100, 0), listOf(q.miniBest[0], q.miniBestNoBoost[0], q.miniBest[1]))
        assertEquals(0, Profile.decode("miniBest=-5,x").miniBest[0])
        // the aim dots are a setting that is off until it is turned on, and is kept
        assertTrue(!Profile().aim && !Profile.decode("stars=5").aim && Profile().also { it.aim = true }.let { Profile.decode(it.encode()).aim })
        // so is steering by tilt
        assertTrue(!Profile().tilt && !Profile.decode("stars=5").tilt && Profile().also { it.tilt = true }.let { Profile.decode(it.encode()).let { q -> q.tilt && !q.aim } })
        // less motion goes by the device until it is chosen, either way, and the choice is kept
        assertEquals(listOf(-1, -1, -1), listOf(Profile(), Profile.decode("stars=5"), Profile.decode("lessMotion=7")).map { it.lessMotion })
        for (chosen in 0..1) assertEquals(chosen, Profile.decode(Profile().also { it.lessMotion = chosen }.encode()).lessMotion)
        assertEquals(listOf(1234, 77, 3, 3, 2, 1, 55), listOf(q.stars, q.best[2], q.furthest[1], q.rank, q.scarf, q.jacket, q.dailyBest))
        assertTrue(q.scores[0].daily && q.scores[0].score == 900)

        for (bad in listOf(null, "", "nonsense", "stars=abc\nscarf=99\nworld=3\nupgrades=9,9,9,9\nscores=x:y,1:2", "=\n==\nbest=1,2,3,4,5,6")) {
            val r = Profile.decode(bad)
            assertTrue(r.stars >= 0 && r.scarf == 0 && r.world == 0)
            assertTrue(Upgrade.entries.all { r.upgrade(it) <= it.costs.size })
        }
    }

    @Test fun aSaveFromBeforeMarsKeepsEverythingInItsPlace() {
        // version 1 had four worlds: Earth, the Moon, Jupiter (index 2), Europa (index 3), and 16 zones
        // (and none of them had Space, which is index 1 now)
        val old = "v=1\nstars=900\nbest=5000,1200,640,90\nbestNoBoost=400,0,33,7\nfurthest=6,2,1,0\n" +
            "worlds=${0b1101}\nworld=3\nkeepsakes=${(1 shl 2) or (1 shl 9) or (1 shl 10) or (1 shl 15)}\n" +
            "scores=640:2:20770:0:0,90:3:20771:1:1,1200:1:20772:0:0"
        val p = Profile.decode(old)
        assertEquals(listOf(5000, 0, 1200, 0, 640, 90), p.best.toList())
        assertEquals(listOf(400, 0, 0, 0, 33, 7), p.bestNoBoost.toList())
        assertEquals(listOf(6, 0, 2, 0, 1, 0), p.furthest.toList())
        assertEquals(listOf(true, true, false, false, true, true), (0 until Profile.WORLDS).map { p.worldUnlocked(it) }) // the Moon and Mars are locked, Space is open to anyone who has been beyond it
        assertEquals(5, p.world) // she was on Europa and still is
        assertEquals(listOf(2, 10, 14, 19), (0 until 31).filter { p.owns(p.keepsakes, it) }) // the Moon's last zone is one further on, Jupiter's and Europa's four
        assertEquals(listOf(2 to 1200, 4 to 640, 5 to 90), p.scores.map { it.world to it.score })
        // saved again it is version 3, and reading that back moves nothing a second time
        assertTrue(p.encode().startsWith("v=3\n"))
        assertEquals(p.encode(), Profile.decode(p.encode()).encode())
    }

    @Test fun aSaveFromBeforeSpaceKeepsEverythingInItsPlace() {
        // version 2 had five worlds and 19 zones: Earth's seven, then three each for the Moon, Mars, Jupiter and Europa
        fun old(vararg lines: String) = Profile.decode((listOf("v=2") + lines).joinToString("\n"))
        val p = old("best=9100,1200,70,640,90", "furthest=4,2,0,1,0", "worlds=${0b11011}", "world=1", "totalClimb=40000",
            "keepsakes=${(1 shl 0) or (1 shl 4) or (1 shl 5) or (1 shl 6) or (1 shl 7) or (1 shl 18)}", "scores=9100:0:20770:0:0,1200:1:20772:0:0")
        assertEquals(listOf(9100, 0, 1200, 70, 640, 90), p.best.toList())
        assertEquals(listOf(4, 0, 2, 0, 1, 0), p.furthest.toList())
        assertEquals(listOf(true, true, true, false, true, true), (0 until Profile.WORLDS).map { p.worldUnlocked(it) })
        assertEquals(2, p.world, "she was on the Moon and still is")
        assertEquals(listOf(0, 4, 6, 7, 8, 19), (0 until 31).filter { p.owns(p.keepsakes, it) }, "Aurora Veil's stays, Moonward's and the ones after it are one further on, and Low Orbit's is still to be found")
        assertEquals(listOf(0 to 9100, 2 to 1200), p.scores.map { it.world to it.score })
        assertEquals(p.encode(), Profile.decode(p.encode()).encode(), "nothing moves a second time")
        // Space is open to whoever has been up there in a run of any kind
        assertFalse(old("best=7999", "furthest=3", "totalClimb=7999").worldUnlocked(1))
        assertTrue(old("best=8000", "furthest=3").worldUnlocked(1))
        assertTrue(old("best=200", "furthest=4").worldUnlocked(1), "(in the daily sky)")
        assertEquals(1, old("best=900", "totalClimb=8100").worlds)
    }

    @Test fun aRunIsMeasuredAgainstTheBestThereWasBeforeIt() {
        val p = Profile()
        fun play(score: Int, daily: Boolean = false, day: Long = 100, noBoost: Boolean = false, stars: Int = 0): RunSummary {
            val prog = Progression(p)
            val cfg = prog.configFor(Config(), 0, daily, day, 0, noBoost)
            assertTrue(prog.begin(cfg, daily, day, 0))
            val run = Run(cfg).also { it.start() }
            run.peak = score.toDouble(); run.starCount = stars
            return prog.end(run)!!
        }
        fun RunSummary.told() = listOf(bestBefore, short, if (close) 1 else 0, if (newBest) 1 else 0)
        assertEquals(listOf(0, 0, 0, 1), play(1000).told(), "a first run has nothing to be measured against")
        assertEquals(listOf(1000, 101, 0, 0), play(899).told(), "more than a tenth short")
        assertEquals(listOf(1000, 100, 1, 0), play(900).told(), "a tenth short is close")
        assertEquals(listOf(1000, 0, 0, 0), play(1000).told(), "level is neither short nor a new best")
        assertEquals(listOf(1000, 0, 0, 1), play(1200).told(), "past it: the old best is still told")
        // the day's sky and the no-boost mode have bests of their own
        assertEquals(listOf(0, 0, 0, 1), play(300, daily = true).told())
        assertEquals(listOf(300, 10, 1, 0), play(290, daily = true).told())
        assertEquals(listOf(0, 0, 0, 1), play(300, daily = true, day = 101).told(), "a new day begins from nothing")
        assertEquals(listOf(0, 0, 0, 1), play(500, noBoost = true).told())
        assertEquals(listOf(500, 20, 1, 0), play(480, noBoost = true).told())
        // every star there is, and what the finished missions put in on the way
        val before = p.stars
        val paid = play(100, stars = 12)
        assertEquals(p.stars, paid.starsNow); assertEquals(before + paid.starsBanked, paid.starsNow)
        val q = Profile(); val (prog, run) = started(q)
        prog.onEvents(listOf(landed(perfect = true, combo = 1), landed(perfect = true, combo = 2)), run); run.starCount = 5
        val s = assertNotNull(prog.end(run))
        assertEquals(listOf(40, 45), listOf(s.missionStars, s.starsNow))
    }

    @Test fun aWorldOpensOnlyWhenARunReachesIt() {
        val p = Profile()
        fun climb(score: Int, world: Int = 0, daily: Boolean = false, day: Long = 100, skip: Int = 0): RunSummary {
            p.furthest[world] = maxOf(p.furthest[world], skip); p.stars += 1000
            val prog = Progression(p); val cfg = prog.configFor(Config(), world, daily, day, skip)
            assertTrue(prog.begin(cfg, daily, day, skip)); val run = Run(cfg); run.start(); run.peak = score.toDouble()
            return prog.end(run)!!
        }
        fun open() = (0 until Profile.WORLDS).filter { p.worldUnlocked(it) }
        // each world begins where the one before it ends: 2,000 m for each of its zones
        assertEquals(listOf(8000, 8000, 6000, 6000, 6000, 6000), (0 until Profile.WORLDS).map { Profile.lengthOf(it) })
        for (w in 0 until Profile.WORLDS) assertEquals(Worlds.all[w].zones.size * Config().zoneLengthMeters, Profile.lengthOf(w).toDouble())
        assertEquals(listOf(0, 8000, 16000, 22000, 28000, 34000), (0 until Profile.WORLDS).map { Profile.wayTo(it, 0) })
        // runs do not add up, and stars do not open anything
        repeat(4) { assertEquals(1, climb(7999).nextWorld) }
        p.stars = 1_000_000; assertFalse(p.chooseWorld(1)); assertEquals(1_000_000, p.stars)
        assertEquals(listOf(0), open()); assertEquals(7999, p.nearest(1)); assertEquals(0, p.nearest(2))
        // reaching it does, in the air too, and once
        val opens = climb(8000)
        assertEquals(listOf(1), opens.opened); assertEquals(2, opens.nextWorld); assertEquals(listOf(0, 1), open())
        assertTrue(p.chooseWorld(1)); assertTrue(climb(8200).opened.isEmpty(), "only the first time")
        // a run from Earth that goes on through Space is on its way to the Moon, and so is one that starts in Space
        climb(12500); assertEquals(4500, p.nearest(2)); climb(6100, world = 1); assertEquals(6100, p.nearest(2)); assertFalse(p.worldUnlocked(2))
        assertEquals(listOf(2), climb(16000).opened)
        assertEquals(listOf(3), climb(6000, world = 2).opened, "the Moon has three zones")
        // the day's sky and a run with a head start count like any other
        assertEquals(listOf(4), climb(6001, world = 3, skip = 2).opened)
        val q = Profile(); val prog = Progression(q); val cfg = prog.configFor(Config(), 0, true, 20818, 0) // (Earth's day)
        assertTrue(prog.begin(cfg, true, 20818, 0)); val run = Run(cfg); run.start(); run.peak = 16100.0
        assertEquals(listOf(1, 2), prog.end(run)!!.opened)
        // what is open stays open, and all of it is saved
        assertEquals(p.encode(), Profile.decode(p.encode()).encode()); assertEquals(listOf(0, 1, 2, 3, 4), open())
        // a world opened under an older rule (metres that added up, or stars) stays open too
        val kept = Profile.decode("v=3\nbest=900\nclimbed=8100,0\nworlds=${0b1011}")
        assertEquals(listOf(true, true, false, true), (0 until 4).map { kept.worldUnlocked(it) })
    }

    @Test fun theTutorialIsForNewPlayersOnly() {
        assertFalse(Profile().tutorial, "a new player has not seen it")
        assertFalse(Profile.decode("stars=5").tutorial)
        // someone who was already playing before the tutorial existed is not sent back to it
        assertTrue(Profile.decode("runs=12").tutorial)
        assertTrue(Profile.decode("best=640,0,0,0").tutorial)
        val p = Profile()
        p.tutorial = true
        assertTrue(Profile.decode(p.encode()).tutorial)
        // a saved "not yet" is kept, whatever else the profile holds
        assertFalse(Profile.decode("runs=12\ntutorial=0").tutorial)
    }

    @Test fun noBoostRunsKeepTheirOwnBestAndAreMarkedOnTheScoreBoard() {
        val p = Profile()
        fun play(score: Int, noBoost: Boolean): RunSummary {
            val prog = Progression(p)
            val cfg = prog.configFor(Config(), 0, false, 100, 0, noBoost)
            assertEquals(!noBoost, cfg.boost)
            assertTrue(prog.begin(cfg, false, 100, 0))
            val run = Run(cfg).also { it.start() }
            run.peak = score.toDouble()
            return prog.end(run)!!
        }
        assertTrue(play(500, noBoost = false).newBest)
        // a first no-boost run is a new no-boost best even though it is below the ordinary best
        val hard = play(200, noBoost = true)
        assertTrue(hard.newBest && hard.noBoost)
        assertEquals(listOf(500, 200), listOf(p.best[0], p.bestNoBoost[0]))
        assertFalse(play(150, noBoost = true).newBest)
        // the ribbon to beat is the mode's own best
        assertEquals(200, Progression(p).configFor(Config(), 0, false, 100, 0, noBoost = true).bestToBeat)
        assertEquals(500, Progression(p).configFor(Config(), 0, false, 100, 0).bestToBeat)
        // a no-boost run that passes the ordinary best raises both
        assertTrue(play(700, noBoost = true).newBest)
        assertEquals(listOf(700, 700), listOf(p.best[0], p.bestNoBoost[0]))
        // an ordinary run never touches the no-boost best
        play(900, noBoost = false)
        assertEquals(listOf(900, 700), listOf(p.best[0], p.bestNoBoost[0]))
        assertEquals(listOf(900 to false, 700 to true, 500 to false, 200 to true, 150 to true), p.scores.map { it.score to it.noBoost })

        // saved and read back, with the setting; scores saved before the mode existed still load
        p.noBoost = true
        val q = Profile.decode(p.encode())
        assertTrue(q.noBoost)
        assertEquals(700, q.bestNoBoost[0])
        assertEquals(p.scores.map { it.score to it.noBoost }, q.scores.map { it.score to it.noBoost })
        val old = Profile.decode("runs=3\nscores=640:1:20772:0,300:0:20770:1")
        assertEquals(listOf(640 to false, 300 to false), old.scores.map { it.score to it.noBoost })
        assertFalse(old.noBoost)
        assertEquals(0, old.bestNoBoost[1])
    }
}
