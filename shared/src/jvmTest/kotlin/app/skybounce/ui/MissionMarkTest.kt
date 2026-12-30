package app.skybounce.ui

import app.skybounce.core.MissionKind
import app.skybounce.core.Profile
import kotlin.test.Test
import kotlin.test.assertEquals

/** The mark on the card at the end of a run: only on a mission of one run that was begun and not finished. */
class MissionMarkTest {
    @Test fun onlyABegunMissionOfOneRunStartsOver() {
        val p = Profile()
        fun marked(kind: MissionKind, progress: Int, done: Boolean = false): Boolean {
            p.slotIndex[0] = kind.ordinal; p.slotProgress[0] = progress; p.slotDone[0] = done
            return startsOver(p, 0)
        }
        for (kind in MissionKind.entries) {
            assertEquals(kind.perRun, marked(kind, 1), "$kind, begun")
            assertEquals(false, marked(kind, 0), "$kind, not begun")
            assertEquals(false, marked(kind, 1, done = true), "$kind, finished")
        }
    }
}
