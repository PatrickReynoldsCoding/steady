package com.patrickreynolds.steady.wear.sensor

import android.content.Context
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Beat-to-beat intervals from a Galaxy watch, through Samsung Health Sensor SDK (continuous heart
 * rate, about one report a second). Google's Health Services gives only beats per minute.
 * An app Samsung has not approved works only with the watch's Health Sensor Service in developer
 * mode (WATCH.md says how); otherwise the SDK answers with a policy error.
 */
class SamsungBeatSource(private val context: Context) : BeatSource {
    override fun events(): Flow<BeatEvent> = callbackFlow {
        var tracker: HealthTracker? = null
        lateinit var service: HealthTrackingService

        val listener = object : HealthTracker.TrackerEventListener {
            override fun onDataReceived(points: List<DataPoint>) {
                points.forEach { trySend(it.toBeats()) }
            }

            override fun onFlushCompleted() = Unit

            override fun onError(error: HealthTracker.TrackerError) {
                trySend(BeatEvent.Failed(explain(error)))
            }
        }

        service = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() {
                val type = HealthTrackerType.HEART_RATE_CONTINUOUS
                if (type !in service.trackingCapability.supportHealthTrackerTypes) {
                    trySend(BeatEvent.Failed("Not on this watch"))
                    return
                }
                tracker = service.getHealthTracker(type).also { it.setEventListener(listener) }
            }

            override fun onConnectionEnded() = Unit

            override fun onConnectionFailed(e: HealthTrackerException) {
                trySend(BeatEvent.Failed(explain(e)))
            }
        }, context)
        service.connectService()

        awaitClose {
            runCatching { tracker?.unsetEventListener() }
            runCatching { service.disconnectService() }
        }
    }

    private fun DataPoint.toBeats(): BeatEvent.Beats {
        val ibi = getValue(ValueKey.HeartRateSet.IBI_LIST).orEmpty()
        val status = getValue(ValueKey.HeartRateSet.IBI_STATUS_LIST).orEmpty()
        return BeatEvent.Beats(
            atMs = timestamp,
            bpm = getValue(ValueKey.HeartRateSet.HEART_RATE) ?: 0,
            ibiMs = ibi,
            status = status,
        )
    }

    private fun explain(error: HealthTracker.TrackerError) = when (error) {
        HealthTracker.TrackerError.SDK_POLICY_ERROR -> "Needs Samsung developer mode"
        HealthTracker.TrackerError.PERMISSION_ERROR -> "Needs the sensor permission"
    }

    private fun explain(e: HealthTrackerException) = when (e.errorCode) {
        HealthTrackerException.OLD_PLATFORM_VERSION -> "Update Health Sensor Service"
        HealthTrackerException.PACKAGE_NOT_INSTALLED -> "Health Sensor Service missing"
        else -> "Can't reach Samsung's sensor (${e.errorCode})"
    }
}
