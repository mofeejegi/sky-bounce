package app.skybounce

import app.skybounce.core.SetPiece
import app.skybounce.game.ActiveSight
import app.skybounce.game.MiniGame
import app.skybounce.game.Overlay
import app.skybounce.game.Screen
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

/**
 * What she meets on the way, as the game draws it, in each world: one row for a thing, into art/review/piece_<name>.png.
 * `art/preview.sh piece hoops gate ...`: see [THINGS] for the names. A number after a name (`hoops:4`) picks one world alone, and shows it over time.
 */
private val THINGS = listOf("hoops", "thermal", "balloons", "meteors", "lift", "seesaw", "gate", "ribbon", "stars", "landing", "motes", "catch", "ghost", "shooting", "keeper", "card", "sights", "journal")

fun main(args: Array<String>) {
    skiesFrom(File(args[0]))
    val out = File(args[1])
    for (name in args.drop(2)) thing(out, name.substringBefore(':'), name.substringAfter(':', "").toIntOrNull())
    System.exit(0)
}

/**
 * The moons and the craft of each world's first sky, on the Dash's own screen and at the start of a run on a phone. For one
 * world alone (`sights:4`): its screen every ten seconds, with whatever comes by.
 */
private fun sights(out: File, only: Int?) {
    val w = 907; val h = 495; val phone = 254
    val sheet = if (only == null) Surface.makeRasterN32Premul(w + phone + 6, (h + 6) * 5) else Surface.makeRasterN32Premul((w + 6) * 2, (h + 6) * 4)
    fun paste(picture: Image, x: Float, y: Float, wide: Int) = sheet.canvas.drawImageRect(picture, Rect.makeWH(picture.width.toFloat(), picture.height.toFloat()), Rect.makeXYWH(x, y, wide.toFloat(), h.toFloat()), SamplingMode.MITCHELL, null, true)
    fun open(world: Int, menu: Boolean) = Shot(out, if (menu) w * 2 else 390, if (menu) h * 2 else 760, touch = !menu, density = if (menu) 1f else 2f, profile = { worlds = 0b111111; this.world = world }).apply {
        if (menu) { controller.open(Screen.Dash); controller.chooseDashWorld(world) } else { controller.play(false); run(60) }
        run(5, auto = false)
    }
    if (only != null) {
        val shot = open(only, true)
        for (k in 0 until 8) { shot.skip(600, auto = false); shot.run(2, auto = false); paste(shot.frame(), k % 2 * (w + 6f), k / 2 * (h + 6f), w) }
        shot.close()
    } else for (world in FAR.indices) for (menu in listOf(true, false)) {
        val shot = open(world, menu); val c = shot.controller
        c.scene.sights.clear()
        FAR[world].forEachIndexed { k, id -> c.scene.sights += ActiveSight(id, c.viewWidth * (if (menu) 0.14f + 0.17f * k else 0.16f + 0.32f * k), c.viewHeight * (0.12f + 0.16f * k), 2f, 0f, 0f, 1f + k) }
        paste(shot.frame(), if (menu) 0f else w + 6f, world * (h + 6f), if (menu) w else phone)
        shot.close()
    }
    val file = File(out, "piece_sights${only?.let { "_$it" } ?: ""}.png")
    file.writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("ok $file")
}

/** Three of what may pass in each world's first sky (see Sights.kt): moons, craft, and what stands on ground of its own. */
private val FAR = listOf(intArrayOf(5, 4, 5), intArrayOf(8, 7, 11), intArrayOf(14, 13, 14), intArrayOf(16, 17, 23), intArrayOf(27, 26, 24), intArrayOf(27, 30, 29))

/** The ghost of the best turn, close up, beside her: a turn is played for it first. */
private fun ghost(out: File) {
    val shot = Shot(out, 390, 700, touch = true, density = 4f)
    val c = shot.controller
    c.open(Screen.Dash); c.playRace(1)
    shot.skip(60 * 120, until = { c.overlay is Overlay.DashOver }); shot.run(130, auto = false)
    "ACE".forEach { c.typeInitial(it) }; c.confirmInitials(); shot.run(5, auto = false)
    c.restart(); shot.skip(200, auto = false); shot.skip(60 * 5)
    val side = 380; val sheet = Surface.makeRasterN32Premul(side * 6, side * 3)
    for (k in 0 until 18) {
        var picture: Image? = null
        repeat(7) { picture = shot.frame() }
        val at = c.ghost ?: continue
        val z = c.viewScale; val x = at.first * z + c.viewOffsetX; val y = (at.second - c.scene.cam + c.focusY) * z; val half = 62f * z
        sheet.canvas.drawImageRect(picture!!, Rect.makeLTRB(x - half, y - half, x + half, y + half), Rect.makeXYWH((k % 6 * side).toFloat(), (k / 6 * side).toFloat(), side - 3f, side - 3f), SamplingMode.MITCHELL, null, true)
    }
    shot.close()
    File(out, "piece_ghost.png").writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("ok ${File(out, "piece_ghost.png")}")
}

private fun thing(out: File, name: String, only: Int?) {
    if (name == "ghost") return ghost(out)
    if (name == "sights") return sights(out, only)
    if (name == "journal") { // every sight as the journal shows it
        val shot = Shot(out, 620, 2600, touch = false, density = 1.5f, profile = { sights = 1L shl 16 or (1L shl 17) or (1L shl 13) }); shot.controller.open(Screen.Journal); shot.run(5, auto = false)
        return File(out, "piece_journal.png").writeBytes(shot.frame().encodeToData(EncodedImageFormat.PNG)!!.bytes).also { shot.close(); println("ok piece_journal.png") }
    }
    require(name in THINGS) { "no thing called $name; they are $THINGS" }
    val density = 2f
    // (what spans the whole playfield is shown on a wide screen)
    val across = name == "gate" || name == "ribbon"
    val wide = if (across) 900 else 390; val tall = if (across) 620 else 700
    val shots = ArrayList<Pair<String, Image>>()
    for (world in if (only != null) listOf(only) else (0..5).toList()) {
        val shot = Shot(out, wide, tall, touch = !across, density = density, profile = { worlds = 0b111111; this.world = world; if (name == "ribbon") best[world] = 160 })
        val c = shot.controller
        c.play(false)
        val run = c.run
        fun piece(kind: SetPiece): Int? = (0 until 24).firstOrNull { run.pieceKind(it) == kind }?.let { run.pieceFirstLevel(it) }
        fun keep(note: String) { shots += "$name, world $world, $note" to shot.frame() }
        /** One picture in a survey of the worlds; six, a moment apart, of one world alone. */
        fun series(every: Int) { if (only == null) keep("") else repeat(6) { k -> keep("${k * every} frames"); shot.run(every - 1) } }
        fun at(level: Int, frames: Int) { shot.teleport(level); shot.run(frames) }
        when (name) {
            "hoops" -> { at((piece(SetPiece.Hoops) ?: continue) - 1, 30); shot.run(400, until = { run.hoops.any { it.cool > 0 } }); series(9) }
            "thermal" -> { at(piece(SetPiece.Thermal) ?: continue, 110); series(14) }
            "balloons" -> { at((piece(SetPiece.Balloons) ?: continue) - 1, 60); series(20) }
            "meteors" -> { at((piece(SetPiece.Meteors) ?: continue) - 1, 60); shot.run(600, until = { run.meteors.any { it.y(run.time) < run.player.y - 60 && it.y(run.time) > run.player.y - 420 } }); series(10) }
            "lift", "seesaw" -> {
                val level = if (name == "lift") 113 else 287
                at(level, 50); if (name == "lift") shot.run(600, until = { run.lifts.any { it.t >= 0 } }) else shot.run(600, until = { run.seesaws.any { it.ride != 0 } }); shot.run(10); series(6)
            }
            "gate" -> { at((2000 / 11.5).toInt() - 3, 30); shot.run(400, until = { run.peak > 1992 }); series(20) }
            "ribbon" -> { at((160 / 11.5).toInt() - 3, 30); shot.run(400, until = { run.peak > 154 }); series(14) }
            "stars" -> { at(((if (world == 0) 6 else 1) * 2000 / 11.5).toInt() + 20, 60); series(9) }
            "landing" -> { at(6, 20); shot.run(60); val before = run.bounces; shot.run(300, until = { run.bounces > before }); shot.run(5); series(4) }
            // (from the start of a spell: see drawShootingStar)
            "shooting" -> { if (world > 0) continue; at((6 * 2000 / 11.5).toInt() + 100, 20); shot.run(500, until = { c.scene.time % 7f < 0.02f }); for (k in 0 until 6) { keep("${k * 10} frames"); shot.run(9) } }
            "motes" -> { at(9, 60); series(20) }
            "catch" -> { run.balloon = 3; at(9, 40); series(12) }
            // (the Keeper is met in his mini-game at once; the card a turn of the Dash ends with is let settle)
            "keeper" -> { c.playMini(MiniGame.Chase); shot.run(900, until = { c.scene.fiendFlame > 0.5f && c.scene.fiendLive > 0.9f }); series(8) }
            "card" -> { c.playRace(1, world = world); shot.skip(60 * 95, until = { c.overlay is Overlay.DashOver }); shot.run(150, auto = false); keep("") }
        }
        shot.close()
    }
    if (shots.isEmpty()) { println("nothing of $name"); return }
    val cols = if (across) 2 else shots.size
    val gap = 10f; val head = 24f; val w = wide * density * 0.75f; val h = tall * density * 0.75f
    val sheet = Surface.makeRasterN32Premul((cols * (w + gap) + gap).toInt(), ((shots.size + cols - 1) / cols * (h + head) + gap).toInt())
    sheet.canvas.clear(Color.makeRGB(28, 32, 34))
    val font = Font(FontMgr.default.matchFamilyStyle("Helvetica", FontStyle.BOLD), 16f); val ink = Paint().apply { color = Color.WHITE }
    for ((i, s) in shots.withIndex()) {
        val at = Rect.makeXYWH(gap + i % cols * (w + gap), head + i / cols * (h + head), w, h)
        sheet.canvas.drawString(s.first, at.left + 2, at.top - 6, font, ink)
        sheet.canvas.drawImageRect(s.second, Rect.makeWH(s.second.width.toFloat(), s.second.height.toFloat()), at, SamplingMode.MITCHELL, null, true)
    }
    val file = File(out, "piece_$name${only?.let { "_$it" } ?: ""}.png")
    file.apply { parentFile.mkdirs() }.writeBytes(sheet.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("ok $file")
}
