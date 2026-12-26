package com.patrickreynolds.steady.wear

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Watch settings, as a snapshot. Times are minutes after midnight. */
data class WatchSettings(
    /** Set on the watch for now; from the phone app later (Data Layer, step 2). */
    val ceiling: Int = 100,
    val quietOn: Boolean = true,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 8 * 60,
    /** Black and white only: meaning from words and boxes, never colour. */
    val plain: Boolean = false,
    /** A pretend heart rate instead of the sensor. */
    val demo: Boolean = false,
    /** The user turned monitoring on (and has not turned it off). */
    val monitoring: Boolean = false,
) {
    /** When sleep HRV is recorded: the quiet hours' times, even with quiet hours off. */
    fun night() = QuietHours(quietStart, quietEnd)

    fun rules() = CeilingRules(ceiling = ceiling, quietHours = if (quietOn) QuietHours(quietStart, quietEnd) else null)

    companion object {
        val CEILING_RANGE = 60..180
    }
}

class WatchPrefs private constructor(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<WatchSettings> = _settings
    val current get() = _settings.value

    private fun load() = WatchSettings(
        ceiling = sp.getInt("ceiling", 100),
        quietOn = sp.getBoolean("quietOn", true),
        quietStart = sp.getInt("quietStart", 22 * 60),
        quietEnd = sp.getInt("quietEnd", 8 * 60),
        plain = sp.getBoolean("plain", false),
        demo = sp.getBoolean("demo", false),
        monitoring = sp.getBoolean("monitoring", false),
    )

    @Synchronized
    fun update(change: (WatchSettings) -> WatchSettings) {
        val s = change(current)
        sp.edit()
            .putInt("ceiling", s.ceiling)
            .putBoolean("quietOn", s.quietOn)
            .putInt("quietStart", s.quietStart)
            .putInt("quietEnd", s.quietEnd)
            .putBoolean("plain", s.plain)
            .putBoolean("demo", s.demo)
            .putBoolean("monitoring", s.monitoring)
            .apply()
        _settings.value = s
    }

    companion object {
        @Volatile private var instance: WatchPrefs? = null
        fun get(context: Context): WatchPrefs =
            instance ?: synchronized(this) { instance ?: WatchPrefs(context.applicationContext).also { instance = it } }
    }
}
