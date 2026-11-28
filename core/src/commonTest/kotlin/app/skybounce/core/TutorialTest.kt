package app.skybounce.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TutorialTest {
    private fun landed(newHigh: Boolean = false, perfect: Boolean = false) =
        GameEvent.Landed(1, BedType.Normal, 0.0, 0.0, 0.0, perfect, if (perfect) 1 else 0, false, 565.0, 300.0, newHigh)

    @Test fun eachStepIsPassedByDoingIt() {
        val t = Tutorial()
        assertEquals(TutorialStep.Steer, t.step)
        assertEquals(3, t.goal)
        // landing again on the same trampoline teaches nothing about steering
        assertFalse(t.onEvents(listOf(landed())))
        assertEquals(0, t.progress)
        assertFalse(t.onEvents(listOf(landed(newHigh = true), landed(newHigh = true))))
        assertEquals(2, t.progress)
        assertTrue(t.onEvents(listOf(landed(newHigh = true))))
        assertEquals(TutorialStep.Perfect, t.step)
        assertEquals(0, t.progress)

        // boosting or dashing early does not skip ahead
        assertFalse(t.onEvents(listOf(GameEvent.Rescue(0.0, 0.0), GameEvent.Dash(1, 0.0, 0.0))))
        assertTrue(t.onEvents(listOf(landed(perfect = true))))
        assertEquals(TutorialStep.Boost, t.step)
        assertFalse(t.onEvents(listOf(landed(perfect = true), GameEvent.Dash(1, 0.0, 0.0))))
        assertTrue(t.onEvents(listOf(GameEvent.Rescue(0.0, 0.0))))
        assertEquals(TutorialStep.Dash, t.step)
        assertTrue(t.onEvents(listOf(GameEvent.Dash(-1, 0.0, 0.0))))
        assertEquals(TutorialStep.Fall, t.step)

        // the last step only explains: it waits for the player
        assertFalse(t.onEvents(listOf(landed(newHigh = true, perfect = true), GameEvent.Rescue(0.0, 0.0), GameEvent.Dash(1, 0.0, 0.0))))
        assertFalse(t.done)
        t.next()
        assertTrue(t.done)
        t.next()
        assertEquals(TutorialStep.Done, t.step)
    }

    @Test fun nobodyIsStuckOnThePerfectLanding() {
        val t = Tutorial()
        repeat(3) { t.next() }
        assertEquals(TutorialStep.Dash, t.step)
        val u = Tutorial()
        u.next()
        repeat(Tutorial.PERFECT_PATIENCE - 1) { assertFalse(u.onEvents(listOf(landed()))) }
        assertTrue(u.onEvents(listOf(landed())), "after a dozen tries the step passes anyway")
        assertEquals(TutorialStep.Boost, u.step)
    }

    @Test fun stepTimeRestartsWithEachStep() {
        val t = Tutorial()
        t.update(1.5)
        assertEquals(1.5, t.stepTime)
        t.next()
        assertEquals(0.0, t.stepTime)
    }

    @Test fun thePracticeSkyIsGentleAndCannotBeLost() {
        val run = Run(Tutorial.config())
        run.start()
        for (i in run.cfg.initialBeds until 120) run.generateBed(i)
        val beds = run.platforms
        assertTrue(beds.all { it.type == BedType.Normal && it.pickup == null && !it.ghost && it.a == 0.0 }, "plain, level trampolines only")
        assertTrue(beds.drop(1).all { it.w == 215.0 } && beds.first().w == 250.0)
        assertTrue(beds.zipWithNext().all { (a, b) -> kotlin.math.abs(b.x - a.x) <= 105.0 + 1e-9 }, "each is within easy reach of the last")
        assertTrue(run.stars.isEmpty() && run.balloons.isEmpty() && run.hoops.isEmpty())
        assertEquals(0, run.zoneSlot(119))
        // the test pilot climbs it without trouble, and no gate, pickup or set piece turns up
        val events = mutableListOf<GameEvent>()
        for (n in 0 until 120 * 40) run.step(autopilot(run, n), run.cfg.fixedStep, events)
        assertEquals(RunStatus.Playing, run.status)
        assertTrue(run.topLevel > 25, "climbed to ${run.topLevel}")
        assertTrue(events.none { it is GameEvent.Zone || it is GameEvent.Pickup || it is GameEvent.SetPieceEntered || it is GameEvent.Keepsake || it is GameEvent.BestPassed })
        // a fall of five levels does not end it
        run.player.x = 20.0; run.player.y = -(run.topLevel - 6) * run.cfg.gap; run.player.vx = 0.0; run.player.vy = 200.0
        run.step(StepInput(), run.cfg.fixedStep, events)
        assertEquals(RunStatus.Playing, run.status)
    }
}
