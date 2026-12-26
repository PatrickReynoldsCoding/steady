package com.patrickreynolds.steady.wear.sensor

import android.content.Context
import android.os.SystemClock
import androidx.health.services.client.HealthServices
import androidx.health.services.client.MeasureCallback
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.DataTypeAvailability
import androidx.health.services.client.data.DeltaDataType
import androidx.health.services.client.data.HeartRateAccuracy
import androidx.health.services.client.getCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.time.Instant
import kotlin.math.roundToInt

/**
 * The watch's own heart-rate sensor, through Wear OS Health Services (works on any Wear OS 3+ watch).
 * Uses MeasureClient: about one reading a second, not batched, for as long as it is collected.
 * WATCH.md says why this and not passive monitoring or an exercise, and what it costs in battery.
 * Needs the BODY_SENSORS permission.
 */
class HealthServicesHeartRateSource(private val context: Context) : HeartRateSource {
    override fun events(): Flow<HeartRateEvent> = callbackFlow {
        val client = HealthServices.getClient(context).measureClient
        val supported = runCatching { DataType.HEART_RATE_BPM in client.getCapabilities().supportedDataTypesMeasure }
        if (supported.getOrDefault(false).not()) {
            val why = supported.exceptionOrNull()?.message ?: "This watch has no heart-rate sensor."
            send(HeartRateEvent.Failed(why))
            close()
            return@callbackFlow
        }
        send(HeartRateEvent.Searching)

        val callback = object : MeasureCallback {
            override fun onAvailabilityChanged(dataType: DeltaDataType<*, *>, availability: Availability) {
                when (availability) {
                    DataTypeAvailability.UNAVAILABLE_DEVICE_OFF_BODY -> trySend(HeartRateEvent.OffWrist)
                    DataTypeAvailability.ACQUIRING -> trySend(HeartRateEvent.Searching)
                    DataTypeAvailability.UNAVAILABLE -> trySend(HeartRateEvent.Searching)
                    else -> Unit
                }
            }

            override fun onDataReceived(data: DataPointContainer) {
                // Data points carry time since boot; this turns them into wall-clock time.
                val boot = Instant.ofEpochMilli(System.currentTimeMillis() - SystemClock.elapsedRealtime())
                for (point in data.getData(DataType.HEART_RATE_BPM)) {
                    val status = (point.accuracy as? HeartRateAccuracy)?.sensorStatus
                    if (status == HeartRateAccuracy.SensorStatus.NO_CONTACT ||
                        status == HeartRateAccuracy.SensorStatus.UNRELIABLE
                    ) continue
                    val bpm = point.value.roundToInt()
                    if (bpm <= 0) continue
                    trySend(HeartRateEvent.Reading(bpm, point.getTimeInstant(boot).toEpochMilli()))
                }
            }

            override fun onRegistrationFailed(throwable: Throwable) {
                trySend(HeartRateEvent.Failed(throwable.message ?: "Health Services said no."))
                close()
            }
        }
        client.registerMeasureCallback(DataType.HEART_RATE_BPM, callback)
        awaitClose { client.unregisterMeasureCallbackAsync(DataType.HEART_RATE_BPM, callback) }
    }
}
