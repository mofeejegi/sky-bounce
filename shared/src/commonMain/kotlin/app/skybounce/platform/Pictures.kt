package app.skybounce.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Says that nothing more will be drawn on this picture. Without it Skia (everywhere but Android) takes a fresh copy of
 * the picture, and sends it to the graphics card again, each time it is drawn.
 */
expect fun ImageBitmap.settled(): ImageBitmap

/**
 * This picture will not be drawn again: its memory is given back now. In a browser the pictures are in a block of memory the
 * collector knows nothing about, so it sees no hurry to free them, and the block grows. Elsewhere it is left to the collector.
 */
expect fun ImageBitmap.letGo()

/** The picture in a file, unpacked and [settled]. The packed one is given back at once, for the same reason as [letGo]. */
expect fun unpacked(file: ByteArray): ImageBitmap
