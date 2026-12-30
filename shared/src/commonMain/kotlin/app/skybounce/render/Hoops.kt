package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The hoops of a hoop run, modelled in Blender (art/blender/hoop.py), one for each world. A hoop is a solid ring in two
 * halves: the far one is drawn behind her and the near one in front, so that she goes through it. Pennants hang all round
 * it, each turned the way the ring is where it hangs, and a lamp hangs from the near side.
 */
class HoopArt(
    /** For each world: the far half over the near one. */
    val rings: List<ImageBitmap>,
    /** A row for each world: a pennant as it hangs at 16 places round the ring. */
    val flags: ImageBitmap,
    /** A lamp for each world, in a row. */
    val lamps: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = rings + flags + lamps
}

/** A ring's picture is 560 by 180 for a hoop 160 units across; all of these are in units of such a hoop, from the middle of the ring (art/raw/render/hoop_notes.json has them). */
private const val HOOP_ACROSS = 160f
private const val HOOP_PIXELS = 3.5f
private const val RING_MIDDLE = (0.5f - 0.51111f) * 180f / HOOP_PIXELS
private const val PENNANT_X = 262.5f / HOOP_PIXELS
private const val PENNANT_Y = 52.33f / HOOP_PIXELS
private const val PENNANT_DROP = 0.2f
private const val PENNANT = 72f / HOOP_PIXELS
private const val LAMP_DROP = 20.48f
private const val LAMP_WIDE = 64f / HOOP_PIXELS
private const val LAMP_TALL = 96f / HOOP_PIXELS
/** The places the pennants hang, in sixteenths of the way round from the right: none at the ends, nor at the front where the lamp is. */
private val PENNANTS_NEAR = intArrayOf(1, 2, 3, 5, 6, 7)
private val PENNANTS_FAR = intArrayOf(9, 10, 11, 12, 13, 14, 15)
private val LAMP_LIGHT = listOf(Color(0xFFFFC04E), Color(0xFF9CCBFF), Color(0xFFE6EEF2), Color(0xFFFFA63E), Color(0xFFFFD35C), Color(0xFF9FE4FF))

/** The far half of every hoop in view, or the [near] one. The ring is a little wider than the reach of the hoop, so that brushing the inside of the rim still counts. */
internal fun DrawScope.drawHoops(f: Frame, near: Boolean) {
    val run = f.c.run
    if (run.hoops.isEmpty()) return
    val art = f.art.hoops
    val still = f.c.scene.reducedMotion
    val rim = (run.cfg.hoopRadius.toFloat() + 14f) * 2f
    val rearm = run.cfg.hoopRearm.toFloat()
    val t = if (still) 0f else f.t
    // (they carry their own light, and take only a little of the hour's)
    val hour = f.light.distance(0.04f, lerp(Color.White, Color(0xFFC4C6EA), f.night * 0.55f))
    for (hp in run.hoops) {
        var y = f.sy(hp.y)
        if (y < -70f || y > f.h + 70f) continue
        val x = hp.x.toFloat()
        val phase = x * 0.03f
        y += sin(t * 1.1f + phase) * 2f
        val world = run.worldAt(hp.level) % art.rings.size
        // just flown through: it swells and rings with light, then settles as it comes back to life
        val used = if (hp.cool > 0.0) 1f - (hp.cool.toFloat() / rearm) else -1f
        val swell = if (used >= 0f) 0.14f * sin(used * PI.toFloat()) else 0f
        val flash = if (used >= 0f) (1f - used) * (1f - used) else 0f
        val light = LAMP_LIGHT[world]
        val k = rim / HOOP_ACROSS * (1f + swell)
        val stir = 1f + 3f * flash
        withTransform({ translate(x, y); rotate(sin(t * 0.8f + phase) * 1.2f, Offset.Zero); scale(k, k, Offset.Zero) }) {
            fun pennants(places: IntArray) {
                for (p in places) {
                    val round = p / 16f * 2f * PI.toFloat()
                    val sway = sin(t * 1.9f + p * 1.3f + phase) * 5f * stir
                    withTransform({ translate(cos(round) * PENNANT_X, sin(round) * PENNANT_Y + PENNANT_DROP); rotate(sway, Offset.Zero) }) {
                        cell(art.flags, 16, 6, world * 16 + p, 0f, PENNANT / 2f, PENNANT, filter = hour)
                    }
                }
            }
            if (!near) {
                glow(0f, 0f, 58f, lerp(light, Color.White, 0.4f), 0.12f + 0.05f * sin(t * 2.2f + phase) + 0.5f * flash)
                pennants(PENNANTS_FAR)
                cell(art.rings[world], 1, 2, 0, 0f, RING_MIDDLE, HOOP_ACROSS, filter = hour)
            } else {
                cell(art.rings[world], 1, 2, 1, 0f, RING_MIDDLE, HOOP_ACROSS, filter = hour)
                pennants(PENNANTS_NEAR)
                val burn = 0.85f + 0.15f * sin(t * 4.7f + phase) * sin(t * 3.1f) + 1.2f * flash
                glow(0f, LAMP_DROP + LAMP_TALL * 0.56f, 26f, light, 0.42f * burn)
                withTransform({ translate(0f, LAMP_DROP); rotate(sin(t * 1.5f + phase) * 6f * max(1f, stir * 0.6f), Offset.Zero) }) { cell(art.lamps, 6, 1, world, 0f, LAMP_TALL / 2f, LAMP_WIDE) }
                glow(0f, LAMP_DROP + LAMP_TALL * 0.56f, 9f, lerp(light, Color.White, 0.5f), 0.5f * burn)
            }
        }
    }
}
