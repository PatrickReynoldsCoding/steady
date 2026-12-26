package com.patrickreynolds.steady.wear.sensor

import android.hardware.SensorManager
import org.junit.Assert.assertEquals
import org.junit.Test

class WakeUpHeartRateSourceTest {
    private fun event(bpm: Float, accuracy: Int) = WakeUpHeartRateSource.heartRateEvent(bpm, accuracy, 1_000)

    @Test fun `a good reading keeps its measured time`() =
        assertEquals(HeartRateEvent.Reading(71, 1_000), event(70.6f, SensorManager.SENSOR_STATUS_ACCURACY_HIGH))

    @Test fun `no contact means off the wrist`() =
        assertEquals(HeartRateEvent.OffWrist, event(70f, SensorManager.SENSOR_STATUS_NO_CONTACT))

    @Test fun `unreliable or zero means still searching`() {
        assertEquals(HeartRateEvent.Searching, event(70f, SensorManager.SENSOR_STATUS_UNRELIABLE))
        assertEquals(HeartRateEvent.Searching, event(0f, SensorManager.SENSOR_STATUS_ACCURACY_HIGH))
    }
}
