package app.skybounce

import app.skybounce.core.Profile
import app.skybounce.core.RunStatus
import app.skybounce.core.autopilot
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.game.Under
import app.skybounce.platform.AudioOut
import app.skybounce.platform.MemoryStore
import app.skybounce.ui.Rehearsal
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Gale through the real game: its mini-game is won on the cloud in every world, the sky darkens for it and clears, and it is heard. */
class GaleGameTest {
    private val tick = 1.0 / 60

    private class Heard : AudioOut {
        val all = ArrayList<String>()
        override val wantsBytes = false
        override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {}
        override fun play(name: String, volume: Float) { all += name }
        override fun music(name: String?, volume: Float) {}
        override fun suspend() {}
        override fun resume() {}
    }

    /** The scripted pilot plays until [until], and she is caught by a balloon if it lets her fall. */
    private fun GameController.fly(limit: Double, each: () -> Unit = {}, until: () -> Boolean) {
        var n = 0
        while (n * tick < limit && !until()) {
            if (run.status == RunStatus.Playing) {
                val input = autopilot(run, n)
                buttonSteer = if (input.steer > 0.3) 1 else if (input.steer < -0.3) -1 else 0
                if (input.rescue) primary()
                run.balloon = 1
            }
            each(); frame(tick); n++
        }
        assertTrue(until(), "still waiting after $limit s, at level ${run.topLevel}")
    }

    @Test fun itsMiniGameIsWonOnTheCloudInEveryWorld() {
        for (world in 0 until Profile.WORLDS) {
            val c = GameController(MemoryStore(), now = { 0L })
            c.profile.worlds = 0b111111; c.profile.world = world
            c.playMini(MiniGame.Gale)
            assertEquals(world, c.run.cfg.startWorld)
            val cloud = c.run.gales.single().last
            c.fly(150.0) { c.overlay is Overlay.MiniOver }
            assertEquals(Overlay.MiniOver(MiniGame.Gale, true, 2, 2, true), c.overlay, "world $world")
            assertTrue(c.run.topLevel >= cloud); assertEquals(2, c.miniBest(MiniGame.Gale))
        }
    }

    @Test fun theSkyDarkensForItAndClearsOnTheCloud() {
        val heard = Heard()
        val c = GameController(MemoryStore(), now = { 0L }, audio = heard)
        c.playMini(MiniGame.Gale)
        val g = c.run.gales.single()
        val air = c.scene.air
        assertEquals(0f, air.dark)
        var full = false; var hardest = 0f
        c.fly(150.0, { hardest = maxOf(hardest, air.blow); full = full || c.scene.bouncedOn(Under.Sail) && c.run.galeRide > 0 }) { c.run.topLevel >= g.first + 14 }
        assertTrue(air.dark > 0.95f && hardest > 0.8f && full, "dark ${air.dark}, blew $hardest, thrown $full")
        assertTrue("gust" in heard.all && "sail" in heard.all && "sail_full" in heard.all, "${heard.all.distinct()}")
        // (one gust is heard once, though she meets its front again in each row she rides it to)
        assertTrue(heard.all.count { it == "gust" } <= c.run.time / 1.0)
        c.fly(150.0) { c.overlay is Overlay.MiniOver }
        assertTrue(air.dark < 0.35f, "it is clearing: ${air.dark}")
    }

    /** The web draws a gust once behind its loading screen, so that the first real one does not stumble: there has to be one in view. */
    @Test fun aGustIsRehearsedBehindTheLoadingScreen() {
        for (world in listOf(0, 1, 3)) {
            val c = GameController(MemoryStore(), guest = true)
            c.rehearse(world, 308, Rehearsal.GUST, 0)
            val g = c.run.gales.single()
            assertEquals(world, c.run.worldAt(g.first))
            // how far across the sky the front is in each three rows: 0 as it comes in, 1 as it goes out
            val fronts = (0 until g.bands).map { (c.run.time - g.enters(0, it)) / g.cross }
            assertTrue(c.scene.air.dark > 0.9f && fronts.any { it in 0.1..0.9 }, "world $world: $fronts")
            assertTrue(g.sails.any { row -> row.any { it.fill > 0.9 } } && g.sails.any { row -> row.all { it.fill == 0.0 } }, "full sails and slack ones")
        }
    }

    @Test fun herFeetMeetTheSailWhereItIsDrawn() {
        val c = GameController(MemoryStore(), now = { 0L })
        c.playMini(MiniGame.Gale)
        val g = c.run.gales.single()
        var pressed = 0f
        // the sail gives under her feet before the rules turn her round, and for a moment after that
        c.fly(60.0, {
            for (row in g.sails) for (s in row) if (abs(s.y - c.run.player.y) < 60) pressed = maxOf(pressed, c.scene.give(Under.Sail, app.skybounce.game.GaleAir.key(g, s)))
        }) { pressed > 5f && c.scene.bouncedOn(Under.Sail) }
    }
}
