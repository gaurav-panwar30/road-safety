package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.model.HazardStatus
import com.example.model.VerificationStatus
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardAmberContainer
import com.example.ui.theme.HazardAmberOnContainer
import com.example.ui.theme.HighPriorityRed
import com.example.ui.theme.HighPriorityRedContainer
import com.example.ui.theme.HighPriorityRedOnContainer
import com.example.ui.theme.RecommendedGreen
import com.example.ui.theme.RecommendedGreenContainer
import com.example.ui.theme.RecommendedGreenOnContainer
import com.example.ui.theme.Slate500
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SeverityBadge(severity: HazardSeverity, modifier: Modifier = Modifier) {
    val (bg, fg, icon) = when (severity) {
        HazardSeverity.HIGH -> Triple(HighPriorityRedContainer, HighPriorityRedOnContainer, Icons.Default.ReportProblem)
        HazardSeverity.MEDIUM -> Triple(HazardAmberContainer, HazardAmberOnContainer, Icons.Default.Warning)
        HazardSeverity.LOW -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.Default.Info)
    }
    StatusPill(text = "${severity.label} Severity", containerColor = bg, contentColor = fg, icon = icon, modifier = modifier)
}

@Composable
fun VerificationBadge(status: VerificationStatus, modifier: Modifier = Modifier) {
    val (bg, fg, icon) = when (status) {
        VerificationStatus.VERIFIED -> Triple(RecommendedGreenContainer, RecommendedGreenOnContainer, Icons.Default.Verified)
        VerificationStatus.UNVERIFIED -> Triple(HazardAmberContainer, HazardAmberOnContainer, Icons.Default.HourglassEmpty)
        VerificationStatus.REJECTED -> Triple(HighPriorityRedContainer, HighPriorityRedOnContainer, Icons.Default.ErrorOutline)
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, icon = icon, modifier = modifier)
}

@Composable
fun HazardStatusBadge(status: HazardStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        HazardStatus.RESOLVED -> RecommendedGreenContainer to RecommendedGreenOnContainer
        HazardStatus.VERIFIED, HazardStatus.ASSIGNED, HazardStatus.IN_PROGRESS ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        HazardStatus.REJECTED -> HighPriorityRedContainer to HighPriorityRedOnContainer
        HazardStatus.PENDING, HazardStatus.UNDER_REVIEW -> HazardAmberContainer to HazardAmberOnContainer
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun DemoDataBadge(label: String = "DEMO DATA", modifier: Modifier = Modifier) {
    StatusPill(
        text = label,
        containerColor = HazardAmberContainer,
        contentColor = HazardAmberOnContainer,
        icon = Icons.Default.Science,
        modifier = modifier
    )
}

@Composable
fun ReportProgressStepper(currentStatus: HazardStatus, modifier: Modifier = Modifier) {
    if (currentStatus == HazardStatus.REJECTED) {
        Surface(
            color = HighPriorityRedContainer,
            shape = MaterialTheme.shapes.small,
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = HighPriorityRed, modifier = Modifier.size(18.dp))
                Text(
                    text = "Report Rejected by Authority Review",
                    style = MaterialTheme.typography.labelLarge,
                    color = HighPriorityRedOnContainer
                )
            }
        }
        return
    }

    val stages = listOf(
        HazardStatus.PENDING to "Submitted",
        HazardStatus.UNDER_REVIEW to "Review",
        HazardStatus.VERIFIED to "Verified",
        HazardStatus.ASSIGNED to "Assigned",
        HazardStatus.RESOLVED to "Resolved"
    )

    val reachedOrder = currentStatus.stepOrder
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        stages.forEachIndexed { idx, (stage, label) ->
            val reached = reachedOrder >= stage.stepOrder
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (reached) RecommendedGreen else MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (reached) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = label,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    } else {
                        Text(
                            text = "${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (reached) MaterialTheme.colorScheme.onSurface else Slate500,
                    fontWeight = if (reached) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LoadingStateCard(message: String = "Loading...", modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = BrandBlue)
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Default.Info,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Slate500, modifier = Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ErrorStateCard(message: String, modifier: Modifier = Modifier) {
    Surface(
        color = HighPriorityRedContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = "Error", tint = HighPriorityRed)
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = HighPriorityRedOnContainer
            )
        }
    }
}

fun formatTimestamp(millis: Long?): String {
    if (millis == null || millis <= 0L) return "Just now"
    val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    return fmt.format(Date(millis))
}

fun formatDistanceKm(meters: Double): String = String.format(Locale.US, "%.1f km", meters / 1000.0)

fun formatDurationMin(seconds: Double): String {
    val mins = (seconds / 60.0).toInt().coerceAtLeast(1)
    return if (mins < 60) "$mins min" else "${mins / 60}h ${mins % 60}m"
}

fun categoryShortEmoji(cat: HazardCategory): String = when (cat) {
    HazardCategory.POTHOLE -> "Pothole"
    HazardCategory.DAMAGED_ROAD -> "Damaged"
    HazardCategory.ROAD_CRACK -> "Crack"
    HazardCategory.OPEN_MANHOLE -> "Manhole"
    HazardCategory.BROKEN_MANHOLE_COVER -> "Cover"
    HazardCategory.WATERLOGGING -> "Water"
    HazardCategory.BROKEN_SIGNAL -> "Signal"
    HazardCategory.ROAD_OBSTRUCTION -> "Blocked"
    HazardCategory.OTHER -> "Hazard"
}

object ImageUtils {
    suspend fun decodeAndCompressThumbnail(context: Context, uri: Uri): Pair<Bitmap, String>? =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                val maxDim = 640
                val scale = if (maxOf(bitmap.width, bitmap.height) > maxDim) {
                    maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
                } else 1f
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                var bytes = out.toByteArray()
                if (bytes.size > 140_000) {
                    out.reset()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 50, out)
                    bytes = out.toByteArray()
                }
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                scaled to b64
            } catch (_: Exception) {
                null
            }
        }

    fun decodeBase64Bitmap(b64: String?): Bitmap? {
        if (b64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}

object LocationHelper {
    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentCoordinates(context: Context): Pair<Double, Double>? =
        suspendCancellableCoroutine { cont ->
            try {
                val client = LocationServices.getFusedLocationProviderClient(context)
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (loc != null) {
                            cont.resume(loc.latitude to loc.longitude)
                        } else {
                            client.lastLocation
                                .addOnSuccessListener { last ->
                                    cont.resume(last?.let { it.latitude to it.longitude })
                                }
                                .addOnFailureListener { cont.resume(null) }
                        }
                    }
                    .addOnFailureListener { cont.resume(null) }
            } catch (_: Exception) {
                cont.resume(null)
            }
        }
}
