package com.patrickreynolds.steady.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MinuteAveragerTest {
    @Test fun oneLinePerMinute() {
        val m = MinuteAverager()
        assertNull(m.add(0, 70))
        assertNull(m.add(30_000, 80))
        assertNull(m.add(59_999, 90))
        assertEquals(MinuteSummary(0, 80, 90, 3), m.add(60_000, 100))
        assertEquals(MinuteSummary(60_000, 100, 100, 1), m.flush())
        assertNull(m.flush())
    }

    @Test fun skippedMinutesAreJustMissing() {
        val m = MinuteAverager()
        m.add(10_000, 70)
        assertEquals(0L, m.add(5 * MINUTE_MS, 75)!!.startMs)
        assertEquals(5 * MINUTE_MS, m.flush()!!.startMs)
    }

    @Test fun lateReadingIsDropped() {
        val m = MinuteAverager()
        m.add(70_000, 70)
        assertNull(m.add(10_000, 200))
        assertEquals(MinuteSummary(60_000, 70, 70, 1), m.flush())
    }
}
