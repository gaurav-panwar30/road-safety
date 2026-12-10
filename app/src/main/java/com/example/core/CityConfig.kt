package com.example.core

import com.example.model.PlaceSuggestion

data class CityPreset(
    val name: String,
    val state: String,
    val centerLat: Double,
    val centerLon: Double,
    val defaultZoom: Double,
    val landmarks: List<PlaceSuggestion>
)

object CityConfig {
    val JAIPUR = CityPreset(
        name = "Jaipur",
        state = "Rajasthan",
        centerLat = 26.9124,
        centerLon = 75.7873,
        defaultZoom = 13.2,
        landmarks = listOf(
            PlaceSuggestion("MI Road (Panch Batti), Jaipur", "MI Road, Panch Batti", 26.9154, 75.8056, true),
            PlaceSuggestion("Hawa Mahal, Badi Chaupar, Jaipur", "Hawa Mahal", 26.9239, 75.8267, true),
            PlaceSuggestion("Malviya Nagar (GT Central), Jaipur", "Malviya Nagar", 26.8549, 75.8243, true),
            PlaceSuggestion("Mansarovar Metro Station, Jaipur", "Mansarovar Metro", 26.8794, 75.7501, true),
            PlaceSuggestion("JLN Marg (Jawahar Circle), Jaipur", "Jawahar Circle", 26.8428, 75.8012, true),
            PlaceSuggestion("Vaishali Nagar (Amrapali Circle), Jaipur", "Vaishali Nagar", 26.9114, 75.7441, true),
            PlaceSuggestion("Jaipur Junction Railway Station", "Jaipur Junction", 26.9196, 75.7880, true),
            PlaceSuggestion("Tonk Road (Rambagh Circle), Jaipur", "Rambagh Circle", 26.8982, 75.8087, true),
            PlaceSuggestion("Sitapura Industrial Area, Jaipur", "Sitapura", 26.7834, 75.8286, true)
        )
    )

    val DELHI = CityPreset(
        name = "New Delhi",
        state = "Delhi",
        centerLat = 28.6139,
        centerLon = 77.2090,
        defaultZoom = 12.5,
        landmarks = listOf(
            PlaceSuggestion("Connaught Place, New Delhi", "Connaught Place", 28.6315, 77.2167, true),
            PlaceSuggestion("India Gate, New Delhi", "India Gate", 28.6129, 77.2295, true),
            PlaceSuggestion("Hauz Khas, New Delhi", "Hauz Khas", 28.5494, 77.2001, true)
        )
    )

    val BENGALURU = CityPreset(
        name = "Bengaluru",
        state = "Karnataka",
        centerLat = 12.9716,
        centerLon = 77.5946,
        defaultZoom = 12.5,
        landmarks = listOf(
            PlaceSuggestion("MG Road, Bengaluru", "MG Road", 12.9756, 77.6066, true),
            PlaceSuggestion("Koramangala 4th Block, Bengaluru", "Koramangala", 12.9352, 77.6245, true),
            PlaceSuggestion("Indiranagar 100ft Road, Bengaluru", "Indiranagar", 12.9784, 77.6408, true)
        )
    )

    val SUPPORTED_CITIES = listOf(JAIPUR, DELHI, BENGALURU)

    fun byName(cityName: String): CityPreset =
        SUPPORTED_CITIES.firstOrNull { it.name.equals(cityName, ignoreCase = true) } ?: JAIPUR
}
