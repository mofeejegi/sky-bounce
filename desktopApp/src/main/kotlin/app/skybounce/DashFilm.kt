package app.skybounce

import app.skybounce.game.Overlay
import app.skybounce.game.Screen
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

/** The rows on Earth's board before the turn that is filmed: made up, and within what the pilot climbs. */
private val ROWS = listOf("KAY" to 982, "ADA" to 847, "LIN" to 771, "JUN" to 690, "TOM" to 604, "IDA" to 548, "RAY" to 431)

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
    fun window(world: Int = 0): Shot = Shot(out, 1280, 720, touch = false, best = 212, density = 1.5f, audio = recorder, profile = { worlds = 0b11111; this.world = world })
    fun full(shot: Shot) = Pane(shot, 0f, 0f, W.toFloat(), H.toFloat(), phone = false)
    /** Gets a game to the moment that is filmed, without its noises. */
    fun ready(shot: Shot, prepare: Shot.() -> Unit): Shot { recorder.skipping = true; shot.prepare(); recorder.skipping = false; return shot }
    fun phone(x: Float, world: Int, label: String, sound: Boolean): Pane {
        val tall = 820f
        val shot = Shot(out, 390, 844, touch = true, best = 212, density = tall / 844f, audio = if (sound) recorder else SilentAudio, profile = { worlds = 0b11111 })
        ready(shot) { controller.playRace(1, world = world); skip(60 * 14) }
        return Pane(shot, x, (H - tall) / 2 + 22f, tall * 390f / 844f, tall, phone = true, label = label)
    }

    with(studio) {
        // 1. The title, over the menu's own view of her hopping in the Lowlands
        RenderDebug.skip = RenderDebug.HUD
        scene(4.6, listOf(full(window().apply { controller.previewLinePx = H * 0.80f })), Words("THE 90-SECOND DASH", "A Sky Bounce race for one player or two", W / 2f, 230f, centred = true, big = 128f), auto = false)
        RenderDebug.skip = 0

        // 2. Its start screen, and the five worlds to choose from
        val start = ready(window()) { for ((name, height) in ROWS) controller.board.add(name, height); controller.open(Screen.Dash); run(10, auto = false) }
        scene(7.6, listOf(full(start)), Words("Pick a world", "Each has its own gravity, its own air and its own board", 90f, 900f), auto = false) { i ->
            for (w in 1..4) if (i == w * 78) start.controller.chooseDashWorld(w)
            if (i == 5 * 78) start.controller.chooseDashWorld(0)
        }

        // 3. A turn, beside the ghost of the best one (which starts a third of a second ahead of the pilot)
        val solo = ready(window()) {
            controller.playRace(1, world = 1); skip(60 * 95, until = { controller.overlay is Overlay.DashOver })
            sign("KAY"); controller.playRace(1); run(30, auto = false)
        }
        scene(
            14.0, listOf(full(solo)),
            Words("Ninety seconds. How high can you get?", "", 90f, 950f, to = 6.6),
            Words("Beat the ghost of the best run", "It jumps and dives as its player did", 90f, 900f, from = 7.0), auto = false,
        ) { i -> if (i > 170) solo.input() }

        // 4. A fall, and the wait that follows it
        fun fallen(shot: Shot, frames: Int) = shot.apply { controller.playRace(1, world = 2); skip(60 * 16); controller.buttonSteer = 1; repeat(frames) { controller.frame(1.0 / 60) } }
        val before = Shot(out, 1280, 720, touch = false, density = 1.5f).run { fallen(this, 0); var n = 0; while (controller.raceHold <= 0f && n < 1200) { controller.frame(1.0 / 60); n++ }; close(); n }
        val faller = ready(window()) { fallen(this, (before - 100).coerceAtLeast(0)) }
        scene(7.4, listOf(full(faller)), Words("A fall costs time, never the turn", "Two seconds on a cloud, and back she goes", 90f, 900f), auto = false) { i ->
            if (i > 100 && faller.controller.raceHold <= 0f) faller.input()
        }

        // 5. Two players, side by side
        val pair = ready(window()) { controller.playRace(2, world = 4); both(this, 100) }
        var step = 0
        scene(11.0, listOf(full(pair)), Words("Two players, one keyboard", "The same sky at the same moment, side by side", 90f, 860f), auto = false) { pilots(pair, step++) }

        // 6. The end of a turn, and the leaderboard beside it
        val end = ready(Shot(out, 1280, 720, touch = false, density = 1.5f, audio = recorder, profile = { worlds = 0b11111 })) { toLastSeconds(this) }
        scene(
            FINISH, listOf(
                Pane(end, 48f, 330f, 890f, 501f, phone = true, label = "THE GAME", corner = 18f),
                Pane(null, 982f, 330f, 890f, 501f, phone = true, label = "THE CROWD'S SCREEN", corner = 18f, still = ::boardAt),
            ),
            Words("A leaderboard for the crowd", "A window of its own, for a second screen", W / 2f, 150f, centred = true, big = 80f, to = 7.4),
            Words("Sign it with three letters", "The ten best turns in every world stay up", W / 2f, 150f, centred = true, big = 80f, from = 7.6), dim = 0.5f, auto = false,
        ) { i -> finishTurn(end, i) }

        // 7. The worlds, side by side: the same race under three gravities
        scene(
            9.0, listOf(phone(250f, 1, "THE MOON", true), phone(770f, 2, "MARS", false), phone(1290f, 3, "JUPITER", false)),
            Words("Every world is a different race", "", W / 2f, 1040f, centred = true, big = 58f), dim = 0.5f,
        )

        // 8. Where to play it
        RenderDebug.skip = RenderDebug.HUD
        scene(5.4, listOf(full(window().apply { controller.previewLinePx = H * 0.80f })), Words("Step up and play", "sky-bounce-2e2bb.web.app   ·   Android, iOS, desktop and web from one Kotlin codebase", W / 2f, 215f, centred = true, big = 104f), auto = false)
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

/** Two players on Earth, with the last [LAST_SECONDS] seconds to go. */
private fun toLastSeconds(shot: Shot) {
    for ((name, height) in ROWS) shot.controller.board.add(name, height)
    shot.controller.playRace(2)
    both(shot, 60 * 95) { shot.controller.raceSeconds <= LAST_SECONDS && shot.controller.run.time > 1 }
}

/** Frame [i] of the end of that turn: the last seconds are played, and then each player whose turn made the board signs it. */
private fun finishTurn(shot: Shot, i: Int) {
    val c = shot.controller
    if (c.overlay !is Overlay.DashOver) return pilots(shot, i)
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
    val shot = Shot(out, 1280, 720, touch = false, density = 1.5f, crowd = window, profile = { worlds = 0b11111 })
    toLastSeconds(shot)
    said.clear()
    repeat((FINISH * FPS).toInt()) { frame = it; finishTurn(shot, it); shot.frame(auto = false) }
    println("dash film: the turn ends ${shot.controller.board.encode()}, ${said.size} messages for the leaderboard")
    to.parentFile.mkdirs()
    to.writeText(said.joinToString(",\n", "[", "]") { "{\"at\":${it.first},\"say\":${it.second}}" })
    shot.close()
}
