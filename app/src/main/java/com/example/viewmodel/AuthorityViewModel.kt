package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SmartRoadRepository
import com.example.model.ActivityLog
import com.example.model.AuthorityNote
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.model.VerificationStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AuthorityFilters(
    val searchQuery: String = "",
    val status: HazardStatus? = null,
    val severity: HazardSeverity? = null,
    val category: HazardCategory? = null,
    val verification: VerificationStatus? = null
)

data class AuthorityDashboardMetrics(
    val total: Int = 0,
    val pending: Int = 0,
    val verified: Int = 0,
    val highSeverity: Int = 0,
    val assigned: Int = 0,
    val resolved: Int = 0,
    val resolutionRatePercent: Int = 0
)

class AuthorityViewModel(
    private val repository: SmartRoadRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _isAuthority = MutableStateFlow(false)
    val isAuthority: StateFlow<Boolean> = _isAuthority.asStateFlow()

    val isAdmin: Boolean
        get() = repository.isBootstrappedAdmin()

    private val _filters = MutableStateFlow(AuthorityFilters())
    val filters: StateFlow<AuthorityFilters> = _filters.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _selectedHazardId = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            _isAuthority.value = repository.checkIsAuthority(currentUserId)
        }
    }

    val allHazardsState: StateFlow<UiState<List<RoadHazard>>> = repository.observePublicHazards(currentUserId)
        .map<List<RoadHazard>, UiState<List<RoadHazard>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Failed to load authority hazards", root)
            emit(UiState.Error(root.localizedMessage ?: "Failed to load hazards"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val filteredHazards: StateFlow<List<RoadHazard>> = combine(allHazardsState, _filters) { state, f ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        val q = f.searchQuery.trim()
        list.filter { h ->
            val matchesQuery = q.isBlank() ||
                h.id.contains(q, ignoreCase = true) ||
                h.areaName.contains(q, ignoreCase = true) ||
                h.description.contains(q, ignoreCase = true)
            val matchesStatus = f.status == null || h.parsedStatus() == f.status
            val matchesSeverity = f.severity == null || h.parsedSeverity() == f.severity
            val matchesCategory = f.category == null || h.parsedCategory() == f.category
            val matchesVerification = f.verification == null || h.parsedVerification() == f.verification
            matchesQuery && matchesStatus && matchesSeverity && matchesCategory && matchesVerification
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val metrics: StateFlow<AuthorityDashboardMetrics> = allHazardsState.map { state ->
        val list = (state as? UiState.Success)?.data.orEmpty()
        val total = list.size
        val pending = list.count { it.parsedStatus() == HazardStatus.PENDING || it.parsedStatus() == HazardStatus.UNDER_REVIEW }
        val verified = list.count { it.parsedVerification() == VerificationStatus.VERIFIED }
        val high = list.count { it.parsedSeverity() == HazardSeverity.HIGH && it.parsedStatus() != HazardStatus.RESOLVED }
        val assigned = list.count { it.parsedStatus() == HazardStatus.ASSIGNED || it.parsedStatus() == HazardStatus.IN_PROGRESS }
        val resolved = list.count { it.parsedStatus() == HazardStatus.RESOLVED }
        val rate = if (total == 0) 0 else ((resolved * 100.0) / total).toInt()
        AuthorityDashboardMetrics(total, pending, verified, high, assigned, resolved, rate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AuthorityDashboardMetrics())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activityLogs: StateFlow<List<ActivityLog>> = _isAuthority
        .flatMapLatest { authOk ->
            if (!authOk) flowOf(emptyList())
            else repository.observeActivityLogs(currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing activity logs", fsErr ?: error)
                    emit(emptyList())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val authorityNotes: StateFlow<List<AuthorityNote>> = combine(_isAuthority, _selectedHazardId) { authOk, hid ->
        authOk to hid
    }.flatMapLatest { (authOk, hid) ->
        if (!authOk || hid.isNullOrBlank()) flowOf(emptyList())
        else repository.observeAuthorityNotes(hid, currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing authority notes", fsErr ?: error)
                emit(emptyList())
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun selectHazardForNotes(hazardId: String?) {
        _selectedHazardId.value = hazardId
    }

    fun updateFilters(transform: (AuthorityFilters) -> AuthorityFilters) {
        _filters.value = transform(_filters.value)
    }

    fun resetFilters() {
        _filters.value = AuthorityFilters()
    }

    fun updateHazardStatus(
        hazard: RoadHazard,
        newStatus: HazardStatus,
        newVerification: VerificationStatus,
        newSeverity: HazardSeverity,
        assignedTeam: String?,
        note: String
    ) {
        if (!_isAuthority.value) {
            _actionMessage.value = "Authority authorization required on backend."
            return
        }
        viewModelScope.launch {
            _isProcessing.value = true
            val res = repository.performAuthorityAction(
                hazard = hazard,
                newStatus = newStatus,
                newVerification = newVerification,
                newSeverity = newSeverity,
                assignedTeam = assignedTeam,
                statusNote = note
            )
            _isProcessing.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Updated report ${hazard.id.take(8)} to ${newStatus.label} & notified reporter." },
                onFailure = { e -> "Update failed: ${e.localizedMessage ?: "Permission denied"}" }
            )
        }
    }

    fun addInternalNote(hazardId: String, noteText: String) {
        if (!_isAuthority.value) return
        viewModelScope.launch {
            val res = repository.addAuthorityNote(hazardId, noteText)
            _actionMessage.value = res.fold(
                onSuccess = { "Private authority note saved." },
                onFailure = { e -> "Failed to save note: ${e.localizedMessage}" }
            )
        }
    }

    fun grantAuthority(targetUid: String, displayName: String, department: String) {
        if (!isAdmin) return
        viewModelScope.launch {
            val res = repository.grantAuthorityAccess(targetUid, displayName, department)
            _actionMessage.value = res.fold(
                onSuccess = { "Granted Authority access to UID $targetUid." },
                onFailure = { e -> "Grant failed: ${e.localizedMessage}" }
            )
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val TAG = "AuthorityVM"
    }
}
