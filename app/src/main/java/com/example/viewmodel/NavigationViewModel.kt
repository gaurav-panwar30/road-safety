package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.CityConfig
import com.example.core.CityPreset
import com.example.data.GeocodingResult
import com.example.data.OsmRoutingService
import com.example.data.RoutingProvider
import com.example.data.RoutingResult
import com.example.data.SmartRoadRepository
import com.example.domain.RouteScoringEngine
import com.example.model.GeoPointData
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.model.PlaceSuggestion
import com.example.model.RoadHazard
import com.example.model.RouteAlternative
import com.example.model.RoutePreferences
import com.example.model.ScoredRoute
import com.example.model.ScoringWeights
import com.example.model.VerificationStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class HazardMapFilter(val label: String) {
    ALL("All Hazards"),
    HIGH_ONLY("High Severity"),
    VERIFIED_ONLY("Verified Only"),
    POTHOLES("Potholes & Cracks"),
    WATERLOGGING("Waterlogging & Manholes")
}

data class RouteSearchState(
    val selectedCity: CityPreset = CityConfig.JAIPUR,
    val originQuery: String = CityConfig.JAIPUR.landmarks[0].shortName,
    val destinationQuery: String = CityConfig.JAIPUR.landmarks[2].shortName,
    val resolvedOriginLabel: String = CityConfig.JAIPUR.landmarks[0].shortName,
    val resolvedDestinationLabel: String = CityConfig.JAIPUR.landmarks[2].shortName,
    val originPoint: GeoPointData = GeoPointData(
        CityConfig.JAIPUR.landmarks[0].lat,
        CityConfig.JAIPUR.landmarks[0].lon
    ),
    val destinationPoint: GeoPointData = GeoPointData(
        CityConfig.JAIPUR.landmarks[2].lat,
        CityConfig.JAIPUR.landmarks[2].lon
    ),
    val suggestions: List<PlaceSuggestion> = emptyList(),
    val activeFieldIsOrigin: Boolean = false,
    val isSearchingPlaces: Boolean = false,
    val placeSearchError: String? = null,
    val isRouting: Boolean = false,
    val routingError: String? = null,
    val routingNote: String? = null,
    val rawRoutes: List<RouteAlternative> = emptyList(),
    val selectedRouteId: String? = null,
    val selectedHazard: RoadHazard? = null,
    val mapFilter: HazardMapFilter = HazardMapFilter.ALL,
    val scoringWeights: ScoringWeights = ScoringWeights(),
    val preferences: RoutePreferences = RoutePreferences()
)

class NavigationViewModel(
    private val repository: SmartRoadRepository?,
    private val currentUserId: String?,
    private val routingProvider: RoutingProvider = OsmRoutingService()
) : ViewModel() {

    private val _searchState = MutableStateFlow(RouteSearchState())
    val searchState: StateFlow<RouteSearchState> = _searchState.asStateFlow()

    val hazardsState: StateFlow<UiState<List<RoadHazard>>> = (
        if (repository != null && !currentUserId.isNullOrBlank()) {
            repository.observePublicHazards(currentUserId)
                .map<List<RoadHazard>, UiState<List<RoadHazard>>> { list ->
                    UiState.Success(list.filter { it.isActiveOnMap() })
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val root = firestoreError ?: error
                    Log.w(TAG, "Failed to observe public hazards", root)
                    emit(UiState.Error(root.localizedMessage ?: "Failed to load road hazards"))
                }
        } else {
            flowOf<UiState<List<RoadHazard>>>(UiState.Success(emptyList()))
        }
        ).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val filteredHazards: StateFlow<List<RoadHazard>> = combine(hazardsState, _searchState) { hState, sState ->
        val all = (hState as? UiState.Success)?.data.orEmpty()
        when (sState.mapFilter) {
            HazardMapFilter.ALL -> all
            HazardMapFilter.HIGH_ONLY -> all.filter { it.parsedSeverity() == HazardSeverity.HIGH }
            HazardMapFilter.VERIFIED_ONLY -> all.filter { it.parsedVerification() == VerificationStatus.VERIFIED }
            HazardMapFilter.POTHOLES -> all.filter {
                val c = it.parsedCategory()
                c == HazardCategory.POTHOLE || c == HazardCategory.ROAD_CRACK || c == HazardCategory.DAMAGED_ROAD
            }
            HazardMapFilter.WATERLOGGING -> all.filter {
                val c = it.parsedCategory()
                c == HazardCategory.WATERLOGGING || c == HazardCategory.OPEN_MANHOLE || c == HazardCategory.BROKEN_MANHOLE_COVER
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    val scoredRoutes: StateFlow<List<ScoredRoute>> = combine(hazardsState, _searchState) { hState, sState ->
        if (sState.rawRoutes.isEmpty()) return@combine emptyList()
        val hazards = (hState as? UiState.Success)?.data.orEmpty()
        RouteScoringEngine(sState.scoringWeights, sState.preferences).scoreRoutes(sState.rawRoutes, hazards)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    private var geocodeJob: Job? = null
    private var routingJob: Job? = null

    init {
        // Load default OSRM routes immediately on screen open so the map shows live routes right away
        findRoutes()
    }

    fun selectCity(city: CityPreset) {
        val origin = city.landmarks.firstOrNull()
        val dest = city.landmarks.getOrNull(1) ?: origin
        val origName = origin?.shortName ?: city.name
        val destName = dest?.shortName ?: city.name
        _searchState.value = _searchState.value.copy(
            selectedCity = city,
            originQuery = origName,
            destinationQuery = destName,
            resolvedOriginLabel = origName,
            resolvedDestinationLabel = destName,
            originPoint = origin?.let { GeoPointData(it.lat, it.lon) } ?: GeoPointData(city.centerLat, city.centerLon),
            destinationPoint = dest?.let { GeoPointData(it.lat, it.lon) } ?: GeoPointData(city.centerLat, city.centerLon),
            rawRoutes = emptyList(),
            selectedRouteId = null,
            routingNote = null,
            routingError = null
        )
        findRoutes()
    }

    fun onOriginQueryChanged(text: String) {
        _searchState.value = _searchState.value.copy(
            originQuery = text,
            activeFieldIsOrigin = true,
            placeSearchError = null
        )
        schedulePlaceSearch(text)
    }

    fun onDestinationQueryChanged(text: String) {
        _searchState.value = _searchState.value.copy(
            destinationQuery = text,
            activeFieldIsOrigin = false,
            placeSearchError = null
        )
        schedulePlaceSearch(text)
    }

    private fun schedulePlaceSearch(query: String) {
        geocodeJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _searchState.value = _searchState.value.copy(suggestions = emptyList(), isSearchingPlaces = false)
            return
        }
        val city = _searchState.value.selectedCity
        val matchingPresets = city.landmarks.filter {
            it.shortName.contains(trimmed, ignoreCase = true) ||
                it.displayName.contains(trimmed, ignoreCase = true)
        }
        _searchState.value = _searchState.value.copy(suggestions = matchingPresets)

        geocodeJob = viewModelScope.launch {
            delay(450)
            _searchState.value = _searchState.value.copy(isSearchingPlaces = true)
            when (val res = routingProvider.searchPlaces(trimmed, city.name)) {
                is GeocodingResult.Success -> {
                    val combined = (matchingPresets + res.suggestions).distinctBy { it.shortName }
                    _searchState.value = _searchState.value.copy(
                        suggestions = combined.take(6),
                        isSearchingPlaces = false,
                        placeSearchError = null
                    )
                }
                is GeocodingResult.Error -> {
                    _searchState.value = _searchState.value.copy(
                        isSearchingPlaces = false,
                        placeSearchError = res.message
                    )
                }
            }
        }
    }

    fun selectSuggestion(suggestion: PlaceSuggestion, isOrigin: Boolean) {
        val current = _searchState.value
        _searchState.value = if (isOrigin) {
            current.copy(
                originQuery = suggestion.shortName,
                resolvedOriginLabel = suggestion.shortName,
                originPoint = GeoPointData(suggestion.lat, suggestion.lon),
                suggestions = emptyList(),
                placeSearchError = null
            )
        } else {
            current.copy(
                destinationQuery = suggestion.shortName,
                resolvedDestinationLabel = suggestion.shortName,
                destinationPoint = GeoPointData(suggestion.lat, suggestion.lon),
                suggestions = emptyList(),
                placeSearchError = null
            )
        }
    }

    fun setOriginFromCoordinates(lat: Double, lon: Double, label: String) {
        _searchState.value = _searchState.value.copy(
            originQuery = label,
            resolvedOriginLabel = label,
            originPoint = GeoPointData(lat, lon),
            suggestions = emptyList()
        )
    }

    fun setDestinationFromCoordinates(lat: Double, lon: Double, label: String) {
        _searchState.value = _searchState.value.copy(
            destinationQuery = label,
            resolvedDestinationLabel = label,
            destinationPoint = GeoPointData(lat, lon),
            suggestions = emptyList()
        )
    }

    fun swapOriginDestination() {
        val s = _searchState.value
        _searchState.value = s.copy(
            originQuery = s.destinationQuery,
            destinationQuery = s.originQuery,
            resolvedOriginLabel = s.resolvedDestinationLabel,
            resolvedDestinationLabel = s.resolvedOriginLabel,
            originPoint = s.destinationPoint,
            destinationPoint = s.originPoint,
            suggestions = emptyList()
        )
    }

    fun clearSuggestions() {
        _searchState.value = _searchState.value.copy(suggestions = emptyList())
    }

    private suspend fun resolvePointIfQueryEdited(
        query: String,
        lastResolvedLabel: String,
        currentPoint: GeoPointData,
        city: CityPreset
    ): Pair<GeoPointData, String>? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.equals(lastResolvedLabel, ignoreCase = true)) {
            return currentPoint to lastResolvedLabel
        }
        val preset = city.landmarks.firstOrNull {
            it.shortName.equals(trimmed, ignoreCase = true) ||
                it.shortName.contains(trimmed, ignoreCase = true) ||
                it.displayName.contains(trimmed, ignoreCase = true)
        }
        if (preset != null) {
            return GeoPointData(preset.lat, preset.lon) to preset.shortName
        }
        return when (val geo = routingProvider.searchPlaces(trimmed, city.name)) {
            is GeocodingResult.Success -> {
                val first = geo.suggestions.firstOrNull() ?: return null
                GeoPointData(first.lat, first.lon) to first.shortName
            }
            is GeocodingResult.Error -> null
        }
    }

    fun findRoutes() {
        routingJob?.cancel()
        routingJob = viewModelScope.launch {
            val s = _searchState.value
            _searchState.value = s.copy(
                isRouting = true,
                routingError = null,
                routingNote = null,
                suggestions = emptyList()
            )

            val resolvedOrigin = resolvePointIfQueryEdited(
                query = s.originQuery,
                lastResolvedLabel = s.resolvedOriginLabel,
                currentPoint = s.originPoint,
                city = s.selectedCity
            )
            if (resolvedOrigin == null) {
                _searchState.value = _searchState.value.copy(
                    isRouting = false,
                    routingError = "Could not find starting location \"${s.originQuery.trim()}\". Pick a suggestion or landmark chip."
                )
                return@launch
            }

            val resolvedDest = resolvePointIfQueryEdited(
                query = s.destinationQuery,
                lastResolvedLabel = s.resolvedDestinationLabel,
                currentPoint = s.destinationPoint,
                city = s.selectedCity
            )
            if (resolvedDest == null) {
                _searchState.value = _searchState.value.copy(
                    isRouting = false,
                    routingError = "Could not find destination \"${s.destinationQuery.trim()}\". Pick a suggestion or landmark chip."
                )
                return@launch
            }

            val (originPt, originLabel) = resolvedOrigin
            val (destPt, destLabel) = resolvedDest

            _searchState.value = _searchState.value.copy(
                originPoint = originPt,
                resolvedOriginLabel = originLabel,
                destinationPoint = destPt,
                resolvedDestinationLabel = destLabel
            )

            when (val res = routingProvider.fetchRoutes(originPt, destPt)) {
                is RoutingResult.Success -> {
                    val hazards = (hazardsState.value as? UiState.Success)?.data.orEmpty()
                    val sNow = _searchState.value
                    val scored = RouteScoringEngine(sNow.scoringWeights, sNow.preferences).scoreRoutes(res.routes, hazards)
                    _searchState.value = sNow.copy(
                        isRouting = false,
                        rawRoutes = res.routes,
                        selectedRouteId = scored.firstOrNull()?.route?.id ?: res.routes.firstOrNull()?.id,
                        routingNote = res.note,
                        routingError = null
                    )
                }
                is RoutingResult.Error -> {
                    _searchState.value = _searchState.value.copy(
                        isRouting = false,
                        rawRoutes = emptyList(),
                        selectedRouteId = null,
                        routingError = res.message
                    )
                }
            }
        }
    }

    fun selectRoute(routeId: String) {
        _searchState.value = _searchState.value.copy(selectedRouteId = routeId)
    }

    fun selectHazard(hazard: RoadHazard?) {
        _searchState.value = _searchState.value.copy(selectedHazard = hazard)
    }

    fun setMapFilter(filter: HazardMapFilter) {
        _searchState.value = _searchState.value.copy(mapFilter = filter)
    }

    fun updateWeights(weights: ScoringWeights) {
        _searchState.value = _searchState.value.copy(scoringWeights = weights)
    }

    fun updatePreferences(transform: (RoutePreferences) -> RoutePreferences) {
        val updated = transform(_searchState.value.preferences)
        _searchState.value = _searchState.value.copy(preferences = updated)
        val raw = _searchState.value.rawRoutes
        if (raw.isNotEmpty()) {
            val hazards = (hazardsState.value as? UiState.Success)?.data.orEmpty()
            val rescored = RouteScoringEngine(_searchState.value.scoringWeights, updated).scoreRoutes(raw, hazards)
            _searchState.value = _searchState.value.copy(
                selectedRouteId = rescored.firstOrNull()?.route?.id ?: _searchState.value.selectedRouteId
            )
        }
    }

    private companion object {
        const val TAG = "NavigationVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
