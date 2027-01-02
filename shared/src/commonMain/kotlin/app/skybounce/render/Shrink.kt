package app.skybounce.render

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.platform.fetchedAside
import app.skybounce.platform.letGo
import app.skybounce.platform.settled

/**
 * Smaller copies of the pictures. A star is painted 160 pixels wide and shown some 30 wide. Shrunk that far in one go,
 * the drawing engine skips most of the painting's pixels, and what it skips is mostly the edge: a clean rim came out as
 * ragged bits (worst on Android, which does nothing about it by itself). So each picture is halved, and halved again,
 * every pixel of a copy being the average of four of the one before, and the copy nearest to the size wanted is drawn.
 */
internal object Shrink {
    /** Screen pixels to a world unit in what is being drawn now, or 0 where that is not known: then the picture itself is used. */
    var scale = 0f
    private val copies = HashMap<ImageBitmap, List<ImageBitmap>>()
    private val smooth by lazy { Paint().apply { filterQuality = FilterQuality.Low } }

    /** [img], or the copy of it to draw [width] world units wide. */
    fun of(img: ImageBitmap, width: Float): ImageBitmap {
        val pixels = width * scale
        if (pixels < 1f || img.width < pixels * STEP) return img
        val smaller = all(img)
        var at = -1
        while (at + 1 < smaller.size && (if (at < 0) img else smaller[at]).width >= pixels * STEP) at++
        return if (at < 0) img else smaller[at]
    }

    /** Every smaller copy of [img], largest first, made the first time they are asked for. None for a picture still being fetched. */
    fun all(img: ImageBitmap): List<ImageBitmap> {
        if (img.width <= 2 || img.width > LARGEST) return emptyList()
        return copies.getOrPut(img) {
            val made = ArrayList<ImageBitmap>()
            var from = img
            while (from.width >= SMALLEST * 2 && from.height >= 4) { from = half(from); made += from }
            made
        }
    }

    /** The picture at [address] and its copies, made beside the game where that can be done (see [fetchedAside]), or null. */
    suspend fun fetched(address: String): ImageBitmap? {
        val made = fetchedAside(address, SMALLEST, LARGEST) ?: return null
        copies[made[0]] = made.drop(1)
        return made[0]
    }

    /** Lets go of the copies of a picture that is not wanted any more. */
    fun forget(img: ImageBitmap) { copies.remove(img)?.forEach { it.letGo() } }

    private fun half(img: ImageBitmap): ImageBitmap {
        val w = (img.width + 1) / 2; val h = (img.height + 1) / 2
        val out = ImageBitmap(w, h)
        Canvas(out).drawImageRect(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset.Zero, IntSize(w, h), smooth)
        return out.settled()
    }

    /** A copy is drawn once the picture is more than this many times too big for its place. */
    private const val STEP = 1.9f
    /** Backdrops are not copied: they are shown about as big as they are painted. */
    private const val LARGEST = 1000
    private const val SMALLEST = 14
}
