package app.skybounce

import app.skybounce.core.Dash
import app.skybounce.core.Profile
import app.skybounce.core.SetPiece
import app.skybounce.game.GameController
import app.skybounce.platform.MemoryStore
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** Falls in the Dash, played through the real game: one wait of [Dash.HOLD] seconds, and then she is off again. */
class DashFallTest {
    private val frame = 1.0 / 60

    /** A turn of the Dash that has just reached the balloon [rows] rows up the first balloon field, and has then missed the next. */
    private fun fallInTheBalloons(world: Int, rows: Int): GameController {
        val c = GameController(MemoryStore(), now = { 0L })
        c.playRace(1, world = world)
        while (c.raceCount > 0) c.frame(frame)
        val run = c.run
        val piece = (0 until 20).first { run.pieceKind(it) == SetPiece.Balloons }
        val first = run.pieceFirstLevel(piece)
        run.configure(Dash.config(world).copy(startLevel = first - 1))
        run.start()
        val balloon = run.balloons.filter { it.level == first + rows }.minBy { abs(it.x - 380.0) }
        run.player.x = balloon.x; run.player.y = balloon.y - 100.0; run.player.vx = 0.0; run.player.vy = 200.0
        repeat(30) { if (!balloon.popped) c.frame(frame) }
        assertTrue(balloon.popped && run.topLevel == first + rows, "she bounced on the balloon in row $rows of world $world")
        // down beside the wall, where no balloon hangs
        run.player.x = 25.0; run.player.vx = 0.0; run.player.vy = 300.0
        return c
    }

    @Test fun aFallAmongTheBalloonsIsOneWaitAndNoMore() {
        for (world in 0 until Profile.WORLDS) for (rows in 0..Dash.COURSE.first { it.kind == SetPiece.Balloons }.levels - 2) {
            val c = fallInTheBalloons(world, rows)
            var waits = 0
            var before = 0f
            val bounces = c.run.bounces
            // nobody touches anything: she is held once, let go, and comes down on something
            var t = 0.0
            while (t < 9.0 && (waits == 0 || c.run.bounces == bounces)) {
                c.frame(frame); t += frame
                if (c.raceHold > before) waits++
                before = c.raceHold
            }
            assertTrue(c.run.bounces > bounces, "world $world, row $rows: still waiting after ${(t * 10).toInt() / 10.0} s and $waits waits")
            assertTrue(waits <= 1, "world $world, row $rows: $waits waits")
        }
    }
}
