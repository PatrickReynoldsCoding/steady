package com.patrickreynolds.steady.wear.sensor

import kotlinx.coroutines.flow.Flow

sealed interface BeatEvent {
    /**
     * One sensor report: heart rate and the beat-to-beat intervals since the last report.
     * [ibiMs] and [status] line up. Status 0 is a clean beat; anything else the sensor flagged
     * (movement, poor contact). Kept raw, so the analysis can decide what to trust.
     */
    data class Beats(val atMs: Long, val bpm: Int, val ibiMs: List<Int>, val status: List<Int>) : BeatEvent
    data class Failed(val message: String) : BeatEvent
}

/** Something that streams beat-to-beat intervals while collected. Collection stops = sensor off. */
fun interface BeatSource {
    fun events(): Flow<BeatEvent>
}
