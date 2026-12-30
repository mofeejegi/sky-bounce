package app.skybounce

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.skybounce.platform.AudioOut
import app.skybounce.platform.CrowdWindow
import app.skybounce.platform.KeyValueStore
import app.skybounce.platform.SilentAudio
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import app.skybounce.core.PickupKind
import app.skybounce.core.BedType
import app.skybounce.core.Dash
import app.skybounce.core.DashPlace
import app.skybounce.core.RunStatus
import app.skybounce.core.SetPiece
import app.skybounce.core.TutorialStep
import app.skybounce.platform.Tilt
import app.skybounce.core.autopilot
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.core.Profile
import app.skybounce.game.Screen
import app.skybounce.game.Under
import app.skybounce.platform.MemoryStore
import app.skybounce.platform.PROFILE_KEY
import app.skybounce.render.drawBirdSheet
import app.skybounce.render.RenderDebug
import app.skybounce.ui.GameScreen
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File

/**
 * Everything the scene has to do between two pictures waits here and is done on the thread that draws them, as in a real
 * window. (Left to itself, a scene without a window works on whichever thread a picture was loaded on, which broke its
 * layout now and then on a busy machine.)
 */
private class OneThread : CoroutineDispatcher() {
    private val waiting = ConcurrentLinkedQueue<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }
    fun catchUp() { while (true) (waiting.poll() ?: return).run() }
}

/**
 * Renders the real game screen offscreen and writes PNGs, driven by the deterministic autopilot.
 * Used to check visuals without a window: `./gradlew :desktopApp:snapshots` -> desktopApp/build/snapshots.
 */
internal class Shot(
    val out: File, widthDp: Int, heightDp: Int, touch: Boolean, best: Int = 0, private val density: Float = 2f,
    /** Where the game's sound goes: nowhere, unless the film is recording it. */
    audio: AudioOut = SilentAudio,
    /** Drawn over the game, in the same scene: the title on the cover. */
    overlay: (@Composable () -> Unit)? = null,
    /** Edits the saved profile the shot starts from (stars, upgrades, colours, unlocked worlds). */
    profile: Profile.() -> Unit = {},
    /** True starts the game as it is started for a stand at an event. */
    event: Boolean = false,
    /** Where the boards are kept, for two games that share one. */
    store: KeyValueStore = MemoryStore(hashMapOf(PROFILE_KEY to Profile().apply { this.best[0] = best; tutorial = true; profile() }.encode())),
    /** The leaderboard's window, as the web has one. */
    crowd: CrowdWindow? = null,
) {
    // a fixed clock (15 Nov 2026) so the daily sky and dates in the shots do not change from day to day
    val controller = GameController(
        store,
        now = { 20772L * 86400 + 3600 },
        audio = audio,
        event = event,
        crowd = crowd,
    )
    private val thread = OneThread()
    private val scene = ImageComposeScene((widthDp * density).toInt(), (heightDp * density).toInt(), Density(density), coroutineContext = thread) {
        Box(Modifier.fillMaxSize()) {
            GameScreen(controller, touchControls = touch, staged = false)
            overlay?.invoke()
        }
    }
    private var nanos = 0L
    private fun draw(): org.jetbrains.skia.Image { thread.catchUp(); return scene.render(nanos) }
    private var step = 0

    /** One frame of the scripted pilot's input. */
    fun input() {
        if (controller.demo || controller.run.status != RunStatus.Playing) return
        val input = autopilot(controller.run, step++)
        controller.buttonSteer = if (input.steer > 0.3) 1 else if (input.steer < -0.3) -1 else 0
        if (input.rescue) controller.primary()
        if (input.dash) controller.dash()
        controller.keyHeld = input.hold
    }

    /** One more frame at 60 fps, as a picture: what the film is made of. */
    fun frame(auto: Boolean = true): org.jetbrains.skia.Image {
        if (auto) input()
        nanos += 16_666_667L
        return draw()
    }

    /** Advances [frames] rendered frames at 60 fps; the autopilot plays when [auto] is true. */
    fun run(frames: Int, auto: Boolean = true, until: (() -> Boolean)? = null) {
        repeat(frames) {
            if (until != null && until()) return
            if (auto) input()
            nanos += 16_666_667L
            draw()
        }
    }

    /** Plays [frames] frames without drawing them: for getting through a long turn in a moment. */
    fun skip(frames: Int, auto: Boolean = true, until: (() -> Boolean)? = null) {
        repeat(frames) {
            if (until != null && until()) return
            if (auto) input()
            controller.frame(1.0 / 60)
        }
        run(8, auto) // (a few drawn ones, so that everything on screen has caught up)
    }

    /** Places the player just above a level, as if it had been reached, to capture a zone quickly. */
    fun teleport(level: Int) {
        val run = controller.run
        if (controller.demo || run.status != RunStatus.Playing) controller.play(false)
        run.topLevel = level
        run.maintainWindow()
        val bed = run.platforms.first { it.i == level }
        run.player.x = bed.x; run.player.y = bed.y - 70; run.player.vx = 0.0; run.player.vy = -380.0
        run.prevPlayer.x = bed.x; run.prevPlayer.y = bed.y - 70
        run.peak = maxOf(run.peak, level * run.cfg.gap / 10 + 7)
        controller.scene.cam = (-level * run.cfg.gap).toFloat()
    }

    fun save(name: String) {
        nanos += 16_666_667L
        val image = draw()
        val file = File(out, "$name.png")
        file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote ${file.name} ${image.width}x${image.height}")
    }

    /** Captures [count] crops around the player, [every] frames apart, side by side in one image. */
    fun strip(name: String, count: Int, every: Int, cropW: Int = 300, cropH: Int = 380, auto: Boolean = true) {
        val surface = Surface.makeRasterN32Premul(cropW * count, cropH)
        repeat(count) { i ->
            run(every, auto)
            nanos += 16_666_667L
            val image = draw()
            val k = controller.viewScale
            val cx = controller.viewOffsetX + controller.playerX * k
            val cy = (controller.playerY - controller.scene.cam + controller.focusY) * k
            surface.canvas.drawImageRect(
                image, Rect.makeXYWH(cx - cropW / 2f, cy - cropH / 2f, cropW.toFloat(), cropH.toFloat()),
                Rect.makeXYWH(i * cropW.toFloat(), 0f, cropW.toFloat(), cropH.toFloat()),
            )
        }
        val file = File(out, "$name.png")
        file.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote ${file.name}")
    }

    /** Captures [count] crops, [every] frames apart, in rows of [cols]: round her across the sky, and round the world height [at] up it. */
    fun grid(name: String, count: Int, every: Int, cols: Int = 9, cropW: Int = 400, cropH: Int = 560, auto: Boolean = true, at: () -> Float) {
        val surface = Surface.makeRasterN32Premul(cropW * cols, cropH * ((count + cols - 1) / cols))
        repeat(count) { i ->
            run(every - 1, auto)
            val image = frame(auto)
            val k = controller.viewScale
            val cx = controller.viewOffsetX + controller.scene.displayX * k
            val cy = (at() - controller.scene.cam + controller.focusY) * k
            surface.canvas.drawImageRect(
                image, Rect.makeXYWH(cx - cropW / 2f, cy - cropH / 2f, cropW.toFloat(), cropH.toFloat()),
                Rect.makeXYWH((i % cols) * cropW.toFloat(), (i / cols) * cropH.toFloat(), cropW.toFloat(), cropH.toFloat()),
            )
        }
        val file = File(out, "$name.png")
        file.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote ${file.name}")
    }

    /** Captures [count] crops around a point given in view units, [every] frames apart, side by side in one image. */
    fun stripAt(name: String, count: Int, every: Int, cropW: Int, cropH: Int, at: () -> Pair<Float, Float>?) {
        val surface = Surface.makeRasterN32Premul(cropW * count, cropH)
        repeat(count) { i ->
            run(every)
            nanos += 16_666_667L
            val image = draw()
            val (vx, vy) = at() ?: return@repeat
            val k = controller.viewScale
            surface.canvas.drawImageRect(
                image, Rect.makeXYWH(vx * k - cropW / 2f, vy * k - cropH / 2f, cropW.toFloat(), cropH.toFloat()),
                Rect.makeXYWH(i * cropW.toFloat(), 0f, cropW.toFloat(), cropH.toFloat()),
            )
        }
        val file = File(out, "$name.png")
        file.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote ${file.name}")
    }

    /** Captures [count] whole frames, [every] frames apart, side by side at half size: a hint's motion at a glance. */
    fun film(name: String, count: Int, every: Int, auto: Boolean = false) {
        var surface: Surface? = null
        repeat(count) { i ->
            run(every - 1, auto)
            nanos += 16_666_667L
            val image = draw()
            val w = image.width / 2f; val h = image.height / 2f
            val s = surface ?: Surface.makeRasterN32Premul((w * count).toInt(), h.toInt()).also { surface = it }
            s.canvas.drawImageRect(image, Rect.makeXYWH(0f, 0f, image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(i * w, 0f, w, h))
        }
        val file = File(out, "$name.png")
        file.writeBytes(surface!!.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote ${file.name}")
    }

    fun close() = scene.close()

    /** A click of the mouse at a place in the window, in dp, and a key going down or up. */
    @OptIn(ExperimentalComposeUiApi::class)
    /** Presses the mouse at a place and keeps it down for [frames] frames before letting go. */
    fun hold(x: Float, y: Float, frames: Int, whileDown: () -> Unit = {}) {
        val at = Offset(x * density, y * density)
        scene.sendPointerEvent(PointerEventType.Move, at); run(1, auto = false)
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); run(frames, auto = false)
        whileDown()
        scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary); run(20, auto = false)
    }

    fun click(x: Float, y: Float) {
        val at = Offset(x * density, y * density)
        scene.sendPointerEvent(PointerEventType.Move, at); run(1, auto = false)
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); run(2, auto = false)
        scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary)
    }

    @OptIn(InternalComposeUiApi::class)
    fun key(key: Key, down: Boolean) { scene.sendKeyEvent(KeyEvent(key, if (down) KeyEventType.KeyDown else KeyEventType.KeyUp)) }
}

/**
 * Times the game's own frame work (simulation, scene update, draw recording and CPU rasterising)
 * over a scripted run, with and without the character and scarf. Not a device frame rate: it is a
 * relative cost that does not depend on an emulator. `./gradlew :desktopApp:snapshots -Pbench`.
 */
private fun bench(out: File) {
    for ((label, skip) in listOf("warm-up" to 0, "everything" to 0, "no character/scarf" to RenderDebug.PLAYER, "everything" to 0, "no character/scarf" to RenderDebug.PLAYER, "no stars/pickups" to RenderDebug.PICKUPS, "everything" to 0)) {
        RenderDebug.skip = skip
        val shot = Shot(out, 390, 844, touch = true)
        shot.controller.play(false)
        shot.run(120)
        val start = System.nanoTime()
        shot.run(1200)
        val ms = (System.nanoTime() - start) / 1e6 / 1200
        println("bench %-20s %.3f ms per frame".format(label, ms))
        shot.close()
    }
    RenderDebug.skip = 0
    // the same stretch of the chase with the Keeper drawn and not drawn: what his rig (seventeen sprites a frame) costs
    for ((label, skip) in listOf("chase, he is drawn" to 0, "chase, not drawn" to RenderDebug.FIEND, "chase, he is drawn" to 0, "chase, not drawn" to RenderDebug.FIEND)) {
        RenderDebug.skip = skip
        val shot = Shot(out, 390, 844, touch = true)
        shot.controller.play(false)
        shot.teleport(381)
        shot.run(90)
        var frames = 0
        val start = System.nanoTime()
        while (frames < 360 && shot.controller.run.status == RunStatus.Playing) { shot.run(1); frames++ }
        val ms = (System.nanoTime() - start) / 1e6 / maxOf(1, frames)
        println("bench %-20s %.3f ms per frame over %d frames, chasing %b".format(label, ms, frames, shot.controller.run.chasing))
        shot.close()
    }
    RenderDebug.skip = 0
}

/**
 * Clean frames for the Game Off entry's cover (`node gameoff/cover.mjs` cuts a slice from each): every
 * world in a keyboard window, so with no touch buttons, a few landings up and on her way up from one.
 */
private fun coverShots(out: File) {
    for (w in 0 until Profile.WORLDS) Shot(out, 390, 844, touch = false, profile = { worlds = 0b111111; world = w }).apply {
        controller.play(false)
        run(900, until = { controller.run.topLevel >= 6 && controller.run.player.vy < -260 })
        run(5); save("cover_world_$w")
        close()
    }
}

/** The first-time tutorial: every step's card, on a phone and in a keyboard window, and the menu that offers it. */
private fun tutorialShots(out: File) {
    // (the snapshot machine has no motion sensor: pretend it has one, as a phone does, so the card offers the choice)
    Tilt.pretend = true
    Shot(out, 390, 844, touch = true, profile = { tutorial = false }).apply {
        run(20, auto = false); save("tutorial_0_menu")
        controller.play(false) // a new player's first PLAY is the lesson
        // nobody touching: the thumb shows the gesture half a second in. One showing of it, then a still mid-slide
        run(36, auto = false); film("tutorial_1_steer_film", 8, 26)
        run(52, auto = false); save("tutorial_1_steer")
        // what the hint costs: the same idle scene drawn with it showing, and with it sent away (a held key hides it and steers nothing)
        val timed = { frames: Int -> val from = System.nanoTime(); run(frames, auto = false); (System.nanoTime() - from) / 1e6 / frames }
        run(144, auto = false) // warm
        val shown = timed(288)
        controller.keyHeld = true; run(20, auto = false)
        val hidden = timed(288)
        controller.keyHeld = false
        println("tutorial hint: ${"%.2f".format(shown)} ms a frame with the thumb showing, ${"%.2f".format(hidden)} ms without")
        // the other way to steer, chosen on the card: a held phone leans toward the next trampoline
        controller.toggleTilt(); run(100, auto = false); film("tutorial_1b_tilt_film", 5, 20); save("tutorial_1b_tilt")
        controller.toggleTilt()
        run(900, until = { controller.coach?.step == TutorialStep.Perfect }); run(40); save("tutorial_2_perfect")
        run(1500, until = { controller.coach?.step == TutorialStep.Boost })
        controller.buttonSteer = 0 // the pilot lets go: the hint only shows while nobody is steering
        run(32, auto = false); film("tutorial_3_boost_film", 6, 8); run(62, auto = false); save("tutorial_3_boost")
        // falling in the practice sky: the clouds carry her back
        controller.buttonSteer = 1
        run(600, auto = false, until = { controller.run.fallDepth >= 2 && controller.run.player.vy > 0 }); run(30, auto = false); controller.buttonSteer = 0; run(12, auto = false); save("tutorial_3b_carried_back")
        run(30, auto = false); controller.primary()
        run(600, auto = false, until = { controller.coach?.step == TutorialStep.Dash })
        // the flick first (it is over in a blink, so the film is frame by frame), then the button on the next showing
        run(36, auto = false); film("tutorial_4_dash_film", 6, 5); save("tutorial_4_dash_flick")
        run(88, auto = false); save("tutorial_4_dash")
        controller.dash(1); run(70); save("tutorial_5_fall")
        controller.finishTutorial(); run(60); save("tutorial_6_first_run")
        println("tutorial done=${controller.profile.tutorial} coach=${controller.coach}")
        close()
    }
    Tilt.pretend = false
    Shot(out, 900, 700, touch = false, profile = { tutorial = false }).apply {
        controller.play(false)
        run(60); save("tutorial_desktop_1_steer")
        run(900, until = { controller.coach?.step == TutorialStep.Perfect })
        run(1500, until = { controller.coach?.step == TutorialStep.Boost }); run(30); save("tutorial_desktop_3_boost")
        close()
    }
}

/** The way from one world to the next (-Ponly=space): the menu of a world that is still shut, the result cards before and after it opens, and Space itself. */
private fun spaceShots(out: File) {
    for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("small", 320, 568), Triple("wide", 1280, 720))) {
        fun menu(world: Int, tag: String, profile: Profile.() -> Unit) = Shot(out, w, h, touch = name != "wide", best = 5120, profile = { stars = 640; climbed[0] = 5400; profile() }).apply {
            run(20, auto = false)
            if (name != "wide") click(30f + (w - 60f) / 6 * (world + 0.5f), if (name == "small") 328f else 340f)
            run(30, auto = false); save("space_menu_${tag}_$name"); close()
        }
        menu(1, "shut") {}
        menu(1, "open") { worlds = 0b11; world = 1; climbed[0] = 8000; climbed[1] = 1300; best[1] = 1300 }
        for ((tag, so) in listOf("on" to 1200, "opens" to 7990)) Shot(out, w, h, touch = name != "wide", best = 212, profile = { climbed[0] = so; stars = 300 }).apply {
            controller.play(false); skip(600)
            skip(6000, auto = false, until = { controller.overlay is Overlay.GameOver }); run(120, auto = false); save("space_card_${tag}_$name"); close()
        }
    }
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = 1 }).apply {
        controller.play(false); run(200); save("space_1_start")
        for ((k, level) in listOf(1, 10, 100, 180, 300, 540).withIndex()) { teleport(level); run(70); save("space_${k + 2}_$level") }
        controller.open(Screen.Dash); controller.chooseDashWorld(1); run(30, auto = false); save("space_dash_menu")
        controller.playRace(1, world = 1); skip(60 * 40); save("space_dash"); close()
    }
}

/** The card at the end of a run (-Ponly=result, or one size: result_small), on a phone, in a phone's browser, on a small phone and in a window: short of the best, near it, past it, and with everything on it that it can have. */
private fun resultShots(out: File, only: List<String>?) {
    for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("browser", 390, 664), Triple("small", 320, 568), Triple("wide", 1280, 720))) {
        if (only != null && "result" !in only && "result_$name" !in only) continue
        fun card(tag: String, level: Int, daily: Boolean = false, noBoost: Boolean = false, profile: Profile.() -> Unit) = Shot(out, w, h, touch = name != "wide", profile = { stars = 1240; profile() }).apply {
            if (noBoost) controller.toggleNoBoost()
            controller.play(daily); skip(420); if (!daily) teleport(level); skip(30)
            controller.run.balloon = 0; controller.run.player.y = controller.run.dangerLineY + 60
            skip(900, auto = false, until = { controller.overlay is Overlay.GameOver }); run(40, auto = false); save("result_${tag}_$name"); close()
        }
        card("1_first", 12) { climbed[0] = 0; stars = 0 }
        // (three missions well on their way: one height and one count of stars in a run, one height over all of them)
        fun Profile.midway() { slotIndex[0] = 45; slotIndex[1] = 46; slotIndex[2] = 44; slotProgress[2] = 3100; nextMission = 47 }
        card("2_far", 30) { best[0] = 2140; climbed[0] = 3100; midway() }
        card("3_close", 60) { best[0] = 731; climbed[0] = 4200; midway() }
        card("4_past", 60) { best[0] = 480; climbed[0] = 4200 }
        card("5_daily", 0, daily = true) { dailyDay = 20772; dailyBest = 320; streak = 3; streakDay = 20771; missionsDone = 7; worlds = 0b111111 }
        card("6_hard", 40, noBoost = true) { best[0] = 2140; bestNoBoost[0] = 505; worlds = 0b111111 }
        card("7_all", 60) { best[0] = 480; climbed[0] = 7900; missionsDone = 5 }
    }
}

/** The hard no-boost mode: its menu switch, a run without the boost button, the summary and the tagged scores. */
private fun noBoostShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 480, profile = {
        worlds = 0b11; stars = 320; bestNoBoost[0] = 212
        addScore(app.skybounce.core.ScoreEntry(480, 0, 20770, false)); addScore(app.skybounce.core.ScoreEntry(212, 0, 20771, false, true))
        addScore(app.skybounce.core.ScoreEntry(350, 1, 20771, true, true))
    }).apply {
        controller.toggleNoBoost()
        run(20, auto = false); save("noboost_1_menu")
        controller.play(false)
        run(200); save("noboost_2_run")
        println("no-boost run: boost allowed=${controller.run.cfg.boost}, rescue events possible=${controller.run.useRescue()}")
        run(4000, until = { controller.run.status == RunStatus.Over }); run(1200, auto = false, until = { controller.run.status == RunStatus.Over }); run(20, auto = false); save("noboost_3_summary")
        controller.open(Screen.Scores); run(10, auto = false); save("noboost_4_scores")
        close()
    }
}

/**
 * The live background art in motion, as filmstrips: for each of a few sights, the first time it is in
 * plain view, eight frames four apart around it. And the menu over a dark sky, for its title.
 */
private fun lifeShots(out: File) {
    val wanted = linkedMapOf(0 to "swallows", 2 to "hawk", 1 to "kite", 3 to "paraglider", 6 to "geese", 4 to "airship")
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        var guard = 0
        while (wanted.isNotEmpty() && guard++ < 40 && controller.run.status == RunStatus.Playing) {
            run(900, until = { controller.scene.sights.any { it.id in wanted && it.inView > 0.6f } })
            val s = controller.scene.sights.firstOrNull { it.id in wanted && it.inView > 0.6f } ?: continue
            val name = wanted.remove(s.id)!!
            stripAt("life_$name", count = 8, every = 4, cropW = 300, cropH = 260) { Pair(s.x, s.y) }
            if (controller.run.topLevel > 150 && wanted.keys.any { it == 6 || it == 4 }) teleport(360) // on to the Drift Gardens for the geese and the airship
        }
        save("life_view")
        println("life strips not captured: ${wanted.values}")
        close()
    }
    // Steering the other way: she is drifting right, and from the first frame of this strip the player
    // steers left. Ten frames, one apart: she should start to turn at once, while still carried right.
    Shot(out, 390, 844, touch = false, density = 4f).apply {
        controller.play(false)
        run(40, auto = false)
        controller.buttonSteer = 1
        run(26, auto = false)
        println("before the reversal: facing ${controller.scene.face}, sideways speed ${controller.run.player.vx.toInt()}")
        controller.buttonSteer = -1
        strip("anim_turn_at_once", count = 10, every = 1, cropW = 260, cropH = 330, auto = false)
        println("ten frames later: facing ${controller.scene.face}, sideways speed ${controller.run.player.vx.toInt()}")
        close()
    }
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = 2 }).apply {
        run(30, auto = false); save("menu_title_moon")
        close()
    }
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = 3 }).apply {
        run(30, auto = false); save("menu_title_mars")
        close()
    }
}

/** The meteor shower, background life in three zones, and the journal's list of sights. (The slingshot run is switched off for now.) */
private fun stageShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        teleport(125); run(260); save("set_6_meteors_a")
        run(1500, until = { controller.scene.bouncedOn(Under.Rock) }); strip("anim_meteor_bounce", count = 10, every = 3, cropW = 380, cropH = 460)
        run(240); save("set_6_meteors_b")
        run(4000, until = { controller.run.topLevel >= 167 || controller.run.status != RunStatus.Playing }); run(10); save("set_6_meteors_c")
        println("meteor shower: top level ${controller.run.topLevel}, status ${controller.run.status}")
        close()
    }
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        run(2400, until = { (controller.scene.sights.maxOfOrNull { it.inView } ?: 0f) > 1.3f }); save("sight_1_lowlands")
        // A sight belongs to the cloud layer: over the next two seconds of play it must move on screen by
        // its own drift plus exactly what a mid-distance cloud moves when the view moves.
        controller.scene.sights.firstOrNull()?.let { s ->
            val y0 = s.y; val cam0 = controller.scene.cam; val age0 = s.age
            run(120)
            val own = s.vy * (s.age - age0)
            println("sight layer: view moved ${controller.scene.cam - cam0}, sight moved ${s.y - y0 - own}, a 0.45 cloud moves ${-(controller.scene.cam - cam0) * 0.45f}")
        }
        run(3000, until = { controller.scene.sights.count { it.inView > 0.4f } >= 3 || controller.run.status != RunStatus.Playing }); save("sight_1c_several")
        println("in the sky together: ${controller.scene.sights.size}, in plain view ${controller.scene.sights.count { it.inView > 0.4f }}")
        teleport(875); run(60)
        run(3000, until = { (controller.scene.sights.maxOfOrNull { it.inView } ?: 0f) > 1.3f && controller.run.zoneId() == 6 }); save("sight_2_moonward")
        close()
    }
    // Europa's ice crystals and a sight there, with the journal's list after it
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = 5; sights = 0b1000_0001_0010_0000_0101L }).apply {
        controller.play(false)
        run(2400, until = { (controller.scene.sights.maxOfOrNull { it.inView } ?: 0f) > 1.3f }); save("sight_2b_europa")
        println("spotted so far: ${controller.profile.sightCount}")
        controller.back(); run(10, auto = false)
        controller.open(Screen.Journal); run(10, auto = false); save("sight_3_journal")
        close()
    }
}

/** The first sky from the ground to its gate, upright and wide, and the clouds in the light of the other skies: for its layers, its clouds and its light. */
private fun skyShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        run(30, auto = false); save("sky_phone_0_menu")
        controller.play(false); run(50); save("sky_phone_1_start")
        run(170); save("sky_phone_2_first")
        for ((n, level) in listOf(20, 60, 120, 165).withIndex()) { teleport(level); run(70); save("sky_phone_${n + 3}_level$level") }
        close()
    }
    Shot(out, 1280, 720, touch = false, density = 1.5f, best = 212).apply {
        run(30, auto = false); save("sky_wide_0_menu")
        controller.play(false); run(50); save("sky_wide_1_start")
        for ((n, level) in listOf(14, 90).withIndex()) { teleport(level); run(70); save("sky_wide_${n + 2}_level$level") }
        close()
    }
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        for ((name, level) in listOf("canopy" to 260, "gardens" to 435, "wildblue" to 610)) { teleport(level); run(70); save("sky_light_$name") }
        close()
    }
    for ((name, w) in listOf("mars" to 3, "jupiter" to 4, "europa" to 5)) Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = w }).apply {
        controller.play(false); run(200); save("sky_light_$name")
        close()
    }
}

/** How long a frame of the first sky takes to draw, near the ground and high up, upright and wide (drawn by the processor, so only for comparing one version with another). */
private fun skySpeed(out: File) {
    for ((name, w, h) in listOf(Triple("upright", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = w < h, density = if (w < h) 2f else 1.5f, best = 212).apply {
        controller.play(false); run(40)
        for (level in listOf(3, 60, 150)) {
            teleport(level); run(30)
            val times = List(2) { teleport(level); run(5); val t0 = System.nanoTime(); run(80); (System.nanoTime() - t0) / 80 / 1e6 }
            fun without(part: Int): Double {
                RenderDebug.skip = part; teleport(level); run(5)
                val t0 = System.nanoTime(); run(80)
                RenderDebug.skip = 0
                return times.min() - (System.nanoTime() - t0) / 80 / 1e6
            }
            println("frame time, $name, level $level: ${"%.1f".format(times.min())} ms, of which the scenery ${"%.1f".format(without(RenderDebug.BACKDROP))} and the clouds ${"%.1f".format(without(RenderDebug.CLOUDS))}; she takes ${"%.1f".format(without(RenderDebug.PLAYER))}")
        }
        close()
    }
}

/** The slimmed HUD: a plain run, a charged bounce as lightning round her, a fall with its meter, a desktop window, and the whole menu with the aim-dots switch. */
private fun hudShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        run(6); save("hud_0_start")
        run(200); save("hud_1_plain")
        controller.run.charged = 2
        run(8); strip("anim_hud_charge", count = 6, every = 3, cropW = 300, cropH = 300)
        save("hud_2_charged")
        controller.run.charged = 0
        run(900, auto = false, until = { controller.run.fallDepth >= 2 }); run(4, auto = false); save("hud_3_falling")
        close()
    }
    Shot(out, 900, 700, touch = false, best = 212).apply {
        controller.play(false)
        run(200); controller.run.charged = 1; run(10); save("hud_4_desktop")
        close()
    }
    // what the lightning costs: the same 600 frames with no charge and with three charges held
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        run(200)
        fun timed(charges: Int): Double {
            val t0 = System.nanoTime()
            for (i in 0 until 600) { controller.run.charged = charges; run(1) }
            return (System.nanoTime() - t0) / 600 / 1e6
        }
        timed(0); timed(3)
        val plain = listOf(timed(0), timed(0), timed(0)).min()
        val lit = listOf(timed(3), timed(3), timed(3)).min()
        println("frame time: ${"%.3f".format(plain)} ms plain, ${"%.3f".format(lit)} ms with three charges of lightning (best of three runs of 600 frames)")
        close()
    }
    // the lightning against a night sky (the Moon), with three charges
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; world = 2 }).apply {
        controller.play(false)
        run(160); controller.run.charged = 3
        run(6); strip("anim_hud_charge_night", count = 6, every = 2, cropW = 300, cropH = 300)
        close()
    }
    Shot(out, 390, 1500, touch = true, best = 212).apply {
        run(10, auto = false); save("hud_5_menu_aim_off")
        controller.open(Screen.Settings); run(10, auto = false); save("hud_6_settings")
        controller.toggleAim(); run(10, auto = false); save("hud_6b_settings_aim_on"); controller.open(Screen.Menu)
        controller.play(false); run(160); save("hud_7_aim_on_in_run")
        close()
    }
}

/** The seesaw puzzle: at rest, riding the high end down, the rock in the air, the throw, and the top; then a wide night view. */
private fun seesawShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        val run = controller.run
        teleport(287); run(50); save("seesaw_1_resting")
        val s = run.seesaws.first { it.level == 287 }
        run(900, until = { s.ride != 0 }); strip("anim_seesaw_ride", count = 10, every = 2, cropW = 390, cropH = 420)
        run(900, until = { s.rockFly }); run(30); save("seesaw_2_rock_up")
        run(900, until = { s.rockRide || s.thrownAt > 0 }); strip("anim_seesaw_throw", count = 10, every = 2, cropW = 390, cropH = 520)
        save("seesaw_3_thrown")
        run(3600, until = { run.topLevel >= 287 + s.gap || run.status != RunStatus.Playing }); run(20); save("seesaw_4_top")
        println("seesaw: gap ${s.gap}, rock air ${s.flight}, quality ${s.quality}, top level ${run.topLevel}, status ${run.status}")
        close()
    }
    Shot(out, 1100, 720, touch = false, best = 212, profile = { worlds = 0b111111; world = 2 }).apply {
        controller.play(false)
        teleport(287); run(50)
        val s = controller.run.seesaws.first { it.level == 287 }
        run(900, until = { s.rockFly }); run(40); save("seesaw_5_moon_wide")
        close()
    }
}

/** The mini-games: the menu entry, the list, one beaten by the pilot, the list with what was beaten, one lost, and the chase. */
private fun miniShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        run(10, auto = false); save("mini_0_menu")
        controller.open(Screen.Minis); run(10, auto = false); save("mini_1_list")
        controller.playMini(MiniGame.Springs); run(40); save("mini_2_springs_start")
        run(6000, until = { controller.overlay is Overlay.MiniOver }); run(10, auto = false); save("mini_3_springs_result")
        println("springs: ${controller.overlay}, status ${controller.run.status}, level ${controller.run.topLevel}")
        controller.open(Screen.Minis); run(10, auto = false); save("mini_4_list_best")
        controller.playMini(MiniGame.Meteors); run(30)
        run(3000, auto = false, until = { controller.overlay is Overlay.MiniOver }); run(10, auto = false); save("mini_5_meteors_lost")
        println("meteors: ${controller.overlay}")
        controller.restart(); run(20); println("again: mini ${controller.mini}, level ${controller.run.topLevel}, overlay ${controller.overlay}")
        controller.playMini(MiniGame.Chase)
        run(9000, until = { controller.overlay is Overlay.MiniOver }); run(10, auto = false); save("mini_6_chase_result")
        println("chase: ${controller.overlay}")
        controller.back(); run(10, auto = false); println("back: screen ${controller.screen}, mini ${controller.mini}")
        close()
    }
}

/**
 * Every menu screen, on an upright phone and in a wide window, for judging them side by side: with a
 * save that has been played for a while, so that nothing is at its empty first state.
 */
private fun menuShots(out: File) {
    val played: Profile.() -> Unit = {
        stars = 1840; lifetimeStars = 5210; missionsDone = 7; worlds = 0b00011; best[1] = 640; runs = 58; totalClimb = 48210
        keepsakes = 0b1011; sights = 0b1101101; upgrades[0] = 1; scarves = 0b11; furthest[0] = 1; miniLevel[0] = 8; miniLevel[1] = 4; miniBest[3] = 1660
        dailyDay = 20772; dailyBest = 388; streak = 3; bestStreak = 5; streakDay = 20772
        for (k in 0..4) addScore(app.skybounce.core.ScoreEntry(2140 - k * 310, k % 2, 20770L - k, k == 2, k == 3))
    }
    for ((name, w, h, touch) in listOf(listOf("phone", 390, 844, true), listOf("wide", 1280, 800, false), listOf("tall", 390, 1500, true))) {
        Shot(out, w as Int, h as Int, touch as Boolean, best = 2140, profile = played).apply {
            for (e in listOf("MOF" to 1109, "KAY" to 982, "ADA" to 847, "TOB" to 640)) controller.board.add(e.first, e.second)
            run(24, auto = false); save("menu_${name}_main")
            for (s in listOf(Screen.Dash, Screen.Minis, Screen.Shop, Screen.Journal, Screen.Scores, Screen.Settings)) {
                if (name == "tall" && s != Screen.Dash) continue
                controller.open(s); run(24, auto = false); save("menu_${name}_${s.name.lowercase()}")
            }
            if (name != "tall") {
                controller.play(false); skip(60 * 6); controller.togglePause(); run(10, auto = false); save("menu_${name}_paused")
                controller.togglePause(); skip(60 * 90, auto = false, until = { controller.overlay is Overlay.GameOver }); run(10, auto = false); save("menu_${name}_summary")
            }
            close()
        }
    }
    // the sizes in between and at the edges (-Ponly=sizes draws just these):
    sizeShots(out)
}

/** The main menu and the Dash at sizes a menu can go wrong at: the desktop's own first window, a small phone, a short laptop, and a dark sky. */
private fun sizeShots(out: File) {
    Shot(out, 560, 900, touch = false, best = 212).apply { run(20, auto = false); save("menu_window_main"); controller.open(Screen.Dash); run(10, auto = false); save("menu_window_dash"); close() }
    Shot(out, 1920, 1080, touch = false, density = 1f).apply { run(20, auto = false); save("menu_big_main"); controller.open(Screen.Dash); run(10, auto = false); save("menu_big_dash"); controller.playRace(2); run(60, auto = false); save("menu_big_race"); close() }
    Shot(out, 340, 640, touch = true).apply { run(20, auto = false); save("menu_small_main"); controller.open(Screen.Dash); run(10, auto = false); save("menu_small_dash"); close() }
    Shot(out, 1100, 620, touch = false).apply { run(20, auto = false); save("menu_short_main"); controller.open(Screen.Dash); run(10, auto = false); save("menu_short_dash"); close() }
    Shot(out, 1280, 800, touch = false, best = 2140, profile = { worlds = 0b111; world = 2 }).apply { run(20, auto = false); save("menu_moon_main"); controller.open(Screen.Scores); run(10, auto = false); save("menu_moon_scores"); close() }
}

/** The keyboard after a mouse click (-Ponly=keys runs just this). */
private fun keyCheck(out: File) {
    // A turn started with the mouse, as at a stand: the keys must still be the players' afterwards, for the
    // whole of it and for the initials. (A clicked button takes the keyboard's focus with it when it goes.)
    Shot(out, 1280, 800, touch = false).apply {
        controller.open(Screen.Dash); run(20, auto = false)
        // (the button's place depends on the board under it, so it is looked for down the card's right half)
        for (y in 280..420 step 20) if (controller.race == null) { click(1120f, y.toFloat()); run(3, auto = false) }
        val second = checkNotNull(controller.rival) { "a click on 2 players did not start a turn" }
        run(200, auto = false)
        key(Key.A, true); key(Key.DirectionRight, true); run(3, auto = false)
        check(controller.leftHeld && second.rightHeld) { "after a mouse click the two players' keys do nothing: ${controller.leftHeld}, ${second.rightHeld}" }
        key(Key.A, false); key(Key.DirectionRight, false)
        check(!controller.leftHeld && !second.rightHeld) { "a key let go is still held" }
        key(Key.P, true); key(Key.P, false); run(3, auto = false)
        check(controller.run.status == RunStatus.Paused) { "P does not pause" }
        println("keys after a mouse click: both players steer, and P pauses")
        close()
    }
}

/** What goes on the Dash's board, and what takes it off (-Ponly=board runs just this). */
private fun boardCheck(out: File) {
    // at a stand too, a turn that is asked for initials waits for them; gone BACK from without a letter, it leaves no row and no ghost
    Shot(out, 1280, 800, touch = false, event = true).apply {
        fun turn() { controller.playRace(1); skip(60 * 95, until = { controller.overlay is Overlay.DashOver }); check(controller.entryPlayer == 0) { "a turn of ${controller.run.score} m is not asked for initials" } }
        turn(); run(5, auto = false); save("board_0_asked")
        controller.confirmInitials()
        check(controller.entryPlayer == 0 && controller.board.entries.isEmpty()) { "no letters went on the board as ${controller.board.encode()}" }
        skip(60 * 40, auto = false)
        check(controller.overlay is Overlay.DashOver && controller.entryPlayer == 0) { "left alone, the card did not wait for its initials: ${controller.screen}" }
        controller.back()
        check(controller.screen == Screen.Dash && controller.board.entries.isEmpty()) { "after going back: ${controller.screen}, board ${controller.board.encode()}" }
        // letters begun are somebody's: that turn is kept
        turn(); controller.typeInitial('M'); controller.typeInitial('O')
        controller.back()
        check(controller.board.entries.map { it.name } == listOf("MO")) { "after two letters and going back: ${controller.board.encode()}" }
        // and a turn can be left off on purpose
        turn(); controller.skipInitials(); run(10, auto = false); save("board_1_skipped")
        check(controller.board.entries.size == 1 && controller.entryPlayer < 0) { "a skipped turn is on the board: ${controller.board.encode()}" }
        println("initials: a walk-away leaves no row, two letters do, and Skip does not")
        close()
    }
    // the board is cleared by holding, not by a click or two
    Shot(out, 1280, 800, touch = false).apply {
        for (e in listOf("MOF" to 1109, "KAY" to 982, "ADA" to 847)) controller.board.add(e.first, e.second)
        controller.open(Screen.Dash); run(20, auto = false); save("board_2_start")
        repeat(4) { click(CLEAR_X, CLEAR_Y); run(4, auto = false) }
        hold(CLEAR_X, CLEAR_Y, 90) { save("board_3_holding") }
        check(controller.board.entries.size == 3) { "clicks or half a hold cleared the board" }
        hold(CLEAR_X, CLEAR_Y, 170)
        check(controller.board.entries.isEmpty()) { "a full hold did not clear the board" }
        save("board_4_cleared")
        println("clear: four clicks and half a hold leave the board alone, a full hold clears it")
        close()
    }
    // the leaderboard's window hears of a turn from its count to its signed rows, and is opened from the start screen
    class Heard : CrowdWindow { val said = ArrayList<String>(); var opened = 0; override fun open() { opened++ }; override fun show(state: String) { said += state } }
    val heard = Heard()
    Shot(out, 1280, 800, touch = false, event = true, crowd = heard).apply {
        controller.board.add("MOF", 1109)
        controller.boardVersion; controller.chooseDashWorld(1); controller.chooseDashWorld(0); run(20, auto = false); save("board_6_crowd_button")
        check("\"phase\":\"idle\",\"world\":0,\"board\":\"MOF:1109\",\"heights\":[]" in heard.said.last()) { "idle: ${heard.said.last()}" }
        click(CROWD_X, CROWD_Y); run(4, auto = false)
        check(heard.opened == 1) { "Open leaderboard was pressed ${heard.opened} times" }
        controller.playRace(2); run(30, auto = false)
        check("\"phase\":\"count\"" in heard.said.last() && "\"scarves\":[\"#ec9a36\", \"#2fa7b4\"]" in heard.said.last()) { "count: ${heard.said.last()}" }
        skip(60 * 20)
        val before = heard.said.size
        skip(60 * 10 - 8)
        check(heard.said.size - before in 10..101) { "ten seconds of a turn were told in ${heard.said.size - before} messages" }
        check("\"phase\":\"play\"" in heard.said.last() && "\"left\":${controller.raceSeconds}" in heard.said.last()) { "play: ${heard.said.last()}" }
        skip(60 * 95, until = { controller.overlay is Overlay.DashOver })
        while (controller.entryPlayer >= 0) { "PLA".forEach { controller.typeInitial(it) }; controller.confirmInitials() }
        run(12, auto = false)
        check("\"phase\":\"over\"" in heard.said.last() && "\"places\":${controller.places.toList()}" in heard.said.last()) { "over: ${heard.said.last()}" }
        println("crowd: ${heard.said.last()}")
        close()
    }
    // two windows of the game on one browser's storage: neither writes over the other's turn
    val shared = MemoryStore()
    val one = Shot(out, 1280, 800, touch = false, event = true, store = shared); val two = Shot(out, 1280, 800, touch = false, event = true, store = shared)
    for ((shot, name) in listOf(one to "ONE", two to "TWO")) shot.apply {
        controller.playRace(1); skip(60 * 95, until = { controller.overlay is Overlay.DashOver })
        name.forEach { controller.typeInitial(it) }; controller.confirmInitials()
    }
    check(two.controller.board.entries.map { it.name }.toSet() == setOf("ONE", "TWO")) { "two windows' board: ${two.controller.board.encode()}" }
    println("two windows: ${two.controller.board.encode()}")
    one.close(); two.close()
    Shot(out, 340, 640, touch = true).apply { controller.playRace(1); skip(60 * 95, until = { controller.overlay is Overlay.DashOver }); controller.typeInitial('M'); run(5, auto = false); save("board_5_small"); close() }
}
/** Where "Hold to clear" is on the Dash's start screen in a window of 1280 x 800. */
private const val CLEAR_X = 1177f
private const val CLEAR_Y = 554f
/** And "Open leaderboard", beside it, where the board has one row. */
private const val CROWD_X = 1044f
private const val CROWD_Y = 586f

/**
 * The wait after a fall in the Dash: she is held still over her trampoline for [Dash.HOLD] seconds of the
 * run's clock, whatever is pressed, and then let go; with two players only the one who fell waits.
 * Then the same where there are no trampolines: over a balloon, a hoop and a rock.
 */
private fun holdCheck(out: File) {
    Shot(out, 1280, 800, touch = false).apply {
        controller.open(Screen.Dash); controller.playRace(2)
        val other = controller.rival!!
        val run = controller.run
        skip(60 * 12)
        controller.buttonSteer = 1
        skip(60 * 20, auto = false, until = { controller.raceHold > 0f })
        check(controller.raceHold > Dash.HOLD - 0.1) { "she never fell, or was not held: ${controller.raceHold}" }
        val began = run.clock; val top = run.topLevel; val y = run.player.y; val otherBounces = other.run.bounces
        controller.boost(); controller.dash(1)
        run(45, auto = false); save("dash_hold")
        check(run.player.y == y && controller.raceHold > 1f && controller.raceHold < 1.5f) { "moved while held: ${run.player.y} from $y, ${controller.raceHold} s left" }
        skip(60 * 5, auto = false, until = { controller.raceHold <= 0f })
        val held = run.clock - began
        check(held > Dash.HOLD - 0.03 && held < Dash.HOLD + 0.2) { "held for $held s" }
        run(20, auto = false)
        check(run.player.y > y && other.raceHold == 0f && other.run.bounces > otherBounces) { "not let go, or the other player waited too (${other.run.bounces - otherBounces} bounces)" }
        println("fall in the Dash: held for ${(held * 100).toInt() / 100.0} s at level $top with the clock running; the other player made ${other.run.bounces - otherBounces} bounces meanwhile")
        close()
    }
    for (kind in listOf(SetPiece.Balloons, SetPiece.Hoops, SetPiece.Meteors)) Shot(out, 390, 844, touch = true).apply {
        controller.open(Screen.Dash); controller.playRace(1)
        skip(60 * 4)
        val run = controller.run
        val piece = (0 until 20).first { run.pieceKind(it) == kind }
        run.configure(Dash.config(0).copy(startLevel = run.pieceFirstLevel(piece) + 6)); run.start()
        run(20, auto = false)
        controller.clearInput() // (the pilot's last key: nobody steers from here on)
        run.player.x = 25.0; run.player.y = -(run.topLevel - 1.5) * run.cfg.gap; run.player.vx = 0.0; run.player.vy = 300.0
        skip(60 * 3, auto = false, until = { controller.raceHold > 0f })
        run(60, auto = false); save("dash_hold_${kind.name.lowercase()}")
        val bounces = run.bounces
        skip(60 * 3, auto = false, until = { run.bounces > bounces })
        check(run.bounces > bounces && controller.raceHold == 0f) { "let go over $kind, she came down on nothing" }
        run(8, auto = false); save("dash_hold_${kind.name.lowercase()}_off")
        close()
    }
}

/** The wind outside a gale (-Ponly=wind): in every world, faint and strong, on a phone and in a window, and as it turns round. */
private fun windShots(out: File) {
    class Case(val name: String, val world: Int, val level: Int, val wind: Double, val wide: Boolean = false)
    val cases = listOf(
        Case("earth", 0, 30, 30.0), Case("earth_window", 0, 30, 30.0, wide = true), Case("earth_high", 0, 700, 85.0), Case("earth_stars", 0, 1075, 85.0),
        Case("moon", 2, 30, 30.0), Case("mars", 3, 6, 45.0), Case("jupiter", 4, 6, 85.0), Case("jupiter_window", 4, 6, 85.0, wide = true), Case("europa", 5, 30, 30.0),
    )
    for (c in cases) Shot(out, if (c.wide) 1280 else 390, if (c.wide) 720 else 844, touch = !c.wide, best = 212, profile = { worlds = 0b111111; world = c.world }).apply {
        controller.play(false)
        val run = controller.run
        run.configure(run.cfg.copy(startLevel = c.level)); run.start()
        skip(1500, until = { run.balloon = 1; kotlin.math.abs(controller.scene.breeze) > c.wind && run.topLevel > c.level + 2 && run.player.vy < 0 }); save("wind_${c.name}")
        println("wind ${c.name}: ${run.wind.toInt()} at level ${run.topLevel}")
        close()
    }
    // twelve moments a third of a second apart, as the wind dies down and turns round
    Shot(out, 390, 844, touch = true, profile = { worlds = 0b111111; world = 4 }).apply {
        controller.play(false)
        skip(1500, until = { controller.run.balloon = 1; controller.scene.breeze > 60f && controller.run.topLevel > 3 })
        strip("wind_turns", count = 12, every = 20, cropW = 360, cropH = 620)
        close()
    }
}

/**
 * The Gale (-Ponly=gale; galeplay, galewide, galestrips and galeworlds are its parts): the calm before it, a gust as it arrives, a
 * full throw, a sail tearing, and the cloud on top; then a gust in every world, and high above Earth.
 */
private fun galeShots(out: File, only: List<String>?) {
    fun want(group: String) = only == null || "gale" in only || "gale$group" in only
    for ((name, w, h) in listOf(Triple("play", 390, 844), Triple("wide", 1280, 720))) if (want(name)) Shot(out, w, h, touch = name == "play").apply {
        controller.playMini(MiniGame.Gale)
        val run = controller.run
        val air = controller.scene.air
        run(200, until = { run.gales.isNotEmpty() && run.time > 1.2 }); save("gale_${name}_1_calm")
        skip(1200, until = { air.hitT < 0.1f }); save("gale_${name}_2_arrives")
        run(400, until = { controller.scene.bouncedOn(Under.Sail) && run.galeRide > 0 }); save("gale_${name}_3_full"); run(4); save("gale_${name}_4_struck"); run(10); save("gale_${name}_5_torn"); run(14); save("gale_${name}_6_thrown")
        skip(2400, until = { run.balloon = 1; run.galeRide > 1 || run.topLevel > 330 }); save("gale_${name}_7_ride") // (the pilot is caught when it falls)
        skip(6000, until = { run.balloon = 1; run.topLevel >= run.gales.first().last }); run(30); save("gale_${name}_8_cloud")
        run(300, until = { controller.overlay is Overlay.MiniOver }); save("gale_${name}_9_card")
        println("gale $name: ${controller.overlay}, level ${run.topLevel}")
        close()
    }
    // a landing on a full sail and on a slack one, close up: she presses it in, is thrown, and it tears
    if (want("strips")) for (full in listOf(true, false)) Shot(out, 390, 844, touch = false, density = 4f).apply {
        controller.playMini(MiniGame.Gale)
        val run = controller.run
        skip(3000, until = {
            val g = run.gales.firstOrNull()
            val s = g?.sails?.flatten()?.filter { it.tornAt < 0 && it.y > run.player.y && it.y < run.player.y + 60 && kotlin.math.abs(it.x - run.player.x) < 40 }?.minByOrNull { it.y }
            run.time > 4 && run.player.vy > 250 && s != null && (s.fill > 0.6) == full && run.player.x in 150.0..600.0
        })
        strip("gale_strip_${if (full) "full" else "slack"}", count = 16, every = 2, cropW = 760, cropH = 620)
        close()
    }
    if (want("worlds")) for (world in 0 until Profile.WORLDS) for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name == "phone", profile = { worlds = 0b111111; this.world = world }).apply {
        controller.playMini(MiniGame.Gale)
        val run = controller.run
        run(2) // (drawn, so that the view knows how wide it is)
        skip(3000, until = { controller.scene.air.front > 0.6f && run.topLevel > 312 }); save("gale_world_${world}_$name")
        close()
    }
    // the hardest of a run: the sails are few and small, and the wind is at its strongest
    if (want("hardest")) for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name == "phone").apply {
        controller.stepMini(MiniGame.Gale, 6); controller.playMini(MiniGame.Gale)
        val run = controller.run
        run(2)
        skip(3000, until = { run.balloon = 1; controller.scene.air.front > 0.6f && run.topLevel > 312 }); save("gale_hardest_$name")
        println("gale hardest: level ${run.gales.first().hard}, she is at ${run.topLevel}")
        close()
    }
    // the later ones of a run from Earth, at dusk and up among the stars, and the first with motion reduced
    if (want("high")) for ((name, from, still) in listOf(Triple("dusk", 656, false), Triple("stars", 1091, false), Triple("still", 308, true))) Shot(out, 1280, 720, touch = false).apply {
        controller.play(false)
        val run = controller.run
        run.configure(run.cfg.copy(startLevel = from)); run.start()
        skip(3000, until = { run.balloon = 1; controller.scene.reducedMotion = still; controller.scene.air.front > 0.6f && run.topLevel > from + 3 }); save("gale_high_$name")
        println("gale $name: ${run.gales.map { "${it.first}-${it.last} level ${it.hard}" }}, she is at ${run.topLevel}")
        close()
    }
}

/** The hailstorm: the warning, the stones, the mist in the thermal, a smash, and a hit with a balloon and without; then every world, and the Dash. */
private fun hailShots(out: File, only: List<String>?) {
    fun want(group: String) = only == null || "hail" in only || "hail$group" in only
    /** Steers her round what is coming down, as well as the pilot can: she is carried through by balloons if it is not enough. */
    fun Shot.on(frames: Int, until: (() -> Boolean)? = null) = skip(frames, until = {
        controller.run.let { if (it.balloon == 0) it.balloon = 1; if (it.support < it.topLevel) it.topLevel = it.support } // (dropped to the cloud: the pilot starts again from there)
        until?.invoke() == true
    })
    fun Shot.near(within: Double): Boolean = controller.run.let { r -> r.hail?.let { h -> r.hailstones(h, r.time).any { !r.hailBroken(it) && kotlin.math.hypot(r.hailX(h, it) - r.player.x, r.hailY(h, it, r.time) - r.player.y) < within } } == true }
    if (want("play")) for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name == "phone").apply {
        controller.playMini(MiniGame.Hail)
        val run = controller.run
        on(1200, until = { run.hail != null }); on(45); save("hail_${name}_1_warning")
        on(130); save("hail_${name}_2_first")
        on(240); save("hail_${name}_3_storm")
        on(900, until = { near(60.0) }); run.dash = 1; controller.dash(); run(5); save("hail_${name}_4_dash")
        on(6000, until = { run.inMist(run.player.y) }); run(35); save("hail_${name}_5_mist")
        run(300, until = { controller.overlay is Overlay.MiniOver }); save("hail_${name}_6_card")
        println("hail $name: ${controller.overlay}, level ${run.topLevel}")
        close()
    }
    if (want("worlds")) for (world in 0 until Profile.WORLDS) Shot(out, 390, 844, touch = true, profile = { worlds = 0b111111; this.world = world }).apply {
        controller.playMini(MiniGame.Hail)
        val run = controller.run
        on(2400, until = { run.topLevel >= 180 }); save("hail_world_${world}_storm")
        on(4800, until = { run.inMist(run.player.y) }); run(40); save("hail_world_${world}_mist")
        close()
    }
    if (want("hit")) Shot(out, 390, 844, touch = true).apply { // hit with a balloon, then without
        controller.playMini(MiniGame.Hail)
        val run = controller.run
        /** Bounces her on one trampoline, and slides her under the next stone. */
        fun under(until: () -> Boolean) = skip(3000, auto = false, until = {
            val next = run.hail?.let { h -> run.hailstones(h, run.time).filter { !run.hailBroken(it) && run.hailY(h, it, run.time) < run.player.y }.minByOrNull { -run.hailY(h, it, run.time) }?.let { run.hailX(h, it) } }
            val bed = run.platforms.firstOrNull { it.i == run.support }
            if (bed != null) run.player.x = (next ?: bed.x).coerceIn(bed.x - 40, bed.x + 40)
            until()
        })
        on(1200, until = { run.topLevel >= 176 }); on(400, until = { run.stunned == 0.0 }); run.balloon = 1
        run.dash = 1; run.rescue = true
        under { run.balloon == 0 }; run(7, auto = false); save("hail_hit_0_balloon")
        println("hail balloon: ${run.balloon} balloons, stunned ${run.stunned}")
        under { run.stunned > 0 }; run(8, auto = false); save("hail_hit_1_white")
        run(30, auto = false, until = { !controller.scene.white }); run(3, auto = false); save("hail_hit_2_herself"); run.balloon = 1; run(60, auto = false)
        run(300, auto = false, until = { run.stunned == 0.0 }); run.rescue = true; run(7, auto = false); save("hail_hit_3_back")
        println("hail hit: ${run.status}, stunned ${run.stunned}")
        close()
    }
    if (want("hit")) Shot(out, 1280, 720, touch = false).apply { // the same on a keyboard's markers
        controller.playMini(MiniGame.Hail)
        val run = controller.run
        on(1200, until = { run.stunned > 0 }); run.dash = 1; run.rescue = true; run(40, auto = false); run(30, auto = false, until = { controller.scene.white }); run(2, auto = false); save("hail_hit_5_keys")
        close()
    }
    if (want("shower")) for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name == "phone").apply { // the storm over zone 3's meteor shower
        controller.play(false)
        val run = controller.run
        run.configure(run.cfg.copy(startLevel = 467)); run.start()
        on(1200, until = { run.hail != null }); on(45); save("hail_shower_${name}_1_warning")
        on(2400, until = { run.topLevel >= 476 }); on(110); save("hail_shower_${name}_2_meteors")
        // (put just under its cloud, then through it, on the trampolines up to the next zone's entrance)
        run.topLevel = 510; run.support = 510; run.maintainWindow(); run.player.y = -511.0 * run.cfg.gap; run.player.vy = -300.0
        on(20); save("hail_shower_${name}_3_cloud")
        run.topLevel = 516; run.support = 516; run.maintainWindow(); run.player.y = -517.0 * run.cfg.gap; run.player.vy = -100.0; run.player.x = run.platforms.first { it.i == 517 }.x
        on(60); save("hail_shower_${name}_4_after")
        println("hail shower $name: ${run.status}, level ${run.topLevel}, storm passed ${run.hailPassed}")
        close()
    }
    if (want("dash")) for (world in listOf(0, 3)) Shot(out, 390, 844, touch = true).apply { // the Dash's second meteor shower
        controller.open(Screen.Dash); controller.playRace(1, world = world)
        skip(60 * 10, until = { controller.raceCount == 0 })
        val run = controller.run
        run.configure(Dash.config(world).copy(startLevel = Dash.HAIL.from - 1)); run.start()
        on(1200, until = { run.hail != null }); on(45); save("hail_dash${world}_1_warning")
        on(2400, until = { run.topLevel >= Dash.HAIL.floor }); on(110); save("hail_dash${world}_2_meteors")
        on(150); save("hail_dash${world}_3"); on(200); save("hail_dash${world}_4")
        on(2400, until = { run.topLevel >= Dash.HAIL.top - 4 }); for (i in 1..4) { on(9); save("hail_dash${world}_5_cloud$i") }
        close()
    }
    if (want("levels")) for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("small", 360, 640), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name != "wide").apply { // the pickers, then the storm at some levels
        controller.open(Screen.Minis); run(10, auto = false); save("hail_levels_${name}_1")
        for ((i, level) in listOf(0 to 8, 1 to 6, 2 to 3, 4 to 12)) controller.profile.miniLevel[i] = level
        controller.profile.miniBest[3] = 942
        controller.hailOverMeteors(true); for (game in MiniGame.entries) controller.stepMini(game, 9)
        run(10, auto = false); save("hail_levels_${name}_2")
        if (name == "phone") for (over in listOf(false, true)) for (level in listOf(2, 6, 10)) {
            controller.hailOverMeteors(over); controller.stepMini(MiniGame.Hail, level - controller.miniSettings.hail); controller.playMini(MiniGame.Hail)
            val run = controller.run
            on(2400, until = { run.topLevel >= (if (over) 477 else 180) }); save("hail_level_${if (over) "meteors_" else ""}$level")
        }
        close()
    }
}

/** The Keeper in the Dash: arriving over the launchers, close behind her, his net, and the card, for one player and for two; then the cloud where he gives up, and its seesaw. */
private fun huntShots(out: File) {
    for ((name, w, h) in listOf(Triple("phone", 390, 844), Triple("wide", 1280, 720))) Shot(out, w, h, touch = name == "phone").apply {
        controller.open(Screen.Dash); controller.playRace(1)
        val run = controller.run
        skip(60 * 80, until = { run.chasing || run.status != RunStatus.Playing })
        println("hunt $name: he came at ${run.clock} s, she is on level ${run.topLevel}, ${run.score} m")
        run(50); save("hunt_${name}_1_arrives")
        run(70); save("hunt_${name}_2_behind")
        // (she stops climbing and bounces on where she is: left alone, the wind up here blows her off)
        fun stay() { if (!run.held) run.platforms.firstOrNull { it.i == run.support }?.let { run.player.x = it.x } }
        run(1500, auto = false, until = { stay(); controller.scene.fiendNear > 0.45f || run.status != RunStatus.Playing }); save("hunt_${name}_3_close")
        run(1500, auto = false, until = { stay(); run.status != RunStatus.Playing }); run(60, auto = false); save("hunt_${name}_4_caught")
        println("hunt $name: caught ${controller.raceOut}, overlay ${controller.overlay}")
        run(200, auto = false, until = { controller.overlay is Overlay.DashOver }); run(20, auto = false); save("hunt_${name}_5_card")
        close()
    }
    Shot(out, 1280, 720, touch = false).apply {
        controller.open(Screen.Dash); controller.playRace(2)
        val other = controller.rival!!
        skip(60 * 80, until = { controller.run.chasing })
        run(60); save("hunt_two_1")
        run(60 * 12, until = { other.run.status != RunStatus.Playing }); run(70); save("hunt_two_2_one_caught")
        println("hunt two: caught ${controller.raceOut} and ${other.raceOut}, ${controller.raceSeconds} s left")
        skip(60 * 30, until = { controller.overlay is Overlay.DashOver }); run(10, auto = false); save("hunt_two_3_card")
        close()
    }
    val late = Dash.COURSE[Dash.SEESAW].let { it.offset + it.levels - 1 }
    Shot(out, 390, 844, touch = true).apply {
        controller.open(Screen.Dash); controller.playRace(1)
        skip(60 * 10, until = { controller.raceCount == 0 })
        val run = controller.run
        run.configure(Dash.config(0).copy(startLevel = late - 1)); run.start()
        skip(60 * 10, until = { run.chasing }); skip(60 * 10, until = { !run.chasing }); run(40); save("hunt_seesaw_1_he_gives_up")
        println("hunt seesaw: he chases ${run.chasing}, she is on level ${run.topLevel} of a cloud at $late, ${run.status}")
        run(150); save("hunt_seesaw_2")
        val s = run.seesaws.first()
        run(600, until = { run.topLevel > late }); save("hunt_seesaw_3_over")
        println("hunt seesaw: thrown up to level ${run.topLevel} at ${run.clock} s, ${run.status}, the rock ${s.rockSide}")
        close()
    }
}

/** The 90-Second Dash: its start screen, the count, a turn, the result and initials, the ghost, two players, and a stand's start. */
/**
 * The Dash's result card for a turn that ended in each part of the course: its comic scene at eight moments of its
 * loop, one row to a scene (`oops_scenes`), and whole cards on the screens that have the least and the most room.
 */
private fun oopsShots(out: File, only: List<String>?) {
    fun level(k: Int, up: Int) = Dash.COURSE[k].offset + up
    val ends = listOf(
        DashPlace.Trampolines to 22, DashPlace.Balloons to level(0, 3), DashPlace.Meteors to level(1, 4), DashPlace.Launchers to level(Dash.LAUNCHERS, 9),
        DashPlace.Seesaw to level(Dash.SEESAW, 12), DashPlace.Keeper to level(3, 2), DashPlace.Hail to level(4, 5), DashPlace.Hoops to level(2, 3),
    )
    /** Puts [c] on [level], with the clock about to run out, or the Keeper or the seesaw's rock about to have her. */
    fun put(c: GameController, place: DashPlace, level: Int) = c.run.run {
        val his = Dash.COURSE[Dash.KEEPER_FIELDS[0]].offset - Dash.KEEPER_RUN_UP
        configure(Dash.config(c.dashWorld).copy(startLevel = if (place == DashPlace.Keeper) his else level)); start()
        peak = (cfg.startLevel + 0.4) * cfg.gap / cfg.unitsPerMeter
        if (place == DashPlace.Seesaw) seesaws.single().let {
            it.rockFly = true; it.rockV = -200.0; it.rockH = 120.0
            player.x = it.x + it.rockSide * cfg.seesawRockAt * cfg.seesawHalf; player.y = -it.level * cfg.gap - 80.0; player.vx = 0.0; player.vy = 0.0
        } else if (place != DashPlace.Keeper) time = (Dash.SECONDS - 0.03) * cfg.tempo
        if (place == DashPlace.Hail) hailStruck = Dash.HAIL.top
    }
    fun Shot.finish(vararg at: Pair<DashPlace, Int>) {
        controller.playRace(at.size); skip(240, auto = false)
        val halves = listOfNotNull(controller, controller.rival)
        for ((half, e) in halves.zip(at.toList())) put(half, e.first, e.second)
        var frames = 0
        while (controller.overlay !is Overlay.DashOver) {
            // (she stays over the trampoline she is on until he comes)
            for ((half, e) in halves.zip(at.toList())) if (e.first == DashPlace.Keeper) half.run.let { r -> r.platforms.firstOrNull { it.i == r.cfg.startLevel }?.let { bed -> if (!r.held && r.status == RunStatus.Playing) r.player.x = bed.x } }
            controller.frame(1.0 / 60)
            check(frames++ < 60 * 30) { "a turn at ${at.toList()} did not end: ${controller.run.status}" }
        }
    }
    fun full(c: GameController) = repeat(10) { c.board.add("TOP", 1900 - it) }
    fun want(card: String) = only == null || "oops" in only || "oopscards" in only || "oops$card" in only
    if (only == null || "oops" in only || "oopsscenes" in only) {
        val cols = 8; val w = 372; val h = 210
        val sheet = Surface.makeRasterN32Premul(cols * w, ends.size * h)
        for ((row, e) in ends.withIndex()) Shot(out, 390, 844, touch = true, density = 1f, profile = { if (row % 2 == 1) { jackets = 0b111111; scarves = 0b11111111; jacket = 3; scarf = 2 } }).apply {
            full(controller); finish(e); run(6, auto = false)
            repeat(cols) { col -> run(if (col == 0) 24 else 34, auto = false); frame(auto = false).let { sheet.canvas.drawImageRect(it, Rect.makeXYWH(9f, SCENE_TOP, w.toFloat(), h.toFloat()), Rect.makeXYWH(col * w.toFloat(), row * h.toFloat(), w.toFloat(), h.toFloat())) } }
            println("${e.first}: ended at ${controller.racePlace}, ${controller.run.score} m, zone ${controller.raceZone}")
            check(controller.racePlace == e.first) { "a turn that ended at ${e.first} shows ${controller.racePlace}" }
            close()
        }
        File(out, "oops_scenes.png").writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
    // one scene alone, closely and all the way round, twelve moments to a sheet: `only=oops:Seesaw`, or `oops:Seesaw:3:200` for every third sixtieth of a second from the 200th
    for ((place, level) in ends) for (ask in only.orEmpty()) if (ask.startsWith("oops:$place")) {
        val (every, from) = ask.split(":").drop(2).map { it.toInt() }.let { (it.getOrNull(0) ?: 12) to (it.getOrNull(1) ?: 0) }
        val cols = 3; val rows = 4; val w = 372 * 2; val h = 210 * 2
        Shot(out, 390, 844, touch = true, density = 2f, profile = { if (place.ordinal % 2 == 0) { jackets = 0b111111; scarves = 0b11111111; jacket = 3; scarf = 2 } }).apply {
            full(controller); finish(place to level); run(from, auto = false)
            for (part in 1..(60 * 9 / (every * cols * rows)).coerceIn(1, if (from > 0) 1 else 4)) {
                val sheet = Surface.makeRasterN32Premul(cols * w, rows * h)
                repeat(cols * rows) { k -> frame(auto = false).let { sheet.canvas.drawImageRect(it, Rect.makeXYWH(18f, SCENE_TOP * 2f, w.toFloat(), h.toFloat()), Rect.makeXYWH(k % cols * w.toFloat(), k / cols * h.toFloat(), w.toFloat(), h.toFloat())) }; run(every - 1, auto = false) }
                File(out, "oops_${place}_${if (from > 0) "from$from" else part}.png").writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
            close()
        }
    }
    // the same as a film, thirty pictures a second for nine seconds: `only=oopsfilm:Seesaw`
    for ((place, level) in ends) if (only != null && "oopsfilm:$place" in only) Shot(out, 390, 844, touch = true, density = 2f, profile = { if (place.ordinal % 2 == 0) { jackets = 0b111111; scarves = 0b11111111; jacket = 3; scarf = 2 } }).apply {
        val to = File(out, "oopsfilm_$place").apply { deleteRecursively(); mkdirs() }; val one = Surface.makeRasterN32Premul(744, 420)
        full(controller); finish(place to level); run(12, auto = false)
        repeat(270) { k ->
            one.canvas.drawImageRect(frame(auto = false), Rect.makeXYWH(18f, SCENE_TOP * 2f, 744f, 420f), Rect.makeXYWH(0f, 0f, 744f, 420f)); run(1, auto = false)
            File(to, "${k.toString().padStart(3, '0')}.png").writeBytes(one.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        close()
    }
    if (want("plain")) Shot(out, 1280, 800, touch = false).apply { finish(ends[0]); run(150, auto = false); save("oops_plain"); close() }
    // the shower it hails over, hit by a stone in it and not: two endings
    if (only == null || "oops" in only || "oopshail" in only) for (hit in listOf(true, false)) Shot(out, 390, 844, touch = true).apply {
        full(controller); controller.playRace(1); skip(240, auto = false)
        put(controller, DashPlace.Hail, ends[6].second); if (!hit) controller.run.hailStruck = -1
        skip(60 * 5, auto = false, until = { controller.overlay is Overlay.DashOver }); run(130, auto = false); save("oops_hail_${if (hit) "hit" else "missed"}")
        check(controller.racePlace == if (hit) DashPlace.Hail else DashPlace.Meteors) { "hit $hit, and the card shows ${controller.racePlace}" }
        close()
    }
    run {
        for ((name, size) in listOf("phone" to (390 to 844), "small" to (340 to 640), "wide" to (1280 to 800), "land" to (844 to 390), "tablet" to (820 to 1180))) if (want(name)) Shot(out, size.first, size.second, touch = name != "wide").apply {
            finish(ends[4]); run(130, auto = false); save("oops_${name}_initials")
            controller.typeInitial('M'); controller.typeInitial('O'); run(5, auto = false)
            controller.confirmInitials(); run(20, auto = false); save("oops_${name}_board")
            close()
        }
        if (want("two")) Shot(out, 1280, 800, touch = false).apply {
            finish(ends[1], ends[7]); run(130, auto = false); save("oops_two_initials")
            while (controller.entryPlayer >= 0) { "PL".forEach { controller.typeInitial(it) }; controller.confirmInitials() }
            run(20, auto = false); save("oops_two_board"); close()
        }
    }
}
/** Where the scene is on the card of a 390 x 844 phone, for the sheet of all of them. */
private const val SCENE_TOP = 137f

private fun dashShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        run(10, auto = false); save("dash_0_menu")
        Shot(out, 390, 1500, touch = true, best = 212).apply { run(10, auto = false); save("dash_0_menu_whole"); close() }
        controller.open(Screen.Dash); run(10, auto = false); save("dash_1_start_touch")
        controller.playRace(1); run(60, auto = false); save("dash_2_count")
        skip(60 * 30); save("dash_3_turn")
        skip(60 * 90, until = { controller.overlay is Overlay.DashOver }); run(130, auto = false); save("dash_4_initials")
        println("dash 1p: ${controller.overlay}, entry ${controller.entryPlayer}, time ${controller.run.time}")
        "MOF".forEach { controller.typeInitial(it) }; run(5, auto = false); save("dash_5_typed")
        controller.confirmInitials(); run(10, auto = false); save("dash_6_board")
        println("dash board: ${controller.board.encode()}, places ${controller.places.toList()}")
        // (the pilot starts a third of a second late this time, so that she and the ghost are apart)
        controller.restart(); skip(200, auto = false); skip(60 * 9); save("dash_7_ghost")
        stripAt("dash_7_ghost_strip", 8, 5, 260, 300) { controller.ghost?.let { (controller.viewOffsetX / controller.viewScale + it.first) to (it.second - controller.scene.cam + controller.focusY) } }
        println("ghost at ${controller.ghost}, she at ${controller.run.player.x}, ${controller.run.player.y}")
        controller.togglePause(); run(10, auto = false); save("dash_8_paused"); controller.togglePause()
        controller.open(Screen.Dash); run(10, auto = false); save("dash_9_start_board")
        // another world: its own sky behind the start screen, an empty board of its own, and a turn under its gravity
        controller.chooseDashWorld(4); run(20, auto = false); save("dash_10_jupiter_start")
        println("jupiter: board ${controller.board.encode()}, world ${controller.dashWorld}")
        controller.playRace(1); skip(60 * 20); save("dash_11_jupiter_turn")
        controller.open(Screen.Menu); run(10, auto = false); save("dash_12_menu_after")
        println("menu after: preview world ${controller.run.cfg.startWorld}, profile world ${controller.profile.world}")
        close()
    }
    // started for a stand: the game opens on the Dash's start screen, BACK leads to the rest of the game, and the Dash's row pulses there
    Shot(out, 1280, 800, touch = false, event = true).apply {
        check(controller.screen == Screen.Dash) { "a stand's game opens on ${controller.screen}" }
        run(10, auto = false); save("dash_stand_0_start")
        check(controller.back() && controller.screen == Screen.Menu) { "BACK at a stand leads to ${controller.screen}" }
        run(45, auto = false); save("dash_stand_1_menu_pulse_a")
        run(45, auto = false); save("dash_stand_2_menu_pulse_b")
        println("stand start: opened on the Dash, back leads to ${controller.screen}")
        close()
    }
    keyCheck(out)
    boardCheck(out)
    // the loading screen where pictures ship inside the app, and the game that follows it
    run {
        var nanos = 0L
        val c = GameController(MemoryStore())
        val scene = ImageComposeScene(780, 1688, Density(2f)) { GameScreen(c, touchControls = true) }
        fun save(name: String) { File(out, "$name.png").writeBytes(scene.render(nanos).encodeToData(EncodedImageFormat.PNG)!!.bytes); println("wrote $name.png") }
        repeat(12) { nanos += 16_666_667L; scene.render(nanos) }
        save("dash_load_0")
        var frames = 12
        while (c.frame == 0L && frames < 600) { nanos += 16_666_667L; scene.render(nanos); frames++ }
        println("loading screen: the game drew its first frame after $frames frames")
        save("dash_load_1_covered") // (still behind the loading screen: see Opening in GameScreen.kt)
        repeat(30) { nanos += 16_666_667L; scene.render(nanos) }
        save("dash_load_2")
        scene.close()
    }
    Shot(out, 1280, 800, touch = false).apply {
        controller.open(Screen.Dash); run(10, auto = false); save("dash2_0_start")
        controller.playRace(2); run(90, auto = false); save("dash2_1_count")
        val second = controller.rival!!
        var step = 0
        fun both(frames: Int) = repeat(frames) {
            if (controller.overlay is Overlay.DashOver) return@repeat
            // the second player's pilot is a worse one: it plays every other frame
            if (second.run.status == RunStatus.Playing && step % 2 == 0) autopilot(second.run, step).let { second.buttonSteer = if (it.steer > 0.3) 1 else if (it.steer < -0.3) -1 else 0; if (it.rescue) second.boost() }
            step++
            input(); controller.frame(1.0 / 60)
        }
        both(60 * 25); run(8); save("dash2_2_turn")
        both(60 * 90); run(130, auto = false); save("dash2_3_result")
        println("dash 2p: ${controller.overlay}, entry ${controller.entryPlayer}, queue places ${controller.places.toList()}")
        while (controller.entryPlayer >= 0) { "PL".forEach { controller.typeInitial(it) }; controller.confirmInitials() }
        run(10, auto = false); save("dash2_4_board")
        println("dash 2p board: ${controller.board.encode()}")
        close()
    }
}

/** The launcher puzzle on the hoop run's cloud: at rest, as each trampoline is thrown up, the climb, and the top. */
private fun liftShots(out: File) {
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        val run = controller.run
        teleport(113); run(50); save("lift_1_resting")
        var seen = 0
        for (n in 1..3) {
            run(900, until = { run.lifts.count { it.t >= 0 } >= n })
            if (n == 1) strip("anim_lift_launch", count = 10, every = 3, cropW = 390, cropH = 520)
            run(18); save("lift_${n + 1}_up_$n"); seen = n
        }
        run(900, until = { controller.scene.bouncedOn(Under.Lift) }); strip("anim_lift_bounce", count = 10, every = 3, cropW = 390, cropH = 520)
        run(3600, until = { run.topLevel >= 113 + run.liftGapOf(113) || run.status != RunStatus.Playing }); run(20); save("lift_5_top")
        println("launcher puzzle: thrown up $seen, top level ${run.topLevel}, status ${run.status}")
        close()
    }
    // above 6,000 m, where the trampoline above is on the eighth level: all three up, on a phone
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        teleport(635); run(50)
        run(1800, until = { controller.run.lifts.count { it.level == 635 && it.t >= 0 } >= 3 }); run(24); save("lift_7_eight_levels")
        println("high puzzle: ${controller.run.liftGapOf(635)} levels")
        close()
    }
    // at night on the Moon, on a wide screen
    Shot(out, 1100, 720, touch = false, best = 212, profile = { worlds = 0b111111; world = 2 }).apply {
        controller.play(false)
        teleport(287); run(50)
        run(900, until = { controller.run.lifts.count { it.t >= 0 } >= 2 }); run(24); save("lift_6_moon_wide")
        close()
    }
}

/** The chase: the fiend arriving and bounding after her, closing in, catching her, a balloon bursting in his face, and beaten at the cloud. */
private fun chaseShots(out: File) {
    val base = 348 // the third zone of a run: the first with a chase
    fun Shot.fiendAt(): Pair<Float, Float> = controller.scene.let { (controller.viewOffsetX / controller.viewScale + it.fiendX) to (it.fiendY - it.cam + controller.focusY) }
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        teleport(base + 30)
        run(2000, until = { controller.run.chasing }); run(40); save("chase_1_start")
        run(110); save("chase_2_coming")
        // one of his bounds, frame by frame, and a longer look at several
        stripAt("anim_chase_bound", count = 14, every = 6, cropW = 300, cropH = 420, at = { fiendAt() })
        save("chase_3_behind")
        // she stops climbing (no steering): he closes in and catches her
        run(1500, auto = false, until = { controller.scene.fiendNear > 0.45f || controller.run.status != RunStatus.Playing }); save("chase_4_close")
        println("chase: gap ${controller.run.chaseGap}, status ${controller.run.status}, he is on ${controller.run.chaseFrom}, she bounced on ${controller.run.support}")
        run(1500, auto = false, until = { controller.run.status != RunStatus.Playing }); run(60, auto = false); save("chase_5_caught"); run(110, auto = false); save("chase_5b_results"); run(70, auto = false); save("chase_5d_results_later")
        println("chase ended: ${controller.run.status}, fiend ${controller.scene.fiendMode}")
        close()
    }
    // the catch close up, on a trampoline in the middle of the sky: the net coming down over her, and then
    // her struggling in its bag, frame by frame
    Shot(out, 390, 844, touch = false, best = 212, density = 3f).apply {
        controller.play(false)
        teleport(base + 46)
        fun herAt(): Pair<Float, Float> = controller.scene.let { (controller.viewOffsetX / controller.viewScale + it.displayX - it.fiendFace * 18f) to (it.displayY - 16f - it.cam + controller.focusY) }
        // (kept over her trampoline until he reaches her)
        repeat(1500) {
            if (controller.run.status == RunStatus.Playing) {
                controller.run.platforms.firstOrNull { it.i == base + 46 }?.let { controller.run.player.x = it.x; controller.run.player.vx = 0.0 }
                run(1, auto = false)
            }
        }
        stripAt("anim_chase_caught", count = 12, every = 2, cropW = 480, cropH = 520, at = { herAt() })
        run(20, auto = false); save("chase_5c_netted")
        stripAt("anim_chase_struggle", count = 12, every = 3, cropW = 480, cropH = 520, at = { herAt() })
        println("catch close up: ${controller.run.status}, fiend ${controller.scene.fiendMode}, capture ${controller.scene.capture}")
        close()
    }
    // carrying a safety balloon: it bursts in his face and he is thrown back; then the cloud, and he is beaten
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        teleport(base + 33)
        controller.run.balloon = 1
        run(3000, auto = false, until = { controller.run.chaseDazed || controller.run.status != RunStatus.Playing })
        run(5, auto = false); save("chase_6_pop")
        stripAt("anim_chase_dazed", count = 8, every = 6, cropW = 300, cropH = 420, at = { fiendAt() })
        teleport(base + 66)
        run(1800, until = { !controller.run.chasing || controller.run.status != RunStatus.Playing }); run(30); save("chase_7_escape")
        stripAt("anim_chase_beaten", count = 8, every = 12, cropW = 300, cropH = 420, at = { fiendAt() })
        println("escape: chasing ${controller.run.chasing}, status ${controller.run.status}, stars ${controller.run.starCount}")
        close()
    }
    // in the balloon field, and a jetpack leap when she is far ahead
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        teleport(base + 52)
        run(400, until = { controller.run.chasing && controller.run.chaseKind == 1 && controller.run.chaseT > 0.5 }); save("chase_8_balloons")
        teleport(base + 60)
        run(400, until = { controller.run.chaseJet && controller.run.chaseTo - controller.run.chaseFrom > 1 && controller.run.chaseT > 0.35 }); save("chase_8b_jetpack")
        stripAt("anim_chase_jet", count = 8, every = 6, cropW = 300, cropH = 420, at = { fiendAt() })
        close()
    }
    // against a dark sky: the chase on the Moon (the ninth zone of a run from Earth)
    Shot(out, 390, 844, touch = true, best = 212).apply {
        controller.play(false)
        val moon = controller.run.slotStartLevel(8)
        teleport(moon + 33)
        run(1500, auto = false, until = { controller.scene.fiendNear > 0.3f || controller.run.status != RunStatus.Playing }); save("chase_9_moon")
        close()
    }
    // a wide window
    Shot(out, 1100, 620, touch = false, best = 212).apply {
        controller.play(false)
        teleport(base + 33)
        run(150, auto = false); save("chase_10_wide"); run(110, auto = false); save("chase_10b_wide")
        close()
    }
}

/** The birds through a glide and a whole wing-beat, away from the game's own picture (-Ponly=birds runs just this). */
private fun birdSheet(out: File) {
    val k = 2f
    val scene = ImageComposeScene((1180 * k).toInt(), (1290 * k).toInt(), Density(1f)) {
        val art = app.skybounce.render.rememberGameArt()
        androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Color(0xFFE9D3A8))
            scale(k, k, androidx.compose.ui.geometry.Offset.Zero) { drawBirdSheet(art) }
        }
    }
    var image = scene.render(0L)
    repeat(40) { image = scene.render((it + 1) * 16_666_667L); Thread.sleep(25) } // the pictures are read a few at a time
    File(out, "birds.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("wrote birds.png")
    scene.close()
}

/**
 * The Keeper on his own, large, on a plain ground: his rig driven through one whole bound (the same
 * arc the rules give him, a row of frames [every] display frames apart, the mat as a line) and through
 * each of his acts. For checking his joints by eye, away from the game's own picture.
 */
private fun keeperSheet(out: File) {
    val rows = listOf("bound", "landing", "turn", "reach", "lunge", "jet", "dazed", "beaten", "catch")
    val cols = 14
    val cell = 150 // world units a frame
    val k = 2.4f
    val w = (cols * cell * k).toInt(); val h = (rows.size * cell * k).toInt()
    val scene = ImageComposeScene(w, h, Density(1f)) {
        val art = app.skybounce.render.rememberGameArt()
        androidx.compose.foundation.Canvas(androidx.compose.ui.Modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Color(0xFF7FA8B8))
            val g = 760f; val v = 565f; val gap = 115f
            val dur = v / g + kotlin.math.sqrt(2 * (v * v / (2 * g) - gap) / g)
            scale(k, k, androidx.compose.ui.geometry.Offset.Zero) {
                rows.forEachIndexed { r, row ->
                    val rig = app.skybounce.game.KeeperRig()
                    val bag = app.skybounce.game.NetBag()
                    val c = rig.cues
                    val sprungRow = row != "jet" && row != "beaten" && row != "catch" && row != "dazed"
                    val every = when (row) { "bound" -> 6; "landing" -> 1; "turn" -> 2; else -> 3 }
                    // a bound or two before the first frame, so that his joints have settled into the motion
                    var t = when (row) { "landing" -> dur - 0.12f; else -> 0f }
                    var clock = 0f
                    var dip = 0f
                    var turning = row != "turn" // (he starts by facing the other way)
                    var turn = if (turning) 1f else 0f
                    var squash = 0f
                    fun face() = if (turn < 0.5f) -1 else 1
                    // how far above his cell's ground line the middle of his body is drawn, less his standing height
                    // (how far his feet are above the mat, or below it; the height of a bound is drawn a third as high, to fit)
                    fun rise(): Float = if (!sprungRow) 26f else ((v * t - g * t * t / 2).let { if (t < dur / 2) it else it - gap } - dip).let { if (it > 0f && row != "landing") it * 0.35f else it }
                    fun stepTo(frames: Int) {
                        repeat(frames) {
                            clock += 1f / 60f
                            t += 1f / 60f
                            val sprung = row != "jet" && row != "beaten" && row != "catch"
                            if (sprung && t >= dur) t -= dur
                            c.t = t; c.left = dur - t; c.vy = -v + g * t
                            val height = v * t - g * t * t / 2
                            c.sprung = sprung && row != "dazed"; c.landing = sprung
                            // (as Scene.updateFiend has it, on a level mat that goes down 8 under him)
                            val rising = t < dur / 2
                            val on = sprung && !(row == "dazed" && rising)
                            val since = if (rising) t else dur - t
                            val speed = if (rising) v else g * dur - v
                            val depth = app.skybounce.game.KeeperRig.SQUAT + 8f
                            val low = if (on) app.skybounce.game.KeeperRig.press(since, app.skybounce.game.KeeperRig.contact(speed, depth)) else 0f
                            dip = if (on) app.skybounce.game.KeeperRig.dip(since, speed, g, depth) else 0f
                            squash = 0.13f * low - kotlin.math.min(0.07f, kotlin.math.abs(c.vy) / 9000f) * (1f - low)
                            c.press = low
                            val above = (if (rising) height else height - gap) - dip
                            c.ground = if (on && since < 0.3f) app.skybounce.game.KeeperRig.STAND + (above + 8f * low) / (1f - squash) else app.skybounce.game.KeeperCues.NOTHING
                            if (turning) turn = kotlin.math.min(1f, turn + 1f / 60f / 0.3f)
                            c.sideOn = if (turn < 1f) kotlin.math.abs(kotlin.math.cos(kotlin.math.PI.toFloat() * turn)) else 1f
                            when (row) {
                                "reach" -> { c.reach = if (t > 0.2f) 1f else 0f; c.swipe = if (t > 0.6f && t < 1.0f) 1f else 0f }
                                "lunge" -> { c.reach = if (t > 0.2f && t < 0.4f) 1f else 0f; c.lunge = if (t > 0.34f && c.left > 0.12f) 1f else 0f }
                                "jet" -> { c.jet = 1f; c.vy = -260f; c.t = 99f; c.left = 99f }
                                "dazed" -> { c.dazed = true; c.dazedT = clock; c.vy = -200f + 500f * clock }
                                "beaten" -> { c.missT = clock; c.fist = if (clock > 0.4f) 1f else 0f; c.jet = 0.5f; c.vy = 0f; c.t = 99f; c.left = 99f }
                                "catch" -> { c.caught = kotlin.math.min(1f, clock * 9f); c.hold = ((clock - 0.24f) / 0.3f).coerceIn(0f, 1f); c.vy = 0f; c.t = 99f; c.left = 99f }
                            }
                            rig.update(1f / 60f, clock)
                            // the bag hangs from his hoop, which moves with his joints and with his whole body
                            bag.update(1f / 60f, rig.hoopX * face(), rig.hoopY - rise(), clock)
                        }
                    }
                    if (row == "bound" || row == "reach" || row == "lunge") stepTo((dur * 60).toInt() * 2)
                    if (row == "landing") stepTo((dur * 60).toInt())
                    if (row == "turn") { stepTo((dur * 60).toInt() + 14); turning = true }
                    if (row == "dazed" || row == "beaten" || row == "catch") clock = 0f
                    for (col in 0 until cols) {
                        val x = col * cell + cell / 2f
                        val ground = r * cell + cell - 22f
                        val sprung = sprungRow
                        val height = rise()
                        if (sprung) drawLine(androidx.compose.ui.graphics.Color(0xFF2E4A55), androidx.compose.ui.geometry.Offset(x - 50f, ground), androidx.compose.ui.geometry.Offset(x + 50f, ground), 1.5f)
                        with(app.skybounce.render.RendererPreview) { keeper(art.keeper, rig, bag, x, ground - 40f - height, x, ground - 40f, if (row == "jet" || row == "beaten") 1f else 0f, clock, squash, face()) }
                        stepTo(every)
                    }
                }
            }
        }
    }
    // the art loads asynchronously on some targets: a few frames before the one that is kept
    var image = scene.render(0)
    repeat(5) { image = scene.render((it + 1) * 16_666_667L) }
    File(out, "keeper_sheet.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("wrote keeper_sheet.png ${w}x$h")
    scene.close()
}

/**
 * The Keeper's jointed rig, close up and frame by frame (every frame of the display, at five times the
 * usual size): a bound from trampoline to trampoline, a landing, turning round, closing in and the catch,
 * his jetpack, and being beaten at the cloud. For checking his joints and that his motion has no steps in it.
 */
private fun keeperShots(out: File, only: List<String>?) {
    val base = 348
    fun Shot.fiendAt(): Pair<Float, Float> = controller.scene.let { (controller.viewOffsetX / controller.viewScale + it.fiendX) to (it.fiendY - it.cam + controller.focusY) }
    // each is a game of its own, so that they can be made side by side (-Ponly=keeper_turn makes just that one)
    fun shot(name: String, level: Int, block: Shot.() -> Unit) = if (only != null && "keeper" !in only && name !in only) Unit else Shot(out, 390, 844, touch = false, best = 212, density = 5f).run {
        controller.play(false); teleport(level); block(); close()
    }
    // from mat to mat: a whole bound, every fifth frame, and a landing and take-off, every frame
    shot("keeper_bound", base + 33) {
        skip(2000, until = { controller.run.chasing && controller.run.chaseFromKind == 0 && controller.run.chaseKind == 0 && controller.run.chaseT < 0.02 })
        stripAt("keeper_bound", count = 16, every = 5, cropW = 520, cropH = 620, at = { fiendAt() })
    }
    shot("keeper_landing", base + 33) {
        skip(2000, until = { controller.run.chasing && controller.run.chaseFromKind == 0 && controller.run.chaseKind == 0 && controller.run.chaseT < 0.02 })
        run(200, until = { controller.run.chaseKind == 0 && controller.run.chaseDur - controller.run.chaseT < 0.1 })
        stripAt("keeper_landing", count = 16, every = 1, cropW = 520, cropH = 620, at = { fiendAt() })
    }
    shot("keeper_turn", base + 33) {
        skip(2000, until = { controller.run.chasing && controller.scene.fiendLive >= 1f })
        run(2000, until = { controller.scene.fiendSideOn < 1f })
        stripAt("keeper_turn", count = 20, every = 1, cropW = 520, cropH = 620, at = { fiendAt() })
    }
    shot("keeper_reach", base + 33) {
        skip(2000, until = { controller.run.chasing })
        skip(1500, auto = false, until = { controller.scene.fiendNear > 0.55f || controller.run.status != RunStatus.Playing })
        stripAt("keeper_reach", count = 12, every = 3, cropW = 620, cropH = 720, at = { fiendAt() })
        run(1500, auto = false, until = { controller.run.status != RunStatus.Playing })
        stripAt("keeper_catch", count = 14, every = 3, cropW = 760, cropH = 760, at = { fiendAt() })
    }
    shot("keeper_jet", base + 60) {
        run(600, until = { controller.run.chaseFromKind == 2 && controller.run.chaseT > 0.1 && !controller.run.chaseDazed })
        stripAt("keeper_jet", count = 10, every = 4, cropW = 520, cropH = 720, at = { fiendAt() })
    }
    shot("keeper_beaten", base + 60) {
        skip(600, until = { controller.run.chasing && controller.scene.fiendLive >= 1f })
        skip(1800, until = { !controller.run.chasing || controller.run.status != RunStatus.Playing })
        stripAt("keeper_beaten", count = 12, every = 8, cropW = 520, cropH = 620, at = { fiendAt() })
    }
}

/**
 * How smoothly the Keeper moves, measured (see [motion] for hers): through several chases, the most any joint of
 * his turns from one 60 fps frame to the next, the furthest his body and the hoop of his net are moved in a frame
 * beside what the rules moved him, and how much further from her he is drawn than he is at the moment he catches her.
 */
private fun keeperMotion(out: File) {
    val names = listOf("torso", "head", "net arm", "net forearm", "net", "arm", "forearm", "thigh L", "shin L", "thigh R", "shin R")
    val turns = Array(names.size) { ArrayList<Float>() }
    val body = ArrayList<Float>(); val hoop = ArrayList<Float>(); val caught = ArrayList<Float>()
    var frames = 0
    val shot = Shot(out, 390, 844, touch = false)
    for (level in listOf(381, 385, 390, 396, 402, 408)) for (steered in listOf(true, false)) {
        val c = shot.controller; val scene = c.scene
        c.play(false); shot.teleport(level)
        val prev = FloatArray(names.size); var x = 0f; var y = 0f; var hx = 0f; var hy = 0f; var rx = 0.0; var ry = 0.0; var seen = 0
        repeat(1500) {
            if (c.run.status != RunStatus.Playing) return@repeat
            if (steered) shot.input() else c.buttonSteer = 0
            val gap = c.run.chaseGap
            c.frame(1.0 / 60)
            if (c.run.status == RunStatus.Over && c.scene.fiendMode == app.skybounce.game.FiendMode.Caught && gap < 90) caught += kotlin.math.hypot(scene.fiendX - scene.displayX, scene.fiendY - scene.displayY)
            if (scene.fiendMode != app.skybounce.game.FiendMode.Chase || c.run.status != RunStatus.Playing || scene.fiendLive < 1f || c.run.chaseDazed) { seen = 0; return@repeat }
            val a = scene.keeper.angle
            for (j in names.indices) {
                var d = a[j] - prev[j]
                d -= 360f * kotlin.math.round(d / 360f)
                if (seen > 0 && scene.fiendSideOn == 1f) turns[j] += kotlin.math.abs(d)
                prev[j] = a[j]
            }
            // (the rules put him somewhere else only while he is out of the view)
            val shown = scene.fiendY - scene.cam + c.focusY < c.viewHeight + 40f
            val far = kotlin.math.hypot(scene.fiendX - x, scene.fiendY - y)
            if (seen > 0 && shown && far > 30f) println("  moved %.0f in a frame: level %d to %d, %.3f of %.3f s, from %d to %d, the rules moved him %.0f".format(far, c.run.chaseFrom, c.run.chaseTo, c.run.chaseT, c.run.chaseDur, c.run.chaseFromKind, c.run.chaseKind, kotlin.math.hypot(c.run.chaseX - rx, c.run.chaseY - ry)))
            if (seen > 0 && shown) { body += kotlin.math.hypot(scene.fiendX - x, scene.fiendY - y); hoop += kotlin.math.hypot(scene.hoopX - scene.fiendX - hx, scene.hoopY - scene.fiendY - hy) }
            x = scene.fiendX; y = scene.fiendY; hx = scene.hoopX - x; hy = scene.hoopY - y; rx = c.run.chaseX; ry = c.run.chaseY
            seen++; frames++
        }
    }
    shot.close()
    fun line(name: String, v: List<Float>) = v.sorted().let { if (it.isEmpty()) println("  %-12s none".format(name)) else println("  %-12s median %6.2f  99%% %6.2f  max %6.2f".format(name, it[it.size / 2], it[((it.size - 1) * 0.99).toInt()], it.last())) }
    println("the Keeper: $frames frames; degrees a frame, then world units a frame, then how far from her he is drawn as he catches her (${caught.size} times)")
    for (j in names.indices) line(names[j], turns[j])
    line("body", body); line("net's hoop", hoop); line("at a catch", caught)
}

/** The higher tiers: each new kind of trampoline, a missing level, a popping balloon, and wide shots of tiers 1, 3, 5 and 6. */
private fun tierShots(out: File) {
    Shot(out, 390, 844, touch = true).apply {
        controller.play(false)
        val run = controller.run
        /** Finds the first ordinary bed above [from] that matches, and drops her onto the middle of it. */
        fun dropOn(from: Int, offset: Double = 0.0, match: (app.skybounce.core.Bed) -> Boolean): app.skybounce.core.Bed {
            var level = maxOf(from, run.topLevel) // she can only be moved upward: lower beds are gone
            teleport(level)
            while (true) {
                val hit = run.platforms.firstOrNull { it.i > level + 1 && run.pieceAt(it.i) < 0 && match(it) }
                if (hit != null) {
                    teleport(hit.i - 1)
                    run.player.x = hit.x + offset; run.player.y = hit.y - 60.0; run.player.vx = 0.0; run.player.vy = 300.0 // close above it, so the wind has no time to carry her off
                    run.prevPlayer.x = run.player.x; run.prevPlayer.y = run.player.y
                    return hit
                }
                level = run.platforms.last().i - 3
                teleport(level)
            }
        }
        teleport(206); run(60); save("tier_1_wide")
        teleport(174 + 47); run(900, until = { controller.scene.balloonHits.isNotEmpty() }); strip("tier_balloon_pop", count = 8, every = 3, cropW = 380, cropH = 440, auto = false)
        dropOn(240) { it.type == BedType.Crumble }
        save("tier_crumble_before")
        run(300, auto = false, until = { run.platforms.any { it.broken } }); strip("tier_crumble", count = 8, every = 4, cropW = 380, cropH = 440, auto = false)
        val blink = dropOn(355) { it.type == BedType.Blink }
        run(300, auto = false, until = { !run.solidAt(blink, run.time) }); run(6, auto = false); save("tier_blink_gone")
        teleport(maxOf(556, run.topLevel)); run(240); save("tier_3_wide")
        dropOn(560) { it.type == BedType.Bumper }
        save("tier_bumper")
        run(300, auto = false, until = { run.player.vy < -600 }); strip("tier_bumper_bounce", count = 8, every = 4, cropW = 380, cropH = 440, auto = false)
        val gap = dropOn(700) { it.ghost }
        teleport(gap.i - 1); run(20, auto = false); save("tier_gap")
        teleport(maxOf(904, run.topLevel)); run(240); save("tier_5_wide")
        teleport(174 * 6 + 47); run(50); save("tier_6_sparse_balloons")
        close()
    }
}

/**
 * How she moves, frame by frame, close up (-Ponly=moves runs just this, and -Ponly=move_turn one of them): a
 * whole bounce, a turn, and a landing on everything there is to land on, from just before her feet touch it to
 * just after they leave.
 */
private fun moveShots(out: File, only: List<String>) {
    fun shot(name: String, level: Int = 0, profile: Profile.() -> Unit = {}, block: Shot.() -> Unit) = if ("moves" !in only && "move_$name" !in only) Unit else Shot(out, 390, 844, touch = false, best = 212, density = 4f, profile = profile).run {
        controller.play(false)
        if (level > 0) teleport(level)
        block(); close()
    }
    fun land(name: String, on: Under, level: Int) = shot(name, level) {
        val scene = controller.scene
        if (level == 0) run(200, until = { controller.run.bounces >= 2 && controller.run.player.vy > 100 })
        run(2400, until = { scene.pressing(on) })
        val y = scene.displayY
        if (scene.pressing(on)) grid("move_$name", 18, 1) { y + 10f } else println("$name: she did not land on one")
    }
    shot("bounce") {
        run(400, until = { controller.run.bounces >= 2 && controller.run.player.vy > 60 })
        grid("move_bounce", 27, 3) { controller.scene.displayY }
    }
    shot("turn") {
        run(60, auto = false)
        controller.run.player.vx = -260.0
        grid("move_turn", 18, 1, auto = false) { controller.scene.displayY }
    }
    // coloured jackets and scarves, which are laid over the painted ones, through a turn
    for ((name, jacket, scarf) in listOf(Triple("red", 1, 2), Triple("white", 5, 6))) shot(name, profile = { jackets = 0b111111; scarves = 0b11111111; this.jacket = jacket; this.scarf = scarf }) {
        run(60, auto = false)
        controller.run.player.vx = -260.0
        grid("move_$name", 18, 2, auto = false) { controller.scene.displayY }
    }
    shot("menu") {
        controller.open(Screen.Menu); run(30, auto = false)
        grid("move_menu", 18, 5, auto = false) { controller.scene.displayY }
    }
    land("bed", Under.Bed, 0)
    land("cloud", Under.Bed, 14)
    land("balloon", Under.Balloon, 48)
    land("pad", Under.Pad, 113)
    land("lift", Under.Lift, 113)
    land("rock", Under.Rock, 125)
    land("plank", Under.Plank, 287)
}

/** The character's actions and faces, as close-up filmstrips (-Ponly=act_dash runs just that one). */
private fun actionShots(out: File, only: List<String>?) {
    fun shot(name: String, block: Shot.() -> Unit) = if (only != null && "actions" !in only && name !in only) Unit else Shot(out, 390, 844, touch = false, density = 4f).run { controller.play(false); block(); close() }
    val w = 420; val h = 520
    // a perfect landing: the star jump on the way up
    shot("act_perfect_star_jump") {
        skip(900, until = { controller.run.combo >= 1 && controller.run.player.vy < -300 })
        strip("act_perfect_star_jump", count = 8, every = 4, cropW = w, cropH = h)
    }
    // three perfect landings in a row: a tucked somersault
    shot("act_somersault") {
        skip(3000, until = { controller.run.combo >= 3 && controller.run.player.vy < -300 })
        strip("act_somersault", count = 10, every = 4, cropW = w, cropH = h)
    }
    // a second wind
    shot("act_boost") {
        skip(400, until = { controller.run.bounces >= 2 && controller.run.player.vy > 120 })
        controller.primary()
        strip("act_boost", count = 8, every = 3, cropW = w, cropH = h, auto = false)
    }
    // an air dash
    shot("act_dash") {
        skip(400, until = { controller.run.bounces >= 2 && controller.run.player.vy > -200 })
        controller.run.collect(PickupKind.Dash); controller.dash(1)
        strip("act_dash", count = 8, every = 3, cropW = w, cropH = h, auto = false)
    }
    // falling with nothing underneath
    shot("act_flail") {
        skip(400, until = { controller.run.topLevel >= 6 && controller.run.player.vy > 60 })
        controller.run.player.x = 40.0; controller.run.prevPlayer.x = 40.0
        run(40, auto = false)
        strip("act_flail", count = 8, every = 4, cropW = w, cropH = h, auto = false)
    }
    // a thermal: gliding, and reaching for its stars
    shot("act_thermal_glide") {
        teleport(14); run(80)
        strip("act_thermal_glide", count = 8, every = 6, cropW = w, cropH = h)
    }
    // a gate: the cheer
    shot("act_cheer") {
        teleport(172)
        skip(600, until = { controller.run.topLevel >= 174 })
        strip("act_cheer", count = 8, every = 5, cropW = w, cropH = h)
    }
    // a safety balloon: three carried, then hanging from one after a save
    shot("act_balloon_hang") {
        run(120)
        repeat(3) { controller.run.collect(PickupKind.Balloon) }
        run(30); save("act_three_balloons")
        teleport(8); controller.run.player.x = 30.0; controller.run.prevPlayer.x = 30.0; controller.run.player.vy = 100.0
        skip(900, auto = false, until = { controller.run.balloon < 3 })
        strip("act_balloon_hang", count = 8, every = 6, cropW = w, cropH = h, auto = false)
    }
}

/**
 * How smoothly her joints move, measured rather than judged by eye: the same scripted run is played
 * with and without her actions, and for every joint the change in angle from one 60 fps frame to the
 * next is recorded. A cut or a twitch shows up as a large change, or as a large change in that change.
 */
private fun motion(out: File, which: String?) {
    val names = listOf("torso", "head", "shoulderF", "elbowF", "wristF", "shoulderB", "elbowB", "wristB", "hipF", "kneeF", "ankleF", "hipB", "kneeB", "ankleB")
    for (plain in listOf(true, false)) {
        if (which != null && which != (if (plain) "plain" else "full")) continue
        val shot = Shot(out, 390, 844, touch = false)
        val c = shot.controller
        c.scene.rig.plain = plain
        c.play(false)
        val prev = FloatArray(names.size); val prevD = FloatArray(names.size)
        val deltas = Array(names.size) { ArrayList<Float>() }
        val jerks = Array(names.size) { ArrayList<Float>() }
        var faces = 0; var lastFace = c.scene.expression; var turns = 0; var wasTurning = false
        var frames = 0
        fun tick(n: Int) = repeat(n) {
            shot.input()
            c.frame(1.0 / 60)
            val a = c.scene.rig.angle
            for (j in names.indices) {
                var d = a[j] - prev[j]
                d -= 360f * kotlin.math.round(d / 360f) // shoulders turn freely: the short way round
                if (frames > 0 && !c.scene.turning) { deltas[j] += kotlin.math.abs(d); jerks[j] += kotlin.math.abs(d - prevD[j]) }
                prev[j] = a[j]; prevD[j] = d
            }
            if (c.scene.expression != lastFace) { faces++; lastFace = c.scene.expression }
            if (c.scene.turning && !wasTurning) turns++
            wasTurning = c.scene.turning
            frames++
        }
        tick(2400)                       // the lowlands, up through the thermal
        shot.teleport(47); tick(900)     // a balloon field
        shot.teleport(95); tick(600)     // a hoop run
        shot.teleport(180); tick(1200)   // tier 1
        fun pct(v: List<Float>, p: Double) = v.sorted().let { it[((it.size - 1) * p).toInt()] }
        println("motion ${if (plain) "jump cycle only" else "with actions    "}: $frames frames, ${faces} face changes, $turns turn-arounds")
        for (j in names.indices) println("  %-9s  change per frame: median %5.2f  99%% %6.2f  max %6.2f   change of change: 99%% %6.2f  max %6.2f".format(
            names[j], pct(deltas[j], 0.5), pct(deltas[j], 0.99), deltas[j].max(), pct(jerks[j], 0.99), jerks[j].max()))
        shot.close()
    }
}

fun main(args: Array<String>) {
    skiesFrom(File("../shared/src/commonMain/composeResources/files/skies"))
    val out = File(args.firstOrNull() ?: "build/snapshots").apply { mkdirs() }
    if (args.contains("bench")) { bench(out); return }
    args.firstOrNull { it == "motion" || it.startsWith("motion=") }?.let { motion(out, it.substringAfter('=', "").ifEmpty { null }); return }
    if (args.contains("keepermotion")) { keeperMotion(out); return }
    if (args.contains("poster")) { poster(out); return }
    val pace = args.firstOrNull { it.startsWith("pace=") }?.removePrefix("pace=")?.toDouble() ?: 1.0
    if (args.contains("film")) { film(out, pace); return }
    if (args.contains("dashfilm")) { dashFilm(out, pace); return }
    val only = args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")?.split(',')
    if (only == null || "tutorial" in only) tutorialShots(out)
    if (only == null || only.any { it.startsWith("act") }) actionShots(out, only)
    if (only != null && only.any { it.startsWith("move") }) moveShots(out, only)
    if (only == null || "tiers" in only) tierShots(out)
    if (only == null || "noboost" in only) noBoostShots(out)
    if (only == null || "space" in only) spaceShots(out)
    if (only == null || only.any { it.startsWith("result") }) resultShots(out, only)
    if (only == null || "stages" in only) stageShots(out)
    if (only == null || "sky" in only) skyShots(out)
    if (only != null && "speed" in only) skySpeed(out)
    if (only == null || "birds" in only) birdSheet(out)
    if (only == null || "life" in only) lifeShots(out)
    if (only == null || "chase" in only) chaseShots(out)
    if (only == null || "lifts" in only) liftShots(out)
    if (only == null || "minis" in only) miniShots(out)
    if (only == null || "menus" in only) menuShots(out)
    if (only != null && "sizes" in only) sizeShots(out)
    if (only != null && "keys" in only) keyCheck(out)
    if (only != null && "board" in only) boardCheck(out)
    if (only == null || "wind" in only) windShots(out)
    if (only == null || "dash" in only) dashShots(out)
    if (only == null || only.any { it.startsWith("oops") }) oopsShots(out, only)
    if (only == null || "dash" in only || "hold" in only) holdCheck(out)
    if (only == null || "dash" in only || "hunt" in only) huntShots(out)
    if (only == null || "seesaw" in only) seesawShots(out)
    if (only == null || only.any { it.startsWith("hail") }) hailShots(out, only)
    if (only == null || only.any { it.startsWith("gale") }) galeShots(out, only)
    if (only == null || "hud" in only) hudShots(out)
    if (only != null && "sheet" in only) keeperSheet(out)
    if (only == null || only.any { it.startsWith("keeper") }) keeperShots(out, only)
    if (only != null && "cover" in only) coverShots(out)
    if (only != null) return

    // Animation check: one full bounce as a filmstrip (every 5th frame at 60 fps)
    Shot(out, 390, 844, touch = false).apply {
        controller.play(false)
        run(400, until = { controller.run.bounces >= 2 && controller.run.player.vy > 250 })
        strip("anim_bounce_cycle", count = 14, every = 5)
        close()
    }

    // Close-up of the jointed character through one bounce, for tuning poses against the paintings
    Shot(out, 390, 844, touch = false, density = 4f).apply {
        controller.play(false)
        run(400, until = { controller.run.bounces >= 2 && controller.run.player.vy > 330 })
        strip("anim_rig_closeup", count = 12, every = 7, cropW = 420, cropH = 520)
        // the fall: wait for the top of a jump, then capture her coming down and landing
        run(400, until = { controller.run.player.vy > 40 && controller.run.player.vy < 120 })
        strip("anim_rig_fall", count = 8, every = 6, cropW = 420, cropH = 520)
        close()
    }

    // Turn-around check: she is pushed left mid-air, so she turns through the three-quarter and front views
    Shot(out, 390, 844, touch = true).apply {
        controller.play(false)
        run(50, auto = false)
        controller.run.player.vx = -320.0
        strip("anim_turn", count = 12, every = 2, cropW = 260, cropH = 330, auto = false)
        close()
    }

    // Phone, portrait, touch controls
    Shot(out, 390, 844, touch = true, best = 212).apply {
        run(20, auto = false); save("phone_1_menu"); strip("anim_menu_bounce", count = 8, every = 6, cropW = 300, cropH = 420, auto = false)
        controller.play(false)
        run(170); save("phone_2_lowlands")
        run(1500, until = { controller.run.combo >= 2 && controller.run.topLevel >= 5 }); run(5); save("phone_3_combo")
        run(600, until = { controller.run.score > 214 }); run(12); save("phone_3b_new_best")
        // set pieces: the thermal above level 14 with its cushion, the balloon field above level 47
        // and the hoop run above level 95
        teleport(14); run(95); save("set_1_thermal")
        run(1500, until = { controller.run.topLevel >= 29 }); run(6); save("set_1b_cushion")
        teleport(47); run(40); save("set_2_balloons_a"); run(110); save("set_2_balloons_b")
        run(900, until = { controller.scene.balloonHits.isNotEmpty() }); strip("anim_balloon_bounce", count = 10, every = 3, cropW = 360, cropH = 420)
        run(3000, until = { controller.run.topLevel >= 75 || controller.run.status != RunStatus.Playing }); run(8); save("set_2_balloons_c")
        teleport(95); run(70); save("set_3_hoops_a")
        run(600, until = { controller.run.hoops.any { it.cool > 0.0 } }); strip("anim_hoop", count = 10, every = 3, cropW = 360, cropH = 420)
        run(60); save("set_3_hoops_b")
        // one shot per 2,000 m zone (levels are 11.5 m apart); 173 is just below the first gate
        teleport(172); run(40); save("phone_3c_gate")
        teleport(180); run(50); save("phone_4_canopy")
        teleport(355); controller.run.collect(PickupKind.Spring); controller.run.collect(PickupKind.Balloon); run(60); save("phone_5_gardens")
        teleport(530); run(60); save("phone_6_wildblue")
        teleport(700); run(60); save("phone_7_aurora")
        teleport(875); run(60); save("phone_8_orbit")
        teleport(1050); run(60); save("phone_8b_moonward")
        teleport(1222); run(60); save("phone_9_starlit")
        teleport(1390); run(40); save("phone_9b_moon_gate")
        controller.togglePause(); run(10, auto = false); save("phone_10_paused")
        close()
    }

    // The planets, each started from its own menu choice, with a bought scarf and jacket
    Shot(out, 390, 844, touch = true, best = 212, profile = { worlds = 0b111111; stars = 2480; missionsDone = 7; scarves = 0b11111111; scarf = 1; jackets = 0b111111; jacket = 2; keepsakes = 0b1000100101; furthest[0] = 3; this.best[1] = 640; this.best[2] = 310 }).apply {
        val names = listOf("space", "moon", "mars", "jupiter", "europa")
        for (w in 1..5) {
            controller.chooseWorld(w)
            run(10, auto = false); if (w == 1) save("world_${w}_menu")
            controller.play(false)
            run(260); save("world_${w}_${names[w - 1]}_a")
            teleport(14); run(110); save("world_${w}_${names[w - 1]}_b")
            teleport(47); run(90); save("world_${w}_${names[w - 1]}_c")
            teleport(95); run(150); save("world_${w}_${names[w - 1]}_d")
            controller.open(Screen.Menu)
        }
        controller.chooseWorld(0)
        controller.stepHeadStart(2)
        run(10, auto = false); save("menu_head_start")
        controller.open(Screen.Shop); run(10, auto = false); save("menu_shop")
        controller.open(Screen.Journal); run(10, auto = false); save("menu_journal")
        controller.open(Screen.Menu)
        // a daily run, played until it ends, for the summary card and the scores screen
        controller.play(true)
        run(700)
        run(1200, auto = false, until = { controller.run.status == RunStatus.Over }); run(20, auto = false); save("menu_summary")
        controller.open(Screen.Scores); run(10, auto = false); save("menu_scores")
        close()
    }

    // Desktop window, keyboard
    Shot(out, 900, 700, touch = false).apply {
        controller.play(false)
        run(240); save("desktop_1_lowlands")
        // let the player fall to show game over
        run(900, auto = false, until = { controller.run.status == RunStatus.Over }); run(20, auto = false); save("desktop_2_gameover")
        close()
    }

    // Landscape: the playfield keeps a minimum visible height and is centred
    Shot(out, 1100, 560, touch = true).apply {
        controller.play(false)
        run(170); save("landscape_1_lowlands")
        close()
    }

    // Square: the cloud bank is at its capped height here and shrinks from this shape toward landscape
    Shot(out, 760, 760, touch = true).apply {
        controller.play(false)
        run(170); save("square_1_lowlands")
        close()
    }
}
