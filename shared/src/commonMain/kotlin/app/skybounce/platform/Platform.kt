package app.skybounce.platform

import app.skybounce.core.Worlds

/** Small string settings. Implementations must never throw: storage failures are ignored. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

/** In-memory store, used by previews, tests and as a fallback. */
class MemoryStore(private val values: MutableMap<String, String> = HashMap()) : KeyValueStore {
    override fun get(key: String): String? = values[key]
    override fun put(key: String, value: String) { values[key] = value }
}

expect fun createStore(): KeyValueStore

/** True when the primary input is touch, so on-screen controls should be shown. */
expect val isTouchPlatform: Boolean

/**
 * True where the player has asked the device itself for less motion: "Reduce motion" on an iPhone or iPad and in
 * what a browser passes on, "Remove animations" on Android. The desktop app cannot tell, and says no.
 */
expect fun deviceLessMotion(): Boolean

/** The saved [app.skybounce.core.Profile]. */
const val PROFILE_KEY = "skybounce-profile"

/** The single personal best that earlier versions saved; read once to carry it into the profile. */
const val BEST_KEY = "skybounce-best"

/**
 * The 90-Second Dash's leaderboard for [world], and the run of whoever is at the top of it (its ghost).
 * Earth's are the names without a number. (The number after "dash" goes up when the course changes, as
 * heights and ghosts from another course cannot be compared with these. board.html reads the same names.)
 */
fun dashBoardKey(world: Int): String = "skybounce-dash4-board" + dashSuffix(world)
fun dashGhostKey(world: Int): String = "skybounce-dash4-ghost" + dashSuffix(world)
/** What a world's board is kept under: each has the number it was given when it came, so Space, which came last, is 5. */
private fun dashSuffix(world: Int): String = when (Worlds.all[world].key) { "earth" -> ""; "space" -> "-5"; else -> "-${world - 1}" }

/**
 * True where the game was started for a stand at an event: it opens on the 90-Second Dash's start
 * screen, a result card left alone goes back to it, and on the main menu the Dash's row pulses. The
 * rest of the game is still there, a BACK away. The web has it as `?cloud9` and the desktop as the
 * `--cloud9` argument; a phone app never starts this way.
 */
expect fun eventStart(): Boolean

/**
 * The leaderboard for the people watching at a stand: a second window of the same browser, to be dragged
 * to a second monitor (webApp's board.html). [open] opens it, or brings it to the front, and has to be
 * called from a click. [show] tells it how the Dash stands, as a line of JSON (`GameController.crowdState`).
 * The two windows share the browser's own storage and talk to each other directly, so nothing leaves the
 * machine and no network is needed.
 */
interface CrowdWindow {
    fun open()
    fun show(state: String)
}

/** The leaderboard's window, or null where there is none to open: only the web has one. */
expect fun crowdWindow(): CrowdWindow?

/**
 * The platform's back button. The game screen sets [handler]; a platform entry point (Android's
 * activity) calls it and only leaves the app when it returns false.
 */
object AppBack {
    var handler: (() -> Boolean)? = null
}

/**
 * True where pictures are downloaded one by one after the app has started (the web), so the game
 * waits behind a loading screen until they have all arrived. Elsewhere they ship inside the app.
 */
expect val artDownloads: Boolean

/**
 * Shows a failure of the game's own code to the player, where a crash would otherwise leave a blank
 * page with nothing to report (the web). Returns false where the failure should simply be thrown.
 */
expect fun reportProblem(where: String, problem: Throwable): Boolean

/**
 * The web's debug view (webApp's debug.js, opened with ?debug). [debugSkip] is the set of
 * [app.skybounce.render.RenderDebug] bits its switches have turned on, or -1 when the debug view is
 * not open; [debugStat] hands it a line about what the game is doing. Elsewhere: -1 and nothing.
 */
expect fun debugSkip(): Int

/**
 * A try-out run: the trampoline level PLAY should start from, or -1 for an ordinary run. Only the web
 * has it (`?try=slings`, `?try=meteors` or `?try=<level>`). A try-out is not banked: no stars, bests,
 * missions or scores come of it.
 */
expect fun debugStart(): Int
expect fun debugStat(text: String)

/**
 * The device's motion sensor, for steering by tilting it. [available] is true where there is one to
 * read (a phone or tablet; never a desktop). [ask] asks the player's leave where the platform wants
 * that (the web on an iPhone or iPad, which only allows it straight from a tap) and does nothing
 * elsewhere. [listen] starts and stops the sensor, which is only on during a run. [degrees] is how far
 * the device leans to the right of level, across the screen as it is held (negative: to the left), and
 * 0 while it is not listening or nothing has been read yet.
 */
expect object Tilt {
    val available: Boolean
    fun ask()
    fun listen(on: Boolean)
    val degrees: Float
}
