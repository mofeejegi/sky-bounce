package app.skybounce.core

import kotlin.math.max

/**
 * What the player can set in the mini-games, which always have the boost. The Chase and Meteor shower have levels
 * from 1 to [COUNT], Hailstorm all of [HAIL_LEVELS] and the Gale all of [GALE_LEVELS]: in each one thing grows harder in even steps, and its scale runs through what the game itself uses in a run, from
 * the first she meets there to the hardest. Springs has heights. Seesaw has nothing to set.
 */
object MiniLevels {
    const val COUNT = 10

    /** The Chase: how many times as fast as a plain bounce the Keeper climbs. A run goes from level 3 to level 6. */
    fun pace(level: Int): Double = 1.0 + 0.05 * level
    /** Meteor shower: how many times as fast as in a run's first shower the rocks fall. A run goes from level 1 to level 9. */
    fun fall(level: Int): Double = 1.0 + MeteorRules().meteorTierSpeed * (level - 1)

    /**
     * Springs: how many levels up the first trampoline above the cloud can be. Every one of these can be climbed in
     * every world; one more cannot be on some. A run has it 7 up, and 8 from 6,000 m.
     */
    val HEIGHTS: IntRange = 5..9

    /** Springs, with the first trampoline above the cloud [gap] levels up. */
    fun springs(cfg: Config, gap: Int): Config = cfg.copy(
        lift = cfg.lift.run {
            // (the thrown trampolines go up to just under it, whatever the height)
            val top = gap - (liftGap - liftHeight)
            copy(liftGap = gap, liftHeight = top, liftGapEarly = gap, liftHeightEarly = top)
        },
    )

    fun chase(cfg: Config, level: Int): Config =
        cfg.copy(chase = cfg.chase.copy(chasePace = pace(level), chasePaceStep = 0.0, chasePaceMax = pace(level)))

    /** (the rocks grow narrower and fewer as well, as they do from zone to zone in a run) */
    fun meteors(cfg: Config, level: Int): Config = cfg.copy(
        meteors = cfg.meteors.run {
            copy(
                meteorSpeed = meteorSpeed * fall(level), meteorSpeedSpread = meteorSpeedSpread * fall(level),
                meteorWidth = max(meteorWidthMin, meteorWidth - (level - 1) * meteorWidthShrink),
                meteorEvery = if (level > meteorThinFrom) meteorEveryThin else meteorEvery,
            )
        },
    )

    /** Every storm at [level] of [HAIL_LEVELS]. */
    fun hail(cfg: Config, level: Int): Config = cfg.copy(hail = cfg.hail.copy(hailSteps = listOf(level)))

    /** Every gale at [level] of [GALE_LEVELS]. */
    fun gale(cfg: Config, level: Int): Config = cfg.copy(gale = cfg.gale.copy(galeSteps = listOf(level)))
}
