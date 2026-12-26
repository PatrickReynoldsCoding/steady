package com.patrickreynolds.steady.wear.sensor

import com.patrickreynolds.steady.wear.CeilingWatch
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoHeartRateSourceTest {
    @Test fun demoBuzzesOncePerLoop() {
        val w = CeilingWatch()
        val loops = 3
        val buzzes = (0 until DemoHeartRateSource.LOOP_SECONDS * loops).filter { s ->
            w.onReading(s * 1000, DemoHeartRateSource.bpmAt(s), 12 * 60).buzz
        }
        assertEquals(loops, buzzes.size)
        // Each buzz comes 2 minutes after the climb crosses the ceiling, in the same place each loop.
        assertEquals(1, buzzes.map { it % DemoHeartRateSource.LOOP_SECONDS }.distinct().size)
    }

    @Test fun flowStampsReadingsWithTheClock() = runBlocking {
        var t = 1_000_000L
        val source = DemoHeartRateSource(clock = { t.also { t += 1000 } }, tickMs = 0)
        val readings = source.events().filterIsInstance<HeartRateEvent.Reading>().take(5).toList()
        assertEquals(5, readings.size)
        assertTrue(readings.zipWithNext().all { (a, b) -> b.atMs > a.atMs })
        assertTrue(readings.all { it.bpm in 60..90 })   // the loop starts at rest
    }
}
