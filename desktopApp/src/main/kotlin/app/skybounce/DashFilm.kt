package app.skybounce

import app.skybounce.game.Overlay
import app.skybounce.game.Screen
import app.skybounce.core.Dash
import app.skybounce.core.RunStatus
import app.skybounce.core.autopilot
import app.skybounce.platform.CrowdWindow
import app.skybounce.platform.SilentAudio
import app.skybounce.render.RenderDebug
import org.jetbrains.skia.Image
import java.io.File

// The film of the 90-Second Dash, for the hackathon: made as the trailer is (Film.kt), by the game drawing itself
// with the test pilot at its controls. The leaderboard in it is the web page itself (board.html), told what the game
// in the other half of the picture says, in a browser that cloud9/film-board.mjs runs. That needs the web build:
//   ./gradlew :webApp:composeCompatibilityBrowserDistribution
//   ./gradlew :desktopApp:snapshots -Pdashfilm

/** The rows on Earth's board before the turn that is filmed: made up, and within what a good player climbs. */
private val ROWS = listOf("KAY" to 1304, "ADA" to 1088, "LIN" to 962, "JUN" to 870, "TOM" to 690, "IDA" to 548, "RAY" to 431)

/**
 * The turns that are filmed are whole ones, from the first trampoline and against the clock that is seen. The pilot
 * plays the same turn every time, so it is told how many frames late to set off, and that decides which turn it is:
 * found by playing a few hundred of them. Should the course or the pilot change, the film stops at the first [check]
 * and new ones have to be found.
 */
private const val ESCAPES = 62 // on Earth: over the launchers at 60 s, away from the Keeper at 82, thrown by the seesaw at 86
private const val CAUGHT = 29 // on Earth: over the launchers at 49 s, and in his net with 25 s left
private const val SECOND = 45 // the second player on Earth, who misses every third frame: in his net with 7 s left

/** One frame of the film in seconds, to the last digit: a turn goes the same way whether its frames are drawn or not. */
private const val FRAME = 16_666_667L / 1e9

/** How long the last scene but two runs, and where in it each thing is typed (frames). */
private const val FINISH = 15.0
private const val LAST_SECONDS = 5

internal fun dashFilm(out: File, pace: Double = 1.0) {
    val root = root(out)
    val board = File(root, "cloud9/board")
    val heard = File(out, "film/board-messages.json")
    // first the end of the two-player turn is played for the leaderboard alone, to know what the page will be told and when
    if (pace >= 1.0 || board.listFiles().isNullOrEmpty()) {
        tellBoard(out, heard)
        val code = ProcessBuilder("node", "--experimental-websocket", "--no-warnings", File(root, "cloud9/film-board.mjs").path, heard.path, board.path).inheritIO().start().waitFor()
        check(code == 0) { "cloud9/film-board.mjs ended with $code" }
    }
    val stills = board.listFiles()!!.filter { it.extension == "jpg" }.sortedBy { it.name }.map { it.nameWithoutExtension.toInt() / 1000.0 to it }
    check(stills.size > 30) { "only ${stills.size} pictures of the leaderboard" }
    var shown: Pair<File, Image>? = null
    fun boardAt(time: Double): Image {
        val file = (stills.lastOrNull { it.first <= time } ?: stills.first()).second
        shown?.let { if (it.first == file) return it.second }
        return Image.makeFromEncoded(file.readBytes()).also { shown = file to it }
    }

    val studio = Studio(out, if (pace < 1.0) File(out, "film/sky-bounce-dash.mp4") else File(root, "cloud9/sky-bounce-dash.mp4"), pace)
    val recorder = studio.recorder
    fun window(world: Int = 0): Shot = Shot(out, 1280, 720, touch = false, best = 212, density = 1.5f, audio = recorder, profile = { worlds = 0b111111; this.world = world })
    fun full(shot: Shot) = Pane(shot, 0f, 0f, W.toFloat(), H.toFloat(), phone = false)
    /** Gets a game to the moment that is filmed, without its noises. */
    fun ready(shot: Shot, prepare: Shot.() -> Unit): Shot { recorder.skipping = true; shot.prepare(); recorder.skipping = false; return shot }
    fun phone(x: Float, world: Int, label: String, sound: Boolean): Pane {
        val tall = 820f
        val shot = Shot(out, 390, 844, touch = true, best = 212, density = tall / 844f, audio = if (sound) recorder else SilentAudio, profile = { worlds = 0b111111 })
        ready(shot) { controller.playRace(1, world = world); skip(60 * 14) }
        return Pane(shot, x, (H - tall) / 2 + 22f, tall * 390f / 844f, tall, phone = true, label = label)
    }

    with(studio) {
        // 1. The title, over the menu's own view of her hopping in the Lowlands
        RenderDebug.skip = RenderDebug.HUD
        scene(4.6, listOf(full(window().apply { controller.previewLinePx = H * 0.80f })), Words("SKY BOUNCE", "The 90-Second Dash, for one or two players", W / 2f, 230f, centred = true, big = 150f), auto = false)
        RenderDebug.skip = 0

        // 2. Its start screen, and the six worlds to choose from
        val start = ready(window()) { for ((name, height) in ROWS) controller.board.add(name, height); controller.open(Screen.Dash); run(10, auto = false) }
        scene(7.6, listOf(full(start)), Words("Pick one of six worlds", "Each has its own gravity and its own leaderboard", 90f, 900f), auto = false) { i ->
            for (w in 1..5) if (i == w * 66) start.controller.chooseDashWorld(w)
            if (i == 6 * 66) start.controller.chooseDashWorld(0)
        }

        // 3. A turn, beside the ghost of the best one (which starts a third of a second ahead of the pilot)
        val solo = ready(window()) {
            controller.playRace(1, world = 2); skip(60 * 95, until = { controller.overlay is Overlay.DashOver })
            sign("KAY"); controller.playRace(1); run(30, auto = false)
        }
        scene(
            12.0, listOf(full(solo)),
            Words("Climb as high as you can in 90 seconds", "", 90f, 950f, to = 5.8),
            Words("Race the ghost of the top run", "It replays the best turn on the leaderboard", 90f, 900f, from = 6.2), auto = false,
        ) { i -> if (i > 170) solo.input() }

        // 4. A fall, and the wait that follows it (on Mars)
        fun fallen(shot: Shot, frames: Int) = shot.apply { controller.playRace(1, world = 3); skip(60 * 16); controller.buttonSteer = 1; repeat(frames) { controller.frame(1.0 / 60) } }
        val before = Shot(out, 1280, 720, touch = false, density = 1.5f).run { fallen(this, 0); var n = 0; while (controller.raceHold <= 0f && n < 1200) { controller.frame(1.0 / 60); n++ }; close(); n }
        val faller = ready(window()) { fallen(this, (before - 100).coerceAtLeast(0)) }
        scene(7.4, listOf(full(faller)), Words("A fall costs you two seconds", "The clouds carry you back up while the clock runs", 90f, 900f), auto = false) { i ->
            if (i > 100 && faller.controller.raceHold <= 0f) faller.input()
        }

        // 5. One turn on Earth, from the meteors to the bell: the meteors, the launchers, the Keeper, and the seesaw
        fun turn(late: Int, clock: Double): Turn = Turn(window(), late).also { t -> ready(t.shot) { t.playTo { t.shot.controller.run.clock >= clock } }; println("dash film: at $clock s she is on level ${t.shot.controller.run.topLevel}") }
        turn(ESCAPES, 27.2).let { t ->
            scene(5.0, listOf(full(t.shot)), Words("Bounce up the falling meteors", "Everyone plays the same course", 90f, 900f), auto = false) { t.steer() }
        }
        // (the puzzles are played out on the cloud at the bottom of the picture, so their words go at the top)
        turn(ESCAPES, 51.4).let { t ->
            scene(8.8, listOf(full(t.shot)), Words("Time the spring launchers", "", 90f, 230f, to = 7.4), auto = false) { t.steer() }
            check(pace < 1.0 || t.shot.controller.run.topLevel >= 64) { "she is still at the launchers" }
        }
        turn(ESCAPES, 62.2).let { t ->
            scene(8.4, listOf(full(t.shot)), Words("The Keeper chases you with a net", "He climbs faster than a normal bounce", 90f, 900f, from = 0.8, to = 5.0), auto = false) { t.steer() }
            check(pace < 1.0 || t.shot.controller.run.chasing) { "the Keeper is not after her" }
        }
        turn(ESCAPES, 77.0).let { t ->
            scene(
                11.4, listOf(full(t.shot)),
                Words("Reach the cloud to lose him", "", 90f, 950f, to = 4.6),
                Words("Use the seesaw to jump higher", "", 90f, 230f, from = 7.4), auto = false,
            ) { t.steer() }
            check(pace < 1.0 || t.shot.controller.run.topLevel >= 98) { "the seesaw has not thrown her" }
        }
        // 6. Another turn, which he ends: the net, and the card that says so
        turn(CAUGHT, 61.6).let { t ->
            scene(8.6, listOf(full(t.shot)), Words("If he catches you, your turn ends", "You keep the height you reached", 90f, 900f, to = 5.6), auto = false) { t.steer() }
            check(pace < 1.0 || t.shot.controller.overlay is Overlay.DashOver) { "he has not caught her" }
        }

        // 7. Two players, side by side
        val pair = ready(window()) { controller.playRace(2, world = 5); both(this, 100) }
        var step = 0
        scene(9.0, listOf(full(pair)), Words("Two players on one keyboard", "Both climb the same course at the same time", 90f, 860f), auto = false) { pilots(pair, step++) }

        // 8. The end of a turn, and the leaderboard beside it: one player still climbing, the other in the net
        val end = lastSeconds(Shot(out, 1280, 720, touch = false, density = 1.5f, audio = recorder, profile = { worlds = 0b111111 })) { ready(it.shot) { it.playToLastSeconds() } }
        scene(
            FINISH, listOf(
                Pane(end.shot, 48f, 330f, 890f, 501f, phone = true, label = "THE GAME", corner = 18f),
                Pane(null, 982f, 330f, 890f, 501f, phone = true, label = "THE LEADERBOARD", corner = 18f, still = ::boardAt),
            ),
            Words("Put the leaderboard on a second screen", "It follows the game live", W / 2f, 150f, centred = true, big = 80f, to = 7.4),
            Words("Add your initials", "Each world keeps its ten best scores", W / 2f, 150f, centred = true, big = 80f, from = 7.6), dim = 0.5f, auto = false,
        ) { i -> finishTurn(end, i) }

        // 9. The worlds, side by side: the same race under three gravities
        scene(
            8.0, listOf(phone(250f, 2, "THE MOON", true), phone(770f, 3, "MARS", false), phone(1290f, 4, "JUPITER", false)),
            Words("Gravity changes from world to world", "", W / 2f, 1040f, centred = true, big = 58f), dim = 0.5f,
        )

        // 10. Where to play it
        RenderDebug.skip = RenderDebug.HUD
        scene(5.4, listOf(full(window().apply { controller.previewLinePx = H * 0.80f })), Words("Play Sky Bounce", "sky-bounce-2e2bb.web.app   ·   Android, iOS, desktop and web from one Kotlin codebase", W / 2f, 215f, centred = true, big = 104f), auto = false)
        RenderDebug.skip = 0
        finish()
    }
}

private fun Shot.sign(name: String) { name.forEach { controller.typeInitial(it) }; controller.confirmInitials() }

/** One frame of both players' pilots: the second's is the worse one, and plays every other frame. */
private fun pilots(shot: Shot, step: Int) {
    shot.input()
    val second = shot.controller.rival ?: return
    if (second.run.status == RunStatus.Playing && step % 2 == 0) autopilot(second.run, step).let { second.buttonSteer = if (it.steer > 0.3) 1 else if (it.steer < -0.3) -1 else 0; if (it.rescue) second.boost() }
}

private fun both(shot: Shot, frames: Int, until: () -> Boolean = { false }) {
    for (i in 0 until frames) { if (until()) break; pilots(shot, i); shot.controller.frame(1.0 / 60) }
    repeat(8) { shot.run(1, auto = false) }
}

/** A turn on Earth played by the pilot from the count on, setting off [late] frames after it; with [two], beside a second and worse one. */
private class Turn(val shot: Shot, val late: Int, val two: Boolean = false) {
    private var n = 0

    /** Plays on, without drawing, until [until]. */
    fun playTo(until: () -> Boolean) {
        shot.run(10, auto = false) // (drawn, so that the pictures are there and every frame from here on is a frame of the turn)
        shot.controller.playRace(if (two) 2 else 1, world = 0)
        while (!until()) { check(n < FPS * 100) { "the turn is over and what was to be filmed never came" }; steer(); shot.controller.frame(FRAME) }
        repeat(8) { steer(); shot.frame(auto = false) } // (everything on screen catches up)
    }

    fun playToLastSeconds() = playTo { n > FPS * 4 && shot.controller.raceSeconds <= LAST_SECONDS }

    /** The pilots' hands on the keys, for the next frame. */
    fun steer() {
        val since = n++ - Dash.COUNTDOWN.toInt() * FPS
        if (since >= late) shot.input()
        val second = shot.controller.rival ?: return
        if (since >= SECOND && second.run.status == RunStatus.Playing && (since + Dash.COUNTDOWN.toInt() * FPS) % 3 != 0) autopilot(second.run, since + Dash.COUNTDOWN.toInt() * FPS).let {
            second.buttonSteer = if (it.steer > 0.3) 1 else if (it.steer < -0.3) -1 else 0
            if (it.rescue) second.boost()
        }
    }
}

/** Two players on Earth in [shot], with the last [LAST_SECONDS] seconds to go once [play] has played it that far. */
private fun lastSeconds(shot: Shot, play: (Turn) -> Unit = { it.playToLastSeconds() }): Turn {
    for ((name, height) in ROWS) shot.controller.board.add(name, height)
    return Turn(shot, ESCAPES, two = true).also(play)
}

/** Frame [i] of the end of that turn: the last seconds are played, and then each player whose turn made the board signs it. */
private fun finishTurn(turn: Turn, i: Int) {
    val c = turn.shot.controller
    if (c.overlay !is Overlay.DashOver) return turn.steer()
    val since = i - LAST_SECONDS * FPS - 60
    if (since < 60 || since % 24 != 0 || c.entryPlayer < 0) return
    val name = if (c.entryPlayer == 0) "SKY" else "MEL"
    if (c.entryName.length < 3) c.typeInitial(name[c.entryName.length]) else c.confirmInitials()
}

/** Plays the end of the turn as it will be filmed, noting what the leaderboard's window is told and at what second. */
private fun tellBoard(out: File, to: File) {
    var frame = -1
    val said = ArrayList<Pair<Double, String>>()
    val window = object : CrowdWindow { override fun open() {}; override fun show(state: String) { said += frame / FPS.toDouble() to state } }
    val turn = lastSeconds(Shot(out, 1280, 720, touch = false, density = 1.5f, crowd = window, profile = { worlds = 0b111111 }))
    val latest = said.lastOrNull()?.second
    said.clear()
    if (latest != null) said += 0.0 to latest // (what the window was showing already)
    repeat((FINISH * FPS).toInt()) { frame = it; finishTurn(turn, it); turn.shot.frame(auto = false) }
    val c = turn.shot.controller
    println("dash film: the turn ends ${c.board.encode()}, caught ${c.raceOut} and ${c.rival?.raceOut}, ${said.size} messages for the leaderboard")
    to.parentFile.mkdirs()
    to.writeText(said.joinToString(",\n", "[", "]") { "{\"at\":${it.first},\"say\":${it.second}}" })
    turn.shot.close()
}
