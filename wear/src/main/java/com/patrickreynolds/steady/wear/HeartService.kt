package com.patrickreynolds.steady.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.patrickreynolds.steady.wear.sensor.BeatEvent
import com.patrickreynolds.steady.wear.sensor.BeatSource
import com.patrickreynolds.steady.wear.sensor.DemoHeartRateSource
import com.patrickreynolds.steady.wear.sensor.HealthServicesHeartRateSource
import com.patrickreynolds.steady.wear.sensor.HeartRateEvent
import com.patrickreynolds.steady.wear.sensor.HeartRateSource
import com.patrickreynolds.steady.wear.sensor.SamsungBeatSource
import com.patrickreynolds.steady.wear.sensor.WakeUpHeartRateSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the screen shows. Written by [HeartService], read by the UI. */
data class LiveHeart(
    val running: Boolean = false,
    val bpm: Int? = null,
    val atMs: Long = 0,
    val state: HrState = HrState.NO_READING,
    val quiet: Boolean = false,
    /** Why there is no reading: "Finding pulse", "Not on wrist", or what went wrong. */
    val note: String? = null,
)

object Live {
    internal val mutable = MutableStateFlow(LiveHeart())
    val heart: StateFlow<LiveHeart> = mutable

    /** Sleep HRV recording, in a few words for Settings: works, recording, or what went wrong. */
    internal val mutableSleepHrv = MutableStateFlow<String?>(null)
    val sleepHrv: StateFlow<String?> = mutableSleepHrv
}

/**
 * Runs all day while monitoring is on: reads heart rate, decides about buzzes ([CeilingWatch]),
 * buzzes, and keeps a one-line-a-minute record. A foreground service, so Wear OS keeps it alive.
 */
class HeartService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val minutes = MinuteAverager()
    private var lastState = HrState.NO_READING
    private val beatSource: BeatSource by lazy { SamsungBeatSource(this) }
    private val beatBuffer = BeatBuffer()
    private var beatsTonight = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = WatchPrefs.get(this)
        if (!prefs.current.monitoring || !goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) job = scope.launch { run(prefs) }
        return START_STICKY
    }

    override fun onDestroy() {
        minutes.flush()?.let { HeartLog.minute(this, it, batteryPercent()) }
        HeartLog.beats(this, beatBuffer.drain())
        scope.cancel()
        Live.mutable.value = LiveHeart(running = false)
        super.onDestroy()
    }

    /** False if Android refused: a background restart needs the battery exemption (WATCH.md, "Keeping it running"). */
    private fun goForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        true
    } catch (e: Exception) {
        Log.w("Steady", "Monitoring could not start", e)
        false
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun run(prefs: WatchPrefs) = coroutineScope {
        val watch = CeilingWatch(prefs.current.rules())
        Live.mutable.value = LiveHeart(running = true, note = "Finding pulse")
        launch { prefs.settings.collect { watch.rules = it.rules() } }
        launch { recordSleepBeats(prefs) }
        prefs.settings.map { it.demo }.distinctUntilChanged()
            .flatMapLatest { demo ->
                if (demo) DemoHeartRateSource().events() else wristSource().events()
            }
            .collect { event -> handle(event, watch) }
    }

    private fun wristSource(): HeartRateSource {
        val wakeUp = WakeUpHeartRateSource(this)
        return if (wakeUp.available) wakeUp else HealthServicesHeartRateSource(this)
    }

    private fun handle(event: HeartRateEvent, watch: CeilingWatch) {
        when (event) {
            is HeartRateEvent.Reading -> {
                if (event.bpm !in CeilingWatch.VALID_BPM) return
                val local = Instant.ofEpochMilli(event.atMs).atZone(ZoneId.systemDefault())
                val verdict = watch.onReading(event.atMs, event.bpm, local.hour * 60 + local.minute)
                if (verdict.buzz) buzz()
                if (verdict.state == HrState.OVER && lastState != HrState.OVER) {
                    HeartLog.episode(this, event.atMs, watch.rules.ceiling, verdict.buzz)
                }
                lastState = verdict.state
                minutes.add(event.atMs, event.bpm)?.let { HeartLog.minute(this, it, batteryPercent()) }
                Live.mutable.value = LiveHeart(true, event.bpm, event.atMs, verdict.state, verdict.quiet, note = null)
            }
            HeartRateEvent.Searching -> Live.mutable.update { it.copy(note = "Finding pulse") }
            HeartRateEvent.OffWrist -> Live.mutable.update { it.copy(note = "Not on wrist") }
            is HeartRateEvent.Failed -> Live.mutable.update { it.copy(note = event.message) }
        }
    }

    /**
     * Sleep HRV: beat-to-beat intervals from Samsung's sensor, during the night hours only (the quiet
     * hours' times, whether or not quiet hours are on). First a short check, so Settings can say at
     * once whether it works, instead of after the first night.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun recordSleepBeats(prefs: WatchPrefs) {
        if (prefs.current.demo) return
        checkBeats()
        flow {
            while (true) {
                emit(!prefs.current.demo && prefs.current.night().contains(minuteOfDayNow()))
                delay(NIGHT_CHECK_MS)
            }
        }.distinctUntilChanged()
            .flatMapLatest { night ->
                if (night) {
                    beatsTonight = 0
                    beatSource.events().onCompletion { HeartLog.beats(this@HeartService, beatBuffer.drain()) }
                } else {
                    emptyFlow()
                }
            }
            .collect { event ->
                when (event) {
                    is BeatEvent.Beats -> {
                        beatsTonight += event.ibiMs.count { it > 0 }
                        beatBuffer.add(event)?.let { HeartLog.beats(this, it) }
                        Live.mutableSleepHrv.value = "Recording: $beatsTonight beats"
                    }
                    is BeatEvent.Failed -> Live.mutableSleepHrv.value = event.message
                }
            }
    }

    private suspend fun checkBeats() {
        Live.mutableSleepHrv.value = "Checking…"
        val first = withTimeoutOrNull(BEAT_CHECK_MS) { beatSource.events().first() }
        Live.mutableSleepHrv.value = when (first) {
            is BeatEvent.Beats -> "Works"
            is BeatEvent.Failed -> first.message
            null -> "No beats yet. Is the watch on?"
        }
    }

    private fun minuteOfDayNow(): Int {
        val now = Instant.now().atZone(ZoneId.systemDefault())
        return now.hour * 60 + now.minute
    }

    private fun batteryPercent(): Int =
        getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

    /**
     * One firm buzz. Alarm-type, because Galaxy watches drop notification-type buzzes sent straight
     * from an app (seen on a Watch 5 Pro: IGNORED_APP_OPS). An alarm buzz would come through Do Not
     * Disturb and Bedtime mode, so this checks them itself and stays still while either is on.
     */
    private fun buzz() {
        if (getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
            ?.let { it > NotificationManager.INTERRUPTION_FILTER_ALL } == true
        ) return
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        } ?: return
        val effect = VibrationEffect.createOneShot(BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Heart rate monitoring", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Steady")
            .setContentText("Watching heart rate")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .build()
    }

    companion object {
        private const val CHANNEL = "monitoring"
        private const val NOTIFICATION_ID = 1
        private const val BUZZ_MS = 800L
        private const val BEAT_CHECK_MS = 30_000L
        private const val NIGHT_CHECK_MS = 30_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, HeartService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, HeartService::class.java))
        }
    }
}

/**
 * The all-day record, in the app's private files: heart/minutes-<date>.csv (one line a minute, with
 * the battery %), heart/beats-<date>.csv (each beat-to-beat interval at night, for sleep HRV) and
 * heart/episodes.csv (each time heart rate stayed over the ceiling). For the phone sync in step 2.
 */
object HeartLog {
    private val time = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun minute(context: Context, m: MinuteSummary, battery: Int) {
        val at = Instant.ofEpochMilli(m.startMs).atZone(ZoneId.systemDefault())
        append(context, "minutes-${LocalDate.from(at)}.csv", "time,mean_bpm,max_bpm,readings,battery",
            "${time.format(at)},${m.meanBpm},${m.maxBpm},${m.readings},$battery")
    }

    /** [time_ms] is epoch milliseconds: the sensor report the beat came in, so several beats share one. */
    fun beats(context: Context, lines: List<BeatLine>) {
        lines.groupBy { LocalDate.from(Instant.ofEpochMilli(it.atMs).atZone(ZoneId.systemDefault())) }
            .forEach { (date, day) ->
                append(context, "beats-$date.csv", "time_ms,bpm,ibi_ms,ibi_status",
                    day.joinToString("\n") { "${it.atMs},${it.bpm},${it.ibiMs},${it.status}" })
            }
    }

    fun episode(context: Context, atMs: Long, ceiling: Int, buzzed: Boolean) {
        val at = Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault())
        append(context, "episodes.csv", "time,ceiling,buzzed", "${time.format(at)},$ceiling,$buzzed")
    }

    @Synchronized
    private fun append(context: Context, name: String, header: String, line: String) {
        runCatching {
            val file = File(context.filesDir, "heart/$name")
            file.parentFile?.mkdirs()
            if (!file.exists()) file.writeText("$header\n")
            file.appendText("$line\n")
        }
    }
}
