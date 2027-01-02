package app.skybounce.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap

actual fun ImageBitmap.settled(): ImageBitmap = apply { asSkiaBitmap().setImmutable() }

actual fun ImageBitmap.letGo() = Unit

actual fun unpacked(file: ByteArray): ImageBitmap = file.decodeToImageBitmap().settled()

actual suspend fun fetchedAside(address: String, least: Int, most: Int): List<ImageBitmap>? = null
