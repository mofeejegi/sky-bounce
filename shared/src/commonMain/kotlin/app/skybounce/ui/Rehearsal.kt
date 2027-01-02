package app.skybounce.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import app.skybounce.game.GameController
import app.skybounce.game.Overlay
import app.skybounce.platform.MemoryStore
import app.skybounce.render.GameArt
import app.skybounce.render.SkyLettering
import app.skybounce.render.SkyShelf
import app.skybounce.render.Textures
import app.skybounce.render.drawGame
import app.skybounce.render.drawOddments

/**
 * A few moments of the game, played by nobody and drawn once each underneath the loading screen, on the web.
 *
 * A browser builds the small programs that the graphics card draws with (a glow, a tinted cloud, the lightning of a
 * charged bounce) the first time each is wanted, and the frame waits for it: tens of milliseconds, more on some PCs.
 * In a run that is a stumble at the first thermal, the first fall, the first meteor. Drawing one of everything here
 * moves all of that behind the loading bar. The pictures are sent to the graphics card here too ([Textures]).
 *
 * All of it is lost whenever the window changes size (full screen, another monitor): the drawing engine starts
 * afresh with every new canvas. So it is gone through again then, underneath a menu or a paused game, whose own
 * sky covers it (see `Game`).
 */
internal class Rehearsal(val sparing: Boolean) {
    /** What is to be seen [frames] frames after the start at a [level]. With [on] it is a later part of the moment before it, which goes on. */
    private class Moment(val world: Int, val level: Int, val frames: Int = 24, val steer: Int = 0, val struck: Boolean = false, val caught: Boolean = false, val on: Boolean = false)

    /** The start, each set piece, both puzzles, the Keeper as he comes up, after her, and with his net over her, a gust of the Gale (and on Mars, in its own colours), a hailstorm and her struck in it, with her buttons frozen, a long fall, a night sky and open space, and the air of the other worlds. */
    private val moments = listOf(
        Moment(0, 0), Moment(0, 14), Moment(0, 50), Moment(0, 96), Moment(0, 113), Moment(0, 127), Moment(0, 287), Moment(0, KEEPER, 6), Moment(0, KEEPER, 40, on = true), Moment(0, KEEPER, 107, caught = true, on = true), Moment(0, KEEPER, 130, on = true), Moment(0, 308, GUST), Moment(0, HAIL, STORM), Moment(0, HAIL, STORM + 6, struck = true, on = true),
        Moment(0, 6, 80, steer = 1), Moment(0, 6, 110, steer = 1, on = true), Moment(0, 6, 140, steer = 1, on = true), Moment(0, 6, 170, steer = 1, on = true), Moment(0, 60, 60),
        Moment(0, 200, 60), Moment(0, 530), Moment(0, 880), Moment(1, 4), Moment(2, 4), Moment(3, 4), Moment(4, 4), Moment(5, 4), Moment(3, 308, GUST),
    ).let { if (sparing) it.filter { m -> m.world == 0 && m.level < 500 } else it }

    val controller = GameController(MemoryStore(), guest = true)
    private var at = -1
    /** Changes with every frame, for the canvas to follow. */
    var tick by mutableIntStateOf(0)
        private set
    var finished by mutableStateOf(false)
        private set
    val progress: Float get() = (tick.toFloat() / (moments.size + 6)).coerceAtMost(1f)

    /** The next moment, one a frame; then the pictures of a first run, as many frames as they take. */
    fun next() {
        try {
            if (at < moments.size - 1) {
                val m = moments[++at]
                val been = if (m.on) moments[at - 1].frames else 0
                controller.rehearse(m.world, m.level, m.frames - been, m.steer, m.struck, m.caught, m.on, initials = at < moments.size / 2)
            } else {
                Textures.hurry = true
                if (at++ == moments.size - 1) { controller.playRace(1); controller.frame(1.0 / 60) }
                else if (Textures.idle || at > moments.size + PATIENCE) finish()
            }
        } catch (e: Throwable) { stopped(e) }
        tick++
    }

    fun finish() { Textures.hurry = false; finished = true }

    /** It is only a rehearsal, so the game goes on without the rest of it; the console says why. */
    fun stopped(e: Throwable) { println("rehearsal stopped at moment $at: $e"); finish() }

    init { Textures.sparing = sparing; Textures.forget() }

    companion object {
        /** Frames from the start under the first gale of a run to its first gust being in view, before it has blown her away. */
        const val GUST = 222
        /** A level under a storm of hail, and the frames it takes until stones are falling through the view. */
        const val HAIL = 168
        const val STORM = 140
        /** A level at which the Keeper sets off after her at once. */
        const val KEEPER = 380
        /** Frames after which the pictures still waiting are left to go one at a time. */
        private const val PATIENCE = 90
    }
}

/** Where the rehearsal is drawn and driven: the size of the game, and covered by the loading screen or by the game itself. */
@Composable
internal fun RehearsalStage(rehearsal: Rehearsal, art: GameArt) {
    val text = rememberTextMeasurer(cacheSize = 160)
    SkyLettering.family = LocalTextStyle.current.fontFamily
    LaunchedEffect(rehearsal) { while (!rehearsal.finished) withFrameNanos { rehearsal.next() } }
    DisposableEffect(rehearsal) { onDispose { Textures.hurry = false } } // (a turn may begin before it is over)
    Canvas(Modifier.fillMaxSize()) {
        if (rehearsal.tick > 0) drawRehearsal(rehearsal, art, text)
    }
    // and what stands over the game: its buttons, the clock, and the count before a turn of the Dash
    if (rehearsal.tick > 0) Box(Modifier.fillMaxSize()) {
        Hud(rehearsal.controller, art, touchControls = rehearsal.sparing)
        // and the card a turn of it ends with: half way in, all there, and with the board on it instead of the keys for the initials
        DashCard(CARD, rehearsal.controller, art, held = if (rehearsal.progress < 0.2f) 0.5f else 1f)
    }
}

/** (a height that has confetti thrown for it) */
private val CARD = Overlay.DashOver(listOf(1063))

private fun DrawScope.drawRehearsal(rehearsal: Rehearsal, art: GameArt, text: TextMeasurer) {
    SkyShelf.asking = false
    try {
        drawGame(rehearsal.controller, art, text)
        drawOddments(text, art, rehearsal.tick)
    } catch (e: Throwable) { rehearsal.stopped(e) } finally { SkyShelf.asking = true }
}
