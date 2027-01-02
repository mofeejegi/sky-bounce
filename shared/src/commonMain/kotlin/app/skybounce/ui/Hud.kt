package app.skybounce.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import kotlin.math.min
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.skybounce.core.Profile
import app.skybounce.core.RunSummary
import app.skybounce.core.grouped
import app.skybounce.game.Catalog
import app.skybounce.game.FiendMode
import app.skybounce.game.Screen
import app.skybounce.render.GameArt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.RunStatus
import app.skybounce.game.GameController
import app.skybounce.game.Overlay
import app.skybounce.game.Palette
import app.skybounce.platform.safeArea
import app.skybounce.platform.settled
import app.skybounce.render.Kept
import app.skybounce.render.Ribbons
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class HudIcon { Pause, Play, Restart, Left, Right }

/** The mark of a mission that begins again with the next run. */
@Composable
internal fun StartsOver() = Canvas(Modifier.size(16.dp).semantics { contentDescription = "Starts over" }) { drawHudIcon(HudIcon.Restart, Muted) }

private fun DrawScope.drawHudIcon(icon: HudIcon, color: Color) {
    val w = size.minDimension
    val stroke = Stroke(w * 0.11f, cap = StrokeCap.Round)
    val c = center
    when (icon) {
        HudIcon.Pause -> {
            drawLine(color, Offset(c.x - w * 0.15f, c.y - w * 0.24f), Offset(c.x - w * 0.15f, c.y + w * 0.24f), w * 0.13f, StrokeCap.Round)
            drawLine(color, Offset(c.x + w * 0.15f, c.y - w * 0.24f), Offset(c.x + w * 0.15f, c.y + w * 0.24f), w * 0.13f, StrokeCap.Round)
        }
        HudIcon.Play -> drawPath(Path().apply { moveTo(c.x - w * 0.16f, c.y - w * 0.26f); lineTo(c.x + w * 0.28f, c.y); lineTo(c.x - w * 0.16f, c.y + w * 0.26f); close() }, color)
        HudIcon.Restart -> {
            drawArc(color, -60f, 300f, false, Offset(c.x - w * 0.26f, c.y - w * 0.26f), androidx.compose.ui.geometry.Size(w * 0.52f, w * 0.52f), style = stroke)
            drawPath(Path().apply { moveTo(c.x + w * 0.02f, c.y - w * 0.4f); lineTo(c.x + w * 0.22f, c.y - w * 0.24f); lineTo(c.x - w * 0.02f, c.y - w * 0.1f); close() }, color)
        }
        HudIcon.Left, HudIcon.Right -> {
            val d = if (icon == HudIcon.Left) -1 else 1
            drawLine(color, Offset(c.x - d * w * 0.26f, c.y), Offset(c.x + d * w * 0.26f, c.y), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(c.x + d * w * 0.26f, c.y), Offset(c.x + d * w * 0.04f, c.y - w * 0.2f), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(c.x + d * w * 0.26f, c.y), Offset(c.x + d * w * 0.04f, c.y + w * 0.2f), stroke.width, StrokeCap.Round)
        }
    }
}

@Composable
internal fun IconChip(icon: HudIcon, label: String, active: Boolean = false, size: Dp = 40.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (active) Ink else Glass)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.5f)) { drawHudIcon(icon, if (active) Color.White else Ink) }
    }
}

@Composable
private fun Pill(text: String, background: Brush, color: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp,
        modifier = modifier.clip(RoundedCornerShape(50)).background(background).padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

private fun solid(c: Color) = Brush.linearGradient(listOf(c, c))

/**
 * The heads-up display laid over the full-screen playfield, kept to what the sky itself does not show:
 * the height and the stars in one slim pill, pause and restart, and (only while she is falling) how far
 * she has fallen. Everything else is shown where it happens: the boost and the dashes on their buttons,
 * safety balloons tied to her, a charged bounce as lightning round her, the slow sky as her bubble.
 *
 * Only [RunReadout] reads the fast-changing height; nothing else recomposes while flying.
 */
@Composable
fun BoxScope.Hud(controller: GameController, art: GameArt, touchControls: Boolean) {
    val hud = controller.hud
    val bottomPad = if (touchControls) 128.dp else 52.dp // clear of the BOOST button (100 dp tall), or of the keyboard's boost marker
    val playing = hud.status == RunStatus.Playing

    // two players have a HUD of their own: one clock, and a height for each half
    if (controller.rival != null) { RaceHud(controller, two = true); return }
    val coach = controller.coach
    if (coach != null) {
        // the tutorial: its coach card takes the place of the height, stars and run buttons
        CoachOverlay(coach, controller, touchControls, hud.status == RunStatus.Paused)
    } else {
        TopBar(hud.status == RunStatus.Paused, controller, art)
    }
    if (controller.race != null) RaceHud(controller, two = false)
    else Box(Modifier.align(Alignment.BottomEnd).padding(end = 44.dp, bottom = bottomPad)) { FallMeter(hud.fall) }
    if (touchControls) TouchControls(controller, hud.dash, playing, hud.rescue && playing, hud.boost, hud.frozen, art)
    else if (coach == null) KeyMarkers(controller, hud.dash, hud.rescue && playing, hud.boost, hud.frozen, art)
    // the tutorial's thumb goes over the buttons it taps
    if (coach != null && touchControls && playing) GestureCue(coach, controller, art)
}

@Composable
private fun BoxScope.TopBar(paused: Boolean, controller: GameController, art: GameArt) {
    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RunReadout(controller, art)
        Spacer(Modifier.weight(1f))
        // (a result card has buttons of its own)
        if (controller.overlay == Overlay.None) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconChip(if (paused) HudIcon.Play else HudIcon.Pause, if (paused) "Resume" else "Pause") { controller.togglePause() }
            IconChip(HudIcon.Restart, "Restart") { controller.restart() }
        }
    }
}

/**
 * Height and stars this run, in one slim pill in the top corner (her peak is marked on the height ruler
 * and her best is the ribbon in the sky, so neither is repeated here). It is the only part of the HUD
 * that shows fast-changing numbers: they are read and drawn in the draw phase, so
 * a changing value never triggers recomposition or layout.
 */
@Composable
private fun RunReadout(controller: GameController, art: GameArt) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val face = LocalTextStyle.current.fontFamily
    val big = remember(face) { TextStyle(color = Ink, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, fontFamily = face) }
    val unit = remember(face) { TextStyle(color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = face) }
    val count = remember(face) { TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, fontFamily = face) }
    // The pill is drawn here too, as wide as what is in it: a fixed pill is mostly empty at the start
    // of a run and too small high up. (The canvas itself stays one size, so nothing is laid out again.)
    Canvas(Modifier.size(width = 210.dp, height = 36.dp).semantics { contentDescription = "Height and stars this run" }) {
        val left = 13.dp.toPx()
        val number = measurer.measure(controller.altitude.toString(), big, softWrap = false, maxLines = 1)
        val m = measurer.measure(" m", unit, softWrap = false, maxLines = 1)
        val stars = measurer.measure(controller.runStars.toString(), count, softWrap = false, maxLines = 1)
        val icon = 15.dp.toPx()
        val at = left + number.size.width + m.size.width + 10.dp.toPx()
        val width = min(size.width, at + icon + 4.dp.toPx() + stars.size.width + left)
        drawRoundRect(Color(0x99FFFFFF), size = androidx.compose.ui.geometry.Size(width, size.height), cornerRadius = CornerRadius(size.height / 2f))
        val top = (size.height - number.size.height) / 2
        drawText(number, topLeft = Offset(left, top))
        drawText(m, topLeft = Offset(left + number.size.width, top + number.lastBaseline - m.lastBaseline))
        drawImage(
            art.star, IntOffset.Zero, IntSize(art.star.width, art.star.height),
            IntOffset(at.toInt(), ((size.height - icon) / 2).toInt()), IntSize(icon.toInt(), icon.toInt()),
        )
        drawText(stars, topLeft = Offset(at + icon + 4.dp.toPx(), (size.height - stars.size.height) / 2))
    }
}

/**
 * With a keyboard there are no buttons to show them, so two small markers in the bottom corners do: the
 * dashes left (and its key) on the left, and whether the boost is ready on the right, where the touch
 * buttons would be. There is no boost marker in the hard mode, which has no boost.
 */
@Composable
private fun BoxScope.KeyMarkers(controller: GameController, dashes: Int, boostReady: Boolean, boost: Boolean, frozen: Int, art: GameArt) {
    val dash = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp)
    val lift = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp)
    // (frozen, they are a good deal larger than they are otherwise: nobody looks at them until they are needed)
    Thaw(frozen > 0, dash) {
        if (frozen > 0) Frozen("DASH", frozen, controller, art, DASH_BLUE, Modifier.size(132.dp, 48.dp))
        else KeyMarker("SHIFT", if (dashes > 1) "DASH ×$dashes" else "DASH", dashes > 0, Color(0xFF2E9AA8), Modifier)
    }
    if (boost) Thaw(frozen > 0, lift) {
        if (frozen > 0) Frozen("BOOST", frozen, controller, art, BOOST_AMBER, Modifier.size(132.dp, 48.dp))
        else KeyMarker("SPACE", "BOOST", boostReady, Palette.amber, Modifier)
    }
}

@Composable
private fun KeyMarker(key: String, label: String, ready: Boolean, color: Color, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(if (ready) Glass else Color(0x59FFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = "$label ${if (ready) "ready" else "not ready"}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (ready) color else Color(0xFFB9C4BE)))
        Spacer(Modifier.width(7.dp))
        Text(label, color = if (ready) Ink else Muted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
        Spacer(Modifier.width(7.dp))
        Text(
            key, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
            modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0x1F23392F)).padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** How far she has fallen of the five levels she can: shown only while she is below her best landing. */
@Composable
private fun FallMeter(fall: Int) {
    AnimatedVisibility(fall > 0, enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Glass).padding(horizontal = 9.dp, vertical = 8.dp).semantics { contentDescription = "Fallen $fall of 5 levels" },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(5) { i ->
                val on = i < fall
                Box(Modifier.size(width = 12.dp, height = 6.dp).clip(RoundedCornerShape(3.dp)).background(if (!on) Color(0x2623392F) else if (fall >= 3) Palette.coral else Palette.amber))
            }
        }
    }
}

/** The run summary, a mini-game's result and the pause card, each over a scrim that covers the whole window. */
@Composable
fun RunOverlays(controller: GameController, art: GameArt) {
    val overlay = controller.overlay
    val paused = controller.hud.status == RunStatus.Paused
    // The scrim fills the whole window, under the status and navigation bars as well; only the card
    // keeps inside the safe area. (The HUD itself is laid out inside the safe area: see GameScreen.)
    val safe = Modifier.fillMaxSize().windowInsetsPadding(safeArea())
    if (overlay is Overlay.GameOver) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x1AF0F8F2), Color(0x66142620))))) {
            Box(safe, contentAlignment = Alignment.Center) { SummaryCard(overlay.summary, controller, art) }
        }
    } else if (overlay is Overlay.DashOver) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x1AF0F8F2), Color(0x66142620))))) {
            Box(safe, contentAlignment = Alignment.Center) { DashCard(overlay, controller, art) }
        }
    } else if (overlay is Overlay.MiniOver) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x1AF0F8F2), Color(0x66142620))))) {
            Box(safe, contentAlignment = Alignment.Center) { MiniCard(overlay, controller) }
        }
    } else if (paused) {
        Box(Modifier.fillMaxSize().background(Color(0x4D142620))) {
            Box(safe, contentAlignment = Alignment.Center) { OverlayCard {
                Heading("Taking a breath", 28.sp, align = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                if (controller.coach == null && controller.race == null) {
                    CardLabel("Missions")
                    MissionList(controller.observedProfile(), art)
                    Spacer(Modifier.height(12.dp))
                }
                SoundToggles(controller)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Continue", Modifier.weight(1f)) { controller.togglePause() }
                    BigButton(if (controller.coach != null) "Menu" else if (controller.race != null) "End turn" else "End run", Modifier.weight(1f), kind = ButtonKind.Quiet) { controller.open(if (controller.race != null) Screen.Dash else Screen.Menu) }
                }
            } }
        }
    }
}

/** The colour of everything that marks the hard no-boost mode: the HUD chip, the menu switch, the scores tag. */
internal val NoBoostBrush = Brush.linearGradient(listOf(Color(0xFF8E5BD0), Color(0xFF5B3A9C)))

@Composable
private fun OverlayCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.padding(20.dp).widthIn(max = 420.dp)
            .paper(RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, content = content,
    )
}

/** A card whose [buttons] stay in sight at its foot: on a short screen the [content] scrolls above them, under a line that says there is more. */
@Composable
private fun FootedCard(buttons: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.padding(20.dp).widthIn(max = 420.dp).paper(RoundedCornerShape(28.dp))) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(start = 22.dp, end = 22.dp, top = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, content = content,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (scroll.canScrollForward) Color(0x3323392F) else Color.Transparent))
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 13.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = buttons)
    }
}

/** What a card is about, on a small tab over its number. */
@Composable
internal fun KickerPill(text: String) {
    Text(
        text, color = Gold, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.clip(PillShape).background(Color(0x33F2A541)).padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** The heading of a group inside a card. */
@Composable
internal fun CardLabel(text: String) = Heading(text, 16.sp, Modifier.fillMaxWidth().padding(bottom = 2.dp))

/** The number a card is about. */
@Composable
private fun BigNumber(text: String) = Heading(text, 52.sp, spacing = (-1).sp, maxLines = 1)

// ---------------------------------------------------------------- the 90-Second Dash

internal val Coral = Color(0xFFD9604C)

/**
 * What the Dash adds to a run's HUD: the clock at the top, the count of three before it starts and,
 * for two players, each half's height and keys in place of the one-player readout and buttons.
 */
@Composable
private fun BoxScope.RaceHud(controller: GameController, two: Boolean) {
    val left = controller.raceSeconds
    val count = controller.raceCount
    val paused = controller.hud.status == RunStatus.Paused
    // the clock: plain until the last ten seconds, then the colour of a warning
    // (one player keeps the height and the run buttons along the top, so the clock sits under them)
    Column(Modifier.align(Alignment.TopCenter).padding(top = if (two) 10.dp else 58.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "${left / 60}:${(left % 60).toString().padStart(2, '0')}",
            color = if (left <= 10) Color.White else Ink, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (left <= 10) Coral else Color(0xD9FFFFFF)).padding(horizontal = 18.dp, vertical = 4.dp)
                .semantics { contentDescription = "$left seconds left" },
        )
        if (!two && controller.board.best > 0 && controller.ghostName.isNotEmpty()) {
            controller.boardVersion // read: the board can change between turns
            Spacer(Modifier.height(6.dp))
            Text(
                "GHOST · ${controller.ghostName} · ${grouped(controller.board.best)} m", color = Ink.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
    if (two) {
        val second = controller.rival
        Row(Modifier.fillMaxSize()) {
            for ((i, half) in listOf(controller, second).withIndex()) Box(Modifier.weight(1f).fillMaxSize().padding(12.dp)) {
                // the best height so far, which is what the turn is scored on; the second player's sits clear of the clock and the pause button
                if (half != null) Text(
                    "P${i + 1}  ·  ${grouped(half.peak)} m", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp,
                    modifier = Modifier.align(if (i == 0) Alignment.TopStart else Alignment.TopEnd).padding(end = if (i == 0) 0.dp else 52.dp).clip(RoundedCornerShape(50)).background(Color(0x99FFFFFF)).padding(horizontal = 13.dp, vertical = 7.dp),
                )
                Text(
                    if (i == 0) "A  D  STEER  ·  W  BOOST  ·  S  DASH" else "←  →  STEER  ·  ↑  BOOST  ·  ↓  DASH",
                    color = Ink.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        if (controller.overlay == Overlay.None) Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            IconChip(if (paused) HudIcon.Play else HudIcon.Pause, if (paused) "Resume" else "Pause") { controller.togglePause() }
        }
    }
    if (count > 0 && !paused) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("GET READY", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xB323392F)).padding(horizontal = 14.dp, vertical = 6.dp))
        Spacer(Modifier.height(8.dp))
        Text("$count", color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Black, style = LocalTextStyle.current.copy(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC142620), Offset(0f, 4f), 18f)))
    }
}

@Composable
internal fun LetterKey(text: String, wide: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.pressable(onClick = onClick).size(width = if (wide) 72.dp else 36.dp, height = 38.dp).clip(RoundedCornerShape(10.dp)).background(PaperWell)
            .border(1.dp, Color(0xFFE2D5B8), RoundedCornerShape(10.dp)).semantics { contentDescription = if (wide) "Delete" else text },
        contentAlignment = Alignment.Center,
    ) { Heading(text, if (wide) 14.sp else 17.sp) }
}

/** The Dash's board, best first: place, initials and height. [marked] places are the turns just made. */
@Composable
internal fun DashBoardList(controller: GameController, marked: List<Int> = emptyList(), rows: Int = app.skybounce.core.DashBoard.SIZE) {
    controller.boardVersion // read: recompose when the board changes
    val entries = controller.board.entries
    if (entries.isEmpty()) {
        Body("Nobody yet. The first turn goes straight to the top.", Modifier.fillMaxWidth().padding(vertical = 4.dp))
        return
    }
    // the top of the board, and always the rows just made, wherever they are
    val shown = (entries.indices.take(rows) + marked).distinct().sorted()
    for (i in shown) {
        val e = entries.getOrNull(i) ?: continue
        val mine = i in marked
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (mine) Color(0x40F2A541) else Color.Transparent).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Place(i)
            Spacer(Modifier.width(12.dp))
            Heading(e.name, 17.sp, Modifier.weight(1f), spacing = 2.sp)
            Heading("${grouped(e.score)} m", 17.sp)
        }
    }
}

/** How a mini-game ended: the level that was beaten (or the time it took) and the best, or the goal again after a loss. */
@Composable
private fun MiniCard(o: Overlay.MiniOver, controller: GameController) {
    OverlayCard {
        KickerPill("${title(o.game.title)}, ${if (o.won || o.game.timed) "a mini-game" else o.game.words(o.score)}")
        Spacer(Modifier.height(8.dp))
        if (o.won) {
            BigNumber(o.game.words(o.score).replaceFirstChar { it.uppercase() })
            Text(
                if (o.game.timed) (if (o.newBest) "Your best time." else "Your best is ${o.game.words(o.best)}.")
                else if (o.newBest) "Beaten. Your highest yet." else "Beaten. Your highest is ${o.game.words(o.best)}.",
                color = if (o.newBest) Gold else Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
        } else {
            Heading(if (controller.scene.fiendMode == FiendMode.Caught) "The Keeper caught you." else if (controller.scene.crushed) "The rock landed on you." else "Not this time.", 27.sp, align = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(controller.miniGoal(o.game), color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (o.best > 0) Text("Your ${if (o.game.timed) "best" else "highest"} is ${o.game.words(o.best)}.", color = Muted, fontSize = 12.5.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Again", Modifier.weight(1f)) { controller.restart() }
            BigButton("All games", Modifier.weight(1f), kind = ButtonKind.Quiet) { controller.open(Screen.Minis) }
        }
    }
}

/** How near the run came to the best it had to beat, or by how much it passed it. (A first run had none.) */
@Composable
private fun BestLine(s: RunSummary) {
    if (s.bestBefore <= 0) return
    val whose = if (s.daily) "today's best" else if (s.noBoost) "your no-boost best" else "your best"
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (s.short > 0) "${grouped(s.short)} m from $whose" else if (s.newBest) "${grouped(s.score - s.bestBefore)} m past $whose" else "Level with $whose",
            color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
        )
        Text("${grouped(s.bestBefore)} m", color = Muted, fontSize = 11.5.sp, maxLines = 1)
    }
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().height(8.dp).clip(PillShape).background(Color(0xFFE6DCC6))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(min(1f, s.score.toFloat() / s.bestBefore)).clip(PillShape).background(if (s.short > 0) Palette.amber else Leaf))
    }
}

/** How a run ended: its height and how near that came to the best, what it paid, the way to the next world, finished missions and the next ones. */
@Composable
private fun SummaryCard(s: RunSummary, controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    FootedCard(buttons = {
        BigButton("Play again", Modifier.weight(1.35f)) { controller.restart() } // (the wider of the two, so that its words fit on the smallest phone)
        BigButton("Menu", Modifier.weight(1f), kind = ButtonKind.Quiet) { controller.open(Screen.Menu) }
    }) {
        KickerPill(
            when {
                s.newBest && s.daily -> "Today's best"
                s.newBest && s.noBoost -> "New no-boost best"
                s.newBest -> "New personal best"
                s.daily -> if (s.close) "Daily sky, so close!" else "Daily sky"
                controller.scene.fiendMode == FiendMode.Caught -> "The Keeper caught you. Go again."
                controller.scene.crushed -> "The rock landed on you. Go again."
                s.close -> "So close!"
                else -> "A little fall. A fresh start."
            },
        )
        Spacer(Modifier.height(8.dp))
        BigNumber("${grouped(s.score)} m")
        Text(
            "${Catalog.worlds[s.world].title}${if (s.noBoost) ", no boost" else ""}, ${s.bounces} ${if (s.bounces == 1) "bounce" else "bounces"}, ${s.pickups} ${if (s.pickups == 1) "power-up" else "power-ups"}",
            color = Muted, fontSize = 12.5.sp, textAlign = TextAlign.Center,
        )
        BestLine(s)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Stars collected", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Stars(grouped(s.starsCollected), art)
            }
            if (s.multiplier > 1.0) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rank ${s.rankAfter} bonus ×${Catalog.multiplier(s.multiplier)}", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Stars("+${grouped(s.starsBanked - s.streakBonus - s.starsCollected)}", art)
            }
            if (s.streakBonus > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily streak, day ${s.streak}", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Stars("+${s.streakBonus}", art)
            }
            if (s.missionStars > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (s.missionsCompleted.size == 1) "Mission" else "${s.missionsCompleted.size} missions", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Stars("+${s.missionStars}", art)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your stars now", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Stars(grouped(s.starsNow), art, color = Gold, size = 18.dp, fontSize = 17)
            }
        }
        // the next world: how far short of it the run ended, or that it is open now
        val opened = s.opened.lastOrNull()
        if (opened != null || s.nextWorld > 0) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(WellShape).background(if (opened != null) Color(0x333FAE86) else PaperWell).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(art.planets[opened ?: s.nextWorld], null, Modifier.size(34.dp))
                Spacer(Modifier.width(12.dp))
                if (opened != null) Text("${Catalog.worlds[opened].title} is open! You can start there from now on.", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp)
                else Profile.wayTo(s.nextWorld, s.world).let { at -> WayBar("${grouped(at - s.score)} m from ${nameOf(s.nextWorld)}", "${grouped(at)} m", s.score.toFloat() / at) }
            }
        }
        if (s.rankAfter > s.rankBefore) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(WellShape).background(Color(0x333FAE86)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(art.rankIcon, null, Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text("Rank ${s.rankAfter}! Every run now pays ×${Catalog.multiplier(profile.multiplier)} stars.", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp)
            }
        }
        if (s.missionsCompleted.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            CardLabel(if (s.missionsCompleted.size == 1) "Mission complete" else "Missions complete")
            for (m in s.missionsCompleted) MissionRow(m, m.target, true, art)
        }
        Spacer(Modifier.height(12.dp))
        // (the missions that have to be done in one run begin again with the next: those that had got somewhere are marked)
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(if (s.missionsCompleted.isEmpty()) "Missions" else "Next missions", 16.sp, Modifier.weight(1f))
            if ((0 until Profile.SLOTS).any { startsOver(profile, it) }) {
                StartsOver()
                Text("starts over", color = Muted, fontSize = 11.5.sp, maxLines = 1)
            }
        }
        MissionList(profile, art, over = true)
    }
}

/**
 * Runs [onPress] the instant a finger touches down. A normal click fires on release, which makes game
 * actions feel late; boost and dash use this instead. [pressed] reports the held state for feedback.
 */
private fun Modifier.pressDown(enabled: Boolean, pressed: (Boolean) -> Unit, onPress: () -> Unit): Modifier =
    pointerInput(enabled) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false).consume()
            if (enabled) onPress()
            pressed(true)
            waitForUpOrCancellation()
            pressed(false)
        }
    }

private val DASH_BLUE = Color(0xFF1F8C9C)
private val BOOST_AMBER = Color(0xFFE08A1E)

/** The jolt of a button as it freezes over, and the spring it comes back with when the ice is gone. */
@Composable
private fun Thaw(frozen: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val pop = remember { Animatable(1f) }
    val was = remember { booleanArrayOf(frozen) }
    LaunchedEffect(frozen) {
        if (was[0] == frozen) return@LaunchedEffect
        was[0] = frozen
        pop.snapTo(if (frozen) 0.84f else 1.16f)
        pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f))
    }
    // (in steps too small to see: the letters on it are made anew for every size they are shown at, and the spring comes by the same few again and again)
    Box(modifier) { Box(Modifier.graphicsLayer { val size = (pop.value * 40).roundToInt() / 40f; scaleX = size; scaleY = size }) { content() } }
}

/**
 * A button frozen over by a hailstone: under a sheet of ice, with the seconds until it is back, and its own [color]
 * running out along its edge. Pressing it does nothing (but the touch stops here, and does not steer her).
 */
@Composable
private fun Frozen(text: String, seconds: Int, controller: GameController, art: GameArt, color: Color, modifier: Modifier, round: Boolean = false) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier.scale(if (held) 0.97f else 1f)
            .drawWithCache {
                val ice = iceFor(art, size.width.toInt(), size.height.toInt())
                val rim = Rim(size, 5.dp.toPx())
                onDrawBehind {
                    drawImage(ice, filterQuality = FilterQuality.Low)
                    rim.draw(this, controller.stun, color)
                }
            }
            .clip(RoundedCornerShape(50))
            .pressDown(false, { held = it }) {}
            .semantics { contentDescription = "$text frozen, $seconds" },
        contentAlignment = Alignment.Center,
    ) {
        if (round) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$seconds", color = FROZEN_INK, fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold)
            Text(text, color = FROZEN_INK, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, color = FROZEN_INK, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
            Spacer(Modifier.width(8.dp))
            Text("$seconds", color = FROZEN_INK, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}
private val FROZEN_INK = Color(0xFF12384F)

private val ices = Kept<ImageBitmap>(6)

/**
 * The sheet of ice over a button [w] by [h] pixels with round ends: cut to its shape once, and kept. Cut on the screen, by a clip, it took
 * programs of its own in the graphics card, and they were built at the moment of the hit.
 */
private fun iceFor(art: GameArt, w: Int, h: Int): ImageBitmap {
    val ice = art.ice
    // (on the web the picture may still be on its way, and is then a speck)
    if (ice.width <= 2 || w < 2 || h < 2) return ice
    val size = w.toLong() shl 32 or h.toLong()
    return ices.find(size) ?: ices.keep(size, thing = ImageBitmap(w, h).also { out ->
        // the largest piece of the sheet in the button's own proportions, from its middle
        val k = min(ice.width / w.toFloat(), ice.height / h.toFloat())
        val piece = IntSize((w * k).toInt(), (h * k).toInt())
        val from = IntOffset((ice.width - piece.width) / 2, (ice.height - piece.height) / 2)
        val canvas = Canvas(out)
        canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), h / 2f, h / 2f, Paint())
        canvas.drawImageRect(ice, from, piece, IntOffset.Zero, IntSize(w, h), Paint().apply { blendMode = BlendMode.SrcIn; filterQuality = FilterQuality.Medium })
    }.settled())
}

/** The edge of a button [size] big with round ends, [line] wide: from the middle of its left side along the bottom and all the way round. */
private class Rim(size: Size, private val line: Float) {
    private val count = ROUND * 2 + 3
    private val x = FloatArray(count)
    private val y = FloatArray(count)
    /** Which way is out of the button there, and how far round it is. */
    private val outX = FloatArray(count)
    private val outY = FloatArray(count)
    private val at = FloatArray(count)

    init {
        val r = (size.height - line) / 2
        for (i in 0 until count) {
            // (the right end is half a turn from a point of its own, which the underside of a long button leads to; and the left end closes it)
            val step = if (i <= ROUND / 2) i else if (i <= ROUND * 3 / 2 + 1) i - 1 else i - 2
            val turn = PI.toFloat() * (1f + step / ROUND.toFloat())
            outX[i] = cos(turn); outY[i] = -sin(turn)
            x[i] = (if (i <= ROUND / 2 || i > ROUND * 3 / 2 + 1) size.height / 2 else size.width - size.height / 2) + outX[i] * r
            y[i] = size.height / 2 + outY[i] * r
            if (i > 0) at[i] = at[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1])
        }
    }

    /** What is [left] of it (0 to 1) in [color], with round ends, and the rest pale. */
    fun draw(scope: DrawScope, left: Float, color: Color) {
        val until = at[count - 1] * left.coerceIn(0f, 1f)
        var n = 1
        while (n < count - 1 && at[n] < until) n++ // (the first point at or past the end)
        val k = ((until - at[n - 1]) / (at[n] - at[n - 1]).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
        val ex = x[n - 1] + (x[n] - x[n - 1]) * k; val ey = y[n - 1] + (y[n] - y[n - 1]) * k
        val nx = outX[n - 1] + (outX[n] - outX[n - 1]) * k; val ny = outY[n - 1] + (outY[n] - outY[n - 1]) * k
        val half = line / 2
        Ribbons.open(Color.White, 1f)
        Ribbons.row(ex, ey, nx, ny, -half, half, PALE)
        for (i in n until count) Ribbons.row(x[i], y[i], outX[i], outY[i], -half, half, PALE)
        Ribbons.close()
        if (until > 0f) {
            Ribbons.open(color, 1f)
            // (along it is a quarter turn back from out of it)
            Ribbons.cap(x[0], y[0], outY[0], -outX[0], half, 1f, ends = false)
            for (i in 0 until n) Ribbons.row(x[i], y[i], outX[i], outY[i], -half, half, 1f)
            Ribbons.row(ex, ey, nx, ny, -half, half, 1f)
            Ribbons.cap(ex, ey, ny, -nx, half, 1f, ends = true)
            Ribbons.close()
        }
        Ribbons.draw(scope)
    }

    private companion object {
        /** Steps to a round end, and how solid what has run out is. */
        const val ROUND = 32
        const val PALE = 0x8C / 255f
    }
}

@Composable
private fun ActionButton(text: String, brush: Brush, enabled: Boolean, size: Dp, onPress: () -> Unit) {
    var held by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (held && enabled) 0.92f else 1f)
    Box(
        Modifier.size(size).scale(s).clip(CircleShape).background(if (enabled) brush else solid(Color(0x66FFFFFF))).border(1.dp, Color(0x55FFFFFF), CircleShape)
            .pressDown(enabled, { held = it }, onPress)
            .semantics { contentDescription = text; onClick { if (enabled) onPress(); true } },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) Color(0xFF3A2A10) else Color(0x8023392F), fontSize = (size.value * 0.155f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp) }
}

/** One capsule, two halves: touch the left side to dash left, the right side to dash right. */
@Composable
private fun DashButton(count: Int, enabled: Boolean, onDash: (Int) -> Unit) {
    val brush = if (enabled) Brush.linearGradient(listOf(Color(0xFFA8EEF5), Color(0xFF47B9C8))) else solid(Color(0x66FFFFFF))
    val tint = if (enabled) Color(0xFF0E3A40) else Color(0x8023392F)
    var held by remember { mutableStateOf(0) }
    val s by animateFloatAsState(if (held != 0 && enabled) 0.94f else 1f)
    Box(Modifier.size(width = 148.dp, height = 68.dp).scale(s).clip(RoundedCornerShape(50)).background(brush).border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(50))) {
        Row(Modifier.fillMaxSize()) {
            for ((dir, icon, label) in listOf(Triple(-1, HudIcon.Left, "Dash left"), Triple(1, HudIcon.Right, "Dash right"))) {
                Box(
                    Modifier.weight(1f).fillMaxSize()
                        .background(if (held == dir && enabled) Color(0x33FFFFFF) else Color.Transparent)
                        .pressDown(enabled, { held = if (it) dir else 0 }) { onDash(dir) }
                        .semantics { contentDescription = label; onClick { if (enabled) onDash(dir); true } },
                    contentAlignment = if (dir < 0) Alignment.CenterStart else Alignment.CenterEnd,
                ) { Canvas(Modifier.padding(horizontal = 14.dp).size(20.dp)) { drawHudIcon(icon, tint) } }
            }
        }
        // dashes are banked: the count shows how many are left
        Text(if (count > 1) "DASH ×$count" else "DASH", color = tint, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, modifier = Modifier.align(Alignment.Center))
    }
}

/** Dash on the left, boost on the right. Steering is a touch or drag on the sky (or the arrow keys). */
@Composable
private fun BoxScope.TouchControls(controller: GameController, dashes: Int, playing: Boolean, boostReady: Boolean, boost: Boolean, frozen: Int, art: GameArt) {
    Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 22.dp)) {
        Thaw(frozen > 0) {
            if (frozen > 0) Frozen("DASH", frozen, controller, art, DASH_BLUE, Modifier.size(148.dp, 68.dp))
            else DashButton(dashes, dashes > 0 && playing) { dir -> controller.dash(dir) }
        }
    }
    // no BOOST button in the hard mode
    if (boost) Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 22.dp)) {
        Thaw(frozen > 0) {
            if (frozen > 0) Frozen("BOOST", frozen, controller, art, BOOST_AMBER, Modifier.size(100.dp), round = true)
            else ActionButton("BOOST", Brush.linearGradient(listOf(Color(0xFFFFE0A3), Color(0xFFF2A541))), boostReady, 100.dp) { controller.primary() }
        }
    }
}
