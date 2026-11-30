package com.patrickreynolds.steady

import com.patrickreynolds.steady.analysis.Rating
import java.time.LocalDate

/**
 * The one thing that needs doing right now: the home-screen widget shows it. Pure, so it can be
 * tested; [Status] fills it in from the phone.
 */
object Today {
    enum class Target { READING, RATING, HOME }

    /** The picture beside the title. */
    enum class Icon { READING, RATING, ALERT, DONE }

    /** One of the two dots at the top: the morning reading, then the evening rating. */
    enum class Mark { DONE, SKIPPED, OPEN }

    /**
     * The one thing the widget shows. [urgent] is something to do now (accent, bold); otherwise
     * the day is calm. [badge] is a short note about a check-in or update when the title is busy
     * with something else.
     */
    data class Next(
        val icon: Icon,
        val title: String,
        val detail: String?,
        val urgent: Boolean,
        val target: Target,
        val reading: Mark,
        val rating: Mark,
        val badge: String?,
    )

    /** Before this hour the evening question is about yesterday (if it was missed). Matches the home screen. */
    const val RATE_TODAY_FROM_HOUR = 16
    /** After this hour a missing morning reading is no longer a to-do. Missing a day is fine. */
    const val MORNING_UNTIL_HOUR = 12

    /** Which day to ask "how was it?" about, or null. The same rule the home screen uses. */
    fun askDate(today: LocalDate, hour: Int, ratings: Map<LocalDate, Rating>, hasAnyData: Boolean): LocalDate? {
        val yesterday = today.minusDays(1)
        return when {
            ratings[today] == null && hour >= RATE_TODAY_FROM_HOUR -> today
            ratings[yesterday] == null && hasAnyData && hour < RATE_TODAY_FROM_HOUR -> yesterday
            else -> null
        }
    }

    fun next(
        today: LocalDate,
        hour: Int,
        readingDone: Boolean,
        ratings: Map<LocalDate, Rating>,
        hasAnyData: Boolean,
        checkIn: CheckIns.CheckIn?,
        updateVersion: String?,
    ): Next {
        val readingOpen = !readingDone && hour < MORNING_UNTIL_HOUR
        val ask = askDate(today, hour, ratings, hasAnyData)
        val rated = ratings[today]
        val alert = checkIn?.let { "Check-in ${it.number} is due" } ?: updateVersion?.let { "Update ready: $it" }
        val badge = when {
            checkIn != null -> "Check-in"
            updateVersion != null -> "Update"
            else -> null
        }
        val reading = when {
            readingDone -> Mark.DONE
            readingOpen -> Mark.OPEN
            else -> Mark.SKIPPED
        }
        val rating = if (rated != null) Mark.DONE else Mark.OPEN

        fun make(icon: Icon, title: String, detail: String?, urgent: Boolean, target: Target) =
            Next(icon, title, detail, urgent, target, reading, rating, badge.takeIf { icon != Icon.ALERT })

        return when {
            readingOpen -> make(
                Icon.READING, "Morning reading", if (ask != null && ask != today) "Then rate yesterday" else null, true, Target.READING,
            )
            ask != null -> make(
                Icon.RATING, if (ask == today) "Rate today" else "Rate yesterday",
                if (readingDone) null else "No reading today. That's fine.", true, Target.RATING,
            )
            alert != null -> make(Icon.ALERT, alert, null, true, Target.HOME)
            rated != null -> make(Icon.DONE, "All done", "Today: ${rated.label}", false, Target.HOME)
            readingDone -> make(Icon.DONE, "Reading done", "Rate this evening", false, Target.HOME)
            else -> make(Icon.DONE, "That's fine", "No reading today. Rate this evening.", false, Target.HOME)
        }
    }
}
