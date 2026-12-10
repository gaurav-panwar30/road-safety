package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.signOutUser
import com.example.core.CityConfig
import com.example.model.SensorAnomalyStatus
import com.example.model.SensorEvent
import com.example.ui.components.DemoDataBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.ImageUtils
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardAmberContainer
import com.example.ui.theme.HazardAmberOnContainer
import com.example.ui.theme.HighPriorityRed
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.RecommendedGreenContainer
import com.example.ui.theme.RecommendedGreenOnContainer
import com.example.ui.theme.Slate500
import com.example.viewmodel.AiAnalysisUiState
import com.example.viewmodel.AiSensorViewModel
import com.example.viewmodel.ReportsViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun AiAndIotHubScreen(
    aiSensorViewModel: AiSensorViewModel,
    reportsViewModel: ReportsViewModel,
    isAuthority: Boolean,
    onNavigateToReport: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val notificationsState by reportsViewModel.notificationsState.collectAsStateWithLifecycle()
    val unreadCount = (notificationsState as? UiState.Success)?.data?.count { !it.read } ?: 0

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("AI Scanner") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("IoT Sensors") })
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(if (unreadCount > 0) "Alerts ($unreadCount)" else "Alerts & Profile") }
            )
        }

        when (selectedTab) {
            0 -> AiScannerTab(aiSensorViewModel = aiSensorViewModel, onNavigateToReport = onNavigateToReport)
            1 -> IoTSensorConsoleTab(aiSensorViewModel = aiSensorViewModel, isAuthority = isAuthority)
            2 -> NotificationsAndProfileTab(reportsViewModel = reportsViewModel, isAuthority = isAuthority)
        }
    }
}

@Composable
private fun AiScannerTab(
    aiSensorViewModel: AiSensorViewModel,
    onNavigateToReport: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiState by aiSensorViewModel.aiState.collectAsStateWithLifecycle()
    val videoProgress by aiSensorViewModel.videoDemoProgress.collectAsStateWithLifecycle()
    val videoResults by aiSensorViewModel.videoDemoResults.collectAsStateWithLifecycle()

    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = ImageUtils.decodeAndCompressThumbnail(context, uri)
                if (decoded != null) {
                    selectedBitmap = decoded.first
                    aiSensorViewModel.analyzeRoadImage(decoded.first)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live Gemini Vision Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = BrandBlue)
                            Text("Road Photo AI Detection", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(
                            text = "LIVE GEMINI VISION",
                            containerColor = RecommendedGreenContainer,
                            contentColor = RecommendedGreenOnContainer
                        )
                    }

                    Text(
                        text = "Select a road image to run live multimodal Gemini analysis via Firebase AI Logic. Outputs require user confirmation before filing a report.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_pick_road_photo_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Select Road Photo to Analyze")
                    }

                    selectedBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Road image under AI analysis",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                    }

                    when (val state = aiState) {
                        is AiAnalysisUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Running Gemini Vision road defect classification...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is AiAnalysisUiState.Success -> {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Model: ${state.result.modelUsed}", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        text = if (state.result.hazardDetected) {
                                            "Hazard: ${state.result.category.label} · Severity: ${state.result.severity.label}"
                                        } else {
                                            "No clear road hazard detected"
                                        },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Confidence: ${(state.result.confidence * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = BrandBlue
                                    )
                                    Text(state.result.description, style = MaterialTheme.typography.bodySmall)
                                    Text("Caution: ${state.result.safetyAdvice}", style = MaterialTheme.typography.labelSmall)
                                    Button(onClick = onNavigateToReport, modifier = Modifier.fillMaxWidth()) {
                                        Text("Open Citizen Report Form")
                                    }
                                }
                            }
                        }
                        is AiAnalysisUiState.Error -> ErrorStateCard(state.message)
                        AiAnalysisUiState.Idle -> Unit
                    }
                }
            }
        }

        // Video Scanner Architecture & Clearly Labeled Sample Demo
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Videocam, contentDescription = null, tint = HazardAmber)
                            Text("Road Video Scanner", style = MaterialTheme.typography.titleMedium)
                        }
                        DemoDataBadge("DEMO WORKFLOW")
                    }

                    Text(
                        text = "Architecture preview for future dashcam / YOLO model integration. No local YOLO video model is bundled yet; running the demo displays clearly labeled sample outputs without fake GPS coordinates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = { aiSensorViewModel.runVideoScannerDemoWorkflow() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_video_demo_button")
                    ) {
                        Text("Preview Video Frame Pipeline (Sample Output)")
                    }

                    if (videoProgress != null) {
                        LinearProgressIndicator(progress = { videoProgress!! }, modifier = Modifier.fillMaxWidth())
                    }

                    videoResults.forEach { sample ->
                        Surface(
                            color = HazardAmberContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "SAMPLE DETECTION – NOT REAL AI OUTPUT",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HazardAmberOnContainer,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${sample.category.label} · ${sample.severity.label}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(sample.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IoTSensorConsoleTab(
    aiSensorViewModel: AiSensorViewModel,
    isAuthority: Boolean
) {
    val context = LocalContext.current
    val liveReading by aiSensorViewModel.liveReading.collectAsStateWithLifecycle()
    val events by aiSensorViewModel.sensorEvents.collectAsStateWithLifecycle()
    val sensorMsg by aiSensorViewModel.sensorActionMessage.collectAsStateWithLifecycle()

    var listenPhoneAccel by remember { mutableStateOf(false) }

    DisposableEffect(listenPhoneAccel) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = if (listenPhoneAccel && accel != null) {
            object : SensorEventListener {
                private var lastUpdate = 0L
                override fun onSensorChanged(event: android.hardware.SensorEvent?) {
                    val now = System.currentTimeMillis()
                    if (event != null && now - lastUpdate > 150L) {
                        lastUpdate = now
                        aiSensorViewModel.onAccelerometerSample(event.values[0], event.values[1], event.values[2])
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
        } else null

        if (listener != null && accel != null) {
            sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            if (listener != null) {
                sensorManager?.unregisterListener(listener)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (sensorMsg != null) {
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
                        Text(sensorMsg!!, style = MaterialTheme.typography.bodySmall, color = RecommendedGreenOnContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = { aiSensorViewModel.clearSensorMessage() }) { Text("OK") }
                    }
                }
            }
        }

        // Real Phone Accelerometer Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Sensors, contentDescription = null, tint = BrandBlue)
                            Text("Phone Accelerometer", style = MaterialTheme.typography.titleMedium)
                        }
                        Switch(checked = listenPhoneAccel, onCheckedChange = { listenPhoneAccel = it })
                    }
                    Text(
                        text = "Reads real Android SensorManager hardware values when enabled. Shake or tap the phone to test anomaly thresholding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "X: ${String.format("%.2f", liveReading.accelX)}  Y: ${String.format("%.2f", liveReading.accelY)}  Z: ${String.format("%.2f", liveReading.accelZ)} m/s²",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Vibration Index: ${String.format("%.1f", liveReading.evaluation.vibrationIndex)} / 100 · ${liveReading.evaluation.reason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (liveReading.evaluation.anomalyStatus == SensorAnomalyStatus.POTENTIAL_ANOMALY) HighPriorityRed else BrandBlue
                    )
                    Button(
                        onClick = {
                            aiSensorViewModel.logCurrentDeviceSensorEvent(
                                lat = CityConfig.JAIPUR.centerLat,
                                lon = CityConfig.JAIPUR.centerLon,
                                speedKmh = 0.0
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Log Device Sensor Snapshot to Firestore")
                    }
                }
            }
        }

        // Simulated ESP32 Demo Telemetry Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ESP32 Vehicle Telemetry", style = MaterialTheme.typography.titleMedium)
                        DemoDataBadge("DEMO DATA – SIMULATED")
                    }
                    Text(
                        text = "No physical ESP32 hardware is connected in this environment. Use the simulator below to test the anomaly-to-hazard validation pipeline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            aiSensorViewModel.simulateEsp32SpikeDemo(
                                lat = CityConfig.JAIPUR.landmarks[0].lat,
                                lon = CityConfig.JAIPUR.landmarks[0].lon
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("simulate_esp32_button")
                    ) {
                        Text("Simulate ESP32 Vibration Spike (DEMO DATA)")
                    }
                }
            }
        }

        item {
            Text("Sensor Events & Anomaly Queue (${events.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (events.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No sensor events yet",
                    subtitle = "Log a live phone accelerometer reading or simulate a DEMO DATA ESP32 spike above."
                )
            }
        } else {
            items(events, key = { it.id }) { ev ->
                SensorEventCard(
                    event = ev,
                    isAuthority = isAuthority,
                    onPromote = { aiSensorViewModel.promoteSensorEventToHazard(ev, "Jaipur Sensor Corridor") }
                )
            }
        }
    }
}

@Composable
private fun SensorEventCard(
    event: SensorEvent,
    isAuthority: Boolean,
    onPromote: () -> Unit
) {
    val anomaly = event.parsedAnomalyStatus()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${event.deviceId} · ${event.vehicleId}", style = MaterialTheme.typography.titleSmall)
                if (event.demoData) DemoDataBadge()
            }
            Text(
                text = "Vibration: ${String.format("%.1f", event.vibrationIndex)}/100 · Speed: ${String.format("%.1f", event.speedKmh)} km/h · ${event.parsedSourceType().label}",
                style = MaterialTheme.typography.bodySmall
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = anomaly.label,
                    containerColor = when (anomaly) {
                        SensorAnomalyStatus.POTENTIAL_ANOMALY -> HazardAmberContainer
                        SensorAnomalyStatus.VALIDATED_HAZARD -> RecommendedGreenContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    contentColor = when (anomaly) {
                        SensorAnomalyStatus.POTENTIAL_ANOMALY -> HazardAmberOnContainer
                        SensorAnomalyStatus.VALIDATED_HAZARD -> RecommendedGreenOnContainer
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                )
                if (isAuthority && anomaly == SensorAnomalyStatus.POTENTIAL_ANOMALY) {
                    OutlinedButton(onClick = onPromote) {
                        Text("Promote to Hazard")
                    }
                }
            }
            Text(
                text = formatTimestamp(event.createdAt?.toDate()?.time),
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
    }
}

@Composable
private fun NotificationsAndProfileTab(
    reportsViewModel: ReportsViewModel,
    isAuthority: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val user = Firebase.auth.currentUser
    val profile by reportsViewModel.userProfile.collectAsStateWithLifecycle()
    val notificationsState by reportsViewModel.notificationsState.collectAsStateWithLifecycle()
    val demoSeedMsg by reportsViewModel.demoSeedMessage.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Profile Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(user?.displayName ?: profile?.displayName ?: "SmartRoad User", style = MaterialTheme.typography.titleLarge)
                    Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall, color = Slate500)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = if (isAuthority) "Authority / Admin Enabled" else "Citizen Account",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text("Default City Pilot", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CityConfig.SUPPORTED_CITIES.forEach { city ->
                            FilterChip(
                                selected = (profile?.preferredCity ?: "Jaipur") == city.name,
                                onClick = { reportsViewModel.updatePreferredCity(city.name) },
                                label = { Text(city.name) }
                            )
                        }
                    }

                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { reportsViewModel.seedJaipurDemoDataset() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Seed Jaipur Demo Data")
                        }
                        Button(
                            onClick = { signOutUser(credentialManager, scope) },
                            colors = ButtonDefaults.buttonColors(containerColor = HighPriorityRed),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }

                    if (demoSeedMsg != null) {
                        Text(demoSeedMsg!!, style = MaterialTheme.typography.bodySmall, color = RecommendedGreen)
                    }
                }
            }
        }

        // Notifications Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Notifications, contentDescription = null, tint = BrandBlue)
                    Text("Notifications", style = MaterialTheme.typography.titleMedium)
                }
                TextButton(onClick = { reportsViewModel.markAllNotificationsRead() }) {
                    Text("Mark All Read")
                }
            }
        }

        when (val nState = notificationsState) {
            is UiState.Loading -> item { Text("Loading notifications...", style = MaterialTheme.typography.bodySmall) }
            is UiState.Error -> item { ErrorStateCard(nState.message) }
            is UiState.Success -> {
                if (nState.data.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No notifications yet",
                            subtitle = "Status updates for your hazard reports appear here automatically."
                        )
                    }
                } else {
                    items(nState.data, key = { it.id }) { notif ->
                        Card(
                            onClick = { if (!notif.read) reportsViewModel.markNotificationRead(notif.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (notif.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(notif.title, style = MaterialTheme.typography.titleSmall)
                                    if (!notif.read) {
                                        StatusPill("NEW", BrandBlue, Color.White)
                                    }
                                }
                                Text(notif.message, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = formatTimestamp(notif.createdAt?.toDate()?.time),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate500
                                )
                            }
                        }
                    }
                }
            }
        }

        // Honest Transparency & About SmartRoad
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("About SmartRoad", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "SmartRoad is a road-condition-aware navigation prototype starting in Jaipur. Map tiles are from OpenStreetMap, routes from OSRM (no live traffic), persistence via Firebase Firestore, and photo analysis via Firebase AI Logic (Gemini). Unreported roads are not guaranteed hazard-free, and no municipal government partnership is claimed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                }
            }
        }
    }
}
