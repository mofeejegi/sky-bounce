package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.skybounce.core.DashPlace
import kotlin.math.max
import kotlin.math.sin

/**
 * The kinds of mark that only show for a moment in a run, for the rehearsal (`Rehearsal`), where no scene is sure to
 * catch them. Marks of one kind drawn one after another are sent as one, with a program for the mixture, which is
 * not the program each needs alone: so a square is laid over each before the next.
 * It is all drawn again every frame of the rehearsal, whose number is [tick].
 */
internal fun DrawScope.drawOddments(text: TextMeasurer, art: GameArt, tick: Int) {
    val at = Offset(40f, 40f); val ring = Size(50f, 50f); val oval = Size(60f, 24f)
    fun apart() = drawRect(Color.Black, Offset(20f, 20f), Size(120f, 120f), alpha = 0.5f)
    // rings that run down or fill up, with round ends and without (in a view that is scaled, as the sky is, each has a program of its own)
    for (view in listOf(1f, 1.3f)) for (end in listOf(StrokeCap.Round, StrokeCap.Butt)) for (sweep in listOf(300f, 180f, 120f, 40f)) {
        scale(view, view, at) { drawArc(Color.White, -90f, sweep, false, at, ring, alpha = 0.9f, style = Stroke(3f, cap = end)) }; apart()
    }
    // the ripple of a landing: level and tilted, and thinning to a hair as it fades
    for (turn in listOf(0f, 14f)) rotate(turn, at) {
        drawOval(Color.White, at, oval, alpha = 0.9f); apart()
        for (width in listOf(2f, 0.7f, 0.2f)) { drawOval(Color.White, at, oval, alpha = 0.9f, style = Stroke(width)); apart() }
    }
    // a picture by itself, level and tilted, solid and fading
    for (turn in listOf(0f, 0.05f)) for (alpha in listOf(1f, 0.6f)) { sprite(art.star, 70f, 70f, 40f, rotation = turn, alpha = alpha); apart() }
    // a bird, whose wings are strips of a picture, with the haze over it
    for (dusk in listOf(0f, 1f)) { drawBird(art.birds[2], HAWK, 70f, 70f, 62f, 1f, 1f, filter = haze(dusk)); apart() }
    // everything that is a ribbon: her trail, her scarf, rising air, the one at the best height
    Ribbons.tape(FloatArray(8) { 30f + it * 12f }, FloatArray(8) { 70f + sin(it * 0.9f) * 9f }, 8, 12f, 1f, 0.3f, Color.White, 0.5f); Ribbons.draw(this); apart()
    // the red at the edges of a fall, and the curtains at the sides of a wide view and the mists, which are the same kind (each with
    // its edges on the screen's pixels and between them, which is another program)
    for (off in listOf(0.3f, 0f)) for (alpha in listOf(1f, 0.6f)) {
        val from = Offset(20f + off, 20f + off); val wide = Size(100f + off / 3, 100f + off / 3)
        drawRect(Brush.radialGradient(0.38f to Color.Transparent, 1f to Color.Red.copy(alpha = 0.3f), center = at, radius = 80f), from, wide, alpha); apart()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Color.White, 1f to Color.Transparent, startX = 20f, endX = 120f), from, wide, alpha); apart()
        // (and the dusk that falls over the sky behind a card)
        drawRect(Brush.verticalGradient(listOf(Color(0x1AF0F8F2), Color(0x66142620)), startY = 20f, endY = 120f), from, wide, alpha); apart()
    }
    // the flame of the Keeper's jetpack, catching and full
    for (power in listOf(0.4f, 1f)) { jetFlame(70f, 50f, power, 0f); apart() }
    // one of the comic scenes of the Dash's result card, a different one each frame, each at two moments: they are far
    // too much to draw all at once. (every other one is in colours that are not the painted ones)
    val scenes = DashPlace.entries
    val k = tick % (scenes.size * 2)
    inset(20f, 20f, max(20f, size.width - 320f), max(20f, size.height - 220f)) {
        clipRect { drawOops(OopsLook(scenes[k % scenes.size], 0, 0, k % 2, k % 2), art, if (k < scenes.size) 0.7f else 3.3f, text.measure("Ha!", TextStyle(Color.White, 40.sp, FontWeight.Black, fontFamily = SkyLettering.family))) }
    }
    apart()
    // lettering that grows as it appears, and lettering with a soft shadow
    val word = text.measure("3", TextStyle(Color.White, 34.sp, FontWeight.Black, fontFamily = SkyLettering.family))
    for (k in listOf(1.13f, 2.4f, 5f)) { scale(k, k, at) { drawText(word, topLeft = at) }; apart() }
    drawText(text.measure("3", TextStyle(Color.White, 96.sp, FontWeight.Black, shadow = Shadow(Color.Black, Offset(0f, 4f), 18f))), topLeft = at)
}
