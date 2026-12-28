package app.skybounce.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Fixed-timestep driver. Feed it wall-clock frame times; it runs whole simulation steps and
 * exposes [alpha] for render interpolation. One-shot actions are queued and applied by the next step.
 */
class Stepper {
    var acc = 0.0
        private set
    var alpha = 1.0
        private set
    var pendingRescue = false
        private set
    var pendingDash = false
        private set
    private var pendingDashDir = 0
    /** A finger or the key is down right now (see [StepInput.hold]). Set by the presentation layer every frame. */
    var hold = false

    fun reset() {
        acc = 0.0; alpha = 1.0; pendingRescue = false; pendingDash = false; pendingDashDir = 0
    }

    fun queueRescue(run: Run) { if (run.status == RunStatus.Playing) pendingRescue = true }
    /** [dir] -1 or 1 dashes that way; 0 follows the held steering, then the current velocity. */
    fun queueDash(run: Run, dir: Int = 0) { if (run.status == RunStatus.Playing) { pendingDash = true; pendingDashDir = dir } }

    /**
     * Long frames are clamped to cfg.maxFrameTime (bounded catch-up). Returns the number of steps taken.
     */
    fun advance(run: Run, steer: Double, pointerX: Double?, frameDt: Double, events: MutableList<GameEvent>): Int {
        val h = run.cfg.fixedStep
        if (run.status != RunStatus.Playing) { acc = 0.0; alpha = 1.0; return 0 }
        acc += clamp(frameDt, 0.0, run.cfg.maxFrameTime)
        var n = 0
        while (acc >= h - 1e-9 && run.status == RunStatus.Playing) {
            val input = StepInput(steer, pointerX, pendingRescue, pendingDash, pendingDashDir, hold)
            pendingRescue = false
            pendingDash = false
            pendingDashDir = 0
            run.step(input, h, events)
            acc -= h
            n++
        }
        if (run.status != RunStatus.Playing) acc = 0.0
        alpha = clamp(acc / h, 0.0, 1.0)
        return n
    }
}

class PathPoint(val x: Double, val y: Double)
class PredictedLanding(val x: Double, val y: Double, val bed: Int, val perfect: Boolean)
class Prediction(val points: List<PathPoint>, val landing: PredictedLanding?)

/**
 * Predicts the flight path assuming the current steering is held and nothing is collected.
 * Same air model, wind and moving-bed poses as the simulation; ignores powers.
 */
fun Run.predictPath(steer: Double = 0.0, horizon: Double = 1.4, dtStep: Double = 1.0 / 30.0): Prediction {
    val c = cfg
    val r = c.playerRadius
    var x = player.x
    var y = player.y
    var vx = player.vx
    var vy = player.vy
    var t = time
    val scale = timeScale
    val points = ArrayList<PathPoint>()
    val beds = platforms.map { it.copy() }
    val s = clamp(steer, -1.0, 1.0)
    var elapsed = 0.0
    while (elapsed < horizon) {
        val dt = dtStep * scale
        t += dt
        val level = levelAt(y)
        val spec = c.worlds[worldAt(level)]
        vx += (s * c.steerAccel + windAt(x, y, t, vx)) * dt
        vx *= exp(-c.airDrag * dt)
        if (abs(vx) > c.fastDragThreshold) vx *= exp(-c.fastDrag * dt)
        vx = clamp(vx, -c.maxAirSpeed, c.maxAirSpeed)
        if (inThermal(y)) vy += (c.thermalVy * spec.launch - vy) * c.thermalGain * dt else vy += c.gravity * spec.gravity * dt
        val ox = x
        val oy = y
        x = clamp(x + vx * dt, c.wallMargin, c.worldWidth - c.wallMargin)
        y += vy * dt
        for (b in beds) {
            if (b.ghost || b.broken || !solidAt(b, t)) continue
            val pa = b.a
            val px = b.x
            applyPose(b, t)
            val prevDist = (ox - px) * sin(pa) - (oy - b.y) * cos(pa) - r
            val nx = sin(b.a)
            val ny = -cos(b.a)
            val dist = (x - b.x) * nx + (y - b.y) * ny - r
            val along = (x - b.x) * cos(b.a) + (y - b.y) * sin(b.a)
            if (prevDist >= -c.contactSlop && dist <= 0 && vx * nx + vy * ny < 0 && abs(along) < b.w / 2 + c.edgeTolerance) {
                points += PathPoint(x, y)
                return Prediction(points, PredictedLanding(x, y, b.i, b.type != BedType.Cushion && abs(along) < b.w * perfectShare(b)))
            }
        }
        points += PathPoint(x, y)
        elapsed += dtStep
    }
    return Prediction(points, null)
}

/**
 * Deterministic test pilot (identical to web-prototype/src/autopilot.js; keep both in sync).
 * Steers toward the next trampoline above the highest landing and uses powers at simple moments.
 * (The Gale is not in the prototype: see [galeInput].)
 */
fun autopilot(run: Run, stepIndex: Int): StepInput {
    val p = run.player
    val c = run.cfg
    run.gales.firstOrNull { p.y < it.foot && run.topLevel in it.first - 1 until it.last }?.let { return galeInput(run, it) }
    // swinging round a slingshot body: wind up fully, then let go when the fling would carry her to the
    // next body (or, from the last one, when it points nearly straight up)
    val swinging = run.orbitSling
    if (swinging != null) {
        if (run.orbitTime < 0.05) return StepInput()
        if (run.orbitWind < 1.0) return StepInput(hold = true)
        val next = run.slings.firstOrNull { it.y < swinging.y - 10 }
        val speed = run.slingFling(swinging.level, 1.0)
        var vx = -sin(run.orbitAngle) * run.orbitDir * speed
        var vy = cos(run.orbitAngle) * run.orbitDir * speed
        if (next == null) return StepInput(hold = vy > -0.96 * speed)
        val g = c.gravity * c.worlds[run.worldAt(swinging.level)].gravity
        var x = p.x
        var y = p.y
        var reaches = false
        for (k in 0 until 48) {
            vy += g / 40
            x += vx / 40
            y += vy / 40
            if (hypot(x - next.x, y - next.y) < c.slingCatch * 0.55) { reaches = true; break }
        }
        return StepInput(hold = !reaches)
    }
    // the next thing to land on above the highest landing: a balloon in a balloon field, else a trampoline
    val target = run.platforms.firstOrNull { it.i > run.topLevel && !it.ghost && !it.broken } ?: run.platforms.last()
    val above = run.balloons.filter { !it.popped && it.y < p.y - 10 && it.y > target.y } // above her, below the next trampoline
    val row = above.minOfOrNull { it.level }
    val balloon = above.filter { it.level == row }.minByOrNull { abs(it.x - p.x) }
    // in a hoop run: the lowest hoop above her
    val hoop = run.hoops.firstOrNull { it.y < p.y - 10 && it.y > target.y }
    // in a slingshot run: the lowest body above her
    val sling = run.slings.firstOrNull { it.y < p.y - 10 && it.y > target.y }
    // In a meteor shower: of the rocks she can come down on (her arc meets the falling mat, and she can
    // steer that far in the time), the one where she would land highest. Failing that the nearest rock
    // under her, and failing that the trampoline under her, to wait for a rock to come down.
    var rockX = 0.0
    var rockY = 0.0
    var rockCost = 1e9
    // (only once she is in the shower: from the trampoline at its foot up to its top)
    if (run.meteors.isNotEmpty() && p.y > run.meteors[0].top && p.y < run.meteors[0].top + run.meteors[0].span + 40) {
        val g = c.gravity * c.worlds[run.worldAt(run.levelAt(p.y))].gravity
        var nearX = 0.0
        var nearY = 0.0
        var nearCost = 1e9
        for (m in run.meteors) {
            val my = m.y(run.time)
            val rel = p.vy - m.speed
            // her feet must get clear above the mat, with a little to spare, before coming down on it
            val below = p.y + c.playerRadius - my
            val clear = (if (rel < 0) rel * rel / (2 * g) else 0.0) - below
            if (my <= target.y || clear < 12) continue
            val disc = rel * rel - 2 * g * below
            val t = (-rel + sqrt(disc)) / g
            val landY = my + m.speed * t
            if (t < 0.05 || landY > m.floor - c.meteorFade - 20) continue
            // where the rock will be when she comes down on it
            val landX = m.x(run.time + t)
            val dx = abs(landX - p.x)
            if (dx <= 40 + 210 * t * t) { val cost = landY + dx * 0.5; if (cost < rockCost) { rockCost = cost; rockX = landX; rockY = my } }
            else if (my > p.y && dx < nearCost) { nearCost = dx; nearX = landX; nearY = my }
        }
        if (rockCost == 1e9 && nearCost < 1e9) { rockCost = 0.0; rockX = nearX; rockY = nearY }
        if (rockCost == 1e9) {
            val under = run.platforms.lastOrNull { !it.ghost && !it.broken && it.y > p.y }
            if (under != null) { rockCost = 0.0; rockX = under.x; rockY = under.y }
        }
    }
    val rock = rockCost < 1e9
    // At a launcher puzzle: throw the trampolines up one after another along the row, each once the one
    // before has sunk a little, and the last only when the first will be low enough to reach from its
    // launcher by the time she gets there; then climb them, the first thrown first. Of the mats she can
    // still come down on (her arc clears the mat where it will have sunk to, and she can steer that far
    // in the time) she makes for the highest. While she waits she bounces on a launcher whose trampoline
    // is already up: the middle one, a hop from the first trampoline, once all three are.
    var liftX = 0.0
    var liftY = 0.0
    var lift = false
    var puzzle = false
    var cloud = -1
    for (l in run.lifts) if (run.topLevel >= l.level && run.topLevel < l.level + l.gap) cloud = l.level
    if (cloud >= 0) {
        puzzle = true
        val here = c.worlds[run.worldAt(cloud)]
        val g = c.gravity * here.gravity
        val feet = p.y + c.playerRadius
        val plane = -cloud * c.gap
        // what the boost would add to her reach, while she has it
        val extra = if (c.boost && run.rescue) (c.rescueVy * here.launch).let { it * it } / (2 * g) - 30 else 0.0
        // can she come down on something that is at height y now and sinking at `sink`, x away (with the boost, if she has it)?
        fun onto(y: Double, x: Double, sink: Double): Boolean {
            var at = y + sink * 1.2
            var t = 1.2
            repeat(2) {
                val disc = p.vy * p.vy - 2 * g * (feet - at)
                if (disc >= 0) t = (-p.vy + sqrt(disc)) / g
                at = y + sink * t
            }
            val below = feet - at
            if ((if (p.vy < 0) p.vy * p.vy / (2 * g) else 0.0) + extra - below < 14) return false
            return abs(x - p.x - p.vx * t * 0.7) <= 40 + 210 * t * t
        }
        fun sinking(l: Lift): Double = if (l.t >= c.liftRise) l.sink else 0.0
        val row = run.lifts.filter { it.level == cloud }
        var next = -1
        var best: Lift? = null
        for (k in 0..2) {
            val l = row[k]
            if (l.t < 0) { if (next < 0) next = k; continue }
            if (onto(plane - l.h, l.x, sinking(l)) && (best == null || l.h > best.h)) best = l
        }
        lift = true
        liftY = plane
        if (next >= 0 && run.support <= cloud) {
            val prev = if (next > 0) row[next - 1] else null
            // a bounce off a launcher: how high it carries her feet above the cloud, and how long it lasts
            val up = c.launchNormal * here.launch
            val reach = c.liftPadHeight + up * up / (2 * g) + extra - c.liftReady
            val first = row[0]
            val firstLow = next < 2 || first.t < 0 || first.h - first.sink * (2 * up / g * c.liftLead) <= reach
            // (and she only sets off for the next launcher while she can still get there)
            val ready = prev == null || (prev.t >= c.liftRise && prev.top - prev.h >= c.liftStagger && firstLow && onto(plane - c.liftPadHeight, row[next].padX, 0.0))
            liftX = if (ready) row[next].padX else prev!!.padX
        } else if (!target.ghost && onto(target.y, target.x, 0.0)) lift = false
        else if (best != null) { liftX = best.x; liftY = plane - best.h }
        else liftX = row[1].padX
    }
    // At a seesaw: land on the high end where a hop lasts half the rock's time in the air, so that two hops
    // bring her down as the rock comes down; while the rock is up, make for the place on the plank whose hop
    // fills exactly the time that will be left after her next landing. Once thrown, make for the trampoline above.
    for (s in run.seesaws) {
        if (run.topLevel < s.level || run.topLevel >= s.level + s.gap) continue
        puzzle = true
        lift = true
        val here = c.worlds[run.worldAt(s.level)]
        val g = c.gravity * here.gravity
        val air = 2 * c.launchNormal * here.launch / g
        val plane = -s.level * c.gap
        val feetH = plane - (p.y + c.playerRadius)
        // how far from the pivot a hop lasts `hop` seconds
        fun from(hop: Double): Double = c.seesawInner + (c.seesawHalf - c.seesawInner) * clamp((hop / air - c.seesawSoft) / (1 - c.seesawSoft), 0.0, 1.0)
        var d = from(s.flight / 2)
        if (s.rockFly && !s.rockRide) {
            val top = c.seesawPivot + c.seesawSwing * c.seesawRockAt
            val eta = (s.rockV + sqrt(max(0.0, s.rockV * s.rockV + 2 * g * (s.rockH - top)))) / g
            val low = c.seesawPivot - c.seesawSwing * run.seesawReach(s, p.x) / c.seesawHalf
            val land = (-p.vy + sqrt(p.vy * p.vy + 2 * g * max(0.0, feetH - low))) / g
            val need = eta - land
            if (need > c.seesawSoft * air && need < air) d = from(need)
        }
        liftX = s.x - s.rockSide * d
        liftY = plane
        if (run.time - s.thrownAt < 4 * air && feetH > 2 * c.gap) lift = false
    }
    val tx = balloon?.x ?: hoop?.x ?: sling?.x ?: (if (rock) rockX else if (lift) liftX else target.x)
    val ty = balloon?.y ?: hoop?.y ?: sling?.y ?: (if (rock) rockY else if (lift) liftY else target.y)
    val dx = tx - p.x
    var steer = clamp(dx / 60, -1.0, 1.0)
    if (abs(dx) < 12) steer = 0.0
    // a rock's mat is narrow and she arrives fast: ease off early, so she does not sail over it
    if ((rock || puzzle) && balloon == null && hoop == null && sling == null) steer = clamp((dx - p.vx * 0.3) / 60, -1.0, 1.0)
    val falling = p.vy > 0
    val rescue = falling && run.rescue && p.y > ty + 30 && stepIndex % 7 == 0
    val dash = run.dash > 0 && abs(dx) > 220 && stepIndex % 11 == 0
    return StepInput(steer, null, rescue, dash)
}

/** The test pilot in a gale: it makes for the highest whole sail she can get to, or the cloud on top. */
private fun galeInput(run: Run, g: Gale): StepInput {
    val p = run.player
    val c = run.cfg
    val gravity = c.gravity * g.spec.gravity
    val feet = p.y + c.playerRadius
    val apex = feet - (if (p.vy < 0) p.vy * p.vy / (2 * gravity) else 0.0)
    for (row in min(g.rows + 1, ((g.foot - apex) / g.rowGap).toInt()) downTo 0) {
        val q = p.vy * p.vy + 2 * gravity * (g.foot - row * g.rowGap - feet)
        val t = if (q < 0) -1.0 else (-p.vy + sqrt(q)) / gravity
        if (t < 0.03) continue
        val at = when {
            row > g.rows -> p.x
            row == 0 -> run.platforms.firstOrNull { it.i == g.first - 1 }?.x ?: p.x
            else -> g.sails[row - 1].filter { it.tornAt < 0 }.map { it.x + it.v * t }
                .filter { it in 25.0..c.worldWidth - 25.0 && abs(it - p.x - p.vx * t * 0.8) < 0.36 * c.steerAccel * t * t + g.level.half * 0.3 }
                .minByOrNull { abs(it - p.x - p.vx * t * 0.8) }
        } ?: continue
        return StepInput(
            steer = (((at - p.x) / max(0.08, t) - p.vx) / 50.0).coerceIn(-1.0, 1.0),
            rescue = run.rescue && p.vy > 60 && row * g.rowGap < g.foot + run.topLevel * c.gap - g.rowGap,
        )
    }
    return StepInput(rescue = run.rescue && p.vy > 60)
}
