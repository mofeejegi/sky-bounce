package app.skybounce.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.Bed
import app.skybounce.core.BedType
import app.skybounce.core.Dash
import app.skybounce.core.Run
import app.skybounce.core.RunStatus
import app.skybounce.core.SetPiece
import app.skybounce.core.TutorialStep
import app.skybounce.game.Catalog
import app.skybounce.game.Expression
import app.skybounce.game.CHASE_FOCUS
import app.skybounce.game.CHASE_FOCUS_SHORT
import app.skybounce.game.FOCUS_LINE
import app.skybounce.game.FiendMode
import app.skybounce.game.GameController
import app.skybounce.game.KeeperRig
import app.skybounce.game.NetBag
import app.skybounce.game.Sack
import app.skybounce.game.Palette
import app.skybounce.game.ParticleKind
import app.skybounce.game.Rig
import app.skybounce.game.RigShape
import app.skybounce.game.Scene
import app.skybounce.game.TRAIL_SECONDS
import app.skybounce.game.Under
import app.skybounce.game.ActiveSight
import app.skybounce.game.SightLife
import app.skybounce.game.SightSpec
import app.skybounce.game.Sights
import app.skybounce.platform.settled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

// Art tuning (world units). Sprites are anchored at their centre; see GameArt.
private const val BED_SPRITE_SCALE = 1.1f    // sprite width relative to the bed's collision width
private const val PICKUP_SIZE = 46f
internal const val RAD = (180.0 / PI).toFloat()
internal const val TAU = (2.0 * PI).toFloat()

/**
 * Performance diagnostics: a bitmask of frame parts to skip, so their cost can be measured on a device.
 * Android: `adb shell am start -n app.skybounce/.MainActivity --ei skip <mask>`. Always 0 in normal use.
 */
object RenderDebug {
    const val BACKDROP = 1; const val CLOUDS = 2; const val BED_FX = 4; const val BEDS = 8; const val TEXT = 16
    const val PICKUPS = 32; const val TRAIL_PATH = 64; const val PARTICLES = 128; const val TINT = 256
    const val ALTIMETER = 512; const val HUD = 1024; const val PLAYER = 2048; const val FIEND = 8192
    /** Not a part to skip: makes the frame fail on purpose, to check that a failure is reported. */
    const val FAIL = 4096
    /** All that is in the sky: with the buttons left out too, only the sky itself is drawn (for its flat picture, see art/flat.sh). */
    const val WORLD = 16384
    var skip = 0
    fun off(bit: Int) = skip and bit != 0

    /** The part of the frame being drawn, so that a failure can say where it happened. */
    var stage = "start"
}

/** The playfield never shows less than this many world units vertically; wide views are pillarboxed. */
const val MIN_VISIBLE_HEIGHT = 640f
/** How much more of the sky's height a short view shows while the fiend is after her. */
const val CHASE_PULL_BACK = 360f
/** How much a tall view (one that fits the playfield to its width) pulls back while he is after her, as a share of its scale. */
const val CHASE_ZOOM_OUT = 0.1f

/**
 * Tall (portrait) views are zoomed in a little so the character and targets read better. The view is
 * then narrower than the 760-unit world, so the camera pans sideways to follow her.
 */
const val PORTRAIT_ZOOM = 1.3f
/** At a launcher puzzle an upright view gives up all of [PORTRAIT_ZOOM], and a short one shows this much more height. */
const val PUZZLE_ZOOM_OUT = 1f - 1f / PORTRAIT_ZOOM
const val PUZZLE_PULL_BACK = 560f
/** At a launcher puzzle the view frames her this much lower (a share of its height), to show more of the sky above. */
const val PUZZLE_FOCUS = 0.13f

internal fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

internal fun wrap(v: Float, period: Float): Float = ((v % period) + period) % period

/** Everything the per-frame draw functions share. All coordinates are world units (760 wide). */
internal class Frame(
    val c: GameController, val art: GameArt, val text: TextMeasurer,
    /** Playfield width (760), view height, and the full view width (wider than w when pillarboxed). */
    val w: Float, val h: Float, val fullW: Float, val meters: Float, val night: Float, val ink: Color, val t: Float,
    /** World units from the top of the view to the landing line, and the band at the bottom under the controls. */
    val focusY: Float, val reserve: Float,
    /** Height of the cloud bank along the bottom, and light factors (0..1) for sunset, night and open space. */
    val bank: Float, val warm: Float, val space: Float,
    /** 0..1: how pale text written on the sky is here (it is [ink]); its [halo] is the opposite. */
    val pale: Float = night,
    /** The light on the clouds here (see Depth.kt). */
    val light: Light,
) {
    /** Length of a zone in metres. */
    val zoneMeters = c.run.cfg.zoneLengthMeters.toFloat()
    /**
     * What goes behind text written straight onto the sky, so it reads over any painting: a soft pale
     * edge by day, a dark one at night (the opposite of [ink]). Drawn as offset copies of the same glyphs.
     */
    val halo: Color = mix(Color(0xFFFFFCF2), Color(0xFF0A1028), pale).copy(alpha = 0.6f)
    val cam get() = c.scene.cam
    val cam0X get() = c.scene.camX
    fun sy(y: Float): Float = y - cam + focusY
    /** How far the view is above the start of zone number [slot] of the run, in world units. */
    fun climb(slot: Int): Float = max(0f, -cam - slot * zoneMeters * 10f)
    fun sy(y: Double): Float = sy(y.toFloat())
}

/** Draws one frame of the game into the current DrawScope. */
fun DrawScope.drawGame(c: GameController, art: GameArt, text: TextMeasurer) {
    val w = c.run.cfg.worldWidth.toFloat()
    // Fit the 760-unit playfield to the width, but never show less than MIN_VISIBLE_HEIGHT vertically:
    // in wide views (landscape, desktop) the playfield is centred and the backdrop fills the sides.
    // During a chase the view pulls back, so that the fiend a few levels below her is still in it: a short
    // view by a good deal, a tall one (a phone held upright, which already shows most of that) by a little.
    // At a launcher puzzle it pulls back further: the whole width of the sky, and the trampoline seven levels up.
    val k = min(
        size.width / w * PORTRAIT_ZOOM * (1f - max(CHASE_ZOOM_OUT * c.scene.chaseFrame, PUZZLE_ZOOM_OUT * c.scene.puzzleFrame)),
        size.height / (MIN_VISIBLE_HEIGHT + max(CHASE_PULL_BACK * c.scene.chaseFrame, PUZZLE_PULL_BACK * c.scene.puzzleFrame)),
    )
    if (k <= 0f) return
    val h = size.height / k
    val fullW = size.width / k
    // Left edge of the world in view units: centred when the view is wider (pillarbox), panned when narrower.
    // (Behind a menu in a wide window she stands in the middle of the sky the menu leaves her.)
    val middle = if (c.previewHigh && !c.previewCenterPx.isNaN()) c.previewCenterPx / k else fullW / 2f
    val ox = middle - c.scene.camX
    c.viewWidth = fullW
    // Touch controls cover a band at the bottom; keep the action in the area above it. From square
    // to landscape the playfield is centred with the controls out at the sides, so the band fades away.
    val aspect = size.width / size.height
    val landscape = smooth(1f, 1.9f, aspect)
    val controls = (c.bottomReservePx / k).coerceIn(0f, h * 0.3f)
    val reserve = controls * (1f - landscape)
    // The cloud bank fills the controls band, but its height is capped by screen shape: a fifth of the
    // view in portrait, easing to about a tenth at square and 6% in wide landscape, where the view is short.
    val cap = when {
        aspect <= 0.7f -> 0.2f
        aspect <= 1f -> 0.2f + (0.11f - 0.2f) * ((aspect - 0.7f) / 0.3f)
        else -> 0.11f + (0.06f - 0.11f) * landscape
    }
    val bank = max(controls, 70f).coerceAtMost(h * cap)
    val safeH = h - reserve
    // In the shop she is shown high up, above its panel, so a new colour can be seen at once.
    // Behind the menu and the shop she stands just above the panel the layout reported; the trampoline's
    // frame hangs about 46 units below its mat.
    val focusY = when {
        c.previewHigh && !c.previewLinePx.isNaN() -> c.previewLinePx / k - 46f
        c.previewHigh -> h * 0.27f
        // (a short view, which shows fewer levels, frames her higher still during a chase)
        // (at a launcher puzzle she is framed lower, so that the trampoline eight levels up is clear of the top edge)
        else -> safeH * (FOCUS_LINE - (if (size.height / MIN_VISIBLE_HEIGHT < size.width / w * PORTRAIT_ZOOM) CHASE_FOCUS_SHORT else CHASE_FOCUS) * c.scene.chaseFrame + PUZZLE_FOCUS * c.scene.puzzleFrame)
    }
    c.viewHeight = h
    lettersAt(k, c.viewScale)
    c.viewScale = k
    c.viewOffsetX = ox * k
    c.focusY = focusY
    c.safeHeight = safeH
    val scene = c.scene
    val meters = max(0f, -scene.cam / 10f) // altitude the camera is framing (the best landing)
    // Each zone has its own light (sunset, night, open space); it blends into the next zone's over the
    // last 6% of the zone, in step with the backdrop cross-fade.
    val z = meters / c.run.cfg.zoneLengthMeters.toFloat()
    val slot = z.toInt()
    val here = c.run.zoneIdOfSlot(slot)
    val next = c.run.zoneIdOfSlot(slot + 1)
    val blend = smooth(0.94f, 1f, z - slot)
    val night = ZONE_NIGHT[here] + (ZONE_NIGHT[next] - ZONE_NIGHT[here]) * blend
    val warm = ZONE_WARM[here] + (ZONE_WARM[next] - ZONE_WARM[here]) * blend
    val space = ZONE_SPACE[here] + (ZONE_SPACE[next] - ZONE_SPACE[here]) * blend
    val live = c.run.status != RunStatus.Ready && !c.demo // behind the menus only the scenery and her trampoline show
    // text written on the sky is pale wherever it is dark: at night, and under Jupiter's deep teal sky
    val deep = ZONE_DEEP[here] + (ZONE_DEEP[next] - ZONE_DEEP[here]) * blend
    val pale = max(max(night, deep), if (live) c.scene.air.dark else 0f) // (and in a gale)
    val f = Frame(c, art, text, w, h, fullW, meters, night, mix(Palette.ink, Color(0xFFEAEFFF), pale), scene.time, focusY, reserve, bank, warm, space, pale, lightAt(here, next, z - slot, blend))

    Shrink.scale = k
    withTransform({ scale(k, k, Offset.Zero) }) {
        // Not all at once: every picture together is about 290 MB of textures, more than the graphics engine keeps at
        // a time (an Android phone, some 100 MB) and than some phones' browsers will give a page (see Textures).
        RenderDebug.stage = "warm-up"
        with(Textures) { ready(art, c.run, here, next) }
        RenderDebug.stage = "backdrop"
        if (!RenderDebug.off(RenderDebug.BACKDROP)) drawBackdrops(f) else drawRect(Color(0xFFCFE3D6), Offset.Zero, Size(fullW, h))
        if (RenderDebug.off(RenderDebug.FAIL)) error("test failure")
        RenderDebug.stage = "far clouds"
        if (!RenderDebug.off(RenderDebug.CLOUDS)) drawClouds(f, 0)
        if (!RenderDebug.off(RenderDebug.BACKDROP)) drawForelands(f)
        if (!RenderDebug.off(RenderDebug.CLOUDS)) drawClouds(f, 1)
        RenderDebug.stage = "sights"
        val bare = RenderDebug.off(RenderDebug.WORLD)
        if (!bare) drawSights(f)
        if (live && !bare) drawGaleSky(f)
        if (!bare) withTransform({ translate(ox, 0f) }) {
            RenderDebug.stage = "side walls"
            if (fullW != w && !c.demo) drawSideWalls(f) // (behind a menu there is no playfield to edge)
            RenderDebug.stage = "gates, ribbon"
            if (live) { drawGates(f); drawBestRibbon(f) }
            RenderDebug.stage = "set pieces"
            drawSetPieces(f)
            drawSlingsAndMeteors(f)
            if (live) drawGale(f)
            if (live) drawHail(f)
            RenderDebug.stage = "trampolines"
            if (!RenderDebug.off(RenderDebug.BEDS)) for (b in c.run.platforms) if (!b.ghost) { if (b.type == BedType.Cushion) drawCushion(f, b) else drawBed(f, b) }
            if (!RenderDebug.off(RenderDebug.BEDS)) drawLifts(f)
            if (!RenderDebug.off(RenderDebug.BEDS)) drawSeesaws(f)
            RenderDebug.stage = "pickups and stars"
            if (!RenderDebug.off(RenderDebug.PICKUPS)) { drawPickups(f); if (live) drawStars(f) }
            RenderDebug.stage = "path and trail"
            if (!RenderDebug.off(RenderDebug.TRAIL_PATH)) {
                if (c.showPath && c.run.status == RunStatus.Playing) drawPrediction(f)
                drawTrail(f)
            }
            RenderDebug.stage = "wind"
            drawBreeze(f)
            if (live) drawGaleNear(f)
            RenderDebug.stage = "afterimages"
            drawGhosts(f)
            // The fiend is in the sky with her, behind her; once his net is over her, in front.
            RenderDebug.stage = "the fiend"
            if (live && !RenderDebug.off(RenderDebug.FIEND)) drawFiend(f, front = false)
            RenderDebug.stage = "the ghost"
            if (live) drawRaceGhost(f)
            RenderDebug.stage = "her"
            if (!RenderDebug.off(RenderDebug.PLAYER)) drawPlayer(f)
            drawHoops(f, near = true)
            if (live && !RenderDebug.off(RenderDebug.FIEND)) drawFiend(f, front = true)
            if (live) drawMist(f)
            RenderDebug.stage = "particles and popups"
            if (!RenderDebug.off(RenderDebug.PARTICLES)) { drawParticles(f); drawPopups(f) }
            if (live) drawHailMarks(f)
        }
        RenderDebug.stage = "near clouds and cloud bank"
        if (!RenderDebug.off(RenderDebug.CLOUDS)) { drawClouds(f, 2); drawCloudBank(f) }
        RenderDebug.stage = "screen tint"
        if (!RenderDebug.off(RenderDebug.TINT)) drawScreenTint(f)
        RenderDebug.stage = "speed lines"
        if (!bare) drawSpeedLines(f)
        // The altimeter hugs the visible right edge: the playfield's edge when pillarboxed, the screen's when zoomed.
        RenderDebug.stage = "altimeter"
        if (live && !bare && !RenderDebug.off(RenderDebug.ALTIMETER)) drawAltimeter(f, min(fullW, ox + w) - 22f)
        RenderDebug.stage = "banner"
        if (!bare) { drawBanner(f); drawHailWarning(f) }
        RenderDebug.stage = "done"
    }
    Shrink.scale = 0f
}

// ---------------------------------------------------------------- helpers

/**
 * Draws a picture once, tiny and almost transparent. The graphics card is sent a picture the first time it is drawn;
 * doing that ahead avoids a hitch when it first appears mid-run. (It is drawn at the quality the sprites are, so that
 * the smaller copies of the picture that this needs are made now too.)
 */
private fun DrawScope.prewarm(img: ImageBitmap) {
    if (img.width <= 2) return
    drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset.Zero, IntSize(2, 2), 0.02f, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
}

/**
 * Sends pictures to the graphics card before they are needed. They cannot all be sent at once: that is more than it
 * keeps, so the first would be dropped to make room for the last, and all of them sent again by the next frame.
 * What the zone she is in and the one after it use goes first, then the rest of what a run can meet. Behind the
 * loading screen ([hurry]) many go in a frame; later, one. Without this each picture was sent in the frame that first
 * showed it, and the bigger ones held that frame up.
 */
internal object Textures {
    /** Set while nothing is being played: send as much in a frame as is sensible. */
    var hurry = false
    /** A phone has less memory for pictures, in its browser and in an app: only what is wanted soon is sent ahead there. */
    var sparing = false
    /** Nothing is waiting to be sent for the zone that was drawn last. */
    var idle = false
        private set
    private val sent = HashSet<ImageBitmap>()
    private val waiting = ArrayDeque<ImageBitmap>()
    /** The zones whose pictures have been looked out already (two players can be in two at once), all of one [world]. */
    private val planned = HashSet<Int>()
    private var world = -1

    /** These have just been loaded and are about to be shown. */
    fun arrived(images: List<ImageBitmap>) { waiting.addAll(0, images.filter { it !in sent }); idle = false }
    /** This one is not kept any more. */
    fun dropped(img: ImageBitmap) { sent.remove(img); waiting.remove(img) }

    /** The graphics card has let go of everything (the window changed size: see `Rehearsal`): send it all again. */
    fun forget() { sent.clear(); waiting.clear(); planned.clear(); idle = false }

    fun DrawScope.ready(art: GameArt, run: Run, zone: Int, next: Int) {
        // (in another world everything is sent afresh: by then the graphics engine may have dropped what it used least)
        if (run.worldOfZone(zone) != world) { world = run.worldOfZone(zone); forget() }
        if (planned.add(zone * 100 + next)) plan(art, run, zone, next)
        var pixels = if (hurry) 5_000_000 else 1
        while (pixels > 0) {
            val img = waiting.removeFirstOrNull() ?: break
            if (!sent.add(img)) continue
            prewarm(img)
            for (copy in Shrink.all(img)) prewarm(copy)
            pixels -= img.width * img.height
        }
        idle = waiting.isEmpty()
    }

    private fun plan(art: GameArt, run: Run, zone: Int, next: Int) {
        val worlds = listOf(run.worldOfZone(zone), run.worldOfZone(next)).distinct()
        val want = ArrayList<ImageBitmap>()
        for (z in listOf(zone, next)) want += SkyShelf[z]?.all ?: listOf(art.airs[z])
        for (w in worlds) { want += art.beds[w].values; want += art.brokenBeds[w] }
        want += art.run
        if (!sparing) {
            want += art.sights; want += art.isles
            for (z in art.airs.indices) if (run.worldOfZone(z) == worlds[0]) want += art.airs[z]
        }
        for (z in listOf(zone, next)) want += art.airs[z]
        waiting.addAll(0, want.filter { it !in sent })
    }
}

/** Draws a centre-anchored sprite at world position with a world-unit width. */
internal fun DrawScope.sprite(
    img: ImageBitmap, cx: Float, cy: Float, width: Float, rotation: Float = 0f, flipX: Boolean = false,
    scaleX: Float = 1f, scaleY: Float = 1f, alpha: Float = 1f, colorFilter: ColorFilter? = null, dy: Float = 0f,
) {
    if (img.width <= 2 || alpha <= 0f) return
    val pic = Shrink.of(img, width * max(abs(scaleX), abs(scaleY)))
    val s = width / pic.width
    // (a copy of an odd-sized picture is a hair out of proportion: it is drawn as tall as the picture itself would be)
    val tall = width * img.height / img.width / pic.height
    withTransform({
        translate(cx, cy)
        if (rotation != 0f) rotate(rotation * RAD, Offset.Zero)
        translate(0f, dy)
        scale(s * scaleX * (if (flipX) -1f else 1f), tall * scaleY, Offset.Zero)
        translate(-pic.width / 2f, -pic.height / 2f)
    }) {
        drawImage(
            pic, IntOffset.Zero, IntSize(pic.width, pic.height), IntOffset.Zero, IntSize(pic.width, pic.height),
            alpha, Fill, colorFilter, BlendMode.SrcOver, FilterQuality.Medium,
        )
    }
}

// Radial glows are drawn from a few cached unit-circle brushes (one per colour) instead of
// allocating a new gradient shader for every glow on every frame.
private val glows = Kept<Brush>(40)
private fun glowBrush(color: Color): Brush =
    glows.find(color) ?: glows.keep(color, thing = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset.Zero, 1f))

private val tints = Kept<ColorFilter>(40)
/** Gives a picture [color] by multiplying the two. */
internal fun tinted(color: Color): ColorFilter = tints.find(color) ?: tints.keep(color, thing = ColorFilter.tint(color, BlendMode.Modulate))

/**
 * The sweet spot of a mat, drawn with the origin at the middle of its surface: light [half] as far either way as the mat's
 * best part reaches, thinning out to its ends.
 */
private fun DrawScope.sweetSpot(half: Float, color: Color, alpha: Float) =
    withTransform({ translate(0f, 1.5f); scale(half, half, Offset.Zero) }) { drawOval(glowBrush(color), Offset(-1f, -4f / half), Size(2f, 8f / half), alpha = alpha) }

internal fun DrawScope.glow(x: Float, y: Float, r: Float, color: Color, alpha: Float) {
    if (alpha <= 0f || r <= 0f) return
    withTransform({ translate(x, y); scale(r, r, Offset.Zero) }) { drawCircle(glowBrush(color), 1f, Offset.Zero, alpha = alpha.coerceAtMost(1f)) }
}

// Text layouts are cached per (style, string): labels such as "92 m" are measured once, not every frame.
private class StyleCache(val style: TextStyle) { val layouts = HashMap<String, TextLayoutResult>() }
private val styleCaches = HashMap<Int, StyleCache>()

/** The typeface of everything written in the sky: set by the screen, so that it matches the menus. */
object SkyLettering {
    var family: FontFamily? = null
        set(value) { if (field != value) { field = value; styleCaches.clear() } }
}
private var cachedDensity = 0f
private var cachedFontScale = 0f

/**
 * [text] laid out. An [edge] has a layout of its own beside that of the lettering it goes round: everywhere but on Android a
 * layout is made for one colour, and is worked out afresh whenever it is drawn in another, which was twice a frame for each label.
 */
private fun DrawScope.layout(f: Frame, text: String, sizeWorld: Float, weight: FontWeight, spacing: Float, edge: Boolean = false): TextLayoutResult {
    if (cachedDensity != density || cachedFontScale != fontScale) { styleCaches.clear(); cachedDensity = density; cachedFontScale = fontScale }
    val key = ((sizeWorld * 8).toInt() * 31 * 31 + weight.weight * 31 + (spacing * 8).toInt()) * 2 + if (edge) 1 else 0
    val cache = styleCaches.getOrPut(key) {
        StyleCache(TextStyle(fontFamily = SkyLettering.family, fontSize = sizeWorld.toSp(), fontWeight = weight, letterSpacing = if (spacing == 0f) 0.sp else spacing.toSp()))
    }
    if (cache.layouts.size > 300) cache.layouts.clear()
    return cache.layouts.getOrPut(text) { f.text.measure(text, cache.style, softWrap = false, maxLines = 1) }
}

/** Screen pixels to a world unit for what is written in the sky: those of the view, or nearly. See [lettersAt]. */
private var letters = 1f

/**
 * The view is now [scale], and was [before] a frame ago. While it pulls back for a puzzle or a chase every label would be a little smaller on
 * each frame than on the last, and its letters made anew every time. So lettering goes down in steps of a hundredth until the view is still.
 */
private fun lettersAt(scale: Float, before: Float) {
    val change = abs(scale / before - 1f)
    letters = if (change > 0.00001f && change < 0.05f) exp(round(ln(scale) * 80f) / 80f) else scale
}

/**
 * align: -1 left, 0 centre, 1 right. y is the vertical centre.
 *
 * Performance notes (measured on Android): text is never drawn stroked and never at a per-frame
 * changing scale, because both bypass the glyph cache and caused dropped frames. An "outline" is
 * four offset copies of the same cached glyphs.
 */
internal fun DrawScope.label(
    f: Frame, text: String, x: Float, y: Float, sizeWorld: Float, color: Color, align: Int = 0,
    weight: FontWeight = FontWeight.Bold, spacing: Float = 0f, outline: Color? = null, alpha: Float = 1f,
) {
    if (alpha <= 0f || RenderDebug.off(RenderDebug.TEXT)) return
    // (a change of its colour has the words laid out again: what fades does so in steps too small to see, not on every frame)
    val seen = ceil(alpha * 20f) / 20f
    val layout = layout(f, text, sizeWorld, weight, spacing)
    val step = letters / Shrink.scale
    if (step != 1f) withTransform({ scale(step, step, Offset(x, y)) }) { written(f, text, layout, x, y, sizeWorld, color, align, weight, spacing, outline, seen) }
    else written(f, text, layout, x, y, sizeWorld, color, align, weight, spacing, outline, seen)
}

private fun DrawScope.written(
    f: Frame, text: String, layout: TextLayoutResult, x: Float, y: Float, sizeWorld: Float, color: Color, align: Int,
    weight: FontWeight, spacing: Float, outline: Color?, seen: Float,
) {
    val left = when (align) { -1 -> x; 1 -> x - layout.size.width; else -> x - layout.size.width / 2f }
    val top = y - layout.size.height / 2f
    if (outline != null) {
        val o = sizeWorld * 0.075f
        // four overlapping copies add up, so the edge fades faster than the lettering: fading text must
        // never be left as an outline with nothing inside it
        val edge = seen * seen
        val round = layout(f, text, sizeWorld, weight, spacing, edge = true)
        drawText(round, outline, Offset(left - o, top - o), alpha = edge)
        drawText(round, outline, Offset(left + o, top - o), alpha = edge)
        drawText(round, outline, Offset(left - o, top + o), alpha = edge)
        drawText(round, outline, Offset(left + o, top + o), alpha = edge)
    }
    drawText(layout, color, Offset(left, top), alpha = seen)
}

private val painted = Kept<ImageBitmap>(3)

/**
 * A word whose size changes, [pop] times [sizeWorld], with its middle at ([x], [y]). As lettering it would have new letters made for it at
 * every size it goes through, which is on every frame. So it is painted once, at the size it comes to rest at, and is a picture from then on.
 */
private fun DrawScope.swelling(f: Frame, text: String, x: Float, y: Float, sizeWorld: Float, pop: Float, color: Color, outline: Color, alpha: Float) {
    val k = letters
    if (alpha <= 0f || k <= 0f || RenderDebug.off(RenderDebug.TEXT)) return
    val which = text.hashCode().toLong() shl 32 or (color.toArgb().toLong() and 0xFFFFFFFFL)
    val pic = painted.find(which, k) ?: run {
        val words = layout(f, text, sizeWorld, FontWeight.ExtraBold, 0f).size
        val w = ceil((words.width + sizeWorld * 0.2f) * k).toInt(); val h = ceil((words.height + sizeWorld * 0.2f) * k).toInt()
        val out = ImageBitmap(w, h)
        CanvasDrawScope().draw(this, layoutDirection, Canvas(out), Size(w.toFloat(), h.toFloat())) {
            scale(k, k, Offset.Zero) { written(f, text, layout(f, text, sizeWorld, FontWeight.ExtraBold, 0f), w / k / 2, h / k / 2, sizeWorld, color, 0, FontWeight.ExtraBold, 0f, outline, 1f) }
        }
        painted.keep(which, k, out.settled())
    }
    // (at rest it lies exactly on the screen's pixels, as lettering does, so that it is as sharp)
    val view = Shrink.scale
    val still = pop < 1.005f && k == view
    val s = (if (still) 1f else pop) / k
    fun on(at: Float, size: Int, from: Float) = (at - size * s / 2f).let { if (still) (round(it * view + from) - from) / view else it }
    withTransform({ translate(on(x, pic.width, f.c.viewOffsetX), on(y, pic.height, 0f)); scale(s, s, Offset.Zero) }) { drawImage(pic, alpha = alpha, filterQuality = FilterQuality.Low) }
}

// ---------------------------------------------------------------- background

// Light per zone id (see Worlds in core): how much night, sunset warmth and open space each zone has.
// Earth: Lowlands, Canopy, Drift Gardens (sunset) and Wild Blue (night). Space: Aurora Veil (night), Low Orbit,
// Moonward and Starlit Deep. Then the Moon (space), Mars (two warm zones and its blue dusk), Jupiter (two warm
// zones, one night) and Europa (two bright, one night).
private val ZONE_NIGHT = floatArrayOf(0f, 0f, 0f, 1f, /**/ 1f, 1f, 1f, 1f, /**/ 1f, 1f, 1f, /**/ 0f, 0f, 1f, /**/ 0f, 0f, 1f, /**/ 0f, 0f, 1f)
private val ZONE_WARM = floatArrayOf(0f, 0f, 1f, 0f, /**/ 0f, 0f, 0f, 0f, /**/ 0f, 0f, 0f, /**/ 1f, 1f, 0f, /**/ 1f, 1f, 0f, /**/ 0f, 0f, 0f)
private val ZONE_SPACE = floatArrayOf(0f, 0f, 0f, 0f, /**/ 0f, 1f, 1f, 1f, /**/ 1f, 1f, 1f, /**/ 0f, 0f, 0f, /**/ 0f, 0f, 0f, /**/ 0f, 0f, 0f)
/** Zones that are not night but whose painting is dark where text is written on it: Jupiter's first two, under a deep teal sky. */
private val ZONE_DEEP = floatArrayOf(0f, 0f, 0f, 0f, /**/ 0f, 0f, 0f, 0f, /**/ 0f, 0f, 0f, /**/ 0f, 0f, 0f, /**/ 1f, 1f, 0f, /**/ 0f, 0f, 0f)

/** How dark the sky of zone [zone] is, 0 (day) to 1 (night or open space): for text laid over it outside the game view. */
fun skyDarkness(zone: Int): Float = max(ZONE_NIGHT[zone], ZONE_SPACE[zone])

/** The skies: each goes down slowly behind her through its zone and gives way to the next at the end. */
private fun DrawScope.drawBackdrops(f: Frame) {
    val z = f.meters / f.zoneMeters
    val slot = z.toInt()
    val t = z - slot
    val fade = smooth(0.94f, 1f, t)
    val run = f.c.run
    drawRect(mix(Color(0xFFDCEBDD), Color(0xFF0B1030), f.night), Offset.Zero, Size(f.fullW, f.h))
    fun sky(slot: Int, along: Float, alpha: Float) {
        val zone = run.zoneIdOfSlot(slot)
        SkyShelf.want(zone)
        val cover = SkyShelf.cover(zone, f.t)
        // (until its pictures are in, the same air from a very small one: the land then comes up out of the haze)
        if (cover < 1f) drawAir(f.art.airs[zone], f, along, alpha)
        val sky = SkyShelf[zone]
        if (sky != null) drawAir(sky.air, f, along, alpha * cover)
        drawTwinkle(f, alpha)
        if (sky != null) drawScenery(sky, f, f.climb(slot), along, alpha * cover, SkyPart.Heavens)
        // the moons and the craft in orbit are above all this: behind the land, never before it
        drawFarSights(f, alpha)
        if (sky != null) drawScenery(sky, f, f.climb(slot), along, alpha * cover, SkyPart.Land)
    }
    if (fade < 1f) sky(slot, t, 1f)
    if (fade > 0f) sky(slot + 1, 0f, fade) else if (t > SKY_AHEAD) SkyShelf.want(run.zoneIdOfSlot(slot + 1))
}

/** How far through a zone the next one's sky is asked for. */
private const val SKY_AHEAD = 0.6f

/** The near part of the layered skies (see Depth.kt): what stands in front of the furthest clouds. */
private fun DrawScope.drawForelands(f: Frame) {
    val z = f.meters / f.zoneMeters
    val slot = z.toInt()
    val fade = smooth(0.94f, 1f, z - slot)
    fun near(slot: Int, alpha: Float) {
        val zone = f.c.run.zoneIdOfSlot(slot)
        SkyShelf[zone]?.let { drawScenery(it, f, f.climb(slot), 0f, alpha * SkyShelf.cover(zone, f.t), SkyPart.Front) }
    }
    if (fade < 1f) near(slot, 1f - fade)
    if (fade > 0f) near(slot + 1, fade)
}

/**
 * A drifting cloud: which picture, where, how fast it drifts, and how far off it is. [factor] is how much of the climb it
 * passes by (0 is as far as the sky, 1 is where she is, more is nearer than she is); the further, the more [haze] is over it.
 */
private class CloudSpec(val index: Int, val x: Float, val y: Float, val speed: Float, val factor: Float, val width: Float, val alpha: Float, val haze: Float, val depth: Int)

/** Furthest first. [CloudSpec.depth]: 0 behind the trees of a layered sky, 1 in front of them, 2 nearer than she is. */
private val CLOUDS: List<CloudSpec> = buildList {
    var seed = 4242L
    fun r(): Float { seed = (seed * 1103515245L + 12345L) and 0xFFFFFFFFL; return (seed.toDouble() / 4294967296.0).toFloat() }
    fun drift(slow: Float, more: Float) = (r() * more + slow) * (if (r() < 0.5f) -1 else 1)
    val far = intArrayOf(1, 5, 0, 6, 3); val middling = intArrayOf(3, 1, 5, 2, 0, 6); val nearer = intArrayOf(0, 2, 4, 1, 6)
    // (spread out up the sky by their number, each a little off its place, so that no two sit in a heap)
    for ((k, i) in far.withIndex()) add(CloudSpec(i, r() * 960 - 100, 1700f / far.size * (k + r() * 0.7f), drift(1.5f, 2f), 0.09f, 190 + r() * 90, 0.85f, 0.62f, 0))
    for ((k, i) in middling.withIndex()) add(CloudSpec(i, r() * 960 - 100, 1700f / middling.size * (k + r() * 0.7f), drift(2f, 5f), 0.22f, 200 + r() * 110, 0.92f, 0.36f, 0))
    for ((k, i) in nearer.withIndex()) add(CloudSpec(i, r() * 960 - 100, 1700f / nearer.size * (k + r() * 0.7f), drift(3f, 7f), 0.45f, 260 + r() * 130, 0.95f, 0.12f, 1))
    repeat(3) { add(CloudSpec(5 + it % 2, r() * 960 - 100, r() * 1700, drift(5f, 9f), 1.3f, 460 + r() * 160, 0.3f, 0f, 2)) }
}

private fun DrawScope.drawClouds(f: Frame, depth: Int) {
    val period = max(1700f, f.h + 600f)
    if (f.space >= 1f) return // no weather in open space
    val storm = f.c.scene.air.dark
    val pan = f.cam0X - f.w / 2
    var haze = -1f; var lit: ColorFilter? = null
    for (cl in CLOUDS) {
        if (cl.depth != depth) continue
        val img = f.art.vapour[cl.index]
        val y = wrap(cl.y - f.cam * cl.factor, period) - 250f
        if (y < -200f || y > f.h - f.bank * 0.7f + cl.width * 0.25f) continue // (below that the bank of cloud hides it)
        val x = wrap(cl.x + f.t * cl.speed - pan * cl.factor * 0.8f, f.fullW + 500f) - 250f
        if (haze != cl.haze || lit == null) { haze = cl.haze; lit = f.light.on(haze, 1f - 0.15f * storm) }
        sprite(img, x, y, cl.width, alpha = cl.alpha * (1f - f.night * 0.25f) * (1f - f.space) * (if (depth == 2) 1f - 0.7f * storm else 1f), colorFilter = lit)
    }
}

/**
 * Background life: small things adrift in the air of each zone, and the sights in the sky right now
 * (see Sights.kt), behind the trampolines and a little hazed, so they read as far away. In the two highest zones of Space a shooting star crosses
 * now and then, and in Jupiter's Lightning Reach the clouds flicker.
 */
private fun DrawScope.drawSights(f: Frame) {
    val scene = f.c.scene
    val zone = f.c.run.zoneIdOfSlot((f.meters / f.zoneMeters).toInt())
    if (zone == 6 || zone == 7) drawShootingStar(f)
    if (zone == 16) {
        val spell = (f.t / 4.3f).toInt()
        val q = (f.t - spell * 4.3f) / 0.5f
        if (q < 1f) {
            val flicker = (1f - q) * (0.6f + 0.4f * sin(q * 38f))
            glow(wrap(spell * 271.3f, f.fullW), wrap(spell * 139.9f, f.h * 0.7f) + f.h * 0.1f, 190f, Color(0xFFFFF1D0), 0.22f * flicker)
        }
    }
    drawMotes(f, zone)
    drawSights(f, far = false, 1f)
}

/** The sights a long way off (moons, craft in orbit), as part of the sky she sees at [alpha]. */
private fun DrawScope.drawFarSights(f: Frame, alpha: Float) { if (!RenderDebug.off(RenderDebug.WORLD)) drawSights(f, far = true, alpha) }

private fun DrawScope.drawSights(f: Frame, far: Boolean, alpha: Float) {
    val scene = f.c.scene
    if (alpha <= 0.003f || scene.sights.none { Sights.all[it.id].far == far }) return
    // dimmed and cooled a little in a night sky that still has air; left as painted in open space
    val dusk = f.night * (1f - f.space)
    // and paler with distance, by the colour of the air (there is none in space)
    val tint = mix(Color.White, Color(0xFFAEB8E0), dusk)
    val air = 1f - f.space
    val filter = f.light.distance((if (far) 0.36f else 0.16f) * air, tint)
    // (the moons first: whatever flies is nearer than they are)
    for (moons in listOf(true, false)) for (s in scene.sights) {
        val spec = Sights.all[s.id]
        if (spec.far == far && (spec.life == SightLife.Still) == moons) drawSight(f, s, spec, filter, dusk, alpha)
    }
}

/** Where each bird of a flock of swallows flies, as a share of the flock's width and height from its middle. */
private val FLOCK = floatArrayOf(0.42f, -0.05f, 0.18f, -0.34f, 0.12f, 0.22f, -0.1f, -0.08f, -0.28f, 0.36f, -0.36f, -0.3f, -0.46f, 0.06f)

/**
 * One sight, alive: what it does depends on its [SightLife]. All of it follows from the time and the
 * sight's own phase, so nothing is stored per frame.
 */
private fun DrawScope.drawSight(f: Frame, s: ActiveSight, spec: SightSpec, filter: ColorFilter?, dusk: Float, strength: Float) {
    val img = f.art.sights[s.id]
    val fade = s.fade * strength
    val alpha = (if (spec.far) 0.72f else 0.86f) * fade
    val t = f.t + s.phase
    val dir = if (s.vx < 0f) -1f else 1f
    val flip = spec.faces && s.vx < 0f
    val size = spec.size
    val x = s.x
    val y = s.y
    // some stand on a piece of ground of their own, afloat like the rovers'
    GROUNDS[s.id]?.let { drawStanding(f.art, s.id, it, x, y + sin(t * 0.6f) * 2.5f, size, t, filter, alpha, fade); return }
    when (spec.life) {
        SightLife.Flock, SightLife.Skein -> {
            // Each bird beats its own wings, out of step with the rest, and wanders within the flock.
            // Swallows flutter fast and glide by turns; geese beat slowly and steadily. The flock rides a slow wave.
            val geese = spec.life == SightLife.Skein
            val bird = if (geese) GOOSE else SWALLOW
            val count = if (geese) 9 else 7
            val wide = if (geese) 34f else 26f
            val wave = sin(s.age * 0.55f + s.phase) * 12f
            for (k in 0 until count) {
                var ox: Float
                var oy: Float
                if (geese) {
                    // a V: the leader in front, the others stepping back and out on alternate sides
                    val back = (k + 1) / 2
                    ox = (0.4f - back * 0.2f) * size
                    oy = (if (k % 2 == 0) -1f else 1f) * back * size * 0.085f
                } else {
                    ox = FLOCK[k * 2] * size
                    oy = FLOCK[k * 2 + 1] * size * 0.6f
                }
                ox += sin(t * 0.9f + k * 1.9f) * (if (geese) 2.5f else 5f)
                oy += sin(t * 1.3f + k * 2.3f) * (if (geese) 2f else 4f)
                // how hard this bird is beating right now: a swallow eases into a glide and out again
                val effort = if (geese) 1f else smooth(-0.5f, 0.1f, sin(t * 0.8f + k * 2.1f))
                val beat = t * (if (geese) 15f else 36f) + k * 1.37f
                drawBird(f.art.birds[if (geese) 1 else 0], bird, x + dir * ox, y + oy + wave, wide, beat, effort, flip = flip, filter = haze(dusk))
            }
        }
        SightLife.Soar -> drawHawk(f.art.birds[2], x, y, size, t, s.age * 0.45f + s.phase, flip, haze(dusk))
        SightLife.Kite -> {
            // rocking about its bridle and wandering in a figure of eight
            val rock = sin(t * 1.3f) * 0.14f + sin(t * 3.1f) * 0.04f
            sprite(img, x + sin(t * 0.9f) * 9f, y + sin(t * 1.8f) * 5f, size, rotation = rock, flipX = flip, alpha = alpha, colorFilter = filter)
        }
        SightLife.Swing -> {
            // hanging from its top and swinging like a pendulum: the picture turns about a point near its top edge
            val swing = sin(t * 1.15f) * 0.1f + sin(t * 2.6f) * 0.02f
            val arm = size * 0.36f
            sprite(img, x - sin(swing) * arm, y - arm + cos(swing) * arm, size, rotation = swing, flipX = flip, alpha = alpha, colorFilter = filter)
        }
        SightLife.Pitch -> sprite(img, x, y + sin(t * 0.7f) * 3f, size, rotation = sin(t * 0.45f) * 0.04f, flipX = flip, alpha = alpha, colorFilter = filter)
        SightLife.Bank -> sprite(img, x, y, size, rotation = sin(t * 0.35f) * 0.025f - 0.03f * dir, flipX = flip, alpha = alpha, colorFilter = filter)
        SightLife.Tumble -> {
            // turning slowly, and now and then a panel catches the sun
            sprite(img, x, y, size, rotation = t * spec.spin, flipX = flip, alpha = alpha, colorFilter = filter)
            val glint = sin(t * 0.9f)
            if (glint > 0.94f) glow(x + cos(t * spec.spin) * size * 0.22f, y + sin(t * spec.spin) * size * 0.22f, size * 0.3f, Color.White, (glint - 0.94f) / 0.06f * 0.75f * fade)
        }
        SightLife.Thrust -> {
            // coming down on its engine: the flame under it flickers and it trembles a little
            val flicker = 0.75f + 0.25f * sin(t * 31f) * sin(t * 17f)
            glow(x, y + size * 0.46f, size * 0.3f * flicker, Color(0xFFFFE2A8), 0.55f * flicker * fade)
            sprite(img, x + sin(t * 23f) * 0.5f, y, size, rotation = sin(t * 2.1f) * 0.02f, flipX = flip, alpha = alpha, colorFilter = filter)
        }
        SightLife.Trundle -> {
            // jolting over the ground it drives on, with puffs of dust left behind its wheels
            for (k in 0 until 3) {
                val q = (t * 1.4f + k / 3f) % 1f
                drawCircle(Color(0xFFE9DCC6), 2.5f + q * 5f, Offset(x - dir * (size * 0.34f + q * 16f), y + size * 0.08f - q * 7f), alpha = 0.3f * (1f - q) * fade)
            }
            sprite(img, x, y + abs(sin(t * 5.3f)) * -0.8f, size, rotation = sin(t * 3.1f) * 0.02f + sin(t * 7.7f) * 0.008f, flipX = flip, alpha = alpha, colorFilter = filter)
        }
        SightLife.Whirl -> Unit // (see drawStanding)
        SightLife.Rotor -> {
            // tilted into its flight, under two blurred discs of blades
            val tilt = 0.12f * dir + sin(t * 1.7f) * 0.03f
            sprite(img, x, y + sin(t * 2.2f) * 1.5f, size, rotation = tilt, flipX = flip, alpha = alpha, colorFilter = filter)
            withTransform({ rotate(tilt * RAD, Offset(x, y)) }) {
                for (k in 0 until 2) {
                    val blur = 0.3f + 0.2f * sin(t * 47f + k * 2f)
                    drawOval(Color.White, Offset(x - size * 0.5f, y - size * (0.36f - k * 0.1f) + sin(t * 2.2f) * 1.5f), Size(size, size * 0.07f), alpha = blur * fade)
                }
            }
        }
        SightLife.Spin -> sprite(img, x, y, size, rotation = t * spec.spin, flipX = flip, alpha = alpha, colorFilter = filter)
        SightLife.Shimmer -> {
            // flickering softly, with bright specks streaming off it
            sprite(img, x, y, size, flipX = flip, alpha = alpha * (0.86f + 0.14f * sin(t * 3.3f)), colorFilter = filter)
            for (k in 0 until 6) {
                val q = (t * 0.5f + k / 6f) % 1f
                val across = sin(k * 2.4f) * size * 0.22f * (0.3f + q)
                drawCircle(Color.White, 1.4f, Offset(x + across, y + size * 0.2f - q * size * 0.6f), alpha = 0.7f * sin(q * PI.toFloat()) * fade)
            }
        }
        SightLife.Still -> sprite(img, x, y, size, flipX = flip, alpha = alpha, colorFilter = filter)
    }
}

/**
 * A piece of floating ground and how a sight stands on it: which of [GameArt.isles], how [wide] it is as a share of the sight's
 * own size, the place on it ([x], [y], shares of its picture) where the sight has its foot, and where that foot is in the
 * sight's own picture. [lean] is how far sideways the sight goes on its way up, as a share of its size.
 */
internal class Ground(val isle: Int, val wide: Float, val x: Float, val y: Float, val footX: Float, val footY: Float, val lean: Float = 0f)

/** By the sight's number (Sights.all): the two dust devils and the ice plume. The rovers were painted on theirs. */
internal val GROUNDS = mapOf(16 to Ground(1, 0.85f, 0.52f, 0.24f, 0.45f, 0.965f), 23 to Ground(1, 0.95f, 0.47f, 0.24f, 0.36f, 0.9f, 0.42f), 30 to Ground(0, 1.05f, 0.44f, 0.42f, 0.47f, 0.95f))

/** Sight [id] on its [ground], the two of them about ([cx], [cy]): alive at the time [t], or as a still picture without one. */
internal fun DrawScope.drawStanding(art: GameArt, id: Int, ground: Ground, cx: Float, cy: Float, size: Float, t: Float?, filter: ColorFilter?, alpha: Float, fade: Float) {
    val isle = art.isles[ground.isle]; val img = art.sights[id]
    val wide = size * ground.wide; val tall = wide * isle.height / isle.width
    val foot = cy + (size * ground.footY - tall * (1f - ground.y)) / 2
    sprite(isle, cx + (0.5f - ground.x) * wide, foot + (0.5f - ground.y) * tall, wide, alpha = alpha, colorFilter = filter)
    val x = cx + (0.5f - ground.footX) * size; val y = foot + (0.5f - ground.footY) * size
    if (t == null) { sprite(img, x, y, size, alpha = alpha, colorFilter = filter); return }
    if (Sights.all[id].life == SightLife.Whirl) {
        // twisting and leaning about its foot, with dust spiralling up it
        withTransform({
            translate(cx, foot); rotate(sin(t * 0.7f) * 0.07f * RAD, Offset.Zero); scale(0.88f + 0.12f * sin(t * 2.6f), 1f + 0.03f * sin(t * 1.9f), Offset.Zero); translate(-cx, -foot)
        }) { sprite(img, x, y, size, alpha = alpha, colorFilter = filter) }
        for (k in 0 until 7) {
            val q = (t * 0.4f + k / 7f) % 1f
            val turn = t * 5f + k * 0.9f
            drawCircle(Color(0xFFE9C79A), 1.6f, Offset(cx + q * ground.lean * size + sin(turn) * size * (0.06f + 0.2f * q), foot - q * size * 0.9f), alpha = 0.6f * sin(q * PI.toFloat()) * fade)
        }
    } else {
        // bursting out of the ice: it swells and sinks a little, with bright specks thrown up
        withTransform({ scale(1f + 0.025f * sin(t * 2.3f), 1f + 0.05f * sin(t * 1.7f), Offset(cx, foot)) }) { sprite(img, x, y, size, alpha = alpha * (0.9f + 0.1f * sin(t * 3.3f)), colorFilter = filter) }
        for (k in 0 until 8) {
            val q = (t * 0.6f + k / 8f) % 1f
            drawCircle(Color.White, 1.3f, Offset(cx + sin(k * 2.4f) * size * 0.32f * q, foot - size * 0.1f - (1.7f * q - 0.75f * q * q) * size * 0.85f), alpha = 0.75f * sin(q * PI.toFloat()) * fade)
        }
    }
}

/**
 * A bank of foreground cloud along the bottom edge. On touch devices in portrait it fills the band
 * behind the controls, so the playfield appears to rise out of the clouds instead of running under
 * your thumbs. Its height is [Frame.bank]: capped at a fifth of the view and shrinking from square to
 * landscape. The clouds are sized from that height, so they never tower over a short band.
 */
private val bankHazes = Kept<Brush>(3)
private fun DrawScope.drawCloudBank(f: Frame) {
    val band = f.bank
    val dark = 1f - 0.28f * f.c.scene.air.dark // (it is dimmer under a gale)
    fun lit(c: Color) = Color(c.red * dark, c.green * dark, c.blue * dark)
    // soft haze so nothing shows through between the clouds
    val haze = lit(mix(f.light.air, f.light.dim, 0.12f))
    val brush = bankHazes.find(haze) ?: bankHazes.keep(haze, thing = Brush.verticalGradient(0f to haze.copy(alpha = 0f), 0.55f to haze.copy(alpha = 0.7f), 1f to haze.copy(alpha = 0.95f), startY = 0f, endY = 1f))
    withTransform({ translate(0f, f.h - band * 1.25f); scale(1f, band * 1.25f, Offset.Zero) }) { drawRect(brush, Offset.Zero, Size(f.fullW, 1f)) }
    val drift = f.cam * 0.05f // a little parallax as the camera climbs
    val pan = f.cam0X - f.w / 2
    // rows from the back to the front: each lower, bigger and clearer than the one behind it, and quicker to pass as the view pans
    for (row in (if (band < 60f) 2 else if (band < 90f) 1 else 0)..2) {
        val width = max(band * BANK_WIDTH[row], 210f + 40f * row) // (a short bank is the tops of clouds as big as any)
        val spacing = width * (if (band < 90f) 0.66f else 0.56f)
        val count = ((f.fullW + width * 2f) / spacing).toInt() + 1
        val span = count * spacing
        val centre = f.h - band * BANK_HEIGHT[row] + (width - band * BANK_WIDTH[row]) * 0.17f
        val light = f.light.on(BANK_HAZE[row], dark)
        for (n in 0 until count) {
            val x = wrap(n * spacing + f.t * BANK_SPEED[row] + drift * (row + 1) - pan * (0.35f + 0.3f * row) + row * spacing * 0.37f, span) - width
            val y = centre + sin(f.t * 0.35f + n * 1.7f + row) * band * 0.02f
            sprite(f.art.heaps[(n + row * 2) % f.art.heaps.size], x, y, width, alpha = 0.98f, colorFilter = light)
        }
    }
}

// the rows of the cloud bank, back to front: how wide a heap is and how high its middle stands, as shares of the bank's height
private val BANK_WIDTH = floatArrayOf(1.7f, 2.1f, 2.6f)
private val BANK_HEIGHT = floatArrayOf(0.80f, 0.52f, 0.12f)
private val BANK_HAZE = floatArrayOf(0.42f, 0.2f, 0f)
private val BANK_SPEED = floatArrayOf(3f, 5f, -7f)

// ---------------------------------------------------------------- lines in world space



/**
 * Set pieces, where the trampolines stop: the rising air of a thermal (a pale column with streaks
 * climbing through it), the hot air balloons of a balloon field and the hoops of a hoop run. Their
 * cloud cushions are drawn with the trampolines, by [drawCushion].
 */
private fun DrawScope.drawSetPieces(f: Frame) {
    val run = f.c.run
    val gap = run.cfg.gap.toFloat()
    for (b in run.platforms) {
        if (!b.ghost) continue
        val piece = run.pieceAt(b.i)
        if (piece < 0 || run.pieceKind(piece) != SetPiece.Thermal || b.i != run.pieceFirstLevel(piece)) continue
        val bottom = f.sy(-b.i * gap)
        val height = (run.pieceLevels(piece) - 1) * gap // the air rises as far as the cushion
        val top = bottom - height
        if (bottom < -20f || top > f.h + 20f) continue
        drawRisingAir(f, bottom, top, b.i)
        label(f, "THERMAL · RISING AIR", f.w / 2, bottom - 14f, 9.5f, f.ink.copy(alpha = 0.85f), weight = FontWeight.ExtraBold, spacing = 1.6f, outline = f.halo)
    }
    // Hot air balloons. The painting's round envelope is the circle she bounces off (HOTAIR in
    // art/build.mjs): scale the sprite so that circle has the balloon's radius, centred on the balloon.
    val scene = f.c.scene
    val art = f.art.hotAir
    val unit = run.cfg.balloonRadius.toFloat() / HOTAIR_R // world units per sprite pixel
    for (bl in run.balloons) {
        val y0 = f.sy(bl.y)
        if (y0 < -110f || y0 > f.h + 70f) continue
        val n = (bl.level * 7 + (bl.x / 220).toInt() * 3) % art.size
        val img = art[n]
        val phase = bl.level * 1.7f + n
        var x = bl.x.toFloat()
        var y = y0
        var tilt = sin(f.t * 0.6f + phase) * 0.025f
        var sx = 1f
        var sy = 1f
        y += sin(f.t * 0.9f + phase) * 2.5f
        val key = scene.balloonKey(bl.x, bl.level)
        var alpha = 1f
        // her feet press its top in before it bursts
        val dent = scene.give(Under.Balloon, key).coerceAtLeast(0f)
        if (!bl.popped) { y += dent * 0.4f; sy = 1f - dent * 0.6f / HOTAIR_R / unit; sx = 1f + dent * 0.004f }
        if (bl.popped) {
            // Popped: she bounced on it. The envelope bursts and what is left sags, tips
            // away from the side she hit and drops out of the sky.
            val hit = scene.balloonHits[key] ?: continue
            if (hit >= POP_FALL) continue
            val q = hit / POP_FALL
            val side = scene.balloonSide[key] ?: 0f
            y += 4f + 12f * min(1f, hit / 0.06f) + 330f * q * q
            sx = 1.03f - 0.25f * min(1f, hit / 0.1f)
            sy = 0.88f - 0.28f * min(1f, hit / 0.1f)
            tilt = -side * 0.5f * q + (if (side == 0f) 0.2f * q else 0f)
            alpha = 1f - q * q
        }
        withTransform({ translate(x, y); if (tilt != 0f) rotate(tilt * RAD, Offset.Zero); scale(sx, sy, Offset.Zero) }) {
            sprite(img, 0f, (img.height / 2f - HOTAIR_CY) * unit, img.width * unit, alpha = alpha)
        }
    }
    drawHoops(f, near = false)
}

/**
 * A meteor's tail, drawn once in a box one unit wide and one long, hanging up from its head at the
 * origin: full width where it leaves the rock, drawn in to a point. Turned and stretched when used.
 */
internal val TAIL = Path().apply {
    moveTo(-0.5f, 0f)
    cubicTo(-0.44f, -0.34f, -0.13f, -0.78f, 0f, -1f)
    cubicTo(0.13f, -0.78f, 0.44f, -0.34f, 0.5f, 0f)
    close()
}
/** A tail is brightest at the rock and thins to nothing at its tip. */
internal val TAIL_FADE = Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color(0x99FFFFFF), 1f to Color.White, startY = -1f, endY = 0f)
/** The colour of the tail of each meteor picture: pale stone, ember, rust, ice. */
internal val TAIL_TINT = listOf(Color(0xFFFFF3DC), Color(0xFFFFC27A), Color(0xFFFFB78C), Color(0xFFCFEFFF)).map { ColorFilter.tint(it, BlendMode.Modulate) }

/** The share of a meteor picture's width that is its trampoline (art/build.mjs), and which picture each world uses. */
private const val METEOR_MAT_SHARE = 0.71f
internal val METEOR_ART = intArrayOf(1, 1, 0, 2, 0, 3)
/** Which body of the slingshot runs each world uses: Space has the spare. */
private val SLING_ART = intArrayOf(0, 5, 1, 2, 3, 4)

// ---------------------------------------------------------------- hail

/** The streak behind a falling hailstone in each world. */
private val HAIL_STREAK = listOf(Color.White, Color.White, Color(0xFFE6E7EC), Color(0xFFFFD0AE), Color(0xFFFFF2D2), Color(0xFFCBF4FA))
/** That streak as a row of places from the stone up to its tip, in the shape and the fading of a meteor's [TAIL]: how far up each is, how wide to either side, and how solid. */
private const val STREAK_ROWS = 7
private val STREAK_UP = FloatArray(STREAK_ROWS) { val u = it / (STREAK_ROWS - 1f); val v = 1 - u; 3 * v * v * u * 0.34f + 3 * v * u * u * 0.78f + u * u * u }
private val STREAK_WIDE = FloatArray(STREAK_ROWS) { val u = it / (STREAK_ROWS - 1f); val v = 1 - u; v * v * v * 0.5f + 3 * v * v * u * 0.44f + 3 * v * u * u * 0.13f }
private val STREAK_SOLID = FloatArray(STREAK_ROWS) { val p = 1 - STREAK_UP[it]; if (p < 0.55f) p / 0.55f * 0.6f else 0.6f + (p - 0.55f) / 0.45f * 0.4f }

/**
 * The hail: small stones tumbling straight down, each with a short pale streak above it. They come out of the
 * storm's cloud, forming as they do, and sink into the one at its foot; both are drawn over them. Behind them, far off, fine hail
 * falls that is only scenery: thin, faint and small, so that it is never taken for a stone.
 */
private fun DrawScope.drawHail(f: Frame) {
    val run = f.c.run
    val span = run.hail ?: return
    val gap = run.cfg.gap.toFloat()
    val sky = -span.top * gap
    val floor = -span.floor * gap
    val sink = run.cfg.meteorSink.toFloat()
    val world = run.worldAt(span.top - 1) % HAIL_STREAK.size
    val speed = run.hailSpeed(span).toFloat()
    val high = max(-20f, f.sy(sky) + 60f)
    val low = min(f.h + 20f, f.sy(floor))
    if (low > high) for (i in 0 until 34) {
        val y = wrap(i * 173f + f.t * speed * (0.9f + (i % 4) * 0.12f) - f.cam * 0.6f, f.h + 60f) - 30f
        if (y < high || y > low) continue
        val x = wrap(i * 89.7f + 13f, f.w)
        val len = 9f + (i * 7) % 9
        Ribbons.open(Color.White)
        Ribbons.row(x, y - len - 0.4f, 1f, 0f, -0.65f, 0.65f, 0.32f); Ribbons.row(x, y + 0.4f, 1f, 0f, -0.65f, 0.65f, 0.32f)
        Ribbons.close()
    }
    val long = 34f + speed * 0.16f
    /** Every stone in view, with the breath of cold it forms in and its streak, or [itself]. */
    fun stones(itself: Boolean) { for (n in run.hailstones(span, run.time)) {
        if (run.hailBroken(n)) continue
        val wy = run.hailY(span, n, run.time).toFloat()
        val y = f.sy(wy)
        if (y < -40f || y > f.h + 120f) continue
        // forming, it is a pale ghost in a breath of cold air, and grows; it turns solid as it can first hit her
        val formed = run.hailFormed(span, wy.toDouble()).toFloat()
        val solid = smooth(0.8f, 1f, formed)
        val seen = smooth(0f, 0.3f, formed)
        val alpha = seen * (0.34f + 0.66f * solid) * ((floor + sink - wy) / (sink + 30f)).coerceIn(0f, 1f)
        if (alpha <= 0.01f) continue
        val x = run.hailX(span, n).toFloat()
        val r = run.hailRadius(span, n).toFloat() * (0.6f + 0.4f * formed)
        if (itself) { sprite(f.art.hail[world * 2 + n % 2], x, y, r * 2.2f, rotation = n * 2.4f + f.t * (if (n % 3 == 0) -2.2f else 1.8f), alpha = alpha); continue }
        if (solid < 1f) glow(x, y, r * 2.4f, Color.White, 0.3f * seen * (1f - solid))
        if (solid <= 0f) continue
        Ribbons.open(HAIL_STREAK[world])
        for (i in 0 until STREAK_ROWS) { val wide = STREAK_WIDE[i] * r * 1.7f; Ribbons.row(x, y - STREAK_UP[i] * long, 1f, 0f, -wide, wide, STREAK_SOLID[i] * 0.6f * alpha * solid) }
        Ribbons.close()
    } }
    // (the streaks, and the fine hail, go to the graphics card in one piece)
    stones(itself = false)
    Ribbons.draw(this)
    stones(itself = true)
}

/** Where hail is about to come down into the view: a small mark at the top edge over each stone, brighter as it nears. */
private fun DrawScope.drawHailMarks(f: Frame) {
    val run = f.c.run
    val span = run.hail ?: return
    if (run.status != RunStatus.Playing || f.c.scene.mist > 0.5f) return
    // (until the view has risen clear of the cloud the hail sinks into, none of it can come down into view)
    if (f.sy(-span.floor * run.cfg.gap) < HAIL_MARK_CLEAR) return
    val lead = run.hailSpeed(span).toFloat() * HAIL_MARK_LEAD
    // (in an upright view the height, the buttons and the Dash's clock are over the top of the sky: the marks hang under them)
    val top = if (f.fullW > f.w * 1.25f) HAIL_MARK_TOP else (f.c.topInsetPx + (if (f.c.race != null) 106 else 60).dp.toPx()) / f.c.viewScale
    for (n in run.hailstones(span, run.time)) {
        if (run.hailBroken(n)) continue
        val y = f.sy(run.hailY(span, n, run.time)) + run.hailRadius(span, n).toFloat()
        if (y > 0f || y < -lead) continue
        val near = 1f + y / lead // 0 when it is first marked, 1 as it comes into view
        val x = run.hailX(span, n).toFloat()
        val s = 6f + 5f * near
        withTransform({ translate(x, top); scale(s, s, Offset.Zero) }) {
            drawPath(HAIL_MARK, Palette.ink, alpha = 0.55f * smooth(0f, 0.3f, near), style = HAIL_MARK_EDGE)
            drawPath(HAIL_MARK, Color.White, alpha = 0.35f + 0.65f * near)
        }
    }
}
private val HAIL_MARK = Path().apply { moveTo(-1f, -0.7f); lineTo(1f, -0.7f); lineTo(0f, 0.8f); close() }
private val HAIL_MARK_EDGE = Stroke(0.5f, join = androidx.compose.ui.graphics.StrokeJoin.Round)
/** How long before a hailstone comes into view its mark shows, in seconds, and how far below the top edge the marks are. */
private const val HAIL_MARK_LEAD = 0.9f
private const val HAIL_MARK_TOP = 12f
/** How far the storm's lower cloud must be below the top edge before anything is marked. */
private const val HAIL_MARK_CLEAR = 90f

/**
 * The mist over her in a thermal while it hails: the rising air gathers it into a short, low curve above her, and
 * hail breaks on it. It is three painted wisps that fade into one another as each swells, drifts up a little and
 * thins away, so that it is always moving and never has an edge.
 */
private fun DrawScope.drawMist(f: Frame) {
    val scene = f.c.scene
    val a = scene.mist
    if (a <= 0.02f) return
    val t = f.t
    val x = scene.displayX
    val y = f.sy(scene.displayY) - MIST_OVER
    // (it leans a little against the way she is carried, as smoke would)
    val lean = (-f.c.run.player.vx.toFloat() / 2600f).coerceIn(-0.14f, 0.14f)
    val art = f.art.mist
    for (k in 0 until MIST_LAYERS) {
        val q = wrap(t * 0.38f + k.toFloat() / MIST_LAYERS, 1f)
        val body = sin(q * PI.toFloat())
        sprite(
            art[k % art.size], x + sin(t * 0.9f + k * 2.1f) * 5f + lean * 60f, y + 9f - 18f * q, MIST_WIDTH * (0.82f + 0.3f * q),
            rotation = lean + sin(t * 0.6f + k * 1.7f) * 0.05f, flipX = k % 2 == 1, scaleY = 1.1f + 0.35f * q, alpha = a * body * MIST_THICK,
        )
    }
}
/** How far above her middle the mist hangs, how wide it is, and how it is laid: so many wisps at a time, each this thick. */
private const val MIST_OVER = 40f
private const val MIST_WIDTH = 158f
private const val MIST_LAYERS = 5
private const val MIST_THICK = 0.95f

private val SLING_RING = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 14f)))

/**
 * Slingshot bodies and meteors. A body shows the reach within which it catches her as a slowly
 * turning dashed ring. While she swings round one, a line ties her to it, a gold arc round the body
 * fills as she winds up, and dots lead from her the way she would fly if she let go now.
 */
private fun DrawScope.drawSlingsAndMeteors(f: Frame) {
    val run = f.c.run
    val cfg = run.cfg
    val scene = f.c.scene
    val gap = cfg.gap.toFloat()
    // a label at the foot of a slingshot run
    for (b in run.platforms) {
        val piece = run.pieceAt(b.i)
        if (piece < 0 || b.i != run.pieceFirstLevel(piece)) continue
        if (run.pieceKind(piece) != SetPiece.Slings) continue
        val y = f.sy(-b.i * gap)
        if (y < -40f || y > f.h + 40f) continue
        label(f, "SLINGSHOTS · HOLD, THEN LET GO", f.w / 2, y - 14f, 9.5f, f.ink.copy(alpha = 0.75f), weight = FontWeight.ExtraBold, spacing = 1.6f)
    }

    // Meteors: the middle of the picture is the mat's surface line. They come out of the cushion's
    // cloud at the top and sink into the cloud of the cushion at the foot (which is drawn over them,
    // with the trampolines), fading as they go under.
    val now = run.time
    val sink = cfg.meteorSink.toFloat()
    for (pass in 0..1) for (m in run.meteors) {
        val my = m.y(now).toFloat()
        var y = f.sy(my)
        if (y < -60f || y > f.h + 200f) continue
        val x = m.x(now).toFloat()
        val top = m.top.toFloat()
        val floor = m.floor.toFloat()
        val alpha = min(1f, (my - top) / 70f).coerceAtLeast(0f) * ((floor + sink - my) / (sink + 30f)).coerceIn(0f, 1f)
        if (alpha <= 0.01f) continue
        // drawn smaller than it plays, so the edge of the painted mat is safely inside what counts
        val width = m.w.toFloat() / METEOR_MAT_SHARE * 0.86f
        val kind = METEOR_ART[run.worldAt(m.level - 1) % METEOR_ART.size]
        // The blaze of its fall, back along the slant it is on (turning over when it rebounds off a wall); the faster the
        // rock, the longer. All of them are drawn before any rock, so that no fire hides a mat.
        val lean = -kotlin.math.atan((m.heading(now) * abs(m.slope)).toFloat()) * RAD
        if (pass == 0) {
            withTransform({ translate(x, y + width * 0.33f); rotate(lean, Offset.Zero) }) { drawTail(f, kind, width, min(1.3f, 0.6f + m.speed.toFloat() * 0.0075f), m.offset.toFloat(), alpha) }
            continue
        }
        // it dips under her and comes back
        val key = scene.rockKey(m)
        y += scene.give(Under.Rock, key)
        sprite(f.art.meteors[kind], x, y, width, rotation = scene.tip(Under.Rock, key, x, m.w.toFloat() / 2), alpha = alpha)
        withTransform({ translate(x, y + width * 0.33f); rotate(lean, Offset.Zero) }) { drawBow(f, kind, width, m.offset.toFloat(), alpha) }
        withTransform({ translate(x, y) }) { herShadow(scene.displayX - x, y - f.sy(scene.displayY) - HER_FEET, m.w.toFloat() / 2, 0.55f * alpha) }
    }

    // Slingshot bodies
    val reach = cfg.slingCatch.toFloat()
    val body = 64f // the body's width: she swings well clear of it, reaching in toward it
    val held = run.orbitSling
    for (s in run.slings) {
        val y = f.sy(s.y)
        if (y < -110f || y > f.h + 110f) continue
        val x = s.x.toFloat()
        val mine = s === held
        val resting = s.cool > 0.0 && !mine
        val phase = x * 0.02f
        glow(x, y, reach * 0.9f, Color(0xFFBFEFF2), if (mine) 0.2f else 0.1f)
        withTransform({ rotate(f.t * 14f + phase * 40f, Offset(x, y)) }) {
            drawCircle(Color.White, reach, Offset(x, y), alpha = if (resting) 0.12f else if (mine) 0.5f else 0.32f, style = SLING_RING)
        }
        sprite(f.art.slings[SLING_ART[run.worldAt(s.level)]], x, y, body, rotation = sin(f.t * 0.5f + phase) * 0.08f, alpha = if (resting) 0.75f else 1f)
        if (!mine) continue
        val px = scene.displayX
        val py = f.sy(scene.displayY)
        drawLine(Color.White, Offset(x, y), Offset(px, py), 1.6f, StrokeCap.Round, alpha = 0.55f)
        // wound up: a gold arc round the body, filling clockwise from the top
        val wind = run.orbitWind.toFloat()
        val r = body / 2 + 9f
        drawArc(Color.White, 0f, 360f, false, Offset(x - r, y - r), Size(r * 2, r * 2), alpha = 0.22f, style = Stroke(4f))
        if (wind > 0f) drawArc(Color(0xFFFFC857), -90f, 360f * wind, false, Offset(x - r, y - r), Size(r * 2, r * 2), style = Stroke(4f, cap = StrokeCap.Round))
        // her grip is about to give out: the ring blinks
        val left = (cfg.slingGrip - run.orbitTime).toFloat()
        if (left < 2f) drawCircle(Color(0xFFE2703A), reach, Offset(x, y), alpha = 0.35f * (0.5f + 0.5f * sin(f.t * 14f)), style = Stroke(2f))
        // where she would fly if she let go now: a few dots along the start of that flight
        val speed = run.slingFling(s.level, run.orbitWind).toFloat()
        val a = run.orbitAngle.toFloat()
        val vx = -sin(a) * run.orbitDir * speed
        val vy0 = cos(a) * run.orbitDir * speed
        val g = (cfg.gravity * cfg.worlds[run.worldAt(s.level)].gravity).toFloat()
        for (k in 1..6) {
            val t = k * 0.07f
            drawCircle(Color.White, 3.4f - k * 0.3f, Offset(px + vx * t, py + vy0 * t + 0.5f * g * t * t), alpha = 0.85f - k * 0.1f)
        }
    }
}

/**
 * The launcher puzzles: on the cloud, three trampolines each riding a puff of cloud, and beside each a
 * spring launcher. A launcher is made of cloud and belongs to the
 * cloud floor it grows out of: a mound, a coil of cloud and a cushion with a gold chevron, lit like the
 * clouds round it, with a tuft of the floor drawn across its foot. One that is ready glows; while its
 * trampoline is in the air it is flat and dim. A dotted line over a resting trampoline shows how high
 * it goes (they all go to the same height).
 */
private fun DrawScope.drawLifts(f: Frame) {
    val run = f.c.run
    val cfg = run.cfg
    val scene = f.c.scene
    val gap = cfg.gap.toFloat()
    val rest = cfg.liftRest.toFloat()
    val padH = cfg.liftPadHeight.toFloat()
    val tint = mix(mix(mix(Color.White, Color(0xFFFFE2CC), f.warm), Color(0xFF7C8AC4), f.night), Color(0xFF8E86C8), f.space)
    val lit = f.light.on(0f)
    val cloudFilter = if (f.warm > 0.02f || f.night > 0.02f || f.space > 0.02f) tinted(tint) else null
    val spentFilter = tinted(mix(tint, Color(0xFF9AA0BA), 0.4f))
    val spentLight = f.light.on(0f, 0.9f)
    val shade = mix(Color(0xFF7C86B4), Color(0xFF2A2F55), max(f.night, f.space))
    for (l in run.lifts) {
        val plane = -l.level * gap
        if (f.sy(plane) < -80f || f.sy(plane - l.top.toFloat()) > f.h + 120f) continue
        val key = scene.liftKey(l.level, l.k)
        val x = l.x.toFloat()
        val h = (l.prevH + (l.h - l.prevH) * f.c.alpha).toFloat()
        val up = l.t >= 0
        val world = run.worldAt(l.level)
        val pulse = 0.5f + 0.5f * sin(f.t * 2.4f + l.k * 2.1f)

        // how high it goes: a dotted line and a faint bar, while it rests
        if (!up) {
            val topY = f.sy(plane - l.top.toFloat())
            var yy = f.sy(plane - rest) - 26f
            while (yy > topY + 6f) {
                drawCircle(Color.White, 2.2f, Offset(x, yy - (f.t * 22f) % 16f), alpha = 0.42f)
                yy -= 16f
            }
            drawLine(Color.White, Offset(x - l.w.toFloat() * 0.36f, topY), Offset(x + l.w.toFloat() * 0.36f, topY), 3f, StrokeCap.Round, alpha = 0.34f + 0.14f * pulse)
        }

        // the launcher: mound, coil and cushion; the cushion dips under her and springs back, and sits
        // flat while its trampoline is away
        val px = l.padX.toFloat()
        val spent = if (up) min(1f, l.t.toFloat() / 0.15f) else 0f
        val dip = scene.give(Under.Pad, key) + 5f * spent
        val filter = if (up) spentFilter else cloudFilter
        val plateW = cfg.liftPadWidth.toFloat() * 1.42f
        val plateH = plateW / LAUNCHER_PLATE
        // (her feet come down a little way into the cushion's puffy top)
        val plateTop = f.sy(plane - padH) - 7f + dip
        val baseW = cfg.liftPadWidth.toFloat() * 1.35f
        val baseH = baseW / LAUNCHER_BASE
        val baseY = f.sy(plane) + 1f
        // a soft shadow behind it, so that white on white it still has an outline
        softShade(px, (plateTop + plateH * 0.25f + baseY) / 2f + baseH * 0.1f, plateW * 0.72f, (baseY - plateTop) * 0.78f, shade, 0.4f - 0.16f * max(f.night, f.space))
        val cloud = if (up) spentLight else lit
        sprite(f.art.air.launcherBase, px, baseY, baseW, colorFilter = cloud)
        val coilTop = plateTop + plateH * 0.62f
        val coilH = max(5f, baseY - baseH * 0.18f - coilTop)
        val coil = f.art.air.launcherSpring
        if (coil.width > 2) withTransform({ translate(px, coilTop); scale(27f / coil.width, coilH / coil.height, Offset.Zero); translate(-coil.width / 2f, 0f) }) {
            drawImage(coil, IntOffset.Zero, IntSize(coil.width, coil.height), IntOffset.Zero, IntSize(coil.width, coil.height), 1f, Fill, cloud, BlendMode.SrcOver, FilterQuality.Medium)
        }
        if (!up) glow(px, plateTop + plateH * 0.5f, plateW * 0.8f, Palette.gold, 0.26f + 0.16f * pulse)
        for (part in 0..1) sprite(if (part == 0) f.art.air.launcherPlate else f.art.air.launcherGold, px, plateTop + plateH / 2, plateW, scaleY = 1f - 0.14f * spent, colorFilter = if (part == 0) cloud else filter)
        // ready: a gold arrow floats over it
        if (!up) {
            val ay = plateTop - 15f - 3f * sin(f.t * 3.2f + l.k * 1.3f)
            Ribbons.chevron(px, ay - 3f, 11f, 11f, 7.5f, Color(0xFF8A5A12), 0.55f)
            Ribbons.chevron(px, ay - 3f, 11f, 11f, 4.5f, Palette.gold, 1f)
            Ribbons.draw(this)
        }
        // a tuft of the cloud floor across its foot, so that it stands in the cloud, not on it
        sprite(f.art.vapour[3], px, baseY + baseH * 0.78f, baseW * 1.4f, alpha = 0.96f, colorFilter = lit)

        // the trampoline on its puff of cloud; it dips under her like any mat
        val y = f.sy(plane - h)
        val bob = if (!up) 0f else sin(f.t * 2.2f + l.k * 1.7f) * 1.5f
        val give = scene.give(Under.Lift, key)
        val width = l.w.toFloat() * BED_SPRITE_SCALE
        val kind = BedType.Normal
        val light = bedGlow(kind)
        sprite(f.art.heaps[if (l.k % 2 == 0) 1 else 3], x, y + 30f + bob + give * 0.7f, l.w.toFloat() * 1.6f, alpha = 0.97f, colorFilter = lit)
        withTransform({ translate(x, y + bob + give); rotate(scene.tip(Under.Lift, key, x, l.w.toFloat() / 2) * RAD, Offset.Zero) }) {
            withTransform({ translate(0f, width * 0.2f); scale(1f, 0.3f, Offset.Zero) }) { glow(0f, 0f, width * 0.5f, light, 0.22f + pulse * 0.12f) }
            sprite(f.art.beds[world].getValue(kind), 0f, 0f, width, scaleX = 1f + give * 0.002f, scaleY = 1f - give * 0.005f)
            val hw = l.w.toFloat() * cfg.perfectFraction.toFloat()
            sweetSpot(hw, light, 0.3f + pulse * 0.12f)
        }
    }
}

/** A soft shadow with no edge behind something, [rx] by [ry] from its middle to where it has gone. */
private fun DrawScope.softShade(x: Float, y: Float, rx: Float, ry: Float, color: Color, alpha: Float) =
    withTransform({ translate(x, y); scale(1f, ry / rx, Offset.Zero) }) { glow(0f, 0f, rx, color, alpha) }

/** The launcher's cushion and mound as painted: width against height (printed by art/build.mjs). */
/**
 * The lightning of a charged bounce, crawling over her at ([x], [y]). The arcs are painted (real
 * discharges, cut by art/build.mjs from `charge_arcs`). A few are alive at once, more with more
 * [charges]. Most are small and sit off her middle, at a shoulder, a hip or an ankle, each turned its own
 * way, so that together they are broken and uneven; now and then one is a long one that wraps her. Each
 * strikes at full brightness, dies away within a quarter of a second, and part-way through relights one
 * half of itself (the second stroke of a real flash) while the other half goes on fading; the next one
 * in its place is another arc somewhere else. Brightness is worked out from the clock every frame, so it
 * is as smooth as the display, and nothing is remembered or allocated. Each arc is drawn as it is, which
 * gives it an amber edge against a pale sky, and again added as light, which burns its core white (less
 * of that at night, where the fine forks would drown in it). The call with [front] false draws the arcs
 * behind her and a small warm light on the air; the other draws the arcs in front of her.
 */
private fun DrawScope.drawCharge(f: Frame, x: Float, y: Float, charges: Int, front: Boolean) {
    val arcs = f.art.chargeArcs
    if (arcs.isEmpty()) return
    val slots = 2 + charges
    val light = 0.66f - 0.3f * max(f.night, f.space)
    var peak = 0f
    for (k in 0 until slots) {
        val life = CHARGE_LIFE[k % CHARGE_LIFE.size]
        // which strike this slot is on, and how far through it
        val at = f.t / life + k * 0.37f
        val n = floor(at).toInt()
        val u = at - n
        // strike at once, then fade
        val a = if (u < 0.08f) u / 0.08f else (1f - (u - 0.08f) / 0.92f).let { it * it }
        peak = max(peak, a)
        if ((k % 2 == 1) != front || a <= 0.02f) continue
        val img = arcs[(chargeRandom(n, k, 1) * arcs.size).toInt().coerceIn(0, arcs.size - 1)]
        if (img.width <= 2) continue
        // a long one that wraps her, or (mostly) a short one somewhere on her
        val long = chargeRandom(n, k, 6) < 0.28f
        val w = if (long) CHARGE_LONG * (0.9f + 0.2f * chargeRandom(n, k, 3)) else CHARGE_SHORT * (0.8f + 0.5f * chargeRandom(n, k, 3))
        val ox = if (long) 0f else (chargeRandom(n, k, 7) - 0.5f) * 20f
        val oy = if (long) 0f else (chargeRandom(n, k, 8) - 0.5f) * 50f
        val scale = w / img.width
        // (it writhes a little while it lives)
        val turn = chargeRandom(n, k, 2) * 360f + (u - 0.5f) * 16f * (if (chargeRandom(n, k, 4) < 0.5f) -1f else 1f)
        val flip = if (chargeRandom(n, k, 5) < 0.5f) -1f else 1f
        // the second stroke: one half of it flares again for a moment
        val again = if (u > 0.3f && u < 0.44f) (1f - abs(u - 0.37f) / 0.07f) * 0.75f else 0f
        val upper = chargeRandom(n, k, 9) < 0.5f
        withTransform({ translate(x + ox, y + oy); rotate(turn, Offset.Zero); scale(scale * flip, scale, Offset.Zero); translate(-img.width / 2f, -img.height / 2f) }) {
            val size = IntSize(img.width, img.height)
            drawImage(img, IntOffset.Zero, size, IntOffset.Zero, size, a, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
            drawImage(img, IntOffset.Zero, size, IntOffset.Zero, size, a * light, Fill, null, BlendMode.Plus, FilterQuality.Medium)
            if (again > 0.02f) {
                val half = IntSize(img.width, img.height / 2)
                val from = IntOffset(0, if (upper) 0 else img.height / 2)
                drawImage(img, from, half, from, half, again, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
                drawImage(img, from, half, from, half, again * light, Fill, null, BlendMode.Plus, FilterQuality.Medium)
            }
        }
    }
    // their light on the air close to her, a little brighter at each strike
    if (!front) glow(x, y, 34f, Color(0xFFFFD86A), 0.05f + 0.11f * peak)
}

/** A repeatable 0..1 value for strike [n] of slot [k]. */
private fun chargeRandom(n: Int, k: Int, i: Int): Float {
    var h = n * 73856093 xor k * 19349663 xor i * 83492791
    h = h xor (h ushr 13); h *= 0x5bd1e995; h = h xor (h ushr 15)
    return (h ushr 8 and 0xFFFF) / 65536f
}

/** How long each of the arcs alive at once lasts, in seconds (different lengths, so they never strike in step), and how wide an arc's picture is drawn: a long one that wraps her, and a short one on some part of her. */
private val CHARGE_LIFE = floatArrayOf(0.16f, 0.22f, 0.13f, 0.19f, 0.25f)
private const val CHARGE_LONG = 82f
private const val CHARGE_SHORT = 50f

/**
 * The seesaw puzzle: a cloud mound for its pivot, the plank turning on it, and the rock on its end or in
 * the air. The plank's picture is placed so that the top of its board lies along the line the rules
 * land her on (her feet and the rock sink a little into the cushions at its ends), and everything is
 * drawn between the last step and this one, so that the plank stays under her feet as she rides it down.
 */
private fun DrawScope.drawSeesaws(f: Frame) {
    val run = f.c.run
    val cfg = run.cfg
    if (run.seesaws.isEmpty()) return
    val gap = cfg.gap.toFloat()
    val half = cfg.seesawHalf.toFloat()
    val pivot = cfg.seesawPivot.toFloat()
    val swing = cfg.seesawSwing.toFloat()
    val rockAt = cfg.seesawRockAt.toFloat()
    val tint = mix(mix(mix(Color.White, Color(0xFFFFE2CC), f.warm), Color(0xFF7C8AC4), f.night), Color(0xFF8E86C8), f.space)
    val filter = if (f.warm > 0.02f || f.night > 0.02f || f.space > 0.02f) tinted(tint) else null
    val shade = mix(Color(0xFF7C86B4), Color(0xFF2A2F55), max(f.night, f.space))
    val lit = f.light.on(0f)
    val shaded = f.light.on(0f, 0.86f)
    val plank = f.art.air.seesawWood
    val rock = f.art.air.seesawRock
    // the plank reaches exactly to the ends of the line when it is tilted all the way
    val plankW = 2f * hypot(half, swing) + 8f
    val plankH = plankW * plank.height / max(1, plank.width)
    val boardTop = plankH * SEESAW_BOARD_TOP - SEESAW_SINK
    for (s in run.seesaws) {
        val plane = -s.level * gap
        if (f.sy(plane) < -80f || f.sy(plane - (s.gap + 2) * gap) > f.h + 120f) continue
        val x = s.x.toFloat()
        val a = (s.prevA + (s.a - s.prevA) * f.c.alpha).toFloat()
        val side = s.rockSide.toFloat()
        // (degrees, clockwise on screen: the rock's end is down when a is 1)
        val turn = atan2(swing * a * side, half) * RAD
        val py = f.sy(plane - pivot)
        val pulse = 0.5f + 0.5f * sin(f.t * 2.4f)

        // the pivot: a mound of the cloud it stands on, with a soft shadow behind it
        // (it is in the plank's shade, which also sets it off from the cloud floor behind it)
        val moundH = pivot - plankH * (1f - SEESAW_BOARD_TOP) + 16f
        val moundW = moundH * LAUNCHER_BASE * 0.9f
        softShade(x, py + 2f + moundH * 0.55f, moundW * 0.8f, moundH * 0.85f, shade, 0.46f - 0.16f * max(f.night, f.space))
        sprite(f.art.air.launcherBase, x, f.sy(plane) - moundH / 2f + 5f, moundW, scaleY = 1.12f, colorFilter = shaded)

        // the rock: on its end, or in the air with a ring closing on the place where it will land
        val rockX = x + side * rockAt * half
        val flying = s.rockFly
        val rockH = if (flying) (s.rockH - s.rockV * (1.0 - f.c.alpha) * cfg.fixedStep).toFloat() else pivot - swing * rockAt * a
        val rockW = cfg.seesawRock.toFloat() * 2.5f
        val rockTall = rockW * rock.height / max(1, rock.width)
        if (flying && !s.rockRide) {
            val g = (cfg.gravity * cfg.worlds[run.worldAt(s.level)].gravity).toFloat()
            val top = pivot + swing * rockAt
            val v = s.rockV.toFloat()
            val eta = (v + sqrt(max(0f, v * v + 2f * g * (rockH - top)))) / g
            val landY = f.sy(plane - top)
            var yy = f.sy(plane - rockH) + 6f
            while (yy < landY - 8f) { drawCircle(Color.White, 2f, Offset(rockX, yy), alpha = 0.4f); yy += 14f }
            val ring = 12f + eta * 26f * (cfg.launchNormal / 565.0).toFloat()
            drawCircle(Color(0xFF8A5A12), ring, Offset(rockX, landY - 4f), alpha = 0.4f, style = Stroke(5.5f))
            drawCircle(Palette.gold, ring, Offset(rockX, landY - 4f), alpha = 0.95f, style = Stroke(3f))
        }

        // the plank, turning on the pivot
        withTransform({ translate(x, py); rotate(turn, Offset.Zero); translate(-plankW / 2f, -boardTop); scale(plankW / plank.width, plankH / plank.height, Offset.Zero) }) {
            for (part in 0..1) drawImage(
                if (part == 0) plank else f.art.air.seesawCushions, IntOffset.Zero, IntSize(plank.width, plank.height), IntOffset.Zero, IntSize(plank.width, plank.height), 1f, Fill,
                if (part == 0) filter else lit, BlendMode.SrcOver, FilterQuality.Medium,
            )
        }
        // (it rolls once over while it is up, and comes down the way it left)
        val since = (run.time - s.tossedAt).toFloat()
        val roll = if (flying && !s.rockRide) 360f * side * (since / s.flight.toFloat()).coerceIn(0f, 1f) else 0f
        sprite(rock, rockX, f.sy(plane - rockH) - rockTall / 2f + SEESAW_SINK + 2f, rockW, rotation = (turn + roll) / RAD, colorFilter = lit)

        // a tuft of the cloud floor across the mound's foot, so that it stands in the cloud
        sprite(f.art.vapour[3], x, f.sy(plane) + 12f, moundW * 1.25f, alpha = 0.96f, colorFilter = f.light.on(0f))

        // ready (the rock is resting and her end is up): a gold arrow floats over her end
        if (!flying && s.a >= 1.0 && s.ride == 0) {
            val ax = x - side * half * 0.62f
            val ay = f.sy(plane - pivot - swing * 0.62f) - 30f - 3f * sin(f.t * 3.2f)
            Ribbons.chevron(ax, ay + 8f, 11f, -11f, 7.5f, Color(0xFF8A5A12), 0.55f)
            Ribbons.chevron(ax, ay + 8f, 11f, -11f, 4.5f, Palette.gold, 0.75f + 0.25f * pulse)
            Ribbons.draw(this)
        }
    }
}

/** How far down the plank's picture the top of its bare board is (art/build.mjs prints it), and how far her feet and the rock sink into its cushions. */
private const val SEESAW_BOARD_TOP = 0.417f
private const val SEESAW_SINK = 3f

private const val LAUNCHER_PLATE = 2.5f
private const val LAUNCHER_BASE = 3.235f

/** How long a popped balloon takes to drop out of sight. */
private const val POP_FALL = 0.6f

/** Where the envelope's circle is in a hot air balloon sprite: centre row and radius in pixels (art/build.mjs). */
private const val HOTAIR_CY = 124f
private const val HOTAIR_R = 116f

/**
 * A cloud cushion: the soft floor across the whole sky inside a set piece. She comes up through it
 * and lands on it; it dips where she lands and springs back.
 */
private fun DrawScope.drawCushion(f: Frame, b: Bed) {
    val y = f.sy(b.y)
    if (y < -140f || y > f.h + 140f) return
    val scene = f.c.scene
    val give = scene.give(Under.Bed, b.i)
    val landX = scene.gaveAt(Under.Bed, b.i) // where she last landed on it
    val haze = mix(f.light.air, f.light.dim, 0.1f)
    // a soft band so no sky shows through between the clouds, fading out underneath
    drawRect(
        Brush.verticalGradient(0f to haze.copy(alpha = 0f), 0.3f to haze.copy(alpha = 0.85f), 0.6f to haze.copy(alpha = 0.7f), 1f to haze.copy(alpha = 0f), startY = y - 14f, endY = y + 74f),
        Offset(-40f, y - 14f), Size(f.w + 80f, 88f),
    )
    // a back row, then a front row sitting a little lower; each cloud sinks more the nearer it is to where she landed
    for (row in 0..1) {
        val width = if (row == 0) 290f else 340f
        val spacing = width * 0.56f
        val count = ((f.w + width) / spacing).toInt() + 1
        val start = -width * 0.25f + row * spacing * 0.5f - spacing * 0.5f
        val light = f.light.on(if (row == 0) 0.16f else 0f)
        for (n in 0 until count) {
            val x = start + n * spacing + sin(f.t * 0.4f + n * 1.9f + row) * 4f
            val near = exp(-((x - landX) / 150f) * ((x - landX) / 150f))
            val dip = give * (0.3f + 0.7f * near)
            val cy = y + (if (row == 0) 20f else 34f) + dip + sin(f.t * 0.5f + n * 1.3f + row * 2f) * 1.5f
            sprite(f.art.heaps[(n + row * 2) % f.art.heaps.size], x, cy, width, scaleY = 1f - give * 0.005f * near, alpha = 0.98f, colorFilter = light)
        }
    }
    withTransform({ translate(0f, y + 2f + give) }) { herShadow(scene.displayX, y - f.sy(scene.displayY) - HER_FEET, f.w, 0.42f, mix(Color(0xFF6A5A74), Color(0xFF0A1030), f.night)) }
    label(f, if (f.c.run.seesawCloud(b.i)) "LAND ON THE HIGH END · BE ON YOUR END WHEN THE ROCK LANDS" else if (f.c.run.liftCloud(b.i)) "THROW THEM UP A FEW SECONDS APART · CLIMB AS THEY SINK" else "CLOUD CUSHION · SAFE", f.w / 2, y + 58f, 9f, f.ink.copy(alpha = 0.8f), weight = FontWeight.ExtraBold, spacing = 1.4f, outline = f.halo)
}

/** Stars to collect, and each zone's keepsake. */
private fun DrawScope.drawStars(f: Frame) {
    val art = f.art
    for (s in f.c.run.stars) {
        if (s.taken) continue
        val x = s.x.toFloat()
        val phase = x * 0.05f
        val y = f.sy(s.y) + sin(f.t * 2.4f + phase) * 2.5f
        if (y < -50f || y > f.h + 50f) continue
        when {
            s.keepsake >= 0 -> {
                val pulse = 0.5f + 0.5f * sin(f.t * 3f)
                glow(x, y, 48f, Color(0xFFFFE9A8), 0.42f + pulse * 0.2f)
                for (i in 0 until 6) {
                    val an = f.t * 1.4f + i * (2 * PI.toFloat() / 6)
                    drawCircle(Color.White, 1.5f + (i % 2) * 0.8f, Offset(x + cos(an) * 30f, y + sin(an) * 27f), alpha = 0.6f + 0.3f * sin(f.t * 4f + i))
                }
                sprite(art.keepsakes[s.keepsake], x, y, 40f, rotation = sin(f.t * 1.2f) * 0.1f)
                label(f, "KEEPSAKE", x, y - 34f, 7.5f, Color.White, weight = FontWeight.ExtraBold, spacing = 0.7f, outline = Palette.amber.copy(alpha = 0.85f))
            }
            s.value > 1 -> {
                glow(x, y, 30f, Color(0xFFFFF0B0), 0.4f + 0.15f * sin(f.t * 3f + phase))
                turning(art.bigStarTurn, 6, 4, starTurn(f.t * 0.8f, phase), x, y, 34f)
            }
            else -> turning(art.starTurn, 6, 4, starTurn(f.t, phase), x, y, 21f)
        }
    }
}

// ---------------------------------------------------------------- the fiend

/**
 * Where the Keeper's painted parts go: sizes in world units and joints as shares of each picture, read
 * off the parts by eye (art/review). The origin is the middle of his body, which the rules stand
 * KeeperRig.STAND above his feet. His leg bones' lengths are in KeeperRig, which needs them.
 */
private object KeeperShape {
    // the torso picture (with his jetpack and scarf): where its hips' middle is, and how tall it is drawn
    const val TORSO_H = 29.5f
    const val TORSO_HIP_X = 0.62f; const val TORSO_HIP_Y = 0.86f
    // joints on the torso, in world units from the middle of his body
    const val COLLAR_X = 0.6f; const val COLLAR_Y = -8.5f
    const val SHOULDER_R_X = 12.5f; const val SHOULDER_R_Y = -4.2f
    // his head in its helmet: the bottom of the neck ring sits in the collar
    const val HEAD_H = 35f; const val HEAD_PIVOT_X = 0.57f; const val HEAD_PIVOT_Y = 0.88f
    // ... and seen from the front (that picture has no margin round it)
    const val FRONT_HEAD_H = 33f; const val FRONT_HEAD_PIVOT_Y = 0.904f
    const val UPPER_ARM_H = 14.5f
    const val FOREARM_H = 17f
    // his legs are short and thick: the leg pictures are drawn this much wider than they were painted
    const val THIGH_H = 10.5f; const val SHIN_H = 8.9f; const val LEG_WIDE = 1.45f
    // the boot picture: a spring (this share of its height) on a boot
    const val BOOT_SPRING = 0.8f; const val BOOT_TOP_X = 0.38f
}

/**
 * An arm of his: the upper arm from the shoulder, then the forearm and fist; the net's frame (handle and
 * hoop), if he holds it in this one, behind the fist. The joints and lengths are KeeperRig's, which
 * follows the same chain to know where the hoop is; [grip] is where in the fist the handle is.
 */
private fun DrawScope.keeperArm(p: KeeperParts, x: Float, y: Float, upper: Float, lower: Float, net: Float?, filter: ColorFilter?, alpha: Float, grip: Float = 0f) {
    withTransform({ translate(x, y); rotate(-upper, Offset.Zero) }) {
        part(p.upperArm, KeeperShape.UPPER_ARM_H, 0.5f, 0.17f, filter, alpha)
        withTransform({ translate(0f, KeeperRig.UPPER_ARM); rotate(upper - lower, Offset.Zero) }) {
            if (net != null) withTransform({ translate(grip, KeeperRig.FOREARM); rotate(net + lower, Offset.Zero) }) {
                part(p.hoop, KeeperRig.NET_H, 0.5f, KeeperRig.NET_GRIP_Y, alpha = alpha)
            }
            part(p.forearm, KeeperShape.FOREARM_H, 0.45f, 0.1f, filter, alpha)
        }
    }
}

/** A leg of his: thigh, lower leg, and the boot on its spring, which is [boot] of its full length. The boot itself is turned to [sole], whatever the leg does. */
private fun DrawScope.keeperLeg(p: KeeperParts, x: Float, upper: Float, lower: Float, boot: Float, sole: Float, alpha: Float) {
    withTransform({ translate(x, KeeperRig.HIP_Y); rotate(-upper, Offset.Zero) }) {
        withTransform({ translate(0f, KeeperRig.THIGH); rotate(upper - lower, Offset.Zero) }) {
            // the spring is squeezed, the boot under it is not: the picture is drawn in two pieces
            val img = p.boot
            if (img.width > 2) {
                val full = KeeperRig.SPRING / KeeperShape.BOOT_SPRING // the whole picture's height at full stretch
                val s = full / img.height
                val cut = (img.height * KeeperShape.BOOT_SPRING).toInt()
                val wide = s * KeeperShape.LEG_WIDE
                val left = -KeeperShape.BOOT_TOP_X * img.width * wide
                val top = KeeperRig.SHIN - 0.6f
                val spring = KeeperRig.SPRING * boot + 0.6f
                withTransform({ translate(0f, top + spring - 0.3f); rotate(sole + lower, Offset.Zero); translate(left, 0f); scale(wide, s, Offset.Zero) }) {
                    drawImage(img, IntOffset(0, cut), IntSize(img.width, img.height - cut), IntOffset.Zero, IntSize(img.width, img.height - cut), alpha, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
                }
                withTransform({ translate(left, top); scale(wide, spring / cut, Offset.Zero) }) {
                    drawImage(img, IntOffset.Zero, IntSize(img.width, cut), IntOffset.Zero, IntSize(img.width, cut), alpha, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
                }
            }
            withTransform({ scale(KeeperShape.LEG_WIDE, 1f, Offset.Zero) }) { part(p.shin, KeeperShape.SHIN_H, 0.5f, 0.13f, alpha = alpha) }
        }
        withTransform({ scale(KeeperShape.LEG_WIDE, 1f, Offset.Zero) }) { part(p.thigh, KeeperShape.THIGH_H, 0.5f, 0.2f, alpha = alpha) }
    }
}

/**
 * The fiend of the chase, drawn where the rules have him (see Scene.updateFiend): a character in the
 * sky with her, bounding from trampoline to trampoline. Like her he is a jointed rig: painted parts
 * whose joints move every frame (KeeperRig), so he animates at the display's frame rate. He squashes
 * when he lands, leans the way he is travelling, and turns round to face her by way of a front view of
 * him. When there is nothing under him his jetpack burns.
 */
private fun DrawScope.drawFiend(f: Frame, front: Boolean) {
    val s = f.c.scene
    val mode = s.fiendMode
    if (mode == FiendMode.Away) return
    val caught = mode == FiendMode.Caught
    if (front && !caught) return
    val x = s.fiendX
    val y = f.sy(s.fiendY)
    if (y < -160f || y > f.h + 160f) return
    val p = f.art.keeper
    val up = f.sy(0f)
    // Back to front: his body; the bag of his net; the arm that holds the net, with its frame. Once he has
    // her, she is drawn between: the far side of the full bag behind her, its near side over her.
    if (!front) {
        // the lamp on his chest: a little warm light, so that he reads against a night sky too
        glow(x, y - 4f, 75f, Color(0xFFFFC56B), 0.14f * s.fiendLive)
        keeperBody(p, s.keeper, x, y, s.fiendTilt, s.fiendSquash, s.fiendFace, s.fiendFlame, s.fiendLive, f.t, netArm = false, jet = f.art.air.jet)
        if (caught) keeperSack(p, s.sack, s.hoopX, f.sy(s.hoopY), s.capture, s.fiendLive, back = true)
        else {
            keeperBag(p, s.netBag, 0f, up, s.fiendLive)
            keeperBody(p, s.keeper, x, y, s.fiendTilt, s.fiendSquash, s.fiendFace, 0f, s.fiendLive, f.t, netArm = true)
        }
    } else {
        keeperBag(p, s.netBag, 0f, up, s.fiendLive * (1f - s.capture))
        keeperSack(p, s.sack, s.hoopX, f.sy(s.hoopY), s.capture, s.fiendLive, back = false)
        keeperBody(p, s.keeper, x, y, s.fiendTilt, s.fiendSquash, s.fiendFace, 0f, s.fiendLive, f.t, netArm = true)
    }
}

/** For the snapshot tool: the Keeper on his own, the middle of his body at ([x], [y]); [bag]'s points are measured from ([bagX], [bagY]). */
object RendererPreview {
    fun DrawScope.keeper(parts: KeeperParts, rig: KeeperRig, bag: NetBag, x: Float, y: Float, bagX: Float, bagY: Float, fire: Float, time: Float, squash: Float = 0f, facing: Int = 1) {
        keeperBody(parts, rig, x, y, 0f, squash, facing, fire, 1f, time, netArm = false)
        keeperBag(parts, bag, bagX, bagY, 1f)
        keeperBody(parts, rig, x, y, 0f, squash, facing, 0f, 1f, time, netArm = true)
    }
}

/**
 * The bag of his net, limp: its picture is painted hanging straight down, and is drawn here in slices
 * along the chain of points that [NetBag] swings from the hoop, so that it bends and trails. The first
 * slice is the bag's round top, which sits behind the hoop. [ox] and [oy] are added to the chain's points.
 */
private fun DrawScope.keeperBag(p: KeeperParts, bag: NetBag, ox: Float, oy: Float, alpha: Float) {
    val img = p.bag
    if (alpha <= 0.01f || img.width <= 2) return
    val root = img.height * NetBag.ROOT                       // the row of the picture that hangs from the middle of the hoop
    val rows = (img.height - root) / (NetBag.POINTS - 1)      // the rows of picture to each link of the chain
    val wide = NetBag.WIDTH / img.width
    // from the tip up, so that each slice's top edge lies under the one above it
    for (i in NetBag.POINTS - 2 downTo 0) {
        val dx = bag.x[i + 1] - bag.x[i]
        val dy = bag.y[i + 1] - bag.y[i]
        val top = if (i == 0) 0 else (root + rows * i).toInt() - BAG_LAP
        val bottom = if (i == NetBag.POINTS - 2) img.height else (root + rows * (i + 1)).toInt() + BAG_LAP
        withTransform({
            translate(bag.x[i] + ox, bag.y[i] + oy)
            rotate(atan2(-dx, dy) * DEG, Offset.Zero)
            scale(wide, hypot(dx, dy) / rows, Offset.Zero) // (a link that is stretched has its slice stretched with it)
            translate(-img.width / 2f, top - (root + rows * i))
        }) {
            drawImage(img, IntOffset(0, top), IntSize(img.width, bottom - top), IntOffset.Zero, IntSize(img.width, bottom - top), alpha, Fill, null, BlendMode.SrcOver, FilterQuality.Medium)
        }
    }
}

/** How many rows of the bag's picture each slice of it overlaps the next by, so that no gap opens on the outside of a bend. */
private const val BAG_LAP = 5
private const val DEG = (180.0 / PI).toFloat()
private val SACK_FAR = ColorFilter.tint(Color(0xFFB9A58F), BlendMode.Modulate)

/**
 * The bag with her in it: full, hanging from the hoop at ([x], [y]), swinging and bulging as she kicks
 * ([Sack]). It is drawn twice, its far side (darker, mirrored) behind her and its near side over her,
 * so that she is inside the cords. [grown] is how far it has filled out around her.
 */
private fun DrawScope.keeperSack(p: KeeperParts, sack: Sack, x: Float, y: Float, grown: Float, alpha: Float, back: Boolean) {
    if (grown <= 0.01f || alpha <= 0.01f) return
    val size = 0.45f + 0.55f * grown
    val wide = (1f + sack.bulge * 0.3f) * size
    val tall = (1f - sack.bulge * 0.22f) * size
    withTransform({
        translate(x, y)
        rotate(sack.turn, Offset.Zero)
        scale(if (back) -wide else wide, tall, Offset.Zero)
    }) {
        part(p.sack, Sack.HEIGHT, Sack.NECK_X, Sack.NECK_Y, if (back) SACK_FAR else null, alpha * grown * (if (back) 0.85f else 1f))
    }
}

/**
 * His jointed body with the middle of it at ([x], [y]): see [drawFiend]. It is drawn in two goes, so that
 * the bag of his net can go between them: everything but the arm that holds the net ([netArm] false),
 * then that arm with the net's frame.
 */
private fun DrawScope.keeperBody(p: KeeperParts, rig: KeeperRig, x: Float, y: Float, tilt: Float, squash: Float, facing: Int, fire: Float, live: Float, time: Float, netArm: Boolean, jet: ImageBitmap? = null) {
    val a = rig.angle
    // half-way through a turn he is seen from the front: his body and head cross-fade to that view and back
    val sideOn = rig.cues.sideOn
    val front = smooth(0.72f, 0.42f, sideOn)
    val sideAlpha = (1f - smooth(0.5f, 1f, front)) * live
    val frontAlpha = smooth(0f, 0.5f, front) * live
    withTransform({
        translate(x, y)
        rotate(tilt * RAD, Offset.Zero)
        scale((1f + squash * 0.7f) * facing, 1f - squash, Offset(0f, KeeperRig.STAND))
    }) {
        val lean: DrawTransform.() -> Unit = { rotate(a[KeeperRig.TORSO] * sideOn, Offset(0f, KeeperRig.HIP_Y)) }
        if (netArm) {
            withTransform(lean) {
                keeperArm(
                    p, rig.mix(KeeperRig.SHOULDER_L_X, -KeeperRig.SHOULDER_FRONT_X), rig.mix(KeeperRig.SHOULDER_L_Y, KeeperRig.SHOULDER_FRONT_Y),
                    a[KeeperRig.ARM_L_U], a[KeeperRig.ARM_L_L], a[KeeperRig.NET], null, live, KeeperRig.FIST_X * sideOn,
                )
            }
            return@withTransform
        }
        fun DrawScope.freeArm() = keeperArm(
            p, rig.mix(KeeperShape.SHOULDER_R_X, KeeperRig.SHOULDER_FRONT_X), rig.mix(KeeperShape.SHOULDER_R_Y, KeeperRig.SHOULDER_FRONT_Y),
            a[KeeperRig.ARM_R_U], a[KeeperRig.ARM_R_L], null, if (sideOn < 1f) ColorFilter.tint(mix(Color.White, FAR_SHADE, sideOn), BlendMode.Modulate) else FAR_LIMB, live,
        )
        // back to front: the jetpack's flame, his free arm (from the front, both are before him), his legs, his body, his head, then the net and the arm that holds it
        withTransform(lean) {
            if (jet != null) drawJet(jet, KeeperRig.NOZZLE_X * sideOn, KeeperRig.NOZZLE_Y, fire * live, time) else jetFlame(KeeperRig.NOZZLE_X * sideOn, KeeperRig.NOZZLE_Y, fire * live, time)
            if (front < 0.5f) freeArm()
        }
        keeperLeg(p, rig.mix(KeeperRig.HIP_R_X, KeeperRig.HIP_FRONT), a[KeeperRig.LEG_R_U], a[KeeperRig.LEG_R_L], rig.boot[1], rig.sole[1], live)
        keeperLeg(p, rig.mix(KeeperRig.HIP_L_X, -KeeperRig.HIP_FRONT), a[KeeperRig.LEG_L_U], a[KeeperRig.LEG_L_L], rig.boot[0], rig.sole[0], live)
        withTransform(lean) {
            withTransform({ translate(0f, KeeperRig.HIP_Y) }) {
                if (front < 1f) part(p.torso, KeeperShape.TORSO_H, KeeperShape.TORSO_HIP_X, KeeperShape.TORSO_HIP_Y, alpha = sideAlpha)
                if (front > 0f) part(p.torsoFront, KeeperShape.TORSO_H, 0.5f, KeeperShape.TORSO_HIP_Y, alpha = frontAlpha)
            }
            withTransform({ translate(KeeperShape.COLLAR_X * sideOn, KeeperShape.COLLAR_Y); rotate(a[KeeperRig.HEAD] * sideOn, Offset.Zero) }) {
                // a change of face is a cross-fade: the old head underneath, the new one fading in over it
                if (front < 1f && rig.faceBlend < 1f) part(p.faces[rig.lastFace], KeeperShape.HEAD_H, KeeperShape.HEAD_PIVOT_X, KeeperShape.HEAD_PIVOT_Y, alpha = sideAlpha)
                if (front < 1f) part(p.faces[rig.face], KeeperShape.HEAD_H, KeeperShape.HEAD_PIVOT_X, KeeperShape.HEAD_PIVOT_Y, alpha = rig.faceBlend * sideAlpha)
                if (front > 0f) part(p.headFront, KeeperShape.FRONT_HEAD_H, 0.5f, KeeperShape.FRONT_HEAD_PIVOT_Y, alpha = frontAlpha)
            }
            if (front >= 0.5f) freeArm()
        }
    }
}

/**
 * The flame of his jetpack from its nozzle at ([x], [y]), [power] 0..1: a soft plume that is brightest at the
 * nozzle and gone at its tip, a hot tongue inside it, and a white heart. The last two are one shape one unit long,
 * drawn to size; they all flicker at rates of their own.
 */
internal fun DrawScope.jetFlame(x: Float, y: Float, power: Float, time: Float) {
    if (power <= 0.02f) return
    val flick = 0.86f + 0.09f * sin(time * 47f) + 0.05f * sin(time * 83f + 1.3f)
    glow(x, y + 20f, 40f * flick, FLAME_GLOW, 0.35f * power)
    fun tongue(brush: Brush, wide: Float, long: Float, lick: Float, alpha: Float) =
        withTransform({ translate(x, y - 2f); rotate(lick, Offset.Zero); scale(wide * (0.6f + 0.4f * power), long * (0.35f + 0.65f * power), Offset.Zero) }) { drawPath(FLAME, brush, alpha = alpha * min(1f, power * 1.5f)) }
    // the plume has no edge: soft lights one below the other, each smaller and fainter and swaying more than the last
    val long = 56f * flick * (0.35f + 0.65f * power)
    for (i in 0..7) {
        val u = i / 7f
        glow(x + sin(time * 23f - u * 3.4f) * 4.5f * u, y + 4f + long * u, 15f - 9f * u, if (i < 3) FLAME_WARM else FLAME_GLOW, (0.85f - 0.6f * u) * power)
    }
    tongue(FLAME_INNER, 6.6f, 40f * (0.9f + 0.1f * sin(time * 61f)), sin(time * 31f + 0.6f) * 3f, 0.95f)
    tongue(FLAME_HEART, 4f, 24f * (0.9f + 0.1f * sin(time * 71f + 2f)), 0f, 1f)
}
/** A tongue of flame, one unit long and one either side at its widest: full just below the nozzle, drawn out to a point. */
private val FLAME = Path().apply {
    moveTo(-0.62f, 0f)
    cubicTo(-1.25f, 0.22f, -0.7f, 0.55f, 0f, 1f)
    cubicTo(0.7f, 0.55f, 1.25f, 0.22f, 0.62f, 0f)
    close()
}
private val FLAME_GLOW = Color(0xFFFF7A2E)
private val FLAME_WARM = Color(0xFFFFA63E)
private fun flame(vararg stops: Pair<Float, Color>) = Brush.verticalGradient(*stops, startY = 0f, endY = 1f)
private val FLAME_INNER = flame(0f to Color(0xFFFFE9A0), 0.45f to Color(0xF2FFC04E), 1f to Color(0x00FF9A3C))
private val FLAME_HEART = flame(0f to Color(0xFFFFFFF4), 0.55f to Color(0xE6FFF6C8), 1f to Color(0x00FFE9A0))

// ---------------------------------------------------------------- trampolines

private fun bedGlow(type: BedType): Color = when (type) {
    BedType.Normal -> Color(0xFF8FF0C6)
    BedType.Power -> Color(0xFFFFCF6B)
    BedType.Drift -> Color(0xFF8FD8FF)
    BedType.Rotate -> Color(0xFFC0B9FF)
    BedType.Cushion -> Color.White
    BedType.Crumble -> Color(0xFFF0B878)
    BedType.Blink -> Color(0xFFBFF6FF)
    BedType.Bumper -> Color(0xFFFFA86B)
}

/** How long a crumbling mat takes to fall out of sight once it has broken. */
private const val CRUMBLE_FALL = 0.9f

/**
 * How solid a blinking mat looks at world time [t]: fully there for most of its beat, flickering for
 * the last third of a second before it goes, then a faint ghost of itself until it comes back.
 */
private fun blinkAlpha(run: app.skybounce.core.Run, b: Bed, t: Double): Float {
    val c = run.cfg
    val p = ((t + b.phase) % c.blinkPeriod).toFloat()
    val on = c.blinkOn.toFloat()
    return when {
        p < 0.12f -> 0.16f + 0.84f * (p / 0.12f)                    // snapping back in
        p < on - 0.36f -> 1f
        p < on -> 0.62f + 0.38f * cos((on - p) * 34f)               // a warning flicker
        p < on + 0.1f -> 0.24f + (0.16f - 0.24f) * ((p - on) / 0.1f) // gone
        else -> 0.16f
    }
}

/** How far below the middle of her body her feet are when she stands on something. */
private const val HER_FEET = 13f

private fun DrawScope.drawBed(f: Frame, b: Bed) {
    val run = f.c.run
    val x = (b.prevX + (b.x - b.prevX) * f.c.alpha).toFloat()
    val a = (b.prevA + (b.a - b.prevA) * f.c.alpha).toFloat()
    val give = f.c.scene.give(Under.Bed, b.i)
    val y = f.sy(b.y) + give
    if (y < -120f || y > f.h + 120f) return
    val width = b.w.toFloat() * BED_SPRITE_SCALE
    // A crumbling mat that has given its one bounce: its pieces drop away, tipping, and fade out.
    if (b.broken) {
        val age = (run.time - b.brokenAt).toFloat()
        if (age > CRUMBLE_FALL) return
        if (age > 0.05f) {
            val q = (age - 0.05f) / (CRUMBLE_FALL - 0.05f)
            val tip = (if (b.i % 4 == 1) 1f else -1f) * 0.22f * q
            sprite(f.art.brokenBeds[b.world], x, y + 300f * q * q, width, rotation = a + tip, alpha = 1f - q * q)
            return
        }
    }
    val img = f.art.beds[b.world].getValue(b.type)
    val solid = if (b.type == BedType.Blink) blinkAlpha(run, b, run.time) else 1f
    val pulse = 0.5f + 0.5f * sin(f.t * 2.4f + b.phase.toFloat())
    val glowColor = bedGlow(b.type)

    // it sinks under her feet, tipping toward the side she is on, and swings back
    withTransform({ translate(x, y); rotate((a + f.c.scene.tip(Under.Bed, b.i, x, b.w.toFloat() / 2)) * RAD, Offset.Zero) }) {
        val fx = !RenderDebug.off(RenderDebug.BED_FX)
        // soft hover light under the frame
        if (fx) withTransform({ translate(0f, width * 0.2f); scale(1f, 0.3f, Offset.Zero) }) { glow(0f, 0f, width * 0.5f, glowColor, (0.22f + pulse * 0.12f) * solid) }
        sprite(img, 0f, 0f, width, scaleX = 1f + give * 0.002f, scaleY = 1f - give * 0.005f, alpha = solid)
        herShadow(f.c.scene.displayX - x, y - f.sy(f.c.scene.displayY) - HER_FEET, b.w.toFloat() / 2, 0.5f * solid)
        // sweet spot: exactly the perfect-landing zone (wider, for its size, on a bumper)
        val hw = b.w.toFloat() * run.perfectShare(b).toFloat()
        if (fx && solid > 0.5f) sweetSpot(hw, glowColor, if (b.type == BedType.Power) 0.5f + pulse * 0.25f else 0.3f + pulse * 0.12f)
        // the tutorial's "land in the middle" step: the sweet spot is marked out boldly on every mat
        if (f.c.coach?.step == TutorialStep.Perfect) {
            val beat = 0.5f + 0.5f * sin(f.t * 5f)
            drawLine(Palette.gold, Offset(-hw, -1f), Offset(hw, -1f), 5f + beat * 2f, StrokeCap.Round, alpha = 0.75f + beat * 0.25f)
            drawLine(Color.White, Offset(-hw, -8f), Offset(-hw, 5f), 2f, StrokeCap.Round, alpha = 0.9f)
            drawLine(Color.White, Offset(hw, -8f), Offset(hw, 5f), 2f, StrokeCap.Round, alpha = 0.9f)
        }
        if (b.i == run.topLevel && run.status != RunStatus.Ready && !f.c.demo) {
            val fx = b.w.toFloat() / 2 - 10f
            drawLine(Color(0xFF5A4630), Offset(fx, 0f), Offset(fx, -28f), 1.8f, StrokeCap.Round)
            val wv = sin(f.t * 6f) * 2f
            drawPath(Path().apply { moveTo(fx, -28f); quadraticTo(fx + 8f, -26f + wv, fx + 16f, -23f + wv); quadraticTo(fx + 8f, -20f + wv, fx, -18f); close() }, Palette.amber)
        }
    }
    // the height label hangs under the frame; the art's falling rubble and sparkles are not counted
    val below = width * 0.28f + 9f
    if (!f.c.demo) label(f, "${floor(b.i * run.cfg.gap / 10 + 0.5).toInt()} m", x, y + below, 9f, f.ink.copy(alpha = 0.85f * solid), weight = FontWeight.Bold, outline = f.halo, alpha = solid)
}

// ---------------------------------------------------------------- pickups

private fun DrawScope.drawPickups(f: Frame) {
    val run = f.c.run
    for (b in run.platforms) {
        val kind = b.pickup ?: continue
        val bx = (b.prevX + (b.x - b.prevX) * f.c.alpha).toFloat()
        val y = f.sy(b.y - run.cfg.pickupLift) + sin(f.t * 2f + b.phase.toFloat()) * 4f
        if (y < -70f || y > f.h + 70f) continue
        val color = Palette.pickup(kind)
        val pulse = 0.5f + 0.5f * sin(f.t * 3f + b.phase.toFloat())
        glow(bx, y, 46f, color, 0.38f + pulse * 0.18f)
        for (i in 0 until 6) {
            val an = f.t * 1.6f + i * (2 * PI.toFloat() / 6)
            drawCircle(Color.White, 1.4f + (i % 2) * 0.8f, Offset(bx + cos(an) * 29f, y + sin(an) * 26f), alpha = 0.55f + 0.35f * sin(f.t * 4f + i))
        }
        sprite(f.art.pickups.getValue(kind), bx, y, PICKUP_SIZE, rotation = sin(f.t * 1.3f + b.phase.toFloat()) * 0.08f)
        label(f, Palette.pickupName(kind), bx, y - 36f, 7.5f, Color.White, weight = FontWeight.ExtraBold, spacing = 0.7f, outline = color.copy(alpha = 0.85f))
    }
}

// ---------------------------------------------------------------- player

private val tapePath = Path()
private var tapeX = FloatArray(128)
private var tapeY = FloatArray(128)

/**
 * A ribbon through the first [count] points of [xs] and [ys], [rootWidth] wide at the first and [tipWidth] at
 * the last and fuller by [belly] in between. One smooth outline, filled once, so it has no joins and does not
 * darken where it crosses itself. For the menus: what is drawn every frame of a run is in [Ribbons].
 */
internal fun tape(xs: FloatArray, ys: FloatArray, count: Int, rootWidth: Float, tipWidth: Float, belly: Float): Path {
    if (edgeX.size < count * 2) { edgeX = FloatArray(count * 2); edgeY = FloatArray(count * 2) }
    // the left edge from first to last, then the right edge back again
    for (i in 0 until count) {
        val a = max(0, i - 1)
        val b = min(count - 1, i + 1)
        var dx = xs[b] - xs[a]
        var dy = ys[b] - ys[a]
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        dx /= len; dy /= len
        val along = i.toFloat() / (count - 1)
        val w = wide(along, rootWidth, tipWidth, belly, 0f)
        edgeX[i] = xs[i] - dy * w; edgeY[i] = ys[i] + dx * w
        edgeX[count * 2 - 1 - i] = xs[i] + dy * w; edgeY[count * 2 - 1 - i] = ys[i] - dx * w
    }
    val path = tapePath
    path.rewind()
    path.moveTo(edgeX[0], edgeY[0])
    for (i in 1 until count * 2) {
        if (i == count) { path.lineTo(edgeX[i - 1], edgeY[i - 1]); path.lineTo(edgeX[i], edgeY[i]); continue }
        path.quadraticTo(edgeX[i - 1], edgeY[i - 1], (edgeX[i - 1] + edgeX[i]) / 2, (edgeY[i - 1] + edgeY[i]) / 2)
    }
    path.lineTo(edgeX[count * 2 - 1], edgeY[count * 2 - 1])
    path.close()
    return path
}
private var edgeX = FloatArray(256)
private var edgeY = FloatArray(256)

/**
 * The 90-Second Dash's ghost: where whoever is at the top of the board was at this moment of their own
 * turn. A pale gold shape of her with their initials over it, faint enough never to be taken for her.
 */
private fun DrawScope.drawRaceGhost(f: Frame) {
    val at = f.c.ghost ?: return
    val y = f.sy(at.second)
    if (y < -60f || y > f.h + 60f) return
    // where it was a moment ago, fading: a streak that shows which way it is going and how fast
    drawWake(f, at.first, y, f.c.ghostTail)
    drawRival(f, at.first, y)
    label(f, f.c.ghostName, at.first, y - 44f, 11f, f.ink.copy(alpha = 0.85f), weight = FontWeight.ExtraBold, spacing = 1.2f, outline = f.halo)
}

private fun DrawScope.drawPlayer(f: Frame) {
    val run = f.c.run
    val scene = f.c.scene
    val x = scene.displayX
    val y = f.sy(scene.displayY)

    // safety balloons carried overhead: up to three, behind her whichever way she turns
    val facing = scene.drawFace * scene.sideOn
    drawSafetyBalloons(f, x, y, facing, run.balloon)
    // held after a fall in the Dash: sat on a small cloud, with the wait running out in a ring round her
    val hold = f.c.raceHold
    if (hold > 0f) {
        val left = (hold / Dash.HOLD.toFloat()).coerceIn(0f, 1f)
        drawCircle(Palette.ink, 47f, Offset(x, y), alpha = 0.22f, style = Stroke(5f))
        drawArc(Color.White, -90f, 360f * left, false, Offset(x - 47f, y - 47f), Size(94f, 94f), alpha = 0.95f, style = Stroke(5f, cap = StrokeCap.Round))
        sprite(f.art.vapour[2], x, y + 38f, 124f, colorFilter = f.light.on(0f))
        label(f, "${ceil(hold).toInt()}", x, y - 70f, 28f, Color.White, weight = FontWeight.ExtraBold, outline = Palette.ink)
    }
    // slow-sky bubble
    if (run.slow > 0) {
        val fade = min(1f, run.slow.toFloat())
        drawCircle(Color(0xFFC8C3FF), 40f, Offset(x, y - 2f), alpha = 0.14f * fade)
        drawCircle(Color(0xFFA096F0), 40f, Offset(x, y - 2f), alpha = 0.6f * fade, style = Stroke(2f))
        drawArc(Color.White, -150f, 40f, false, Offset(x - 35f, y - 37f), Size(70f, 70f), alpha = 0.65f * fade, style = Stroke(2f, cap = StrokeCap.Round))
    }
    // a charged bounce in hand: lightning crawls round her, some of it behind her and some in front
    val charges = min(3, run.charged)
    if (charges > 0) drawCharge(f, x, y, charges, front = false)

    drawScarf(f, scene)
    // The jointed character: every joint moves continuously, so she animates at the display's frame rate.
    drawFigure(f, scene, x, y)
    if (charges > 0) drawCharge(f, x, y, charges, front = true)
    if (run.stunned > 0 && run.status != RunStatus.Over) {
        val pop = 1f + 0.5f * exp(-9f * scene.stunT)
        swelling(f, "STUNNED", x, y - (if (run.balloon > 0) 92f else 62f), 19f, pop, Palette.coral, Color.White, alpha = smooth(0f, 0.08f, scene.stunT))
    }
}

// Scarf and jacket colours: a grey mask of the garment is drawn over the painting, multiplied by the colour.
internal val COWL_TINT = Catalog.scarves.map { ColorFilter.tint(it.tint, BlendMode.Modulate) }
internal val JACKET_TINT = Catalog.jackets.map { ColorFilter.tint(it, BlendMode.Modulate) }

/** The far arm and leg are drawn slightly darker so the near ones read in front of them. */
internal val FAR_SHADE = Color(0xFFC9CCD6)
internal val FAR_LIMB = ColorFilter.tint(FAR_SHADE, BlendMode.Modulate)

/**
 * Draws one body piece with its pivot at the current origin. [height] is the piece's height in world
 * units; (pivotX, pivotY) is the joint inside the image as fractions of its size.
 */
internal fun DrawScope.part(img: ImageBitmap, height: Float, pivotX: Float, pivotY: Float, filter: ColorFilter? = null, alpha: Float = 1f) {
    if (img.width <= 2) return
    val width = height * img.width / img.height
    val pic = Shrink.of(img, width)
    withTransform({ scale(width / pic.width, height / pic.height, Offset.Zero); translate(-pivotX * pic.width, -pivotY * pic.height) }) {
        drawImage(pic, IntOffset.Zero, IntSize(pic.width, pic.height), IntOffset.Zero, IntSize(pic.width, pic.height), alpha, Fill, filter, BlendMode.SrcOver, FilterQuality.Medium)
    }
}

// ---------------------------------------------------------------- effects

private fun star4(x: Float, y: Float, r: Float, rot: Float): Path = Path().apply {
    for (i in 0 until 8) {
        val rr = if (i % 2 == 1) r * 0.38f else r
        val an = i * PI.toFloat() / 4 + rot
        if (i == 0) moveTo(x + cos(an) * rr, y + sin(an) * rr) else lineTo(x + cos(an) * rr, y + sin(an) * rr)
    }
    close()
}

private fun DrawScope.drawPopups(f: Frame) {
    for (p in f.c.scene.popups) {
        val a = min(1f, p.life * 2f)
        val pop = (1f - min(1f, (1f - p.life) * 7f)) * 10f // starts slightly low and settles upward
        label(f, p.text, p.x, f.sy(p.y) + pop, 13f, p.color, weight = FontWeight.ExtraBold, spacing = 0.4f, outline = Color.White, alpha = a)
    }
}

private var vignette: Brush? = null
private var vignetteW = 0f
private var vignetteH = 0f
private var vignetteNight = -1

private fun DrawScope.drawScreenTint(f: Frame) {
    val run = f.c.run
    val scene = f.c.scene
    val full = Size(f.fullW, f.h)
    val centre = Offset(f.fullW / 2, f.h * 0.48f)
    val far = max(f.fullW, f.h) * 0.85f
    val nightStep = (f.night * 8).toInt()
    if (vignette == null || vignetteW != f.fullW || vignetteH != f.h || vignetteNight != nightStep) {
        vignette = Brush.radialGradient(0.42f to Color.Transparent, 1f to Color(0xFF0A1428).copy(alpha = 0.2f + nightStep / 8f * 0.12f), center = centre, radius = far)
        vignetteW = f.fullW; vignetteH = f.h; vignetteNight = nightStep
    }
    drawRect(vignette!!, Offset.Zero, full)
    drawGaleEdges(f)
    val depth = run.fallDepth
    if (depth >= 3 && run.status == RunStatus.Playing) {
        val a = (depth - 2) * 0.2f * (0.6f + 0.4f * sin(f.t * 8f))
        drawRect(Brush.radialGradient(0.38f to Color.Transparent, 1f to Color(0xFFDC5046).copy(alpha = a), center = centre, radius = far), Offset.Zero, full)
    }
    if (run.slow > 0) drawRect(Color(0xFF968CEB), Offset.Zero, full, alpha = 0.1f * min(1f, run.slow.toFloat()))
}

/** The warning of a hailstorm: a small caution sign and two words, above where the banners show. */
private fun DrawScope.drawHailWarning(f: Frame) {
    val since = f.c.scene.hailT
    if (since > HAIL_WARNING) return
    val a = smooth(0f, 0.5f, since) * (1f - smooth(HAIL_WARNING - 0.8f, HAIL_WARNING, since))
    val y = f.h * 0.155f
    val words = layout(f, "Hailstorm approaching", 13f, FontWeight.Bold, 0.3f).size.width
    val left = f.fullW / 2 - (words + 24f) / 2
    withTransform({ translate(left + 8f, y); scale(8.5f, 8.5f, Offset.Zero) }) {
        drawPath(CAUTION, f.halo, alpha = a, style = CAUTION_HALO)
        drawPath(CAUTION, Palette.gold, alpha = a, style = CAUTION_EDGE)
        drawPath(CAUTION, Palette.gold, alpha = a)
        drawLine(Palette.ink, Offset(0f, -0.3f), Offset(0f, 0.2f), 0.24f, StrokeCap.Round, alpha = a)
        drawCircle(Palette.ink, 0.14f, Offset(0f, 0.55f), alpha = a)
    }
    label(f, "Hailstorm approaching", left + 24f, y, 13f, f.ink, align = -1, weight = FontWeight.Bold, spacing = 0.3f, outline = f.halo, alpha = a)
}
private const val HAIL_WARNING = 4.5f
private val CAUTION = Path().apply { moveTo(0f, -0.85f); lineTo(0.95f, 0.8f); lineTo(-0.95f, 0.8f); close() }
private val CAUTION_EDGE = Stroke(0.32f, join = androidx.compose.ui.graphics.StrokeJoin.Round)
private val CAUTION_HALO = Stroke(0.75f, join = androidx.compose.ui.graphics.StrokeJoin.Round)

private fun DrawScope.drawBanner(f: Frame) {
    val scene = f.c.scene
    if (scene.bannerT > 3f || scene.bannerText.isEmpty()) return
    val a = smooth(0f, 0.4f, scene.bannerT) * (1f - smooth(2.2f, 3f, scene.bannerT))
    val y = f.h * 0.2f
    val cx = f.fullW / 2
    label(f, scene.bannerKicker, cx, y, 11f, f.ink.copy(alpha = 0.85f), weight = FontWeight.Bold, spacing = 2.2f, outline = f.halo, alpha = a)
    label(f, scene.bannerText, cx, y + 30f, 30f, f.ink, weight = FontWeight.ExtraBold, spacing = 1.5f, outline = f.halo, alpha = a)
    drawLine(f.ink.copy(alpha = 0.5f * a), Offset(cx - 60f * a - 40f, y + 56f), Offset(cx + 60f * a + 40f, y + 56f), 1.5f, StrokeCap.Round)
}
