package app.skybounce.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

actual fun createAudioOut(): AudioOut = AndroidPlatform.appContext?.let { AndroidAudio(it) } ?: SilentAudio

/**
 * Sound effects go through a SoundPool, which mixes them with low latency; it loads from files, so
 * each effect is copied into the cache folder once. The music is a static AudioTrack looping over
 * the whole buffer, which repeats without a gap.
 */
private class AndroidAudio(private val context: Context) : AudioOut {
    override val wantsBytes = true
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "skybounce-audio").apply { isDaemon = true } }
    private val pool: SoundPool? = runCatching {
        SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SONIFICATION)).build()
    }.getOrNull()
    private val ids = ConcurrentHashMap<String, Int>()
    private val tracks = ConcurrentHashMap<String, AudioTrack>()
    @Volatile private var wanted: String? = null
    @Volatile private var volume = 0f
    @Volatile private var playing: String? = null
    @Volatile private var suspended = false

    private fun attributes(content: Int) = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(content).build()

    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {
        if (wav == null) return
        worker.execute {
            runCatching {
                if (loop) {
                    val pcm = parseWav(wav) ?: return@runCatching
                    val track = AudioTrack.Builder()
                        .setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_MUSIC))
                        .setAudioFormat(
                            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(pcm.rate)
                                .setChannelMask(if (pcm.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO).build(),
                        )
                        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.data.size * 2).build()
                    track.write(pcm.data, 0, pcm.data.size)
                    track.setLoopPoints(0, pcm.data.size / pcm.channels, -1)
                    tracks[name] = track
                    sync()
                } else {
                    val dir = File(context.cacheDir, "audio").apply { mkdirs() }
                    val file = File(dir, "$name.wav")
                    if (!file.exists() || file.length() != wav.size.toLong()) file.writeBytes(wav)
                    pool?.load(file.path, 1)?.let { ids[name] = it }
                }
            }
        }
    }

    override fun play(name: String, volume: Float) {
        if (suspended) return
        val id = ids[name] ?: return
        runCatching { pool?.play(id, volume, volume, 1, 0, 1f) }
    }

    override fun music(name: String?, volume: Float) {
        wanted = name
        this.volume = volume
        sync()
    }

    /** Brings the music in line with what is wanted. Runs on the worker: starting a track can take a moment. */
    private fun sync() = worker.execute {
        runCatching {
            val want = if (suspended) null else wanted
            val now = playing
            if (now != null && now != want) { tracks[now]?.pause(); playing = null }
            if (want != null) {
                val track = tracks[want] ?: return@runCatching
                track.setVolume(volume)
                if (playing != want) { track.play(); playing = want }
            }
        }
    }

    override fun suspend() { suspended = true; runCatching { pool?.autoPause() }; sync() }
    override fun resume() { suspended = false; runCatching { pool?.autoResume() }; sync() }
}
