package app.skybounce.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skybounce.core.Dash
import app.skybounce.core.DashBoard
import app.skybounce.core.DashPlace
import app.skybounce.core.grouped
import app.skybounce.game.Catalog
import app.skybounce.game.GameController
import app.skybounce.game.Overlay
import app.skybounce.game.Palette
import app.skybounce.game.Screen
import app.skybounce.render.GameArt
import app.skybounce.render.OopsLook
import app.skybounce.render.SkyLettering
import app.skybounce.render.drawOops
import app.skybounce.render.stillOf
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private val Cheer = Color(0xFF27735A)

/** What the Dash's result card says: how good the height is, how the turn ended, and what comes next. */
internal object DashWords {
    /** From this height a turn is celebrated with confetti, wherever it comes on the board. */
    const val GREAT = 1000

    fun praise(score: Int): String = when {
        score < 50 -> "Up you get!"
        score < 200 -> "You're off the ground!"
        score < 450 -> "Good start!"
        score < 700 -> "Nice climbing!"
        score < GREAT -> "Strong run!"
        score < 1300 -> "Great score!"
        score < 1650 -> "Amazing score!"
        score < 1900 -> "Incredible climb!"
        else -> "Sky legend!"
    }

    /** How it ended: [left] is the seconds still on the clock when she was caught or crushed, or -1 when time ran out. */
    fun ended(place: DashPlace, left: Int): String = when {
        left >= 0 && place == DashPlace.Seesaw -> "Flattened by the rock with $left s left."
        left >= 0 -> "Caught by the Keeper with $left s left."
        else -> "Time ran out " + when (place) {
            DashPlace.Trampolines -> "between trampolines."
            DashPlace.Balloons -> "among the balloons."
            DashPlace.Meteors -> "in the meteor shower."
            DashPlace.Hail -> "after the hail hit you."
            DashPlace.Hoops -> "in the hoops."
            DashPlace.Launchers -> "at the launchers."
            DashPlace.Seesaw -> "at the seesaw."
            DashPlace.Keeper -> "with the Keeper behind you."
        }
    }

    private fun name(place: DashPlace): String = when (place) {
        DashPlace.Trampolines -> "the next trampoline"
        DashPlace.Balloons -> "the balloons"
        DashPlace.Meteors -> "the meteors"
        DashPlace.Hail -> "the hailstorm"
        DashPlace.Hoops -> "the hoops"
        DashPlace.Launchers -> "the launchers"
        DashPlace.Seesaw -> "the seesaw"
        DashPlace.Keeper -> "the Keeper"
    }

    /** Something to try for: the next part of the course above [score] metres. */
    fun ahead(score: Int): String {
        val (place, more) = Dash.next(score) ?: return if (score >= Dash.TOP) "You climbed the whole course!" else "Only ${Dash.TOP - score} m to the end of the course!"
        return if (more <= 60) "So close! Only $more m to ${name(place)}." else "Next up: ${name(place)}, $more m higher."
    }

    /** The word stuck on the scene. */
    fun sticker(place: DashPlace): String = when (place) {
        DashPlace.Trampolines -> "Worn out!"
        DashPlace.Balloons -> "Pffffft!"
        DashPlace.Meteors -> "Going down..."
        DashPlace.Hail -> "Brrrr!"
        DashPlace.Hoops -> "Stuck!"
        DashPlace.Launchers -> "Poof!"
        DashPlace.Keeper -> "Gotcha!"
        DashPlace.Seesaw -> "Splat!"
    }

    /** When it is stuck there, in milliseconds. */
    fun stickerAt(place: DashPlace): Int = if (place == DashPlace.Launchers) 1050 else 500

    /** The sound of the scene's first time round, and the seconds into it. It is heard once. */
    fun sound(place: DashPlace): Pair<String, Int>? = when (place) {
        DashPlace.Trampolines -> "bounce" to 250
        DashPlace.Balloons -> "balloon" to 150
        DashPlace.Meteors -> null
        DashPlace.Hail -> "hail_hit" to 1600
        DashPlace.Hoops -> "hoop" to 200
        DashPlace.Launchers -> "cushion" to 1050
        DashPlace.Keeper -> "pop" to 200
        DashPlace.Seesaw -> "bumper" to 500
    }
}

/** How long the height takes to count up, and when what follows it appears, in milliseconds. */
private const val COUNT_WAIT = 100
private const val COUNT_MS = 550

/** One player's end of the turn, and how far along its telling is: it plays, or stays at [set]. */
private class Ending(val half: GameController, val player: Int, val score: Int, val set: Float?) {
    val count = Animatable(set ?: 0f)
    val cheer = Animatable(set ?: 0f)
    val look = OopsLook(half.racePlace, half.dashWorld, half.raceZone, half.profile.jacket, half.profile.scarf)
}

/**
 * How a turn of the Dash ended: a comic scene of the part of the course it ended in, the height counting up, a word
 * for it and something to try for; initials for a turn that made the board, and the board with the new turn marked on
 * it. In a wide window the ending is on the left (one for each player) and the board on the right.
 * With [held] it does not play: it stands still that far (0..1) into its entrance, for the rehearsal (`Rehearsal`).
 */
@Composable
internal fun DashCard(o: Overlay.DashOver, controller: GameController, art: GameArt, held: Float? = null) {
    controller.boardVersion // read: recompose when a turn goes on the board
    val set = held ?: if (controller.scene.reducedMotion) 1f else null
    val endings = remember(o, set) { o.scores.mapIndexed { i, score -> Ending(if (i == 0) controller else controller.rival ?: controller, i, score, set) } }
    val enter = remember(o, set) { Animatable(set ?: 0f) }
    LaunchedEffect(enter) { if (set == null) enter.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 520f)) }
    for (e in endings) LaunchedEffect(e) {
        if (e.set != null) return@LaunchedEffect
        delay(COUNT_WAIT.toLong())
        e.count.animateTo(1f, tween(COUNT_MS, easing = FastOutSlowInEasing))
        e.cheer.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }
    if (held == null) LaunchedEffect(o) {
        // (two players' scenes make one sound: the first one's)
        DashWords.sound(endings[0].look.place)?.let { (name, at) -> delay(at.toLong()); controller.sound.play(name, 0.55f) }
    }
    val party = (set == null || held != null) && (o.scores.max() >= DashWords.GREAT || controller.places.any { it == 0 })
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val room = maxHeight
        // (a phone on its side has the width for both halves too, and not the height for one over the other)
        val wide = if (room < 500.dp) maxWidth >= 640.dp else LocalWide.current
        val two = endings.size == 2
        val entering = controller.entryPlayer >= 0
        val card = Modifier.padding(if (room < 500.dp) 10.dp else 16.dp).graphicsLayer {
            val k = enter.value
            alpha = (k * 1.6f).coerceIn(0f, 1f)
            translationY = (1f - k) * 90.dp.toPx()
            scaleX = 0.92f + 0.08f * k; scaleY = scaleX
        }
        if (wide) {
            // (what is left of the height once the words under the scene have theirs)
            val scene = (room - if (room < 500.dp) 250.dp else 300.dp).coerceIn(100.dp, if (two) 220.dp else 290.dp)
            Row(card.widthIn(max = if (two) 1080.dp else 900.dp).paper(RoundedCornerShape(28.dp)).padding(if (room < 500.dp) 12.dp else 20.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(if (two) 1.7f else 1.2f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (room >= 500.dp) { KickerPill(title(controller)); Spacer(Modifier.height(12.dp)) }
                    if (two) Both(endings, art, scene) else {
                        Scene(endings[0], art, scene)
                        Spacer(Modifier.height(12.dp))
                        Result(endings[0], controller)
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) { Board(controller, two) }
            }
        } else {
            // on a small screen the scene stands beside the height, so that the keys for the initials stay on the screen
            val tight = !two && room < (if (entering) 740.dp else 650.dp)
            val scene = (room - (if (entering) 610.dp else 530.dp)).coerceIn(112.dp, 210.dp)
            Column(
                card.widthIn(max = 420.dp).paper(RoundedCornerShape(28.dp)).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = if (tight) 14.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tight) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Scene(endings[0], art, 112.dp, Modifier.weight(1.1f), sticker = false)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Result(endings[0], controller, small = true) }
                } else {
                    KickerPill(title(controller))
                    Spacer(Modifier.height(10.dp))
                    if (two) Both(endings, art, 112.dp) else {
                        Scene(endings[0], art, scene)
                        Spacer(Modifier.height(8.dp))
                        Result(endings[0], controller)
                    }
                }
                Spacer(Modifier.height(if (tight) 8.dp else 12.dp))
                Board(controller, two)
            }
        }
        if (party) Confetti(o, held)
    }
}

private fun title(controller: GameController) = "90-Second Dash, ${Catalog.worlds[controller.dashWorld].title}"

/** Both players side by side, the winner's half in gold. */
@Composable
private fun Both(endings: List<Ending>, art: GameArt, scene: Dp) {
    val (a, b) = endings.map { it.score }
    val lead = if (a == b) -1 else if (a > b) 0 else 1
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (e in endings) Column(
            Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(if (lead == e.player) Color(0x4DF2A541) else PaperWell).padding(7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Scene(e, art, scene)
            Spacer(Modifier.height(8.dp))
            val name = "Player ${e.player + 1}"
            Text(if (lead == e.player) "$name wins!" else if (lead < 0) "$name, a draw" else name, color = if (lead == e.player) Gold else Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Counting(e, 32.sp)
            Praise(e, 17.sp)
            Line(DashWords.ended(e.look.place, e.half.raceOut), if (e.half.raceOut >= 0) Coral else Muted)
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** One player's height, a word for it, how the turn ended, what is next, and where it comes on the board. */
@Composable
private fun ColumnScope.Result(e: Ending, controller: GameController, small: Boolean = false) {
    Praise(e, if (small) 17.sp else 25.sp)
    Counting(e, if (small) 32.sp else 52.sp)
    Line(DashWords.ended(e.look.place, e.half.raceOut), if (e.half.raceOut >= 0) Coral else Muted, small)
    if (small) return
    Line(DashWords.ahead(e.score), Cheer)
    val place = controller.places[0]
    val board = controller.board
    val made = controller.entryPlayer == 0
    Line(
        when {
            made && board.placeOf(e.score) == 0 -> "That's the best on the board!"
            made -> "That makes the board!"
            place == 0 -> "Top of the board! Your run is the ghost now."
            place > 0 -> "Number ${place + 1} on the board!"
            board.placeOf(e.score) >= 0 -> "Left off the board."
            board.entries.size >= DashBoard.SIZE -> "The board starts at ${grouped(board.entries.last().score)} m."
            else -> "Land a trampoline to get on the board."
        },
        if (place >= 0 || made) Gold else Muted,
    )
}

@Composable
private fun Line(text: String, color: Color, small: Boolean = false) =
    Text(text, color = color, fontSize = if (small) 12.sp else 13.5.sp, lineHeight = if (small) 15.sp else 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)

/** The height, counted up from the ground. */
@Composable
private fun Counting(e: Ending, size: TextUnit) =
    Heading("${grouped((e.score * e.count.value).roundToInt())} m", size, Modifier.semantics { contentDescription = "${e.score} metres" }, spacing = (-1).sp, maxLines = 1)

/** A word for the height, which jumps out once it has been counted. */
@Composable
private fun Praise(e: Ending, size: TextUnit) = Heading(
    DashWords.praise(e.score), size, Modifier.graphicsLayer { val k = e.cheer.value; alpha = (k * 3f).coerceIn(0f, 1f); scaleX = 0.4f + 0.6f * k; scaleY = scaleX },
    color = Cheer, align = TextAlign.Center, maxLines = 1,
)

/** The comic scene of how it ended, in a frame of its own, with a word stuck on its corner. */
@Composable
private fun Scene(e: Ending, art: GameArt, height: Dp, modifier: Modifier = Modifier, sticker: Boolean = true) {
    var t by remember(e) { mutableFloatStateOf(if (e.set != null) stillOf(e.look.place) else 0f) }
    if (e.set == null) LaunchedEffect(e) {
        var first = 0L
        while (true) withFrameNanos { now -> if (first == 0L) first = now; t = (now - first) / 1_000_000_000f }
    }
    val text = rememberTextMeasurer()
    val ha = remember(text) { text.measure("Ha!", TextStyle(Color.White, 40.sp, FontWeight.Black, fontFamily = SkyLettering.family)) }
    val shape = RoundedCornerShape(20.dp)
    val pop = remember(e) { Animatable(e.set ?: 0f) }
    if (e.set == null) LaunchedEffect(e) { delay(DashWords.stickerAt(e.look.place).toLong()); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) }
    Box(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height).clip(shape).clipToBounds().border(3.dp, Color.White, shape)) { drawOops(e.look, art, t, ha) }
        if (sticker) Heading(
            DashWords.sticker(e.look.place), 18.sp,
            Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 10.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = -7f }
                .clip(RoundedCornerShape(12.dp)).background(Coral).border(2.5.dp, Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 5.dp),
            color = Color.White, maxLines = 1,
        )
    }
}

/** Initials for a turn that made the board, or the board and what to do next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Board(controller: GameController, two: Boolean) {
    val entering = controller.entryPlayer
    if (entering >= 0) {
        CardLabel(if (two) "Player ${entering + 1}, your initials" else "Your initials")
        Spacer(Modifier.height(2.dp))
        Text("Two or three letters", Modifier.fillMaxWidth(), color = Muted, fontSize = 12.5.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0 until DashBoard.NAME_LENGTH) Box(
                Modifier.size(width = 54.dp, height = 56.dp).well()
                    .border(2.5.dp, if (i == controller.entryName.length) Palette.amber else Color.Transparent, WellShape),
                contentAlignment = Alignment.Center,
            ) { Heading(controller.entryName.getOrNull(i)?.toString() ?: "", 32.sp) }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            for (c in 'A'..'Z') LetterKey(c.toString()) { controller.typeInitial(c) }
            LetterKey("Delete", wide = true) { controller.eraseInitial() }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Add to board", Modifier.weight(1f), enabled = controller.entryReady) { controller.confirmInitials() }
            BigButton("Skip", Modifier.weight(0.42f), kind = ButtonKind.Quiet) { controller.skipInitials() }
        }
    } else {
        CardLabel("${Catalog.worlds[controller.dashWorld].title} board")
        Spacer(Modifier.height(4.dp))
        DashBoardList(controller, marked = controller.places.filter { it >= 0 }, rows = 5)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (two) "Rematch" else "Play again", Modifier.weight(1f)) { controller.restart() }
            BigButton("Done", Modifier.weight(1f), kind = ButtonKind.Quiet) { controller.open(Screen.Dash) }
        }
    }
}

private val PAPERS = listOf(Palette.gold, Palette.coral, Palette.teal, Palette.violet, Color(0xFF3FAE86), Color.White)
private const val CONFETTI = 64
private const val CONFETTI_S = 3f

/** Paper thrown up from both sides of the window for a great height, once. Nothing under it is covered up for a finger or a mouse. */
@Composable
private fun Confetti(key: Any, held: Float?) {
    var t by remember(key) { mutableFloatStateOf(held ?: 0f) }
    if (held == null) LaunchedEffect(key) {
        delay((COUNT_WAIT + COUNT_MS).toLong())
        var first = 0L
        while (t < CONFETTI_S) withFrameNanos { now -> if (first == 0L) first = now; t = (now - first) / 1_000_000_000f + 0.001f }
    }
    Canvas(Modifier.fillMaxSize()) {
        if (t <= 0f || t >= CONFETTI_S) return@Canvas
        fun dice(k: Int, n: Int): Float { val v = sin(k * 12.9898f + n * 78.233f) * 43758.547f; return v - floor(v) }
        val unit = size.height / 800f
        for (k in 0 until CONFETTI) {
            val left = k % 2 == 0
            // thrown inwards and up, slowed by the air, then fluttering down
            val out = (1f - exp(-2.2f * t)) / 2.2f
            val vx = (120f + 900f * dice(k, 1)) * (if (left) 1f else -1f) * size.width / size.height.coerceAtLeast(1f)
            val vy = 1150f + 900f * dice(k, 2)
            val fall = 150f + 90f * dice(k, 3)
            val x = (if (left) 0f else size.width) + (vx * out + 16f * sin(t * (2f + 2f * dice(k, 4)) + k)) * unit
            val y = size.height * 0.9f + (-vy * out + fall * t * t * 0.8f) * unit
            val flat = cos(t * (6f + 6f * dice(k, 5)) + k)
            withTransform({ translate(x, y); rotate((k * 40f + t * 150f * (dice(k, 6) - 0.5f) * 2f) % 360f, Offset.Zero); scale(1f, flat, Offset.Zero) }) {
                drawRect(PAPERS[k % PAPERS.size], Offset(-5f * unit, -3.2f * unit), Size(10f * unit, 6.4f * unit), alpha = ((CONFETTI_S - t) / 0.8f).coerceIn(0f, 1f))
            }
        }
    }
}
