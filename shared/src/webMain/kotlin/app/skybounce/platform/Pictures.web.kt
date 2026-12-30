package app.skybounce.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

actual fun ImageBitmap.settled(): ImageBitmap = apply { asSkiaBitmap().setImmutable() }

actual fun ImageBitmap.letGo() { asSkiaBitmap().close() }

actual fun unpacked(file: ByteArray): ImageBitmap {
    val packed = Image.makeFromEncoded(file)
    try { return Bitmap.makeFromImage(packed).asComposeImageBitmap().settled() } finally { packed.close() }
}
