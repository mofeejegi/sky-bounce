package app.skybounce

import app.skybounce.core.Dash
import app.skybounce.core.DashPlace
import app.skybounce.core.RunStatus
import app.skybounce.game.GameController
import app.skybounce.game.Overlay
import app.skybounce.game.Screen
import app.skybounce.platform.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The end of a turn of the Dash, played through the real game: by the Keeper's net, by the seesaw's rock, and by the clock. */
class DashKeeperTest {
    private val frame = 1.0 / 60
    /** The first level the Keeper comes on. */
    private val HIS = Dash.COURSE[Dash.KEEPER_FIELDS[0]].offset - Dash.KEEPER_RUN_UP

    /** A turn whose count is over, with each player on a level of their own: the Keeper comes on [HIS], and never on the ground. */
    private fun start(vararg levels: Int) = GameController(MemoryStore(), now = { 0L }).also { c ->
        c.playRace(levels.size)
        while (c.raceCount > 0) c.frame(frame)
        for ((half, level) in listOf(c, c.rival).zip(levels.toList())) half!!.run.apply { configure(Dash.config(0).copy(startLevel = level)); start() }
    }

    /** Nobody climbs until [until]: each player bounces on over the trampoline they began on, whatever the wind. Returns the seconds it took. */
    private fun GameController.wait(limit: Double, until: () -> Boolean): Double {
        var t = 0.0
        while (t < limit && !until()) {
            for (half in listOfNotNull(this, rival)) half.run.let { r ->
                val bed = r.platforms.firstOrNull { it.i == r.cfg.startLevel }
                if (bed != null && !r.held && r.status == RunStatus.Playing && r.seesaws.none { it.level == bed.i }) r.player.x = bed.x
            }
            frame(this@DashKeeperTest.frame); t += this@DashKeeperTest.frame
        }
        assertTrue(until(), "still waiting after $limit s")
        return t
    }

    @Test fun aCatchEndsAOnePlayerTurnOnceTheNetIsSeen() {
        val c = start(HIS)
        c.wait(20.0) { c.run.status == RunStatus.Over }
        assertTrue(c.overlay == Overlay.None && c.raceOut in 1 until Dash.SECONDS.toInt(), "caught with ${c.raceOut} s left")
        val height = c.run.score
        // mashing the boost, or pressing back, does not skip what has just happened
        c.primary(); c.back(); c.frame(frame)
        assertTrue(c.run.status == RunStatus.Over && c.race != null)
        val shown = c.wait(5.0) { c.overlay is Overlay.DashOver }
        assertTrue(shown > 1.5, "the card came after $shown s")
        assertEquals(listOf(height), (c.overlay as Overlay.DashOver).scores, "she keeps her height")
        assertEquals(c.raceOut, c.raceSeconds, "the clock stays where it stopped")
        assertEquals(DashPlace.Keeper, c.racePlace, "and the card shows him with her")
        c.playRace(1)
        assertEquals(-1, c.raceOut, "the next turn starts clean")
    }

    @Test fun atAStandTheCardWaitsForInitialsAndOnlyThenGoesBack() {
        val c = GameController(MemoryStore(), now = { 0L }, event = true)
        c.playRace(1)
        while (c.raceCount > 0) c.frame(frame)
        c.run.configure(Dash.config(0).copy(startLevel = HIS)); c.run.start()
        c.wait(30.0) { c.overlay is Overlay.DashOver }
        assertEquals(0, c.entryPlayer, "the turn makes the empty board, so it asks for initials")
        fun leave(seconds: Int) = repeat(seconds * 60) { c.frame(frame) }
        // nobody touches it, then a letter is typed and it is left again
        leave(120)
        assertTrue(c.overlay is Overlay.DashOver && c.entryPlayer == 0, "still asking after two minutes")
        c.typeInitial('S')
        leave(120)
        assertTrue(c.overlay is Overlay.DashOver && c.entryPlayer == 0 && c.entryName == "S", "and with a letter typed")
        assertEquals(0, c.board.entries.size, "nothing goes on the board by itself")
        c.confirmInitials()
        assertTrue(c.entryPlayer == 0 && c.board.entries.isEmpty(), "one letter is not enough")
        c.typeInitial('K')
        c.confirmInitials()
        assertEquals("SK", c.board.entries.single().name, "two are, and none is added")
        // with nothing left to ask, the stand is made ready for the next visitor
        leave(20)
        assertTrue(c.overlay is Overlay.DashOver, "time to see the board")
        leave(10)
        assertEquals(Screen.Dash, c.screen)
    }

    @Test fun theOtherPlayerClimbsOnAfterACatch() {
        for (first in 0..1) {
            val c = if (first == 0) start(HIS, 0) else start(0, HIS)
            val other = c.rival!!
            val (caught, free) = if (first == 0) c to other else other to c
            c.wait(20.0) { caught.run.status == RunStatus.Over }
            repeat(240) { c.frame(frame) }
            assertTrue(c.overlay == Overlay.None && free.run.status == RunStatus.Playing, "player ${first + 1} caught: the other plays on")
            val clock = c.raceSeconds
            repeat(60) { c.frame(frame) }
            assertTrue(c.raceSeconds in clock - 2 until clock, "and the clock with them: ${c.raceSeconds} after $clock")
            // a pause stops the one still climbing
            c.togglePause(); assertEquals(RunStatus.Paused, c.hud.status)
            val at = free.run.clock
            repeat(60) { c.frame(frame) }
            assertEquals(at, free.run.clock); assertEquals(RunStatus.Paused, free.run.status)
            c.primary()
            assertEquals(RunStatus.Playing, free.run.status)
            c.wait(Dash.SECONDS) { c.overlay is Overlay.DashOver }
            assertEquals(0, c.raceSeconds)
            assertTrue(caught.raceOut > 0 && free.raceOut < 0)
        }
    }

    @Test fun theSeesawsRockEndsATurnToo() {
        val c = start(Dash.COURSE[Dash.SEESAW].let { it.offset + it.levels - 1 })
        val s = c.run.seesaws.single()
        // the rock is on its way down, and she is standing under it
        s.rockFly = true; s.rockV = -200.0; s.rockH = 120.0
        c.run.player.x = s.x + s.rockSide * c.run.cfg.seesawRockAt * c.run.cfg.seesawHalf
        c.run.player.y = -s.level * c.run.cfg.gap - 80.0; c.run.player.vx = 0.0; c.run.player.vy = 0.0
        c.wait(3.0) { c.run.status == RunStatus.Over }
        assertTrue(c.scene.crushed && c.raceOut > 0)
        val shown = c.wait(5.0) { c.overlay is Overlay.DashOver }
        assertTrue(shown < 0.05, "the card came $shown s after the rock")
        assertTrue(c.scene.crushed && c.racePlace == DashPlace.Seesaw, "and the card can say so")
    }

    @Test fun aTurnEndsWhenBothAreCaught() {
        val c = start(HIS, HIS)
        val other = c.rival!!
        c.wait(20.0) { c.run.status == RunStatus.Over && other.run.status == RunStatus.Over }
        c.wait(5.0) { c.overlay is Overlay.DashOver }
        assertTrue(c.raceOut > 0 && other.raceOut > 0)
    }
}
