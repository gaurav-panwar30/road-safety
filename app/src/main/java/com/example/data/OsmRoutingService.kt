package com.example.data

import com.example.domain.RouteScoringEngine
import com.example.model.GeoPointData
import com.example.model.PlaceSuggestion
import com.example.model.RouteAlternative
import com.example.model.RouteCharacteristics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface RoutingResult {
    data class Success(
        val routes: List<RouteAlternative>,
        val alternativesAvailable: Boolean,
        val note: String? = null
    ) : RoutingResult

    data class Error(val message: String) : RoutingResult
}

sealed interface GeocodingResult {
    data class Success(val suggestions: List<PlaceSuggestion>) : GeocodingResult
    data class Error(val message: String) : GeocodingResult
}

interface RoutingProvider {
    suspend fun fetchRoutes(origin: GeoPointData, destination: GeoPointData): RoutingResult
    suspend fun searchPlaces(query: String, cityBias: String = "Jaipur"): GeocodingResult
}

/**
 * Modular OpenStreetMap + OSRM + Nominatim service.
 * Never fabricates routes or duplicates a single route into multiple alternatives.
 */
class OsmRoutingService(
    private val osrmBaseUrl: String = "https://router.project-osrm.org",
    private val nominatimBaseUrl: String = "https://nominatim.openstreetmap.org"
) : RoutingProvider {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun fetchRoutes(
        origin: GeoPointData,
        destination: GeoPointData
    ): RoutingResult = withContext(Dispatchers.IO) {
        if (!isValidCoordinate(origin) || !isValidCoordinate(destination)) {
            return@withContext RoutingResult.Error("Invalid origin or destination coordinates.")
        }
        if (origin.lat == destination.lat && origin.lon == destination.lon) {
            return@withContext RoutingResult.Error("Origin and destination are identical.")
        }

        val url = "$osrmBaseUrl/route/v1/driving/" +
            "${origin.lon},${origin.lat};${destination.lon},${destination.lat}" +
            "?overview=full&geometries=geojson&alternatives=3&steps=true"

        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SmartRoadAndroid/1.0 (contact@smartroad-demo.local)")
                .build()

            var lastException: Exception? = null
            var responseCode = 0
            var body = ""
            for (attempt in 0..1) {
                var shouldRetry = false
                try {
                    client.newCall(request).execute().use { response ->
                        responseCode = response.code
                        body = response.body?.string().orEmpty()
                        lastException = null
                        shouldRetry = responseCode >= 500
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    lastException = e
                    shouldRetry = true
                }
                if (attempt == 0 && shouldRetry) {
                    kotlinx.coroutines.delay(500)
                } else {
                    break
                }
            }
            lastException?.let { throw it }
            if (responseCode == 429) {
                return@withContext RoutingResult.Error("Routing service rate limit reached. Please wait a few seconds and retry.")
            }
            if (responseCode !in 200..299) {
                return@withContext RoutingResult.Error("Routing provider returned HTTP $responseCode.")
            }
            if (body.isBlank()) {
                return@withContext RoutingResult.Error("Empty response from OSRM routing service.")
            }

            run {

                val json = JSONObject(body)
                val code = json.optString("code", "")
                if (code != "Ok") {
                    val msg = json.optString("message", "No drivable route found between these points.")
                    return@withContext RoutingResult.Error("Routing error: $msg")
                }

                val routesArray = json.optJSONArray("routes") ?: JSONArray()
                if (routesArray.length() == 0) {
                    return@withContext RoutingResult.Error("No routes returned by OSRM for these coordinates.")
                }

                val parsedRoutes = mutableListOf<RouteAlternative>()
                for (i in 0 until minOf(routesArray.length(), 3)) {
                    val item = routesArray.getJSONObject(i)
                    val distance = item.optDouble("distance", 0.0)
                    val duration = item.optDouble("duration", 0.0)
                    val geomObj = item.optJSONObject("geometry")
                    val coords = geomObj?.optJSONArray("coordinates") ?: JSONArray()
                    val points = ArrayList<GeoPointData>(coords.length())
                    for (j in 0 until coords.length()) {
                        val pt = coords.getJSONArray(j)
                        val lon = pt.getDouble(0)
                        val lat = pt.getDouble(1)
                        points.add(GeoPointData(lat = lat, lon = lon))
                    }
                    if (points.size >= 2) {
                        val legs = item.optJSONArray("legs")
                        val legSummary = if (legs != null && legs.length() > 0) {
                            legs.getJSONObject(0).optString("summary", "").takeIf { it.isNotBlank() }
                        } else null
                        val characteristics = extractCharacteristics(legs, points)

                        val routeLetter = ('A' + i)
                        parsedRoutes.add(
                            RouteAlternative(
                                id = "osrm_route_$i",
                                name = if (legSummary != null) "Route $routeLetter · $legSummary" else "Route $routeLetter",
                                distanceMeters = distance,
                                durationSeconds = duration,
                                geometry = points,
                                summary = legSummary ?: "OSRM driving corridor",
                                characteristics = characteristics
                            )
                        )
                    }
                }

                if (parsedRoutes.isEmpty()) {
                    return@withContext RoutingResult.Error("OSRM returned invalid route geometry.")
                }

                val hasAlts = parsedRoutes.size > 1
                val note = if (!hasAlts) {
                    "OSRM returned 1 primary route. Alternative corridors are unavailable for this origin/destination pair."
                } else null

                RoutingResult.Success(
                    routes = parsedRoutes,
                    alternativesAvailable = hasAlts,
                    note = note
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RoutingResult.Error("Unable to reach OSRM routing service: ${e.localizedMessage ?: "Network error"}")
        }
    }

    override suspend fun searchPlaces(query: String, cityBias: String): GeocodingResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.length < 2) {
                return@withContext GeocodingResult.Success(emptyList())
            }
            val fullQuery = if (cityBias.isNotBlank() && !trimmed.contains(cityBias, ignoreCase = true)) {
                "$trimmed, $cityBias"
            } else {
                trimmed
            }
            val encoded = URLEncoder.encode(fullQuery, "UTF-8")
            val url = "$nominatimBaseUrl/search?q=$encoded&format=jsonv2&limit=6&addressdetails=1"

            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SmartRoadAndroid/1.0 (contact@smartroad-demo.local)")
                    .header("Accept-Language", "en")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.code == 429) {
                        return@withContext GeocodingResult.Error("Geocoding rate limit reached. Try a preset landmark or wait a moment.")
                    }
                    if (!response.isSuccessful) {
                        return@withContext GeocodingResult.Error("Geocoding service returned HTTP ${response.code}.")
                    }
                    val body = response.body?.string().orEmpty()
                    val arr = JSONArray(body)
                    val results = mutableListOf<PlaceSuggestion>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val display = obj.optString("display_name", "")
                        val lat = obj.optString("lat", "").toDoubleOrNull()
                        val lon = obj.optString("lon", "").toDoubleOrNull()
                        if (display.isNotBlank() && lat != null && lon != null) {
                            val short = display.split(",").take(2).joinToString(",").trim()
                            results.add(
                                PlaceSuggestion(
                                    displayName = display,
                                    shortName = short.ifBlank { display },
                                    lat = lat,
                                    lon = lon,
                                    isPreset = false
                                )
                            )
                        }
                    }
                    GeocodingResult.Success(results)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GeocodingResult.Error("Geocoding unavailable: ${e.localizedMessage ?: "Network error"}")
            }
        }

    private fun isValidCoordinate(pt: GeoPointData): Boolean =
        pt.lat in -90.0..90.0 && pt.lon in -180.0..180.0 && !pt.lat.isNaN() && !pt.lon.isNaN()

    private fun extractCharacteristics(legs: JSONArray?, points: List<GeoPointData>): RouteCharacteristics {
        var tollCount = 0
        var unpavedCount = 0
        var sharpTurnCount = 0

        if (legs != null) {
            for (l in 0 until legs.length()) {
                val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                for (s in 0 until steps.length()) {
                    val step = steps.getJSONObject(s)
                    val name = step.optString("name", "").lowercase()
                    val ref = step.optString("ref", "").lowercase()
                    val intersections = step.optJSONArray("intersections")
                    val classesBuilder = StringBuilder()
                    if (intersections != null) {
                        for (k in 0 until intersections.length()) {
                            val cls = intersections.getJSONObject(k).optJSONArray("classes") ?: continue
                            for (c in 0 until cls.length()) {
                                classesBuilder.append(cls.optString(c, "").lowercase()).append(' ')
                            }
                        }
                    }
                    val classesStr = classesBuilder.toString()

                    if ("toll" in classesStr || TOLL_HINT_REGEX.containsMatchIn("$name $ref")) {
                        tollCount++
                    }
                    if ("unpaved" in classesStr || "track" in classesStr || UNPAVED_HINT_REGEX.containsMatchIn(name)) {
                        unpavedCount++
                    }

                    val modifier = step.optJSONObject("maneuver")?.optString("modifier", "")?.lowercase().orEmpty()
                    if (modifier == "sharp left" || modifier == "sharp right" || modifier == "uturn") {
                        sharpTurnCount++
                    }
                }
            }
        }

        val geometricCurves = RouteScoringEngine.countSharpCurves(points)
        return RouteCharacteristics(
            tollSegmentCount = tollCount,
            unpavedSegmentCount = unpavedCount,
            sharpCurveCount = geometricCurves,
            stepSharpTurnCount = sharpTurnCount
        )
    }

    private companion object {
        val TOLL_HINT_REGEX = Regex("\\b(toll|tollway|expressway|turnpike|toll\\s*plaza)\\b")
        val UNPAVED_HINT_REGEX = Regex("\\b(unpaved|dirt|gravel|track|kachcha|mud|trail)\\b")
    }
}
