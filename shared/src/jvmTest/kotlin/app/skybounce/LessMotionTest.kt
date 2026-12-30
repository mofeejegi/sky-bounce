package app.skybounce

import app.skybounce.core.RunStatus
import app.skybounce.game.GameController
import app.skybounce.platform.MemoryStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The setting for less motion: whose word it goes by, and that it reaches everything that is drawn. */
class LessMotionTest {
    private val frame = 1.0 / 60
    private var device = false
    private fun game(store: MemoryStore = MemoryStore()) = GameController(store, now = { 0L }, deviceStill = { device })

    @Test fun itGoesByTheDeviceUntilThePlayerChooses() {
        val store = MemoryStore()
        var c = game(store)
        assertTrue(!c.lessMotion && !c.scene.reducedMotion)
        // changed on the device while the game was away
        device = true; c.pauseForLifecycle(); c.resumeForLifecycle()
        assertTrue(c.lessMotion && c.scene.reducedMotion)
        assertTrue(game(store).lessMotion, "and from the start the next time")
        // turned off in the game: from then on the device has no say, now or the next time
        c.toggleLessMotion()
        assertTrue(!c.lessMotion && !c.scene.reducedMotion)
        c.resumeForLifecycle(); assertTrue(!c.lessMotion)
        c = game(store); assertTrue(!c.lessMotion && !c.scene.reducedMotion)
        device = false; c.toggleLessMotion()
        assertTrue(game(store).scene.reducedMotion, "and the same for on")
    }

    @Test fun nothingShakesOrFlashesAndTheRunIsTheSame() {
        fun play(still: Boolean): Pair<Float, String> {
            device = still
            val c = game(); c.profile.tutorial = true; c.play(false)
            var most = 0f
            repeat(60 * 60) { i ->
                c.buttonSteer = if (i / 40 % 3 == 0) 1 else if (i / 40 % 3 == 1) -1 else 0
                if (i % 90 == 0 && c.run.status == RunStatus.Playing) c.primary()
                c.frame(frame); most = maxOf(most, c.scene.shake, c.scene.flash)
            }
            return most to "${c.run.score} ${c.run.player.x} ${c.run.player.y} ${c.run.time}"
        }
        val (moved, run) = play(false); val (still, same) = play(true)
        assertTrue(moved > 1f, "something shook: $moved"); assertEquals(0f, still)
        assertEquals(run, same, "only what is seen changes")
    }

    @Test fun bothHalvesOfATwoPlayerDashHaveIt() {
        val c = game(); c.toggleLessMotion(); c.playRace(2)
        assertTrue(c.scene.reducedMotion && c.rival!!.scene.reducedMotion)
        c.toggleLessMotion()
        assertTrue(!c.rival!!.scene.reducedMotion)
    }
}
