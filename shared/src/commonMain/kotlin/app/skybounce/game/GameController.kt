package app.skybounce.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import app.skybounce.core.BedType
import app.skybounce.core.Config
import app.skybounce.core.Daily
import app.skybounce.core.Dash
import app.skybounce.core.DashBoard
import app.skybounce.core.DashCatch
import app.skybounce.core.DashPlace
import app.skybounce.core.DashTrace
import app.skybounce.core.GameEvent
import app.skybounce.core.GALE_LEVELS
import app.skybounce.core.GaleRules
import app.skybounce.core.HAIL_LEVELS
import app.skybounce.core.HailRules
import app.skybounce.core.MiniLevels
import app.skybounce.core.Mission
import app.skybounce.core.PACE
import app.skybounce.core.PickupKind
import app.skybounce.core.Prediction
import app.skybounce.core.Profile
import app.skybounce.core.Progression
import app.skybounce.core.predictPath
import app.skybounce.core.Run
import app.skybounce.core.RunStatus
import app.skybounce.core.RunSummary
import app.skybounce.core.SetPiece
import app.skybounce.core.Stepper
import app.skybounce.core.Tutorial
import app.skybounce.core.TutorialStep
import app.skybounce.core.Upgrade
import app.skybounce.core.Worlds
import app.skybounce.platform.Tilt
import app.skybounce.platform.debugStart
import app.skybounce.platform.deviceLessMotion
import app.skybounce.platform.AudioOut
import app.skybounce.platform.BEST_KEY
import app.skybounce.platform.KeyValueStore
import app.skybounce.platform.MemoryStore
import app.skybounce.platform.CrowdWindow
import app.skybounce.platform.crowdWindow
import app.skybounce.platform.dashBoardKey
import app.skybounce.platform.dashGhostKey
import app.skybounce.platform.eventStart
import app.skybounce.platform.PROFILE_KEY
import app.skybounce.platform.SilentAudio
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
fun epochSeconds(): Long = Clock.System.now().epochSeconds

/** Which full screen is showing. [Game] is a run in progress (or its summary); the rest are menus. */
enum class Screen { Menu, Game, Shop, Journal, Scores, Minis, Settings, Dash }

/**
 * A mini-game: one section of the sky played by itself. The run starts on trampoline
 * [start] of the chosen world (always with the boost) and ends when the section is beaten
 * or she is lost. Nothing in it is banked; only the highest level beaten is kept, or the best time where there are
 * no levels ([timed]). The order here is the order of those in the save, so new ones go at the end.
 */
enum class MiniGame(val title: String, val blurb: String, val goal: String, val start: Int) {
    Springs("SPRINGS", "Throw the three trampolines up, then climb them before they sink.", "Reach the trampoline above the gap.", 113),
    Chase("THE CHASE", "The Keeper is coming with his net. Stay ahead of him all the way up.", "Reach the cloud before the Keeper reaches you.", 377),
    Meteors("METEOR SHOWER", "The only way up is on the backs of falling rocks.", "Climb the meteors to the cloud above them.", 125),
    Seesaw("SEESAW", "Throw the rock up, then land on your end as it lands: the double bounce.", "Be touching down on your end as the rock lands.", 287),
    Hail("HAILSTORM", "Stones fall straight down. Dodge them, or dash to break them.", "Reach the rising air under the storm's cloud.", 168),
    Gale("THE GALE", "A gust crosses the sky and back. The sails it fills throw you three up.", "Climb the sails to the cloud above the wind.", 308);

    /** True for the one with nothing to set: it goes by the time it is beaten in. */
    val timed: Boolean get() = this == Seesaw
    /** A result or a best of this game, in words: a time in hundredths of a second, or a level. */
    fun words(n: Int): String = if (timed) "${miniClock(n)} s" else "${if (this == Springs) "height" else "level"} $n"
}

/** What the player has set the mini-games to, from the list of them. (See [MiniLevels]; it lasts until the game is closed.) */
data class MiniSettings(
    val height: Int = 7, val chase: Int = 3, val meteors: Int = 1, val hail: Int = 2, val gale: Int = 2,
    /** Hailstorm: over a meteor shower, instead of at the entrance of a zone. */
    val hailOverMeteors: Boolean = false,
)

/** One thing to set in a mini-game, as its row shows it: the value and what it can be, its name, what it does, and how hard that is next to a run. */
class MiniChoice(val value: Int, val range: IntRange, val name: String, val does: String, val difficulty: String)

/**
 * What the HUD shows, except the fast-changing altitude, peak and star count (see [GameController.altitude]).
 * Replaced only when a displayed value changes, so the HUD recomposes a few times per bounce at most.
 */
data class HudState(
    val status: RunStatus = RunStatus.Ready,
    val combo: Int = 0,
    val rescue: Boolean = true,
    val charged: Int = 0,
    val dash: Int = 0,
    val slowSeconds: Int = 0,
    val balloon: Int = 0,
    /** False in the hard no-boost mode: there is no boost to show or press. */
    val boost: Boolean = true,
    /** A hailstone has stunned her, and the boost and the dash are frozen: whole seconds left, 0 when they are not ([GameController.stun] is the exact part). */
    val frozen: Int = 0,
    val fall: Int = 0,
    val zone: String = "THE LOWLANDS",
)

/** What the tutorial's coach card shows. Replaced only when the step, its progress or the way she is steered changes. [tilt] is true while she is steered by tilting. */
data class Coach(val step: TutorialStep, val progress: Int, val goal: Int, val tilt: Boolean = false)

sealed interface Overlay {
    data object None : Overlay
    data class GameOver(val summary: RunSummary) : Overlay
    /** A mini-game ended, [won] or lost. [score] is the level it was played at, or the time it took (see [MiniGame.words]); [best] is the best there is after this one (0: not beaten yet). */
    data class MiniOver(val game: MiniGame, val won: Boolean, val score: Int, val best: Int, val newBest: Boolean) : Overlay
    /** A turn of the 90-Second Dash ended: the height each player reached (one or two of them). */
    data class DashOver(val scores: List<Int>) : Overlay
}

/** A turn of the 90-Second Dash in progress: how many are playing it side by side (1 or 2). */
class Race(val players: Int)

/**
 * Composition root for one game session: owns the pure simulation, the fixed-step driver, the
 * presentation scene and the saved profile, and adapts normalized input and lifecycle to them.
 */
class GameController(
    private val store: KeyValueStore, private val now: () -> Long = ::epochSeconds, audio: AudioOut = SilentAudio,
    /** True for the second player's half of a two-player Dash: a silent game with no save, driven by the first player's. */
    val guest: Boolean = false,
    /**
     * True where the game was started for a stand at an event: it opens on the Dash, and a result card
     * left alone goes back to the Dash's start screen. The rest of the game is still a BACK away, and on
     * the main menu the Dash's row pulses, so that it is the first thing a passer-by sees.
     */
    val event: Boolean = !guest && eventStart(),
    /** The leaderboard for the people watching, in a browser window of its own: on the web. Null everywhere else. */
    val crowd: CrowdWindow? = if (guest) null else crowdWindow(),
    /** Whether the device itself is set to show less motion. */
    private val deviceStill: () -> Boolean = ::deviceLessMotion,
) {
    /** Everything that outlives a run. Plain data: read [profileVersion] in UI that shows it. */
    val profile: Profile = Profile.decode(store.get(PROFILE_KEY)).also { p ->
        // carry over the single best score that versions before the profile saved
        if (store.get(PROFILE_KEY) == null) p.best[0] = store.get(BEST_KEY)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    }
    val progression = Progression(profile)
    val sound = Sound(audio).also { it.effectsOn = profile.sound; it.musicOn = profile.music }
    val run = Run()
    val stepper = Stepper()
    val scene = Scene()

    var screen by mutableStateOf(if (event) Screen.Dash else Screen.Menu)
        private set

    /** Bumped whenever the profile changes, so menus that show it recompose. */
    var profileVersion by mutableIntStateOf(0)
        private set

    /** Zones the next run will skip (a paid head start); 0 = start from the ground. */
    var headStart by mutableIntStateOf(0)
        private set

    /** True when the current (or last) run is the daily sky. */
    var daily by mutableStateOf(false)
        private set

    var hud by mutableStateOf(HudState())
        private set
    /** How much of the time a hailstone stuns her for is left, 1 to 0. Read only while drawing, as it changes every frame. */
    var stun by mutableFloatStateOf(0f)
        private set

    /**
     * Altitude, peak and stars change many times a second. They are separate states, refreshed about
     * 12 times a second, and read only in the draw phase of small readouts, so the rest of the HUD is
     * not recomposed and re-laid-out on every change (that caused visible hitches on Android).
     */
    var altitude by mutableIntStateOf(0)
        private set
    var peak by mutableIntStateOf(0)
        private set
    var runStars by mutableIntStateOf(0)
        private set
    private var readoutTimer = 0f
    var overlay by mutableStateOf<Overlay>(Overlay.None)
        private set
    /** The dotted line of where she will come down: a setting on the menu, off unless the player turns it on. */
    val showPath: Boolean get() = profile.aim

    /** Bumped every rendered frame; the canvas reads it to redraw. */
    var frame by mutableLongStateOf(0L)
        private set

    // Normalized input, written by the UI layer.
    var leftHeld = false
    var rightHeld = false
    var buttonSteer = 0
    var pointerX: Double? = null

    // Interpolated values for the renderer.
    var alpha = 1f
        private set
    var playerX = run.player.x.toFloat()
        private set
    var playerY = run.player.y.toFloat()
        private set
    var viewHeight = 540f

    /**
     * Pixels at the bottom of the view covered by touch controls (0 without them). The renderer keeps
     * the action above this band: the landing line sits higher and falls are followed before she
     * reaches it. Set by the UI layer.
     */
    var bottomReservePx = 0f

    /** Pixels at the top of the view under a notch or a status bar. Set by the UI layer. */
    var topInsetPx = 0f

    /** Set by the renderer, in world units: where the landing line sits, and the height above the reserve. */
    var focusY = 400f
    var safeHeight = 640f

    /** Set by the renderer: visible width in world units (less than the world's 760 when zoomed in). */
    var viewWidth = 760f

    /** Set by the renderer: pixels per world unit and the playfield's left edge in pixels. */
    var viewScale = 1f
    var viewOffsetX = 0f

    /** The results of a run that ended in the fiend's net, held back for [overDelay] seconds. */
    private var overPending: Overlay? = null
    private var overDelay = 0f
    /** Seconds the result card of a run or a mini-game has been up. (The Dash's has [raceIdle].) */
    private var cardFor = 0f
    private val events = ArrayList<GameEvent>()
    private val finished = ArrayList<Mission>()
    /** The new kinds of trampoline already landed on in this run (each is explained once). */

    /** Today's day number (UTC), which picks the daily sky. */
    val day: Long get() = Daily.dayOf(now())

    /** The best height the current run is trying to pass (the ribbon in the sky). */
    val bestToBeat: Int get() = run.cfg.bestToBeat
    /** True while nobody is playing: a menu is up, or the run is paused or over. */
    val quiet: Boolean get() = screen != Screen.Game || run.status == RunStatus.Paused || run.status == RunStatus.Over
    /** What the ribbon is called: the player's own best, or in the Dash the height at the top of its board. */
    val ribbonLabel: String get() = if (race != null) "TOP OF THE BOARD" else "YOUR BEST"

    /** Behind a menu she is stood where the menu leaves room for her: over its card, or beside it in a wide window. */
    val previewHigh: Boolean get() = screen != Screen.Game

    /**
     * Set by the menu layout: the y (in pixels from the top of the window) of the top edge of the panel
     * she is shown above. The renderer stands her trampoline just above it, whatever the screen's shape,
     * and it follows the menu as it scrolls. NaN until a menu has been laid out.
     */
    var previewLinePx = Float.NaN

    /** Set by a menu laid out beside her (a wide window): the x, in pixels, of the middle of the sky left for her. NaN: the middle of the window. */
    var previewCenterPx = Float.NaN

    /**
     * True while the run is only the idle scene behind the menus: she bounces on the first trampoline
     * of the selected world. It is the real simulation, steered to stay over that trampoline, but it
     * earns nothing, makes no sound and shows none of a run's furniture.
     */
    // Declared above the init block on purpose: initialisers run in order, and preview() sets it.
    var demo = false
        private set
    private val demoEvents = ArrayList<GameEvent>()

    /**
     * The first-time tutorial while it is being played: a practice sky where nothing is banked and a
     * fall never ends the run. [coach] is what its card shows; null in every ordinary run.
     */
    private var tutorial: Tutorial? = null
    var coach by mutableStateOf<Coach?>(null)
        private set

    /**
     * Seconds since the player last steered, boosted or dashed in the tutorial. Its gesture hint (the
     * thumb) plays only once they have been idle for [CUE_WAIT], and is gone the moment they touch:
     * a hint that keeps looping over somebody's own attempt is in the way.
     */
    var coachIdle = 0f
        private set

    /** Where the tutorial's gesture hint leads: the middle of the trampoline above her highest landing, in world units. */
    fun coachAim(): Float {
        val next = run.topLevel + 1
        for (p in run.platforms) if (p.i == next) return p.x.toFloat()
        return run.player.x.toFloat()
    }

    /** The mini-game being played, or null in every other run. */
    var mini by mutableStateOf<MiniGame?>(null)
        private set
    var miniSettings by mutableStateOf(MiniSettings())
        private set
    /** The level whose landing beats the Hailstorm mini-game over the meteors, or -1 at the entrance of a zone. */
    private var miniTop = -1
    /** What the mini-game being played was set to. */
    private var miniAt = 0

    /** What there is to set in [game], or null. */
    fun miniChoice(game: MiniGame): MiniChoice? {
        val s = miniSettings
        // A run has [first] to [last], and they are easy, medium and hard by thirds. What is below them is very easy,
        // and what is above them very hard.
        fun difficulty(value: Int, first: Int, last: Int): String = when {
            value < first -> "Very easy"
            value > last -> "Very hard"
            3 * (value - first) < last - first -> "Easy"
            3 * (value - first) > 2 * (last - first) -> "Hard"
            else -> "Medium"
        }
        fun level(value: Int, first: Int, last: Int, does: String, most: Int = MiniLevels.COUNT) =
            MiniChoice(value, 1..most, "Level $value", does, difficulty(value, first, last))
        fun times(x: Double): String = (x * 100).roundToInt().let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }
        return when (game) {
            MiniGame.Springs -> MiniChoice(
                s.height, MiniLevels.HEIGHTS, "Height ${s.height}", "${(s.height * run.cfg.gap / run.cfg.unitsPerMeter).roundToInt()} m to climb",
                difficulty(s.height, 7, 8),
            )
            MiniGame.Chase -> level(s.chase, 3, 6, "Keeper speed ×${times(MiniLevels.pace(s.chase))}")
            MiniGame.Meteors -> level(s.meteors, 1, 9, "Falling speed ×${times(MiniLevels.fall(s.meteors))}")
            // (one scale for both places, so that a level is as hard in name at the one as at the other)
            MiniGame.Hail -> HAIL_LEVELS[s.hail - 1].let { hail ->
                val steps = HailRules().hailSteps
                fun meters(units: Double) = (units / run.cfg.unitsPerMeter).roundToInt()
                level(s.hail, steps.first(), steps.last(), "${meters(hail.speed * min(1.0, Worlds.all[profile.world].gravity))} m/s, ${meters(hail.gap)} m apart", HAIL_LEVELS.size)
            }
            MiniGame.Gale -> GALE_LEVELS[s.gale - 1].let { gale ->
                val steps = GaleRules().galeSteps
                fun meters(units: Double) = (units / run.cfg.unitsPerMeter).roundToInt()
                level(s.gale, steps.first(), steps.last(), "Gusts of ${meters(gale.wind)} m/s, sails ${meters(gale.apart)} m apart", GALE_LEVELS.size)
            }
            MiniGame.Seesaw -> null
        }
    }

    /** Sets [game] one step higher or lower. */
    fun stepMini(game: MiniGame, by: Int) {
        val choice = miniChoice(game) ?: return
        val to = (choice.value + by).coerceIn(choice.range)
        miniSettings = when (game) {
            MiniGame.Springs -> miniSettings.copy(height = to)
            MiniGame.Chase -> miniSettings.copy(chase = to)
            MiniGame.Meteors -> miniSettings.copy(meteors = to)
            MiniGame.Hail -> miniSettings.copy(hail = to)
            MiniGame.Gale -> miniSettings.copy(gale = to)
            MiniGame.Seesaw -> miniSettings
        }
        sound.tap()
    }
    fun hailOverMeteors(on: Boolean) { miniSettings = miniSettings.copy(hailOverMeteors = on); sound.tap() }

    /** What beats [game], in words. */
    fun miniGoal(game: MiniGame): String = if (game == MiniGame.Hail && miniSettings.hailOverMeteors) "Climb the meteors to the storm's cloud." else game.goal

    /** The result of a mini-game just beaten, held back for [miniDelay] seconds so that the last landing is seen. */
    private var miniPending: Overlay.MiniOver? = null
    private var miniDelay = 0f

    /**
     * The world the Dash is played in: chosen on its start screen, and every world is open there. It is
     * not part of the save, so it never moves the world PLAY starts from.
     * (Declared above the init block on purpose: at a stand the first scene drawn is this world's.)
     */
    var dashWorld by mutableIntStateOf(0)
        private set

    /**
     * The second player's game in a two-player Dash: the same sky, in its own half of the window.
     * (Above the init block, like the others here: preview() reads it.)
     */
    var rival by mutableStateOf<GameController?>(null)
        private set

    /**
     * True while there is less motion on the screen: no shaking and no flashes, and what only drifts and sways
     * is still. It goes by the player's own choice in the settings, or by the device's setting until there is one.
     */
    var lessMotion by mutableStateOf(false)
        private set

    private fun readMotion() {
        lessMotion = if (profile.lessMotion == Profile.AS_DEVICE) deviceStill() else profile.lessMotion == 1
        scene.reducedMotion = lessMotion
        rival?.scene?.reducedMotion = lessMotion
    }

    init {
        readMotion()
        preview()
    }

    /** True where the device has a motion sensor, so the tilt setting can be offered. */
    val tiltAvailable: Boolean get() = Tilt.available
    /** True while she is steered by tilting the device: the setting is on and there is a sensor. Touch-and-drag steering is then off. */
    val tilting: Boolean get() = profile.tilt && Tilt.available

    /**
     * Normalized steering, -1..1. Keys and buttons give full deflection. A touch drag eases toward
     * the finger with the same air control as the keys (it never snaps the velocity, unlike v0.2).
     */
    val steer: Double
        get() {
            val digital = ((if (rightHeld) 1 else 0) - (if (leftHeld) 1 else 0) + buttonSteer).coerceIn(-1, 1)
            if (digital != 0) return digital.toDouble()
            // steering by tilt: nothing inside a small dead zone round level, then more the further it leans
            if (tilting) {
                val lean = Tilt.degrees.toDouble()
                val past = abs(lean) - TILT_DEAD
                return if (past <= 0) 0.0 else (sign(lean) * past / (TILT_FULL - TILT_DEAD)).coerceIn(-1.0, 1.0)
            }
            val target = pointerX ?: return 0.0
            return ((target - run.player.x) / 70.0 - run.player.vx / 300.0).coerceIn(-1.0, 1.0)
        }

    /**
     * The way the player is steering right now: -1 left, 1 right, 0 neither. A key or button, or a finger
     * clearly to one side of her. (Unlike [steer] it does not ease off or swing back as she nears the
     * finger, so it says what the player wants, and she faces that way at once.)
     */
    val intent: Int
        get() {
            val digital = ((if (rightHeld) 1 else 0) - (if (leftHeld) 1 else 0) + buttonSteer).coerceIn(-1, 1)
            if (digital != 0) return digital
            if (tilting) return Tilt.degrees.let { if (it > TILT_FACE) 1 else if (it < -TILT_FACE) -1 else 0 }
            val target = pointerX ?: return 0
            val away = target - run.player.x
            return if (away > 34.0) 1 else if (away < -34.0) -1 else 0
        }

    /** Flight prediction for the dotted path, refreshed every other frame to keep frames cheap. */
    var prediction: Prediction? = null
        private set

    // ---- Menus --------------------------------------------------------------------

    private fun save() {
        store.put(PROFILE_KEY, profile.encode())
        profileVersion++
    }

    /** Sets the idle scene behind the menus to the selected world (behind the Dash's start screen, the world the Dash is set to). */
    private fun preview() {
        run.configure(progression.configFor(Config(), if (screen == Screen.Dash) dashWorld else profile.world, false, day, 0).copy(
            startLevel = 0,
            setPieces = false, bestToBeat = 0,
            // a gentle hop about her own height, so she stays between the title and the menu
            launchNormal = 340.0, launchMinUpSpeed = 300.0, comboLift = 0.0, spawnVy = -340.0,
        ))
        run.start()
        keepOnlyFirstBed()
        demo = true
        stepper.reset()
        scene.reset()
        scene.cam = 0f
        scene.bannerT = 99f
        refreshHud()
    }

    /** The idle scene has one trampoline, so she can never land on the next one up and climb away. */
    private fun keepOnlyFirstBed() {
        if (run.platforms.size > 1) run.platforms.removeAll { it.i != 0 }
    }

    /** One frame of the idle scene: hold her over the trampoline and pass on only the landing effects. */
    private fun demoFrame(dt: Double) {
        val bed = run.platforms.first()
        val hold = ((bed.x - run.player.x) / 70.0 - run.player.vx / 300.0).coerceIn(-1.0, 1.0)
        events.clear()
        stepper.advance(run, hold, null, dt, events)
        demoEvents.clear()
        // a plain landing every time: no perfect-landing fanfare, combo or stars on the menu
        for (e in events) if (e is GameEvent.Landed) demoEvents += e.copy(perfect = false, combo = 0, charged = false, stars = 0)
        if (demoEvents.isNotEmpty()) scene.apply(run, demoEvents)
        run.combo = 0
        run.starCount = 0
        keepOnlyFirstBed()
        if (run.status != RunStatus.Playing) preview() // cannot happen over a trampoline, but never leave her gone
    }

    fun open(to: Screen) {
        if (to == Screen.Game) return
        val target = to
        sound.tap()
        val from = screen
        if (from == Screen.Game) { bank(); endRace(); tutorial = null; coach = null; mini = null; miniPending = null; overlay = Overlay.None }
        previewLinePx = Float.NaN
        if (target == Screen.Dash) syncBoard()
        screen = target
        // the scene behind the menus is the chosen world's; behind the Dash's start screen it is the Dash's
        if (from == Screen.Game || ((from == Screen.Dash) != (target == Screen.Dash) && dashWorld != profile.world)) preview()
    }

    /** Selects a starting world, buying it first if it is locked. False if the stars are missing. */
    fun chooseWorld(w: Int): Boolean {
        val before = profile.stars
        if (!profile.chooseWorld(w)) return false
        paid(before)
        headStart = 0
        save()
        preview()
        return true
    }

    fun buyUpgrade(u: Upgrade): Boolean = bought { profile.buyUpgrade(u) }
    fun chooseScarf(i: Int): Boolean = bought { profile.chooseScarf(i) }
    fun chooseJacket(i: Int): Boolean = bought { profile.chooseJacket(i) }

    private inline fun bought(change: () -> Boolean): Boolean {
        val before = profile.stars
        if (!change()) return false
        paid(before)
        save()
        return true
    }

    /** A purchase rings; choosing something already owned just taps. */
    private fun paid(starsBefore: Int) { if (profile.stars < starsBefore) sound.play("buy", 0.8f) else sound.tap() }

    fun toggleSound() {
        profile.sound = !profile.sound
        sound.effectsOn = profile.sound
        sound.tap()
        save()
    }

    /** Switches the hard "no boost" mode on or off for the runs that follow. */
    fun toggleNoBoost() {
        profile.noBoost = !profile.noBoost
        sound.tap()
        save()
    }

    /** Switches steering by tilt on or off. Turning it on is also when the web asks the player's leave to read the sensor. */
    fun toggleTilt() {
        profile.tilt = !profile.tilt
        if (profile.tilt) Tilt.ask()
        sound.tap()
        save()
    }

    /** Switches the aim dots (the dotted line of where she will come down) on or off. */
    fun toggleAim() {
        profile.aim = !profile.aim
        sound.tap()
        save()
    }

    /** Switches less motion on or off, from however it is now. From then on it is the player's choice, whatever the device says. */
    fun toggleLessMotion() {
        profile.lessMotion = if (lessMotion) 0 else 1
        readMotion()
        sound.tap()
        save()
    }

    fun toggleMusic() {
        profile.music = !profile.music
        sound.musicOn = profile.music
        sound.tap()
        save()
    }

    /** Steps the head start up or down, within where she has been and what the stars can pay. */
    fun stepHeadStart(delta: Int) {
        val max = progression.maxHeadStart(profile.world)
        var next = (headStart + delta).coerceIn(0, max)
        while (next > 0 && progression.headStartCost(next) > profile.stars) next--
        if (next != headStart) sound.tap()
        headStart = next
    }

    // ---- Actions ---------------------------------------------------------------

    /**
     * Space / Enter, and the BOOST button: start from the menu, boost in a run, continue from a pause, go again after
     * a run once its card has been up for [CARD_WAIT]. [held] is true for a key that is only repeating.
     */
    fun primary(held: Boolean = false) {
        when {
            screen == Screen.Menu -> play(false)
            screen == Screen.Dash -> playRace(1)
            screen != Screen.Game -> {}
            // the tutorial's last card only explains; the same key that boosts says "ready" (after a moment to read it)
            tutorial?.step == TutorialStep.Fall && run.status == RunStatus.Playing -> { if ((tutorial?.stepTime ?: 0.0) > 1.5) finishTutorial() }
            // (not at once, and not by a key that has been down since before: whoever was still pressing boost as it ended should see the result)
            overlay is Overlay.GameOver || overlay is Overlay.MiniOver -> { if (!held && cardFor > CARD_WAIT) restart() }
            overlay is Overlay.DashOver -> { if (!held && entryPlayer < 0 && raceIdle > CARD_WAIT) restart() }
            // (nor before there is a card: the Keeper's net is still coming down over her)
            overPending != null && run.status == RunStatus.Over -> {}
            // (her turn has just ended early: whoever was still pressing boost should see how, and see the result)
            raceOut >= 0 -> { if (halted) togglePause() }
            run.status == RunStatus.Over || run.status == RunStatus.Ready -> restart()
            run.status == RunStatus.Paused -> togglePause()
            else -> boost()
        }
    }

    /** The rescue boost, and nothing else: what a player's boost key does in a two-player Dash. */
    fun boost() { if (!demo && raceWait <= 0f && raceHold <= 0f) { coachIdle = 0f; stepper.queueRescue(run) } }

    /** Escape / back: leave a menu, or pause and resume a run. Returns false if there was nothing to do. */
    fun back(): Boolean = when {
        screen == Screen.Shop || screen == Screen.Journal || screen == Screen.Scores || screen == Screen.Minis || screen == Screen.Settings -> { open(Screen.Menu); true }
        screen == Screen.Dash -> { open(Screen.Menu); true }
        screen == Screen.Game && overlay is Overlay.DashOver -> { open(Screen.Dash); true }
        screen == Screen.Game && overlay is Overlay.MiniOver -> { open(Screen.Minis); true }
        screen == Screen.Game && run.status == RunStatus.Over && race == null -> { open(Screen.Menu); true }
        screen == Screen.Game -> { togglePause(); true }
        else -> false
    }

    /** [dir] -1 or 1 dashes that way; 0 follows the held steering, then the current velocity. */
    fun dash(dir: Int = 0) { if (!demo && raceWait <= 0f && raceHold <= 0f) { coachIdle = 0f; stepper.queueDash(run, dir) } }

    /**
     * A finger is down on the sky, or the main key is held. Swinging round a slingshot body this winds
     * her up, and letting go flings her; anywhere else it does nothing by itself.
     */
    var pointerHeld = false
    var keyHeld = false
    /** True while she swings round a slingshot body: steering, the boost and the dash wait until she lets go. */
    val swinging: Boolean get() = run.orbitSling != null && run.status == RunStatus.Playing

    /** Starts a run in the selected world, or today's daily sky. A new player's first run is the tutorial. */
    fun play(daily: Boolean) {
        if (!daily && !profile.tutorial && debugStart() < 0) { startTutorial(); return }
        tutorial = null; coach = null; mini = null; miniPending = null; endRace()
        if (profile.tilt) Tilt.ask() // (PLAY is a tap, which is when a browser lets the page ask)
        sound.tap()
        bank() // a run that was abandoned still counts
        val today = day
        var zones = if (daily) 0 else headStart
        var cfg = progression.configFor(Config(), profile.world, daily, today, zones, profile.noBoost)
        // a try-out run (the web's ?try= link) starts just under a set piece and is not banked
        val tryFrom = if (daily) -1 else debugStart()
        if (tryFrom >= 0) cfg = progression.configFor(Config(), profile.world, false, today, 0, profile.noBoost).copy(startLevel = tryFrom, bestToBeat = 0)
        else if (!progression.begin(cfg, daily, today, zones)) {
            // the head start cannot be paid for any more: start from the ground instead
            zones = 0; headStart = 0
            cfg = progression.configFor(Config(), profile.world, daily, today, 0, profile.noBoost)
            progression.begin(cfg, daily, today, 0)
        }
        this.daily = daily
        demo = false
        run.configure(cfg)
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        overlay = Overlay.None
        screen = Screen.Game
        runStars = 0
        save()
        handle(events)
    }

    /**
     * Sets this (silent, unsaved) game going at trampoline [level] of [world] and plays it on for [frames] frames
     * (each a sixtieth of a second of the sky's own time) with [steer] held, for a scene that is only drawn to ready the graphics card (see `Rehearsal`).
     */
    internal fun rehearse(world: Int, level: Int, frames: Int, steer: Int) {
        demo = false
        run.configure(progression.configFor(Config(), world, false, 0, 0).copy(startLevel = level, bestToBeat = (level * 11.5).toInt() + 12))
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        screen = Screen.Game
        handle(events)
        // everything she can carry or do at once
        run.charged = 3; run.balloon = 2; run.dash = 1
        buttonSteer = steer
        repeat(frames) { if (it == frames - 6) { dash(1); scene.celebrate(run) }; frame(1.0 / 60 / PACE) }
    }

    /** Another run of the same kind. */
    fun restart() { val game = mini; val r = race; if (tutorial != null) startTutorial() else if (r != null) playRace(r.players) else if (game != null) playMini(game) else play(daily) }

    // ---- Mini-games ------------------------------------------------------------

    /**
     * Starts [game]: a run from just under one section of the sky, in the chosen world and with the
     * no-boost switch as it is set. Like the web's try-out links it is not banked (no stars, bests,
     * scores or missions); it is timed, and ends when the section is beaten or she is lost.
     */
    fun playMini(game: MiniGame) {
        tutorial = null; coach = null; endRace()
        if (profile.tilt) Tilt.ask()
        sound.tap()
        bank() // a run that was abandoned still counts
        val set = miniChoice(game)?.value ?: 0
        val cfg = progression.configFor(Config(), profile.world, false, day, 0).copy(startLevel = game.start, bestToBeat = 0).let {
            when (game) {
                MiniGame.Springs -> MiniLevels.springs(it, set)
                MiniGame.Chase -> MiniLevels.chase(it, set)
                MiniGame.Meteors -> MiniLevels.meteors(it, set)
                MiniGame.Hail -> MiniLevels.hail(it, set)
                MiniGame.Gale -> MiniLevels.gale(it, set)
                MiniGame.Seesaw -> it
            }
        }
        daily = false
        demo = false
        mini = game; miniPending = null; miniTop = -1; miniAt = set
        run.configure(cfg)
        if (game == MiniGame.Hail && miniSettings.hailOverMeteors) {
            // the first shower of a run that has hail, from where she is warned of it
            val storm = (0..9).firstNotNullOf { run.hailOver(it) }
            miniTop = storm.top
            run.configure(cfg.copy(startLevel = storm.from))
        }
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        overlay = Overlay.None
        screen = Screen.Game
        runStars = 0
        handle(events)
    }

    /** The highest level beaten in [game], or its best time in hundredths of a second if it is [MiniGame.timed] (0: not beaten yet). */
    fun miniBest(game: MiniGame): Int = (if (game.timed) profile.miniBest else profile.miniLevel)[game.ordinal]

    /** True once the section of [game] is behind her. */
    private fun miniBeaten(game: MiniGame, events: List<GameEvent>): Boolean = when (game) {
        // on the trampoline above the launcher puzzle's gap
        MiniGame.Springs, MiniGame.Seesaw -> run.topLevel >= game.start + run.liftGapOf(game.start)
        // the Keeper gave up at the cloud
        MiniGame.Chase -> events.any { it is GameEvent.ChaseEnded }
        // up in the rising air, or on the cloud that tops the shower
        MiniGame.Hail -> if (miniTop < 0) run.inThermal(run.player.y) else run.topLevel >= miniTop
        // on the cloud that tops the shower, or the gale
        MiniGame.Meteors, MiniGame.Gale -> run.pieceAt(game.start + 1).let { it >= 0 && run.topLevel >= run.pieceFirstLevel(it) + run.pieceLevels(it) - 1 }
    }

    /** Checks the mini-game's goal after a step, and shows its result a moment after it is beaten. */
    private fun followMini(dt: Double, events: List<GameEvent>) {
        val game = mini ?: return
        val pending = miniPending
        if (pending != null) {
            miniDelay -= dt.toFloat()
            if (miniDelay > 0f) return
            miniPending = null
            if (run.status == RunStatus.Playing) { this.events.clear(); run.togglePause(this.events); clearInput() }
            if (run.status != RunStatus.Over) { overlay = pending; refreshHud() }
        } else if (overlay == Overlay.None && run.status == RunStatus.Playing && miniBeaten(game, events)) {
            val score = if (game.timed) max(1, (run.clock * 100).roundToInt()) else miniAt
            val newBest = if (game.timed) profile.miniTime(game.ordinal, score, false) else profile.miniBeaten(game.ordinal, score)
            if (newBest) save()
            miniPending = Overlay.MiniOver(game, true, score, miniBest(game), newBest)
            miniDelay = 1.1f
            scene.celebrate(run)
            sound.play("mission", 0.9f)
        }
    }


    // ---- The 90-Second Dash ------------------------------------------------------

    /** The Dash's leaderboards, kept on this machine: one for each world, and the run of whoever is at the top of each. */
    private val boards = Array(Profile.WORLDS) { DashBoard.decode(store.get(dashBoardKey(it))) }
    private val champions = Array(Profile.WORLDS) { DashTrace.decode(store.get(dashGhostKey(it))) }
    /** The board of the world the Dash is set to. */
    val board: DashBoard get() = boards[dashWorld]
    private var champion: DashTrace
        get() = champions[dashWorld]
        set(value) { champions[dashWorld] = value }
    /** Each board as this window last read or wrote it, to tell when another window of the game has written since. */
    private val boardsSaved = Array(Profile.WORLDS) { store.get(dashBoardKey(it)) }

    /** Reads the board and its ghost again if another window has changed them, so that neither window writes over the other's turns. */
    private fun syncBoard() {
        val saved = store.get(dashBoardKey(dashWorld))
        if (saved == boardsSaved[dashWorld]) return
        boardsSaved[dashWorld] = saved
        boards[dashWorld] = DashBoard.decode(saved)
        champion = DashTrace.decode(store.get(dashGhostKey(dashWorld)))
        boardVersion++
    }

    private fun saveBoard() {
        store.put(dashBoardKey(dashWorld), board.encode())
        boardsSaved[dashWorld] = store.get(dashBoardKey(dashWorld)) // (read back: where nothing can be stored, there is nothing to sync with)
    }

    /** Sets the world the Dash is played in, and shows it behind the start screen. */
    fun chooseDashWorld(w: Int) {
        if (w !in 0 until Profile.WORLDS || w == dashWorld || screen == Screen.Game) return
        dashWorld = w
        syncBoard()
        sound.tap()
        preview()
    }
    /** Bumped whenever the board changes, so that screens that show it recompose. */
    var boardVersion by mutableIntStateOf(0)
        private set

    /** The turn of the Dash being played (or just ended), or null in every other run. */
    var race by mutableStateOf<Race?>(null)
        private set
    /** The count before a turn starts (3, 2, 1), or 0 once it is under way. */
    var raceCount by mutableIntStateOf(0)
        private set
    /** How long a turn lasts, in seconds: ninety, or ten for a try-out (the web's `?try=` link). */
    private val raceLength: Double get() = if (debugStart() >= 0) Dash.TRY_SECONDS else Dash.SECONDS
    /** Whole seconds left on the clock. */
    var raceSeconds by mutableIntStateOf(Dash.SECONDS.toInt())
        private set
    private var raceWait = 0f
    private val falls = DashCatch()
    /** Seconds until she is let go after a fall in the Dash, 0 when she is free: the renderer shows it running out. */
    val raceHold: Float get() = falls.left.toFloat()
    /** True once this turn's clock has run out. */
    var raceDone = false
        private set
    /** Whole seconds that were left when this player's turn ended early, in the Keeper's net or under the seesaw's rock, or -1. */
    var raceOut = -1
        private set
    /** Where on the course this player's turn ended: what the result card shows them failing at. */
    var racePlace = DashPlace.Trampolines
        private set
    /** ... and the zone, for the sky behind it. */
    var raceZone = 0
        private set
    /** Seconds since then: what happened is seen before the result card appears. */
    private var outFor = 0f
    /** Her turn ended early and there is nothing more of it to see: at once under the seesaw's rock, which the card's own scene shows, and a moment later in the Keeper's net. */
    private val outSeen: Boolean get() = raceOut >= 0 && (scene.crushed || outFor > CAUGHT_HOLD)
    /** True while the game is paused. (With one of two players caught, only the other's run can be.) */
    private val halted: Boolean get() = run.status == RunStatus.Paused || rival?.run?.status == RunStatus.Paused
    private val trace = DashTrace()
    /** Seconds since anybody touched anything on the Dash's result card. At a stand, a card left alone goes back to the start, unless it is asking for initials. */
    private var raceIdle = 0f

    /** Where the ghost of the board's best turn is now, in world units, or null when there is none to show. */
    var ghost: Pair<Float, Float>? = null
        private set
    /**
     * How the ghost is drawn: her own joints, moved by its flight as hers are by hers; the way it is turned (-1 facing left
     * to 1 facing right, through 0 facing us); how far it leans into its sideways speed (radians); and where it was a
     * moment ago, for the streak behind it.
     */
    val ghostRig = Rig()
    var ghostSide = 1f
        private set
    var ghostLean = 0f
        private set
    private var ghostFace = 1
    private var ghostLanded = 0f
    /** x and y of the ghost [GHOST_TAIL] steps back in time, nearest first; NaN where there is nothing. */
    val ghostTail = FloatArray(GHOST_TAIL * 2) { Float.NaN }
    val ghostName: String get() = board.entries.firstOrNull()?.name ?: ""

    /**
     * Whose initials are being asked for on the result card (0 or 1), or -1 when nobody's are; what has
     * been typed so far; and the place each player's turn took on the board (-1: it did not make it).
     */
    var entryPlayer by mutableIntStateOf(-1)
        private set
    var entryName by mutableStateOf("")
        private set
    /** True once enough letters have been typed to go on the board. */
    val entryReady: Boolean get() = entryName.length >= DashBoard.NAME_SHORTEST
    val places = IntArray(2) { -1 }
    private val entryQueue = ArrayDeque<Int>()

    /**
     * Starts a turn of the Dash for [players] (1 or 2): the fixed sky, a count of three, then ninety
     * seconds. Like a mini-game it is not banked: no stars, bests, scores or missions come of it.
     */
    fun playRace(players: Int, ribbon: Int = board.best, world: Int = dashWorld) {
        tutorial = null; coach = null; mini = null; miniPending = null
        if (!guest) { if (profile.tilt) Tilt.ask(); sound.tap(); bank() }
        daily = false
        demo = false
        race = Race(players)
        raceDone = false; raceOut = -1; outFor = 0f; raceWait = Dash.COUNTDOWN.toFloat(); raceCount = ceil(raceWait).toInt(); raceSeconds = raceLength.toInt()
        entryQueue.clear(); entryPlayer = -1; entryName = ""; places.fill(-1); raceIdle = 0f
        falls.reset()
        trace.clear()
        ghost = null; ghostRig.reset(); ghostSide = 1f; ghostFace = 1; ghostLean = 0f
        dashWorld = world
        // (a try-out turn, the web's ?try= link with a level in it, begins on that level and is kept off the board)
        run.configure(Dash.config(world).copy(bestToBeat = ribbon).let { if (debugStart() >= 0) it.copy(startLevel = debugStart()) else it })
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        overlay = Overlay.None
        screen = Screen.Game
        runStars = 0
        handle(events)
        scene.bannerT = 99f // the count sits where the zone banner would show
        if (!guest) {
            // the second player wears other colours, so the two can be told apart at a glance
            rival = if (players < 2) null else (rival ?: GameController(MemoryStore(), now, SilentAudio, guest = true).also { it.profile.jacket = 3; it.profile.scarf = 2 })
            rival?.scene?.reducedMotion = lessMotion
            rival?.playRace(1, ribbon, world)
        }
    }

    /**
     * Leaves the Dash: called wherever another kind of run starts or a menu opens. A turn whose initials were
     * typed goes on the board; one with fewer than two letters was walked away from, and is left off it.
     */
    private fun endRace() {
        if (race == null) return
        while (entryPlayer >= 0) if (!entryReady) nextEntry() else confirmInitials()
        race = null; rival = null; raceDone = false; raceOut = -1; raceWait = 0f; raceCount = 0; ghost = null; falls.reset()
    }

    /** The count before the clock starts: she hangs over the first trampoline and nothing moves. */
    private fun countDown(dt: Double) {
        if (run.status != RunStatus.Playing) return
        raceWait -= dt.toFloat()
        val count = max(0, ceil(raceWait).toInt())
        if (count != raceCount) { raceCount = count; if (!guest) { if (count > 0) sound.tap() else sound.play("gate", 0.8f) } }
    }

    /** One frame of a turn, after the simulation: the clock, the ghost, and the clouds that carry her back up after a fall and hold her there a moment. */
    private fun followRace(dt: Double) {
        val r = race ?: return
        if (overlay is Overlay.DashOver) {
            raceIdle += dt.toFloat()
            // (never while it is asking for initials: that waits for whoever made the turn, however long they take)
            if (event && entryPlayer < 0 && raceIdle > EVENT_IDLE) open(Screen.Dash)
            return
        }
        if (raceDone) return
        if (raceOut >= 0 && !halted) outFor += dt.toFloat()
        val other = rival
        if (!guest && other != null) {
            // two players: a turn lasts as long as either is still climbing, on the clock of whoever that is
            val clock = max(run.clock, other.run.clock)
            tellTime(clock)
            if (clock >= raceLength || (outSeen && other.outSeen)) { finishRace(); return }
        } else if (outSeen && !guest) { finishRace(); return }
        if (run.status != RunStatus.Playing) return
        trace.record(run.clock, run.player.x, run.player.y)
        ghost = if (r.players == 1 && !guest) champion.at(run.clock) else null
        if (ghost != null) poseGhost(run.clock, dt.toFloat())
        val fromX = run.player.x.toFloat(); val fromY = run.player.y.toFloat()
        if (falls.follow(run)) {
            scene.whisk(fromX, fromY, run.player.x.toFloat(), run.player.y.toFloat())
            if (!guest) sound.play("save", 0.7f)
        }
        if (other == null) {
            tellTime(run.clock)
            if (run.clock >= raceLength) finishRace()
        }
    }

    /** Shows how long is left at [clock] seconds into a turn, with a tick for each of the last five. */
    private fun tellTime(clock: Double) {
        val left = Dash.secondsLeft(clock, raceLength)
        if (left != raceSeconds) { raceSeconds = left; if (!guest && left in 1..5) sound.tap() }
    }

    /** Poses the ghost from its own motion at [time]: it goes through her jump cycle as she does, a bounce at a time. */
    private fun poseGhost(time: Double, dt: Float) {
        val v = champion.velocityAt(time) ?: return
        val landed = champion.sinceBounce(time)
        // it turns to face the way it is going, but not for every small drift back and forth
        if (v.first > 45f) ghostFace = 1 else if (v.first < -45f) ghostFace = -1
        ghostSide += (ghostFace - ghostSide) * min(1f, dt * 11f)
        if (landed < ghostLanded) ghostRig.landed()
        ghostLanded = landed
        // (its whole turn is known, so when it comes down next is too)
        val ahead = champion.sinceBounce(time + GHOST_AHEAD, GHOST_AHEAD)
        ghostRig.cues.pace = v.first * ghostSide
        ghostRig.update(dt, v.second, landed, if (ahead < GHOST_AHEAD) (GHOST_AHEAD - ahead).toFloat() else 99f, time.toFloat())
        val lean = (v.first / 900f).coerceIn(-0.3f, 0.3f)
        ghostLean += (lean - ghostLean) * min(1f, dt * 9f)
        for (k in 0 until GHOST_TAIL) {
            val was = champion.at(time - (k + 1) * 0.07)
            ghostTail[k * 2] = was?.first ?: Float.NaN
            ghostTail[k * 2 + 1] = was?.second ?: Float.NaN
        }
    }

    /** Time is up, or nobody is still climbing: stop the sky where it is and show how high each player got. */
    private fun finishRace() {
        val r = race ?: return
        if (raceDone) return
        raceDone = true
        // (with nobody left climbing the clock stays where it stopped)
        if (max(run.clock, rival?.run?.clock ?: 0.0) >= raceLength) raceSeconds = 0
        raceZone = run.zoneId(run.levelAt(run.player.y))
        racePlace = if (raceOut < 0) Dash.placeOf(run) else if (scene.crushed) DashPlace.Seesaw else DashPlace.Keeper
        if (run.status == RunStatus.Playing) { run.togglePause(); stepper.reset() }
        clearInput()
        if (guest) return
        val other = rival
        // (the second player's clock is the same clock, so it has stopped too; this only makes sure of it)
        other?.finishRace()
        syncBoard()
        val scores = if (r.players == 2 && other != null) listOf(run.score, other.run.score) else listOf(run.score)
        // the higher turn goes on the board first, so that the place it is given is not moved by the other
        entryQueue.clear()
        if (debugStart() < 0) for (i in scores.indices.sortedByDescending { scores[it] }) if (board.placeOf(scores[i]) >= 0) entryQueue += i
        nextEntry()
        raceIdle = 0f
        overlay = Overlay.DashOver(scores)
        if (raceOut < 0) scene.celebrate(run)
        sound.play("mission", 0.9f)
        refreshHud()
    }

    private fun nextEntry() {
        entryPlayer = entryQueue.removeFirstOrNull() ?: -1
        entryName = ""
    }

    /** A letter for the initials being asked for (a key, or a button on the card). */
    fun typeInitial(c: Char) {
        raceIdle = 0f
        val letter = c.uppercaseChar()
        if (entryPlayer < 0 || letter !in 'A'..'Z' || entryName.length >= DashBoard.NAME_LENGTH) return
        entryName += letter
        sound.tap()
    }

    fun eraseInitial() {
        raceIdle = 0f
        if (entryPlayer >= 0 && entryName.isNotEmpty()) { entryName = entryName.dropLast(1); sound.tap() }
    }

    /** Leaves the turn being asked about off the board, and moves on to the next player's, if any. */
    fun skipInitials() {
        raceIdle = 0f
        if (entryPlayer < 0) return
        sound.tap()
        nextEntry()
    }

    /**
     * Puts the turn on the board under the initials typed, and moves on to the next player's, if any. It
     * takes two letters or three, kept as they were typed.
     */
    fun confirmInitials() {
        raceIdle = 0f
        val who = entryPlayer
        val over = overlay as? Overlay.DashOver
        if (who < 0 || over == null) { entryPlayer = -1; return }
        if (!entryReady) return
        syncBoard()
        val place = board.add(entryName, over.scores[who])
        places[who] = place
        saveBoard()
        if (place == 0) {
            // the new best turn is the ghost from now on
            val best = if (who == 0) trace else rival?.trace ?: trace
            champion = DashTrace.decode(best.encode())
            store.put(dashGhostKey(dashWorld), champion.encode())
        }
        boardVersion++
        sound.play("buy", 0.8f)
        nextEntry()
    }

    /** Empties the board of the world the Dash is set to and forgets its ghost: for whoever is running a stand, at the start of a day. */
    fun clearBoard() {
        board.clear(); champion = DashTrace()
        saveBoard(); store.put(dashGhostKey(dashWorld), "")
        boardVersion++
        sound.tap()
    }

    private var crowdWait = 0f
    private var crowdTold = ""

    /** Keeps the leaderboard's window up to date: ten times a second while anything changes, else once a second so that it knows the game is there. */
    private fun tellCrowd(dt: Float) {
        val window = crowd ?: return
        crowdWait += dt
        if (crowdWait < 0.1f) return
        val state = crowdState()
        if (state == crowdTold && crowdWait < 1f) return
        crowdWait = 0f; crowdTold = state
        window.show(state)
    }

    /**
     * How the Dash stands, for the leaderboard's window (webApp's board.html reads it): what is going on
     * ("idle", "count", "play" or "over"), the world and its board, each player's height, scarf and place
     * on the board (-1 until they have signed it), and the clock. Heights are peaks, which is what counts.
     */
    internal fun crowdState(): String {
        val over = overlay as? Overlay.DashOver
        val phase = if (race == null) "idle" else if (over != null) "over" else if (raceWait > 0f) "count" else "play"
        val heights = if (race == null) emptyList() else over?.scores ?: listOfNotNull(run.score, rival?.run?.score)
        val scarves = listOfNotNull(profile.scarf, rival?.profile?.scarf).take(heights.size).map { "\"#" + (Catalog.scarves[it].front.toArgb() and 0xFFFFFF).toString(16).padStart(6, '0') + "\"" }
        return "{\"phase\":\"$phase\",\"world\":$dashWorld,\"board\":\"${board.encode()}\",\"heights\":$heights,\"scarves\":$scarves," +
            "\"places\":${heights.indices.map { if (over != null) places[it] else -1 }},\"left\":$raceSeconds,\"count\":$raceCount,\"paused\":${over == null && race != null && halted}}"
    }

    // ---- Tutorial ----------------------------------------------------------------

    /** Starts the tutorial in its practice sky: for a new player's first PLAY, and from Tutorial on the menu. */
    fun startTutorial() {
        sound.tap()
        bank()
        daily = false
        demo = false
        mini = null; miniPending = null; endRace()
        run.configure(Tutorial.config())
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        overlay = Overlay.None
        tutorial = Tutorial()
        screen = Screen.Game
        runStars = 0
        handle(events)
        scene.bannerT = 99f // the coach card sits where the zone banner would show
        coachIdle = CUE_WAIT - CUE_FIRST
        refreshCoach()
    }

    /** Ends the tutorial, finished or skipped, and starts a real run. It is not offered again. */
    fun finishTutorial() {
        if (tutorial == null) return
        tutorial = null; coach = null
        profile.tutorial = true
        save()
        play(false)
    }

    private fun refreshCoach() {
        val t = tutorial
        val next = if (t == null || t.done) null else Coach(t.step, t.progress, t.goal, tilting)
        if (next != coach) coach = next
    }

    /** One frame of the tutorial, after the simulation: follow the step, and keep her safe. */
    private fun coachFrame(t: Tutorial, dt: Double) {
        if (run.status == RunStatus.Over) { events.clear(); run.start(events); scene.apply(run, events) } // cannot happen, but never strand her
        if (run.status != RunStatus.Playing) return
        t.update(dt)
        // the gesture hint waits for a quiet moment: any steering (a finger, a key, a real lean) sends it away
        val busy = pointerHeld || keyHeld || leftHeld || rightHeld || buttonSteer != 0 || (tilting && abs(Tilt.degrees) > TILT_FACE)
        coachIdle = if (busy) 0f else coachIdle + dt.toFloat()
        if (t.onEvents(events)) {
            sound.play("mission", 0.7f)
            scene.celebrate(run)
            coachIdle = CUE_WAIT - CUE_FIRST // a new step shows its gesture almost at once
        }
        // there is always a dash to try while its step is showing
        if (t.step == TutorialStep.Dash && run.dash == 0) run.dash = 1
        // a fall in the practice sky: the clouds carry her back to just above her highest trampoline
        if (run.fallDepth >= 3 && run.player.vy > 0) {
            val bed = run.platforms.firstOrNull { it.i == run.topLevel } ?: run.platforms.first()
            val fromX = run.player.x.toFloat(); val fromY = run.player.y.toFloat()
            run.player.x = bed.x; run.player.y = bed.y - 170.0; run.player.vx = 0.0; run.player.vy = 0.0
            run.prevPlayer.x = run.player.x; run.prevPlayer.y = run.player.y
            scene.whisk(fromX, fromY, run.player.x.toFloat(), run.player.y.toFloat())
        }
        refreshCoach()
    }

    fun togglePause() {
        if (demo || overlay is Overlay.MiniOver || overlay is Overlay.DashOver || raceDone) return
        rival?.togglePause()
        sound.tap()
        events.clear()
        run.togglePause(events)
        if (run.status == RunStatus.Paused) clearInput()
        handle(events)
        refreshHud()
    }

    /** Called when the app goes to the background or loses focus. */
    fun pauseForLifecycle() {
        Tilt.listen(false)
        if ((run.status == RunStatus.Playing || rival?.run?.status == RunStatus.Playing) && !demo) togglePause()
        sound.suspend()
    }

    /** Called when the app comes back to the foreground. */
    fun resumeForLifecycle() {
        sound.resume()
        readMotion() // (the device's setting may have been changed while it was away)
    }

    fun clearInput() {
        leftHeld = false; rightHeld = false; buttonSteer = 0; pointerX = null; pointerHeld = false; keyHeld = false
    }

    /** Banks the active run, if any: stars, bests, scores and mission progress. */
    private fun bank(): RunSummary? {
        val summary = progression.end(run) ?: return null
        save()
        return summary
    }

    // ---- Frame -------------------------------------------------------------------

    /** Advances simulation and presentation by [seconds] of wall-clock time and requests a redraw. */
    fun frame(seconds: Double) {
        val dt = seconds.coerceIn(0.0, 0.25)
        // the motion sensor is only read during a run that is being steered by tilt
        Tilt.listen(!demo && screen == Screen.Game && run.status == RunStatus.Playing && tilting)
        // the second player's game runs on the first player's clock
        rival?.frame(seconds)
        if (demo) demoFrame(dt)
        else if (race != null && raceWait > 0f) countDown(dt)
        else {
            events.clear()
            stepper.hold = pointerHeld || keyHeld
            stepper.advance(run, if (raceHold > 0f) 0.0 else steer, null, dt, events)
            handle(events)
            followMini(dt, events)
            followRace(dt)
            tutorial?.let { coachFrame(it, dt) }
        }

        alpha = stepper.alpha.toFloat()
        playerX = (run.prevPlayer.x + (run.player.x - run.prevPlayer.x) * stepper.alpha).toFloat()
        playerY = (run.prevPlayer.y + (run.player.y - run.prevPlayer.y) * stepper.alpha).toFloat()
        val fdt = dt.toFloat().coerceAtMost(0.1f)
        scene.stepAlpha = alpha
        // (so that a capture can be carried to the top of the view: see Scene.updateFiend)
        scene.viewH = viewHeight
        scene.update(run, fdt, focusY, safeHeight, viewWidth, playerX, playerY, still = demo, intent = if (demo || run.status != RunStatus.Playing) 0 else intent)
        if (scene.air.struck) {
            scene.air.struck = false
            if (!demo) sound.play("gust", 0.8f)
        }
        // a piece of background life seen for the first time in a real run goes into the journal
        val spotted = scene.sightSpotted
        if (spotted >= 0) {
            scene.sightSpotted = -1
            if (!demo && tutorial == null && run.status == RunStatus.Playing && profile.spot(spotted)) save()
        }

        readoutTimer -= dt.toFloat()
        // the music sits back behind the menus and a pause, and comes forward in a run
        sound.scene(when {
            screen != Screen.Game -> 0.75f
            halted -> 0.35f
            run.status == RunStatus.Over && rival?.run?.status != RunStatus.Playing -> 0.55f
            else -> 1f
        })
        overPending?.let {
            overDelay -= dt.toFloat()
            if (run.status != RunStatus.Over) overPending = null // she is already off again
            else if (overDelay <= 0f) { overlay = it; overPending = null }
        }
        cardFor = if (overlay is Overlay.GameOver || overlay is Overlay.MiniOver) cardFor + dt.toFloat() else 0f
        // while the fiend is after her the chase loop plays, through a pause too; it stops with the run
        sound.chase = !demo && screen == Screen.Game && (hunted || rival?.hunted == true)
        refreshHud()
        tellCrowd(dt.toFloat())
        frame++
        if (!showPath || demo || run.status != RunStatus.Playing || run.orbitSling != null) prediction = null
        else if (frame % 2L == 0L || prediction == null) prediction = run.predictPath(steer)
    }

    /** True while the Keeper is after this player. */
    private val hunted: Boolean get() = run.chasing && run.status != RunStatus.Over && !raceDone

    private fun refreshHud() {
        val ready = run.status == RunStatus.Ready
        if (readoutTimer <= 0f || run.status != RunStatus.Playing) {
            readoutTimer = 0.08f
            altitude = run.altitudeMeters
            peak = run.score
            runStars = run.starCount
        }
        val next = HudState(
            status = if (halted) RunStatus.Paused else run.status,
            combo = if (ready) 0 else run.combo,
            rescue = run.rescue,
            charged = run.charged,
            dash = run.dash,
            slowSeconds = if (run.slow > 0) ceil(run.slow).toInt() else 0,
            balloon = run.balloon,
            boost = run.cfg.boost,
            frozen = if (run.status == RunStatus.Over) 0 else ceil(run.stunned * run.cfg.hail.hailStun - 1e-6).toInt(),
            fall = if (ready) 0 else run.fallDepth,
            zone = run.zoneName(),
        )
        if (next != hud) hud = next
        stun = run.stunned.toFloat()
    }

    private fun handle(events: List<GameEvent>) {
        // progress with no event (height, star count, how far she has fallen) is polled every frame
        finished.clear()
        if (events.isEmpty()) progression.poll(run, finished) else progression.onEvents(events, run, finished)
        var dirty = finished.isNotEmpty()
        if (events.isNotEmpty()) {
            scene.apply(run, events)
            sound.onEvents(events, scene.time)
            for (e in events) when (e) {
                // (a new world reached, or a keepsake found, is saved at once)
                is GameEvent.Zone -> if (e.newWorld) dirty = true
                is GameEvent.Keepsake -> dirty = true
                is GameEvent.RunEnded -> {
                    val summary = progression.end(run)
                    // (a mini-game is not banked, so it has no summary: it has a card of its own)
                    if (race != null) {
                        // the Keeper has her, or the rock came down on her: she keeps her height and loses the time that was left (see followRace)
                        raceOut = Dash.secondsLeft(run.clock, raceLength); outFor = 0f
                        continue
                    }
                    val over: Overlay? = if (summary != null) Overlay.GameOver(summary) else mini?.let { Overlay.MiniOver(it, false, miniAt, miniBest(it), false) }
                    // caught by the fiend: the results wait a moment, so that his net is seen coming down over her
                    if (over != null && scene.fiendMode == FiendMode.Caught) { overPending = over; overDelay = CAUGHT_HOLD }
                    else if (over != null) overlay = over
                    dirty = true
                }
                else -> {}
            }
        }
        if (finished.isNotEmpty()) { scene.celebrate(run); sound.play("mission", 0.9f) }
        if (dirty) save()
    }
}

/**
 * Steering by tilt, in degrees of lean to one side: nothing inside [TILT_DEAD] of level (a hand is never
 * quite still), full steering from [TILT_FULL], and she turns to face that way from [TILT_FACE].
 */
private const val TILT_DEAD = 2.5
private const val TILT_FULL = 16.0
private const val TILT_FACE = 5f

/**
 * The tutorial's gesture hint: it plays once the player has been idle for [CUE_WAIT] seconds, and a
 * new step shows its own [CUE_FIRST] seconds in.
 */
const val CUE_WAIT = 2f
private const val CUE_FIRST = 0.5f

/** A mini-game's time as it is shown: seconds and hundredths. */
fun miniClock(centis: Int): String = "${centis / 100}.${(centis % 100).toString().padStart(2, '0')}"

/** How long a run that ended in the Keeper's net waits before its results appear: time to see her caught and struggling in it. */
private const val CAUGHT_HOLD = 2.4f

/** How long a result card is up before the boost key or button plays again, in seconds. The card's own buttons work at once. */
private const val CARD_WAIT = 1.2f

/** At a stand, a result card with nothing left to ask, untouched for this many seconds, gives way to the Dash's start screen. */
private const val EVENT_IDLE = 25f

/** How many earlier places of the Dash's ghost are drawn behind it, as a fading streak. */
const val GHOST_TAIL = 4
/** How far ahead the ghost sees a landing, in seconds: as long as her arms and legs need to get ready for one. */
private const val GHOST_AHEAD = 0.4
