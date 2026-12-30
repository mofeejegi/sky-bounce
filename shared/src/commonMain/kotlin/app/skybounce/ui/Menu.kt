package app.skybounce.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import app.skybounce.game.MiniChoice
import app.skybounce.game.MiniGame
import app.skybounce.game.Palette
import app.skybounce.game.Screen
import app.skybounce.game.Sights
import app.skybounce.render.GameArt
import app.skybounce.render.Shrink
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import app.skybounce.render.drawStanding
import app.skybounce.render.GROUNDS
import app.skybounce.platform.safeArea

/** Subscribes the caller to profile changes and returns the profile. */
@Composable
internal fun GameController.observedProfile(): Profile {
    profileVersion // read: recompose when the profile is saved
    return profile
}

// ---------------------------------------------------------------- shared pieces

/** A star icon and a number: the game's currency. */
@Composable
internal fun Stars(amount: String, art: GameArt, color: Color = Ink, size: Dp = 16.dp, fontSize: Int = 14) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(art.star, null, Modifier.size(size))
        Spacer(Modifier.width(4.dp))
        Heading(amount, fontSize.sp, color = color, maxLines = 1)
    }
}

@Composable
internal fun StarBalance(stars: Int, art: GameArt) {
    Box(
        Modifier.lift(PillShape, 4.dp).clip(PillShape).background(Glass).height(40.dp).padding(horizontal = 14.dp).semantics { contentDescription = "$stars stars" },
        contentAlignment = Alignment.Center,
    ) { Stars(grouped(stars), art, size = 18.dp, fontSize = 15) }
}

/** One mission: its text, how far along it is, and what it pays. [over] marks one whose progress is gone with the next run. */
@Composable
internal fun MissionRow(mission: Mission, progress: Int, done: Boolean, art: GameArt, over: Boolean = false) {
    val shown = if (done) mission.target else progress.coerceIn(0, mission.target)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(mission.title, color = Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                if (done) Box(Modifier.size(16.dp).clip(CircleShape).background(Leaf), contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Tick, Color.White, 9.dp) }
                else if (over) StartsOver()
                if (!done) Text("${grouped(shown)} / ${grouped(mission.target)}", color = Muted, fontSize = 11.5.sp, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(PillShape).background(Color(0xFFE6DCC6))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown.toFloat() / mission.target).clip(PillShape).background(if (done) Leaf else if (over) Palette.amber.copy(alpha = 0.45f) else Palette.amber))
            }
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) { Stars("+${mission.reward}", art, color = Gold, size = 14.dp, fontSize = 13) }
    }
}

/** How many of the metres that open [world] have been climbed in the world before it, over every run. */
@Composable
internal fun WayTo(world: Int, profile: Profile, label: String? = null) {
    val length = Profile.lengthOf(world - 1)
    val done = profile.climbed[world - 1].coerceIn(0, length)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label ?: "So far", color = Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${grouped(done)} / ${grouped(length)} m", color = Muted, fontSize = 11.5.sp, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(PillShape).background(Color(0xFFE6DCC6))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(done.toFloat() / length).clip(PillShape).background(Leaf))
        }
    }
}

/** True for a mission that has to be done in one run, was begun and not finished: the next run begins it again. */
internal fun startsOver(profile: Profile, slot: Int): Boolean = profile.mission(slot).kind.perRun && !profile.slotDone[slot] && profile.slotProgress[slot] > 0

/** The three missions. [over] marks those that start over with the next run: at the end of one. */
@Composable
internal fun MissionList(profile: Profile, art: GameArt, over: Boolean = false) {
    for (s in 0 until Profile.SLOTS) MissionRow(profile.mission(s), profile.slotProgress[s], profile.slotDone[s], art, over && startsOver(profile, s))
}

/** Sound effects and music, each on or off: on the pause card. */
@Composable
internal fun SoundToggles(controller: GameController, modifier: Modifier = Modifier) {
    val profile = controller.observedProfile()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Toggle("Sound", profile.sound) { controller.toggleSound() }
        Toggle("Music", profile.music) { controller.toggleMusic() }
    }
}

@Composable
private fun RowScope.Toggle(label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).pressable(Role.Switch, onClick = onClick).well().semantics { contentDescription = "$label ${if (on) "on" else "off"}" }
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(on)
    }
}

/** A heading inside a card, with room above it when it is not the first. */
@Composable
private fun Section(title: String, first: Boolean = false, note: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(title, 18.sp, Modifier.weight(1f))
        if (note != null) Text(note, color = Muted, fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- how a menu is laid out

/** How wide the menu's column is, beside her in a wide window. */
private val PANEL_WIDTH = 480.dp

/**
 * A menu in a wide window: the sky and her on the left, under [top] and [heading] and over [foot], and
 * the menu itself ([panel]) down the right. Everything is in view at once and nothing is laid over her.
 */
@Composable
private fun WideFrame(
    controller: GameController, top: @Composable RowScope.() -> Unit, heading: @Composable ColumnScope.() -> Unit,
    foot: (@Composable () -> Unit)? = null, panel: @Composable BoxScope.() -> Unit,
) {
    // the renderer stands her in the middle of the window unless a menu says where
    DisposableEffect(controller) { onDispose { controller.previewCenterPx = Float.NaN } }
    Box(Modifier.fillMaxSize().windowInsetsPadding(safeArea()).padding(horizontal = 32.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 1440.dp).fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = top)
                Spacer(Modifier.height(18.dp))
                heading()
                Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
                    val at = it.boundsInRoot()
                    controller.previewCenterPx = at.center.x
                    controller.previewLinePx = at.bottom - at.height * (if (foot != null) 0.07f else 0.14f)
                })
                foot?.invoke()
            }
            Box(Modifier.width(PANEL_WIDTH).fillMaxHeight(), contentAlignment = Alignment.Center, content = panel)
        }
    }
}

/**
 * Every menu screen but the main one: a way back, a title, the stars, and a card of [content].
 *
 * In a wide window the card stands beside her, only as tall as it needs to be. On a phone it is a sheet
 * that runs to the bottom edge of the window, behind the navigation bar, and scrolls; [short] is for a
 * screen with little on it, whose card ends where its content does. [scene] leaves room above the
 * sheet for her to be seen (the shop, so that new colours show; the Dash).
 */
@Composable
private fun SubScreen(title: String, controller: GameController, art: GameArt, scene: Boolean = false, short: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val profile = controller.observedProfile()
    if (LocalWide.current) {
        WideFrame(
            controller,
            top = {
                SkyChip(Glyph.Back, "Back") { controller.open(Screen.Menu) }
                StarBalance(profile.stars, art)
            },
            heading = { SkyTitle(title, 50.sp) },
        ) {
            Column(Modifier.padding(vertical = 24.dp).fillMaxWidth().paper().verticalScroll(rememberScrollState()).padding(22.dp), content = content)
        }
        return
    }
    val edges = safeArea()
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(edges.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SkyChip(Glyph.Back, "Back") { controller.open(Screen.Menu) }
            Box(Modifier.weight(1f).padding(horizontal = 14.dp)) { SkyTitle(title, 25.sp) }
            StarBalance(profile.stars, art)
        }
        if (scene) Spacer(Modifier.height(sceneRoom + 8.dp))
        val line = if (scene) Modifier.onGloballyPositioned { controller.previewLinePx = it.positionInRoot().y } else Modifier
        val shape = if (short) CardShape else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().weight(1f, fill = !short).then(line).paper(shape).verticalScroll(rememberScrollState())) {
            Column(
                (if (short) Modifier else Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Bottom))).fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
                content = content,
            )
        }
        if (short) Spacer(Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Bottom)).height(14.dp))
    }
}

// ---------------------------------------------------------------- main menu

/**
 * The title screen, laid over the idle scene of the selected world. The world card is the run about to
 * be played (the world, how it starts, PLAY and the daily sky); under it are the other ways to play and
 * the missions; and a dock at the foot leads to the shop, the journal and the scores.
 */
@Composable
fun MainMenu(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    var viewing by remember { mutableIntStateOf(profile.world) }
    val wide = LocalWide.current

    val top: @Composable RowScope.() -> Unit = {
        StarBalance(profile.stars, art)
        RankChip(profile, art)
        if (!wide) Spacer(Modifier.weight(1f))
        SkyChip(Glyph.Help, "How to play") { controller.startTutorial() }
        SkyChip(Glyph.Settings, "Settings") { controller.open(Screen.Settings) }
    }
    if (wide) {
        WideFrame(
            controller, top,
            heading = {
                SkyTitle("SKY BOUNCE", 74.sp, spacing = 2.sp)
                SkyTitle("An endless climb", 21.sp)
            },
            foot = { Dock(controller, profile, art, Modifier.widthIn(max = 420.dp).fillMaxWidth().paper().padding(6.dp)) },
        ) {
            // (scrolls only in a window too short for all of it, and then runs off the window's own edges)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WorldCard(controller, profile, art, viewing) { viewing = it }
                WaysToPlay(controller, art)
                MissionsCard(profile, art)
            }
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            // the scroll area is the whole window; the safe-area padding is inside it, so the content
            // scrolls behind the status and navigation bars instead of being cut off at them
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(safeArea()).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = top)
                Spacer(Modifier.height(12.dp))
                SkyTitle("SKY BOUNCE", 50.sp, spacing = 1.sp)
                SkyTitle("An endless climb", 17.sp)
                // the sky shows through here: she is hopping on the first trampoline of the chosen world,
                // which the renderer stands just above the card below (and which scrolls with it)
                Spacer(Modifier.height(sceneRoom))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.onGloballyPositioned { controller.previewLinePx = it.positionInRoot().y }) { WorldCard(controller, profile, art, viewing) { viewing = it } }
                    WaysToPlay(controller, art)
                    MissionsCard(profile, art)
                }
                Spacer(Modifier.height(72.dp)) // clear of the dock
            }
        }
        Dock(
            controller, profile, art,
            // a bar along the bottom edge, so that what scrolls under it is out of sight
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().paper(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .windowInsetsPadding(safeArea().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun RankChip(profile: Profile, art: GameArt) {
    Row(
        Modifier.lift(PillShape, 4.dp).clip(PillShape).background(Glass).height(40.dp).padding(start = 8.dp, end = 14.dp)
            .semantics { contentDescription = "Rank ${profile.rank}, stars times ${Catalog.multiplier(profile.multiplier)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(art.rankIcon, null, Modifier.size(26.dp))
        Spacer(Modifier.width(5.dp))
        Heading("Rank ${profile.rank}", 15.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text("×${Catalog.multiplier(profile.multiplier)}", color = Gold, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * The run about to be played: which world, how it starts (a paid head start, the hard no-boost mode),
 * and the two ways to start it.
 */
@Composable
private fun WorldCard(controller: GameController, profile: Profile, art: GameArt, viewing: Int, onView: (Int) -> Unit) {
    val day = controller.day
    val info = Catalog.worlds[viewing]
    val open = profile.worldUnlocked(viewing)
    Column(Modifier.fillMaxWidth().paper().padding(16.dp)) {
        WorldStrip(art, viewing, profile::worldUnlocked) { w -> onView(w); if (profile.worldUnlocked(w)) controller.chooseWorld(w) }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(info.title, 21.sp, Modifier.weight(1f), maxLines = 1)
            if (open && profile.best[viewing] > 0) Text("Best ${grouped(profile.best[viewing])} m", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Body(info.rule)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 4.dp)) {
            if (!open) {
                val cost = Shop.worldCosts[viewing]
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Body(info.unlock + ", or open it now.", Modifier.weight(1f), color = Ink, size = 12.5.sp)
                    Spacer(Modifier.width(12.dp))
                    PriceButton(grouped(cost), profile.stars >= cost, art) { controller.chooseWorld(viewing) }
                }
                Box(Modifier.padding(top = 2.dp, bottom = 10.dp)) { WayTo(viewing, profile) }
            } else {
                if (viewing == profile.world && controller.progression.maxHeadStart(viewing) > 0) HeadStart(controller, profile, art, viewing)
                Option("No boost", "Hard: no second wind", Modifier.pressable(Role.Switch) { controller.toggleNoBoost() }.semantics { contentDescription = "No boost mode ${if (profile.noBoost) "on" else "off"}" }) {
                    Switch(profile.noBoost, Violet)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(
                "Play", Modifier.weight(1f), large = true,
                sub = when {
                    !profile.tutorial -> "starts with a short lesson"
                    viewing != profile.world -> "in ${Catalog.worlds[profile.world].title}"
                    profile.noBoost && profile.bestNoBoost[profile.world] > 0 -> "no boost, best ${grouped(profile.bestNoBoost[profile.world])} m"
                    profile.noBoost -> "no boost"
                    else -> "the endless climb"
                },
            ) { controller.play(false) }
            val dailyBest = controller.progression.bestFor(0, true, day)
            BigButton(
                "Daily sky", Modifier.weight(1f), kind = ButtonKind.Sun, large = true,
                sub = if (dailyBest > 0) "today ${grouped(dailyBest)} m, streak ${profile.streak}" else "${Catalog.worlds[Daily.world(day)].title}, ${Daily.label(day).substringBeforeLast(' ')}",
            ) { controller.play(true) }
        }
    }
}

/** One line of how a run starts: its name, a word about it, and its control. */
@Composable
private fun Option(title: String, about: String, modifier: Modifier = Modifier, control: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            Text(about, color = Muted, fontSize = 12.sp, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        control()
    }
}

@Composable
private fun HeadStart(controller: GameController, profile: Profile, art: GameArt, world: Int) {
    val zones = controller.headStart
    val max = controller.progression.maxHeadStart(world)
    Option("Head start", if (zones == 0) "From the ground" else title(controller.run.zoneName(controller.run.slotStartLevel(zones)))) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Stepper("−", "Start lower", zones > 0) { controller.stepHeadStart(-1) }
            Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Heading("${grouped(zones * controller.run.cfg.zoneLengthMeters.toInt())} m", 14.5.sp, maxLines = 1)
                if (zones > 0) Stars(grouped(controller.progression.headStartCost(zones)), art, color = Gold, size = 11.dp, fontSize = 11)
            }
            Stepper("+", "Start higher", zones < max && controller.progression.headStartCost(zones + 1) <= profile.stars) { controller.stepHeadStart(1) }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE6DCC6)))
}

@Composable
private fun Stepper(sign: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.pressable(enabled = enabled, onClick = onClick).size(32.dp).then(if (enabled) Modifier.lift(CircleShape, 2.dp).clip(CircleShape).background(Color.White) else Modifier)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Heading(sign, 19.sp, color = if (enabled) Ink else Color(0xFFB7AF9C)) }
}

/** The other ways to play: the Dash, which is the one row on the menu that is not paper, and the mini-games. */
@Composable
private fun WaysToPlay(controller: GameController, art: GameArt) {
    controller.boardVersion // read: the Dash's row shows the top of its board
    val beaten = MiniGame.entries.count { controller.miniBest(it) > 0 }
    MenuRow(
        "90-Second Dash", "Compete for the top spot in\u00A0a\u00A0quick\u00A0run", // (on a narrow phone the last four words go to a second line together)
        icon = { Image(art.pickups.getValue(PickupKind.Dash), null, Modifier.size(50.dp)) },
        featured = true,
        pulse = controller.event, // at a stand this is what a passer-by should see first
    ) { controller.open(Screen.Dash) }
    MenuRow(
        "Mini-games", if (beaten == 0) "One part of the sky at a time" else "$beaten of ${MiniGame.entries.size} beaten",
        icon = { Image(art.keeper.faces[0], null, Modifier.size(48.dp)) },
    ) { controller.open(Screen.Minis) }
}

/** Half of one pulse of a menu row (see [MenuRow]): out for this long, then back. */
private const val PULSE_MS = 750

/**
 * Somewhere to go from the main menu: a picture, a name, a line about it and an arrow. A [featured] row
 * is the same in the game's deep green with pale lettering; [pulse] makes it swell a little, with an
 * amber edge that comes and goes.
 */
@Composable
private fun MenuRow(title: String, sub: String, icon: @Composable () -> Unit, featured: Boolean = false, pulse: Boolean = false, onClick: () -> Unit) {
    val beat = if (pulse) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(PULSE_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse)).value else 0f
    Row(
        Modifier.fillMaxWidth().then(if (pulse) Modifier.scale(1f + 0.025f * beat) else Modifier).pressable(onClick = onClick)
            .then(if (featured) Modifier.lift(CardShape).clip(CardShape).background(DeepGreen).border(1.dp, Color(0x40FFFFFF), CardShape) else Modifier.paper())
            .then(if (pulse) Modifier.border(3.dp, Palette.gold.copy(alpha = 0.25f + 0.75f * beat), CardShape) else Modifier)
            .padding(start = 14.dp, end = 16.dp, top = if (featured) 14.dp else 10.dp, bottom = if (featured) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Heading(title, if (featured) 20.sp else 17.sp, color = if (featured) Color.White else Ink, maxLines = 1)
            Spacer(Modifier.height(1.dp))
            Text(sub, color = if (featured) Color(0xE0FFFFFF) else Muted, fontSize = 12.5.sp, maxLines = if (featured) 2 else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        GlyphIcon(Glyph.Go, if (featured) Color.White else Muted, 18.dp)
    }
}

private val DeepGreen = Brush.linearGradient(listOf(Color(0xFF2F8A78), Color(0xFF1B4A54)))

@Composable
private fun MissionsCard(profile: Profile, art: GameArt) {
    val left = profile.missionsToNextRank
    Column(Modifier.fillMaxWidth().paper().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Missions", 17.sp, Modifier.weight(1f))
            Text("$left more to rank ${profile.rank + 1}", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(4.dp))
        MissionList(profile, art)
    }
}

/** The foot of the main menu: the shop, the journal and the scores, always in reach. */
@Composable
private fun Dock(controller: GameController, profile: Profile, art: GameArt, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        DockItem("Shop", art.bigStar, "Shop") { controller.open(Screen.Shop) }
        DockItem("Journal", art.journalIcon, "Journal, ${profile.keepsakeCount} of ${Catalog.keepsakes.size} keepsakes found") { controller.open(Screen.Journal) }
        DockItem("Scores", art.rankIcon, "High scores") { controller.open(Screen.Scores) }
    }
}

@Composable
private fun RowScope.DockItem(title: String, icon: ImageBitmap, label: String, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f, fill = false).widthIn(max = 150.dp).fillMaxWidth().pressable(onClick = onClick).height(52.dp).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Image(icon, null, Modifier.size(32.dp))
        Spacer(Modifier.width(7.dp))
        Heading(title, 15.5.sp, maxLines = 1)
    }
}

internal fun title(name: String) = name.lowercase().split(' ').joinToString(" ") { w -> if (w == "of") w else w.replaceFirstChar { it.uppercase() } }

@Composable
private fun PriceButton(price: String, affordable: Boolean, art: GameArt, onClick: () -> Unit) {
    BigButton("", kind = ButtonKind.Sun, enabled = affordable, small = true, label = { Stars(price, art, color = if (affordable) ButtonKind.Sun.text else Color(0xFF8B958F), size = 15.dp) }, onClick = onClick)
}

// ---------------------------------------------------------------- settings

/**
 * The settings, each a switch for the runs that follow: sound, music, the aim dots, (where the device
 * has a motion sensor) steering by tilt, and less motion. They are kept with the save. Under them, the controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(controller: GameController, art: GameArt, touch: Boolean) {
    val profile = controller.observedProfile()
    SubScreen("Settings", controller, art, short = true) {
        Section("Sound", first = true)
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 4.dp)) {
            Setting("Sound effects", "Bounces, chimes and the rest", profile.sound) { controller.toggleSound() }
            Rule()
            Setting("Music", "The tune behind the sky", profile.music) { controller.toggleMusic() }
        }
        Section("Play")
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 4.dp)) {
            Setting("Aim dots", "A dotted line to where she will land", profile.aim) { controller.toggleAim() }
            if (controller.tiltAvailable) {
                Rule()
                Setting("Tilt to steer", "Lean the device left and right", profile.tilt) { controller.toggleTilt() }
            }
            Rule()
            Setting("Reduce motion", "No shaking or flashes, and a stiller sky", controller.lessMotion) { controller.toggleLessMotion() }
        }
        Section("Controls")
        if (touch) Body(
            if (controller.tilting) "Lean the device to steer her. Tap a side of DASH to dart that way, and BOOST for a second jump, once per landing."
            else "Touch the sky to her left or right and she steers toward your finger. Flick sideways to dash, and tap BOOST for a second jump, once per landing.",
        ) else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            KeyHint(listOf("←", "→"), "steer"); KeyHint(listOf("Space"), "boost"); KeyHint(listOf("Shift"), "dash"); KeyHint(listOf("P"), "pause"); KeyHint(listOf("R"), "restart")
        }
    }
}

/** A fine line between two rows of a well. */
@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE6DCC6)))

/** One setting: its name, a line about it, and a switch. The whole row is the switch. */
@Composable
private fun Setting(title: String, about: String, on: Boolean, onClick: () -> Unit) =
    Option(title, about, Modifier.pressable(Role.Switch, onClick = onClick).semantics { contentDescription = "$title ${if (on) "on" else "off"}" }) { Switch(on) }

// ---------------------------------------------------------------- the 90-Second Dash

/**
 * Where a turn of the Dash starts: the world, one player or two, the keys, and the board. Two players
 * need a keyboard, so that button is only offered where there is one ([twoPlayers]). At a stand this is
 * the game's first screen; back leads to the rest of the game.
 */
@Composable
fun DashScreen(controller: GameController, art: GameArt, twoPlayers: Boolean) {
    controller.boardVersion // read: recompose when the board changes
    val world = controller.dashWorld
    SubScreen("90-Second Dash", controller, art, scene = true) {
        Heading("How high can you get?", 23.sp)
        Spacer(Modifier.height(2.dp))
        Body("Ninety seconds, one sky for everyone. A fall costs time. If the Keeper catches you, it's over.")
        Spacer(Modifier.height(12.dp))
        // Every world is open here, whatever has been unlocked in the rest of the game: each has its own
        // gravity and air, so each is a different turn, with a board and a ghost of its own.
        WorldStrip(art, world, { true }) { controller.chooseDashWorld(it) }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(Catalog.worlds[world].title, 18.sp, Modifier.weight(1f))
            if (controller.board.best > 0) Text("${controller.ghostName} leads at ${grouped(controller.board.best)} m", color = Gold, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Body(Catalog.worlds[world].rule)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("1 player", Modifier.weight(1f), large = true, sub = if (controller.board.best > 0) "race the leader's ghost" else "set the first height") { controller.playRace(1) }
            if (twoPlayers) BigButton("2 players", Modifier.weight(1f), kind = ButtonKind.Sun, large = true, sub = "side by side, one keyboard") { controller.playRace(2) }
        }
        Spacer(Modifier.height(12.dp))
        if (twoPlayers) KeyTable(
            listOf(
                "1 player" to listOf(listOf("←", "→"), listOf("Space"), listOf("Shift")),
                "Left player" to listOf(listOf("A", "D"), listOf("W"), listOf("S")),
                "Right player" to listOf(listOf("←", "→"), listOf("↑"), listOf("↓")),
            ),
        ) else Body("Touch the sky to her left or right to steer. BOOST gives a second jump, once per landing.", size = 12.5.sp)
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading("${Catalog.worlds[world].title} board", 18.sp, Modifier.weight(1f))
            // the same board in a window of its own, for a second monitor that the people watching can see
            // (not on a phone, which has one screen and would only be taken away from the game)
            if (twoPlayers) controller.crowd?.let { window -> BigButton("Open leaderboard", kind = ButtonKind.Quiet, small = true) { window.open() } }
            // emptied at the start of a day at a stand: held down, since it cannot be undone
            if (controller.board.entries.isNotEmpty()) { Spacer(Modifier.width(8.dp)); HoldButton("Hold to clear") { controller.clearBoard() } }
        }
        DashBoardList(controller)
    }
}

// ---------------------------------------------------------------- mini-games

/**
 * The mini-games: one section of the sky each, played by itself. They use the world
 * chosen on the menu, always with the boost, and nothing in them is banked.
 */
@Composable
fun MiniGamesScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    SubScreen("Mini-games", controller, art, short = true) {
        Heading("Pick a challenge", 21.sp)
        Spacer(Modifier.height(2.dp))
        Body("One part of the sky at a time, in the world chosen on the menu (${Catalog.worlds[profile.world].title}).")
        for (game in listOf(MiniGame.Seesaw, MiniGame.Springs, MiniGame.Chase, MiniGame.Meteors, MiniGame.Hail, MiniGame.Gale)) {
            val best = controller.miniBest(game)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().well().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(54.dp).clip(CircleShape).background(Paper), contentAlignment = Alignment.Center) {
                        Image(
                            when (game) { MiniGame.Springs -> art.launcher[0]; MiniGame.Chase -> art.keeper.faces[0]; MiniGame.Meteors -> art.meteors[0]; MiniGame.Seesaw -> art.seesaw[1]; MiniGame.Hail -> art.hail[0]; MiniGame.Gale -> art.sails[0] },
                            // (a rock is painted hanging from the middle of its picture, where its trampoline is)
                            null, if (game == MiniGame.Meteors) Modifier.size(62.dp).offset(y = (-9).dp) else Modifier.size(42.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Heading(title(game.title), 16.5.sp, maxLines = 1)
                        Body(game.blurb, size = 12.sp)
                        if (best > 0) Text(if (game.timed) "Best ${game.words(best)}" else "Highest beaten: $best", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    BigButton("Play", small = true) { controller.playMini(game) }
                }
                controller.miniChoice(game)?.let { MiniPicker(controller, game, it) }
            }
        }
    }
}

/** What can be set in a mini-game, under its row: how high or how hard, and for the Hailstorm where it falls as well. */
@Composable
private fun MiniPicker(controller: GameController, game: MiniGame, choice: MiniChoice) {
    if (game == MiniGame.Hail) {
        val over = controller.miniSettings.hailOverMeteors
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(CircleShape).background(Color(0xFFE6DCC6)).padding(3.dp)) {
            for ((name, meteors) in listOf("Zone entrance" to false, "Meteor shower" to true)) Box(
                Modifier.weight(1f).pressable(Role.RadioButton) { controller.hailOverMeteors(meteors) }
                    .then(if (over == meteors) Modifier.clip(CircleShape).background(Color.White) else Modifier).padding(vertical = 7.dp)
                    .semantics { contentDescription = "$name${if (over == meteors) ", chosen" else ""}" },
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (over == meteors) Ink else Muted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Stepper("−", "${title(game.title)}: lower", choice.value > choice.range.first) { controller.stepMini(game, -1) }
        Box(Modifier.width(76.dp), contentAlignment = Alignment.Center) { Heading(choice.name, 14.5.sp, maxLines = 1) }
        Stepper("+", "${title(game.title)}: higher", choice.value < choice.range.last) { controller.stepMini(game, 1) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(choice.difficulty, color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(choice.does, color = Muted, fontSize = 11.5.sp, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- scores

@Composable
fun ScoresScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    val day = controller.day
    SubScreen("High scores", controller, art) {
        Section("Best by starting world", first = true)
        for (w in 0 until Profile.WORLDS) {
            val open = profile.worldUnlocked(w)
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(art.planets[w], null, Modifier.size(32.dp).alpha(if (open) 1f else 0.4f))
                Spacer(Modifier.width(12.dp))
                Text(Catalog.worlds[w].title, color = if (open) Ink else Muted, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    if (!open) GlyphIcon(Glyph.Lock, Color(0xFFB7AF9C), 16.dp)
                    else if (profile.best[w] > 0) Heading("${grouped(profile.best[w])} m", 17.sp)
                    else Body("No run yet")
                    // the hard mode keeps its own best for each world
                    if (profile.bestNoBoost[w] > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        NoBoostTag()
                        Spacer(Modifier.width(6.dp))
                        Heading("${grouped(profile.bestNoBoost[w])} m", 13.5.sp, color = Violet)
                    }
                }
            }
        }
        Section("Daily sky", note = Daily.label(day))
        val today = controller.progression.bestFor(0, true, day)
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 6.dp)) {
            Stat("Today", if (today > 0) "${grouped(today)} m" else "Not played")
            Stat("Streak", "${if (profile.streakDay >= day - 1) profile.streak else 0} ${if (profile.streak == 1) "day" else "days"}")
            Stat("Longest streak", "${profile.bestStreak} ${if (profile.bestStreak == 1) "day" else "days"}")
        }
        Section("Top runs")
        if (profile.scores.isEmpty()) Body("Your ten highest runs will be listed here.")
        profile.scores.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Place(i)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Started on ${Catalog.worlds[s.world].title.replaceFirst("The ", "the ")}", color = Ink, fontSize = 14.sp)
                        // a run made in the hard mode carries its tag
                        if (s.noBoost) { Spacer(Modifier.width(7.dp)); NoBoostTag() }
                    }
                    Text((if (s.daily) "Daily sky, " else "") + Daily.label(s.day), color = Muted, fontSize = 11.5.sp)
                }
                Heading("${grouped(s.score)} m", 17.sp)
            }
        }
        Section("All time")
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 6.dp)) {
            Stat("Runs", grouped(profile.runs))
            Stat("Height climbed", "${grouped(profile.totalClimb)} m")
            Stat("Stars earned", grouped(profile.lifetimeStars))
            Stat("Missions finished", grouped(profile.missionsDone))
        }
    }
}

/** The small tag that marks a score or a best made without the boost. */
@Composable
private fun NoBoostTag() {
    Text(
        "No boost", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(PillShape).background(NoBoostBrush).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ---------------------------------------------------------------- shop

/** Upgrades and colours. She can be seen wearing them: above the sheet on a phone, beside the card in a wide window. */
@Composable
fun ShopScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    SubScreen("Shop", controller, art, scene = true) {
        Section("Upgrades", first = true)
        Column(Modifier.fillMaxWidth().well().padding(horizontal = 14.dp, vertical = 4.dp)) {
            Upgrade.entries.forEachIndexed { n, u ->
                val level = profile.upgrade(u)
                if (n > 0) Rule()
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(u.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(9.dp))
                            repeat(u.costs.size) { i -> Box(Modifier.padding(end = 4.dp).size(8.dp).clip(CircleShape).background(if (i < level) Palette.amber else Color(0xFFDCD0B6))) }
                        }
                        Body(u.blurb, size = 12.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    if (level >= u.costs.size) Text("Owned", color = Color(0xFF2F7A62), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    else PriceButton(grouped(u.costs[level]), profile.stars >= u.costs[level], art) { controller.buyUpgrade(u) }
                }
            }
        }
        Section("Scarves")
        Grid(Shop.scarves.size, 4) { i ->
            val c = Catalog.scarves[i]
            Swatch(Shop.scarves[i].name, Shop.scarves[i].cost, profile.owns(profile.scarves, i), profile.scarf == i, profile.stars, art, Brush.linearGradient(listOf(c.front, c.back))) { controller.chooseScarf(i) }
        }
        Section("Jackets")
        Grid(Shop.jackets.size, 4) { i ->
            val c = Catalog.jackets[i]
            Swatch(Shop.jackets[i].name, Shop.jackets[i].cost, profile.owns(profile.jackets, i), profile.jacket == i, profile.stars, art, Brush.linearGradient(listOf(c, c))) { controller.chooseJacket(i) }
        }
    }
}

/** [count] things in rows of [columns], sharing the width evenly: a last row that is not full keeps the same column widths. */
@Composable
private fun Grid(count: Int, columns: Int, gap: Dp = 8.dp, item: @Composable (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in 0 until (count + columns - 1) / columns) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (col in 0 until columns) Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { val i = row * columns + col; if (i < count) item(i) }
        }
    }
}

@Composable
private fun Swatch(name: String, cost: Int, owned: Boolean, wearing: Boolean, stars: Int, art: GameArt, brush: Brush, onClick: () -> Unit) {
    val can = owned || stars >= cost
    Column(
        Modifier.fillMaxWidth().pressable(enabled = can, onClick = onClick).clip(WellShape).background(if (wearing) Color(0x33F2A541) else PaperWell)
            .border(2.dp, if (wearing) Palette.amber else Color.Transparent, WellShape).padding(vertical = 10.dp)
            .semantics { contentDescription = name + if (wearing) ", wearing" else if (owned) ", owned" else ", $cost stars" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(34.dp).alpha(if (can) 1f else 0.5f).lift(CircleShape, 3.dp).clip(CircleShape).background(brush).border(2.dp, Color(0x59FFFFFF), CircleShape))
        Spacer(Modifier.height(7.dp))
        Text(name, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.height(1.dp))
        when {
            wearing -> Text("Wearing", color = Gold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            owned -> Text("Owned", color = Muted, fontSize = 11.5.sp)
            else -> Stars(grouped(cost), art, color = if (can) Gold else Muted, size = 12.dp, fontSize = 12)
        }
    }
}

// ---------------------------------------------------------------- journal

/** The keepsakes, one hidden in every zone, and the sights. Missing ones show as a shadow with where to look. */
@Composable
fun JournalScreen(controller: GameController, art: GameArt) {
    val profile = controller.observedProfile()
    val shadow = remember { ColorFilter.tint(Color(0x4023392F), BlendMode.SrcIn) }
    val columns = if (LocalWide.current) 4 else 3
    SubScreen("Sky journal", controller, art) {
        Section("Keepsakes", first = true, note = "${profile.keepsakeCount} of ${Catalog.keepsakes.size} found")
        Body("One is hidden in every zone, off the easy line.")
        var zone = 0
        controller.run.cfg.worlds.forEachIndexed { w, spec ->
            val from = zone
            zone += spec.zones.size
            Row(Modifier.padding(top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(art.planets[w], null, Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Heading(title(spec.name), 15.5.sp)
            }
            Grid(spec.zones.size, columns, 12.dp) { i ->
                val id = from + i
                val found = profile.owns(profile.keepsakes, id)
                Finding(art.keepsakes[id], if (found) Catalog.keepsakes[id].name else "Not found", if (found) Catalog.keepsakes[id].note else title(spec.zones[i]), found, shadow)
            }
        }
        Section("Sights", note = "${profile.sightCount} of ${Sights.entries.size} spotted")
        Body("Each zone has its own life passing in the background. Look up now and then.")
        Spacer(Modifier.height(12.dp))
        val sights = Sights.entries.toList()
        Grid(sights.size, columns, 12.dp) { i ->
            val id = sights[i]
            val seen = profile.spotted(id)
            // (what stands on a floating piece of ground is shown on it, as in the sky)
            val standing: (@Composable () -> Unit)? = GROUNDS[id]?.let { ground ->
                {
                    Canvas(Modifier.size(60.dp)) {
                        // (one shadow for the two of them: it is see-through, and would be darker where they meet)
                        drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { if (!seen) colorFilter = shadow })
                        Shrink.scale = size.width / 100f
                        scale(Shrink.scale, Offset.Zero) { drawStanding(art, id, ground, 50f, 50f, 70f, null, null, 1f, 1f) }
                        Shrink.scale = 0f
                        drawContext.canvas.restore()
                    }
                }
            }
            Finding(art.sights[id], if (seen) Sights.all[id].name else "Not spotted", if (seen) Sights.all[id].note else title(sightZone(id, controller)), seen, shadow, standing)
        }
    }
}

/** One thing in the journal: its picture (a shadow until it is found), its name, and a note or where to look. */
@Composable
private fun Finding(picture: ImageBitmap, name: String, note: String, found: Boolean, shadow: ColorFilter, drawn: (@Composable () -> Unit)? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)).background(if (found) Color(0x33F2A541) else PaperWell), contentAlignment = Alignment.Center) {
            if (drawn != null) drawn() else Image(picture, null, Modifier.size(60.dp), colorFilter = if (found) null else shadow)
        }
        Spacer(Modifier.height(6.dp))
        Text(name, color = if (found) Ink else Muted, fontSize = 12.sp, fontWeight = if (found) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1)
        Body(note, size = 11.5.sp, align = TextAlign.Center, maxLines = 4)
    }
}

/** The name of the first zone a sight belongs to: the journal's hint for one not yet spotted. */
private fun sightZone(id: Int, controller: GameController): String {
    val zone = Sights.zones.indexOfFirst { list -> list.any { Sights.entry(it) == id } }
    var z = 0
    for (spec in controller.run.cfg.worlds) for (name in spec.zones) { if (z == zone) return name; z++ }
    return ""
}
