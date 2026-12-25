package com.wakestop.util

import org.junit.Assert.*
import org.junit.Test

class DistanceUtilsTest {

    @Test
    fun testHaversineDistanceBetweenPoints() {
        // Connaught Place to India Gate (~2.4 km)
        val lat1 = 28.6315
        val lon1 = 77.2167
        val lat2 = 28.6129
        val lon2 = 77.2295

        val distance = DistanceUtils.calculateDistanceMeters(lat1, lon1, lat2, lon2)
        assertTrue("Distance should be between 2200m and 2600m, was $distance", distance in 2200.0..2600.0)
    }

    @Test
    fun testDistanceFormatting() {
        assertEquals("450 m", DistanceUtils.formatDistance(450.0))
        assertEquals("999 m", DistanceUtils.formatDistance(999.0))
        assertEquals("1.5 km", DistanceUtils.formatDistance(1500.0))
        assertEquals("10.0 km", DistanceUtils.formatDistance(10000.0))
    }

    @Test
    fun testIsInsideRadius() {
        val destLat = 28.6139
        val destLon = 77.2090

        // Point extremely close (~10m)
        val nearLat = 28.61395
        val nearLon = 77.20905
        assertTrue(DistanceUtils.isInsideRadius(nearLat, nearLon, destLat, destLon, 200.0))

        // Point far away (~5 km)
        val farLat = 28.6600
        val farLon = 77.2090
        assertFalse(DistanceUtils.isInsideRadius(farLat, farLon, destLat, destLon, 600.0))
    }

    @Test
    fun testEtaMinutes() {
        // At 30 km/h, 5 km takes 10 minutes
        val eta = DistanceUtils.estimateEtaMinutes(5000.0, 30.0)
        assertEquals(10, eta)

        // 500 meters takes ~1 minute
        val etaShort = DistanceUtils.estimateEtaMinutes(500.0, 30.0)
        assertEquals(1, etaShort)
    }
}
