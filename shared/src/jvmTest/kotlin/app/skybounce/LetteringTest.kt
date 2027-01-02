package app.skybounce

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.skybounce.render.Lettering
import app.skybounce.render.Shrink
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What is written in the sky is painted once and kept: it must still be the right words in the right colours. */
class LetteringTest {
    private val measurer = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)
    private val dark = Color(0xFF1E3A34); private val light = Color(0xFFF4F7FF)

    private fun <T> frame(scale: Float = 1f, draw: DrawScope.() -> T): T {
        var out: T? = null
        Shrink.scale = scale
        Lettering.begin(scale)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(ImageBitmap(8, 8)), Size(8f, 8f)) { out = draw() }
        @Suppress("UNCHECKED_CAST") return out as T
    }

    private fun DrawScope.height(ink: Color, edge: Color, size: Float = 9f) =
        with(Lettering) { words(measurer, "92 m", size, FontWeight.Bold, 0f, ink, edge) }

    @AfterTest fun tidy() { Lettering.forget(); Shrink.scale = 1f }

    @Test fun aHeightIsNeverInTheColoursOfAnotherSky() {
        assertEquals(dark.toArgb(), assertNotNull(frame { height(dark, light) }).ink)
        // a run on the Moon begins right after one on Earth, and its first frame has more to paint than it has room for
        val first = frame { height(dark, light, 200f); height(light, dark) }
        assertNull(first, "dark letters on a night sky")
        assertEquals(light.toArgb(), assertNotNull(frame { height(light, dark) }).ink)
    }

    @Test fun aLargeBannerIsSharedOutOverFramesAndThenKept() {
        var frames = 0
        while (frame { height(dark, light, 200f) } == null) { frames++; check(frames < 20) { "it is never finished" } }
        assertEquals(true, frames >= 1, "all of it was painted in one frame")
        val kept = frame { height(dark, light, 200f) }
        assertEquals(true, kept === frame { height(dark, light, 200f) }, "it is painted again on every frame")
    }

    @Test fun whileTheViewPullsBackNothingIsPaintedAgain() {
        Lettering.begin(0.8f)
        val first = frame(0.8f) { height(dark, light) }
        for (i in 0..50) {
            Shrink.scale = 1f - 0.2f * i / 50
            Lettering.begin(0.8f)
            var now: Any? = null
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(ImageBitmap(8, 8)), Size(8f, 8f)) { now = height(dark, light) }
            assertEquals(true, now === first, "painted afresh at step $i")
        }
    }
}
