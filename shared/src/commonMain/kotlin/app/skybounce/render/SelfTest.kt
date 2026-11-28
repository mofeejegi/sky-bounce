package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText

/**
 * Tries each kind of thing the game draws with, one at a time, and says which of them this device
 * could not make or draw. Run once after a frame has failed (see GameScreen), so that the report
 * names what is broken instead of only the first call that happened to hit it.
 */
fun DrawScope.drawingSelfTest(art: GameArt, text: TextMeasurer): String {
    val failed = ArrayList<String>()
    val passed = ArrayList<String>()
    fun test(name: String, block: () -> Unit) {
        try { block(); passed += name } catch (e: Throwable) { failed += "$name (${e::class.simpleName}: ${e.message})" }
    }
    test("paint") { Paint() }
    test("path") { Path().apply { moveTo(0f, 0f); lineTo(1f, 1f) } }
    test("tint") { ColorFilter.tint(Color.Red, BlendMode.Modulate) }
    test("gradient") { LinearGradientShader(Offset.Zero, Offset(1f, 1f), listOf(Color.Red, Color.Blue)) }
    test("new bitmap") { ImageBitmap(2, 2) }
    test("off-screen rectangle") { Canvas(ImageBitmap(2, 2)).drawRect(0f, 0f, 1f, 1f, Paint()) }
    test("off-screen picture") { Canvas(ImageBitmap(2, 2)).drawImage(art.star, Offset.Zero, Paint()) }
    test("text layout") { text.measure("A") }
    test("rectangle") { drawRect(Color.Red, Offset.Zero, Size(1f, 1f), alpha = 0.01f) }
    test("picture ${art.star.width}x${art.star.height}") { drawImage(art.star, Offset.Zero, alpha = 0.01f) }
    test("backdrop ${art.backgrounds[0].width}x${art.backgrounds[0].height}") { drawImage(art.backgrounds[0], Offset.Zero, alpha = 0.01f) }
    test("text") { drawText(text.measure("A"), Color.Red, Offset.Zero, alpha = 0.01f) }
    return "self-test: " + (if (failed.isEmpty()) "nothing fails on its own" else "FAILED " + failed.joinToString("; ")) +
        " | fine: " + passed.joinToString(", ").ifEmpty { "nothing" }
}
