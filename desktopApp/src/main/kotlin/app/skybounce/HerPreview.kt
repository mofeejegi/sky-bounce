package app.skybounce

import app.skybounce.core.RunStatus
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File

/**
 * Her, close up, as the game draws her: a strip of moments of a run under each of a few skies, into art/review/her_strip.png.
 * `java ... app.skybounce.HerPreviewKt <skies> <picture to write> [zones] [frames between]`: see art/preview.sh. For judging her pieces, joints and light.
 */
fun main(args: Array<String>) {
    skiesFrom(File(args[0]))
    val zones = (args.getOrNull(2) ?: "0,2,3").split(',').map { it.toInt() }
    val every = args.getOrNull(3)?.toInt() ?: 7
    // (the shop's colours, by number: jacket, then scarf)
    val jacket = args.getOrNull(4)?.toInt() ?: 0; val scarf = args.getOrNull(5)?.toInt() ?: 0
    val density = 5f; val side = 460; val count = 10
    val sheet = Surface.makeRasterN32Premul(side * count, side * zones.size)
    sheet.canvas.clear(Color.WHITE)
    for ((row, zone) in zones.withIndex()) {
        val world = if (zone < 8) zone / 4 else (zone - 8) / 3 + 2
        val place = if (zone < 8) zone % 4 else (zone - 8) % 3
        // (a small window at a high density: her at the size of a big tablet's, and little else to draw)
        val shot = Shot(File(args[1]).parentFile, 300, 420, touch = false, density = density, profile = { worlds = 0b111111; this.world = world; jackets = 0b111111; scarves = 0b11111111; this.jacket = jacket; this.scarf = scarf })
        val c = shot.controller
        c.play(false)
        shot.teleport((place * 2000 / 11.5).toInt() + 6)
        shot.skip(90)
        for (i in 0 until count) {
            var picture: Image? = null
            repeat(every) { picture = shot.frame() }
            if (c.run.status != RunStatus.Playing) break
            val k = c.viewScale
            val cx = c.playerX * k + c.viewOffsetX; val cy = (c.playerY - c.scene.cam + c.focusY) * k
            val half = 46f * k
            sheet.canvas.drawImageRect(picture!!, Rect.makeLTRB(cx - half, cy - half, cx + half, cy + half), Rect.makeXYWH((i * side).toFloat(), (row * side).toFloat(), side - 3f, side - 3f), SamplingMode.MITCHELL, null, true)
        }
        shot.close()
    }
    File(args[1]).apply { parentFile.mkdirs() }.writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("ok ${args[1]}")
    System.exit(0)
}
