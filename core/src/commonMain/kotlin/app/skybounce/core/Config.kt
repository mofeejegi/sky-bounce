package app.skybounce.core

/** How many times as fast as the web prototype the whole game runs: the same at every height, in every mode and on every world ([Config.tempo]). */
const val PACE = 1.2

/**
 * Every gameplay tunable. Defaults reproduce the v0.2 prototype (see reference/v0.2) plus the
 * v0.3 fixed timestep. Mirrors web-prototype/src/config.js — keep the two in sync.
 *
 * World units: X rightward, Y downward, 10 units = 1 displayed metre, seconds, radians.
 */
data class Config(
    // World
    val worldWidth: Double = 760.0,
    val gravity: Double = 760.0,
    val gap: Double = 115.0,
    val unitsPerMeter: Double = 10.0,

    // Player body and air control
    val playerRadius: Double = 13.0,
    val wallMargin: Double = 14.0,
    val wallRestitution: Double = 0.45,
    val steerAccel: Double = 570.0,
    val airDrag: Double = 0.65,
    val fastDragThreshold: Double = 360.0,
    val fastDrag: Double = 2.0,
    val maxAirSpeed: Double = 650.0,
    val pointerGain: Double = 4.0,
    val pointerMaxSpeed: Double = 340.0,
    val spawnX: Double = 380.0,
    val spawnY: Double = -40.0,
    val spawnVy: Double = -560.0,

    // Bounce (arcade launch model)
    val launchNormal: Double = 565.0,
    val launchPower: Double = 670.0,
    val launchCharged: Double = 790.0,
    val tangentRetention: Double = 0.58,
    val launchMaxVx: Double = 390.0,
    val launchMinUpSpeed: Double = 420.0,
    val perfectFraction: Double = 0.22,
    val comboLift: Double = 13.0,
    val comboCap: Int = 5,
    val edgeTolerance: Double = 5.0,
    val contactSlop: Double = 1.0,

    // Powers
    /** False is the hard "no boost" mode: the rescue boost cannot be used at all in this run. */
    val boost: Boolean = true,
    val rescueVy: Double = -490.0,
    val dashSpeed: Double = 650.0,
    val dashVy: Double = -250.0,
    val springChargesPerPickup: Int = 3,
    val springChargeCap: Int = 6,
    val slowFactor: Double = 0.55,
    val slowDuration: Double = 8.0,
    val balloonVy: Double = -950.0,
    val balloonGrace: Double = 2.0,
    val balloonMargin: Double = 100.0,
    val balloonTargetDrop: Int = 3,
    val balloonNudgeGain: Double = 1.5,
    val balloonNudgeMax: Double = 230.0,
    val pickupRadius: Double = 35.0,
    val pickupLift: Double = 55.0,
    /**
     * What the pickup slots cycle through; null leaves a slot empty. v0.2 cycled Spring, Dash, Bubble,
     * Balloon. Slow sky (Bubble) was removed by design, and the safety balloon is no longer part of the
     * cycle (its slot is left empty): it has its own, much rarer schedule below.
     */
    val pickupCycle: List<PickupKind?> = listOf(PickupKind.Spring, PickupKind.Dash, null),
    /**
     * Safety balloons are rare and rarer the higher she climbs: the n-th of a run (from 0) hangs over
     * trampoline level balloonFirst + n * balloonGap + n(n-1)/2 * balloonGapGrowth, moved up past any
     * set piece. With the defaults: levels 40, 130, 260, 430, 640, 890 ... (460 m, 1,495 m, 2,990 m,
     * 4,945 m, 7,360 m, 10,235 m). A negative balloonFirst turns the schedule off (v0.2).
     */
    val balloonFirst: Int = 40,
    val balloonGap: Int = 90,
    val balloonGapGrowth: Int = 40,
    /** How many safety balloons she can carry; one more converts to a boost refill and a charged bounce (v0.2 carried one). */
    val balloonCap: Int = 3,

    // Recovery
    val fallLevels: Int = 5,

    // Environment
    val windFromLevel: Int = 20,
    val windAmp: Double = 38.0,
    val windRate: Double = 0.65,
    val driftAmp: Double = 52.0,
    val driftRate: Double = 0.8,
    val rotateAmp: Double = 0.38,
    val rotateRate: Double = 0.8,

    // Generation (RNG draw order is part of the contract)
    val seed: Long = 61723L,
    val initialBeds: Int = 28,
    val bedsAhead: Int = 23,
    val bedsBehind: Int = 6,
    val difficultyLevels: Double = 70.0,
    val firstBedWidth: Double = 230.0,
    val bedWidth: Double = 175.0,
    val bedWidthShrink: Double = 65.0,
    val xSpread: Double = 310.0,
    val xSpreadGrowth: Double = 100.0,
    val xMin: Double = 100.0,
    val xMax: Double = 660.0,
    val angleRange: Double = 0.55,
    val angleRangeGrowth: Double = 0.35,
    val phaseRange: Double = 6.28,
    val powerFrom: Int = 4,
    val powerEvery: Int = 7,
    val rotateFrom: Int = 20,
    val rotateEvery: Int = 4,
    val driftFrom: Int = 12,
    val driftEvery: Int = 3,
    val pickupFrom: Int = 2,
    val pickupEvery: Int = 3,

    // Tiers: the sky gets harder with every zone gate passed in a run. A level's tier is the number
    // of gates below it (0 for the first zone, so the first 2,000 m are exactly as before). v0.2 had
    // none of this: [tiers] = false switches every line of it off.
    val tiers: Boolean = true,
    /** Mats lose this much width per tier, down to [bedWidthMin]; and sit this much further apart sideways, for [tierSpreadCap] tiers. */
    val tierWidthShrink: Double = 3.0,
    val bedWidthMin: Double = 92.0,
    val tierSpread: Double = 5.0,
    val tierSpreadCap: Int = 5,
    /** Moving mats drift and tilt this share further per tier, for [tierMoveCap] tiers; from [tierDriftFrom] every [tierDriftEvery]-th mat drifts. */
    val tierMove: Double = 0.1,
    val tierMoveCap: Int = 4,
    val tierDriftFrom: Int = 6,
    val tierDriftEvery: Int = 2,
    /** The breeze gains this much per tier, for [tierWindCap] tiers; above [tierGustFrom] - 1 it gusts, by [tierGust] more each tier. */
    val tierWind: Double = 8.0,
    val tierWindCap: Int = 6,
    val tierGustFrom: Int = 3,
    val tierGust: Double = 8.0,
    /** Pickup slots are one level further apart from each of these tiers on. */
    val tierPickupWider: List<Int> = listOf(2, 4),
    /** Gates pay this much more for each one before them, for [gateStarsGrowthCap] gates. */
    val gateStarsGrowth: Int = 25,
    val gateStarsGrowthCap: Int = 8,
    /**
     * New kinds of trampoline, each from its own tier on. They only ever replace a plain one. A hash
     * of the level picks which: below [bumperShare] a bumper, then [blinkShare] a blinking mat, then
     * [crumbleShare] a crumbling one (odd levels only, so two never sit one above the other).
     */
    val crumbleFrom: Int = 1,
    val blinkFrom: Int = 2,
    val bumperFrom: Int = 3,
    val bumperShare: Double = 0.16,
    val blinkShare: Double = 0.22,
    val crumbleShare: Double = 0.42,
    /** A blinking mat is there for [blinkOn] seconds of every [blinkPeriod]. */
    val blinkPeriod: Double = 2.6,
    val blinkOn: Double = 1.7,
    /** A bumper is this share of a plain mat's width; landing within [bumperPerfect] of its width from the middle is perfect and launches at [launchBumper]. */
    val bumperWidth: Double = 0.55,
    val bumperPerfect: Double = 0.3,
    val launchBumper: Double = 740.0,
    /**
     * From tier [gapFrom] a level is sometimes missing altogether: this share of even levels, never
     * next to a set piece or a crumbling mat, nor a level that carries a keepsake, a safety balloon
     * or a zone's first trampoline. A plain bounce does not reach two levels; a golden mat, a chain
     * of three perfect landings or the boost does.
     */
    val gapFrom: Int = 4,
    val gapShare: Double = 0.16,
    /**
     * Trampolines a course has set out itself: what stands at a level (counted from the foot of its zone),
     * whatever its tier. For the Dash, which is over long before the tiers bring any of the new kinds.
     */
    val bedsAt: Map<Int, BedType> = emptyMap(),

    // Zones: a new one every [zoneLengthMeters] of best-landing altitude. Zone names come from [worlds]:
    // a run climbs through its starting world's zones, then arrives at the next world, and so on round.
    // (v0.2 changed zone at landings 8, 12 and 20, i.e. 92 m, 138 m and 230 m, and had one world.)
    val zoneLengthMeters: Double = 2000.0,
    val worlds: List<WorldSpec> = Worlds.all,
    /** Index into [worlds] of the world the run starts in. */
    val startWorld: Int = 0,
    /** Head start: the run begins on this trampoline level (0 = the ground floor). */
    val startLevel: Int = 0,
    /** Ice worlds: how quickly a sliding mat slows (1/s) and its top speed. */
    val slideFriction: Double = 1.8,
    val slideMax: Double = 260.0,

    // Stars (the currency) and keepsakes. Stars hang only inside set pieces; the rest of the sky is
    // clear. Their layout comes from a hash of the seed and level, never the layout RNG, so they
    // cannot change where trampolines are.
    val starRadius: Double = 32.0,
    val keepsakeRadius: Double = 36.0,
    val bigStar: Int = 5,
    val gateStars: Int = 100,
    val worldStars: Int = 300,
    val bestStars: Int = 15,
    /** Personal best in metres for this kind of run; passing it pays [bestStars] once. 0 = none. */
    val bestToBeat: Int = 0,
    /** Bit per zone id: keepsakes already in the journal do not appear again. */
    val keepsakesOwned: Int = 0,
    /** How many air dashes can be banked (v0.2 held one; an upgrade adds more). */
    val dashCap: Int = 3,

    // Set pieces: stretches where the trampolines stop and something else carries the climb.
    // Every zone has the same [pieces], each starting a number of levels into the zone. The last
    // level of each is a cloud cushion: a soft floor across the whole sky that she rises through
    // from below and cannot fall past.
    val setPieces: Boolean = true,
    // The third and fourth change kind from one zone to the next: a slingshot run and a meteor shower
    // in the first zone of a run and every second one after it, hoops and a second balloon field between.
    val pieces: List<PieceSpec> = listOf(
        PieceSpec(15, 15, SetPiece.Thermal),
        PieceSpec(48, 28, SetPiece.Balloons),
        PieceSpec(96, 18, SetPiece.Slings, SetPiece.Hoops),
        // (the meteor shower is longer than the balloon field that takes its place, so it starts lower)
        PieceSpec(126, 42, SetPiece.Meteors, SetPiece.Balloons, oddOffset = 135, oddLevels = 28),
    ),
    /** Thermal: the upward speed the air settles her at, and how quickly (1/s). */
    val thermalVy: Double = -270.0,
    val thermalGain: Double = 4.0,
    /** Thermal: gap between the stars of its river; every [thermalBigEvery]-th one is a big star. */
    val thermalStarGap: Double = 40.0,
    val thermalBigEvery: Int = 5,
    /**
     * Balloon fields: the envelope she bounces off, the launch it gives, and the share with a big star
     * above. Every balloon pops when she bounces on it. A field has a row at every level: alternately
     * three balloons and two in the first tiers, two and two from tier [balloonThinFrom], two and
     * one from tier [balloonSparseFrom].
     */
    val balloonRadius: Double = 44.0,
    val balloonBounce: Double = 540.0,
    val balloonThinFrom: Int = 3,
    val balloonSparseFrom: Int = 6,
    val balloonBigShare: Double = 0.2,
    /** How far above the envelope its star floats: close enough that a bounce off the top takes it. */
    val balloonStarLift: Double = 26.0,
    /**
     * Hoop runs: flying through a hoop (crossing its level within [hoopRadius] of its centre) flings her upward at
     * [hoopLaunch] and sideways toward the next hoop, as if the next were [hoopLead] seconds away, at
     * no more than [hoopMaxVx]. A hoop works again [hoopRearm] seconds later, so it also catches a fall.
     * Hoops are [hoopGap] apart; every [hoopBigEvery]-th holds a big star.
     */
    val hoopRadius: Double = 66.0,
    val hoopLaunch: Double = 600.0,
    val hoopLead: Double = 0.42,
    val hoopMaxVx: Double = 330.0,
    val hoopRearm: Double = 0.5,
    val hoopGap: Double = 172.5,
    val hoopBigEvery: Int = 4,
    /** The rules of the slingshot runs and the meteor showers (kept in classes of their own: a JVM constructor has room for only so many settings). */
    val slings: SlingRules = SlingRules(),
    val meteors: MeteorRules = MeteorRules(),
    /** The rules of the chase: the fiend who comes after her now and then. */
    val chase: ChaseRules = ChaseRules(),
    /** The rules of the launcher puzzle on some set pieces' clouds. */
    val lift: LiftRules = LiftRules(),
    val seesaw: SeesawRules = SeesawRules(),
    /** The rules of the hailstorms. */
    val hail: HailRules = HailRules(),
    /** The rules of the gales. */
    val gale: GaleRules = GaleRules(),

    // Timing
    /**
     * How many times as fast the whole sky runs: every bounce is as high and carries as far as ever, and
     * only takes that much less time. 1 is the web prototype's pace; the game plays at [PACE] throughout. [Run.time] is the sky's time, [Run.clock] the time on a watch.
     */
    val tempo: Double = 1.0,
    val fixedStep: Double = 1.0 / 120.0,
    val maxFrameTime: Double = 0.25,
) {
    val slingRuns: Boolean get() = slings.slingRuns
    val slingCatch: Double get() = slings.slingCatch
    val slingOrbit: Double get() = slings.slingOrbit
    val slingSpin: Double get() = slings.slingSpin
    val slingSpinWound: Double get() = slings.slingSpinWound
    val slingWindTime: Double get() = slings.slingWindTime
    val slingFling: Double get() = slings.slingFling
    val slingFlingWound: Double get() = slings.slingFlingWound
    val slingGrip: Double get() = slings.slingGrip
    val slingRearm: Double get() = slings.slingRearm
    val slingGap: Double get() = slings.slingGap
    val slingGapTier: Double get() = slings.slingGapTier
    val slingGapMax: Double get() = slings.slingGapMax
    val slingTierSpin: Double get() = slings.slingTierSpin
    val slingTierCap: Int get() = slings.slingTierCap
    val slingBigEvery: Int get() = slings.slingBigEvery
    val meteorWidth: Double get() = meteors.meteorWidth
    val meteorWidthShrink: Double get() = meteors.meteorWidthShrink
    val meteorWidthMin: Double get() = meteors.meteorWidthMin
    val meteorSpeed: Double get() = meteors.meteorSpeed
    val meteorSpeedSpread: Double get() = meteors.meteorSpeedSpread
    val meteorTierSpeed: Double get() = meteors.meteorTierSpeed
    val meteorTierCap: Int get() = meteors.meteorTierCap
    val meteorWind: Double get() = meteors.meteorWind
    val meteorSlope: Double get() = meteors.meteorSlope
    val meteorEvery: Double get() = meteors.meteorEvery
    val meteorEveryThin: Double get() = meteors.meteorEveryThin
    val meteorEdge: Double get() = meteors.meteorEdge
    val meteorSink: Double get() = meteors.meteorSink
    val meteorThinFrom: Int get() = meteors.meteorThinFrom
    val meteorBounce: Double get() = meteors.meteorBounce
    val meteorFade: Double get() = meteors.meteorFade
    val chases: Boolean get() = chase.chases
    val chaseEvery: Int get() = chase.chaseEvery
    val chaseFirst: Int get() = chase.chaseFirst
    val chasePiece: Int get() = chase.chasePiece
    val chaseRunUp: Int get() = chase.chaseRunUp
    val chaseFields: List<Int> get() = chase.chaseFields
    val chaseFlies: Boolean get() = chase.chaseFlies
    val chaseLead: Int get() = chase.chaseLead
    val chasePace: Double get() = chase.chasePace
    val chasePaceStep: Double get() = chase.chasePaceStep
    val chasePaceMax: Double get() = chase.chasePaceMax
    val chaseRise: Int get() = chase.chaseRise
    val chaseDrop: Int get() = chase.chaseDrop
    val chaseFar: Int get() = chase.chaseFar
    val chaseThrow: Int get() = chase.chaseThrow
    val chaseBalloonSaves: Boolean get() = chase.chaseBalloonSaves
    val chaseArm: Int get() = chase.chaseArm
    val chaseTouch: Double get() = chase.chaseTouch
    val chaseStand: Double get() = chase.chaseStand
    val chaseAir: Double get() = chase.chaseAir
    val chaseClear: Double get() = chase.chaseClear
    val chaseLeap: Double get() = chase.chaseLeap
    val chaseThrowVy: Double get() = chase.chaseThrowVy
    val chaseStars: Int get() = chase.chaseStars
    val lifts: Boolean get() = lift.lifts
    val liftPieces: List<Int> get() = lift.liftPieces
    /**
     * How many levels up the first trampoline above the puzzle is, and how many levels its trampolines rise,
     * for a puzzle whose cloud is [meters] up: a level less below [LiftRules.liftEarlyMeters], and six at
     * every height in the no-boost mode. It goes by the height of the cloud, not by how many puzzles came before.
     */
    fun liftGapFor(meters: Double): Int = if (!boost) lift.liftGapNoBoost else if (meters < lift.liftEarlyMeters) lift.liftGapEarly else lift.liftGap
    fun liftHeightFor(meters: Double): Double = if (!boost) lift.liftHeightNoBoost else if (meters < lift.liftEarlyMeters) lift.liftHeightEarly else lift.liftHeight
    /** (the most [liftGapFor] can be) */
    val liftGapMax: Int get() = maxOf(lift.liftGap, lift.liftGapEarly, lift.liftGapNoBoost)
    val liftWidth: Double get() = lift.liftWidth
    val liftRest: Double get() = lift.liftRest
    val liftRise: Double get() = lift.liftRise
    val liftSink: Double get() = if (boost) lift.liftSink else lift.liftSinkNoBoost
    val liftPadWidth: Double get() = lift.liftPadWidth
    val liftPadHeight: Double get() = lift.liftPadHeight
    val liftPadAside: Double get() = lift.liftPadAside
    val liftPitch: Double get() = lift.liftPitch
    val liftStagger: Double get() = lift.liftStagger
    val liftReady: Double get() = lift.liftReady
    val liftLead: Double get() = lift.liftLead
    val seesaws: Boolean get() = seesaw.seesaws
    val seesawEvery: Int get() = seesaw.seesawEvery
    val seesawTurn: Int get() = seesaw.seesawTurn
    val seesawPieces: List<Int> get() = seesaw.seesawPieces
    val seesawHalf: Double get() = seesaw.seesawHalf
    val seesawPivot: Double get() = seesaw.seesawPivot
    val seesawSwing: Double get() = seesaw.seesawSwing
    val seesawInner: Double get() = seesaw.seesawInner
    val seesawRockAt: Double get() = seesaw.seesawRockAt
    val seesawRock: Double get() = seesaw.seesawRock
    val seesawTall: Double get() = seesaw.seesawTall
    val seesawSoft: Double get() = seesaw.seesawSoft
    val seesawFlightMin: Double get() = seesaw.seesawFlightMin
    val seesawFlightMax: Double get() = seesaw.seesawFlightMax
    val seesawOver: Double get() = seesaw.seesawOver
    val seesawClean: Double get() = seesaw.seesawClean
    val seesawWeak: Double get() = seesaw.seesawWeak
    val seesawSettle: Double get() = seesaw.seesawSettle
}

/**
 * The seesaw puzzle ("the double bounce"): it takes turns with the launcher puzzle on the cloud that
 * carries a puzzle (see [LiftRules]), with the same empty levels above. A plank [seesawHalf] long each
 * side of a pivot [seesawPivot] above the cloud; its ends swing [seesawSwing] up and down. A rock rests
 * on one end, which is down; the other end is hers.
 *
 * Coming down on a raised end does not bounce her: the end gives way and she rides it down, and springs
 * off when it reaches the bottom. If the rock was resting on the other end, that is the moment it is
 * thrown up. It stays in the air for a fixed time that differs from one seesaw to the next, between
 * [seesawFlightMin] and [seesawFlightMax] of her plain bounce's time in the air, and comes down on its
 * end, which is now the high one. It rides that end down as she rode hers, and her end swings up. If the
 * rising plank meets her feet on the way, she is thrown: with everything it has while the swing has
 * gone no more than [seesawClean] of the way (her landing and the rock's together: the double bounce),
 * high enough to pass the trampoline above by [seesawOver] levels, and with less the further the swing
 * has gone, down to [seesawWeak] of that height at the top. If she is in the air above it, her end comes
 * up empty and her next landing rides it down and throws the rock again.
 *
 * The plank is a springboard: a hop from it is a plain bounce at the tip and only [seesawSoft] of one
 * [seesawInner] from the pivot, so she can make a hop longer or shorter to meet the rock. Riding the
 * rock's end down while the rock is in the air sets the seesaw back, and the rock coming down on her
 * ends the run, safety balloon or not.
 */
data class SeesawRules(
    val seesaws: Boolean = true,
    /** Of every [seesawEvery] zones of a run, the one (counting from 0) whose puzzle is the seesaw; the launcher puzzle has the others. */
    val seesawEvery: Int = 2,
    val seesawTurn: Int = 1,
    /** The Dash's: which of the [LiftRules.liftPieces] have the seesaw on their cloud. While there are any, they take the place of [seesawEvery]. */
    val seesawPieces: List<Int> = emptyList(),
    val seesawHalf: Double = 150.0,
    val seesawPivot: Double = 62.0,
    val seesawSwing: Double = 52.0,
    val seesawInner: Double = 25.0,
    /** Where on its half of the plank the rock sits (a share of the half), how big it is (its radius), and how tall she is under it. */
    val seesawRockAt: Double = 0.85,
    val seesawRock: Double = 17.0,
    val seesawTall: Double = 56.0,
    val seesawSoft: Double = 0.584,
    val seesawFlightMin: Double = 1.45,
    val seesawFlightMax: Double = 1.75,
    val seesawOver: Double = 1.45,
    val seesawClean: Double = 0.3,
    val seesawWeak: Double = 0.25,
    /** How fast the plank settles (in tilts a second, from one end down to the other is 2) when nobody rides it. */
    val seesawSettle: Double = 22.0,
)

/**
 * The launcher puzzle: a short timing section on the cloud that ends some set pieces. Above that cloud
 * the next levels are empty, further than any bounce or boost carries her, with the first trampoline
 * above on level [liftGap] (on [liftGapEarly] where the cloud is below [liftEarlyMeters]), and on
 * the cloud stand three plain trampolines in a row, each with a spring launcher close beside it (launcher,
 * trampoline, launcher, trampoline ...). Coming down on a launcher (a plain bounce, like the cloud's)
 * throws its trampoline up, in [liftRise] seconds, to the same height as the others: [liftHeight] levels
 * above the cloud ([liftHeightEarly] below that height). From there it sinks back at [liftSink] units a second (slower where bounces are long
 * and floaty) and can be thrown again once it has settled. They can be thrown in any order; the timing is
 * the player's. Thrown a few seconds apart they hang at different heights, the first thrown lowest, and
 * make the steps she climbs to the first trampoline above. Falling off one she lands back on the cloud;
 * the recovery line does not follow her up them past the level under it. No trampoline is moved to make
 * room for the puzzle.
 */
data class LiftRules(
    val lifts: Boolean = true,
    /** Which of [Config.pieces] carry the puzzle on their cloud: the hoop run, so it comes once a zone. (A second kind of puzzle would take turns with this one there.) */
    val liftPieces: List<Int> = listOf(2),
    val liftGap: Int = 8,
    val liftHeight: Double = 7.6,
    /** A puzzle whose cloud is below this height is a level shorter. By height, not by count: with other kinds of puzzle taking turns, this one may come only once before it. */
    val liftEarlyMeters: Double = 6000.0,
    val liftGapEarly: Int = 7,
    val liftHeightEarly: Double = 6.6,
    /** In the no-boost mode it is six levels at every height: three plain bounces without the boost do not reliably make seven. */
    val liftGapNoBoost: Int = 6,
    val liftHeightNoBoost: Double = 5.6,
    /** How wide a rising trampoline is, and how far above the cloud its mat rests. */
    val liftWidth: Double = 120.0,
    val liftRest: Double = 30.0,
    val liftRise: Double = 0.7,
    val liftSink: Double = 60.0,
    /** (they sink slower in the no-boost mode, where each has to come lower before she can reach it) */
    val liftSinkNoBoost: Double = 39.0,
    /** The launcher: how wide its plate is, how far above the cloud, and how far its middle is from its trampoline's. */
    val liftPadWidth: Double = 64.0,
    val liftPadHeight: Double = 46.0,
    val liftPadAside: Double = 104.0,
    /** From one launcher to the next along the row. */
    val liftPitch: Double = 216.0,
    /** The test pilot's timing: it throws the next once the one before has sunk this far, and the last only when the first will be [liftReady] inside a launcher bounce's reach. */
    val liftStagger: Double = 120.0,
    val liftReady: Double = 25.0,
    /** (how many launcher bounces ahead the pilot reckons that reach) */
    val liftLead: Double = 2.7,
)

/**
 * The rules of a slingshot run. Flying within [slingCatch] of a body she is caught and swings round it at
 * [slingOrbit], [slingSpin] radians a second. Holding winds her up over [slingWindTime] seconds: the
 * swing quickens to [slingSpinWound] and the fling grows from [slingFling] to [slingFlingWound].
 * Letting go flings her along the swing. After [slingGrip] seconds her grip gives out and she
 * flies off as she is. A body catches again [slingRearm] seconds after she leaves it. The bodies are
 * [slingGap] levels apart, [slingGapTier] more with each tier up to [slingGapMax]; the swing is
 * [slingTierSpin] quicker with each tier, up to [slingTierCap] tiers.
 */
data class SlingRules(
    /** Switched off for now: where a slingshot run would be there is a hoop run. The rules are kept. */
    val slingRuns: Boolean = false,
    val slingCatch: Double = 92.0,
    val slingOrbit: Double = 70.0,
    val slingSpin: Double = 2.4,
    val slingSpinWound: Double = 4.4,
    val slingWindTime: Double = 0.75,
    val slingFling: Double = 610.0,
    val slingFlingWound: Double = 830.0,
    val slingGrip: Double = 7.0,
    val slingRearm: Double = 0.6,
    val slingGap: Double = 2.0,
    val slingGapTier: Double = 0.12,
    val slingGapMax: Double = 2.8,
    val slingTierSpin: Double = 0.07,
    val slingTierCap: Int = 6,
    val slingBigEvery: Int = 3,
)

/**
 * The rules of a meteor shower: rocks scattered through it, one to every [meteorEvery] of its height
 * ([meteorEveryThin] from tier [meteorThinFrom]), each with a trampoline [meteorWidth] wide on top
 * (narrower by [meteorWidthShrink] a tier, never under [meteorWidthMin]). They all fall at
 * [meteorSpeed] plus up to [meteorSpeedSpread] (one speed for the whole shower), quicker by
 * [meteorTierSpeed] with each tier up to [meteorTierCap] and slower on a light world, on a slant of
 * [meteorSlope] sideways for each unit down, and rebound off the side walls, turning back
 * [meteorEdge] inside them. The wind she feels pushes them about as well: [meteorWind] units sideways
 * for a unit of wind, breeze and gusts alike. A rock gives a bounce of [meteorBounce]. At the foot of the shower is a
 * cloud cushion: a rock stops being solid [meteorFade] above it and goes on falling [meteorSink]
 * below it, out of sight in its cloud. The recovery line follows her up the rocks as it does
 * everywhere, so a long fall in the shower ends the run.
 */
data class MeteorRules(
    val meteorWidth: Double = 112.0,
    val meteorWidthShrink: Double = 2.0,
    val meteorWidthMin: Double = 100.0,
    val meteorSpeed: Double = 44.0,
    val meteorSpeedSpread: Double = 16.0,
    val meteorTierSpeed: Double = 0.16,
    val meteorTierCap: Int = 8,
    val meteorWind: Double = 0.6,
    val meteorSlope: Double = 0.839,
    val meteorEvery: Double = 140.0,
    val meteorEveryThin: Double = 155.0,
    val meteorThinFrom: Int = 4,
    val meteorBounce: Double = 720.0,
    val meteorFade: Double = 40.0,
    val meteorEdge: Double = 80.0,
    val meteorSink: Double = 70.0,
)

/**
 * The rules of the chase. In zone [chaseFirst] of a run (counting from 0: the third zone, so never
 * below 4,000 m) and every [chaseEvery]-th zone after it, a fiend comes after her. It starts when she
 * lands [chaseRunUp] levels below the set piece numbered [chasePiece] in [Config.pieces] (the first
 * balloon field) and ends when she reaches the cloud at that piece's top, which pays [chaseStars].
 *
 * He is a second bouncer, and one who never wastes a bounce. He comes up on his jetpack, from
 * [chaseRise] levels further down, to [chaseLead] levels below her best landing: that head start is
 * all she gets. From there he bounds from perch to perch after her: the trampoline or cloud of each
 * level, or the top of a balloon (which bursts under him). A bound is the arc of a plain bounce of
 * hers, as high and the same shape, but run [chasePace] times as fast, and every one of his takes him
 * up a level: so he climbs [chasePace] times as fast as a player who lands every plain bounce. That is
 * the first chase of a run; in each one after it he is [chasePaceStep] quicker, up to [chasePaceMax]
 * (not in the no-boost mode, [Config.boost] false: there his pace is [chasePace] in every chase). She
 * stays ahead of him only with perfect landings, charged springs and the boost; plain bounces lose
 * ground to him slowly, and a wasted one loses more than a level. Where there is nothing for him to come down on (a
 * missing level, a mat that has blinked out or crumbled, a balloon she burst first) he has missed,
 * and his jetpack carries him on at the same pace. Each time he comes down he looks at the level of
 * the last thing she bounced on (or where she is, if she has fallen below it): above him, he goes up
 * one; if she has fallen past him he comes down after her, up to [chaseDrop] levels at a time; on her
 * level, he goes for her. More than [chaseFar] levels behind (at the foot of the view or below it) he is brought up to that.
 *
 * He catches her by touch: the middle of his body (which is [chaseStand] above his feet) within
 * [chaseTouch] of hers, and only on a bound that began no more than [chaseArm] level below where she
 * is, so never from two trampolines down at the top of a jump. That ends the run, whether or not she carries a safety balloon: a balloon is for falls only.
 * (With [chaseBalloonSaves] on he bursts one instead and is thrown back [chaseThrow] levels, dazed; a throw is not hurried by [chasePace],
 * and he cannot catch her until he has come down.) Through thin
 * air he moves no more than [chaseAir] sideways in a bound. A bound must clear its target by
 * [chaseClear]; one that a charged bounce cannot make leaves at [chaseLeap].
 */
data class ChaseRules(
    val chases: Boolean = true,
    val chaseEvery: Int = 3,
    val chaseFirst: Int = 2,
    val chasePiece: Int = 1,
    val chaseRunUp: Int = 16,
    /**
     * The Dash's chases: the balloon fields (places in [Config.pieces]) he comes after her in, each from
     * [chaseRunUp] levels below the field to the cloud at its top. While there are any, they take the place of
     * the one zone in [chaseEvery].
     */
    val chaseFields: List<Int> = emptyList(),
    val chaseLead: Int = 2,
    val chasePace: Double = 1.15,
    val chasePaceStep: Double = 0.05,
    val chasePaceMax: Double = 1.3,
    val chaseRise: Int = 2,
    val chaseDrop: Int = 2,
    val chaseFar: Int = 4,
    /**
     * Left more than [chaseFar] behind, he flies up to there on his jetpack from wherever he is, instead of
     * being put there out of sight below the view. For the Dash, where [chaseFar] is well inside the view.
     */
    val chaseFlies: Boolean = false,
    val chaseThrow: Int = 3,
    /** Switched off: a safety balloon is for falls only, and he catches her whether she carries one or not. On, he bursts one instead and is thrown back. */
    val chaseBalloonSaves: Boolean = false,
    val chaseArm: Int = 1,
    val chaseTouch: Double = 50.0,
    val chaseStand: Double = 40.0,
    val chaseAir: Double = 180.0,
    val chaseClear: Double = 20.0,
    val chaseLeap: Double = 900.0,
    val chaseThrowVy: Double = 260.0,
    val chaseStars: Int = 60,
)

/**
 * Where a hailstorm is: she is warned of it when she lands on level [from], the stones come out of the cloud at
 * level [top], and what is left of them sinks into the cloud at level [floor]. How hard it is, [hard], is one of the
 * levels of [HAIL_LEVELS], from 1.
 */
data class HailSpan(val from: Int, val top: Int, val floor: Int, val hard: Int)

/** How hard a hailstorm is: the stones fall at [speed] units a second, [gap] units apart in height (10 units are a metre). */
data class HailLevel(val speed: Double, val gap: Double)

/** Every level of hail there is, from level 1. A run uses some of them ([HailRules.hailSteps]) and stops at level 10; in the Hailstorm mini-game the player picks any. */
val HAIL_LEVELS: List<HailLevel> = listOf(
    HailLevel(230.0, 160.0), HailLevel(252.0, 150.0), HailLevel(274.0, 140.0), HailLevel(296.0, 130.0), HailLevel(318.0, 120.0),
    HailLevel(340.0, 110.0), HailLevel(362.0, 110.0), HailLevel(380.0, 110.0), HailLevel(402.0, 100.0), HailLevel(424.0, 90.0),
    HailLevel(446.0, 80.0), HailLevel(468.0, 70.0), HailLevel(490.0, 60.0), HailLevel(512.0, 50.0),
)

/** What a hailstone broke on: her dash, the mist round her in a thermal, a trampoline, or a meteor. */
enum class HailBreak { Dash, Mist, Mat, Rock }

/**
 * The rules of a hailstorm. Everything there is to tune is here.
 *
 * **Where.** At the entrance of a zone, and over a meteor shower, but never at two of those in a row.
 *
 * At the entrance of every zone of a run but the one it starts in (and never before zone [hailFirst], counting from
 * 0), unless the meteor shower just under it had hail. The hail falls out of the cloud on top of the zone's thermal,
 * down through the thermal, over the trampolines under it and past the gate, to the last cloud below. She is warned
 * [hailWarn] levels below the gate, when the first stones are [hailAhead] levels above her. A course can name its own
 * places ([hailAt]).
 *
 * In the meteor showers from zone [hailFirst] on, in one of every [hailShowerEvery] of them, the first of them first
 * (0 = in none): in a run that is zones 3, 7, 11 and so on, so the entrances of zones 4, 8 and 12 have none. It falls
 * out of the shower's own cloud, over its last [hailShowerLevels] levels: all of them, so she is warned [hailWarn]
 * levels below it. (With fewer, she is warned where they begin.)
 *
 * **The stones** fall straight down, each at a place across the sky that is far from the last one's. Each storm of a
 * run is at the next level (of [HAIL_LEVELS]) in [hailSteps], and stays at the last of those once it is there:
 * the entrances of zones 2 and 3, the shower of zone 3, the entrance of zone 5, and then every one from zone 6 on.
 * It goes by the place, so a head start meets them as hard as they are there. On a light world they fall more slowly.
 * With [hailBreaks] they shatter on the trampolines and the meteors they meet, up to [hailShelter] above her, so
 * there is shelter under those, and the hail is thickest near its cloud, where there is nothing left to stop it.
 *
 * A stone forms as it comes out of the cloud: for the first [hailForm] below the cloud's edge it is only a ghost, and
 * goes through her.
 *
 * **A hit** is a stone within [hailTouch] of her, and its own radius ([hailSmall] to [hailBig]). It never ends a run:
 * it stuns her, whether she carries a safety balloon or not. The balloon is left alone, and saves her if she falls.
 * Her jump is cancelled where she is (she stops climbing and drifting, and drops), and for [hailStun] seconds her boost
 * and her dash are frozen (neither is spent) and she is slowed: she climbs, drifts and falls at [hailSlow] of her
 * speed, along the same arcs, while the sky goes on as ever.
 * All that time she blinks white and other stones go by without harm; the blinking, the freeze, the slowing and the
 * protection end together.
 *
 * **What saves her.** For [hailDash] seconds after an air dash she breaks the stones she meets, a little further off
 * ([hailReach]). In the thermal the rising air wraps her in mist, and every stone breaks on it, [hailMist] from her.
 */
data class HailRules(
    val hails: Boolean = true,
    val hailFirst: Int = 1,
    val hailWarn: Int = 6,
    val hailAhead: Int = 10,
    val hailAt: List<HailSpan> = emptyList(),
    val hailShowerEvery: Int = 2,
    val hailShowerLevels: Int = 42,
    val hailSteps: List<Int> = listOf(2, 4, 6, 8, 10),
    val hailBreaks: Boolean = true,
    val hailShelter: Double = 700.0,
    val hailEdge: Double = 40.0,
    val hailForm: Double = 100.0,
    val hailSmall: Double = 11.0,
    val hailBig: Double = 16.0,
    val hailTouch: Double = 14.0,
    val hailStun: Double = 3.0,
    val hailSlow: Double = 0.6,
    val hailDash: Double = 0.32,
    val hailReach: Double = 16.0,
    val hailMist: Double = 52.0,
)
