package app.skybounce

import app.skybounce.core.Profile
import app.skybounce.core.Shop
import app.skybounce.core.Worlds
import app.skybounce.game.Catalog
import app.skybounce.game.Sights
import app.skybounce.platform.dashBoardKey
import app.skybounce.platform.dashGhostKey
import app.skybounce.render.SKY_KEYS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What is listed by world or by zone has a line for every one of them, in the same order. */
class WorldListsTest {
    private val zones = Worlds.all.sumOf { it.zones.size }

    @Test fun everyWorldAndZoneHasItsLine() {
        assertEquals(Profile.WORLDS, Worlds.all.size)
        assertEquals(Profile.WORLDS, Catalog.worlds.size)
        assertEquals(Profile.WORLDS, Shop.worldCosts.size)
        assertEquals(zones, SKY_KEYS.size)
        assertEquals(zones, Catalog.keepsakes.size)
        assertEquals(zones, Sights.zones.size)
        assertTrue(Sights.zones.all { it.distinct().size >= Sights.AT_ONCE })
        // the first sky of each world, as a check that the lists are in step
        assertEquals(listOf("lowlands", "aurora", "luna1", "mars1", "storm1", "frost1"), Worlds.all.indices.map { w -> SKY_KEYS[Worlds.all.take(w).sumOf { it.zones.size }] })
    }

    /** Boards made before Space came between Earth and the Moon stay with the worlds they were made in. */
    @Test fun theDashsBoardsStayWithTheirWorlds() {
        assertEquals(listOf("", "-5", "-1", "-2", "-3", "-4"), Worlds.all.indices.map { dashBoardKey(it).removePrefix("skybounce-dash4-board") })
        assertEquals(listOf("", "-5", "-1", "-2", "-3", "-4"), Worlds.all.indices.map { dashGhostKey(it).removePrefix("skybounce-dash4-ghost") })
    }
}
