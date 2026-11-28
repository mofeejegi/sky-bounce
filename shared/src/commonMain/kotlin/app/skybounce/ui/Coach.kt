package app.skybounce.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.Tutorial
import app.skybounce.core.TutorialStep
import app.skybounce.game.CUE_WAIT
import app.skybounce.game.Coach
import app.skybounce.game.GameController
import app.skybounce.game.Palette
import app.skybounce.render.GameArt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What one tutorial step says. [keys] are the key caps shown when there are no touch controls. */
internal class CoachText(val title: String, val body: String, val keys: List<String>)

/**
 * A title and one short line for each step: what to do, in the words of the control this player has
 * (a thumb on the sky, a phone that is leant, or keys). The thumb in the sky shows the rest.
 */
internal fun coachText(step: TutorialStep, touch: Boolean, tilt: Boolean): CoachText = when (step) {
    TutorialStep.Steer -> CoachText(
        "Steer her",
        when {
            tilt -> "Tilt your phone left or right. Land on three trampolines."
            touch -> "Hold the sky left or right of her and she follows your thumb. Land on three trampolines."
            else -> "Hold the left or right arrow key. Land on three trampolines."
        },
        listOf("←", "→"),
    )
    TutorialStep.Perfect -> CoachText(
        "Land in the middle",
        "The glowing middle is a PERFECT. Perfects in a row launch you higher.",
        emptyList(),
    )
    TutorialStep.Boost -> CoachText(
        "Boost in mid-air",
        if (touch) "Tap BOOST in the air for a kick up. It refills when you land."
        else "Press Space in the air for a kick up. It refills when you land.",
        listOf("SPACE"),
    )
    TutorialStep.Dash -> CoachText(
        "Dash sideways",
        if (touch) "Flick the sky sideways, or tap a side of DASH. Teal pickups refill it."
        else "Press Shift to dart the way you are steering. Teal pickups refill it.",
        listOf("SHIFT"),
    )
    else -> CoachText(
        "Don't fall far",
        "Fall five levels below your highest landing and the run ends.",
        emptyList(),
    )
}

/**
 * The tutorial's furniture, shown instead of the altitude and star readouts: a top bar with a way
 * out, and the coach card for the current step. (The thumb that shows each gesture is [GestureCue].)
 */
@Composable
internal fun BoxScope.CoachOverlay(coach: Coach, controller: GameController, touch: Boolean, paused: Boolean) {
    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box8(Palette.amber)
            Spacer(Modifier.width(8.dp))
            Text("PRACTICE SKY", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        }
        Spacer(Modifier.weight(1f))
        Text(
            "SKIP", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass)
                .clickable(role = Role.Button) { controller.finishTutorial() }
                .semantics { contentDescription = "Skip the tutorial" }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
        Spacer(Modifier.width(8.dp))
        IconChip(if (paused) HudIcon.Play else HudIcon.Pause, if (paused) "Resume" else "Pause") { controller.togglePause() }
    }

    val text = coachText(coach.step, touch, coach.tilt)
    Column(
        // With touch controls along the bottom the card goes at the top. Without them (a window with a
        // keyboard) it sits at the bottom left, clear of the trampolines she is climbing toward.
        (if (touch) Modifier.align(Alignment.TopStart).padding(start = 12.dp, end = 12.dp, top = 64.dp)
        else Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 100.dp))
            .widthIn(max = 360.dp).fillMaxWidth()
            .clip(RoundedCornerShape(22.dp)).background(Card).border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Kicker("STEP ${coach.step.ordinal + 1} OF ${Tutorial.STEPS}")
            Spacer(Modifier.weight(1f))
            if (coach.goal > 1) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(coach.goal) { i -> Spacer(Modifier.size(9.dp).clip(CircleShape).background(if (i < coach.progress) Palette.amber else Color(0x2623392F))) }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(text.title, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(3.dp))
        Text(text.body, color = Ink.copy(alpha = 0.82f), fontSize = 13.5.sp, lineHeight = 18.sp)
        if (!touch && text.keys.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (k in text.keys) KeyCap(k) }
        }
        // Where the device can be steered by leaning it, the first step says so and lets the player
        // choose: the same switch as "Tilt to steer" in the settings, and it is kept the same way.
        if (coach.step == TutorialStep.Steer && touch && controller.tiltAvailable) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SteerChoice("TOUCH", "Steer with a thumb on the sky", !coach.tilt, Modifier.weight(1f)) { if (coach.tilt) controller.toggleTilt() }
                SteerChoice("TILT", "Steer by tilting the phone", coach.tilt, Modifier.weight(1f)) { if (!coach.tilt) controller.toggleTilt() }
            }
        }
        if (coach.step == TutorialStep.Fall) {
            Spacer(Modifier.height(10.dp))
            FallBars()
            Spacer(Modifier.height(12.dp))
            BigButton("START CLIMBING", Modifier.fillMaxWidth()) { controller.finishTutorial() }
        }
    }
}

@Composable
private fun Box8(color: Color) = Spacer(Modifier.size(8.dp).clip(CircleShape).background(color))

@Composable
private fun KeyCap(label: String) {
    Text(
        label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0x1423392F)).border(1.5.dp, Color(0x4023392F), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** One of the two ways to steer, in the first step's card; the one in use is filled in. */
@Composable
private fun SteerChoice(label: String, about: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Text(
        label, color = if (chosen) Color.White else Ink, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, textAlign = TextAlign.Center,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (chosen) Ink else Color(0x1423392F))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = if (chosen) "$about, chosen" else about }
            .padding(horizontal = 10.dp, vertical = 12.dp),
    )
}

/**
 * The fall meter as it fills during a fall, played over and over on the last card: five bars lighting
 * one after another, amber and then (from the third) coral, exactly as the real one in the corner does.
 */
@Composable
private fun FallBars() {
    val beat = rememberInfiniteTransition().animateFloat(0f, FALL_LOOP, infiniteRepeatable(tween(FALL_LOOP.toInt(), easing = LinearEasing), RepeatMode.Restart))
    Canvas(Modifier.size(width = 146.dp, height = 10.dp).semantics { contentDescription = "Five bars count the fall" }) {
        val ms = beat.value
        // one more every quarter of a second, all five held for a good second (that is the run ending), then cleared
        val lit = if (ms > FALL_LOOP - 450f) 0 else ((ms - 250f) / 260f + 1f).toInt().coerceIn(0, 5)
        val gap = 6.dp.toPx()
        val w = (size.width - gap * 4) / 5
        val corner = CornerRadius(size.height / 2)
        for (i in 0 until 5) {
            val color = if (i >= lit) Color(0x2623392F) else if (lit >= 3) Palette.coral else Palette.amber
            drawRoundRect(color, topLeft = Offset(i * (w + gap), 0f), size = Size(w, size.height), cornerRadius = corner)
        }
    }
}

private const val FALL_LOOP = 3100f

// ---- The gesture hint -------------------------------------------------------------------

/** What the hint remembers from frame to frame: which showing it is on, and where that one runs from and to. */
private class Cue {
    var cycle = -1
    var from = 0f
    var to = 0f
    var dir = 1f
    /** The canvas's left edge in the window, in pixels: the game's own coordinates start at the window's. */
    var left = 0f
}

/**
 * The gesture each step asks for, shown by painted hands doing it with their thumbs where the player's
 * own would be. To steer there are two, one at each side as a phone is held: each in turn presses the
 * sky on its side of her and drags a little further out, the one toward the next trampoline first. To
 * dash, the right thumb flicks sideways (and, on every other showing, the left thumb taps that side of
 * DASH); to boost, the right thumb taps BOOST. Steering by tilt is a held phone that leans toward the
 * next trampoline instead. A ring stays round a pad for as long as it is down, and a pale smear on the
 * glass shows where it has been.
 *
 * It plays only while the player has been idle for [CUE_WAIT] seconds ([GameController.coachIdle]),
 * so it is gone the moment they touch, and comes back if they stop. Everything is moved in the draw
 * phase (a few images, a ring and a stroke or two a frame; nothing composed or laid out again), and it
 * never takes a touch.
 */
@Composable
internal fun BoxScope.GestureCue(coach: Coach, controller: GameController, art: GameArt) {
    if (coach.step == TutorialStep.Perfect || coach.step == TutorialStep.Fall || coach.step == TutorialStep.Done) return
    val cue = remember { Cue() }
    val density = LocalDensity.current
    val ring = remember(density) { Stroke(with(density) { 2.5.dp.toPx() }) }
    val glow = remember(density) { Brush.radialGradient(listOf(Color(0xB3FFFFFF), Color(0x40FFFFFF), Color(0x00FFFFFF)), Offset.Zero, with(density) { GLOW.dp.toPx() }) }
    val boostReady = controller.hud.rescue
    val step = coach.step
    val tilt = coach.tilt
    Canvas(Modifier.matchParentSize().onGloballyPositioned { cue.left = it.positionInRoot().x }) {
        controller.frame // read: the hint moves on every frame
        val t = controller.coachIdle - CUE_WAIT
        if (t < 0f) { cue.cycle = -1; return@Canvas }
        val w = size.width
        val h = size.height
        val herX = controller.viewOffsetX + controller.playerX * controller.viewScale - cue.left
        val aimX = controller.viewOffsetX + controller.coachAim() * controller.viewScale - cue.left
        // which way the next trampoline lies; when she is right under it, the way with more room
        val toward = if (abs(aimX - herX) > 10.dp.toPx()) (if (aimX > herX) 1f else -1f) else if (herX < w / 2) 1f else -1f
        val edge = 46.dp.toPx()
        val y = h - STEER_UP.dp.toPx()
        when {
            step == TutorialStep.Steer && tilt -> {
                // lean toward the next trampoline, hold it there, come back level
                val u = cue.turn(t, TILT_LOOP, toward)
                val a = seg(u, 0f, 0.18f) * (1f - seg(u, 1.72f, 1.92f))
                val lean = ease(seg(u, 0.25f, 0.6f)) * (1f - ease(seg(u, 1.25f, 1.6f)))
                phone(art.tiltPhone, w / 2, h - 300.dp.toPx(), cue.dir * 20f * lean, a, 176.dp.toPx())
            }
            step == TutorialStep.Steer -> {
                // Two thumbs, resting either side. Each in turn comes down, drags outward, holds and lifts:
                // "hold left of her to go left, right to go right". The one toward the next trampoline goes first.
                val u = cue.turn(t, STEER_LOOP, toward)
                val shown = seg(t, 0f, 0.25f)
                for (turn in 0..1) {
                    val side = if (turn == 0) cue.dir else -cue.dir // -1 the left hand, 1 the right
                    val v = u - turn * STEER_LOOP / 2
                    val press = ease(seg(v, 0.2f, 0.36f)) * (1f - ease(seg(v, 1.36f, 1.5f)))
                    val out = ease(seg(v, 0.46f, 0.9f)) * (1f - ease(seg(v, 1.5f, 1.72f)))
                    val rest = w / 2 + side * STEER_APART.dp.toPx()
                    val x = rest + side * STEER_DRAG.dp.toPx() * out
                    if (press > 0f) {
                        drawLine(Color.White, Offset(rest, y), Offset(x, y), 12.dp.toPx(), StrokeCap.Round, alpha = 0.3f * press * shown)
                        touchMarks(glow, ring, x, y, press * shown, seg(v, 0.3f, 0.8f))
                    }
                    // (the one that is not pressing waits lifted, just off the glass)
                    thumb(art.thumb, x, y, 0f, side < 0, press, shown, THUMB.dp.toPx())
                }
            }
            step == TutorialStep.Dash && (t / DASH_LOOP).toInt() % 2 == 0 -> {
                // a flick: down, across in a tenth of a second and straight off the glass (a slow one would be copied as steering)
                val u = cue.turn(t, DASH_LOOP, toward)
                if (cue.from == 0f) cue.from = (herX - cue.dir * 36.dp.toPx()).coerceIn(edge, w - edge)
                val a = seg(u, 0f, 0.08f) * (1f - seg(u, 0.36f, 0.5f))
                val press = ease(seg(u, 0.02f, 0.12f)) * (1f - seg(u, 0.32f, 0.39f))
                val k = seg(u, 0.2f, 0.31f).let { 1f - (1f - it) * (1f - it) }
                val far = FLICK.dp.toPx()
                val x = cue.from + cue.dir * far * k
                // the mark it leaves on the glass: thin where it began, broad where it left, fading once the thumb is gone
                val left = 1f - seg(u, 0.38f, 0.66f)
                if (k > 0f && left > 0f) for (i in 0 until 4) {
                    drawLine(
                        Color.White, Offset(cue.from + cue.dir * far * k * i / 4f, y), Offset(cue.from + cue.dir * far * k * (i + 1) / 4f, y),
                        (5f + 4f * i).dp.toPx(), StrokeCap.Round, alpha = left * (0.14f + 0.14f * i),
                    )
                }
                touchMarks(glow, ring, x, y, press * a, seg(u, 0.12f, 0.46f), cue.from)
                // (it carries on a little way as it lifts: off the glass, not to a stop on it)
                thumb(art.thumb, x + cue.dir * 30.dp.toPx() * seg(u, 0.31f, 0.5f), y, cue.dir * 7f * k, false, press, a, THUMB.dp.toPx())
            }
            step == TutorialStep.Dash -> {
                // on every other showing, the button: the left thumb on the side of DASH that lies the same way
                val u = cue.turn(t, DASH_LOOP, toward)
                // DASH is 148 x 68 dp, 16 dp in from the left and 22 dp up: its halves are centred 53 and 127 dp in
                tap(art.thumb, glow, ring, u, (if (cue.dir > 0) 127 else 53).dp.toPx(), h - 48.dp.toPx(), true)
            }
            step == TutorialStep.Boost -> {
                val u = cue.turn(t, TAP_LOOP, toward)
                // BOOST is 100 dp round, 16 dp in from the right and 22 dp up: the pad comes down on its lower edge, so its name still shows
                if (boostReady) tap(art.thumb, glow, ring, u, w - 62.dp.toPx(), h - 44.dp.toPx(), false)
            }
        }
    }
}

/** Seconds into the current showing; a new showing notes which way the next trampoline lies. */
private fun Cue.turn(t: Float, loop: Float, toward: Float): Float {
    val c = (t / loop).toInt()
    if (c != cycle) { cycle = c; dir = toward; from = 0f }
    return t - c * loop
}

/** A tap on a button: the hand comes in along its own arm from clear of the button, the thumb presses, and it draws straight back. [mirror] is the left hand. */
private fun DrawScope.tap(image: ImageBitmap, glow: Brush, ring: Stroke, u: Float, x: Float, y: Float, mirror: Boolean) {
    val a = seg(u, 0f, 0.14f) * (1f - seg(u, 0.6f, 0.8f))
    val near = ease(seg(u, 0.04f, 0.26f)) * (1f - ease(seg(u, 0.4f, 0.7f)))
    val press = seg(u, 0.24f, 0.31f) * (1f - seg(u, 0.38f, 0.46f))
    // drawn back along the arm, which runs down and outward from the thumb at about 45 degrees
    val away = (1f - near) * 34.dp.toPx()
    touchMarks(glow, ring, x, y, press * a, seg(u, 0.3f, 0.72f))
    thumb(image, x + (if (mirror) -away else away), y + away, 0f, mirror, press, a, TAP_THUMB.dp.toPx())
}

/**
 * Where the pad meets the glass: a soft light under it and a ring round it for as long as it is down
 * ([down] 0..1), and a second ring that spreads from where it first touched ([spread] 0..1, at
 * [spreadX] when that is not where the pad is now).
 */
private fun DrawScope.touchMarks(glow: Brush, ring: Stroke, x: Float, y: Float, down: Float, spread: Float, spreadX: Float = x) {
    if (down > 0.01f) {
        withTransform({ translate(x, y) }) { drawCircle(glow, GLOW.dp.toPx(), Offset.Zero, alpha = down) }
        drawCircle(Color.White, RING.dp.toPx(), Offset(x, y), alpha = 0.9f * down, style = ring)
    }
    if (spread > 0f && spread < 1f) drawCircle(Color.White, (RING + 40f * spread).dp.toPx(), Offset(spreadX, y), alpha = (1f - spread) * 0.8f, style = ring)
}

/**
 * The painted hand with its thumb's pad at ([x], [y]), [tall] pixels high. It is a right hand, its
 * thumb reaching up and to the left and its sleeve running off down and to the right; [mirror] makes
 * it the left hand. [angle] turns it about the pad, in degrees. Lifted ([press] 0) it is a little
 * larger and drawn back along its arm, off the glass; pressed, the pad is on the spot. (One image a
 * hand and no shadow under it: a second, tinted copy as its shadow doubled what the hint costs.)
 */
private fun DrawScope.thumb(image: ImageBitmap, x: Float, y: Float, angle: Float, mirror: Boolean, press: Float, alpha: Float, tall: Float) {
    if (alpha <= 0.01f) return
    val wide = tall * image.width / image.height
    val s = 1f + (1f - press) * 0.06f
    val back = (1f - press) * 7.dp.toPx()
    val size = IntSize(wide.toInt(), tall.toInt())
    val at = IntOffset((-THUMB_PAD_X * wide).toInt(), (-THUMB_PAD_Y * tall).toInt())
    val whole = IntSize(image.width, image.height)
    withTransform({ translate(x + (if (mirror) -back else back), y + back); rotate(angle, Offset.Zero); scale(if (mirror) -s else s, s, Offset.Zero) }) {
        drawImage(image, IntOffset.Zero, whole, at, size, alpha = alpha)
    }
}

/** The held phone, leaning by [angle] degrees about the middle of its screen, [tall] pixels high. */
private fun DrawScope.phone(image: ImageBitmap, x: Float, y: Float, angle: Float, alpha: Float, tall: Float) {
    if (alpha <= 0.01f) return
    val wide = tall * image.width / image.height
    withTransform({ translate(x, y); rotate(angle, Offset.Zero) }) {
        drawImage(image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset((-TILT_MID_X * wide).toInt(), (-TILT_MID_Y * tall).toInt()), IntSize(wide.toInt(), tall.toInt()), alpha = alpha)
    }
}

private fun seg(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun ease(u: Float): Float = u * u * (3f - 2f * u)

/** Where the thumb's pad and the middle of the phone's screen are in their paintings, as fractions (printed by `node art/build.mjs tutor`). */
private const val THUMB_PAD_X = 0.073f
private const val THUMB_PAD_Y = 0.065f
private const val TILT_MID_X = 0.376f
private const val TILT_MID_Y = 0.353f

/**
 * Sizes in dp. The hand's painting is [THUMB] high when it steers or flicks (its thumb is then about
 * 32 dp across) and [TAP_THUMB] when it taps a button. To steer, the two pads rest [STEER_APART] either
 * side of the middle and [STEER_UP] above the bottom (clear of the buttons, sleeves and all), and each
 * drags [STEER_DRAG] further out. [FLICK] is how far a flick goes, [RING] the ring round a pad and
 * [GLOW] the light under it.
 */
private const val THUMB = 236f
private const val TAP_THUMB = 220f
private const val STEER_UP = 296f
private const val STEER_APART = 86f
private const val STEER_DRAG = 36f
private const val FLICK = 96f
private const val RING = 25f
private const val GLOW = 44f

/** How long one showing of each hint lasts, in seconds, the pause before the next included. */
private const val STEER_LOOP = 3.6f
private const val TILT_LOOP = 2.6f
private const val DASH_LOOP = 1.7f
private const val TAP_LOOP = 1.5f
