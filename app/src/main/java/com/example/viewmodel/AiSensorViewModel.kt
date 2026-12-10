package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GeminiRoadDetectionProcessor
import com.example.data.RoadDetectionProcessor
import com.example.data.SampleVideoScannerDemo
import com.example.data.SmartRoadRepository
import com.example.domain.SensorAnomalyDetector
import com.example.domain.SensorEvaluation
import com.example.model.AiRoadDetectionResult
import com.example.model.SensorAnomalyStatus
import com.example.model.SensorEvent
import com.example.model.SensorSourceType
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.Random

sealed interface AiAnalysisUiState {
    data object Idle : AiAnalysisUiState
    data object Loading : AiAnalysisUiState
    data class Success(val result: AiRoadDetectionResult) : AiAnalysisUiState
    data class Error(val message: String) : AiAnalysisUiState
}

data class LiveAccelerometerReading(
    val accelX: Double = 0.0,
    val accelY: Double = 0.0,
    val accelZ: Double = 9.81,
    val evaluation: SensorEvaluation = SensorEvaluation(1.0, 0.0, 0.0, SensorAnomalyStatus.NORMAL, "Sensor idle")
)

class AiSensorViewModel(
    private val repository: SmartRoadRepository,
    private val currentUserId: String,
    private val detectionProcessor: RoadDetectionProcessor = GeminiRoadDetectionProcessor(),
    private val anomalyDetector: SensorAnomalyDetector = SensorAnomalyDetector()
) : ViewModel() {

    private val _aiState = MutableStateFlow<AiAnalysisUiState>(AiAnalysisUiState.Idle)
    val aiState: StateFlow<AiAnalysisUiState> = _aiState.asStateFlow()

    private val _videoDemoProgress = MutableStateFlow<Float?>(null)
    val videoDemoProgress: StateFlow<Float?> = _videoDemoProgress.asStateFlow()

    private val _videoDemoResults = MutableStateFlow<List<AiRoadDetectionResult>>(emptyList())
    val videoDemoResults: StateFlow<List<AiRoadDetectionResult>> = _videoDemoResults.asStateFlow()

    private val _liveReading = MutableStateFlow(LiveAccelerometerReading())
    val liveReading: StateFlow<LiveAccelerometerReading> = _liveReading.asStateFlow()

    private val _sensorActionMessage = MutableStateFlow<String?>(null)
    val sensorActionMessage: StateFlow<String?> = _sensorActionMessage.asStateFlow()

    private val ownEvents = repository.observeSensorEvents(currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user sensor events", fsErr ?: error)
            emit(emptyList())
        }

    private val sharedDemoEvents = repository.observeSharedDemoSensorEvents(currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing demo sensor events", fsErr ?: error)
            emit(emptyList())
        }

    val sensorEvents: StateFlow<List<SensorEvent>> = combine(ownEvents, sharedDemoEvents) { own, demo ->
        (own + demo).distinctBy { it.id }.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun analyzeRoadImage(bitmap: Bitmap) {
        viewModelScope.launch {
            _aiState.value = AiAnalysisUiState.Loading
            val res = detectionProcessor.analyzeRoadImage(bitmap)
            _aiState.value = res.fold(
                onSuccess = { AiAnalysisUiState.Success(it) },
                onFailure = { e -> AiAnalysisUiState.Error(e.localizedMessage ?: "AI image analysis failed.") }
            )
        }
    }

    fun resetAiState() {
        _aiState.value = AiAnalysisUiState.Idle
    }

    fun runVideoScannerDemoWorkflow() {
        viewModelScope.launch {
            _videoDemoResults.value = emptyList()
            for (step in 1..5) {
                _videoDemoProgress.value = step / 5f
                delay(280L)
            }
            _videoDemoProgress.value = null
            _videoDemoResults.value = SampleVideoScannerDemo.getSampleFrameDetections()
        }
    }

    fun onAccelerometerSample(x: Float, y: Float, z: Float, speedKmh: Double = 0.0) {
        val eval = anomalyDetector.evaluateReading(x.toDouble(), y.toDouble(), z.toDouble(), speedKmh)
        _liveReading.value = LiveAccelerometerReading(
            accelX = x.toDouble(),
            accelY = y.toDouble(),
            accelZ = z.toDouble(),
            evaluation = eval
        )
    }

    fun logCurrentDeviceSensorEvent(lat: Double, lon: Double, speedKmh: Double) {
        val r = _liveReading.value
        viewModelScope.launch {
            val event = SensorEvent(
                ownerId = currentUserId,
                deviceId = "ANDROID-ACCEL-01",
                vehicleId = "DEVICE-MOUNTED",
                latitude = lat,
                longitude = lon,
                speedKmh = speedKmh,
                accelX = r.accelX,
                accelY = r.accelY,
                accelZ = r.accelZ,
                vibrationIndex = r.evaluation.vibrationIndex,
                anomalyStatus = r.evaluation.anomalyStatus.name,
                sourceType = SensorSourceType.DEVICE_SENSOR.name,
                visibility = "OWNER_ONLY",
                demoData = false
            )
            val res = repository.recordSensorEvent(event)
            _sensorActionMessage.value = res.fold(
                onSuccess = { "Logged real device sensor event (${r.evaluation.anomalyStatus.label})." },
                onFailure = { e -> "Sensor log failed: ${e.localizedMessage}" }
            )
        }
    }

    fun simulateEsp32SpikeDemo(lat: Double, lon: Double) {
        viewModelScope.launch {
            val ax = Random.nextDouble(-2.5, 2.5)
            val ay = Random.nextDouble(-3.0, 3.0)
            val az = Random.nextDouble(17.5, 23.0)
            val eval = anomalyDetector.evaluateReading(ax, ay, az, 32.0)
            val event = SensorEvent(
                ownerId = currentUserId,
                deviceId = "DEMO-ESP32-SIM",
                vehicleId = "DEMO-TEST-VEHICLE",
                latitude = lat,
                longitude = lon,
                speedKmh = 32.0,
                accelX = ax,
                accelY = ay,
                accelZ = az,
                vibrationIndex = eval.vibrationIndex,
                anomalyStatus = eval.anomalyStatus.name,
                sourceType = SensorSourceType.DEMO_SIMULATION.name,
                visibility = "OWNER_ONLY",
                demoData = true
            )
            val res = repository.recordSensorEvent(event)
            _sensorActionMessage.value = res.fold(
                onSuccess = { "Recorded DEMO DATA ESP32 spike (${String.format("%.1f", eval.vibrationIndex)}/100) for validation." },
                onFailure = { e -> "Failed: ${e.localizedMessage}" }
            )
        }
    }

    fun promoteSensorEventToHazard(event: SensorEvent, areaName: String) {
        viewModelScope.launch {
            val res = repository.promoteSensorEventToHazard(event, areaName)
            _sensorActionMessage.value = res.fold(
                onSuccess = { hid -> "Validated sensor anomaly into road hazard $hid." },
                onFailure = { e -> "Promotion requires Authority permissions: ${e.localizedMessage}" }
            )
        }
    }

    fun clearSensorMessage() {
        _sensorActionMessage.value = null
    }

    private companion object {
        const val TAG = "AiSensorVM"
    }
}
