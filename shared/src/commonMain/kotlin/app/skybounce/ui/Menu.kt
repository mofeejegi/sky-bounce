package app.skybounce.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.Daily
import app.skybounce.core.Mission
import app.skybounce.core.PickupKind
import app.skybounce.core.Profile
import app.skybounce.core.Shop
import app.skybounce.core.Upgrade
import app.skybounce.core.grouped
import app.skybounce.game.Catalog
import app.skybounce.game.GameController
import app.skybounce.game.MiniGame
import app.skybounce.game.miniClock
import app.skybounce.game.Palette
import app.skybounce.game.Screen
import app.skybounce.game.Sights
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.lerp
import app.skybounce.render.skyDarkness
import app.skybounce.render.GameArt

internal val Glass = Color(0xB3FFFFFF)
internal val GlassDark = Color(0xB31C2C26)
internal val Ink = Palette.ink
internal val Muted = Color(0xFF61756A)
internal val Card = Color(0xEBFFFFFF)
internal val Gold = Color(0xFFB5761F)
private val Green = Brush.linearGradient(listOf(Color(0xFF3FAE86), Color(0xFF23664F)))
private val Amber = Brush.linearGradient(listOf(Color(0xFFFFD98A), Color(0xFFF2A541)))
private val Soft = Color(0x1423392F)

/** Subscribes the caller to profile changes and returns the profile. */
@Composable
internal fun GameController.observedProfile(): Profile {
    profileVersion // read: recompose when the profile is saved
    return profile
}

// ---------------------------------------------------------------- shared pieces

@Composable
internal fun Panel(modifier: Modifier = Modifier, bottomEdge: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // a panel that runs off the bottom edge of the window is a sheet: square at the bottom, and its
    // content brings its own bottom padding
    val shape = if (bottomEdge) RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp) else RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(Card).border(1.dp, Color(0x66FFFFFF), shape).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (bottomEdge) 0.dp else 16.dp),
        content = content,
    )
}

@Composable
internal fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = Gold) {
    Text(text, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp, modifier = modifier)
}

@Composable
internal fun BigButton(text: String, modifier: Modifier = Modifier, brush: Brush = Green, color: Color = Color.White, sub: String? = null, enabled: Boolean = true, large: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(50)).background(if (enabled) brush else Brush.linearGradient(listOf(Color(0x33233930), Color(0x33233930))))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 22.dp, vertical = if (large) 13.dp else if (sub == null) 13.dp else 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = if (enabled) color else Muted, fontSize = if (large) 19.sp else 15.sp, fontWeight = if (large) FontWeight.Black else FontWeight.ExtraBold, letterSpacing = if (large) 1.6.sp else 0.6.sp, maxLines = 1)
        if (sub != null) Text(sub, color = (if (enabled) color else Muted).copy(alpha = 0.85f), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A star icon and a number: the game's currency. */
@Composable
internal fun Stars(amount: String, art: GameArt, color: Color = Ink, size: Dp = 15.dp, fontSize: Int = 13) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(art.star, null, Modifier.size(size))
        Spacer(Modifier.width(4.dp))
        Text(amount, color = color, fontSize = fontSize.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
internal fun StarBalance(stars: Int, art: GameArt) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 12.dp, vertical = 7.dp).semantics { contentDescription = "$stars stars" }) {
        Stars(grouped(stars), art)
    }
}

/** One mission: its text, a progress bar and what it pays. */
@Composable
internal fun MissionRow(mission: Mission, progress: Int, done: Boolean, art: GameArt) {
    val shown = if (done) mission.target else progress.coerceIn(0, mission.target)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(if (done) Color(0xFF3FAE86) else Soft), contentAlignment = Alignment.Center) {
            // a drawn tick: symbol glyphs are not in every platform's default font
            if (done) Canvas(Modifier.size(9.dp)) {
                drawLine(Color.White, Offset(0f, size.height * 0.55f), Offset(size.width * 0.38f, size.height * 0.9f), size.width * 0.2f, StrokeCap.Round)
                drawLine(Color.White, Offset(size.width * 0.38f, size.height * 0.9f), Offset(size.width, size.height * 0.1f), size.width * 0.2f, StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(mission.title, color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Soft)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(shown.toFloat() / mission.target).clip(RoundedCornerShape(3.dp)).background(if (done) Color(0xFF3FAE86) else Palette.amber))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (done) "DONE" else "${grouped(shown)}/${grouped(mission.target)}", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(10.dp))
        Stars("+${mission.reward}", art, color = Gold, size = 13.dp, fontSize = 12)
    }
}

@Composable
internal fun MissionList(profile: Profile, art: GameArt) {
    for (s in 0 until Profile.SLOTS) MissionRow(profile.mission(s), profile.slotProgress[s], profile.slotDone[s], art)
}

/** Sound effects and music, each on or off. Shown on the main menu and the pause card. */
@Composable
internal fun SoundToggles(controller: GameController, modifier: Modifier = Modifier) {
    val profile = controller.observedProfile()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Toggle("SOUND", profile.sound) { controller.toggleSound() }
        Toggle("MUSIC", profile.music) { controller.toggleMusic() }
    }
}

@Composable
private fun RowScope.Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) Glass else Color(0x33FFFFFF))
            .clickable(role = Role.Switch, onClick = onClick).semantics { contentDescription = "$label ${if (on) "on" else "off"}" }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (on) Palette.amber else Color(0x4D23392F)))
        Spacer(Modifier.width(8.dp))
        Text("$label ${if (on) "ON" else "OFF"}", color = Ink.copy(alpha = if (on) 1f else 0.6f), fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
    }
}

/**
 * Header, a way back and a scrolling body, used by the shop, journal and scores screens. The header
 * sits below the status bar; the panel runs to the bottom edge of the window, behind the navigation
 * bar, and its scrolling content ends with that much padding so the last row can be scrolled clear.
 */
@Composable
private fun BoxScope.SubScreen(title: String, controller: GameController, art: GameArt, top: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val profile = controller.observedProfile()
    val edges = WindowInsets.safeDrawing
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(edges.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().widthIn(max = 520.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹  BACK", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass).clickable(role = Role.Button) { controller.open(Screen.Menu) }.padding(horizontal = 14.dp, vertical = 9.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 14.dp, vertical = 8.dp))
            Spacer(Modifier.weight(1f))
            StarBalance(profile.stars, art)
        }
        Spacer(Modifier.height(top))
        // a screen that leaves room above its panel (the shop) shows her there
        val line = if (top > 0.dp) Modifier.onGloballyPositioned { controller.previewLinePx = it.positionInRoot().y } else Modifier
        Panel(Modifier.widthIn(max = 520.dp).fillMaxWidth().weight(1f).then(line), bottomEdge = true) {
            Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(edges.only(WindowInsetsSides.Bottom)).padding(bottom = 16.dp), content = content)
        }
    }
}

// ---------------------------------------------------------------- main menu

/**
 * The title screen, laid over the idle scene of the selected world. From here: play, the daily sky,
 * choose a world, see the three missions, and open the shop, journal and scores.
 */
@Composable
fun MainMenu(controller: GameController, art: GameArt, touch: Boolean) {
    val profile = controller.observedProfile()
    var viewing by remember { mutableIntStateOf(profile.world) }
    controller.boardVersion // read: the Dash's row shows the top of its board
    val day = controller.day
    Column(
        // the scroll area is the whole window; the safe-area padding is inside it, so the content
        // scrolls behind the status and navigation bars instead of being cut off at them
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StarBalance(profile.stars, art)
                Spacer(Modifier.weight(1f))
                Row(Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(art.rankIcon, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("RANK ${profile.rank}  ·  ×${Catalog.multiplier(profile.multiplier)}", color = Ink, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            // The title sits straight on the sky, which is pale over Earth and near black over the Moon:
            // dark lettering with a pale glow by day, pale lettering with a dark glow by night.
            val dark = skyDarkness(controller.run.zoneIdOfSlot(0))
            val titleInk = lerp(Ink, Color(0xFFFFF6E0), dark)
            val titleGlow = Shadow(lerp(Color(0xE6FFFDF4), Color(0xE6060A1C), dark), Offset.Zero, 18f)
            Text("SKY BOUNCE", color = titleInk, fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp, textAlign = TextAlign.Center, style = TextStyle(shadow = titleGlow))
            Text("AN ENDLESS CLIMB", color = titleInk.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, style = TextStyle(shadow = titleGlow))
            // the sky shows through here: she is hopping on the first trampoline of the chosen world,
            // which the renderer stands just above the panel below (and which scrolls with it)
            Spacer(Modifier.height(160.dp))

            Box(Modifier.onGloballyPositioned { controller.previewLinePx = it.positionInRoot().y }.lift(RoundedCornerShape(22.dp))) {
                WorldPicker(controller, profile, art, viewing) { viewing = it }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(
                    "PLAY", Modifier.weight(1f).lift(RoundedCornerShape(50)), large = true,
                    sub = when {
                        !profile.tutorial -> "starts with a short lesson"
                        profile.noBoost -> "no boost · best ${grouped(profile.bestNoBoost[profile.world])} m"
                        else -> "${Catalog.worlds[profile.world].title} · best ${grouped(profile.best[profile.world])} m"
                    },
                ) { controller.play(false) }
                val dailyBest = controller.progression.bestFor(0, true, day)
                BigButton(
                    "DAILY SKY", Modifier.weight(1f).lift(RoundedCornerShape(50)), brush = Amber, color = Color(0xFF4A3008), large = true,
                    sub = if (dailyBest > 0) "today ${grouped(dailyBest)} m · streak ${profile.streak}" else "${Catalog.worlds[Daily.world(day)].title} · ${Daily.label(day)}",
                ) { controller.play(true) }
            }
            Spacer(Modifier.height(10.dp))
            // Everything below the two big buttons is in three groups, each under a heading on the sky, and
            // each thing in them is drawn one way wherever it is: a row, the missions panel, or a tile.
            SkyLabel("MORE WAYS TO PLAY", titleInk, titleGlow)
            MenuRow(
                "90-SECOND DASH", "any world · a board for each",
                icon = { Image(art.pickups.getValue(PickupKind.Dash), null, Modifier.size(34.dp)) },
                trailing = { RowNote(if (touch) "1 PLAYER" else "1 OR 2 PLAYERS", featured = true) },
                featured = true,
                pulse = controller.event, // at a stand this is what a passer-by should see first
            ) { controller.open(Screen.Dash) }
            Spacer(Modifier.height(9.dp))
            // one section of the sky at a time, against the clock
            MenuRow(
                "MINI-GAMES", "one part of the sky, against the clock",
                icon = { Image(art.launcher[0], null, Modifier.height(24.dp)) },
                trailing = { RowNote("${MiniGame.entries.count { controller.miniBest(it) > 0 }} OF ${MiniGame.entries.size}") },
                accent = Color(0xFF2E9AA8),
            ) { controller.open(Screen.Minis) }
            Spacer(Modifier.height(9.dp))
            // the hard mode: a switch for the runs that follow (both PLAY and the daily sky)
            MenuRow(
                "NO BOOST MODE", "hard: no second wind",
                icon = { RowIcon(RowGlyph.NoBoost, Color(0xFF7A4BC0)) },
                trailing = { Switch(profile.noBoost, Color(0xFF8E5BD0)) },
                accent = Color(0xFF8E5BD0),
                role = Role.Switch, description = "No boost mode ${if (profile.noBoost) "on" else "off"}",
            ) { controller.toggleNoBoost() }

            SkyLabel("YOUR CLIMB", titleInk, titleGlow)
            Panel(Modifier.fillMaxWidth().lift(RoundedCornerShape(22.dp))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Kicker("MISSIONS")
                    Spacer(Modifier.weight(1f))
                    val left = profile.missionsToNextRank
                    Text("$left more to rank ${profile.rank + 1}", color = Muted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                MissionList(profile, art)
            }
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                NavTile("SHOP", "upgrades, colours", art.bigStar, Palette.amber) { controller.open(Screen.Shop) }
                NavTile("JOURNAL", "${profile.keepsakeCount} of ${Catalog.keepsakes.size} found", art.journalIcon, Color(0xFF2E9AA8)) { controller.open(Screen.Journal) }
                NavTile("SCORES", "bests, top runs", art.rankIcon, Color(0xFF3FAE86)) { controller.open(Screen.Scores) }
            }

            SkyLabel("THE REST", titleInk, titleGlow)
            // every setting has a screen of its own
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                MenuRow(
                    "SETTINGS", "sound and more",
                    icon = { RowIcon(RowGlyph.Settings, Ink) }, modifier = Modifier.weight(1f), trailing = {}, accent = Ink,
                ) { controller.open(Screen.Settings) }
                MenuRow(
                    "TUTORIAL", "a practice sky",
                    icon = { Image(art.thumb, null, Modifier.height(26.dp)) }, modifier = Modifier.weight(1f), trailing = {}, accent = Color(0xFF3FAE86),
                ) { controller.startTutorial() }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                if (touch && controller.tilting) "TILT TO STEER · DASH · BOOST ONCE PER LANDING" else if (touch) "TAP LEFT OR RIGHT OF HER TO STEER · DASH · BOOST ONCE PER LANDING" else "← → STEER · SPACE BOOST · SHIFT DASH · P PAUSE · ENTER PLAY",
                color = Ink.copy(alpha = 0.75f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Glass).padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * One row of the main menu: a picture on a tinted badge, a name, a line about it and, at the end, a
 * note, a switch or the arrow that says it leads somewhere. Every row that is somewhere to go or
 * something to switch is this, so they are all one height, one shape and one type. A [featured] row is
 * the same row in the game's deep green with pale lettering: the one thing on the menu to look at first.
 */
@Composable
private fun MenuRow(
    title: String, sub: String, icon: @Composable () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    trailing: (@Composable () -> Unit)? = null,
    /** The colour of the badge behind the picture. */
    accent: Color = Palette.amber,
    featured: Boolean = false,
    role: Role = Role.Button, description: String? = null,
    /** True makes the row breathe: it swells a little and an amber edge comes and goes, about once a second and a half. */
    pulse: Boolean = false,
    onClick: () -> Unit,
) {
    val beat = if (pulse) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse)).value else 0f
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .then(if (pulse) Modifier.scale(1f + 0.025f * beat) else Modifier)
            .lift(shape)
            .then(if (pulse) Modifier.border(2.5.dp, Palette.amber.copy(alpha = 0.3f + 0.7f * beat), shape) else Modifier)
            .clip(shape).background(if (featured) Featured else CardBrush).clickable(role = role, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 12.dp, vertical = if (featured) 13.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(if (featured) 46.dp else 40.dp).clip(RoundedCornerShape(13.dp)).background(if (featured) Color(0x33FFFFFF) else accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (featured) Color.White else Ink, fontSize = if (featured) 15.sp else 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = if (featured) Color(0xD9FFFFFF) else Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) trailing()
        else Box(Modifier.size(26.dp).clip(CircleShape).background(if (featured) Color(0x33FFFFFF) else Soft), contentAlignment = Alignment.Center) { RowIcon(RowGlyph.Go, if (featured) Color.White else Ink, 13.dp) }
    }
}

/** The soft shadow under everything on the main menu that can be pressed or read, so each stands off the sky. */
private fun Modifier.lift(shape: androidx.compose.ui.graphics.Shape): Modifier =
    shadow(10.dp, shape, clip = false, ambientColor = Color(0x6623392F), spotColor = Color(0x6623392F))

private val CardBrush = Brush.verticalGradient(listOf(Color(0xF7FFFFFF), Color(0xEBFDFBF4)))
private val Featured = Brush.linearGradient(listOf(Color(0xFF2F8F7A), Color(0xFF1D4E57)))

/** A heading written straight on the sky, between the groups of the main menu. */
@Composable
private fun SkyLabel(text: String, ink: Color, glow: Shadow) {
    Text(
        text, color = ink.copy(alpha = 0.9f), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.4.sp, style = TextStyle(shadow = glow),
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 16.dp, bottom = 7.dp),
    )
}

/** Half of one pulse of a menu row (see [MenuRow]): out for this long, then back. */
private const val PULSE_MS = 750

/** The short note at the end of a menu row, on a chip. */
@Composable
private fun RowNote(text: String, featured: Boolean = false) {
    Text(
        text, color = if (featured) Color.White else Ink.copy(alpha = 0.75f), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (featured) Color(0x33FFFFFF) else Soft).padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

private enum class RowGlyph { Go, Settings, NoBoost }

/** The few menu pictures that are drawn, not painted: an arrow, two sliders, a boost struck out. */
@Composable
private fun RowIcon(glyph: RowGlyph, color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        val line = w * 0.11f
        when (glyph) {
            RowGlyph.Go -> {
                drawLine(color, Offset(w * 0.35f, w * 0.2f), Offset(w * 0.68f, w * 0.5f), line, StrokeCap.Round)
                drawLine(color, Offset(w * 0.68f, w * 0.5f), Offset(w * 0.35f, w * 0.8f), line, StrokeCap.Round)
            }
            RowGlyph.Settings -> for ((y, knob) in listOf(0.3f to 0.68f, 0.7f to 0.32f)) {
                drawLine(color, Offset(w * 0.08f, w * y), Offset(w * 0.92f, w * y), line, StrokeCap.Round)
                drawCircle(Color.White, w * 0.17f, Offset(w * knob, w * y))
                drawCircle(color, w * 0.17f, Offset(w * knob, w * y), style = androidx.compose.ui.graphics.drawscope.Stroke(line))
            }
            RowGlyph.NoBoost -> {
                drawCircle(color, w * 0.4f, style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                drawLine(color, Offset(w * 0.22f, w * 0.78f), Offset(w * 0.78f, w * 0.22f), line, StrokeCap.Round)
            }
        }
    }
}

/** A switch: a track with a knob at the end it is set to. */
@Composable
private fun Switch(on: Boolean, color: Color = Color(0xFF3FAE86)) {
    Box(Modifier.size(width = 46.dp, height = 26.dp).clip(RoundedCornerShape(50)).background(if (on) color else Color(0x3323392F)), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.padding(horizontal = 3.dp).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun RowScope.NavTile(title: String, sub: String, icon: ImageBitmap, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.weight(1f).lift(shape).clip(shape).background(CardBrush).clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { Image(icon, null, Modifier.size(34.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(title, color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
        Text(sub, color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- settings

/**
 * The settings, each a switch for the runs that follow: sound, music, the aim dots, and (where the
 * device has a motion sensor) steering by tilt. They are kept with the save.
 */
@Composable
fun BoxScope.SettingsScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    SubScreen("SETTINGS", controller, art) {
        Kicker("SOUND")
        Spacer(Modifier.height(6.dp))
        SettingRow("Sound effects", "Bounces, chimes and everything else that makes a noise.", profile.sound) { controller.toggleSound() }
        SettingRow("Music", "The tune behind the sky.", profile.music) { controller.toggleMusic() }
        Spacer(Modifier.height(10.dp))
        Kicker("PLAY")
        Spacer(Modifier.height(6.dp))
        SettingRow("Aim dots", "A dotted line to where she will come down.", profile.aim) { controller.toggleAim() }
        if (controller.tiltAvailable) {
            SettingRow("Tilt to steer", "Lean the device left and right to steer her, in place of holding and dragging. Dash and boost stay on their buttons.", profile.tilt) { controller.toggleTilt() }
        } else {
            Text("Tilt to steer is offered on a phone or tablet with a motion sensor.", color = Muted, fontSize = 11.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp))
        }
    }
}

/** One setting: its name, a line about it, and a switch. The whole row is the switch. */
@Composable
private fun SettingRow(title: String, about: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Soft)
            .clickable(role = Role.Switch, onClick = onClick).semantics { contentDescription = "$title ${if (on) "on" else "off"}" }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            Text(about, color = Muted, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(on)
    }
}

// ---------------------------------------------------------------- the 90-Second Dash

/**
 * Where a turn of the Dash starts: what it is, one player or two, and the board. Two players need a
 * keyboard, so that button is only offered where there is one ([twoPlayers]). At a stand this is the
 * game's first screen; BACK leads to the rest of the game.
 */
@Composable
fun BoxScope.DashScreen(controller: GameController, art: GameArt, twoPlayers: Boolean) {
    var sure by remember { mutableIntStateOf(0) }
    controller.boardVersion // read: recompose when the board changes
    SubScreen("90-SECOND DASH", controller, art, top = 170.dp) {
        val world = controller.dashWorld
        Text("Ninety seconds. One sky. How high can you get?", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 21.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            "Everybody climbs the same sky from the same trampoline. A fall costs time, never the turn: the clouds carry her back up. Stars, bests and missions are not counted here.",
            color = Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
        Spacer(Modifier.height(12.dp))
        // Every world is open here, whatever has been unlocked in the rest of the game: each has its own
        // gravity and air, so each is a different turn, with a board and a ghost of its own.
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Soft).padding(vertical = 8.dp)) {
            for (w in 0 until Profile.WORLDS) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val selected = w == world
                Box(
                    Modifier.widthIn(max = 58.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
                        .background(if (selected) Color(0x33F2A541) else Color.Transparent)
                        .border(2.dp, if (selected) Palette.amber else Color.Transparent, CircleShape)
                        .clickable(role = Role.Button) { controller.chooseDashWorld(w) }
                        .semantics { contentDescription = Catalog.worlds[w].title + if (selected) ", chosen" else "" },
                    contentAlignment = Alignment.Center,
                ) { Image(art.planets[w], null, Modifier.fillMaxSize(0.8f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Catalog.worlds[world].title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            if (controller.board.best > 0) Text("TOP ${grouped(controller.board.best)} m", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
        }
        Text(Catalog.worlds[world].rule, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("1 PLAYER", Modifier.weight(1f), sub = if (controller.board.best > 0) "against the board's ghost" else "set the first height") { controller.playRace(1) }
            if (twoPlayers) BigButton("2 PLAYERS", Modifier.weight(1f), brush = Amber, color = Color(0xFF4A3008), sub = "side by side, one keyboard") { controller.playRace(2) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (twoPlayers) "1 PLAYER: ← → STEER · SPACE BOOST · SHIFT DASH\n2 PLAYERS: A D · W · S  AND  ← → · ↑ · ↓" else "TOUCH LEFT OR RIGHT OF HER TO STEER · DASH · BOOST ONCE PER LANDING",
            color = Ink.copy(alpha = 0.75f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Soft).padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Divider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Kicker("THE BOARD · ${Catalog.worlds[world].title.uppercase()}")
            Spacer(Modifier.weight(1f))
            // emptied at the start of a day at a stand: asked twice, since it cannot be undone
            if (controller.board.entries.isNotEmpty()) Text(
                if (sure == 0) "CLEAR" else "TAP AGAIN TO CLEAR", color = if (sure == 0) Muted else Color(0xFFD9604C), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { if (sure == 0) sure = 1 else { sure = 0; controller.clearBoard() } }.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        DashBoardList(controller)
        Spacer(Modifier.height(4.dp))
    }
}

// ---------------------------------------------------------------- mini-games

/**
 * The mini-games: one section of the sky each, played by itself against the clock. They use the chosen
 * world and the no-boost switch as they are set on the menu, and nothing in them is banked.
 */
@Composable
fun BoxScope.MiniGamesScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    SubScreen("MINI-GAMES", controller, art) {
        Text("One part of the sky at a time, against the clock.", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(
            "These use the world and the No Boost switch set on the menu: ${Catalog.worlds[profile.world].title}${if (profile.noBoost) ", no boost" else ""}. Stars, bests and missions are not counted here; only your best time is kept.",
            color = Muted, fontSize = 11.5.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        for (game in MiniGame.entries) {
            val best = controller.miniBest(game)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Soft).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                    Image(
                        when (game) { MiniGame.Springs -> art.launcher[0]; MiniGame.Chase -> art.keeper.faces[0]; MiniGame.Meteors -> art.meteors[0]; MiniGame.Seesaw -> art.seesaw[1] },
                        null, Modifier.size(46.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(game.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                    Text(game.blurb, color = Ink.copy(alpha = 0.8f), fontSize = 11.5.sp, lineHeight = 14.5.sp)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (best > 0) "BEST ${miniClock(best)} s${if (profile.noBoost) " · no boost" else ""}" else "NOT BEATEN YET${if (profile.noBoost) " · no boost" else ""}",
                        color = if (best > 0) Gold else Muted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                BigButton("PLAY") { controller.playMini(game) }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** One globe per world, sized to share the row. Tap one you own to fly from it; tap a locked one to see how to reach it or buy it. */
@Composable
private fun WorldPicker(controller: GameController, profile: Profile, art: GameArt, viewing: Int, onView: (Int) -> Unit) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            for (w in 0 until Profile.WORLDS) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val unlocked = profile.worldUnlocked(w)
                val selected = w == viewing
                Box(
                    Modifier.widthIn(max = 62.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
                        .background(if (selected) Color(0x33F2A541) else Color.Transparent)
                        .border(2.dp, if (selected) Palette.amber else Color.Transparent, CircleShape)
                        .clickable(role = Role.Button) { onView(w); if (unlocked) controller.chooseWorld(w) }
                        .semantics { contentDescription = Catalog.worlds[w].title + if (unlocked) "" else ", locked" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(art.planets[w], null, Modifier.fillMaxSize(0.8f).alpha(if (unlocked) 1f else 0.45f))
                    if (!unlocked) Text("LOCKED", color = Color.White, fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xCC23392F)).padding(horizontal = 5.dp, vertical = 2.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val info = Catalog.worlds[viewing]
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(info.title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            if (profile.worldUnlocked(viewing)) Text("BEST ${grouped(profile.best[viewing])} m", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
        }
        Text(info.rule, color = Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
        if (!profile.worldUnlocked(viewing)) {
            Spacer(Modifier.height(8.dp))
            val cost = Shop.worldCosts[viewing]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(info.unlock + ", or unlock it now.", color = Ink, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                PriceButton(grouped(cost), profile.stars >= cost, art) { controller.chooseWorld(viewing) }
            }
        } else {
            val max = controller.progression.maxHeadStart(viewing)
            if (max > 0 && viewing == profile.world) {
                Spacer(Modifier.height(8.dp))
                val zones = controller.headStart
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Soft).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Stepper("–", zones > 0) { controller.stepHeadStart(-1) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Kicker("HEAD START", color = Muted)
                        if (zones == 0) Text("From the ground", color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${title(controller.run.zoneName(controller.run.slotStartLevel(zones)))} · ${grouped(zones * controller.run.cfg.zoneLengthMeters.toInt())} m  ", color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Stars(grouped(controller.progression.headStartCost(zones)), art, color = Gold, size = 12.dp, fontSize = 12)
                        }
                    }
                    Stepper("+", zones < max && controller.progression.headStartCost(zones + 1) <= profile.stars) { controller.stepHeadStart(1) }
                }
            }
        }
    }
}

internal fun title(name: String) = name.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

@Composable
private fun Stepper(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(if (enabled) Color.White else Color.Transparent).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) Ink else Muted.copy(alpha = 0.4f), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
private fun PriceButton(price: String, affordable: Boolean, art: GameArt, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (affordable) Amber else Brush.linearGradient(listOf(Soft, Soft)))
            .clickable(enabled = affordable, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Stars(price, art, color = if (affordable) Color(0xFF4A3008) else Muted, size = 14.dp) }
}

// ---------------------------------------------------------------- scores

@Composable
fun BoxScope.ScoresScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    val day = controller.day
    SubScreen("HIGH SCORES", controller, art) {
        Kicker("BEST BY WORLD")
        Spacer(Modifier.height(6.dp))
        for (w in 0 until Profile.WORLDS) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(art.planets[w], null, Modifier.size(30.dp).alpha(if (profile.worldUnlocked(w)) 1f else 0.4f))
                Spacer(Modifier.width(10.dp))
                Text(Catalog.worlds[w].title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (!profile.worldUnlocked(w)) "locked" else if (profile.best[w] > 0) "${grouped(profile.best[w])} m" else "no run yet",
                        color = if (profile.best[w] > 0) Ink else Muted, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                    )
                    // the hard mode keeps its own best for each world
                    if (profile.bestNoBoost[w] > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        NoBoostTag()
                        Spacer(Modifier.width(6.dp))
                        Text("${grouped(profile.bestNoBoost[w])} m", color = Color(0xFF5B3A9C), fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        Divider()
        Kicker("DAILY SKY")
        Spacer(Modifier.height(6.dp))
        val today = controller.progression.bestFor(0, true, day)
        Stat("Today · ${Daily.label(day)}", if (today > 0) "${grouped(today)} m" else "not played")
        Stat("Streak", "${if (profile.streakDay >= day - 1) profile.streak else 0} ${if (profile.streak == 1) "day" else "days"}")
        Stat("Longest streak", "${profile.bestStreak} ${if (profile.bestStreak == 1) "day" else "days"}")
        Divider()
        Kicker("TOP RUNS")
        Spacer(Modifier.height(6.dp))
        if (profile.scores.isEmpty()) Text("Your ten highest runs will be listed here.", color = Muted, fontSize = 13.sp)
        profile.scores.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = if (i == 0) Gold else Muted, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(24.dp))
                Image(art.planets[s.world], null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Catalog.worlds[s.world].title + if (s.daily) " · daily" else "", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        // a run made in the hard mode carries its tag
                        if (s.noBoost) { Spacer(Modifier.width(7.dp)); NoBoostTag() }
                    }
                    Text(Daily.label(s.day), color = Muted, fontSize = 10.5.sp)
                }
                Text("${grouped(s.score)} m", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Divider()
        Kicker("ALL TIME")
        Spacer(Modifier.height(6.dp))
        Stat("Runs", grouped(profile.runs))
        Stat("Height climbed", "${grouped(profile.totalClimb)} m")
        Stat("Stars earned", grouped(profile.lifetimeStars))
        Stat("Missions finished", grouped(profile.missionsDone))
    }
}

/** The small tag that marks a score or a best made without the boost. */
@Composable
private fun NoBoostTag() {
    Text(
        "NO BOOST", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(NoBoostBrush).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun Stat(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(1.dp).background(Soft))
}

// ---------------------------------------------------------------- shop

/** Upgrades and colours. The panel leaves the top of the screen clear so she can be seen wearing them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.ShopScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    SubScreen("SHOP", controller, art, top = 170.dp) {
        Kicker("UPGRADES")
        Spacer(Modifier.height(4.dp))
        for (u in Upgrade.entries) {
            val level = profile.upgrade(u)
            val maxed = level >= u.costs.size
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(u.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.width(8.dp))
                        repeat(u.costs.size) { i -> Box(Modifier.padding(end = 3.dp).size(width = 12.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(if (i < level) Palette.amber else Soft)) }
                    }
                    Text(u.blurb, color = Muted, fontSize = 12.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.width(10.dp))
                if (maxed) Text("OWNED", color = Color(0xFF2F7A62), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                else PriceButton(grouped(u.costs[level]), profile.stars >= u.costs[level], art) { controller.buyUpgrade(u) }
            }
        }
        Divider()
        Kicker("SCARVES")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Shop.scarves.forEachIndexed { i, item ->
                val c = Catalog.scarves[i]
                Swatch(item.name, item.cost, profile.owns(profile.scarves, i), profile.scarf == i, profile.stars, art, Brush.linearGradient(listOf(c.front, c.back))) { controller.chooseScarf(i) }
            }
        }
        Divider()
        Kicker("JACKETS")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Shop.jackets.forEachIndexed { i, item ->
                val c = Catalog.jackets[i]
                Swatch(item.name, item.cost, profile.owns(profile.jackets, i), profile.jacket == i, profile.stars, art, Brush.linearGradient(listOf(c, c))) { controller.chooseJacket(i) }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Swatch(name: String, cost: Int, owned: Boolean, wearing: Boolean, stars: Int, art: GameArt, brush: Brush, onClick: () -> Unit) {
    val can = owned || stars >= cost
    Column(
        Modifier.width(74.dp).clip(RoundedCornerShape(14.dp)).background(if (wearing) Color(0x33F2A541) else Soft)
            .border(2.dp, if (wearing) Palette.amber else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = can, role = Role.Button, onClick = onClick).padding(vertical = 8.dp)
            .semantics { contentDescription = name + if (wearing) ", wearing" else if (owned) ", owned" else ", $cost stars" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(brush).border(1.dp, Color(0x33000000), CircleShape))
        Spacer(Modifier.height(5.dp))
        Text(name, color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        when {
            wearing -> Text("WEARING", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
            owned -> Text("OWNED", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
            else -> Stars(grouped(cost), art, color = if (can) Gold else Muted, size = 11.dp, fontSize = 11)
        }
    }
}

// ---------------------------------------------------------------- journal

/** Sixteen keepsakes, one hidden in every zone. Missing ones show as a shadow with where to look. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.JournalScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    val shadow = remember { ColorFilter.tint(Color(0x5523392F), BlendMode.SrcIn) }
    SubScreen("SKY JOURNAL", controller, art) {
        Text("${profile.keepsakeCount} of ${Catalog.keepsakes.size} keepsakes found. One is hidden in every zone, off the easy line.", color = Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
        var zone = 0
        controller.run.cfg.worlds.forEachIndexed { w, spec ->
            Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(art.planets[w], null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Kicker(spec.name)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (name in spec.zones) {
                    val id = zone++
                    val found = profile.owns(profile.keepsakes, id)
                    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(if (found) Color(0x26F2A541) else Soft), contentAlignment = Alignment.Center) {
                            Image(art.keepsakes[id], null, Modifier.size(58.dp), colorFilter = if (found) null else shadow)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(if (found) Catalog.keepsakes[id].name else "Not found", color = if (found) Ink else Muted, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1)
                        Text(
                            if (found) Catalog.keepsakes[id].note else title(name), color = Muted, fontSize = 10.sp, lineHeight = 13.sp, textAlign = TextAlign.Center,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Divider()
        Kicker("SPOTTED")
        Spacer(Modifier.height(4.dp))
        Text("${profile.sightCount} of ${Sights.entries.size} sights spotted. Each zone has its own life passing in the background: look up now and then.", color = Muted, fontSize = 12.5.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (id in Sights.entries) {
                val seen = profile.spotted(id)
                Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).background(if (seen) Color(0x263A9AA8) else Soft), contentAlignment = Alignment.Center) {
                        Image(art.sights[id], null, Modifier.size(60.dp), colorFilter = if (seen) null else shadow)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(if (seen) Sights.all[id].name else "Not spotted", color = if (seen) Ink else Muted, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (seen) Sights.all[id].note else title(sightZone(id, controller)), color = Muted, fontSize = 10.sp, lineHeight = 13.sp, textAlign = TextAlign.Center,
                        maxLines = 4, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** The name of the first zone a sight belongs to: the journal's hint for one not yet spotted. */
private fun sightZone(id: Int, controller: GameController): String {
    val zone = Sights.zones.indexOfFirst { list -> list.any { Sights.entry(it) == id } }
    var z = 0
    for (spec in controller.run.cfg.worlds) for (name in spec.zones) { if (z == zone) return name; z++ }
    return ""
}
