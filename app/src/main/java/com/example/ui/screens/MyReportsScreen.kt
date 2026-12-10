package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.ui.components.DemoDataBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.HazardStatusBadge
import com.example.ui.components.ImageUtils
import com.example.ui.components.LoadingStateCard
import com.example.ui.components.ReportProgressStepper
import com.example.ui.components.SeverityBadge
import com.example.ui.components.VerificationBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.Slate500
import com.example.viewmodel.ReportsViewModel
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyReportsScreen(
    reportsViewModel: ReportsViewModel
) {
    val reportsState by reportsViewModel.myReportsState.collectAsStateWithLifecycle()
    val statusFilter by reportsViewModel.statusFilter.collectAsStateWithLifecycle()
    val searchQuery by reportsViewModel.searchQuery.collectAsStateWithLifecycle()
    val history by reportsViewModel.selectedHazardHistory.collectAsStateWithLifecycle()

    var selectedReport by remember { mutableStateOf<RoadHazard?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("My Hazard Reports", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { reportsViewModel.setSearchQuery(it) },
            label = { Text("Search by Report ID, area, or description") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("my_reports_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = statusFilter == null,
                onClick = { reportsViewModel.setStatusFilter(null) },
                label = { Text("All") }
            )
            HazardStatus.entries.forEach { st ->
                FilterChip(
                    selected = statusFilter == st,
                    onClick = { reportsViewModel.setStatusFilter(st) },
                    label = { Text(st.label) }
                )
            }
        }

        when (val state = reportsState) {
            is UiState.Loading -> LoadingStateCard("Loading your reports...")
            is UiState.Error -> ErrorStateCard(state.message)
            is UiState.Success -> {
                val q = searchQuery.trim()
                val filtered = state.data.filter { r ->
                    val matchStatus = statusFilter == null || r.parsedStatus() == statusFilter
                    val matchQ = q.isBlank() ||
                        r.id.contains(q, ignoreCase = true) ||
                        r.areaName.contains(q, ignoreCase = true) ||
                        r.description.contains(q, ignoreCase = true)
                    matchStatus && matchQ
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${filtered.size} matching report(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                    if (statusFilter != null || searchQuery.isNotBlank()) {
                        TextButton(onClick = {
                            reportsViewModel.setStatusFilter(null)
                            reportsViewModel.setSearchQuery("")
                        }) {
                            Text("Reset Filters")
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        title = "No reports found",
                        subtitle = "Submitted hazard reports and their live verification status will appear here.",
                        icon = Icons.Default.History
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(filtered, key = { it.id }) { report ->
                            MyReportCard(
                                report = report,
                                onClick = {
                                    selectedReport = report
                                    reportsViewModel.setSelectedHazardForHistory(report.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val detail = selectedReport
    if (detail != null) {
        ModalBottomSheet(onDismissRequest = {
            selectedReport = null
            reportsViewModel.setSelectedHazardForHistory(null)
        }) {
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
                    Text(detail.parsedCategory().label, style = MaterialTheme.typography.titleLarge)
                    if (detail.demoData) DemoDataBadge()
                }
                Text(
                    text = "Report ID: ${detail.id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate500
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SeverityBadge(detail.parsedSeverity())
                    VerificationBadge(detail.parsedVerification())
                    HazardStatusBadge(detail.parsedStatus())
                }
                ReportProgressStepper(detail.parsedStatus())

                Text("${detail.areaName}, ${detail.city}", style = MaterialTheme.typography.titleSmall, color = BrandBlue)
                Text(detail.description, style = MaterialTheme.typography.bodyMedium)

                val thumb = remember(detail.imageThumbBase64) {
                    ImageUtils.decodeBase64Bitmap(detail.imageThumbBase64)
                }
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "Report image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                if (!detail.assignedTeam.isNullOrBlank()) {
                    Text(
                        text = "Assigned Crew: ${detail.assignedTeam}",
                        style = MaterialTheme.typography.bodySmall,
                        color = RecommendedGreen
                    )
                }

                HorizontalDivider()
                Text("Status Change History", style = MaterialTheme.typography.titleSmall)
                if (history.isEmpty()) {
                    Text("No status updates recorded yet.", style = MaterialTheme.typography.bodySmall, color = Slate500)
                } else {
                    history.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${entry.status} · ${entry.actorName}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(entry.note, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = formatTimestamp(entry.createdAt?.toDate()?.time),
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate500
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        selectedReport = null
                        reportsViewModel.setSelectedHazardForHistory(null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Text("Close Details")
                }
            }
        }
    }
}

@Composable
private fun MyReportCard(
    report: RoadHazard,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("my_report_card_${report.id}")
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
                Text(report.parsedCategory().label, style = MaterialTheme.typography.titleMedium)
                if (report.demoData) DemoDataBadge()
            }
            Text(
                text = "${report.areaName} · ID: ${report.id.take(8)}",
                style = MaterialTheme.typography.bodySmall,
                color = BrandBlue
            )
            Text(
                text = report.description,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeverityBadge(report.parsedSeverity())
                HazardStatusBadge(report.parsedStatus())
            }
            ReportProgressStepper(report.parsedStatus())
            Text(
                text = "Submitted: ${formatTimestamp(report.createdAt?.toDate()?.time)}",
                style = MaterialTheme.typography.labelSmall,
                color = Slate500
            )
        }
    }
}
