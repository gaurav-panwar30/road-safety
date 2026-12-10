package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.GeoPointData
import com.example.model.HazardSeverity
import com.example.model.RoadHazard
import com.example.model.RouteLabel
import com.example.model.ScoredRoute
import com.example.model.VerificationStatus
import com.example.ui.theme.AlternativeBlue
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HighPriorityRed
import com.example.ui.theme.RecommendedGreen
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

@Composable
fun OsmMapView(
    centerLat: Double,
    centerLon: Double,
    zoomLevel: Double = 13.2,
    originPoint: GeoPointData? = null,
    destinationPoint: GeoPointData? = null,
    routes: List<ScoredRoute> = emptyList(),
    selectedRouteId: String? = null,
    hazards: List<RoadHazard> = emptyList(),
    pickedPin: GeoPointData? = null,
    onRouteClicked: ((String) -> Unit)? = null,
    onHazardClicked: ((RoadHazard) -> Unit)? = null,
    onMapTapped: ((GeoPointData) -> Unit)? = null,
    onCenterMyLocation: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnRouteClicked by rememberUpdatedState(onRouteClicked)
    val currentOnHazardClicked by rememberUpdatedState(onHazardClicked)
    val currentOnMapTapped by rememberUpdatedState(onMapTapped)

    val mapView = remember {
        initOsmConfig(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(zoomLevel)
            controller.setCenter(GeoPoint(centerLat, centerLon))
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE -> {
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }
    }

    val lastCameraSignature = remember { arrayOf("") }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_DESTROY -> mapView.onDetach()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            update = { map ->
                map.overlays.clear()

                if (currentOnMapTapped != null) {
                    map.overlays.add(
                        MapEventsOverlay(object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                                if (p != null) {
                                    currentOnMapTapped?.invoke(GeoPointData(p.latitude, p.longitude))
                                    return true
                                }
                                return false
                            }

                            override fun longPressHelper(p: GeoPoint?): Boolean = false
                        })
                    )
                }

                // Draw non-selected routes first so selected route stays on top
                val orderedRoutes = routes.sortedBy { it.route.id == selectedRouteId }
                orderedRoutes.forEach { scored ->
                    val isSelected = scored.route.id == selectedRouteId
                    val routeColor = when (scored.label) {
                        RouteLabel.RECOMMENDED -> RecommendedGreen
                        RouteLabel.SHORTEST -> HighPriorityRed
                        RouteLabel.ALTERNATIVE -> AlternativeBlue
                    }
                    val line = Polyline(map).apply {
                        setPoints(scored.route.geometry.map { GeoPoint(it.lat, it.lon) })
                        outlinePaint.color = if (isSelected) {
                            routeColor.toArgb()
                        } else {
                            routeColor.copy(alpha = 0.55f).toArgb()
                        }
                        outlinePaint.strokeWidth = if (isSelected) 15f else 9f
                        setOnClickListener { _, _, _ ->
                            currentOnRouteClicked?.invoke(scored.route.id)
                            true
                        }
                    }
                    map.overlays.add(line)
                }

                // Origin Marker
                originPoint?.let { orig ->
                    map.overlays.add(
                        Marker(map).apply {
                            position = GeoPoint(orig.lat, orig.lon)
                            title = "Start"
                            icon = createPinDrawable(context, BrandBlue.toArgb(), verifiedRing = true, label = "A")
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        }
                    )
                }

                // Destination Marker
                destinationPoint?.let { dest ->
                    map.overlays.add(
                        Marker(map).apply {
                            position = GeoPoint(dest.lat, dest.lon)
                            title = "Destination"
                            icon = createPinDrawable(context, DeepNavy.toArgb(), verifiedRing = true, label = "B")
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        }
                    )
                }

                // Picked location pin (Report Hazard)
                pickedPin?.let { pin ->
                    map.overlays.add(
                        Marker(map).apply {
                            position = GeoPoint(pin.lat, pin.lon)
                            title = "Selected Hazard Location"
                            icon = createPinDrawable(context, BrandBlue.toArgb(), verifiedRing = true, label = "+")
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        }
                    )
                }

                // Hazard Markers
                hazards.forEach { hazard ->
                    val sev = hazard.parsedSeverity()
                    val pinColor = when (sev) {
                        HazardSeverity.HIGH -> HighPriorityRed.toArgb()
                        HazardSeverity.MEDIUM -> HazardAmber.toArgb()
                        HazardSeverity.LOW -> AlternativeBlue.toArgb()
                    }
                    val verified = hazard.parsedVerification() == VerificationStatus.VERIFIED
                    val glyph = when (sev) {
                        HazardSeverity.HIGH -> "!"
                        HazardSeverity.MEDIUM -> "•"
                        HazardSeverity.LOW -> "i"
                    }
                    map.overlays.add(
                        Marker(map).apply {
                            position = GeoPoint(hazard.latitude, hazard.longitude)
                            title = "${hazard.parsedCategory().label} (${sev.label})"
                            snippet = hazard.areaName
                            icon = createPinDrawable(context, pinColor, verifiedRing = verified, label = glyph)
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            setOnMarkerClickListener { _, _ ->
                                currentOnHazardClicked?.invoke(hazard)
                                true
                            }
                        }
                    )
                }

                val routeSig = routes.joinToString("|") {
                    val f = it.route.geometry.firstOrNull()
                    val l = it.route.geometry.lastOrNull()
                    "${it.route.id}:${it.route.geometry.size}:${f?.lat}:${l?.lon}"
                }
                val cameraSig = if (routes.isNotEmpty()) {
                    "routes:$routeSig"
                } else {
                    "center:$centerLat,$centerLon,$zoomLevel"
                }
                if (lastCameraSignature[0] != cameraSig) {
                    lastCameraSignature[0] = cameraSig
                    if (routes.isNotEmpty()) {
                        val allGeo = routes.flatMap { it.route.geometry }.map { GeoPoint(it.lat, it.lon) }
                        if (allGeo.size >= 2) {
                            val box = org.osmdroid.util.BoundingBox.fromGeoPointsSafe(allGeo)
                            map.post {
                                runCatching { map.zoomToBoundingBox(box, true, 90) }
                            }
                        }
                    } else {
                        map.post {
                            map.controller.setZoom(zoomLevel)
                            map.controller.animateTo(GeoPoint(centerLat, centerLon))
                        }
                    }
                }

                map.invalidate()
            },
            modifier = Modifier.fillMaxSize()
        )

        // Zoom + Locate controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onCenterMyLocation != null) {
                FilledIconButton(
                    onClick = {
                        onCenterMyLocation()
                        mapView.controller.animateTo(GeoPoint(centerLat, centerLon))
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("map_my_location_button"),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = BrandBlue
                    )
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Center on location")
                }
            }
            FilledIconButton(
                onClick = { mapView.controller.zoomIn() },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("map_zoom_in_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(Icons.Default.Add, contentDescription = "Zoom in")
            }
            FilledIconButton(
                onClick = { mapView.controller.zoomOut() },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("map_zoom_out_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Zoom out")
            }
        }

        // OpenStreetMap attribution
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Text(
                text = "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

private fun initOsmConfig(context: Context) {
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = context.packageName
    val base = File(context.cacheDir, "osmdroid").apply { mkdirs() }
    val tiles = File(base, "tiles").apply { mkdirs() }
    cfg.osmdroidBasePath = base
    cfg.osmdroidTileCache = tiles
}

private fun createPinDrawable(
    context: Context,
    fillColor: Int,
    verifiedRing: Boolean,
    label: String
): BitmapDrawable {
    val sizePx = (32 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val r = sizePx * 0.42f

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (verifiedRing) android.graphics.Color.WHITE else android.graphics.Color.DKGRAY
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, r + 4f, borderPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, r, fillPaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = sizePx * 0.42f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, cx, textY, textPaint)

    return BitmapDrawable(context.resources, bmp)
}
