package app.skybounce

import app.skybounce.core.Dash
import app.skybounce.core.RunStatus
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.platform.MemoryStore
import app.skybounce.ui.Rehearsal
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The hailstorm through the real game: what a hit takes from her, in its mini-game and in the Dash, and how the mini-game is won. */
class HailGameTest {
    private val frame = 1.0 / 60

    /** Frames go by, with [each] before every one, until [until]. Returns the seconds it took. */
    private fun GameController.wait(limit: Double, each: () -> Unit = {}, until: () -> Boolean): Double {
        var t = 0.0
        while (t < limit && !until()) { each(); frame(this@HailGameTest.frame); t += this@HailGameTest.frame }
        assertTrue(until(), "still waiting after $limit s")
        return t
    }
    /** Holds her in the way of the nearest stone above her, a little above the trampoline she is on. */
    private fun GameController.standInIt() {
        val span = run.hail ?: return
        val n = run.hailstones(span, run.time).filter { !run.hailBroken(it) && run.hailY(span, it, run.time) < run.player.y }.maxByOrNull { run.hailY(span, it, run.time) } ?: return
        run.player.x = run.hailX(span, n)
        if (run.player.vy > 0 && abs(run.player.y + run.topLevel * run.cfg.gap) < 60) run.player.vy = -400.0
    }

    @Test fun aHitIsShownOnTheButtonsAndWearsOff() {
        val c = GameController(MemoryStore(), now = { 0L })
        c.playMini(MiniGame.Hail)
        c.wait(5.0) { c.run.hail != null }
        c.run.dash = 1
        c.wait(60.0, { c.standInIt(); c.run.rescue = true }) { c.hud.frozen > 0 }
        assertTrue(c.hud.frozen == 3 && c.stun > 0.9f && c.run.status == RunStatus.Playing && c.overlay == Overlay.None, "the mini-game goes on")
        c.primary(); c.dash(1); c.frame(frame)
        assertTrue(c.run.rescue && c.run.dash == 1, "pressing them does nothing, and spends nothing")
        val out = c.wait(5.0) { c.hud.frozen == 0 }
        assertTrue(out in 2.8..3.1, "they were frozen for $out s")
        assertEquals(0f, c.stun, 1e-4f)
    }

    @Test fun theMiniGameIsWonInTheRisingAir() {
        val c = GameController(MemoryStore(), now = { 0L })
        c.playMini(MiniGame.Hail)
        c.wait(5.0) { c.run.hail != null }
        val run = c.run
        run.topLevel = 188; run.maintainWindow(); run.player.y = -189.5 * run.cfg.gap; run.player.vy = -100.0
        c.wait(5.0) { c.overlay is Overlay.MiniOver }
        assertTrue((c.overlay as Overlay.MiniOver).won)
        assertEquals(2, c.miniBest(MiniGame.Hail), "the level is kept")
    }

    @Test fun inTheDashTheTurnGoesOnAfterAHit() {
        val c = GameController(MemoryStore(), now = { 0L })
        c.playRace(1)
        while (c.raceCount > 0) c.frame(frame)
        c.run.configure(Dash.config(0).copy(startLevel = Dash.HAIL.from)); c.run.start()
        c.wait(5.0) { c.run.hail != null }
        // (she is held over the cloud under the meteors until a stone finds her)
        val y = -(Dash.HAIL.floor + 1.0) * c.run.cfg.gap
        c.run.topLevel = Dash.HAIL.floor + 1; c.run.maintainWindow()
        c.wait(40.0, { c.run.player.y = y; c.run.player.vy = 0.0; c.standInIt() }) { c.hud.frozen > 0 }
        repeat(60) { c.frame(frame) }
        assertTrue(c.run.status == RunStatus.Playing && c.raceOut < 0 && c.overlay == Overlay.None)
    }

    /** The web draws a storm and a hit once behind its loading screen, so that the first real one does not stop the game: both have to be in view. */
    @Test fun aHitIsRehearsedBehindTheLoadingScreen() {
        val c = GameController(MemoryStore(), guest = true)
        c.rehearse(0, Rehearsal.HAIL, Rehearsal.STORM, 0)
        val storm = c.run.hail!!
        val near = c.run.hailstones(storm, c.run.time).count { n -> c.run.hailY(storm, n, c.run.time).let { abs(it - c.run.player.y) < 350 && c.run.hailFormed(storm, it) >= 1 } }
        assertTrue(near > 0 && c.hud.frozen == 0, "stones near her: $near")
        c.rehearse(0, Rehearsal.HAIL, Rehearsal.STORM + 6, 0, struck = true)
        assertTrue(c.hud.frozen > 0 && c.stun > 0.9f && c.scene.stunT > 0.05f && c.run.status == RunStatus.Playing, "frozen ${c.hud.frozen}")
    }
}
