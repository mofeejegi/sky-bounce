package app.skybounce.platform

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

actual fun createAudioOut(): AudioOut = DesktopAudio()

/**
 * A small software mixer: one output line and a daemon thread that adds up the sounds in flight
 * and the looping music, a few milliseconds at a time. All sounds share the output's sample rate.
 */
private class DesktopAudio : AudioOut {
    override val wantsBytes = true
    private class Voice(val data: ShortArray, val gain: Float) { var pos = 0 }

    private val sounds = ConcurrentHashMap<String, ShortArray>()
    private val voices = CopyOnWriteArrayList<Voice>()
    @Volatile private var music: ShortArray? = null
    @Volatile private var musicName: String? = null
    @Volatile private var musicGain = 0f
    @Volatile private var suspended = false
    @Volatile private var started = false
    private var musicPos = 0
    private var level = 0f

    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {
        val pcm = wav?.let(::parseWav) ?: return
        if (pcm.rate != RATE || pcm.channels != 1) return
        sounds[name] = pcm.data
        if (name == musicName) music = pcm.data
        start()
    }

    override fun play(name: String, volume: Float) {
        val data = sounds[name] ?: return
        if (voices.size < 24) voices += Voice(data, volume)
    }

    override fun music(name: String?, volume: Float) {
        if (name != musicName) { musicName = name; music = name?.let { sounds[it] }; musicPos = 0 }
        musicGain = volume
    }

    override fun suspend() { suspended = true }
    override fun resume() { suspended = false }

    @Synchronized private fun start() {
        if (started) return
        started = true
        thread(isDaemon = true, name = "skybounce-audio") {
            val line: SourceDataLine = runCatching {
                val format = AudioFormat(RATE.toFloat(), 16, 1, true, false)
                AudioSystem.getSourceDataLine(format).apply { open(format, FRAMES * 2 * 4); start() }
            }.getOrNull() ?: return@thread
            val mix = FloatArray(FRAMES)
            val bytes = ByteArray(FRAMES * 2)
            while (true) {
                mix.fill(0f)
                if (!suspended) {
                    val track = music
                    for (i in 0 until FRAMES) {
                        // the music level glides, so starting, stopping and ducking never click
                        level += ((if (track == null) 0f else musicGain) - level) * 0.002f
                        if (track != null && track.isNotEmpty()) { mix[i] = track[musicPos] / 32768f * level; musicPos = (musicPos + 1) % track.size }
                    }
                    for (v in voices) {
                        val n = minOf(FRAMES, v.data.size - v.pos)
                        for (i in 0 until n) mix[i] += v.data[v.pos + i] / 32768f * v.gain
                        v.pos += n
                    }
                    voices.removeAll { it.pos >= it.data.size }
                } else voices.clear()
                for (i in 0 until FRAMES) {
                    val s = (mix[i].coerceIn(-1f, 1f) * 32767f).toInt()
                    bytes[i * 2] = s.toByte(); bytes[i * 2 + 1] = (s shr 8).toByte()
                }
                line.write(bytes, 0, bytes.size)
            }
        }
    }

    private companion object {
        const val RATE = 32000
        const val FRAMES = 480 // 15 ms
    }
}
