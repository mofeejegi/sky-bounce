package app.skybounce.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.Profile
import app.skybounce.game.Catalog
import app.skybounce.game.Palette
import app.skybounce.render.GameArt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.Font
import skybounce.shared.generated.resources.Res
import skybounce.shared.generated.resources.inter_bold
import skybounce.shared.generated.resources.inter_extrabold
import skybounce.shared.generated.resources.inter_medium
import skybounce.shared.generated.resources.quicksand_bold

/*
 * The pieces every menu, card and overlay is made of, so that they are all one design:
 *  - paper: warm, solid cards with a fine brass edge, standing off the sky on a soft shadow;
 *  - two typefaces: Quicksand (rounded) for names, headings and buttons, Inter for everything read;
 *  - one accent for "go" (pine), one for "special" (sun), and a quiet one for everything else;
 *  - things that can be pressed sink under the finger and brighten under a mouse.
 */

// ---------------------------------------------------------------- colours and shapes

internal val Ink = Palette.ink
internal val Muted = Color(0xFF586B61)
/** Gold for small lettering: dark enough to read on paper. */
internal val Gold = Color(0xFF96600F)
internal val Paper = Color(0xFFFFFBF2)
/** A step down from [Paper]: lists, wells and anything set into a card. */
internal val PaperWell = Color(0xFFF4EDDD)
private val PaperEdge = Color(0xFFEADDC0)
/** Chips that float straight on the sky. */
internal val Glass = Color(0xE0FFFBF2)
internal val Leaf = Color(0xFF3FAE86)
internal val Violet = Color(0xFF7A4BC0)
/** For what cannot be undone. */
private val Danger = Color(0xFFB8432F)

internal val CardShape = RoundedCornerShape(24.dp)
internal val WellShape = RoundedCornerShape(16.dp)
internal val PillShape = RoundedCornerShape(50)

// ---------------------------------------------------------------- type

private val LocalDisplay = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** True in a wide window (a laptop, a stand's screen), where the menus sit beside her instead of over her. */
internal val LocalWide = staticCompositionLocalOf { false }

/** The width of the window, for what has to fit across it. */
internal val LocalWindowWidth = compositionLocalOf { 390.dp }

/** How much sky a menu leaves over its card on an upright screen: enough for her highest hop at the size she is drawn there. */
internal val sceneRoom: Dp @Composable get() = maxOf(150.dp, LocalWindowWidth.current * 0.385f)

/**
 * Sets the game's own lettering for everything inside. It replaces the inherited style and does not
 * merge with it: Material's default adds line height and letter spacing meant for paragraphs, which
 * pulled every label and button apart in the running app.
 */
@Composable
internal fun SkyType(content: @Composable () -> Unit) {
    val body = FontFamily(
        Font(Res.font.inter_medium, FontWeight.Medium), Font(Res.font.inter_bold, FontWeight.Bold), Font(Res.font.inter_extrabold, FontWeight.ExtraBold),
    )
    val display = FontFamily(Font(Res.font.quicksand_bold, FontWeight.Bold))
    CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, color = Ink), LocalDisplay provides display, content = content)
}

/** A name, a heading or a number worth looking at, in the rounded face. */
@Composable
internal fun Heading(
    text: String, size: TextUnit = 18.sp, modifier: Modifier = Modifier, color: Color = Ink, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE,
    spacing: TextUnit = 0.sp, shadow: Shadow? = null,
) {
    Text(
        text, modifier, color, fontSize = size, fontWeight = FontWeight.Bold, fontFamily = LocalDisplay.current, letterSpacing = spacing, textAlign = align,
        lineHeight = size * 1.18f, maxLines = maxLines, overflow = TextOverflow.Ellipsis, style = LocalTextStyle.current.copy(shadow = shadow),
    )
}

/**
 * A title written straight on the sky: warm lettering inside a dark green edge, with a drop under it.
 * The sky behind a menu can be anything from pale peach to near black, and this reads on all of it.
 */
@Composable
internal fun SkyTitle(text: String, largest: TextUnit, modifier: Modifier = Modifier, spacing: TextUnit = 0.sp, align: TextAlign = TextAlign.Center) = BoxWithConstraints(modifier) {
    // as large as asked for, or as large as fits: a letter of this face is about two thirds as wide as it is high
    val size = minOf(largest.value, maxWidth.value / (text.length * 0.66f)).sp
    val edge = with(LocalDensity.current) { size.toPx() * 0.17f }
    val base = LocalTextStyle.current.copy(fontFamily = LocalDisplay.current, fontWeight = FontWeight.Bold, fontSize = size, letterSpacing = spacing, lineHeight = size * 1.2f, textAlign = align)
    // (its own layer: the edge is drawn as an outline, which is worth keeping apart from what moves behind it)
    Box(Modifier.graphicsLayer {}) {
        Text(text, Modifier.clearAndSetSemantics {}.offset(y = (size.value * 0.055f).dp), Color(0xFF12281F), style = base.copy(drawStyle = Stroke(edge, join = StrokeJoin.Round)), maxLines = 1, softWrap = false)
        Text(text, Modifier.clearAndSetSemantics {}, Color(0xFF1F4437), style = base.copy(drawStyle = Stroke(edge, join = StrokeJoin.Round)), maxLines = 1, softWrap = false)
        Text(text, style = base.copy(brush = Brush.verticalGradient(listOf(Color(0xFFFFFDF6), Color(0xFFFFE3A6)))), color = Color.Unspecified, maxLines = 1, softWrap = false)
    }
}

/** Something to read: a line or two under a heading. */
@Composable
internal fun Body(text: String, modifier: Modifier = Modifier, color: Color = Muted, size: TextUnit = 13.sp, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color, fontSize = size, lineHeight = size * 1.4f, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** The small capitals over a group inside a card. */
@Composable
internal fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = Gold) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

// ---------------------------------------------------------------- surfaces

/** The soft shadow that stands a card or a button off the sky. */
internal fun Modifier.lift(shape: Shape, height: Dp = 10.dp): Modifier =
    shadow(height, shape, clip = false, ambientColor = Color(0x5923392F), spotColor = Color(0x5923392F))

/** A card: solid paper with a fine edge. */
internal fun Modifier.paper(shape: Shape = CardShape, lifted: Boolean = true): Modifier =
    (if (lifted) lift(shape) else this).clip(shape).background(Paper).border(1.dp, PaperEdge, shape)

/** A well: a group set into a card. */
internal fun Modifier.well(shape: Shape = WellShape): Modifier = clip(shape).background(PaperWell)

// ---------------------------------------------------------------- pressing

/** Makes anything pressable: it sinks a little under a finger, rises a little under a mouse, and says so with the pointer. */
@Composable
internal fun Modifier.pressable(role: Role = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val over by source.collectIsHoveredAsState()
    val size by animateFloatAsState(if (!enabled) 1f else if (down) 0.965f else if (over) 1.015f else 1f, tween(110))
    return this.scale(size).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
        .clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/** What a button is for, which decides how it looks. */
internal enum class ButtonKind(val face: List<Color>, val lip: Color, val text: Color) {
    /** The way on: play, continue, confirm. One to a card. */
    Go(listOf(Color(0xFF3BA57F), Color(0xFF27735A)), Color(0xFF17493A), Color.White),
    /** Something special: the daily sky, a second player, a price. */
    Sun(listOf(Color(0xFFFFD98A), Color(0xFFF3AC4A)), Color(0xFFC07A1E), Color(0xFF4A3008)),
    /** The other choice. */
    Quiet(listOf(Color(0xFFF0E7D3), Color(0xFFE9DEC6)), Color(0xFFCFC09E), Palette.ink),
}

/**
 * A button with an edge under it: pressing pushes its face down onto the edge. [large] is for the one
 * or two buttons a screen is about.
 */
@Composable
internal fun BigButton(
    text: String, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.Go, sub: String? = null, enabled: Boolean = true, large: Boolean = false,
    small: Boolean = false, label: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val over by source.collectIsHoveredAsState()
    val lip = if (small) 3.dp else 4.dp
    val sink by animateDpAsState(if (down && enabled) lip - 1.dp else 0.dp, tween(60))
    val shine by animateFloatAsState(if (over && enabled && !down) 0.14f else 0f, tween(120))
    val face = if (enabled) kind.face else listOf(Color(0xFFEDE6D6), Color(0xFFE6DECB))
    val edge = if (enabled) kind.lip else Color(0xFFD5CBB4)
    val ink = if (enabled) kind.text else Color(0xFF8B958F)
    Box(
        modifier.then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind {
                val top = lip.toPx()
                drawRoundRect(edge, Offset(0f, top), Size(size.width, size.height - top), CornerRadius((size.height - top) / 2f))
            }
            .padding(bottom = lip),
    ) {
        Column(
            Modifier.offset(y = sink).then(if (small) Modifier else Modifier.fillMaxWidth()).clip(PillShape)
                .background(Brush.verticalGradient(face)).background(Color.White.copy(alpha = shine))
                .defaultMinSize(minHeight = if (large) 60.dp else if (small) 34.dp else 48.dp)
                .padding(horizontal = if (small) 14.dp else 18.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (label != null) label()
            else Heading(text, if (large) 21.sp else if (small) 14.sp else 16.5.sp, color = ink, maxLines = 1, align = TextAlign.Center)
            if (sub != null) Text(sub, color = ink.copy(alpha = 0.86f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** How long a [HoldButton] is held before it does what it says, in milliseconds. */
internal const val HOLD_MS = 2_500

/**
 * A small button for what cannot be undone: it fills up while it is held and acts when it is full. Let
 * go before that, or slide off it, and it empties again and nothing has happened.
 */
@Composable
internal fun HoldButton(text: String, onHeld: () -> Unit) {
    val full = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val act by rememberUpdatedState(onHeld)
    Text(
        text, color = if (full.value > 0f) Danger else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(PillShape).background(PaperWell)
            .drawBehind { drawRect(Danger.copy(alpha = 0.28f), size = Size(size.width * full.value, size.height)) }
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val hold = scope.launch { full.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)); full.snapTo(0f); act() }
                    tryAwaitRelease()
                    if (hold.isActive) { hold.cancel(); scope.launch { full.animateTo(0f, tween(180)) } }
                })
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** A round button on the sky with a drawn picture in it. */
@Composable
internal fun SkyChip(glyph: Glyph, label: String, size: Dp = 40.dp, onClick: () -> Unit) {
    Box(
        Modifier.pressable(onClick = onClick).size(size).lift(CircleShape, 4.dp).clip(CircleShape).background(Glass).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(glyph, Ink, size * 0.5f) }
}

/** A switch: a track with a knob that slides to the end it is set to. */
@Composable
internal fun Switch(on: Boolean, color: Color = Leaf) {
    val at by animateDpAsState(if (on) 22.dp else 2.dp, tween(140))
    Box(Modifier.size(width = 46.dp, height = 26.dp).clip(PillShape).background(if (on) color else Color(0xFFCFC7B4)), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = at).size(22.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White))
    }
}

// ---------------------------------------------------------------- drawn pictures

/** The few pictures that are drawn, not painted. */
internal enum class Glyph { Back, Go, Settings, Help, Lock, NoBoost, Tick }

@Composable
internal fun GlyphIcon(glyph: Glyph, color: Color, size: Dp = 20.dp) {
    if (glyph == Glyph.Help) {
        // a letter, so it comes from the typeface
        Heading("?", (size.value * 1.05f).sp, color = color)
        return
    }
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        val line = w * 0.13f
        when (glyph) {
            Glyph.Back -> {
                drawLine(color, Offset(w * 0.62f, w * 0.18f), Offset(w * 0.3f, w * 0.5f), line, StrokeCap.Round)
                drawLine(color, Offset(w * 0.3f, w * 0.5f), Offset(w * 0.62f, w * 0.82f), line, StrokeCap.Round)
            }
            Glyph.Go -> {
                drawLine(color, Offset(w * 0.38f, w * 0.18f), Offset(w * 0.7f, w * 0.5f), line, StrokeCap.Round)
                drawLine(color, Offset(w * 0.7f, w * 0.5f), Offset(w * 0.38f, w * 0.82f), line, StrokeCap.Round)
            }
            Glyph.Settings -> for ((y, knob) in listOf(0.28f to 0.68f, 0.72f to 0.32f)) {
                drawLine(color, Offset(w * 0.08f, w * y), Offset(w * 0.92f, w * y), line, StrokeCap.Round)
                drawCircle(Paper, w * 0.18f, Offset(w * knob, w * y))
                drawCircle(color, w * 0.17f, Offset(w * knob, w * y), style = Stroke(line))
            }
            Glyph.Lock -> {
                drawArc(color, 180f, 180f, false, Offset(w * 0.3f, w * 0.1f), Size(w * 0.4f, w * 0.4f), style = Stroke(line))
                for (x in listOf(0.3f, 0.7f)) drawLine(color, Offset(w * x, w * 0.29f), Offset(w * x, w * 0.5f), line)
                drawRoundRect(color, Offset(w * 0.18f, w * 0.42f), Size(w * 0.64f, w * 0.46f), CornerRadius(w * 0.12f))
            }
            Glyph.NoBoost -> {
                drawCircle(color, w * 0.4f, style = Stroke(line))
                drawLine(color, Offset(w * 0.24f, w * 0.76f), Offset(w * 0.76f, w * 0.24f), line, StrokeCap.Round)
            }
            Glyph.Tick -> {
                drawLine(color, Offset(w * 0.14f, w * 0.54f), Offset(w * 0.4f, w * 0.8f), w * 0.17f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.4f, w * 0.8f), Offset(w * 0.86f, w * 0.24f), w * 0.17f, StrokeCap.Round)
            }
            Glyph.Help -> {}
        }
    }
}

// ---------------------------------------------------------------- keys

/** A key of the keyboard, as a small raised cap. */
@Composable
internal fun KeyCap(label: String) {
    Box(
        Modifier.drawBehind { drawRoundRect(Color(0xFFCDBF9F), Offset(0f, 2.dp.toPx()), Size(size.width, size.height - 2.dp.toPx()), CornerRadius(7.dp.toPx())) }
            .padding(bottom = 2.dp).clip(RoundedCornerShape(7.dp)).background(Color.White).border(1.dp, Color(0xFFDCCFB2), RoundedCornerShape(7.dp))
            .defaultMinSize(minWidth = 25.dp, minHeight = 23.dp).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Ink, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** What each key does, as a small table: a line for each player, a column for each thing they can do. */
@Composable
internal fun KeyTable(lines: List<Pair<String, List<List<String>>>>) {
    Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row {
            Spacer(Modifier.weight(1.25f))
            for (head in listOf("Steer", "Boost", "Dash")) Text(head, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        }
        for ((who, does) in lines) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(who, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1.25f))
            for (keys in does) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (k in keys) KeyCap(k) }
        }
    }
}

/** One or two keys and what they do. */
@Composable
internal fun KeyHint(keys: List<String>, does: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (k in keys) KeyCap(k)
        Text(does, color = Muted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

// ---------------------------------------------------------------- the worlds

/**
 * One globe for each world, sharing the row: the chosen one is ringed, a locked one is faded with a
 * padlock on it. Used wherever a world is chosen.
 */
@Composable
internal fun WorldStrip(art: GameArt, chosen: Int, unlocked: (Int) -> Boolean, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (w in 0 until Profile.WORLDS) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val open = unlocked(w)
            Box(
                Modifier.widthIn(max = 66.dp).fillMaxWidth().aspectRatio(1f).pressable { onPick(w) }
                    .semantics { contentDescription = Catalog.worlds[w].title + (if (open) "" else ", locked") + (if (w == chosen) ", chosen" else "") },
                contentAlignment = Alignment.Center,
            ) { Globe(art, w, open, w == chosen) }
        }
    }
}

@Composable
private fun BoxScope.Globe(art: GameArt, w: Int, open: Boolean, chosen: Boolean) {
    if (chosen) Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0x33F2A541)).border(2.5.dp, Palette.amber, CircleShape))
    Image(art.planets[w], null, Modifier.fillMaxSize(0.8f).alpha(if (open) 1f else 0.42f))
    if (!open) Box(
        Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 4.dp).size(20.dp).clip(CircleShape).background(Ink).border(1.5.dp, Paper, CircleShape),
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(Glyph.Lock, Color.White, 11.dp) }
}

// ---------------------------------------------------------------- places on a board

private val Medals = listOf(Color(0xFFF0B94A), Color(0xFFBFC8C6), Color(0xFFD99A6C))

/** A place on a list: a medal's colour for the first three, a plain number after that. */
@Composable
internal fun Place(place: Int) {
    Box(Modifier.size(24.dp).clip(CircleShape).background(Medals.getOrNull(place) ?: Color.Transparent), contentAlignment = Alignment.Center) {
        Text("${place + 1}", color = if (place < Medals.size) Color(0xFF3A2A10) else Muted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** A name on the left and a value on the right. */
@Composable
internal fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Body(label, Modifier.weight(1f), maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Heading(value, 15.sp, maxLines = 1)
    }
}
