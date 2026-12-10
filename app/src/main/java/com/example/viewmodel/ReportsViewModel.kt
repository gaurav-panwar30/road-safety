package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SmartRoadRepository
import com.example.model.HazardCategory
import com.example.model.HazardHistoryEntry
import com.example.model.HazardSeverity
import com.example.model.HazardSourceType
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.model.UserNotification
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SubmitReportUiState(
    val isSubmitting: Boolean = false,
    val successReportId: String? = null,
    val errorMessage: String? = null
)

class ReportsViewModel(
    private val repository: SmartRoadRepository,
    private val currentUserId: String
) : ViewModel() {

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", fsErr ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val myReportsState: StateFlow<UiState<List<RoadHazard>>> = repository.observeMyReports(currentUserId)
        .map<List<RoadHazard>, UiState<List<RoadHazard>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing my reports", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load your reports"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val notificationsState: StateFlow<UiState<List<UserNotification>>> = repository.observeNotifications(currentUserId)
        .map<List<UserNotification>, UiState<List<UserNotification>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing notifications", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load notifications"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _selectedHazardId = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedHazardHistory: StateFlow<List<HazardHistoryEntry>> = _selectedHazardId
        .flatMapLatest { hazardId ->
            if (hazardId.isNullOrBlank()) flowOf(emptyList())
            else repository.observeHazardHistory(hazardId, currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing history", fsErr ?: error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _submitState = MutableStateFlow(SubmitReportUiState())
    val submitState: StateFlow<SubmitReportUiState> = _submitState.asStateFlow()

    private val _demoSeedMessage = MutableStateFlow<String?>(null)
    val demoSeedMessage: StateFlow<String?> = _demoSeedMessage.asStateFlow()

    private val _statusFilter = MutableStateFlow<HazardStatus?>(null)
    val statusFilter: StateFlow<HazardStatus?> = _statusFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun setSelectedHazardForHistory(hazardId: String?) {
        _selectedHazardId.value = hazardId
    }

    fun setStatusFilter(status: HazardStatus?) {
        _statusFilter.value = status
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun submitReport(
        category: HazardCategory,
        description: String,
        additionalNotes: String?,
        latitude: Double,
        longitude: Double,
        areaName: String,
        city: String,
        severity: HazardSeverity,
        isAiAssisted: Boolean,
        aiConfidence: Double?,
        aiSummary: String?,
        imageThumbBase64: String?
    ) {
        viewModelScope.launch {
            _submitState.value = SubmitReportUiState(isSubmitting = true)
            val result = repository.submitHazardReport(
                category = category,
                description = description,
                additionalNotes = additionalNotes,
                latitude = latitude,
                longitude = longitude,
                areaName = areaName,
                city = city,
                severity = severity,
                sourceType = if (isAiAssisted) HazardSourceType.AI_ASSISTED else HazardSourceType.CITIZEN,
                aiConfidence = aiConfidence,
                aiSummary = aiSummary,
                imageThumbBase64 = imageThumbBase64,
                demoData = false
            )
            _submitState.value = result.fold(
                onSuccess = { id -> SubmitReportUiState(isSubmitting = false, successReportId = id) },
                onFailure = { e -> SubmitReportUiState(isSubmitting = false, errorMessage = e.localizedMessage ?: "Failed to submit report.") }
            )
        }
    }

    fun resetSubmitState() {
        _submitState.value = SubmitReportUiState()
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(currentUserId, notificationId)
        }
    }

    fun markAllNotificationsRead() {
        val current = (notificationsState.value as? UiState.Success)?.data.orEmpty()
        val unread = current.filter { !it.read }.map { it.id }
        if (unread.isEmpty()) return
        viewModelScope.launch {
            repository.markAllNotificationsRead(currentUserId, unread)
        }
    }

    fun updatePreferredCity(cityName: String) {
        viewModelScope.launch {
            repository.updatePreferredCity(currentUserId, cityName)
        }
    }

    fun seedJaipurDemoDataset() {
        viewModelScope.launch {
            _demoSeedMessage.value = "Seeding Jaipur demo dataset..."
            val res = repository.seedJaipurDemoDataset()
            _demoSeedMessage.value = res.fold(
                onSuccess = { n -> "Loaded $n clearly marked DEMO DATA hazards and 2 sample sensor events for Jaipur." },
                onFailure = { e -> "Demo seed failed: ${e.localizedMessage ?: "Unknown error"}" }
            )
        }
    }

    fun clearDemoSeedMessage() {
        _demoSeedMessage.value = null
    }

    private companion object {
        const val TAG = "ReportsVM"
    }
}
