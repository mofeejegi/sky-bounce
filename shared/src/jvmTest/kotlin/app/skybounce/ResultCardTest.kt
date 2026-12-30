package app.skybounce

import app.skybounce.core.RunStatus
import app.skybounce.core.autopilot
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.platform.MemoryStore
import kotlin.test.Test
import kotlin.test.assertTrue

/** The result cards of a run and of a mini-game: whoever is still pressing boost as it ends sees how it ended. */
class ResultCardTest {
    private val frame = 1.0 / 60
    private fun game() = GameController(MemoryStore(), now = { 0L }).also { it.profile.tutorial = true }
    private fun GameController.pass(seconds: Double) = repeat((seconds / this@ResultCardTest.frame).toInt()) { frame(this@ResultCardTest.frame) }
    private fun GameController.wait(limit: Double, until: () -> Boolean) {
        var t = 0.0
        while (t < limit && !until()) { frame(this@ResultCardTest.frame); t += this@ResultCardTest.frame }
        assertTrue(until(), "still waiting after $limit s")
    }

    /** She misses every trampoline on the way down, until she has fallen for good. */
    private fun GameController.fall() = wait(90.0) {
        if (run.status == RunStatus.Playing) {
            val under = run.platforms.filter { it.y > run.player.y }.minByOrNull { it.y }
            if (under != null) run.player.x = if (under.x > run.cfg.worldWidth / 2) 30.0 else run.cfg.worldWidth - 30.0
        }
        run.status == RunStatus.Over
    }

    @Test fun aRunsCardIsNotSkippedByWhoeverIsStillPressingBoost() {
        val c = game(); c.play(false)
        c.fall()
        assertTrue(c.overlay is Overlay.GameOver)
        repeat(60) { c.primary(); c.frame(frame) }
        assertTrue(c.overlay is Overlay.GameOver && c.run.status == RunStatus.Over, "a second of pressing leaves the card up")
        c.pass(5.0); c.primary(held = true)
        assertTrue(c.overlay is Overlay.GameOver, "and so does a key that has been down all along")
        c.primary()
        assertTrue(c.overlay == Overlay.None && c.run.status == RunStatus.Playing, "and then it plays again")
    }

    @Test fun theCardsOwnButtonsWorkAtOnce() {
        val c = game(); c.play(false)
        c.fall(); c.restart()
        assertTrue(c.overlay == Overlay.None && c.run.status == RunStatus.Playing)
    }

    @Test fun norIsAMiniGames() {
        val c = game(); c.playMini(MiniGame.Gale)
        c.fall()
        assertTrue(c.overlay is Overlay.MiniOver)
        repeat(60) { c.primary(); c.frame(frame) }
        assertTrue(c.overlay is Overlay.MiniOver, "a second of pressing leaves the card up")
        c.pass(0.4); c.primary()
        assertTrue(c.overlay == Overlay.None && c.mini == MiniGame.Gale, "and then it plays again")
    }

    @Test fun theKeepersNetIsSeenBeforeTheCard() {
        val c = game(); c.playMini(MiniGame.Chase)
        // the scripted pilot climbs to where he comes, and then she waits for him over one trampoline
        var n = 0
        while (n++ < 3600 && !c.run.chasing) { c.buttonSteer = autopilot(c.run, n).steer.let { if (it > 0.3) 1 else if (it < -0.3) -1 else 0 }; c.frame(frame) }
        c.buttonSteer = 0
        val bed = c.run.platforms.first { it.i == c.run.topLevel }
        c.wait(60.0) { if (c.run.status == RunStatus.Playing && !c.run.held) c.run.player.x = bed.x; c.run.status == RunStatus.Over }
        assertTrue(c.overlay == Overlay.None, "the net comes down first")
        c.primary(); c.frame(frame)
        assertTrue(c.run.status == RunStatus.Over, "and pressing boost does not skip it")
        c.wait(5.0) { c.overlay is Overlay.MiniOver }
        c.primary(); c.frame(frame)
        assertTrue(c.overlay is Overlay.MiniOver, "nor the card that follows")
    }
}
