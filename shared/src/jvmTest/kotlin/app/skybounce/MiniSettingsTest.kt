package app.skybounce

import app.skybounce.core.GameEvent
import app.skybounce.core.GALE_LEVELS
import app.skybounce.core.HAIL_LEVELS
import app.skybounce.core.Run
import app.skybounce.core.RunStatus
import app.skybounce.core.SetPiece
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.platform.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the player can set in the mini-games: that each setting reaches the sky, and that nothing set is what a run has. */
class MiniSettingsTest {
    private val frame = 1.0 / 60
    private fun game() = GameController(MemoryStore(), now = { 0L })
    private fun GameController.set(game: MiniGame, to: Int) { stepMini(game, to - miniChoice(game)!!.value); assertEquals(to, miniChoice(game)!!.value) }
    private fun GameController.wait(limit: Double, until: () -> Boolean) { var t = 0.0; while (t < limit && !until()) { frame(this@MiniSettingsTest.frame); t += this@MiniSettingsTest.frame }; assertTrue(until(), "still waiting after $limit s") }

    @Test fun asTheyComeTheyAreAsInARun() {
        val c = game(); val run = Run()
        c.playMini(MiniGame.Springs); assertEquals(run.liftGapOf(113), c.run.liftGapOf(113))
        c.playMini(MiniGame.Chase); assertEquals(run.chasePaceIn(2), c.run.chasePaceIn(2), 1e-9)
        c.playMini(MiniGame.Meteors); assertEquals(run.cfg.meteors, c.run.cfg.meteors)
        c.playMini(MiniGame.Seesaw); assertEquals(run.cfg.seesaw, c.run.cfg.seesaw)
        c.playMini(MiniGame.Hail); assertEquals(run.hailIn(1), c.run.hailIn(1))
        c.playMini(MiniGame.Gale); assertEquals(run.cfg.gale.galeSteps.first(), c.run.gales.single().hard)
        assertNull(c.miniChoice(MiniGame.Seesaw), "nothing to set there")
        c.stepMini(MiniGame.Seesaw, 1)
        // and none of it is left on in a run, or in the Dash
        for (g in MiniGame.entries) c.stepMini(g, 3)
        c.play(false)
        assertEquals(listOf(run.cfg.lift, run.cfg.chase, run.cfg.meteors, run.cfg.hail, run.cfg.gale), c.run.cfg.run { listOf(lift, chase, meteors, hail, gale) })
    }

    @Test fun eachLevelIsHarderThanTheOneBelowAndStopsAtTheEnds() {
        val c = game()
        fun every(game: MiniGame, measure: (Run) -> Double): List<Double> {
            val range = c.miniChoice(game)!!.range
            c.set(game, range.first); c.stepMini(game, -1); assertEquals(range.first, c.miniChoice(game)!!.value)
            val all = range.map { c.set(game, it); c.playMini(game); measure(c.run) }
            c.stepMini(game, 1); assertEquals(range.last, c.miniChoice(game)!!.value)
            all.zipWithNext { a, b -> assertTrue(b > a, "$game: $all") }
            return all
        }
        assertEquals((5..9).map { it.toDouble() }, every(MiniGame.Springs) { it.liftGapOf(113).toDouble() })
        every(MiniGame.Springs) { r -> r.lifts.first { it.level == 113 }.top }
        every(MiniGame.Chase) { it.chasePaceIn(2) }.let { assertEquals(1.30, it[5], 1e-9, "level 6 is the hardest of a run") }
        every(MiniGame.Meteors) { it.meteors.first().speed }
        every(MiniGame.Hail) { it.hailSpeed(it.hailIn(1)!!) }.let { assertEquals(HAIL_LEVELS.map { h -> h.speed }, it) }
        every(MiniGame.Gale) { it.gales.single().level.wind }.let { assertEquals(GALE_LEVELS.map { g -> g.wind }, it) }
        c.hailOverMeteors(true)
        every(MiniGame.Hail) { it.hailSpeed(it.hailOver(2)!!) }
    }

    @Test fun theBoostIsAlwaysThereWhateverTheSwitchSays() {
        val c = game(); c.toggleNoBoost()
        assertTrue(c.profile.noBoost)
        for (g in MiniGame.entries) { c.playMini(g); assertTrue(c.run.cfg.boost, "$g") }
        assertEquals(5..9, c.miniChoice(MiniGame.Springs)!!.range)
        c.playMini(MiniGame.Springs); assertEquals(7, c.run.liftGapOf(113))
        // a run still goes by the switch (once the first lesson is behind her)
        c.profile.tutorial = true; c.play(false); assertFalse(c.run.cfg.boost)
    }

    @Test fun theHailGoesPastWhatARunHas() {
        val c = game()
        assertEquals(1..14, c.miniChoice(MiniGame.Hail)!!.range)
        c.set(MiniGame.Hail, 14); assertEquals("51 m/s, 5 m apart", c.miniChoice(MiniGame.Hail)!!.does)
    }

    @Test fun theDifficultyGoesByWhatARunHas() {
        val c = game()
        fun labels(g: MiniGame): Map<String, List<Int>> =
            c.miniChoice(g)!!.range.groupBy { c.set(g, it); c.miniChoice(g)!!.difficulty }
        assertEquals(mapOf("Very easy" to listOf(5, 6), "Easy" to listOf(7), "Hard" to listOf(8), "Very hard" to listOf(9)), labels(MiniGame.Springs))
        assertEquals(mapOf("Very easy" to listOf(1, 2), "Easy" to listOf(3), "Medium" to listOf(4, 5), "Hard" to listOf(6), "Very hard" to listOf(7, 8, 9, 10)), labels(MiniGame.Chase))
        assertEquals(mapOf("Easy" to listOf(1, 2, 3), "Medium" to listOf(4, 5, 6), "Hard" to listOf(7, 8, 9), "Very hard" to listOf(10)), labels(MiniGame.Meteors))
        val hail = mapOf("Very easy" to listOf(1), "Easy" to listOf(2, 3, 4), "Medium" to listOf(5, 6, 7), "Hard" to listOf(8, 9, 10), "Very hard" to listOf(11, 12, 13, 14))
        assertEquals(hail, labels(MiniGame.Hail))
        c.hailOverMeteors(true); assertEquals(hail, labels(MiniGame.Hail))
        assertEquals(mapOf("Very easy" to listOf(1), "Easy" to listOf(2, 3), "Medium" to listOf(4, 5, 6), "Hard" to listOf(7, 8), "Very hard" to listOf(9)), labels(MiniGame.Gale))
        assertEquals("Gusts of 31 m/s, sails 67 m apart", c.miniChoice(MiniGame.Gale)!!.does)
    }

    @Test fun hailOverTheMeteorsIsBeatenOnTheStormsCloud() {
        val c = game(); c.hailOverMeteors(true); c.set(MiniGame.Hail, 9)
        c.playMini(MiniGame.Hail)
        val run = c.run
        assertEquals(468, run.cfg.startLevel); assertEquals(SetPiece.Meteors, run.pieceKind(run.pieceAt(500)))
        c.wait(5.0) { run.hail != null }
        assertEquals(9, run.hail!!.hard); assertTrue(run.meteors.isNotEmpty())
        // (through the rising air of a thermal is not the way out of this one)
        run.topLevel = 513; run.support = 513; run.maintainWindow(); run.player.y = -514.5 * run.cfg.gap; run.player.vy = -500.0
        assertEquals(Overlay.None, c.overlay)
        c.wait(8.0) { c.overlay is Overlay.MiniOver }
        assertTrue((c.overlay as Overlay.MiniOver).won && run.topLevel >= 515)
        // again: the same storm. And back at the entrance of a zone it is won in the thermal
        c.restart(); assertEquals(468, c.run.cfg.startLevel); assertTrue(c.run.status != RunStatus.Over)
        c.hailOverMeteors(false); c.playMini(MiniGame.Hail); assertEquals(168, c.run.cfg.startLevel)
        assertFalse(c.miniGoal(MiniGame.Hail).contains("meteors"))
    }

    /** Puts her where the Hailstorm is won, and waits for the card. */
    private fun GameController.beatTheHail(level: Int): Overlay.MiniOver {
        set(MiniGame.Hail, level); playMini(MiniGame.Hail); wait(5.0) { run.hail != null }
        val run = run
        run.topLevel = 188; run.maintainWindow(); run.player.y = -189.5 * run.cfg.gap; run.player.vy = -100.0
        wait(5.0) { overlay is Overlay.MiniOver }
        return overlay as Overlay.MiniOver
    }

    @Test fun theHighestLevelBeatenIsKept() {
        val store = MemoryStore(); val c = GameController(store, now = { 0L })
        assertEquals(0, c.miniBest(MiniGame.Hail))
        assertEquals(Overlay.MiniOver(MiniGame.Hail, true, 3, 3, true), c.beatTheHail(3))
        assertEquals(Overlay.MiniOver(MiniGame.Hail, true, 8, 8, true), c.beatTheHail(8))
        assertEquals(Overlay.MiniOver(MiniGame.Hail, true, 5, 8, false), c.beatTheHail(5), "a lower one leaves it as it was")
        // lost at a higher level: that one does not count
        c.set(MiniGame.Hail, 12); c.playMini(MiniGame.Hail); c.wait(5.0) { c.run.hail != null }
        c.run.balloon = 0; c.run.player.y = 0.0; c.wait(20.0) { c.overlay is Overlay.MiniOver }
        assertEquals(Overlay.MiniOver(MiniGame.Hail, false, 12, 8, false), c.overlay)
        assertEquals(8, GameController(store, now = { 0L }).miniBest(MiniGame.Hail), "and it is in the save")
        assertEquals("level 8", MiniGame.Hail.words(8)); assertEquals("height 9", MiniGame.Springs.words(9))
    }

    @Test fun theSeesawStillGoesByTime() {
        val c = game(); c.playMini(MiniGame.Seesaw); c.wait(1.0) { c.run.status == RunStatus.Playing }
        val run = c.run
        c.wait(3.0) { run.clock > 1.0 }
        val up = 287 + run.liftGapOf(287)
        run.topLevel = up; run.support = up; run.maintainWindow(); run.player.y = -(up + 0.5) * run.cfg.gap; run.player.vy = -300.0
        c.wait(5.0) { c.overlay is Overlay.MiniOver }
        val over = c.overlay as Overlay.MiniOver
        assertTrue(over.won && over.newBest && over.score in 90..300, "$over")
        assertEquals(over.score, c.miniBest(MiniGame.Seesaw)); assertTrue(MiniGame.Seesaw.words(over.score).endsWith(" s"))
    }
}
