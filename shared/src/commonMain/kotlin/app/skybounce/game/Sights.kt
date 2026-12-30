package app.skybounce.game

/**
 * How a sight moves. Cross: flies from one side of the view to the other. Hang: fades in, hangs in
 * the sky drifting slowly, and fades out. Descend and Rise: come down from above the view, or go up
 * from below it, with a little sideways drift.
 */
enum class SightMotion { Cross, Hang, Descend, Rise }

/**
 * What a sight does as it passes, so that it is alive and not a picture sliding by. Each is drawn in
 * Renderer.kt (drawSight).
 *  - Flock: a number of birds, each beating its own wings out of step with the others (WingBeat.kt),
 *    drifting about within the flock. Skein: the same, flying in a V.
 *  - Soar: one bird gliding on set wings along a slow curve, banking into it, with a few beats now and then.
 *  - Kite: rocks about its bridle and wanders in a figure of eight.
 *  - Swing: hangs from its top and swings like a pendulum (a paraglider, a balloon's payload, a parachute).
 *  - Pitch: noses up and down very slowly (an airship). Bank: flies dead steady with a shallow roll (an airliner).
 *  - Tumble: turns slowly end over end and catches the sun now and then (a satellite, a probe).
 *  - Thrust: sits on a flickering engine flame (a lander).
 *  - Trundle: jolts over the ground it is driving on and leaves puffs of dust (a rover).
 *  - Whirl: twists and leans, with dust spiralling up it (a dust devil).
 *  - Rotor: tilts into its flight under a blur of blades (a helicopter).
 *  - Spin: turns steadily about its middle (a spin-stabilised probe).
 *  - Shimmer: flickers softly, with bright specks streaming off it (a comet, an ice plume).
 *  - Still: only drifts (a moon).
 */
enum class SightLife { Flock, Skein, Soar, Kite, Swing, Pitch, Bank, Tumble, Thrust, Trundle, Whirl, Rotor, Spin, Shimmer, Still }

/**
 * A piece of background life: something that belongs in the sky of one or more zones and passes
 * behind the trampolines now and then. It has no effect on play. [size] is the larger side of its
 * picture in world units (for a flock, of the whole flock) and [speed] its drift in world units a
 * second. Sizes are set against her height (about 72 units) so that nothing reads as a foreground
 * obstacle: a bird is a fifth of her, a hawk or a paraglider about her size, a moon half as big again.
 */
class SightSpec(
    val name: String, val note: String, val size: Float, val speed: Float,
    val motion: SightMotion = SightMotion.Cross,
    val life: SightLife = SightLife.Still,
    /** A rare one is passed over most of the times its turn comes. */
    val rare: Boolean = false,
    /** For [SightLife.Spin] and [SightLife.Tumble]: how fast it turns (radians a second). */
    val spin: Float = 0f,
    /** Painted facing right: mirrored when it flies left. */
    val faces: Boolean = true,
    /** A long way off (a moon, a craft in orbit): drawn fainter than something in the air nearby. */
    val far: Boolean = false,
    /** The journal entry it counts as, when it is a second painting of the same thing (-1 = its own). */
    val sameAs: Int = -1,
)

/**
 * The sights, in the order of their pictures (`sight_0.png` ...: art/build.mjs), and which of them
 * belong to each zone. Everything here is real for the body it appears at; the notes are the
 * journal's one-line facts.
 */
object Sights {
    val all = listOf(
        // Earth's air (sights_earth)
        SightSpec("Swallows", "They feed on the wing, so they are never far from a warm updraft.", 130f, 40f, life = SightLife.Flock),
        SightSpec("Paper kite", "Someone below is holding the other end. Probably.", 54f, 9f, SightMotion.Hang, SightLife.Kite),
        SightSpec("Hawk", "Circling on rising air, the same air that carries you in a thermal.", 62f, 24f, life = SightLife.Soar),
        SightSpec("Paraglider", "No engine: a fabric wing and the patience to find lift.", 78f, 15f, life = SightLife.Swing),
        SightSpec("Airship", "Lighter than air, and in no hurry at all.", 112f, 11f, life = SightLife.Pitch),
        SightSpec("Airliner", "Cruising about eleven kilometres up. The white trails are ice.", 120f, 52f, life = SightLife.Bank, far = true),
        SightSpec("Wild geese", "Bar-headed geese cross the Himalayas, more than six kilometres up.", 180f, 32f, life = SightLife.Skein),
        SightSpec("Weather balloon", "It climbs to thirty kilometres, swelling all the way, and then bursts.", 56f, 12f, SightMotion.Rise, SightLife.Swing),
        // Earth orbit and the Moon (sights_orbit)
        SightSpec("Space station", "It circles the Earth every ninety minutes, four hundred kilometres up.", 110f, 24f, life = SightLife.Tumble, spin = 0.03f, faces = false, far = true),
        SightSpec("Space telescope", "Above the air, where the stars do not twinkle.", 70f, 13f, life = SightLife.Tumble, spin = 0.06f, faces = false, far = true),
        SightSpec("Comet", "Ice and dust. The tail always points away from the Sun.", 200f, 4f, SightMotion.Hang, SightLife.Shimmer, rare = true, faces = false, far = true),
        SightSpec("Satellite", "One of thousands. Somebody's phone call is going through it.", 54f, 20f, life = SightLife.Tumble, spin = 0.11f, faces = false, far = true),
        SightSpec("Moon lander", "Four legs, one engine, and just enough fuel to choose a spot.", 62f, 20f, SightMotion.Descend, SightLife.Thrust, faces = false),
        SightSpec("Moon rover", "Its wheels are woven wire: there is no air here to fill a tyre.", 74f, 7f, life = SightLife.Trundle),
        SightSpec("Lunar orbiter", "Somebody has to stay up here and mind the ride home.", 66f, 22f, life = SightLife.Tumble, spin = 0.04f, far = true),
        SightSpec("Relay satellite", "The far side never faces Earth, so every message goes by way of this.", 66f, 9f, life = SightLife.Tumble, spin = 0.05f, faces = false, far = true),
        // Mars (sights_mars)
        SightSpec("Dust devil", "Far taller than Earth's. One once swept a rover's solar panels clean.", 92f, 7f, SightMotion.Hang, SightLife.Whirl, faces = false),
        SightSpec("Mars rover", "It drives a little each day and stops to look at interesting rocks.", 74f, 7f, life = SightLife.Trundle),
        SightSpec("Mars helicopter", "The first powered flight on another world. The air is a hundredth of Earth's.", 54f, 26f, life = SightLife.Rotor),
        SightSpec("Phobos", "Mars's nearer moon. It rises in the west and crosses the sky in four hours.", 110f, 9f, faces = false, far = true),
        SightSpec("Deimos", "Mars's small outer moon. From the ground it looks like a bright star.", 70f, 3f, SightMotion.Hang, faces = false, far = true),
        SightSpec("Mars orbiter", "It maps the ground and passes the rovers' messages home.", 70f, 20f, life = SightLife.Tumble, spin = 0.07f, faces = false, far = true),
        SightSpec("Landing capsule", "Seven minutes from the top of the air to the ground, on its own.", 72f, 18f, SightMotion.Descend, SightLife.Swing, faces = false),
        SightSpec("Dust devil", "", 82f, 6f, SightMotion.Hang, SightLife.Whirl, faces = false, sameAs = 16),
        // Jupiter and Europa (sights_jove)
        SightSpec("Solar probe", "Three solar wings, turning twice a minute, in orbit around Jupiter.", 92f, 15f, life = SightLife.Spin, spin = 0.21f, faces = false, far = true),
        SightSpec("Voyager", "It flew past Jupiter in 1979, borrowed some of its speed, and never stopped.", 78f, 24f, life = SightLife.Tumble, spin = 0.03f, rare = true, faces = false, far = true),
        SightSpec("Io", "The most volcanic place there is. Jupiter's pull keeps it molten.", 110f, 3f, SightMotion.Hang, faces = false, far = true),
        SightSpec("Ganymede", "The largest moon in the solar system: bigger than Mercury.", 120f, 3f, SightMotion.Hang, faces = false, far = true),
        SightSpec("Cloud probe", "It fell into Jupiter under a parachute and reported for an hour.", 72f, 18f, SightMotion.Descend, SightLife.Swing, faces = false),
        SightSpec("Europa probe", "It swoops past Europa again and again, looking for the ocean under the ice.", 112f, 16f, life = SightLife.Tumble, spin = 0.025f, faces = false, far = true),
        SightSpec("Ice plume", "Water from the hidden ocean, perhaps, freezing as it meets the sky.", 84f, 4f, SightMotion.Hang, SightLife.Shimmer, faces = false),
        SightSpec("Callisto", "One of the most cratered worlds known. Nothing has smoothed it for four billion years.", 110f, 3f, SightMotion.Hang, faces = false, far = true),
    )

    /**
     * The sights of each zone, by zone id (Earth 0-3, Space 4-7, the Moon 8-10, Mars 11-13, Jupiter 14-16, Europa 17-19).
     * Each zone has at least four, so that [AT_ONCE] different ones can be up together.
     */
    val zones: List<IntArray> = listOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(2, 3, 0, 1, 4), intArrayOf(4, 6, 3, 0), intArrayOf(5, 6, 7, 4),
        intArrayOf(7, 11, 9, 10), intArrayOf(11, 8, 9, 10), intArrayOf(8, 11, 9, 10), intArrayOf(9, 10, 11, 8),
        intArrayOf(12, 13, 14, 15), intArrayOf(14, 12, 15, 13), intArrayOf(15, 14, 10, 13),
        intArrayOf(16, 17, 23, 18), intArrayOf(18, 22, 16, 21), intArrayOf(19, 20, 21, 22),
        intArrayOf(24, 28, 26, 27), intArrayOf(26, 27, 24, 31), intArrayOf(25, 31, 28, 24),
        intArrayOf(29, 26, 30, 27), intArrayOf(30, 27, 29, 31), intArrayOf(25, 31, 30, 29),
    )

    /** How many can be in the sky at once. */
    const val AT_ONCE = 4

    /** The journal entry a sight counts as. */
    fun entry(id: Int): Int = all[id].sameAs.let { if (it >= 0) it else id }

    /** The journal's entries: every sight that is not a second painting of another. */
    val entries: List<Int> = all.indices.filter { all[it].sameAs < 0 }

    /** The entries first seen in zone [zone] (each is listed under the first zone it belongs to). */
    fun entriesOf(zone: Int): List<Int> = zones[zone].map { entry(it) }.distinct().filter { e -> (0 until zone).none { z -> zones[z].any { entry(it) == e } } }
}

/** A sight on its way across the view. Positions are view units: x across the full view, y from its top. */
class ActiveSight(val id: Int, var x: Float, var y: Float, val vx: Float, val vy: Float, val life: Float, val phase: Float) {
    var age = 0f
    /** Seconds it has been wholly inside the view. */
    var inView = 0f
    var counted = false
    /** 0..1: fades in and out at the ends of [life] (a crossing sight has no end and stays at 1). */
    val fade: Float get() = if (life <= 0f) 1f else minOf(1f, age / 2.5f, (life - age) / 2.5f).coerceAtLeast(0f)
}
