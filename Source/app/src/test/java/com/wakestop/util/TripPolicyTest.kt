package com.wakestop.util

import org.junit.Assert.*
import org.junit.Test

class TripPolicyTest {
    @Test fun simultaneousGpsAndGeofenceMustNotRingTwice() {
        assertTrue(TripPolicy.canTrigger(false, 0, 10_000))
        assertFalse(TripPolicy.canTrigger(true, 0, 10_001))
    }
    @Test fun snoozeSuppressesRepeatedBoundaryEventsUntilItsDeadline() {
        val due = 100_000L + TripPolicy.SNOOZE_MS
        assertFalse(TripPolicy.canTrigger(false, due, due - 1))
        assertTrue(TripPolicy.canTrigger(false, due, due))
        assertTrue(TripPolicy.canTrigger(false, due, due + 10_000))
    }
    @Test fun staleAndFutureFixesMustNotTriggerArrival() {
        assertFalse(TripPolicy.usableFix(30_001, 5f, 600.0))
        assertFalse(TripPolicy.usableFix(-1, 5f, 600.0))
        assertTrue(TripPolicy.usableFix(30_000, 5f, 600.0))
    }
    @Test fun poorAccuracyMustNotTriggerSmallRadiusAlarm() {
        assertFalse(TripPolicy.usableFix(100, 150f, 200.0))
        assertTrue(TripPolicy.usableFix(100, 50f, 200.0))
        assertFalse(TripPolicy.usableFix(100, Float.NaN, 600.0))
    }
    @Test fun fastTrainUsesFrequentUpdatesBeforeReachingRadius() {
        assertEquals(4_000L, TripPolicy.intervalMillis(5000.0, 1000.0, 80f))
        assertEquals(30_000L, TripPolicy.intervalMillis(30_000.0, 1000.0, 80f))
        assertEquals(4_000L, TripPolicy.intervalMillis(12_000.0, 1000.0, 100f))
    }
    @Test fun stationarySpeedMustNotHideApproachingTrainRisk() {
        assertEquals(4_000L, TripPolicy.intervalMillis(6000.0, 600.0, 0f))
    }
    @Test fun rejectCorruptTargetsButAllowEquatorAndDateLine() {
        assertFalse(TripPolicy.validTarget(Double.NaN, 77.0, 600.0))
        assertFalse(TripPolicy.validTarget(91.0, 77.0, 600.0))
        assertFalse(TripPolicy.validTarget(13.0, 181.0, 600.0))
        assertFalse(TripPolicy.validTarget(13.0, 77.0, -1.0))
        assertTrue(TripPolicy.validTarget(0.0, 180.0, 600.0))
    }
    @Test fun indiaDestinations() {
        val india = java.io.File("src/main/res/raw/india.txt").useLines { India(it) }
        assertTrue(india.contains(28.6139,77.209))
        assertTrue(india.contains(11.6234,92.7265))
        assertFalse(india.contains(27.7172,85.324))
        assertFalse(india.contains(6.9271,79.8612))
    }
    @Test fun rapidSamplingNearArrival() {
        assertEquals(1_000L, TripPolicy.intervalMillis(700.0,600.0,45f))
    }
    @Test fun boundaryInclusiveForEverySliderValue() {
        for (meters in 100..3000 step 50) {
            val radius = meters.toDouble()
            assertFalse(TripPolicy.reached(radius + 0.01, radius))
            assertTrue(TripPolicy.reached(radius, radius))
            assertTrue(TripPolicy.reached(radius - 0.01, radius))
            assertTrue(TripPolicy.reached(0.0, radius))
        }
        assertFalse(TripPolicy.reached(Double.NaN, 200.0))
    }
}
