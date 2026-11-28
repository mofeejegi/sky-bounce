package app.skybounce.platform

/**
 * Plays short sounds and one looping music track. Every sound is a 16-bit PCM WAV file (see
 * audio/build.mjs). Implementations never throw: a sound that cannot be played is skipped. [load]
 * may be called from any thread; everything else is called from the UI thread.
 */
interface AudioOut {
    /** True if [load] needs the file's bytes. The web build loads from the resource's address instead. */
    val wantsBytes: Boolean

    /** Makes [name] playable. [loop] marks the music track. */
    fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean)

    fun play(name: String, volume: Float)

    /** Starts the looping track [name] at [volume], re-levels it if it is already playing, or stops it (null). */
    fun music(name: String?, volume: Float)

    /** The app went to the background, or came back. */
    fun suspend()
    fun resume()
}

/** No sound at all: tests, snapshots and previews. */
object SilentAudio : AudioOut {
    override val wantsBytes = false
    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {}
    override fun play(name: String, volume: Float) {}
    override fun music(name: String?, volume: Float) {}
    override fun suspend() {}
    override fun resume() {}
}

expect fun createAudioOut(): AudioOut

/** Decoded 16-bit PCM. */
class Pcm(val rate: Int, val channels: Int, val data: ShortArray)

/** Reads a 16-bit PCM WAV file. Null for anything else. */
fun parseWav(b: ByteArray): Pcm? {
    fun u16(i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
    fun u32(i: Int) = u16(i) or (u16(i + 2) shl 16)
    fun tag(i: Int) = "${b[i].toInt().toChar()}${b[i + 1].toInt().toChar()}${b[i + 2].toInt().toChar()}${b[i + 3].toInt().toChar()}"
    if (b.size < 44 || tag(0) != "RIFF" || tag(8) != "WAVE") return null
    var rate = 0
    var channels = 0
    var bits = 0
    var i = 12
    while (i + 8 <= b.size) {
        val id = tag(i)
        val size = u32(i + 4)
        if (size < 0) return null
        if (id == "fmt " && i + 24 <= b.size) {
            if (u16(i + 8) != 1) return null
            channels = u16(i + 10); rate = u32(i + 12); bits = u16(i + 22)
        } else if (id == "data") {
            if (bits != 16 || channels !in 1..2 || rate <= 0) return null
            val n = minOf(size, b.size - i - 8) / 2
            val out = ShortArray(n)
            var p = i + 8
            for (k in 0 until n) { out[k] = u16(p).toShort(); p += 2 }
            return Pcm(rate, channels, out)
        }
        i += 8 + size + (size and 1)
    }
    return null
}
