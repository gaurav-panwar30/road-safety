package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole(val label: String) {
    CITIZEN("Citizen"),
    AUTHORITY("Authority"),
    ADMIN("Admin");

    companion object {
        fun safeParse(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: CITIZEN
    }
}

enum class HazardCategory(val label: String) {
    POTHOLE("Pothole"),
    DAMAGED_ROAD("Damaged Road"),
    ROAD_CRACK("Road Crack"),
    OPEN_MANHOLE("Open Manhole"),
    BROKEN_MANHOLE_COVER("Broken Manhole Cover"),
    WATERLOGGING("Waterlogging"),
    BROKEN_SIGNAL("Broken Traffic Signal"),
    ROAD_OBSTRUCTION("Road Obstruction"),
    OTHER("Other");

    companion object {
        fun safeParse(raw: String?): HazardCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class HazardSeverity(val label: String, val weight: Double) {
    LOW("Low", 0.8),
    MEDIUM("Medium", 1.8),
    HIGH("High", 3.0);

    companion object {
        fun safeParse(raw: String?): HazardSeverity =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

enum class VerificationStatus(val label: String, val weight: Double) {
    UNVERIFIED("Unverified", 0.55),
    VERIFIED("Verified", 1.0),
    REJECTED("Rejected", 0.0);

    companion object {
        fun safeParse(raw: String?): VerificationStatus =
            entries.firstOrNull { it.name == raw } ?: UNVERIFIED
    }
}

enum class HazardStatus(val label: String, val stepOrder: Int) {
    PENDING("Pending", 0),
    UNDER_REVIEW("Under Review", 1),
    VERIFIED("Verified", 2),
    ASSIGNED("Assigned", 3),
    IN_PROGRESS("In Progress", 4),
    RESOLVED("Resolved", 5),
    REJECTED("Rejected", -1);

    companion object {
        fun safeParse(raw: String?): HazardStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class HazardSourceType(val label: String) {
    CITIZEN("Citizen Report"),
    AI_ASSISTED("AI-Assisted Citizen Report"),
    SENSOR_VALIDATED("Validated Sensor Anomaly"),
    DEMO_SAMPLE("Sample Demo Hazard");

    companion object {
        fun safeParse(raw: String?): HazardSourceType =
            entries.firstOrNull { it.name == raw } ?: CITIZEN
    }
}

enum class HazardVisibility {
    PUBLIC_MAP,
    ARCHIVED;

    companion object {
        fun safeParse(raw: String?): HazardVisibility =
            entries.firstOrNull { it.name == raw } ?: PUBLIC_MAP
    }
}

enum class SensorAnomalyStatus(val label: String) {
    NORMAL("Normal"),
    POTENTIAL_ANOMALY("Potential Anomaly"),
    VALIDATED_HAZARD("Validated Hazard"),
    DISMISSED("Dismissed");

    companion object {
        fun safeParse(raw: String?): SensorAnomalyStatus =
            entries.firstOrNull { it.name == raw } ?: NORMAL
    }
}

enum class SensorSourceType(val label: String) {
    DEVICE_SENSOR("Phone Accelerometer"),
    ESP32_INGEST("ESP32 Vehicle Unit"),
    DEMO_SIMULATION("Demo Telemetry");

    companion object {
        fun safeParse(raw: String?): SensorSourceType =
            entries.firstOrNull { it.name == raw } ?: DEMO_SIMULATION
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val role: String = UserRole.CITIZEN.name,
    val preferredCity: String = "Jaipur",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedRole(): UserRole = UserRole.safeParse(role)
}

@Keep
@IgnoreExtraProperties
data class RoadHazard(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reporterName: String = "",
    val category: String = HazardCategory.POTHOLE.name,
    val description: String = "",
    val additionalNotes: String? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val areaName: String = "",
    val city: String = "Jaipur",
    val severity: String = HazardSeverity.MEDIUM.name,
    val verificationStatus: String = VerificationStatus.UNVERIFIED.name,
    val status: String = HazardStatus.PENDING.name,
    val sourceType: String = HazardSourceType.CITIZEN.name,
    val visibility: String = HazardVisibility.PUBLIC_MAP.name,
    val demoData: Boolean = false,
    val aiConfidence: Double? = null,
    val aiSummary: String? = null,
    val imageThumbBase64: String? = null,
    val assignedTeam: String? = null,
    val duplicateGroupId: String? = null,
    @ServerTimestamp val resolvedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCategory(): HazardCategory = HazardCategory.safeParse(category)
    fun parsedSeverity(): HazardSeverity = HazardSeverity.safeParse(severity)
    fun parsedVerification(): VerificationStatus = VerificationStatus.safeParse(verificationStatus)
    fun parsedStatus(): HazardStatus = HazardStatus.safeParse(status)
    fun parsedSourceType(): HazardSourceType = HazardSourceType.safeParse(sourceType)

    fun isActiveOnMap(): Boolean {
        val st = parsedStatus()
        return st != HazardStatus.RESOLVED && st != HazardStatus.REJECTED && visibility == HazardVisibility.PUBLIC_MAP.name
    }

    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "reporterId" to reporterId,
            "reporterName" to reporterName.take(80),
            "category" to category,
            "description" to description.take(1000),
            "additionalNotes" to additionalNotes?.takeIf { it.isNotBlank() }?.take(500),
            "latitude" to latitude,
            "longitude" to longitude,
            "areaName" to areaName.take(120),
            "city" to city.take(60),
            "severity" to severity,
            "verificationStatus" to VerificationStatus.UNVERIFIED.name,
            "status" to HazardStatus.PENDING.name,
            "sourceType" to sourceType,
            "visibility" to HazardVisibility.PUBLIC_MAP.name,
            "demoData" to demoData,
            "aiConfidence" to aiConfidence,
            "aiSummary" to aiSummary?.takeIf { it.isNotBlank() }?.take(400),
            "imageThumbBase64" to imageThumbBase64?.takeIf { it.isNotBlank() },
            "duplicateGroupId" to duplicateGroupId?.takeIf { it.isNotBlank() }?.take(64),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class HazardHistoryEntry(
    @DocumentId val id: String = "",
    val hazardId: String = "",
    val reporterId: String = "",
    val visibility: String = HazardVisibility.PUBLIC_MAP.name,
    val status: String = HazardStatus.PENDING.name,
    val verificationStatus: String = VerificationStatus.UNVERIFIED.name,
    val note: String = "",
    val actorId: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuthorityNote(
    @DocumentId val id: String = "",
    val hazardId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val relatedHazardId: String? = null,
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SensorEvent(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val deviceId: String = "",
    val vehicleId: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val speedKmh: Double = 0.0,
    val accelX: Double = 0.0,
    val accelY: Double = 0.0,
    val accelZ: Double = 0.0,
    val vibrationIndex: Double = 0.0,
    val anomalyStatus: String = SensorAnomalyStatus.NORMAL.name,
    val sourceType: String = SensorSourceType.DEVICE_SENSOR.name,
    val visibility: String = "OWNER_ONLY",
    val demoData: Boolean = false,
    val linkedHazardId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedAnomalyStatus(): SensorAnomalyStatus = SensorAnomalyStatus.safeParse(anomalyStatus)
    fun parsedSourceType(): SensorSourceType = SensorSourceType.safeParse(sourceType)

    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "ownerId" to ownerId,
            "deviceId" to deviceId.take(64),
            "vehicleId" to vehicleId.take(64),
            "latitude" to latitude,
            "longitude" to longitude,
            "speedKmh" to speedKmh.coerceIn(0.0, 250.0),
            "accelX" to accelX.coerceIn(-50.0, 50.0),
            "accelY" to accelY.coerceIn(-50.0, 50.0),
            "accelZ" to accelZ.coerceIn(-50.0, 50.0),
            "vibrationIndex" to vibrationIndex.coerceIn(0.0, 100.0),
            "anomalyStatus" to anomalyStatus,
            "sourceType" to sourceType,
            "visibility" to visibility,
            "demoData" to demoData,
            "linkedHazardId" to linkedHazardId?.takeIf { it.isNotBlank() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val action: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuthorityGrant(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val email: String? = null,
    val department: String = "",
    val grantedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// Domain Models for Routing, Scoring, and AI Detection

data class GeoPointData(
    val lat: Double,
    val lon: Double
)

data class PlaceSuggestion(
    val displayName: String,
    val shortName: String,
    val lat: Double,
    val lon: Double,
    val isPreset: Boolean = false
)

data class RouteCharacteristics(
    val tollSegmentCount: Int = 0,
    val unpavedSegmentCount: Int = 0,
    val sharpCurveCount: Int = 0,
    val stepSharpTurnCount: Int = 0
)

data class RoutePreferences(
    val avoidTolls: Boolean = false,
    val avoidUnpavedRoads: Boolean = false,
    val avoidSharpCurves: Boolean = false
) {
    val activeCount: Int
        get() = listOf(avoidTolls, avoidUnpavedRoads, avoidSharpCurves).count { it }
}

data class RouteAlternative(
    val id: String,
    val name: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val geometry: List<GeoPointData>,
    val summary: String,
    val characteristics: RouteCharacteristics = RouteCharacteristics()
)

enum class RouteLabel(val title: String) {
    RECOMMENDED("SMARTROAD RECOMMENDED"),
    SHORTEST("SHORTEST ROUTE"),
    ALTERNATIVE("ALTERNATIVE ROUTE")
}

enum class CoverageLevel(val label: String) {
    HIGH("Good road-condition coverage"),
    MODERATE("Moderate road-condition coverage"),
    LIMITED("Limited road-condition information")
}

data class ScoringWeights(
    val distanceWeight: Double = 0.25,
    val durationWeight: Double = 0.20,
    val hazardExposureWeight: Double = 0.35,
    val hazardSeverityWeight: Double = 0.20,
    val proximityThresholdMeters: Double = 80.0,
    val duplicateRadiusMeters: Double = 45.0
)

data class HazardExposureBreakdown(
    val totalRawReports: Int,
    val deduplicatedHazardCount: Int,
    val highSeverityCount: Int,
    val mediumSeverityCount: Int,
    val lowSeverityCount: Int,
    val verifiedCount: Int,
    val unverifiedCount: Int,
    val weightedExposure: Double,
    val weightedSeverity: Double,
    val nearbyHazards: List<RoadHazard>
)

data class ScoredRoute(
    val route: RouteAlternative,
    val label: RouteLabel,
    val normalizedScore: Double,
    val breakdown: HazardExposureBreakdown,
    val coverageLevel: CoverageLevel,
    val explanation: String,
    val preferenceNotes: List<String> = emptyList()
)

data class AiRoadDetectionResult(
    val hazardDetected: Boolean,
    val category: HazardCategory,
    val severity: HazardSeverity,
    val confidence: Double,
    val description: String,
    val safetyAdvice: String,
    val modelUsed: String,
    val isSampleDemo: Boolean = false
)
