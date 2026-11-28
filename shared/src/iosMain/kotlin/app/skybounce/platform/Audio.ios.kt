@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.skybounce.platform

import kotlin.concurrent.AtomicReference
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryAmbient
import platform.Foundation.NSData
import platform.Foundation.create

actual fun createAudioOut(): AudioOut = IosAudio()

/**
 * One AVAudioPlayer per sound, made from the WAV file's bytes. The session is "ambient": the game
 * mixes with other audio, obeys the silent switch and goes quiet in the background on its own.
 */
private class IosAudio : AudioOut {
    override val wantsBytes = true
    private val players = AtomicReference<Map<String, AVAudioPlayer>>(emptyMap())
    private var playing: String? = null
    private var suspended = false
    private var wanted: String? = null
    private var volume = 0f

    init {
        runCatching { AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryAmbient, error = null) }
    }

    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {
        if (wav == null || wav.isEmpty()) return
        runCatching {
            val data = wav.usePinned { NSData.create(bytes = it.addressOf(0), length = wav.size.toULong()) }
            val player = AVAudioPlayer(data = data, error = null)
            if (loop) player.numberOfLoops = -1
            player.prepareToPlay()
            while (true) {
                val old = players.value
                if (players.compareAndSet(old, old + (name to player))) break
            }
        }
    }

    override fun play(name: String, volume: Float) {
        if (suspended) return
        val p = players.value[name] ?: return
        runCatching { p.volume = volume; p.currentTime = 0.0; p.play() }
    }

    override fun music(name: String?, volume: Float) {
        wanted = name
        this.volume = volume
        sync()
    }

    private fun sync() {
        runCatching {
            val want = if (suspended) null else wanted
            val now = playing
            if (now != null && now != want) { players.value[now]?.pause(); playing = null }
            if (want != null) {
                val p = players.value[want] ?: return
                p.volume = volume
                if (playing != want && p.play()) playing = want
            }
        }
    }

    override fun suspend() { suspended = true; sync() }
    override fun resume() { suspended = false; sync() }
}
