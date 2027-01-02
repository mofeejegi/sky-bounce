package app.skybounce.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import app.skybounce.core.DashPlace
import kotlin.math.max
import kotlin.math.sin

/**
 * The kinds of mark that only show for a moment in a run, for the rehearsal (`Rehearsal`), where no scene is sure to
 * catch them. Marks of one kind drawn one after another are sent as one, with a program for the mixture, which is
 * not the program each needs alone: so a square is laid over each before the next.
 * [tick] is the number of the rehearsal's frame. Once is enough for each, so they take turns: a few in every frame.
 */
internal fun DrawScope.drawOddments(text: TextMeasurer, art: GameArt, tick: Int) {
    val at = Offset(40f, 40f); val ring = Size(50f, 50f); val oval = Size(60f, 24f)
    fun apart() = drawRect(Color.Black, Offset(20f, 20f), Size(120f, 120f), alpha = 0.5f)
    when (tick % 4) {
        0 -> {
            // rings that run down or fill up, with round ends and without (in a view that is scaled, as the sky is, each has a program of its own)
            for (view in listOf(1f, 1.3f)) for (end in listOf(StrokeCap.Round, StrokeCap.Butt)) for (sweep in listOf(300f, 180f, 120f, 40f)) {
                scale(view, view, at) { drawArc(Color.White, -90f, sweep, false, at, ring, alpha = 0.9f, style = Stroke(3f, cap = end)) }; apart()
            }
            // a picture by itself, level and tilted, solid and fading
            for (turn in listOf(0f, 0.05f)) for (alpha in listOf(1f, 0.6f)) { sprite(art.star, 70f, 70f, 40f, rotation = turn, alpha = alpha); apart() }
            // everything that is a ribbon: her trail, her scarf, rising air, the one at the best height
            Ribbons.tape(FloatArray(8) { 30f + it * 12f }, FloatArray(8) { 70f + sin(it * 0.9f) * 9f }, 8, 12f, 1f, 0.3f, Color.White, 0.5f); Ribbons.draw(this); apart()
        }
        1 -> {
            // the ripple of a landing: level and tilted, and thinning to a hair as it fades
            for (turn in listOf(0f, 14f)) rotate(turn, at) {
                drawOval(Color.White, at, oval, alpha = 0.9f); apart()
                for (width in listOf(2f, 0.7f, 0.2f)) { drawOval(Color.White, at, oval, alpha = 0.9f, style = Stroke(width)); apart() }
            }
            // a bird, whose wings are strips of a picture, with the haze over it
            for (dusk in listOf(0f, 1f)) { drawBird(art.birds[2], HAWK, 70f, 70f, 62f, 1f, 1f, filter = haze(dusk)); apart() }
            // (and a strip of a wing that happens to be seen square on, which is a kind of its own: it comes up once in many minutes)
            val wing = art.birds[2][1]; val strip = IntSize(wing.width / 4, wing.height)
            for (turn in listOf(0f, 14f)) for (dusk in listOf(0f, 1f)) {
                withTransform({ rotate(turn, at); translate(40f, 40f); scale(50f / wing.width, 50f / wing.width, Offset.Zero) }) {
                    drawImage(wing, IntOffset(wing.width / 4, 0), strip, IntOffset.Zero, strip, colorFilter = haze(dusk), filterQuality = FilterQuality.Medium)
                }
                apart()
            }
            // a glow at its brightest, and a fainter one, level and on something that leans
            for (turn in listOf(0f, 14f)) for (alpha in listOf(1f, 0.6f)) { rotate(turn, at) { glow(70f, 70f, 40f, Color.White, alpha) }; apart() }
            // the Dash's card as it swells, when its corners are not quite round
            val corner = CornerRadius(20f, 20f); val nearly = CornerRadius(20.3f, 20f)
            val card = Path().apply { addRoundRect(RoundRect(Rect(at, Size(70f, 70f)), corner, nearly, nearly, corner)) }
            for (alpha in listOf(1f, 0.6f)) {
                clipPath(card) { drawRect(Color.White, alpha = alpha) }; apart()
                for (off in listOf(0f, 0.3f)) { clipPath(card) { drawRect(Color.White, Offset(30f + off, 30f + off), Size(50f, 50f), alpha) }; apart() }
            }
        }
        2 -> {
            // the red at the edges of a fall, and the curtains at the sides of a wide view and the mists, which are the same kind (each with
            // its edges on the screen's pixels and between them, which is another program)
            for (off in listOf(0.3f, 0f)) for (alpha in listOf(1f, 0.6f)) {
                val from = Offset(20f + off, 20f + off); val wide = Size(100f + off / 3, 100f + off / 3)
                drawRect(Brush.radialGradient(0.38f to Color.Transparent, 1f to Color.Red.copy(alpha = 0.3f), center = at, radius = 80f), from, wide, alpha); apart()
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Color.White, 1f to Color.Transparent, startX = 20f, endX = 120f), from, wide, alpha); apart()
                // (and the dusk that falls over the sky behind a card)
                drawRect(Brush.verticalGradient(listOf(Color(0x1AF0F8F2), Color(0x66142620)), startY = 20f, endY = 120f), from, wide, alpha); apart()
            }
            // the flame of the Keeper's jetpack, catching and full, as he hangs level and as he leans (and the one of the Dash's end scenes)
            for (power in listOf(0.4f, 1f)) {
                for (turn in listOf(0f, 14f)) { rotate(turn, at) { drawJet(art.air.jet, 70f, 50f, power, 0.02f) }; apart() }
                jetFlame(70f, 50f, power, 0f); apart()
            }
            // lettering that grows as it appears, and lettering with a soft shadow
            val word = text.measure("3", TextStyle(Color.White, 34.sp, FontWeight.Black, fontFamily = SkyLettering.family))
            for (k in listOf(1.13f, 2.4f, 5f)) { scale(k, k, at) { drawText(word, topLeft = at) }; apart() }
            drawText(text.measure("3", TextStyle(Color.White, 96.sp, FontWeight.Black, shadow = Shadow(Color.Black, Offset(0f, 4f), 18f))), topLeft = at)
        }
        else -> {
            // what lies across the edge of a scene on the Dash's card (see below): a picture, plain and tinted, solid and fading, level and tilted, and a glow
            for (off in listOf(0f, 0.3f)) for (alpha in listOf(1f, 0.6f)) for (turn in listOf(0f, 0.05f)) {
                for (tint in listOf(null, tinted(Color(0xFFE0D0FF)))) {
                    clipRect(40f + off, 40f + off, 100f + off, 100f + off) { sprite(art.star, 45f, 70f, 40f, rotation = turn, alpha = alpha, colorFilter = tint) }; apart()
                }
                clipRect(40f + off, 40f + off, 100f + off, 100f + off) { glow(45f, 70f, 30f, Color.White, alpha) }; apart()
            }
        }
    }
    // one of the comic scenes of the Dash's result card, a different one each frame, each at two moments: they are far
    // too much to draw all at once. (every other one is in colours that are not the painted ones)
    val scenes = DashPlace.entries
    val k = tick % (scenes.size * 2)
    inset(20f, 20f, max(20f, size.width - 320f), max(20f, size.height - 220f)) {
        clipRect { drawOops(OopsLook(scenes[k % scenes.size], 0, 0, k % 2, k % 2), art, if (k < scenes.size) 0.7f else 3.3f, text.measure("Ha!", TextStyle(Color.White, 40.sp, FontWeight.Black, fontFamily = SkyLettering.family))) }
    }
}
