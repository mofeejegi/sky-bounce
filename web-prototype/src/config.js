// Every gameplay tunable lives here. Values marked "v0.2" reproduce the original prototype exactly.
// World units: X rightward, Y downward, 10 units = 1 displayed metre, seconds, radians.

function world(key, name, zones, rules = {}) {
  return Object.freeze({
    key, name, zones: Object.freeze(zones),
    gravity: 1, launch: 1, wind: 0, gust: 0, grip: -1, slide: 0, driftEvery: 0, driftAmp: 1, ...rules,
  });
}

export const CONFIG = Object.freeze({
  // World
  worldWidth: 760,
  gravity: 760,
  gap: 115, // vertical spacing between trampoline levels
  unitsPerMeter: 10,

  // Player body and air control (v0.2)
  playerRadius: 13,
  wallMargin: 14,
  wallRestitution: 0.45,
  steerAccel: 570,
  airDrag: 0.65,
  fastDragThreshold: 360,
  fastDrag: 2,
  maxAirSpeed: 650,
  pointerGain: 4, // drag steering: vx = clamp((pointerX - x) * gain, ±pointerMaxSpeed)
  pointerMaxSpeed: 340,
  spawnX: 380,
  spawnY: -40,
  spawnVy: -560,

  // Bounce (v0.2 arcade launch model)
  launchNormal: 565,
  launchPower: 670,
  launchCharged: 790,
  tangentRetention: 0.58,
  launchMaxVx: 390,
  launchMinUpSpeed: 420,
  perfectFraction: 0.22, // |along| < width * this
  comboLift: 13,
  comboCap: 5,
  edgeTolerance: 5,
  contactSlop: 1,

  // Powers (v0.2)
  boost: true, // false is the hard "no boost" mode: the rescue boost cannot be used at all
  rescueVy: -490,
  dashSpeed: 650,
  dashVy: -250,
  springChargesPerPickup: 3,
  springChargeCap: 6,
  slowFactor: 0.55,
  slowDuration: 8,
  balloonVy: -950,
  balloonGrace: 2,
  balloonMargin: 100,
  balloonTargetDrop: 3,
  balloonNudgeGain: 1.5,
  balloonNudgeMax: 230,
  pickupRadius: 35,
  pickupLift: 55,
  // What the pickup slots cycle through; null leaves a slot empty. v0.2 cycled spring, dash, bubble,
  // balloon. Slow sky ('bubble') was removed by design, and the safety balloon is no longer part of the
  // cycle (its slot is left empty): it has its own, much rarer schedule below.
  pickupCycle: Object.freeze(['spring', 'dash', null]),
  // Safety balloons are rare and rarer the higher she climbs: the n-th of a run (from 0) hangs over
  // level balloonFirst + n * balloonGap + n(n-1)/2 * balloonGapGrowth, moved up past any set piece:
  // levels 40, 130, 260, 430, 640, 890 ... A negative balloonFirst turns the schedule off (v0.2).
  balloonFirst: 40,
  balloonGap: 90,
  balloonGapGrowth: 40,
  // How many she can carry; one more converts to a boost refill and a charged bounce (v0.2 carried one).
  balloonCap: 3,

  // Recovery
  fallLevels: 5,

  // Environment (v0.2)
  windFromLevel: 20,
  windAmp: 38,
  windRate: 0.65,
  driftAmp: 52,
  driftRate: 0.8,
  rotateAmp: 0.38,
  rotateRate: 0.8,

  // Generation (v0.2; RNG draw order is part of the contract)
  seed: 61723,
  initialBeds: 28,
  bedsAhead: 23,
  bedsBehind: 6,
  difficultyLevels: 70,
  firstBedWidth: 230,
  bedWidth: 175,
  bedWidthShrink: 65,
  xSpread: 310,
  xSpreadGrowth: 100,
  xMin: 100,
  xMax: 660,
  angleRange: 0.55,
  angleRangeGrowth: 0.35,
  phaseRange: 6.28,
  powerFrom: 4, // amber when i >= powerFrom && i % powerEvery == 0
  powerEvery: 7,
  rotateFrom: 20,
  rotateEvery: 4,
  driftFrom: 12,
  driftEvery: 3,
  pickupFrom: 2,
  pickupEvery: 3,

  // Zones: a new one every zoneLengthMeters of best-landing altitude. Names come from `worlds`: a run
  // climbs through its starting world's zones, then arrives at the next world, and so on round.
  // (v0.2 changed zone at landings 8, 12 and 20 and had one world.)
  // Tiers: the sky gets harder with every zone gate passed in a run. A level's tier is the number of
  // gates below it (0 for the first zone, so the first 2,000 m are exactly as before). v0.2 had none
  // of this: tiers = false switches every line of it off. See Config.kt for what each value does.
  tiers: true,
  tierWidthShrink: 3,
  bedWidthMin: 92,
  tierSpread: 5,
  tierSpreadCap: 5,
  tierMove: 0.1,
  tierMoveCap: 4,
  tierDriftFrom: 6,
  tierDriftEvery: 2,
  tierWind: 8,
  tierWindCap: 6,
  tierGustFrom: 3,
  tierGust: 8,
  tierPickupWider: Object.freeze([2, 4]),
  gateStarsGrowth: 25,
  gateStarsGrowthCap: 8,
  // New kinds of trampoline ('crumble', 'blink', 'bumper'), each from its own tier on, replacing plain ones.
  crumbleFrom: 1,
  blinkFrom: 2,
  bumperFrom: 3,
  bumperShare: 0.16,
  blinkShare: 0.22,
  crumbleShare: 0.42,
  blinkPeriod: 2.6,
  blinkOn: 1.7,
  bumperWidth: 0.55,
  bumperPerfect: 0.3,
  launchBumper: 740,
  // Missing levels
  gapFrom: 4,
  gapShare: 0.16,

  zoneLengthMeters: 2000,
  // A world's rules are multipliers on the base (Earth, v0.2) physics. See WorldSpec in Model.kt.
  worlds: Object.freeze([
    world('earth', 'EARTH', ['THE LOWLANDS', 'THE UPPER CANOPY', 'DRIFT GARDENS', 'THE WILD BLUE']),
    world('space', 'SPACE', ['AURORA VEIL', 'LOW ORBIT', 'MOONWARD', 'THE STARLIT DEEP'], { gravity: 0.85 }),
    world('moon', 'THE MOON', ['SEA OF QUIET', 'CRATER RIM', 'THE FAR SIDE'], { gravity: 0.73, launch: 0.92 }),
    world('mars', 'MARS', ['THE RED PLAINS', 'OLYMPUS RISE', 'BLUE SUNSET'], { gravity: 0.85, launch: 0.96, wind: 12, gust: 46 }),
    world('jupiter', 'JUPITER', ['AMBER CLOUDTOPS', 'THE GREAT RED SPOT', 'LIGHTNING REACH'], { gravity: 1.4, launch: 1.19, wind: 70, gust: 34, driftEvery: 2, driftAmp: 1.35 }),
    world('europa', 'EUROPA', ['GLACIER SHELF', 'CRYSTAL SPIRES', 'POLAR CROWN'], { gravity: 0.7, launch: 0.9, grip: 0.95, slide: 0.8 }),
  ]),
  startWorld: 0,
  startLevel: 0, // head start: begin on this trampoline level
  slideFriction: 1.8,
  slideMax: 260,

  // Stars and keepsakes. Stars hang only inside set pieces. Their layout comes from a hash of the
  // seed and level, never the layout RNG.
  starRadius: 32,
  keepsakeRadius: 36,
  bigStar: 5,
  gateStars: 100,
  worldStars: 300,
  bestStars: 15,
  bestToBeat: 0, // personal best in metres; passing it pays bestStars once
  keepsakesOwned: 0, // bit per zone id: keepsakes already found do not appear again
  dashCap: 3, // air dashes that can be banked (v0.2 held one)

  // Set pieces: stretches where the trampolines stop. Every zone has the same pieces, each starting
  // `offset` levels into the zone. The last level of each is a cloud cushion: a soft floor across the
  // whole sky.
  setPieces: true,
  pieces: Object.freeze([
    Object.freeze({ offset: 15, levels: 15, kind: 'thermal' }),
    Object.freeze({ offset: 48, levels: 28, kind: 'balloons' }),
    // these two change kind from one zone to the next: `kind` in the first zone of a run and every
    // second one after it, `odd` in the zones between
    Object.freeze({ offset: 96, levels: 18, kind: 'slings', odd: 'hoops' }),
    // (the meteor shower is longer than the balloon field that takes its place, so it starts lower)
    Object.freeze({ offset: 126, levels: 42, kind: 'meteors', odd: 'balloons', oddOffset: 135, oddLevels: 28 }),
  ]),
  thermalVy: -270,
  thermalGain: 4,
  thermalStarGap: 40,
  thermalBigEvery: 5,
  balloonRadius: 44,
  balloonBounce: 540,
  // Every balloon pops when bounced on. Rows hold three balloons and two; from tier balloonThinFrom
  // two and two; from tier balloonSparseFrom two and one.
  balloonThinFrom: 3,
  balloonSparseFrom: 6,
  balloonBigShare: 0.2,
  balloonStarLift: 26, // close enough above the envelope that a bounce off the top takes the star
  // Hoop runs: flying through a hoop flings her up and toward the next one (as if it were hoopLead
  // seconds away); it works again hoopRearm seconds later, so it also catches a fall.
  hoopRadius: 66,
  hoopLaunch: 600,
  hoopLead: 0.42,
  hoopMaxVx: 330,
  hoopRearm: 0.5,
  hoopGap: 172.5,
  hoopBigEvery: 4,
  // Switched off for now: where a slingshot run would be there is a hoop run. The rules below are kept.
  slingRuns: false,
  // Slingshot runs: within slingCatch of a body she is caught and swings round it. Holding winds her
  // up (quicker swing, stronger fling); letting go flings her along the swing. After slingGrip seconds
  // she flies off anyway. Bodies are slingGap levels apart, more with each tier.
  slingCatch: 92,
  slingOrbit: 70,
  slingSpin: 2.4,
  slingSpinWound: 4.4,
  slingWindTime: 0.75,
  slingFling: 610,
  slingFlingWound: 830,
  slingGrip: 7,
  slingRearm: 0.6,
  slingGap: 2,
  slingGapTier: 0.12,
  slingGapMax: 2.8,
  slingTierSpin: 0.07,
  slingTierCap: 6,
  slingBigEvery: 3,
  // Meteor showers: scattered rocks with a small trampoline on top, falling on a slant and rebounding off
  // the side walls, into a cloud cushion at the foot. The recovery line follows her up the rocks.
  meteorWidth: 112,
  meteorWidthShrink: 2,
  meteorWidthMin: 100,
  meteorSpeed: 44,
  meteorSpeedSpread: 16,
  meteorTierSpeed: 0.16, // quicker by this share with every zone gate below the shower
  meteorTierCap: 8,
  meteorWind: 0.6, // how far the wind pushes a rock sideways, in units for a unit of wind
  meteorSlope: 0.839, // sideways travel per unit fallen: 40 degrees off straight down
  meteorEvery: 140, // one rock to this much of the shower's height
  meteorEveryThin: 155,
  meteorThinFrom: 4,
  meteorBounce: 720,
  meteorFade: 40,
  meteorEdge: 80, // a rock's middle turns back this far inside a side wall
  meteorSink: 70, // how far below the cushion at the foot a rock goes on falling, out of sight in its cloud

  // The chase: in zone chaseFirst of a run (from 0: the third zone, so never below 4,000 m) and every
  // chaseEvery-th after it, a fiend comes after her. It starts when she lands chaseRunUp levels below
  // piece chasePiece (the first balloon field) and ends at the cloud on that piece's top, which pays
  // chaseStars. He is a second bouncer, and one who never wastes a bounce: he comes up on his jetpack
  // (from chaseRise levels further down) to chaseLead levels below her best landing, and that head start
  // is all she gets. Each of his bounds takes as long as a plain bounce of hers would and takes him up a
  // level, so she gains on him only with perfect landings and the boost. A balloon he comes down on
  // bursts under him; where there is nothing to come down on (a missing level, a mat that has gone, a
  // balloon she burst first) he has missed, and his jetpack carries him on. When she has fallen past him
  // he comes down, up to chaseDrop levels at a time; on her level he goes for her; more than chaseFar
  // behind he is brought up to that. He catches by touch: his body's middle (chaseStand above his feet)
  // within chaseTouch of hers. A safety balloon does not stop him: it is for falls only (with chaseBalloonSaves on, one bursts instead and throws him back chaseThrow levels, dazed).
  chases: true,
  chaseEvery: 3,
  chaseFirst: 2,
  chasePiece: 1,
  chaseRunUp: 16,
  chaseLead: 2,
  chasePace: 1.15, // his bounds are the arcs of her bounces, run this many times as fast
  chasePaceStep: 0.05, // ... and this much quicker in each chase of a run after the first
  chasePaceMax: 1.3, // ... up to this (in the no-boost mode his pace does not grow: chasePace in every chase)
  chaseRise: 2,
  chaseDrop: 2,
  chaseFar: 4,
  chaseThrow: 3,
  chaseBalloonSaves: false, // off: a safety balloon is for falls only and he catches her all the same; on: he bursts one instead and is thrown back
  chaseArm: 1, // he can only catch her on a bound that began no more than this many levels below where she is
  chaseTouch: 50,
  chaseStand: 40,
  chaseAir: 180, // the furthest he moves sideways in one bound through thin air
  chaseClear: 20, // a bound must clear its target by this much
  chaseLeap: 900, // the launch of a jetpack leap that a charged bounce cannot make
  chaseThrowVy: 260,
  chaseStars: 60,

  // The launcher puzzle: a short timing section on the cloud that ends the set pieces listed in
  // liftPieces (the hoop run, so once a zone). Above that cloud the next levels are empty, further
  // than any bounce or boost carries her, with the first trampoline above on level liftGap (liftGapEarly
  // where the cloud is below liftEarlyMeters), and on the cloud stand three plain
  // trampolines in a row, each with a spring launcher close beside it. Coming down on a launcher (a plain
  // bounce, like the cloud's) throws its trampoline up, in liftRise seconds, to the same height as the
  // others: liftHeight levels above the cloud. From there it sinks back at liftSink units a second
  // (slower where bounces are long and floaty) and can be thrown again once it has settled. They can be
  // thrown in any order; the timing is the player's: thrown a few seconds apart they hang at different
  // heights, the first thrown lowest, and make the steps she climbs. Falling off one she lands back on
  // the cloud: the recovery line does not follow her up them past the level under it.
  lifts: true,
  liftPieces: [2],
  liftGap: 8,
  liftHeight: 7.6,
  // a puzzle whose cloud is below this height is a level shorter. By height, not by count: with other
  // kinds of puzzle taking turns, this one may come only once before it
  liftEarlyMeters: 6000,
  liftGapEarly: 7,
  liftHeightEarly: 6.6,
  // in the no-boost mode it is six levels at every height: three plain bounces without the boost do not
  // reliably make seven
  liftGapNoBoost: 6,
  liftHeightNoBoost: 5.6,
  liftWidth: 120,
  liftRest: 30, // how far above the cloud a resting trampoline's mat is
  liftRise: 0.7,
  liftSink: 60,
  liftSinkNoBoost: 39, // they sink slower in the no-boost mode, where each has to come lower before she can reach it
  liftPadWidth: 64,
  liftPadHeight: 46,
  liftPadAside: 104, // from the launcher's middle to its trampoline's
  liftPitch: 216, // from one launcher to the next along the row
  liftStagger: 120, // the test pilot's timing: it throws the next once the one before has sunk this far,
  liftReady: 25, // and the last only when the first will be this far inside a launcher bounce's reach,
  liftLead: 2.7, // reckoned this many launcher bounces ahead

  // The seesaw puzzle ("the double bounce"): it takes turns with the launcher puzzle on the cloud that
  // carries a puzzle, with the same empty levels above. A plank seesawHalf long each side of a pivot
  // seesawPivot above the cloud; its ends swing seesawSwing up and down. A rock rests on one end, which
  // is down; the other end is hers. Coming down on a raised end does not bounce her: the end gives way
  // and she rides it down, and springs off at the bottom, which is when the rock on the other end is
  // thrown up. It stays up for a time that differs from one seesaw to the next (seesawFlightMin to
  // seesawFlightMax of her plain bounce's time in the air), comes down on its end, now the high one, and
  // rides it down as she rode hers, swinging her end up. If the rising plank meets her feet she is
  // thrown: with everything while the swing has gone no more than seesawClean of the way (high enough
  // to pass the trampoline above by seesawOver levels), with less the further it has gone, down to
  // seesawWeak of that height at the top. The plank is a springboard: a hop is a plain bounce at the tip
  // and seesawSoft of one seesawInner from the pivot. Riding the rock's end down while the rock is in
  // the air sets the seesaw back; the rock coming down on her ends the run, safety balloon or not.
  seesaws: true,
  seesawEvery: 2, // of every this many zones of a run ...
  seesawTurn: 1, // ... this one (from 0) has the seesaw as its puzzle; the launcher puzzle has the others
  seesawHalf: 150,
  seesawPivot: 62,
  seesawSwing: 52,
  seesawInner: 25,
  seesawRockAt: 0.85, // where on its half the rock sits
  seesawRock: 17, // its radius
  seesawTall: 56, // how tall she is under it
  seesawSoft: 0.584,
  seesawFlightMin: 1.45,
  seesawFlightMax: 1.75,
  seesawOver: 1.45,
  seesawClean: 0.3,
  seesawWeak: 0.25,
  seesawSettle: 22, // tilts a second (2 is from one end down to the other) when nobody rides it

  // Timing (new in v0.3)
  fixedStep: 1 / 120,
  maxFrameTime: 0.25, // longest wall-clock gap one rendered frame may catch up
});
