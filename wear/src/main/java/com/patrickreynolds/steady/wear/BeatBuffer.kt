package com.patrickreynolds.steady.wear

import com.patrickreynolds.steady.wear.sensor.BeatEvent

/** One beat-to-beat interval, as written to heart/beats-<date>.csv. */
data class BeatLine(val atMs: Long, val bpm: Int, val ibiMs: Int, val status: Int)

/**
 * Holds beats in memory and hands them back about once a minute, so the file is written in
 * batches rather than once a second. Intervals of 0 or less are padding from the sensor: dropped.
 */
class BeatBuffer(private val everyMs: Long = MINUTE_MS) {
    private val lines = mutableListOf<BeatLine>()
    private var firstMs: Long? = null

    /** The batch to write, once [everyMs] has passed since the batch began; otherwise null. */
    fun add(beats: BeatEvent.Beats): List<BeatLine>? {
        beats.ibiMs.forEachIndexed { i, ibi ->
            if (ibi > 0) lines += BeatLine(beats.atMs, beats.bpm, ibi, beats.status.getOrElse(i) { NO_STATUS })
        }
        val first = firstMs ?: beats.atMs.also { firstMs = it }
        return if (beats.atMs - first >= everyMs) drain() else null
    }

    companion object {
        /** The sensor sent fewer statuses than intervals: not known to be clean. */
        const val NO_STATUS = -99
    }

    /** Everything held, and start afresh. Call when recording stops. */
    fun drain(): List<BeatLine> {
        val out = lines.toList()
        lines.clear()
        firstMs = null
        return out
    }
}
