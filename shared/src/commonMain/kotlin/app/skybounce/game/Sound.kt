package app.skybounce.game

import app.skybounce.core.BedType
import app.skybounce.core.GameEvent
import app.skybounce.core.HailBreak
import app.skybounce.core.SetPiece
import app.skybounce.platform.AudioOut
import app.skybounce.platform.SilentAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import skybounce.shared.generated.resources.Res

/**
 * Turns gameplay events into sound effects and keeps the music at the right level for what is on
 * screen. The files are made by audio/build.mjs; the platform's [AudioOut] plays them.
 */
class Sound(private val out: AudioOut) {
    var effectsOn = true
    var musicOn = true
        set(value) { field = value; applyMusic() }

    /** True while the fiend is after her: the chase loop takes the place of the main one. */
    var chase = false
        set(value) { if (field != value) { field = value; applyMusic() } }

    private var scene = 0f
    private var applied = -1f
    private var appliedTrack = ""
    private var starStep = 0
    private var starAt = -10f

    /** Loads every sound. Safe to call once from the UI; the reading happens off the UI thread. */
    @OptIn(ExperimentalResourceApi::class)
    suspend fun load() {
        if (out === SilentAudio) return
        for (name in listOf(MUSIC, CHASE) + EFFECTS) {
            runCatching {
                val path = "files/audio/$name.wav"
                val uri = Res.getUri(path)
                val bytes = if (out.wantsBytes) withContext(Dispatchers.Default) { Res.readBytes(path) } else null
                withContext(Dispatchers.Default) { out.load(name, uri, bytes, name == MUSIC || name == CHASE) }
            }
            if (name == MUSIC || name == CHASE) { applied = -1f; applyMusic() }
        }
    }

    fun play(name: String, volume: Float = 1f) {
        if (effectsOn && volume > 0f) out.play(name, (volume * EFFECTS_VOLUME).coerceIn(0f, 1f))
    }

    fun tap() = play("tap", 0.7f)

    /** How present the music should be for what is on screen: 0 (silent) to 1 (a run in full flight). */
    fun scene(level: Float) {
        if (level == scene) return
        scene = level
        applyMusic()
    }

    private fun applyMusic() {
        val level = if (musicOn) scene * MUSIC_VOLUME else 0f
        val track = if (chase) CHASE else MUSIC
        if (level == applied && track == appliedTrack) return
        applied = level
        appliedTrack = track
        if (level > 0f) out.music(track, level) else out.music(null, 0f)
    }

    fun suspend() = out.suspend()
    fun resume() = out.resume()

    /** [time] is the scene clock in seconds, used to tell a streak of stars from a lone one. */
    fun onEvents(events: List<GameEvent>, time: Float) {
        if (!effectsOn) return
        for (e in events) when (e) {
            is GameEvent.Landed -> {
                val hard = (0.55f + e.impact.toFloat() / 1400f).coerceIn(0.55f, 1f)
                when {
                    e.bedType == BedType.Cushion -> play("cushion", hard)
                    e.bedType == BedType.Bumper && e.perfect && !e.charged -> play("bumper", 0.85f)
                    e.charged || e.bedType == BedType.Power -> play("bounce_power", hard)
                    else -> play("bounce", hard)
                }
                if (e.bedType == BedType.Crumble) play("crumble", 0.6f)
                if (e.perfect) play("perfect_${e.combo.coerceIn(1, 5)}", 0.7f)
            }
            is GameEvent.Bumped -> { play("balloon", 0.6f); play("pop", 0.7f) }
            is GameEvent.Hooped -> play("hoop", 0.8f)
            is GameEvent.Caught -> play("pickup", 0.45f)
            is GameEvent.Slung -> if (!e.slipped) play("hoop", 0.5f + 0.4f * e.wind.toFloat())
            is GameEvent.RockBounce -> play("bumper", 0.7f)
            is GameEvent.SailBounce -> play(if (e.full) "sail_full" else "sail", if (e.full) 0.9f else 0.7f)
            is GameEvent.SeesawBounce -> { play("bounce", if (e.rode) 0.85f else 0.6f); if (e.tossed) play("hoop", 0.7f) }
            is GameEvent.SeesawRock -> play("bumper", if (e.swung) 0.8f else 0.5f)
            is GameEvent.SeesawThrown -> { play("bounce_power", 0.9f); if (e.quality >= 1.0) play("perfect_5", 0.8f) }
            is GameEvent.SeesawCrushed -> play("bumper", 1f)
            is GameEvent.LiftPad -> { play("bounce", 0.8f); if (e.launched) play("hoop", 0.7f) }
            is GameEvent.LiftBounce -> {
                play(if (e.charged) "bounce_power" else "bounce", 0.85f)
                if (e.perfect) play("perfect_${e.combo.coerceIn(1, 5)}", 0.7f)
            }
            is GameEvent.Star -> {
                if (e.value > 1) play("bigstar", 0.8f)
                else {
                    // stars taken in quick succession climb a scale; a pause starts it again
                    starStep = if (time - starAt < 0.7f) (starStep + 1).coerceAtMost(7) else 0
                    play("star_$starStep", 0.65f)
                }
                starAt = time
            }
            is GameEvent.Keepsake -> play("keepsake", 0.9f)
            is GameEvent.Pickup -> play("pickup", 0.8f)
            is GameEvent.Rescue -> play("boost", 0.5f)
            is GameEvent.Dash -> play("dash", 0.8f)
            is GameEvent.BalloonSaved -> play("save", 0.9f)
            is GameEvent.Wall -> if (e.speed > 60) play("wall", (e.speed.toFloat() / 500f).coerceIn(0.25f, 0.8f))
            is GameEvent.Zone -> play("gate", 0.9f)
            is GameEvent.BestPassed -> play("best", 0.9f)
            is GameEvent.SetPieceEntered -> if (e.kind == SetPiece.Thermal) play("thermal", 0.8f)
            is GameEvent.RunEnded -> play("fall", 0.9f)
            is GameEvent.HailWarned -> play("hail_warn", 0.45f)
            is GameEvent.HailBroken -> when (e.on) {
                HailBreak.Dash -> play("hail_smash", 0.9f)
                HailBreak.Mist -> play("hail_mist", 0.5f)
                // (the patter of the storm on the trampolines and the rocks round her)
                else -> play("hail_tick", 0.4f * (1f - (e.away / 460.0).toFloat()))
            }
            is GameEvent.HailThawed -> play("hail_smash", 0.4f)
            is GameEvent.HailHit -> if (e.popped) { play("pop", 0.9f); play("hail_smash", 0.5f) } else play("hail_hit", 0.9f)
            is GameEvent.ChaseStarted -> play("alarm", 0.9f)
            // his own bounces, quieter than hers, and the cough of his jetpack
            is GameEvent.ChaseBound -> if (e.jet) play("boost", 0.22f) else if (e.kind == 0) play("bounce", 0.3f) else play("balloon", 0.25f)
            is GameEvent.ChasePopped -> play("pop", 0.55f)
            is GameEvent.ChaseCaught -> { play("swipe", 0.9f); if (e.saved) { play("pop", 0.9f); play("save", 0.8f) } }
            is GameEvent.ChaseEnded -> play("escape", 0.9f)
            else -> {}
        }
    }

    companion object {
        const val MUSIC = "music"
        const val CHASE = "chase"
        const val MUSIC_VOLUME = 0.5f
        const val EFFECTS_VOLUME = 0.9f
        val EFFECTS = listOf(
            "tap", "bounce", "bounce_power", "cushion", "balloon", "perfect_1", "perfect_2", "perfect_3", "perfect_4", "perfect_5",
            "star_0", "star_1", "star_2", "star_3", "star_4", "star_5", "star_6", "star_7", "bigstar",
            "hoop", "dash", "boost", "pickup", "gate", "mission", "best", "keepsake", "fall", "save", "thermal", "wall", "buy", "crumble", "bumper", "pop", "alarm", "swipe", "escape",
            "hail_warn", "hail_tick", "hail_smash", "hail_mist", "hail_hit", "gust", "sail", "sail_full",
        )
    }
}
