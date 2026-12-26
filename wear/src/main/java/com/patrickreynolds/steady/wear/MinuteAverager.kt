package com.patrickreynolds.steady.wear

import kotlin.math.roundToInt

/** One minute of heart rate, for the all-day record. [startMs] is the start of the minute. */
data class MinuteSummary(val startMs: Long, val meanBpm: Int, val maxBpm: Int, val readings: Int)

/**
 * Squeezes about one reading a second down to one line a minute. Feed readings in time order;
 * a reading in a new minute hands back the finished one before it.
 */
class MinuteAverager {
    private var minuteStart: Long? = null
    private var sum = 0L
    private var max = 0
    private var count = 0

    fun add(atMs: Long, bpm: Int): MinuteSummary? {
        val start = atMs - Math.floorMod(atMs, MINUTE_MS)
        val current = minuteStart
        if (current != null && start < current) return null       // late reading: drop it
        val finished = if (current != null && start > current) flush() else null
        minuteStart = start
        sum += bpm
        max = maxOf(max, bpm)
        count++
        return finished
    }

    /** The minute in progress, if any, and start afresh. Call when monitoring stops. */
    fun flush(): MinuteSummary? {
        val start = minuteStart ?: return null
        val summary = MinuteSummary(start, (sum.toDouble() / count).roundToInt(), max, count)
        minuteStart = null
        sum = 0; max = 0; count = 0
        return summary
    }
}
