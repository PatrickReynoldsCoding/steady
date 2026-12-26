package com.patrickreynolds.steady.wear.sensor

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

sealed interface HeartRateEvent {
    /** One heart-rate reading. [atMs] is when it was measured (epoch ms), not when it arrived. */
    data class Reading(val bpm: Int, val atMs: Long) : HeartRateEvent
    /** The sensor is warming up or looking for a pulse. */
    data object Searching : HeartRateEvent
    data object OffWrist : HeartRateEvent
    data class Failed(val message: String) : HeartRateEvent
}

/** Something that streams heart rate while collected. Collection stops = sensor off. */
fun interface HeartRateSource {
    fun events(): Flow<HeartRateEvent>
}

/**
 * A pretend wrist, for trying the watch app without wearing it (and for tests). A 10-minute loop:
 * resting about 72, then a climb to about 115 that lasts 3½ minutes (enough for one buzz at a
 * ceiling of 100), then back to rest long enough to re-arm.
 */
class DemoHeartRateSource(
    private val clock: () -> Long = System::currentTimeMillis,
    private val tickMs: Long = 1_000,
) : HeartRateSource {
    override fun events(): Flow<HeartRateEvent> = flow {
        emit(HeartRateEvent.Searching)
        delay(tickMs)
        val start = clock()
        while (true) {
            val now = clock()
            emit(HeartRateEvent.Reading(bpmAt((now - start) / 1000), now))
            delay(tickMs)
        }
    }

    companion object {
        const val LOOP_SECONDS = 600L

        /** Heart rate [second] seconds into the demo. Deterministic, so tests can replay it. */
        fun bpmAt(second: Long): Int {
            val s = second % LOOP_SECONDS
            val base = when {
                s < 180 -> 72.0
                s < 210 -> 72.0 + (s - 180) * (115.0 - 72.0) / 30      // 30 s climb
                s < 420 -> 115.0
                s < 450 -> 115.0 - (s - 420) * (115.0 - 75.0) / 30    // 30 s fall
                else -> 75.0
            }
            return (base + 2.5 * sin(2 * PI * s / 20.0)).roundToInt()  // a little wobble
        }
    }
}
