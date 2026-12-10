package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.model.ActivityLog
import com.example.model.AuthorityGrant
import com.example.model.AuthorityNote
import com.example.model.HazardCategory
import com.example.model.HazardHistoryEntry
import com.example.model.HazardSeverity
import com.example.model.HazardSourceType
import com.example.model.HazardStatus
import com.example.model.HazardVisibility
import com.example.model.RoadHazard
import com.example.model.SensorAnomalyStatus
import com.example.model.SensorEvent
import com.example.model.SensorSourceType
import com.example.model.UserNotification
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val BOOTSTRAPPED_ADMIN_EMAIL = "gp301252006@gmail.com"

class SmartRoadRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing SmartRoad data.")

    fun isBootstrappedAdmin(user: FirebaseUser? = auth.currentUser): Boolean {
        return user != null &&
            user.isEmailVerified &&
            user.email.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = false)
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to user.uid,
                    "displayName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "SmartRoad Commuter").take(80),
                    "role" to UserRole.CITIZEN.name,
                    "preferredCity" to "Jaipur",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                user.email?.takeIf { it.isNotBlank() }?.let { payload["email"] = it.take(120) }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun checkIsAuthority(uid: String): Boolean {
        if (isBootstrappedAdmin()) return true
        return try {
            val snap = db.collection("authorities").document(uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "authorities/$uid")
            false
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.GET, "users/$userId", userId)
            }

    fun observePublicHazards(currentUserId: String): Flow<List<RoadHazard>> =
        db.collection("hazards")
            .whereEqualTo("visibility", HazardVisibility.PUBLIC_MAP.name)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(RoadHazard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "hazards", currentUserId)
            }

    fun observeMyReports(userId: String): Flow<List<RoadHazard>> =
        db.collection("hazards")
            .whereEqualTo("reporterId", userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(RoadHazard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "hazards", userId)
            }

    fun observeHazardHistory(hazardId: String, currentUserId: String): Flow<List<HazardHistoryEntry>> =
        db.collection("hazards").document(hazardId).collection("history")
            .whereEqualTo("visibility", HazardVisibility.PUBLIC_MAP.name)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(HazardHistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "hazards/$hazardId/history", currentUserId)
            }

    fun observeAuthorityNotes(hazardId: String, currentUserId: String): Flow<List<AuthorityNote>> = flow {
        val query = if (isBootstrappedAdmin()) {
            db.collection("hazards").document(hazardId).collection("authority_notes")
        } else {
            db.collection("hazards").document(hazardId).collection("authority_notes")
                .whereEqualTo("authorId", currentUserId)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AuthorityNote::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, "hazards/$hazardId/authority_notes", currentUserId)
                }
        )
    }

    fun observeNotifications(userId: String): Flow<List<UserNotification>> =
        db.collection("users").document(userId).collection("notifications")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(UserNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "users/$userId/notifications", userId)
            }

    fun observeSensorEvents(userId: String): Flow<List<SensorEvent>> =
        db.collection("sensor_events")
            .whereEqualTo("ownerId", userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(SensorEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "sensor_events", userId)
            }

    fun observeSharedDemoSensorEvents(currentUserId: String): Flow<List<SensorEvent>> =
        db.collection("sensor_events")
            .whereEqualTo("visibility", "SHARED_DEMO")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(SensorEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                unwrapAndThrowFirestore(error, OperationType.LIST, "sensor_events", currentUserId)
            }

    fun observeActivityLogs(currentUserId: String): Flow<List<ActivityLog>> = flow {
        val query = if (isBootstrappedAdmin()) {
            db.collection("activity_logs")
        } else {
            db.collection("activity_logs").whereEqualTo("actorId", currentUserId)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestore(error, OperationType.LIST, "activity_logs", currentUserId)
                }
        )
    }

    suspend fun submitHazardReport(
        category: HazardCategory,
        description: String,
        additionalNotes: String?,
        latitude: Double,
        longitude: Double,
        areaName: String,
        city: String,
        severity: HazardSeverity,
        sourceType: HazardSourceType,
        aiConfidence: Double? = null,
        aiSummary: String? = null,
        imageThumbBase64: String? = null,
        demoData: Boolean = false
    ): Result<String> {
        var docPath = "hazards"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("Google Sign-In required before submitting a report.")
            val uid = user.uid
            val trimmedDesc = description.trim()
            require(trimmedDesc.length in 5..1000) { "Description must be between 5 and 1000 characters." }
            require(areaName.trim().length in 1..120) { "Area name is required (max 120 chars)." }
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid GPS coordinates." }

            val docRef = db.collection("hazards").document()
            docPath = docRef.path
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: "SmartRoad Commuter").take(80)

            val hazard = RoadHazard(
                reporterId = uid,
                reporterName = actorName,
                category = category.name,
                description = trimmedDesc,
                additionalNotes = additionalNotes?.trim()?.takeIf { it.isNotBlank() }?.take(500),
                latitude = latitude,
                longitude = longitude,
                areaName = areaName.trim().take(120),
                city = city.trim().ifBlank { "Jaipur" }.take(60),
                severity = severity.name,
                verificationStatus = VerificationStatus.UNVERIFIED.name,
                status = HazardStatus.PENDING.name,
                sourceType = sourceType.name,
                visibility = HazardVisibility.PUBLIC_MAP.name,
                demoData = demoData,
                aiConfidence = aiConfidence?.coerceIn(0.0, 1.0),
                aiSummary = aiSummary?.take(400),
                imageThumbBase64 = imageThumbBase64?.take(215_000)
            )

            docRef.set(hazard.toCreateMap()).await()

            // Append initial immutable history entry
            val historyRef = docRef.collection("history").document()
            val historyPayload = mapOf(
                "hazardId" to docRef.id,
                "reporterId" to uid,
                "visibility" to HazardVisibility.PUBLIC_MAP.name,
                "status" to HazardStatus.PENDING.name,
                "verificationStatus" to VerificationStatus.UNVERIFIED.name,
                "note" to if (demoData) "Sample demo hazard seeded" else "Citizen report submitted",
                "actorId" to uid,
                "actorName" to actorName,
                "createdAt" to FieldValue.serverTimestamp()
            )
            historyRef.set(historyPayload).await()

            // Create citizen notification if not a bulk demo seed
            if (!demoData) {
                val notifRef = db.collection("users").document(uid).collection("notifications").document()
                notifRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to "Report Submitted (${category.label})",
                        "message" to "Your report at ${hazard.areaName} (${docRef.id.take(8)}) is Pending Authority review.",
                        "relatedHazardId" to docRef.id,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun performAuthorityAction(
        hazard: RoadHazard,
        newStatus: HazardStatus,
        newVerification: VerificationStatus,
        newSeverity: HazardSeverity,
        assignedTeam: String?,
        statusNote: String
    ): Result<Unit> {
        val docPath = "hazards/${hazard.id}"
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Authentication required.")
            val uid = user.uid
            val actorName = (user.displayName?.takeIf { it.isNotBlank() } ?: "Authority Officer").take(80)
            require(hazard.id.isNotBlank()) { "Hazard ID missing." }
            require(statusNote.trim().length in 1..500) { "Status update note must be 1–500 characters." }

            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "verificationStatus" to newVerification.name,
                "severity" to newSeverity.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!assignedTeam.isNullOrBlank()) {
                updates["assignedTeam"] = assignedTeam.trim().take(100)
            }
            if (newStatus == HazardStatus.RESOLVED) {
                updates["resolvedAt"] = FieldValue.serverTimestamp()
            }
            if (newStatus == HazardStatus.REJECTED) {
                updates["visibility"] = HazardVisibility.PUBLIC_MAP.name // Reporter & history remain auditable; scoring excludes REJECTED
            }

            val hazardRef = db.collection("hazards").document(hazard.id)
            hazardRef.update(updates).await()

            // Append immutable history entry
            hazardRef.collection("history").document().set(
                mapOf(
                    "hazardId" to hazard.id,
                    "reporterId" to hazard.reporterId,
                    "visibility" to hazard.visibility,
                    "status" to newStatus.name,
                    "verificationStatus" to newVerification.name,
                    "note" to statusNote.trim().take(500),
                    "actorId" to uid,
                    "actorName" to actorName,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Notify citizen reporter
            if (hazard.reporterId.isNotBlank()) {
                db.collection("users").document(hazard.reporterId).collection("notifications").document().set(
                    mapOf(
                        "userId" to hazard.reporterId,
                        "title" to "Report ${newStatus.label}",
                        "message" to "Your ${hazard.parsedCategory().label} report at ${hazard.areaName} is now ${newStatus.label}. ${statusNote.trim()}",
                        "relatedHazardId" to hazard.id,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Record activity log
            db.collection("activity_logs").document().set(
                mapOf(
                    "actorId" to uid,
                    "actorName" to actorName,
                    "action" to "UPDATE_${newStatus.name}",
                    "targetId" to hazard.id,
                    "details" to "${hazard.areaName}: ${newVerification.label} · ${newStatus.label} (${statusNote.trim()})".take(500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addAuthorityNote(hazardId: String, noteText: String): Result<Unit> {
        val path = "hazards/$hazardId/authority_notes"
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Authentication required.")
            val trimmed = noteText.trim()
            require(trimmed.length in 1..500) { "Note must be 1–500 characters." }
            db.collection("hazards").document(hazardId).collection("authority_notes").document().set(
                mapOf(
                    "hazardId" to hazardId,
                    "authorId" to user.uid,
                    "authorName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Authority").take(80),
                    "note" to trimmed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(userId: String, notificationId: String): Result<Unit> {
        val path = "users/$userId/notifications/$notificationId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cannot update another user's notifications." }
            db.document(path).update(
                mapOf(
                    "read" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(userId: String, unreadIds: List<String>): Result<Unit> {
        if (unreadIds.isEmpty()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val batch = db.batch()
            unreadIds.take(40).forEach { nid ->
                val ref = db.collection("users").document(uid).collection("notifications").document(nid)
                batch.update(ref, mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/notifications")
            Result.failure(e)
        }
    }

    suspend fun recordSensorEvent(event: SensorEvent): Result<String> {
        var path = "sensor_events"
        return try {
            val uid = requireUserId()
            val ref = db.collection("sensor_events").document()
            path = ref.path
            val payload = event.copy(ownerId = uid).toCreateMap()
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun promoteSensorEventToHazard(event: SensorEvent, areaName: String): Result<String> {
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Authentication required.")
            val res = submitHazardReport(
                category = HazardCategory.POTHOLE,
                description = "Sensor anomaly promoted from ${event.deviceId} (${event.vehicleId}): vibration index ${String.format("%.1f", event.vibrationIndex)}/100.",
                additionalNotes = "Source: ${event.parsedSourceType().label}",
                latitude = event.latitude,
                longitude = event.longitude,
                areaName = areaName.ifBlank { "Sensor Corridor" },
                city = "Jaipur",
                severity = if (event.vibrationIndex >= 70.0) HazardSeverity.HIGH else HazardSeverity.MEDIUM,
                sourceType = HazardSourceType.SENSOR_VALIDATED,
                demoData = event.demoData
            )
            val newHazardId = res.getOrThrow()
            db.collection("sensor_events").document(event.id).update(
                mapOf(
                    "anomalyStatus" to SensorAnomalyStatus.VALIDATED_HAZARD.name,
                    "linkedHazardId" to newHazardId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("activity_logs").document().set(
                mapOf(
                    "actorId" to user.uid,
                    "actorName" to (user.displayName ?: "Authority").take(80),
                    "action" to "PROMOTE_SENSOR_EVENT",
                    "targetId" to newHazardId,
                    "details" to "Validated sensor event ${event.id} into road hazard $newHazardId",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(newHazardId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "sensor_events/${event.id}")
            Result.failure(e)
        }
    }

    suspend fun updatePreferredCity(userId: String, cityName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.document(path).update(
                mapOf(
                    "preferredCity" to cityName.take(60),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun grantAuthorityAccess(targetUid: String, displayName: String, department: String): Result<Unit> {
        val path = "authorities/$targetUid"
        return try {
            val adminUid = requireUserId()
            val grant = mapOf(
                "uid" to targetUid.trim(),
                "displayName" to displayName.trim().take(80),
                "department" to department.trim().take(100),
                "grantedBy" to adminUid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.document(path).set(grant).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Seeds clearly flagged DEMO DATA hazards and sensor telemetry for Jaipur startup pitch demos.
     */
    suspend fun seedJaipurDemoDataset(): Result<Int> {
        return try {
            val uid = requireUserId()
            val demoSpecs = listOf(
                Triple(HazardCategory.POTHOLE, HazardSeverity.HIGH, Triple(26.9158, 75.8042, "MI Road near Panch Batti")) to
                    "DEMO DATA: Cluster of deep asphalt potholes along left lane near Panch Batti signal.",
                Triple(HazardCategory.OPEN_MANHOLE, HazardSeverity.HIGH, Triple(26.9175, 75.8140, "MI Road / Ajmeri Gate")) to
                    "DEMO DATA: Uncovered utility manhole near kerb creating major hazard for two-wheelers.",
                Triple(HazardCategory.WATERLOGGING, HazardSeverity.MEDIUM, Triple(26.9218, 75.8224, "Badi Chaupar Approach")) to
                    "DEMO DATA: Standing drainage water obscuring road surface near intersection.",
                Triple(HazardCategory.DAMAGED_ROAD, HazardSeverity.MEDIUM, Triple(26.8920, 75.8065, "Tonk Road / Gandhi Nagar")) to
                    "DEMO DATA: Eroded bitumen strip (~40m) causing heavy vehicle braking.",
                Triple(HazardCategory.ROAD_CRACK, HazardSeverity.LOW, Triple(26.8668, 75.8102, "JLN Marg near WTP")) to
                    "DEMO DATA: Longitudinal surface cracking along service lane edge.",
                Triple(HazardCategory.ROAD_OBSTRUCTION, HazardSeverity.HIGH, Triple(26.8855, 75.7740, "Gopalpura Bypass")) to
                    "DEMO DATA: Unmarked trench excavation narrowing carriageway to single lane."
            )

            var count = 0
            for ((meta, desc) in demoSpecs) {
                val (cat, sev, loc) = meta
                val (lat, lon, area) = loc
                val res = submitHazardReport(
                    category = cat,
                    description = desc,
                    additionalNotes = "Seeded illustrative Jaipur demo dataset for route comparison.",
                    latitude = lat,
                    longitude = lon,
                    areaName = area,
                    city = "Jaipur",
                    severity = sev,
                    sourceType = HazardSourceType.DEMO_SAMPLE,
                    demoData = true
                )
                if (res.isSuccess) count++
            }

            // Seed 2 clearly marked demo ESP32 sensor events
            val demoSensors = listOf(
                SensorEvent(
                    ownerId = uid,
                    deviceId = "DEMO-ESP32-JPR01",
                    vehicleId = "DEMO-CAB-RJ14-01",
                    latitude = 26.9159,
                    longitude = 75.8044,
                    speedKmh = 28.0,
                    accelX = 1.4,
                    accelY = -2.1,
                    accelZ = 19.6,
                    vibrationIndex = 68.5,
                    anomalyStatus = SensorAnomalyStatus.POTENTIAL_ANOMALY.name,
                    sourceType = SensorSourceType.DEMO_SIMULATION.name,
                    visibility = "SHARED_DEMO",
                    demoData = true
                ),
                SensorEvent(
                    ownerId = uid,
                    deviceId = "DEMO-ESP32-JPR02",
                    vehicleId = "DEMO-2W-RJ14-09",
                    latitude = 26.8980,
                    longitude = 75.8082,
                    speedKmh = 36.0,
                    accelX = 0.3,
                    accelY = 0.5,
                    accelZ = 10.4,
                    vibrationIndex = 12.0,
                    anomalyStatus = SensorAnomalyStatus.NORMAL.name,
                    sourceType = SensorSourceType.DEMO_SIMULATION.name,
                    visibility = "SHARED_DEMO",
                    demoData = true
                )
            )
            demoSensors.forEach { recordSensorEvent(it) }

            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun unwrapAndThrowFirestore(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }
}
