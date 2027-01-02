package app.skybounce.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.skybounce.game.GameController
import app.skybounce.game.Overlay
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clipToBounds
import org.jetbrains.compose.resources.imageResource
import skybounce.shared.generated.resources.Res
import skybounce.shared.generated.resources.allDrawableResources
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
import app.skybounce.render.PAINTINGS
import app.skybounce.render.RenderDebug
import app.skybounce.render.SkyLettering
import app.skybounce.render.Textures
import app.skybounce.render.Unpacked
import app.skybounce.render.drawGame
import app.skybounce.render.drawingSelfTest
import app.skybounce.render.SkyShelf
import app.skybounce.render.rememberGameArt
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import app.skybounce.platform.colourBars
import app.skybounce.platform.safeArea

/**
 * The whole game. Where pictures are downloaded (the web) it waits behind [LoadingScreen] until
 * every one has arrived and been decoded, so nobody plays a sky with pictures missing. In the apps the same
 * screen covers the decoding and the game's first, slow frames.
 */
@Composable
fun GameScreen(
    controller: GameController = remember { GameController(createStore(), audio = createAudioOut()) },
    touchControls: Boolean = isTouchPlatform,
    /** False skips the loading screen where pictures ship inside the app: for offscreen rendering, which counts frames. */
    staged: Boolean = true,
) = SkyType { Staged(controller, touchControls, staged) }

/** The game behind its loading screen. */
@Composable
private fun Staged(controller: GameController, touchControls: Boolean, staged: Boolean) {
    if (artDownloads) {
        val download = remember { ArtDownload() }
        var round by remember { mutableStateOf(0) }
        LaunchedEffect(round) { download.run() }
        if (!download.finished) {
            // each picture is decoded as it arrives, while the others are still on their way
            for (file in download.arrived) if (Unpacked[file] == null && file !in PAINTINGS) key(file) { imageResource(file) }
            // the last tenth of the bar is what follows: the last few decoded, and the graphics card made ready
            LoadingScreen(0.9f * download.done / download.total.coerceAtLeast(1), download.failed) { round++ }
            return
        }
    }
    // Where pictures ship inside the app they are decoded the first time each is asked for, which is
    // a second or two of work for all of them: done in one go it is a frozen, empty window. Here they
    // are decoded a few to a frame behind the same loading screen, and the game then finds them ready.
    if (!artDownloads && staged) {
        val files = remember { Res.allDrawableResources.values - PAINTINGS.toSet() }
        var decoded by remember { mutableStateOf(0) }
        if (decoded < files.size) {
            for (i in 0 until decoded) key(i) { imageResource(files[i]) }
            LaunchedEffect(Unit) {
                while (decoded < files.size) { withFrameNanos { }; decoded = minOf(files.size, decoded + DECODE_PER_FRAME) }
            }
            LoadingScreen(decoded.toFloat() / files.size, failed = false) {}
            return
        }
    }
    // Decoding follows the download by a moment. Should a picture still be missing after a while,
    // ask for the whole set again: what has loaded comes straight back.
    var attempt by remember { mutableStateOf(0) }
    val art = key(attempt) { rememberGameArt() }
    if (!art.ready) {
        LaunchedEffect(attempt) { delay(DECODE_PATIENCE_MS); attempt++ }
        LoadingScreen(0.9f + 0.05f * art.all.count { it.width > 1 } / art.all.size.coerceAtLeast(1), failed = false) {}
        return
    }
    // The sky she starts under comes before the game does; the others are loaded as she nears them (see SkyShelf).
    if (staged) {
        val first = remember { controller.run.zoneIdOfSlot(0) }
        var skied by remember { mutableStateOf(SkyShelf[first] != null) }
        if (!skied) {
            LaunchedEffect(Unit) { withTimeoutOrNull(FIRST_SKY_PATIENCE_MS) { SkyShelf.fetch(first, pause = 0) }; skied = true }
            LoadingScreen(0.95f, failed = false) {}
            return
        }
    }
    LaunchedEffect(Unit) { SkyShelf.keep() }
    val window = LocalWindowInfo.current.containerSize
    val rehearsedAt = remember { window }
    if (artDownloads && staged) {
        val rehearsal = remember { Rehearsal(sparing = touchControls) }
        if (!rehearsal.finished) {
            RehearsalStage(rehearsal, art)
            LoadingScreen(0.95f + 0.05f * rehearsal.progress, failed = false) {}
            return
        }
    }
    // In the apps the game begins underneath the loading screen, which goes once it runs evenly (see Opening).
    var open by remember {
        if (!artDownloads) { Textures.sparing = touchControls; Textures.forget(); Textures.hurry = staged }
        mutableStateOf(artDownloads || !staged)
    }
    Game(controller, art, touchControls, rehearsedAt)
    if (!open) Opening { open = true }
}

/**
 * The end of the loading screen in the apps, laid over a game that has already begun. The first frames of the game are
 * slow ones: the menu is laid out for the first time and its pictures go to the graphics card. Shown, they are a stutter
 * in her first bounces. So this stays until the pictures are sent and [EVEN_FRAMES] in a row have come on time, or, on
 * a device too slow for that, for [OPENING_PATIENCE_NS].
 */
@Composable
private fun Opening(onOpen: () -> Unit) {
    LaunchedEffect(Unit) {
        try {
            var even = 0
            var first = 0L
            var last = 0L
            while (even < EVEN_FRAMES && last - first < OPENING_PATIENCE_NS) withFrameNanos { now ->
                if (first == 0L) first = now
                else even = if (Textures.idle && now - last < EVEN_FRAME_NS) even + 1 else 0
                last = now
            }
        } finally { Textures.hurry = false }
        onOpen()
    }
    // What is underneath cannot be touched yet. The bar stands still: with VoiceOver on, an iPhone goes through the whole
    // screen again for every change of its words, which would hold up the very frames that are being waited for.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }) {
        LoadingScreen(1f, failed = false) {}
    }
}

private const val DECODE_PATIENCE_MS = 10_000L
/** How long the first sky is waited for; after that the game begins under its open air alone. */
private const val FIRST_SKY_PATIENCE_MS = 8_000L
/** Pictures decoded per frame behind the loading screen, where they ship inside the app. */
private const val DECODE_PER_FRAME = 6
/** Frames in a row that must come on time before the loading screen goes, and how long after the last a frame still does (one and a half of a 60 Hz screen's). */
private const val EVEN_FRAMES = 8
private const val EVEN_FRAME_NS = 25_000_000L
private const val OPENING_PATIENCE_NS = 2_000_000_000L

/** The letter keys, for typing initials onto the Dash's board. */
private val LETTER_KEYS: Map<Key, Char> = listOf(
    Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M,
    Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z,
).mapIndexed { i, k -> k to ('A' + i) }.toMap()

/** How often the playfield has been drawn, for the web's debug view. */
private object DebugCount {
    var draws = 0
    var finished = 0
    var view = "?"
    var selfTest: String? = null
}

/** The colour along the top of a painted sky (0xRRGGBB), or null if its pixels cannot be read here. */
private fun skyTop(sky: ImageBitmap): Int? = runCatching {
    val row = sky.toPixelMap(0, sky.height / 40, sky.width, 1)
    var r = 0f; var g = 0f; var b = 0f
    for (x in 0 until row.width) { val c = row[x, 0]; r += c.red; g += c.green; b += c.blue }
    Color(r / row.width, g / row.width, b / row.width).toArgb() and 0xFFFFFF
}.getOrNull()

/** A full-bleed playfield with a compact HUD overlaid. */
@Composable
private fun Game(controller: GameController, art: GameArt, touchControls: Boolean, rehearsedAt: IntSize) {
    val text = rememberTextMeasurer(cacheSize = 160)
    SkyLettering.family = LocalTextStyle.current.fontFamily // what is written in the sky matches the menus
    val focus = remember { FocusRequester() }
    val held = remember { HashSet<Key>() }

    // The touch controls and status row cover the bottom of the screen; tell the renderer how much.
    val density = LocalDensity.current
    val bottomInset = safeArea().getBottom(density)
    controller.topInsetPx = safeArea().getTop(density).toFloat()
    controller.bottomReservePx = if (touchControls) with(density) { 174.dp.toPx() } + bottomInset else 0f

    // On the web a window of a new size is a new canvas, for which nothing is ready any more (see Rehearsal): once
    // the size has settled the rehearsal is gone through again, a moment a frame, whenever nobody is playing.
    var again by remember { mutableStateOf<Rehearsal?>(null) }
    var quiet by remember { mutableStateOf(true) }
    if (artDownloads) {
        val window = LocalWindowInfo.current.containerSize
        var readyFor by remember { mutableStateOf(rehearsedAt) }
        LaunchedEffect(window) {
            if (window == readyFor) return@LaunchedEffect
            Textures.forget()
            delay(RESIZE_SETTLES_MS)
            readyFor = window
            again = Rehearsal(sparing = touchControls)
        }
    }

    // Frame loop: wall-clock delta -> fixed-step simulation -> redraw.
    LaunchedEffect(controller) {
        var last = 0L
        var ticks = 0
        var barsFor = -1
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.0 else (now - last) / 1_000_000_000.0
                last = now
                try {
                    controller.frame(dt)
                } catch (e: Throwable) {
                    if (!reportProblem("frame", e)) throw e
                }
                quiet = controller.quiet
                // (a phone's browser paints its own bars, above and below the game: in the colour of this sky)
                if (artDownloads) controller.run.zoneId().let { zone -> if (zone != barsFor) { barsFor = zone; skyTop(art.airs[zone])?.let(::colourBars) } }
                if (again?.finished == true) again = null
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
    // The keys belong to the game. A button clicked with a mouse takes the keyboard's focus, and when it goes
    // (its card closes, a turn starts) the focus goes with it and no key does anything any more: with two
    // players, who have no sky to click, for the whole turn. So every time what is on screen changes, the
    // game takes the focus back.
    LaunchedEffect(controller.screen, controller.race, controller.overlay, controller.entryPlayer, controller.hud.status, controller.coach == null) {
        runCatching { focus.requestFocus() }
    }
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
                // a key that is held repeats; the keys below act once for each press
                val fresh = if (down) held.add(e.key) else { held.remove(e.key); false }
                // initials for the Dash's board: letters, backspace, and Enter to put them up
                if (controller.entryPlayer >= 0) {
                    if (down) when (e.key) {
                        Key.Backspace, Key.Delete -> controller.eraseInitial()
                        Key.Enter, Key.NumPadEnter -> { if (fresh) controller.confirmInitials() }
                        else -> LETTER_KEYS[e.key]?.let { if (fresh) controller.typeInitial(it) }
                    }
                    return@onPreviewKeyEvent true
                }
                // two players on one keyboard: A D W S on the left, the arrow keys on the right
                val second = controller.rival
                if (second != null && controller.screen == Screen.Game && controller.overlay == Overlay.None) {
                    val used = when (e.key) {
                        Key.A -> { controller.leftHeld = down; true }
                        Key.D -> { controller.rightHeld = down; true }
                        Key.W -> { if (fresh) controller.boost(); true }
                        Key.S -> { if (fresh) controller.dash(); true }
                        Key.DirectionLeft -> { second.leftHeld = down; true }
                        Key.DirectionRight -> { second.rightHeld = down; true }
                        Key.DirectionUp -> { if (fresh) second.boost(); true }
                        Key.DirectionDown -> { if (fresh) second.dash(); true }
                        Key.Spacebar, Key.Enter, Key.ShiftLeft, Key.ShiftRight, Key.R -> true // (nobody's key in a two-player turn)
                        else -> false
                    }
                    if (used) return@onPreviewKeyEvent true
                }
                when (e.key) {
                    Key.DirectionLeft -> { controller.leftHeld = down; true }
                    Key.DirectionRight -> { controller.rightHeld = down; true }
                    // held, the main key winds up a slingshot; it boosts only when she is not swinging
                    Key.Spacebar, Key.Enter -> { controller.keyHeld = down; if (down && !controller.swinging) controller.primary(held = !fresh); true }
                    Key.ShiftLeft, Key.ShiftRight -> { if (down) controller.dash(); true }
                    Key.Escape -> { if (down) controller.back(); true }
                    Key.P -> { if (down && controller.screen == Screen.Game) controller.togglePause(); true }
                    Key.R -> { if (down && controller.screen == Screen.Game) controller.restart(); true }
                    else -> false
                }
            },
    ) {
        // (first, so out of sight: the game's own sky is drawn over all of it)
        if (quiet) again?.let { RehearsalStage(it, art) }
        val second = controller.rival.takeIf { controller.screen == Screen.Game }
        if (second != null) {
            // two players: the same sky twice, side by side, each half following its own player
            Row(Modifier.fillMaxSize()) {
                for (half in listOf(controller, second)) {
                    Canvas(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                        controller.frame // read: redraw every frame
                        try {
                            drawGame(half, art, text)
                        } catch (e: Throwable) {
                            if (!reportProblem("draw (${RenderDebug.stage})", e)) throw e
                        }
                    }
                    if (half === controller) Box(Modifier.width(4.dp).fillMaxHeight().background(Color(0xFF23392F)))
                }
            }
        } else Canvas(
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
        if (!RenderDebug.off(RenderDebug.HUD)) BoxWithConstraints(Modifier.fillMaxSize()) {
            // a window with room for a menu beside her, not only over her
            val wide = maxWidth >= 900.dp && maxHeight >= 520.dp && maxWidth > maxHeight * 1.15f
            // on a big screen (a stand's, seen from a few steps back) everything grows with it
            val zoom = if (wide) minOf(maxWidth / 1280.dp, maxHeight / 760.dp).coerceIn(1f, 2.5f) else 1f
            val grown = LocalDensity.current.let { Density(it.density * zoom, it.fontScale) }
            CompositionLocalProvider(LocalWide provides wide, LocalWindowWidth provides maxWidth, LocalDensity provides grown) { when (controller.screen) {
                Screen.Game -> {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(safeArea())) { Hud(controller, art, touchControls) }
                    // (outside the safe area: its scrim runs under the system bars)
                    RunOverlays(controller, art)
                }
                Screen.Menu -> MainMenu(controller, art)
                Screen.Shop -> ShopScreen(controller, art)
                Screen.Journal -> JournalScreen(controller, art)
                Screen.Scores -> ScoresScreen(controller, art)
                Screen.Minis -> MiniGamesScreen(controller, art)
                Screen.Settings -> SettingsScreen(controller, art, touchControls)
                Screen.Dash -> DashScreen(controller, art, twoPlayers = !touchControls)
            } }
        }
    }
}

/** How long a window must keep its size before it is made ready again. */
private const val RESIZE_SETTLES_MS = 400L
/** A sideways movement counts as a flick (a dash) only if it happens within this long of the finger touching down. */
private const val FLICK_MS = 300L
