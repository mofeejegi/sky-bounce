package app.skybounce.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.skybounce.game.GameController
import app.skybounce.game.Screen
import app.skybounce.platform.AppBack
import app.skybounce.platform.artDownloads
import app.skybounce.platform.debugSkip
import app.skybounce.platform.debugStat
import app.skybounce.platform.reportProblem
import app.skybounce.platform.createAudioOut
import app.skybounce.platform.createStore
import app.skybounce.platform.isTouchPlatform
import app.skybounce.render.GameArt
import app.skybounce.render.RenderDebug
import app.skybounce.render.drawGame
import app.skybounce.render.drawingSelfTest
import app.skybounce.render.rememberGameArt

/**
 * The whole game. Where pictures are downloaded (the web) it waits behind [LoadingScreen] until
 * every one has arrived and been decoded, so nobody plays a sky with pictures missing.
 */
@Composable
fun GameScreen(
    controller: GameController = remember { GameController(createStore(), audio = createAudioOut()) },
    touchControls: Boolean = isTouchPlatform,
) {
    if (artDownloads) {
        val download = remember { ArtDownload() }
        var round by remember { mutableStateOf(0) }
        LaunchedEffect(round) { download.run() }
        if (!download.finished) {
            // the last tenth of the bar is the decoding that follows
            LoadingScreen(0.9f * download.done / download.total.coerceAtLeast(1), download.failed) { round++ }
            return
        }
    }
    // Decoding follows the download by a moment. Should a picture still be missing after a while,
    // ask for the whole set again: what has loaded comes straight back.
    var attempt by remember { mutableStateOf(0) }
    val art = key(attempt) { rememberGameArt() }
    if (!art.ready) {
        LaunchedEffect(attempt) { delay(DECODE_PATIENCE_MS); attempt++ }
        LoadingScreen(0.9f + 0.1f * art.all.count { it.width > 1 } / art.all.size.coerceAtLeast(1), failed = false) {}
        return
    }
    Game(controller, art, touchControls)
}

private const val DECODE_PATIENCE_MS = 10_000L

/** How often the playfield has been drawn, for the web's debug view. */
private object DebugCount {
    var draws = 0
    var finished = 0
    var view = "?"
    var selfTest: String? = null
}

/** A full-bleed playfield with a compact HUD overlaid. */
@Composable
private fun Game(controller: GameController, art: GameArt, touchControls: Boolean) {
    val text = rememberTextMeasurer(cacheSize = 160)
    val focus = remember { FocusRequester() }

    // The touch controls and status row cover the bottom of the screen; tell the renderer how much.
    val density = LocalDensity.current
    val bottomInset = WindowInsets.safeDrawing.getBottom(density)
    controller.bottomReservePx = if (touchControls) with(density) { 174.dp.toPx() } + bottomInset else 0f

    // Frame loop: wall-clock delta -> fixed-step simulation -> redraw.
    LaunchedEffect(controller) {
        var last = 0L
        var ticks = 0
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.0 else (now - last) / 1_000_000_000.0
                last = now
                try {
                    controller.frame(dt)
                } catch (e: Throwable) {
                    if (!reportProblem("frame", e)) throw e
                }
                // the web's debug view: its switches, and a line for its panel twice a second
                val skip = debugSkip()
                if (skip >= 0) {
                    RenderDebug.skip = skip
                    if (++ticks % 30 == 0) {
                        debugStat("${controller.screen} tick $ticks, drawn ${DebugCount.draws} (${DebugCount.finished} finished), view ${DebugCount.view}, switches $skip")
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(controller) { controller.sound.load() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { controller.pauseForLifecycle() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.resumeForLifecycle() }
    // the platform's back button (Android) leaves a menu or pauses a run before it leaves the app
    DisposableEffect(controller) {
        AppBack.handler = { controller.back() }
        onDispose { AppBack.handler = null }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFFCFE3D6))
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                when (e.key) {
                    Key.DirectionLeft -> { controller.leftHeld = down; true }
                    Key.DirectionRight -> { controller.rightHeld = down; true }
                    // held, the main key winds up a slingshot; it boosts only when she is not swinging
                    Key.Spacebar, Key.Enter -> { controller.keyHeld = down; if (down && !controller.swinging) controller.primary(); true }
                    Key.ShiftLeft, Key.ShiftRight -> { if (down) controller.dash(); true }
                    Key.Escape -> { if (down) controller.back(); true }
                    Key.P -> { if (down && controller.screen == Screen.Game) controller.togglePause(); true }
                    Key.R -> { if (down && controller.screen == Screen.Game) controller.restart(); true }
                    else -> false
                }
            },
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(controller) {
                // Touch or drag anywhere on the sky and she steers toward that finger. Every finger is
                // followed, not only the first: the one that touched down last steers, and when it lifts an
                // earlier one still down takes over. (Following only the first meant that a second thumb did
                // nothing, and nor did any new touch until every finger had left the screen.)
                val startX = HashMap<Long, Float>()
                val startY = HashMap<Long, Float>()
                val startAt = HashMap<Long, Long>()
                val flicked = HashSet<Long>()
                val order = ArrayList<Long>() // fingers that are down, oldest first
                val worldX = { x: Float -> ((x - controller.viewOffsetX) / controller.viewScale).toDouble() }
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val id = change.id.value
                            if (change.pressed && id !in startAt) {
                                order += id
                                startX[id] = change.position.x; startY[id] = change.position.y; startAt[id] = change.uptimeMillis
                                runCatching { focus.requestFocus() }
                                continue
                            }
                            if (id !in startAt) continue // a mouse moving with no button down
                            // A quick sideways flick spends a stored dash in that direction. It is judged on
                            // every movement and once more as the finger lifts: a very fast flick can be over
                            // in two or three events, and the last of them is the lift itself.
                            val dx = change.position.x - startX.getValue(id)
                            val dy = change.position.y - startY.getValue(id)
                            if (id !in flicked && !controller.swinging && change.uptimeMillis - startAt.getValue(id) < FLICK_MS && abs(dx) > 40.dp.toPx() && abs(dx) > 1.4f * abs(dy)) {
                                flicked += id
                                if (controller.hud.dash > 0) controller.dash(if (dx > 0) 1 else -1)
                            }
                            if (!change.pressed) { order.remove(id); startX.remove(id); startY.remove(id); startAt.remove(id); flicked.remove(id) }
                        }
                        // a finger the browser took away without saying so is no longer down
                        if (order.size > event.changes.size) order.retainAll { id -> event.changes.any { it.id.value == id && it.pressed } }
                        val steering = order.lastOrNull()?.let { id -> event.changes.firstOrNull { it.id.value == id } }
                        controller.pointerX = steering?.let { worldX(it.position.x) }
                        controller.pointerHeld = order.isNotEmpty()
                    }
                }
            },
        ) {
            controller.frame // read: redraw every frame
            DebugCount.draws++
            DebugCount.view = "${size.width.toInt()}x${size.height.toInt()}"
            try {
                drawGame(controller, art, text)
                DebugCount.finished++
            } catch (e: Throwable) {
                // which step failed, then (once) which kinds of drawing this device cannot do at all
                val stage = RenderDebug.stage
                if (DebugCount.selfTest == null) DebugCount.selfTest = runCatching { drawingSelfTest(art, text) }.getOrElse { "self-test could not run: $it" }
                if (!reportProblem("draw ($stage) ${DebugCount.selfTest}", e)) throw e
            }
        }
        // The in-run HUD stays inside the safe area. The menus fill the whole window instead: their
        // scrolling content runs behind the status and navigation bars and pads itself (see Menu.kt).
        if (!RenderDebug.off(RenderDebug.HUD)) Box(Modifier.fillMaxSize()) {
            when (controller.screen) {
                Screen.Game -> {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { Hud(controller, art, touchControls) }
                    // (outside the safe area: its scrim runs under the system bars)
                    RunOverlays(controller, art)
                }
                Screen.Menu -> MainMenu(controller, art, touchControls)
                Screen.Shop -> ShopScreen(controller, art)
                Screen.Journal -> JournalScreen(controller, art)
                Screen.Scores -> ScoresScreen(controller, art)
                Screen.Minis -> MiniGamesScreen(controller, art)
                Screen.Settings -> SettingsScreen(controller, art)
            }
        }
    }
}

/** A sideways movement counts as a flick (a dash) only if it happens within this long of the finger touching down. */
private const val FLICK_MS = 300L
