package app.skybounce

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.RunStatus
import app.skybounce.platform.AudioOut
import app.skybounce.platform.parseWav
import app.skybounce.render.RenderDebug
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.TextLine
import java.io.File
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

// The itch.io cover and the trailer, both made from the game drawing itself offscreen (as the
// snapshots are): nothing here is a mock-up. In the film the game is played by the same test pilot the
// tests use, and the sound is what the game asked its audio player for, mixed from its own files.
//   ./gradlew :desktopApp:snapshots -Pposter     gameoff/cover.png and one more screenshot
//   ./gradlew :desktopApp:snapshots -Pfilm       gameoff/sky-bounce-trailer.mp4 (needs ffmpeg)
//   ./gradlew :desktopApp:snapshots -Pdashfilm   cloud9/sky-bounce-dash.mp4: the 90-Second Dash (DashFilm.kt)
// Add -Ppace=0.1 for a tenth of every scene, to look at the cuts and the words without the wait.

internal fun root(out: File): File = File(out, "../../..").canonicalFile

// ---- The cover ---------------------------------------------------------------------------

/**
 * The cover, 630 x 500: the menu's own view (her hopping on the first trampoline of the Lowlands) with
 * the menu's panels left off and the title across the top. And a sixth screenshot for the page: the
 * balloon field on Europa.
 */
internal fun poster(out: File) {
    val dir = File(root(out), "gameoff")
    val ink = Color(0xFF23392F)
    val glow = Shadow(Color(0xF2FFFDF4), Offset.Zero, 22f)
    RenderDebug.skip = RenderDebug.HUD
    Shot(out, 480, 800, touch = false, overlay = {
        // the cover is the 315 x 250 dp of this scene that has her trampoline in the middle (see the crop below)
        Box(Modifier.fillMaxSize().padding(top = COVER_TOP.dp), contentAlignment = Alignment.TopCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("SKY BOUNCE", Modifier.padding(top = 9.dp), TextStyle(color = ink, fontSize = 39.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp, textAlign = TextAlign.Center, shadow = glow))
                BasicText("AN ENDLESS CLIMB", style = TextStyle(color = ink.copy(alpha = 0.88f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, shadow = glow))
            }
        }
    }).apply {
        // behind the menu she stands just above a line the menu's layout reports: here, one that puts her trampoline low in the cover
        controller.previewLinePx = (COVER_TOP + 236f) * 2f
        // a frame with her well up in the air, arms out, clear of the title
        run(600, auto = false, until = { controller.run.bounces >= 3 && controller.run.player.vy > -180 && controller.run.player.vy < -90 })
        val image = frame(auto = false)
        val surface = Surface.makeRasterN32Premul(630, 500)
        surface.canvas.drawImageRect(image, Rect.makeXYWH((480 - 315f), COVER_TOP * 2f, 630f, 500f), Rect.makeXYWH(0f, 0f, 630f, 500f))
        File(dir, "cover.png").writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote gameoff/cover.png 630x500")
        close()
    }
    RenderDebug.skip = 0
    Shot(out, 390, 844, touch = true, profile = { worlds = 0b111111; world = 5; tutorial = true }).apply {
        controller.play(false)
        teleport(50)
        run(900, until = { controller.run.bounces >= 4 && controller.run.player.vy < -200 && controller.run.status == RunStatus.Playing })
        run(8)
        val image = frame()
        File(dir, "screenshots/6_europa_balloons.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("wrote gameoff/screenshots/6_europa_balloons.png ${image.width}x${image.height}")
        close()
    }
}

private const val COVER_TOP = 250f

// ---- The film ----------------------------------------------------------------------------

internal const val W = 1920
internal const val H = 1080
internal const val FPS = 60
private const val RATE = 32_000

/** Notes what the game asks its audio player for, and when, so the film's soundtrack can be mixed afterwards. */
internal class Recorder : AudioOut {
    class Hit(val at: Double, val name: String, val volume: Float)
    class Level(val at: Double, val name: String?, val volume: Float)
    var time = 0.0
    var live = true
    /** Set while a turn is played on to the moment that is filmed: its noises are not wanted, its music is. */
    var skipping = false
    val hits = ArrayList<Hit>()
    val levels = ArrayList<Level>()
    override val wantsBytes = false
    override fun load(name: String, uri: String, wav: ByteArray?, loop: Boolean) {}
    override fun play(name: String, volume: Float) { if (live && !skipping) hits += Hit(time, name, volume) }
    override fun music(name: String?, volume: Float) { if (live) levels += Level(time, name, volume) }
    override fun suspend() {}
    override fun resume() {}
}

/**
 * One window of the game in the frame: a phone or a monitor standing in its case, or the desktop window filling the
 * frame. [still] is for a pane that is not the game itself: its picture at a number of seconds into the scene.
 */
internal class Pane(val shot: Shot?, val x: Float, val y: Float, val w: Float, val h: Float, val phone: Boolean, val label: String? = null, val corner: Float = 44f, val still: ((Double) -> Image)? = null) {
    var image: Image? = null
}

/** Words over a scene, from [from] to [to] seconds into it. */
internal class Words(val title: String, val line: String = "", val x: Float, val y: Float, val centred: Boolean = false, val big: Float = 76f, val from: Double = 0.0, val to: Double = 1e6)

/** The camera, the cutting table and the sound desk: films scenes one after another into [final]. [pace] shortens every scene, for a quick look. */
internal class Studio(private val out: File, private val final: File, private val pace: Double) {
    private val root = root(out)
    private val dir = final.parentFile.apply { mkdirs() }
    val silent = File(dir, "${final.nameWithoutExtension}-video-only.mp4")
    val ffmpeg = listOf("/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg", "ffmpeg").first { it == "ffmpeg" || File(it).exists() }
    val encoder = ProcessBuilder(
        ffmpeg, "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${W}x$H", "-r", "$FPS", "-i", "-",
        "-c:v", "libx264", "-preset", "medium", "-crf", "17", "-pix_fmt", "yuv420p", "-movflags", "+faststart", silent.path,
    ).redirectErrorStream(true).redirectOutput(File(dir, "${final.nameWithoutExtension}-ffmpeg.log")).start()
    val pipe: OutputStream = encoder.outputStream.buffered(1 shl 22)

    val info = ImageInfo(W, H, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    val bitmap = Bitmap().apply { allocPixels(info) }
    val canvas = Canvas(bitmap)
    val small = Surface.makeRasterN32Premul(320, 180)
    val soften = Paint().apply { imageFilter = org.jetbrains.skia.ImageFilter.makeBlur(9f, 9f, org.jetbrains.skia.FilterTileMode.CLAMP) }
    val face = FontMgr.default.matchFamilyStyle("Avenir Next", FontStyle.BOLD) ?: FontMgr.default.matchFamilyStyle(null, FontStyle.BOLD)
    val heavy = FontMgr.default.matchFamilyStyle("Avenir Next Heavy", FontStyle.BOLD) ?: face
    val paint = Paint()
    val recorder = Recorder()
    var n = 0 // frames written
    var last: Image? = null // the frame before a cut, for the cross-fade
    private val start = System.nanoTime()

    fun text(s: String, font: Font, x: Float, y: Float, alpha: Float, centred: Boolean, color: Int = 0xFFFFFDF4.toInt()) {
        if (s.isEmpty() || alpha <= 0f) return
        val line = TextLine.make(s, font)
        val at = if (centred) x - line.width / 2 else x
        // a soft dark edge under the words keeps them readable over a bright sky
        paint.reset(); paint.color = 0xFF10201A.toInt(); paint.alpha = (alpha * 150).toInt()
        for ((dx, dy) in listOf(0f to 3f, 2f to 2f, -2f to 2f, 0f to 5f)) canvas.drawTextLine(line, at + dx, y + dy, paint)
        paint.reset(); paint.color = color; paint.alpha = (alpha * 255).toInt()
        canvas.drawTextLine(line, at, y, paint)
    }

    /** Films [seconds] of [panes] with [words] over them. [before] runs once the windows exist, [each] every frame. */
    fun scene(seconds: Double, panes: List<Pane>, vararg said: Words, dim: Float = 0.38f, auto: Boolean = true, each: (Int) -> Unit = {}) {
        val frames = (seconds * pace * FPS).toInt()
        val lineFont = Font(face, 38f)
        val labelFont = Font(face, 30f)
        for (i in 0 until frames) {
            recorder.time = n.toDouble() / FPS
            each(i)
            for ((k, p) in panes.withIndex()) { recorder.live = k == 0; p.image = p.still?.invoke(i.toDouble() / FPS) ?: p.shot!!.frame(auto) }
            recorder.live = true
            val first = panes[0]
            if (!first.phone) {
                canvas.drawImageRect(first.image!!, Rect.makeXYWH(0f, 0f, first.image!!.width.toFloat(), first.image!!.height.toFloat()), Rect.makeXYWH(first.x, first.y, first.w, first.h))
            } else {
                // behind the phones: the first one's own picture, shrunk, blurred and blown up, so it is a soft wash of the same sky
                val img = first.image!!
                val cover = max(320f / img.width, 180f / img.height)
                small.canvas.drawImageRect(img, Rect.makeXYWH((img.width - 320f / cover) / 2, (img.height - 180f / cover) / 2, 320f / cover, 180f / cover), Rect.makeXYWH(0f, 0f, 320f, 180f), SamplingMode.LINEAR, soften, true)
                canvas.drawImageRect(small.makeImageSnapshot(), Rect.makeXYWH(20f, 12f, 280f, 156f), Rect.makeXYWH(0f, 0f, W.toFloat(), H.toFloat()), SamplingMode.LINEAR, null, true)
                paint.reset(); paint.color = 0xFF0E1A16.toInt(); paint.alpha = (dim * 255).toInt()
                canvas.drawRect(Rect.makeXYWH(0f, 0f, W.toFloat(), H.toFloat()), paint)
                for (p in panes) {
                    paint.reset(); paint.color = 0xFF000000.toInt(); paint.alpha = 70
                    canvas.drawRRect(RRect.makeXYWH(p.x - 10f, p.y + 2f, p.w + 20f, p.h + 26f, p.corner + 16f), paint)
                    paint.reset(); paint.color = 0xFF151D1A.toInt()
                    canvas.drawRRect(RRect.makeXYWH(p.x - 13f, p.y - 13f, p.w + 26f, p.h + 26f, p.corner + 12f), paint)
                    canvas.save()
                    canvas.clipRRect(RRect.makeXYWH(p.x, p.y, p.w, p.h, p.corner), true)
                    canvas.drawImageRect(p.image!!, Rect.makeXYWH(0f, 0f, p.image!!.width.toFloat(), p.image!!.height.toFloat()), Rect.makeXYWH(p.x, p.y, p.w, p.h))
                    canvas.restore()
                    if (p.label != null) text(p.label, labelFont, p.x + p.w / 2, p.y - 34f, 1f, true)
                }
            }
            for (words in said) {
                val titleFont = Font(heavy, words.big)
                val began = (words.from * pace * FPS).toInt(); val ends = min(frames.toDouble(), words.to * pace * FPS).toInt()
                val a = min(1f, max(0f, (i - began - 14) / 22f)) * min(1f, max(0f, (ends - 8 - i) / 20f))
                val rise = (1f - a) * 14f
                if (!first.phone && a > 0f && !words.centred) {
                    // over the full window the words sit on a soft dark band, so they read on any sky
                    paint.reset(); paint.color = 0xFF0E1A16.toInt(); paint.alpha = (a * 120).toInt()
                    val wide = max(TextLine.make(words.title, titleFont).width, TextLine.make(words.line, lineFont).width) + 90f
                    canvas.drawRRect(RRect.makeXYWH(words.x - 45f, words.y - 86f, wide, if (words.line.isEmpty()) 122f else 178f, 30f), paint)
                }
                text(words.title, titleFont, words.x, words.y + rise, a, words.centred)
                text(words.line, lineFont, words.x, words.y + 58f + rise, a, words.centred)
            }
            // the first quarter second after a cut, the old picture fades out over the new
            val before = last
            if (before != null && i < 15) { paint.reset(); paint.alpha = ((1f - i / 15f) * 255).toInt(); canvas.drawImage(before, 0f, 0f, paint) }
            pipe.write(bitmap.readPixels(info, info.minRowBytes, 0, 0)!!)
            n++
        }
        last = Image.makeFromBitmap(bitmap.makeClone())
        for (p in panes) p.shot?.close()
    }

    /** Closes the film: the picture is finished, the sound is mixed and the two are put together. */
    fun finish() {
        pipe.flush(); pipe.close()
        val code = encoder.waitFor()
        println("film: $n frames (${n / FPS} s) drawn in ${(System.nanoTime() - start) / 1_000_000_000} s, video encoder exit $code")

        // ---- the soundtrack: the game's own files, where the game asked for them ----
        val audioDir = File(root, "shared/src/commonMain/composeResources/files/audio")
        val pcm = HashMap<String, ShortArray>()
        fun sound(name: String): ShortArray = pcm.getOrPut(name) { parseWav(File(audioDir, "$name.wav").readBytes())?.data ?: ShortArray(0) }
        val total = n * RATE / FPS
        val mix = FloatArray(total)
        for (h in recorder.hits) {
            val d = sound(h.name)
            var at = (h.at * RATE).toInt()
            for (v in d) { if (at >= total) break; mix[at] += v / 32768f * h.volume; at++ }
        }
        // the music: one loop that keeps its place across cuts, at the level the game last asked for (and the chase loop while the Keeper is after her)
        val music = sound("music"); val chase = sound("chase")
        var level = 0f; var want = 0f; var track = "music"; var next = 0; var pos = 0; var chasePos = 0; var chaseMix = 0f
        for (i in 0 until total) {
            while (next < recorder.levels.size && recorder.levels[next].at * RATE <= i) {
                val l = recorder.levels[next++]
                want = if (l.name == null) 0f else l.volume
                if (l.name != null) { if (l.name == "chase" && track != "chase") chasePos = 0; track = l.name }
            }
            level += (max(want, 0.3f) - level) * 0.0004f // (never quite silent between scenes)
            chaseMix += ((if (track == "chase") 1f else 0f) - chaseMix) * 0.0005f
            val m = if (music.isNotEmpty()) music[pos % music.size] / 32768f else 0f
            val c = if (chase.isNotEmpty()) chase[chasePos % chase.size] / 32768f else 0f
            mix[i] += (m * (1f - chaseMix) + c * chaseMix) * level * 1.5f
            pos++; if (chaseMix > 0.001f) chasePos++
        }
        val wav = File(dir, "${final.nameWithoutExtension}-sound.wav")
        wav.outputStream().buffered().use { o ->
            fun le(v: Int, bytes: Int) { for (b in 0 until bytes) o.write((v shr (8 * b)) and 0xFF) }
            o.write("RIFF".toByteArray()); le(36 + total * 2, 4); o.write("WAVEfmt ".toByteArray()); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2)
            o.write("data".toByteArray()); le(total * 2, 4)
            for (i in 0 until total) {
                val edge = min(1f, i / (RATE * 0.4f)) * min(1f, (total - i) / (RATE * 1.6f))
                le((tanh(mix[i] * 0.9f) * edge * 32000f).toInt() and 0xFFFF, 2)
            }
        }
        val mux = ProcessBuilder(ffmpeg, "-y", "-loglevel", "error", "-i", silent.path, "-i", wav.path, "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-shortest", "-movflags", "+faststart", final.path)
            .redirectErrorStream(true).redirectOutput(File(dir, "${final.nameWithoutExtension}-ffmpeg-mux.log")).start().waitFor()
        println("film: ${recorder.hits.size} sounds mixed, mux exit $mux, wrote ${final.path} (${final.length() / 1_000_000} MB)")
        if (mux == 0) { silent.delete(); wav.delete() }
    }
}

/** The trailer on the itch.io page. */
internal fun film(out: File, pace: Double = 1.0) {
    val root = root(out)
    // (a quick look does not go over the finished film)
    val studio = Studio(out, if (pace < 1.0) File(out, "film/sky-bounce-trailer.mp4") else File(root, "gameoff/sky-bounce-trailer.mp4"), pace)
    val recorder = studio.recorder
    fun desktop(world: Int = 0, level: Int = -1, bare: Boolean = false): Pane {
        val shot = Shot(out, 960, 540, touch = false, best = 212, audio = recorder, profile = { worlds = 0b111111; this.world = world })
        if (!bare) { shot.controller.play(false); if (level >= 0) shot.teleport(level) }
        // (behind the title she hops low in the frame, clear of the words: the menu's layout usually says where)
        else shot.controller.previewLinePx = H * 0.80f
        return Pane(shot, 0f, 0f, W.toFloat(), H.toFloat(), phone = false)
    }
    fun phone(x: Float, world: Int = 0, level: Int = -1, label: String? = null, sound: Boolean = true, tall: Float = 940f): Pane {
        val shot = Shot(out, 390, 844, touch = true, best = 212, density = tall / 844f, audio = if (sound) recorder else app.skybounce.platform.SilentAudio, profile = { worlds = 0b111111; this.world = world })
        shot.controller.play(false)
        if (level >= 0) shot.teleport(level)
        return Pane(shot, x, (H - tall) / 2 + (if (label != null) 22f else 0f), tall * 390f / 844f, tall, phone = true, label = label)
    }

    with(studio) {
        // 1. The title, over the menu's own view of her hopping in the Lowlands
        RenderDebug.skip = RenderDebug.HUD
        scene(4.2, listOf(desktop(bare = true)), Words("SKY BOUNCE", "An endless climb through six worlds", W / 2f, 230f, centred = true, big = 150f), auto = false)
        RenderDebug.skip = 0
        // 2. On a phone: what the game is
        scene(9.0, listOf(phone(330f)), Words("She bounces. You steer.", "One thumb is all it takes", 900f, 500f))
        scene(6.0, listOf(phone(1160f, level = 30)), Words("Land in the middle", "Perfects in a row launch you higher", 180f, 500f))
        // 3. On a desktop: the sky keeps changing
        scene(5.5, listOf(desktop(level = 13)), Words("Ride the thermals", "", 90f, 950f))
        scene(5.5, listOf(desktop(level = 49)), Words("Pop the balloon fields", "", 90f, 950f))
        scene(5.5, listOf(desktop(level = 95)), Words("Thread the hoops", "", 90f, 950f))
        scene(5.5, listOf(desktop(level = 126)), Words("Hop a meteor shower", "", 90f, 950f))
        // 4. The two timing puzzles
        // (both puzzles are played out on the cloud at the bottom of the frame, so their words go at the top)
        scene(14.0, listOf(desktop(level = 112)), Words("Time the spring launchers", "", 90f, 230f))
        scene(11.0, listOf(desktop(level = 286)), Words("Master the seesaw", "", 90f, 230f))
        // 5. The Keeper
        scene(9.0, listOf(desktop(level = 376)), Words("Outrun the Keeper", "", 90f, 950f))
        // 6. The worlds, side by side: the same climb under three gravities
        scene(
            10.0,
            listOf(phone(250f, world = 2, label = "THE MOON", tall = 820f), phone(770f, world = 4, label = "JUPITER", sound = false, tall = 820f), phone(1290f, world = 5, label = "EUROPA", sound = false, tall = 820f)),
            Words("Every world shifts the rules", "", W / 2f, 1040f, centred = true, big = 58f), dim = 0.5f,
        )
        // 7. Where to play it
        RenderDebug.skip = RenderDebug.HUD
        scene(5.0, listOf(desktop(bare = true)), Words("Play it free in your browser", "sky-bounce-2e2bb.web.app   ·   Android, iOS, desktop and web from one Kotlin codebase", W / 2f, 215f, centred = true, big = 96f), auto = false)
        RenderDebug.skip = 0
        finish()
    }
}
