package app.skybounce.platform

import android.graphics.Paint
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.nativeCanvas

private val plain = Paint()

actual fun Canvas.strip(places: FloatArray, colors: IntArray, order: ShortArray) =
    nativeCanvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLE_STRIP, places.size, places, 0, null, 0, colors, 0, order, 0, order.size, plain)
