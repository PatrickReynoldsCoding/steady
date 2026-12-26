package com.patrickreynolds.steady.wear.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.roundToInt

/**
 * The watch's wake-up heart-rate sensor: one reading a second, handed over at most [BATCH_SECONDS] late
 * even while the watch sleeps, because the sensor itself wakes the watch. Health Services' readings
 * wait until something else wakes it, which made buzzes minutes late (WATCH.md).
 */
class WakeUpHeartRateSource(context: Context) : HeartRateSource {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE, true)

    val available get() = sensor != null

    override fun events(): Flow<HeartRateEvent> = callbackFlow {
        send(HeartRateEvent.Searching)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val boot = System.currentTimeMillis() - SystemClock.elapsedRealtime()
                trySend(heartRateEvent(event.values[0], event.accuracy, boot + event.timestamp / NANOS_PER_MS))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val started = sensor != null &&
            sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, BATCH_SECONDS * MICROS_PER_SECOND)
        if (!started) {
            send(HeartRateEvent.Failed("The heart-rate sensor did not start."))
            close()
        }
        awaitClose { sensors.unregisterListener(listener) }
    }

    companion object {
        const val BATCH_SECONDS = 20
        private const val MICROS_PER_SECOND = 1_000_000
        private const val NANOS_PER_MS = 1_000_000L

        fun heartRateEvent(bpm: Float, accuracy: Int, atMs: Long): HeartRateEvent = when {
            accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT -> HeartRateEvent.OffWrist
            accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE || bpm.roundToInt() <= 0 -> HeartRateEvent.Searching
            else -> HeartRateEvent.Reading(bpm.roundToInt(), atMs)
        }
    }
}
