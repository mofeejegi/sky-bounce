package app.skybounce

import androidx.compose.ui.graphics.decodeToImageBitmap
import app.skybounce.platform.settled
import app.skybounce.render.LayeredSky
import app.skybounce.render.RenderDebug
import app.skybounce.render.SKY_KEYS
import app.skybounce.render.SkyLettering
import app.skybounce.render.SkyShelf
import app.skybounce.render.readSky
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File

/** Reads the layered skies straight from their files, as soon as they are asked for: where there is no loading in the background. */
internal fun skiesFrom(dir: File) {
    SkyLettering.atOnce = true
    SkyShelf.instantPainting = { zone -> File(dir, "../../drawable/bg_${SKY_KEYS[zone]}.webp").takeIf { it.exists() }?.readBytes()?.decodeToImageBitmap()?.settled() }
    SkyShelf.instant = { zone ->
        val key = SKY_KEYS[zone]
        val file = File(dir, "$key.sky")
        if (!file.exists()) null else runBlocking<LayeredSky> { readSky(key, file.readText()) { File(dir, "$it.webp").readBytes().decodeToImageBitmap().settled() } }
    }
}

/**
 * Every sky (or those named) as one flat picture, for where no layers can move: behind the Dash's end scenes and on the
 * scoreboard's own page. `art/flat.sh` runs it and packs them. They are the game's own picture of the sky, with nothing in it.
 */
internal object FlatSkies {
    @JvmStatic fun main(args: Array<String>) {
        skiesFrom(File(args[0])); val out = File(args[1]).apply { mkdirs() }
        for (key in args.drop(2).ifEmpty { SKY_KEYS }) {
            val (world, place) = placeOf(SKY_KEYS.indexOf(key))
            RenderDebug.skip = RenderDebug.WORLD or RenderDebug.HUD
            val shot = Shot(out, 1024, 768, touch = false, density = 1f, profile = { worlds = 0b111111; this.world = world })
            shot.controller.play(false); shot.teleport(((place * 2000 + 70) / 11.5).toInt().coerceAtLeast(2)); shot.run(40)
            File(out, "$key.png").writeBytes(shot.frame().encodeToData(EncodedImageFormat.PNG)!!.bytes)
            shot.close(); println("ok $key")
        }
        RenderDebug.skip = 0; System.exit(0)
    }
}

/** The world a zone belongs to, and its place in it. */
private fun placeOf(zone: Int): Pair<Int, Int> = if (zone < 8) zone / 4 to zone % 4 else (zone - 8) / 3 + 2 to (zone - 8) % 3

/**
 * One picture of a sky as the game draws it: at five heights on a phone held upright, and two on a wide screen, the real game in front.
 * `art/preview.sh canopy` makes art/review/sky_canopy.png in some ten seconds, with no build.
 */
fun main(args: Array<String>) {
    val (skies, key, to) = args
    skiesFrom(File(skies))
    val zone = SKY_KEYS.indexOf(key)
    require(zone >= 0) { "no sky called $key; they are $SKY_KEYS" }
    val (world, place) = placeOf(zone)
    val density = 1.35f
    val shots = ArrayList<Pair<String, Image>>()
    fun level(meters: Int) = ((place * 2000 + meters) / 11.5).toInt().coerceAtLeast(2)
    fun scenes(width: Int, height: Int, name: String, heights: List<Int>) {
        val shot = Shot(File(to).parentFile, width, height, touch = width < height, density = density, best = 0, profile = { worlds = 0b111111; this.world = world })
        shot.controller.play(false)
        for (m in heights) { shot.teleport(level(m)); shot.run(40); shots += "$name, $m m into the zone" to shot.frame() }
        shot.close()
    }
    scenes(390, 844, "phone", listOf(8, 60, 400, 1200, 1970))
    scenes(1040, 585, "wide", listOf(8, 700))
    val gap = 12f; val head = 26f
    val w = 5 * 390 * density + 6 * gap
    val top = 844 * density + head + gap
    val wideW = (w - 3 * gap) / 2; val wideH = wideW * 585 / 1040
    val sheet = Surface.makeRasterN32Premul(w.toInt(), (top + wideH + head + gap).toInt())
    sheet.canvas.clear(Color.makeRGB(28, 32, 34))
    val font = Font(FontMgr.default.matchFamilyStyle("Helvetica", FontStyle.BOLD), 17f); val ink = Paint().apply { color = Color.WHITE }
    for ((i, s) in shots.withIndex()) {
        val (label, img) = s
        val at = if (i < 5) Rect.makeXYWH(gap + i * (390 * density + gap), head, 390 * density, 844 * density) else Rect.makeXYWH(gap + (i - 5) * (wideW + gap), top + head, wideW, wideH)
        sheet.canvas.drawString(label, at.left + 2, at.top - 7, font, ink)
        sheet.canvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), at, SamplingMode.MITCHELL, null, true)
    }
    File(to).apply { parentFile.mkdirs() }.writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("ok $to")
    System.exit(0)
}
