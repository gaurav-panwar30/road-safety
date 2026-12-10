package com.example.domain

import com.example.model.SensorAnomalyStatus
import kotlin.math.abs
import kotlin.math.sqrt

data class SensorEvaluation(
    val magnitudeG: Double,
    val dynamicDeltaG: Double,
    val vibrationIndex: Double,
    val anomalyStatus: SensorAnomalyStatus,
    val reason: String
)

/**
 * Modular anomaly detection service for accelerometer & vehicle vibration telemetry.
 * Note: A vibration spike is treated as a *potential* road-condition event requiring validation,
 * not an automatic pothole confirmation.
 */
class SensorAnomalyDetector(
    private val anomalyThresholdIndex: Double = 42.0,
    private val minValidSpeedKmh: Double = 3.0
) {
    fun evaluateReading(
        accelX: Double,
        accelY: Double,
        accelZ: Double,
        speedKmh: Double
    ): SensorEvaluation {
        val magMs2 = sqrt(accelX * accelX + accelY * accelY + accelZ * accelZ)
        val magG = magMs2 / 9.81
        val dynamicDeltaG = abs(magG - 1.0)
        // Scale dynamic G delta (0..2G+) into a 0..100 vibration index
        val vibrationIndex = (dynamicDeltaG * 55.0).coerceIn(0.0, 100.0)

        val isMoving = speedKmh >= minValidSpeedKmh || speedKmh == 0.0 // stationary test allowed if explicitly logged
        val status = if (vibrationIndex >= anomalyThresholdIndex && isMoving) {
            SensorAnomalyStatus.POTENTIAL_ANOMALY
        } else {
            SensorAnomalyStatus.NORMAL
        }

        val reason = when (status) {
            SensorAnomalyStatus.POTENTIAL_ANOMALY ->
                "Vertical/lateral shock spike (${String.format("%.1f", vibrationIndex)}/100) flagged for validation."
            else ->
                "Within normal suspension envelope (${String.format("%.1f", vibrationIndex)}/100)."
        }

        return SensorEvaluation(
            magnitudeG = magG,
            dynamicDeltaG = dynamicDeltaG,
            vibrationIndex = vibrationIndex,
            anomalyStatus = status,
            reason = reason
        )
    }
}
