package com.example

import com.example.domain.SensorAnomalyDetector
import com.example.model.SensorAnomalyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorAnomalyDetectorTest {

    private val detector = SensorAnomalyDetector()

    @Test
    fun `smooth road gravity reading evaluates as normal`() {
        val result = detector.evaluateReading(accelX = 0.2, accelY = 0.1, accelZ = 9.81, speedKmh = 32.0)
        assertEquals(SensorAnomalyStatus.NORMAL, result.anomalyStatus)
        assertTrue(result.vibrationIndex < 10.0)
    }

    @Test
    fun `sharp pothole shock evaluates as potential anomaly requiring validation`() {
        val result = detector.evaluateReading(accelX = 1.5, accelY = -2.2, accelZ = 20.5, speedKmh = 28.0)
        assertEquals(SensorAnomalyStatus.POTENTIAL_ANOMALY, result.anomalyStatus)
        assertTrue(result.vibrationIndex >= 42.0)
        assertTrue(result.reason.contains("validation"))
    }
}
