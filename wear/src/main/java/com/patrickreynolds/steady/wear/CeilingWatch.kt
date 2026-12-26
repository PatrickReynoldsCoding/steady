package com.patrickreynolds.steady.wear

const val MINUTE_MS = 60_000L

/** The one word the watch shows. */
enum class HrState {
    /** No recent reading: watch off the wrist, sensor still searching, or monitoring off. */
    NO_READING,
    /** At or under the ceiling. */
    BELOW,
    /** Over the ceiling, but not yet for [CeilingRules.holdMs]. Standing up often does this for a moment. */
    HIGH,
    /** Over the ceiling for [CeilingRules.holdMs] or longer. */
    OVER,
}

/** Night hours with no buzzing. Minutes after midnight; may cross midnight (22:00 to 08:00). */
data class QuietHours(val startMinute: Int, val endMinute: Int) {
    fun contains(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay in startMinute until endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

data class CeilingRules(
    val ceiling: Int = 100,
    /** How long heart rate must stay over the ceiling before the buzz. */
    val holdMs: Long = 2 * MINUTE_MS,
    /** After a buzz, heart rate must stay under (ceiling − [rearmMargin]) this long before the next. */
    val rearmMs: Long = 5 * MINUTE_MS,
    val rearmMargin: Int = 5,
    /** Readings further apart than this break a run: nobody knows what happened in between. */
    val maxGapMs: Long = 30_000,
    /** Null: no quiet hours. */
    val quietHours: QuietHours? = QuietHours(22 * 60, 8 * 60),
)

data class Verdict(val state: HrState, val buzz: Boolean, val quiet: Boolean)

/**
 * Decides when to buzz. Pure: feed it readings in time order, it says what to show and whether to buzz.
 *
 * - Over the ceiling without a break for [CeilingRules.holdMs] → one buzz. That is one episode.
 * - No more buzzes until re-armed: heart rate under (ceiling − margin) for [CeilingRules.rearmMs] in a
 *   row. The margin stops a heart rate hovering at the ceiling from buzzing again and again.
 * - A gap in the data (longer than [CeilingRules.maxGapMs]) restarts both timers. No guessing.
 * - In quiet hours an episode is still counted (and recorded), but the watch does not buzz, and it
 *   does not buzz later for that same episode either.
 */
class CeilingWatch(rules: CeilingRules = CeilingRules()) {
    var rules: CeilingRules = rules

    private var lastAt: Long? = null
    private var overSince: Long? = null
    private var calmSince: Long? = null
    private var armed = true
    private var state = HrState.NO_READING

    /** [minuteOfDay]: local time of the reading, for quiet hours. */
    fun onReading(atMs: Long, bpm: Int, minuteOfDay: Int): Verdict {
        val quiet = rules.quietHours?.contains(minuteOfDay) == true
        val last = lastAt
        // Late or repeated readings (batches can overlap) and nonsense values change nothing.
        if ((last != null && atMs <= last) || bpm !in VALID_BPM) return Verdict(state, buzz = false, quiet = quiet)

        if (last == null || atMs - last > rules.maxGapMs) {
            overSince = null
            calmSince = null
        }
        lastAt = atMs

        val over = bpm > rules.ceiling
        val calm = bpm < rules.ceiling - rules.rearmMargin
        overSince = if (over) overSince ?: atMs else null
        calmSince = if (calm) calmSince ?: atMs else null

        val calmFor = calmSince?.let { atMs - it }
        if (!armed && calmFor != null && calmFor >= rules.rearmMs) armed = true

        val overFor = overSince?.let { atMs - it }
        val sustained = overFor != null && overFor >= rules.holdMs
        var buzz = false
        if (sustained && armed) {
            armed = false
            buzz = !quiet
        }
        state = when {
            sustained -> HrState.OVER
            over -> HrState.HIGH
            else -> HrState.BELOW
        }
        return Verdict(state, buzz, quiet)
    }

    /** What to show at [nowMs]: the last state, or [HrState.NO_READING] once the readings stop. */
    fun stateAt(nowMs: Long): HrState {
        val last = lastAt ?: return HrState.NO_READING
        return if (nowMs - last > rules.maxGapMs) HrState.NO_READING else state
    }

    companion object {
        /** Anything outside this is a sensor glitch, not a heart rate. */
        val VALID_BPM = 30..230
    }
}
