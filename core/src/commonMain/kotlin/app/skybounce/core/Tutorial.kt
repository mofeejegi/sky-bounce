package app.skybounce.core

/**
 * The steps of the first-time tutorial, in order. Each is learned by doing it in a practice sky:
 * [Steer] by landing on new trampolines, [Perfect] by landing on the middle of one, [Boost] and
 * [Dash] by using them. [Fall] explains how a run ends and waits for the player to say they are ready.
 */
enum class TutorialStep { Steer, Perfect, Boost, Dash, Fall, Done }

/**
 * The first-time tutorial: follows a practice run's events and decides which step is showing.
 * Pure rules, so it is tested here; the presentation layer draws the coach card and keeps her safe.
 */
class Tutorial {
    var step = TutorialStep.Steer
        private set
    /** Progress toward [goal] in the current step. */
    var progress = 0
        private set
    /** Landings made during the current step, whatever their kind. */
    var landings = 0
        private set
    /** Seconds spent in the current step. */
    var stepTime = 0.0
        private set

    val goal: Int
        get() = when (step) {
            TutorialStep.Steer -> STEER_LANDINGS
            TutorialStep.Done -> 0
            else -> 1
        }

    val done: Boolean get() = step == TutorialStep.Done

    /** Steps with something to do, for "2 of 5". */
    val number: Int get() = step.ordinal + 1

    fun update(dt: Double) { if (!done) stepTime += dt }

    /** Follows one frame's events. Returns true when the step changed. */
    fun onEvents(events: List<GameEvent>): Boolean {
        val before = step
        for (e in events) when (e) {
            is GameEvent.Landed -> {
                landings++
                when (step) {
                    TutorialStep.Steer -> if (e.newHigh) { progress++; if (progress >= goal) next() }
                    // a perfect landing is the goal, but nobody is kept here for ever: after enough
                    // landings the step passes anyway
                    TutorialStep.Perfect -> if (e.perfect) { progress = 1; next() } else if (landings >= PERFECT_PATIENCE) next()
                    else -> {}
                }
            }
            is GameEvent.Rescue -> if (step == TutorialStep.Boost) { progress = 1; next() }
            is GameEvent.Dash -> if (step == TutorialStep.Dash) { progress = 1; next() }
            else -> {}
        }
        return step != before
    }

    /** Moves on: the player skipped the step, or (on [TutorialStep.Fall]) said they are ready. */
    fun next() {
        if (done) return
        step = TutorialStep.entries[step.ordinal + 1]
        progress = 0; landings = 0; stepTime = 0.0
    }

    companion object {
        const val STEER_LANDINGS = 3
        const val PERFECT_PATIENCE = 12
        const val STEPS = 5

        /**
         * The practice sky: wide, level trampolines close above one another, with no wind, moving
         * mats, pickups, set pieces, gates, keepsakes or record to beat. Falling never ends it (the
         * presentation layer carries her back up long before the far-off recovery line).
         */
        fun config(base: Config = Config()): Config = base.copy(
            seed = 20251L,
            startWorld = 0, startLevel = 0,
            setPieces = false,
            firstBedWidth = 250.0, bedWidth = 215.0, bedWidthShrink = 0.0,
            xSpread = 210.0, xSpreadGrowth = 0.0, xMin = 170.0, xMax = 590.0,
            angleRange = 0.0, angleRangeGrowth = 0.0,
            powerFrom = NEVER, rotateFrom = NEVER, driftFrom = NEVER, pickupFrom = NEVER, windFromLevel = NEVER,
            balloonFirst = -1,
            zoneLengthMeters = 1.0e9,
            fallLevels = 400,
            bestToBeat = 0,
            keepsakesOwned = -1,
            tempo = PACE,
        )

        private const val NEVER = 1_000_000
    }
}
