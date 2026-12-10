package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AiRoadDetectionResult
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "RoadDetectionAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

interface RoadDetectionProcessor {
    val processorLabel: String
    suspend fun analyzeRoadImage(bitmap: Bitmap): Result<AiRoadDetectionResult>
}

/**
 * Production Firebase AI Logic multimodal road-hazard analyzer.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class GeminiRoadDetectionProcessor : RoadDetectionProcessor {
    override val processorLabel: String = "Firebase AI Logic · Gemini Vision (Live)"

    private val detectionSchema = Schema.obj(
        properties = mapOf(
            "hazardDetected" to Schema.boolean(description = "True if a road defect or traffic hazard is visible"),
            "category" to Schema.enumeration(
                values = HazardCategory.entries.map { it.name },
                description = "Best matching SmartRoad hazard category"
            ),
            "severity" to Schema.enumeration(
                values = HazardSeverity.entries.map { it.name },
                description = "LOW = minor defect, MEDIUM = noticeable damage, HIGH = major obstruction or dangerous defect"
            ),
            "confidence" to Schema.double(description = "Estimated confidence between 0.0 and 1.0"),
            "description" to Schema.string(description = "Concise factual description of the road condition visible in the photo"),
            "safetyAdvice" to Schema.string(description = "Brief commuter caution note without guaranteeing safety")
        )
    )

    private fun detectionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = detectionSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = detectionConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = detectionConfig(ThinkingLevel.MINIMAL)
        )
    }

    override suspend fun analyzeRoadImage(bitmap: Bitmap): Result<AiRoadDetectionResult> {
        val scaledBitmap = scaleBitmapForUpload(bitmap, maxDim = 1024)
        val prompt = content {
            image(scaledBitmap)
            text(
                """
                Inspect this road image for SmartRoad navigation hazard reporting.
                Identify if there is a visible road hazard such as a pothole, damaged road surface, road crack,
                open manhole, broken manhole cover, waterlogging, broken traffic signal, or road obstruction.
                Respond strictly in the JSON schema. Be conservative and factual; if no road hazard is visible, set hazardDetected to false.
                """.trimIndent()
            )
        }

        return try {
            val (modelUsed, jsonString) = runWithFallback { model, name ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                name to buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty response."))
            }

            val obj = JSONObject(jsonString)
            val hazardDetected = obj.optBoolean("hazardDetected", false)
            val category = HazardCategory.safeParse(obj.optString("category", "OTHER"))
            val severity = HazardSeverity.safeParse(obj.optString("severity", "MEDIUM"))
            val confidence = obj.optDouble("confidence", 0.5).coerceIn(0.0, 1.0)
            val description = obj.optString("description", "Road condition analyzed.")
            val advice = obj.optString("safetyAdvice", "Exercise caution and verify road condition before reporting.")

            Result.success(
                AiRoadDetectionResult(
                    hazardDetected = hazardDetected,
                    category = category,
                    severity = severity,
                    confidence = confidence,
                    description = description,
                    safetyAdvice = advice,
                    modelUsed = modelUsed,
                    isSampleDemo = false
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Road image analysis timed out after fallback attempt", e)
            Result.failure(Exception("AI analysis timed out. Please try again with a smaller photo or better connection."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Road image analysis failed", e)
            Result.failure(e)
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, "gemini-4-hydrogen") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, "gemini-3.5-flash-lite") }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun scaleBitmapForUpload(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }
}

/**
 * Sample workflow data for the Video Frame Scanner architecture preview.
 * Explicitly marked as SAMPLE DETECTION - NOT REAL AI OUTPUT because no local YOLO/video model is bundled.
 */
object SampleVideoScannerDemo {
    fun getSampleFrameDetections(): List<AiRoadDetectionResult> = listOf(
        AiRoadDetectionResult(
            hazardDetected = true,
            category = HazardCategory.POTHOLE,
            severity = HazardSeverity.HIGH,
            confidence = 0.0, // Not a real inference confidence
            description = "SAMPLE DETECTION – NOT REAL AI OUTPUT: Simulated frame #142 illustrating clustered pothole bounding-box pipeline (MI Road corridor).",
            safetyAdvice = "Demo workflow preview only. Integrate a trained YOLO ONNX/LiteRT model or frame-by-frame Gemini Vision batching before production use.",
            modelUsed = "SAMPLE WORKFLOW (NO VIDEO MODEL)",
            isSampleDemo = true
        ),
        AiRoadDetectionResult(
            hazardDetected = true,
            category = HazardCategory.ROAD_CRACK,
            severity = HazardSeverity.MEDIUM,
            confidence = 0.0,
            description = "SAMPLE DETECTION – NOT REAL AI OUTPUT: Simulated frame #318 illustrating duplicate frame deduplication within 45m GPS radius.",
            safetyAdvice = "Demo workflow preview only.",
            modelUsed = "SAMPLE WORKFLOW (NO VIDEO MODEL)",
            isSampleDemo = true
        )
    )
}
