package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.CityConfig
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.model.VerificationStatus
import com.example.ui.components.DemoDataBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.HazardStatusBadge
import com.example.ui.components.OsmMapView
import com.example.ui.components.SeverityBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VerificationBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AlternativeBlue
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardAmberContainer
import com.example.ui.theme.HazardAmberOnContainer
import com.example.ui.theme.HighPriorityRed
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.RecommendedGreenContainer
import com.example.ui.theme.RecommendedGreenOnContainer
import com.example.ui.theme.Slate500
import com.example.viewmodel.AuthorityDashboardMetrics
import com.example.viewmodel.AuthorityViewModel
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorityControlRoomScreen(
    authorityViewModel: AuthorityViewModel
) {
    val isAuthority by authorityViewModel.isAuthority.collectAsStateWithLifecycle()
    val isAdmin = authorityViewModel.isAdmin
    val allHazardsState by authorityViewModel.allHazardsState.collectAsStateWithLifecycle()
    val filteredHazards by authorityViewModel.filteredHazards.collectAsStateWithLifecycle()
    val metrics by authorityViewModel.metrics.collectAsStateWithLifecycle()
    val filters by authorityViewModel.filters.collectAsStateWithLifecycle()
    val activityLogs by authorityViewModel.activityLogs.collectAsStateWithLifecycle()
    val authorityNotes by authorityViewModel.authorityNotes.collectAsStateWithLifecycle()
    val actionMessage by authorityViewModel.actionMessage.collectAsStateWithLifecycle()
    val isProcessing by authorityViewModel.isProcessing.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeHazard by remember { mutableStateOf<RoadHazard?>(null) }

    val allHazards = (allHazardsState as? UiState.Success)?.data.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Role Status Banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Authority Control Room", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Live database road-condition management",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                }
                StatusPill(
                    text = if (isAdmin) "ADMIN" else if (isAuthority) "AUTHORITY" else "CITIZEN VIEW",
                    containerColor = if (isAuthority) RecommendedGreenContainer else HazardAmberContainer,
                    contentColor = if (isAuthority) RecommendedGreenOnContainer else HazardAmberOnContainer,
                    icon = if (isAuthority) Icons.Default.AdminPanelSettings else Icons.Default.Lock
                )
            }

            if (!isAuthority) {
                Surface(
                    color = HazardAmberContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Authority actions (Verify, Reject, Assign Team, Resolve, Internal Notes) are restricted by Firestore security rules to admin-approved Authority accounts. Ordinary citizens have read-only analytics visibility.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HazardAmberOnContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (actionMessage != null) {
                Surface(
                    color = RecommendedGreenContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = actionMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = RecommendedGreenOnContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { authorityViewModel.clearActionMessage() }) {
                            Text("OK")
                        }
                    }
                }
            }
        }

        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Queue & Map") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Analytics") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Activity") })
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 6 KPI Cards from live Firestore data
                    item { AuthorityMetricsGrid(metrics) }

                    // Authority Map
                    item {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            OsmMapView(
                                centerLat = CityConfig.JAIPUR.centerLat,
                                centerLon = CityConfig.JAIPUR.centerLon,
                                zoomLevel = 12.6,
                                hazards = filteredHazards,
                                onHazardClicked = {
                                    activeHazard = it
                                    if (isAuthority) authorityViewModel.selectHazardForNotes(it.id)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(MaterialTheme.shapes.large)
                            )
                        }
                    }

                    // Search & Filters
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = filters.searchQuery,
                                onValueChange = { q -> authorityViewModel.updateFilters { it.copy(searchQuery = q) } },
                                label = { Text("Search ID, area, or description") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("authority_search_input")
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = filters.status == HazardStatus.PENDING,
                                    onClick = {
                                        authorityViewModel.updateFilters {
                                            it.copy(status = if (it.status == HazardStatus.PENDING) null else HazardStatus.PENDING)
                                        }
                                    },
                                    label = { Text("Pending") }
                                )
                                FilterChip(
                                    selected = filters.severity == HazardSeverity.HIGH,
                                    onClick = {
                                        authorityViewModel.updateFilters {
                                            it.copy(severity = if (it.severity == HazardSeverity.HIGH) null else HazardSeverity.HIGH)
                                        }
                                    },
                                    label = { Text("High Severity") }
                                )
                                FilterChip(
                                    selected = filters.verification == VerificationStatus.VERIFIED,
                                    onClick = {
                                        authorityViewModel.updateFilters {
                                            it.copy(verification = if (it.verification == VerificationStatus.VERIFIED) null else VerificationStatus.VERIFIED)
                                        }
                                    },
                                    label = { Text("Verified") }
                                )
                                FilterChip(
                                    selected = filters.status == HazardStatus.RESOLVED,
                                    onClick = {
                                        authorityViewModel.updateFilters {
                                            it.copy(status = if (it.status == HazardStatus.RESOLVED) null else HazardStatus.RESOLVED)
                                        }
                                    },
                                    label = { Text("Resolved") }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${filteredHazards.size} matching record(s)", style = MaterialTheme.typography.bodySmall, color = Slate500)
                                TextButton(onClick = { authorityViewModel.resetFilters() }) {
                                    Text("Reset Filters")
                                }
                            }
                        }
                    }

                    if (filteredHazards.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No matching hazards",
                                subtitle = "Adjust your filters or load the Jaipur demo dataset from Explore / Profile."
                            )
                        }
                    } else {
                        items(filteredHazards, key = { it.id }) { hazard ->
                            AuthorityHazardCard(
                                hazard = hazard,
                                isAuthority = isAuthority,
                                onManage = {
                                    activeHazard = hazard
                                    if (isAuthority) authorityViewModel.selectHazardForNotes(hazard.id)
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                AuthorityAnalyticsTab(hazards = allHazards, metrics = metrics)
            }

            2 -> {
                AuthorityActivityTab(
                    isAuthority = isAuthority,
                    isAdmin = isAdmin,
                    logs = activityLogs,
                    onGrantAuthority = { uid, name, dept ->
                        authorityViewModel.grantAuthority(uid, name, dept)
                    }
                )
            }
        }
    }

    val managing = activeHazard
    if (managing != null) {
        ModalBottomSheet(onDismissRequest = {
            activeHazard = null
            authorityViewModel.selectHazardForNotes(null)
        }) {
            AuthorityActionSheet(
                hazard = managing,
                isAuthority = isAuthority,
                isProcessing = isProcessing,
                notes = authorityNotes.map { "${it.authorName}: ${it.note}" },
                onApplyAction = { status, ver, sev, team, note ->
                    authorityViewModel.updateHazardStatus(managing, status, ver, sev, team, note)
                    activeHazard = null
                },
                onAddInternalNote = { noteText ->
                    authorityViewModel.addInternalNote(managing.id, noteText)
                },
                onClose = {
                    activeHazard = null
                    authorityViewModel.selectHazardForNotes(null)
                }
            )
        }
    }
}

@Composable
private fun AuthorityMetricsGrid(metrics: AuthorityDashboardMetrics) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricMiniCard("Total Reports", "${metrics.total}", BrandBlue, Modifier.weight(1f))
            MetricMiniCard("Pending", "${metrics.pending}", HazardAmber, Modifier.weight(1f))
            MetricMiniCard("Verified", "${metrics.verified}", RecommendedGreen, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricMiniCard("High Severity", "${metrics.highSeverity}", HighPriorityRed, Modifier.weight(1f))
            MetricMiniCard("Assigned", "${metrics.assigned}", AlternativeBlue, Modifier.weight(1f))
            MetricMiniCard("Resolved", "${metrics.resolved}", RecommendedGreen, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MetricMiniCard(title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = accent, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.labelSmall, color = Slate500)
        }
    }
}

@Composable
private fun AuthorityHazardCard(
    hazard: RoadHazard,
    isAuthority: Boolean,
    onManage: () -> Unit
) {
    Card(
        onClick = onManage,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("authority_hazard_${hazard.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${hazard.parsedCategory().label} · ${hazard.areaName}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (hazard.demoData) DemoDataBadge()
            }
            Text(hazard.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeverityBadge(hazard.parsedSeverity())
                VerificationBadge(hazard.parsedVerification())
                HazardStatusBadge(hazard.parsedStatus())
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ID: ${hazard.id.take(8)} · ${hazard.assignedTeam ?: "Unassigned"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate500
                )
                OutlinedButton(onClick = onManage) {
                    Text(if (isAuthority) "Review / Assign" else "View")
                }
            }
        }
    }
}

@Composable
private fun AuthorityAnalyticsTab(
    hazards: List<RoadHazard>,
    metrics: AuthorityDashboardMetrics
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Analytics, contentDescription = null, tint = BrandBlue)
                        Text("Live Database Analytics", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Resolution Rate: ${metrics.resolutionRatePercent}% (${metrics.resolved} of ${metrics.total} records). Figures reflect live Firestore records only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Category Distribution Chart
        item {
            val byCategory = HazardCategory.entries
                .map { it.label to hazards.count { h -> h.parsedCategory() == it } }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
            BarChartCard(title = "Reports by Category", entries = byCategory, barColor = BrandBlue)
        }

        // Severity Distribution Chart
        item {
            val bySeverity = HazardSeverity.entries.map { it.label to hazards.count { h -> h.parsedSeverity() == it } }
            BarChartCard(title = "Reports by Severity", entries = bySeverity, barColor = HazardAmber)
        }

        // Status Distribution Chart
        item {
            val byStatus = HazardStatus.entries
                .map { it.label to hazards.count { h -> h.parsedStatus() == it } }
                .filter { it.second > 0 }
            BarChartCard(title = "Reports by Workflow Status", entries = byStatus, barColor = RecommendedGreen)
        }
    }
}

@Composable
private fun BarChartCard(
    title: String,
    entries: List<Pair<String, Int>>,
    barColor: Color
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (entries.isEmpty()) {
                Text("No records available yet.", style = MaterialTheme.typography.bodySmall, color = Slate500)
            } else {
                val maxVal = entries.maxOf { it.second }.coerceAtLeast(1)
                entries.forEach { (label, count) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, style = MaterialTheme.typography.bodySmall)
                            Text("$count", style = MaterialTheme.typography.labelLarge)
                        }
                        val fraction = count.toFloat() / maxVal.toFloat()
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                        ) {
                            drawRoundRect(
                                color = Color.LightGray.copy(alpha = 0.25f),
                                size = size,
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                            drawRoundRect(
                                color = barColor,
                                size = Size(size.width * fraction, size.height),
                                cornerRadius = CornerRadius(12f, 12f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorityActivityTab(
    isAuthority: Boolean,
    isAdmin: Boolean,
    logs: List<com.example.model.ActivityLog>,
    onGrantAuthority: (String, String, String) -> Unit
) {
    var targetUid by remember { mutableStateOf("") }
    var targetName by remember { mutableStateOf("") }
    var targetDept by remember { mutableStateOf("Jaipur Road Maintenance") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isAdmin) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Admin: Grant Authority Access", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = targetUid,
                            onValueChange = { targetUid = it },
                            label = { Text("User UID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = targetName,
                            onValueChange = { targetName = it },
                            label = { Text("Officer Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = targetDept,
                            onValueChange = { targetDept = it },
                            label = { Text("Department") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (targetUid.isNotBlank() && targetName.isNotBlank()) {
                                    onGrantAuthority(targetUid, targetName, targetDept)
                                    targetUid = ""
                                    targetName = ""
                                }
                            }
                        ) {
                            Text("Grant Authority Role")
                        }
                    }
                }
            }
        }

        if (!isAuthority) {
            item {
                EmptyStateCard(
                    title = "Activity Logs Restricted",
                    subtitle = "Only verified Authority and Admin accounts can view internal audit logs.",
                    icon = Icons.Default.Lock
                )
            }
        } else if (logs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Authority Activity Yet",
                    subtitle = "Verifications, team assignments, and status updates are logged here automatically."
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("${log.action} · ${log.actorName}", style = MaterialTheme.typography.titleSmall)
                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = formatTimestamp(log.createdAt?.toDate()?.time),
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorityActionSheet(
    hazard: RoadHazard,
    isAuthority: Boolean,
    isProcessing: Boolean,
    notes: List<String>,
    onApplyAction: (HazardStatus, VerificationStatus, HazardSeverity, String?, String) -> Unit,
    onAddInternalNote: (String) -> Unit,
    onClose: () -> Unit
) {
    var selectedStatus by remember { mutableStateOf(hazard.parsedStatus()) }
    var selectedVerification by remember { mutableStateOf(hazard.parsedVerification()) }
    var selectedSeverity by remember { mutableStateOf(hazard.parsedSeverity()) }
    var teamName by remember { mutableStateOf(hazard.assignedTeam ?: "Jaipur Ward Patch Team") }
    var statusNote by remember { mutableStateOf("Reviewed by road condition team") }
    var internalNote by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Manage Hazard · ${hazard.areaName}", style = MaterialTheme.typography.titleLarge)
        Text(hazard.description, style = MaterialTheme.typography.bodySmall)

        if (!isAuthority) {
            Text(
                text = "Read-only preview. Sign in as an authorized Authority/Admin account to execute status changes.",
                style = MaterialTheme.typography.bodySmall,
                color = HazardAmberOnContainer
            )
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Text("Close")
            }
            return
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onApplyAction(
                        HazardStatus.VERIFIED,
                        VerificationStatus.VERIFIED,
                        selectedSeverity,
                        teamName.takeIf { it.isNotBlank() },
                        "Verified report for navigation routing"
                    )
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = RecommendedGreen),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Verify")
            }
            OutlinedButton(
                onClick = {
                    onApplyAction(
                        HazardStatus.REJECTED,
                        VerificationStatus.REJECTED,
                        selectedSeverity,
                        null,
                        "Rejected during authority verification"
                    )
                },
                enabled = !isProcessing,
                modifier = Modifier.weight(1f)
            ) {
                Text("Reject", color = HighPriorityRed)
            }
        }

        OutlinedTextField(
            value = teamName,
            onValueChange = { teamName = it },
            label = { Text("Maintenance Crew / Team") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = statusNote,
            onValueChange = { statusNote = it },
            label = { Text("Citizen-visible Status Note *") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HazardStatus.entries.forEach { st ->
                FilterChip(
                    selected = selectedStatus == st,
                    onClick = {
                        selectedStatus = st
                        if (st == HazardStatus.VERIFIED || st == HazardStatus.ASSIGNED || st == HazardStatus.IN_PROGRESS || st == HazardStatus.RESOLVED) {
                            selectedVerification = VerificationStatus.VERIFIED
                        }
                    },
                    label = { Text(st.label) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onApplyAction(
                        selectedStatus,
                        selectedVerification,
                        selectedSeverity,
                        teamName.takeIf { it.isNotBlank() },
                        statusNote.ifBlank { "Status updated to ${selectedStatus.label}" }
                    )
                },
                enabled = !isProcessing,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Engineering, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Status")
            }
            Button(
                onClick = {
                    onApplyAction(
                        HazardStatus.RESOLVED,
                        VerificationStatus.VERIFIED,
                        selectedSeverity,
                        teamName.takeIf { it.isNotBlank() },
                        "Marked resolved after repair verification"
                    )
                },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = RecommendedGreen),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Resolve")
            }
        }

        HorizontalDivider()
        Text("Private Authority Notes (Citizens Cannot See)", style = MaterialTheme.typography.labelLarge)
        notes.take(3).forEach { n ->
            Text("• $n", style = MaterialTheme.typography.bodySmall, color = Slate500)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = internalNote,
                onValueChange = { internalNote = it },
                label = { Text("Add private note") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = {
                if (internalNote.isNotBlank()) {
                    onAddInternalNote(internalNote)
                    internalNote = ""
                }
            }) {
                Text("Save")
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
