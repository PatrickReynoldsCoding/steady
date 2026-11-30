package com.patrickreynolds.steady

import com.patrickreynolds.steady.Today.Icon
import com.patrickreynolds.steady.Today.Mark
import com.patrickreynolds.steady.Today.Target
import com.patrickreynolds.steady.analysis.Rating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TodayTest {
    private val today = LocalDate.of(2026, 11, 20)
    private val yesterday = today.minusDays(1)

    private fun next(hour: Int, done: Boolean, ratings: Map<LocalDate, Rating>, checkIn: CheckIns.CheckIn? = null, update: String? = null) =
        Today.next(today, hour, done, ratings, hasAnyData = true, checkIn = checkIn, updateVersion = update)

    @Test fun morningShowsTheReading() {
        val n = next(7, false, mapOf(yesterday to Rating.OKAY))
        assertEquals(Icon.READING, n.icon)
        assertEquals("Morning reading", n.title)
        assertNull(n.detail)
        assertTrue(n.urgent)
        assertEquals(Target.READING, n.target)
        assertEquals(Mark.OPEN, n.reading)
    }

    @Test fun missedYesterdayComesAfterTheReading() {
        assertEquals("Then rate yesterday", next(7, false, emptyMap()).detail)
        val n = next(9, true, emptyMap())
        assertEquals("Rate yesterday", n.title)
        assertEquals(Target.RATING, n.target)
    }

    @Test fun eveningAsksAboutToday() {
        val n = next(20, true, mapOf(yesterday to Rating.GOOD))
        assertEquals(Icon.RATING, n.icon)
        assertEquals("Rate today", n.title)
        assertEquals(Mark.DONE, n.reading)
    }

    @Test fun afterNoonAMissingReadingIsFine() {
        val n = next(13, false, mapOf(yesterday to Rating.GOOD))
        assertEquals(Mark.SKIPPED, n.reading)
        assertFalse(n.urgent)
        assertEquals("No reading today. Rate this evening.", n.detail)
        assertEquals("No reading today. That's fine.", next(20, false, mapOf(yesterday to Rating.GOOD)).detail)
    }

    @Test fun ratedTodayIsAllDone() {
        val n = next(21, true, mapOf(today to Rating.CRASH))
        assertEquals("All done", n.title)
        assertEquals("Today: Crash", n.detail)
        assertEquals(Mark.DONE, n.rating)
        assertFalse(n.urgent)
    }

    @Test fun checkInTakesTheTitleWhenNothingElseIsDue() {
        val c = CheckIns.ALL[0]
        val n = next(13, true, mapOf(yesterday to Rating.GOOD), c, "0.4.0")
        assertEquals(Icon.ALERT, n.icon)
        assertEquals("Check-in 1 is due", n.title)
        assertNull(n.badge)
        assertEquals("Update ready: 0.4.0", next(13, true, mapOf(yesterday to Rating.GOOD), null, "0.4.0").title)
    }

    @Test fun checkInIsABadgeWhileSomethingIsDue() {
        val n = next(7, false, mapOf(yesterday to Rating.GOOD), CheckIns.ALL[0])
        assertEquals("Morning reading", n.title)
        assertEquals("Check-in", n.badge)
    }

    @Test fun noDataNoYesterdayQuestion() {
        assertEquals(null, Today.askDate(today, 9, emptyMap(), hasAnyData = false))
    }
}
