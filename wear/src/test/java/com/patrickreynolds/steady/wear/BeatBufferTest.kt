package com.patrickreynolds.steady.wear

import com.patrickreynolds.steady.wear.sensor.BeatEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BeatBufferTest {
    @Test fun handsBackABatchOnceAMinute() {
        val b = BeatBuffer()
        assertNull(b.add(BeatEvent.Beats(0, 60, listOf(1000), listOf(0))))
        assertNull(b.add(BeatEvent.Beats(30_000, 61, listOf(990, 980), listOf(0, -1))))
        val batch = b.add(BeatEvent.Beats(60_000, 62, listOf(970), listOf(0)))!!
        assertEquals(listOf(1000, 990, 980, 970), batch.map { it.ibiMs })
        assertEquals(listOf(0, 0, -1, 0), batch.map { it.status })
        assertEquals(emptyList<BeatLine>(), b.drain())
    }

    @Test fun dropsPaddingAndMissingStatus() {
        val b = BeatBuffer()
        b.add(BeatEvent.Beats(0, 60, listOf(0, 1000, 950), listOf(0, 0)))
        assertEquals(listOf(BeatLine(0, 60, 1000, 0), BeatLine(0, 60, 950, BeatBuffer.NO_STATUS)), b.drain())
    }

    @Test fun nextBatchTimesFromItsOwnStart() {
        val b = BeatBuffer()
        b.add(BeatEvent.Beats(0, 60, listOf(1000), listOf(0)))
        b.add(BeatEvent.Beats(60_000, 60, listOf(1000), listOf(0)))
        assertNull(b.add(BeatEvent.Beats(90_000, 60, listOf(1000), listOf(0))))
    }
}
