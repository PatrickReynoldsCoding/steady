package com.patrickreynolds.steady.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CeilingWatchTest {
    private val noon = 12 * 60
    private val night = 2 * 60

    /** Feeds one reading a second from [fromS] (inclusive) to [toS] (exclusive). Returns the buzz times. */
    private fun CeilingWatch.feed(fromS: Int, toS: Int, bpm: Int, minuteOfDay: Int = noon, stepS: Int = 1): List<Int> =
        (fromS until toS step stepS).filter { s -> onReading(s * 1000L, bpm, minuteOfDay).buzz }

    @Test fun overForTwoMinutesBuzzesOnce() {
        val w = CeilingWatch()
        assertEquals(emptyList<Int>(), w.feed(0, 60, 80))
        val buzzes = w.feed(60, 600, 115)
        assertEquals(listOf(180), buzzes)               // exactly 2 minutes after going over
        assertEquals(HrState.OVER, w.stateAt(599_000))
    }

    @Test fun shortRiseLikeStandingUpDoesNotBuzz() {
        val w = CeilingWatch()
        w.feed(0, 60, 80)
        assertEquals(emptyList<Int>(), w.feed(60, 150, 118))   // 90 s over
        assertEquals(HrState.HIGH, w.stateAt(149_000))
        w.feed(150, 200, 85)
        assertEquals(emptyList<Int>(), w.feed(200, 290, 118))  // another 90 s: the timer started again
    }

    @Test fun atTheCeilingIsNotOver() {
        val w = CeilingWatch()
        assertEquals(emptyList<Int>(), w.feed(0, 600, 100))
        assertEquals(HrState.BELOW, w.stateAt(599_000))
    }

    @Test fun rearmsOnlyAfterFiveCalmMinutes() {
        val w = CeilingWatch()
        assertEquals(listOf(120), w.feed(0, 200, 115))
        w.feed(200, 400, 80)                              // calm for 200 s: not enough
        assertEquals(emptyList<Int>(), w.feed(400, 600, 115))
        w.feed(600, 901, 80)                              // calm for 300 s: re-armed
        assertEquals(listOf(1021), w.feed(901, 1100, 115))
    }

    @Test fun hoveringJustUnderTheCeilingDoesNotRearm() {
        val w = CeilingWatch()
        assertEquals(listOf(120), w.feed(0, 200, 115))
        w.feed(200, 1000, 97)                             // under 100 but not under 95
        assertEquals(emptyList<Int>(), w.feed(1000, 1200, 115))
    }

    @Test fun quietHoursDoNotBuzzButStillCount() {
        val w = CeilingWatch()
        val buzzes = w.feed(0, 300, 115, minuteOfDay = night)
        assertEquals(emptyList<Int>(), buzzes)
        assertEquals(HrState.OVER, w.stateAt(299_000))
        assertTrue(w.onReading(300_000, 115, night).quiet)
        // Still over when quiet hours end: same episode, so no buzz now.
        assertEquals(emptyList<Int>(), w.feed(301, 600, 115, minuteOfDay = 9 * 60))
    }

    @Test fun quietHoursCanBeOff() {
        val w = CeilingWatch(CeilingRules(quietHours = null))
        assertEquals(listOf(120), w.feed(0, 200, 115, minuteOfDay = night))
    }

    @Test fun gapInDataRestartsTheTimer() {
        val w = CeilingWatch()
        w.feed(0, 90, 115)                                // 90 s over
        // 60 s with no data (watch off the wrist), then over again: counts from the return.
        assertEquals(listOf(270), w.feed(150, 400, 115))
    }

    @Test fun smallGapsDoNotBreakARun() {
        val w = CeilingWatch()
        // A reading every 20 s (some watches only send changed values) still counts as a run.
        assertEquals(listOf(120), w.feed(0, 300, 115, stepS = 20))
    }

    @Test fun gapAlsoRestartsTheCalmTimer() {
        val w = CeilingWatch()
        assertEquals(listOf(120), w.feed(0, 200, 115))
        w.feed(200, 400, 80)                              // 200 s calm
        w.feed(460, 600, 80)                              // gap, then 140 s calm: not 5 minutes in a row
        assertEquals(emptyList<Int>(), w.feed(600, 800, 115))
    }

    @Test fun noReadingOnceReadingsStop() {
        val w = CeilingWatch()
        assertEquals(HrState.NO_READING, w.stateAt(0))
        w.feed(0, 10, 80)
        assertEquals(HrState.BELOW, w.stateAt(20_000))
        assertEquals(HrState.NO_READING, w.stateAt(60_000))
    }

    @Test fun lateAndNonsenseReadingsAreIgnored() {
        val w = CeilingWatch()
        w.feed(0, 100, 115)
        assertFalse(w.onReading(50_000, 80, noon).buzz)   // out of order: ignored
        w.onReading(100_000, 0, noon)                    // no pulse: ignored, run continues
        assertEquals(listOf(120), w.feed(101, 200, 115))
    }

    @Test fun ceilingCanChangeWhileRunning() {
        val w = CeilingWatch()
        w.feed(0, 60, 110)
        w.rules = w.rules.copy(ceiling = 120)
        assertEquals(HrState.BELOW, w.onReading(60_000, 110, noon).state)
    }

    @Test fun quietHoursAcrossMidnight() {
        val q = QuietHours(22 * 60, 8 * 60)
        assertTrue(q.contains(23 * 60))
        assertTrue(q.contains(0))
        assertTrue(q.contains(7 * 60 + 59))
        assertFalse(q.contains(8 * 60))
        assertFalse(q.contains(21 * 60 + 59))
        assertFalse(QuietHours(60, 60).contains(60))
        assertTrue(QuietHours(13 * 60, 14 * 60).contains(13 * 60 + 30))
    }
}
