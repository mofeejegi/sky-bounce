package app.skybounce.ui

import app.skybounce.core.Dash
import app.skybounce.core.DashPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the Dash's result card says to somebody whose turn has just ended. */
class DashWordsTest {
    @Test fun aHigherClimbIsNeverPraisedLess() {
        assertEquals("Great score!", DashWords.praise(1110))
        assertTrue(1110 >= DashWords.GREAT, "and there is confetti for it")
        // each word is used for one stretch of heights and does not come back
        val said = (0..2500).map { DashWords.praise(it) }
        val stretches = said.zipWithNext().count { (a, b) -> a != b } + 1
        assertEquals(said.distinct().size, stretches)
        assertTrue(said.none { it.isBlank() })
    }

    @Test fun everyPartOfTheCourseHasItsWords() {
        assertEquals(DashPlace.entries.size, DashPlace.entries.map { DashWords.sticker(it) }.distinct().size)
        assertEquals(DashPlace.entries.size, DashPlace.entries.map { DashWords.ended(it, -1) }.distinct().size)
        assertEquals("Flattened by the rock with 12 s left.", DashWords.ended(DashPlace.Seesaw, 12))
        assertEquals("Time ran out at the seesaw.", DashWords.ended(DashPlace.Seesaw, -1))
        assertEquals("Time ran out after the hail hit you.", DashWords.ended(DashPlace.Hail, -1))
        assertEquals("Caught by the Keeper with 0 s left.", DashWords.ended(DashPlace.Keeper, 0))
    }

    @Test fun thereIsAlwaysSomethingToTryFor() {
        val (place, at) = Dash.SIGHTS.first { it.first == DashPlace.Seesaw }
        assertEquals(DashPlace.Seesaw, place)
        assertEquals("So close! Only 20 m to the seesaw.", DashWords.ahead(at - 20))
        assertEquals("You climbed the whole course!", DashWords.ahead(Dash.TOP))
        for (score in 0..2500) DashWords.ahead(score).let { assertTrue(it.isNotBlank() && " 0 m" !in it && "-" !in it, "$score m: $it") }
    }
}
