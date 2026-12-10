package com.example.domain

import com.example.model.CoverageLevel
import com.example.model.GeoPointData
import com.example.model.HazardCategory
import com.example.model.HazardExposureBreakdown
import com.example.model.HazardSeverity
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.model.RouteAlternative
import com.example.model.RouteLabel
import com.example.model.RoutePreferences
import com.example.model.ScoredRoute
import com.example.model.ScoringWeights
import com.example.model.VerificationStatus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Modular route-scoring engine for SmartRoad.
 * Lower composite normalized score = more preferable route under the configured weights & preferences.
 */
class RouteScoringEngine(
    private val weights: ScoringWeights = ScoringWeights(),
    private val preferences: RoutePreferences = RoutePreferences()
) {
    companion object {
        private const val EARTH_RADIUS_M = 6_371_000.0
        private const val MILLIS_PER_DAY = 86_400_000.0
        private const val SHARP_CURVE_THRESHOLD_DEG = 55.0
        private const val MIN_CURVE_LEG_METERS = 15.0

        fun countSharpCurves(geometry: List<GeoPointData>): Int {
            if (geometry.size < 3) return 0
            // Subsample vertices spaced at least MIN_CURVE_LEG_METERS apart to ignore micro-jitter
            val filtered = mutableListOf(geometry.first())
            for (i in 1 until geometry.size) {
                val prev = filtered.last()
                val curr = geometry[i]
                if (quickDistMeters(prev, curr) >= MIN_CURVE_LEG_METERS || i == geometry.lastIndex) {
                    filtered.add(curr)
                }
            }
            if (filtered.size < 3) return 0

            var sharpCount = 0
            for (i in 1 until filtered.size - 1) {
                val b1 = bearingDeg(filtered[i - 1], filtered[i])
                val b2 = bearingDeg(filtered[i], filtered[i + 1])
                var diff = abs(b2 - b1) % 360.0
                if (diff > 180.0) diff = 360.0 - diff
                if (diff >= SHARP_CURVE_THRESHOLD_DEG) {
                    sharpCount++
                }
            }
            return sharpCount
        }

        private fun bearingDeg(a: GeoPointData, b: GeoPointData): Double {
            val lat1 = a.lat * PI / 180.0
            val lat2 = b.lat * PI / 180.0
            val dLon = (b.lon - a.lon) * PI / 180.0
            val y = sin(dLon) * cos(lat2)
            val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
            return (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
        }

        private fun quickDistMeters(a: GeoPointData, b: GeoPointData): Double {
            val dLat = (b.lat - a.lat) * 111_132.92
            val dLon = (b.lon - a.lon) * 111_412.84 * cos(((a.lat + b.lat) / 2.0) * PI / 180.0)
            return sqrt(dLat * dLat + dLon * dLon)
        }
    }

    fun scoreRoutes(
        routes: List<RouteAlternative>,
        hazards: List<RoadHazard>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<ScoredRoute> {
        if (routes.isEmpty()) return emptyList()

        // Filter out resolved or rejected hazards
        val activeHazards = hazards.filter { hazard ->
            val status = hazard.parsedStatus()
            val ver = hazard.parsedVerification()
            status != HazardStatus.RESOLVED &&
                status != HazardStatus.REJECTED &&
                ver != VerificationStatus.REJECTED
        }

        // Compute per-route exposure
        val rawEvaluations = routes.map { route ->
            val nearby = activeHazards.filter { hazard ->
                distancePointToPolylineMeters(
                    GeoPointData(hazard.latitude, hazard.longitude),
                    route.geometry
                ) <= weights.proximityThresholdMeters
            }
            val clusters = deduplicateHazards(nearby)
            val breakdown = buildBreakdown(nearby, clusters, nowMillis)
            route to breakdown
        }

        val maxDist = rawEvaluations.maxOf { it.first.distanceMeters }.coerceAtLeast(1.0)
        val maxDur = rawEvaluations.maxOf { it.first.durationSeconds }.coerceAtLeast(1.0)
        val maxExposure = rawEvaluations.maxOf { it.second.weightedExposure }.coerceAtLeast(1.0)
        val maxSeverity = rawEvaluations.maxOf { it.second.weightedSeverity }.coerceAtLeast(1.0)

        val curveCounts = rawEvaluations.associate { (route, _) ->
            val geomCurves = max(route.characteristics.sharpCurveCount, countSharpCurves(route.geometry))
            route.id to (geomCurves + route.characteristics.stepSharpTurnCount)
        }
        val maxCurves = curveCounts.values.maxOrNull()?.coerceAtLeast(1) ?: 1

        val shortestRouteId = routes.minByOrNull { it.distanceMeters }?.id

        val provisional = rawEvaluations.map { (route, breakdown) ->
            val distNorm = route.distanceMeters / maxDist
            val durNorm = route.durationSeconds / maxDur
            val expNorm = if (breakdown.weightedExposure == 0.0) 0.0 else breakdown.weightedExposure / maxExposure
            val sevNorm = if (breakdown.weightedSeverity == 0.0) 0.0 else breakdown.weightedSeverity / maxSeverity

            val baseScore =
                (weights.distanceWeight * distNorm) +
                    (weights.durationWeight * durNorm) +
                    (weights.hazardExposureWeight * expNorm) +
                    (weights.hazardSeverityWeight * sevNorm)

            var prefPenalty = 0.0
            val prefNotes = mutableListOf<String>()

            if (preferences.avoidTolls) {
                if (route.characteristics.tollSegmentCount > 0) {
                    prefPenalty += 0.35
                    prefNotes.add("Toll/expressway segments detected (${route.characteristics.tollSegmentCount})")
                } else {
                    prefNotes.add("No toll hints in route steps")
                }
            }

            if (preferences.avoidUnpavedRoads) {
                val damagedRoadHazards = breakdown.nearbyHazards.count {
                    val cat = it.parsedCategory()
                    cat == HazardCategory.DAMAGED_ROAD || cat == HazardCategory.POTHOLE
                }
                if (route.characteristics.unpavedSegmentCount > 0 || damagedRoadHazards > 0) {
                    prefPenalty += 0.25 + (0.10 * min(damagedRoadHazards, 3))
                    val parts = buildList {
                        if (route.characteristics.unpavedSegmentCount > 0) {
                            add("${route.characteristics.unpavedSegmentCount} unpaved step(s)")
                        }
                        if (damagedRoadHazards > 0) {
                            add("$damagedRoadHazards damaged-surface report(s)")
                        }
                    }
                    prefNotes.add("Surface caution: ${parts.joinToString(", ")}")
                } else {
                    prefNotes.add("Paved corridor (no unpaved hints)")
                }
            }

            if (preferences.avoidSharpCurves) {
                val curves = curveCounts[route.id] ?: 0
                if (curves > 0) {
                    prefPenalty += 0.30 * (curves.toDouble() / maxCurves.toDouble())
                }
                prefNotes.add("$curves sharp curve(s)/turn(s)")
            }

            val composite = (baseScore + prefPenalty).coerceIn(0.0, 1.5)
            Triple(route, breakdown, Triple(composite, prefNotes, curveCounts[route.id] ?: 0))
        }

        val recommendedRouteId = provisional.minByOrNull { it.third.first }?.first?.id

        return provisional
            .sortedBy { it.third.first }
            .map { (route, breakdown, meta) ->
                val (score, prefNotes, _) = meta
                val label = when {
                    route.id == recommendedRouteId -> RouteLabel.RECOMMENDED
                    route.id == shortestRouteId -> RouteLabel.SHORTEST
                    else -> RouteLabel.ALTERNATIVE
                }
                val coverage = computeCoverage(route.distanceMeters, breakdown, activeHazards.size)
                val explanation = buildExplanation(
                    label = label,
                    route = route,
                    breakdown = breakdown,
                    coverage = coverage,
                    totalCandidates = routes.size
                )
                ScoredRoute(
                    route = route,
                    label = label,
                    normalizedScore = (score * 100.0).coerceIn(0.0, 100.0),
                    breakdown = breakdown,
                    coverageLevel = coverage,
                    explanation = explanation,
                    preferenceNotes = prefNotes
                )
            }
    }

    fun deduplicateHazards(hazards: List<RoadHazard>): List<List<RoadHazard>> {
        if (hazards.isEmpty()) return emptyList()
        val clusters = mutableListOf<MutableList<RoadHazard>>()

        for (hazard in hazards) {
            val matchingCluster = clusters.firstOrNull { cluster ->
                val rep = cluster.first()
                val sameGroupId = !hazard.duplicateGroupId.isNullOrBlank() &&
                    hazard.duplicateGroupId == rep.duplicateGroupId
                val closeSameCategory = hazard.category == rep.category &&
                    haversineMeters(
                        hazard.latitude, hazard.longitude,
                        rep.latitude, rep.longitude
                    ) <= weights.duplicateRadiusMeters
                sameGroupId || closeSameCategory
            }
            if (matchingCluster != null) {
                matchingCluster.add(hazard)
            } else {
                clusters.add(mutableListOf(hazard))
            }
        }
        return clusters
    }

    private fun buildBreakdown(
        rawNearby: List<RoadHazard>,
        clusters: List<List<RoadHazard>>,
        nowMillis: Long
    ): HazardExposureBreakdown {
        var highCount = 0
        var medCount = 0
        var lowCount = 0
        var verifiedCount = 0
        var unverifiedCount = 0
        var weightedExposure = 0.0
        var weightedSeverity = 0.0

        for (cluster in clusters) {
            // Representative takes highest verification, then highest severity
            val rep = cluster.maxWithOrNull(
                compareBy<RoadHazard> { it.parsedVerification() == VerificationStatus.VERIFIED }
                    .thenBy { it.parsedSeverity().weight }
                    .thenBy { it.createdAt?.toDate()?.time ?: nowMillis }
            ) ?: continue

            val sev = rep.parsedSeverity()
            when (sev) {
                HazardSeverity.HIGH -> highCount++
                HazardSeverity.MEDIUM -> medCount++
                HazardSeverity.LOW -> lowCount++
            }

            val ver = rep.parsedVerification()
            if (ver == VerificationStatus.VERIFIED) verifiedCount++ else unverifiedCount++

            val createdMs = rep.createdAt?.toDate()?.time ?: nowMillis
            val ageDays = max(0.0, (nowMillis - createdMs) / MILLIS_PER_DAY)
            val freshness = freshnessWeight(ageDays)
            val confidenceFactor = rep.aiConfidence?.coerceIn(0.4, 1.0) ?: 1.0
            val verWeight = ver.weight

            val clusterExposure = verWeight * freshness * confidenceFactor
            weightedExposure += clusterExposure
            weightedSeverity += sev.weight * verWeight * freshness
        }

        return HazardExposureBreakdown(
            totalRawReports = rawNearby.size,
            deduplicatedHazardCount = clusters.size,
            highSeverityCount = highCount,
            mediumSeverityCount = medCount,
            lowSeverityCount = lowCount,
            verifiedCount = verifiedCount,
            unverifiedCount = unverifiedCount,
            weightedExposure = weightedExposure,
            weightedSeverity = weightedSeverity,
            nearbyHazards = rawNearby
        )
    }

    fun freshnessWeight(ageDays: Double): Double = when {
        ageDays < 7.0 -> 1.0
        ageDays < 30.0 -> 0.7
        ageDays < 90.0 -> 0.4
        else -> 0.2
    }

    private fun computeCoverage(
        distanceMeters: Double,
        breakdown: HazardExposureBreakdown,
        globalActiveHazards: Int
    ): CoverageLevel {
        if (globalActiveHazards == 0) return CoverageLevel.LIMITED
        if (breakdown.deduplicatedHazardCount == 0 && distanceMeters > 2000.0) {
            return CoverageLevel.LIMITED
        }
        return if (breakdown.verifiedCount > 0 || breakdown.deduplicatedHazardCount >= 2) {
            CoverageLevel.HIGH
        } else {
            CoverageLevel.MODERATE
        }
    }

    private fun buildExplanation(
        label: RouteLabel,
        route: RouteAlternative,
        breakdown: HazardExposureBreakdown,
        coverage: CoverageLevel,
        totalCandidates: Int
    ): String {
        if (coverage == CoverageLevel.LIMITED && breakdown.deduplicatedHazardCount == 0) {
            return "Limited road-condition information is available for this route. Unreported roads should not be assumed hazard-free."
        }
        return when (label) {
            RouteLabel.RECOMMENDED -> {
                if (breakdown.deduplicatedHazardCount == 0) {
                    "Recommended because no active road hazards were reported along this corridor while keeping distance (${formatKm(route.distanceMeters)}) and travel time balanced."
                } else {
                    "Recommended because it balances distance (${formatKm(route.distanceMeters)}) and time with lower exposure (${breakdown.highSeverityCount} high-severity, ${breakdown.deduplicatedHazardCount} total clusters)."
                }
            }
            RouteLabel.SHORTEST -> {
                if (breakdown.highSeverityCount > 0 || breakdown.deduplicatedHazardCount > 0) {
                    "Shortest path by distance (${formatKm(route.distanceMeters)}), but passes near ${breakdown.deduplicatedHazardCount} reported hazard(s) (${breakdown.highSeverityCount} high-severity)."
                } else {
                    "Shortest path by distance (${formatKm(route.distanceMeters)}) across ${totalCandidates} candidate route(s)."
                }
            }
            RouteLabel.ALTERNATIVE -> {
                "Alternative corridor (${formatKm(route.distanceMeters)}) with ${breakdown.deduplicatedHazardCount} nearby reported hazard(s) (${breakdown.verifiedCount} verified, ${breakdown.unverifiedCount} unverified)."
            }
        }
    }

    private fun formatKm(meters: Double): String = String.format("%.1f km", meters / 1000.0)

    fun distancePointToPolylineMeters(
        point: GeoPointData,
        polyline: List<GeoPointData>
    ): Double {
        if (polyline.isEmpty()) return Double.MAX_VALUE
        if (polyline.size == 1) {
            return haversineMeters(point.lat, point.lon, polyline[0].lat, polyline[0].lon)
        }
        var minDist = Double.MAX_VALUE
        for (i in 0 until polyline.size - 1) {
            val d = distancePointToSegmentMeters(point, polyline[i], polyline[i + 1])
            if (d < minDist) minDist = d
        }
        return minDist
    }

    fun distancePointToSegmentMeters(
        p: GeoPointData,
        a: GeoPointData,
        b: GeoPointData
    ): Double {
        if (a.lat == b.lat && a.lon == b.lon) {
            return haversineMeters(p.lat, p.lon, a.lat, a.lon)
        }
        // Local equirectangular projection around segment midpoint
        val refLatRad = ((a.lat + b.lat) / 2.0) * PI / 180.0
        val metersPerDegLat = 111_132.92
        val metersPerDegLon = 111_412.84 * cos(refLatRad)

        val ax = (a.lon - a.lon) * metersPerDegLon
        val ay = (a.lat - a.lat) * metersPerDegLat
        val bx = (b.lon - a.lon) * metersPerDegLon
        val by = (b.lat - a.lat) * metersPerDegLat
        val px = (p.lon - a.lon) * metersPerDegLon
        val py = (p.lat - a.lat) * metersPerDegLat

        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq <= 1e-9) 0.0 else ((px * dx + py * dy) / lenSq).coerceIn(0.0, 1.0)
        val projLon = a.lon + t * (b.lon - a.lon)
        val projLat = a.lat + t * (b.lat - a.lat)
        return haversineMeters(p.lat, p.lon, projLat, projLon)
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLon = (lon2 - lon1) * PI / 180.0
        val rLat1 = lat1 * PI / 180.0
        val rLat2 = lat2 * PI / 180.0

        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_M * c
    }
}
