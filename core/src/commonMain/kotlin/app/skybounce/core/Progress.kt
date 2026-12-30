package app.skybounce.core

import kotlin.math.max
import kotlin.math.min

// Everything that outlives a single run: stars, rank, missions, upgrades, cosmetics, the journal,
// unlocked worlds, the daily sky and high scores. Pure Kotlin: the UI layer saves [Profile.encode]
// wherever the platform keeps settings.

// ---------------------------------------------------------------- missions

/** [perRun] missions must be finished inside one run; the others add up across runs. */
enum class MissionKind(val perRun: Boolean) {
    Altitude(true), RunStars(true), PerfectChain(true), Dashes(false), NoBoost(true), RunPickups(true), TotalStars(false),
    PowerBeds(true), Recover(true), RunPerfects(true), CleanClimb(true), Gates(false), BalloonSaves(false), BalloonBounces(false), TotalClimb(false),
}

class Mission(val index: Int, val kind: MissionKind, val target: Int, val reward: Int) {
    val title: String
        get() = when (kind) {
            MissionKind.Altitude -> "Reach ${grouped(target)} m in one run"
            MissionKind.RunStars -> "Collect $target stars in one run"
            MissionKind.PerfectChain -> "Chain $target perfect landings"
            MissionKind.Dashes -> "Use $target air ${plural(target, "dash", "dashes")}"
            MissionKind.NoBoost -> "Land $target times in a row without boosting"
            MissionKind.RunPickups -> "Grab $target power-ups in one run"
            MissionKind.TotalStars -> "Collect ${grouped(target)} stars in total"
            MissionKind.PowerBeds -> "Land on $target golden trampolines in one run"
            MissionKind.Recover -> "Recover from a $target-level fall"
            MissionKind.RunPerfects -> "Make $target perfect landings in one run"
            MissionKind.CleanClimb -> "Climb $target levels in a row without a miss"
            MissionKind.Gates -> "Pass $target zone ${plural(target, "gate", "gates")}"
            MissionKind.BalloonSaves -> "Get saved by a balloon ${plural(target, "once", "$target times")}"
            MissionKind.BalloonBounces -> "Bounce off $target hot air balloons"
            MissionKind.TotalClimb -> "Climb ${grouped(target)} m in total"
        }
}

private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many

/** 12345 -> "12,345". */
fun grouped(n: Int): String {
    val s = n.toString()
    val sb = StringBuilder()
    for (i in s.indices) { if (i > 0 && (s.length - i) % 3 == 0 && s[i - 1] != '-') sb.append(','); sb.append(s[i]) }
    return sb.toString()
}

/**
 * The endless mission list. Mission n is the (n / 15)-th tier of the (n % 15)-th kind, so the list
 * cycles through every kind and each visit asks for more.
 */
object Missions {
    private val order = MissionKind.entries
    private fun targets(kind: MissionKind): IntArray = when (kind) {
        MissionKind.Altitude -> intArrayOf(150, 300, 500, 750, 1000, 1500, 2000, 2500, 3000, 3500)
        MissionKind.RunStars -> intArrayOf(25, 50, 80, 120, 170, 230, 300)
        MissionKind.PerfectChain -> intArrayOf(2, 3, 4, 5, 6, 8, 10)
        MissionKind.Dashes -> intArrayOf(2, 5, 8, 12, 16, 20)
        MissionKind.NoBoost -> intArrayOf(8, 14, 20, 28, 36, 45)
        MissionKind.RunPickups -> intArrayOf(3, 5, 8, 11, 14, 18)
        MissionKind.TotalStars -> intArrayOf(150, 400, 800, 1500, 2500, 4000)
        MissionKind.PowerBeds -> intArrayOf(3, 5, 7, 10, 13, 16)
        MissionKind.Recover -> intArrayOf(2, 3, 4)
        MissionKind.RunPerfects -> intArrayOf(8, 14, 20, 28, 36, 45)
        MissionKind.CleanClimb -> intArrayOf(8, 12, 18, 25, 32, 40)
        MissionKind.Gates -> intArrayOf(1, 2, 3, 4, 6, 8)
        MissionKind.BalloonSaves -> intArrayOf(1, 2, 3, 4, 5, 6) // safety balloons are rare
        MissionKind.BalloonBounces -> intArrayOf(10, 25, 45, 70, 100, 140)
        MissionKind.TotalClimb -> intArrayOf(2000, 5000, 10000, 20000, 35000, 50000)
    }

    fun at(index: Int): Mission {
        val kind = order[index % order.size]
        val tier = index / order.size
        val t = targets(kind)
        val target = when {
            tier < t.size -> t[tier]
            kind == MissionKind.Recover -> t.last() // the recovery limit is five levels; four is the deepest fair ask
            else -> t.last() + (tier - t.size + 1) * (t.last() - t[t.size - 2])
        }
        return Mission(index, kind, target, 40 + 15 * min(tier, 8))
    }
}

// ---------------------------------------------------------------- shop

enum class Upgrade(val title: String, val blurb: String, val costs: IntArray) {
    Dash("Dash pouch", "Bank one more air dash (you start with room for three).", intArrayOf(300, 700)),
    Balloon("Stronger balloon", "A balloon save lifts you higher.", intArrayOf(250, 600)),
    Springs("Coiled springs", "One more charged bounce from every spring pickup.", intArrayOf(300, 700)),
    Magnet("Star magnet", "Collect stars from further away.", intArrayOf(200, 500, 900)),
}

/** A colour the player can buy. The colours themselves live in the presentation layer, by index. */
class Cosmetic(val name: String, val cost: Int)

object Shop {
    val scarves = listOf(
        Cosmetic("Amber", 0), Cosmetic("Crimson", 150), Cosmetic("Lagoon", 150), Cosmetic("Violet", 250),
        Cosmetic("Snow", 250), Cosmetic("Rose", 350), Cosmetic("Midnight", 350), Cosmetic("Sunrise", 600),
    )
    val jackets = listOf(
        Cosmetic("Teal", 0), Cosmetic("Crimson", 400), Cosmetic("Plum", 400), Cosmetic("Mustard", 500),
        Cosmetic("Midnight", 500), Cosmetic("Snow", 700),
    )
    /** Stars to unlock each world without flying there (index = world). */
    val worldCosts = intArrayOf(0, 1000, 1500, 2000, 2500, 4000)
    /** A head start costs this many stars per zone skipped. */
    const val HEAD_START_PER_ZONE = 100
}

// ---------------------------------------------------------------- daily sky

object Daily {
    /** Whole days since 1 Jan 1970 (UTC), so everyone shares one sky per day. */
    fun dayOf(epochSeconds: Long): Long = floorDiv(epochSeconds, 86400L)
    fun seed(day: Long): Long = (day * 2654435761L + 97L) and 0xFFFFFFFFL
    /**
     * Earth on alternate days, with each of the other worlds in turn in between. (The turns are set so that the days went on
     * as they were when Space was added on 30 December 2026: it has its first on 7 January 2027.)
     */
    fun world(day: Long): Int = intArrayOf(0, 4, 0, 5, 0, 1, 0, 2, 0, 3)[floorMod(day, 10L).toInt()]

    private fun floorDiv(a: Long, b: Long): Long { val q = a / b; return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q }
    private fun floorMod(a: Long, b: Long): Long = a - floorDiv(a, b) * b

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "15 Nov 2026" for a day number (proleptic Gregorian calendar). */
    fun label(day: Long): String {
        val z = day + 719468
        val era = floorDiv(z, 146097L)
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + (if (m <= 2) 1 else 0)
        return "$d ${MONTHS[(m - 1).toInt()]} $y"
    }
}

// ---------------------------------------------------------------- profile

/** One run on the score board. [noBoost] marks a run made in the hard mode, without the rescue boost. */
class ScoreEntry(val score: Int, val world: Int, val day: Long, val daily: Boolean, val noBoost: Boolean = false)

class Profile {
    var stars = 0
    var lifetimeStars = 0
    /** Best height per starting world. */
    val best = IntArray(WORLDS)
    /** Best height per starting world in the hard mode, without the rescue boost. */
    val bestNoBoost = IntArray(WORLDS)
    /** Setting: play in the hard "no boost" mode. */
    var noBoost = false
    /**
     * The best time for each mini-game, in hundredths of a second (0: not beaten yet). Only the Seesaw goes by
     * time now: the others, which have levels, by [miniLevel]. The times they had, and the ones made in the no-boost
     * mode, stay in the save and are shown nowhere.
     */
    val miniBest = IntArray(MINIS)
    val miniBestNoBoost = IntArray(MINIS)
    /** The highest level beaten in each mini-game that has them (for Springs, the highest height), or 0. */
    val miniLevel = IntArray(MINIS)
    /** Records a mini-game beaten at [level]. True if none as high was beaten before. */
    fun miniBeaten(game: Int, level: Int): Boolean {
        if (game !in miniLevel.indices || level <= miniLevel[game]) return false
        miniLevel[game] = level
        return true
    }
    /** Records a mini-game beaten in [centis] hundredths of a second. True if that is its best time in that mode. */
    fun miniTime(game: Int, centis: Int, hard: Boolean): Boolean {
        val best = if (hard) miniBestNoBoost else miniBest
        if (game !in best.indices || centis <= 0 || (best[game] in 1..centis)) return false
        best[game] = centis
        return true
    }
    /** Furthest zone slot reached per starting world (what a head start may skip to). */
    val furthest = IntArray(WORLDS)
    /** Metres climbed in each world, over every run: a world's own length of them ([lengthOf]) opens the next one. */
    val climbed = IntArray(WORLDS)
    /** Opens every world whose way has been climbed. Returns the ones that were not open before. */
    fun openClimbed(): List<Int> = (1 until WORLDS).filter { w -> !worldUnlocked(w) && climbed[w - 1] >= lengthOf(w - 1) }.onEach { worlds = worlds or (1 shl it) }
    var missionsDone = 0
    var nextMission = SLOTS
    val slotIndex = IntArray(SLOTS) { it }
    val slotProgress = IntArray(SLOTS)
    val slotDone = BooleanArray(SLOTS)
    val upgrades = IntArray(Upgrade.entries.size)
    /** Bit masks of what is owned, and what is worn. */
    var scarves = 1
    var scarf = 0
    var jackets = 1
    var jacket = 0
    var keepsakes = 0
    /** Bit per journal entry of the background sights that have been spotted (the entries are listed in the app's Sights). */
    var sights = 0L
    var worlds = 1
    var world = 0
    var dailyDay = -1L
    var dailyBest = 0
    var streak = 0
    var bestStreak = 0
    var streakDay = -1L
    var runs = 0
    var totalClimb = 0
    /** Settings: sound effects and music. */
    var sound = true
    var music = true
    /** Setting: show the dotted line of where she will come down. Off unless the player turns it on. */
    var aim = false
    /** Setting: steer by tilting the device (where it has a motion sensor) instead of by touch. Off unless the player turns it on. */
    var tilt = false
    /** Setting: less motion on the screen. 1 is on, 0 is off, and [AS_DEVICE] is as the device's own setting has it, until the player chooses. */
    var lessMotion = AS_DEVICE
    /** True once the first-time tutorial has been finished or skipped. */
    var tutorial = false
    /** Top runs, best first. */
    val scores = ArrayList<ScoreEntry>()

    /** One rank for every three missions finished. */
    val rank: Int get() = 1 + missionsDone / SLOTS
    val missionsToNextRank: Int get() = SLOTS - missionsDone % SLOTS
    /** Each rank adds 10% to the stars a run pays, up to three times. */
    val multiplier: Double get() = min(3.0, 1.0 + 0.1 * (rank - 1))

    fun mission(slot: Int): Mission = Missions.at(slotIndex[slot])
    fun upgrade(u: Upgrade): Int = upgrades[u.ordinal]
    fun owns(mask: Int, index: Int): Boolean = mask and (1 shl index) != 0
    fun worldUnlocked(w: Int): Boolean = owns(worlds, w)
    val keepsakeCount: Int get() = keepsakes.countOneBits()
    fun spotted(entry: Int): Boolean = sights and (1L shl entry) != 0L
    val sightCount: Int get() = sights.countOneBits()
    /** Notes a sight in the journal. Returns true the first time. */
    fun spot(entry: Int): Boolean {
        if (entry < 0 || entry > 62 || spotted(entry)) return false
        sights = sights or (1L shl entry)
        return true
    }

    fun spend(cost: Int): Boolean {
        if (cost > stars) return false
        stars -= cost
        return true
    }

    fun buyUpgrade(u: Upgrade): Boolean {
        val level = upgrade(u)
        if (level >= u.costs.size || !spend(u.costs[level])) return false
        upgrades[u.ordinal] = level + 1
        return true
    }

    /** Buys (if needed) and wears a scarf. */
    fun chooseScarf(i: Int): Boolean {
        if (!owns(scarves, i)) { if (!spend(Shop.scarves[i].cost)) return false; scarves = scarves or (1 shl i) }
        scarf = i
        return true
    }

    fun chooseJacket(i: Int): Boolean {
        if (!owns(jackets, i)) { if (!spend(Shop.jackets[i].cost)) return false; jackets = jackets or (1 shl i) }
        jacket = i
        return true
    }

    /** Unlocks (if needed) and selects a starting world. */
    fun chooseWorld(w: Int): Boolean {
        if (!worldUnlocked(w)) { if (!spend(Shop.worldCosts[w])) return false; worlds = worlds or (1 shl w) }
        world = w
        return true
    }

    fun addScore(entry: ScoreEntry) {
        if (entry.score <= 0) return
        scores += entry
        scores.sortByDescending { it.score }
        while (scores.size > MAX_SCORES) scores.removeAt(scores.size - 1)
    }

    // ---- saving: "key=value" lines; unknown keys are ignored, missing ones keep their defaults

    fun encode(): String = buildString {
        fun line(k: String, v: Any) { append(k).append('=').append(v).append('\n') }
        line("v", VERSION)
        line("stars", stars); line("lifetime", lifetimeStars)
        line("best", best.joinToString(",")); line("furthest", furthest.joinToString(","))
        line("climbed", climbed.joinToString(","))
        line("bestNoBoost", bestNoBoost.joinToString(",")); line("noBoost", if (noBoost) 1 else 0)
        line("miniBest", miniBest.joinToString(",")); line("miniBestNoBoost", miniBestNoBoost.joinToString(","))
        line("miniLevel", miniLevel.joinToString(","))
        line("missionsDone", missionsDone); line("nextMission", nextMission)
        line("slotIndex", slotIndex.joinToString(",")); line("slotProgress", slotProgress.joinToString(","))
        line("slotDone", slotDone.joinToString(",") { if (it) "1" else "0" })
        line("upgrades", upgrades.joinToString(","))
        line("scarves", scarves); line("scarf", scarf); line("jackets", jackets); line("jacket", jacket)
        line("keepsakes", keepsakes); line("sights", sights); line("worlds", worlds); line("world", world)
        line("dailyDay", dailyDay); line("dailyBest", dailyBest)
        line("streak", streak); line("bestStreak", bestStreak); line("streakDay", streakDay)
        line("runs", runs); line("totalClimb", totalClimb)
        line("sound", if (sound) 1 else 0); line("music", if (music) 1 else 0); line("aim", if (aim) 1 else 0); line("tilt", if (tilt) 1 else 0); line("lessMotion", lessMotion)
        line("tutorial", if (tutorial) 1 else 0)
        line("scores", scores.joinToString(",") { "${it.score}:${it.world}:${it.day}:${if (it.daily) 1 else 0}:${if (it.noBoost) 1 else 0}" })
    }

    companion object {
        const val WORLDS = 6
        /** How many metres [world] is from its ground to the next world. */
        fun lengthOf(world: Int): Int = Worlds.all[world].zones.size * 2000
        /** A setting the player has not chosen, which follows the device. */
        const val AS_DEVICE = -1
        /**
         * The save format. 1: four worlds (Earth, the Moon, Jupiter, Europa). 2: Mars was added between
         * the Moon and Jupiter, so the worlds after it moved up one and their zones up three. 3: Earth's upper
         * zones became a world of their own, Space, with a new zone (Low Orbit) after the first of them, so the
         * worlds after Earth moved up one, and the zones from Moonward on too.
         */
        const val VERSION = 3
        /** Where a world and a zone of a save of version [v] are now. */
        private fun worldFrom(v: Int, world: Int): Int { var w = world; if (v < 2 && w >= 2) w++; if (v < 3 && w >= 1) w++; return w }
        private fun zoneFrom(v: Int, zone: Int): Int { var z = zone; if (v < 2 && z >= 10) z += 3; if (v < 3 && z >= 5) z++; return z }
        const val SLOTS = 3
        const val MAX_SCORES = 10
        /** How many mini-games keep a best time (more than there are yet, so that new ones need no new save format). */
        const val MINIS = 8

        /** Never throws: anything unreadable falls back to a fresh profile's value. */
        fun decode(text: String?): Profile {
            val p = Profile()
            if (text.isNullOrBlank()) return p
            val map = HashMap<String, String>()
            for (line in text.split('\n')) { val i = line.indexOf('='); if (i > 0) map[line.substring(0, i)] = line.substring(i + 1).trim() }
            fun int(k: String, d: Int) = map[k]?.toIntOrNull() ?: d
            fun long(k: String, d: Long) = map[k]?.toLongOrNull() ?: d
            fun ints(k: String, into: IntArray) { map[k]?.split(',')?.forEachIndexed { i, s -> if (i < into.size) into[i] = s.toIntOrNull() ?: into[i] } }
            // an older save: everything kept per world or per zone moves to where that world or zone is now
            val v = int("v", 1)
            fun perWorld(k: String, into: IntArray) {
                map[k]?.split(',')?.forEachIndexed { i, s -> val w = worldFrom(v, i); if (w < into.size) into[w] = s.toIntOrNull() ?: into[w] }
            }
            fun mask(bits: Int, move: (Int) -> Int): Int { var out = 0; for (i in 0 until 31) if (bits and (1 shl i) != 0) move(i).let { if (it < 31) out = out or (1 shl it) }; return out }
            p.stars = max(0, int("stars", 0)); p.lifetimeStars = max(0, int("lifetime", 0))
            perWorld("best", p.best); perWorld("furthest", p.furthest); perWorld("climbed", p.climbed)
            perWorld("bestNoBoost", p.bestNoBoost); p.noBoost = int("noBoost", 0) != 0
            ints("miniBest", p.miniBest); ints("miniBestNoBoost", p.miniBestNoBoost)
            for (i in 0 until MINIS) { p.miniBest[i] = max(0, p.miniBest[i]); p.miniBestNoBoost[i] = max(0, p.miniBestNoBoost[i]) }
            // (a save from before the levels: what was beaten then was what each mini-game now starts at, or for the hail level 1)
            if ("miniLevel" in map) ints("miniLevel", p.miniLevel) else for ((i, level) in listOf(0 to 7, 1 to 3, 2 to 1, 4 to 1)) if (p.miniBest[i] > 0) p.miniLevel[i] = level
            for (i in 0 until MINIS) p.miniLevel[i] = max(0, p.miniLevel[i])
            p.missionsDone = max(0, int("missionsDone", 0)); p.nextMission = max(SLOTS, int("nextMission", SLOTS))
            ints("slotIndex", p.slotIndex); ints("slotProgress", p.slotProgress)
            map["slotDone"]?.split(',')?.forEachIndexed { i, s -> if (i < SLOTS) p.slotDone[i] = s == "1" }
            for (i in 0 until SLOTS) if (p.slotIndex[i] < 0) p.slotIndex[i] = i
            ints("upgrades", p.upgrades)
            Upgrade.entries.forEach { p.upgrades[it.ordinal] = p.upgrades[it.ordinal].coerceIn(0, it.costs.size) }
            p.scarves = int("scarves", 1) or 1; p.scarf = int("scarf", 0).coerceIn(0, Shop.scarves.size - 1)
            p.jackets = int("jackets", 1) or 1; p.jacket = int("jacket", 0).coerceIn(0, Shop.jackets.size - 1)
            if (!p.owns(p.scarves, p.scarf)) p.scarf = 0
            if (!p.owns(p.jackets, p.jacket)) p.jacket = 0
            p.keepsakes = int("keepsakes", 0); p.worlds = int("worlds", 1) or 1
            p.world = int("world", 0)
            p.sights = max(0L, long("sights", 0))
            p.runs = int("runs", 0); p.totalClimb = int("totalClimb", 0)
            if (v < VERSION) {
                p.keepsakes = mask(p.keepsakes) { zoneFrom(v, it) }; p.worlds = mask(p.worlds) { worldFrom(v, it) }; p.world = worldFrom(v, p.world)
                // Metres were not kept for each world. Each has its best height at least; and with nothing but Earth open, all that was climbed was climbed there.
                for (w in 0 until WORLDS) p.climbed[w] = max(p.climbed[w], p.best[w])
                if (p.worlds == 1) p.climbed[0] = max(p.climbed[0], p.totalClimb)
                // Whoever has been up there, or beyond, has Space.
                if (p.worlds > 1 || p.furthest[0] >= Worlds.earth.zones.size) p.worlds = p.worlds or 2
            }
            for (w in 0 until WORLDS) p.climbed[w] = max(0, p.climbed[w])
            p.openClimbed()
            p.world = p.world.coerceIn(0, WORLDS - 1)
            if (!p.worldUnlocked(p.world)) p.world = 0
            p.dailyDay = long("dailyDay", -1); p.dailyBest = int("dailyBest", 0)
            p.streak = int("streak", 0); p.bestStreak = int("bestStreak", 0); p.streakDay = long("streakDay", -1)
            p.sound = int("sound", 1) != 0; p.music = int("music", 1) != 0; p.aim = int("aim", 0) != 0; p.tilt = int("tilt", 0) != 0
            p.lessMotion = int("lessMotion", AS_DEVICE).let { if (it == 0 || it == 1) it else AS_DEVICE }
            // a profile saved before the tutorial existed belongs to someone who already plays
            p.tutorial = int("tutorial", if (p.runs > 0 || p.best.any { it > 0 }) 1 else 0) != 0
            map["scores"]?.split(',')?.forEach { s ->
                val f = s.split(':')
                // four fields before the no-boost mode existed, five since
                if (f.size == 4 || f.size == 5) p.addScore(ScoreEntry(f[0].toIntOrNull() ?: 0, (f[1].toIntOrNull() ?: 0).let { worldFrom(v, it) }.coerceIn(0, WORLDS - 1), f[2].toLongOrNull() ?: 0, f[3] == "1", f.getOrNull(4) == "1"))
            }
            return p
        }
    }
}

// ---------------------------------------------------------------- progression

/** What a finished (or abandoned) run paid, for the summary card. */
class RunSummary(
    val score: Int, val bounces: Int, val pickups: Int,
    val starsCollected: Int, val multiplier: Double, val starsBanked: Int,
    val newBest: Boolean, val daily: Boolean, val streak: Int, val streakBonus: Int,
    val world: Int, val missionsCompleted: List<Mission>, val rankBefore: Int, val rankAfter: Int,
    val noBoost: Boolean = false,
    /** Worlds this run opened, by arriving there or by the metres it added. */
    val opened: List<Int> = emptyList(),
    /** The world the run was on its way to if that is not open yet, or -1. */
    val nextWorld: Int = -1,
    /** The best this run had to beat (the day's, the no-boost mode's or the world's own), as it was before the run; 0 if there was none. */
    val bestBefore: Int = 0,
    /** Every star the player has, with what this run paid. */
    val starsNow: Int = 0,
) {
    /** How many metres short of the best it ended, or 0. */
    val short: Int get() = max(0, bestBefore - score)
    /** Within a tenth of the best, and not past it. */
    val close: Boolean get() = !newBest && short > 0 && short * 10 <= bestBefore
    /** What the missions finished on the way paid, there and then. */
    val missionStars: Int get() = missionsCompleted.sumOf { it.reward }
}

/**
 * Connects runs to the [Profile]: builds each run's rules from what the player owns, follows the
 * run's events to advance missions, and banks the result when the run ends.
 */
class Progression(val profile: Profile) {
    var daily = false
        private set
    var day = 0L
        private set
    var world = 0
        private set
    /** True when the run being followed is in the hard mode, without the rescue boost. */
    var hard = false
        private set
    private var active = false
    private var rankAtStart = 1
    private var worldsAtStart = 1
    private val completed = ArrayList<Mission>()

    // per-run counters
    private var runPerfects = 0
    private var runPickups = 0
    private var powerBeds = 0
    private var noBoost = 0
    private var clean = 0
    private var maxDepth = 0

    /**
     * The best height that counts for the run being set up: the day's best for a daily, else the
     * world's, which the no-boost mode keeps separately.
     */
    fun bestFor(world: Int, daily: Boolean, day: Long, noBoost: Boolean = false): Int = when {
        daily -> if (profile.dailyDay == day) profile.dailyBest else 0
        noBoost -> profile.bestNoBoost[world]
        else -> profile.best[world]
    }

    /** The most zones a head start may skip in [world], and what skipping [zones] costs. */
    fun maxHeadStart(world: Int): Int = profile.furthest[world]
    fun headStartCost(zones: Int): Int = zones * Shop.HEAD_START_PER_ZONE

    /**
     * The rules for the next run. [headStart] is how many zones to skip (paid for by [begin]);
     * a daily run uses the day's seed and world and allows no head start. [noBoost] is the hard mode.
     */
    fun configFor(base: Config, world: Int, daily: Boolean, day: Long, headStart: Int, noBoost: Boolean = false): Config {
        val p = profile
        val w = if (daily) Daily.world(day) else world
        val zones = if (daily) 0 else headStart.coerceIn(0, maxHeadStart(w))
        val startLevel = if (zones == 0) 0 else Run(base.copy(startWorld = w)).slotStartLevel(zones)
        return base.copy(
            seed = if (daily) Daily.seed(day) else base.seed,
            startWorld = w,
            startLevel = startLevel,
            boost = !noBoost,
            dashCap = base.dashCap + p.upgrade(Upgrade.Dash),
            balloonVy = base.balloonVy - 110.0 * p.upgrade(Upgrade.Balloon),
            springChargesPerPickup = base.springChargesPerPickup + p.upgrade(Upgrade.Springs),
            springChargeCap = base.springChargeCap + p.upgrade(Upgrade.Springs),
            starRadius = base.starRadius + 14.0 * p.upgrade(Upgrade.Magnet),
            bestToBeat = bestFor(w, daily, day, noBoost),
            keepsakesOwned = p.keepsakes,
            tempo = PACE,
        )
    }

    /** Call when a run starts. Returns false (and starts nothing) if the head start cannot be paid for. */
    fun begin(cfg: Config, daily: Boolean, day: Long, headStart: Int): Boolean {
        if (headStart > 0 && cfg.startLevel > 0 && !profile.spend(headStartCost(headStart))) return false
        this.daily = daily; this.day = day; world = cfg.startWorld; hard = !cfg.boost
        active = true
        rankAtStart = profile.rank
        worldsAtStart = profile.worlds
        completed.clear()
        runPerfects = 0; runPickups = 0; powerBeds = 0; noBoost = 0; clean = 0; maxDepth = 0
        for (s in 0 until Profile.SLOTS) if (!profile.slotDone[s] && profile.mission(s).kind.perRun) profile.slotProgress[s] = 0
        return true
    }

    private fun set(kind: MissionKind, value: Int, out: MutableList<Mission>?) {
        for (s in 0 until Profile.SLOTS) {
            if (profile.slotDone[s]) continue
            val m = profile.mission(s)
            if (m.kind != kind) continue
            if (value > profile.slotProgress[s]) profile.slotProgress[s] = min(value, m.target)
            if (profile.slotProgress[s] >= m.target) finish(s, m, out)
        }
    }

    private fun add(kind: MissionKind, amount: Int, out: MutableList<Mission>?) {
        for (s in 0 until Profile.SLOTS) {
            if (profile.slotDone[s]) continue
            val m = profile.mission(s)
            if (m.kind != kind) continue
            profile.slotProgress[s] = min(m.target, profile.slotProgress[s] + amount)
            if (profile.slotProgress[s] >= m.target) finish(s, m, out)
        }
    }

    private fun finish(slot: Int, m: Mission, out: MutableList<Mission>?) {
        profile.slotDone[slot] = true
        profile.missionsDone++
        profile.stars += m.reward
        profile.lifetimeStars += m.reward
        completed += m
        out?.add(m)
    }

    /**
     * Follows one frame's events. Missions that finish are appended to [done] (for a toast); their
     * reward is banked at once. Call [poll] too, for progress that has no event.
     */
    fun onEvents(events: List<GameEvent>, run: Run, done: MutableList<Mission>? = null) {
        if (!active) return
        for (e in events) when (e) {
            is GameEvent.Landed -> {
                if (maxDepth > 0) set(MissionKind.Recover, maxDepth, done)
                maxDepth = 0
                noBoost++; set(MissionKind.NoBoost, noBoost, done)
                clean = if (e.newHigh) clean + 1 else 0
                set(MissionKind.CleanClimb, clean, done)
                if (e.perfect) { runPerfects++; set(MissionKind.RunPerfects, runPerfects, done); set(MissionKind.PerfectChain, e.combo, done) }
                if (e.bedType == BedType.Power) { powerBeds++; set(MissionKind.PowerBeds, powerBeds, done) }
                if (e.stars > 0) add(MissionKind.TotalStars, e.stars, done)
            }
            is GameEvent.Rescue -> noBoost = 0
            is GameEvent.Dash -> add(MissionKind.Dashes, 1, done)
            is GameEvent.Pickup -> { runPickups++; set(MissionKind.RunPickups, runPickups, done) }
            is GameEvent.BalloonSaved -> add(MissionKind.BalloonSaves, 1, done)
            is GameEvent.Bumped -> add(MissionKind.BalloonBounces, 1, done)
            is GameEvent.Star -> {
                add(MissionKind.TotalStars, e.value, done)
            }
            is GameEvent.BestPassed -> add(MissionKind.TotalStars, e.stars, done)
            is GameEvent.Zone -> {
                add(MissionKind.Gates, 1, done)
                add(MissionKind.TotalStars, e.stars, done)
                if (e.newWorld) profile.worlds = profile.worlds or (1 shl e.world)
            }
            is GameEvent.Keepsake -> profile.keepsakes = profile.keepsakes or (1 shl e.zone)
            else -> {}
        }
        poll(run, done)
    }

    /** Progress read straight from the run: height, star count and how far she has fallen. */
    fun poll(run: Run, done: MutableList<Mission>? = null) {
        if (!active) return
        maxDepth = max(maxDepth, run.fallDepth)
        set(MissionKind.Altitude, run.score, done)
        set(MissionKind.RunStars, run.starCount, done)
    }

    /**
     * Banks a run that ended or was abandoned: stars times the rank multiplier, bests, scores, the
     * daily streak, and fresh missions for the slots that were finished. Returns null if no run was active.
     */
    fun end(run: Run): RunSummary? {
        if (!active) return null
        active = false
        val p = profile
        val score = run.score
        val mult = p.multiplier
        val bestBefore = bestFor(world, daily, day, hard)
        var banked = jsRound(run.starCount * mult)
        add(MissionKind.TotalClimb, score, null)

        var newBest = false
        var streakBonus = 0
        if (daily) {
            if (p.dailyDay != day) { p.dailyDay = day; p.dailyBest = 0 }
            if (score > p.dailyBest) { newBest = p.dailyBest > 0 || score > 0; p.dailyBest = score }
            if (p.streakDay != day) {
                p.streak = if (p.streakDay == day - 1) p.streak + 1 else 1
                p.streakDay = day
                p.bestStreak = max(p.bestStreak, p.streak)
                streakBonus = 10 * min(p.streak, 7)
                banked += streakBonus
            }
        } else {
            // a no-boost run has its own best, and still counts for the ordinary one if it beats that too
            if (hard && score > p.bestNoBoost[world]) { p.bestNoBoost[world] = score; newBest = true }
            if (score > p.best[world]) { p.best[world] = score; if (!hard) newBest = true }
        }
        p.furthest[world] = max(p.furthest[world], run.zoneSlot(run.topLevel))
        p.stars += banked
        p.lifetimeStars += banked
        p.runs++
        p.totalClimb += score
        // every metre counts toward the world after the one it was climbed in (those a head start skipped do not)
        var last = world
        var from = jsRound(run.cfg.startLevel * run.cfg.gap / run.cfg.unitsPerMeter)
        while (from < score) {
            val slot = (from / run.cfg.zoneLengthMeters).toInt()
            val to = min(score, ((slot + 1) * run.cfg.zoneLengthMeters).toInt())
            last = run.worldOfZone(run.zoneIdOfSlot(slot))
            p.climbed[last] += to - from
            from = to
        }
        p.openClimbed()
        p.addScore(ScoreEntry(score, world, day, daily, hard))

        val finished = completed.toList()
        for (s in 0 until Profile.SLOTS) if (p.slotDone[s]) {
            p.slotIndex[s] = p.nextMission++
            p.slotProgress[s] = 0
            p.slotDone[s] = false
        }
        return RunSummary(
            score, run.bounces, run.pickups, run.starCount, mult, banked, newBest, daily, p.streak, streakBonus,
            world, finished, rankAtStart, p.rank, hard,
            opened = (1 until Profile.WORLDS).filter { p.worldUnlocked(it) && worldsAtStart and (1 shl it) == 0 },
            nextWorld = if (last + 1 < Profile.WORLDS && !p.worldUnlocked(last + 1)) last + 1 else -1,
            bestBefore = bestBefore, starsNow = p.stars,
        )
    }

    private companion object {
        /** "Right after dashing" means within three quarters of a second (at 120 steps a second). */
    }
}
