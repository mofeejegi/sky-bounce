package app.skybounce.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.skybounce.core.BedType
import app.skybounce.core.Config
import app.skybounce.core.Daily
import app.skybounce.core.GameEvent
import app.skybounce.core.Mission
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
import app.skybounce.platform.Tilt
import app.skybounce.platform.debugStart
import app.skybounce.platform.AudioOut
import app.skybounce.platform.BEST_KEY
import app.skybounce.platform.KeyValueStore
import app.skybounce.platform.PROFILE_KEY
import app.skybounce.platform.SilentAudio
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
fun epochSeconds(): Long = Clock.System.now().epochSeconds

/** Which full screen is showing. [Game] is a run in progress (or its summary); the rest are menus. */
enum class Screen { Menu, Game, Shop, Journal, Scores, Minis, Settings }

/**
 * A mini-game: one section of the sky played by itself, against the clock. The run starts on trampoline
 * [start] of the chosen world (with the no-boost switch as it is set) and ends when the section is beaten
 * or she is lost. Nothing in it is banked; only its best time is kept. The order here is the order of
 * the saved best times, so new ones go at the end.
 */
enum class MiniGame(val title: String, val blurb: String, val goal: String, val start: Int) {
    Springs("SPRINGS", "Throw the three trampolines up, then climb them before they sink.", "Reach the trampoline above the gap.", 113),
    Chase("THE CHASE", "The Keeper is coming with his net. Stay ahead of him all the way up.", "Reach the cloud before the Keeper reaches you.", 377),
    Meteors("METEOR SHOWER", "The only way up is on the backs of falling rocks.", "Climb the meteors to the cloud above them.", 125),
    Seesaw("SEESAW", "Throw the rock up, then land on your end as it lands: the double bounce.", "Be touching down on your end as the rock lands.", 287),
}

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
    val fall: Int = 0,
    val zone: String = "THE LOWLANDS",
)

/** What the tutorial's coach card shows. Replaced only when the step, its progress or the way she is steered changes. [tilt] is true while she is steered by tilting. */
data class Coach(val step: TutorialStep, val progress: Int, val goal: Int, val tilt: Boolean = false)

sealed interface Overlay {
    data object None : Overlay
    data class GameOver(val summary: RunSummary) : Overlay
    /** A mini-game ended: [won] in [centis] hundredths of a second, or lost. [best] is its best time after this one (0: none yet). */
    data class MiniOver(val game: MiniGame, val won: Boolean, val centis: Int, val best: Int, val newBest: Boolean) : Overlay
}

/**
 * Composition root for one game session: owns the pure simulation, the fixed-step driver, the
 * presentation scene and the saved profile, and adapts normalized input and lifecycle to them.
 */
class GameController(private val store: KeyValueStore, private val now: () -> Long = ::epochSeconds, audio: AudioOut = SilentAudio) {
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

    var screen by mutableStateOf(Screen.Menu)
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
    private val events = ArrayList<GameEvent>()
    private val finished = ArrayList<Mission>()
    /** The new kinds of trampoline already landed on in this run (each is explained once). */

    /** Today's day number (UTC), which picks the daily sky. */
    val day: Long get() = Daily.dayOf(now())

    /** The best height the current run is trying to pass (the ribbon in the sky). */
    val bestToBeat: Int get() = run.cfg.bestToBeat

    /** The shop shows her near the top of the screen, above its panel, so new colours can be seen. */
    val previewHigh: Boolean get() = screen == Screen.Shop || screen == Screen.Menu

    /**
     * Set by the menu layout: the y (in pixels from the top of the window) of the top edge of the panel
     * she is shown above. The renderer stands her trampoline just above it, whatever the screen's shape,
     * and it follows the menu as it scrolls. NaN until a menu has been laid out.
     */
    var previewLinePx = Float.NaN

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
    /** The result of a mini-game just beaten, held back for [miniDelay] seconds so that the last landing is seen. */
    private var miniPending: Overlay.MiniOver? = null
    private var miniDelay = 0f

    init {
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

    /** Sets the idle scene behind the menus to the selected world. */
    private fun preview() {
        run.configure(progression.configFor(Config(), profile.world, false, day, 0).copy(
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

    fun open(target: Screen) {
        if (target == Screen.Game) return
        sound.tap()
        if (screen == Screen.Game) { bank(); tutorial = null; coach = null; mini = null; miniPending = null; preview(); overlay = Overlay.None }
        previewLinePx = Float.NaN
        screen = target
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

    /** Space / Enter: start from the menu, boost in a run, continue from a pause, go again after a run. */
    fun primary() {
        when {
            screen == Screen.Menu -> play(false)
            screen != Screen.Game -> {}
            // the tutorial's last card only explains; the same key that boosts says "ready" (after a moment to read it)
            tutorial?.step == TutorialStep.Fall && run.status == RunStatus.Playing -> { if ((tutorial?.stepTime ?: 0.0) > 1.5) finishTutorial() }
            overlay is Overlay.MiniOver -> restart()
            run.status == RunStatus.Over || run.status == RunStatus.Ready -> restart()
            run.status == RunStatus.Paused -> togglePause()
            else -> { coachIdle = 0f; stepper.queueRescue(run) }
        }
    }

    /** Escape / back: leave a menu, or pause and resume a run. Returns false if there was nothing to do. */
    fun back(): Boolean = when {
        screen == Screen.Shop || screen == Screen.Journal || screen == Screen.Scores || screen == Screen.Minis || screen == Screen.Settings -> { open(Screen.Menu); true }
        screen == Screen.Game && overlay is Overlay.MiniOver -> { open(Screen.Minis); true }
        screen == Screen.Game && run.status == RunStatus.Over -> { open(Screen.Menu); true }
        screen == Screen.Game -> { togglePause(); true }
        else -> false
    }

    /** [dir] -1 or 1 dashes that way; 0 follows the held steering, then the current velocity. */
    fun dash(dir: Int = 0) { if (!demo) { coachIdle = 0f; stepper.queueDash(run, dir) } }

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
        tutorial = null; coach = null; mini = null; miniPending = null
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

    /** Another run of the same kind. */
    fun restart() { val game = mini; if (tutorial != null) startTutorial() else if (game != null) playMini(game) else play(daily) }

    // ---- Mini-games ------------------------------------------------------------

    /**
     * Starts [game]: a run from just under one section of the sky, in the chosen world and with the
     * no-boost switch as it is set. Like the web's try-out links it is not banked (no stars, bests,
     * scores or missions); it is timed, and ends when the section is beaten or she is lost.
     */
    fun playMini(game: MiniGame) {
        tutorial = null; coach = null
        if (profile.tilt) Tilt.ask()
        sound.tap()
        bank() // a run that was abandoned still counts
        val cfg = progression.configFor(Config(), profile.world, false, day, 0, profile.noBoost).copy(startLevel = game.start, bestToBeat = 0)
        daily = false
        demo = false
        mini = game; miniPending = null
        run.configure(cfg)
        events.clear()
        run.start(events)
        stepper.reset()
        clearInput()
        overlay = Overlay.None
        screen = Screen.Game
        runStars = 0
        handle(events)
    }

    /** The best time for [game] in the mode the switch is set to, in hundredths of a second (0: not beaten yet). */
    fun miniBest(game: MiniGame): Int = (if (profile.noBoost) profile.miniBestNoBoost else profile.miniBest)[game.ordinal]

    /** True once the section of [game] is behind her. */
    private fun miniBeaten(game: MiniGame, events: List<GameEvent>): Boolean = when (game) {
        // on the trampoline above the launcher puzzle's gap
        MiniGame.Springs, MiniGame.Seesaw -> run.topLevel >= game.start + run.liftGapOf(game.start)
        // the Keeper gave up at the cloud
        MiniGame.Chase -> events.any { it is GameEvent.ChaseEnded }
        // on the cloud that tops the shower
        MiniGame.Meteors -> run.pieceAt(game.start + 1).let { it >= 0 && run.topLevel >= run.pieceFirstLevel(it) + run.pieceLevels(it) - 1 }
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
            val centis = max(1, (run.time * 100).roundToInt())
            val newBest = profile.miniTime(game.ordinal, centis, profile.noBoost)
            if (newBest) save()
            miniPending = Overlay.MiniOver(game, true, centis, miniBest(game), newBest)
            miniDelay = 1.1f
            scene.celebrate(run)
            sound.play("mission", 0.9f)
        }
    }

    // ---- Tutorial ----------------------------------------------------------------

    /** Starts the tutorial in its practice sky: for a new player's first PLAY, and from How to play. */
    fun startTutorial() {
        sound.tap()
        bank()
        daily = false
        demo = false
        mini = null; miniPending = null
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
        if (demo || overlay is Overlay.MiniOver) return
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
        if (run.status == RunStatus.Playing && !demo) togglePause()
        sound.suspend()
    }

    /** Called when the app comes back to the foreground. */
    fun resumeForLifecycle() = sound.resume()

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
        if (demo) demoFrame(dt)
        else {
            events.clear()
            stepper.hold = pointerHeld || keyHeld
            stepper.advance(run, steer, null, dt, events)
            handle(events)
            followMini(dt, events)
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
            run.status == RunStatus.Paused -> 0.35f
            run.status == RunStatus.Over -> 0.55f
            else -> 1f
        })
        overPending?.let {
            overDelay -= dt.toFloat()
            if (run.status != RunStatus.Over) overPending = null // she is already off again
            else if (overDelay <= 0f) { overlay = it; overPending = null }
        }
        // while the fiend is after her the chase loop plays, through a pause too; it stops with the run
        sound.chase = !demo && screen == Screen.Game && run.chasing && run.status != RunStatus.Over
        refreshHud()
        frame++
        if (!showPath || demo || run.status != RunStatus.Playing || run.orbitSling != null) prediction = null
        else if (frame % 2L == 0L || prediction == null) prediction = run.predictPath(steer)
    }

    private fun refreshHud() {
        val ready = run.status == RunStatus.Ready
        if (readoutTimer <= 0f || run.status != RunStatus.Playing) {
            readoutTimer = 0.08f
            altitude = run.altitudeMeters
            peak = run.score
            runStars = run.starCount
        }
        val next = HudState(
            status = run.status,
            combo = if (ready) 0 else run.combo,
            rescue = run.rescue,
            charged = run.charged,
            dash = run.dash,
            slowSeconds = if (run.slow > 0) ceil(run.slow).toInt() else 0,
            balloon = run.balloon,
            boost = run.cfg.boost,
            fall = if (ready) 0 else run.fallDepth,
            zone = run.zoneName(),
        )
        if (next != hud) hud = next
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
                    val over: Overlay? = if (summary != null) Overlay.GameOver(summary) else mini?.let { Overlay.MiniOver(it, false, 0, miniBest(it), false) }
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
