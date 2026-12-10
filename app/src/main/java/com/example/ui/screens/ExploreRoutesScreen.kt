package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CityConfig
import com.example.model.RoadHazard
import com.example.model.RouteLabel
import com.example.model.RoutePreferences
import com.example.model.ScoredRoute
import com.example.model.ScoringWeights
import com.example.ui.components.DemoDataBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.HazardStatusBadge
import com.example.ui.components.ImageUtils
import com.example.ui.components.LocationHelper
import com.example.ui.components.OsmMapView
import com.example.ui.components.SeverityBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VerificationBadge
import com.example.ui.components.formatDistanceKm
import com.example.ui.components.formatDurationMin
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AlternativeBlue
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.HazardAmberContainer
import com.example.ui.theme.HazardAmberOnContainer
import com.example.ui.theme.HighPriorityRed
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.RecommendedGreenContainer
import com.example.ui.theme.RecommendedGreenOnContainer
import com.example.ui.theme.Slate500
import com.example.viewmodel.HazardMapFilter
import com.example.viewmodel.NavigationViewModel
import com.example.viewmodel.ReportsViewModel
import com.example.viewmodel.UiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreRoutesScreen(
    navViewModel: NavigationViewModel,
    reportsViewModel: ReportsViewModel? = null,
    onNavigateToReport: () -> Unit,
    onRequestSignIn: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val searchState by navViewModel.searchState.collectAsStateWithLifecycle()
    val hazardsState by navViewModel.hazardsState.collectAsStateWithLifecycle()
    val filteredHazards by navViewModel.filteredHazards.collectAsStateWithLifecycle()
    val scoredRoutes by navViewModel.scoredRoutes.collectAsStateWithLifecycle()
    val demoSeedMsg by (reportsViewModel?.demoSeedMessage?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })

    var locationNotice by remember { mutableStateOf<String?>(null) }
    var showWeightsSheet by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                val coords = LocationHelper.fetchCurrentCoordinates(context)
                if (coords != null) {
                    navViewModel.setOriginFromCoordinates(coords.first, coords.second, "Current GPS Location")
                    locationNotice = null
                } else {
                    locationNotice = "GPS fix unavailable right now. Enter a starting area or select a preset."
                }
            }
        } else {
            locationNotice = "Location permission declined. You can enter any starting point manually."
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
    ) {
        // Guest Map Banner when browsing without Google Sign-In
        if (reportsViewModel == null && onRequestSignIn != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Guest Map Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Sign in with Google to view community hazard reports or submit new ones.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(onClick = onRequestSignIn) {
                            Text("Sign In")
                        }
                    }
                }
            }
        }

        // City Selector + Pitch Tagline Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SmartRoad Navigation",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Compare distance, time, and reported road hazards",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showWeightsSheet = true },
                    modifier = Modifier.testTag("scoring_weights_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Configure scoring weights", tint = BrandBlue)
                }
            }
        }

        // City Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CityConfig.SUPPORTED_CITIES.forEach { city ->
                    FilterChip(
                        selected = searchState.selectedCity.name == city.name,
                        onClick = { navViewModel.selectCity(city) },
                        label = { Text("${city.name} Pilot") }
                    )
                }
            }
        }

        // Route Search Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchState.originQuery,
                            onValueChange = { navViewModel.onOriginQueryChanged(it) },
                            label = { Text("Starting location") },
                            leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrandBlue) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("origin_input")
                        )
                        IconButton(
                            onClick = {
                                val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                if (hasFine || hasCoarse) {
                                    scope.launch {
                                        val coords = LocationHelper.fetchCurrentCoordinates(context)
                                        if (coords != null) {
                                            navViewModel.setOriginFromCoordinates(coords.first, coords.second, "Current GPS Location")
                                            locationNotice = null
                                        } else {
                                            locationNotice = "GPS signal unavailable on this device. Try a landmark preset."
                                        }
                                    }
                                } else {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.ACCESS_FINE_LOCATION
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.testTag("use_current_location_button")
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = "Use current GPS location", tint = BrandBlue)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchState.destinationQuery,
                            onValueChange = { navViewModel.onDestinationQueryChanged(it) },
                            label = { Text("Destination") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = RecommendedGreen) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("destination_input")
                        )
                        IconButton(
                            onClick = { navViewModel.swapOriginDestination() },
                            modifier = Modifier.testTag("swap_locations_button")
                        ) {
                            Icon(Icons.Default.SwapVert, contentDescription = "Swap origin and destination")
                        }
                    }

                    // Suggestions dropdown
                    if (searchState.suggestions.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                searchState.suggestions.forEachIndexed { idx, sug ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navViewModel.selectSuggestion(sug, searchState.activeFieldIsOrigin)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sug.shortName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                sug.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        if (sug.isPreset) {
                                            StatusPill(
                                                text = "Preset",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    if (idx < searchState.suggestions.lastIndex) {
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }

                    if (locationNotice != null) {
                        Text(
                            text = locationNotice!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = HazardAmberOnContainer
                        )
                    }

                    // Quick Landmark Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        searchState.selectedCity.landmarks.take(5).forEach { landmark ->
                            OutlinedButton(
                                onClick = {
                                    navViewModel.selectSuggestion(landmark, isOrigin = false)
                                    navViewModel.findRoutes()
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("→ ${landmark.shortName}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Route Preference Chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Route Preferences",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = searchState.preferences.avoidTolls,
                                onClick = {
                                    navViewModel.updatePreferences { it.copy(avoidTolls = !it.avoidTolls) }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Toll, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Avoid Tolls") },
                                modifier = Modifier.testTag("pref_avoid_tolls_chip")
                            )
                            FilterChip(
                                selected = searchState.preferences.avoidUnpavedRoads,
                                onClick = {
                                    navViewModel.updatePreferences { it.copy(avoidUnpavedRoads = !it.avoidUnpavedRoads) }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Terrain, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Avoid Unpaved") },
                                modifier = Modifier.testTag("pref_avoid_unpaved_chip")
                            )
                            FilterChip(
                                selected = searchState.preferences.avoidSharpCurves,
                                onClick = {
                                    navViewModel.updatePreferences { it.copy(avoidSharpCurves = !it.avoidSharpCurves) }
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Gesture, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text("Avoid Sharp Curves") },
                                modifier = Modifier.testTag("pref_avoid_curves_chip")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { navViewModel.findRoutes() },
                            enabled = !searchState.isRouting,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("search_routes_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                        ) {
                            if (searchState.isRouting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Calculating...")
                            } else {
                                Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Compare Routes")
                            }
                        }

                        OutlinedButton(
                            onClick = onNavigateToReport,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("quick_report_button")
                        ) {
                            Text("Report Hazard")
                        }
                    }

                    Text(
                        text = "Routes retrieved live from OSRM (road geometry & nominal speeds; live traffic is not integrated).",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate500
                    )
                }
            }
        }

        // Hazard Filters Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HazardMapFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = searchState.mapFilter == filter,
                        onClick = { navViewModel.setMapFilter(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }
        }

        // Interactive OpenStreetMap
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column {
                    OsmMapView(
                        centerLat = searchState.selectedCity.centerLat,
                        centerLon = searchState.selectedCity.centerLon,
                        zoomLevel = searchState.selectedCity.defaultZoom,
                        originPoint = searchState.originPoint,
                        destinationPoint = searchState.destinationPoint,
                        routes = scoredRoutes,
                        selectedRouteId = searchState.selectedRouteId,
                        hazards = filteredHazards,
                        onRouteClicked = { navViewModel.selectRoute(it) },
                        onHazardClicked = { navViewModel.selectHazard(it) },
                        onCenterMyLocation = {
                            navViewModel.setOriginFromCoordinates(
                                searchState.selectedCity.centerLat,
                                searchState.selectedCity.centerLon,
                                "${searchState.selectedCity.name} Center"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(310.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${filteredHazards.size} active hazard(s) shown · Tap markers or route lines",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Seed Demo Prompt if database currently has 0 hazards
        if (reportsViewModel != null && hazardsState is UiState.Success && (hazardsState as UiState.Success<List<RoadHazard>>).data.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = HazardAmberContainer),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DemoDataBadge("DEMO DATASET AVAILABLE")
                        }
                        Text(
                            text = "No road hazard reports are in the database yet. Load the illustrative Jaipur pitch demo dataset (clearly marked as DEMO DATA) or submit your own report.",
                            style = MaterialTheme.typography.bodySmall,
                            color = HazardAmberOnContainer
                        )
                        Button(
                            onClick = { reportsViewModel.seedJaipurDemoDataset() },
                            modifier = Modifier.testTag("seed_demo_button")
                        ) {
                            Text("Load Jaipur Demo Hazards")
                        }
                    }
                }
            }
        }

        if (demoSeedMsg != null && reportsViewModel != null) {
            item {
                Surface(
                    color = RecommendedGreenContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = demoSeedMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = RecommendedGreenOnContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { reportsViewModel.clearDemoSeedMessage() }) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // Routing Error / Note
        if (searchState.routingError != null) {
            item { ErrorStateCard(message = searchState.routingError!!) }
        }
        if (searchState.routingNote != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                        Text(searchState.routingNote!!, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Route Comparison Cards
        if (scoredRoutes.isNotEmpty()) {
            item {
                Text(
                    text = "Route Comparison (${scoredRoutes.size} genuine OSRM route${if (scoredRoutes.size > 1) "s" else ""})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(scoredRoutes, key = { it.route.id }) { scored ->
                RouteComparisonCard(
                    scored = scored,
                    isSelected = scored.route.id == searchState.selectedRouteId,
                    onClick = { navViewModel.selectRoute(scored.route.id) }
                )
            }
        } else if (!searchState.isRouting && searchState.routingError == null) {
            item {
                EmptyStateCard(
                    title = "Ready to compare routes",
                    subtitle = "Choose a starting point and destination above, then tap Compare Routes to fetch real OSRM corridors and score road hazards.",
                    icon = Icons.AutoMirrored.Filled.AltRoute
                )
            }
        }
    }

    // Hazard Marker Details Sheet
    val selectedHazard = searchState.selectedHazard
    if (selectedHazard != null) {
        ModalBottomSheet(onDismissRequest = { navViewModel.selectHazard(null) }) {
            HazardMarkerBottomSheet(
                hazard = selectedHazard,
                onDismiss = { navViewModel.selectHazard(null) }
            )
        }
    }

    // Route Preferences & Scoring Weights Configuration Sheet
    if (showWeightsSheet) {
        ModalBottomSheet(onDismissRequest = { showWeightsSheet = false }) {
            ScoringWeightsSheet(
                currentWeights = searchState.scoringWeights,
                currentPreferences = searchState.preferences,
                onApply = { weights, prefs ->
                    navViewModel.updateWeights(weights)
                    navViewModel.updatePreferences { prefs }
                    showWeightsSheet = false
                },
                onReset = {
                    navViewModel.updateWeights(ScoringWeights())
                    navViewModel.updatePreferences { RoutePreferences() }
                    showWeightsSheet = false
                }
            )
        }
    }
}

@Composable
private fun RouteComparisonCard(
    scored: ScoredRoute,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val labelColor = when (scored.label) {
        RouteLabel.RECOMMENDED -> RecommendedGreen
        RouteLabel.SHORTEST -> HighPriorityRed
        RouteLabel.ALTERNATIVE -> AlternativeBlue
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("route_card_${scored.route.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) labelColor.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) labelColor else MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = scored.label.title,
                    containerColor = labelColor.copy(alpha = 0.16f),
                    contentColor = labelColor
                )
                Text(
                    text = "Score: ${String.format("%.1f", scored.normalizedScore)} / 100",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = scored.route.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(16.dp), tint = BrandBlue)
                    Text(formatDistanceKm(scored.route.distanceMeters), style = MaterialTheme.typography.labelLarge)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = BrandBlue)
                    Text(formatDurationMin(scored.route.durationSeconds), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    text = "${scored.breakdown.deduplicatedHazardCount} hazard(s)",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (scored.breakdown.highSeverityCount > 0) HighPriorityRed else MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = "Severity: ${scored.breakdown.highSeverityCount} High · ${scored.breakdown.mediumSeverityCount} Med · ${scored.breakdown.lowSeverityCount} Low  |  Reports: ${scored.breakdown.verifiedCount} Verified · ${scored.breakdown.unverifiedCount} Unverified",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = scored.explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (scored.preferenceNotes.isNotEmpty()) {
                Text(
                    text = "Preferences: ${scored.preferenceNotes.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelMedium,
                    color = BrandBlue
                )
            }

            Text(
                text = "${scored.coverageLevel.label} · Display guidance only, not a safety guarantee.",
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
    }
}

@Composable
private fun HazardMarkerBottomSheet(
    hazard: RoadHazard,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = hazard.parsedCategory().label,
                style = MaterialTheme.typography.titleLarge
            )
            if (hazard.demoData) {
                DemoDataBadge()
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeverityBadge(hazard.parsedSeverity())
            VerificationBadge(hazard.parsedVerification())
            HazardStatusBadge(hazard.parsedStatus())
        }

        Text(
            text = "${hazard.areaName}, ${hazard.city}",
            style = MaterialTheme.typography.titleSmall,
            color = BrandBlue
        )
        Text(
            text = hazard.description,
            style = MaterialTheme.typography.bodyMedium
        )

        val thumb = remember(hazard.imageThumbBase64) {
            ImageUtils.decodeBase64Bitmap(hazard.imageThumbBase64)
        }
        if (thumb != null) {
            Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = "Hazard photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
        }

        Text(
            text = "Source: ${hazard.parsedSourceType().label} · Reported ${formatTimestamp(hazard.createdAt?.toDate()?.time)}",
            style = MaterialTheme.typography.labelSmall,
            color = Slate500
        )

        if (!hazard.assignedTeam.isNullOrBlank()) {
            Text(
                text = "Assigned Maintenance Team: ${hazard.assignedTeam}",
                style = MaterialTheme.typography.bodySmall,
                color = RecommendedGreen
            )
        }

        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Text("Close")
        }
    }
}

@Composable
private fun ScoringWeightsSheet(
    currentWeights: ScoringWeights,
    currentPreferences: RoutePreferences,
    onApply: (ScoringWeights, RoutePreferences) -> Unit,
    onReset: () -> Unit
) {
    var dist by remember { mutableStateOf(currentWeights.distanceWeight.toFloat()) }
    var dur by remember { mutableStateOf(currentWeights.durationWeight.toFloat()) }
    var exp by remember { mutableStateOf(currentWeights.hazardExposureWeight.toFloat()) }
    var sev by remember { mutableStateOf(currentWeights.hazardSeverityWeight.toFloat()) }

    var avoidTolls by remember { mutableStateOf(currentPreferences.avoidTolls) }
    var avoidUnpaved by remember { mutableStateOf(currentPreferences.avoidUnpavedRoads) }
    var avoidCurves by remember { mutableStateOf(currentPreferences.avoidSharpCurves) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Route Preferences & Scoring", style = MaterialTheme.typography.titleLarge)
        Text(
            "Choose road features to avoid and tune how SmartRoad ranks OSRM route alternatives.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        PreferenceToggleRow(
            title = "Avoid Toll Roads",
            subtitle = "Penalizes routes with toll or expressway step hints.",
            checked = avoidTolls,
            onCheckedChange = { avoidTolls = it }
        )
        PreferenceToggleRow(
            title = "Avoid Unpaved Roads",
            subtitle = "Penalizes dirt/track steps and damaged-surface reports.",
            checked = avoidUnpaved,
            onCheckedChange = { avoidUnpaved = it }
        )
        PreferenceToggleRow(
            title = "Avoid Sharp Curves",
            subtitle = "Scores route geometry bends (>= 55° turns) and sharp maneuvers.",
            checked = avoidCurves,
            onCheckedChange = { avoidCurves = it }
        )

        HorizontalDivider()
        Text("Scoring Weights", style = MaterialTheme.typography.titleMedium)

        WeightSlider("Distance (${(dist * 100).toInt()}%)", dist) { dist = it }
        WeightSlider("Estimated Time (${(dur * 100).toInt()}%)", dur) { dur = it }
        WeightSlider("Hazard Exposure (${(exp * 100).toInt()}%)", exp) { exp = it }
        WeightSlider("Hazard Severity (${(sev * 100).toInt()}%)", sev) { sev = it }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Text("Reset Defaults")
            }
            Button(
                onClick = {
                    val sum = (dist + dur + exp + sev).coerceAtLeast(0.01f)
                    onApply(
                        currentWeights.copy(
                            distanceWeight = (dist / sum).toDouble(),
                            durationWeight = (dur / sum).toDouble(),
                            hazardExposureWeight = (exp / sum).toDouble(),
                            hazardSeverityWeight = (sev / sum).toDouble()
                        ),
                        RoutePreferences(
                            avoidTolls = avoidTolls,
                            avoidUnpavedRoads = avoidUnpaved,
                            avoidSharpCurves = avoidCurves
                        )
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Apply Preferences")
            }
        }
    }
}

@Composable
private fun PreferenceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun WeightSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Slider(value = value, onValueChange = onValueChange, valueRange = 0.05f..0.70f)
    }
}
