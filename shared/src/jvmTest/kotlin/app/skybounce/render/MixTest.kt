package app.skybounce.render

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MixTest {
    @Test
    fun aRememberedMixIsTheOneComposeGives() {
        val dice = Random(7)
        val colours = List(12) { Color(dice.nextFloat(), dice.nextFloat(), dice.nextFloat(), dice.nextFloat()) }
        // (more mixes than there is room for, each asked for many times over, so they push each other out)
        repeat(20_000) {
            val a = colours.random(dice); val b = colours.random(dice); val k = dice.nextInt(0, 21) / 20f
            assertEquals(lerp(a, b, k), mix(a, b, k))
        }
    }

    @Test
    fun whatIsKeptGivesWayOnceItIsLongestOutOfUse() {
        val kept = Kept<String>(3)
        kept.keep(1L, 0f, "one"); kept.keep(2L, 0f, "two"); kept.keep(2L, 0.5f, "two and a half")
        assertEquals("one", kept.find(1L, 0f))
        kept.keep(3L, 0f, "three")
        assertNull(kept.find(2L, 0f))
        assertEquals(listOf("one", "two and a half", "three"), listOf(kept.find(1L, 0f), kept.find(2L, 0.5f), kept.find(3L, 0f)))
    }
}
