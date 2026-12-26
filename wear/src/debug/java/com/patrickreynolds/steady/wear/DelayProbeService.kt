package com.patrickreynolds.steady.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.patrickreynolds.steady.wear.sensor.HealthServicesHeartRateSource
import com.patrickreynolds.steady.wear.sensor.HeartRateEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * Writes files/probe.csv: when each reading was measured and when it arrived.
 * Modes: "measure" (Health Services), "measure-lock" (the same, holding a wake lock),
 * "wakeup-<seconds>" (the wake-up heart-rate sensor, batched for that long).
 */
class DelayProbeService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var mode = ""
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val lock by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "steady:probe") }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("probe", "Delay probe", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "probe").setSmallIcon(R.drawable.ic_notification).build()
        ServiceCompat.startForeground(this, 2, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        halt()
        mode = intent?.getStringExtra("mode") ?: return START_NOT_STICKY
        if (mode == "measure-lock") lock.acquire(LOCK_LIMIT_MS)
        if (mode.startsWith("wakeup-")) {
            val sensor = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE, true)
            val batchUs = mode.removePrefix("wakeup-").toInt() * 1_000_000
            val ok = sensor != null && sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL, batchUs)
            log("registered=$ok ${sensor?.name}", 0)
        } else {
            job = scope.launch {
                HealthServicesHeartRateSource(this@DelayProbeService).events().collect {
                    if (it is HeartRateEvent.Reading) log("${it.bpm}", it.atMs) else log("$it", 0)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        val measured = System.currentTimeMillis() - SystemClock.elapsedRealtime() + event.timestamp / 1_000_000
        log("${event.values[0].toInt()}/${event.accuracy}", measured)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        halt()
        scope.cancel()
        super.onDestroy()
    }

    private fun halt() {
        job?.cancel()
        sensors.unregisterListener(this)
        if (lock.isHeld) lock.release()
    }

    private fun log(what: String, measuredMs: Long) =
        File(filesDir, "probe.csv").appendText("$mode,${System.currentTimeMillis()},$measuredMs,$what\n")

    private companion object {
        const val LOCK_LIMIT_MS = 10 * 60_000L
    }
}
