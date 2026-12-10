package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CityConfig
import com.example.model.GeoPointData
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.ImageUtils
import com.example.ui.components.LocationHelper
import com.example.ui.components.OsmMapView
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.RecommendedGreenContainer
import com.example.ui.theme.RecommendedGreenOnContainer
import com.example.viewmodel.AiAnalysisUiState
import com.example.viewmodel.AiSensorViewModel
import com.example.viewmodel.ReportsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportHazardScreen(
    reportsViewModel: ReportsViewModel,
    aiSensorViewModel: AiSensorViewModel,
    onOpenMyReports: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val submitState by reportsViewModel.submitState.collectAsStateWithLifecycle()
    val aiState by aiSensorViewModel.aiState.collectAsStateWithLifecycle()
    val userProfile by reportsViewModel.userProfile.collectAsStateWithLifecycle()

    val city = remember(userProfile?.preferredCity) {
        CityConfig.byName(userProfile?.preferredCity ?: "Jaipur")
    }

    var selectedCategory by remember { mutableStateOf(HazardCategory.POTHOLE) }
    var selectedSeverity by remember { mutableStateOf(HazardSeverity.MEDIUM) }
    var areaName by remember { mutableStateOf(city.landmarks.firstOrNull()?.shortName ?: city.name) }
    var description by remember { mutableStateOf("") }
    var additionalNotes by remember { mutableStateOf("") }
    var pickedLat by remember { mutableStateOf(city.centerLat) }
    var pickedLon by remember { mutableStateOf(city.centerLon) }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var thumbBase64 by remember { mutableStateOf<String?>(null) }
    var aiAppliedConfidence by remember { mutableStateOf<Double?>(null) }
    var aiAppliedSummary by remember { mutableStateOf<String?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var locationMessage by remember { mutableStateOf<String?>(null) }
    var showMapPicker by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = ImageUtils.decodeAndCompressThumbnail(context, uri)
                if (res != null) {
                    previewBitmap = res.first
                    thumbBase64 = res.second
                    aiSensorViewModel.resetAiState()
                } else {
                    validationError = "Unable to decode selected image."
                }
            }
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            scope.launch {
                val coords = LocationHelper.fetchCurrentCoordinates(context)
                if (coords != null) {
                    pickedLat = coords.first
                    pickedLon = coords.second
                    locationMessage = "GPS coordinates captured: ${String.format("%.4f, %.4f", pickedLat, pickedLon)}"
                } else {
                    locationMessage = "GPS signal unavailable. Tap the map to choose coordinates."
                }
            }
        } else {
            locationMessage = "Location permission declined. Use Tap-on-Map to choose exact coordinates."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Report a Road Hazard", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Citizen reports start as Unverified (Pending) and appear on the map transparently until Authority review.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (submitState.successReportId != null) {
            Surface(
                color = RecommendedGreenContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = RecommendedGreen)
                        Text(
                            text = "Report Submitted Successfully!",
                            style = MaterialTheme.typography.titleMedium,
                            color = RecommendedGreenOnContainer
                        )
                    }
                    Text(
                        text = "Report ID: ${submitState.successReportId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = RecommendedGreenOnContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            reportsViewModel.resetSubmitState()
                            onOpenMyReports()
                        }) {
                            Text("View in My Reports")
                        }
                        OutlinedButton(onClick = {
                            reportsViewModel.resetSubmitState()
                            description = ""
                            additionalNotes = ""
                            previewBitmap = null
                            thumbBase64 = null
                            aiAppliedConfidence = null
                            aiAppliedSummary = null
                        }) {
                            Text("Submit Another")
                        }
                    }
                }
            }
        }

        // Category Selection
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("1. Hazard Category *", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HazardCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }

                Text("2. Severity Estimate *", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HazardSeverity.entries.forEach { sev ->
                        FilterChip(
                            selected = selectedSeverity == sev,
                            onClick = { selectedSeverity = sev },
                            label = { Text(sev.label) }
                        )
                    }
                }
            }
        }

        // Location Selection
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("3. Hazard Location *", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = areaName,
                    onValueChange = { areaName = it },
                    label = { Text("Road / Landmark / Area Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_area_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    city.landmarks.take(4).forEach { lm ->
                        OutlinedButton(
                            onClick = {
                                areaName = lm.shortName
                                pickedLat = lm.lat
                                pickedLon = lm.lon
                            },
                            modifier = Modifier.height(34.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Text(lm.shortName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (hasFine || hasCoarse) {
                                scope.launch {
                                    val coords = LocationHelper.fetchCurrentCoordinates(context)
                                    if (coords != null) {
                                        pickedLat = coords.first
                                        pickedLon = coords.second
                                        locationMessage = "GPS captured: ${String.format("%.4f, %.4f", pickedLat, pickedLon)}"
                                    } else {
                                        locationMessage = "GPS unavailable; try tapping the map."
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
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_gps_button")
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Use GPS")
                    }

                    OutlinedButton(
                        onClick = { showMapPicker = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("report_pick_map_button")
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick on Map")
                    }
                }

                Text(
                    text = locationMessage ?: "Coordinates: ${String.format("%.5f, %.5f", pickedLat, pickedLon)} (${city.name})",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrandBlue
                )
            }
        }

        // Description + Optional Photo & Gemini AI Analysis
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("4. Details & Optional Photo", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Describe the road condition (min 5 chars) *") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("report_description_input")
                )
                OutlinedTextField(
                    value = additionalNotes,
                    onValueChange = { additionalNotes = it },
                    label = { Text("Additional notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_photo_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (previewBitmap == null) "Select Photo" else "Change Photo")
                    }

                    if (previewBitmap != null) {
                        Button(
                            onClick = { aiSensorViewModel.analyzeRoadImage(previewBitmap!!) },
                            enabled = aiState !is AiAnalysisUiState.Loading,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("analyze_photo_ai_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                        ) {
                            if (aiState is AiAnalysisUiState.Loading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gemini AI")
                            }
                        }
                    }
                }

                previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Selected hazard photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                when (val s = aiState) {
                    is AiAnalysisUiState.Success -> {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Gemini Vision Result (${s.result.modelUsed})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Detected: ${if (s.result.hazardDetected) s.result.category.label else "No hazard clearly detected"} · Severity: ${s.result.severity.label} · Confidence: ${(s.result.confidence * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(s.result.description, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        selectedCategory = s.result.category
                                        selectedSeverity = s.result.severity
                                        if (description.isBlank()) {
                                            description = s.result.description
                                        }
                                        aiAppliedConfidence = s.result.confidence
                                        aiAppliedSummary = s.result.description
                                    }
                                ) {
                                    Text("Apply AI Suggestion to Form")
                                }
                            }
                        }
                    }
                    is AiAnalysisUiState.Error -> ErrorStateCard(s.message)
                    else -> Unit
                }
            }
        }

        if (validationError != null) {
            ErrorStateCard(validationError!!)
        }
        if (submitState.errorMessage != null) {
            ErrorStateCard(submitState.errorMessage!!)
        }

        Button(
            onClick = {
                val desc = description.trim()
                val area = areaName.trim()
                when {
                    area.isBlank() -> validationError = "Please enter an area or road name."
                    desc.length < 5 -> validationError = "Please enter at least 5 characters describing the hazard."
                    else -> {
                        validationError = null
                        reportsViewModel.submitReport(
                            category = selectedCategory,
                            description = desc,
                            additionalNotes = additionalNotes,
                            latitude = pickedLat,
                            longitude = pickedLon,
                            areaName = area,
                            city = city.name,
                            severity = selectedSeverity,
                            isAiAssisted = aiAppliedConfidence != null,
                            aiConfidence = aiAppliedConfidence,
                            aiSummary = aiAppliedSummary,
                            imageThumbBase64 = thumbBase64
                        )
                    }
                }
            },
            enabled = !submitState.isSubmitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("submit_report_button"),
            colors = ButtonDefaults.buttonColors(containerColor = RecommendedGreen)
        ) {
            if (submitState.isSubmitting) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Submitting Report...")
            } else {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Submit Road Hazard Report")
            }
        }
    }

    if (showMapPicker) {
        ModalBottomSheet(onDismissRequest = { showMapPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Tap Anywhere on Map to Pin Hazard", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Selected: ${String.format("%.5f, %.5f", pickedLat, pickedLon)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrandBlue
                )
                OsmMapView(
                    centerLat = pickedLat,
                    centerLon = pickedLon,
                    zoomLevel = 14.0,
                    pickedPin = GeoPointData(pickedLat, pickedLon),
                    onMapTapped = { pt ->
                        pickedLat = pt.lat
                        pickedLon = pt.lon
                        locationMessage = "Map pin selected: ${String.format("%.4f, %.4f", pickedLat, pickedLon)}"
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(MaterialTheme.shapes.large)
                )
                Button(
                    onClick = { showMapPicker = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Text("Confirm Pin Location")
                }
            }
        }
    }
}
