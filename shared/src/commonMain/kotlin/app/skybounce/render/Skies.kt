package app.skybounce.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.skybounce.platform.letGo
import app.skybounce.platform.unpacked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import skybounce.shared.generated.resources.*

/**
 * A sky painted in pieces, so that it has depth: the open [air], and what stands or floats in it, from far to near. As the
 * view pans the near pieces pass faster than the far ones, and as she climbs they drop away below her, the nearest first.
 * What the pieces are and where they go is written in art/skies (one file a sky, see art/README.md); how each kind of line
 * is drawn is in Depth.kt.
 */
class LayeredSky internal constructor(val key: String, val air: ImageBitmap, internal val layers: List<SkyLayer>) {
    /** Each of its pictures once: some stand in a sky twice. */
    val all: List<ImageBitmap> = (listOf(air) + layers.map { it.img }).distinct()
    /**
     * How many of the layers are the light and the bodies of the sky itself: those before the first land, or the first thing
     * afloat that is near enough to pass. A moon or a craft in orbit goes behind all that comes after them.
     */
    internal val heavens: Int = layers.indexOfFirst { it.kind == "land" || it.kind == "drift" && it.n("near", 0.22f) > 0.05f }.let { if (it < 0) layers.size else it }
}

/** The parts of a layered sky, from the back: its own light and bodies, what stands and floats before them, and what is in front of the furthest clouds. */
internal enum class SkyPart { Heavens, Land, Front }

/** A line of a sky's file: which picture, what [kind] of thing it is, and the numbers given for it. */
internal class SkyLayer(val kind: String, val img: ImageBitmap, private val numbers: Map<String, Float>) {
    fun n(name: String, otherwise: Float): Float = numbers[name] ?: otherwise
    /** In front of the furthest clouds. */
    val front = n("front", 0f) > 0f
}

/** The names of the skies' files, by zone id: Earth's four and Space's four, then three each for the Moon, Mars, Jupiter ("storm") and Europa ("frost"). */
val SKY_KEYS = listOf(
    "lowlands", "canopy", "gardens", "wildblue", "aurora", "orbit", "moon", "cosmos",
    "luna1", "luna2", "luna3", "mars1", "mars2", "mars3", "storm1", "storm2", "storm3", "frost1", "frost2", "frost3",
)

/** The pictures that a sky's file [text] names, besides its air. */
internal fun picturesOf(key: String, text: String): Set<String> = text.lines().map { it.substringBefore('#').trim().split(' ').filter(String::isNotEmpty) }
    .filter { it.size > 1 && it[0] != "cut" && it[0] != "air" }.map { "${key}_${it[1]}" }.toSet()

/** Makes a sky of its file [text], given how to get each of its pictures. */
suspend fun readSky(key: String, text: String, picture: suspend (String) -> ImageBitmap): LayeredSky {
    val layers = ArrayList<SkyLayer>(); val got = HashMap<String, ImageBitmap>()
    for (line in text.lines()) {
        val words = line.substringBefore('#').trim().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() || words[0] == "cut" || words[0] == "air") continue
        val pairs = words.filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        layers += SkyLayer(words[0], got.getOrPut(words[1]) { picture("${key}_${words[1]}") }, pairs.mapValues { it.value.toFloat() })
    }
    return LayeredSky(key, picture("${key}_air"), layers)
}

/**
 * The layered skies that are ready to be drawn. All of them together would be some 300 MB of memory, so only the sky she
 * is in and the next one are kept, with the last few before them. One that has not arrived yet begins as its open air alone
 * ([GameArt.airs], very small), and its land comes up out of that.
 */
object SkyShelf {
    private val ready = LinkedHashMap<Int, LayeredSky>()
    /** When each sky was last asked for, in turns: the one that has gone longest without is the first to make room. */
    private val asked = IntArray(SKY_KEYS.size)
    private var turn = 0
    private val wanted = ArrayDeque<Int>()
    /** When a sky was last seen without its layers, by the scene's clock: they are faded in. */
    private val missed = HashMap<Int, Float>()
    /** Off while the rehearsal is drawn: it passes through a dozen skies in as many frames, and nobody will see them. */
    var asking = true
    /** Gets a sky at once instead, where nothing runs in the background: for pictures made without a window. */
    var instant: ((Int) -> LayeredSky?)? = null
    /** The same for the flat pictures (see [painting]). */
    var instantPainting: ((Int) -> ImageBitmap?)? = null

    operator fun get(zone: Int): LayeredSky? = ready[zone]

    /** Asks for the sky of [zone]. Called every frame it is shown or about to be. */
    fun want(zone: Int) {
        if (!asking) return
        asked[zone] = ++turn
        if (zone in ready) return
        instant?.let { get -> get(zone)?.let { put(zone, it) }; return }
        if (zone !in wanted) wanted.addLast(zone)
    }

    /** How far the layers of a sky have come in, 0 to 1. */
    internal fun cover(zone: Int, t: Float): Float {
        if (zone !in ready) { missed[zone] = t; return 0f }
        val since = missed[zone] ?: return 1f
        val k = if (t < since) 1f else smooth(0f, 0.6f, t - since)
        if (k >= 1f) missed.remove(zone)
        return k
    }

    private fun put(zone: Int, sky: LayeredSky) {
        ready.remove(zone); ready[zone] = sky
        Textures.arrived(sky.all)
        // the sky she is in and the one she is nearing stay; an older one only while somebody still sees it (the other of two players)
        while (ready.size > 2) {
            val old = ready.keys.filter { it != zone }.minBy { asked[it] }
            if (ready.size <= KEPT && turn - asked[old] < STALE) break
            for (img in ready.remove(old)!!.all) { Shrink.forget(img); Textures.dropped(img); img.letGo() }
        }
    }

    /**
     * Gets one sky, a picture at a time with a pause after each, so that no frame has to wait for more than one. Without a
     * [pause] all its files are asked for at once: on a slow phone connection each one asked for by itself costs half a second.
     */
    @OptIn(ExperimentalResourceApi::class)
    suspend fun fetch(zone: Int, pause: Long = PAUSE_MS): Boolean {
        if (zone in ready) return true
        val got = ArrayList<ImageBitmap>()
        return try {
            val key = SKY_KEYS[zone]
            val sky = coroutineScope {
                val air = if (pause == 0L) async { picture("${key}_air", got) } else null
                val text = Res.readBytes("files/skies/$key.sky").decodeToString()
                val ahead = if (pause == 0L) picturesOf(key, text).associateWith { async { picture(it, got) } } else emptyMap()
                readSky(key, text) { name ->
                    if (pause > 0 && needed(zone) != null) throw GiveWay()
                    ahead[name]?.await() ?: air?.takeIf { name == "${key}_air" }?.await() ?: picture(name, got).also { if (pause > 0) delay(pause) }
                }
            }
            put(zone, sky)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            for (img in got) { Shrink.forget(img); img.letGo() }
            false
        }
    }

    /** One of a sky's pictures, noted down in [got] as soon as there is one to let go of. */
    @OptIn(ExperimentalResourceApi::class)
    private suspend fun picture(name: String, got: MutableList<ImageBitmap>): ImageBitmap {
        val file = "files/skies/$name.webp"
        val img = Shrink.fetched(Res.getUri(file)) ?: Res.readBytes(file).let { withContext(Dispatchers.Default) { unpacked(it) } }
        got += img
        return img
    }

    /** A sky on display that is not in yet, other than [but]: one that is only being got ready for later gives way to it. */
    private fun needed(but: Int): Int? = wanted.firstOrNull { it != but && it in missed && turn - asked[it] <= STALE }

    private class GiveWay : Exception()

    /** Gets whatever is asked for, for as long as the game is open. */
    suspend fun keep() {
        while (true) {
            // the one on display comes first, then the one asked for last; what nobody has asked for since is not needed any more
            wanted.removeAll { turn - asked[it] > STALE }
            val zone = needed(-1) ?: wanted.maxByOrNull { asked[it] }
            if (zone == null) { delay(100); continue }
            // (one that is being looked at already does not wait between its pictures)
            val done = fetch(zone, if (zone in missed) 0 else PAUSE_MS)
            wanted.remove(zone)
            if (!done && needed(zone) == null) delay(RETRY_MS) // (it is asked for again by the next frame that wants it)
        }
    }

    private const val KEPT = 4
    /** A sky that has not been asked for in this many turns of asking (a second or two of play) is out of sight. */
    private const val STALE = 240
    private const val PAUSE_MS = 90L
    private const val RETRY_MS = 3000L
}

/**
 * The sky of [zone] as one flat picture (drawn by the game itself: art/flat.sh), or null until it is in. Only an end scene of
 * the Dash shows it, and it is held for as long as the scene is on screen.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun painting(zone: Int): ImageBitmap? {
    SkyShelf.instantPainting?.let { get -> return remember(zone) { get(zone) } }
    var painting by remember(zone) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(zone) {
        try {
            painting = Unpacked.fetch(PAINTINGS[zone])
                ?: getDrawableResourceBytes(getSystemResourceEnvironment(), PAINTINGS[zone]).let { withContext(Dispatchers.Default) { unpacked(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // (its open air stays)
        }
    }
    DisposableEffect(zone) { onDispose { painting?.let { Shrink.forget(it); it.letGo() } } }
    return painting
}

/** (a third of all the game's pixels, for a few seconds of a few turns: they are downloaded with the rest, but not unpacked until one is shown) */
internal val PAINTINGS = listOf(
    Res.drawable.bg_lowlands, Res.drawable.bg_canopy, Res.drawable.bg_gardens, Res.drawable.bg_wildblue, Res.drawable.bg_aurora, Res.drawable.bg_orbit, Res.drawable.bg_moon, Res.drawable.bg_cosmos,
    Res.drawable.bg_luna1, Res.drawable.bg_luna2, Res.drawable.bg_luna3, Res.drawable.bg_mars1, Res.drawable.bg_mars2, Res.drawable.bg_mars3,
    Res.drawable.bg_storm1, Res.drawable.bg_storm2, Res.drawable.bg_storm3, Res.drawable.bg_frost1, Res.drawable.bg_frost2, Res.drawable.bg_frost3,
)
