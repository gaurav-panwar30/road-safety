package com.example

import com.example.domain.RouteScoringEngine
import com.example.model.CoverageLevel
import com.example.model.GeoPointData
import com.example.model.HazardCategory
import com.example.model.HazardSeverity
import com.example.model.HazardStatus
import com.example.model.RoadHazard
import com.example.model.RouteAlternative
import com.example.model.RouteCharacteristics
import com.example.model.RouteLabel
import com.example.model.RoutePreferences
import com.example.model.ScoringWeights
import com.example.model.VerificationStatus
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class RouteScoringEngineTest {

    private val nowMs = 1_780_000_000_000L

    private fun makeRoute(
        id: String,
        distanceMeters: Double,
        durationSeconds: Double,
        points: List<GeoPointData>
    ) = RouteAlternative(
        id = id,
        name = id,
        distanceMeters = distanceMeters,
        durationSeconds = durationSeconds,
        geometry = points,
        summary = id
    )

    private fun makeHazard(
        id: String,
        lat: Double,
        lon: Double,
        category: HazardCategory = HazardCategory.POTHOLE,
        severity: HazardSeverity = HazardSeverity.HIGH,
        verification: VerificationStatus = VerificationStatus.VERIFIED,
        status: HazardStatus = HazardStatus.VERIFIED,
        ageDays: Double = 1.0,
        duplicateGroupId: String? = null
    ): RoadHazard {
        val createdMs = nowMs - (ageDays * 86_400_000.0).toLong()
        return RoadHazard(
            id = id,
            reporterId = "user1",
            reporterName = "Test",
            category = category.name,
            description = "Test hazard $id",
            latitude = lat,
            longitude = lon,
            areaName = "MI Road",
            city = "Jaipur",
            severity = severity.name,
            verificationStatus = verification.name,
            status = status.name,
            duplicateGroupId = duplicateGroupId,
            createdAt = Timestamp(Date(createdMs)),
            updatedAt = Timestamp(Date(createdMs))
        )
    }

    @Test
    fun `safer slightly longer route beats hazardous shortest route`() {
        val engine = RouteScoringEngine(ScoringWeights())
        val shortRoute = makeRoute(
            id = "short",
            distanceMeters = 3000.0,
            durationSeconds = 420.0,
            points = listOf(GeoPointData(26.9150, 75.8000), GeoPointData(26.9150, 75.8300))
        )
        val safeRoute = makeRoute(
            id = "safe",
            distanceMeters = 3350.0,
            durationSeconds = 450.0,
            points = listOf(GeoPointData(26.9250, 75.8000), GeoPointData(26.9250, 75.8300))
        )

        val hazards = listOf(
            makeHazard("h1", 26.9151, 75.8100, severity = HazardSeverity.HIGH),
            makeHazard("h2", 26.9150, 75.8200, severity = HazardSeverity.HIGH)
        )

        val scored = engine.scoreRoutes(listOf(shortRoute, safeRoute), hazards, nowMs)
        assertEquals(2, scored.size)
        assertEquals("safe", scored.first().route.id)
        assertEquals(RouteLabel.RECOMMENDED, scored.first().label)
        assertEquals("short", scored.last().route.id)
        assertEquals(RouteLabel.SHORTEST, scored.last().label)
        assertEquals(2, scored.last().breakdown.deduplicatedHazardCount)
        assertEquals(0, scored.first().breakdown.deduplicatedHazardCount)
    }

    @Test
    fun `duplicate nearby hazards of same category collapse into single cluster`() {
        val engine = RouteScoringEngine()
        val route = makeRoute(
            id = "r1",
            distanceMeters = 2000.0,
            durationSeconds = 300.0,
            points = listOf(GeoPointData(26.9150, 75.8000), GeoPointData(26.9150, 75.8200))
        )
        // Two potholes ~15m apart + one matching duplicateGroupId
        val h1 = makeHazard("h1", 26.9150, 75.8050, verification = VerificationStatus.UNVERIFIED)
        val h2 = makeHazard("h2", 26.9151, 75.8051, verification = VerificationStatus.VERIFIED)
        val h3 = makeHazard("h3", 26.9150, 75.8090, category = HazardCategory.ROAD_CRACK, duplicateGroupId = "grp_a")
        val h4 = makeHazard("h4", 26.9150, 75.8091, category = HazardCategory.DAMAGED_ROAD, duplicateGroupId = "grp_a")

        val scored = engine.scoreRoutes(listOf(route), listOf(h1, h2, h3, h4), nowMs).single()
        assertEquals(4, scored.breakdown.totalRawReports)
        assertEquals(2, scored.breakdown.deduplicatedHazardCount)
    }

    @Test
    fun `resolved and rejected hazards are excluded from exposure scoring`() {
        val engine = RouteScoringEngine()
        val route = makeRoute(
            id = "r1",
            distanceMeters = 1500.0,
            durationSeconds = 240.0,
            points = listOf(GeoPointData(26.9150, 75.8000), GeoPointData(26.9150, 75.8150))
        )
        val resolved = makeHazard("res", 26.9150, 75.8050, status = HazardStatus.RESOLVED)
        val rejected = makeHazard("rej", 26.9150, 75.8070, status = HazardStatus.REJECTED, verification = VerificationStatus.REJECTED)

        val scored = engine.scoreRoutes(listOf(route), listOf(resolved, rejected), nowMs).single()
        assertEquals(0, scored.breakdown.deduplicatedHazardCount)
        assertEquals(CoverageLevel.LIMITED, scored.coverageLevel)
        assertTrue(scored.explanation.contains("Unreported roads should not be assumed hazard-free"))
    }

    @Test
    fun `freshness age decay and verification weighting work as specified`() {
        val engine = RouteScoringEngine()
        assertEquals(1.0, engine.freshnessWeight(2.0), 0.001)
        assertEquals(0.7, engine.freshnessWeight(14.0), 0.001)
        assertEquals(0.4, engine.freshnessWeight(45.0), 0.001)
        assertEquals(0.2, engine.freshnessWeight(120.0), 0.001)

        val route = makeRoute(
            id = "r1",
            distanceMeters = 1000.0,
            durationSeconds = 180.0,
            points = listOf(GeoPointData(26.9150, 75.8000), GeoPointData(26.9150, 75.8100))
        )
        val freshVerified = makeHazard("fv", 26.9150, 75.8050, verification = VerificationStatus.VERIFIED, ageDays = 1.0)
        val staleUnverified = makeHazard("su", 26.9150, 75.8050, verification = VerificationStatus.UNVERIFIED, ageDays = 100.0)

        val s1 = engine.scoreRoutes(listOf(route), listOf(freshVerified), nowMs).single().breakdown.weightedExposure
        val s2 = engine.scoreRoutes(listOf(route), listOf(staleUnverified), nowMs).single().breakdown.weightedExposure
        assertTrue(s1 > s2 * 4.0)
    }

    @Test
    fun `point to segment projection accurately filters proximity threshold`() {
        val engine = RouteScoringEngine()
        val a = GeoPointData(26.9150, 75.8000)
        val b = GeoPointData(26.9150, 75.8200)
        val near = GeoPointData(26.9154, 75.8100) // ~44m north
        val far = GeoPointData(26.9170, 75.8100)  // ~222m north

        assertTrue(engine.distancePointToSegmentMeters(near, a, b) <= 80.0)
        assertTrue(engine.distancePointToSegmentMeters(far, a, b) > 150.0)
    }

    @Test
    fun `route preferences penalize tolls unpaved roads and sharp curves`() {
        val straightSmooth = makeRoute(
            id = "smooth",
            distanceMeters = 3300.0,
            durationSeconds = 420.0,
            points = listOf(
                GeoPointData(26.9150, 75.8000),
                GeoPointData(26.9150, 75.8150),
                GeoPointData(26.9150, 75.8300)
            )
        )
        val curvyTollUnpaved = makeRoute(
            id = "curvy_toll",
            distanceMeters = 3100.0,
            durationSeconds = 390.0,
            points = listOf(
                GeoPointData(26.9150, 75.8000),
                GeoPointData(26.9150, 75.8080),
                GeoPointData(26.9200, 75.8080), // 90 deg sharp turn
                GeoPointData(26.9200, 75.8160), // 90 deg sharp turn
                GeoPointData(26.9150, 75.8160), // 90 deg sharp turn
                GeoPointData(26.9150, 75.8300)
            )
        ).copy(
            characteristics = RouteCharacteristics(
                tollSegmentCount = 2,
                unpavedSegmentCount = 1,
                sharpCurveCount = 4,
                stepSharpTurnCount = 2
            )
        )

        val engine = RouteScoringEngine(
            weights = ScoringWeights(),
            preferences = RoutePreferences(
                avoidTolls = true,
                avoidUnpavedRoads = true,
                avoidSharpCurves = true
            )
        )
        val scored = engine.scoreRoutes(listOf(curvyTollUnpaved, straightSmooth), emptyList(), nowMs)
        assertEquals("smooth", scored.first().route.id)
        assertEquals(RouteLabel.RECOMMENDED, scored.first().label)
        assertTrue(scored.last().preferenceNotes.any { it.contains("Toll") })
        assertTrue(scored.last().preferenceNotes.any { it.contains("unpaved") })
        assertTrue(scored.last().preferenceNotes.any { it.contains("sharp curve") })
        assertEquals(4, RouteScoringEngine.countSharpCurves(curvyTollUnpaved.geometry))
    }
}
