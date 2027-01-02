package app.skybounce

import app.skybounce.game.FiendMode
import app.skybounce.render.Textures
import app.skybounce.ui.Rehearsal
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The web draws the Keeper a few times behind its loading screen, so that the game does not stop when he first comes up.
 * Until January 2027 those moments were of a sky he was not in yet, which nobody noticed: so he has to be there, and in view.
 */
class KeeperRehearsalTest {
    /** What is drawn in each frame of the rehearsal, as [look] sees it. */
    private fun <T> everyFrame(sparing: Boolean, look: (Rehearsal) -> T): List<T> {
        val rehearsal = Rehearsal(sparing)
        try {
            return buildList { while (!rehearsal.finished && size < 200) { rehearsal.next(); add(look(rehearsal)) } }
        } finally { Textures.hurry = false }
    }

    private class Look(val mode: FiendMode, val live: Float, val flame: Float, val view: Float, val capture: Float, val below: Double)

    @Test fun theKeeperIsRehearsed() {
        for (sparing in listOf(true, false)) {
            val seen = everyFrame(sparing) { val s = it.controller.scene; Look(s.fiendMode, s.fiendLive, s.fiendFlame, s.chaseFrame, s.capture, s.fiendY - it.controller.run.player.y) }
            // (an upright phone shows this much of the sky below her)
            val chasing = seen.filter { it.mode == FiendMode.Chase && it.below < 500 && it.flame > 0.1f }
            assertTrue(chasing.any { it.live in 0.05f..0.95f }, "he fades in, on his jetpack")
            assertTrue(chasing.any { it.live == 1f && it.view in 0.1f..0.95f }, "he is all there, and the view is pulling back")
            val caught = seen.filter { it.mode == FiendMode.Caught }
            assertTrue(caught.any { it.capture in 0.05f..0.95f }, "his net comes down over her")
            assertTrue(caught.any { it.capture == 1f }, "she is in it")
        }
    }
}
