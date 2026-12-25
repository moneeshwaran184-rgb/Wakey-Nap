package com.wakestop.util

import kotlin.math.*

object DistanceUtils {
    private const val EARTH_RADIUS_METERS = 6371000.0

    /**
     * Calculates the great-circle distance between two GPS coordinates using the Haversine formula.
     */
    fun calculateDistanceMeters(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double
    ): Double {
        val dLat = Math.toRadians(endLat - startLat)
        val dLon = Math.toRadians(endLon - startLon)

        val lat1Rad = Math.toRadians(startLat)
        val lat2Rad = Math.toRadians(endLat)

        val a = sin(dLat / 2).pow(2) +
                cos(lat1Rad) * cos(lat2Rad) *
                sin(dLon / 2).pow(2)

        val bounded = a.coerceIn(0.0, 1.0)
        val c = 2 * atan2(sqrt(bounded), sqrt(1 - bounded))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Checks if current position is within the specified wake-up radius.
     */
    fun isInsideRadius(
        currentLat: Double,
        currentLon: Double,
        destLat: Double,
        destLon: Double,
        radiusMeters: Double
    ): Boolean {
        val distance = calculateDistanceMeters(currentLat, currentLon, destLat, destLon)
        return distance <= radiusMeters
    }

    /**
     * Human-friendly distance formatting (e.g., "350 m", "1.4 km").
     */
    fun formatDistance(meters: Double): String {
        return if (meters < 1000) {
            "${meters.roundToInt()} m"
        } else {
            String.format("%.1f km", meters / 1000.0)
        }
    }

    /**
     * Estimates remaining transit time in minutes based on average speed.
     * Default speed is 30 km/h (typical urban bus/cab/suburban commute).
     */
    fun estimateEtaMinutes(meters: Double, avgSpeedKmh: Double = 30.0): Int {
        if (meters <= 0) return 0
        val speedMps = (avgSpeedKmh * 1000.0) / 3600.0
        val seconds = meters / speedMps
        return max(1, (seconds / 60.0).roundToInt())
    }
}
