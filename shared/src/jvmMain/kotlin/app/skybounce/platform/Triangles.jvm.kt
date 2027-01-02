package app.skybounce.platform

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.VertexMode

private val plain = Paint()

actual fun Canvas.strip(places: FloatArray, colors: IntArray, order: ShortArray) {
    nativeCanvas.drawVertices(VertexMode.TRIANGLE_STRIP, places, colors, null, order, BlendMode.DST, plain)
}
